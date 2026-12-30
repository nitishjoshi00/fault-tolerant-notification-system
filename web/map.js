/* The whole system as a route map. Three messages (email, text, push) travel from the tap to the phone, and stop at every part.
   It plays by itself. Whoever clicks a part makes them stop there, gets the long description, and can switch the part off.
   A wide screen shows the whole map. On a phone the same map is shown close up, and the camera goes along with the messages.
   The words for each part are in index.html, so the page can be read without scripts. scenes.js draws what a part does. */
(() => {
  const root = document.querySelector('#plan'); if (!root) return; const $ = (s, r = root) => r.querySelector(s), NS = 'http://www.w3.org/2000/svg', calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
  const make = (tag, at = {}, ...kids) => { const e = document.createElementNS(NS, tag); for (const k in at) e.setAttribute(k, at[k]); e.append(...kids); return e; };
  const clamp = (x, a = 0, b = 1) => Math.min(b, Math.max(a, x)), ease = x => x < .5 ? 2 * x * x : 1 - (-2 * x + 2) ** 2 / 2, mix = (a, b, k) => a + (b - a) * k;
  const COLOUR = { EMAIL: 'var(--line-email)', SMS: 'var(--line-text)', PUSH: 'var(--line-push)' }, LINES = ['EMAIL', 'SMS', 'PUSH'];

  /* x, y of each station. A pill (1) lies across all three lines, a trio (2) has one circle for each. */
  const W = 1240, H = 620, GAP = 13, SPREAD = 118, MID = 300;
  const P = { writer: [96, 118], people: [246, 118], client: [96, 300], app: [246, 300], table: [398, 300], outbox: [528, 300], kafka: [662, 300, 1], redis: [782, 300, 1], claim: [892, 300, 1], breaker: [1002, 300, 1], companies: [1132, 300, 2], retry: [832, 520], cage: [1132, 520], back: [765, 64] };
  const NAME = { writer: 'Draft writer', people: 'Yes or no', client: 'Sender', app: 'The app', table: 'PostgreSQL', outbox: 'Outbox', kafka: 'Kafka', redis: 'Redis', claim: 'Claim', breaker: 'Breaker', companies: '', retry: 'Retry', cage: 'Dead letters', back: 'Came back' };
  /* What still runs when a station is switched off: every piece of line has a name, and these go dark. */
  const DARK = { writer: ['writer'], app: ['in', 'save', 'ticket', 'relay', 'fan', 'send', 'retry', 'cage', 'back', 'people', 'writer'], table: ['in', 'save', 'ticket', 'relay', 'fan', 'send', 'retry', 'cage', 'back', 'people'], kafka: ['relay', 'fan', 'send', 'retry', 'cage'], redis: ['people'], companies: ['SMS'] };
  const near = matchMedia('(max-width:760px),(max-aspect-ratio:82/100)'), svg = $('.route figure svg'), card = $('.card'), ways = $('.ways'), route = $('.route'), playB = $('#ride'), bits = $('.bits'), parts = new Map([...root.querySelectorAll('[data-part]')].map(a => [a.dataset.part, a]));
  const at = {}, relay = {}; let big = false, now = 'client', off = null, riders = {};

  /* ---------- drawing ---------- */
  const round = (pts, r = 26) => { // a line with soft corners, like on a train map
    let d = `M${pts[0]}`; for (let i = 1; i < pts.length - 1; i++) { const [p, q, s] = [pts[i - 1], pts[i], pts[i + 1]], a = Math.hypot(q[0] - p[0], q[1] - p[1]), b = Math.hypot(s[0] - q[0], s[1] - q[1]), k = Math.min(r, a / 2, b / 2); d += `L${q[0] + (p[0] - q[0]) * k / a},${q[1] + (p[1] - q[1]) * k / a}Q${q},${q[0] + (s[0] - q[0]) * k / b},${q[1] + (s[1] - q[1]) * k / b}`; } return d + `L${pts.at(-1)}`;
  };
  const X = n => P[n][0], BEND = X('outbox') + 14;
  const draw = () => {
    svg.replaceChildren(); const lines = make('g', { class: 'lines' }); svg.append(lines);
    const line = (name, d, cls, colour) => { const e = make('path', { d, class: 'line ' + (cls || ''), 'data-line': name }); if (colour) e.style.stroke = colour; lines.append(e); return e; };
    LINES.forEach((c, i) => {
      const y = MID + (i - 1) * GAP, wide = MID + (i - 1) * SPREAD, half = (X('kafka') + BEND) / 2, flat = (name, a, b, h, cls) => line(name, `M${a},${h}L${b},${h}`, cls, COLOUR[c]);
      flat('in', X('client'), X('app'), y); flat('save', X('app'), X('table'), y); flat('ticket', X('table'), BEND, y);
      relay[c] = line('relay', round([[BEND, y], [half - 14, y], [half + 14, wide], [X('kafka'), wide]], 20), '', COLOUR[c]); flat('fan', X('kafka'), X('breaker'), wide); flat(c, X('breaker'), X('companies'), wide, 'send');
    });
    const [, ry] = P.retry, [cx, cy] = P.cage, br = X('breaker'), ka = X('kafka'), edge = MID + SPREAD;
    line('retry', round([[br, edge + 14], [br, ry], [ka, ry], [ka, edge + 14]]), 'thin'); line('cage', `M${br - 30},${ry}L${cx},${cy}`, 'thin'); line('back', round([[X('companies'), MID - SPREAD - 20], [X('companies'), P.back[1]], [X('table'), P.back[1]], [X('table'), MID - 20]]), 'dots');
    line('people', `M${P.people[0]},${P.people[1]}L${P.app[0]},${P.app[1]}`, 'thin'); line('writer', `M${P.writer[0]},${P.writer[1]}L${P.client[0]},${P.client[1]}`, 'thin');
    for (const [name, [x, y, kind]] of Object.entries(P)) {
      const g = make('g', { class: 'stop', 'data-stop': name, tabindex: 0, role: 'button', 'aria-label': (NAME[name] || 'The email, text and push companies') + ', show what it does' }); at[name] = g;
      const twin = make('g', { class: 'twin' }), long = SPREAD * 2 + 44, box = (dx, dy) => make('rect', { x: x - 17 + dx, y: y - long / 2 + dy, width: 34, height: long, rx: 17, class: 'shell' });
      if (kind === 1) { if (name === 'kafka') twin.append(box(12, -12), box(6, -6)); if (name === 'redis') twin.append(box(6, -6)); g.append(make('rect', { x: x - 27, y: y - long / 2 - 10, width: 54, height: long + 20, rx: 27, class: 'glow' }), twin, box(0, 0), make('text', { x, y: y - long / 2 - 16 }, NAME[name])); }
      else if (kind === 2) { g.append(make('rect', { x: x - 30, y: y - long / 2 - 8, width: 60, height: long + 16, rx: 30, class: 'glow' })); LINES.forEach((c, i) => { const q = y + (i - 1) * SPREAD; g.append(make('circle', { cx: x, cy: q, r: 19, class: 'shell', 'data-c': c }), make('text', { x: x + 32, y: q + 6, class: 'side' }, ['Email', 'Text', 'Push'][i])); }); }
      else {
        const main = ['client', 'app', 'table', 'outbox'].includes(name), r = main ? 26 : 15, body = make('rect', { x: x - r, y: y - r, width: r * 2, height: r * 2, rx: main ? 13 : r, class: 'shell' }); twin.append(make('rect', { x: x - r + 8, y: y - r - 8, width: r * 2, height: r * 2, rx: 13, class: 'shell' })); g.append(make('rect', { x: x - r - 10, y: y - r - 10, width: r * 2 + 20, height: r * 2 + 20, rx: main ? 21 : r + 10, class: 'glow' }));
        if (name === 'app' || name === 'table') g.append(twin); g.append(body, make('text', { x, y: name === 'people' || name === 'writer' ? y - 28 : name === 'back' ? y - 26 : y + r + 27 }, NAME[name]));
      }
      svg.append(g);
    }
    /* the three messages */
    const crew = make('g', { class: 'riders', 'aria-hidden': 'true' }); svg.append(crew);
    for (const c of ['PUSH', 'SMS', 'EMAIL']) {
      const good = make('g', { class: 'good' }, make('circle', { cx: 19, cy: -13, r: 10 }), make('path', { d: 'M14.6 -12.8L17.8 -9.4L23.8 -16.6' })), bad = make('g', { class: 'bad' }, make('circle', { cx: 19, cy: -13, r: 10 }), make('path', { d: 'M15.4 -16.6L22.6 -9.4M22.6 -16.6L15.4 -9.4' }));
      const g = make('g', { class: 'mail', 'data-c': c }, make('rect', { x: -20, y: -14, width: 40, height: 28, rx: 5 }), make('path', { d: 'M-13 -7L0 4L13 -7' }), good, bad); g.firstChild.style.fill = COLOUR[c]; crew.append(g); riders[c] = g;
    }
    paint();
  };
  const dark = () => off && !(big && ['app', 'table', 'kafka', 'redis'].includes(off)) ? DARK[off] : [];
  const paint = () => {
    const out = dark(); svg.classList.toggle('big', big); svg.querySelectorAll('.line').forEach(l => l.classList.toggle('dark', out.includes(l.dataset.line) || l.classList.contains('send') && out.includes('send'))); for (const [n, g] of Object.entries(at)) { g.classList.toggle('now', n === now); g.classList.toggle('off', n === off); g.setAttribute('aria-pressed', n === now); g.querySelectorAll('[data-c]').forEach(c => c.classList.toggle('dead', off === 'companies' && c.dataset.c === 'SMS')); }
    const p = parts.get(now); for (const [n, a] of parts) a.classList.toggle('now', n === now); route.classList.toggle('playing', going); route.classList.toggle('is-off', off === now); route.classList.toggle('is-big', big); const b = $('#cutpart'); b.hidden = going || !p.querySelector('.dies'); b.textContent = off === now ? 'Switch it on again' : now === 'companies' ? 'Switch the text company off' : `Switch ${{ kafka: 'Kafka', redis: 'Redis', table: 'PostgreSQL', app: 'the app', writer: 'the writer' }[now]} off`; b.classList.toggle('hot', off !== now);
    $('#one').setAttribute('aria-pressed', !big); $('#many').setAttribute('aria-pressed', big); $('span', playB).textContent = going ? 'Pause' : 'Play'; playB.classList.toggle('is-on', going); [...bits.children].forEach((li, i) => { li.classList.toggle('done', i < leg); li.classList.toggle('on', i === leg); });
  };

  /* ---------- the journey ---------- */
  const RIDE = ['client', 'app', 'table', 'outbox', 'kafka', 'redis', 'claim', 'breaker', 'companies', 'retry', 'cage'], GO = 1000, STAY = 5200, WHOLE = 2600;
  const FAIL = make('path', { d: round([[1132, MID], [X('breaker'), MID], [X('breaker'), 520], [832, 520]], 20) });
  let going = false, leg = 0, clock = 0, tick = 0, seen = false, before = 0, tells = new Map([...parts].map(([n, a]) => [n, a.querySelector('.does').textContent.trim()]));
  RIDE.forEach((n, i) => { const li = document.createElement('li'), b = document.createElement('button'); b.type = 'button'; b.setAttribute('aria-label', `Stop ${i + 1} of ${RIDE.length}, ${NAME[n] || 'the companies'}`); b.append(document.createElement('i')); b.addEventListener('click', () => { halt(); pick(n); }); li.append(b); bits.append(li); });
  /** Where message c is, k of the way from the stop before to stop i. */
  const place = (c, i, k) => {
    const lane = LINES.indexOf(c) - 1, to = RIDE[i], from = RIDE[Math.max(0, i - 1)], pile = { x: lane * -7, y: lane * GAP };
    if (i <= 3) return [mix(X(from), X(to), k) + pile.x, MID + pile.y];
    if (to === 'kafka') { const p = relay[c], q = p.getPointAtLength(p.getTotalLength() * clamp((k - .1) / .9)); return [mix(X('outbox') + pile.x, q.x, clamp(k * 6)), q.y]; }
    if (i <= 8) return [mix(X(from), X(to), k), MID + lane * SPREAD];
    if (c !== 'SMS') return [X('companies'), MID + lane * SPREAD];
    if (to === 'retry') { const q = FAIL.getPointAtLength(FAIL.getTotalLength() * k); return [q.x, q.y]; } return [mix(832, 1132, k), 520];
  };
  const show = k => { for (const c of LINES) { const [x, y] = place(c, leg, k), g = riders[c]; g.setAttribute('transform', `translate(${x.toFixed(1)},${y.toFixed(1)})`); const there = leg > 8 || leg === 8 && k >= 1; g.classList.toggle('sent', there && c !== 'SMS'); g.classList.toggle('failed', there && c === 'SMS'); } };

  /* the camera: the whole map on a wide screen, a piece of it on a phone */
  let eye = null, want = null;
  const frame = () => { const r = svg.getBoundingClientRect(), ratio = r.width / Math.max(1, r.height); return { ratio, h: Math.max(352, 318 / ratio) }; };
  const look = (x, y, h) => { const { ratio } = frame(), w = h * ratio; return { x: w > W ? W / 2 : clamp(x, w / 2 - 40, W - w / 2 + 40), y: h > H ? H / 2 : clamp(y, h / 2 - 20, H - h / 2 + 10), h }; };
  const aim = () => {
    if (!near.matches) return null; const { ratio, h } = frame(); if (going && leg === RIDE.length - 1 && clock > GO + STAY) return look(W / 2, H / 2 - 20, Math.max(H, W / ratio) * 1.02);
    if (!RIDE.includes(now) || now !== RIDE[leg]) return look(P[now][0], P[now][1] + (P[now][1] < MID ? 60 : -40), h); const k = ease(clamp(clock / GO)), [x, y] = place('SMS', leg, k); return look(x + (leg < 8 ? 24 : 0), leg > 8 ? y - 70 : MID - 4, h);
  };
  const film = dt => { want = aim(); if (!want) { if (eye || !svg.hasAttribute('viewBox')) svg.setAttribute('viewBox', `0 0 ${W} ${H}`); eye = null; return false; } const { ratio } = frame(), k = !eye || calm ? 1 : 1 - Math.exp(-dt / 260); eye = eye ? { x: mix(eye.x, want.x, k), y: mix(eye.y, want.y, k), h: mix(eye.h, want.h, k) } : { ...want }; const w = eye.h * ratio; svg.setAttribute('viewBox', `${(eye.x - w / 2).toFixed(1)} ${(eye.y - eye.h / 2).toFixed(1)} ${w.toFixed(1)} ${eye.h.toFixed(1)}`); return Math.abs(eye.x - want.x) + Math.abs(eye.y - want.y) + Math.abs(eye.h - want.h) > .5; };

  /* the drawing beside it, which shows what this part does */
  const small = $('.scene svg'); let scene = null, sceneOf = '', sceneAt = 0; const LOOP = 5000;
  const play = n => { if (sceneOf === n) return; sceneOf = n; scene = window.Gate.scenes.make(small, n); sceneAt = 0; scene(calm ? 1 : 0); };
  $('.scene').addEventListener('click', () => { sceneAt = 0; wake(); });

  const arrive = () => { now = RIDE[leg]; off = null; paint(); play(now); window.Gate.map.told(tells.get(now)); };
  const next = i => { leg = i; clock = i ? 0 : GO * .7; if (!i) arrive(); paint(); };
  const loop = t => {
    tick = 0; if (!seen || document.hidden) return; const dt = Math.min(80, t - (before || t)); before = t; let more = false;
    if (going) { clock += dt; more = true; if (now !== RIDE[leg] && clock > GO * .62) arrive(); const last = leg === RIDE.length - 1, end = GO + STAY + (last ? near.matches ? WHOLE : 900 : 0); if (clock >= end) next(last ? 0 : leg + 1); const li = bits.children[leg]; li && li.style.setProperty('--w', clamp(clock / (GO + STAY)).toFixed(3)); }
    show(ease(clamp(clock / GO))); if (scene && !calm) { sceneAt += dt; const rounds = going ? 9 : 2; if (sceneAt < LOOP * rounds) { scene(sceneAt % LOOP / LOOP * 1.08); more = true; } else scene(1); } // after two rounds it rests on its last moment
    if (film(dt)) more = true; if (more) tick = requestAnimationFrame(loop); else before = 0;
  };
  const wake = () => { if (!tick && seen && !document.hidden) { before = 0; tick = requestAnimationFrame(loop); } };
  const halt = () => { if (!going) return; going = false; clock = Math.max(clock, GO); if (now !== RIDE[leg]) { now = RIDE[leg]; play(now); } paint(); wake(); };
  /** Stays at one part. If the messages pass there, they come along. */
  const pick = n => { const i = RIDE.indexOf(n); now = n; if (off && off !== n) off = null; if (i >= 0) { leg = i; clock = GO; } sceneOf = ''; play(n); paint(); show(1); wake(); };
  const start = i => { going = true; off = null; next(i); if (i) arrive(); wake(); };
  /** From the beginning. The guided walk uses this. */
  const ride = () => start(0);
  playB.addEventListener('click', () => { if (going) return halt(); touched = true; const i = RIDE.indexOf(now); start(i < 0 || i === RIDE.length - 1 ? 0 : i + 1); });
  const step = d => { touched = true; const i = RIDE.indexOf(now); going = false; pick(RIDE[(Math.max(0, i) + d + RIDE.length) % RIDE.length]); };
  root.querySelectorAll('[data-step]').forEach(b => b.addEventListener('click', () => step(+b.dataset.step)));

  /* ---------- clicks, keys and fingers ---------- */
  let touched = false; const choose = g => { touched = true; halt(); pick(g.dataset.stop); };
  svg.addEventListener('keydown', e => { const g = e.target.closest('[data-stop]'); if (g && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); choose(g); } });
  let down = null, swiped = false; svg.addEventListener('pointerdown', e => { down = [e.clientX, e.clientY]; swiped = false; }); svg.addEventListener('pointerup', e => { if (!down || !near.matches) return; const dx = e.clientX - down[0], dy = e.clientY - down[1]; down = null; if (Math.abs(dx) > 36 && Math.abs(dx) > Math.abs(dy) * 1.4) { swiped = true; step(dx < 0 ? 1 : -1); } });
  svg.addEventListener('click', e => { const g = e.target.closest('[data-stop]'); if (g && !swiped) choose(g); });
  $('#cutpart').addEventListener('click', () => { off = off === now ? null : now; paint(); }); $('#one').addEventListener('click', () => { big = false; paint(); }); $('#many').addEventListener('click', () => { big = true; paint(); });

  window.Gate.map = { told: () => {}, pick, ride, halt, cut: n => { halt(); pick(n); off = n; paint(); }, grow: b => { big = b; paint(); }, get state() { return { now, off, big, riding: going, leg }; } };
  draw(); show(1); play(now); film(0); root.classList.add('drawn');
  /* It starts when somebody sees it, and rests while nobody does. */
  new IntersectionObserver(([e]) => { seen = e.isIntersecting; wake(); }, { rootMargin: '-12% 0px' }).observe(route);
  new IntersectionObserver(([e]) => { if (e.isIntersecting && !touched && !going && !calm) { touched = seen = true; start(0); } }, { threshold: .35 }).observe($('.route figure'));
  document.addEventListener('visibilitychange', wake); near.addEventListener('change', () => { eye = null; film(0); wake(); }); new ResizeObserver(() => { eye = null; film(0); }).observe(svg);
})();
