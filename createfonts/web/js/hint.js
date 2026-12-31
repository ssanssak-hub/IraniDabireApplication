/* Auto Hinting (TrueType) — نسخهٔ 3.0.0
   Y: blue zone و ضخامت ساقهٔ افقی (MIAP/MDAP/MIRP/IUP[y]).  X: ساقه‌های عمودی با ضخامت cvt، فاصلهٔ لبه‌به‌لبه و گرد کردن advance (MDAP/MDRP/MIRP/IUP[x]).
   مفسر ClearType/FreeType v40 حرکت‌های x را نادیده می‌گیرد (بی‌خطر)؛ مفسر v35 و GDI آن‌ها را اعمال می‌کنند. */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
function be16(a) { var o = new Uint8Array(a.length * 2); a.forEach(function (v, i) { o[i * 2] = (v >> 8) & 255; o[i * 2 + 1] = v & 255; }); return o; }
function push(vals) {
  var out = [], i = 0;
  while (i < vals.length) { var chunk = vals.slice(i, i + 255), words = chunk.some(function (v) { return v > 255 || v < 0; }); i += chunk.length;
    if (words) { out.push(0x41, chunk.length); chunk.forEach(function (v) { v &= 0xFFFF; out.push(v >> 8, v & 255); }); } else { out.push(0x40, chunk.length); chunk.forEach(function (v) { out.push(v); }); } }
  return out;
}
function edgesOf(cs, upm) {
  var minLen = upm * 0.03, flat = [], round = [], base = 0;
  cs.forEach(function (c) {
    var n = c.length, area = FS.geo.area(c), cw = area < 0;
    for (var i = 0; i < n; i++) {
      var a = c[i], b = c[(i + 1) % n], pa = c[(i + n - 1) % n];
      if (a.on && b.on && a.y === b.y && Math.abs(b.x - a.x) >= minLen) {
        var right = b.x > a.x, top = right; flat.push({ y: a.y, top: top, x0: Math.min(a.x, b.x), x1: Math.max(a.x, b.x), pts: [base + i, base + (i + 1) % n] });
      } else if (a.on && !pa.on && !b.on && ((a.y >= pa.y && a.y >= b.y) || (a.y <= pa.y && a.y <= b.y)) && !(a.y === pa.y && a.y === b.y && false)) {
        var isTop = (a.y > pa.y || a.y > b.y) ? true : (a.y < pa.y || a.y < b.y) ? false : null;
        if (isTop === null) { var right = b.x > pa.x; isTop = right; }
        if ((isTop && (a.y < pa.y || a.y < b.y)) || (!isTop && (a.y > pa.y || a.y > b.y))) continue;
        round.push({ y: a.y, top: isTop, x0: a.x, x1: a.x, pts: [base + i], round: true });
      }
    }
    base += n;
  });
  return { flat: flat, round: round };
}
function cluster(vals, tol, minCount) {
  var cnt = {}; vals.forEach(function (v) { v = Math.round(v); cnt[v] = (cnt[v] || 0) + 1; });
  var keys = Object.keys(cnt).map(Number), out = [], used = {};
  keys.sort(function (a, b) { return cnt[b] - cnt[a] || a - b; });
  keys.forEach(function (k) { if (used[k]) return; var n = 0; keys.forEach(function (o) { if (!used[o] && Math.abs(o - k) <= tol) { n += cnt[o]; used[o] = 1; } }); if (n >= minCount) out.push({ y: k, n: n }); });
  return out;
}
function analyze(font) {
  var upm = font.upm, tops = [], bots = [], stems = [], cache = [];
  font.glyphs.forEach(function (g, gi) {
    var cs = FS.sfnt.csOf(g); if (!cs.length) { cache.push(null); return; }
    var e = edgesOf(cs, upm); cache.push(e);
    e.flat.concat(e.round).forEach(function (x) { (x.top ? tops : bots).push(x.y); });
    e.flat.forEach(function (t) { if (!t.top) return; e.flat.forEach(function (b) { if (b.top || b.y >= t.y) return; var d = t.y - b.y; if (d < upm * 0.015 || d > upm * 0.2) return; var ov = Math.min(t.x1, b.x1) - Math.max(t.x0, b.x0); if (ov >= 0.3 * Math.min(t.x1 - t.x0, b.x1 - b.x0)) stems.push(d); }); });
  });
  var tol = upm * 0.012, minC = Math.max(3, Math.round(font.glyphs.length * 0.004));
  var zt = cluster(tops, tol, minC).map(function (z) { z.top = true; return z; }), zb = cluster(bots, tol, minC).map(function (z) { z.top = false; return z; });
  function pair(zs, dirUp) { /* هر ناحیهٔ «پهن» با نزدیک‌ترین ناحیهٔ فرارفته جفت می‌شود */
    zs.sort(function (a, b) { return b.n - a.n; }); var used = {}, res = [];
    zs.forEach(function (z, i) { if (used[i]) return; used[i] = 1; var best = -1; zs.forEach(function (o, j) { if (used[j]) return; var d = dirUp ? o.y - z.y : z.y - o.y; if (d > upm * 0.003 && d < upm * 0.045 && (best < 0 || d < Math.abs(zs[best].y - z.y))) best = j; }); var zone = { top: z.top, flat: z.y, n: z.n, over: null }; if (best >= 0) { used[best] = 1; zone.over = zs[best].y; } res.push(zone); }); return res;
  }
  var zones = pair(zt, true).concat(pair(zb, false)).sort(function (a, b) { return b.n - a.n; }).slice(0, 12).sort(function (a, b) { return a.flat - b.flat; });
  var stemW = stems.length ? cluster(stems, upm * 0.006, 3).sort(function (a, b) { return b.n - a.n; })[0] : null;
  var sx = []; font.glyphs.forEach(function (g) { var cs = FS.sfnt.csOf(g); if (!cs.length) return; var np = 0; cs.forEach(function (c) { np += c.length; }); if (np > 600) return; try { stemsX(cs, upm, cs.map(function (c) { return FS.geo.flatten(c, 4); })).forEach(function (t) { sx.push(t.d); }); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('hint.js', e); } });
  var stemXW = sx.length ? cluster(sx, upm * 0.006, 3).sort(function (a, b) { return b.n - a.n; })[0] : null;
  var sdg = []; font.glyphs.forEach(function (g, gi) { if (gi > 2500) return; var cs = FS.sfnt.csOf(g); if (!cs.length) return; var np = 0; cs.forEach(function (c) { np += c.length; }); if (np > 300) return; try { diagStems(cs, upm, cs.map(function (c) { return FS.geo.flatten(c, 4); })).forEach(function (t) { sdg.push(t.d); }); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('hint.js', e); } });
  var diagWc = sdg.length ? cluster(sdg, upm * 0.008, 3).sort(function (a, b) { return b.n - a.n; })[0] : null;
  return { zones: zones, stem: stemW ? stemW.y : null, stemX: stemXW ? stemXW.y : null, diagW: diagWc ? diagWc.y : null, cache: cache };
}
function hintGlyph(g, A, upm, cvtOf) {
  var cs = FS.sfnt.csOf(g); if (!cs.length) return null; var np = 0; cs.forEach(function (c) { np += c.length; }); if (np > 1500) return null;
  var e = edgesOf(cs, upm), tol = upm * 0.012, edges = e.flat.concat(e.round), snapped = {}, ops = [], touched = 0;
  function zoneFor(ed) { var best = null, bd = 1e9; A.zones.forEach(function (z, zi) { if (z.top !== ed.top) return; var d = Math.abs(ed.y - z.flat); if (d < tol && d < bd) { bd = d; best = { cvt: cvtOf.flat[zi] }; } if (z.over !== null) { var d2 = Math.abs(ed.y - z.over); if (d2 < tol && d2 < bd) { bd = d2; best = { cvt: cvtOf.over[zi] }; } } }); return best; }
  edges.forEach(function (ed) { var z = zoneFor(ed); if (z) { ed.zone = z; ed.pts.forEach(function (p) { ops.push([0x3F, p, z.cvt]); snapped[p] = 1; touched++; }); } });
  var polys = cs.map(function (c) { return FS.geo.flatten(c, 4); });
  var tops = e.flat.filter(function (x) { return x.top; }), bots = e.flat.filter(function (x) { return !x.top; }), stemOps = 0;
  tops.forEach(function (t) { bots.forEach(function (b) {
    if (b.y >= t.y) return; var d = t.y - b.y; if (d < upm * 0.015 || d > upm * 0.2) return; var ov = Math.min(t.x1, b.x1) - Math.max(t.x0, b.x0); if (ov < 0.3 * Math.min(t.x1 - t.x0, b.x1 - b.x0)) return;
    if (FS.geo.winding(polys, (Math.max(t.x0, b.x0) + Math.min(t.x1, b.x1)) / 2, (t.y + b.y) / 2) === 0) return;
    var anchor = b.zone ? b : (t.zone ? t : null), other = anchor === b ? t : b;
    if (other.zone) return; if (other.pts.some(function (p) { return snapped[p]; })) return;
    if (!anchor) { ops.push([0x2F, b.pts[0]]); snapped[b.pts[0]] = 1; var rest = b.pts.slice(1); rest.forEach(function (p) { if (!snapped[p]) { ops.push([0xCD, p, null, b.pts[0]]); snapped[p] = 1; } }); anchor = b; other = t; }
    else if (anchor.pts.length > 1 || true) { ops.push([0x2F, anchor.pts[0]]); }
    other.pts.forEach(function (p) { if (A.stem !== null && Math.abs(d - A.stem) < A.stem * 0.2) ops.push([0xED, p, cvtOf.stem]); else ops.push([0xCD, p]); snapped[p] = 1; });
    stemOps++; touched += other.pts.length;
  }); });
  if (!touched) return null;
  /* ساخت دنباله: SVTCA[y]، push معکوس، عملیات، IUP[y] */
  var seq = [0x00], args = [], body = [];
  ops.forEach(function (o) {
    if (o[0] === 0x3F) { args.push([o[1], o[2]]); body.push(0x3F); }
    else if (o[0] === 0x2F) { args.push([o[1]]); body.push(0x2F); }
    else if (o[0] === 0xED) { args.push([o[1], o[2]]); body.push(0xED); }
    else { args.push([o[1]]); body.push(0xCD); }
  });
  var pushed = []; for (var i = args.length - 1; i >= 0; i--) args[i].forEach(function (v) { pushed.push(v); });
  /* MDAP پس از MIAP روی همان نقطه لازم نیست؛ فقط ترتیب مصرف: عملیات اول بالای پشته */
  var stackDepth = pushed.length; var out = seq.concat(push(pushed)); body.forEach(function (b) { out.push(b); }); out.push(0x30);
  return { code: Uint8Array.from(out), stack: stackDepth + 4 };
}


/* ---------- ساقه‌های مورب: دو لبهٔ تقریباً موازی با ضخامت عمودی ثابت ---------- */
function diagStems(cs, upm, polys) {
  var segs = [], base = 0, i, j;
  cs.forEach(function (c) { var n = c.length; for (var k = 0; k < n; k++) { var a = c[k], b = c[(k + 1) % n]; if (!a.on || !b.on) continue; var dx = b.x - a.x, dy = b.y - a.y, len = Math.hypot(dx, dy); if (len < upm * 0.12 || Math.abs(dx) < 0.3 * len || Math.abs(dy) < 0.3 * len) continue; segs.push({ i0: base + k, i1: base + (k + 1) % n, ax: a.x, ay: a.y, bx: b.x, by: b.y, dx: dx / len, dy: dy / len, len: len }); } base += n; });
  var cand = [];
  for (i = 0; i < segs.length; i++) for (j = i + 1; j < segs.length; j++) {
    var A = segs[i], B = segs[j], dot = A.dx * B.dx + A.dy * B.dy; if (dot > -0.985) continue; /* ضدموازی (حداکثر ≈۱۰°) */
    var mx = (B.ax + B.bx) / 2, my = (B.ay + B.by) / 2, dist = (mx - A.ax) * (-A.dy) + (my - A.ay) * A.dx, d = Math.abs(dist); if (d < upm * 0.02 || d > upm * 0.16) continue;
    var t0 = (B.ax - A.ax) * A.dx + (B.ay - A.ay) * A.dy, t1 = (B.bx - A.ax) * A.dx + (B.by - A.ay) * A.dy, lo = Math.max(0, Math.min(t0, t1)), hi = Math.min(A.len, Math.max(t0, t1)), ov = hi - lo;
    if (ov < 0.4 * Math.min(A.len, B.len)) continue;
    var tm = (lo + hi) / 2, sg = dist < 0 ? -1 : 1, px = A.ax + A.dx * tm + (-A.dy) * sg * d / 2, py = A.ay + A.dy * tm + A.dx * sg * d / 2;
    if (FS.geo.winding(polys, px, py) === 0) continue;
    cand.push({ A: A, B: B, d: d, ov: ov });
  }
  cand.sort(function (a, b) { return b.ov - a.ov; });
  var used = {}, out = []; cand.forEach(function (c) { var ks = [c.A.i0, c.A.i1, c.B.i0, c.B.i1]; if (ks.some(function (k) { return used[k]; })) return; ks.forEach(function (k) { used[k] = 1; }); out.push(c); });
  return out.slice(0, 4);
}

/* ---------- محور X: ساقه‌های عمودی ---------- */
function edgesOfX(cs, upm) {
  var minLen = upm * 0.03, flat = [], round = [], base = 0;
  cs.forEach(function (c) {
    var n = c.length;
    for (var i = 0; i < n; i++) {
      var a = c[i], b = c[(i + 1) % n], pa = c[(i + n - 1) % n];
      if (a.on && b.on && a.x === b.x && Math.abs(b.y - a.y) >= minLen) {
        flat.push({ x: a.x, left: b.y > a.y, y0: Math.min(a.y, b.y), y1: Math.max(a.y, b.y), pts: [base + i, base + (i + 1) % n] }); /* پر سمت راست جهت حرکت: بالا = لبهٔ چپ */
      } else if (a.on && !pa.on && !b.on) {
        var isL = a.x <= pa.x && a.x <= b.x && (a.x < pa.x || a.x < b.x), isR = a.x >= pa.x && a.x >= b.x && (a.x > pa.x || a.x > b.x);
        if (!isL && !isR) continue; var up = b.y > pa.y || (b.y === pa.y && false), down = b.y < pa.y; if (!up && !down) continue;
        if (isL !== up) continue; /* باید با جهت حرکت سازگار باشد (چپ ⇔ بالا) */
        round.push({ x: a.x, left: up, y0: a.y - upm * 0.02, y1: a.y + upm * 0.02, pts: [base + i], round: true });
      }
    }
    base += n;
  });
  return { flat: flat, round: round };
}
function stemsX(cs, upm, polys) {
  var e = edgesOfX(cs, upm), all = e.flat.concat(e.round), L = all.filter(function (x) { return x.left; }), R = all.filter(function (x) { return !x.left; }), out = [], usedL = {}, usedR = {};
  var cand = []; L.forEach(function (l, li) { R.forEach(function (r, ri) {
    var d = r.x - l.x; if (d < upm * 0.015 || d > upm * 0.35) return;
    var ov = Math.min(l.y1, r.y1) - Math.max(l.y0, r.y0); if (ov < 0.3 * Math.min(l.y1 - l.y0, r.y1 - r.y0) || ov <= 0) return;
    if (FS.geo.winding(polys, (l.x + r.x) / 2, (Math.max(l.y0, r.y0) + Math.min(l.y1, r.y1)) / 2) === 0) return;
    cand.push({ l: l, r: r, li: li, ri: ri, d: d, ov: ov });
  }); });
  cand.sort(function (a, b) { return a.d - b.d || b.ov - a.ov; });
  cand.forEach(function (c) { if (usedL[c.li] || usedR[c.ri]) return; usedL[c.li] = usedR[c.ri] = 1; out.push(c); });
  return out.sort(function (a, b) { return a.l.x - b.l.x; });
}
function hintX(g, A, upm, cvtOf, o) {
  var cs = FS.sfnt.csOf(g); if (!cs.length) return null; var np = 0; cs.forEach(function (c) { np += c.length; }); if (np > 1500) return null;
  var polys = cs.map(function (c) { return FS.geo.flatten(c, 4); }), st = stemsX(cs, upm, polys), ds = o.diag === false ? [] : diagStems(cs, upm, polys); if (!st.length && !ds.length) return null;
  var ops = [], done = [], tol = upm * 0.004;
  function srp0(p) { ops.push({ op: 0x10, a: [p] }); }
  function near(x) { var best = null; done.forEach(function (d) { if (Math.abs(d.x - x) <= tol && (!best || Math.abs(d.x - x) < Math.abs(best.x - x))) best = d; }); return best; }
  function leftOf(x) { var best = null; done.forEach(function (d) { if (d.x <= x + tol && (!best || d.x > best.x)) best = d; }); return best; }
  st.forEach(function (s) {
    var l0 = s.l.pts[0], r0 = s.r.pts[0], same = near(s.l.x), prev = leftOf(s.l.x);
    if (!done.length) ops.push({ op: 0x2F, a: [l0] });                                  /* MDAP[1]: لبهٔ چپ اولین ساقه گرد می‌شود */
    else if (same) { srp0(same.pt); ops.push({ op: 0xD0, a: [l0] }); }                  /* هم‌راستا با لبهٔ قبلی: فاصلهٔ صفر */
    else { srp0((prev || done[0]).pt); ops.push({ op: 0xDD, a: [l0] }); }               /* MDRP[11101]: فاصلهٔ گردشده تا لبهٔ قبلی */
    if (s.l.pts[1] !== undefined) ops.push({ op: 0xC0, a: [s.l.pts[1]] });              /* نقطهٔ دوم همان لبه */
    done.push({ x: s.l.x, pt: l0 });
    var sameR = near(s.r.x), useCvt = A.stemX !== null && cvtOf.xstem >= 0 && Math.abs(s.d - A.stemX) < A.stemX * 0.2;
    if (sameR) { srp0(sameR.pt); ops.push({ op: 0xD0, a: [r0] }); }
    else if (useCvt) { srp0(l0); ops.push({ op: 0xFD, a: [r0, cvtOf.xstem] }); }        /* MIRP[11101] با ضخامت cvt */
    else { srp0(l0); ops.push({ op: 0xDD, a: [r0] }); }
    if (s.r.pts[1] !== undefined) ops.push({ op: 0xC0, a: [s.r.pts[1]] });
    done.push({ x: s.r.x, pt: r0 });
  });
  var touched = {}; st.forEach(function (q) { q.l.pts.concat(q.r.pts).forEach(function (k) { touched[k] = 1; }); });
  var nd = 0;
  ds.forEach(function (q) {
    if (touched[q.B.i0] || touched[q.B.i1]) return; /* لبهٔ متحرک نباید قبلاً با hint افقی لمس شده باشد */
    var useCvt = A.diagW !== null && cvtOf.diag >= 0 && Math.abs(q.d - A.diagW) < A.diagW * 0.2;
    ops.push({ op: 0x07, a: [q.A.i0, q.A.i1] });        /* SPVTL[1]: بردار projection عمود بر لبهٔ مورب (freedom vector همان x می‌ماند) */
    ops.push({ op: 0x2E, a: [q.A.i0] });                /* MDAP[0]: لمس بدون گرد کردن */
    ops.push({ op: 0xC0, a: [q.A.i1] });                /* MDRP[00000]: نقطهٔ دوم لبه جابه‌جا نمی‌شود */
    if (useCvt) { ops.push({ op: 0xED, a: [q.B.i0, cvtOf.diag] }); ops.push({ op: 0xED, a: [q.B.i1, cvtOf.diag] }); } /* MIRP[01101] */
    else { ops.push({ op: 0xCD, a: [q.B.i0] }); ops.push({ op: 0xCD, a: [q.B.i1] }); }
    nd++;
  });
  if (nd) ops.push({ op: 0x01, a: [] });                /* SVTCA[x]: بازگرداندن بردارها */
  if (!st.length && !nd) return null;
  if (o.advance && done.length) { var rm = done.reduce(function (m, d) { return !m || d.x > m.x ? d : m; }, null); srp0(rm.pt); ops.push({ op: 0xCD, a: [np + 1] }); } /* فاصلهٔ آخرین لبه تا advance گرد می‌شود */
  var pushed = []; for (var i = ops.length - 1; i >= 0; i--) ops[i].a.forEach(function (v) { pushed.push(v); });
  var out = [0x01].concat(push(pushed)); ops.forEach(function (x) { out.push(x.op); }); out.push(0x31);
  return { code: out, stack: pushed.length + 4, stems: st.length, diag: nd };
}

function run(font, opts) {
  opts = opts || {}; var A = analyze(font), upm = font.upm, cvt = [], cvtOf = { flat: [], over: [], stem: -1, xstem: -1, diag: -1 }, doX = opts.x !== false, xHinted = 0;
  A.zones.forEach(function (z, zi) { cvtOf.flat[zi] = cvt.length; cvt.push(z.flat); if (z.over !== null) { cvtOf.over[zi] = cvt.length; cvt.push(z.over); } });
  if (A.stem !== null) { cvtOf.stem = cvt.length; cvt.push(Math.round(A.stem)); }
  if (doX && A.stemX !== null) { cvtOf.xstem = cvt.length; cvt.push(Math.round(A.stemX)); }
  if (doX && opts.diag !== false && A.diagW !== null) { cvtOf.diag = cvt.length; cvt.push(Math.round(A.diagW)); }
  var prep = [0x40, 1, 68, 0x1D]; /* SCVTCI 68 */
  A.zones.forEach(function (z, zi) { if (z.over === null) return; var os = Math.abs(z.over - z.flat); if (!os) return; var thr = Math.min(255, Math.max(6, Math.round(upm / (2 * os)))); prep = prep.concat([0x4B, 0xB0, thr, 0x50, 0x58, 0xB1, cvtOf.over[zi], cvtOf.flat[zi], 0x45, 0x44, 0x59]); });
  var hinted = 0, skipped = 0, maxStack = 16, maxI = 0;
  font.glyphs.forEach(function (g) {
    var h = null, hx = null; try { h = hintGlyph(g, A, upm, cvtOf); } catch (e) { h = null; }
    if (doX) { try { hx = hintX(g, A, upm, cvtOf, opts); } catch (e) { hx = null; } }
    if (hx) { if (h) { h = { code: Uint8Array.from(Array.from(h.code).concat(hx.code)), stack: Math.max(h.stack, hx.stack) }; } else h = { code: Uint8Array.from(hx.code), stack: hx.stack }; xHinted++; }
    if (h) { g.hint = h.code; g._hh = FS.sfnt.hashCs(FS.sfnt.csOf(g)); hinted++; maxStack = Math.max(maxStack, h.stack); maxI = Math.max(maxI, h.code.length); } else { delete g.hint; delete g._hh; skipped++; }
  });
  font.extra['cvt '] = be16(cvt.map(function (v) { return v & 0xFFFF; }));
  font.extra.prep = Uint8Array.from(prep);
  var gasp = [0, 1, 0, 3, 0, 8, 0, 0x0A, 0, 20, 0, 0x0F, 0xFF, 0xFF, 0, 0x0F]; gasp = [0, 1, 0, 3, 0, 8, 0, 0x0A, 0, 20, 0, 0x0F, 0xFF, 0xFF, 0, 0x0F];
  font.extra.gasp = Uint8Array.from(gasp);
  delete font.extra.fpgm;
  font.hintInfo = { stack: maxStack + 16, storage: 0, fdefs: 0, twilight: 0, prepInstr: prep.length, fpgmInstr: 0 };
  font.S_hintStats = { hinted: hinted, skipped: skipped };
  return { zones: A.zones, stem: A.stem, stemX: A.stemX, xHinted: xHinted, diagW: A.diagW, cvt: cvt.length, hinted: hinted, skipped: skipped, prepBytes: prep.length };
}
function clear(font) { font.glyphs.forEach(function (g) { delete g.hint; delete g._hh; }); delete font.extra['cvt ']; delete font.extra.prep; delete font.extra.fpgm; delete font.hintInfo; }
FS.hint = { _diag: diagStems, _stemsX: stemsX, run: run, clear: clear, analyze: analyze };
if (typeof module !== 'undefined') module.exports = FS;
})(typeof window !== 'undefined' ? window : globalThis);
