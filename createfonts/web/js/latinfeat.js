/* Latin Feature Wizard 2.9.0 — small caps، کسرها، بالانویس/زیرنویس، ارقام جدولی/تناسبی */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
function gi(font, u) { for (var i = 0; i < font.glyphs.length; i++) if ((font.glyphs[i].unicodes || []).indexOf(u) >= 0) return i; return -1; }
function byName(font) { var m = {}; font.glyphs.forEach(function (g, i) { m[g.name] = i; }); return m; }
function xform(cs, sx, sy, dx, dy) { return cs.map(function (c) { return c.map(function (p) { return { x: Math.round(p.x * sx + dx), y: Math.round(p.y * sy + dy), on: p.on }; }); }); }
function addGlyph(font, name, adv, contours) { var ex = byName(font)[name]; if (ex !== undefined) { font.glyphs[ex].adv = adv; font.glyphs[ex].contours = contours; font.glyphs[ex].comp = null; return ex; } font.glyphs.push({ name: name, adv: adv, unicodes: [], contours: contours }); if (font.snapshot) font.snapshot.push([]); return font.glyphs.length - 1; }
function metrics(font) { var H = gi(font, 0x48), x = gi(font, 0x78), cap = 0, xh = 0; function top(g) { var t = 0; FS.shape.outline(font, g).forEach(function (c) { var b = FS.gpro.tightBox(c); if (b && b.y1 > t) t = b.y1; }); return t; } if (H >= 0) cap = top(H); if (x >= 0) xh = top(x); return { cap: cap || Math.round(font.upm * 0.7), xh: xh || Math.round(font.upm * 0.5) }; }
var DIG = ['zero', 'one', 'two', 'three', 'four', 'five', 'six', 'seven', 'eight', 'nine'];
function digitGlyph(font, d) { return gi(font, 0x30 + d); }
function nm(font, g) { return font.glyphs[g].name; }

function build(font, o) {
  o = o || {}; var out = { glyphs: 0, features: [], warnings: [] }, M = metrics(font), fea = ['languagesystem DFLT dflt;', 'languagesystem latn dflt;'], upm = font.upm;
  function made(n) { out.glyphs += n; }
  /* ---- small caps ---- */
  if (o.smcp) {
    var sc = (o.scPct || 82) / 100, wc = o.scWidth || 1.04, sub = [], sub2 = [];
    for (var c = 0; c < 26; c++) { var lo = gi(font, 0x61 + c), up = gi(font, 0x41 + c); if (up < 0) continue; var cs = FS.shape.outline(font, up); if (!cs.length) continue; var nmz = String.fromCharCode(0x61 + c) + '.sc', ng = addGlyph(font, nmz, Math.round(font.glyphs[up].adv * sc * wc), xform(cs, sc * wc, sc, Math.round(font.glyphs[up].adv * sc * (wc - 1) / 2), 0)); made(1); if (lo >= 0) sub.push('  sub ' + nm(font, lo) + ' by ' + nmz + ';'); sub2.push('  sub ' + nm(font, up) + ' by ' + nmz + ';'); }
    if (sub.length) { fea.push('feature smcp {'); fea = fea.concat(sub); fea.push('} smcp;'); fea.push('feature c2sc {'); fea = fea.concat(sub2); fea.push('} c2sc;'); out.features.push('smcp', 'c2sc'); }
    else out.warnings.push('small caps: حروف بزرگ لاتین پیدا نشد');
  }
  /* ---- figures: numr dnom sups subs sinf ---- */
  var dig = []; for (var d = 0; d < 10; d++) dig.push(digitGlyph(font, d));
  if ((o.frac || o.sups || o.subs) && dig.some(function (g) { return g < 0; })) { out.warnings.push('ارقام ۰–۹ لاتین کامل نیستند؛ کسر و بالانویس ساخته نشد'); o.frac = o.sups = o.subs = false; }
  var P = (o.figPct || 60) / 100;
  function figs(suffix, dy) { dig.forEach(function (g, d) { var cs = FS.shape.outline(font, g); addGlyph(font, DIG[d] + '.' + suffix, Math.round(font.glyphs[g].adv * P), xform(cs, P, P, 0, Math.round(dy))); made(1); }); }
  function figRule(suffix) { return dig.map(function (g, d) { return '  sub ' + nm(font, g) + ' by ' + DIG[d] + '.' + suffix + ';'; }); }
  if (o.frac) {
    figs('numr', M.cap - M.cap * P); figs('dnom', 0);
    var slash = gi(font, 0x2F), fr = gi(font, 0x2044), sl = (fr >= 0 ? '[' + nm(font, gi(font, 0x2F)) + ' ' + nm(font, fr) + ']' : nm(font, slash));
    var all = '[' + dig.map(function (g) { return nm(font, g); }).join(' ') + ']';
    fea.push('lookup FR_NUMR {'); fea = fea.concat(figRule('numr')); fea.push('} FR_NUMR;'); fea.push('lookup FR_DNOM {'); fea = fea.concat(figRule('dnom')); fea.push('} FR_DNOM;');
    fea.push('feature frac {');
    for (var n = 4; n >= 1; n--) { var m1 = []; for (var i = 0; i < n; i++) m1.push(all + "' lookup FR_NUMR"); fea.push('  sub ' + m1.join(' ') + ' ' + sl + ';'); }
    for (var n2 = 4; n2 >= 1; n2--) { var m2 = []; for (var j = 0; j < n2; j++) m2.push(all + "' lookup FR_DNOM"); fea.push('  sub ' + sl + ' ' + m2.join(' ') + ';'); }
    fea.push('} frac;');
    fea.push('feature numr {'); fea = fea.concat(figRule('numr')); fea.push('} numr;'); fea.push('feature dnom {'); fea = fea.concat(figRule('dnom')); fea.push('} dnom;'); out.features.push('frac', 'numr', 'dnom');
  }
  if (o.sups) { figs('sups', M.cap - M.cap * P + M.cap * 0.02); fea.push('feature sups {'); fea = fea.concat(figRule('sups')); fea.push('} sups;'); out.features.push('sups'); }
  if (o.subs) { figs('subs', -upm * 0.1); fea.push('feature subs {'); fea = fea.concat(figRule('subs')); fea.push('} subs;'); fea.push('feature sinf {'); fea = fea.concat(figRule('subs')); fea.push('} sinf;'); out.features.push('subs', 'sinf'); }
  /* ---- tnum / pnum ---- */
  if ((o.tnum || o.pnum) && !dig.some(function (g) { return g < 0; })) {
    var maxA = Math.max.apply(null, dig.map(function (g) { return font.glyphs[g].adv; })), sb = o.pSB || Math.round(upm * 0.04);
    if (o.tnum) { dig.forEach(function (g, d) { var cs = FS.shape.outline(font, g), b = cs.map(FS.gpro.tightBox).filter(Boolean), x0 = Math.min.apply(null, b.map(function (q) { return q.x0; })), x1 = Math.max.apply(null, b.map(function (q) { return q.x1; })); addGlyph(font, DIG[d] + '.tf', maxA, xform(cs, 1, 1, Math.round((maxA - (x1 - x0)) / 2 - x0), 0)); made(1); }); fea.push('feature tnum {'); fea = fea.concat(figRule('tf')); fea.push('} tnum;'); out.features.push('tnum'); }
    if (o.pnum) { dig.forEach(function (g, d) { var cs = FS.shape.outline(font, g), b = cs.map(FS.gpro.tightBox).filter(Boolean), x0 = Math.min.apply(null, b.map(function (q) { return q.x0; })), x1 = Math.max.apply(null, b.map(function (q) { return q.x1; })); addGlyph(font, DIG[d] + '.pf', Math.round(x1 - x0 + 2 * sb), xform(cs, 1, 1, Math.round(sb - x0), 0)); made(1); }); fea.push('feature pnum {'); fea = fea.concat(figRule('pf')); fea.push('} pnum;'); out.features.push('pnum'); }
  }
  out.fea = fea.join('\n');
  if (out.features.length) { var lay = FS.layout.open(font), r = FS.fea.compile(font, lay, out.fea, {}); if (r.errors.length) { out.errors = r.errors; return out; } FS.layout.commit(font); out.stats = r.stats; }
  return out;
}
FS.latfeat = { build: build, metrics: metrics };
if (typeof module !== 'undefined') module.exports = FS;

/* ================= رابط ================= */
var A = root.StudioApp; if (!A || !root.document) return;
function T(a, b) { return A.T(a, b); }
function openLab() {
  var f = A.S.font; if (!f) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return; }
  var K = FS.kit, L = K.lab('🔡 Latin Features', T('ویزارد ویژگی‌های لاتین', 'Latin OpenType feature wizard'), 'lfw'); if (!L) return;
  L.body.innerHTML = '<section class="card"><div class="muted">' + T('گلیف‌های لازم از روی حروف و ارقام موجود ساخته می‌شود (تغییر مقیاس و جابه‌جایی)؛ بعد می‌توانید هر کدام را در ویرایشگر دقیق‌تر کنید.', 'Required glyphs are derived by scaling/shifting existing letters and digits; refine each afterwards in the editor.') + '</div>' +
    '<label class="chk"><input type="checkbox" id="lfS" checked> small caps (smcp, c2sc)</label><div class="row"><label class="f">' + T('اندازه (٪)', 'Size %') + '<input id="lfSp" type="number" value="82"></label></div>' +
    '<label class="chk"><input type="checkbox" id="lfF" checked> ' + T('کسرها (frac, numr, dnom)', 'Fractions (frac, numr, dnom)') + '</label><label class="chk"><input type="checkbox" id="lfU"> ' + T('بالانویس (sups)', 'Superscripts (sups)') + '</label><label class="chk"><input type="checkbox" id="lfB"> ' + T('زیرنویس (subs, sinf)', 'Subscripts (subs, sinf)') + '</label>' +
    '<div class="row"><label class="f">' + T('اندازهٔ ارقام کوچک (٪)', 'Small figures %') + '<input id="lfFp" type="number" value="60"></label></div>' +
    '<label class="chk"><input type="checkbox" id="lfT"> ' + T('ارقام جدولی (tnum)', 'Tabular figures (tnum)') + '</label><label class="chk"><input type="checkbox" id="lfP"> ' + T('ارقام تناسبی (pnum)', 'Proportional figures (pnum)') + '</label>' +
    '<div class="row"><button class="b p" id="lfGo">⚙ ' + T('ساخت', 'Build') + '</button></div><div id="lfO" class="muted"></div></section>';
  var $ = function (id) { return L.body.querySelector('#' + id); };
  $('lfGo').onclick = function () {
    A.flushLayout && A.flushLayout(); var r = build(f, { smcp: $('lfS').checked, scPct: +$('lfSp').value, frac: $('lfF').checked, sups: $('lfU').checked, subs: $('lfB').checked, figPct: +$('lfFp').value, tnum: $('lfT').checked, pnum: $('lfP').checked });
    A.S.ttf = null; A.S.dirty = true; $('lfO').innerHTML = r.errors ? '<b style="color:#c33">' + r.errors.join('<br>') + '</b>' : '✔ ' + r.glyphs + ' ' + T('گلیف', 'glyphs') + ' · ' + r.features.join(' ') + (r.warnings.length ? '<br>' + r.warnings.join('<br>') : '');
  };
}
var old = A.afterTools;
A.afterTools = function (m) { if (old) old(m); var d = document.createElement('details'); d.innerHTML = '<summary>🔡 Latin Features</summary><button class="b p" id="lfOpen">🔡 Latin Features</button>'; m.appendChild(d); d.querySelector('#lfOpen').onclick = openLab; };
root.StudioLatFeat = { open: openLab };
})(typeof window !== 'undefined' ? window : globalThis);
