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
  const program = (gl, vert, frag) => {
    const p = gl.createProgram(); for (const [t, s] of [[gl.VERTEX_SHADER, vert], [gl.FRAGMENT_SHADER, frag]]) { const h = gl.createShader(t); gl.shaderSource(h, s); gl.compileShader(h); if (!gl.getShaderParameter(h, gl.COMPILE_STATUS)) console.error(gl.getShaderInfoLog(h)); gl.attachShader(p, h); }
    gl.bindAttribLocation(p, 0, 'p'); gl.linkProgram(p); const u = {}; for (let i = 0, n = gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS); i < n; i++) { const k = gl.getActiveUniform(p, i).name.replace('[0]', ''); u[k] = gl.getUniformLocation(p, k); } return { p, u };
  };
  const triangle = gl => { const b = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, b); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0); };
  /** Draws fewer pixels on a machine that can't keep up. Ask with the time between two frames, answers true if it changed. */
  class Pace {
    constructor(least = .5) { this.scale = 1; this.least = least; this.slow = 0; this.n = 0; }
    took(ms) { if (ms > 250) return false; this.n++; if (ms > 24) this.slow++; if (this.n < 30) return false; const bad = this.slow > 14; this.n = this.slow = 0; if (!bad || this.scale <= this.least) return false; this.scale = Math.max(this.least, this.scale * .8); return true; }
  }
  /** A light touch of sharpness for pictures that are shown larger or smaller than they are. */
  const SHARP = 'vec3 crisp(sampler2D t,vec2 u,vec2 px,float k){vec3 c=texture2D(t,u).rgb;if(k<=0.)return c;vec3 b=texture2D(t,u+vec2(px.x,0.)).rgb+texture2D(t,u-vec2(px.x,0.)).rgb+texture2D(t,u+vec2(0.,px.y)).rgb+texture2D(t,u-vec2(0.,px.y)).rgb;return clamp(c+(c-b*.25)*k,0.,1.);}';
  window.Gate.screen = { context, file, unpack, texture, bigTexture, program, triangle, Pace, SHARP };
})();
