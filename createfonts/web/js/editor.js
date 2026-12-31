/* ویرایشگر گلیف روی بوم: انتخاب/جابه‌جایی، قلم، افزودن/حذف نقطه، زوم و جابه‌جایی با لمس */
(function (root) {
  'use strict';
  var FS = root.FS = root.FS || {};

  /* ۳٫۰٫۰: بزیهٔ مکعبی (g.cub) همراه Undo/Redo ذخیره می‌شود؛ در حالت مکعبی g یک «نما» با __real است */
  function snap(g) {
    var r = (g && g.__real) || g, b = null;
    try { if (r.cub && FS.cubic && FS.cubic.valid(r)) b = JSON.stringify(r.cub); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('editor.js', e); }
    var o = { c: JSON.stringify(r.contours), a: r.adv, u: (r.unicodes || []).slice(), n: r.name }; if (b) o.b = b; return o;
  }
  function restore(g, s) { g = g.__real || g; g.contours = JSON.parse(s.c); g.adv = s.a; g.unicodes = s.u.slice(); g.name = s.n; if (s.b) g.cub = JSON.parse(s.b); else delete g.cub; }
  function normalizeGlyph(g) { if (g && g.__real) { if (FS.cubic) FS.cubic.normalizeView(g); return; } var out = []; g.contours.forEach(function (c) { var n = FS.geom.normalized(c); if (n && n.length >= 2) out.push(n.map(function (p) { return { x: Math.round(p.x), y: Math.round(p.y), on: p.on }; })); }); g.contours = out; }

  function GlyphEditor(canvas, host) {
    this.cv = canvas; this.host = host; this.ctx = canvas.getContext('2d');
    this.gi = 0; this.sel = {}; this.tool = 'select'; this.multi = false; this.penOff = false; this.pen = null;
    this.brush = { size: 0, smooth: 2, angle: 35, merge: true }; this.shape = { type: 'rect', hollow: false, thick: 0, sides: 5, round: 25, square: false }; this.stroke = null; this.sh = null;
    this.showOrig = false; this.showGrid = true; this.snapOn = false; this.gridSize = 10; this.showNums = false; this.hidePts = false;
    this.v = { s: 0.2, ox: 40, oy: 300 }; this.ptrs = {}; this.mode = null; this.dirty = false;
    var self = this;
    canvas.style.touchAction = 'none';
    canvas.addEventListener('pointerdown', function (e) { self.down(e); });
    canvas.addEventListener('pointermove', function (e) { self.move(e); });
    canvas.addEventListener('pointerup', function (e) { self.up(e); });
    canvas.addEventListener('pointercancel', function (e) { self.up(e); });
    canvas.addEventListener('wheel', function (e) { e.preventDefault(); self.zoomAt(e.offsetX, e.offsetY, e.deltaY < 0 ? 1.15 : 1 / 1.15); }, { passive: false });
  }
  var P = GlyphEditor.prototype;

  P.font = function () { return this.host.font(); };
  P.glyph = function () { var f = this.font(); return f && f.glyphs[this.gi]; };
  P.resize = function () {
    var r = this.cv.getBoundingClientRect(), d = window.devicePixelRatio || 1;
    this.cv.width = Math.max(10, Math.round(r.width * d)); this.cv.height = Math.max(10, Math.round(r.height * d)); this.dpr = d; this.W = r.width; this.H = r.height;
    this.draw();
  };
  P.open = function (gi) {
    this.finishPen(); this.gi = gi; this.sel = {}; var g = this.glyph(); if (!g) return;
    normalizeGlyph(g); this.fit(); this.draw();
  };
  P.fit = function () {
    var f = this.font(), g = this.glyph(); if (!f || !this.W) return;
    var top = Math.max(f.hhea.asc, f.upm * .8), bot = Math.min(f.hhea.desc, -f.upm * .25), h = top - bot;
    var w = Math.max(g ? g.adv : f.upm, f.upm * .5) * 1.3;
    this.v.s = Math.min(this.H / (h * 1.15), this.W / w);
    this.v.ox = (this.W - (g ? g.adv : f.upm) * this.v.s) / 2; this.v.oy = this.H / 2 + (top + bot) / 2 * this.v.s;
  };
  P.X = function (x) { return this.v.ox + x * this.v.s; }; P.Y = function (y) { return this.v.oy - y * this.v.s; };
  P.fx = function (px) { return (px - this.v.ox) / this.v.s; }; P.fy = function (py) { return (this.v.oy - py) / this.v.s; };
  P.zoomAt = function (px, py, k) {
    var ns = Math.max(0.01, Math.min(8, this.v.s * k)), x = this.fx(px), y = this.fy(py);
    this.v.s = ns; this.v.ox = px - x * ns; this.v.oy = py + y * ns; this.draw();
  };
  P.setTool = function (t) { this.finishPen(); this.tool = t; this.draw(); };
  P.finishPen = function () { if (this.pen) { var g = this.glyph(); this.pen = null; if (g) { normalizeGlyph(g); this.sel = {}; this.host.changed(this.gi, true); } } };

  /* ---------- تاریخچه ---------- */
  P.begin = function () { var g = this.glyph(); this._before = g ? snap(g) : null; };
  P.end = function () {
    var g = this.glyph(); if (!g || !this._before) return;
    var after = snap(g);
    if (JSON.stringify(after) !== JSON.stringify(this._before)) this.host.pushHistory([{ gi: this.gi, before: this._before, after: after }]);
    this._before = null; this.host.changed(this.gi, false);
  };

  /* ---------- نقطه‌ها ---------- */
  P.selKeys = function () { return Object.keys(this.sel); };
  P.hasSel = function () { return this.selKeys().length > 0; };
  P.hit = function (px, py) {
    var g = this.glyph(), best = null, bd = 18 * 18; if (!g) return null;
    for (var ci = 0; ci < g.contours.length; ci++) for (var pi = 0; pi < g.contours[ci].length; pi++) {
      var p = g.contours[ci][pi], dx = this.X(p.x) - px, dy = this.Y(p.y) - py, d = dx * dx + dy * dy;
      if (d < bd) { bd = d; best = ci + ':' + pi; }
    }
    return best;
  };
  P.pt = function (k) { var a = k.split(':'); var g = this.glyph(); return g.contours[+a[0]] && g.contours[+a[0]][+a[1]]; };

  P.segments = function () {
    var g = this.glyph(), segs = [];
    g.contours.forEach(function (c, ci) {
      var n = c.length; for (var i = 0; i < n; i++) {
        if (!c[i].on) continue; var a = c[i], b = c[(i + 1) % n];
        if (b.on) segs.push({ ci: ci, i: i, quad: false, p0: a, p2: b });
        else segs.push({ ci: ci, i: i, quad: true, p0: a, c: b, p2: c[(i + 2) % n] });
      }
    });
    return segs;
  };
  P.insertAt = function (px, py) {
    var g = this.glyph(), segs = this.segments(), best = null, bd = 26 * 26, self = this;
    segs.forEach(function (s) {
      for (var k = 1; k < 24; k++) {
        var t = k / 24, x, y;
        if (s.quad) { var u = 1 - t; x = u * u * s.p0.x + 2 * u * t * s.c.x + t * t * s.p2.x; y = u * u * s.p0.y + 2 * u * t * s.c.y + t * t * s.p2.y; }
        else { x = s.p0.x + (s.p2.x - s.p0.x) * t; y = s.p0.y + (s.p2.y - s.p0.y) * t; }
        var dx = self.X(x) - px, dy = self.Y(y) - py, d = dx * dx + dy * dy;
        if (d < bd) { bd = d; best = { s: s, t: t, x: x, y: y }; }
      }
    });
    if (!best) return;
    this.begin(); var c = g.contours[best.s.ci], s = best.s, t = best.t;
    if (!s.quad) c.splice(s.i + 1, 0, { x: Math.round(best.x), y: Math.round(best.y), on: true });
    else {
      var c1 = { x: Math.round(s.p0.x + (s.c.x - s.p0.x) * t), y: Math.round(s.p0.y + (s.c.y - s.p0.y) * t), on: false };
      var c2 = { x: Math.round(s.c.x + (s.p2.x - s.c.x) * t), y: Math.round(s.c.y + (s.c.y === undefined ? 0 : (s.p2.y - s.c.y)) * t), on: false };
      c2.x = Math.round(s.c.x + (s.p2.x - s.c.x) * t); c2.y = Math.round(s.c.y + (s.p2.y - s.c.y) * t);
      var m = { x: Math.round(best.x), y: Math.round(best.y), on: true };
      c.splice(s.i + 1, 1, c1, m, c2);
    }
    this.sel = {}; this.end(); this.draw();
  };
  P.removeKeys = function (keys) {
    var g = this.glyph(); if (!g || !keys.length) return; this.begin();
    var rm = {}; keys.forEach(function (k) { rm[k] = 1; });
    g.contours = g.contours.map(function (c, ci) { return c.filter(function (_, pi) { return !rm[ci + ':' + pi]; }); }).filter(function (c) { return c.length >= 2; });
    normalizeGlyph(g); this.sel = {}; this.end(); this.draw();
  };
  P.toggleOn = function () {
    var g = this.glyph(), keys = this.selKeys(); if (!g || !keys.length) return; this.begin();
    keys.forEach(function (k) { var a = k.split(':'), p = g.contours[+a[0]][+a[1]]; p.on = !p.on; });
    normalizeGlyph(g); this.sel = {}; this.end(); this.draw();
  };

  /* ---------- تبدیل‌ها (روی انتخاب؛ اگر انتخابی نیست روی کل گلیف) ---------- */
  P.targets = function () {
    var g = this.glyph(), keys = this.selKeys(), res = [], self = this;
    if (keys.length) keys.forEach(function (k) { var p = self.pt(k); if (p) res.push(p); });
    else g.contours.forEach(function (c) { c.forEach(function (p) { res.push(p); }); });
    return res;
  };
  P.center = function (pts) { var b = FS.sfnt.bboxOf([pts]); return b ? { x: (b.x0 + b.x1) / 2, y: (b.y0 + b.y1) / 2 } : { x: 0, y: 0 }; };
  P.transform = function (fn) {
    var g = this.glyph(); if (!g) return; this.begin(); var pts = this.targets(), c = this.center(pts);
    pts.forEach(function (p) { var r = fn(p.x - c.x, p.y - c.y); p.x = Math.round(c.x + r[0]); p.y = Math.round(c.y + r[1]); });
    this.end(); this.draw();
  };
  P.move = function (e) {
    var r = this.cv.getBoundingClientRect(), x = e.clientX - r.left, y = e.clientY - r.top, p = this.ptrs[e.pointerId];
    if (!p) return; var dx = x - p.x, dy = y - p.y; p.x = x; p.y = y;
    var ids = Object.keys(this.ptrs);
    if (ids.length === 2 && this.mode === 'pinch') {
      var a = this.ptrs[ids[0]], b = this.ptrs[ids[1]], d = Math.hypot(a.x - b.x, a.y - b.y), cx = (a.x + b.x) / 2, cy = (a.y + b.y) / 2;
      this.v.ox += cx - this.pinch.cx; this.v.oy += cy - this.pinch.cy; this.zoomAt(cx, cy, d / this.pinch.d); this.pinch = { d: d, cx: cx, cy: cy }; return;
    }
    var g = this.glyph(); if (!g) return;
    if (this.mode === 'pan') { this.v.ox += dx; this.v.oy += dy; this.draw(); }
    else if (this.mode === 'drag') {
      this.acc.x += dx / this.v.s; this.acc.y -= dy / this.v.s; var gs = this.snapOn ? this.gridSize : 1, self = this;
      var mx = Math.round(this.acc.x / gs) * gs, my = Math.round(this.acc.y / gs) * gs;
      this.dragPts.forEach(function (d) { d.p.x = d.x + mx; d.p.y = d.y + my; });
      this.dirty = true; this.draw();
    } else if (this.mode === 'adv') { g.adv = Math.max(0, Math.round(this.fx(x) / (this.snapOn ? this.gridSize : 1)) * (this.snapOn ? this.gridSize : 1)); this.host.advChanged && this.host.advChanged(g.adv); this.draw(); }
    else if (this.mode === 'box') { this.box.x1 = x; this.box.y1 = y; this.draw(); }
    else if (this.mode === 'free' && this.stroke) {
      var last = this.stroke[this.stroke.length - 1], np = this.fpt(e, x, y);
      if (Math.hypot(np.x - last.x, np.y - last.y) * this.v.s >= 2) { this.stroke.push(np); this.draw(); }
    } else if (this.mode === 'shape' && this.sh) {
      var q = this.snapPt(x, y); this.sh.x1 = q.x; this.sh.y1 = q.y; this.draw();
    }
  };
  P.down = function (e) {
    this.cv.setPointerCapture(e.pointerId);
    var r = this.cv.getBoundingClientRect(), x = e.clientX - r.left, y = e.clientY - r.top; this.ptrs[e.pointerId] = { x: x, y: y };
    var ids = Object.keys(this.ptrs), g = this.glyph(); if (!g) return;
    if (ids.length === 2) {
      if (this._before) { this.end(); }
      this.stroke = null; this.sh = null; var a = this.ptrs[ids[0]], b = this.ptrs[ids[1]]; this.mode = 'pinch'; this.pinch = { d: Math.hypot(a.x - b.x, a.y - b.y) || 1, cx: (a.x + b.x) / 2, cy: (a.y + b.y) / 2 }; return;
    }
    var t = this.tool;
    if (t === 'hand') { this.mode = 'pan'; return; }
    if (t === 'insert') { this.insertAt(x, y); return; }
    if (t === 'delete') { var h0 = this.hit(x, y); if (h0) this.removeKeys([h0]); return; }
    if (t === 'pen') { this.penTap(x, y); return; }
    if (this.isFree(t)) { this.mode = 'free'; this.stroke = [this.fpt(e, x, y)]; this.draw(); return; }
    if (t === 'shape') { var q = this.snapPt(x, y); this.mode = 'shape'; this.sh = { x0: q.x, y0: q.y, x1: q.x, y1: q.y }; this.draw(); return; }
    if (t === 'eraser') { this.eraseAt(x, y); return; }
    var h = this.hit(x, y);
    if (h) {
      if (!this.sel[h]) { if (!this.multi) this.sel = {}; this.sel[h] = 1; } else if (this.multi) delete this.sel[h];
      this.begin(); this.mode = 'drag'; this.acc = { x: 0, y: 0 }; var self = this;
      this.dragPts = this.selKeys().map(function (k) { var p = self.pt(k); return { p: p, x: p.x, y: p.y }; }); this.draw(); return;
    }
    if (Math.abs(x - this.X(g.adv)) < 16) { this.begin(); this.mode = 'adv'; return; }
    if (!this.multi) this.sel = {};
    this.mode = 'box'; this.box = { x0: x, y0: y, x1: x, y1: y }; this.draw();
  };
  P.up = function (e) {
    delete this.ptrs[e.pointerId];
    if (this.mode === 'pinch') { if (Object.keys(this.ptrs).length < 2) this.mode = null; return; }
    if (this.mode === 'free') { this.commitStroke(); }
    else if (this.mode === 'shape') { this.commitShape(); }
    else if (this.mode === 'drag' || this.mode === 'adv') { this.end(); }
    else if (this.mode === 'box') {
      var b = this.box, g = this.glyph(), x0 = Math.min(b.x0, b.x1), x1 = Math.max(b.x0, b.x1), y0 = Math.min(b.y0, b.y1), y1 = Math.max(b.y0, b.y1), self = this;
      g.contours.forEach(function (c, ci) { c.forEach(function (p, pi) { var sx = self.X(p.x), sy = self.Y(p.y); if (sx >= x0 && sx <= x1 && sy >= y0 && sy <= y1) self.sel[ci + ':' + pi] = 1; }); });
      this.box = null; this.host.selChanged && this.host.selChanged();
    }
    this.mode = null; this.draw();
  };

  /* ---------- طراحی آزاد، اشکال هندسی و پاک‌کن ---------- */
  var FREE = { pencil: 1, brush: 1, calli: 1, lasso: 1 };
  if (FS.shapes) Object.keys(FS.shapes.NIBS || {}).concat(Object.keys(FS.shapes.RIBBON_PENS || {})).forEach(function (k) { FREE[k] = 1; }); /* قلم‌های نوک‌پهن و نواری */
  P.isFree = function (t) { return !!FREE[t] || !!(FS.shapes && FS.shapes.isPen && FS.shapes.isPen(t)); }; /* قلم‌های شخصی و مهر در زمان اجرا ثبت می‌شوند */
  P.defSize = function () { var f = this.font(); return Math.round((f ? f.upm : 1000) * 0.06); };
  P.fpt = function (e, px, py) {
    var pr = (e.pointerType === 'pen' && e.pressure > 0) ? e.pressure : null;
    return { x: this.fx(px), y: this.fy(py), p: pr, t: (e.timeStamp || Date.now()) };
  };
  P.snapPt = function (px, py) {
    var gs = this.snapOn ? this.gridSize : 1;
    return { x: Math.round(this.fx(px) / gs) * gs, y: Math.round(this.fy(py) / gs) * gs };
  };
  P.strokeOpts = function () {
    var b = this.brush, f = this.font();
    var ang = b.angles && b.angles[this.tool], rat = b.ratios && b.ratios[this.tool];
    return { kind: this.tool, size: b.size || this.defSize(), smooth: b.smooth, angle: ang != null ? ang : (this.tool === 'calli' ? b.angle : undefined), ratio: rat != null ? rat : undefined, overUnder: b.overUnder !== false, gap: b.gap != null ? b.gap : undefined, rough: b.roughs && b.roughs[this.tool] != null ? b.roughs[this.tool] / 100 : undefined, stamp: this.tool === 'stamp' ? b.stamp : undefined };
  };
  P.shapeRect = function () {
    var q = this.sh; if (!q) return null;
    var x0 = q.x0, y0 = q.y0, x1 = q.x1, y1 = q.y1;
    if (this.shape.square && this.shape.type !== 'line') {
      var dx = x1 - x0, dy = y1 - y0, m = Math.max(Math.abs(dx), Math.abs(dy));
      x1 = x0 + (dx < 0 ? -m : m); y1 = y0 + (dy < 0 ? -m : m);
    }
    return { x0: x0, y0: y0, x1: x1, y1: y1 };
  };
  P.shapeOpts = function () {
    var f = this.font(), sp = this.shape;
    return { hollow: sp.hollow, thick: sp.thick || Math.round((f ? f.upm : 1000) * 0.06), sides: sp.sides, round: sp.round, size: sp.thick || Math.round((f ? f.upm : 1000) * 0.06) };
  };
  P.liveContours = function () {
    try {
      if (this.mode === 'free' && this.stroke && this.stroke.length && FS.shapes) return FS.shapes.stroke(this.stroke, this.strokeOpts());
      if (this.mode === 'shape' && this.sh && FS.shapes) { var r = this.shapeRect(); return FS.shapes.build(this.shape.type, r.x0, r.y0, r.x1, r.y1, this.shapeOpts()); }
    } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('editor.js', e); }
    return null;
  };
  P.mergeOverlap = function (g) {
    var U = root.StudioUltraPlus; if (!U || !U.removeOverlapGlyph || g.contours.length < 2) return;
    try { U.removeOverlapGlyph(g, {}); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('editor.js', e); }
  };
  /* قلم دوسر/این‌لاین: بخش‌هایی از طرح موجود که زیرِ بدنهٔ خط تازه می‌افتند بریده می‌شوند (عبور از روی هم) */
  P.knockOut = function (g, body) {
    var U = root.StudioUltraPlus; if (!U || !U.unionContours || !g.contours.length || !body || !body.length) return false;
    var bx0 = 1e18, by0 = 1e18, bx1 = -1e18, by1 = -1e18, hit = false;
    body.forEach(function (c) { c.forEach(function (p) { if (p.x < bx0) bx0 = p.x; if (p.x > bx1) bx1 = p.x; if (p.y < by0) by0 = p.y; if (p.y > by1) by1 = p.y; }); });
    g.contours.forEach(function (c) { var x0 = 1e18, y0 = 1e18, x1 = -1e18, y1 = -1e18; c.forEach(function (p) { if (p.x < x0) x0 = p.x; if (p.x > x1) x1 = p.x; if (p.y < y0) y0 = p.y; if (p.y > y1) y1 = p.y; }); if (!(x0 > bx1 || bx0 > x1 || y0 > by1 || by0 > y1)) hit = true; });
    if (!hit) return false;
    var E = JSON.parse(JSON.stringify(g.contours)), n = E.length, all = E.concat(JSON.parse(JSON.stringify(body))), r;
    try { r = U.unionContours(all, { op: 'subtract', isB: function (cid) { return cid >= n; } }); } catch (e) { return false; }
    if (!r || r.fail || !r.contours) return false;
    g.contours = r.contours.filter(function (c) { return c.length >= 3; }); return true;
  };
  P.commitStroke = function () {
    var pts = this.stroke; this.stroke = null; this.mode = null;
    var g = this.glyph(); if (!g || !pts || !pts.length || !FS.shapes) { this.draw(); return; }
    var cs = FS.shapes.stroke(pts, this.strokeOpts());
    if (!cs.length) { this.draw(); return; }
    if (cs.length > 1 && ((FS.shapes.NIBS && FS.shapes.NIBS[this.tool]) || this.tool === 'stamp')) { /* جاروب نوک: ابتدا پوسته‌های همپوشان یک‌پارچه شوند */
      var U = root.StudioUltraPlus; if (U && U.removeOverlapGlyph) { var tmp = { name: 'stroke', contours: cs }; try { var rr = U.removeOverlapGlyph(tmp, {}); if (rr.status === 'fixed' && tmp.contours.length) cs = tmp.contours; } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('editor.js', e); } }
    }
    /* ۳.۰.۵: ساده‌سازی نقاط (پس از یک‌پارچه‌شدن پوسته‌ها)؛ سطح ۰ = خاموش. خطا حداکثر حدود tol واحد فونت است */
    var simL = this.brush.simplify == null ? 2 : this.brush.simplify;
    if (simL > 0 && FS.shapes.simplify) { var fU = this.font(), upm = fU && fU.upm ? fU.upm : 1000; try { cs = FS.shapes.simplify(cs, { tol: simL * upm / 2000, curve: this.brush.curve !== false }); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('editor.js', e); } }
    var ring = this.tool === 'hollow' || this.tool === 'inline';
    var ou = !!(cs.body && cs.body.length && this.brush.overUnder !== false && ring);
    this.begin(); if (ou) this.knockOut(g, cs.body);
    cs.forEach(function (c) { g.contours.push(c); });
    normalizeGlyph(g);
    /* ۳.۰.۳: قلم دوسر/این‌لاین همیشه با طرح قبلی یک‌پارچه می‌شود (اتصال سر و ته، سر خط به خط دیگر)؛ فقط اگر «فاصلهٔ زیرگذر» صفر باشد ادغام نمی‌کنیم تا محل عبور دوباره یکی نشود. زیرگذر واقعی با فاصلهٔ > ۰ از هم جداست و ادغام آن را برنمی‌گرداند. */
    var keepApart = ou && this.brush.gap === 0;
    if ((this.brush.merge || ring) && !keepApart) { this.mergeOverlap(g); normalizeGlyph(g); }
    this.sel = {}; this.end(); this.draw();
  };
  P.commitShape = function () {
    var r = this.shapeRect(); this.sh = null; this.mode = null;
    var g = this.glyph(); if (!g || !r || !FS.shapes) { this.draw(); return; }
    var tiny = Math.max(Math.abs(r.x1 - r.x0), Math.abs(r.y1 - r.y0)) * this.v.s < 6;
    if (tiny) { this.draw(); return; }
    var cs = FS.shapes.build(this.shape.type, r.x0, r.y0, r.x1, r.y1, this.shapeOpts());
    if (!cs.length) { this.draw(); return; }
    this.begin(); cs.forEach(function (c) { g.contours.push(c); });
    normalizeGlyph(g); this.sel = {}; this.end(); this.draw();
  };
  /* پاک‌کن: با لمس هر مسیر، همان مسیر حذف می‌شود */
  P.eraseAt = function (px, py) {
    var g = this.glyph(); if (!g || !g.contours.length || !FS.geo) return;
    var x = this.fx(px), y = this.fy(py), best = -1, bestA = Infinity;
    g.contours.forEach(function (c, ci) {
      var poly = FS.geo.flatten(c, 6);
      if (FS.geo.winding([poly], x, y) !== 0) { var a = Math.abs(FS.geo.area(poly)); if (a < bestA) { bestA = a; best = ci; } }
    });
    if (best < 0) { /* نزدیک‌ترین مسیر در شعاع ۲۰ پیکسل */
      var bd = Math.pow(20 / this.v.s, 2);
      g.contours.forEach(function (c, ci) { FS.geo.flatten(c, 6).forEach(function (p) { var d = (p.x - x) * (p.x - x) + (p.y - y) * (p.y - y); if (d < bd) { bd = d; best = ci; } }); });
    }
    if (best < 0) return;
    this.begin(); g.contours.splice(best, 1); this.sel = {}; this.end(); this.draw();
  };
  P.clearAll = function () {
    var g = this.glyph(); if (!g || !g.contours.length) return false;
    this.finishPen(); this.begin(); g.contours = []; this.sel = {}; this.end(); this.draw(); return true;
  };

  P.penTap = function (px, py) {
    var g = this.glyph(); this.begin();
    var x = Math.round(this.fx(px) / (this.snapOn ? this.gridSize : 1)) * (this.snapOn ? this.gridSize : 1), y = Math.round(this.fy(py) / (this.snapOn ? this.gridSize : 1)) * (this.snapOn ? this.gridSize : 1);
    if (this.pen) {
      var c = g.contours[this.pen.ci], f = c[0];
      if (c.length > 2 && Math.hypot(this.X(f.x) - px, this.Y(f.y) - py) < 18) { this.end(); this.finishPen(); this.draw(); return; }
      c.push({ x: x, y: y, on: !this.penOff });
    } else { g.contours.push([{ x: x, y: y, on: true }]); this.pen = { ci: g.contours.length - 1 }; }
    this.dirty = true; this.end(); this.draw();
  };

  /* ---------- نقاشی ---------- */
  P.draw = function () {
    var ctx = this.ctx, f = this.font(), g = this.glyph(); if (!ctx || !this.W) return;
    var d = this.dpr || 1, col = this.host.colors();
    ctx.setTransform(d, 0, 0, d, 0, 0); ctx.clearRect(0, 0, this.W, this.H);
    ctx.fillStyle = col.bg; ctx.fillRect(0, 0, this.W, this.H);
    if (!f || !g) return;
    var s = this.v.s, self = this;
    function hline(y, color, label, dash) { ctx.strokeStyle = color; ctx.lineWidth = 1; ctx.setLineDash(dash || []); ctx.beginPath(); ctx.moveTo(0, self.Y(y)); ctx.lineTo(self.W, self.Y(y)); ctx.stroke(); ctx.setLineDash([]); if (label) { ctx.fillStyle = color; ctx.font = '10px sans-serif'; ctx.fillText(label, 4, self.Y(y) - 3); } }
    function vline(x, color) { ctx.strokeStyle = color; ctx.lineWidth = 1; ctx.beginPath(); ctx.moveTo(self.X(x), 0); ctx.lineTo(self.X(x), self.H); ctx.stroke(); }
    if (this.showGrid && this.gridSize * s > 6) {
      ctx.strokeStyle = col.grid; ctx.lineWidth = 1; ctx.beginPath();
      var gx0 = Math.floor(this.fx(0) / this.gridSize) * this.gridSize, gx1 = this.fx(this.W), gy0 = Math.floor(this.fy(this.H) / this.gridSize) * this.gridSize, gy1 = this.fy(0);
      for (var x = gx0; x <= gx1; x += this.gridSize) { ctx.moveTo(this.X(x) + .5, 0); ctx.lineTo(this.X(x) + .5, this.H); }
      for (var y = gy0; y <= gy1; y += this.gridSize) { ctx.moveTo(0, this.Y(y) + .5); ctx.lineTo(this.W, this.Y(y) + .5); }
      ctx.stroke();
    }
    hline(0, '#e5534b', 'baseline'); hline(f.hhea.asc, '#3b82f6', 'asc', [4, 4]); hline(f.hhea.desc, '#3b82f6', 'desc', [4, 4]);
    if (f.os2.xHeight) hline(f.os2.xHeight, '#16a34a', 'x', [2, 4]); if (f.os2.capHeight) hline(f.os2.capHeight, '#16a34a', 'cap', [2, 4]);
    vline(0, '#e5534b'); vline(g.adv, '#f59e0b');
    ctx.fillStyle = '#f59e0b'; ctx.fillRect(this.X(g.adv) - 3, this.H / 2 - 16, 6, 32);
    if (this.showOrig && f.snapshot && f.snapshot[this.gi] && this.gi < f.snapshot.length) {
      ctx.save(); ctx.setTransform(d * s, 0, 0, -d * s, d * this.v.ox, d * this.v.oy);
      ctx.strokeStyle = 'rgba(150,150,150,.9)'; ctx.lineWidth = 1.5 / s; ctx.setLineDash([4 / s, 3 / s]); ctx.stroke(new Path2D(FS.geom.pathD(f.snapshot[this.gi], false))); ctx.restore(); ctx.setLineDash([]);
    }
    if (this.showPreview !== false && FS.glyphPreview && FS.glyphPreview.draw) FS.glyphPreview.draw(ctx, f, g, this);
    if (g.contours.length) {
      ctx.save(); ctx.setTransform(d * s, 0, 0, -d * s, d * this.v.ox, d * this.v.oy);
      var path = new Path2D(FS.geom.pathD(g.contours, false));
      ctx.fillStyle = col.fill; ctx.fill(path, 'nonzero'); ctx.strokeStyle = col.stroke; ctx.lineWidth = 1.6 / s; ctx.stroke(path); ctx.restore();
    }
    var live = this.liveContours();
    if (live && live.length) {
      ctx.save(); ctx.setTransform(d * s, 0, 0, -d * s, d * this.v.ox, d * this.v.oy);
      var lp = new Path2D(FS.geom.pathD(live, false));
      ctx.fillStyle = 'rgba(14,165,233,.35)'; ctx.fill(lp, 'nonzero'); ctx.strokeStyle = '#0ea5e9'; ctx.lineWidth = 1.5 / s; ctx.stroke(lp); ctx.restore();
    }
    /* دستگیره‌ها و نقطه‌ها */
    ctx.lineWidth = 1;
    g.contours.forEach(function (c, ci) {
      if (self.hidePts) return; /* آشکار/پنهان نقطه‌ها: فقط رسم؛ ابزارها دست‌نخورده */
      var n = c.length;
      ctx.strokeStyle = 'rgba(120,120,255,.6)'; ctx.beginPath();
      c.forEach(function (p, pi) { if (!p.on) { [c[(pi + n - 1) % n], c[(pi + 1) % n]].forEach(function (q) { if (q.on) { ctx.moveTo(self.X(p.x), self.Y(p.y)); ctx.lineTo(self.X(q.x), self.Y(q.y)); } }); } });
      ctx.stroke();
      c.forEach(function (p, pi) {
        var px = self.X(p.x), py = self.Y(p.y), sel = !!self.sel[ci + ':' + pi];
        ctx.fillStyle = sel ? '#ef4444' : (p.on ? col.on : '#fff'); ctx.strokeStyle = sel ? '#7f1d1d' : col.on;
        ctx.beginPath(); if (p.on) ctx.rect(px - 4, py - 4, 8, 8); else ctx.arc(px, py, 3.5, 0, 6.3); ctx.fill(); ctx.stroke();
        if (pi === 0) { ctx.strokeStyle = '#22c55e'; ctx.lineWidth = 2; ctx.beginPath(); ctx.arc(px, py, 8, 0, 6.3); ctx.stroke(); ctx.lineWidth = 1; }
        if (self.showNums) { ctx.fillStyle = col.stroke; ctx.font = '9px sans-serif'; ctx.fillText(pi, px + 6, py - 6); }
      });
    });
    if (this.box) { var b = this.box; ctx.strokeStyle = '#3b82f6'; ctx.fillStyle = 'rgba(59,130,246,.12)'; ctx.fillRect(b.x0, b.y0, b.x1 - b.x0, b.y1 - b.y0); ctx.strokeRect(b.x0, b.y0, b.x1 - b.x0, b.y1 - b.y0); }
  };

  /* ---------- عملیات ساده روی کل گلیف/انتخاب ---------- */
  P.reverse = function () {
    var g = this.glyph(); this.begin(); var keys = this.selKeys(), cis = {};
    keys.forEach(function (k) { cis[k.split(':')[0]] = 1; }); var all = !keys.length;
    g.contours.forEach(function (c, ci) { if (all || cis[ci]) { var f = c[0]; var r = c.slice(1).reverse(); r.unshift(f); r.forEach(function (p, i) { c[i] = p; }); } });
    this.sel = {}; this.end(); this.draw();
  };
  P.roundAll = function () { var g = this.glyph(); this.begin(); g.contours.forEach(function (c) { c.forEach(function (p) { p.x = Math.round(p.x); p.y = Math.round(p.y); }); }); this.end(); this.draw(); };
  P.addExtrema = function () { var g = this.glyph(); this.begin(); addExtremaTo(g); this.sel = {}; this.end(); this.draw(); };
  P.deleteContourSel = function () {
    var g = this.glyph(), cis = {}; this.selKeys().forEach(function (k) { cis[k.split(':')[0]] = 1; }); if (!Object.keys(cis).length) return;
    this.begin(); g.contours = g.contours.filter(function (_, ci) { return !cis[ci]; }); this.sel = {}; this.end(); this.draw();
  };
  P.selectAll = function () { var g = this.glyph(), self = this; this.sel = {}; g.contours.forEach(function (c, ci) { c.forEach(function (_, pi) { self.sel[ci + ':' + pi] = 1; }); }); this.draw(); };
  P.clipboard = null;
  P.copySel = function () {
    var g = this.glyph(), cis = {}; var keys = this.selKeys(); keys.forEach(function (k) { cis[k.split(':')[0]] = 1; });
    var cs = g.contours.filter(function (_, ci) { return !keys.length || cis[ci]; });
    P.clipboard = JSON.stringify(cs); return cs.length;
  };
  P.paste = function () {
    if (!P.clipboard) return 0; var g = this.glyph(); this.begin(); var cs = JSON.parse(P.clipboard); cs.forEach(function (c) { g.contours.push(c); }); this.sel = {}; this.end(); this.draw(); return cs.length;
  };

  /* افزودن نقطه در نقاط حدی x/y هر قطعهٔ درجه‌دو (رعایت قواعد خوب طراحی فونت) */
  function addExtremaTo(g) {
    g.contours = g.contours.map(function (c) {
      var out = [], n = c.length;
      for (var i = 0; i < n; i++) {
        var a = c[i]; out.push(a);
        if (!a.on) continue; var b = c[(i + 1) % n];
        if (b.on) continue; var e = c[(i + 2) % n], ts = [];
        [['x'], ['y']].forEach(function (ax) { var k = ax[0], den = a[k] - 2 * b[k] + e[k]; if (den !== 0) { var t = (a[k] - b[k]) / den; if (t > 0.02 && t < 0.98) ts.push(t); } });
        if (!ts.length) continue; ts.sort(function (p, q) { return p - q; });
        var cur = { a: a, c: b, e: e }, prev = 0;
        ts.forEach(function (t) {
          var tt = (t - prev) / (1 - prev), A = cur.a, C = cur.c, E = cur.e;
          var c1 = { x: A.x + (C.x - A.x) * tt, y: A.y + (C.y - A.y) * tt }, c2 = { x: C.x + (E.x - C.x) * tt, y: C.y + (E.y - C.y) * tt };
          var m = { x: c1.x + (c2.x - c1.x) * tt, y: c1.y + (c2.y - c1.y) * tt };
          out.push({ x: Math.round(c1.x), y: Math.round(c1.y), on: false }, { x: Math.round(m.x), y: Math.round(m.y), on: true });
          cur = { a: m, c: c2, e: E }; prev = t;
        });
        out.push({ x: Math.round(cur.c.x), y: Math.round(cur.c.y), on: false });
        c[(i + 1) % n] = c[(i + 1) % n]; // نقطهٔ کنترل اصلی جایگزین شد
        i++;                              // نقطهٔ off اصلی را رد کن
      }
      return out;
    });
    normalizeGlyph(g);
  }
  function signedArea(c) { var s = 0, n = c.length; for (var i = 0; i < n; i++) { var a = c[i], b = c[(i + 1) % n]; s += a.x * b.y - b.x * a.y; } return s / 2; }

  FS.editor = { GlyphEditor: GlyphEditor, snap: snap, restore: restore, normalizeGlyph: normalizeGlyph, addExtrema: addExtremaTo, signedArea: signedArea };
  if (typeof module !== 'undefined') module.exports = FS;
})(typeof window !== 'undefined' ? window : globalThis);
