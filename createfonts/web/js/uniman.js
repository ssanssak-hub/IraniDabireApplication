/* Unicode Manager 2.9.0 — بلوک‌ها، نام و دستهٔ نویسه‌ها، پوشش فونت و افزودن گلیف‌های مفقود */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {}, U = FS.unidata; if (!U) return;
function b36(s) { return parseInt(s, 36); }
var NAMES = null, GC = null;
function init() {
  if (NAMES) return; NAMES = {}; GC = [];
  U.names.split(';').forEach(function (e) { var i = e.indexOf(':'), cp = b36(e.slice(0, i)); NAMES[cp] = e.slice(i + 1).split('.').map(function (w) { return U.words[b36(w)]; }).join(' '); });
  U.gc.split(';').forEach(function (e) { var p = e.split(','), a = b36(p[0]); GC.push([a, a + b36(p[1]), b36(p[2])]); });
}
function name(cp) { init(); if (NAMES[cp]) return NAMES[cp]; if (cp >= 0xE000 && cp <= 0xF8FF) return 'PRIVATE USE ' + cp.toString(16).toUpperCase(); return ''; }
function category(cp) { init(); if (cp > 0xFFFF) return null; var lo = 0, hi = GC.length - 1; while (lo <= hi) { var m = (lo + hi) >> 1, r = GC[m]; if (cp < r[0]) hi = m - 1; else if (cp > r[1]) lo = m + 1; else return U.cats[r[2]]; } return null; }
function blockOf(cp) { for (var i = 0; i < U.blocks.length; i++) if (cp >= U.blocks[i][0] && cp <= U.blocks[i][1]) return U.blocks[i]; return null; }
function assignedIn(b) { var out = []; init(); for (var c = b[0]; c <= b[1]; c++) { var k = category(c); if (k === null ? (NAMES[c] !== undefined || c > 0xFFFF) : k !== 'Cn') out.push(c); } return out; }
function mappedSet(font) { var m = {}; font.glyphs.forEach(function (g, i) { (g.unicodes || []).forEach(function (u) { m[u] = i; }); }); return m; }
/* پوشش هر بلوک: {block, mapped, assigned} */
function coverage(font) {
  var m = mappedSet(font), out = [];
  U.blocks.forEach(function (b) { var mapped = 0; Object.keys(m).forEach(function () { }); var c = 0; for (var u in m) { u = +u; if (u >= b[0] && u <= b[1]) c++; } if (c) out.push({ block: b, mapped: c, assigned: b[3] }); });
  return { map: m, blocks: out };
}
function search(q, limit) { init(); q = q.toUpperCase().trim(); var out = []; if (!q) return out; var hex = /^(U\+)?[0-9A-F]{2,6}$/.test(q) ? parseInt(q.replace('U+', ''), 16) : -1; if (hex >= 0 && name(hex)) out.push(hex); Object.keys(NAMES).forEach(function (k) { if (out.length < (limit || 80) && NAMES[k].indexOf(q) >= 0 && +k !== hex) out.push(+k); }); return out; }
/* افزودن گلیف‌های خالی برای کدپوینت‌های مفقود */
function addGlyphs(font, cps, opts) {
  opts = opts || {}; var m = mappedSet(font), n = 0, taken = {}; font.glyphs.forEach(function (g) { taken[g.name] = 1; });
  var spaceG = font.glyphs.filter(function (g) { return (g.unicodes || []).indexOf(0x20) >= 0; })[0], adv = opts.adv || (spaceG ? spaceG.adv : Math.round(font.upm * 0.5));
  cps.forEach(function (cp) {
    if (m[cp] !== undefined) return; var hx = cp.toString(16).toUpperCase(); while (hx.length < 4) hx = '0' + hx; var nm = 'uni' + hx; if (cp > 0xFFFF) nm = 'u' + hx;
    if (opts.naming === 'name' && name(cp)) { var c = name(cp).toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_|_$/g, '').slice(0, 50); if (/^[a-z_]/.test(c)) nm = c; }
    var base = nm, k = 1; while (taken[nm]) nm = base + '.' + (k++); taken[nm] = 1;
    var zw = (cp === 0x200B || cp === 0x200C || cp === 0x200D || cp === 0x200E || cp === 0x200F || (cp >= 0x2060 && cp <= 0x2064) || cp === 0xFEFF) ? 0 : adv;
    font.glyphs.push({ name: nm, adv: zw, unicodes: [cp], contours: [] }); if (font.snapshot) font.snapshot.push([]); n++;
  });
  return n;
}
var PERSIAN = [];
(function () { var add = function (a, b) { for (var c = a; c <= (b || a); c++) PERSIAN.push(c); };
  add(0x20); add(0xA0); add(0x21, 0x2F); add(0x30, 0x39); add(0x3A, 0x40); add(0x5B, 0x60); add(0x7B, 0x7E); add(0xAB); add(0xBB);
  add(0x600, 0x605); add(0x60C); add(0x61B); add(0x61F); add(0x621, 0x63A); add(0x640, 0x652); add(0x654, 0x655); add(0x660, 0x66D); add(0x670); add(0x67E); add(0x686); add(0x698); add(0x6A9); add(0x6AF); add(0x6BE); add(0x6C0); add(0x6C1); add(0x6CC); add(0x6D2); add(0x6F0, 0x6F9);
  add(0x200C, 0x200F); add(0x2013, 0x2014); add(0x2018, 0x2019); add(0x201C, 0x201D); add(0x2026); add(0x25CC); add(0xFEFB); add(0xFEFC); })();
FS.uni = { name: name, category: category, blockOf: blockOf, assignedIn: assignedIn, coverage: coverage, search: search, addGlyphs: addGlyphs, PERSIAN: PERSIAN, mappedSet: mappedSet };
if (typeof module !== 'undefined') module.exports = FS;

/* ================= رابط ================= */
var A = root.StudioApp; if (!A || !root.document) return;
function T(a, b) { return A.T(a, b); }
function esc(s) { return A.esc(String(s)); }
function openLab() {
  var f = A.S.font; if (!f) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return; }
  var K = FS.kit, L = K.lab('🔤 Unicode Manager', T('بلوک‌ها، نام‌ها و پوشش', 'Blocks, names and coverage'), 'unm'); if (!L) return;
  var sel = {}, filter = '';
  var PRESETS = [[T('فارسی ضروری', 'Persian essentials'), 'persian'], [T('عربی (بلوک‌ها)', 'Arabic blocks'), ['Arabic', 'Arabic Supplement', 'Arabic Extended-A', 'Arabic Presentation Forms-A', 'Arabic Presentation Forms-B']], [T('لاتین', 'Latin'), ['Basic Latin', 'Latin-1 Supplement', 'Latin Extended-A', 'Latin Extended-B', 'Latin Extended Additional']], [T('سیریلیک و یونانی', 'Cyrillic & Greek'), ['Cyrillic', 'Greek and Coptic']], [T('نشانه‌گذاری و ارز', 'Punctuation & currency'), ['General Punctuation', 'Currency Symbols', 'Superscripts and Subscripts']]];
  function render() {
    A.flushLayout && A.flushLayout(); var cov = coverage(f), covBy = {}; cov.blocks.forEach(function (c) { covBy[c.block[2]] = c; });
    var total = Object.keys(f.glyphs).length, mappedN = Object.keys(cov.map).length;
    var rows = U.blocks.filter(function (b) { return !filter || b[2].toLowerCase().indexOf(filter) >= 0; }).map(function (b) { var c = covBy[b[2]], m = c ? c.mapped : 0, pct = Math.min(100, Math.round(100 * m / b[3])); return '<label class="row" style="padding:3px 0;border-bottom:1px solid var(--line)"><input type="checkbox" data-b="' + esc(b[2]) + '"' + (sel[b[2]] ? ' checked' : '') + '><span class="grow" dir="ltr">' + esc(b[2]) + ' <small class="muted">' + b[0].toString(16).toUpperCase() + '–' + b[1].toString(16).toUpperCase() + '</small></span><span dir="ltr" style="min-width:90px;text-align:end"><small>' + m + '/' + b[3] + '</small> <span style="display:inline-block;width:46px;height:6px;background:var(--line);border-radius:3px;vertical-align:middle"><span style="display:block;width:' + pct + '%;height:6px;background:' + (pct >= 100 ? '#16a34a' : pct ? '#d97706' : '#9ca3af') + ';border-radius:3px"></span></span></span></label>'; }).join('');
    var selCps = []; Object.keys(sel).forEach(function (n) { if (!sel[n]) return; var b = U.blocks.filter(function (x) { return x[2] === n; })[0]; if (b) selCps = selCps.concat(assignedIn(b)); }); if (sel.__persian) selCps = selCps.concat(PERSIAN);
    selCps = selCps.filter(function (v, i, a) { return a.indexOf(v) === i; }); var missing = selCps.filter(function (c) { return cov.map[c] === undefined; });
    L.body.innerHTML = '<section class="card"><div class="muted">' + T('گلیف‌ها', 'Glyphs') + ': ' + total + ' · ' + T('کدپوینت‌های نگاشت‌شده', 'Mapped code points') + ': ' + mappedN + '</div>' +
      '<div class="row">' + PRESETS.map(function (p, i) { return '<button class="b" data-pre="' + i + '">' + p[0] + '</button>'; }).join('') + '<button class="b" id="unClr">✕</button></div>' +
      '<div class="muted">' + T('انتخاب‌شده', 'Selected') + ': <b>' + selCps.length + '</b> ' + T('کدپوینت', 'code points') + ' · ' + T('مفقود', 'missing') + ': <b>' + missing.length + '</b></div>' +
      '<div class="row"><label class="f">' + T('نام‌گذاری', 'Naming') + '<select id="unNm"><option value="uni">uniXXXX</option><option value="name">' + T('نام یونیکد', 'Unicode name') + '</option></select></label><button class="b p" id="unAdd"' + (missing.length ? '' : ' disabled') + '>＋ ' + T('افزودن گلیف‌های مفقود', 'Add missing glyphs') + ' (' + missing.length + ')</button><button class="b" id="unCopy"' + (missing.length ? '' : ' disabled') + '>📋 ' + T('فهرست مفقودها', 'Missing list') + '</button></div></section>' +
      '<section class="card"><input id="unQ" type="search" placeholder="' + T('🔎 جستجوی نام نویسه (مثلاً BEH، ALEF، U+0628)…', '🔎 Search character names (e.g. BEH, U+0628)…') + '" style="width:100%"><div id="unR"></div></section>' +
      '<section class="card"><input id="unF" type="search" placeholder="' + T('فیلتر بلوک‌ها…', 'Filter blocks…') + '" value="' + esc(filter) + '" style="width:100%">' + rows + '</section>';
    L.body.querySelectorAll('[data-b]').forEach(function (c) { c.onchange = function () { sel[c.dataset.b] = c.checked; render(); }; });
    L.body.querySelectorAll('[data-pre]').forEach(function (b) { b.onclick = function () { var p = PRESETS[+b.dataset.pre][1]; if (p === 'persian') sel.__persian = true; else p.forEach(function (n) { sel[n] = true; }); render(); }; });
    L.body.querySelector('#unClr').onclick = function () { sel = {}; render(); };
    L.body.querySelector('#unF').oninput = function (e) { filter = e.target.value.toLowerCase(); var pos = e.target.selectionStart; render(); var q = L.body.querySelector('#unF'); q.focus(); q.setSelectionRange(pos, pos); };
    L.body.querySelector('#unAdd').onclick = function () { var n = addGlyphs(f, missing, { naming: L.body.querySelector('#unNm').value }); A.S.ttf = null; A.S.dirty = true; A.toast(T('گلیف اضافه شد: ', 'Glyphs added: ') + n); render(); };
    L.body.querySelector('#unCopy').onclick = function () { var txt = missing.map(function (c) { return 'U+' + ('0000' + c.toString(16).toUpperCase()).slice(-4) + ' ' + name(c); }).join('\n'); try { navigator.clipboard.writeText(txt); A.toast(T('کپی شد', 'Copied')); } catch (e) { L.body.querySelector('#unR').innerHTML = '<pre dir="ltr" style="font-size:11px;max-height:200px;overflow:auto">' + esc(txt) + '</pre>'; } };
    var q = L.body.querySelector('#unQ'); q.oninput = function () { var r = search(q.value, 60); L.body.querySelector('#unR').innerHTML = r.map(function (c) { var have = cov.map[c] !== undefined; return '<div class="row" style="padding:3px 0"><b dir="ltr">U+' + ('0000' + c.toString(16).toUpperCase()).slice(-4) + '</b><span class="grow" dir="ltr">' + esc(name(c)) + ' <small class="muted">' + (category(c) || '') + '</small></span>' + (have ? '<span style="color:#16a34a">✓</span>' : '<button class="b" data-add="' + c + '">＋</button>') + '</div>'; }).join(''); L.body.querySelectorAll('[data-add]').forEach(function (b) { b.onclick = function () { addGlyphs(f, [+b.dataset.add], { naming: 'uni' }); A.S.ttf = null; A.S.dirty = true; b.outerHTML = '<span style="color:#16a34a">✓</span>'; }; }); };
  }
  render();
}
var old = A.afterTools;
A.afterTools = function (m) { if (old) old(m); var d = document.createElement('details'); d.innerHTML = '<summary>🔤 Unicode Manager</summary><button class="b p" id="unOpen">🔤 Unicode Manager</button>'; m.appendChild(d); d.querySelector('#unOpen').onclick = openLab; };
root.StudioUniman = { open: openLab };
})(typeof window !== 'undefined' ? window : globalThis);
