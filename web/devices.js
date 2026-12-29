/* The table at the window: a computer, a phone and a tablet.
   In practice mode they get demo messages from the service in the browser (service.js), and nothing is really sent.
   For real, they follow messages that the running service sends to the visitor (real.js). */
(() => {
  const { Service, RealService, findService, CHANNELS, problem, TEST } = window.Gate, $ = (s, r = document) => r.querySelector(s), root = $('#devices'); if (!root) return;
  const el = (tag, cls, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; };
  const calm = matchMedia('(prefers-reduced-motion:reduce)').matches, practice = new Service(); let k = practice, real = null, c = 'EMAIL';
  const NAME = { EMAIL: 'email', SMS: 'text', PUSH: 'push' }, STEP = { outbox: 0, topic: 1, slot: 1, sending: 2, orphan: 2, retry: 2, dlq: 2, done: 3 }, LABEL = { EMAIL: 'Email address', SMS: 'Mobile number', PUSH: 'Device' }, DEFAULT = 'Your gate changed. Please go to gate 22.';
  const to = $('#to'), words = $('#words'), code = $('#code'), now = $('#now'), sendB = $('#send'), cut = $('#cut'), proofRow = $('#proofrow'), steps = [...$('#steps').children], modes = [...root.querySelectorAll('.mode button')], tabs = [...root.querySelectorAll('.tabs button')];
  /* where the screens are in the picture, measured in Blender: left, top, right, bottom */
  const BOX = { EMAIL: [.13075, .29986, .44304, .6595], SMS: [.46008, .40054, .56521, .80664], PUSH: [.66793, .36216, .91761, .68231] }, PW = 2400, PH = 1350;
  const demo = { EMAIL: 'sam@example.com', SMS: '+353870000114', PUSH: 'Sam\'s tablet' };
  const D = Object.fromEntries(CHANNELS.map(q => { const e = $(`.scr[data-c=${q}]`), b = BOX[q]; Object.assign(e.style, { left: b[0] * PW + 'px', top: b[1] * PH + 'px', width: (b[2] - b[0]) * PW + 'px', height: (b[3] - b[1]) * PH + 'px' }); return [q, { e, list: $('.list', e), to: demo[q], m: null, got: 0, bad: '', note: '', asked: false, busy: false }]; }));

  /* ---------- the camera: the whole table on a wide screen, one device at a time on a phone ---------- */
  const view = $('.view', root), set = $('.set', root);
  const aim = still => {
    const W = view.clientWidth, H = view.clientHeight, b = BOX[c], cx = (b[0] + b[2]) / 2 * PW, cy = (b[1] + b[3]) / 2 * PH, w = (b[2] - b[0]) * PW, h = (b[3] - b[1]) * PH; let s, x, y; const cover = Math.max(W / PW, H / PH);
    if (W < 760) { s = Math.max(cover, Math.min(W * .88 / w, H * .82 / h)); x = W / 2 - cx * s; y = H * .48 - cy * s; }
    else { s = cover * 1.035; x = (W - PW * s) / 2 - (cx - PW / 2) * s * .05; y = Math.max(H - PH * s, 112 - .28 * PH * s); }
    x = Math.min(0, Math.max(W - PW * s, x)); y = Math.min(0, Math.max(H - PH * s, y)); set.classList.toggle('still', !!still); set.style.setProperty('--s', s.toFixed(4)); set.style.setProperty('--x', x.toFixed(1) + 'px'); set.style.setProperty('--y', y.toFixed(1) + 'px'); if (still) void set.offsetWidth;
  };
  new ResizeObserver(() => aim(true)).observe(view);

  /* ---------- the screens ---------- */
  const clock = () => new Date().toLocaleTimeString('en-IE', { hour: '2-digit', minute: '2-digit', hour12: false });
  const time = () => { $('.push>time').textContent = $('.text header time').textContent = clock(); $('.push>small').textContent = new Date().toLocaleDateString('en-IE', { weekday: 'long', day: 'numeric', month: 'long' }); }; time(); setInterval(time, 10000);
  const empty = () => CHANNELS.forEach(q => { const d = D[q]; d.got = 0; d.list.replaceChildren(); if (q !== 'PUSH') d.list.append(el('p', 'none', q === 'EMAIL' ? 'Nothing yet.' : 'No texts yet.')); $('.cnt').textContent = 'No new mail'; });
  const arrive = (q, m) => {
    const d = D[q], none = $('.none', d.list), box = el('div', 'msg'); if (none) none.remove(); d.got++;
    if (q === 'EMAIL') { box.append(el('b', '', 'Gate desk'), el('time', '', clock()), el('p', '', m.text), el('small', '', 'to ' + m.to)); $('.cnt').textContent = d.got + ' new'; }
    if (q === 'SMS') box.append(el('p', '', m.text), el('time', '', clock()));
    if (q === 'PUSH') box.append(el('b', '', 'Gate desk'), el('time', '', 'now'), el('p', '', m.text));
    if (q === 'SMS') { d.list.append(box); while (d.list.children.length > 5) d.list.firstChild.remove(); } else { d.list.prepend(box); while (d.list.children.length > 3) d.list.lastChild.remove(); }
    if (!calm) { d.e.classList.remove('buzz'); void d.e.offsetWidth; d.e.classList.add('buzz'); }
  };

  /* ---------- the panel ---------- */
  const line = d => {
    const m = d.m, up = k.channels[c].up; if (d.bad) return d.bad; if (d.busy) return 'One moment.'; if (d.note) return d.note;
    if (!m) return k === real ? (real.ready(c, to.value.trim()) ? 'Ready.' : c === 'PUSH' ? 'First your browser has to allow it.' : 'We send a code first, to be sure it\'s yours.') : up ? 'Ready.' : `The ${NAME[c]} company is off. Send one and see.`;
    if (m.at === 'outbox') return 'Saved first, so it can\'t get lost.';
    if (m.at === 'topic' || m.at === 'slot') return m.fails ? `Try ${m.fails + 1} of 4 is next.` : 'Waiting for its turn.';
    if (m.at === 'sending' || m.at === 'orphan') return `Handing it to the ${NAME[c]} company. Try ${m.fails + 1} of 4.`;
    if (m.at === 'retry') return `No answer. Try ${m.fails + 1} of 4 in ${Math.max(1, Math.ceil((m.next - k.now) / 1000))} s.`;
    if (m.at === 'dlq') return k === real ? (m.problem || 'It didn\'t go through') + '. It is kept safe, not lost.' : 'Four tries failed. It is kept safe until the company works again.';
    const took = ((m.since - m.created) / 1000).toFixed(1); if (k !== real) return `Arrived after ${took} s.`;
    return real.service.real[c] ? `Handed over after ${took} s. Check your own ${{ EMAIL: 'inbox', SMS: 'phone', PUSH: 'notifications' }[c]}.` : `Done after ${took} s. This server is in test mode, so it stopped before the real sending.`;
  };
  const text = (e, t) => { if (e.textContent !== t) e.textContent = t; };
  const draw = () => {
    const d = D[c], m = d.m, dead = m && m.at === 'dlq', wait = m && m.at === 'retry', s = m ? STEP[m.at] : -1, need = k === real && !real.ready(c, to.value.trim());
    steps.forEach((li, i) => { const q = !m ? '' : i < s || m.at === 'done' ? 'done' : i === s ? (dead ? 'fail' : wait ? 'wait' : 'here') : ''; if (li.className !== q) li.className = q; });
    text(now, line(d)); now.classList.toggle('bad', !!d.bad || !!dead); text(sendB, need ? (c === 'PUSH' ? 'Allow push' : d.asked ? 'New code' : 'Send code') : 'Send ' + NAME[c]); sendB.disabled = d.busy; proofRow.hidden = !(need && d.asked);
    cut.hidden = $('#all').hidden = k === real; text(cut, `Switch the ${NAME[c]} company ${k.channels[c].up ? 'off' : 'on'}`); cut.setAttribute('aria-pressed', !k.channels[c].up);
  };
  const work = async (d, job) => { d.bad = d.note = ''; d.busy = true; draw(); try { await job(); } catch (e) { d.bad = e.message; } d.busy = false; draw(); };
  const say = () => words.value.trim() || DEFAULT;
  const send = q => {
    const d = D[q], a = (q === c ? to.value : d.to).trim(); d.bad = d.note = ''; if (!(q === 'PUSH')) d.bad = problem(q, q === 'SMS' ? a.replace(/\s/g, '') : a, say() + (k === real ? TEST[q] : '')) || ''; if (d.bad) return draw();
    if (k === practice) { d.m = k.send({ channel: q, to: a, text: say() }); return draw(); }
    if (q === 'PUSH' && !real.ready('PUSH')) return work(d, async () => { await real.allowPush(); d.note = 'Allowed. Now send yourself a message.'; });
    if (!real.ready(q, a)) return work(d, async () => { await real.askCode(q, a); d.asked = true; d.note = q === 'EMAIL' ? 'We sent a code to that inbox.' : 'We sent a code to that phone.'; });
    return work(d, async () => { d.m = null; d.m = await real.send({ channel: q, to: a, text: say() }); });
  };
  const pick = q => {
    D[c].to = to.value; c = q; tabs.forEach(b => b.setAttribute('aria-pressed', b.dataset.c === q)); $('#to-label').textContent = LABEL[q]; to.value = D[q].to; to.readOnly = q === 'PUSH'; to.inputMode = { EMAIL: 'email', SMS: 'tel', PUSH: 'text' }[q]; to.placeholder = { EMAIL: 'you@example.com', SMS: '+353871234567', PUSH: '' }[q]; code.value = ''; aim(); draw();
  };
  const EXPLAIN = $('#explain').textContent;
  const setMode = m => {
    k = m === 'real' ? real : practice; modes.forEach(b => b.setAttribute('aria-pressed', b.dataset.m === m)); CHANNELS.forEach(q => Object.assign(D[q], { m: null, bad: '', note: '', asked: false, to: k === real ? (q === 'PUSH' ? 'This browser' : '') : demo[q] })); to.value = D[c].to; empty(); pick(c);
    $('#explain').textContent = k !== real ? EXPLAIN : Object.values(real.service.real).some(Boolean) ? 'Now it goes to your own inbox, phone and browser. We send a code first, so nobody can use this to write to strangers. The message says that it is a test.' : 'This server is in test mode. It does everything except the last step, the real sending.'; draw();
  };
  $('#ask').addEventListener('submit', e => { e.preventDefault(); send(c); });
  $('#confirm').addEventListener('click', () => work(D[c], async () => { await real.confirm(c, to.value.trim(), code.value.trim()); D[c].asked = false; code.value = ''; D[c].note = 'Confirmed. Now send yourself a message.'; }));
  code.addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); $('#confirm').click(); } });
  to.addEventListener('input', () => { const d = D[c]; d.to = to.value; d.bad = d.note = ''; d.asked = false; if (k === real) d.m = null; draw(); }); words.addEventListener('input', () => { D[c].bad = ''; draw(); });
  tabs.forEach(b => b.addEventListener('click', () => pick(b.dataset.c))); CHANNELS.forEach(q => D[q].e.addEventListener('click', () => pick(q))); modes.forEach(b => b.addEventListener('click', () => setMode(b.dataset.m)));
  $('#all').addEventListener('click', () => { CHANNELS.forEach(send); if (view.clientWidth < 760 && !calm) CHANNELS.forEach((q, i) => setTimeout(() => pick(q), i * 1500)); });
  cut.addEventListener('click', () => { const up = !k.channels[c].up; k.flip(c, up); if (up) k.putBack(c); else if (!D[c].m || D[c].m.at === 'done') D[c].m = null; draw(); });
  findService().then(s => { if (!s) { modes[1].textContent = 'For real: not yet'; return; } real = new RealService(s); modes[1].disabled = false; });

  let before = performance.now(); setInterval(() => { const n = performance.now(), dt = Math.min(1000, n - before); before = n; if (!k.messages.length && !D[c].busy) return; k.tick(dt); for (const e of k.drain()) if (e.type === 'sent') arrive(e.m.channel, e.m); draw(); }, 100);
  to.value = demo.EMAIL; empty(); pick('EMAIL'); aim(true); window.Gate.devices = { practice, pick };
})();
