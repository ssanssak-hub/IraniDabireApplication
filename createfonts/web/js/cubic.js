/* Cubic Bézier 3.0.0 — ویرایش بزیهٔ مکعبی (PostScript/CFF) داخل ویرایشگر گلیف
   مدل داده: g.contours همچنان درجه‌دو (TrueType) است و برای همهٔ ابزارهای دیگر معتبر می‌ماند؛
   g.cub = { c:[کانتور مکعبی], h:هش g.contours } «منبع حقیقت» ویرایش مکعبی است.
   هش با طرح فعلی همخوان نباشد (ابزار دیگری طرح را عوض کرده) cub کنار گذاشته و از روی درجه‌دو ساخته می‌شود.
   نقطهٔ مکعبی: {x,y,on,cu:1,sm?:1}؛ ترتیب: on [c1 c2] on [c1 c2] … و [c1 c2] پایانی = قطعهٔ بسته‌شونده به نقطهٔ ۰.
   نقطهٔ شمارهٔ ۰ همیشه on-curve است. */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
var R = Math.round;

function isCub(c) { return !!(c && c.length && c[0].cu === 1); }
function mk(x, y, on) { return { x: x, y: y, on: on, cu: 1 }; }
function r3(v) { return Math.round(v * 1000) / 1000; }

/* ---------- هش طرح درجه‌دو (پس از normalized، مثل normalizeGlyph) ---------- */
function hashContours(contours) {
  var h = 2166136261 >>> 0, n = 0;
  function mix(v) { h ^= (v | 0); h = Math.imul(h, 16777619) >>> 0; }
  (contours || []).forEach(function (c) {
    var e = FS.geom.normalized(c); if (!e || e.length < 2) return;
    mix(e.length + 40503);
    for (var i = 0; i < e.length; i++) { mix(R(e[i].x)); mix(R(e[i].y)); mix(e[i].on ? 1 : 2); }
    n++;
  });
  mix(n); return h >>> 0;
}

/* ---------- درجه‌دو ← مکعبی (دقیق: ارتقای درجه) ---------- */
function qToC(contours) {
  var out = [];
  (contours || []).forEach(function (c0) {
    var e = FS.geom.normalized(c0); if (!e || e.length < 2) return;
    var n = e.length, res = [mk(e[0].x, e[0].y, true)], i = 1, cur = e[0];
    while (i <= n) {
      var p = e[i % n];
      if (p.on) { if (i < n) { res.push(mk(p.x, p.y, true)); } cur = p; i++; }
      else {
        var q = e[(i + 1) % n];
        res.push(mk(r3(cur.x + 2 / 3 * (p.x - cur.x)), r3(cur.y + 2 / 3 * (p.y - cur.y)), false), mk(r3(q.x + 2 / 3 * (p.x - q.x)), r3(q.y + 2 / 3 * (p.y - q.y)), false));
        if (i + 1 < n) res.push(mk(q.x, q.y, true));
        cur = q; i += 2;
      }
    }
    markSmooth(res); out.push(res);
  });
  return out;
}

/* ---------- ساختار کانتور مکعبی ---------- */
/* فهرست قطعه‌ها: {i: اندیس نقطهٔ شروع، j: اندیس نقطهٔ پایان، k: تعداد دستگیره‌های بین (۰ یا ۲)} */
function segsOf(c) {
  var ons = []; for (var i = 0; i < c.length; i++) if (c[i].on) ons.push(i);
  var res = [];
  for (var a = 0; a < ons.length; a++) { var s = ons[a], e = ons[(a + 1) % ons.length], k = a + 1 < ons.length ? e - s - 1 : c.length - s - 1; res.push({ i: s, j: e, k: k, a: a }); }
  return res;
}
/* پاک‌سازی: نقطهٔ ۰ on باشد؛ بین دو on فقط ۰ یا ۲ دستگیره؛ cu=1 */
function sanitize(c) {
  var k = -1; for (var i = 0; i < c.length; i++) if (c[i].on) { k = i; break; }
  if (k < 0) return null; if (k > 0) c = c.slice(k).concat(c.slice(0, k));
  var out = [], i2 = 0, n = c.length;
  while (i2 < n) {
    var p = c[i2]; p.cu = 1; out.push(p); i2++;
    var offs = []; while (i2 < n && !c[i2].on) { offs.push(c[i2]); i2++; }
    if (offs.length >= 2) { offs[0].cu = 1; offs[1].cu = 1; out.push(offs[0], offs[1]); }
  }
  /* دو on هم‌مکان پشت‌سرهم و بدون دستگیره حذف شود */
  var res = [];
  for (var q = 0; q < out.length; q++) { var a = out[q], b = res[res.length - 1]; if (b && a.on && b.on && Math.abs(a.x - b.x) < 1e-6 && Math.abs(a.y - b.y) < 1e-6) continue; res.push(a); }
  while (res.length > 1 && res[res.length - 1].on && Math.abs(res[0].x - res[res.length - 1].x) < 1e-6 && Math.abs(res[0].y - res[res.length - 1].y) < 1e-6) res.pop();
  var ons = res.filter(function (p) { return p.on; }).length;
  return ons >= 2 ? res : (ons === 1 && res.length >= 3 ? res : null);
}
function nodeHandles(c, i) { /* دستگیرهٔ ورودی و خروجی نقطهٔ on با اندیس i */
  var n = c.length, inH = null, outH = null, prev = c[(i - 1 + n) % n], next = c[(i + 1) % n];
  if (n > 1 && !prev.on) inH = (i - 1 + n) % n; if (n > 1 && !next.on) outH = (i + 1) % n;
  return { inH: inH, outH: outH };
}
function markSmooth(c) {
  for (var i = 0; i < c.length; i++) {
    var p = c[i]; if (!p.on) continue; var h = nodeHandles(c, i); delete p.sm;
    if (h.inH === null || h.outH === null) continue;
    var a = c[h.inH], b = c[h.outH], ax = a.x - p.x, ay = a.y - p.y, bx = b.x - p.x, by = b.y - p.y, la = Math.hypot(ax, ay), lb = Math.hypot(bx, by);
    if (la < 1e-6 || lb < 1e-6) continue; var cr = (ax * by - ay * bx) / (la * lb), dt = (ax * bx + ay * by) / (la * lb);
    if (Math.abs(cr) < 0.012 && dt < 0) p.sm = 1;
  }
}

/* ---------- هندسهٔ مکعبی ---------- */
function lerp(a, b, t) { return { x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t }; }
function splitCubic(s, t) {
  var a = lerp(s[0], s[1], t), b = lerp(s[1], s[2], t), c = lerp(s[2], s[3], t), d = lerp(a, b, t), e = lerp(b, c, t), f = lerp(d, e, t);
  return [[s[0], a, d, f], [f, e, c, s[3]]];
}
function cubicAt(s, t) { var u = 1 - t, a = u * u * u, b = 3 * u * u * t, c = 3 * u * t * t, d = t * t * t; return { x: a * s[0].x + b * s[1].x + c * s[2].x + d * s[3].x, y: a * s[0].y + b * s[1].y + c * s[2].y + d * s[3].y }; }
function quadAt(p0, q, p2, t) { var u = 1 - t; return { x: u * u * p0.x + 2 * u * t * q.x + t * t * p2.x, y: u * u * p0.y + 2 * u * t * q.y + t * t * p2.y }; }
function distSeg(p, a, b) { var dx = b.x - a.x, dy = b.y - a.y, l = dx * dx + dy * dy, t = l ? Math.max(0, Math.min(1, ((p.x - a.x) * dx + (p.y - a.y) * dy) / l)) : 0, x = a.x + dx * t - p.x, y = a.y + dy * t - p.y; return Math.sqrt(x * x + y * y); }
function distPoly(p, poly) { var m = 1e18; for (var i = 0; i + 1 < poly.length; i++) { var d = distSeg(p, poly[i], poly[i + 1]); if (d < m) m = d; } return m; }
function cubicExtrema(s) { /* t های نقطهٔ حدی در (0,1) */
  var ts = [];
  ['x', 'y'].forEach(function (k) {
    var p0 = s[0][k], c1 = s[1][k], c2 = s[2][k], p3 = s[3][k], A = p3 - 3 * c2 + 3 * c1 - p0, B = 2 * (c2 - 2 * c1 + p0), C = c1 - p0, r = [];
    if (Math.abs(A) < 1e-9) { if (Math.abs(B) > 1e-9) r.push(-C / B); }
    else { var D = B * B - 4 * A * C; if (D >= 0) { var q = Math.sqrt(D); r.push((-B + q) / (2 * A), (-B - q) / (2 * A)); } }
    r.forEach(function (t) { if (t > 0.01 && t < 0.99) ts.push(t); });
  });
  ts.sort(function (a, b) { return a - b; }); return ts.filter(function (t, i) { return !i || t - ts[i - 1] > 0.01; });
}
function elevatedCtrl(s) { /* اگر مکعب در واقع یک درجه‌دو ارتقایافته است، نقطهٔ کنترل درجه‌دو */
  var ax = 3 * s[1].x - s[0].x, ay = 3 * s[1].y - s[0].y, bx = 3 * s[2].x - s[3].x, by = 3 * s[2].y - s[3].y;
  if (Math.abs(ax - bx) < 0.02 && Math.abs(ay - by) < 0.02) return { x: (ax + bx) / 4, y: (ay + by) / 4 };
  return null;
}
function approxErr(s, q) {
  var i, poly = [], cp = [];
  for (i = 0; i <= 24; i++) poly.push(quadAt(s[0], q, s[3], i / 24));
  for (i = 0; i <= 24; i++) cp.push(cubicAt(s, i / 24));
  var m = 0; for (i = 1; i < 24; i++) { var d = distPoly(cp[i], poly); if (d > m) m = d; d = distPoly(poly[i], cp); if (d > m) m = d; }
  return m;
}
function cubicToQuads(s, tol, depth, out) { /* out: [q1,on1,q2,on2…] نقاط {x,y} */
  var el = elevatedCtrl(s); if (el) { out.push(el, s[3]); return; }
  var q = { x: (3 * s[1].x + 3 * s[2].x - s[0].x - s[3].x) / 4, y: (3 * s[1].y + 3 * s[2].y - s[0].y - s[3].y) / 4 };
  if (depth >= 9 || approxErr(s, q) <= tol) { out.push(q, s[3]); return; }
  var h = splitCubic(s, 0.5); cubicToQuads(h[0], tol, depth + 1, out); cubicToQuads(h[1], tol, depth + 1, out);
}
/* مکعبی ← درجه‌دو. tol بر حسب واحد فونت؛ extrema: شکستن در نقاط حدی */
function cToQ(cubs, tol, extrema) {
  tol = tol || 0.4; if (extrema === undefined) extrema = true; var out = [];
  (cubs || []).forEach(function (c) {
    var sg = segsOf(c); if (sg.length < 2 && !(sg.length === 1 && sg[0].k === 2)) return;
    var res = [{ x: R(c[0].x), y: R(c[0].y), on: true }];
    sg.forEach(function (s) {
      var p0 = c[s.i], endIdx = s.j, p3 = c[endIdx];
      if (s.k !== 2) { if (!(s.a === sg.length - 1)) res.push({ x: R(p3.x), y: R(p3.y), on: true }); return; }
      var cubic = [p0, c[s.i + 1], c[s.i + 2], p3], parts = [cubic];
      if (extrema) { var ts = cubicExtrema(cubic); if (ts.length) { parts = []; var rest = cubic, tp = 0; ts.forEach(function (t) { var tt = (t - tp) / (1 - tp), h = splitCubic(rest, tt); parts.push(h[0]); rest = h[1]; tp = t; }); parts.push(rest); } }
      var lastIdx = s.a === sg.length - 1;
      parts.forEach(function (pc, pi) {
        var o = []; cubicToQuads(pc, tol, 0, o);
        for (var k = 0; k < o.length; k += 2) {
          res.push({ x: R(o[k].x), y: R(o[k].y), on: false });
          var isEnd = (k + 2 >= o.length) && pi === parts.length - 1;
          if (!(isEnd && lastIdx)) res.push({ x: R(o[k + 1].x), y: R(o[k + 1].y), on: true });
        }
      });
    });
    /* هم‌مکانی‌های پشت‌سرهم (پس از گرد کردن) */
    var cl = []; res.forEach(function (p) { var b = cl[cl.length - 1]; if (b && b.on && p.on && b.x === p.x && b.y === p.y) return; cl.push(p); });
    while (cl.length > 1 && cl[cl.length - 1].on && cl[0].x === cl[cl.length - 1].x && cl[0].y === cl[cl.length - 1].y) cl.pop();
    if (cl.length >= 2) out.push(cl);
  });
  return out;
}

/* ---------- حالت مکعبی روی گلیف ---------- */
function ensure(g) {
  var h = hashContours(g.contours);
  if (g.cub && g.cub.h === h && g.cub.c) return g.cub;
  g.cub = { c: qToC(g.contours), h: h }; return g.cub;
}
function valid(g) { return !!(g && g.cub && g.cub.c && g.cub.h === hashContours(g.contours)); }
function commit(g, tol) { if (!g.cub) return; g.cub.c = g.cub.c.map(sanitize).filter(Boolean); g.contours = cToQ(g.cub.c, tol || FS.cubic.tol); g.cub.h = hashContours(g.contours); }
/* گلیف از طرح مکعبی (مثلاً هنگام وارد کردن OTF/CFF): contours و cub هر دو ساخته می‌شود */
function setFromCubic(g, cubs, tol) { g.cub = { c: cubs.map(sanitize).filter(Boolean), h: 0 }; g.cub.c.forEach(markSmooth); g.contours = cToQ(g.cub.c, tol || FS.cubic.tol); g.cub.h = hashContours(g.contours); }

/* ---------- عملیات ویرایشی روی یک کانتور مکعبی (درجا) ---------- */
function splitAt(c, segIdx, t) { /* segIdx = i قطعه (اندیس on شروع). نقطهٔ تازه برمی‌گرداند (اندیس) */
  var sg = segsOf(c).filter(function (s) { return s.i === segIdx; })[0]; if (!sg) return -1;
  var p0 = c[sg.i], p3 = c[sg.j];
  if (sg.k === 0) { var m = lerp(p0, p3, t); c.splice(sg.i + 1, 0, { x: R(m.x), y: R(m.y), on: true, cu: 1 }); return sg.i + 1; }
  var h = splitCubic([p0, c[sg.i + 1], c[sg.i + 2], p3], t), A = h[0], B = h[1], mk2 = function (p, on) { return { x: R(p.x * 100) / 100, y: R(p.y * 100) / 100, on: on, cu: 1 }; };
  var node = mk2(A[3], true); node.sm = 1;
  c.splice(sg.i + 1, 2, mk2(A[1], false), mk2(A[2], false), node, mk2(B[1], false), mk2(B[2], false));
  return sg.i + 3;
}
function toNodes(c) { /* [{p, out:[c1,c2]|null}] — دستگیره‌های خروجی هر گره */
  var sg = segsOf(c), nodes = [];
  sg.forEach(function (s) { nodes.push({ p: c[s.i], out: s.k === 2 ? [c[s.i + 1], c[s.i + 2]] : null }); });
  return nodes;
}
function fromNodes(nodes) { var res = []; nodes.forEach(function (n) { res.push(n.p); if (n.out) res.push(n.out[0], n.out[1]); }); return res; }
function deleteNode(c, i) { /* حذف نقطهٔ on؛ قطعهٔ جدید از دستگیرهٔ خروجیِ قبلی و دستگیرهٔ ورودیِ بعدی ساخته می‌شود. کانتور تازه برمی‌گردد (یا null) */
  var nodes = toNodes(c), k = -1; for (var a = 0; a < nodes.length; a++) if (nodes[a].p === c[i]) k = a;
  if (k < 0) return c; if (nodes.length <= 2) return null;
  var prev = nodes[(k - 1 + nodes.length) % nodes.length], cur = nodes[k];
  prev.out = (prev.out && cur.out) ? [prev.out[0], cur.out[1]] : null;
  nodes.splice(k, 1); var res = fromNodes(nodes); markSmooth(res); return sanitize(res);
}
function toggleSmooth(c, i) {
  var p = c[i]; if (!p || !p.on) return;
  if (p.sm) { delete p.sm; return; }
  var h = nodeHandles(c, i), n = c.length;
  if (h.inH !== null && h.outH !== null) {
    var a = c[h.inH], b = c[h.outH], dx = b.x - a.x, dy = b.y - a.y, l = Math.hypot(dx, dy) || 1; dx /= l; dy /= l;
    var la = Math.hypot(a.x - p.x, a.y - p.y), lb = Math.hypot(b.x - p.x, b.y - p.y);
    a.x = r3(p.x - dx * la); a.y = r3(p.y - dy * la); b.x = r3(p.x + dx * lb); b.y = r3(p.y + dy * lb); p.sm = 1; return;
  }
  /* بدون دستگیره در یک یا دو طرف: ابتدا از خط به منحنی ببرید */
  var prev = -1, next = -1, k; for (k = 1; k < n; k++) { var q = (i - k + n) % n; if (c[q].on) { prev = q; break; } } for (k = 1; k < n; k++) { var q2 = (i + k) % n; if (c[q2].on) { next = q2; break; } }
  if (prev < 0 || next < 0) return; var dx2 = c[next].x - c[prev].x, dy2 = c[next].y - c[prev].y, l2 = Math.hypot(dx2, dy2) || 1; dx2 /= l2; dy2 /= l2;
  var dPrev = Math.hypot(p.x - c[prev].x, p.y - c[prev].y) / 3, dNext = Math.hypot(c[next].x - p.x, c[next].y - p.y) / 3;
  if (h.outH === null) { var o1 = { x: R(p.x + dx2 * dNext), y: R(p.y + dy2 * dNext), on: false, cu: 1 }, o2 = { x: R(c[next].x + (p.x - c[next].x) / 3), y: R(c[next].y + (p.y - c[next].y) / 3), on: false, cu: 1 }; c.splice(i + 1, 0, o1, o2); }
  var iNow = c.indexOf(p), hh = nodeHandles(c, iNow);
  if (hh.inH === null) { var i1 = { x: R(c[prev].x + (p.x - c[prev].x) / 3), y: R(c[prev].y + (p.y - c[prev].y) / 3), on: false, cu: 1 }, i2 = { x: R(p.x - dx2 * dPrev), y: R(p.y - dy2 * dPrev), on: false, cu: 1 }; c.splice(iNow, 0, i1, i2); }
  p.sm = 1;
}
function segFlip(c, i) { /* قطعهٔ خروجی نقطهٔ on با اندیس i: خط↔منحنی */
  var sg = segsOf(c).filter(function (s) { return s.i === i; })[0]; if (!sg) return;
  var p0 = c[sg.i], p3 = c[sg.j];
  if (sg.k === 2) { c.splice(sg.i + 1, 2); delete p0.sm; delete p3.sm; }
  else { c.splice(sg.i + 1, 0, { x: R(p0.x + (p3.x - p0.x) / 3), y: R(p0.y + (p3.y - p0.y) / 3), on: false, cu: 1 }, { x: R(p0.x + (p3.x - p0.x) * 2 / 3), y: R(p0.y + (p3.y - p0.y) * 2 / 3), on: false, cu: 1 }); }
}
function addExtremaC(c) { /* نقطهٔ on در نقاط حدی همهٔ قطعه‌های مکعبی */
  var guard = 0, changed = true;
  while (changed && guard++ < 50) {
    changed = false; var sg = segsOf(c);
    for (var a = 0; a < sg.length; a++) { var s = sg[a]; if (s.k !== 2) continue; var cub = [c[s.i], c[s.i + 1], c[s.i + 2], c[s.j]], ts = cubicExtrema(cub); if (ts.length) { splitAt(c, s.i, ts[0]); changed = true; break; } }
  }
}

/* ---------- مسیر SVG/Path2D ---------- */
function pathDOne(c, flipY, ox, oy, sc) {
  var s = sc || 1; ox = ox || 0; oy = oy || 0;
  function X(v) { return +(ox + v * s).toFixed(2); } function Y(v) { return +(oy + (flipY ? -v : v) * s).toFixed(2); }
  var sg = segsOf(c); if (!sg.length) return ''; var d = 'M' + X(c[0].x) + ' ' + Y(c[0].y);
  sg.forEach(function (g) {
    var p3 = c[g.j];
    if (g.k === 2) d += 'C' + X(c[g.i + 1].x) + ' ' + Y(c[g.i + 1].y) + ' ' + X(c[g.i + 2].x) + ' ' + Y(c[g.i + 2].y) + ' ' + X(p3.x) + ' ' + Y(p3.y);
    else if (g.a !== sg.length - 1) d += 'L' + X(p3.x) + ' ' + Y(p3.y);
  });
  return d + 'Z';
}
var origPathD = FS.geom && FS.geom.pathD;
function pathD(contours, flipY, ox, oy, sc) {
  var d = '';
  contours.forEach(function (c) { d += isCub(c) ? pathDOne(c, flipY, ox, oy, sc) : origPathD([c], flipY, ox, oy, sc); });
  return d;
}
if (FS.geom && origPathD && !FS.geom._cubicPatched) { FS.geom.pathD = function (contours, flipY, ox, oy, sc) { for (var i = 0; i < contours.length; i++) if (isCub(contours[i])) return pathD(contours, flipY, ox, oy, sc); return origPathD(contours, flipY, ox, oy, sc); }; FS.geom._cubicPatched = true; }

/* ---------- قطعه‌های Type2 برای خروجی OTF/CFF (null اگر cub معتبر نیست) ---------- */
function cffSegs(g) {
  if (!g || g.comp || !valid(g)) return null; var out = [];
  g.cub.c.forEach(function (c) {
    var sg = segsOf(c); if (!sg.length) return; var segs = [{ t: 'M', x: R(c[0].x), y: R(c[0].y) }];
    sg.forEach(function (s) {
      var p3 = c[s.j];
      if (s.k === 2) segs.push({ t: 'C', x1: R(c[s.i + 1].x), y1: R(c[s.i + 1].y), x2: R(c[s.i + 2].x), y2: R(c[s.i + 2].y), x: R(p3.x), y: R(p3.y) });
      else if (s.a !== sg.length - 1) segs.push({ t: 'L', x: R(p3.x), y: R(p3.y) });
    });
    if (segs.length > 1) out.push(segs);
  });
  return out;
}

/* ---------- ذخیره/بازیابی در پروژه ---------- */
function pack(g) { if (!valid(g)) return null; return { h: g.cub.h, c: g.cub.c.map(function (c) { return c.map(function (p) { return p.sm ? [p.x, p.y, p.on ? 1 : 0, 1] : [p.x, p.y, p.on ? 1 : 0]; }); }) }; }
function unpack(g, o) {
  if (!o || !o.c) return; var h = hashContours(g.contours); if (o.h !== h) return;
  g.cub = { h: h, c: o.c.map(function (c) { return c.map(function (p) { var q = { x: p[0], y: p[1], on: !!p[2], cu: 1 }; if (p[3]) q.sm = 1; return q; }); }) };
}
/* ---------- تبدیل خروجی CFF.parse (m/l/c) به کانتور مکعبی ---------- */
function fromCffParsed(contours) {
  var out = [];
  contours.forEach(function (c) {
    if (!c.length) return; var res = [mk(c[0].x, c[0].y, true)], i = 1;
    while (i < c.length) { var p = c[i]; if (p.t === 'c' && !p.on) { var c2 = c[i + 1], p3 = c[i + 2]; if (!c2 || !p3) break; res.push(mk(p.x, p.y, false), mk(c2.x, c2.y, false), mk(p3.x, p3.y, true)); i += 3; } else { res.push(mk(p.x, p.y, true)); i++; } }
    var s = sanitize(res); if (s) out.push(s);
  });
  return out;
}

FS.cubic = { tol: 0.4, isCub: isCub, hash: hashContours, qToC: qToC, cToQ: cToQ, ensure: ensure, valid: valid, commit: commit, setFromCubic: setFromCubic, sanitize: sanitize, segsOf: segsOf, nodeHandles: nodeHandles, markSmooth: markSmooth,
  splitAt: splitAt, deleteNode: deleteNode, toggleSmooth: toggleSmooth, segFlip: segFlip, addExtrema: addExtremaC, pathD: pathD, cffSegs: cffSegs, pack: pack, unpack: unpack, fromCffParsed: fromCffParsed,
  splitCubic: splitCubic, cubicAt: cubicAt, cubicExtrema: cubicExtrema };
if (typeof module !== 'undefined') module.exports = FS;
})(typeof window !== 'undefined' ? window : globalThis);

/* ======================================================================
   اتصال به ویرایشگر گلیف (FS.editor.GlyphEditor): «حالت مکعبی»
   در این حالت ed.glyph() یک «نما» برمی‌گرداند که contours آن همان g.cub.c است؛
   پس انتخاب/جابه‌جایی/جعبه‌انتخاب/تبدیل‌ها بدون تغییر کار می‌کنند.
   ====================================================================== */
(function (root) {
'use strict';
var FS = root.FS, C = FS && FS.cubic; if (!C || !FS.editor || !FS.editor.GlyphEditor) return;
var P = FS.editor.GlyphEditor.prototype, R = Math.round;
var oGlyph = P.glyph, oEnd = P.end, oSetTool = P.setTool, oDown = P.down, oMove = P.move, oUp = P.up, oInsert = P.insertAt, oRemove = P.removeKeys, oToggle = P.toggleOn, oExt = P.addExtrema, oDraw = P.draw, oFinish = P.finishPen;
var QUAD_ONLY = { pencil: 1, brush: 1, calli: 1, lasso: 1, shape: 1, eraser: 1 };
C.notify = function () { };

C.normalizeView = function (v) { v.contours = v.contours.map(C.sanitize).filter(Boolean); };

function makeView(ed, real) {
  if (ed._cv && ed._cv.__real === real) return ed._cv;
  C.ensure(real);
  var v = { __real: real };
  Object.defineProperty(v, 'contours', { enumerable: true, get: function () { if (!real.cub) C.ensure(real); return real.cub.c; }, set: function (val) { if (!real.cub) C.ensure(real); real.cub.c = val; } });
  ['adv', 'name', 'unicodes'].forEach(function (k) { Object.defineProperty(v, k, { enumerable: true, get: function () { return real[k]; }, set: function (val) { real[k] = val; } }); });
  ed._cv = v; return v;
}
P.realGlyph = function () { return oGlyph.call(this); };
P.glyph = function () { var g = oGlyph.call(this); if (!g || !this.cubicMode) return g; return makeView(this, g); };

P.setCubicMode = function (on) {
  oFinish.call(this); this.cpen = null; on = !!on; if (on === !!this.cubicMode) return;
  var real = oGlyph.call(this);
  if (on) { if (real) C.ensure(real); this.cubicMode = true; }
  else { if (real && real.cub) C.commit(real); this.cubicMode = false; }
  this._cv = null; this.sel = {}; this.draw(); if (this.host.selChanged) this.host.selChanged(); if (this.host.changed) this.host.changed(this.gi, false);
};
P.setTool = function (t) {
  if (this.cubicMode && (QUAD_ONLY[t] || this.isFree(t))) { this.setCubicMode(false); C.notify('quadTool'); }
  return oSetTool.call(this, t);
};
P.finishPen = function () { if (this.cpen) { this.cpen = null; this.sel = {}; var r = oGlyph.call(this); if (r) C.commit(r); if (this.host.changed) this.host.changed(this.gi, true); return; } return oFinish.call(this); };
P.end = function () { if (this.cubicMode) { var r = oGlyph.call(this); if (r) C.commit(r); } oEnd.call(this); };

/* ---------- افزودن نقطه (تقسیم قطعه با de Casteljau) ---------- */
P.insertAt = function (px, py) {
  if (!this.cubicMode) return oInsert.call(this, px, py);
  var g = this.glyph(), best = null, bd = 26 * 26, self = this;
  g.contours.forEach(function (c, ci) {
    C.segsOf(c).forEach(function (s) {
      var p0 = c[s.i], p3 = c[s.j], cu = s.k === 2 ? [p0, c[s.i + 1], c[s.i + 2], p3] : null;
      for (var k = 1; k < 60; k++) {
        var t = k / 60, pt = cu ? C.cubicAt(cu, t) : { x: p0.x + (p3.x - p0.x) * t, y: p0.y + (p3.y - p0.y) * t };
        var dx = self.X(pt.x) - px, dy = self.Y(pt.y) - py, d = dx * dx + dy * dy; if (d < bd) { bd = d; best = { ci: ci, i: s.i, t: t }; }
      }
    });
  });
  if (!best) return; this.begin(); var idx = C.splitAt(g.contours[best.ci], best.i, best.t);
  this.sel = {}; if (idx >= 0) this.sel[best.ci + ':' + idx] = 1; this.end(); this.draw();
};
/* ---------- حذف ---------- */
P.removeKeys = function (keys) {
  if (!this.cubicMode) return oRemove.call(this, keys);
  var g = this.glyph(); if (!g || !keys.length) return; this.begin();
  var by = {}; keys.forEach(function (k) { var a = k.split(':'); (by[a[0]] = by[a[0]] || []).push(g.contours[+a[0]] && g.contours[+a[0]][+a[1]]); });
  var res = g.contours.slice();
  Object.keys(by).forEach(function (ci) {
    var c = res[+ci]; if (!c) return;
    by[ci].filter(Boolean).forEach(function (p) {
      if (!c) return; var i = c.indexOf(p); if (i < 0) return;
      if (p.on) c = C.deleteNode(c, i);
      else { /* حذف یک دستگیره = قطعه به خط تبدیل شود */ var j = i; while (j > 0 && !c[j].on) j--; C.segFlip(c, j); }
    });
    res[+ci] = c;
  });
  g.contours = res.filter(Boolean).map(C.sanitize).filter(Boolean); this.sel = {}; this.end(); this.draw();
};
/* «تبدیل on/off» در حالت مکعبی = نرم ↔ گوشه */
P.toggleOn = function () {
  if (!this.cubicMode) return oToggle.call(this);
  var g = this.glyph(), keys = this.selKeys(); if (!g || !keys.length) return; this.begin();
  keys.forEach(function (k) { var a = k.split(':'), c = g.contours[+a[0]], p = c && c[+a[1]]; if (p && p.on) C.toggleSmooth(c, c.indexOf(p)); });
  this.end(); this.draw();
};
P.flipSegments = function () { /* قطعهٔ خروجی هر نقطهٔ on انتخاب‌شده: خط ↔ منحنی */
  if (!this.cubicMode) return; var g = this.glyph(), keys = this.selKeys(); if (!g || !keys.length) return; this.begin();
  var items = []; keys.forEach(function (k) { var a = k.split(':'), c = g.contours[+a[0]], p = c && c[+a[1]]; if (p && p.on) items.push([c, p]); });
  items.forEach(function (it) { C.segFlip(it[0], it[0].indexOf(it[1])); }); this.sel = {}; this.end(); this.draw();
};
P.addExtrema = function () {
  if (!this.cubicMode) return oExt.call(this);
  var g = this.glyph(); this.begin(); g.contours.forEach(function (c) { C.addExtrema(c); }); this.sel = {}; this.end(); this.draw();
};

/* ---------- قلم مکعبی: کلیک = گوشه، کلیک و کشیدن = نقطهٔ نرم با دستگیره‌های قرینه ---------- */
function rebuildPen(ed) {
  var g = ed.glyph(), pn = ed.cpen, nodes = pn.nodes, c = [];
  nodes.forEach(function (n, k) {
    c.push({ x: n.x, y: n.y, on: true, cu: 1, sm: n.hin && n.hout ? 1 : undefined });
    var nx = nodes[k + 1]; if (!nx) { if (pn.closed && (n.hout || nodes[0].hin)) { var a = n.hout || n, b = nodes[0].hin || nodes[0]; c.push({ x: a.x, y: a.y, on: false, cu: 1 }, { x: b.x, y: b.y, on: false, cu: 1 }); } return; }
    if (n.hout || nx.hin) { var a2 = n.hout || n, b2 = nx.hin || nx; c.push({ x: a2.x, y: a2.y, on: false, cu: 1 }, { x: b2.x, y: b2.y, on: false, cu: 1 }); }
  });
  c.forEach(function (p) { if (p.sm === undefined) delete p.sm; });
  g.contours[pn.ci] = c;
}
function cubPenDown(ed, e) {
  var r = ed.cv.getBoundingClientRect(), px = e.clientX - r.left, py = e.clientY - r.top, g = ed.glyph(), gs = ed.snapOn ? ed.gridSize : 1;
  ed.cv.setPointerCapture(e.pointerId); ed.ptrs[e.pointerId] = { x: px, y: py };
  var x = R(ed.fx(px) / gs) * gs, y = R(ed.fy(py) / gs) * gs; ed.begin();
  if (ed.cpen) {
    var f = ed.cpen.nodes[0];
    if (ed.cpen.nodes.length > 2 && Math.hypot(ed.X(f.x) - px, ed.Y(f.y) - py) < 18) { ed.cpen.closed = true; rebuildPen(ed); ed.cpen = null; ed.sel = {}; ed.end(); ed.draw(); return; }
    ed.cpen.nodes.push({ x: x, y: y, hin: null, hout: null });
  } else { g.contours.push([]); ed.cpen = { ci: g.contours.length - 1, nodes: [{ x: x, y: y, hin: null, hout: null }] }; }
  rebuildPen(ed); ed.mode = 'cpen'; ed.cpenNode = ed.cpen.nodes[ed.cpen.nodes.length - 1]; ed.draw();
}
P.down = function (e) {
  if (this.cubicMode && this.tool === 'pen' && !Object.keys(this.ptrs).length) return cubPenDown(this, e);
  oDown.call(this, e);
  if (this.cubicMode && this.mode === 'drag' && this.dragPts) { /* گره را همراه دستگیره‌هایش بکش؛ دستگیرهٔ گرهٔ نرم، همتایش را می‌چرخاند */
    var g = this.glyph(), add = [], sm = [];
    var set = new Set(this.dragPts.map(function (d) { return d.p; }));
    g.contours.forEach(function (c) {
      c.forEach(function (p, i) {
        if (p.on && set.has(p)) { var h = C.nodeHandles(c, i);[h.inH, h.outH].forEach(function (k) { if (k !== null && !set.has(c[k])) { add.push({ p: c[k], x: c[k].x, y: c[k].y }); set.add(c[k]); } }); }
        else if (!p.on && set.has(p)) {
          var n = c.length, a = c[(i - 1 + n) % n], b = c[(i + 1) % n], node = a.on ? a : (b.on ? b : null); if (!node || !node.sm) return;
          var ni = c.indexOf(node), hh = C.nodeHandles(c, ni), partner = hh.inH !== null && c[hh.inH] === p ? c[hh.outH] : c[hh.inH]; if (partner && !set.has(partner)) sm.push({ h: p, n: node, q: partner, len: Math.hypot(partner.x - node.x, partner.y - node.y) });
        }
      });
    });
    this.dragPts = this.dragPts.concat(add); this._sm = sm;
  }
};
P.move = function (e) {
  if (this.mode === 'cpen' && this.ptrs[e.pointerId]) {
    var r = this.cv.getBoundingClientRect(), px = e.clientX - r.left, py = e.clientY - r.top; this.ptrs[e.pointerId] = { x: px, y: py };
    var n = this.cpenNode, gs = this.snapOn ? this.gridSize : 1, hx = R(this.fx(px) / gs) * gs, hy = R(this.fy(py) / gs) * gs;
    if (Math.hypot(hx - n.x, hy - n.y) * this.v.s > 4) { n.hout = { x: hx, y: hy }; n.hin = { x: 2 * n.x - hx, y: 2 * n.y - hy }; rebuildPen(this); this.draw(); }
    return;
  }
  oMove.call(this, e);
  if (this.cubicMode && this.mode === 'drag' && this._sm && this._sm.length) {
    this._sm.forEach(function (s) { var dx = s.h.x - s.n.x, dy = s.h.y - s.n.y, l = Math.hypot(dx, dy); if (l < 1e-6 || s.len < 1e-6) return; s.q.x = Math.round((s.n.x - dx / l * s.len) * 100) / 100; s.q.y = Math.round((s.n.y - dy / l * s.len) * 100) / 100; });
    this.draw();
  }
};
P.up = function (e) {
  if (this.mode === 'cpen') { delete this.ptrs[e.pointerId]; this.mode = null; this.cpenNode = null; this.end(); this.draw(); return; }
  this._sm = null; return oUp.call(this, e);
};

/* ---------- نقاشی: نشانهٔ نقطه‌های نرم، لایهٔ تقریب درجه‌دو (خروجی TTF) ---------- */
P.draw = function () {
  oDraw.call(this);
  if (!this.cubicMode || !this.ctx || !this.W) return;
  var ctx = this.ctx, d = this.dpr || 1, real = oGlyph.call(this), self = this; if (!real) return;
  ctx.save(); ctx.setTransform(d, 0, 0, d, 0, 0);
  if (this.showQuad && real.contours && real.contours.length) {
    ctx.save(); ctx.setTransform(d * this.v.s, 0, 0, -d * this.v.s, d * this.v.ox, d * this.v.oy);
    ctx.strokeStyle = 'rgba(245,158,11,.95)'; ctx.lineWidth = 1.2 / this.v.s; ctx.setLineDash([5 / this.v.s, 3 / this.v.s]);
    var q = FS.geom.pathD(real.contours.map(function (c) { return c.map(function (p) { return { x: p.x, y: p.y, on: p.on }; }); }), false); ctx.stroke(new Path2D(q)); ctx.restore();
  }
  (real.cub ? real.cub.c : []).forEach(function (c) { c.forEach(function (p) { if (p.on && p.sm) { ctx.strokeStyle = '#a855f7'; ctx.lineWidth = 1.5; ctx.beginPath(); ctx.arc(self.X(p.x), self.Y(p.y), 7, 0, 6.3); ctx.stroke(); } }); });
  ctx.fillStyle = '#7c3aed'; ctx.font = 'bold 11px sans-serif'; ctx.fillText('∿³ cubic', 6, 14); ctx.restore();
};

/* ---------- رابط: نوار ابزار مکعبی ---------- */
C.ui = function (ed, $, T, toast, refresh) {
  var host = document.getElementById('tl1b'); if (!host || document.getElementById('tlCub')) return;
  C.notify = function (what) { if (what === 'quadTool') toast(T('حالت مکعبی خاموش شد (این ابزار درجه‌دو است)', 'Cubic mode off (this tool is quadratic)')); };
  var d = document.createElement('div'); d.className = 'tools'; d.id = 'tlCub';
  d.innerHTML = '<button class="b" id="cbOn">∿³ ' + T('ویرایش مکعبی', 'Cubic edit') + '</button><button class="b" id="cbSm" hidden>◉ ' + T('نرم/گوشه', 'Smooth/Corner') + '</button><button class="b" id="cbSeg" hidden>⟋ ' + T('خط↔منحنی', 'Line↔Curve') + '</button>' +
    '<label class="chk" id="cbQL" hidden><input type="checkbox" id="cbQ"> ' + T('نمایش تقریب درجه‌دو (TTF)', 'Show quadratic (TTF) overlay') + '</label><label class="f" id="cbTL" hidden>' + T('دقت تبدیل', 'Tolerance') + '<input id="cbT" type="number" step="0.1" min="0.05" max="5" value="' + C.tol + '" style="width:62px"></label>';
  host.insertAdjacentElement('afterend', d);
  function show() { var on = !!ed.cubicMode; $('cbOn').classList.toggle('on', on);['cbSm', 'cbSeg', 'cbQL', 'cbTL'].forEach(function (id) { $(id).hidden = !on; }); }
  $('cbOn').onclick = function () { ed.setCubicMode(!ed.cubicMode); show(); if (refresh) refresh(); };
  $('cbSm').onclick = function () { ed.toggleOn(); };
  $('cbSeg').onclick = function () { ed.flipSegments(); };
  $('cbQ').onchange = function () { ed.showQuad = $('cbQ').checked; ed.draw(); };
  $('cbT').onchange = function () { C.tol = Math.max(0.05, Math.min(5, +$('cbT').value || 0.4)); var r = ed.realGlyph(); if (ed.cubicMode && r) { C.commit(r); ed.host.changed(ed.gi, true); ed.draw(); } };
  show();
};
})(typeof window !== 'undefined' ? window : globalThis);
