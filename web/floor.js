/* Under the floor: the way of a message, as trays on belts. The hall is a picture from Blender, seen from an angle where
   equal lengths stay equal, so three small vectors turn a place in the hall (in metres) into a place in the picture.
   The trays follow the same rules as the rest of the page (service.js).
   WebGL draws the hall and its lamps, a plain canvas on top draws the trays and what stands in front of them. */
(() => {
  const $ = (s, r = document) => r.querySelector(s), { Service, CHANNELS } = window.Gate, root = $('#floor'); if (!root) return;
  const calm = matchMedia('(prefers-reduced-motion:reduce)').matches, clamp = (x, a = 0, b = 1) => Math.min(b, Math.max(a, x)), IW = 3200, IH = 1664;
  const hall = $('#hall'), bg = $('.bg', hall), fg = $('.fg', hall), trays = $('#trays'), room = $('#room'), ink = trays.getContext('2d'), X = window.Gate.screen, gl = X.context(room), pace = new X.Pace();
  /* the picture, a little sharper, dark until the lamps come on, fading out at the bottom, and up to 14 coloured lights on it */
  const VERT = 'attribute vec2 p;varying vec2 q;void main(){q=vec2(p.x*.5+.5,.5-p.y*.5);gl_Position=vec4(p,0.,1.);}', LIGHTS = 14;
  const FRAG = `precision highp float;varying vec2 q;uniform sampler2D hall;uniform vec2 size,px;uniform vec4 cam;uniform float lamps,sharp;uniform vec4 spot[${LIGHTS}];uniform vec4 tint[${LIGHTS}];${X.SHARP}
  void main(){vec2 s=q*size,u=(s-cam.xy)/cam.zw;vec3 c=vec3(0.);if(u.x>=0.&&u.x<=1.&&u.y>=0.&&u.y<=1.)c=crisp(hall,u,px,sharp)*smoothstep(1.,.80,u.y);c=mix(vec3(.047,.078,.090),c,smoothstep(1.,.80,u.y))*lamps;
    for(int i=0;i<${LIGHTS};i++){if(tint[i].a<=0.)continue;float d=length(s-spot[i].xy)/spot[i].z;if(d>=1.)continue;float a=tint[i].a*(d<.35?mix(1.,.35,d/.35):mix(.35,0.,(d-.35)/.65));c=1.-(1.-c)*(1.-tint[i].rgb*a);}gl_FragColor=vec4(c,1.);}`;
  let shader = null, picture = null, lights = [], born = 0; const spots = new Float32Array(LIGHTS * 4), tints = new Float32Array(LIGHTS * 4);
  const setup = () => { shader = X.program(gl, VERT, FRAG); X.triangle(gl); };
  const LANE = { EMAIL: 3.4, SMS: 0, PUSH: -3.4 }, HUE = { EMAIL: '85,183,234', SMS: '255,98,38', PUSH: '244,242,235' }, BAY = [30.2, 25.8, 21.4], BELT = .83, svc = new Service(); svc.count = 100;
  let P = null, art = {}, W = 0, H = 0, dpr = 1, step = 0, seen = false, tick = 0, items = new Map(), ghosts = [], cam = null, camTo = null, drag = null, held = 0;
  const proj = (x, y, z = 0) => [(P.o[0] + P.x[0] * x + P.y[0] * y + P.z[0] * z) * IW, (P.o[1] + P.x[1] * x + P.y[1] * y + P.z[1] * z) * IH];
  const at = (x, y, z) => { const [a, b] = proj(x, y, z); return [a * cam.s + cam.x, b * cam.s + cam.y]; };

  /* ---------- where the camera looks at each step: a place in the hall and how many metres fit across the screen ---------- */
  const VIEW = [[18.4, -1.4, 60, 30], [3.2, .4, 24, 13], [15.5, -.4, 27, 14], [19.6, -.4, 21, 12], [25.2, -.4, 19, 11], [30.6, -.4, 21, 12], [26, -4.6, 27, 16], [38, -6.6, 21, 12], [18.4, -1.4, 60, 25]];
  const aim = (x, y, wide) => {
    const small = W < 760 || W / H < .82, part = small ? (W < 600 ? .62 : .80) : .84, m = P.ppm; let s = W / (wide * m); const cover = small ? (part + .03) * H / IH : Math.max(W / IW, H / IH); s = Math.max(s, cover); const [a, b] = proj(x, y, .8);
    return { s, x: clamp(W * (small ? .5 : wide > 40 ? .5 : .60) - a * s, W - IW * s, 0), y: clamp(H * (small ? part * .47 : wide > 40 ? .47 : .40) - b * s, Math.min(0, H * part - IH * s), 0) };
  };
  const look = now => { const v = VIEW[step], small = W < 760 || W / H < .82; if (held && now < held) return; camTo = aim(v[0], v[1], v[small ? 3 : 2]); if (small && step === 8) { const f = focus(); camTo = aim(f[0], f[1], 25); } };
  /** On a phone the whole hall doesn't fit, so the camera goes where something happens. */
  const focus = () => { const n = { retry: 0, dlq: 0, topic: 0, sending: 0, outbox: 0 }; for (const m of svc.messages) n[m.at === 'slot' ? 'topic' : m.at] !== undefined && n[m.at === 'slot' ? 'topic' : m.at]++; if (!svc.kafka) return [4, 0]; if (n.retry) return [27, -4.6]; if (n.outbox > 3) return [5, 0]; if (n.topic + n.sending) return [22, -.4]; return n.dlq ? [36, -5] : [12, 0]; };

  /* ---------- trays ---------- */
  const spot = () => { // where each message belongs right now
    const out = new Map(), line = { EMAIL: [], SMS: [], PUSH: [] }, box = [], bay = [0, 0, 0]; let caged = 0, more = {};
    for (const m of svc.messages) {
      if (m.at === 'outbox') box.push(m); else if (m.at === 'slot' || m.at === 'topic') line[m.channel].push(m);
      else if (m.at === 'sending' || m.at === 'orphan') out.set(m.id, ['send', 33.5, LANE[m.channel], BELT, 1]);
      else if (m.at === 'done') out.set(m.id, ['out', 35.1, LANE[m.channel], BELT, 0]);
      else if (m.at === 'retry') { const i = m.fails - 1, n = bay[i]++; out.set(m.id, ['bay' + i, BAY[i] + 2.5 - Math.min(n, 3) * .98, -7.4, BELT, n < 4 ? 1 : 0]); }
      else if (m.at === 'dlq') { const n = caged++; out.set(m.id, ['cage', 37.75 + (n % 3) * 1.22, n < 9 ? -6.3 : -7.45, n < 9 ? .6 + Math.floor(n / 3) * .72 : BELT, n < 12 ? 1 : 0]); }
    }
    box.forEach((m, i) => out.set(m.id, ['box', 5.35 - Math.min(i, 6) * 1.12, 0, BELT, i < 7 ? 1 : 0]));
    for (const c of CHANNELS) { line[c].sort((a, b) => (b.at === 'slot') - (a.at === 'slot') || a.since - b.since).forEach((m, i) => out.set(m.id, ['line', 19.75 - Math.min(i, 6) * 1.12, LANE[c], BELT, i < 7 ? 1 : 0])); more[c] = line[c].length - 7; }
    more.box = box.length - 7; more.cage = caged - 12; more.caged = caged; return [out, more];
  };
  const road = (from, to, t) => { // the corners between two places
    const y = t.y, L = LANE[t.m.channel];
    if (to === 'box') return from ? [[39, -11.3, .02], [.3, -11.3, .02], [.3, 0, BELT]] : [];
    if (to === 'line') return from === 'box' ? [[11.6, 0, BELT], [11.6, L, BELT]] : from && from.startsWith('bay') ? [[18, -7.4, BELT], [18, L, BELT]] : from === 'send' ? [[33, -7.4, BELT], [18, -7.4, BELT], [18, L, BELT]] : [];
    if (to === 'send') return from === 'box' ? [[11.6, 0, BELT], [11.6, L, BELT]] : from && from.startsWith('bay') ? [[18, -7.4, BELT], [18, L, BELT]] : [];
    if (to.startsWith('bay')) return [[33, L, BELT], [33, -7.4, BELT]];
    if (to === 'cage') return from && from.startsWith('bay') ? [[37.4, -7.4, BELT]] : [[33, L, BELT], [33, -7.4, BELT], [37.4, -7.4, BELT]];
    return [];
  };
  const move = dt => {
    const [spots, more] = spot();
    for (const m of svc.messages) {
      const s = spots.get(m.id); if (!s) continue; let t = items.get(m.id);
      if (!t) { if (s[0] === 'out') continue; t = s[0] === 'cage' ? { m, x: 24, y: -7.4, z: BELT, a: 0, from: 'bay2', way: [], end: null } : { m, x: -2.4, y: 0, z: BELT, a: 0, from: null, way: [], end: null }; items.set(m.id, t); }
      const [zone, x, y, z, vis] = s; if (zone !== t.from) { t.way.push(...road(t.from, zone, t)); t.from = zone; } t.end = [x, y, z]; t.vis = vis;
      let rest = 0, q = [t.x, t.y]; for (const w of [...t.way, t.end]) { rest += Math.hypot(w[0] - q[0], w[1] - q[1]); q = w; }
      let go = calm ? 1e9 : Math.min(64, 8.5 + rest * 1.5) * dt / 1000; t.moving = rest > .05;
      while (go > 0) { const w = t.way[0] || t.end, d = Math.hypot(w[0] - t.x, w[1] - t.y, w[2] - t.z); if (d <= go) { [t.x, t.y, t.z] = w; go -= d; if (!t.way.length) break; t.way.shift(); } else { const f = go / d; t.x += (w[0] - t.x) * f; t.y += (w[1] - t.y) * f; t.z += (w[2] - t.z) * f; go = 0; } }
      const goal = zone === 'out' && !t.way.length && t.x > 34.4 ? 0 : vis || t.way.length ? 1 : zone === 'out' ? 1 : 0; t.a += (goal - t.a) * (1 - Math.exp(-dt / (zone === 'out' ? 60 : 110)));
      if (zone === 'out' && t.x > 34.9) { if (!t.gone) { t.gone = 1; flash[m.channel] = 1; } if (t.a < .03) items.delete(m.id); }
    }
    for (const [id, t] of items) if (!svc.messages.includes(t.m)) items.delete(id); return more;
  };
  const flash = { EMAIL: 0, SMS: 0, PUSH: 0 };

  /* ---------- drawing ---------- */
  const path = (c, pts) => { c.beginPath(); pts.forEach((p, i) => { const q = at(...p); i ? c.lineTo(...q) : c.moveTo(...q); }); c.closePath(); };
  const tray = (t, name, a) => {
    const im = art[name]; if (!im || a < .02) return; const [x, y] = at(t.x, t.y, t.z), k = cam.s * P.ppm / P.tray.ppm, w = im.width * k, h = im.height * k; if (x < -w || x > W + w || y < -h || y > H + h) return;
    ink.globalAlpha = a * .5; ink.fillStyle = '#05090b'; path(ink, [[t.x - .5, t.y - .47, t.z], [t.x + .66, t.y - .47, t.z], [t.x + .66, t.y + .3, t.z], [t.x - .5, t.y + .3, t.z]]); ink.fill();
    ink.globalAlpha = a; ink.drawImage(im, x - P.tray.c[0] * k, y - P.tray.c[1] * k, w, h);
    if (cam.s * P.ppm > 19) { const o = at(t.x, t.y, t.z + .19), sx = cam.s * IW, sy = cam.s * IH; ink.save(); ink.transform(P.x[0] * sx, P.x[1] * sy, -P.y[0] * sx, -P.y[1] * sy, ...o); ink.fillStyle = name === 'DLQ' ? '#fff' : '#12242b'; ink.font = '790 .36px Mona,sans-serif'; ink.textAlign = 'center'; ink.textBaseline = 'middle'; ink.fillText(t.label || t.m.seat || '', 0, .02); ink.restore(); }
    ink.globalAlpha = 1;
  };
  const tag = (x, y, z, s, bad) => { const [a, b] = at(x, y, z), f = clamp(cam.s * P.ppm * .62, 14, 26); ink.font = `700 ${f}px B612,sans-serif`; const w = ink.measureText(s).width + f; ink.fillStyle = bad ? '#d93c17' : '#f3f5f4'; ink.beginPath(); ink.roundRect(a - w / 2, b - f * .85, w, f * 1.7, f * .25); ink.fill(); ink.fillStyle = bad ? '#fff' : '#12242b'; ink.textAlign = 'center'; ink.textBaseline = 'middle'; ink.fillText(s, a, b + 1); };
  const spotlight = (x, y, z, r, rgb, a) => { if (a >= .02 && lights.length < LIGHTS) lights.push([...at(x, y, z), r * P.ppm * cam.s, rgb, Math.min(1, a)]); };
  /** What stands on the plain canvas gets the same light, but only where there is something. */
  const shine = () => { ink.globalCompositeOperation = 'source-atop'; for (const [p, q, R, rgb, a] of lights) { if (p < -R || p > W + R || q < -R || q > H + R) continue; const g = ink.createRadialGradient(p, q, 0, p, q, R); g.addColorStop(0, `rgba(${rgb},${a * .8})`); g.addColorStop(.35, `rgba(${rgb},${a * .28})`); g.addColorStop(1, `rgba(${rgb},0)`); ink.fillStyle = g; ink.fillRect(p - R, q - R, R * 2, R * 2); } ink.globalCompositeOperation = 'source-over'; };
  /* the lamps come on, one group after the other */
  const START = [[0, .1], [120, .55], [195, .16], [450, .18], [540, .8], [630, .42], [930, .5], [1050, 1.12], [1500, 1]], level = ms => { if (calm || ms >= 1500) return 1; let i = 1; while (START[i][0] < ms) i++; const [a, b] = [START[i - 1], START[i]]; return a[1] + (b[1] - a[1]) * (ms - a[0]) / (b[0] - a[0]); };
  let shown = '';
  const backdrop = lamps => { // most of the time only trays move, and then the hall behind them can stay as it is
    const off = Math.hypot(camTo.x - cam.x, camTo.y - cam.y) + Math.abs(camTo.s - cam.s) * IW, crisp = .32 * clamp(1.6 - off / 30), now = [cam.x.toFixed(1), cam.y.toFixed(1), cam.s.toFixed(4), lamps.toFixed(2), crisp.toFixed(2), room.width, lights.map(l => l.map(v => typeof v === 'number' ? v.toFixed(2) : v))].join(); if (now === shown) return; shown = now;
    gl.viewport(0, 0, room.width, room.height); gl.useProgram(shader.p); gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, picture); const u = shader.u; gl.uniform1i(u.hall, 0); gl.uniform2f(u.size, W, H); gl.uniform4f(u.cam, cam.x, cam.y, IW * cam.s, IH * cam.s); gl.uniform2f(u.px, W / room.width / (IW * cam.s), H / room.height / (IH * cam.s)); gl.uniform1f(u.lamps, lamps); gl.uniform1f(u.sharp, crisp);
    tints.fill(0); lights.forEach(([x, y, r, rgb, a], i) => { const c = rgb.split(',').map(v => v / 255); spots.set([x, y, r, 0], i * 4); tints.set([...c, a], i * 4); }); gl.uniform4fv(u.spot, spots); gl.uniform4fv(u.tint, tints); gl.drawArrays(gl.TRIANGLES, 0, 3);
  };
  let dark = 0, roll = 0;
  const draw = (now, dt, more) => {
    if (!picture) bg.style.transform = `translate(${cam.x.toFixed(2)}px,${cam.y.toFixed(2)}px) scale(${cam.s.toFixed(5)})`; lights = []; if (!born) born = now; const lamps = level(now - born);
    ink.setTransform(dpr, 0, 0, dpr, 0, 0); ink.clearRect(0, 0, W, H); ink.imageSmoothingQuality = 'high'; ink.globalAlpha = lamps < 1 ? lamps * lamps : 1;
    const off = svc.kafka && svc.server ? 0 : 1; dark += (off - dark) * (1 - Math.exp(-dt / 120)); roll = (roll + dt / 1000 * 3.2 * (1 - dark)) % 2.4;
    // moving seams on the belts, and their lamps going out when Kafka stops
    ink.strokeStyle = 'rgba(170,190,198,.13)'; ink.lineWidth = Math.max(1, cam.s * 3); const seam = (x0, x1, y, way = 1) => { for (let x = x0 + (way > 0 ? roll : 2.4 - roll); x < x1; x += 2.4) { ink.beginPath(); ink.moveTo(...at(x, y - .46, .826)); ink.lineTo(...at(x, y + .46, .826)); ink.stroke(); } }; seam(-2, 10.4, 0); for (const c of CHANNELS) seam(12.6, 33.4, LANE[c]); seam(18.2, 33, -7.4, -1);
    if (dark > .02) for (const c of CHANNELS) { ink.globalAlpha = dark * .82; ink.fillStyle = '#0b1215'; path(ink, [[12.2, LANE[c] - .66, .86], [33.6, LANE[c] - .66, .86], [33.6, LANE[c] - .5, .80], [12.2, LANE[c] - .5, .80]]); ink.fill(); path(ink, [[12.2, LANE[c] - .67, .74], [33.6, LANE[c] - .67, .74], [33.6, LANE[c] - .67, .92], [12.2, LANE[c] - .67, .92]]); ink.fill(); path(ink, [[12.2, LANE[c] + .5, .82], [33.6, LANE[c] + .5, .82], [33.6, LANE[c] + .68, .90], [12.2, LANE[c] + .68, .90]]); ink.fill(); ink.globalAlpha = 1; }
    const all = [...items.values()].map(t => [t, t.m.at === 'dlq' || t.m.never ? 'DLQ' : t.m.channel, t.a]).concat(ghosts.map(g => [g, g.m.channel, g.a])); all.sort((a, b) => (b[0].y * .72 - b[0].x * .34 - b[0].z * .6) - (a[0].y * .72 - a[0].x * .34 - a[0].z * .6)); for (const q of all) tray(...q);
    for (const g of ghosts) if (g.said) { ink.globalAlpha = g.a; tag(g.x, g.y, g.z + 2.0, 'already taken'); ink.globalAlpha = 1; }
    ink.globalAlpha = Math.min(1, lamps); if (front) for (const { im, cut, w: fw, h: fh } of front) { const x = cam.x + cut[0] / fw * IW * cam.s, y = cam.y + cut[1] / fh * IH * cam.s, w = cut[2] / fw * IW * cam.s, h = cut[3] / fh * IH * cam.s; if (x > W || y > H || x + w < 0 || y + h < 0) continue; ink.drawImage(im, x, y, w, h); } ink.globalAlpha = 1;
    if (more.box > 0) tag(-2.2, 0, 2.9, '+' + more.box); for (const c of CHANNELS) if (more[c] > 0) tag(12.2, LANE[c], 1.9, '+' + more[c]); if (more.cage > 0) tag(39, -9, 3.1, more.caged + ' in the cage', true);
    // lamps
    const blink = .55 + .45 * Math.sin(now / 160);
    for (const c of CHANNELS) { const s = svc.channels[c], y = LANE[c]; flash[c] *= Math.exp(-dt / 170); spotlight(34.7, y, 1.5, 3.4, '255,214,160', flash[c] * .55); if (!s.up) { spotlight(34.7, y, 1.6, 2.6, '255,50,18', .72); } if (s.breaker.state !== 'CLOSED') { spotlight(30.4, y - 1.3, 1.5, 1.9, s.breaker.state === 'OPEN' ? '255,46,14' : '255,176,60', blink); tagLater.push([30.4, y - 1.1, 2.7, s.breaker.state === 'OPEN' ? 'open' : 'testing', s.breaker.state === 'OPEN']); } }
    if (more.caged) spotlight(41.3, -8.9, 2.7, 2.4, '255,42,18', .35 + .35 * blink);
    shine(); for (const t of tagLater.splice(0)) tag(...t); if (picture) backdrop(lamps);
  };
  const tagLater = [];

  /* ---------- what runs at each step ---------- */
  let next = 0, n = 0; const seat = () => { const i = (n++ * 47) % 180; return Math.floor(i / 6) + 1 + 'ABCDEF'[i % 6]; }, one = c => svc.send({ channel: c || CHANNELS[n % 3], to: 'x', text: 'gate', seat: seat() });
  const enter = i => {
    const was = step; step = i; held = 0; if (i === 8) { svc.flip('SMS', true); return; } const broken = i >= 5; if (svc.channels.SMS.up === broken) svc.flip('SMS', !broken); if (!svc.kafka) svc.flipKafka(true);
    if (i === 3 && was !== 3) for (let j = 0; j < 9; j++) one('SMS'); if (i === 5) for (let j = 0; j < 9; j++) one('SMS'); if (i === 7) for (let j = svc.messages.filter(m => m.at === 'dlq').length; j < 5; j++) setTimeout(() => { if (step === 7) Object.assign(one('SMS'), { at: 'dlq', status: 'DLQ', fails: 4 }); }, j * 420); next = 0;
  };
  const traffic = dt => { if (step === 8) return; next -= dt; if (next > 0) return; next = [1100, 1000, 650, 1200, 1300, 1000, 1500, 1500, 0][step]; if (svc.messages.filter(m => m.at !== 'done' && m.at !== 'dlq').length > 26) return; one(step >= 5 && n % 2 ? 'SMS' : null); if (svc.messages.filter(m => m.at === 'dlq').length > 9) svc.messages.splice(svc.messages.findIndex(m => m.at === 'dlq'), 1); };
  /** Kafka hands a message out twice. The copy walks behind the first one and is turned away at the claim. */
  const copies = dt => {
    rest -= dt; if (step === 4 && rest < 0 && !ghosts.length) for (const t of items.values()) if ((t.from === 'send' || t.from === 'out') && t.x > 20.4 && t.x < 25 && !t.copied) { t.copied = 1; rest = 1500; ghosts.push({ m: t.m, label: t.m.seat, x: Math.max(19, Math.min(22, t.x - 1.5)), y: t.y, z: BELT, a: 1, t: 0 }); break; }
    for (let i = ghosts.length - 1; i >= 0; i--) { const g = ghosts[i]; if (g.x < 23.7) g.x = Math.min(23.7, g.x + dt * .0062); else { g.t += dt; g.said = true; if (g.t > 1100) g.a -= dt / 420; if (g.a <= 0) ghosts.splice(i, 1); } }
  };

  let rest = 0, before = 0;
  const loop = now => {
    if (!seen || document.hidden) { tick = 0; return; } tick = requestAnimationFrame(loop); const gap = now - before, dt = Math.min(60, gap); before = now; if (!P || !W) return; if (pace.took(gap, X.moving())) size();
    traffic(dt); svc.tick(dt); window.Gate.hall.events = svc.drain(); window.Gate.hall.changed(); const more = move(dt); copies(dt); look(now); if (!cam) cam = { ...camTo }; const f = calm ? 1 : 1 - Math.exp(-dt / 380); for (const k of ['s', 'x', 'y']) cam[k] += (camTo[k] - cam[k]) * f; draw(now, dt, more);
  };
  const wake = () => { if (!tick && seen && !document.hidden) { before = performance.now(); tick = requestAnimationFrame(loop); } };
  const size = () => { W = hall.clientWidth; H = hall.clientHeight; dpr = Math.min(devicePixelRatio || 1, 2.5); if (W * dpr > 3200) dpr = 3200 / W; dpr = pace.ratio(dpr); for (const c of [trays, room]) { c.width = Math.round(W * dpr); c.height = Math.round(H * dpr); } shown = ''; if (P && !(cam && tick)) { look(0); cam = { ...camTo }; } };
  /** What stands in front of the trays: six small pieces of a very big picture. Each is unpacked and cut in the background, and the big one is never kept. */
  const pieces = async src => {
    const [w, h] = [IW * (src.includes('-x') ? 1.5 : 1), IH * (src.includes('-x') ? 1.5 : 1)], blob = await X.file(src), list = [];
    try { for (const [x0, y0, x1, y1] of P.front) { const cut = [Math.round(x0 * w), Math.round(y0 * h), Math.round((x1 - x0) * w), Math.round((y1 - y0) * h)]; list.push({ cut, w, h, im: await createImageBitmap(blob, ...cut) }); } return list; } catch { const im = await X.picture(src); return [{ cut: [0, 0, im.width, im.height], w: im.width, h: im.height, im }]; }
  };
  const load = async () => { P = await (await fetch('img/hall.json?2')).json(); size(); const x = P.large && (W < 760 || W * dpr > 1800) ? '-x' : ''; for (const k of [...CHANNELS, 'DLQ']) art[k] = await X.picture(`img/tray-${k}.webp?2`); front = await pieces(`img/hall-front${x}.webp?2`);
    if (gl) { const pic = await X.unpack(await X.file(`img/hall${x}.webp?2`), gl.getParameter(gl.MAX_TEXTURE_SIZE)); if (!shader) setup(); await shader.ready; const big = await X.bigTexture(gl, pic, true); await rehearse(big); picture = big; shown = ''; hall.classList.add('live'); } };
  /** The first drawing of all takes long, because the graphics card gets everything at once. So that happens before the visitor is here, and nobody sees it. */
  const rehearse = async big => { for (const { im } of front) { await X.quiet(); if (seen) break; ink.drawImage(im, 0, 0, 1, 1); await new Promise(ok => setTimeout(ok, 40)); } await X.quiet(); if (seen || !W || !cam) return; picture = big; draw(performance.now(), 0, spot()[1]); born = 0; };
  let front = null; room.addEventListener('webglcontextlost', e => { e.preventDefault(); picture = shader = null; hall.classList.remove('live'); }); room.addEventListener('webglcontextrestored', () => { load().catch(() => {}); });
  let loaded = false; new IntersectionObserver(([e]) => { if (e.isIntersecting && !loaded) { loaded = true; load().catch(x => console.warn('The hall did not load.', x)); } }, { rootMargin: '250%' }).observe(root);
  new IntersectionObserver(([e]) => { seen = e.isIntersecting; wake(); }).observe(root); document.addEventListener('visibilitychange', wake); new ResizeObserver(size).observe(hall);
  // on a phone the visitor can push the hall sideways
  hall.style.touchAction = 'pan-y'; hall.addEventListener('pointerdown', e => { if (step === 8 && cam) { drag = [e.clientX, cam.x]; } }); addEventListener('pointermove', e => { if (!drag) return; held = performance.now() + 6000; camTo = { ...cam, x: clamp(drag[1] + e.clientX - drag[0], W - IW * cam.s, 0) }; cam.x = camTo.x; }); for (const t of ['pointerup', 'pointercancel']) addEventListener(t, () => { drag = null; });
  window.Gate.hall = { svc, enter, events: [], changed: () => {}, one, get step() { return step; }, debug: () => ({ step, cam, items: items.size, ghosts: ghosts.length }) };
})();
