/* The code behind a step, in a sheet at the side. code.js holds the pieces, cut out of the real files by e2e/snippets.py.
   Any element with data-code="claim" opens the piece called "claim". */
(() => {
  const { CODE } = window.Gate, sheet = document.querySelector('#sheet'); if (!sheet || !sheet.showModal) return;
  const $ = s => sheet.querySelector(s), el = (tag, cls, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; };
  const REPO = 'https://github.com/nitishjoshi00/fault-tolerant-notification-system/blob/main/';
  const WORDS = /^(abstract|and|boolean|byte|case|catch|class|default|double|else|enum|exists|final|finally|for|from|if|implements|import|in|instanceof|int|interface|limit|local|long|new|not|null|or|order|private|public|record|return|select|set|static|string|super|switch|then|this|throw|throws|true|false|try|update|void|where|while|end|by|as|skip|locked)$/;
  const PART = /(\/\*\*?.*?\*\/|\/\*\*?.*$|^\s*\*.*$|\/\/.*$|--.*$)|("(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*')|(@\w+)|(\b\d[\d_]*\b)|([A-Za-z_]\w*)/g;
  /** Just enough colour to read by: comments, strings, annotations, numbers and keywords. */
  const paint = line => {
    const out = document.createDocumentFragment(); let at = 0;
    for (const m of line.matchAll(PART)) {
      const kind = m[1] ? 'c' : m[2] ? 's' : m[3] ? 'a' : m[4] ? 'n' : WORDS.test(m[5]) ? 'k' : null; if (!kind) continue;
      out.append(line.slice(at, m.index), el('span', kind, m[0])); at = m.index + m[0].length;
    }
    out.append(line.slice(at)); return out;
  };
  let from = null;
  const open = (name, starter) => {
    const p = CODE[name]; if (!p) return; from = starter || document.activeElement; const file = p.file.split('/').pop(), notes = new Map(p.notes);
    $('h2').textContent = p.title; const link = $('.file'); link.textContent = `${file}, line ${p.from}`; link.href = `${REPO}${p.file}#L${p.from}-L${p.to}`;
    const list = $('ol'); list.replaceChildren(...p.code.split('\n').map((text, i) => {
      const li = el('li', notes.has(i) ? 'noted' : ''), code = el('code'), deep = text.match(/^ */)[0].length; code.style.setProperty('--in', deep + 'ch'); code.append(paint(text.slice(deep))); if (!text) code.append(' '); li.append(code); if (notes.has(i)) li.append(el('p', '', notes.get(i))); return li;
    }));
    sheet.showModal(); $('.body').scrollTop = 0; $('.x').focus({ preventScroll: true });
  };
  const close = () => sheet.close();
  sheet.addEventListener('click', e => { if (e.target === sheet) close(); }); $('.x').addEventListener('click', close); /* back to the button that opened it, unless the person has already moved on */ sheet.addEventListener('close', () => { if (from && from.isConnected && [document.body, null].includes(document.activeElement)) from.focus({ preventScroll: true }); });
  document.addEventListener('click', e => { const b = e.target.closest('[data-code]'); if (b) open(b.dataset.code, b); });
  window.Gate.code = { open, close, paint };
})();
