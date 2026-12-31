/* موتورهای تحلیل و ساخت Ultra 5–7 (خالص و قابل‌تست در Node)
   Doctor (Font QA + Auto-Fix) · Similarity · Diff · Optical Kerning · Composite */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
var G = function () { return FS.geo; };
function rnd(v) { return Math.round(v); }

/* ================= Font Doctor ================= */
function contourDepths(cs, polys) {
  var depth = cs.map(function () { return 0; });
  cs.forEach(function (c, i) {
    polys.forEach(function (p, j) {
      if (i === j || polys[j].length < 3) return; var inside = 0, n = polys[i].length, step = Math.max(1, Math.floor(n / 6));
      for (var k = 0; k < n; k += step) if (G().winding([p], polys[i][k].x, polys[i][k].y) !== 0) inside++;
      if (inside >= Math.ceil(n / step) * 0.8 && Math.abs(G().area(p)) > Math.abs(G().area(polys[i]))) depth[i]++;
    });
  });
  return depth;
}
function missingExtrema(c) {
  var n = c.length, cnt = 0, i;
  for (i = 0; i < n; i++) {
    var a = c[i];
    if (a.on) continue; var p0 = c[(i + n - 1) % n], p2 = c[(i + 1) % n], s = p0.on ? p0 : { x: (p0.x + a.x) / 2, y: (p0.y + a.y) / 2 }, e = p2.on ? p2 : { x: (p2.x + a.x) / 2, y: (p2.y + a.y) / 2 };
    [['x'], ['y']].forEach(function (ax) { var k = ax[0], d = s[k] - 2 * a[k] + e[k]; if (Math.abs(d) < 1e-9) return; var t = (s[k] - a[k]) / d; if (t > 0.02 && t < 0.98) { var v = (1 - t) * (1 - t) * s[k] + 2 * (1 - t) * t * a[k] + t * t * e[k]; if (Math.abs(v - s[k]) > 1.5 && Math.abs(v - e[k]) > 1.5) cnt++; } });
  }
  return cnt;
}
var NAME_OK = /^[A-Za-z0-9._][A-Za-z0-9._\-]*$/;
function diagnose(font, opts) {
  opts = opts || {}; var issues = [], upm = font.upm, glyphs = font.glyphs, n = glyphs.length, maxY = -1e9, minY = 1e9, uni = {}, names = {};
  function add(id, sev, gi, msg, fix) { issues.push({ id: id, sev: sev, gi: gi, msg: msg, fix: fix || null }); }
  if (upm < 16 || upm > 16384) add('upm', 'err', -1, 'UPM ' + upm + ' خارج از بازهٔ مجاز 16 تا 16384');
  if (!n || glyphs[0].name !== '.notdef') add('notdef', 'err', 0, 'گلیف شمارهٔ 0 باید .notdef باشد (فعلی: ' + (n ? glyphs[0].name : '—') + ')');
  else if (!glyphs[0].contours.length) add('notdefEmpty', 'warn', 0, '.notdef طرح ندارد (توصیه: یک قاب/مستطیل)');
  var tiny = Math.max(2, upm * upm / 250000);
  glyphs.forEach(function (g, gi) {
    (names[g.name] = names[g.name] || []).push(gi);
    (g.unicodes || []).forEach(function (u) { (uni[u] = uni[u] || []).push(gi); if (u <= 0 || u > 0x10FFFF || (u >= 0xD800 && u <= 0xDFFF)) add('badUni', 'err', gi, 'یونیکد نامعتبر U+' + u.toString(16).toUpperCase(), 'badUni'); });
    if (!NAME_OK.test(g.name) || g.name.length > 63 || /^[0-9]/.test(g.name)) add('badName', 'warn', gi, 'نام گلیف نامعتبر برای PostScript: «' + g.name + '»', 'badName');
    if (!(g.adv >= 0) || g.adv !== Math.round(g.adv) || g.adv > 65535) add('adv', 'err', gi, 'advance نامعتبر: ' + g.adv, 'adv');
    var cs = g.contours || []; if (!cs.length) { if ((g.unicodes || []).some(function (u) { return !/\s/.test(String.fromCodePoint(u)) && u > 0x20 && !(u >= 0x2000 && u <= 0x200F) && u !== 0x00A0; })) add('emptyUni', 'info', gi, 'گلیف خالی ولی دارای یونیکد'); return; }
    var polys = cs.map(function (c) { return G().flatten(c, 4); }), dup = 0, tin = 0, ext = 0, sx = 0, mx = 0, dirBad = 0;
    cs.forEach(function (c, ci) {
      for (var i = 0; i < c.length; i++) { var p = c[i], q = c[(i + 1) % c.length]; if (c.length > 1 && p.x === q.x && p.y === q.y) dup++; if (Math.abs(p.x) > 3 * upm || Math.abs(p.y) > 3 * upm) ext++; maxY = Math.max(maxY, p.y); minY = Math.min(minY, p.y); }
      if (c.length < 3 || Math.abs(G().area(polys[ci])) < tiny) tin++;
      sx += G().selfIntersections(polys[ci]); mx += missingExtrema(c);
    });
    var dep = contourDepths(cs, polys); cs.forEach(function (c, ci) { var cw = G().area(polys[ci]) < 0, want = dep[ci] % 2 === 0; if (cw !== want && Math.abs(G().area(polys[ci])) >= tiny) dirBad++; });
    if (dirBad) add('dir', 'warn', gi, dirBad + ' کانتور با جهت اشتباه', 'dir');
    if (dup) add('dupPts', 'warn', gi, dup + ' نقطهٔ تکراری پشت‌سرهم', 'dupPts');
    if (tin) add('tiny', 'warn', gi, tin + ' کانتور بسیار کوچک/ناقص', 'tiny');
    if (sx) add('selfX', 'warn', gi, sx + ' خودبرخوردی در کانتور (نیاز به بازبینی دستی)');
    if (ext) add('extreme', 'err', gi, ext + ' نقطه با مختصات بسیار بزرگ');
    if (mx) add('extrema', 'info', gi, mx + ' extremum جاافتاده', 'extrema');
    if (g.comp && g.comp.parts && g.comp.parts.some(function (p) { return !glyphs.some(function (h) { return h.name === p.n; }); })) add('compBroken', 'err', gi, 'مرجع component ناموجود', 'compBroken');
  });
  Object.keys(names).forEach(function (k) { if (names[k].length > 1) names[k].slice(1).forEach(function (gi) { add('dupName', 'err', gi, 'نام تکراری «' + k + '»', 'dupName'); }); });
  Object.keys(uni).forEach(function (u) { if (uni[u].length > 1) uni[u].slice(1).forEach(function (gi) { add('dupUni', 'err', gi, 'یونیکد U+' + (+u).toString(16).toUpperCase().padStart(4, '0') + ' چندبار تخصیص یافته (اولی: ' + glyphs[uni[u][0]].name + ')', 'dupUni'); }); });
  /* متریک */
  var o = font.os2 || {}, h = font.hhea || {};
  if (maxY > -1e9) {
    if (o.winAsc !== undefined && o.winAsc < maxY) add('winAsc', 'warn', -1, 'usWinAscent (' + o.winAsc + ') از بلندترین نقطه (' + maxY + ') کمتر است ← بریده‌شدن در ویندوز', 'winMetrics');
    if (o.winDesc !== undefined && o.winDesc < -minY) add('winDesc', 'warn', -1, 'usWinDescent (' + o.winDesc + ') از عمیق‌ترین نقطه (' + (-minY) + ') کمتر است', 'winMetrics');
  }
  if (h.asc !== undefined && h.asc <= 0) add('hheaAsc', 'warn', -1, 'hhea.ascender غیرمثبت است');
  if (h.desc !== undefined && h.desc >= 0) add('hheaDesc', 'warn', -1, 'hhea.descender باید منفی باشد');
  if (o.typoAsc !== undefined && h.asc !== undefined && (o.typoAsc !== h.asc || o.typoDesc !== h.desc) && o.useTypo) add('metricMismatch', 'info', -1, 'hhea با typo OS/2 هم‌خوان نیست در حالی که USE_TYPO_METRICS روشن است');
  else if (o.typoAsc !== undefined && h.asc !== undefined && (o.typoAsc !== h.asc || o.typoDesc !== h.desc) && !o.useTypo && (o.winAsc !== h.asc || -o.winDesc !== h.desc)) add('metricMismatch', 'info', -1, 'hhea، typo و win سه مقدار متفاوت دارند؛ نمایش در سیستم‌ها ممکن است ناهمگون باشد');
  /* ارجاع‌های layout */
  ['GSUB', 'GPOS'].forEach(function (tag) {
    if (!font.extra[tag] || !FS.otl) return;
    try { var m = FS.otl.parse(font.extra[tag], tag), refs = FS.otl.glyphRefs(m), bad = 0; refs.forEach(function (g) { if (g >= n) bad++; }); if (bad) add('layoutRef', 'err', -1, tag + ': ' + bad + ' ارجاع به گلیف ناموجود (فونت ممکن است بارگذاری نشود)'); if (tag === 'GSUB') { font._refsGSUB = refs; } else font._refsGPOS = refs; var mx2 = FS.otl.maxLookupRef(m); if (mx2 > m.lookups.length) add('layoutLookupRef', 'err', -1, tag + ': ویژگی به lookup ناموجود اشاره می‌کند'); }
    catch (e) { add('layoutParse', 'warn', -1, tag + ' با موتور بررسی کامل خوانده نشد: ' + (e && e.message)); }
  });
  /* یتیم‌ها */
  var used = new Set(); [font._refsGSUB, font._refsGPOS].forEach(function (s) { if (s) s.forEach(function (g) { used.add(g); }); }); delete font._refsGSUB; delete font._refsGPOS;
  glyphs.forEach(function (g) { if (g.comp && g.comp.parts) g.comp.parts.forEach(function (p) { var i = glyphs.findIndex(function (x) { return x.name === p.n; }); if (i >= 0) used.add(i); }); });
  var orph = []; glyphs.forEach(function (g, gi) { if (gi && !(g.unicodes || []).length && !used.has(gi)) orph.push(gi); });
  if (orph.length) add('orphans', 'info', orph[0], orph.length + ' گلیف یتیم (بدون یونیکد و بدون ارجاع در layout/component)، مثل «' + glyphs[orph[0]].name + '»');
  return issues;
}

/* رفع مشکل‌های ایمن؛ glyph-level ها با snapshot ویرایشگر برگشت‌پذیرند. */
function fixContourDirs(g) {
  var cs = g.contours, polys = cs.map(function (c) { return G().flatten(c, 4); }), dep = contourDepths(cs, polys), ch = 0;
  cs.forEach(function (c, ci) { var cw = G().area(polys[ci]) < 0, want = dep[ci] % 2 === 0; if (cw !== want && Math.abs(G().area(polys[ci])) > 1e-6) { cs[ci] = c.slice().reverse(); ch++; } }); return ch;
}
function fixGlyph(font, gi, id) {
  var g = font.glyphs[gi], ch = 0;
  if (id === 'dupPts') { g.contours = g.contours.map(function (c) { var o = c.filter(function (p, i) { var q = c[(i + 1) % c.length]; return !(c.length > 1 && p.x === q.x && p.y === q.y); }); ch += c.length - o.length; return o; }); }
  else if (id === 'tiny') { var tiny = Math.max(2, font.upm * font.upm / 250000), before = g.contours.length; g.contours = g.contours.filter(function (c) { return c.length >= 3 && Math.abs(G().area(G().flatten(c, 4))) >= tiny; }); ch = before - g.contours.length; }
  else if (id === 'dir') ch = fixContourDirs(g);
  else if (id === 'extrema') { var b = JSON.stringify(g.contours); FS.editor.addExtrema(g); ch = b === JSON.stringify(g.contours) ? 0 : 1; }
  else if (id === 'adv') { var a = Math.max(0, Math.min(65535, Math.round(g.adv || 0))); ch = a !== g.adv ? 1 : 0; g.adv = a; }
  else if (id === 'badUni') { var u = (g.unicodes || []).filter(function (x) { return x > 0 && x <= 0x10FFFF && !(x >= 0xD800 && x <= 0xDFFF); }); ch = (g.unicodes || []).length - u.length; g.unicodes = u; }
  else if (id === 'compBroken') { delete g.comp; ch = 1; }
  else if (id === 'dupName') { var base = g.name, k = 1, set = {}; font.glyphs.forEach(function (x) { set[x.name] = 1; }); while (set[base + '.' + k]) k++; g.name = base + '.' + k; ch = 1; }
  else if (id === 'badName') { var nn = g.name.replace(/[^A-Za-z0-9._\-]/g, '_').slice(0, 63); if (/^[0-9]/.test(nn)) nn = 'g' + nn; if (!nn) nn = 'glyph' + gi; var s2 = {}; font.glyphs.forEach(function (x, i) { if (i !== gi) s2[x.name] = 1; }); var q = nn, kk = 1; while (s2[q]) q = nn + '.' + (kk++); ch = q !== g.name ? 1 : 0; g.name = q; }
  else if (id === 'dupUni') { var seen = {}; font.glyphs.forEach(function (x, i) { if (i < gi) (x.unicodes || []).forEach(function (u) { seen[u] = 1; }); }); var u2 = (g.unicodes || []).filter(function (x) { return !seen[x]; }); ch = (g.unicodes || []).length - u2.length; g.unicodes = u2; }
  return ch;
}
function fixFontMetrics(font) {
  var o = font.os2, prev = { winAsc: o.winAsc, winDesc: o.winDesc }, mx = -1e9, mn = 1e9;
  font.glyphs.forEach(function (g) { g.contours.forEach(function (c) { c.forEach(function (p) { if (p.y > mx) mx = p.y; if (p.y < mn) mn = p.y; }); }); });
  if (mx > -1e9) { o.winAsc = Math.max(o.winAsc || 0, Math.ceil(mx)); o.winDesc = Math.max(o.winDesc || 0, Math.ceil(-mn)); }
  return function undo() { o.winAsc = prev.winAsc; o.winDesc = prev.winDesc; };
}

/* ================= Similarity ================= */
function rotNorm(c) { var best = 0; for (var i = 1; i < c.length; i++) { var p = c[i], b = c[best]; if (p.on && !b.on || (p.on === b.on && (p.x < b.x || (p.x === b.x && p.y < b.y)))) best = i; } return c.slice(best).concat(c.slice(0, best)); }
function cKey(c, tol) { var r = rotNorm(c), b = G().bbox([c]), q = tol > 0 ? tol : 1; return r.length + ':' + r.map(function (p) { return Math.round((p.x - b.x0) / q) + ',' + Math.round((p.y - b.y0) / q) + (p.on ? '' : 'o'); }).join(' '); }
function gTransform(g, kind) {
  var cs = g.contours.map(function (c) { var o = c.map(function (p) { return { x: kind === 'mirrorH' || kind === 'rot180' ? -p.x : p.x, y: kind === 'mirrorV' || kind === 'rot180' ? -p.y : p.y, on: p.on }; }); return (kind === 'rot180') ? o : o.reverse(); }); return { contours: cs };
}
function glyphKey(g, tol) { var b = G().bbox(g.contours); if (!b) return null; var keys = g.contours.map(function (c) { return cKey(c, tol); }).sort(); return keys.join('|') + '@' + Math.round((b.x1 - b.x0)) + 'x' + Math.round((b.y1 - b.y0)); }
function similar(font, opts) {
  opts = opts || {}; var tol = opts.tol === undefined ? 0 : opts.tol, gl = font.glyphs, res = { exact: [], near: [], mirror: [], contains: [], composable: [] };
  var buckets = {}, shape = function (g) { return g.contours.length + ':' + g.contours.map(function (c) { return c.length; }).sort(function (a, b) { return a - b; }).join(','); };
  var exactMap = {}, shapeOf = [];
  gl.forEach(function (g, gi) { if (!g.contours.length) { shapeOf[gi] = null; return; } var k = glyphKey(g, 0.0001 > 0 ? 1 : 1); shapeOf[gi] = shape(g); (exactMap[k] = exactMap[k] || []).push(gi); (buckets[shapeOf[gi]] = buckets[shapeOf[gi]] || []).push(gi); });
  var inExact = {}; Object.keys(exactMap).forEach(function (k) { if (exactMap[k].length > 1) { res.exact.push(exactMap[k]); exactMap[k].forEach(function (gi) { inExact[gi] = 1; }); } });
  /* مشابه: همان شکلِ ساختاری با اختلاف ≤ tol */
  var ntol = opts.near === undefined ? font.upm * 0.004 : opts.near, seen = {};
  function normPts(g) { var b = G().bbox(g.contours), cs = g.contours.map(rotNorm).map(function (c) { var a = G().area(c); return { c: c, a: Math.abs(a) }; }).sort(function (x, y) { return y.a - x.a || x.c.length - y.c.length; }); return { b: b, cs: cs.map(function (o) { return o.c; }) }; }
  function dist(A, B) { if (A.cs.length !== B.cs.length) return 1e9; var m = 0; for (var i = 0; i < A.cs.length; i++) { var ca = A.cs[i], cb = B.cs[i]; if (ca.length !== cb.length) return 1e9; for (var j = 0; j < ca.length; j++) { if (ca[j].on !== cb[j].on) return 1e9; var d = Math.max(Math.abs((ca[j].x - A.b.x0) - (cb[j].x - B.b.x0)), Math.abs((ca[j].y - A.b.y0) - (cb[j].y - B.b.y0))); if (d > m) m = d; if (m > ntol * 4) return 1e9; } } return m; }
  var NP = {}; function np(gi) { return NP[gi] || (NP[gi] = normPts(gl[gi])); }
  Object.keys(buckets).forEach(function (k) {
    var list = buckets[k].filter(function (gi) { return !inExact[gi] || true; }); if (list.length < 2 || list.length > 600) return;
    for (var i = 0; i < list.length; i++) for (var j = i + 1; j < list.length; j++) { var a = list[i], b = list[j]; if (inExact[a] && inExact[b] && exactMap[glyphKey(gl[a], 1)] === exactMap[glyphKey(gl[b], 1)]) continue; var d = dist(np(a), np(b)); if (d <= ntol) res.near.push({ a: a, b: b, d: d }); }
  });
  /* آینه/چرخش */
  ['mirrorH', 'mirrorV', 'rot180'].forEach(function (kind) {
    var map = {}; gl.forEach(function (g, gi) { if (g.contours.length && g.contours.length <= 6) { var k = glyphKey(gTransform(g, kind), 1); if (k) (map[k] = map[k] || []).push(gi); } });
    gl.forEach(function (g, gi) { if (!g.contours.length || g.contours.length > 6) return; var k = glyphKey(g, 1); (map[k] || []).forEach(function (gj) { if (gj > gi && !(kind !== 'rot180' && false)) { var sym = glyphKey(gTransform(g, kind), 1) === k; if (!sym) res.mirror.push({ a: gi, b: gj, kind: kind }); } }); });
  });
  /* contains + composable */
  var single = {}; gl.forEach(function (g, gi) { if (g.contours.length === 1 && g.contours[0].length <= 80) { var k = cKey(g.contours[0], 1); if (!single[k]) single[k] = gi; } });
  gl.forEach(function (g, gi) {
    if (g.contours.length < 2 || g.contours.length > 12) return; var parts = [], ok = true;
    g.contours.forEach(function (c) { var k = cKey(c, 1), si = single[k]; if (si === undefined || si === gi) { ok = false; return; } var b = G().bbox([c]), sb = G().bbox(gl[si].contours); parts.push({ n: gl[si].name, dx: Math.round(b.x0 - sb.x0), dy: Math.round(b.y0 - sb.y0), si: si }); });
    if (ok && parts.length && !g.comp) res.composable.push({ gi: gi, parts: parts });
  });
  var contIdx = {}; gl.forEach(function (g, gi) { g.contours.forEach(function (c, ci) { var k = cKey(c, 1), b = G().bbox([c]); (contIdx[k] = contIdx[k] || []).push({ gi: gi, ci: ci, x: b.x0, y: b.y0 }); }); });
  gl.forEach(function (S, si) {
    if (!S.contours.length || S.contours.length > 3 || S.contours.reduce(function (s, c) { return s + c.length; }, 0) > 60) return;
    var occ = contIdx[cKey(S.contours[0], 1)] || [], sb0 = G().bbox([S.contours[0]]), found = 0;
    occ.forEach(function (o) { if (o.gi === si || found > 6) return; var B = gl[o.gi]; if (B.contours.length <= S.contours.length) return; var dx = o.x - sb0.x0, dy = o.y - sb0.y0, all = S.contours.every(function (sc) { var k = cKey(sc, 1), bb = G().bbox([sc]); return (contIdx[k] || []).some(function (q) { return q.gi === o.gi && Math.abs(q.x - (bb.x0 + dx)) <= 1 && Math.abs(q.y - (bb.y0 + dy)) <= 1; }); }); if (all) { res.contains.push({ big: o.gi, small: si, dx: Math.round(dx), dy: Math.round(dy) }); found++; } });
  });
  var seenC = {}; res.contains = res.contains.filter(function (x) { var k = x.big + ':' + x.small; if (seenC[k]) return false; seenC[k] = 1; return true; }).slice(0, 4000);
  return res;
}

/* ================= Diff ================= */
function hashContours(g) { return JSON.stringify(g.contours.map(function (c) { return c.map(function (p) { return [Math.round(p.x), Math.round(p.y), p.on ? 1 : 0]; }); })); }
function layoutSummary(font, tag) {
  if (!font.extra[tag] || !FS.otl) return null;
  try { var m = FS.otl.parse(font.extra[tag], tag), types = {}; m.lookups.forEach(function (L) { types[L.type] = (types[L.type] || 0) + 1; }); var pairs = 0; m.lookups.forEach(function (L) { if (tag === 'GPOS' && L.type === 2) L.subs.forEach(function (S) { if (S.fmt === 1) S.sets.forEach(function (s) { pairs += s.length; }); else pairs += S.c1n * S.c2n; }); });
    return { lookups: m.lookups.length, features: m.features.map(function (f) { return f.tag; }).sort(), scripts: m.scripts.map(function (s) { return s.tag; }).sort(), types: types, pairs: pairs }; } catch (e) { return { error: e.message, lookups: 0, features: [], scripts: [], types: {}, pairs: 0 }; }
}
function diffFonts(a, b) {
  var res = { added: [], removed: [], changed: [], metrics: [], names: [], layout: {} }, ia = {}, ib = {};
  a.glyphs.forEach(function (g, i) { ia[g.name] = i; }); b.glyphs.forEach(function (g, i) { ib[g.name] = i; });
  b.glyphs.forEach(function (g) { if (ia[g.name] === undefined) res.added.push(g.name); });
  var contoursDelta = 0, advDelta = 0;
  a.glyphs.forEach(function (g) {
    var j = ib[g.name]; if (j === undefined) { res.removed.push(g.name); return; } var h = b.glyphs[j], reasons = [];
    var ha = hashContours(g), hb = hashContours(h);
    if (ha !== hb) { var cd = 0, mx = Math.max(g.contours.length, h.contours.length); for (var k = 0; k < mx; k++) { if (JSON.stringify(g.contours[k]) !== JSON.stringify(h.contours[k])) cd++; } contoursDelta += cd; reasons.push('طرح (' + cd + ' کانتور' + (g.contours.length !== h.contours.length ? '، ' + g.contours.length + '→' + h.contours.length : '') + ')'); }
    if (g.adv !== h.adv) { reasons.push('advance ' + g.adv + '→' + h.adv); advDelta++; }
    if (JSON.stringify(g.unicodes || []) !== JSON.stringify(h.unicodes || [])) reasons.push('یونیکد');
    if (reasons.length) res.changed.push({ name: g.name, gi: ia[g.name], gj: j, reasons: reasons });
  });
  ['upm'].forEach(function (k) { if (a[k] !== b[k]) res.metrics.push(k + ': ' + a[k] + ' → ' + b[k]); });
  [['hhea', ['asc', 'desc', 'gap']], ['os2', ['typoAsc', 'typoDesc', 'typoGap', 'winAsc', 'winDesc', 'xHeight', 'capHeight', 'weight', 'width']], ['post', ['italicAngle', 'underlinePosition', 'underlineThickness']]].forEach(function (t) { t[1].forEach(function (k) { var x = (a[t[0]] || {})[k], y = (b[t[0]] || {})[k]; if (x !== y) res.metrics.push(t[0] + '.' + k + ': ' + x + ' → ' + y); }); });
  var na = {}, nb = {}; (a.names || []).forEach(function (n) { na[n.nid + '/' + n.pid] = n.str; }); (b.names || []).forEach(function (n) { nb[n.nid + '/' + n.pid] = n.str; });
  Object.keys(na).concat(Object.keys(nb)).filter(function (k, i, arr) { return arr.indexOf(k) === i; }).forEach(function (k) { if (na[k] !== nb[k]) res.names.push('name ' + k.split('/')[0] + ': «' + String(na[k] === undefined ? '—' : na[k]).slice(0, 40) + '» → «' + String(nb[k] === undefined ? '—' : nb[k]).slice(0, 40) + '»'); });
  var lc = 0;
  ['GSUB', 'GPOS'].forEach(function (tag) { var x = layoutSummary(a, tag), y = layoutSummary(b, tag); if (!x && !y) return; x = x || { lookups: 0, features: [], scripts: [], types: {}, pairs: 0 }; y = y || x; var ff = { added: y.features.filter(function (t) { return x.features.indexOf(t) < 0; }), removed: x.features.filter(function (t) { return y.features.indexOf(t) < 0; }) }; res.layout[tag] = { a: x.lookups, b: y.lookups, delta: y.lookups - x.lookups, features: ff, pairsA: x.pairs, pairsB: y.pairs }; lc += Math.abs(y.lookups - x.lookups); });
  res.counts = { added: res.added.length, removed: res.removed.length, changed: res.changed.length, contours: contoursDelta, metrics: res.metrics.length + advDelta, gsub: res.layout.GSUB ? Math.abs(res.layout.GSUB.delta) : 0, gpos: res.layout.GPOS ? Math.abs(res.layout.GPOS.delta) : 0 };
  var c = res.counts; res.summary = ['+' + c.added + ' glyphs', '− ' + c.removed + ' glyphs', 'Δ ' + c.contours + ' contours', 'Δ ' + c.metrics + ' metrics', 'Δ ' + c.gsub + ' GSUB lookups', 'Δ ' + c.gpos + ' GPOS lookups'].join('\n');
  return res;
}

/* ================= Optical Kerning ================= */
function inkProfiles(font, gis, o) {
  var upm = font.upm, y0 = o.y0 === undefined ? -0.2 * upm : o.y0, y1 = o.y1 === undefined ? 0.95 * upm : o.y1, rows = o.rows || 48, out = {};
  gis.forEach(function (gi) { var g = font.glyphs[gi]; if (!g.contours.length) { out[gi] = null; return; } var p = G().profile(g.contours, y0, y1, rows, 4); out[gi] = { lo: p.lo, hi: p.hi, adv: g.adv }; });
  return { P: out, y0: y0, y1: y1, rows: rows };
}
function pairMeasure(pa, pb, cap, rtl) {
  var rows = pa.lo.length, sum = 0, minD = 1e9, n = 0;
  for (var r = 0; r < rows; r++) {
    var ga, gb;
    if (!rtl) { ga = pa.hi[r] === null ? cap : pa.adv - pa.hi[r]; gb = pb.lo[r] === null ? cap : pb.lo[r]; var both = pa.hi[r] !== null && pb.lo[r] !== null; if (both) minD = Math.min(minD, ga + gb); }
    else { ga = pa.lo[r] === null ? cap : pa.lo[r]; gb = pb.hi[r] === null ? cap : pb.adv - pb.hi[r]; var both2 = pa.lo[r] !== null && pb.hi[r] !== null; if (both2) minD = Math.min(minD, ga + gb); }
    sum += Math.min(cap, ga + gb); n++;
  }
  return { mean: sum / rows, minD: minD };
}
/* ورودی: لیست گلیف‌های راست/چپ؛ خروجی: پیشنهاد مقدار کرنینگ */
function opticalKern(font, leftGis, rightGis, o) {
  o = o || {}; var upm = font.upm, caps = (o.caps || [0.25, 0.4, 0.65]).map(function (c) { return c * upm; }), strength = o.strength === undefined ? 0.8 : o.strength, maxK = o.max === undefined ? upm * 0.12 : o.max, minK = o.min === undefined ? upm * 0.006 : o.min, minGap = o.minGap === undefined ? upm * 0.03 : o.minGap, rtl = !!o.rtl;
  var all = leftGis.concat(rightGis).filter(function (g, i, a) { return a.indexOf(g) === i; }), prof = inkProfiles(font, all, o), P = prof.P;
  var refSets = o.refUpper || o.refLower ? { upper: o.refUpper || o.ref || [], lower: o.refLower || o.ref || [] } : { upper: o.ref || [], lower: o.ref || [] };
  var need = refSets.upper.concat(refSets.lower).reduce(function (s, p) { s.push(p[0], p[1]); return s; }, []).filter(function (g) { return !P[g]; }); if (need.length) { var extraP = inkProfiles(font, need.filter(function (g, i, a) { return a.indexOf(g) === i; }), o).P; Object.keys(extraP).forEach(function (k) { P[k] = extraP[k]; }); }
  function mk(list) { return list.map(function (p) { return [P[p[0]], P[p[1]]]; }).filter(function (p) { return p[0] && p[1]; }); }
  var refsU = mk(refSets.upper), refsL = mk(refSets.lower);
  function targetOf(refs) { return caps.map(function (cap) { if (refs.length) return refs.reduce(function (s, p) { return s + pairMeasure(p[0], p[1], cap, rtl).mean; }, 0) / refs.length; var ms = []; leftGis.slice(0, 40).forEach(function (a) { rightGis.slice(0, 40).forEach(function (b) { if (P[a] && P[b]) ms.push(pairMeasure(P[a], P[b], cap, rtl).mean); }); }); ms.sort(function (x, y) { return x - y; }); return ms.length ? ms[Math.floor(ms.length / 2)] : 0; }); }
  var targetU = targetOf(refsU), targetL = targetOf(refsL), target = targetL;
  function isUpper(gi) { var u = (font.glyphs[gi].unicodes || [])[0]; if (!u) return false; var ch = String.fromCodePoint(u); return ch !== ch.toLowerCase() && ch === ch.toUpperCase(); }
  var out = [], cnt = 0;
  leftGis.forEach(function (a) { rightGis.forEach(function (b) {
    if (!P[a] || !P[b] || ++cnt > (o.limit || 60000)) return;
    var tg = isUpper(a) ? targetU : targetL, vals = caps.map(function (cap, i) { return (tg[i] - pairMeasure(P[a], P[b], cap, rtl).mean) * strength; }), v = vals.reduce(function (s, x) { return s + x; }, 0) / vals.length;
    var md = pairMeasure(P[a], P[b], caps[caps.length - 1], rtl).minD; if (md < 1e8) v = Math.max(v, minGap - md);
    v = Math.max(-maxK, Math.min(maxK, v)); if (o.allowPositive === false && v > 0) v = 0; v = Math.round(v); if (Math.abs(v) >= minK) out.push({ a: a, b: b, value: v });
  }); });
  return { pairs: out, target: target, considered: cnt };
}
/* پیشنهاد کلاس بر اساس شباهت پروفایل لبهٔ چپ (برای عضو دوم) یا لبهٔ راست (عضو اول) */
function suggestClasses(font, gis, side, o) {
  o = o || {}; var upm = font.upm, prof = inkProfiles(font, gis, o).P, tol = (o.tol === undefined ? 0.025 : o.tol) * upm, groups = [];
  function vec(gi) { var p = prof[gi]; if (!p) return null; return p[side === 'first' ? 'hi' : 'lo'].map(function (v, i) { return v === null ? null : (side === 'first' ? p.adv - v : v); }); }
  function d(a, b) { var s = 0, n = 0; for (var i = 0; i < a.length; i++) { var x = a[i] === null ? 0.5 * upm : a[i], y = b[i] === null ? 0.5 * upm : b[i]; s += Math.abs(x - y); n++; } return s / n; }
  var vs = {}; gis.forEach(function (gi) { vs[gi] = vec(gi); });
  gis.forEach(function (gi) { if (!vs[gi]) return; var best = null, bd = 1e9; groups.forEach(function (g) { var dd = d(vs[g.rep], vs[gi]); if (dd < bd) { bd = dd; best = g; } }); if (best && bd <= tol) best.members.push(gi); else groups.push({ rep: gi, members: [gi] }); });
  return groups.filter(function (g) { return g.members.length > 1; }).map(function (g) { return g.members; });
}

/* ================= Composite ================= */
function byNameMap(font) { var m = {}; font.glyphs.forEach(function (g, i) { m[g.name] = i; }); return m; }
function setComp(font, gi, parts) {
  var g = font.glyphs[gi]; g.comp = { parts: parts.map(function (p) { return { n: p.n, dx: Math.round(p.dx || 0), dy: Math.round(p.dy || 0), sx: p.sx === undefined ? 1 : p.sx, sy: p.sy === undefined ? 1 : p.sy }; }) };
  var ex = FS.sfnt.expandComp(g, byNameMap(font), font.glyphs); if (!ex) { delete g.comp; throw new Error('component ناموجود'); }
  g.contours = ex; return g;
}
function syncComposites(font) { var map = byNameMap(font), n = 0; font.glyphs.forEach(function (g) { if (!g.comp) return; var ex = FS.sfnt.expandComp(g, map, font.glyphs); if (ex) { g.contours = ex; n++; } }); return n; }
function decompose(g) { var had = !!g.comp; delete g.comp; return had; }
var SPACING = { 0x300: 0x60, 0x301: 0xB4, 0x302: 0x2C6, 0x303: 0x2DC, 0x304: 0xAF, 0x306: 0x2D8, 0x307: 0x2D9, 0x308: 0xA8, 0x30A: 0x2DA, 0x30B: 0x2DD, 0x30C: 0x2C7, 0x327: 0xB8, 0x328: 0x2DB };
function autoAccents(font, o) {
  o = o || {}; var byUni = {}; font.glyphs.forEach(function (g, i) { (g.unicodes || []).forEach(function (u) { if (byUni[u] === undefined) byUni[u] = i; }); });
  var plan = [], gap = (o.gap === undefined ? 0.03 : o.gap) * font.upm, haveNames = byNameMap(font);
  for (var cp = 0xC0; cp <= 0x24F; cp++) {
    if (byUni[cp] !== undefined && !o.overwrite) continue; var d = String.fromCodePoint(cp).normalize('NFD'); var cps = Array.from(d).map(function (c) { return c.codePointAt(0); }); if (cps.length !== 2) continue;
    var bi = byUni[cps[0]], mi = byUni[cps[1]], spacing = false; if (mi === undefined && SPACING[cps[1]] !== undefined) { mi = byUni[SPACING[cps[1]]]; spacing = true; } if (bi === undefined || mi === undefined) continue;
    var B = font.glyphs[bi], M = font.glyphs[mi]; if (!B.contours.length || !M.contours.length) continue; var bb = G().bbox(B.contours), mb = G().bbox(M.contours); if (!bb || !mb) continue;
    var below = (cps[1] === 0x327 || cps[1] === 0x328 || cps[1] === 0x323 || cps[1] === 0x331); var dx, dy;
    if (!spacing && M.adv === 0 && !below) { dx = Math.round(((bb.x0 + bb.x1) / 2) - ((mb.x0 + mb.x1) / 2) * 0 - 0); dx = Math.round((B.adv / 2) - ((mb.x0 + mb.x1) / 2)); } else dx = Math.round(((bb.x0 + bb.x1) / 2) - ((mb.x0 + mb.x1) / 2));
    dy = below ? Math.round(bb.y0 - mb.y1 - gap) : (mb.y0 >= bb.y1 - 0.15 * font.upm && !spacing ? 0 : Math.round(bb.y1 - mb.y0 + gap));
    var name = 'uni' + cp.toString(16).toUpperCase().padStart(4, '0'); if (haveNames[name] !== undefined && !o.overwrite) continue;
    plan.push({ cp: cp, name: name, base: B.name, mark: M.name, parts: [{ n: B.name, dx: 0, dy: 0 }, { n: M.name, dx: dx, dy: dy }], adv: B.adv });
  }
  return plan;
}
function applyAccentPlan(font, plan) {
  var made = 0; plan.forEach(function (p) {
    var ex = font.glyphs.findIndex(function (g) { return g.name === p.name; }), gi = ex;
    if (ex < 0) { font.glyphs.push({ name: p.name, adv: p.adv, unicodes: [p.cp], contours: [] }); gi = font.glyphs.length - 1; } else { if (!(font.glyphs[gi].unicodes || []).length) font.glyphs[gi].unicodes = [p.cp]; font.glyphs[gi].adv = p.adv; }
    setComp(font, gi, p.parts); made++;
  }); return made;
}

FS.eng = { diagnose: diagnose, fixGlyph: fixGlyph, fixFontMetrics: fixFontMetrics, similar: similar, diffFonts: diffFonts, inkProfiles: inkProfiles, opticalKern: opticalKern, suggestClasses: suggestClasses, setComp: setComp, syncComposites: syncComposites, decompose: decompose, autoAccents: autoAccents, applyAccentPlan: applyAccentPlan, missingExtrema: missingExtrema };
if (typeof module !== 'undefined') module.exports = FS;
})(typeof window !== 'undefined' ? window : globalThis);
