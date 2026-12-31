/* هندسهٔ مشترک ابزارهای Ultra 5-7 (خالص، بدون UI): مسطح‌سازی منحنی درجه‌دو، مساحت، پیچش، برخورد و پروفایل جوهر */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
/* کانتور TrueType (نقطه‌های on/off با on-curve ضمنی) → چندضلعی نقطه‌ای [{x,y}] */
function flatten(c, steps) {
  steps = steps || 6; var n = c.length, pts = [], i;
  if (n < 2) return c.map(function (p) { return { x: p.x, y: p.y }; });
  var start = -1; for (i = 0; i < n; i++) if (c[i].on) { start = i; break; }
  var seq = [];
  if (start < 0) { var m = { x: (c[0].x + c[n - 1].x) / 2, y: (c[0].y + c[n - 1].y) / 2, on: true }; seq.push(m); for (i = 0; i < n; i++) seq.push(c[i]); seq.push(m); }
  else { for (i = 0; i <= n; i++) seq.push(c[(start + i) % n]); }
  pts.push({ x: seq[0].x, y: seq[0].y });
  for (i = 1; i < seq.length;) {
    var p = seq[i];
    if (p.on) { pts.push({ x: p.x, y: p.y }); i++; continue; }
    var a = seq[i - 1], b = p, nx = seq[i + 1], e;
    if (nx && nx.on) { e = nx; i += 2; } else if (nx) { e = { x: (b.x + nx.x) / 2, y: (b.y + nx.y) / 2 }; i += 1; } else { e = seq[0]; i += 1; }
    var ax = i > 0 && pts.length ? pts[pts.length - 1].x : a.x, ay = pts.length ? pts[pts.length - 1].y : a.y;
    for (var s = 1; s <= steps; s++) { var t = s / steps, u = 1 - t; pts.push({ x: u * u * ax + 2 * u * t * b.x + t * t * e.x, y: u * u * ay + 2 * u * t * b.y + t * t * e.y }); }
  }
  if (pts.length > 1 && Math.abs(pts[0].x - pts[pts.length - 1].x) < 1e-9 && Math.abs(pts[0].y - pts[pts.length - 1].y) < 1e-9) pts.pop();
  return pts;
}
function area(poly) { var s = 0, n = poly.length; for (var i = 0; i < n; i++) { var a = poly[i], b = poly[(i + 1) % n]; s += a.x * b.y - b.x * a.y; } return s / 2; }
function centroid(polys) { var A = 0, cx = 0, cy = 0; polys.forEach(function (poly) { var n = poly.length; for (var i = 0; i < n; i++) { var a = poly[i], b = poly[(i + 1) % n], cr = a.x * b.y - b.x * a.y; A += cr; cx += (a.x + b.x) * cr; cy += (a.y + b.y) * cr; } }); if (!A) return null; return { x: cx / (3 * A), y: cy / (3 * A), area: A / 2 }; }
function winding(polys, x, y) { var w = 0; polys.forEach(function (p) { var n = p.length; for (var i = 0; i < n; i++) { var a = p[i], b = p[(i + 1) % n]; if (a.y <= y) { if (b.y > y && (b.x - a.x) * (y - a.y) - (x - a.x) * (b.y - a.y) > 0) w++; } else if (b.y <= y && (b.x - a.x) * (y - a.y) - (x - a.x) * (b.y - a.y) < 0) w--; } }); return w; }
function segInt(a, b, c, d) {
  var r = { x: b.x - a.x, y: b.y - a.y }, s = { x: d.x - c.x, y: d.y - c.y }, den = r.x * s.y - r.y * s.x; if (Math.abs(den) < 1e-12) return false;
  var t = ((c.x - a.x) * s.y - (c.y - a.y) * s.x) / den, u = ((c.x - a.x) * r.y - (c.y - a.y) * r.x) / den; return t > 1e-6 && t < 1 - 1e-6 && u > 1e-6 && u < 1 - 1e-6;
}
/* خودبرخوردی یک کانتور (بخش‌های غیرمجاور) */
function selfIntersections(poly) {
  var n = poly.length, cnt = 0; if (n < 4) return 0;
  for (var i = 0; i < n; i++) { var a = poly[i], b = poly[(i + 1) % n]; for (var j = i + 2; j < n; j++) { if (i === 0 && j === n - 1) continue; var c = poly[j], d = poly[(j + 1) % n]; if (Math.max(a.x, b.x) < Math.min(c.x, d.x) || Math.max(c.x, d.x) < Math.min(a.x, b.x) || Math.max(a.y, b.y) < Math.min(c.y, d.y) || Math.max(c.y, d.y) < Math.min(a.y, b.y)) continue; if (segInt(a, b, c, d)) cnt++; } }
  return cnt;
}
/* پروفایل جوهر: برای هر ردیف y کمینهٔ x و بیشینهٔ x جوهر (null اگر جوهری نیست) */
function profile(contours, y0, y1, rows, steps) {
  var polys = contours.map(function (c) { return flatten(c, steps || 5); }), lo = new Array(rows), hi = new Array(rows), r, dy = (y1 - y0) / rows;
  for (r = 0; r < rows; r++) { lo[r] = null; hi[r] = null; }
  polys.forEach(function (p) {
    var n = p.length;
    for (var i = 0; i < n; i++) {
      var a = p[i], b = p[(i + 1) % n], ya = Math.min(a.y, b.y), yb = Math.max(a.y, b.y);
      var r0 = Math.max(0, Math.ceil((ya - y0) / dy - 0.5)), r1 = Math.min(rows - 1, Math.floor((yb - y0) / dy - 0.5));
      for (r = r0; r <= r1; r++) { var y = y0 + (r + 0.5) * dy; if (b.y === a.y) { var xs = [a.x, b.x]; xs.forEach(function (x) { if (lo[r] === null || x < lo[r]) lo[r] = x; if (hi[r] === null || x > hi[r]) hi[r] = x; }); continue; } var t = (y - a.y) / (b.y - a.y), x2 = a.x + t * (b.x - a.x); if (lo[r] === null || x2 < lo[r]) lo[r] = x2; if (hi[r] === null || x2 > hi[r]) hi[r] = x2; }
    }
  });
  return { lo: lo, hi: hi };
}
function bbox(cs) { var b = { x0: 1e9, y0: 1e9, x1: -1e9, y1: -1e9 }; cs.forEach(function (c) { c.forEach(function (p) { if (p.x < b.x0) b.x0 = p.x; if (p.x > b.x1) b.x1 = p.x; if (p.y < b.y0) b.y0 = p.y; if (p.y > b.y1) b.y1 = p.y; }); }); return b.x0 > b.x1 ? null : b; }
FS.geo = { flatten: flatten, area: area, centroid: centroid, winding: winding, selfIntersections: selfIntersections, profile: profile, bbox: bbox, segInt: segInt };
if (typeof module !== 'undefined') module.exports = FS;
})(typeof window !== 'undefined' ? window : globalThis);
