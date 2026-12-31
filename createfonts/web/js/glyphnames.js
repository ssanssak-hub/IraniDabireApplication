/* نام گلیف‌ها: برچسب فهرست (کد / نام یونیکد / نام گلیف) و تغییر نام امن */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
function hex(u) { var h = u.toString(16).toUpperCase(); while (h.length < 4) h = '0' + h; return h; }

/* نام رسمی یونیکد؛ برای شکل‌هایی مثل uni0628.init از حرف پایه + پسوند. '' یعنی ندارد */
function unicodeName(g) {
  if (!FS.uni) return '';
  if (g.unicodes && g.unicodes.length) return FS.uni.name(g.unicodes[0]);
  var m = /^u(?:ni)?([0-9A-F]{4,6})(\..+)?$/.exec(g.name || ''), n = m ? FS.uni.name(parseInt(m[1], 16)) : '';
  return n ? n + (m[2] || '') : '';
}
function label(g, mode) {
  if (mode === 'name') return g.name;
  if (mode === 'uni') return unicodeName(g) || g.name;
  return g.unicodes.length ? 'U+' + hex(g.unicodes[0]) : g.name;
}
/* نام پیشنهادی از روی یونیکد: arabic_letter_beh */
function suggest(g) {
  var n = unicodeName(g).toLowerCase().replace(/[^a-z0-9.]+/g, '_').replace(/^_+|_+$/g, '').slice(0, 63);
  return /^[a-z]/.test(n) ? n : '';
}
/* '' یعنی نام معتبر است. قواعد PostScript / Adobe Glyph List */
function check(font, gi, name) {
  if (name !== '.notdef' && !/^[A-Za-z_][A-Za-z0-9._]{0,62}$/.test(name)) return 'invalid';
  return font.glyphs.some(function (g, i) { return i !== gi && g.name === name; }) ? 'duplicate' : '';
}
/* ارجاع‌هایی که با نام کار می‌کنند (composite و فونت رنگی)؛ GSUB/GPOS با اندیس‌اند */
function renameRefs(font, from, to) {
  if (from === to) return;
  delete font._shp; /* کش شکل‌دهنده نام اجزا را نگه می‌دارد */
  font.glyphs.forEach(function (g) { if (g.comp && g.comp.parts) g.comp.parts.forEach(function (p) { if (p.n === from) p.n = to; }); });
  var d = font.colorDefs; if (!d) return;
  function move(o) { if (o && Object.prototype.hasOwnProperty.call(o, from)) { o[to] = o[from]; delete o[from]; } }
  function walk(n) {
    if (!n || typeof n !== 'object') return;
    if (n.glyph === from) n.glyph = to;
    Object.keys(n).forEach(function (k) { walk(n[k]); });
  }
  Object.keys(d.glyphs || {}).forEach(function (k) { (d.glyphs[k] || []).forEach(function (l) { if (l[0] === from) l[0] = to; }); });
  walk(d.v1);
  move(d.glyphs); move(d.v1);
}

FS.names = { unicodeName: unicodeName, label: label, suggest: suggest, check: check, renameRefs: renameRefs };
})(typeof window !== 'undefined' ? window : globalThis);
