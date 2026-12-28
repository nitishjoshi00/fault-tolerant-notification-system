/* The test counter: a computer, a phone and a tablet that receive demo messages.
   It uses the same rules as the kitchen below (kitchen.js), with a kitchen of its own. Nothing is really sent. */
(() => {
  const { Kitchen, CHANNELS, problem } = window.Pizza, $ = (s, r = document) => r.querySelector(s), root = $('#try'); if (!root) return;
  const el = (tag, cls, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; };
  const k = new Kitchen(), words = $('#words'), calm = matchMedia('(prefers-reduced-motion:reduce)').matches; k.count = 1;
  const SERVICE = { EMAIL: 'email', SMS: 'text', PUSH: 'push' }, STEP = { spike: 0, rail: 1, oven: 2, hook: 2, tray: 2, gone: 3 };
  const clock = () => new Date().toLocaleTimeString('en-IE', { hour: '2-digit', minute: '2-digit', hour12: false });
  const devs = CHANNELS.map(c => { const e = $(`.dev[data-c=${c}]`); return { c, e, to: $('input', e), list: $('.list', e), now: $('.now', e), steps: [...e.querySelectorAll('.steps li')], cut: $('.cut', e), order: null, got: 0, bad: '' }; });

  const arrive = (d, o) => {
    const none = $('.none', d.list); if (none) none.remove(); d.got++; let m;
    if (d.c === 'EMAIL') { m = el('div', 'msg'); m.append(el('b', '', 'Nitish\'s kitchen'), el('time', '', clock()), el('p', '', o.text), el('small', '', 'to ' + o.to)); $('.cnt', d.e).textContent = d.got + ' new'; }
    if (d.c === 'SMS') { m = el('div', 'msg'); m.append(el('p', '', o.text), el('time', '', clock())); }
    if (d.c === 'PUSH') { m = el('div', 'msg'); m.append(el('b', '', 'Nitish\'s kitchen'), el('time', '', 'now'), el('p', '', o.text)); }
    if (d.c === 'SMS') { d.list.append(m); while (d.list.children.length > 4) d.list.firstChild.remove(); } else { d.list.prepend(m); while (d.list.children.length > 3) d.list.lastChild.remove(); }
    if (!calm) { d.e.classList.remove('buzz'); void d.e.offsetWidth; d.e.classList.add('buzz'); }
  };
  const line = d => {
    const o = d.order; if (d.bad) return d.bad; if (!o) return k.ovens[d.c].up ? 'Ready.' : `The ${SERVICE[d.c]} service is down. Send one and see.`;
    const ahead = k.orders.filter(q => q.channel === d.c && q !== o && ['spike', 'rail', 'hook', 'oven'].includes(q.at)).length, more = ahead ? ` ${ahead} more on the way.` : '';
    if (o.at === 'spike') return 'Saved first, so it can\'t get lost.';
    if (o.at === 'rail') return o.fails ? `Try ${o.fails + 1} of 4 is next.` : 'Waiting its turn.';
    if (o.at === 'oven') return `Handing it to the ${SERVICE[d.c]} service. Try ${o.fails + 1} of 4.`;
    if (o.at === 'hook') return `No answer. Try ${o.fails + 1} of 4 in ${Math.max(1, Math.ceil((o.next - k.now) / 1000))} s.${more}`;
    if (o.at === 'tray') return 'Four tries failed. It is kept safe until the service works again.';
    return `Arrived after ${((o.since - o.created) / 1000).toFixed(1)} s.${more}`;
  };
  const draw = () => {
    for (const d of devs) {
      const o = d.order, dead = o && o.at === 'tray', wait = o && o.at === 'hook', s = o ? STEP[o.at] : -1;
      d.steps.forEach((li, i) => { const c = !o ? '' : i < s || o.at === 'gone' ? 'done' : i === s ? (dead ? 'fail' : wait ? 'wait' : 'here') : ''; if (li.className !== c) li.className = c; });
      const t = line(d); if (d.now.textContent !== t) d.now.textContent = t; d.now.classList.toggle('bad', !!d.bad || !!dead);
      const up = k.ovens[d.c].up, label = !up ? `Repair the ${SERVICE[d.c]} service` : `Break the ${SERVICE[d.c]} service`; if (d.cut.textContent !== label) { d.cut.textContent = label; d.cut.setAttribute('aria-pressed', !up); d.e.classList.toggle('down', !up); }
    }
  };
  const send = d => { const to = d.to.value.trim(); d.bad = d.c === 'SMS' ? problem('SMS', to.replace(/\s/g, '')) || '' : problem(d.c, to) || ''; if (!d.bad) d.order = k.send({ channel: d.c, to, text: words.value.trim() || 'Your pizza is ready to collect.' }); draw(); };
  devs.forEach(d => {
    $('.send', d.e).addEventListener('click', () => send(d)); d.to.addEventListener('input', () => { d.bad = ''; });
    d.cut.addEventListener('click', () => { const up = !k.ovens[d.c].up; k.flip(d.c, up); if (up) k.putBack(d.c); else if (!d.order || d.order.at === 'gone') d.order = null; draw(); });
  });
  const tabs = [...root.querySelectorAll('.pick button')], pick = c => { tabs.forEach(b => b.setAttribute('aria-pressed', b.dataset.c === c)); devs.forEach(d => d.e.classList.toggle('pickd', d.c === c)); };
  tabs.forEach(b => b.addEventListener('click', () => pick(b.dataset.c)));
  $('#all').addEventListener('click', () => { devs.forEach(send); $('.desk').scrollIntoView({ block: innerWidth < 760 ? 'start' : 'nearest', behavior: calm ? 'auto' : 'smooth' }); });
  const time = () => { const n = new Date(); $('.push time').textContent = clock(); $('.text header i').textContent = clock(); $('.push small').textContent = n.toLocaleDateString('en-IE', { weekday: 'long', day: 'numeric', month: 'long' }); }; time(); setInterval(time, 15000);
  let before = performance.now(); setInterval(() => { const n = performance.now(), dt = Math.min(1000, n - before); before = n; if (!k.orders.length) return; for (let t = 0; t < dt; t += 100) k.tick(Math.min(100, dt - t)); for (const e of k.drain()) if (e.type === 'sent') arrive(devs.find(d => d.c === e.order.channel), e.order); draw(); }, 100);
  window.Pizza.test = k;
})();
