"""Looks at every picture of the flight and presses every button of the page, on a laptop and on a phone.
   It needs no service behind the page: python3 e2e/frames_test.py [http://localhost]"""
import io, os, re, subprocess, sys, time
from urllib.parse import urlparse
import numpy as np
from PIL import Image
from playwright.sync_api import sync_playwright, expect

here = os.path.dirname(os.path.abspath(__file__))
url = sys.argv[1] if len(sys.argv) > 1 else 'http://localhost:8123'
server = None if len(sys.argv) > 1 else subprocess.Popen([sys.executable, '-m', 'http.server', '8123', '-d', here + '/../web'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
time.sleep(1)
os.makedirs(here + '/pictures', exist_ok=True)
LAST = 63


def until(page, words, timeout=30000):
    """Waits until this is true on the page. Playwright's own wait_for_function builds code from a string inside the page,
    and our security policy forbids that to everybody."""
    end = time.monotonic() + timeout / 1000
    while not page.evaluate(words):
        assert time.monotonic() < end, f'waited in vain for: {words}'
        page.wait_for_timeout(100)


def look(page, w=480):
    im = Image.open(io.BytesIO(page.screenshot(type='jpeg', quality=80))).convert('RGB')
    return im.resize((w, round(im.height * w / im.width)))


def flight(page, name):
    """All 64 pictures: each one has to load, show something, and sit close to the one before."""
    until(page, "document.querySelector('#stage').classList.contains('full')", timeout=120000)
    assert page.evaluate('Gate.cabin.debug().loaded') == LAST + 1, 'some pictures of the flight are missing'
    page.evaluate("document.querySelector('.hello').style.display = document.querySelector('.shade').style.display = 'none'; document.querySelectorAll('.say').forEach(e => e.style.display = 'none')")
    shots, jumps = [], []
    for i in range(LAST + 1):
        page.evaluate(f'Gate.cabin.jump({i} / {LAST})')
        until(page, f"(() => {{ const d = Gate.cabin.debug(); return {i} === 0 || {i} === {LAST} || d.cached.includes({i}) && d.clear === 1; }})()", timeout=20000)
        page.wait_for_timeout(60)
        shots.append(look(page, 240))
        now = np.asarray(shots[-1], dtype=float)
        assert now.std() > 12, f'{name}: picture {i} is blank'
        if i:
            jumps.append(float(np.abs(now - before).mean()))
        before = now
    middle = sorted(jumps)[len(jumps) // 2]
    worst = max(range(len(jumps)), key=jumps.__getitem__)
    print(f'{name}: 64 pictures ok, the usual step between two is {middle:.1f}, the biggest {jumps[worst]:.1f} at {worst + 1}')
    assert jumps[worst] < max(4.5 * middle, 22), f'{name}: the flight jumps at picture {worst + 1}'
    w, h = shots[0].size
    sheet = Image.new('RGB', (w * 8, h * 8))
    for i, s in enumerate(shots):
        sheet.paste(s, (i % 8 * w, i // 8 * h))
    sheet.save(f'{here}/pictures/{name}-flight.jpg', quality=82)
    page.evaluate("document.querySelectorAll('.hello, .shade, .say').forEach(e => e.style.display = '')")  # everything back, or the next tests see another page than a visitor



GLIDE = """async () => {
    const flight = document.querySelector('#top').offsetHeight - innerHeight * 2.25, t0 = performance.now(), moves = []; let k = 0, last = null;
    while (k < 1) {
        await new Promise(ok => requestAnimationFrame(ok));
        k = Math.min(1, (performance.now() - t0) / 5000);
        scrollTo(0, flight * (.2 + .12 * k));
        const { at } = Gate.cabin.debug();
        if (last !== null && k > .1) moves.push(Math.abs(at - last));
        last = at;
    }
    return moves;
}"""


def glide(page, name):
    """A slow scroll: the camera moves with the visitor. It used to stop at each of the 64 pictures, which felt as if the page got stuck."""
    page.evaluate('scrollTo(0, 200)')
    page.wait_for_timeout(200)
    page.evaluate('scrollTo(0, 0)')
    until(page, 'Gate.cabin.debug().at === 0')
    until(page, 'Gate.cabin.debug().reel', timeout=60000)  # the small copies of all 64 pictures
    moves = page.evaluate(GLIDE)
    stopped = sum(m < .002 for m in moves) / len(moves)
    print(f'{name}: the camera stood still in {stopped:.0%} of {len(moves)} frames of a slow scroll')
    assert stopped < .1, f'{name}: the flight stops at every picture'
    until(page, 'Number.isInteger(Gate.cabin.debug().at)', timeout=15000)  # it comes to rest on a whole picture, the sharpest place


CONTRAST = """() => { // words on a plain background in the sections that change their colours. 4.5 to 1, and 3 to 1 for large words
    const rgb = s => (s.match(/[\\d.]+/g) || []).map(Number), lum = c => { const f = v => { v /= 255; return v <= .03928 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4; }; return .2126 * f(c[0]) + .7152 * f(c[1]) + .0722 * f(c[2]); }, out = [];
    for (const e of document.querySelectorAll('#why *, #plan .wrap *, #yours *, #proof *, #real *, .says *, .ask *')) {
        if (![...e.childNodes].some(n => n.nodeType === 3 && n.textContent.trim()) || !e.getClientRects().length || e.disabled || e.closest('svg, .board, pre, .dead')) continue; const s = getComputedStyle(e); if (s.visibility !== 'visible') continue;
        let b = e, back = null; while (b) { const c = getComputedStyle(b), q = rgb(c.backgroundColor); if (c.backgroundImage !== 'none' && b !== e) { back = null; break; } if (q.length === 3 || q[3] === 1) { back = q; break; } b = b.parentElement; } if (!back) continue;
        const a = lum(rgb(s.color)), z = lum(back), k = (Math.max(a, z) + .05) / (Math.min(a, z) + .05), big = parseFloat(s.fontSize) >= 24 || parseFloat(s.fontSize) >= 18.6 && +s.fontWeight >= 700; if (k < (big ? 3 : 4.5)) out.push(`${e.textContent.trim().slice(0, 28)} ${k.toFixed(1)}`);
    } return [...new Set(out)].slice(0, 12); }"""


COVERED = """() => [...document.querySelectorAll('button, a, input, select, textarea, summary, [role=button]')].filter(b => {
    const r = b.getBoundingClientRect(), s = getComputedStyle(b); if (!r.width || s.visibility !== 'visible' || b.disabled || b.closest('.steps-text article:not(.on)')) return false;
    const x = r.x + r.width / 2, y = r.y + r.height / 2; if (x < 0 || y < 0 || x > innerWidth || y > innerHeight) return false;
    const top = document.elementFromPoint(x, y); return top && !b.contains(top) && !top.contains(b) && !top.closest('header.top, .card, .view, #tour');
}).map(b => { const r = b.getBoundingClientRect(), t = document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2); return `"${b.textContent.trim().slice(0, 30)}" lies under ${t.tagName} ${t.className}`; })"""


def uncovered(page, name):
    """Scrolls through the whole page like a visitor. Nothing, visible or not, may lie on top of a button."""
    page.evaluate('scrollTo(0, 0)')
    page.wait_for_timeout(600)
    height, step = page.evaluate('[document.body.scrollHeight - innerHeight, innerHeight * .4]')
    y, found = 0, set()
    while y < height + step:
        page.evaluate(f'scrollTo(0, {y})')
        page.wait_for_timeout(350)
        found.update(page.evaluate(COVERED))
        y += step
    page.evaluate("scrollTo(0, document.querySelector('#cabin').offsetTop)")
    until(page, "document.querySelector('#stage').dataset.at === 'cabin'")
    page.wait_for_timeout(900)
    found.update(page.evaluate(COVERED))
    assert not found, f'{name}: covered buttons: {found}'
    print(f'{name}: every button can be reached')


def finish(page, service):
    """Winds the clock forward instead of waiting for every retry."""
    page.evaluate(f'(() => {{ for (let i = 0; i < 2000 && !{service}.idle; i++) {service}.tick(100); }})()')
    page.wait_for_timeout(400)


def cabin(page, name):
    news, known = page.locator('#news'), page.locator('#know')
    page.locator('#tell').tap() if name == 'phone' else page.locator('#tell').click()
    expect(news).to_contain_text('All 180 are saved')
    page.locator('#panel [data-do=SMS]').click()
    expect(news).to_contain_text('four tries')
    page.locator('#panel [data-do=TWICE]').click()
    expect(news).to_contain_text('nobody gets a second message')
    page.wait_for_timeout(6000)
    page.screenshot(path=f'{here}/pictures/{name}-cabin-trying.png')
    finish(page, 'Gate.page.svc')
    expect(page.locator('#back')).to_have_text(re.compile(r'Send the \d\d again'))  # a few may have left before the switch
    n = page.evaluate('Gate.page.count()')
    assert n['PUSH'] == 90 and n['EMAIL'] == 60 and n['SMS'] + n['dead'] == 30, n
    page.screenshot(path=f'{here}/pictures/{name}-cabin-down.png')
    dead = page.evaluate('Gate.page.people.findIndex(p => p.m.status === "DLQ")')
    x, y = page.evaluate(f'Gate.cabin.spot({dead})')
    page.mouse.click(x, y)
    expect(page.locator('#ticket')).to_be_visible()
    expect(page.locator('#ticket .who')).to_contain_text("didn't get")
    expect(page.locator('#ticket li')).to_have_count(5)
    page.locator('#ticket .x').click()
    page.locator('#panel [data-do=SMS]').click()
    page.locator('#back').click()
    finish(page, 'Gate.page.svc')
    expect(known).to_have_text('180')
    page.locator('#panel [data-do=WRONG]').click()
    expect(news).to_contain_text("doesn't exist")
    finish(page, 'Gate.page.svc')
    expect(known).to_have_text('179')
    page.locator('#tell').click()
    page.locator('#panel [data-do=KAFKA]').click()
    expect(news).to_contain_text('Kafka is off')
    page.wait_for_timeout(2500)
    stuck = page.evaluate('Gate.page.count().all')
    page.wait_for_timeout(2000)
    assert page.evaluate('Gate.page.count().all') == stuck, 'messages went out without Kafka'
    page.locator('#panel [data-do=KAFKA]').click()
    page.wait_for_timeout(1500)
    page.locator('#panel [data-do=SERVER]').click()
    expect(news).to_contain_text('The server died')
    finish(page, 'Gate.page.svc')
    expect(known).to_have_text('180')
    page.screenshot(path=f'{here}/pictures/{name}-cabin-full.png')
    print(f'{name}: the cabin ok, 180 of 180 after every break')


def boards(page, name):
    """Pull the plug halfway: one side forgets, the other carries on."""
    page.locator('.boards').scroll_into_view_if_needed()
    until(page, 'Gate.why.state.b >= 3', timeout=30000)
    page.locator('#plug').click()
    rows = lambda side: page.locator('.board').nth(side).locator('.flap-row')
    for i in range(8):
        expect(rows(0).nth(i)).to_have_attribute('data-s', '???', timeout=15000)
    page.screenshot(path=f'{here}/pictures/{name}-boards.png')
    for i in range(8):
        expect(rows(1).nth(i)).to_have_attribute('data-s', 'TOLD', timeout=30000)
    expect(page.locator('#plug')).to_have_text('Run it again')
    print(f'{name}: the two boards ok')


def route(page, name):
    """The map plays by itself, stops where somebody clicks, and every stop says what it does. Its code can be opened."""
    page.evaluate("scrollTo(0, document.querySelector('.route').getBoundingClientRect().top + scrollY - 60)")
    until(page, 'Gate.map.state.riding', timeout=10000)
    until(page, "Gate.map.state.now === 'app'", timeout=30000)
    page.wait_for_timeout(1800)  # on a phone the camera is still moving
    spot = page.evaluate("(() => { const r = document.querySelector('[data-stop=table] .shell').getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2]; })()")
    page.touchscreen.tap(*spot) if name == 'phone' else page.mouse.click(*spot)
    assert page.evaluate('Gate.map.state.now') == 'table' and not page.evaluate('Gate.map.state.riding'), 'a click has to stop the ride'
    page.wait_for_timeout(1200)
    page.screenshot(path=f'{here}/pictures/{name}-route-stopped.png')
    # On a phone nothing may lie on top of the map any more, and its words must be large enough to read.
    lies = page.evaluate("(() => { const r = document.querySelector('.route figure').getBoundingClientRect(); return [.2, .5, .8].flatMap(x => [.2, .5, .8].map(y => document.elementFromPoint(r.x + r.width * x, r.y + r.height * y))).filter(e => e && !e.closest('.route figure, header.top')).map(e => e.tagName + ' ' + e.className); })()")
    assert name == 'laptop' or not lies, f'{name}: something covers the map: {lies}'  # on a laptop the card sits in the empty corner of the map
    letters = page.evaluate("document.querySelector('[data-stop=table] text').getBoundingClientRect().height")
    assert letters >= 14, f'{name}: the names on the map are too small: {letters}'
    stops = page.locator('[data-stop]')
    assert stops.count() == 14
    for i in range(14):
        key = stops.nth(i).get_attribute('data-stop')
        stops.nth(i).focus()
        page.keyboard.press('Enter')
        card = page.locator(f'[data-part={key}]')
        expect(card).to_be_visible()
        expect(page.locator('[data-part]:visible')).to_have_count(1)
        card.locator('[data-code]').click()
        expect(page.locator('#sheet')).to_be_visible()
        assert page.locator('#sheet li').count() > 4 and page.locator('#sheet li p').count() > 0, key
        page.keyboard.press('Escape')
        expect(page.locator('#sheet')).to_be_hidden()
    page.evaluate("Gate.map.pick('kafka')")
    page.locator('#cutpart').click()
    dark = lambda: page.evaluate("[...new Set([...document.querySelectorAll('.line.dark')].map(e => e.dataset.line))].sort()")
    assert dark() == ['EMAIL', 'PUSH', 'SMS', 'cage', 'fan', 'relay', 'retry'], dark()
    page.screenshot(path=f'{here}/pictures/{name}-route-off.png')
    page.locator('#many').click()
    assert dark() == [], 'a second broker takes over'
    page.locator('#one').click()
    page.locator('[data-step="1"]').click()
    assert page.evaluate('Gate.map.state.now') == 'redis'
    # every little drawing, at eleven moments, on its own
    page.evaluate("""(() => { const svg = document.createElementNS(Gate.scenes.NS, 'svg'); document.body.append(svg);
        for (const n of Gate.scenes.names) { const show = Gate.scenes.make(svg, n); for (let i = 0; i <= 10; i++) show(i / 10); if (/NaN|undefined/.test(svg.innerHTML)) throw new Error('scene ' + n); } svg.remove(); })()""")
    page.evaluate('Gate.map.ride()')
    for text in ('its own key', 'which means', 'written down first', 'or neither is', 'a line of their own'):
        expect(page.locator('[data-part].now .does')).to_contain_text(text, timeout=30000)
    page.locator('#ride').click()
    expect(page.locator('#ride')).to_have_text('Play')
    print(f'{name}: the route map ok')


def weak_words(page):
    """The colours change slowly, and slower still on a busy machine. Words are weak if they still are after 8 seconds."""
    for _ in range(40):
        weak = page.evaluate(CONTRAST)
        if not weak:
            break
        page.wait_for_timeout(200)
    return weak


def night(page, name):
    """The switch turns the whole page dark, the choice stays, and the words can still be read."""
    page.evaluate('scrollTo(0, 0)')
    page.wait_for_timeout(500)
    page.locator('#light').click()
    page.wait_for_timeout(1200)
    page.screenshot(path=f'{here}/pictures/{name}-night-top.png')
    assert page.evaluate("document.documentElement.classList.contains('night') && localStorage.light === 'night'")
    weak = weak_words(page)
    assert not weak, f'{name}: hard to read at night: {weak}'
    for part in ('#why', '#devices', '.route', '#yours', '#proof', '.last'):
        page.evaluate(f"scrollTo(0, document.querySelector('{part}').getBoundingClientRect().top + scrollY - 40)")
        page.wait_for_timeout(1200)
        page.screenshot(path=f"{here}/pictures/{name}-night-{part.strip('#.')}.png")
    assert page.evaluate("document.querySelector('.last .plate').currentSrc.endsWith('end-n.webp')")
    page.evaluate('scrollTo(0, 0)')
    page.wait_for_timeout(500)
    page.locator('#light').click()
    assert page.evaluate("!document.documentElement.classList.contains('night') && document.querySelector('.last .plate').getAttribute('src') === 'img/end.webp'")
    page.wait_for_timeout(900)
    weak = weak_words(page)
    assert not weak, f'{name}: hard to read by day: {weak}'
    print(f'{name}: day and night ok')


def yours(page, name):
    """A demo account: people have to say yes, made-up facts are marked, one wrong number hurts nobody else."""
    page.locator('#yours').scroll_into_view_if_needed()
    page.locator('#myname').fill('www.bad.example')
    page.locator('#door button').click()
    expect(page.locator('#door .says-so')).to_contain_text('30 letters')
    page.locator('#myname').fill('Test Person')
    page.locator('#door button').click()
    page.locator('#three').click()
    tag = lambda who: page.locator('.tag', has_text=who)
    expect(page.locator('.tag')).to_have_count(3)
    expect(tag('Dara')).to_have_attribute('data-a', 'YES')
    expect(tag('Aoife').locator('.bubble')).to_contain_text('Test Person would like to send you messages')
    for who in ('Aoife', 'Ravi'):
        tag(who).get_by_role('button', name='Yes', exact=True).click()
        expect(tag(who).locator('.stamp')).to_have_text('Said yes')
    page.locator('#ghost').click()
    expect(page.locator('.unsure mark')).to_have_text('18:00')
    expect(page.locator('#gone')).to_be_disabled()
    page.screenshot(path=f'{here}/pictures/{name}-yours-draft.png')
    page.get_by_role('button', name='Take it out').click()
    expect(page.locator('#mine')).to_have_value('Training is cancelled tonight.')
    page.locator('#gone').click()
    expect(page.locator('#sum')).to_contain_text("2 have it, 1 doesn't", timeout=40000)
    expect(page.locator('.went li', has_text='Dara')).to_contain_text("doesn't exist")
    expect(tag('Dara').locator('.stamp')).to_have_text('Gone', timeout=10000)
    page.screenshot(path=f'{here}/pictures/{name}-yours-sent.png')
    tag('Aoife').get_by_role('button', name='Press their stop link').click()
    expect(tag('Aoife').locator('.stamp')).to_have_text('Said no')
    expect(page.locator('#gone')).to_have_text('Send to Ravi')
    page.locator('#who').fill('Aoife')
    page.locator('#where').fill('aoife@example.com')
    page.get_by_role('button', name='Ask them').click()
    expect(page.locator('#crew > .says-so')).to_contain_text('They said no')
    page.locator('#mine').fill('a' * 111)
    expect(page.locator('.room')).to_contain_text('111 of 110')
    if page.evaluate('!!Gate.mine.book.simulated'):
        page.locator('#cutsms').click()
        page.locator('#mine').fill('The gym is closed.')
        page.locator('#gone').click()
        expect(page.locator('.went .st')).to_contain_text('waiting', timeout=10000)
        finish(page, 'Gate.mine.book.svc')
        page.evaluate('Gate.mine.book.tick(50).then(Gate.mine.draw)')
        expect(page.locator('#retry')).to_be_visible(timeout=10000)
        page.locator('#cutsms').click()
        page.locator('#retry').click()
        expect(page.locator('#sum')).to_have_text('It arrived.', timeout=20000)
    calls = page.evaluate("Gate.mine.book.calls.map(c => c.method + ' ' + c.path)")
    assert 'POST /my/messages' in calls and 'POST /my/drafts' in calls, calls
    print(f"{name}: the demo account ok, {'in the browser' if page.evaluate('!!Gate.mine.book.simulated') else 'on the real server'}")


def walk(page, name):
    """The nine stops of the guided walk, with the keys on a laptop."""
    page.evaluate('scrollTo(0, 0)')
    page.wait_for_timeout(500)
    page.locator('#walk').click()
    seen = set()
    for i in range(9):
        expect(page.locator('#tour b')).to_contain_text(f'{i + 1} of 9')
        page.wait_for_timeout(2600)
        seen.add(page.evaluate('Math.round(scrollY / 100)'))
        page.screenshot(path=f'{here}/pictures/{name}-walk-{i + 1}.png')
        if name == 'laptop':
            page.keyboard.press('ArrowRight')
        else:
            page.locator('#tour [data-go="1"]').click()
    expect(page.locator('#tour')).to_be_hidden()
    assert len(seen) == 9, f'{name}: some stops of the walk are the same place: {seen}'
    print(f'{name}: the guided walk ok')


def devices(page, name):
    page.evaluate("scrollTo(0, document.querySelector('#devices').offsetTop)")
    now, send = page.locator('#now'), page.locator('#send')
    page.locator('#to').fill('nonsense')
    send.click()
    expect(now).to_contain_text("doesn't look like an email address")
    page.locator('#to').fill('sam@example.com')
    for tab, c in (('Computer', 'EMAIL'), ('Phone', 'SMS'), ('Tablet', 'PUSH')):
        page.get_by_role('button', name=tab, exact=True).click()
        page.locator('#words').fill(f'Test for the {tab}')
        send.click()
        expect(page.locator(f'.scr[data-c={c}] .msg')).to_contain_text(f'Test for the {tab}')
        expect(now).to_contain_text('Arrived after')
        page.wait_for_timeout(900)
        page.screenshot(path=f'{here}/pictures/{name}-device-{c}.png')
    page.locator('#cut').click()
    send.click()
    expect(now).to_contain_text('Try 2 of 4')
    expect(now).to_contain_text('kept safe', timeout=40000)
    page.locator('#cut').click()
    expect(now).to_contain_text('Arrived after', timeout=20000)
    page.locator('#all').click()
    expect(page.locator('.scr .msg')).to_have_count(7, timeout=15000)
    print(f'{name}: the three devices ok')


def hall(page, name):
    top, vh = page.evaluate("[document.querySelector('#floor').offsetTop, innerHeight]")
    for i in range(9):
        page.evaluate(f'scrollTo(0, {top} + {vh} * {i * .9 + .3})')
        until(page, f'Gate.hall.step === {i}')
        expect(page.locator('.steps-text article.on')).to_have_count(1)
        page.wait_for_timeout(3500)
        page.screenshot(path=f'{here}/pictures/{name}-hall-{i}.png')
    line = page.locator('#floor-line')
    page.locator('#panel2 [data-do=EMAIL]').click()
    page.locator('#twenty').click()
    page.wait_for_timeout(4000)
    page.screenshot(path=f'{here}/pictures/{name}-hall-failing.png')
    finish(page, 'Gate.hall.svc')
    expect(page.locator('#cage')).to_be_visible()
    page.locator('#panel2 [data-do=EMAIL]').click()
    page.locator('#cage').click()
    expect(line).to_contain_text('go round again')
    for k in ('KAFKA', 'KAFKA', 'SMS', 'SMS', 'PUSH', 'PUSH', 'SERVER'):
        page.locator(f'#panel2 [data-do={k}]').click()
        page.wait_for_timeout(300)
    finish(page, 'Gate.hall.svc')
    assert page.evaluate("Gate.hall.svc.messages.every(m => m.status === 'SENT' || m.status === 'DLQ')")
    print(f'{name}: the hall ok')


with sync_playwright() as p:
    browser = p.chromium.launch(args=['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'])
    for name, size, phone in (('laptop', (1280, 800), False), ('phone', (390, 844), True)):
        page = browser.new_context(viewport={'width': size[0], 'height': size[1]}, is_mobile=phone, has_touch=phone).new_page()
        errors = []
        page.on('pageerror', lambda e: errors.append(str(e)))
        page.on('console', lambda m: errors.append(m.text + ' ' + m.location.get('url', '')) if m.type == 'error' and not re.search(r'/(service|my/|login)', m.location.get('url', '')) else None)
        refused = []  # what the real server said no to
        page.on('response', lambda r: refused.append(f'{r.status} {urlparse(r.url).path}') if r.status >= 400 and '/service' not in r.url else None)
        page.goto(url)
        page.evaluate("document.documentElement.style.scrollBehavior = 'auto'")
        flight(page, name)
        glide(page, name)
        uncovered(page, name)
        page.evaluate("scrollTo(0, document.querySelector('#cabin').offsetTop)")
        until(page, "document.querySelector('#stage').dataset.at === 'cabin'")
        cabin(page, name)
        boards(page, name)
        devices(page, name)
        route(page, name)
        hall(page, name)
        yours(page, name)
        walk(page, name)
        night(page, name)
        page.evaluate('scrollTo(0, 1e6)')
        page.wait_for_timeout(1500)
        page.screenshot(path=f'{here}/pictures/{name}-end.png')
        page.screenshot(path=f'{here}/pictures/{name}-whole.jpg', full_page=True, type='jpeg', quality=60)
        assert page.evaluate('document.documentElement.scrollWidth <= innerWidth'), f'{name}: the page is wider than the screen'
        small = page.evaluate("[...document.querySelectorAll('button, a')].filter(e => e.offsetParent && e.getClientRects().length && (e.offsetHeight < 43) && !e.closest('p:not(.go), figcaption')).map(e => e.textContent.trim() + ' ' + e.offsetHeight)")
        assert not small, f'{name}: too small to tap: {small}'
        assert not errors, errors
        # Not signed in yet, a web address as a name, and writing again to somebody who said no. The test does these on purpose.
        assert refused in ([], ['401 /my/account', '400 /login/demo', '400 /my/receivers']), refused
    browser.close()
if server:
    server.kill()
print('ALL GOOD')
