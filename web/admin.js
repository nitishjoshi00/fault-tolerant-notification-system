/* The dashboard. The key stays in this tab's memory: reload the page and it is gone. */
(() => {
  const $ = s => document.querySelector(s), { call } = window.Pizza, NAME = { EMAIL: 'Email', SMS: 'Text', PUSH: 'Push' }; let key = '', picked = null, timer;
  const el = (tag, cls, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; };
  const admin = (method, path, body) => call(method, 'admin/' + path, body, { 'X-Admin-Key': key });
  const say = (t, bad) => { $('#says').textContent = t; $('#says').classList.toggle('bad', !!bad); };
  const act = async (job, done) => { try { const r = await job(); say(done(r)); await load(); } catch (e) { say(e.message, true); } };
  const row = cells => { const tr = el('tr'); tr.append(...cells.map(c => { const td = el('td'); td.append(c ?? ''); return td; })); return tr; };
  const when = t => new Date(t).toLocaleTimeString('en-IE');

  /* Redraws only when something changed, and gives the keyboard focus back to the button that had it. */
  const drawn = {}; const fresh = (name, data, box, draw) => { const now = JSON.stringify(data); if (drawn[name] === now) return; drawn[name] = now; const at = [...box.querySelectorAll('button')].indexOf(document.activeElement); draw(data); if (at >= 0) (box.querySelectorAll('button')[at] || document.body).focus(); };
  const channels = list => $('#channels').replaceChildren(...list.map(c => {
    const a = el('article', c.up ? '' : 'off'), dl = el('dl'), dead = c.counts.DLQ || 0; a.dataset.c = c.channel;
    for (const [k, v] of [['Sent', c.counts.SENT || 0], ['On the way', (c.counts.PENDING || 0) + (c.counts.PROCESSING || 0) + (c.counts.RETRYING || 0)], ['Gave up (DLQ)', dead], ['Circuit breaker', c.breaker.toLowerCase().replace('_', ' ')]]) dl.append(el('dt', '', k), el('dd', '', v));
    const back = el('button', 'btn hot', `Put ${dead} back`), flip = el('button', 'btn', c.up ? 'Switch off' : 'Switch on'); back.type = flip.type = 'button'; back.disabled = !dead;
    back.onclick = () => act(() => admin('POST', `channels/${c.channel}/requeue`), r => `${r.requeued} put back.`); flip.onclick = () => act(() => admin('PUT', `channels/${c.channel}`, { up: !c.up }), () => `${NAME[c.channel]} is ${c.up ? 'off' : 'on'}.`);
    a.append(el('h3', '', NAME[c.channel] + (c.up ? '' : ', off')), dl, back, flip); return a;
  }));
  const one = async () => {
    if (!picked) return; const [n] = await call('GET', 'notifications?ids=' + picked); if (!n) return; $('#one').hidden = false; $('#again').hidden = n.status !== 'DLQ';
    $('#tries').replaceChildren(el('li', '', `${when(n.createdAt)}  saved, ${NAME[n.channel]} to ${n.recipient}`), ...n.attempts.map(a => el('li', '', `${when(a.at)}  ${a.outcome.toLowerCase()} in ${a.durationMs} ms${a.error ? ': ' + a.error : ''}`)));
  };
  const load = async () => {
    const [b, log] = await Promise.all([admin('GET', 'board'), admin('GET', 'audit')]); fresh('channels', b.channels, $('#channels'), channels);
    fresh('newest', b.newest, $('#new'), list => $('#new').replaceChildren(...list.map(n => { const i = el('button', '', n.id.slice(0, 8)); i.type = 'button'; i.onclick = () => { picked = n.id; one(); }; return row([i, NAME[n.channel], n.recipient, el('span', 'st ' + n.status, n.status), String(n.retryCount), n.lastError]); })));
    $('#log').replaceChildren(...log.map(l => row([when(l.createdAt), l.action.toLowerCase().replaceAll('_', ' '), [l.detail, l.notificationId && l.notificationId.slice(0, 8)].filter(Boolean).join(', ')]))); await one();
  };
  $('#again').onclick = () => act(() => admin('POST', `notifications/${picked}/requeue`), () => 'Put back.');
  $('#in').addEventListener('submit', async e => {
    e.preventDefault(); key = $('#key').value; clearInterval(timer);
    try { await load(); $('#office').hidden = false; $('#in').hidden = true; $('#key').value = ''; say(''); timer = setInterval(() => load().catch(x => say(x.message, true)), 2000); } catch (x) { say(x.status === 401 ? 'That\'s not the key.' : x.message, true); }
  });
})();
