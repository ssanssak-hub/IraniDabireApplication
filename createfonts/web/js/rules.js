/* Font Rules + Inspector 2.9.0
   FS.rules.check(font) → [{id, level:'err'|'warn'|'info', msg, fix?}]  — قواعد شبیه fontbakery/OTS برای فونت فارسی و لاتین
   FS.inspect.decode(tag, bytes, font) → HTML خوانا از جدول‌های sfnt */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
function esc(s) { return String(s).replace(/[&<>]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;' }[c]; }); }

/* ---------- ابزارک‌ها ---------- */
function gname(font, i) { return font.glyphs[i] ? font.glyphs[i].name : '#' + i; }
function bboxAll(font) {
  var b = { x0: 1e9, y0: 1e9, x1: -1e9, y1: -1e9, gy1: '', gy0: '' };
  font.glyphs.forEach(function (g, gi) {
    var cs = FS.shape && FS.shape.outline ? FS.shape.outline(font, gi) : (g.contours || []);
    cs.forEach(function (c) { var t = FS.gpro && FS.gpro.tightBox ? FS.gpro.tightBox(c) : null; if (!t) { c.forEach(function (p) { if (p.y > b.y1) { b.y1 = p.y; b.gy1 = g.name; } if (p.y < b.y0) { b.y0 = p.y; b.gy0 = g.name; } if (p.x > b.x1) b.x1 = p.x; if (p.x < b.x0) b.x0 = p.x; }); return; }
      if (t.y1 > b.y1) { b.y1 = t.y1; b.gy1 = g.name; } if (t.y0 < b.y0) { b.y0 = t.y0; b.gy0 = g.name; } if (t.x1 > b.x1) b.x1 = t.x1; if (t.x0 < b.x0) b.x0 = t.x0; });
  });
  return b;
}
function nameOf(font, nid) { var r = font.names.filter(function (n) { return n.nid === nid && n.pid === 3 && n.lid === 0x409; })[0] || font.names.filter(function (n) { return n.nid === nid; })[0]; return r ? r.str : ''; }
function setName(font, nid, str) { var r = font.names.filter(function (n) { return n.nid === nid && n.pid === 3 && n.lid === 0x409; })[0]; if (r) r.str = str; else font.names.push({ pid: 3, eid: 1, lid: 0x409, nid: nid, str: str }); }
function gbyUni(font, u) { for (var i = 0; i < font.glyphs.length; i++) if ((font.glyphs[i].unicodes || []).indexOf(u) >= 0) return i; return -1; }
function hasArabic(font) { return font.glyphs.some(function (g) { return (g.unicodes || []).some(function (u) { return (u >= 0x600 && u <= 0x6FF) || (u >= 0x750 && u <= 0x77F); }); }); }
var STYLE_W = { thin: 100, hairline: 100, extralight: 200, ultralight: 200, light: 300, regular: 400, normal: 400, book: 400, medium: 500, semibold: 600, demibold: 600, bold: 700, extrabold: 800, ultrabold: 800, black: 900, heavy: 900 };

function check(font) {
  var R = [], upm = font.upm, os = font.os2, hh = font.hhea;
  function add(id, level, msg, fix) { R.push({ id: id, level: level, msg: msg, fix: fix || null }); }
  /* head / upm */
  if (upm < 16 || upm > 16384) add('upm-range', 'err', 'unitsPerEm خارج از بازهٔ ۱۶–۱۶۳۸۴ است (' + upm + ')');
  else if (upm !== 1000 && upm !== 2048 && upm !== 1024) add('upm-common', 'info', 'unitsPerEm = ' + upm + '؛ مقادیر رایج ۱۰۰۰ یا ۲۰۴۸ هستند.');
  /* names */
  var need = { 1: 'Family', 2: 'Subfamily', 3: 'Unique ID', 4: 'Full name', 5: 'Version', 6: 'PostScript name' };
  Object.keys(need).forEach(function (k) { if (!nameOf(font, +k)) add('name-' + k, 'err', 'نام ' + k + ' (' + need[k] + ') در name تعریف نشده است.', function () { var fam = nameOf(font, 1) || 'Untitled', sub = nameOf(font, 2) || 'Regular'; var v = { 1: fam, 2: sub, 3: (nameOf(font, 5) || 'Version 1.000') + ';' + (os.vendor || 'NONE') + ';' + fam.replace(/\s/g, '') + '-' + sub, 4: sub === 'Regular' ? fam : fam + ' ' + sub, 5: 'Version 1.000', 6: (fam + '-' + sub).replace(/[^A-Za-z0-9\-]/g, '') }; setName(font, +k, v[k]); }); });
  var ps = nameOf(font, 6); if (ps && (!/^[\x21-\x7E]{1,63}$/.test(ps) || /[\[\](){}<>\/%]/.test(ps))) add('name-ps', 'err', 'PostScript name («' + ps + '») فقط ASCII چاپی ≤۶۳ نویسه و بدون []{}()<>/% باشد.', function () { setName(font, 6, ps.replace(/[^A-Za-z0-9\-]/g, '').slice(0, 63) || 'Untitled-Regular'); });
  var fam = nameOf(font, 1), sub = nameOf(font, 2), full = nameOf(font, 4);
  if (fam && full && full.indexOf(fam) < 0) add('name-full', 'warn', 'نام کامل (4) باید شامل نام خانواده (1) باشد.');
  if (!nameOf(font, 0)) add('name-copyright', 'warn', 'حق نشر (nameID 0) خالی است.');
  if (!nameOf(font, 13)) add('name-license', 'warn', 'توضیح مجوز (nameID 13) خالی است.');
  var ver = nameOf(font, 5); if (ver && !/^Version \d+\.\d+/.test(ver)) add('name-version', 'warn', 'نسخه (5) باید با «Version X.Y» شروع شود.', function () { setName(font, 5, 'Version ' + (parseFloat(font.head.revision) || 1).toFixed(3)); });
  /* style / weight / macStyle */
  var styleLow = (sub || '').toLowerCase().replace(/\s/g, ''), isBold = /bold/.test(styleLow) && !/semibold|demibold/.test(styleLow), isItal = /italic|oblique/.test(styleLow);
  var key = Object.keys(STYLE_W).filter(function (k) { return styleLow.indexOf(k) >= 0; }).sort(function (a, b) { return b.length - a.length; })[0];
  if (key && Math.abs(STYLE_W[key] - os.weight) > 50 && !(key === 'regular' && isItal)) add('weight-style', 'warn', 'وزن OS/2 (' + os.weight + ') با نام سبک «' + sub + '» (' + STYLE_W[key] + ') نمی‌خواند.', function () { os.weight = STYLE_W[key]; });
  var mac = font.head.macStyle || 0, wantMac = (isBold ? 1 : 0) | (isItal ? 2 : 0);
  if (mac !== wantMac) add('macstyle', 'warn', 'head.macStyle (' + mac + ') با نام سبک (' + wantMac + ') هماهنگ نیست.', function () { font.head.macStyle = wantMac; });
  if (isItal && !font.post.italicAngle) add('italic-angle', 'warn', 'سبک ایتالیک است ولی post.italicAngle صفر است.');
  if (!isItal && font.post.italicAngle) add('italic-angle2', 'warn', 'post.italicAngle غیرصفر است ولی نام سبک ایتالیک نیست.');
  if (os.weight < 1 || os.weight > 1000) add('weight-range', 'err', 'usWeightClass باید ۱–۱۰۰۰ باشد.', function () { os.weight = Math.max(1, Math.min(1000, os.weight | 0 || 400)); });
  if (os.width < 1 || os.width > 9) add('width-range', 'err', 'usWidthClass باید ۱–۹ باشد.', function () { os.width = 5; });
  if (!/^[\x20-\x7E]{4}$/.test(os.vendor || '')) add('vendor', 'warn', 'vendor ID باید دقیقاً ۴ نویسهٔ ASCII باشد.', function () { os.vendor = ((os.vendor || 'NONE') + '    ').slice(0, 4); });
  if (os.fsType) add('fstype', 'info', 'fsType = ' + os.fsType + ' (محدودیت جاسازی). برای فونت آزاد معمولاً ۰.');
  /* vertical metrics */
  var bb = bboxAll(font);
  if (bb.y1 > -1e9) {
    if (os.winAsc < bb.y1) add('win-asc', 'err', 'usWinAscent (' + os.winAsc + ') از بالاترین نقطه (' + Math.round(bb.y1) + '، گلیف ' + bb.gy1 + ') کمتر است؛ در ویندوز بریده می‌شود.', function () { os.winAsc = Math.ceil(bb.y1); });
    if (os.winDesc < -bb.y0) add('win-desc', 'err', 'usWinDescent (' + os.winDesc + ') از پایین‌ترین نقطه (' + Math.round(-bb.y0) + '، گلیف ' + bb.gy0 + ') کمتر است؛ در ویندوز بریده می‌شود.', function () { os.winDesc = Math.ceil(-bb.y0); });
  }
  if (hh.asc !== os.typoAsc || hh.desc !== os.typoDesc || hh.gap !== os.typoGap) {
    if (!os.useTypo) add('vmetrics-mismatch', 'warn', 'مقادیر hhea و typo یکسان نیستند و USE_TYPO_METRICS خاموش است؛ ارتفاع خط در سیستم‌عامل‌ها فرق می‌کند.', function () { os.typoAsc = hh.asc; os.typoDesc = hh.desc; os.typoGap = hh.gap; });
    else add('vmetrics-typo', 'info', 'hhea و typo متفاوت‌اند ولی USE_TYPO_METRICS روشن است.');
  }
  if (hh.desc > 0) add('hhea-desc-sign', 'err', 'hhea.descender باید منفی باشد.', function () { hh.desc = -Math.abs(hh.desc); });
  var lh = (hh.asc - hh.desc + hh.gap) / upm; if (lh < 1.0 || lh > 1.9) add('line-height', 'warn', 'ارتفاع خط ' + lh.toFixed(2) + ' برابر em است؛ بازهٔ معمول ۱٫۰–۱٫۹.');
  var xg = gbyUni(font, 0x78), Hg = gbyUni(font, 0x48);
  if (!os.xHeight && xg >= 0) add('xheight', 'warn', 'sxHeight صفر است ولی «x» در فونت هست.', function () { var t = FS.shape.outline(font, xg).map(function (c) { return FS.gpro.tightBox(c); }).filter(Boolean); if (t.length) os.xHeight = Math.round(Math.max.apply(null, t.map(function (q) { return q.y1; }))); });
  if (!os.capHeight && Hg >= 0) add('capheight', 'warn', 'sCapHeight صفر است ولی «H» در فونت هست.', function () { var t = FS.shape.outline(font, Hg).map(function (c) { return FS.gpro.tightBox(c); }).filter(Boolean); if (t.length) os.capHeight = Math.round(Math.max.apply(null, t.map(function (q) { return q.y1; }))); });
  /* post */
  if (font.post.underlineThickness <= 0) add('ul-thick', 'warn', 'ضخامت زیرخط ≤ ۰ است.', function () { font.post.underlineThickness = Math.round(upm * 0.05); });
  if (font.post.underlinePosition > 0) add('ul-pos', 'warn', 'موقعیت زیرخط باید زیر خط پایه (منفی) باشد.', function () { font.post.underlinePosition = -Math.round(upm * 0.1); });
  var advs = font.glyphs.filter(function (g) { return (g.unicodes || []).length && g.adv > 0; }).map(function (g) { return g.adv; }); var mono = advs.length && advs.every(function (a) { return a === advs[0]; });
  if (!!font.post.isFixedPitch !== !!mono && advs.length > 20) add('fixedpitch', 'warn', 'post.isFixedPitch با عرض واقعی گلیف‌ها نمی‌خواند (' + (mono ? 'همه هم‌عرض‌اند' : 'هم‌عرض نیستند') + ').', function () { font.post.isFixedPitch = mono ? 1 : 0; });
  /* glyphs */
  var seen = {}, bad = [], dup = [], dupU = {}, longN = [];
  font.glyphs.forEach(function (g, i) {
    if (g.name.length > 63) longN.push(g.name); if (!/^[A-Za-z_.][A-Za-z0-9_.\-]*$/.test(g.name) && i > 0) bad.push(g.name);
    if (seen[g.name] !== undefined) dup.push(g.name); seen[g.name] = i;
    (g.unicodes || []).forEach(function (u) { if (dupU[u] !== undefined && dupU[u] !== i) dup.push('U+' + u.toString(16).toUpperCase()); dupU[u] = i; if (u > 0x10FFFF || (u >= 0xD800 && u <= 0xDFFF)) bad.push('U+' + u.toString(16)); });
  });
  if (font.glyphs[0] && font.glyphs[0].name !== '.notdef') add('notdef', 'err', 'گلیف شمارهٔ ۰ باید .notdef باشد (اکنون «' + font.glyphs[0].name + '»).');
  if (font.glyphs[0] && !(font.glyphs[0].contours || []).length && !(font.glyphs[0].comp)) add('notdef-empty', 'warn', '.notdef خالی است؛ بهتر است کادر یا علامت قابل‌دیدن داشته باشد.');
  if (dup.length) add('dups', 'err', 'نام یا یونیکد تکراری: ' + dup.slice(0, 6).join(', ') + (dup.length > 6 ? ' …' : ''));
  if (bad.length) add('badnames', 'warn', 'نام یا یونیکد نامعتبر: ' + bad.slice(0, 6).join(', ') + (bad.length > 6 ? ' …' : ''));
  if (longN.length) add('longnames', 'err', 'نام گلیف بیش از ۶۳ نویسه: ' + longN.slice(0, 3).join(', '));
  var sp = gbyUni(font, 0x20), nb = gbyUni(font, 0xA0);
  if (sp < 0) add('space', 'err', 'گلیف فاصله (U+0020) وجود ندارد.');
  else if (nb < 0) add('nbspace', 'warn', 'U+00A0 (فاصلهٔ ناشکن) تعریف نشده است.', function () { if (!font.glyphs[sp].unicodes.indexOf) return; font.glyphs[sp].unicodes.push(0xA0); });
  else if (font.glyphs[sp].adv !== font.glyphs[nb].adv) add('nbspace-w', 'warn', 'عرض U+00A0 با فاصله یکی نیست.', function () { font.glyphs[nb].adv = font.glyphs[sp].adv; });
  var small = 0, huge = 0, open = [], neg = [];
  font.glyphs.forEach(function (g) { (g.contours || []).forEach(function (c) { if (c.length < 3) open.push(g.name); c.forEach(function (p) { if (Math.abs(p.x) > upm * 4 || Math.abs(p.y) > upm * 4) huge++; }); }); if (g.adv < 0) neg.push(g.name); });
  if (open.length) add('degenerate', 'err', 'کانتور با کمتر از ۳ نقطه: ' + open.filter(function (v, i, a) { return a.indexOf(v) === i; }).slice(0, 5).join(', '));
  if (huge) add('huge-coords', 'warn', huge + ' نقطه خیلی دور از em قرار دارد (>۴ برابر).');
  if (neg.length) add('neg-adv', 'err', 'advance منفی: ' + neg.slice(0, 5).join(', '));
  /* فارسی / عربی */
  if (hasArabic(font)) {
    [[0x200C, 'ZWNJ (نیم‌فاصله)'], [0x200D, 'ZWJ'], [0x640, 'کشیده (tatweel)'], [0x25CC, 'دایرهٔ نقطه‌چین (برای نمایش اعراب)']].forEach(function (q) { if (gbyUni(font, q[0]) < 0) add('ar-' + q[0].toString(16), q[0] === 0x200C ? 'err' : 'warn', 'فونت عربی/فارسی است ولی ' + q[1] + ' (U+' + q[0].toString(16).toUpperCase() + ') ندارد.'); });
    var gs = null; try { gs = font.extra.GSUB ? FS.otl.parse(font.extra.GSUB, 'GSUB') : null; } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('rules.js', e); }
    if (!gs) add('ar-gsub', 'err', 'فونت عربی/فارسی بدون GSUB است؛ حروف متصل نمی‌شوند.');
    else { var tags = {}; gs.features.forEach(function (f) { tags[f.tag] = 1; }); ['init', 'medi', 'fina', 'isol'].forEach(function (t) { if (!tags[t]) add('ar-feat-' + t, 'err', 'ویژگی GSUB «' + t + '» وجود ندارد.'); }); if (!tags.rlig && !tags.liga) add('ar-lam-alef', 'warn', 'ویژگی rlig/liga برای لام‌الف وجود ندارد.'); if (!gs.scripts.some(function (s) { return s.tag === 'arab'; })) add('ar-script', 'warn', 'اسکریپت arab در GSUB تعریف نشده است.'); }
    if (!font.extra.GPOS) add('ar-gpos', 'warn', 'بدون GPOS؛ اعراب (فتحه، کسره، …) جای‌گذاری نمی‌شوند.');
    if (!font.extra.GDEF) add('ar-gdef', 'warn', 'بدون GDEF؛ کلاس‌های base/mark تعریف نشده‌اند.');
  }
  if (!font.extra.gasp) add('gasp', 'info', 'جدول gasp ندارد؛ برای رندر بهتر در ویندوز مفید است (Auto Hinting آن را می‌سازد).');
  if (!R.length) add('ok', 'info', 'هیچ مشکلی پیدا نشد.');
  return R;
}
function fixAll(font, results) { var n = 0; (results || check(font)).forEach(function (r) { if (r.fix) { try { r.fix(); n++; } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('rules.js', e); } } }); return n; }
FS.rules = { check: check, fixAll: fixAll, bboxAll: bboxAll };

/* ================= Inspector: دیکود جدول‌ها ================= */
function u16(d, o) { return d.getUint16(o); } function i16(d, o) { return d.getInt16(o); } function u32(d, o) { return d.getUint32(o); }
function tag4(d, o) { return String.fromCharCode(d.getUint8(o), d.getUint8(o + 1), d.getUint8(o + 2), d.getUint8(o + 3)); }
function kv(rows) { return '<table class="insT" dir="ltr">' + rows.map(function (r) { return '<tr><td><b>' + esc(r[0]) + '</b></td><td>' + esc(r[1]) + '</td></tr>'; }).join('') + '</table>'; }
function fx(d, o) { return (d.getInt32(o) / 65536).toFixed(3); }
function decode(tag, bytes, font) {
  var d = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength), n = bytes.length;
  try {
    switch (tag) {
      case 'head': return kv([['version', fx(d, 0)], ['fontRevision', fx(d, 4)], ['flags', '0x' + u16(d, 16).toString(16)], ['unitsPerEm', u16(d, 18)], ['xMin/yMin', i16(d, 36) + ' / ' + i16(d, 38)], ['xMax/yMax', i16(d, 40) + ' / ' + i16(d, 42)], ['macStyle', u16(d, 44)], ['lowestRecPPEM', u16(d, 46)], ['indexToLocFormat', i16(d, 50)]]);
      case 'hhea': return kv([['ascender', i16(d, 4)], ['descender', i16(d, 6)], ['lineGap', i16(d, 8)], ['advanceWidthMax', u16(d, 10)], ['minLSB', i16(d, 12)], ['minRSB', i16(d, 14)], ['xMaxExtent', i16(d, 16)], ['caretSlopeRise/Run', i16(d, 18) + ' / ' + i16(d, 20)], ['numberOfHMetrics', u16(d, 34)]]);
      case 'maxp': return kv([['version', '0x' + u32(d, 0).toString(16)], ['numGlyphs', u16(d, 4)]].concat(n >= 32 ? [['maxPoints', u16(d, 6)], ['maxContours', u16(d, 8)], ['maxCompositePoints', u16(d, 10)], ['maxZones', u16(d, 14)], ['maxStackElements', u16(d, 24)], ['maxSizeOfInstructions', u16(d, 26)], ['maxComponentElements', u16(d, 28)], ['maxComponentDepth', u16(d, 30)]] : []));
      case 'OS/2': return kv([['version', u16(d, 0)], ['xAvgCharWidth', i16(d, 2)], ['usWeightClass', u16(d, 4)], ['usWidthClass', u16(d, 6)], ['fsType', u16(d, 8)], ['panose', Array.prototype.slice.call(bytes, 32, 42).join(' ')], ['achVendID', tag4(d, 58)], ['fsSelection', '0x' + u16(d, 62).toString(16)], ['usFirst/LastCharIndex', u16(d, 64) + ' / ' + u16(d, 66)], ['sTypoAscender', i16(d, 68)], ['sTypoDescender', i16(d, 70)], ['sTypoLineGap', i16(d, 72)], ['usWinAscent', u16(d, 74)], ['usWinDescent', u16(d, 76)]].concat(u16(d, 0) >= 2 && n >= 96 ? [['sxHeight', i16(d, 86)], ['sCapHeight', i16(d, 88)]] : []));
      case 'post': return kv([['format', fx(d, 0)], ['italicAngle', fx(d, 4)], ['underlinePosition', i16(d, 8)], ['underlineThickness', i16(d, 10)], ['isFixedPitch', u32(d, 12)]]);
      case 'name': { var cnt = u16(d, 2), so = u16(d, 4), rows = []; for (var i = 0; i < cnt && i < 80; i++) { var o = 6 + i * 12, pid = u16(d, o), nid = u16(d, o + 6), len = u16(d, o + 8), off = so + u16(d, o + 10), s = ''; if (pid === 3 || pid === 0) for (var k = 0; k < len; k += 2) s += String.fromCharCode(u16(d, off + k)); else for (var k2 = 0; k2 < len; k2++) s += String.fromCharCode(bytes[off + k2]); rows.push(['id ' + nid + ' (p' + pid + ')', s.slice(0, 120)]); } return kv(rows); }
      case 'cmap': { var nt = u16(d, 2), rows2 = []; for (var j = 0; j < nt; j++) { var eo = 4 + j * 8, so2 = u32(d, eo + 4); rows2.push(['platform ' + u16(d, eo) + '/enc ' + u16(d, eo + 2), 'format ' + u16(d, so2) + ' @' + so2]); } return kv(rows2); }
      case 'GSUB': case 'GPOS': { var m = FS.otl.parse(bytes, tag), rows3 = []; m.scripts.forEach(function (s) { var langs = s.langs.map(function (l) { return l.tag.trim(); }); var ls = s.def ? s.def.feats.map(function (fi) { return m.features[fi].tag; }) : []; rows3.push([s.tag, (langs.length ? 'langs: ' + langs.join(',') + ' | ' : '') + 'dflt: ' + ls.join(' ')]); }); var types = {}; m.lookups.forEach(function (L) { types[L.type] = (types[L.type] || 0) + 1; }); rows3.push(['lookups', m.lookups.length + ' (' + Object.keys(types).map(function (t) { return 'type' + t + '×' + types[t]; }).join(', ') + ')']); rows3.push(['features', m.features.length]); return kv(rows3); }
      case 'GDEF': { var g = FS.otl.parseGDEF(bytes), cc = [0, 0, 0, 0, 0]; if (g && g.glyphClass) Object.keys(g.glyphClass).forEach(function (k) { cc[g.glyphClass[k]]++; }); return kv([['base glyphs', cc[1]], ['ligatures', cc[2]], ['marks', cc[3]], ['components', cc[4]], ['markSets', g && g.markSets ? g.markSets.length : 0], ['ligature carets', g && g.lig ? g.lig.cov.length : 0]]); }
      case 'fvar': { var ac = u16(d, 8), ao = u16(d, 4), ar = u16(d, 10), rows4 = []; for (var a = 0; a < ac; a++) { var q = ao + a * ar; rows4.push([tag4(d, q), fx(d, q + 4) + ' / ' + fx(d, q + 8) + ' / ' + fx(d, q + 12) + ' (min/def/max)']); } rows4.push(['instances', u16(d, 12)]); return kv(rows4); }
      case 'gasp': { var gc = u16(d, 2), rows5 = []; for (var x = 0; x < gc; x++) rows5.push(['≤ ' + u16(d, 4 + x * 4) + ' ppem', 'flags 0x' + u16(d, 6 + x * 4).toString(16)]); return kv(rows5); }
      case 'cvt ': { var vals = []; for (var c = 0; c < n / 2; c++) vals.push(i16(d, c * 2)); return '<div dir="ltr" style="font-size:12px">' + vals.map(function (v, i) { return i + ':' + v; }).join('  ') + '</div>'; }
      case 'hmtx': return kv([['bytes', n], ['≈ glyphs', Math.round(n / 4)]]);
      case 'glyf': case 'loca': case 'CFF ': return kv([['bytes', n]]);
      default: return kv([['bytes', n]]);
    }
  } catch (e) { return '<div class="muted">decode: ' + esc(e.message) + '</div>'; }
}
FS.inspect = { decode: decode };

/* ================= رابط: آزمایشگاه Font Rules ================= */
var A = root.StudioApp; if (!A || !root.document) return;
function T(a, b) { return A.T(a, b); }
function openRules() {
  var f = A.S.font; if (!f) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return; }
  var K = FS.kit, L = K.lab('📋 Font Rules', T('بررسی سلامت فونت', 'Font health rules'), 'rls'); if (!L) return;
  function render() {
    A.flushLayout && A.flushLayout(); var R = check(f), er = R.filter(function (r) { return r.level === 'err'; }).length, wn = R.filter(function (r) { return r.level === 'warn'; }).length, fixable = R.filter(function (r) { return r.fix; }).length;
    L.body.innerHTML = '<section class="card"><b style="color:' + (er ? '#dc2626' : wn ? '#d97706' : '#16a34a') + '">' + er + ' ' + T('خطا', 'errors') + ' · ' + wn + ' ' + T('هشدار', 'warnings') + '</b><div class="row"><button class="b p" id="rlFix"' + (fixable ? '' : ' disabled') + '>🛠️ ' + T('اصلاح خودکار موارد ایمن', 'Fix safe issues') + ' (' + fixable + ')</button><button class="b" id="rlRe">↻ ' + T('بررسی دوباره', 'Re-check') + '</button></div></section>' +
      '<section class="card">' + R.map(function (r, i) { var c = r.level === 'err' ? '#dc2626' : r.level === 'warn' ? '#d97706' : '#2563eb', ic = r.level === 'err' ? '✗' : r.level === 'warn' ? '⚠' : 'ℹ'; return '<div class="row" style="padding:4px 0;border-bottom:1px solid var(--line)"><b style="color:' + c + '">' + ic + '</b><span class="grow">' + esc(r.msg) + '</span>' + (r.fix ? '<button class="b" data-fx="' + i + '">' + T('اصلاح', 'Fix') + '</button>' : '') + '</div>'; }).join('') + '</section>';
    L.body.querySelector('#rlRe').onclick = render;
    L.body.querySelector('#rlFix').onclick = function () { var n = fixAll(f, R); A.S.dirty = true; A.S.ttf = null; A.toast(T('اصلاح شد: ', 'Fixed: ') + n); render(); };
    L.body.querySelectorAll('[data-fx]').forEach(function (b) { b.onclick = function () { try { R[+b.dataset.fx].fix(); A.S.dirty = true; A.S.ttf = null; } catch (e) { A.toast(e.message); } render(); }; });
  }
  render();
}
var old = A.afterTools;
A.afterTools = function (m) { if (old) old(m); var d = document.createElement('details'); d.innerHTML = '<summary>📋 Font Rules</summary><button class="b p" id="rlOpen">📋 Font Rules</button>'; m.appendChild(d); d.querySelector('#rlOpen').onclick = openRules; };
root.StudioRules = { open: openRules };
})(typeof window !== 'undefined' ? window : globalThis);
