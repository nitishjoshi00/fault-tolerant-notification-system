/* Shared by the cabin and the hall: pictures that get to the graphics card without stopping the page.
   A browser unpacks a picture on the main thread when WebGL asks for it, which took up to 59 ms each time. Here it is
   unpacked in the background first, so what is left for the main thread is a copy. */
(() => {
  const RAW = { premultiplyAlpha: 'none', colorSpaceConversion: 'none' }, waiting = new Map();
  const context = canvas => { const how = { alpha: false, antialias: false, powerPreference: 'high-performance' }; return canvas.getContext('webgl2', how) || canvas.getContext('webgl', how); };
  /** The packed file, kept as it came. It is ten to twenty times smaller than the picture. */
  const file = src => { if (!waiting.has(src)) waiting.set(src, fetch(src).then(r => { if (!r.ok) throw new Error(src + ' ' + r.status); return r.blob(); }).catch(e => { waiting.delete(src); throw e; })); return waiting.get(src); };
  const element = blob => new Promise((ok, no) => { const i = new Image(), url = URL.createObjectURL(blob); i.onload = () => { URL.revokeObjectURL(url); ok(i); }; i.onerror = no; i.src = url; });
  const unpack = async (blob, max) => {
    if (!window.createImageBitmap) return element(blob);
    try { let b = await createImageBitmap(blob, RAW); if (max && b.width > max) { const small = await createImageBitmap(b, { ...RAW, resizeWidth: max, resizeHeight: Math.round(b.height * max / b.width), resizeQuality: 'high' }); b.close(); b = small; } return b; } catch { return element(blob); }
  };
  /** @param smooth keeps smaller copies too, so that a big picture stays calm when it is shown small */
  const texture = (gl, source, smooth) => {
    const t = gl.createTexture(), mips = smooth && window.WebGL2RenderingContext && gl instanceof WebGL2RenderingContext; gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, t);
    for (const [k, v] of [[gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE], [gl.TEXTURE_MIN_FILTER, mips ? gl.LINEAR_MIPMAP_LINEAR : gl.LINEAR], [gl.TEXTURE_MAG_FILTER, gl.LINEAR]]) gl.texParameteri(gl.TEXTURE_2D, k, v);
    gl.pixelStorei(gl.UNPACK_COLORSPACE_CONVERSION_WEBGL, gl.NONE); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
    if (source) { gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, source); if (mips) gl.generateMipmap(gl.TEXTURE_2D); if (source.close) source.close(); } return t;
  };
  /** The same for a very big picture, a strip in each frame, because even a copy of 48 MB stops the page for a moment. */
  const bigTexture = async (gl, source, smooth) => {
    const { width: w, height: h } = source, two = window.WebGL2RenderingContext && gl instanceof WebGL2RenderingContext; if (!source.close || !two || w * h < 2e6) return texture(gl, source, smooth);
    const t = texture(gl, null, smooth), STRIP = 256; gl.texStorage2D(gl.TEXTURE_2D, smooth ? Math.floor(Math.log2(Math.max(w, h))) + 1 : 1, gl.RGBA8, w, h);
    for (let y = 0; y < h; y += STRIP) { const strip = await createImageBitmap(source, 0, y, w, Math.min(STRIP, h - y), RAW); gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, t); gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, y, gl.RGBA, gl.UNSIGNED_BYTE, strip); strip.close(); await new Promise(ok => setTimeout(ok, 12)); }
    source.close(); gl.bindTexture(gl.TEXTURE_2D, t); if (smooth) gl.generateMipmap(gl.TEXTURE_2D); return t;
  };
  /** A picture for a plain canvas, unpacked before it is needed. */
  const picture = async src => { const blob = await file(src); try { return await createImageBitmap(blob); } catch { return element(blob); } };
  /** A small program for the graphics card. It is built in the background: asking it anything too early would stop the page until it is done, so wait for `ready` first. */
  const program = (gl, vert, frag) => {
    const p = gl.createProgram(), parts = [[gl.VERTEX_SHADER, vert], [gl.FRAGMENT_SHADER, frag]].map(([t, s]) => { const h = gl.createShader(t); gl.shaderSource(h, s); gl.compileShader(h); gl.attachShader(p, h); return h; });
    gl.bindAttribLocation(p, 0, 'p'); gl.linkProgram(p); const u = {}, side = gl.getExtension('KHR_parallel_shader_compile'), me = { p, u };
    me.ready = (async () => {
      while (side && !gl.isContextLost() && !gl.getProgramParameter(p, side.COMPLETION_STATUS_KHR)) await new Promise(ok => setTimeout(ok, 10)); if (gl.isContextLost()) return me;
      if (!gl.getProgramParameter(p, gl.LINK_STATUS)) console.error(gl.getProgramInfoLog(p), ...parts.map(h => gl.getShaderInfoLog(h)));
      for (let i = 0, n = gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS); i < n; i++) { const k = gl.getActiveUniform(p, i).name.replace('[0]', ''); u[k] = gl.getUniformLocation(p, k); } return me;
    })(); return me;
  };
  const triangle = gl => { const b = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, b); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0); };
  let scrolled = -1e9; addEventListener('scroll', () => { scrolled = performance.now(); }, { passive: true });
  const moving = () => performance.now() - scrolled < 220;
  /** Waits for a moment in which nobody scrolls, for work that would be felt. After two seconds it goes ahead anyway. */
  const quiet = async () => { for (let i = 0; i < 40 && moving(); i++) await new Promise(ok => setTimeout(ok, 50)); };
  /** Sharp when it stands still, smooth while it moves. A machine that can't draw every pixel in time draws fewer of them during a movement,
      and all of them again as soon as it stops. Tell it how long each frame took; it answers true when the canvas has to change its size. */
  class Pace {
    run = 1; rest = 1; going = false; late = 0; seen = 0; mean = 16; count = 0;
    ratio(full) { return this.going ? Math.max(Math.min(.85, full), full * Math.min(this.run, this.rest)) : Math.max(Math.min(full, Math.max(1, full * .7)), full * this.rest); }
    took(ms, going) {
      if (ms > 1500) return false; const now = () => this.going ? Math.min(this.run, this.rest) : this.rest, before = now(); this.going = going;
      if (going) { this.seen++; if (ms > 21) this.late += ms > 50 ? 2.5 : 1; if (this.late >= 8 && this.run > .42) { this.run *= ms > 50 ? .62 : .78; this.seen = this.late = 0; } else if (this.seen >= 14) this.seen = this.late = 0; }
      else { this.seen = this.late = 0; this.count++; this.mean = this.mean * .95 + ms * .05; if (this.count > 30 && this.mean > 28 && this.rest > .5) { this.rest *= .86; this.count = 0; this.mean = 16; } }
      return Math.abs(now() - before) > .01;
    }
  }
  /** A light touch of sharpness for pictures that are shown larger or smaller than they are. */
  const SHARP = 'vec3 crisp(sampler2D t,vec2 u,vec2 px,float k){vec3 c=texture2D(t,u).rgb;if(k<=0.)return c;vec3 b=texture2D(t,u+vec2(px.x,0.)).rgb+texture2D(t,u-vec2(px.x,0.)).rgb+texture2D(t,u+vec2(0.,px.y)).rgb+texture2D(t,u-vec2(0.,px.y)).rgb;return clamp(c+(c-b*.25)*k,0.,1.);}';
  /** The same picture at night: everything goes dark and blue, and what is a lamp, a lit window or a sign stays bright. m: a blurred copy of the picture, for the glow around the lamps. */
  const DUSK = `vec3 dusk(vec3 c,vec3 m){float l=dot(c,vec3(.3,.6,.1)),n=dot(m,vec3(.3,.6,.1)),near=smoothstep(.12,.4,m.r-max(m.g,m.b)),lamp=max(smoothstep(.86,.97,l)*smoothstep(.03,.1,c.r-c.b),near*smoothstep(.7,.9,l)),red=smoothstep(.36,.56,c.r-max(c.g,c.b))*.8;
    return (l*vec3(.24,.33,.56)+c*vec3(.12,.12,.16))*(.42+.62*l)*(1.-min(1.,lamp+red))+c*vec3(1.06,.95,.78)*lamp+c*vec3(.98,.8,.7)*red*(1.-lamp)+vec3(.30,.17,.05)*smoothstep(.72,.95,n)*smoothstep(.04,.12,m.r-m.b)+vec3(.16,.03,.01)*near;}`;
  window.Gate.screen = { context, file, unpack, picture, texture, bigTexture, program, triangle, moving, quiet, Pace, SHARP, DUSK };
})();
