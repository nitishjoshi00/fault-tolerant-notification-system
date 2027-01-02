"""Kills Kafka, Redis, Postgres and the app itself, one after the other, while messages are on the way. Every message
   has to arrive, and none may end on the DLQ, because no provider did anything wrong.
   python3 e2e/kill_test.py http://localhost"""
import json, subprocess, sys, time, urllib.error, urllib.request

url = sys.argv[1]


def docker(*what):
    return subprocess.run(['docker', 'compose', '-f', 'deploy/docker-compose.yml', *what], capture_output=True, text=True, check=True).stdout


def sql(query):
    return int(docker('exec', '-T', 'postgres', 'psql', '-U', 'notifications', '-d', 'notificationdb', '-tAc', query))


def send_one(name, i):
    """Push needs no code, and test mode stops before the real sending. Returns the status and how long it took."""
    browser = json.dumps({'endpoint': f'https://fcm.googleapis.com/fcm/send/{name}-{i}', 'keys': {'p256dh': 'k', 'auth': 'a'}})
    body = json.dumps({'channel': 'PUSH', 'recipient': browser, 'content': name}).encode()
    start = time.time()
    try:
        with urllib.request.urlopen(urllib.request.Request(url + '/notifications', body, {'Content-Type': 'application/json'}), timeout=40) as answer:
            return answer.status, time.time() - start
    except urllib.error.HTTPError as error:
        return error.code, time.time() - start


def send(count, name):
    answers = [send_one(name, i) for i in range(count)]
    assert all(status == 202 for status, _ in answers), [a for a in answers if a[0] != 202][:3]
    return max(took for _, took in answers)


def refuses(what):
    """While something is away that is needed to accept a message, the caller hears so quickly: 503, and not a 500 after half a minute."""
    status, took = send_one(f'while-{what}-is-away', 1)
    if status != 503 or took > 8:
        said = [line for line in docker('logs', '--tail', '400', 'app').split('\n') if 'xception' in line and '\tat ' not in line]
        raise SystemExit(f'{what} is away: {status} after {took:.1f} s\n' + '\n'.join(said[-12:]))
    return f'a new message gets a {status} after {took:.1f} s'


def accepts_again(seconds):
    start = time.time()
    while time.time() - start < seconds:
        if send_one('back-again', int(time.time() * 1000))[0] == 202:
            return
        time.sleep(1)
    raise SystemExit(f'nothing is accepted {seconds} s after the repair')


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

send(150, 'redis-dies')
docker('kill', 'redis')
print(f"Redis is dead: {refuses('redis')}, and all 150 from before arrived after {wait_for(150, 'redis-dies', 120):.0f} s ok")
docker('start', 'redis')
accepts_again(60)

send(200, 'postgres-dies')
docker('kill', 'postgres')
print(f"Postgres is dead: {refuses('postgres')}")
time.sleep(60)  # longer than all four tries together take
docker('start', 'postgres')
accepts_again(60)
print(f"Postgres is back after a minute: all 200 arrived after {wait_for(200, 'postgres-dies', 180):.0f} s ok")

send(200, 'app-dies')
docker('kill', 'app')
left = 200 - sql("select count(*) from notifications where content='app-dies' and status='SENT'")
docker('start', 'app')
print(f"The app died with {left} of 200 messages unsent. It came back and sent them, after {wait_for(200, 'app-dies', 180):.0f} s ok")
twice = sql("select count(*) from (select 1 from delivery_attempts where outcome='SENT' group by notification_id having count(*) > 1) x")
print(f'Messages sent more than once: {twice}')
