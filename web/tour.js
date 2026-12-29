/* "Walk me through": nine stops, like the nine slides I showed at work. The arrow keys work too, so the page can stand in for the slides. */
(() => {
  const bar = document.querySelector('#tour'), { page, hall, why, map } = window.Gate; if (!bar || !page) return; const $ = s => document.querySelector(s), calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
  const clampTop = y => Math.max(58, Math.min(y, 90)), top = s => { const e = $(s); return e.getBoundingClientRect().top + scrollY; }, step = i => { const f = $('#floor'), vh = $('#stage').clientHeight; return top('#floor') + vh * .9 * i + vh * .3; }, see = s => { const r = $(s).getBoundingClientRect(); return Math.max(0, r.top + scrollY - clampTop((innerHeight - r.height) / 2)); };
  const STOPS = [
    ['Who I am', 'I\'m Nitish. This project sends notifications, and its promise is that none is lost without anybody noticing.', () => 0],
    ['The problem', 'A simple loop forgets. Watch what each side still knows after a power cut.', () => see('.boards'), () => { why.reset(); return setTimeout(() => { if (!why.state.broken) why.pull(); }, 3300); }],
    ['The whole system', 'Three lines, one for each kind of message. One of them rides along now.', () => see('.route'), () => { map.grow(false); return setTimeout(() => { if (!map.state.riding) map.ride(); }, 500); }],
    ['Saved first', 'The message and its ticket are saved together, and then the answer is 202.', () => step(1)],
    ['Not twice', 'Kafka can hand out the same message twice. One update in the database decides who sends it.', () => step(4)],
    ['Try again', 'A failed message waits 2, 4 and 8 seconds beside the main belt. The others carry on.', () => step(6)],
    ['Dead letters', 'After four tries it is kept with the reason. I get an alert, and the sender can see it.', () => step(7)],
    ['I broke it on purpose', '300 messages, with Kafka killed and then the app. None lost, none twice.', () => top('#proof') + 40],
    ['What comes next', 'What is built, what has to be bought, and what I would do next.', () => top('#real') + 40]
  ];
  let i = -1, timer = 0;
  const go = n => {
    if (n < 0) return; if (n >= STOPS.length) return stop(); clearTimeout(timer); if (i === 2 && map.state.riding) map.halt(); i = n; const [name, text, where, act] = STOPS[i]; bar.hidden = false; document.body.classList.add('walking'); $('#tour b').textContent = `${i + 1} of ${STOPS.length}  ${name}`; $('#tour span').textContent = text; $('#tour [data-go="-1"]').disabled = !i; $('#tour [data-go="1"]').textContent = i === STOPS.length - 1 ? 'Done' : 'Next';
    const to = where(), there = () => { if (act) timer = act(); }; if (calm) { scrollTo(0, to); there(); } else page.ride(to, Math.min(1500, 700 + Math.abs(to - scrollY) * .08), there);
  };
  const stop = () => { clearTimeout(timer); map.halt(); i = -1; bar.hidden = true; document.body.classList.remove('walking'); $('#walk').focus({ preventScroll: true }); };
  $('#walk').addEventListener('click', () => { go(0); $('#tour [data-go="1"]').focus({ preventScroll: true }); }); bar.addEventListener('click', e => { const b = e.target.closest('button'); if (!b) return; b.dataset.go ? go(i + +b.dataset.go) : stop(); });
  addEventListener('keydown', e => { if (i < 0 || document.querySelector('dialog[open]') || /INPUT|TEXTAREA|SELECT/.test(e.target.tagName)) return; if (e.key === 'ArrowRight' || e.key === 'PageDown') { e.preventDefault(); go(i + 1); } if (e.key === 'ArrowLeft' || e.key === 'PageUp') { e.preventDefault(); go(i - 1); } if (e.key === 'Escape') stop(); });
  map.told = t => { if (i === 2) $('#tour span').textContent = t; };
  window.Gate.tour = { go, stop, get at() { return i; }, stops: STOPS.length };
})();
