/* پیش‌نمایش گلیف با فونت مرجع؛ فقط برای نمایش است و هیچ طرحی را وارد فونت نمی‌کند. */
(function (root) {
  'use strict';
  var FS = root.FS = root.FS || {};
  function hostObj() { return root.FontStudioHost; }
  var H = root.FontStudioHost;
  var KEY = 'fontStudio.glyphPreview.v1';
  var state = { type: 'default', name: '', family: 'sans-serif', loaded: false, error: '', face: null, enabled: true, resolved: '' };

  function read() {
    try {
      var x = JSON.parse(localStorage.getItem(KEY) || '{}');
      if (x && typeof x === 'object') {
        state.type = x.type === 'device' ? 'device' : (x.type === 'app' ? 'app' : (x.type === 'file' ? 'file' : 'default'));
        state.name = String(x.name || '');
        state.family = String(x.family || 'sans-serif');
        state.enabled = x.enabled !== false;
      }
    } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('preview.js', e); }
    return state;
  }
  function save() {
    try { localStorage.setItem(KEY, JSON.stringify({ type: state.type, name: state.name, family: state.family, enabled: state.enabled })); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('preview.js', e); }
  }
  read();

  function familySafe(s) {
    return String(s || 'sans-serif').replace(/["\\]/g, '');
  }
  function cssFontFamily(stack) {
    return String(stack || 'sans-serif').split(',').map(function (part) {
      var f = part.trim();
      if (!f) return '';
      if (/^(serif|sans-serif|monospace|cursive|fantasy|system-ui|ui-serif|ui-sans-serif|ui-monospace|ui-rounded|math|emoji|fangsong)$/i.test(f)) return f;
      return '"' + f.replace(/["\\]/g, '') + '"';
    }).filter(Boolean).join(', ');
  }
  function detectAppDefaultFamily() {
    try {
      var el = document.body || document.documentElement;
      var cs = getComputedStyle(el);
      return familySafe(cs.fontFamily || getComputedStyle(document.documentElement).fontFamily || 'system-ui, sans-serif');
    } catch (e) { return 'system-ui, sans-serif'; }
  }
  function toBuffer(bytes) {
    if (typeof bytes === 'string') { var bin = atob(bytes), u = new Uint8Array(bin.length); for (var i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i); return u.buffer; }
    if (bytes instanceof ArrayBuffer) return bytes.slice(0);
    if (bytes && bytes.buffer) return bytes.buffer.slice(bytes.byteOffset || 0, (bytes.byteOffset || 0) + bytes.byteLength);
    throw new Error('Invalid font data');
  }
  var REF = null; /* { font, map:{unicode→glyphIndex}, upm, cache:Map } — فونت مرجع تجزیه‌شده با تجزیه‌گر خود استودیو */
  function releaseRef() { REF = null; }
  function yieldUi() { return new Promise(function (r) { setTimeout(r, 30); }); }
  function toU8(bytes) {
    if (typeof bytes === 'string') { var bin = atob(bytes), u = new Uint8Array(bin.length); for (var i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i); return u; }
    if (bytes instanceof Uint8Array) return bytes;
    if (bytes instanceof ArrayBuffer) return new Uint8Array(bytes);
    if (bytes && bytes.buffer) return new Uint8Array(bytes.buffer, bytes.byteOffset || 0, bytes.byteLength);
    throw new Error('Invalid font data');
  }
  /* فونت را با همان تجزیه‌گری باز می‌کند که ویرایش فونت استفاده می‌کند؛ نه به FontFace مرورگر وابسته است و نه به پشتیبانی WebView. */
  async function setRefFont(bytes) {
    await yieldUi();
    var font = FS.sfnt.loadFont(toU8(bytes));
    var map = {};
    font.glyphs.forEach(function (g, i) { (g.unicodes || []).forEach(function (u) { if (!(u in map)) map[u] = i; }); });
    REF = { font: font, map: map, upm: font.upm || 1000, cache: new Map() };
    state.loaded = true; state.error = '';
    return true;
  }
  function refGlyph(u) {
    if (!REF) return null;
    var i = REF.map[u]; if (i == null) return null;
    var e = REF.cache.get(i);
    if (!e) {
      var g = REF.font.glyphs[i];
      e = { adv: g.adv || 0, path: new Path2D(FS.geom.pathD(g.contours, false)) };
      if (REF.cache.size > 800) REF.cache.clear();
      REF.cache.set(i, e);
    }
    return e;
  }
  /* ---- حالت «تصویری» (اپ ≥ appFonts.render): فونت رمزنگاری‌شده را اپ خودش رسم می‌کند و فقط تصویر نویسه می‌دهد ---- */
  var NAT = null; /* { name, cache:Map, pending:{T:Set,E:Set}, busy, timer } */
  var EM = { T: 96, E: 512 }, LIM = { T: 64, E: 8 };
  function nativeAvailable() { var h = hostObj(); return !!(h && h.appFonts && typeof h.appFonts.renderGlyphs === 'function'); }
  function startNative(name, label) {
    if (!nativeAvailable()) throw new Error('This app version cannot render locked fonts (update the app)');
    NAT = { name: name, cache: new Map(), pending: { T: new Set(), E: new Set() }, busy: false, timer: 0 };
    state.loaded = true; state.error = ''; state.defaultLabel = label || name.replace(/^user_/, '').replace(/\.[^.]+$/, '');
  }
  function natGet(cp, kind) {
    var k = kind + cp, e = NAT.cache.get(k);
    if (e === undefined) { NAT.pending[kind].add(cp); natSchedule(); return null; }
    return e === 0 ? null : e;
  }
  function natSchedule() { if (NAT.timer || NAT.busy) return; NAT.timer = setTimeout(natFlush, 40); }
  function tint(img) {
    var c = document.createElement('canvas'); c.width = img.width; c.height = img.height;
    var x = c.getContext('2d'); x.drawImage(img, 0, 0); x.globalCompositeOperation = 'source-in'; x.fillStyle = 'rgb(120,120,120)'; x.fillRect(0, 0, c.width, c.height);
    return c;
  }
  function loadImg(b64) { return new Promise(function (res) { var im = new Image(); im.onload = function () { res(im); }; im.onerror = function () { res(null); }; im.src = 'data:image/png;base64,' + b64; }); }
  async function natFlush() {
    var N = NAT; if (!N) return; N.timer = 0; if (N.busy) return; N.busy = true; var changed = false;
    try {
      for (var kind of ['E', 'T']) {
        while (N.pending[kind].size && NAT === N) {
          var cps = Array.from(N.pending[kind]).slice(0, LIM[kind]);
          cps.forEach(function (c) { N.pending[kind].delete(c); });
          var res = null;
          try { res = await hostObj().appFonts.renderGlyphs(N.name, cps, EM[kind]); } catch (e) { res = { items: [] }; }
          if (NAT !== N) return;
          var got = {};
          for (var it of (res.items || [])) {
            var im = await loadImg(it.png);
            if (im) { N.cache.set(kind + it.cp, { adv: it.adv, cv: tint(im) }); got[it.cp] = 1; }
          }
          cps.forEach(function (c) { if (!got[c]) N.cache.set(kind + c, 0); });
          changed = true;
          if (N.cache.size > 900) { N.cache.clear(); break; }
        }
      }
    } finally { N.busy = false; }
    if (changed && FS.glyphPreview && typeof FS.glyphPreview.onUpdate === 'function') FS.glyphPreview.onUpdate();
    if (NAT === N && (N.pending.T.size || N.pending.E.size)) natSchedule();
  }
  function exportBytes(name) {
    return hostObj().appFonts.exportToStudio(name).then(function (r) { return r && r.bytes ? r.bytes : r; });
  }
  /* فونت پیش‌فرض اپلیکیشن = فونتی که اپ «isDefault» می‌داند (فونت همراه برنامه)؛ بعد فونت انتخاب‌شده (★)؛ بعد هر فونت قابل‌استخراج.
     فونت‌های دانلودی رمزنگاری‌شده (🔒) را اپ به استودیو نمی‌دهد. */
  async function resolveAppDefault() {
    state.defaultErr = '';
    try {
      var list = (hostObj() && hostObj().appFonts && H.appFonts.list && H.appFonts.list()) || [];
      var ok = list.filter(function (f) { return f && f.exportable; });
      var pick = ok.filter(function (f) { return f.isDefault; })[0] || ok.filter(function (f) { return f.isSelected; })[0] || ok[0];
      if (!pick) {
        var any = list.filter(function (f) { return f && f.renderable; });
        var np = any.filter(function (f) { return f.isDefault; })[0] || any.filter(function (f) { return f.isSelected; })[0] || any[0];
        if (np && nativeAvailable()) { startNative(np.name, np.display || np.name); state.name = ''; return true; }
        state.defaultErr = list.length ? 'locked' : 'none'; return false;
      }
      try { await setRefFont(await exportBytes(pick.name)); }
      catch (ee) { if (!nativeAvailable()) throw ee; REF = null; startNative(pick.name, pick.display || pick.name); }
      state.name = ''; state.defaultLabel = pick.display || pick.name;
      return true;
    } catch (e) { state.defaultErr = e && e.message ? e.message : String(e); return false; }
  }

  async function load() {
    state.loaded = false; state.error = ''; state.defaultLabel = ''; releaseRef(); NAT = null;
    if (state.type === 'default') {
      state.name = '';
      if (!(await resolveAppDefault())) { state.family = detectAppDefaultFamily(); state.loaded = true; if (state.defaultErr && state.defaultErr !== 'none') state.error = state.defaultErr; }
      return state;
    }
    if (state.type === 'file') {
      try {
        var fb = state.fileBytes, hw = hostObj();
        if (!fb && hw && hw.ws && hw.ws.read) fb = await hw.ws.read('preview/ref-font.bin');
        if (!fb) throw new Error('No font file');
        await setRefFont(fb); state.defaultLabel = state.name || 'file';
      } catch (e) { releaseRef(); state.loaded = false; state.error = e && e.message ? e.message : String(e); }
      return state;
    }
    if (state.type === 'device') { state.family = familySafe(state.family || 'sans-serif'); state.loaded = true; return state; }
    if (!state.name) { state.error = 'No font selected'; return state; }
    try {
      if (!hostObj() || !hostObj().appFonts || !hostObj().appFonts.exportToStudio) throw new Error('App font bridge is unavailable');
      var info = ((hostObj().appFonts.list && hostObj().appFonts.list()) || []).filter(function (f) { return f.name === state.name; })[0];
      if (info && !info.exportable && nativeAvailable()) startNative(state.name, info.display);
      else {
        try { await setRefFont(await exportBytes(state.name)); state.defaultLabel = state.name.replace(/^user_/, '').replace(/\.[^.]+$/, ''); }
        catch (ee) { if (!nativeAvailable()) throw ee; releaseRef(); startNative(state.name); }
      }
    } catch (e) {
      releaseRef(); state.loaded = false; state.error = e && e.message ? e.message : String(e);
    }
    return state;
  }

  function configure(cfg) {
    cfg = cfg || {};
    state.type = cfg.type === 'device' ? 'device' : (cfg.type === 'default' ? 'default' : (cfg.type === 'file' ? 'file' : 'app'));
    if (cfg.type === 'file' && cfg.bytes) { state.fileBytes = cfg.bytes; try { var hw = hostObj(); if (hw && hw.ws && hw.ws.put) hw.ws.put('preview/ref-font.bin', cfg.bytes); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('preview.js', e); } }
    state.name = String(cfg.name || '');
    state.family = familySafe(cfg.family || (state.type === 'device' ? 'sans-serif' : state.family));
    save();
    return load();
  }

  function get() { return { type: state.type, name: state.name, family: state.family, loaded: state.loaded, error: state.error, enabled: state.enabled, label: state.defaultLabel || '', mode: REF ? 'outline' : (NAT ? 'native' : 'text'), defaultErr: state.defaultErr || '' }; }

  /* نویسهٔ گلیف: از کد یونیکد، و اگر نبود از نام‌هایی مثل uni0628 / u1F600 */
  function charFor(g) {
    if (!g) return '';
    var u = g.unicodes && g.unicodes.length ? g.unicodes[0] : NaN;
    if (!Number.isFinite(u) && g.name) { var m = /^u(?:ni)?([0-9A-Fa-f]{4,6})$/.exec(g.name); if (m) u = parseInt(m[1], 16); }
    if (!Number.isFinite(u) || u < 32 || u > 0x10FFFF || (u >= 0xD800 && u <= 0xDFFF)) return '';
    try { return String.fromCodePoint(u); } catch (e) { return ''; }
  }
  function canPreview(g, kind) {
    if (!state.enabled || !state.loaded) return false;
    var ch = charFor(g); if (!ch) return false;
    if (NAT) return !!natGet(ch.codePointAt(0), kind || 'T');
    return REF ? !!refGlyph(ch.codePointAt(0)) : true;
  }
  function stack() {
    return cssFontFamily(familySafe(state.family)) + ', "Noto Naskh Arabic", "Noto Sans Arabic", "Noto Sans", system-ui, sans-serif';
  }
  function setEnabled(v) { state.enabled = !!v; save(); }
  function label() { return state.defaultLabel || state.name || ((REF || NAT) ? '' : state.family); }

  /* پیش‌نمایش پشت طرح: گلیف خالی پررنگ، گلیف دارای طرح کم‌رنگ (راهنما) */
  function draw(ctx, f, g, editor) {
    if (!canPreview(g, 'E')) return false;
    var s = editor.v.s, d = editor.dpr || 1, hasInk = !!(g.contours && g.contours.length), ch = charFor(g);
    ctx.save();
    ctx.fillStyle = 'rgb(120,120,120)';
    ctx.globalAlpha = hasInk ? 0.3 : 0.75;
    if (NAT) {
      var ne = natGet(ch.codePointAt(0), 'E'), wpx = 1.5 * f.upm * s;
      ctx.setTransform(d, 0, 0, d, 0, 0);
      ctx.drawImage(ne.cv, editor.X(g.adv / 2 - ne.adv * f.upm / 2 - 0.25 * f.upm), editor.Y(f.upm), wpx, wpx);
    } else if (REF) {
      var e = refGlyph(ch.codePointAt(0)), k = f.upm / REF.upm;
      ctx.setTransform(d * s * k, 0, 0, -d * s * k, d * editor.X(g.adv / 2 - e.adv * k / 2), d * editor.Y(0));
      ctx.fill(e.path, 'nonzero');
      ctx.setTransform(d, 0, 0, d, 0, 0);
    } else {
      ctx.setTransform(d, 0, 0, d, 0, 0);
      ctx.font = Math.max(8, f.upm * s) + 'px ' + stack();
      try { ctx.direction = 'ltr'; } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('preview.js', e); }
      ctx.textAlign = 'center'; ctx.textBaseline = 'alphabetic';
      ctx.fillText(ch, editor.X(g.adv / 2), editor.Y(0));
    }
    ctx.globalAlpha = 0.7; ctx.font = '11px sans-serif'; ctx.textAlign = 'center';
    ctx.fillText('Preview · ' + label(), editor.W / 2, editor.H - 10);
    ctx.restore();
    return true;
  }
  function drawThumb(ctx, f, g, ox, oy, s) {
    if (!canPreview(g, 'T')) return false;
    var ch = charFor(g);
    ctx.save(); ctx.fillStyle = 'rgb(128,128,128)'; ctx.globalAlpha = 0.85;
    if (NAT) {
      var te = natGet(ch.codePointAt(0), 'T'), tw = 1.5 * f.upm * s;
      ctx.setTransform(1, 0, 0, 1, 0, 0);
      ctx.drawImage(te.cv, ox + (g.adv / 2 - te.adv * f.upm / 2 - 0.25 * f.upm) * s, oy - f.upm * s, tw, tw);
    } else if (REF) {
      var e = refGlyph(ch.codePointAt(0)), k = f.upm / REF.upm;
      ctx.setTransform(s * k, 0, 0, -s * k, ox + (g.adv - e.adv * k) * s / 2, oy);
      ctx.fill(e.path, 'nonzero');
    } else {
      ctx.setTransform(1, 0, 0, 1, 0, 0);
      ctx.font = Math.max(8, f.upm * s) + 'px ' + stack();
      try { ctx.direction = 'ltr'; } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('preview.js', e); }
      ctx.textAlign = 'center'; ctx.textBaseline = 'alphabetic';
      ctx.fillText(ch, ox + g.adv * s / 2, oy);
    }
    ctx.restore();
    return true;
  }

  FS.glyphPreview = { get: get, configure: configure, load: load, draw: draw, drawThumb: drawThumb, canPreview: canPreview, charFor: charFor, setEnabled: setEnabled };
  load();
})(window);
