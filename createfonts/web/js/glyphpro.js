/* Glyph Pro 2.6.0 — ابزارهای حرفه‌ای ویرایشگر گلیف:
   Boolean (Union/Subtract/Intersect/Exclude) با حفظ منحنی، چاقو (Knife)، هم‌ترازی/توزیع کانتورها،
   گردکردن/پخ‌کردن گوشه‌ها، صاف/گوشه‌کردن نقطه‌ها، خط↔منحنی، تکثیر/حذف/معکوس کانتور، وسط‌چین در advance. */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
var U = function () { return root.StudioUltraPlus; };

/* ---------- ابزارک‌های هندسی ---------- */
function clone(cs) { return JSON.parse(JSON.stringify(cs)); }
function finish(cs) { var g = { contours: cs }; FS.editor.normalizeGlyph(g); return g.contours; }
function tightBox(c) { // کادر دقیق (نمونه‌برداری از منحنی‌های درجه‌دو)
  var e = FS.geom.normalized(c); if (!e) return null; var n = e.length, b = { x0: 1e9, y0: 1e9, x1: -1e9, y1: -1e9 }, i;
  function add(x, y) { if (x < b.x0) b.x0 = x; if (x > b.x1) b.x1 = x; if (y < b.y0) b.y0 = y; if (y > b.y1) b.y1 = y; }
  i = 0; var cur = e[0]; add(cur.x, cur.y); i = 1;
  while (i <= n) { var p = e[i % n]; if (p.on) { add(p.x, p.y); cur = p; i++; } else { var q = e[(i + 1) % n]; for (var k = 1; k <= 16; k++) { var t = k / 16, u = 1 - t; add(u * u * cur.x + 2 * u * t * p.x + t * t * q.x, u * u * cur.y + 2 * u * t * p.y + t * t * q.y); } cur = q; i += 2; } }
  return b;
}
function groupBox(cs) { var b = { x0: 1e9, y0: 1e9, x1: -1e9, y1: -1e9 }; cs.forEach(function (c) { var t = tightBox(c); if (!t) return; b.x0 = Math.min(b.x0, t.x0); b.y0 = Math.min(b.y0, t.y0); b.x1 = Math.max(b.x1, t.x1); b.y1 = Math.max(b.y1, t.y1); }); return b.x0 > b.x1 ? null : b; }
function move(c, dx, dy) { c.forEach(function (p) { p.x += dx; p.y += dy; }); }

/* ---------- Boolean ---------- */
/* g.contours: همهٔ کانتورها؛ sel: آرایهٔ اندیس کانتورهای «برش‌دهنده/جلو» (B). بقیه = پایه (A). */
function booleanOp(g, sel, op) {
  var up = U(); if (!up || !up.unionContours) return { ok: false, msg: 'engine' };
  var cs = clone(g.contours), set = {}; (sel || []).forEach(function (i) { set[i] = 1; });
  if (op !== 'union' && !sel.length) return { ok: false, msg: 'select' };
  if (op !== 'union' && sel.length >= cs.length) return { ok: false, msg: 'rest' };
  var r; try { r = up.unionContours(cs, { op: op, isB: function (cid) { return !!set[cid]; } }); } catch (e) { return { ok: false, msg: String(e && e.message || e) }; }
  if (r.fail) return { ok: false, msg: r.fail };
  var out = finish((r.contours || []).filter(function (c) { return c.length >= 3; }));
  g.contours = out; return { ok: true, before: cs.length, after: out.length };
}

/* ---------- چاقو: برش با خط p0→p1 (A ∩ نیم‌صفحه) ∪ (A − نیم‌صفحه) ---------- */
function knifeCut(g, p0, p1, only) {
  var up = U(); if (!up) return { ok: false, msg: 'engine' };
  var dx = p1.x - p0.x, dy = p1.y - p0.y, L = Math.hypot(dx, dy); if (L < 2) return { ok: false, msg: 'short' };
  dx /= L; dy /= L; var nx = -dy, ny = dx, B = 60000;
  var half = [{ x: p0.x - dx * B, y: p0.y - dy * B, on: true }, { x: p0.x + dx * B, y: p0.y + dy * B, on: true }, { x: p0.x + dx * B + nx * B, y: p0.y + dy * B + ny * B, on: true }, { x: p0.x - dx * B + nx * B, y: p0.y - dy * B + ny * B, on: true }];
  var keep = [], cut = []; g.contours.forEach(function (c, i) { ((!only || only.indexOf(i) >= 0) ? cut : keep).push(clone([c])[0]); });
  if (!cut.length) return { ok: false, msg: 'select' };
  var all = cut.concat([half]), isB = function (cid) { return cid === cut.length; };
  var a, b; try { a = up.unionContours(all, { op: 'intersect', isB: isB }); b = up.unionContours(all, { op: 'subtract', isB: isB }); } catch (e) { return { ok: false, msg: String(e && e.message || e) }; }
  if (a.fail || b.fail) return { ok: false, msg: a.fail || b.fail };
  var pieces = (a.contours || []).concat(b.contours || []);
  if (!(a.contours || []).length || !(b.contours || []).length) return { ok: false, msg: 'nocross' };
  g.contours = finish(keep.concat(pieces).filter(function (c) { return c.length >= 3; }));
  return { ok: true, before: cut.length, after: pieces.length };
}

/* ---------- هم‌ترازی / توزیع ---------- */
function alignContours(g, idx, mode, toGlyph, upm) {
  var cs = g.contours, set = idx && idx.length ? idx : cs.map(function (_, i) { return i; });
  var boxes = set.map(function (i) { return { i: i, b: tightBox(cs[i]) }; }).filter(function (x) { return x.b; });
  if (!boxes.length) return false;
  var gb = toGlyph ? { x0: 0, x1: g.adv, y0: upm ? -upm * 0.2 : 0, y1: upm ? upm * 0.8 : 0 } : (function () { var b = { x0: 1e9, y0: 1e9, x1: -1e9, y1: -1e9 }; boxes.forEach(function (x) { b.x0 = Math.min(b.x0, x.b.x0); b.x1 = Math.max(b.x1, x.b.x1); b.y0 = Math.min(b.y0, x.b.y0); b.y1 = Math.max(b.y1, x.b.y1); }); return b; })();
  if (mode === 'dh' || mode === 'dv') {
    if (boxes.length < 3) return false; var h = mode === 'dh';
    boxes.sort(function (a, b) { return h ? (a.b.x0 + a.b.x1) - (b.b.x0 + b.b.x1) : (a.b.y0 + a.b.y1) - (b.b.y0 + b.b.y1); });
    var first = h ? (boxes[0].b.x0 + boxes[0].b.x1) / 2 : (boxes[0].b.y0 + boxes[0].b.y1) / 2, last = h ? (boxes[boxes.length - 1].b.x0 + boxes[boxes.length - 1].b.x1) / 2 : (boxes[boxes.length - 1].b.y0 + boxes[boxes.length - 1].b.y1) / 2;
    boxes.forEach(function (x, k) { var want = first + (last - first) * k / (boxes.length - 1), cur = h ? (x.b.x0 + x.b.x1) / 2 : (x.b.y0 + x.b.y1) / 2; move(cs[x.i], h ? Math.round(want - cur) : 0, h ? 0 : Math.round(want - cur)); });
    return true;
  }
  boxes.forEach(function (x) {
    var dx = 0, dy = 0, b = x.b;
    if (mode === 'l') dx = gb.x0 - b.x0; else if (mode === 'r') dx = gb.x1 - b.x1; else if (mode === 'ch') dx = (gb.x0 + gb.x1) / 2 - (b.x0 + b.x1) / 2;
    else if (mode === 't') dy = gb.y1 - b.y1; else if (mode === 'b') dy = gb.y0 - b.y0; else if (mode === 'cv') dy = (gb.y0 + gb.y1) / 2 - (b.y0 + b.y1) / 2;
    move(cs[x.i], Math.round(dx), Math.round(dy));
  });
  return true;
}

/* ---------- گوشه‌ها: گرد (fillet) یا پخ (chamfer) برای گوشهٔ خط‌به‌خط ---------- */
function roundCorners(g, keys, r, chamfer) {
  var count = 0, want = null; if (keys && keys.length) { want = {}; keys.forEach(function (k) { want[k] = 1; }); }
  g.contours = g.contours.map(function (c0, ci) {
    var c = FS.geom.normalized(c0) || c0, n = c.length, out = [];
    for (var i = 0; i < n; i++) {
      var p = c[i], a = c[(i - 1 + n) % n], b = c[(i + 1) % n];
      var pick = !want || want[ci + ':' + i] || want[ci + ':' + c0.indexOf(p)];
      if (!p.on || !a.on || !b.on || !pick) { out.push(p); continue; }
      var d1 = Math.hypot(a.x - p.x, a.y - p.y), d2 = Math.hypot(b.x - p.x, b.y - p.y);
      var cross = (p.x - a.x) * (b.y - p.y) - (p.y - a.y) * (b.x - p.x), dot = (p.x - a.x) * (b.x - p.x) + (p.y - a.y) * (b.y - p.y);
      if (Math.abs(cross) < 1e-6 && dot > 0) { out.push(p); continue; } // هم‌خط
      var rr = Math.min(r, d1 * 0.5, d2 * 0.5); if (rr < 1) { out.push(p); continue; }
      out.push({ x: p.x + (a.x - p.x) / d1 * rr, y: p.y + (a.y - p.y) / d1 * rr, on: true });
      if (!chamfer) out.push({ x: p.x, y: p.y, on: false });
      out.push({ x: p.x + (b.x - p.x) / d2 * rr, y: p.y + (b.y - p.y) / d2 * rr, on: true }); count++;
    }
    return out;
  });
  g.contours = finish(g.contours); return count;
}

/* ---------- نقطه‌ها ---------- */
function smoothPoints(g, keys) { // نقطهٔ on میان دو off را هم‌خط می‌کند (مماس پیوسته)
  var n0 = 0; keys.forEach(function (k) {
    var a = k.split(':'), c = g.contours[+a[0]]; if (!c) return; var i = +a[1], n = c.length, p = c[i], pr = c[(i - 1 + n) % n], nx = c[(i + 1) % n];
    if (!p || !p.on || pr.on || nx.on) return;
    var dx = nx.x - pr.x, dy = nx.y - pr.y, L = Math.hypot(dx, dy); if (L < 1e-6) return; dx /= L; dy /= L;
    var l1 = Math.hypot(pr.x - p.x, pr.y - p.y), l2 = Math.hypot(nx.x - p.x, nx.y - p.y);
    pr.x = Math.round(p.x - dx * l1); pr.y = Math.round(p.y - dy * l1); nx.x = Math.round(p.x + dx * l2); nx.y = Math.round(p.y + dy * l2); n0++;
  }); return n0;
}
function curveToLine(g, keys) { // حذف نقطه‌های off انتخاب‌شده
  var del = {}, n = 0; keys.forEach(function (k) { var a = k.split(':'), c = g.contours[+a[0]]; if (c && c[+a[1]] && !c[+a[1]].on) { del[k] = 1; n++; } });
  g.contours = g.contours.map(function (c, ci) { return c.filter(function (p, i) { return !del[ci + ':' + i]; }); }).filter(function (c) { return c.length >= 3; }); return n;
}
function lineToCurve(g, keys) { // بعد از هر نقطهٔ on انتخاب‌شده که پاره‌اش خط است، یک off در وسط می‌گذارد
  var ins = {}, n = 0; keys.forEach(function (k) { var a = k.split(':'), c = g.contours[+a[0]]; if (!c) return; var i = +a[1], p = c[i], q = c[(i + 1) % c.length]; if (p && p.on && q && q.on) { (ins[a[0]] = ins[a[0]] || []).push(i); n++; } });
  Object.keys(ins).forEach(function (ci) { var c = g.contours[+ci]; ins[ci].sort(function (a, b) { return b - a; }).forEach(function (i) { var p = c[i], q = c[(i + 1) % c.length]; c.splice(i + 1, 0, { x: Math.round((p.x + q.x) / 2), y: Math.round((p.y + q.y) / 2), on: false }); }); });
  return n;
}
function centerInAdvance(g) { var b = groupBox(g.contours); if (!b) return false; var want = (g.adv - (b.x1 - b.x0)) / 2, d = Math.round(want - b.x0); g.contours.forEach(function (c) { move(c, d, 0); }); return d; }

FS.gpro = { booleanOp: booleanOp, knifeCut: knifeCut, alignContours: alignContours, roundCorners: roundCorners, smoothPoints: smoothPoints, curveToLine: curveToLine, lineToCurve: lineToCurve, centerInAdvance: centerInAdvance, tightBox: tightBox };
if (typeof module !== 'undefined') module.exports = FS;

/* ================= رابط ویرایشگر ================= */
var A = root.StudioApp; if (!A || !root.document) return;
var GE = FS.editor && FS.editor.GlyphEditor && FS.editor.GlyphEditor.prototype;
function T(a, b) { return A.T(a, b); }

/* ابزار چاقو: روی همان ویرایشگر با پوشش‌دادن down/move/up/draw */
if (GE && !GE._knife) {
  GE._knife = true;
  var oDown = GE.down, oMove = GE.move, oUp = GE.up, oDraw = GE.draw;
  GE.down = function (e) {
    if (this.tool !== 'knife') return oDown.call(this, e);
    var t = this.tool; this.tool = 'hand'; oDown.call(this, e); this.tool = t;
    if (this.mode === 'pan') { var r = this.cv.getBoundingClientRect(), x = e.clientX - r.left, y = e.clientY - r.top; this.mode = 'knife'; this.kn = { x0: x, y0: y, x1: x, y1: y }; }
  };
  GE.move = function (e) {
    if (this.mode !== 'knife') return oMove.call(this, e);
    var r = this.cv.getBoundingClientRect(); this.kn.x1 = e.clientX - r.left; this.kn.y1 = e.clientY - r.top; this.draw();
  };
  GE.up = function (e) {
    if (this.mode !== 'knife') return oUp.call(this, e);
    delete this.ptrs[e.pointerId]; var k = this.kn; this.kn = null; this.mode = null;
    var g = this.glyph(); if (g && k && Math.hypot(k.x1 - k.x0, k.y1 - k.y0) > 12) {
      var only = Object.keys(this.sel).map(function (s) { return +s.split(':')[0]; }).filter(function (v, i, a) { return a.indexOf(v) === i; });
      this.begin(); var res = FS.gpro.knifeCut(g, { x: this.fx(k.x0), y: this.fy(k.y0) }, { x: this.fx(k.x1), y: this.fy(k.y1) }, only.length ? only : null);
      if (res.ok) { this.sel = {}; this.end(); A.toast(T('برش انجام شد ✔', 'Cut done ✔')); } else { this._before = null; A.toast(msg(res.msg)); }
    }
    this.draw();
  };
  GE.draw = function () {
    oDraw.apply(this, arguments);
    if (this.mode === 'knife' && this.kn) { var c = this.ctx; c.save(); c.strokeStyle = '#e11d48'; c.lineWidth = 2; c.setLineDash([6, 4]); c.beginPath(); c.moveTo(this.kn.x0, this.kn.y0); c.lineTo(this.kn.x1, this.kn.y1); c.stroke(); c.restore(); }
  };
}
function msg(m) {
  return { select: T('ابتدا نقطه‌های کانتور موردنظر را انتخاب کنید', 'Select points of the target contour(s) first'), rest: T('حداقل یک کانتور باید انتخاب نشده بماند', 'Leave at least one contour unselected'), nocross: T('خط برش کانتور را قطع نمی‌کند', 'The cut line does not cross the contour'), short: T('خط برش خیلی کوتاه است', 'Cut line too short'), engine: 'engine unavailable' }[m] || (T('ناموفق: ', 'Failed: ') + m);
}
function selContours(ed) { var o = {}; Object.keys(ed.sel).forEach(function (k) { o[+k.split(':')[0]] = 1; }); return Object.keys(o).map(Number); }

var oldAE = A.afterEdit;
A.afterEdit = function (ed) {
  if (oldAE) oldAE(ed);
  var m = document.getElementById('main'); if (!m || document.getElementById('gpPanel')) return;
  var d = document.createElement('details'); d.id = 'gpPanel';
  function btn(id, label) { return '<button class="b" id="' + id + '">' + label + '</button>'; }
  d.innerHTML = '<summary>🧰 ' + T('ابزارهای حرفه‌ای (Boolean · چاقو · هم‌ترازی · گوشه)', 'Pro tools (Boolean · Knife · Align · Corners)') + '</summary>' +
    '<div class="muted">' + T('Boolean: کانتورهای انتخاب‌شده (با انتخاب یک نقطه از آن‌ها) «برش‌دهنده» و بقیه «پایه» هستند.', 'Boolean: contours you select (pick any point on them) act as the cutter; the rest is the base.') + '</div>' +
    '<div class="row">' + btn('gpU', '∪ ' + T('اجتماع', 'Union')) + btn('gpS', '− ' + T('تفریق', 'Subtract')) + btn('gpI', '∩ ' + T('اشتراک', 'Intersect')) + btn('gpX', '⊕ ' + T('حذف مشترک', 'Exclude')) + btn('gpK', '✂ ' + T('چاقو', 'Knife')) + '</div>' +
    '<div class="row"><span class="muted">' + T('هم‌ترازی', 'Align') + '</span>' + btn('gpAl', '⇤') + btn('gpAch', '⇹') + btn('gpAr', '⇥') + btn('gpAt', '⤒') + btn('gpAcv', '⇳') + btn('gpAb', '⤓') + btn('gpDh', '↔ ' + T('توزیع', 'Dist')) + btn('gpDv', '↕ ' + T('توزیع', 'Dist')) + '</div>' +
    '<div class="row"><label class="chk"><input type="checkbox" id="gpG">' + T('نسبت به گلیف (نه به گروه)', 'Relative to glyph') + '</label>' + btn('gpCen', '⇹ ' + T('وسط‌چین در advance', 'Center in advance')) + '</div>' +
    '<div class="row"><label class="f">' + T('شعاع', 'Radius') + '<input id="gpR" type="number" value="40"></label>' + btn('gpRound', '◜ ' + T('گردکردن گوشه', 'Round corners')) + btn('gpCham', '◸ ' + T('پخ', 'Chamfer')) + '</div>' +
    '<div class="row">' + btn('gpSm', '〰 ' + T('صاف‌کردن نقطه', 'Smooth')) + btn('gpC2L', '⁄ ' + T('منحنی←خط', 'Curve→Line')) + btn('gpL2C', '⌒ ' + T('خط←منحنی', 'Line→Curve')) + '</div>' +
    '<div class="row">' + btn('gpDup', '⎘ ' + T('تکثیر کانتور', 'Duplicate contour')) + btn('gpDel', '🗑 ' + T('حذف کانتور', 'Delete contour')) + btn('gpRev', '↻ ' + T('معکوس کانتور', 'Reverse contour')) + '</div>';
  m.appendChild(d);
  var q = function (id) { return d.querySelector('#' + id); };
  function run(fn) { return function () { var g = ed.glyph(); if (!g) return; ed.begin(); var r; try { r = fn(g); } catch (e) { r = { ok: false, msg: String(e && e.message || e) }; } if (r && r.ok === false) { ed._before = null; A.toast(msg(r.msg)); return; } ed.sel = {}; ed.end(); ed.draw(); A.toast(T('انجام شد ✔', 'Done ✔')); }; }
  var bo = function (op) { return run(function (g) { return booleanOp(g, selContours(ed), op); }); };
  q('gpU').onclick = bo('union'); q('gpS').onclick = bo('subtract'); q('gpI').onclick = bo('intersect'); q('gpX').onclick = bo('exclude');
  q('gpK').onclick = function () { ed.setTool('knife'); A.toast(T('روی بوم یک خط بکشید تا برش بخورد (با انتخاب نقطه فقط همان کانتور)', 'Drag a line on the canvas to cut (select points to limit to that contour)')); };
  var al = function (mode) { return run(function (g) { var f = A.S.font; return { ok: alignContours(g, selContours(ed), mode, q('gpG').checked, f.upm) }; }); };
  [['gpAl', 'l'], ['gpAch', 'ch'], ['gpAr', 'r'], ['gpAt', 't'], ['gpAcv', 'cv'], ['gpAb', 'b'], ['gpDh', 'dh'], ['gpDv', 'dv']].forEach(function (x) { q(x[0]).onclick = al(x[1]); });
  q('gpCen').onclick = run(function (g) { return { ok: centerInAdvance(g) !== false }; });
  q('gpRound').onclick = run(function (g) { var n = roundCorners(g, ed.selKeys(), +q('gpR').value || 40, false); return n ? { ok: true } : { ok: false, msg: T('گوشهٔ خط‌به‌خطی پیدا نشد', 'No line-to-line corner found') }; });
  q('gpCham').onclick = run(function (g) { var n = roundCorners(g, ed.selKeys(), +q('gpR').value || 40, true); return n ? { ok: true } : { ok: false, msg: T('گوشهٔ خط‌به‌خطی پیدا نشد', 'No line-to-line corner found') }; });
  q('gpSm').onclick = run(function (g) { return smoothPoints(g, ed.selKeys()) ? { ok: true } : { ok: false, msg: T('نقطهٔ on میان دو off انتخاب کنید', 'Select an on-point between two off-points') }; });
  q('gpC2L').onclick = run(function (g) { return curveToLine(g, ed.selKeys()) ? { ok: true } : { ok: false, msg: T('نقطهٔ off انتخاب کنید', 'Select off-curve points') }; });
  q('gpL2C').onclick = run(function (g) { return lineToCurve(g, ed.selKeys()) ? { ok: true } : { ok: false, msg: T('نقطهٔ ابتدای یک پارهٔ خطی را انتخاب کنید', 'Select the start point of a line segment') }; });
  q('gpDup').onclick = run(function (g) { var s = selContours(ed); if (!s.length) return { ok: false, msg: 'select' }; s.forEach(function (i) { var c = clone([g.contours[i]])[0]; move(c, 30, -30); g.contours.push(c); }); return { ok: true }; });
  q('gpDel').onclick = run(function (g) { var s = selContours(ed); if (!s.length) return { ok: false, msg: 'select' }; g.contours = g.contours.filter(function (_, i) { return s.indexOf(i) < 0; }); return { ok: true }; });
  q('gpRev').onclick = run(function (g) { var s = selContours(ed); if (!s.length) return { ok: false, msg: 'select' }; s.forEach(function (i) { g.contours[i].reverse(); }); return { ok: true }; });
};
})(typeof window !== 'undefined' ? window : globalThis);
