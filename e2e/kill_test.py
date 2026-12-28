"""Kills Kafka and then the app itself while messages are on the way. Every message has to arrive, and none
   may end on the DLQ, because no provider did anything wrong.
   python3 e2e/kill_test.py http://localhost"""
import json, subprocess, sys, time, urllib.request

url = sys.argv[1]


def docker(*what):
    return subprocess.run(['docker', 'compose', '-f', 'deploy/docker-compose.yml', *what], capture_output=True, text=True, check=True).stdout


def sql(query):
    return int(docker('exec', '-T', 'postgres', 'psql', '-U', 'notifications', '-d', 'notificationdb', '-tAc', query))


def send(count, name):
    """Push needs no code, and test mode stops before the real sending."""
    slowest = 0
    for i in range(count):
        browser = json.dumps({'endpoint': f'https://fcm.googleapis.com/fcm/send/{name}-{i}', 'keys': {'p256dh': 'k', 'auth': 'a'}})
        body = json.dumps({'channel': 'PUSH', 'recipient': browser, 'content': name}).encode()
        start = time.time()
        with urllib.request.urlopen(urllib.request.Request(url + '/notifications', body, {'Content-Type': 'application/json'}), timeout=10) as answer:
            assert answer.status == 202, answer.status
        slowest = max(slowest, time.time() - start)
    return slowest


def wait_for(count, name, seconds):
    start = time.time()
    while time.time() - start < seconds:
        sent, dead = (sql(f"select count(*) from notifications where content='{name}' and status='{s}'") for s in ('SENT', 'DLQ'))
        assert dead == 0, f'{dead} messages are on the DLQ'
        if sent == count:
            return time.time() - start
        time.sleep(1)
    raise SystemExit(f'only {sent} of {count} arrived in {seconds} s\n' + docker('logs', '--tail', '60', 'app'))


docker('kill', 'kafka')
slowest = send(100, 'kafka-is-dead')
assert sql("select count(*) from notifications where content='kafka-is-dead' and status='PENDING'") == 100
print(f'Kafka is dead: 100 messages accepted, the slowest answer took {slowest:.2f} s, all waiting in the outbox')
time.sleep(10)
docker('start', 'kafka')
print(f"Kafka is back: all 100 arrived after {wait_for(100, 'kafka-is-dead', 120):.0f} s ok")

send(200, 'app-dies')
docker('kill', 'app')
left = 200 - sql("select count(*) from notifications where content='app-dies' and status='SENT'")
docker('start', 'app')
print(f"The app died with {left} of 200 messages unsent. It came back and sent them, after {wait_for(200, 'app-dies', 180):.0f} s ok")
twice = sql("select count(*) from (select 1 from delivery_attempts where outcome='SENT' group by notification_id having count(*) > 1) x")
print(f'Messages sent more than once: {twice}')
