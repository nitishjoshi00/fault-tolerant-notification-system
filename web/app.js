/* Puts it together: the tickets on the wall, the story while you scroll, and your shift at the end. */
(() => {
  const { Kitchen, HttpKitchen, Stage, CHANNELS, OVEN_X, problem } = window.Pizza;
  const $ = (s, r = document) => r.querySelector(s), $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const api = $('meta[name=api]').content, still = matchMedia('(prefers-reduced-motion:reduce)').matches;
  const root = document.documentElement, room = $('.room'), wall = $('#tickets'), NAME = { EMAIL: 'Email', SMS: 'Text', PUSH: 'Push' };
  const story = new Kitchen(), own = api ? new HttpKitchen(api) : new Kitchen(); let k = story; own.count = 500;
  const stage = new Stage($('#life'), k);
  const el = (tag, cls, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; };

  /* ---------- size: the picture is wider than a phone, so the camera moves ---------- */
  let W, S, TRAY, pan = 0;
  const size = () => { W = root.clientWidth; const H = innerHeight, phone = W <= 760; TRAY = phone ? 72 : 84; S = Math.round(phone ? Math.max(W / .50, Math.min(W / .47, (H - TRAY - 300) * 2)) : Math.max(W, Math.min(1900, (H - TRAY) * 1.35))); root.style.setProperty('--S', S + 'px'); aim(focus); stage.fit(); };
  let focus = .477; const aim = x => { focus = x; const free = Math.max(0, (S - W) / 2); pan = Math.max(-free, Math.min(free, (.5 - x) * S)); room.style.setProperty('--pan', pan + 'px'); };

  /* ---------- tickets ---------- */
  const nodes = new Map(); let cleared = 0;
  const label = o => o.status === 'RETRYING' && o.at === 'hook' ? `in ${Math.max(0, Math.ceil((o.next - k.now) / 1000))}s` : o.status === 'RETRYING' ? 'again' : o.at === 'spike' ? 'saved' : o.status === 'PENDING' ? 'waiting' : { PROCESSING: 'mine!', SENT: 'sent', DLQ: 'tray' }[o.status];
  const short = o => o.channel === 'EMAIL' ? String(o.to).split('@')[0] : o.channel === 'SMS' ? '..' + String(o.to).slice(-3) : 'browser';
  const layTickets = () => {
    const w = Math.max(54, Math.min(92, S * .068)), lanes = {}, seen = new Set(); let tray = 0;
    const visible = (W / S), left = .5 - pan / S - visible / 2, right = left + visible;
    const list = k.orders.slice(-60);
    const count = (at, c) => list.filter(o => o.at === at && (!c || o.channel === c) && !(at === 'gone')).length;
    for (const o of list) {
      if (o.at === 'gone' && k.now - o.since > 1100) continue; seen.add(o.id);
      let n = nodes.get(o.id); const fresh = !n;
      if (!n) { n = el('div', 't'); n.append(el('b', '', '#' + String(o.id).slice(0, 4)), el('i', '', short(o)), el('em')); wall.append(n); nodes.set(o.id, n); }
      const key = o.at + o.channel, i = lanes[key] = (lanes[key] ?? -1) + 1, cx = OVEN_X[o.channel]; let x, y, z = 10 + i, s = 1, r = ((o.id % 5) || 0) * 1.1 - 2.2;
      if (o.at === 'spike') { x = Math.max(left + w / S * .7, .17); y = .30 - i * .006; r += i * 3; }
      else if (o.at === 'rail') { const m = count('rail', o.channel), room_ = Math.min(.045, .115 / Math.max(1, m)); x = cx + (Math.min(i, 9) - (Math.min(m, 10) - 1) / 2) * room_; y = .196; r *= .5; z = 30 - i; }
      else if (o.at === 'hook') { const m = count('hook', o.channel), g = Math.min(.05, .11 / Math.max(1, m)); x = cx + (Math.min(i, 9) - (Math.min(m, 10) - 1) / 2) * g; y = .262; z = 40 + i; s = .94; }
      else if (o.at === 'oven') { x = cx + .040; y = .318; z = 60; r = 5; s = .86; }
      else if (o.at === 'gone') { x = Math.min(right + w / S, .905); y = .34; s = .7; r = 14; z = 70; }
      else { const phone = W <= 760, start = phone && k === own ? $('#back').getBoundingClientRect().right + 8 || 230 : Math.max(W * .04, 16) + (phone ? 118 : 330), free = (phone ? W - 10 : W * .72) - start - w * .72, step = Math.min(w * .62, free / Math.max(1, count('tray') - 1)); x = left + (start + tray++ * step + w * .36) / S; y = .5 + 12 / S; s = .72; z = 50 + tray; r *= 1.6; }
      const px = x * S - w / 2, py = y * S;
      if (fresh && !still) { n.style.transition = 'none'; n.style.transform = `translate(${px}px,${py - 40}px) scale(.6)`; n.style.opacity = 0; n.offsetWidth; n.style.transition = ''; }
      n.style.transform = `translate(${px.toFixed(1)}px,${py.toFixed(1)}px) rotate(${r.toFixed(1)}deg) scale(${s})`; n.style.zIndex = z; n.style.opacity = o.at === 'gone' && k.now - o.since > 650 ? 0 : 1;
      const cls = 't' + (o.at === 'hook' ? ' wait' : o.at === 'gone' ? ' gone' : o.at === 'tray' ? ' lost' : o.at === 'oven' ? ' mine' : ''); if (n.className !== cls) n.className = cls;
      const txt = label(o); if (n.lastChild.textContent !== txt) n.lastChild.textContent = txt;
    }
    for (const [id, n] of nodes) if (!seen.has(id)) { n.remove(); nodes.delete(id); }
  };

  /* ---------- the story ---------- */
  const PEOPLE = [['EMAIL', 'priya@example.com'], ['SMS', '+353870000114'], ['PUSH', 'browser'], ['EMAIL', 'sean@example.com'], ['SMS', '+353870000276'], ['PUSH', 'browser'], ['EMAIL', 'marta@example.com'], ['SMS', '+353870000351'], ['EMAIL', 'tom@example.com'], ['PUSH', 'browser'], ['SMS', '+353870000498'], ['EMAIL', 'aoife@example.com']];
  let next = 0, timers = [], beat = -1; const order = c => { let p; do p = PEOPLE[next++ % PEOPLE.length]; while (c && p[0] !== c); return story.send({ channel: p[0], to: p[1] }); };
  const later = (ms, f) => timers.push({ at: story.now + ms, f }), every = (ms, f, n = 1e9) => { const go = i => { if (i < n) { f(i); later(ms, () => go(i + 1)); } }; go(0); };
  const fill = (n, c) => { for (let i = 0; i < n; i++) { const o = order(c); o.at = 'rail'; o.since = -1e4; } };
  const BEATS = [
    { x: .477, run() { fill(3); every(1300, () => order()); later(2600, () => { story.flip('EMAIL', false); }); later(21000, () => { story.flip('EMAIL', true); story.putBack(); }); } },
    { x: .2, run() { stage.phone = true; every(2100, () => order()); } },
    { x: .477, run() { fill(2, 'SMS'); every(900, i => order(['EMAIL', 'SMS', 'PUSH', 'SMS'][i % 4])); } },
    { x: .40, run() { const go = () => { const o = order('EMAIL'); o.at = 'rail'; stage.second = 'EMAIL'; stage.feel('EMAIL', 'mine', .8); later(1300, () => { stage.second = null; }); later(3600, go); }; later(250, go); } },
    { x: .477, run() { fill(1, 'EMAIL'); later(500, () => story.flip('EMAIL', false)); every(1700, i => order(['SMS', 'PUSH'][i % 2])); later(2600, () => order('EMAIL')); } },
    { x: .42, run() { story.flip('EMAIL', false); for (let i = 0; i < 3; i++) { const o = order('EMAIL'); Object.assign(o, { status: i ? 'DLQ' : 'RETRYING', at: i ? 'tray' : 'hook', fails: i ? 4 : 3, next: story.now + 1800, since: story.now }); } every(1900, i => order(['PUSH', 'SMS'][i % 2])); later(5200, () => order('EMAIL')); } },
    { x: .477, run() { story.flip('EMAIL', false); story.ovens.EMAIL.changed = -1e9; for (let i = 0; i < 5; i++) { const o = order('EMAIL'); Object.assign(o, { status: 'DLQ', at: 'tray', fails: 4 }); } later(900, () => story.flip('EMAIL', true)); later(1900, () => story.putBack()); later(5000, () => aim(.72)); every(2300, i => order(['SMS', 'PUSH'][i % 2])); } }
  ];
  const beats = $$('.beat'), clock = $('.clock'); $('.ticks').innerHTML = [...Array(12)].map((_, i) => `<path transform="rotate(${i * 30})" d="M0-38V-${i % 3 ? 34 : 30}"/>`).join('');
  const setClock = s => { const [h, m] = s.split(':').map(Number); $('.h', clock).style.transform = `rotate(${(h % 12) * 30 + m / 2}deg)`; $('.m', clock).style.transform = `rotate(${m * 6 + (h - 19) * 360}deg)`; $('span', clock).textContent = s; };
  const show = i => {
    if (i === beat) return; beat = i; beats.forEach((b, n) => b.classList.toggle('on', n === i)); const mine = i === beats.length - 1; root.classList.toggle('shift', mine);
    timers = []; stage.phone = false; stage.second = null; stage.mood = {}; stage.bits = []; nodes.forEach(n => n.remove()); nodes.clear();
    if (mine) { k = own; aim(.477); } else { k = story; story.reset(); aim(BEATS[i].x); setClock(beats[i].dataset.time); BEATS[i].run(); }
    stage.k = k; ovensSeen = ''; };
  const night = $('#night'); const onScroll = () => { const step = innerHeight * 1.08, y = -night.getBoundingClientRect().top; show(Math.max(0, Math.min(beats.length - 1, Math.floor(y / step + .35)))); };
  addEventListener('scroll', onScroll, { passive: true });
  const jump = e => { const a = e.target.closest('a[href="#shift"]'); if (!a) return; e.preventDefault(); goShift(); }; const goShift = () => scrollTo({ top: night.offsetTop + innerHeight * 1.08 * (beats.length - 1) + 4, behavior: still ? 'auto' : 'smooth' });
  document.addEventListener('click', jump);

  /* ---------- your shift ---------- */
  const form = $('#order'), to = $('#to'), note = $('#note'), kept = { EMAIL: '', SMS: '', PUSH: '' }; let channel = 'EMAIL', last = null, lastKey = null, noteAt = 0;
  const HINT = own.simulated ? 'This preview runs in your browser. Nothing is really sent.' : 'You get a real message. Three a day at most.';
  const tell = (t, bad) => { note.textContent = t; note.classList.toggle('bad', !!bad); noteAt = performance.now(); };
  const setChannel = c => { kept[channel] = to.value; channel = c; $('#to-label').textContent = { EMAIL: 'Email address', SMS: 'Irish mobile number', PUSH: 'This browser' }[c]; to.placeholder = { EMAIL: 'sam@example.com', SMS: '+353871234567', PUSH: '' }[c]; to.inputMode = { EMAIL: 'email', SMS: 'tel', PUSH: 'none' }[c]; to.readOnly = c === 'PUSH'; to.value = c === 'PUSH' ? 'This browser' : kept[c]; tell(HINT); };
  $$('input[name=channel]').forEach(r => r.addEventListener('change', () => setChannel(r.value))); setChannel($('input[name=channel]:checked').value);
  const send = async (c, address, extra = {}) => { try { const o = await own.send({ channel: c, to: address, text: 'Your order is ready', ...extra }); if (extra.wrong) o.wrong = true; last = o; return o; } catch (e) { tell(e.message, true); } };
  form.addEventListener('submit', async e => { e.preventDefault(); let v = to.value.trim(); if (!v) v = to.placeholder; const p = problem(channel, v); if (p) { tell(p, true); to.focus(); return; } lastKey = 'k' + own.now + Math.random(); const o = await send(channel, v, { key: lastKey }); if (o) tell(`Got it. That's order ${String(o.id).slice(0, 8)}.`); });
  const flip = async c => { const up = !own.ovens[c].up; try { await own.flip(c, up); tell(up ? `${NAME[c]} oven is lit. The tray doesn't empty itself, though.` : `${NAME[c]} oven is off. Send something and watch the hooks.`); } catch (e) { tell(e.message, true); } };
  $$('.oven').forEach(b => b.addEventListener('click', () => flip(b.dataset.c)));
  $('.tricks').addEventListener('click', async e => {
    const what = e.target.dataset.do; if (!what) return;
    if (what === 'ten') { for (let i = 0; i < 10; i++) { const p = PEOPLE[(next++) % PEOPLE.length]; await send(p[0], p[1]); } tell('Ten more. Nobody said Friday would be easy.'); }
    if (what === 'twice') { const key = 'twice' + own.now, p = channel === 'PUSH' ? 'browser' : problem(channel, to.value.trim()) ? PEOPLE.find(q => q[0] === channel)[1] : to.value.trim(); const a = await send(channel, p, { key }); await send(channel, p, { key }); if (a) tell(`Same request, sent two times. There is one order: ${String(a.id).slice(0, 8)}.`); }
    if (what === 'wrong') { const o = await send('SMS', '+353850000000', { wrong: true }); if (o) tell('Trying again can\'t fix a wrong number, so it gets one try.'); }
    if (what === 'chef') { const c = channel; if (own.ovens[c].chef) { if (!own.ovens[c].busy && own.simulated) await send(c, PEOPLE.find(q => q[0] === c)[1]); const wait = () => { if (own.ovens[c].busy || !own.simulated) { own.chefLeaves(c); tell(`The ${NAME[c].toLowerCase()} chef left in the middle of an order. His claim on it runs out after 10 seconds.`); } else setTimeout(wait, 60); }; wait(); } }
  });
  $('#back').addEventListener('click', async () => { const n = await own.putBack(); tell(n ? `${n} back on the rail.` : 'The tray is empty.'); });

  /* ---------- receipts and the order screen ---------- */
  const secs = ms => (ms / 1000).toFixed(1).padStart(5) + 's';
  const receipt = (box, o, foot) => {
    const sig = o ? [o.id, o.tries.length, o.status, o.at, o.repeats, o.at === 'hook' ? label(o) : ''].join() : ''; if (box.dataset.sig === sig) return; box.dataset.sig = sig; if (!o) return; box.replaceChildren();
    box.append(el('strong', '', 'Order ' + String(o.id).slice(0, 8)), el('span', '', `${NAME[o.channel]} to ${o.to}`)); const ol = el('ol'), li = (t, x, c) => { const l = el('li', c); l.append(el('span', '', secs(t)), el('span', '', x)); ol.append(l); };
    li(0, 'Written down, 202 sent back'); if (o.repeats) li(0, 'Same request again, ignored'); let t; for (t of o.tries.slice(-9)) li(Math.max(0, t.t - o.created), t.what, t.ok ? 'ok' : /Put back|Claim/.test(t.what) ? '' : 'no');
    if (o.at === 'hook') { const l = el('li'); l.append(el('span'), el('span', '', 'Trying again ' + label(o))); ol.append(l); } if (o.status === 'DLQ') { const l = el('li', 'no'); l.append(el('span'), el('span', '', 'On the tray, manager told')); ol.append(l); }
    box.append(ol);
  };
  const rows = $('#rows'); let picked = null, table = '';
  const drawTable = () => {
    const list = own.orders.slice(-9).reverse(), sig = list.map(o => o.id + o.status + o.fails).join() + (picked && picked.id); if (sig === table) return; table = sig;
    rows.replaceChildren(...list.map(o => { const tr = el('tr', o === picked ? 'sel' : ''), b = el('button', '', '#' + String(o.id).slice(0, 8)); b.type = 'button'; b.dataset.id = o.id; const st = el('span', 'st ' + o.status, o.status); const cells = [b, `${NAME[o.channel]}, ${short(o)}`, String(o.tries.filter(t => t.ok || !/Put back|Claim|walked/.test(t.what)).length), st]; tr.append(...cells.map(c => { const td = el('td'); td.append(c); return td; })); return tr; }));
  };
  rows.addEventListener('click', e => { const b = e.target.closest('button'); if (!b) return; picked = own.orders.find(o => String(o.id) === b.dataset.id); const id = b.dataset.id; drawTable(); const again = rows.querySelector(`button[data-id="${CSS.escape(id)}"]`); again && again.focus(); });

  /* ---------- every frame ---------- */
  let ovensSeen = '', before = performance.now(), slow = 0;
  const reactions = () => { for (const e of k.drain()) { const c = e.channel || (e.order && e.order.channel); if (e.type === 'died') { stage.feel(c, 'oh', 1.8); stage.smoke(c); } if (e.type === 'lit') { stage.feel(c, 'cheer', 1.3); stage.sparks(c); } if (e.type === 'sent' && Math.random() < .5) stage.sparks(c); } };
  const frame = now => {
    requestAnimationFrame(frame); const dt = Math.min(100, now - before); before = now; if (document.hidden) return;
    const nr = night.getBoundingClientRect(), inView = nr.bottom > 0 && nr.top < innerHeight; if (k !== own || !own.simulated || inView || own.counts().moving) k.tick(dt); if (k === story) for (let i = 0; i < timers.length; i++) if (timers[i].at <= story.now) { const [q] = timers.splice(i--, 1); q.f(); }
    if ((slow += dt) > 90) { slow = 0; if (k === own || !inView) { drawTable(); receipt($('#screen .slip'), picked || own.orders[own.orders.length - 1]); receipt($('.pin .slip'), last); } if (noteAt && performance.now() - noteAt > 7000 && !note.classList.contains('bad')) { noteAt = 0; note.textContent = HINT; } }
    if (!inView) return; reactions();
    const sig = CHANNELS.map(c => +k.ovens[c].up).join(); if (sig !== ovensSeen) { ovensSeen = sig; for (const c of CHANNELS) { const d = $(`.dead[data-c=${c}]`); if (!k.ovens[c].up && !d.src) d.src = 'kitchen-off.webp'; d.classList.toggle('on', !k.ovens[c].up); $(`.oven[data-c=${c}]`).setAttribute('aria-pressed', k.ovens[c].up); } }
    layTickets(); stage.draw(dt / 1000);
    const n = k.counts(); $('#n-tray').textContent = n.tray; $('#back').hidden = !(k === own && n.tray); $('.tray').classList.toggle('full', n.tray > 0); const b = CHANNELS.filter(c => k.ovens[c].breaker.state === 'OPEN').map(c => NAME[c]); $('#sum').textContent = `${n.taken} taken, ${n.sent} sent` + (b.length ? `, breaker open: ${b.join(', ')}` : '');
  };
  size(); addEventListener('resize', size); const seed = [['EMAIL', 'lena@example.com'], ['SMS', '+353870000522'], ['PUSH', 'browser']]; if (own.simulated) seed.forEach(([c, a]) => own.send({ channel: c, to: a }));
  onScroll(); const byLink = () => { if (location.hash === '#shift') scrollTo({ top: night.offsetTop + innerHeight * 1.08 * (beats.length - 1) + 4, behavior: 'instant' }); }; byLink(); addEventListener('load', byLink); addEventListener('hashchange', byLink);
  window.Pizza.debug = { own, story, show, get k() { return k; }, stage }; requestAnimationFrame(frame);
})();
