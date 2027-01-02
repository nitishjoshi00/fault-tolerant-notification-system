"""How much can it take? Many callers hand in messages at the same moment. It measures how fast they get their
   "202, we have it" and how long the slowest ticket waited in the outbox for Kafka, and then counts in the
   database that nothing is missing.
   python3 e2e/load_test.py http://localhost 5000 50"""
import json, os, subprocess, sys, time, urllib.request
from concurrent.futures import ThreadPoolExecutor

url, count, callers = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
NAME = f'load-{int(time.time())}'


def sql(query):
    return int(subprocess.run(['docker', 'compose', '-f', 'deploy/docker-compose.yml', 'exec', '-T', 'postgres', 'psql', '-U', 'notifications',
                               '-d', 'notificationdb', '-tAc', query], capture_output=True, text=True, check=True).stdout)


def send(i):
    """Push needs no code, and the provider is simulated, so nobody gets anything."""
    browser = json.dumps({'endpoint': f'https://fcm.googleapis.com/fcm/send/{NAME}-{i}', 'keys': {'p256dh': 'k', 'auth': 'a'}})
    body = json.dumps({'channel': 'PUSH', 'recipient': browser, 'content': NAME}).encode()
    start = time.perf_counter()
    try:
        with urllib.request.urlopen(urllib.request.Request(url + '/notifications', body, {'Content-Type': 'application/json'}), timeout=30) as answer:
            return answer.status, time.perf_counter() - start
    except urllib.error.HTTPError as error:
        return error.code, time.perf_counter() - start


def round_of(n):
    with ThreadPoolExecutor(callers) as pool:
        start = time.perf_counter()
        answers = list(pool.map(send, range(n)))
        return answers, time.perf_counter() - start


NAME, real = 'warm-up', NAME
round_of(500)  # Java is slow in its first seconds, and that is not what this measures
NAME = real
answers, seconds = round_of(count)
accepted = sum(status == 202 for status, _ in answers)
times = sorted(t * 1000 for _, t in answers)
at = lambda share: times[min(len(times) - 1, int(len(times) * share))]
while sql("select count(*) from outbox where published_at is null"):
    time.sleep(.5)
waited = sql(f"select round(1000 * max(extract(epoch from o.published_at - o.created_at))) from outbox o join notifications n on n.id = o.notification_id where n.content='{NAME}'")
saved = sql(f"select count(*) from notifications where content='{NAME}'")
report = [
    f'{callers} callers at the same time, {count} messages, on a machine with {os.cpu_count()} cores',
    f'accepted: {accepted} of {count}, saved in Postgres: {saved}',
    f'per second: {count / seconds:.0f}',
    f'answer time: half within {at(.5):.0f} ms, 95% within {at(.95):.0f} ms, 99% within {at(.99):.0f} ms',
    f'longest wait in the outbox: {waited} ms',
]
print('\n'.join(report))
if summary := os.environ.get('GITHUB_STEP_SUMMARY'):
    open(summary, 'a').write('### Load test\n' + '\n'.join(f'- {line}' for line in report) + '\n')
assert accepted == saved == count, 'a message is missing'
