/* Two boards, the same eight people. The left one belongs to a simple loop, the right one to this system.
   A board shows what its program knows, so after a power cut the left one has nothing to show. */
(() => {
  const root = document.querySelector('#why'); if (!root) return; const $ = (s, r = root) => r.querySelector(s), el = (tag, cls, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; };
  const calm = matchMedia('(prefers-reduced-motion:reduce)').matches, WHO = ['4C  AOIFE', '7A  RAVI', '9F  SEAN', '12B MARTA', '15D CHIDI', '18E NIAMH', '21A TOMAS', '26C PRIYA'], N = WHO.length;
  const WIDE = 8, ABC = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ?', EACH = 620, DARK = 2300, CLAIM = 1500, plug = $('#plug'), says = [...root.querySelectorAll('.board + p')];

  /* ---------- a split-flap board ---------- */
  const board = box => {
    const cells = WHO.map((w, r) => { const row = el('div', 'flap-row'), name = el('span', 'who', w), out = []; row.append(name); const flaps = el('span', 'flaps'); for (let i = 0; i < WIDE; i++) { const c = el('i', '', ' '); flaps.append(c); out.push(c); } row.append(flaps); box.append(row); return { row, out, want: ' '.repeat(WIDE), left: Array(WIDE).fill(0) }; });
    return {
      show: (r, word) => { const c = cells[r], to = word.padEnd(WIDE).slice(0, WIDE); if (c.want === to) return; c.want = to; c.row.dataset.s = word.trim() || 'none'; for (let i = 0; i < WIDE; i++) c.left[i] = c.out[i].textContent === to[i] ? 0 : calm ? 1 : 2 + i + (r % 2); },
      turn: () => { let busy = false; for (const c of cells) for (let i = 0; i < WIDE; i++) if (c.left[i] > 0) { busy = true; c.left[i]--; const e = c.out[i]; e.textContent = c.left[i] ? ABC[Math.floor(Math.random() * ABC.length)] : c.want[i]; e.classList.toggle('odd'); } return busy; }
    };
  };
  const boxes = [...root.querySelectorAll('.board')], A = board(boxes[0]), B = board(boxes[1]);

  /* ---------- both programs ---------- */
  let s, seen = false, timer = 0, last = 0, flips = 0;
  const fresh = () => { s = { t: 0, a: 0, b: 0, go: false, dead: 0, broken: false, resume: 0, over: false }; boxes.forEach(b => b.classList.remove('off')); for (let i = 0; i < N; i++) { A.show(i, 'WAITING'); B.show(i, 'WAITING'); } says[0].textContent = 'The list of names is in the memory of the program.'; says[1].textContent = 'Each name is a row in the database, saved before anything is sent.'; plug.textContent = 'Pull the plug'; plug.disabled = false; };
  const step = dt => {
    if (s.over) return; s.t += dt;
    if (s.dead) { s.dead -= dt; if (s.dead > 0) return; s.dead = 0; boxes.forEach(b => b.classList.remove('off')); for (let i = 0; i < N; i++) A.show(i, '???'); if (s.b < N) B.show(s.b, 'CLAIMED'); s.resume = s.t + CLAIM; says[0].textContent = `Somebody was told, but the program can't say who. Send it to all eight again, and some get it twice. Don't, and some miss the flight.`; says[1].textContent = 'It reads the table and carries on with the ones that are left.'; return; }
    if (s.t < 500) return; if (!s.go) { s.go = true; for (let i = 0; i < N; i++) B.show(i, 'SAVED'); }
    const n = (s.t - 900) / EACH; if (n < 0) return;
    if (!s.broken) { const k = Math.min(N, Math.floor(n)); while (s.a < k) A.show(s.a++, 'TOLD'); if (s.a < N) A.show(s.a, 'SENDING'); }
    if (s.resume && s.t < s.resume) return; if (s.resume) { s.from = s.from ?? s.t; const k = Math.min(N, s.b + 1); if (s.t - s.from > EACH) { B.show(s.b, 'TOLD'); s.b = k; s.from = s.t; } if (s.b < N) B.show(s.b, 'SENDING'); }
    else { const k = Math.min(N, Math.floor(n)); while (s.b < k) B.show(s.b++, 'TOLD'); if (s.b < N) B.show(s.b, 'SENDING'); }
    if (s.b >= N) { s.over = true; plug.disabled = false; plug.textContent = 'Run it again'; if (!s.broken) { says[0].textContent = 'All eight were told. As long as nothing goes wrong, a loop is fine.'; says[1].textContent = 'All eight were told here too. Run it again, and pull the plug this time.'; } else says[1].textContent = 'All eight were told, and the plug made no difference.'; }
  };
  const pull = () => { if (s.over) { fresh(); return; } if (s.broken) return; s.broken = true; s.dead = DARK; boxes.forEach(b => b.classList.add('off')); plug.disabled = true; plug.textContent = 'Starting again'; says[0].textContent = says[1].textContent = 'No power.'; };
  plug.addEventListener('click', pull);
  const loop = () => { const now = performance.now(), dt = Math.min(200, now - last); last = now; step(dt); if ((flips += dt) > 48) { flips = 0; const a = A.turn(), b = B.turn(); if (s.over && !a && !b) { clearInterval(timer); timer = 0; } } };
  const wake = () => { if (seen && !timer && !document.hidden) { last = performance.now(); timer = setInterval(loop, 24); } else if ((!seen || document.hidden) && timer) { clearInterval(timer); timer = 0; } };
  plug.addEventListener('click', wake); new IntersectionObserver(([e]) => { seen = e.isIntersecting; wake(); }, { threshold: .2 }).observe($('.boards')); document.addEventListener('visibilitychange', wake); fresh();
  window.Gate.why = { pull, get state() { return s; }, reset: () => { fresh(); wake(); } };
})();
