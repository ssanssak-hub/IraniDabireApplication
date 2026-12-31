/* Persian Toolkit 2.9.0 — بررسی کامل بودن فونت فارسی، ارقام locl (FAR/URD)، کشیده‌سازی (jalt) */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
function esc(s) { return String(s).replace(/[&<>]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;' }[c]; }); }
var LETTERS = 'ا آ ب پ ت ث ج چ ح خ د ذ ر ز ژ س ش ص ض ط ظ ع غ ف ق ک گ ل م ن و ه ی ء ئ ؤ أ إ ة ك ي ۀ'.split(' ');
function gi(font, u) { for (var i = 0; i < font.glyphs.length; i++) if ((font.glyphs[i].unicodes || []).indexOf(u) >= 0) return i; return -1; }
function nonEmpty(font, i) { var g = font.glyphs[i]; return !!g && ((g.contours && g.contours.length) || (g.comp && g.comp.parts && g.comp.parts.length)); }

/* ---------- بررسی کامل بودن ---------- */
function check(font) {
  var out = [], S = FS.shape;
  function add(level, key, msg, extra) { out.push({ level: level, key: key, msg: msg, extra: extra || '' }); }
  LETTERS.forEach(function (ch) {
    var u = ch.codePointAt(0), g0 = gi(font, u);
    if (g0 < 0) { add('err', ch, 'در cmap نیست (U+' + u.toString(16).toUpperCase() + ')'); return; }
    var type = S.joinType(u), forms = {}, r;
    r = S.run(font, ch, {}); var iso = r.glyphs.filter(function (g) { return g.u === u; })[0]; forms.isol = iso;
    if (type === 'D' || type === 'R') { r = S.run(font, 'ب' + ch, {}); forms.fina = r.glyphs.filter(function (g) { return g.u === u; })[0]; }
    if (type === 'D') { r = S.run(font, ch + 'ب', {}); forms.init = r.glyphs.filter(function (g) { return g.u === u; })[0]; r = S.run(font, 'ب' + ch + 'ب', {}); forms.medi = r.glyphs.filter(function (g) { return g.u === u; })[0]; }
    Object.keys(forms).forEach(function (f) {
      var g = forms[f]; if (!g) { add('err', ch + ' ' + f, 'فرم پیدا نشد'); return; }
      if (g.gi === 0 || !nonEmpty(font, g.gi)) add('err', ch + ' ' + f, 'گلیف خالی یا .notdef (' + g.name + ')');
      else if (f !== 'isol' && forms.isol && g.gi === forms.isol.gi) add('warn', ch + ' ' + f, 'همان گلیف منفرد استفاده می‌شود؛ شکل «' + f + '» جدا ندارد (' + g.name + ')');
    });
  });
  /* لام‌الف */
  [['لا', 'لام‌الف'], ['لآ', 'لام‌الف‌مد'], ['لأ', 'لام‌الف‌همزه‌بالا'], ['لإ', 'لام‌الف‌همزه‌پایین']].forEach(function (p) { var r = S.run(font, p[0], {}); if (r.glyphs.filter(function (g) { return !g.hidden; }).length > 1) add('warn', p[1], 'لیگاچر تشکیل نمی‌شود؛ به‌صورت دو حرف جدا نمایش داده می‌شود'); });
  /* ZWNJ */
  if (gi(font, 0x200C) < 0) add('err', 'ZWNJ', 'نیم‌فاصله (U+200C) در cmap نیست'); else { var z = S.run(font, 'ب\u200Cب', {}), vis = z.glyphs.filter(function (g) { return !g.hidden; }); if (vis.length === 2 && vis[0].gi === vis[1].gi && vis[0].form === 'init') add('warn', 'ZWNJ', 'پس از نیم‌فاصله، حرف قبل متصل می‌ماند'); }
  /* ارقام و نشانه‌ها */
  [[0x660, 0x669, 'ارقام عربی'], [0x6F0, 0x6F9, 'ارقام فارسی']].forEach(function (rg) { var miss = []; for (var c = rg[0]; c <= rg[1]; c++) if (gi(font, c) < 0) miss.push(c.toString(16)); if (miss.length) add('warn', rg[2], 'گلیف مفقود: ' + miss.join(' ')); });
  [[0x60C, '،'], [0x61B, '؛'], [0x61F, '؟'], [0x66A, '٪'], [0x66B, '٫'], [0x66C, '٬'], [0x640, 'کشیده'], [0xAB, '«'], [0xBB, '»']].forEach(function (p) { if (gi(font, p[0]) < 0) add('warn', p[1], 'نشانه (U+' + p[0].toString(16).toUpperCase() + ') در cmap نیست'); });
  [[0x64E, 'فتحه'], [0x64F, 'ضمه'], [0x650, 'کسره'], [0x651, 'شدّه'], [0x652, 'سکون'], [0x64B, 'تنوین فتح'], [0x64C, 'تنوین ضم'], [0x64D, 'تنوین کسر'], [0x670, 'الف خنجری']].forEach(function (p) {
    if (gi(font, p[0]) < 0) { add('warn', p[1], 'اعراب (U+' + p[0].toString(16).toUpperCase() + ') در cmap نیست'); return; }
    var r = S.run(font, 'ب' + String.fromCodePoint(p[0]), {}), mk = r.glyphs.filter(function (g) { return g.u === p[0]; })[0]; if (mk && !mk.mark && font.extra.GPOS) add('warn', p[1], 'روی «ب» جای‌گذاری نمی‌شود (anchor یا lookup mark کم است)');
  });
  var shp = S.run(font, 'بَّ', {}); /* شدّه+فتحه */ if (shp.glyphs.filter(function (g) { return g.u === 0x651 || g.u === 0x64E; }).some(function (g) { return !g.mark; }) && font.extra.GPOS) add('info', 'شدّه+فتحه', 'ترکیب اعراب روی هم (mkmk) کامل نیست');
  if (!out.length) add('ok', '', 'همهٔ بررسی‌ها گذشت.');
  return out;
}

/* ---------- ارقام locl ---------- */
function digitsFEA(font) {
  function n(u) { var i = gi(font, u); return i >= 0 ? font.glyphs[i].name : null; }
  var plan = { FAR: [[0x664, 0x6F4], [0x665, 0x6F5], [0x666, 0x6F6]], URD: [[0x664, 0x6F4], [0x666, 0x6F6], [0x667, 0x6F7]] }, lines = ['languagesystem DFLT dflt;', 'languagesystem arab dflt;', 'feature locl {', '  script arab;'], ok = 0;
  Object.keys(plan).forEach(function (lang) { var subs = plan[lang].filter(function (p) { return n(p[0]) && n(p[1]); }); if (!subs.length) return; lines.push('  language ' + lang + ' exclude_dflt;'); subs.forEach(function (p) { lines.push('  sub ' + n(p[0]) + ' by ' + n(p[1]) + ';'); ok++; }); });
  lines.push('} locl;'); return { fea: lines.join('\n'), n: ok };
}

/* ---------- کشیده‌سازی ---------- */
function splitSegs(e, cutX) { /* e: نقاط صریح؛ خروجی: بخش‌هایی که هر کدام کاملاً یک سمت cutX هستند */
  var n = e.length, segs = [], i = 1, cur = e[0];
  while (i <= n) { var p = e[i % n]; if (p.on) { segs.push({ p0: cur, c: null, p1: p }); cur = p; i++; } else { var q = e[(i + 1) % n]; segs.push({ p0: cur, c: p, p1: q }); cur = q; i += 2; } }
  var out = [];
  function push(s) {
    var xs = s.c ? [s.p0.x, s.c.x, s.p1.x] : [s.p0.x, s.p1.x], lo = Math.min.apply(null, xs), hi = Math.max.apply(null, xs);
    if (!(lo < cutX && hi > cutX)) { out.push(s); return; }
    var t = null;
    if (!s.c) t = (cutX - s.p0.x) / (s.p1.x - s.p0.x);
    else { var a = s.p0.x - 2 * s.c.x + s.p1.x, b = 2 * (s.c.x - s.p0.x), c0 = s.p0.x - cutX; if (Math.abs(a) < 1e-9) t = -c0 / b; else { var D = b * b - 4 * a * c0; if (D >= 0) { var r1 = (-b + Math.sqrt(D)) / (2 * a), r2 = (-b - Math.sqrt(D)) / (2 * a); [r1, r2].forEach(function (r) { if (t === null && r > 1e-6 && r < 1 - 1e-6) t = r; }); } } }
    if (t === null || t <= 1e-6 || t >= 1 - 1e-6) { out.push(s); return; }
    if (!s.c) { var m = { x: cutX, y: s.p0.y + (s.p1.y - s.p0.y) * t, on: true }; push({ p0: s.p0, c: null, p1: m }); push({ p0: m, c: null, p1: s.p1 }); return; }
    var l = function (a1, b1) { return { x: a1.x + (b1.x - a1.x) * t, y: a1.y + (b1.y - a1.y) * t }; }, p01 = l(s.p0, s.c), p12 = l(s.c, s.p1), m2 = l(p01, p12); m2.x = cutX; m2.on = true;
    push({ p0: s.p0, c: { x: p01.x, y: p01.y, on: false }, p1: m2 }); push({ p0: m2, c: { x: p12.x, y: p12.y, on: false }, p1: s.p1 });
  }
  segs.forEach(push); return out;
}
function stretchContour(c, cutX, E) {
  var e = FS.geom.normalized(c); if (!e || e.length < 3) return c.map(function (p) { return { x: p.x, y: p.y, on: p.on }; });
  if (!e[0].on) { var k = e.findIndex(function (p) { return p.on; }); if (k < 0) return c; e = e.slice(k).concat(e.slice(0, k)); }
  var segs = splitSegs(e, cutX), side = function (s) { var xs = s.c ? [s.p0.x, s.c.x, s.p1.x] : [s.p0.x, s.p1.x]; return xs.reduce(function (a, b) { return a + b; }, 0) / xs.length > cutX + 1e-6 ? 1 : 0; };
  var out = [], sh = function (p, s) { return { x: p.x + (s ? E : 0), y: p.y, on: p.on === false ? false : true }; };
  segs.forEach(function (s, i) { var sd = side(s), prev = segs[(i + segs.length - 1) % segs.length]; out.push(sh(s.p0, sd)); if (s.c) out.push(sh(s.c, sd)); if (side(segs[(i + 1) % segs.length]) !== sd) out.push(sh(s.p1, sd)); /* عبور از خط برش: دو نقطهٔ هم‌ارتفاع در دو طرف، ساقهٔ تخت می‌سازد */ });
  /* حذف تکراری‌های متوالی */ return out.filter(function (p, i, a) { var q = a[(i + a.length - 1) % a.length]; return !(p.on && q.on && p.x === q.x && p.y === q.y); });
}
function thicknessAt(polys, x, y0, y1) { var n = 48, c = 0; for (var i = 0; i < n; i++) if (FS.geo.winding(polys, x, y0 + (y1 - y0) * (i + 0.5) / n) !== 0) c++; return c / n * (y1 - y0); }
function makeKashida(font, gidx, levels, pct) {
  var g = font.glyphs[gidx], cs = FS.shape.outline(font, gidx); if (!cs.length) return null;
  var polys = cs.map(function (c) { return FS.geo.flatten(c, 4); }), bb = { y0: 1e9, y1: -1e9 }; cs.forEach(function (c) { var t = FS.gpro.tightBox(c); if (t) { bb.y0 = Math.min(bb.y0, t.y0); bb.y1 = Math.max(bb.y1, t.y1); } });
  var best = null, adv = g.adv, x;
  for (x = adv * 0.04; x < adv * 0.5; x += adv / 100) { var th = thicknessAt(polys, x, bb.y0, bb.y1); if (th > 0 && (best === null || th < best.th)) best = { x: Math.round(x), th: th }; }
  if (!best || best.th > font.upm * 0.3) return null;
  var out = [];
  for (var lv = 1; lv <= levels; lv++) { var E = Math.round(adv * pct * lv); out.push({ E: E, contours: cs.map(function (c) { return stretchContour(c, best.x, E); }), adv: adv + E }); }
  return { cutX: best.x, forms: out };
}
function applyKashida(font, opts) {
  opts = opts || {}; var levels = opts.levels || 2, pct = opts.pct || 0.3, S = FS.shape, targets = {}, tried = 0;
  LETTERS.forEach(function (ch) { var u = ch.codePointAt(0), t = S.joinType(u); if (t !== 'D') return; ['ب' + ch + 'ب', ch + 'ب'].forEach(function (txt) { var r = S.run(font, txt, {}), g = r.glyphs.filter(function (q) { return q.u === u; })[0]; if (g && g.gi > 0) targets[g.gi] = 1; }); });
  var L = FS.layout.open(font), map = {}, made = 0, skipped = [];
  Object.keys(targets).forEach(function (k) {
    var gi0 = +k, base = font.glyphs[gi0]; if (!base || base.name.indexOf('.kshd') >= 0) return; tried++;
    var kf = null; try { kf = makeKashida(font, gi0, levels, pct); } catch (e) { kf = null; } if (!kf) { skipped.push(base.name); return; }
    var names = []; kf.forms.forEach(function (f, i) { var nm = base.name + '.kshd' + (i + 1); if (font.glyphs.some(function (g) { return g.name === nm; })) return; font.glyphs.push({ name: nm, adv: f.adv, unicodes: [], contours: f.contours }); if (font.snapshot) font.snapshot.push([]); names.push(font.glyphs.length - 1); });
    if (names.length) { map[gi0] = names; made += names.length; }
  });
  if (!Object.keys(map).length) return { made: 0, tried: tried, skipped: skipped };
  var idx = FS.layout.addLookup(L.GSUB, 3, { map: map }); FS.layout.addFeature(L.GSUB, 'jalt', [idx], ['arab']); FS.layout.commit(font);
  return { made: made, tried: tried, skipped: skipped, glyphs: Object.keys(map).length };
}
FS.persian = { check: check, digitsFEA: digitsFEA, makeKashida: makeKashida, applyKashida: applyKashida, LETTERS: LETTERS };
if (typeof module !== 'undefined') module.exports = FS;

/* ================= رابط ================= */
var A = root.StudioApp; if (!A || !root.document) return;
function T(a, b) { return A.T(a, b); }
function openLab() {
  var f = A.S.font; if (!f) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return; }
  var K = FS.kit, L = K.lab('🇮🇷 Persian Toolkit', T('بررسی و ساخت ویژگی‌های فارسی', 'Persian checks and generators'), 'prs'); if (!L) return;
  function render() {
    A.flushLayout && A.flushLayout(); var R = check(f), er = R.filter(function (r) { return r.level === 'err'; }).length, wn = R.filter(function (r) { return r.level === 'warn'; }).length;
    L.body.innerHTML = '<section class="card"><b style="color:' + (er ? '#dc2626' : wn ? '#d97706' : '#16a34a') + '">' + er + ' ' + T('خطا', 'errors') + ' · ' + wn + ' ' + T('هشدار', 'warnings') + '</b>' +
      '<div class="row"><button class="b p" id="prD">🔢 ' + T('ساخت ارقام locl (FAR/URD)', 'Build locl digits (FAR/URD)') + '</button><button class="b" id="prRe">↻</button></div>' +
      '<div class="row"><label class="f">' + T('سطح کشیده', 'Levels') + '<select id="prLv"><option>1</option><option selected>2</option><option>3</option></select></label><label class="f">' + T('کشیدگی هر سطح (٪ عرض)', 'Stretch per level (% of advance)') + '<input id="prPc" type="number" value="30"></label><button class="b p" id="prK">↔ ' + T('ساخت کشیده‌ها (jalt)', 'Build kashida (jalt)') + '</button></div><div id="prO" class="muted"></div></section>' +
      '<section class="card">' + R.map(function (r) { var c = r.level === 'err' ? '#dc2626' : r.level === 'warn' ? '#d97706' : r.level === 'ok' ? '#16a34a' : '#2563eb'; return '<div class="row" style="padding:3px 0;border-bottom:1px solid var(--line)"><b style="color:' + c + '">' + (r.level === 'err' ? '✗' : r.level === 'warn' ? '⚠' : r.level === 'ok' ? '✓' : 'ℹ') + '</b><b dir="auto" style="min-width:64px">' + esc(r.key) + '</b><span class="grow">' + esc(r.msg) + '</span></div>'; }).join('') + '</section>';
    L.body.querySelector('#prRe').onclick = render;
    L.body.querySelector('#prD').onclick = function () { var d = digitsFEA(f); if (!d.n) { L.body.querySelector('#prO').textContent = T('گلیف‌های ۰۶۶۴–۰۶۶۷ و ۰۶F۴–۰۶F۷ هر دو لازم‌اند.', 'Need glyphs U+0664–0667 and U+06F4–06F7.'); return; } var lay = FS.layout.open(f), r = FS.fea.compile(f, lay, d.fea, {}); if (r.errors.length) { L.body.querySelector('#prO').textContent = r.errors.join(' | '); return; } FS.layout.commit(f); A.S.ttf = null; A.S.dirty = true; L.body.querySelector('#prO').textContent = '✔ ' + d.n + ' ' + T('جایگزینی locl ساخته شد', 'locl substitutions built'); };
    L.body.querySelector('#prK').onclick = function () { var r = applyKashida(f, { levels: +L.body.querySelector('#prLv').value, pct: (+L.body.querySelector('#prPc').value || 30) / 100 }); A.S.ttf = null; A.S.dirty = true; L.body.querySelector('#prO').textContent = r.made ? '✔ ' + r.made + ' ' + T('گلیف کشیده برای', 'kashida glyphs for') + ' ' + r.glyphs + ' ' + T('گلیف ساخته شد', 'glyphs') + (r.skipped.length ? ' · ' + T('رد شد: ', 'skipped: ') + r.skipped.slice(0, 6).join(' ') : '') : T('گلیف مناسبی برای کشیدن پیدا نشد.', 'No suitable glyphs found.'); };
  }
  render();
}
var old = A.afterTools;
A.afterTools = function (m) { if (old) old(m); var d = document.createElement('details'); d.innerHTML = '<summary>🇮🇷 Persian Toolkit</summary><button class="b p" id="prOpen">🇮🇷 Persian Toolkit</button>'; m.appendChild(d); d.querySelector('#prOpen').onclick = openLab; };
root.StudioPersian = { open: openLab };
})(typeof window !== 'undefined' ? window : globalThis);
