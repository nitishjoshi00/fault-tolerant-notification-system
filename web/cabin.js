/* The big picture at the top: the gate at dawn, the flight up, and the open cabin with its 180 seats.
   One WebGL canvas draws all three. Every picture is rendered in Blender; the seats switch from the "empty" picture
   to the "full" one when their message arrives.
   The flight has 64 pictures. Between two of them things move by up to 200 pixels, so fading from one to the next would show everything twice.
   move-*.webp, measured with OpenCV, says how far each part of the picture moves, and the shader carries it along. */
(() => {
  const $ = (s, r = document) => r.querySelector(s), G = window.Gate, stage = $('#stage'); if (!stage) return;
  const calm = matchMedia('(prefers-reduced-motion:reduce)').matches, clamp = (x, a = 0, b = 1) => Math.min(b, Math.max(a, x)), ease = x => x * x * (3 - 2 * x);
  const LAST = 63, ROWS = 30, COLS = 6, N = ROWS * COLS, LETTER = 'ABCDEF', SEAT_Y = [-1.44, -.97, -.5, .5, .97, 1.44];
  const SHARP = .3, canvas = $('#sky'), over = $('#sparks'), ink = over.getContext('2d'), X = G.screen, gl = X.context(canvas), flat = gl ? null : canvas.getContext('2d'), still = calm || !gl;
  let tall = null, W = 0, H = 0, dpr = 1, info = null, seats = [], plates = {}, frames = [], cache = new Map(), at = 0, want = 0, way = 1, dirty = true, seen = true, tick = 0, reel = null, reelAt = 0, followed = -1e9, calmly = 1;

  /* ---------- pictures ---------- */
  const img = src => new Promise((ok, no) => { const i = new Image(); i.decoding = 'async'; i.onload = () => ok(i); i.onerror = no; i.src = src; });
  /** A picture as a texture, or as it is for the plain canvas. */
  const plate = async src => gl ? X.bigTexture(gl, await X.unpack(await X.file(src), gl.getParameter(gl.MAX_TEXTURE_SIZE)), true) : img(src);

  /* ---------- shaders ---------- */
  const VERT = 'attribute vec2 p;varying vec2 v;uniform vec4 fit;void main(){v=(p*.5+.5)*fit.xy+fit.zw;v.y=1.-v.y;gl_Position=vec4(p,0.,1.);}';
  /* a and b: two pictures of the flight; reel: all of them, small, for as long as a sharp one is missing; flow: where each part of a goes on its way to b */
  const FILM = `precision highp float;varying vec2 v;uniform sampler2D a,b,z,reel,flow;uniform vec4 inA,inB,inFlow,span;uniform vec2 eye,px,edge,edgeFlow;uniform float part,mixed,deep,sharp,gotA,gotB,flows,night;${X.SHARP}${X.DUSK}
  vec3 small(vec2 u,vec4 c){return texture2D(reel,c.xy+clamp(u,edge,1.-edge)*c.zw).rgb;}
  vec2 way(vec2 u){return span.xy+texture2D(flow,inFlow.xy+clamp(u,edgeFlow,1.-edgeFlow)*inFlow.zw).rg*span.zw;}
  float inside(vec2 u,vec2 moved){vec2 d=min(u,1.-u);return .001+smoothstep(-.003,max(.004,1.5*max(abs(moved.x),abs(moved.y))),min(d.x,d.y));} // where one of the two has nothing to show, the other one takes over softly
  void main(){vec2 w=vec2(v.x,min(v.y,1.)),u=w,t=w;float k=mixed;
    if(flows>0.){vec2 m=way(w);m=way(w+m*(.5-part));u=w-m*part;t=w+m*(1.-part);float A=(1.-k)*inside(u,w-u),B=k*inside(t,w-t);k=B/(A+B);}
    if(deep>0.){float d=0.;vec2 s=vec2(0.);for(int i=0;i<4;i++){d=texture2D(z,u+s).r;s=eye*(d-.28);}u+=s*deep;}
    vec3 c=vec3(0.),d=vec3(0.);if(gotA<1.)c=small(u,inA);if(gotA>0.)c=mix(c,crisp(a,u,px,sharp),gotA);
    if(k>0.){if(gotB<1.)d=small(t,inB);if(gotB>0.)d=mix(d,crisp(b,t,px,sharp),gotB);c=mix(c,d,k);}
    if(night>0.)c=mix(c,dusk(c,gotA>0.?texture2D(a,u,5.).rgb:c),night);c=mix(c,vec3(.10,.14,.165)*(1.-night*.6),smoothstep(.992,1.03,v.y));gl_FragColor=vec4(c,1.);}`;
  /* seat: r = knows, g = light, b = lost, a = trying again. cab: where the cabin sits in the picture. */
  const CABIN = `precision highp float;varying vec2 v;uniform sampler2D a,b,seat;uniform vec4 cab;uniform vec2 dir;uniform float time,dim,pick,wave,sharp,night;uniform vec2 pickAt,px;${X.SHARP}${X.DUSK}
  float row(float y){return y<-1.205?0.:y<-.735?1.:y<0.?2.:y<.735?3.:y<1.205?4.:5.;}
  float mid(float c){return c<.5?-1.44:c<1.5?-.97:c<2.5?-.5:c<3.5?.5:c<4.5?.97:1.44;}
  vec4 at(float r,float c){return (r<-.5||r>29.5)?vec4(0.):texture2D(seat,vec2((c+.5)/6.,(r+.5)/30.));}
  void main(){vec2 w=vec2(v.x,min(v.y,1.));vec3 off=crisp(a,w,px,sharp),on=crisp(b,w,px,sharp);vec2 q=vec2(dot(v-cab.xy,dir),dot(v-cab.xy,vec2(-dir.y,dir.x)));
    float r=q.x/cab.z,y=q.y/cab.w,inside=smoothstep(1.80,1.68,abs(y))*smoothstep(-1.4,-.8,r)*smoothstep(30.4,29.8,r);
    float c=row(y),i=floor(r+.44),f=fract(r+.44);vec4 s=at(i,c);
    float n=mix(at(i-1.,c).r,s.r,smoothstep(0.,.07,f));float body=smoothstep(.255,.225,abs(y-mid(c)));
    float near=0.;for(int k=-2;k<=2;k++){float w=1.-abs(float(k)+.5-f)*.36;near+=max(w,0.)*(at(i+float(k),2.).r+at(i+float(k),3.).r)*.5;}near=clamp(near/2.9,0.,1.);
    float m=mix(near,n,body)*inside;if(night>0.)off=mix(off,dusk(off,texture2D(a,w,5.).rgb),night);vec3 col=mix(off,on,m);
    float d=length(vec2((f-.44)*.79,y-mid(c))),halo=exp(-d*d*16.),ring=smoothstep(.042,.012,abs(d-.17));
    vec3 grey=vec3(dot(col,vec3(.3,.6,.1)));
    col=mix(col,grey*vec3(1.9,.30,.16)+vec3(.20,.012,.0),s.b*body*inside*.86);
    float beat=.62+.38*sin(time*6.);col=mix(col,vec3(.62,.20,.04),s.a*inside*body*(1.-s.r)*.34);col+=vec3(1.,.42,.08)*s.a*inside*body*(halo*.35*beat+ring*.95*beat);
    col+=vec3(1.,.86,.62)*s.g*inside*halo*1.15;
    col+=vec3(1.,.80,.52)*inside*exp(-(r-wave)*(r-wave)*.16)*(.30+.45*halo);
    if(pick>.5){float e=length(vec2((r-pickAt.x)*.79,y-mid(pickAt.y)));col+=vec3(1.)*smoothstep(.045,.0,abs(e-.36))*.95*inside;}
    col=mix(col,vec3(.10,.14,.165)*(1.-night*.6),smoothstep(.992,1.03,v.y));gl_FragColor=vec4(col*dim,1.);}`;
  const program = frag => X.program(gl, VERT, frag);
  let film, cabin, seatTex, warm = false; const seatData = new Uint8Array(N * 4), sofar = new Float32Array(N * 4), goal = new Float32Array(N * 4);
  const setup = () => { warm = false; film = program(FILM); cabin = program(CABIN); X.triangle(gl); seatTex = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, seatTex); for (const [k, x] of [[gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE], [gl.TEXTURE_MIN_FILTER, gl.NEAREST], [gl.TEXTURE_MAG_FILTER, gl.NEAREST]]) gl.texParameteri(gl.TEXTURE_2D, k, x); };
  if (gl) setup();

  /* ---------- loading: what is on screen first, the flight afterwards, rough to fine ---------- */
  let run = 0;
  const load = async () => {
    const me = ++run, k = tall ? 't' : 'd'; plates = {}; frames = []; cache.forEach(q => gl.deleteTexture(q.t)); cache.clear(); if (reel) { gl.deleteTexture(reel.t); gl.deleteTexture(reel.flow); } reel = null;
    info = await (await fetch(`img/cabin-${k}.json`)).json(); if (me !== run) return; seats = info.seats.map(([r, c, x, y]) => ({ r, c, x, y })); grid(); want = toFrame(asked); place();
    const [hero, depth] = await Promise.all([plate(`img/hero-${k}.webp`), plate(`img/hero-${k}-z.webp`)]); if (me !== run) return; if (gl) await film.ready; if (me !== run) return; plates.hero = hero; plates.depth = depth; dirty = true; requestAnimationFrame(() => stage.classList.add('live'));
    const [off, on] = await Promise.all([plate(`img/cabin-${k}-off.webp`), plate(`img/cabin-${k}-on.webp`)]); if (gl) await cabin.ready; if (me !== run) return; plates.off = off; plates.on = on; dirty = true; stage.classList.add('ready');
    if (still) return; await sheet(k, me).catch(() => {}); if (me !== run) return; const order = [...Array(LAST + 1).keys()]; // the ones close to the visitor come first
    const large = info.large && canvas.width > 2000, next = async () => { while (order.length && me === run) { order.sort((a, b) => Math.abs(b - want) - Math.abs(a - want)); const i = order.pop(); try { frames[i] = await X.file(`img/flight/${large && info.fine ? 'x' : k}${String(i).padStart(2, '0')}.webp`); dirty = true; } catch { /* one missing picture: its neighbours fill the gap */ } } }; await Promise.all([next(), next(), next(), next()]); stage.classList.add('full');
    if (large && !tall) for (const [name, src] of [['off', 'cabin-x-off'], ['on', 'cabin-x-on'], ['hero', 'hero-x']]) { const t = await plate(`img/${src}.webp`); if (me !== run) return gl.deleteTexture(t); gl.deleteTexture(plates[name]); plates[name] = t; dirty = true; }
  };
  /** All 64 pictures small, on one sheet, and the movement between them. With these the flight works before the sharp pictures are here. */
  const sheet = async (k, me) => {
    const [map, small, flow] = await Promise.all([fetch(`img/flight/move-${k}.json`).then(r => r.json()), X.file(`img/flight/reel-${k}.webp`), X.file(`img/flight/move-${k}.webp`)]), pic = await X.unpack(small, gl.getParameter(gl.MAX_TEXTURE_SIZE)), size = [pic.width / map.cols, pic.height / map.rows];
    const t = await X.bigTexture(gl, pic, false), f = X.texture(gl, await X.unpack(flow), false); if (me !== run) { gl.deleteTexture(t); gl.deleteTexture(f); return; } reel = { ...map, t, flow: f, edge: size.map(v => .6 / v), edgeFlow: map.grid.map(v => .5 / v) }; reelAt = performance.now(); dirty = true;
  };
  /** The sharp pictures around the camera, or around the place it is flying to. They are unpacked in the background, two at a time. */
  const KEEP = matchMedia('(max-width:760px)').matches ? 9 : 12; let unpacking = 0; const asked_ = new Set();
  const gather = () => {
    const c = Math.abs(want - at) > 4 ? want : at, i = Math.floor(c), near = j => Math.min(Math.abs(j - at), Math.abs(j - want));
    for (const j of way > 0 ? [i, i + 1, i + 2, i + 3, i - 1, i + 4, i + 5, i - 2] : [i, i + 1, i - 1, i - 2, i + 2, i - 3, i - 4, i + 3]) {
      if (unpacking > 1) break; if (j < 1 || j > LAST || !frames[j] || cache.has(j) || asked_.has(j)) continue; const me = run; asked_.add(j); unpacking++;
      X.unpack(frames[j]).then(pic => { if (me !== run || near(j) > 8) { if (pic.close) pic.close(); return; } cache.set(j, { t: X.texture(gl, pic, pic.width > canvas.width * 1.25), at: performance.now() }); while (cache.size > KEEP) { let far = null; for (const q of cache.keys()) if (far === null || near(q) > near(far)) far = q; gl.deleteTexture(cache.get(far).t); cache.delete(far); } }).catch(() => {}).finally(() => { unpacking--; asked_.delete(j); dirty = true; });
    }
  };
  /** A sharp picture and how far it has come in, so that it takes over from the small one without a jump. */
  const sharp = (j, now) => { if (j === 0) return [plates.hero, 1]; const q = cache.get(j); return q ? [q.t, reel ? clamp((now - q.at) / 160) : 1] : [null, 0]; };

  /* ---------- where things are ---------- */
  const LIFT = .085; // on a phone the switches cover the front rows, so the plane moves up a little
  /* pace: how far the scroll is when each frame is due, so the camera moves evenly although some frames are further apart */
  const toFrame = p => { const t = info && info.pace; if (!t) return p * LAST; let i = 1; while (i < LAST && t[i] < p) i++; return i - 1 + clamp((p - t[i - 1]) / (t[i] - t[i - 1])); };
  const toScroll = f => { const t = info && info.pace, i = Math.min(LAST - 1, Math.floor(f)); return t ? t[i] + (t[i + 1] - t[i]) * (f - i) : f / LAST; };
  let cab = [0, 0, 1, 1], dir = [1, 0], fit = [1, 1, 0, 0];
  const grid = () => { // the seats lie in a straight grid, so four numbers describe all of them
    const a = seats[0], b = seats[(ROWS - 1) * COLS], f = seats[5], dx = b.x - a.x, dy = b.y - a.y, L = Math.hypot(dx, dy); dir = [dx / L, dy / L]; const n = [-dir[1], dir[0]];
    const w = ((f.x - a.x) * n[0] + (f.y - a.y) * n[1]) / 2.88, cx = (a.x + f.x) / 2, cy = (a.y + f.y) / 2; cab = [cx, cy, L / (ROWS - 1), w];
  };
  const place = () => { // like object-fit: cover, but it keeps the seats in view
    const pr = tall ? 1200 / 2460 : 16 / 9, vr = W / H; let sx = 1, sy = 1; if (vr > pr) sy = pr / vr; else sx = vr / pr;
    const xs = seats.map(s => s.x), ys = seats.map(s => s.y), cx = seats.length ? (Math.min(...xs) + Math.max(...xs)) / 2 : .5, cy = seats.length ? (Math.min(...ys) + Math.max(...ys)) / 2 : .5, k = ease(clamp((at / LAST - .4) / .6));
    const px = clamp(.5 + (cx - .5) * k, sx / 2, 1 - sx / 2), py = clamp((tall ? .5 : .56) + (cy - (tall ? .5 : .56)) * k, sy / 2, 1 - sy / 2); fit = [sx, sy, px - sx / 2, 1 - (py + sy / 2 + (tall ? LIFT * k * sy : 0))];
  };
  const toScreen = (x, y) => [(x - fit[2]) / fit[0] * W, (1 - (1 - y - fit[3]) / fit[1]) * H], fromScreen = (x, y) => [x / W * fit[0] + fit[2], 1 - ((1 - y / H) * fit[1] + fit[3])];
  const seatAt = (px, py) => { const [x, y] = fromScreen(px, py), n = [-dir[1], dir[0]], r = ((x - cab[0]) * dir[0] + (y - cab[1]) * dir[1]) / cab[2], w = ((x - cab[0]) * n[0] + (y - cab[1]) * n[1]) / cab[3]; if (r < -.7 || r > ROWS - .3 || Math.abs(w) > 1.85) return null; let c = 0; SEAT_Y.forEach((q, i) => { if (Math.abs(q - w) < Math.abs(SEAT_Y[c] - w)) c = i; }); return clamp(Math.round(r), 0, ROWS - 1) * COLS + c; };

  const pace = new X.Pace();
  const size = () => {
    W = stage.clientWidth; H = stage.clientHeight; dpr = Math.min(devicePixelRatio || 1, W < 760 ? 2.5 : 2); if (W * dpr > 3200) dpr = 3200 / W; dpr = pace.ratio(dpr);
    canvas.width = Math.round(W * dpr); canvas.height = Math.round(H * dpr); over.width = Math.round(W * dpr); over.height = Math.round(H * dpr);
    const t = W / H < .82; if (t !== tall) { tall = t; load().catch(e => console.warn('The pictures did not load.', e)); } place(); dirty = true;
  };

  /* ---------- seats and sparks ---------- */
  const flashes = new Float32Array(N), sparks = []; let picked = -1, wave = -99, asked = 0;
  const HUE = { EMAIL: '112,205,255', SMS: '255,140,84', PUSH: '255,246,228' };
  const door = () => info.door || [seats[0].x, seats[0].y], spark = (seat, channel, ms) => { if (calm || seat == null) return; const s = seats[seat]; if (s) sparks.push({ seat, s, channel, t: 0, ms: Math.max(420, ms) }); };
  const set = (seat, state) => { const i = seat * 4; goal[i] = state === 'SENT' ? 1 : 0; goal[i + 2] = state === 'DLQ' ? 1 : 0; goal[i + 3] = state === 'RETRYING' ? 1 : 0; if (state === 'SENT') flashes[seat] = 1; dirty = true; };
  const drawSparks = dt => {
    ink.setTransform(dpr, 0, 0, dpr, 0, 0); ink.clearRect(0, 0, W, H); const show = clamp((at / LAST - .97) / .03);
    if (sparks.length && info) {
      ink.globalCompositeOperation = 'lighter'; const [dx, dy] = door(), n = [-dir[1], dir[0]], unit = Math.abs(cab[2]) * (tall ? H / fit[1] : W / fit[0]);
      for (let i = sparks.length - 1; i >= 0; i--) {
        const q = sparks[i]; q.t += dt / q.ms; if (q.t >= 1) { sparks.splice(i, 1); continue; } if (show < .5) continue;
        const along = (q.s.x - cab[0]) * dir[0] + (q.s.y - cab[1]) * dir[1], turn = [cab[0] + dir[0] * along, cab[1] + dir[1] * along], first = [cab[0] - dir[0] * cab[2] * 1.4, cab[1] - dir[1] * cab[2] * 1.4];
        const path = [[dx, dy], first, turn, [q.s.x, q.s.y]].map(p => toScreen(...p)), len = [0]; for (let j = 1; j < 4; j++) len.push(len[j - 1] + Math.hypot(path[j][0] - path[j - 1][0], path[j][1] - path[j - 1][1]));
        const point = d => { let j = 1; while (j < 3 && d > len[j]) j++; const f = clamp((d - len[j - 1]) / (len[j] - len[j - 1] || 1)); return [path[j - 1][0] + (path[j][0] - path[j - 1][0]) * f, path[j - 1][1] + (path[j][1] - path[j - 1][1]) * f]; };
        const head = ease(q.t) * len[3], tail = Math.max(0, head - 26 - unit * 3.4 * Math.sin(q.t * Math.PI)); let p = point(tail);
        for (let s = 1; s <= 9; s++) { const e = point(tail + (head - tail) * s / 9); ink.strokeStyle = `rgba(${HUE[q.channel]},${(s / 9) ** 2 * .9})`; ink.lineWidth = Math.max(1.4, unit * .075) * (.5 + s / 18); ink.lineCap = 'round'; ink.beginPath(); ink.moveTo(...p); ink.lineTo(...e); ink.stroke(); p = e; }
        const r = Math.max(6, unit * .42), g = ink.createRadialGradient(...p, 0, ...p, r); g.addColorStop(0, `rgba(${HUE[q.channel]},.95)`); g.addColorStop(.25, `rgba(${HUE[q.channel]},.38)`); g.addColorStop(1, `rgba(${HUE[q.channel]},0)`); ink.fillStyle = g; ink.fillRect(p[0] - r, p[1] - r, r * 2, r * 2);
      }
      ink.globalCompositeOperation = 'source-over';
    }
  };
  /** Beacons and wing lights, only while we stand at the window. */
  const drawLights = now => {
    const k = 1 - clamp(at / 1.2); if (k <= 0 || !info || !plates.hero) return; ink.globalCompositeOperation = 'lighter';
    const lamp = (p, rgb, size, on) => { if (!p || on <= 0) return; const [x, y] = toScreen(p[0] - eye[0] * .0, p[1]), r = size * Math.min(W, H * 1.2); const g = ink.createRadialGradient(x, y, 0, x, y, r); g.addColorStop(0, `rgba(${rgb},${.95 * on * k})`); g.addColorStop(.12, `rgba(${rgb},${.5 * on * k})`); g.addColorStop(1, `rgba(${rgb},0)`); ink.fillStyle = g; ink.fillRect(x - r, y - r, r * 2, r * 2); };
    const beat = (period, shift, width) => { const t = ((now / 1000 + shift) % period) / width; return t < 1 ? Math.sin(t * Math.PI) : 0; }, s = calm ? 0 : 1;
    lamp(info.hero.beacon, '255,58,24', .05, s * beat(1.15, 0, .22)); lamp(info.hero.belly, '255,58,24', .036, s * beat(1.15, .55, .22)); for (const t of [info.hero.tipR, info.hero.tipL]) if (t) lamp(t, '255,255,255', .05, s * Math.max(beat(1.5, .2, .07), beat(1.5, .05, .07))); ink.globalCompositeOperation = 'source-over';
  };

  /* ---------- one picture ---------- */
  let eye = [0, 0], eyeWant = [0, 0];
  const bind = (t, unit) => { gl.activeTexture(gl.TEXTURE0 + unit); gl.bindTexture(gl.TEXTURE_2D, t); };
  /** One moment of the flight: between a and b, `part` of the way. The last touch of sharpness waits until the camera rests, which saves half of the work. */
  const film_ = ([a, gotA], [b, gotB], i, part, mixed, deep, flows) => {
    const u = film.u, tile = j => [j % reel.cols / reel.cols, Math.floor(j / reel.cols) / reel.rows, 1 / reel.cols, 1 / reel.rows]; gl.useProgram(film.p); bind(a || plates.hero, 0); bind(b || plates.hero, 1); bind(plates.depth, 2); bind(reel ? reel.t : plates.depth, 3); bind(reel ? reel.flow : plates.depth, 4);
    ['a', 'b', 'z', 'reel', 'flow'].forEach((k, n) => gl.uniform1i(u[k], n)); gl.uniform1f(u.part, part); gl.uniform1f(u.mixed, mixed); gl.uniform1f(u.deep, deep); gl.uniform1f(u.gotA, a ? gotA : 0); gl.uniform1f(u.gotB, b ? gotB : 0); gl.uniform1f(u.flows, flows ? 1 : 0); gl.uniform1f(u.sharp, SHARP * calmly); gl.uniform1f(u.night, night); gl.uniform2f(u.eye, eye[0], eye[1]); gl.uniform2f(u.px, fit[0] / canvas.width, fit[1] / canvas.height); gl.uniform4f(u.fit, ...fit);
    if (reel) { gl.uniform4f(u.inA, ...tile(i)); gl.uniform4f(u.inB, ...tile(Math.min(LAST, i + 1))); gl.uniform2f(u.edge, ...reel.edge); gl.uniform2f(u.edgeFlow, ...reel.edgeFlow); const q = Math.min(LAST - 1, i); gl.uniform4f(u.inFlow, q % 8 / 8, Math.floor(q / 8) / 8, .125, .125); gl.uniform4f(u.span, ...reel.range[q]); } gl.drawArrays(gl.TRIANGLES, 0, 3);
  };
  /** The next drawing only covers part of what is there. */
  const over_ = (part, work) => { gl.enable(gl.BLEND); gl.blendColor(0, 0, 0, part); gl.blendFunc(gl.CONSTANT_ALPHA, gl.ONE_MINUS_CONSTANT_ALPHA); work(); gl.disable(gl.BLEND); };
  const cabin_ = now => {
    gl.useProgram(cabin.p); bind(plates.off, 0); bind(plates.on, 1); bind(seatTex, 2); for (let i = 0; i < N * 4; i++) seatData[i] = clamp(sofar[i]) * 255; gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, COLS, ROWS, 0, gl.RGBA, gl.UNSIGNED_BYTE, seatData); const u = cabin.u;
    gl.uniform1i(u.a, 0); gl.uniform1i(u.b, 1); gl.uniform1i(u.seat, 2); gl.uniform4f(u.cab, ...cab); gl.uniform2f(u.dir, ...dir); gl.uniform1f(u.time, now / 1000); gl.uniform1f(u.dim, 1); gl.uniform1f(u.night, night); gl.uniform1f(u.sharp, SHARP); gl.uniform2f(u.px, fit[0] / canvas.width, fit[1] / canvas.height); gl.uniform1f(u.wave, wave); gl.uniform1f(u.pick, picked >= 0 ? 1 : 0); gl.uniform2f(u.pickAt, Math.floor(Math.max(0, picked) / COLS), Math.max(0, picked) % COLS); gl.uniform4f(u.fit, ...fit); gl.drawArrays(gl.TRIANGLES, 0, 3);
  };
  const draw = now => {
    if (!plates.hero) return false; const i = Math.min(LAST, Math.floor(at)), f = at - i, hero = [plates.hero, 1]; let more = calmly < 1;
    if (plates.off && !warm) { warm = true; gl.viewport(0, 0, 1, 1); cabin_(now); } // its first drawing takes long, so that happens now, in one pixel that is painted over
    gl.viewport(0, 0, canvas.width, canvas.height); if (at > LAST - .02 && plates.off) { gather(); cabin_(now); return more; }
    const start = () => film_(hero, hero, 0, 0, 0, clamp(1 - at), false); if (at < .02) { gather(); start(); return more; } gather();
    const flight = () => {
      const a = sharp(i, now), b = sharp(Math.min(LAST, i + 1), now); if (a[1] < 1 || f > 0 && b[1] < 1) more = true;
      if (reel || a[0] && b[0]) film_(a, b, i, f, f, clamp(1 - at), !!reel); else { let best = null; for (const j of cache.keys()) if (best === null || Math.abs(j - at) < Math.abs(best - at)) best = j; const q = best === null ? hero : [cache.get(best).t, 1]; film_(q, q, i, 0, 0, 0, false); }
      if (at > LAST - 1 && plates.off) over_(ease(f), () => cabin_(now)); // the lamps of the passengers who know come up with the last metres
    };
    const come = reel ? clamp((now - reelAt) / 300) : cache.size ? 1 : 0; if (come === 1) { flight(); return more; }
    const k = plates.off ? ease(clamp((at / LAST - .3) / .4)) : 0; if (k < 1) start(); if (k > 0) k < 1 ? over_(k, () => cabin_(now)) : cabin_(now); if (come > 0) { more = true; const x = at > LAST - 1; if (x) flight(); else over_(come, flight); } return more;
  };
  /** Without WebGL: no flight and no depth, but the same cabin, seat by seat on a plain canvas. */
  const flatly = () => {
    const pic = at > LAST / 2 && plates.off ? plates.off : plates.hero; if (!pic) return; flat.setTransform(dpr, 0, 0, dpr, 0, 0); const [x0, y0] = toScreen(0, 0), w = W / fit[0], h = H / fit[1]; flat.fillStyle = '#1d2a31'; flat.fillRect(0, 0, W, H); flat.drawImage(pic, x0, y0, w, h); if (pic !== plates.off || !plates.on) return;
    const iw = plates.on.naturalWidth, ih = plates.on.naturalHeight, long = Math.abs(cab[2]), wide = Math.abs(cab[3]) * .47, cw = tall ? wide : long, ch = tall ? long : wide, lead = long * .06;
    seats.forEach((s, i) => { const x = s.x - cw / 2 + dir[0] * lead, y = s.y - ch / 2 + dir[1] * lead, box = [x0 + x * w, y0 + y * h, cw * w, ch * h], [know, , lost, again] = goal.subarray(i * 4, i * 4 + 4); if (know) flat.drawImage(plates.on, x * iw, y * ih, cw * iw, ch * ih, ...box); if (lost) { flat.fillStyle = 'rgba(217,45,16,.72)'; flat.fillRect(...box); } if (again) { flat.strokeStyle = '#ff8a2a'; flat.lineWidth = 2; flat.strokeRect(box[0] + 2, box[1] + 2, box[2] - 4, box[3] - 4); } });
  };
  let before = 0, busy = false, blank = false, night = G.light.night ? 1 : 0, nightWant = night; // the camera follows the visitor all the time, and comes to rest on a whole picture, because those are the sharpest
  const loop = now => {
    if (!seen || document.hidden) { tick = 0; return; } tick = requestAnimationFrame(loop); const gap = now - before, dt = Math.min(60, gap), passed = Math.min(200, gap); before = now; // passed: the camera keeps up with the visitor on a slow machine too
    const follows = now - followed < 140, p = still ? (want > LAST / 2 ? LAST : 0) : follows ? want : clamp(Math.round(want + way * .2), 0, LAST), far = Math.abs(p - at); if (pace.took(busy ? gap : 16, X.moving() || far > .02)) size();
    const calmTo = far > .02 ? 0 : 1; calmly += (calmTo - calmly) * (1 - Math.exp(-passed / 110)); if (Math.abs(calmTo - calmly) < .02) calmly = calmTo; else dirty = true;
    if (at !== p) { at += (p - at) * (still ? 1 : 1 - Math.exp(-passed / (follows || far > 1 ? 95 : 170))); if (Math.abs(p - at) < .01) at = p; place(); dirty = true; G.cabin.moved && G.cabin.moved(toScroll(at)); }
    if (at < 1 && !still) { eyeWant[2] = (eyeWant[2] || 0) + dt; const d = eyeWant[2] / 1000, tx = eyeWant[0] + Math.sin(d * .33) * .0022, ty = eyeWant[1] + Math.sin(d * .23 + 1) * .0011; const k = 1 - Math.exp(-dt / 325); eye[0] += (tx - eye[0]) * k; eye[1] += (ty - eye[1]) * k; dirty = true; }
    if (night !== nightWant) { night = calm || Math.abs(nightWant - night) < .01 ? nightWant : night + (nightWant - night) * (1 - Math.exp(-dt / 220)); dirty = true; }
    if (wave > -20) { wave += dt * .021; if (wave > 40) wave = -99; }
    let moving = sparks.length > 0 || wave > -20; for (let s = 0; s < N; s++) { const i = s * 4; if (flashes[s] > .004) { flashes[s] *= Math.exp(-dt / 260); moving = true; } goal[i + 1] = flashes[s]; for (let q = 0; q < 4; q++) { const d = goal[i + q] - sofar[i + q]; if (Math.abs(d) > .004) { sofar[i + q] += d * (q === 1 ? 1 : 1 - Math.exp(-dt / (q ? 90 : 130))); moving = true; } else sofar[i + q] = goal[i + q]; } if (goal[i + 3]) moving = true; }
    busy = dirty || moving; if (busy) { dirty = moving; if (gl ? draw(now) : flatly()) dirty = true; } const lit = sparks.length > 0 || at < 1.2; if (lit || !blank) { drawSparks(dt); drawLights(now); } blank = !lit;
  };
  const wake = () => { if (!tick && seen && !document.hidden) { before = performance.now(); tick = requestAnimationFrame(loop); } };

  G.light.listen(on => { nightWant = on ? 1 : 0; wake(); }); if (flat) stage.classList.add('flat');

  /* ---------- what the rest of the page may ask for ---------- */
  G.cabin = {
    N, name: i => (Math.floor(i / COLS) + 1) + LETTER[i % COLS], go: p => { asked = clamp(p); const w = toFrame(asked); if (w !== want) { way = w > want ? 1 : -1; want = w; followed = performance.now(); } wake(); }, set, spark, seatAt, pick: i => { picked = i; dirty = true; }, spot: i => seats[i] && toScreen(seats[i].x, seats[i].y),
    cheer: () => { if (!still) { wave = -6; wake(); } },
    clear: () => { wave = -99; goal.fill(0); flashes.fill(0); sparks.length = 0; dirty = true; }, debug: () => ({ at, want, loaded: frames.filter(Boolean).length, cached: [...cache.keys()], reel: !!reel, clear: sharp(Math.floor(at), performance.now())[1], tall, W, H, dpr, fit }), jump: p => { want = at = clamp(p) * LAST; place(); dirty = true; G.cabin.moved && G.cabin.moved(clamp(p)); wake(); }
  };
  canvas.addEventListener('webglcontextlost', e => { e.preventDefault(); reel = null; plates = {}; cache.clear(); stage.classList.remove('live'); }); canvas.addEventListener('webglcontextrestored', () => { setup(); load(); });
  if (matchMedia('(hover:hover)').matches) stage.addEventListener('pointermove', e => { eyeWant[0] = (e.clientX / W - .5) * -.013; eyeWant[1] = (e.clientY / H - .5) * -.007; });
  new IntersectionObserver(([e]) => { seen = e.isIntersecting; wake(); }, { rootMargin: '10%' }).observe(stage); document.addEventListener('visibilitychange', wake); new ResizeObserver(size).observe(stage); size(); wake();
})();
