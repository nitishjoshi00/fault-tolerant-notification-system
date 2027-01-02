"""A real browser against the whole running service: Caddy, the app, Kafka, Postgres and Redis.
   Only the last step is simulated, so no email or text leaves the machine.
   python3 e2e/page_test.py http://localhost <admin key>"""
import subprocess, sys, os
from playwright.sync_api import Error, sync_playwright, expect

url, key = sys.argv[1], sys.argv[2]
os.makedirs('e2e/pictures', exist_ok=True)


def code_for(email):
    """The code would arrive by email. Here we read it from the database."""
    sql = f"select substring(content from 14 for 6) from notifications where recipient='{email}' and content like 'Your code%' order by created_at desc limit 1"
    out = subprocess.run(['docker', 'compose', '-f', 'deploy/docker-compose.yml', 'exec', '-T', 'postgres', 'psql', '-U', 'notifications', '-d', 'notificationdb', '-tAc', sql], capture_output=True, text=True, check=True)
    return out.stdout.strip()


def picture(page, name, **how):
    """For people to look at. Chrome sometimes can't take one on a busy machine, so it gets a second try. No check depends on it."""
    path = f'e2e/pictures/{name}.png'
    try:
        page.screenshot(path=path, **how)
    except Error as e:
        if 'Unable to capture screenshot' not in str(e):
            raise
        page.wait_for_timeout(1000)
        page.screenshot(path=path, **how)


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
        picture(page, f'{name}-1-code')
        page.locator('#code').fill(code_for(address))
        page.get_by_role('button', name='Confirm').click()
        expect(now).to_have_text('Confirmed. Now send yourself a message.')

        page.locator('#words').fill(f'Hello from the {name}')
        send.click()
        expect(now).to_contain_text('Done after', timeout=15000)
        inbox = page.locator('.scr[data-c=EMAIL] .msg')
        expect(inbox).to_contain_text(f'Hello from the {name}')
        picture(page, f'{name}-2-arrived')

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
        picture(page, f'{name}-3-retry')
        expect(now).to_contain_text('kept safe, not lost', timeout=40000)
        desk.locator('#new button').first.click()
        expect(desk.locator('#tries li')).to_have_count(5)
        picture(desk, f'{name}-4-dashboard', full_page=True)

        # and back on
        email.get_by_role('button', name='switch on').click()
        expect(email.get_by_role('button', name='switch off')).to_be_visible()
        page.wait_for_timeout(5500)  # the circuit breaker may need its 5 seconds
        email.get_by_role('button', name='Send 1 again').click()
        expect(now).to_contain_text('Done after', timeout=30000)
        expect(inbox).to_have_count(2)

        # a demo account, and the page that somebody sees who was invited
        page.locator('#yours').scroll_into_view_if_needed()
        page.locator('#myname').fill('Nitish')
        page.locator('#door button').click()
        page.locator('#who').fill('Priya')
        page.locator('#where').fill(f'priya.{name}@example.com')
        page.get_by_role('button', name='Ask them').click()
        expect(page.locator('.tag')).to_have_attribute('data-a', 'INVITED')
        secret = page.evaluate('Gate.mine.book.people[0].invite')
        guest = browser.new_context(viewport={'width': size[0], 'height': size[1]}).new_page()
        guest.on('pageerror', lambda e: errors.append(str(e)))
        guest.goto(url + '/i#' + secret)
        expect(guest.locator('#ask')).to_have_text('Nitish would like to send you messages.')
        expect(guest.locator('#more')).to_contain_text('p***@example.com')
        picture(guest, f'{name}-5-invitation')
        guest.get_by_role('button', name='Yes').click()
        expect(guest.locator('#ask')).to_have_text('Nitish can send you messages.')
        page.reload()  # still logged in, and the answer is there
        expect(page.locator('.tag')).to_have_attribute('data-a', 'YES')
        page.locator('#mine').fill('Hello Priya')
        page.locator('#gone').click()
        expect(page.locator('#sum')).to_have_text('It arrived.', timeout=15000)
        guest.get_by_role('button', name='Stop the messages').click()
        expect(guest.locator('#ask')).to_have_text("Nitish can't send you messages.")
        page.locator('#mine').fill('Are you there?')
        page.locator('#gone').click()
        expect(page.locator('#pen .says-so').last).to_have_text("Priya hasn't said yes")
        guest.goto(url + '/i#AAAAAAAAAAAAAAAA')
        guest.reload()
        expect(guest.locator('#ask')).to_have_text("This link doesn't work.")
        assert not errors, errors
        print(name, 'ok')

    for path in ('/actuator/prometheus', '/actuator;x/prometheus', '/actuator;x=1/health'):
        assert page.request.get(url + path).status == 404, f'metrics must stay private: {path}'
    assert page.request.get(url + '/admin/board').status == 401
    assert browser.new_context().request.get(url + '/my/receivers').status == 401
    assert page.request.post(url + '/hooks/resend', data='{}', headers={'content-type': 'application/json'}).status == 401
    browser.close()
print('ALL GOOD')
