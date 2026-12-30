/* Day and night. The switch is in the header, the colours are in night.css, and the big pictures ask G.light.night how dark they should be.
   The choice stays in this browser. The first visit is always by day. */
(() => {
  const root = document.documentElement, b = document.querySelector('#light'), G = window.Gate = window.Gate || {}, meta = document.querySelector('meta[name=theme-color]'), day = meta.content, listeners = [];
  /* pictures that can't be darkened by a formula, because they show the sky, have a second version for the night. It is only loaded when it is needed. */
  const plates = [...document.querySelectorAll('img[data-night]')].map(e => ({ e, src: e.getAttribute('src'), set: e.getAttribute('srcset') }));
  const paint = () => {
    const night = root.classList.contains('night'); G.light.night = night; meta.content = night ? '#0b1626' : day; if (b) { b.setAttribute('aria-pressed', night); b.querySelector('span').textContent = night ? 'Day' : 'Night'; b.setAttribute('aria-label', night ? 'Switch to day' : 'Switch to night'); }
    for (const { e, src, set } of plates) { if (night) { e.removeAttribute('srcset'); e.src = e.dataset.night; } else if (e.getAttribute('src') !== src) { e.src = src; if (set) e.setAttribute('srcset', set); } }
    listeners.forEach(f => f(night));
  };
  G.light = { night: false, listen: f => { listeners.push(f); f(G.light.night); }, set: night => { root.classList.toggle('night', night); try { localStorage.light = night ? 'night' : 'day'; } catch { /* private window */ } paint(); } };
  if (b) b.addEventListener('click', () => G.light.set(!G.light.night)); paint();
})();
