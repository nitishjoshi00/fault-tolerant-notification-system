/* The whole system as a route map. Three lines (email, text, push) run through the same stations.
   The words for each station are in index.html, so the page can be read without scripts. This file draws and lights them. */
(() => {
  const root = document.querySelector('#plan'); if (!root) return; const $ = (s, r = root) => r.querySelector(s), NS = 'http://www.w3.org/2000/svg', calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
  const make = (tag, at = {}, ...kids) => { const e = document.createElementNS(NS, tag); for (const k in at) e.setAttribute(k, at[k]); e.append(...kids); return e; };
  const COLOUR = { EMAIL: 'var(--line-email)', SMS: 'var(--line-text)', PUSH: 'var(--line-push)' }, LINES = ['EMAIL', 'SMS', 'PUSH'];

  /* x, y of each station, on a wide screen and on a phone. A pill lies across all three lines. */
  const WIDE = {
    w: 1240, h: 620, gap: 13, spread: 118,
    parts: { writer: [96, 118], people: [246, 118], client: [96, 300], app: [246, 300], table: [398, 300], outbox: [528, 300], kafka: [662, 300, 1], redis: [782, 300, 1], claim: [892, 300, 1], breaker: [1002, 300, 1], companies: [1132, 300, 2], retry: [832, 520], cage: [1132, 520], back: [765, 64] }
  };
  const TALL = {
    w: 372, h: 985, gap: 11, spread: 84,
    parts: { writer: [58, 52], people: [58, 150], client: [186, 52], app: [186, 150], table: [186, 248], outbox: [186, 334], kafka: [186, 430, 1], redis: [186, 522, 1], claim: [186, 614, 1], breaker: [186, 706, 1], companies: [186, 846, 2], retry: [344, 568], cage: [344, 938], back: [24, 568] }
  };
  const NAME = { writer: 'Draft writer', people: 'Yes or no', client: 'Sender', app: 'The app', table: 'PostgreSQL', outbox: 'Outbox', kafka: 'Kafka', redis: 'Redis', claim: 'Claim', breaker: 'Breaker', companies: '', retry: 'Retry', cage: 'Dead letters', back: 'Came back' };
  /* What still runs when a station is switched off: every piece of line has a name, and these go dark. */
  const DARK = { writer: ['writer'], app: ['in', 'save', 'ticket', 'relay', 'fan', 'send', 'retry', 'cage', 'back', 'people', 'writer'], table: ['in', 'save', 'ticket', 'relay', 'fan', 'send', 'retry', 'cage', 'back', 'people'], kafka: ['relay', 'fan', 'send', 'retry', 'cage'], redis: ['people'], companies: ['SMS'] };
  const auto = matchMedia('(max-width:760px),(max-aspect-ratio:82/100)'), svg = $('svg'), card = $('.card'), parts = new Map([...root.querySelectorAll('[data-part]')].map(a => [a.dataset.part, a]));
  let G, at = {}, big = false, now = 'kafka', off = null, trail = [];

  /* ---------- drawing ---------- */
  const round = (pts, r = 26) => { // a line with soft corners, like on a train map
    let d = `M${pts[0]}`; for (let i = 1; i < pts.length - 1; i++) { const [p, q, s] = [pts[i - 1], pts[i], pts[i + 1]], a = Math.hypot(q[0] - p[0], q[1] - p[1]), b = Math.hypot(s[0] - q[0], s[1] - q[1]), k = Math.min(r, a / 2, b / 2); d += `L${q[0] + (p[0] - q[0]) * k / a},${q[1] + (p[1] - q[1]) * k / a}Q${q},${q[0] + (s[0] - q[0]) * k / b},${q[1] + (s[1] - q[1]) * k / b}`; } return d + `L${pts.at(-1)}`;
  };
  const draw = () => {
    const tall = auto.matches; G = tall ? TALL : WIDE; svg.setAttribute('viewBox', `0 0 ${G.w} ${G.h}`); svg.replaceChildren(); at = {}; const P = G.parts, f = (x, y) => tall ? [y, x] : [x, y]; // on a phone the main line runs down
    const along = p => tall ? P[p][1] : P[p][0], mid = tall ? P.kafka[0] : P.kafka[1], lines = make('g', { class: 'lines' }); svg.append(lines); trail = [];
    const line = (name, d, cls, colour) => { const e = make('path', { d, class: 'line ' + (cls || ''), 'data-line': name }); if (colour) e.style.stroke = colour; lines.append(e); return e; };
    LINES.forEach((c, i) => {
      const o = (i - 1) * G.gap * (tall ? -1 : 1), wideOut = (i - 1) * G.spread * (tall ? -1 : 1), k = along('kafka'), pts = (a, b) => [f(a, mid + o), f(b, mid + o)];
      line('in', round(pts(along('client'), along('app'))), '', COLOUR[c]); line('save', round(pts(along('app'), along('table'))), '', COLOUR[c]); line('ticket', round(pts(along('table'), along('outbox') + 14)), '', COLOUR[c]);
      const bend = along('outbox') + 14, half = (k + bend) / 2; line('relay', round([f(bend, mid + o), f(half - 14, mid + o), f(half + 14, mid + wideOut), f(k, mid + wideOut)], 20), '', COLOUR[c]);
      line('fan', round([f(k, mid + wideOut), f(along('breaker'), mid + wideOut)]), '', COLOUR[c]); line(c, round([f(along('breaker'), mid + wideOut), f(along('companies'), mid + wideOut)]), 'send', COLOUR[c]);
      if (i === 1) trail = [f(along('client'), mid + o), f(bend, mid + o), f(k, mid + wideOut), f(along('companies'), mid + wideOut)];
    });
    const [rx, ry] = P.retry, [cx, cy] = P.cage, br = along('breaker'), ka = along('kafka'), edge = mid + G.spread * (tall ? 1 : 1);
    if (tall) { line('retry', round([[mid + G.spread + 0, br + 14], [mid + G.spread, br + 40], [rx, br + 40], [rx, ka - 34], [mid + G.spread, ka - 34], [mid + G.spread, ka - 8]]), 'thin'); line('cage', round([[rx, br + 40], [cx, cy]]), 'thin'); line('back', round([[mid - G.spread, along('companies') + 22], [mid - G.spread, along('companies') + 60], [P.back[0], along('companies') + 60], [P.back[0], along('table')], [mid, along('table')]]), 'dots'); line('people', round([[P.people[0], P.people[1]], [mid, P.app[1]]]), 'thin'); line('writer', round([[P.writer[0], P.writer[1]], [mid, P.client[1]]]), 'thin'); }
    else { line('retry', round([[br, edge + 14], [br, ry], [ka, ry], [ka, edge + 14]]), 'thin'); line('cage', round([[br - 30, ry], [cx, cy]]), 'thin'); line('back', round([[along('companies'), mid - G.spread - 20], [along('companies'), P.back[1]], [along('table'), P.back[1]], [along('table'), mid - 20]]), 'dots'); line('people', round([[P.people[0], P.people[1]], [P.app[0], P.app[1]]]), 'thin'); line('writer', round([[P.writer[0], P.writer[1]], [P.client[0], P.client[1]]]), 'thin'); }
    for (const [name, [x, y, kind]] of Object.entries(P)) {
      const g = make('g', { class: 'stop', 'data-stop': name, tabindex: 0, role: 'button', 'aria-label': (NAME[name] || 'The email, text and push companies') + ', show what it does' }); at[name] = g;
      const twin = make('g', { class: 'twin' }), long = G.spread * 2 + 44, box = (dx, dy, cls) => tall ? make('rect', { x: x - long / 2 + dx, y: y - 17 + dy, width: long, height: 34, rx: 17, class: cls }) : make('rect', { x: x - 17 + dx, y: y - long / 2 + dy, width: 34, height: long, rx: 17, class: cls });
      if (kind === 1) { if (name === 'kafka') twin.append(box(tall ? 0 : 12, -12, 'shell'), box(tall ? 0 : 6, -6, 'shell')); if (name === 'redis') twin.append(box(tall ? 0 : 6, -6, 'shell')); g.append(twin, box(0, 0, 'shell')); g.append(tall ? make('text', { x, y: y + 6, class: 'in' }, NAME[name]) : make('text', { x, y: y - long / 2 - 16 }, NAME[name])); }
      else if (kind === 2) LINES.forEach((c, i) => { const q = tall ? [x - (i - 1) * G.spread, y] : [x, y + (i - 1) * G.spread], t = ['Email', 'Text', 'Push'][i]; g.append(make('circle', { cx: q[0], cy: q[1], r: 19, class: 'shell', 'data-c': c }), make('text', tall ? { x: q[0], y: q[1] + 42 } : { x: q[0] + 32, y: q[1] + 6, class: 'side' }, t)); });
      else { const main = ['client', 'app', 'table', 'outbox'].includes(name), r = main ? 26 : 15, m = x => make('rect', { x: x - r, y: y - r, width: r * 2, height: r * 2, rx: main ? 13 : r, class: 'shell' }); twin.append(make('rect', { x: x - r + 8, y: y - r - 8, width: r * 2, height: r * 2, rx: 13, class: 'shell' })); if (name === 'app' || name === 'table') g.append(twin); g.append(m(x));
        const t = !tall ? { x, y: name === 'people' || name === 'writer' ? y - 28 : name === 'back' ? y - 26 : y + r + 27 } : main ? { x: x + 38, y: y + 6, class: 'side' } : name === 'retry' || name === 'cage' ? { x: x - 22, y: y + 6, class: 'end' } : name === 'back' ? { x: x + 20, y: y - 5, class: 'side' } : { x: x - 40, y: y + 34, class: 'side' }; if (tall && name === 'back') g.append(make('text', t, make('tspan', { x: t.x }, 'Came'), make('tspan', { x: t.x, dy: 20 }, 'back'))); else g.append(make('text', t, NAME[name])); }
      svg.append(g);
    }
    svg.append(make('g', { class: 'rider' }, make('circle', { r: 11 }))); paint();
  };
  const dark = () => off && !(big && ['app', 'table', 'kafka', 'redis'].includes(off)) ? DARK[off] : [];
  const paint = () => {
    const out = dark(); svg.classList.toggle('big', big); svg.querySelectorAll('.line').forEach(l => l.classList.toggle('dark', out.includes(l.dataset.line) || l.classList.contains('send') && out.includes('send'))); for (const [n, g] of Object.entries(at)) { g.classList.toggle('now', n === now); g.classList.toggle('off', n === off); g.setAttribute('aria-pressed', n === now); g.querySelectorAll('[data-c]').forEach(c => c.classList.toggle('dead', off === 'companies' && c.dataset.c === 'SMS')); }
    const p = parts.get(now); for (const [n, a] of parts) a.hidden = n !== now; card.classList.toggle('is-off', off === now); card.classList.toggle('is-big', big); const b = $('#cutpart'); b.hidden = !p.querySelector('.dies'); b.textContent = off === now ? 'Switch it on again' : now === 'companies' ? 'Switch the text company off' : `Switch ${{ kafka: 'Kafka', redis: 'Redis', table: 'PostgreSQL', app: 'the app', writer: 'the writer' }[now]} off`; b.classList.toggle('hot', off !== now);
    $('#one').setAttribute('aria-pressed', !big); $('#many').setAttribute('aria-pressed', big);
  };
  const pick = n => { now = n; if (off && off !== n) off = null; paint(); };
  svg.addEventListener('click', e => { const g = e.target.closest('[data-stop]'); if (g) { halt(); pick(g.dataset.stop); } }); svg.addEventListener('keydown', e => { const g = e.target.closest('[data-stop]'); if (g && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); halt(); pick(g.dataset.stop); } });
  $('#cutpart').addEventListener('click', () => { halt(); off = off === now ? null : now; paint(); }); $('#one').addEventListener('click', () => { big = false; paint(); }); $('#many').addEventListener('click', () => { big = true; paint(); });

  /* ---------- one message rides along and stops at every station ---------- */
  const RIDE = [['client', 0], ['app', 0], ['table', 0], ['outbox', 0], ['kafka', 1], ['redis', 1], ['claim', 1], ['breaker', 1], ['companies', 1]], WAIT = 1900, GO = 620, says = $('#ride-says'), rideB = $('#ride'); let trip = null;
  const TELL = ['Somebody presses send. The page makes a key for this tap.', 'The app checks who it is and who said yes, and gives the answer 202 when the next step is done.', 'The message and its ticket are saved, both or neither.', 'Every 200 milliseconds a small job takes the waiting tickets to Kafka.', 'Each kind has its own belt. Three consumers stand at each one.', 'Is it allowed to go now? Texts leave one a second.', 'One update in the database. Whoever changes the row may send.', 'Has this company failed a lot just now? No, so the way is free.', 'The company says yes, and the row says SENT.'];
  const place = (n, s) => { const p = G.parts[n]; return p; };
  const halt = () => { if (!trip) return; cancelAnimationFrame(trip.frame); clearTimeout(trip.timer); trip = null; svg.classList.remove('riding'); rideB.textContent = 'Send one through'; says.textContent = ''; };
  const hop = i => {
    if (!trip) return; const [n] = RIDE[i], to = place(n), from = i ? place(RIDE[i - 1][0]) : to, t0 = performance.now(), dot = $('.rider'); now = n; off = null; paint(); says.textContent = TELL[i]; window.Gate.map.told(TELL[i]); if (auto.matches) { const b = at[n].getBoundingClientRect(), room = innerHeight * .48; if (b.top < 90 || b.bottom > room) scrollBy({ top: b.top - innerHeight * .26, behavior: calm ? 'auto' : 'smooth' }); }
    const move = t => { if (!trip) return; const k = calm || !i ? 1 : Math.min(1, (t - t0) / GO), e = k < .5 ? 2 * k * k : 1 - (-2 * k + 2) ** 2 / 2; dot.setAttribute('transform', `translate(${from[0] + (to[0] - from[0]) * e},${from[1] + (to[1] - from[1]) * e})`); if (k < 1) { trip.frame = requestAnimationFrame(move); return; } trip.timer = setTimeout(() => i + 1 < RIDE.length ? hop(i + 1) : halt(), WAIT + TELL[i].length * 14); }; trip.frame = requestAnimationFrame(move);
  };
  const ride = () => { if (trip) return halt(); trip = {}; svg.classList.add('riding'); rideB.textContent = 'Stop'; hop(0); }; rideB.addEventListener('click', ride);
  auto.addEventListener('change', () => { halt(); draw(); }); draw(); root.classList.add('drawn');
  window.Gate.map = { told: () => {}, pick, ride, halt, cut: n => { halt(); now = n; off = n; paint(); }, grow: b => { big = b; paint(); }, get state() { return { now, off, big, riding: !!trip }; } };
})();
