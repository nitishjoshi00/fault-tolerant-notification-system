"""A real browser against the whole running service: Caddy, the app, Kafka, Postgres and Redis.
   Only the last step is simulated, so no email or text leaves the machine.
   python3 e2e/page_test.py http://localhost <admin key>"""
import subprocess, sys, os
from playwright.sync_api import sync_playwright, expect

url, key = sys.argv[1], sys.argv[2]
os.makedirs('e2e/pictures', exist_ok=True)


def code_for(email):
    """The code would arrive by email. Here we read it from the database."""
    sql = f"select substring(content from 14 for 6) from notifications where recipient='{email}' and content like 'Your code%' order by created_at desc limit 1"
    out = subprocess.run(['docker', 'compose', '-f', 'deploy/docker-compose.yml', 'exec', '-T', 'postgres', 'psql', '-U', 'notifications', '-d', 'notificationdb', '-tAc', sql], capture_output=True, text=True, check=True)
    return out.stdout.strip()


with sync_playwright() as p:
    browser = p.chromium.launch(args=['--use-gl=swiftshader'])
    for name, size, phone in (('laptop', (1280, 900), False), ('phone', (390, 844), True)):
        page = browser.new_context(viewport={'width': size[0], 'height': size[1]}, is_mobile=phone, has_touch=phone).new_page()
        errors = []
        page.on('pageerror', lambda e: errors.append(str(e)))
        page.goto(url)
        now, send = page.locator('#now'), page.locator('#send')
        address = f'{name}@example.com'

        page.locator('#devices').scroll_into_view_if_needed()
        page.get_by_role('button', name='For real').click()
        expect(page.locator('#explain')).to_contain_text('test mode')
        page.locator('#to').fill(address)
        expect(send).to_have_text('Send code')
        send.click()
        expect(now).to_have_text('We sent a code to that inbox.')
        page.locator('#code').fill('000000')
        page.get_by_role('button', name='Confirm').click()
        expect(now).to_have_text("That's not the code we sent.")
        page.screenshot(path=f'e2e/pictures/{name}-1-code.png')
        page.locator('#code').fill(code_for(address))
        page.get_by_role('button', name='Confirm').click()
        expect(now).to_have_text('Confirmed. Now send yourself a message.')

        page.locator('#words').fill(f'Hello from the {name}')
        send.click()
        expect(now).to_contain_text('Done after', timeout=15000)
        inbox = page.locator('.scr[data-c=EMAIL] .msg')
        expect(inbox).to_contain_text(f'Hello from the {name}')
        page.screenshot(path=f'e2e/pictures/{name}-2-arrived.png')

        # the dashboard switches email off, and a message ends up on the DLQ
        desk = browser.new_context(viewport={'width': size[0], 'height': size[1]}).new_page()
        desk.on('pageerror', lambda e: errors.append(str(e)))
        desk.goto(url + '/admin.html')
        desk.locator('#key').fill('wrong')
        desk.get_by_role('button', name='Open').click()
        expect(desk.locator('#says')).to_have_text("That's not the key.")
        desk.locator('#key').fill(key)
        desk.get_by_role('button', name='Open').click()
        email = desk.locator('#channels article[data-c=EMAIL]')
        email.get_by_role('button', name='switch off').click()
        expect(desk.locator('#says')).to_have_text('Email is off.')
        send.click()
        expect(now).to_contain_text('No answer. Try 2 of 4', timeout=15000)
        page.screenshot(path=f'e2e/pictures/{name}-3-retry.png')
        expect(now).to_contain_text('kept safe, not lost', timeout=40000)
        desk.locator('#new button').first.click()
        expect(desk.locator('#tries li')).to_have_count(5)
        desk.screenshot(path=f'e2e/pictures/{name}-4-dashboard.png', full_page=True)

        # and back on
        email.get_by_role('button', name='switch on').click()
        expect(email.get_by_role('button', name='switch off')).to_be_visible()
        page.wait_for_timeout(5500)  # the circuit breaker may need its 5 seconds
        email.get_by_role('button', name='Send 1 again').click()
        expect(now).to_contain_text('Done after', timeout=30000)
        expect(inbox).to_have_count(2)
        assert not errors, errors
        print(name, 'ok')

    assert page.request.get(url + '/actuator/prometheus').status == 404, 'metrics must stay private'
    assert page.request.get(url + '/admin/board').status == 401
    browser.close()
print('ALL GOOD')
