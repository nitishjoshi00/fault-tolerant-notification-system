"""A real browser against the whole running service: Caddy, the app, Kafka, Postgres and Redis.
   Only the last step is simulated, so no email or text leaves the machine.
   python3 e2e/page_test.py http://localhost <admin key>"""
import subprocess, sys, os
from playwright.sync_api import sync_playwright, expect

url, key = sys.argv[1], sys.argv[2]
os.makedirs('e2e/pictures', exist_ok=True)


def code_for(email):
    """The code would arrive by email. Here we read it from the database."""
    sql = f"select substring(content from 13 for 6) from notifications where recipient='{email}' and content like 'Your code%' order by created_at desc limit 1"
    out = subprocess.run(['docker', 'compose', '-f', 'deploy/docker-compose.yml', 'exec', '-T', 'postgres', 'psql', '-U', 'notifications', '-d', 'notificationdb', '-tAc', sql], capture_output=True, text=True, check=True)
    return out.stdout.strip()


with sync_playwright() as p:
    browser = p.chromium.launch(args=['--use-gl=swiftshader'])
    for name, size, phone in (('laptop', (1280, 900), False), ('phone', (390, 844), True)):
        page = browser.new_context(viewport={'width': size[0], 'height': size[1]}, is_mobile=phone, has_touch=phone).new_page()
        errors = []
        page.on('pageerror', lambda e: errors.append(str(e)))
        page.goto(url)
        mail = page.locator('.dev[data-c=EMAIL]')
        now, send = mail.locator('.now'), mail.locator('.send')
        address = f'{name}@example.com'

        page.get_by_role('button', name='For real').click()
        expect(page.locator('#explain')).to_contain_text('test mode')
        mail.locator('#a-email').fill(address)
        expect(send).to_have_text('Send code')
        send.click()
        expect(now).to_have_text('We sent a code to that inbox.')
        mail.locator('#code-email').fill('000000')
        mail.get_by_role('button', name='Confirm').click()
        expect(now).to_have_text("That's not the code we sent.")
        page.screenshot(path=f'e2e/pictures/{name}-1-code.png')
        mail.locator('#code-email').fill(code_for(address))
        mail.get_by_role('button', name='Confirm').click()
        expect(now).to_have_text('Confirmed. Now send yourself a message.')

        page.locator('#words').fill(f'Hello from the {name}')
        send.click()
        expect(now).to_contain_text('Done after', timeout=15000)
        expect(mail.locator('.msg')).to_contain_text(f'Hello from the {name}')
        page.screenshot(path=f'e2e/pictures/{name}-2-arrived.png')

        # the manager switches email off, and a message ends up on the DLQ
        office = browser.new_context(viewport={'width': size[0], 'height': size[1]}).new_page()
        office.on('pageerror', lambda e: errors.append(str(e)))
        office.goto(url + '/admin.html')
        office.locator('#key').fill('wrong')
        office.get_by_role('button', name='Open').click()
        expect(office.locator('#says')).to_have_text("That's not the key.")
        office.locator('#key').fill(key)
        office.get_by_role('button', name='Open').click()
        email = office.locator('#channels article[data-c=EMAIL]')
        email.get_by_role('button', name='Switch off').click()
        expect(email).to_contain_text('Email, off')
        send.click()
        expect(now).to_contain_text('No answer. Try 2 of 4', timeout=15000)
        page.screenshot(path=f'e2e/pictures/{name}-3-retry.png')
        expect(now).to_contain_text('kept safe, not lost', timeout=40000)
        office.locator('#new button').first.click()
        expect(office.locator('#tries li')).to_have_count(5)
        office.screenshot(path=f'e2e/pictures/{name}-4-office.png', full_page=True)

        # and back on
        email.get_by_role('button', name='Switch on').click()
        expect(email.get_by_role('button', name='Switch off')).to_be_visible()
        page.wait_for_timeout(5500)  # the circuit breaker may need its 5 seconds
        email.get_by_role('button', name='Put 1 back').click()
        expect(now).to_contain_text('Done after', timeout=30000)
        expect(mail.locator('.msg')).to_have_count(2)
        assert not errors, errors
        print(name, 'ok')

    assert page.request.get(url + '/actuator/prometheus').status == 404, 'metrics must stay private'
    assert page.request.get(url + '/admin/board').status == 401
    browser.close()
print('ALL GOOD')
