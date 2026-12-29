/* "Now send your own": a demo account, the people on its list, the draft, and what became of each message.
   What happens is decided in accounts.js. This file only shows it. */
(() => {
  const root = document.querySelector('#yours'); if (!root) return; const { SimAccounts, RealAccounts, findService, STOP } = window.Gate, $ = (s, r = root) => r.querySelector(s), calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
  const el = (tag, cls, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; }, button = (cls, text, act) => { const b = el('button', cls, text); b.type = 'button'; b.addEventListener('click', act); return b; };
  const KIND = { EMAIL: 'Email', SMS: 'Text', PUSH: 'Push' }, STEP = { outbox: 'Saved', topic: 'In line', slot: 'In line', sending: 'Sending', orphan: 'Sending', retry: 'Trying again', done: 'Arrived', dlq: 'Not delivered' };
  const STAMP = { YES: 'Said yes', NO: 'Said no', BOUNCED: 'Gone' };
  let a = new SimAccounts(), picked = new Set(), unsure = [], tapKey = null, wished = '';

  /* ---------- the log on the right ---------- */
  const log = $('.log ol'), follow = book => { book.wrote = c => { const li = el('li', c.status >= 400 || c.status === 'DLQ' ? 'bad' : ''), top = el('p', 'call'); top.append(el('b', '', c.method), el('span', '', c.path), el('i', '', c.status)); li.append(top, el('p', '', c.text)); if (c.code) { const b = el('button', 'link', 'Show the code'); b.type = 'button'; b.dataset.code = c.code; li.append(b); } const none = $('.none', log); if (none) none.remove(); log.append(li); while (log.children.length > 40) log.firstChild.remove(); log.scrollTo({ top: log.scrollHeight, behavior: calm ? 'auto' : 'smooth' }); }; };
  follow(a);
  const says = (box, text, bad = true) => { const p = $(box + ' .says-so'); p.textContent = text; p.classList.toggle('bad', bad && !!text); };
  const act = async (box, job) => { says(box, ''); try { return await job(); } catch (e) { says(box, e.message); } finally { draw(); } };

  /* ---------- logging in ---------- */
  $('#door').addEventListener('submit', e => { e.preventDefault(); act('#door', async () => { await a.login($('#myname').value || 'Nitish'); welcome(); }); });
  const welcome = () => { $('#door').hidden = true; $('#crew').hidden = $('#pen').hidden = false; $('#hello').textContent = `Hello ${a.me.name}. Who should hear from you?`; draw(); };

  /* ---------- the people, as luggage tags ---------- */
  const tags = $('.tags'), made = new Map();
  const tag = p => {
    const li = el('li', 'tag'), side = el('div', 'side'); li.dataset.c = p.channel; const top = el('label', 'whom'), box = el('input'); box.type = 'checkbox'; box.addEventListener('change', () => { box.checked ? picked.add(p) : picked.delete(p); draw(); });
    top.append(box, el('b', '', p.name), el('span', '', p.address || 'Their browser')); li.append(el('em', '', KIND[p.channel]), top, el('strong', 'stamp'), side, button('x', '×', () => act('#crew', async () => { await a.remove(p); picked.delete(p); }))); $('.x', li).setAttribute('aria-label', `Take ${p.name} off the list`); return { li, box, side, stamp: $('.stamp', li), was: '' };
  };
  const people = () => {
    for (const p of a.people) {
      let t = made.get(p); if (p.removed) { if (t) { t.li.remove(); made.delete(p); } continue; } if (!t) { made.set(p, t = tag(p)); tags.append(t.li); }
      if (t.was !== p.answer) {
        const before = t.was; t.was = p.answer; t.li.dataset.a = p.answer; t.stamp.textContent = STAMP[p.answer] || ''; t.side.replaceChildren(); if (p.answer === 'YES') picked.add(p); else picked.delete(p);
        if (p.answer === 'INVITED') t.side.append(el('p', '', `On ${p.name}'s ${{ EMAIL: 'computer', SMS: 'phone', PUSH: 'phone' }[p.channel]}:`), el('p', 'bubble', `${a.me.name} would like to send you messages. Yes or no?`), ...(p.invite || a.simulated ? [button('btn mini', 'Yes', () => act('#crew', () => a.answer(p, true))), button('btn mini', 'No', () => act('#crew', () => a.answer(p, false)))] : [el('p', '', 'Waiting for their answer.')]));
        if (p.answer === 'YES') t.side.append(button('link', 'Press their stop link', () => act('#crew', () => a.answer(p, false))));
        if (p.answer === 'NO') t.side.append(el('p', '', 'You can\'t ask again. Only they can change it.'), button('link', 'Press yes after all', () => act('#crew', () => a.answer(p, true))));
        if (p.answer === 'BOUNCED') t.side.append(el('p', '', 'The message came back, so nothing more goes to this address.'));
        if (before && !calm) t.stamp.animate([{ transform: 'rotate(-7deg) scale(2.1)', opacity: 0 }, { transform: 'rotate(-7deg) scale(.94)', opacity: 1, offset: .7 }, { transform: 'rotate(-7deg)', opacity: 1 }], { duration: 260, easing: 'cubic-bezier(.3,0,.2,1)' });
      }
      t.box.disabled = p.answer !== 'YES'; t.box.checked = picked.has(p);
    }
    $('#three').hidden = a.people.length > 0;
  };
  $('#three').addEventListener('click', () => act('#crew', async () => { await a.add({ name: 'Aoife', channel: 'EMAIL', address: 'aoife@example.com' }); await a.add({ name: 'Ravi', channel: 'SMS', address: '+353870000101' }); const d = await a.add({ name: 'Dara', channel: 'SMS', address: '+353870000000' }); await a.answer(d, true); says('#crew', 'Dara said yes, but he has a new number since then. Press yes for the other two.', false); }));
  const kind = $('#kind'), where = $('#where'), hint = () => { where.disabled = kind.value === 'PUSH'; where.placeholder = { EMAIL: 'mam@example.com', SMS: '+353870000102', PUSH: 'Comes with their yes' }[kind.value]; where.inputMode = kind.value === 'SMS' ? 'tel' : 'email'; if (where.disabled) where.value = ''; }; kind.addEventListener('change', hint); hint();
  $('#add').addEventListener('submit', e => { e.preventDefault(); act('#crew', async () => { await a.add({ name: $('#who').value, channel: kind.value, address: where.value }); $('#who').value = where.value = ''; }); });

  /* ---------- the draft ---------- */
  const words = $('#mine'), chips = $('.unsure');
  $('#ghost').addEventListener('click', async () => { const b = $('#ghost'); b.disabled = true; b.textContent = 'Writing'; await act('#pen', async () => { wished = $('#wish').value.trim() || $('#wish').placeholder; $('#wish').value = wished; const d = await a.draft(wished); words.value = d.text; unsure = [...d.added]; tapKey = null; }); b.disabled = false; b.textContent = 'Write it for me'; });
  words.addEventListener('input', () => { unsure = unsure.filter(f => words.value.includes(f)); tapKey = null; draw(); });
  /** Takes out the sentence with the made-up part in it. */
  const without = f => { const parts = words.value.match(/[^.!?]+(?:[.!?](?!\s|$)[^.!?]*)*[.!?]*\s*/g) || [words.value]; words.value = parts.filter(s => !s.includes(f)).join('').trim(); };
  const doubts = () => { const key = unsure.join('|'); if (chips.dataset.k === key) return; chips.dataset.k = key; chips.replaceChildren(...unsure.map(f => { const li = el('li'), p = el('p'); p.append(el('mark', '', f), ' You never said that.'); li.append(p, button('btn mini', 'It\'s right', () => { unsure = unsure.filter(x => x !== f); draw(); }), button('btn mini', 'Take it out', () => { without(f); unsure = unsure.filter(x => x !== f && words.value.includes(x)); draw(); })); return li; })); };
  const send = $('#gone'), cut = $('#cutsms');
  send.addEventListener('click', () => act('#pen', async () => { const list = a.people.filter(p => picked.has(p) && p.answer === 'YES' && !p.removed), key = tapKey || (tapKey = Math.random().toString(36).slice(2) + Date.now().toString(36)); await a.send({ people: list, text: words.value.trim(), key }); $('#went').hidden = false; }));
  cut.addEventListener('click', () => { const up = a.cut('SMS'); a.note('PUT', '/admin/channels/SMS', 204, up ? 'The text company is back.' : 'The text company is off. Send something and watch it try again.', up ? null : 'breaker'); draw(); });

  /* ---------- what became of it ---------- */
  const went = $('.went'), rows = new Map(); let count = -1;
  const results = () => {
    const m = a.mailings[0]; if (!m) return; if (went.dataset.m !== m.id) { went.dataset.m = m.id; rows.clear(); went.replaceChildren(); $('.sent-text').textContent = m.text; } const all = a.status(m);
    all.forEach(l => { const who = l.receiver || l.p.id; let r = rows.get(who); if (!r) { const li = el('li'); li.append(el('b', '', l.name), el('em', '', KIND[l.channel]), el('span', 'bar'), el('span', 'st')); went.append(li); rows.set(who, r = li); } const s = STEP[l.at] || l.status; if (r.dataset.at !== l.at || $('.st', r).dataset.t !== String(l.tries)) { r.dataset.at = l.at; $('.st', r).dataset.t = l.tries; $('.st', r).textContent = l.at === 'dlq' ? l.problem : l.at === 'retry' ? `Try ${l.tries} failed, waiting ${2 ** l.tries} seconds` : s; } });
    const ok = all.filter(l => l.status === 'SENT').length, bad = all.filter(l => l.status === 'DLQ' || l.status === 'BOUNCED').length, again = all.filter(l => l.status === 'DLQ' && l.p.answer === 'YES').length, b = $('#retry'); b.hidden = !again; b.textContent = `Send it again to the ${again} who didn't get it`;
    const t = ok + bad < all.length ? `${ok} of ${all.length} have it.` : bad ? `${ok} ${ok === 1 ? 'has' : 'have'} it, ${bad} ${bad === 1 ? 'doesn\'t' : 'don\'t'}. You can see who, and why.` : `${all.length === 1 ? 'It arrived.' : 'All ' + all.length + ' have it.'}`; if ($('#sum').textContent !== t) $('#sum').textContent = t; if (count !== a.mailings.length) { count = a.mailings.length; }
  };
  $('#retry').addEventListener('click', () => act('#went', () => a.retry(a.mailings[0])));

  const draw = () => {
    if (!a.me) return; people(); doubts(); const list = a.people.filter(p => picked.has(p) && p.answer === 'YES' && !p.removed), text = words.value, sms = list.some(p => p.channel === 'SMS'), room = 160 - STOP;
    $('.room').textContent = !text ? '' : sms ? `${text.length} of ${room} characters. The stop link needs the other ${STOP}.` : `${text.length} characters`; $('.room').classList.toggle('bad', sms && text.length > room);
    send.disabled = !list.length || !text.trim() || unsure.length > 0; send.textContent = unsure.length ? 'Check the marked part first' : list.length ? `Send to ${list.length === 1 ? list[0].name : list.length + ' people'}` : 'Nobody has said yes yet';
    cut.hidden = !a.cut; if (a.cut) cut.textContent = `Switch the text company ${a.svc.channels.SMS.up ? 'off' : 'on'}`; results();
  };
  let last = performance.now(); setInterval(() => { const now = performance.now(), dt = Math.min(1000, now - last); last = now; if (a.me && a.busy) a.tick(dt).then(draw); }, 120); // draw afterwards: the last answer of the server is the one that ends the waiting

  findService().then(async s => { if (!s || a.me) return; a = new RealAccounts(s); follow(a); $('#where-it-runs').textContent = 'This page has its real server behind it. A demo account uses all of it, and stops just before the companies that would really send.'; if (await a.resume()) welcome(); });
  window.Gate.mine = { draw, get book() { return a; }, picked };
})();
