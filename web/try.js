/* The test counter: a computer, a phone and a tablet.
   In practice mode they get demo messages from a kitchen in the browser (kitchen.js), and nothing is really sent.
   For real, they follow messages that the service sends to the visitor (real.js). */
(() => {
  const { Kitchen, RealKitchen, findService, CHANNELS, problem } = window.Pizza, $ = (s, r = document) => r.querySelector(s), root = $('#try'); if (!root) return;
  const el = (tag, cls, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; };
  const practice = new Kitchen(), words = $('#words'), calm = matchMedia('(prefers-reduced-motion:reduce)').matches; practice.count = 1; let k = practice, real = null;
  const SERVICE = { EMAIL: 'email', SMS: 'text', PUSH: 'push' }, STEP = { spike: 0, rail: 1, oven: 2, hook: 2, tray: 2, gone: 3 };
  const clock = () => new Date().toLocaleTimeString('en-IE', { hour: '2-digit', minute: '2-digit', hour12: false });
  const devs = CHANNELS.map(c => { const e = $(`.dev[data-c=${c}]`); return { c, e, to: $('input', e), list: $('.list', e), now: $('.now', e), steps: [...e.querySelectorAll('.steps li')], cut: $('.cut', e), order: null, got: 0, bad: '', asked: false, busy: false }; });
  devs.forEach(d => { // the row for the six digit code, only used for real
    d.proof = el('div', 'proof'); d.proof.hidden = true; d.code = el('input'); Object.assign(d.code, { maxLength: 6, inputMode: 'numeric', autocomplete: 'one-time-code', placeholder: 'Six digit code', id: 'code-' + d.c.toLowerCase() }); d.code.setAttribute('aria-label', 'Six digit code');
    const b = el('button', 'btn', 'Confirm'); b.type = 'button'; b.addEventListener('click', () => work(d, async () => { await real.confirm(d.c, d.to.value.trim(), d.code.value.trim()); d.asked = false; d.code.value = ''; d.say = 'Confirmed. Now send yourself a message.'; })); d.proof.append(d.code, b); $('.send', d.e).after(d.proof);
  });

  const arrive = (d, o) => {
    const none = $('.none', d.list); if (none) none.remove(); d.got++; let m;
    if (d.c === 'EMAIL') { m = el('div', 'msg'); m.append(el('b', '', 'Nitish\'s kitchen'), el('time', '', clock()), el('p', '', o.text), el('small', '', 'to ' + o.to)); $('.cnt', d.e).textContent = d.got + ' new'; }
    if (d.c === 'SMS') { m = el('div', 'msg'); m.append(el('p', '', o.text), el('time', '', clock())); }
    if (d.c === 'PUSH') { m = el('div', 'msg'); m.append(el('b', '', 'Nitish\'s kitchen'), el('time', '', 'now'), el('p', '', o.text)); }
    if (d.c === 'SMS') { d.list.append(m); while (d.list.children.length > 4) d.list.firstChild.remove(); } else { d.list.prepend(m); while (d.list.children.length > 3) d.list.lastChild.remove(); }
    if (!calm) { d.e.classList.remove('buzz'); void d.e.offsetWidth; d.e.classList.add('buzz'); }
  };
  const line = d => {
    const o = d.order; if (d.bad) return d.bad; if (d.busy) return 'One moment.'; if (d.say) return d.say; if (!o && k === real) return !real.ready(d.c, d.to.value.trim()) ? (d.c === 'PUSH' ? 'First your browser has to allow it.' : 'We send a code first, to be sure it\'s yours.') : 'Ready.'; if (!o) return k.ovens[d.c].up ? 'Ready.' : `The ${SERVICE[d.c]} service is down. Send one and see.`;
    const ahead = k.orders.filter(q => q.channel === d.c && q !== o && ['spike', 'rail', 'hook', 'oven'].includes(q.at)).length, more = ahead ? ` ${ahead} more on the way.` : '';
    if (o.at === 'spike') return 'Saved first, so it can\'t get lost.';
    if (o.at === 'rail') return o.fails ? `Try ${o.fails + 1} of 4 is next.` : 'Waiting its turn.';
    if (o.at === 'oven') return `Handing it to the ${SERVICE[d.c]} service. Try ${o.fails + 1} of 4.`;
    if (o.at === 'hook') return `No answer. Try ${o.fails + 1} of 4 in ${Math.max(1, Math.ceil((o.next - k.now) / 1000))} s.${more}`;
    if (o.at === 'tray' && k === real) return (o.problem || 'It didn\'t go through') + '. It is kept safe, not lost.';
    if (o.at === 'tray') return 'Four tries failed. It is kept safe until the service works again.';
    const took = ((o.since - o.created) / 1000).toFixed(1); if (k === real) return real.service.real[d.c] ? `Handed over after ${took} s. Check your own ${{ EMAIL: 'inbox', SMS: 'phone', PUSH: 'notifications' }[d.c]}.` : `Done after ${took} s. This server is in test mode, so it stopped before the real sending.`;
    return `Arrived after ${took} s.${more}`;
  };
  const draw = () => {
    for (const d of devs) {
      const o = d.order, dead = o && o.at === 'tray', wait = o && o.at === 'hook', s = o ? STEP[o.at] : -1;
      d.steps.forEach((li, i) => { const c = !o ? '' : i < s || o.at === 'gone' ? 'done' : i === s ? (dead ? 'fail' : wait ? 'wait' : 'here') : ''; if (li.className !== c) li.className = c; });
      const t = line(d); if (d.now.textContent !== t) d.now.textContent = t; d.now.classList.toggle('bad', !!d.bad || !!dead);
      const need = k === real && !real.ready(d.c, d.to.value.trim()), b = $('.send', d.e), says = need ? (d.c === 'PUSH' ? 'Allow push' : d.asked ? 'New code' : 'Send code') : 'Send ' + SERVICE[d.c]; if (b.textContent !== says) b.textContent = says; b.disabled = d.busy; d.proof.hidden = !(need && d.asked);
      const up = k.ovens[d.c].up, label = !up ? `Repair the ${SERVICE[d.c]} service` : `Break the ${SERVICE[d.c]} service`; if (d.cut.textContent !== label) { d.cut.textContent = label; d.cut.setAttribute('aria-pressed', !up); d.e.classList.toggle('down', !up); }
    }
  };
  const work = async (d, job) => { d.bad = d.say = ''; d.busy = true; draw(); try { await job(); } catch (e) { d.bad = e.message; } d.busy = false; draw(); };
  const sendReal = d => {
    const to = d.to.value.trim(), text = words.value.trim() || 'Your pizza is ready to collect.'; d.bad = d.c === 'PUSH' ? '' : problem(d.c, to) || ''; if (d.bad) return draw();
    if (d.c === 'PUSH' && !real.ready('PUSH')) return work(d, async () => { await real.allowPush(); d.say = 'Allowed. Now send yourself a message.'; });
    if (!real.ready(d.c, to)) return work(d, async () => { await real.askCode(d.c, to); d.asked = true; d.say = d.c === 'EMAIL' ? 'We sent a code to that inbox.' : 'We sent a code to that phone.'; });
    return work(d, async () => { d.order = null; d.order = await real.send({ channel: d.c, to, text }); });
  };
  const send = d => { if (k === real) return sendReal(d); const to = d.to.value.trim(); d.bad = d.c === 'SMS' ? problem('SMS', to.replace(/\s/g, '')) || '' : problem(d.c, to) || ''; if (!d.bad) d.order = k.send({ channel: d.c, to, text: words.value.trim() || 'Your pizza is ready to collect.' }); draw(); };
  devs.forEach(d => {
    $('.send', d.e).addEventListener('click', () => send(d)); d.to.addEventListener('input', () => { d.bad = d.say = ''; d.asked = false; if (k === real) d.order = null; draw(); });
    d.cut.addEventListener('click', () => { const up = !k.ovens[d.c].up; k.flip(d.c, up); if (up) k.putBack(d.c); else if (!d.order || d.order.at === 'gone') d.order = null; draw(); });
  });
  const tabs = [...root.querySelectorAll('.pick button')], pick = c => { tabs.forEach(b => b.setAttribute('aria-pressed', b.dataset.c === c)); devs.forEach(d => d.e.classList.toggle('pickd', d.c === c)); };
  tabs.forEach(b => b.addEventListener('click', () => pick(b.dataset.c)));
  $('#all').addEventListener('click', () => { devs.forEach(send); $('.desk').scrollIntoView({ block: innerWidth < 760 ? 'start' : 'nearest', behavior: calm ? 'auto' : 'smooth' }); });
  const EXPLAIN = $('#explain').textContent, modes = [...root.querySelectorAll('.mode button')], demo = devs.map(d => d.to.value);
  const setMode = m => {
    k = m === 'real' ? real : practice; root.classList.toggle('real', k === real); modes.forEach(b => b.setAttribute('aria-pressed', b.dataset.m === m));
    devs.forEach((d, i) => { d.order = null; d.bad = d.say = ''; d.asked = false; d.got = 0; d.to.value = k === real ? (d.c === 'PUSH' ? 'This browser' : '') : demo[i]; d.to.placeholder = { EMAIL: 'you@example.com', SMS: '+353871234567', PUSH: '' }[d.c]; d.list.replaceChildren(); if (d.c !== 'PUSH') d.list.append(el('p', 'none', d.c === 'EMAIL' ? 'No mail yet.' : 'No texts yet.')); }); $('.cnt').textContent = '0 new';
    $('#explain').textContent = k !== real ? EXPLAIN : Object.values(real.service.real).some(Boolean) ? 'Now it is your own inbox, phone and browser. We send a code first, so nobody can use this to write to strangers.' : 'This server is in test mode. It does everything except the last step, the real sending.'; draw();
  };
  modes.forEach(b => b.addEventListener('click', () => setMode(b.dataset.m)));
  findService().then(s => { if (!s) { modes[1].textContent = 'For real: not live yet'; return; } real = new RealKitchen(s); modes[1].disabled = false; });
  const time = () => { const n = new Date(); $('.push time').textContent = clock(); $('.text header i').textContent = clock(); $('.push small').textContent = n.toLocaleDateString('en-IE', { weekday: 'long', day: 'numeric', month: 'long' }); }; time(); setInterval(time, 15000);
  let before = performance.now(); setInterval(() => { const n = performance.now(), dt = Math.min(1000, n - before); before = n; if (!k.orders.length && !devs.some(d => d.busy)) return; for (let t = 0; t < dt; t += 100) k.tick(Math.min(100, dt - t)); for (const e of k.drain()) if (e.type === 'sent') arrive(devs.find(d => d.c === e.order.channel), e.order); draw(); }, 100);
  window.Pizza.test = practice;
})();
