/* Everything alive in the room that isn't a ticket: the chefs, the flames, smoke, and the scooter's customers' pizzas.
   One canvas over the picture of the kitchen. All positions are fractions of that picture. */
(() => {
  const { CHANNELS, frames } = window.Pizza, X = { EMAIL: .3400, SMS: .5, PUSH: .6600 };
  const still = matchMedia('(prefers-reduced-motion:reduce)').matches;
  class Stage {
    constructor(canvas, kitchen) {
      this.cv = canvas; this.c = canvas.getContext('2d'); this.k = kitchen; this.t = 0; this.bits = []; this.mood = {}; this.second = null; this.phone = false;
      this.sheet = new Image(); this.sheet.src = 'chef.webp'; this.fit(); addEventListener('resize', () => this.fit());
    }
    fit() { const w = this.cv.clientWidth, d = Math.min(2, devicePixelRatio || 1); this.S = w * d; this.cv.width = this.S; this.cv.height = this.S / 2; }
    feel(channel, clip, secs) { this.mood[channel] = { clip, until: this.t + secs, from: this.t }; }
    chef(clip, i, x, y, size = 1, flip = false) {
      const all = frames && frames[clip], c = this.c; if (!all || !this.sheet.complete || !this.sheet.naturalWidth) return;
      const f = all[((i | 0) % all.length + all.length) % all.length], k = this.S * .000262 * size;
      c.save(); c.translate(x * this.S, y * this.S); c.fillStyle = '#0006'; c.beginPath(); c.ellipse(0, 0, 75 * k, 15 * k, 0, 0, 7); c.fill(); c.scale(flip ? -k : k, k); c.imageSmoothingQuality = 'high'; c.drawImage(this.sheet, f[0], f[1], f[2], f[3], -f[4], -f[5], f[2], f[3]); c.restore();
    }
    flame(x, y, w, h, seed, color) {
      const c = this.c, S = this.S, t = this.t * 5 + seed * 9, a = Math.sin(t) * .22 + Math.sin(t * 1.7 + 2) * .14, b = .86 + .14 * Math.sin(t * 1.3 + 1); h *= b;
      c.fillStyle = color; c.beginPath(); c.moveTo((x - w) * S, y * S); c.bezierCurveTo((x - w * 1.25) * S, (y - h * .42) * S, (x - w * .2 + a * w * .4) * S, (y - h * .55) * S, (x + a * w) * S, (y - h) * S); c.bezierCurveTo((x + w * .55 + a * w * .4) * S, (y - h * .60) * S, (x + w * 1.25) * S, (y - h * .40) * S, (x + w) * S, y * S); c.quadraticCurveTo(x * S, (y + h * .10) * S, (x - w) * S, y * S); c.fill();
    }
    fire(ch) {
      const x = X[ch], y = .4215, c = this.c, S = this.S; c.save(); c.beginPath(); c.moveTo((x - .0372) * S, y * S); c.lineTo((x - .0372) * S, .3955 * S); c.ellipse(x * S, .3955 * S, .0372 * S, .0292 * S, 0, Math.PI, 0); c.lineTo((x + .0372) * S, y * S); c.closePath(); c.clip();
      const g = c.createRadialGradient((x - .015) * S, .41 * S, 0, (x - .015) * S, .41 * S, .05 * S); g.addColorStop(0, '#ff8a2a88'); g.addColorStop(1, '#ff5a0000'); c.fillStyle = g; c.fillRect((x - .04) * S, .36 * S, .08 * S, .07 * S);
      const base = ch.length; [[-.0245, .0068, .034, 0], [-.0165, .0078, .047, 1], [-.0085, .0062, .030, 2]].forEach(([dx, w, h, s]) => this.flame(x + dx, y, w, h, s + base, '#f2500f')); [[-.0215, .0048, .024, 3], [-.0155, .0052, .032, 4], [-.0095, .0040, .020, 5]].forEach(([dx, w, h, s]) => this.flame(x + dx, y, w, h, s + base, '#ff9a1f')); this.flame(x - .0160, y, .0032, .019, 6 + base, '#ffe08a'); c.restore();
    }
    smoke(ch) { for (let i = 0; i < 9; i++) this.bits.push({ kind: 'smoke', x: X[ch] + (Math.random() - .5) * .05, y: .37 + Math.random() * .03, vx: (Math.random() - .5) * .008, vy: -.022 - Math.random() * .02, r: .006 + Math.random() * .008, life: 0, max: 2 + Math.random() * 1.4 }); }
    sparks(ch) { for (let i = 0; i < 16; i++) { const a = -Math.PI * Math.random(); this.bits.push({ kind: 'spark', x: X[ch], y: .40, vx: Math.cos(a) * .10, vy: Math.sin(a) * .13, r: .0011 + Math.random() * .0012, life: 0, max: .5 + Math.random() * .5 }); } }
    draw(dt) {
      this.t += dt; const { c, S, t, k } = this; c.clearRect(0, 0, S, S / 2);
      CHANNELS.forEach((ch, n) => { if (k.ovens[ch].up) this.fire(ch); else if (!still && Math.random() < dt * 1.1) this.bits.push({ kind: 'smoke', x: X[ch] + (Math.random() - .5) * .03, y: .385, vx: .002, vy: -.02, r: .006, life: 0, max: 2.6 }); });
      if (this.phone) this.chef('phone', still ? 0 : t * 5, .148, .478);
      CHANNELS.forEach((ch, n) => {
        const v = k.ovens[ch], m = this.mood[ch], x = X[ch] - .062, y = .482; if (!v.chef) return;
        if (m && t < m.until) { this.chef(m.clip, (t - m.from) * (m.clip === 'cheer' ? 9 : 4), x, y); return; }
        if (v.busy && v.up) { this.chef('cook', still ? 2 : t * 10, x, y); return; }
        if (!v.up) { this.chef('off', Math.sin(t * 1.3 + n) > .3, x, y); return; }
        const s = Math.floor(t * .5 + n * 1.7) % 4, look = [0, 1, 0, 2][s]; this.chef('stand', (t + n * 1.3) % 3.4 < .13 ? 3 : look, x, y);
      });
      if (this.second) this.chef('mine', Math.floor(t * 3) % 2, X[this.second] + .062, .485, 1, true);
      this.bits = this.bits.filter(b => (b.life += dt) < b.max); for (const b of this.bits) { b.x += b.vx * dt; b.y += b.vy * dt; const q = b.life / b.max; if (b.kind === 'spark') { b.vy += .22 * dt; c.fillStyle = `rgba(255,190,80,${1 - q})`; c.beginPath(); c.arc(b.x * S, b.y * S, b.r * S, 0, 7); c.fill(); } else { const r = b.r * (1 + 2.4 * q) * S, g = c.createRadialGradient(b.x * S, b.y * S, 0, b.x * S, b.y * S, r); const a = .34 * Math.sin(Math.PI * Math.min(1, q + .12)); g.addColorStop(0, `rgba(190,200,196,${a})`); g.addColorStop(1, 'rgba(190,200,196,0)'); c.fillStyle = g; c.beginPath(); c.arc(b.x * S, b.y * S, r, 0, 7); c.fill(); } }
    }
  }
  Object.assign(window.Pizza, { Stage, OVEN_X: X });
})();
