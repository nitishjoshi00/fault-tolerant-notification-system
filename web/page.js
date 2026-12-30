/* Ties the page together: scrolling, the 180 passengers, the switches and the small texts. */
(() => {
  const { Service, cabin, hall, CHANNELS } = window.Gate, $ = (s, r = document) => r.querySelector(s), $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const calm = matchMedia('(prefers-reduced-motion:reduce)').matches, clamp = (x, a = 0, b = 1) => Math.min(b, Math.max(a, x)), text = (e, t) => { if (e.textContent !== t) e.textContent = t; };
  const el = (tag, cls, t) => { const e = document.createElement(tag); if (cls) e.className = cls; if (t != null) e.textContent = t; return e; };
  const NAME = { EMAIL: 'email', SMS: 'text', PUSH: 'push' }, COMPANY = { EMAIL: 'email company', SMS: 'text company', PUSH: 'push company' }, HUE = { EMAIL: '#1f6f9e', SMS: '#b9470f', PUSH: '#6d5a35' };

  /* ---------- 180 passengers: in every row three have the app, two get an email and one gets a text ---------- */
  const svc = new Service(), stage = $('#stage'), news = $('#news'), tellB = $('#tell'), backB = $('#back'); let roll = 22; const rnd = () => (roll = (roll * 16807) % 2147483647) / 2147483647;
  const mixed = a => { for (let i = a.length - 1; i > 0; i--) { const j = Math.floor(rnd() * (i + 1)); [a[i], a[j]] = [a[j], a[i]]; } return a; };
  const people = []; for (let r = 0; r < 30; r++) mixed(['PUSH', 'PUSH', 'PUSH', 'EMAIL', 'EMAIL', 'SMS']).forEach(c => people.push({ seat: people.length, channel: c, m: null }));
  let started = 0, told = false, shown = -1;
  const say = t => text(news, t);
  const post = p => svc.send({ channel: p.channel, to: 'seat ' + p.seat, text: 'Your gate changed. Please go to gate 22.', seat: p.seat, key: 'run' + started + '-' + p.seat });
  const tell = () => {
    if (told) { const { kafka } = svc, up = svc.channels.SMS.up; svc.reset(); svc.flipKafka(kafka); svc.flip('SMS', up); cabin.clear(); people.forEach(p => p.m = null); } started++; told = true; trouble = !svc.kafka || !svc.channels.SMS.up; for (const p of mixed([...people])) p.m = post(p); finished = false;
    say(!svc.kafka ? 'All 180 are saved. Nothing goes out while Kafka is off.' : !svc.channels.SMS.up ? 'On their way. The text company is still off, so watch the texts.' : 'All 180 are saved and on their way.');
  };
  let finished = false, trouble = false, open = {};
  const count = () => { const n = { EMAIL: 0, SMS: 0, PUSH: 0, all: 0, dead: 0, never: 0 }; for (const p of people) if (p.m) { if (p.m.status === 'SENT') { n[p.channel]++; n.all++; } if (p.m.status === 'DLQ') { n.dead++; if (p.m.never) n.never++; } } return n; };

  const DO = {
    company: (s, c, tellIt) => { const up = !s.channels[c].up; s.flip(c, up); const dead = s.messages.filter(m => m.channel === c && m.at === 'dlq' && !m.never).length; tellIt(up ? (dead ? `The ${COMPANY[c]} is back. ${dead} ${dead > 1 ? 'messages are' : 'message is'} waiting for you to send ${dead > 1 ? 'them' : 'it'} again.` : `The ${COMPANY[c]} is back.`) : s.messages.some(m => m.channel === c && m.at !== 'done' && m.at !== 'dlq') ? `The ${COMPANY[c]} doesn't answer. Each message gets four tries, after 2, 4 and 8 seconds.` : `The ${COMPANY[c]} is off. Now send something and watch.`); },
    kafka: (s, tellIt) => { const up = !s.kafka; s.flipKafka(up); tellIt(up ? 'Kafka is back, and the waiting messages go out.' : 'Kafka is off. Messages are still saved in PostgreSQL and wait there.'); },
    server: (s, tellIt) => { if (!s.server) return; s.pull(); const hands = s.messages.filter(m => m.at === 'orphan').length; tellIt(`The server died${hands ? ` with ${hands} ${hands > 1 ? 'messages' : 'message'} in its hands` : ''}. It restarts in 6 seconds. In real life Kafka needs 45 to notice.`); }
  };
  const panel = (root, s, tellIt) => {
    root.addEventListener('click', e => {
      const b = e.target.closest('.key'); if (!b) return; const k = b.dataset.do; if (s === svc) trouble = true;
      if (CHANNELS.includes(k)) DO.company(s, k, tellIt); if (k === 'KAFKA') DO.kafka(s, tellIt); if (k === 'SERVER') DO.server(s, tellIt);
      if (k === 'TWICE') { if (!told) tell(); people.forEach(p => { const had = p.m; if (had && !had.never) post(p); }); tellIt('The airline sent all 180 again by mistake. Each has a key, so nobody gets a second message.'); b.classList.add('lit'); setTimeout(() => b.classList.remove('lit'), 1400); }
      if (k === 'WRONG') { if (!told) tell(); const list = people.filter(p => p.channel === 'SMS' && !p.m.never); if (!list.length) return; const p = list[Math.floor(rnd() * list.length)]; const old = p.m; if (old.at !== 'done' && old.at !== 'dlq') svc.messages.splice(svc.messages.indexOf(old), 1); for (const c of CHANNELS) { const i = svc.channels[c].busy.indexOf(old); if (i >= 0) svc.channels[c].busy.splice(i, 1); } cabin.set(p.seat, 'PENDING'); p.m = svc.send({ channel: 'SMS', to: 'seat ' + p.seat, text: 'x', seat: p.seat, never: true }); finished = false; tellIt(`${cabin.name(p.seat)} gave a number that doesn't exist. Trying again can't help, so it goes straight on the list for the staff.`); b.classList.add('lit'); setTimeout(() => b.classList.remove('lit'), 1400); }
      keys();
    });
    return () => $$('.key', root).forEach(b => { const k = b.dataset.do, on = CHANNELS.includes(k) ? s.channels[k].up : k === 'KAFKA' ? s.kafka : k === 'SERVER' ? s.server : null; if (on !== null) b.setAttribute('aria-pressed', on); });
  };
  const line2 = $('#floor-line'), keyA = panel($('#panel'), svc, say), keyB = panel($('#panel2'), hall.svc, t => text(line2, t)), keys = () => { keyA(); keyB(); };

  tellB.addEventListener('click', () => { closeTicket(); tell(); hud(); });
  backB.addEventListener('click', () => { const n = svc.putBack(); finished = false; say(svc.channels.SMS.up ? `${n} going round again.` : `${n} going round again, but the text company is still off.`); hud(); });

  const hud = () => {
    const n = count(); if (n.all !== shown) { shown = n.all; text($('#know'), String(n.all)); } text($('#n-PUSH'), `${n.PUSH} / 90`); text($('#n-EMAIL'), `${n.EMAIL} / 60`); text($('#n-SMS'), `${n.SMS} / 30`);
    const waiting = n.dead - n.never; backB.hidden = !waiting; if (waiting) text(backB, waiting > 1 ? `Send the ${waiting} again` : 'Send that one again'); const busy = told && !svc.idle; text(tellB, !told ? 'Tell all 180' : busy ? 'Telling them' : 'Start again'); tellB.disabled = busy; tellB.classList.toggle('hot', !waiting);
    if (told && svc.idle && !finished) { finished = true; if (n.all === 180) cabin.cheer(); const last = Math.max(...svc.messages.map(m => m.since - m.created)) / 1000; say(n.all === 180 ? (trouble ? 'Everybody knows. It took longer, but nobody was forgotten.' : `Everybody knows after ${last.toFixed(0)} seconds. Texts are the slowest, because the text company takes one a second.`) : waiting ? `${n.all} know. ${waiting > 1 ? waiting + " didn't get through and wait on the list, with the reason. None of them is lost." : "1 didn't get through and waits on the list, with the reason. Nothing is lost."}` : `${n.all} know. ${n.never > 1 ? n.never + ' numbers don\'t exist, so somebody at the gate has' : 'One number doesn\'t exist, so somebody at the gate has'} to look for ${n.never > 1 ? 'them' : 'that person'}.`); }
    const b = svc.channels.SMS.breaker.state; if (b !== open.SMS) { if (b === 'OPEN') say('Half of the last calls failed, so the breaker opens. For 5 seconds nobody calls the text company.'); open.SMS = b; }
    keyA(); if (picked >= 0) fill();
    const e = $('#bye'); text(e, !told ? 'The gate is closed.' : n.all === 180 ? 'All 180 made it.' : `${n.all} made it.\n${180 - n.all} didn't hear in time.`);
  };
  let before = performance.now();
  setInterval(() => {
    const now = performance.now(), dt = Math.min(1000, now - before); before = now; if (!told) return; svc.tick(dt);
    for (const e of svc.drain()) { if (!e.m || e.m.seat == null || people[e.m.seat].m && people[e.m.seat].m !== e.m) continue; const s = e.m.seat; if (e.type === 'claimed') cabin.spark(s, e.m.channel, e.m.ends - svc.now); if (e.type === 'sent') cabin.set(s, 'SENT'); if (e.type === 'failed') cabin.set(s, 'RETRYING'); if (e.type === 'dead') cabin.set(s, 'DLQ'); if (e.type === 'requeued') cabin.set(s, 'PENDING'); }
    hud();
  }, 50);

  /* ---------- the ticket of one passenger ---------- */
  const ticket = $('#ticket'); let picked = -1;
  const STATUS = { PENDING: 'is waiting for', PROCESSING: 'is getting', RETRYING: 'is still waiting for', SENT: 'got', DLQ: 'didn\'t get' }, A = { EMAIL: 'an email', SMS: 'a text', PUSH: 'a push message' };
  const fill = () => {
    const p = people[picked], m = p.m; text($('.seat', ticket), cabin.name(picked)); ticket.style.setProperty('--c', m && m.status === 'DLQ' ? '#c22d0c' : HUE[p.channel]); text($('.who', ticket), m ? `${STATUS[m.status]} ${A[p.channel]}.` : `Will get ${A[p.channel]}.`);
    const rows = m ? [[m.created, 'saved'], ...m.tries.map(t => [t.t, t.what.toLowerCase()])] : [], ol = $('ol', ticket), key = rows.length + ':' + (m && m.id); if (ol.dataset.k !== key) { ol.dataset.k = key; ol.replaceChildren(...rows.map(([t, w]) => el('li', '', `${((t - m.created) / 1000).toFixed(1).padStart(4)} s  ${w}`))); }
  };
  const openTicket = i => { picked = i; cabin.pick(i); fill(); ticket.hidden = false; const [x, y] = cabin.spot(i), w = ticket.offsetWidth, h = ticket.offsetHeight, W = stage.clientWidth, H = stage.clientHeight; ticket.style.transform = `translate(${clamp(W < 760 ? (x > W / 2 ? 18 : W - w - 18) : x - w / 2, 18, W - w - 18)}px,${clamp(W < 760 ? y + 26 : y > H / 2 ? y - h - 46 : y + 46, 70, H - h - (W < 760 ? 190 : 20))}px)`; };
  const closeTicket = () => { picked = -1; cabin.pick(-1); ticket.hidden = true; };
  $('.x', ticket).addEventListener('click', closeTicket); addEventListener('keydown', e => { if (e.key === 'Escape') closeTicket(); });
  stage.addEventListener('click', e => { if (stage.dataset.at !== 'cabin' || e.target.closest('button,a,fieldset,.ticket')) return; const r = stage.getBoundingClientRect(), i = cabin.seatAt(e.clientX - r.left, e.clientY - r.top); i === null || i === picked ? closeTicket() : openTicket(i); });
  if (matchMedia('(hover:hover)').matches) stage.addEventListener('pointermove', e => { if (stage.dataset.at !== 'cabin' || picked >= 0) return; const r = stage.getBoundingClientRect(), i = e.target.closest('button,a,fieldset,.ticket') ? null : cabin.seatAt(e.clientX - r.left, e.clientY - r.top); cabin.pick(i === null ? -1 : i); stage.style.cursor = i === null ? '' : 'pointer'; });

  /* ---------- the switches under the floor ---------- */
  const cage = $('#cage'); $('#twenty').addEventListener('click', () => { for (let i = 0; i < 20; i++) hall.one(); text(line2, hall.svc.kafka ? '20 more, a mix of all three.' : '20 more. They are saved, and wait at the shelves until Kafka is back.'); });
  cage.addEventListener('click', () => { hall.svc.messages.forEach(m => { m.never = false; }); const n = hall.svc.putBack(); text(line2, `${n} go round again, with four new tries each.`); });
  hall.changed = () => { keyB(); const n = hall.svc.messages.filter(m => m.at === 'dlq').length; cage.hidden = !n; for (const e of hall.events) { if (e.type === 'dead' && hall.step === 8) text(line2, `${e.m.seat} failed ${e.m.fails > 1 ? e.m.fails + ' times' : 'for good'} and goes in the cage.`); if (e.type === 'restart') text(line2, 'The server is back and carries on where it stopped.'); } };

  /* ---------- scrolling ---------- */
  const top = $('#top'), floor = $('#floor'), end = $('.last'), head = $('.top'), plain = $$('#why,#plan,#yours,#proof,#real'), says = $$('.say'), arts = $$('.steps-text article'), rail = $('.rail'); arts.forEach(() => rail.append(el('li'))); const dots = [...rail.children], light = $$('#why,#devices,#plan,#proof');
  const HOLD = 1.25, STEP = .9; let barNow = '', vh = 1, last = 0, stepNow = -1, wait = 0, q = 0, qWant = 0, going = null;
  const measure = () => { vh = stage.clientHeight; };
  const phase = p => { const at = p < .1 ? 'gate' : p < .985 ? 'fly' : 'cabin'; if (stage.dataset.at !== at) { stage.dataset.at = at; if (at !== 'cabin') { closeTicket(); stage.style.cursor = ''; } } stage.style.setProperty('--p', p.toFixed(4)); for (const s of says) { const a = +s.dataset.from, b = +s.dataset.to, on = clamp((p - a) / .07) * clamp((b - p) / .07); s.style.setProperty('--on', on.toFixed(3)); s.style.setProperty('--way', p < (a + b) / 2 ? 1 : -1); } };
  cabin.moved = phase; const colours = new Map(), colour = s => { if (!colours.has(s)) colours.set(s, getComputedStyle(s).backgroundColor); return colours.get(s); };
  const scroll = () => {
    const y = scrollY, r = floor.getBoundingClientRect(), flight = top.offsetHeight - vh * (1 + HOLD); cabin.go(clamp(y / flight)); 
    if (r.top < vh && r.bottom > 0) { const i = clamp(Math.floor((-r.top + vh * .12) / (vh * STEP)), 0, arts.length - 1); if (i !== stepNow) { stepNow = i; arts.forEach((a, j) => a.classList.toggle('on', j === i)); dots.forEach((d, j) => d.classList.toggle('on', j === i)); clearTimeout(wait); wait = setTimeout(() => hall.enter(i), calm ? 0 : 140); } }
    const e = end.getBoundingClientRect(); qWant = clamp((vh - e.top) / Math.max(1, Math.min(vh * 1.05, e.height))); if (!calm && !flying && qWant !== q) flying = requestAnimationFrame(fly);
    const under = plain.find(s => { const b = s.getBoundingClientRect(); return b.top < 34 && b.bottom > 34; }), bar = under ? colour(under) : 'transparent'; if (bar !== barNow) { barNow = bar; head.style.setProperty('--bar', bar); }
    head.classList.toggle('dark', !window.Gate.light.night && light.some(s => { const b = s.getBoundingClientRect(); return b.top < 34 && b.bottom > 34; })); if (Math.abs(y - last) > 6) { head.classList.toggle('away', y > last && y > vh * .5 && !going); last = y; }
  };
  let flying = 0, flew = 0; const fly = now => { const dt = Math.min(60, now - (flying && flew || now - 16.7)); flew = now; q += (qWant - q) * (1 - Math.exp(-dt / 177)); if (Math.abs(qWant - q) < .0004) q = qWant; end.style.setProperty('--q', q.toFixed(4)); flying = q === qWant ? flew = 0 : requestAnimationFrame(fly); }; if (calm) end.style.setProperty('--q', '.6');
  addEventListener('scroll', scroll, { passive: true }); window.Gate.light.listen(() => { const again = () => { colours.clear(); barNow = ''; scroll(); }; again(); setTimeout(again, 700); }); addEventListener('resize', () => { measure(); scroll(); }); measure(); phase(0); scroll();

  /** "Tell the passengers": a slow flight up to the cabin, then the messages start. Any touch or key stops the ride. */
  const ride = (to, ms, done) => { const from = scrollY, t0 = performance.now(); going = {}; const me = going, stop = () => { if (going === me) going = null; }; for (const t of ['wheel', 'touchstart', 'keydown']) addEventListener(t, stop, { once: true, passive: true }); document.documentElement.style.scrollBehavior = 'auto'; const go = now => { if (going !== me) { document.documentElement.style.scrollBehavior = ''; return; } const t = clamp((now - t0) / ms), e = t < .5 ? 4 * t * t * t : 1 - (-2 * t + 2) ** 3 / 2; scrollTo(0, from + (to - from) * e); if (t < 1) return requestAnimationFrame(go); going = null; document.documentElement.style.scrollBehavior = ''; done && done(); }; requestAnimationFrame(go); };
  $('#start').addEventListener('click', e => { e.preventDefault(); const to = top.offsetTop + $('#cabin').offsetTop; const begin = () => { history.replaceState(null, '', '#cabin'); if (!told) setTimeout(() => { if (!told) { tell(); hud(); } }, calm ? 0 : 500); }; if (calm) { scrollTo(0, to); begin(); } else ride(to, 3600, begin); });
  const seen = new IntersectionObserver(list => list.forEach(e => { if (e.isIntersecting) { e.target.classList.add('in'); seen.unobserve(e.target); } }), { threshold: .25 }); seen.observe($('.runs')); seen.observe($('.pin'));
  /* A free host may put its badge in the corner. Then everything at the bottom edge moves up a little, so that it covers no button. */
  const badge = () => document.documentElement.style.setProperty('--low', document.querySelector('body > iframe') ? '56px' : '0px'); badge(); new MutationObserver(badge).observe(document.body, { childList: true });
  window.Gate.page = { svc, tell, people, count, ride, openTicket };
})();
