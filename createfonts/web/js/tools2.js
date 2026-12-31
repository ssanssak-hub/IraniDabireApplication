/* Tools 2.9.0 — Hint Inspector (دیس‌اسمبلر TrueType + CVT)، Color Glyphs (COLR/CPAL v0)، Macro، Snapshots، FeatureVariations */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
function esc(s) { return String(s).replace(/[&<>]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;' }[c]; }); }

/* ================= دیس‌اسمبلر TrueType ================= */
var OP = { 0x0A: 'SPVFS', 0x0B: 'SFVFS', 0x0C: 'GPV', 0x0D: 'GFV', 0x0E: 'SFVTPV', 0x0F: 'ISECT', 0x10: 'SRP0', 0x11: 'SRP1', 0x12: 'SRP2', 0x13: 'SZP0', 0x14: 'SZP1', 0x15: 'SZP2', 0x16: 'SZPS', 0x17: 'SLOOP', 0x18: 'RTG', 0x19: 'RTHG', 0x1A: 'SMD', 0x1B: 'ELSE', 0x1C: 'JMPR', 0x1D: 'SCVTCI', 0x1E: 'SSWCI', 0x1F: 'SSW', 0x20: 'DUP', 0x21: 'POP', 0x22: 'CLEAR', 0x23: 'SWAP', 0x24: 'DEPTH', 0x25: 'CINDEX', 0x26: 'MINDEX', 0x27: 'ALIGNPTS', 0x29: 'UTP', 0x2A: 'LOOPCALL', 0x2B: 'CALL', 0x2C: 'FDEF', 0x2D: 'ENDF', 0x38: 'SHPIX', 0x39: 'IP', 0x3C: 'ALIGNRP', 0x3D: 'RTDG', 0x40: 'NPUSHB', 0x41: 'NPUSHW', 0x42: 'WS', 0x43: 'RS', 0x44: 'WCVTP', 0x45: 'RCVT', 0x48: 'SCFS', 0x4B: 'MPPEM', 0x4C: 'MPS', 0x4D: 'FLIPON', 0x4E: 'FLIPOFF', 0x4F: 'DEBUG', 0x50: 'LT', 0x51: 'LTEQ', 0x52: 'GT', 0x53: 'GTEQ', 0x54: 'EQ', 0x55: 'NEQ', 0x56: 'ODD', 0x57: 'EVEN', 0x58: 'IF', 0x59: 'EIF', 0x5A: 'AND', 0x5B: 'OR', 0x5C: 'NOT', 0x5D: 'DELTAP1', 0x5E: 'SDB', 0x5F: 'SDS', 0x60: 'ADD', 0x61: 'SUB', 0x62: 'DIV', 0x63: 'MUL', 0x64: 'ABS', 0x65: 'NEG', 0x66: 'FLOOR', 0x67: 'CEILING', 0x70: 'WCVTF', 0x71: 'DELTAP2', 0x72: 'DELTAP3', 0x73: 'DELTAC1', 0x74: 'DELTAC2', 0x75: 'DELTAC3', 0x76: 'SROUND', 0x77: 'S45ROUND', 0x78: 'JROT', 0x79: 'JROF', 0x7A: 'ROFF', 0x7C: 'RUTG', 0x7D: 'RDTG', 0x7E: 'SANGW', 0x7F: 'AA', 0x80: 'FLIPPT', 0x81: 'FLIPRGON', 0x82: 'FLIPRGOFF', 0x85: 'SCANCTRL', 0x88: 'GETINFO', 0x89: 'IDEF', 0x8A: 'ROLL', 0x8B: 'MAX', 0x8C: 'MIN', 0x8D: 'SCANTYPE', 0x8E: 'INSTCTRL' };
var OPA = { 0x00: 'SVTCA', 0x02: 'SPVTCA', 0x04: 'SFVTCA', 0x06: 'SPVTL', 0x08: 'SFVTL', 0x2E: 'MDAP', 0x30: 'IUP', 0x32: 'SHP', 0x34: 'SHC', 0x36: 'SHZ', 0x3A: 'MSIRP', 0x3E: 'MIAP', 0x46: 'GC', 0x49: 'MD', 0x86: 'SDPVTL' };
function bits(v, n) { var s = ''; for (var i = n - 1; i >= 0; i--) s += (v >> i) & 1; return s; }
function disasm(b) {
  var out = [], i = 0;
  while (i < b.length) {
    var o = b[i], at = i++, txt;
    if (o === 0x40) { var n = b[i++]; txt = 'NPUSHB[ ] ' + Array.prototype.slice.call(b, i, i + n).join(' '); i += n; }
    else if (o === 0x41) { var n2 = b[i++], v = []; for (var k = 0; k < n2; k++) { v.push((b[i] << 8 | b[i + 1]) << 16 >> 16); i += 2; } txt = 'NPUSHW[ ] ' + v.join(' '); }
    else if (o >= 0xB0 && o <= 0xB7) { var c = o - 0xB0 + 1; txt = 'PUSHB[' + (c - 1) + '] ' + Array.prototype.slice.call(b, i, i + c).join(' '); i += c; }
    else if (o >= 0xB8 && o <= 0xBF) { var c2 = o - 0xB8 + 1, w = []; for (var k2 = 0; k2 < c2; k2++) { w.push((b[i] << 8 | b[i + 1]) << 16 >> 16); i += 2; } txt = 'PUSHW[' + (c2 - 1) + '] ' + w.join(' '); }
    else if (o >= 0xC0 && o <= 0xDF) txt = 'MDRP[' + bits(o & 31, 5) + ']';
    else if (o >= 0xE0) txt = 'MIRP[' + bits(o & 31, 5) + ']';
    else if (o >= 0x68 && o <= 0x6B) txt = 'ROUND[' + (o & 3) + ']';
    else if (o >= 0x6C && o <= 0x6F) txt = 'NROUND[' + (o & 3) + ']';
    else if (OP[o]) txt = OP[o] + '[ ]';
    else if (OPA[o & 0xFE] !== undefined && !(o >= 0x80 && o !== 0x86 && o !== 0x87)) txt = OPA[o & 0xFE] + '[' + (o & 1) + ']';
    else txt = '??0x' + o.toString(16);
    out.push(('0000' + at.toString(16)).slice(-4) + '  ' + txt);
  }
  return out;
}
FS.tt = { disasm: disasm };

/* ================= COLR / CPAL v0 ================= */
function u16(d, o) { return d.getUint16(o); } function u32(d, o) { return d.getUint32(o); }
function parseColor(font) { /* → {palette:[[r,g,b,a]], glyphs:{baseName:[[layerName, idx]]}} */
  var out = { palette: [], glyphs: {} }; var cp = font.extra.CPAL, cl = font.extra.COLR;
  try {
    if (cp) { var d = new DataView(cp.buffer, cp.byteOffset, cp.byteLength), n = u16(d, 2), off = u32(d, 8), first = u16(d, 12); for (var i = 0; i < n; i++) { var o = off + (first + i) * 4; out.palette.push([cp[o + 2], cp[o + 1], cp[o], cp[o + 3]]); } }
    if (cl) { var c = new DataView(cl.buffer, cl.byteOffset, cl.byteLength), nb = u16(c, 2), bo = u32(c, 4), lo = u32(c, 8); for (var j = 0; j < nb; j++) { var r = bo + j * 6, base = u16(c, r), fi = u16(c, r + 2), nl = u16(c, r + 4), lays = []; for (var k = 0; k < nl; k++) { var q = lo + (fi + k) * 4; lays.push([font.glyphs[u16(c, q)] ? font.glyphs[u16(c, q)].name : '', u16(c, q + 2)]); } if (font.glyphs[base]) out.glyphs[font.glyphs[base].name] = lays; } }
    if (cl && FS.colr1) FS.colr1.parseInto(font, out, cl, cp); /* COLR v1 */
  } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('tools2.js', e); }
  return out;
}
function sync(font) { /* از font.colorDefs جدول‌های COLR و CPAL را می‌سازد */
  var d = font.colorDefs; if (!d) return; var byName = {}; font.glyphs.forEach(function (g, i) { byName[g.name] = i; });
  var bases = Object.keys(d.glyphs).filter(function (n) { return byName[n] !== undefined && d.glyphs[n].length; }).sort(function (a, b) { return byName[a] - byName[b]; });
  if (!bases.length || !d.palette.length) { delete font.extra.COLR; delete font.extra.CPAL; return; }
  var layers = [], recs = []; bases.forEach(function (n) { recs.push([byName[n], layers.length, d.glyphs[n].length]); d.glyphs[n].forEach(function (l) { if (byName[l[0]] !== undefined) layers.push([byName[l[0]], l[1]]); else recs[recs.length - 1][2]--; }); });
  var w = [], push16 = function (v) { w.push((v >> 8) & 255, v & 255); }, push32 = function (v) { w.push((v >>> 24) & 255, (v >> 16) & 255, (v >> 8) & 255, v & 255); };
  push16(0); push16(recs.length); push32(14); push32(14 + recs.length * 6); push16(layers.length); recs.forEach(function (r) { push16(r[0]); push16(r[1]); push16(r[2]); }); layers.forEach(function (l) { push16(l[0]); push16(l[1]); });
  font.extra.COLR = Uint8Array.from(w);
  var p = []; var p16 = function (v) { p.push((v >> 8) & 255, v & 255); }, p32 = function (v) { p.push((v >>> 24) & 255, (v >> 16) & 255, (v >> 8) & 255, v & 255); };
  p16(0); p16(d.palette.length); p16(1); p16(d.palette.length); p32(14); p16(0); d.palette.forEach(function (c) { p.push(c[2], c[1], c[0], c[3] === undefined ? 255 : c[3]); });
  font.extra.CPAL = Uint8Array.from(p);
}
FS.color = { parse: parseColor, sync: sync };

/* ================= Snapshots (فقط API؛ رابط پایین) ================= */
function snapKey(name) { return 'snapshots/' + Date.now() + '-' + name.replace(/[^A-Za-z0-9\u0600-\u06FF_\-]/g, '_') + '.dfproj'; }
function diffFonts(a, b) { var ma = {}, mb = {}; a.glyphs.forEach(function (g) { ma[g.name] = JSON.stringify([g.adv, g.unicodes, g.contours, g.comp]); }); b.glyphs.forEach(function (g) { mb[g.name] = JSON.stringify([g.adv, g.unicodes, g.contours, g.comp]); }); var add = [], rem = [], chg = []; Object.keys(mb).forEach(function (n) { if (ma[n] === undefined) add.push(n); else if (ma[n] !== mb[n]) chg.push(n); }); Object.keys(ma).forEach(function (n) { if (mb[n] === undefined) rem.push(n); }); return { added: add, removed: rem, changed: chg }; }
FS.snap = { diff: diffFonts };
if (typeof module !== 'undefined') module.exports = FS;

/* ================= رابط‌ها ================= */
var A = root.StudioApp; if (!A || !root.document) return;
function T(a, b) { return A.T(a, b); }
function needFont() { if (!A.S.font) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return false; } return true; }
function markDirty() { A.S.ttf = null; A.S.dirty = true; }

/* ---- Hint Inspector ---- */
function openTT() {
  if (!needFont()) return; var f = A.S.font, K = FS.kit, L = K.lab('🔬 Hint Inspector', T('دستورهای TrueType و CVT', 'TrueType instructions & CVT'), 'tti'); if (!L) return;
  var gname = 'H';
  function render() {
    A.flushLayout && A.flushLayout(); var cb = f.extra['cvt '], cvt = []; if (cb) for (var ci = 0; ci + 1 < cb.length; ci += 2) cvt.push(((cb[ci] << 8) | cb[ci + 1]) << 16 >> 16);
    var g = f.glyphs.filter(function (x) { return x.name === gname; })[0], gi = g ? disasm(g.hint || new Uint8Array(0)) : [];
    L.body.innerHTML = '<section class="card"><b>CVT</b> <span class="muted">(' + cvt.length + ')</span><div class="row" style="flex-wrap:wrap" dir="ltr">' + cvt.map(function (v, i) { return '<label class="f" style="min-width:64px">' + i + '<input type="number" data-c="' + i + '" value="' + v + '" style="width:64px"></label>'; }).join('') + '</div></section>' +
      '<section class="card"><b>prep</b><pre dir="ltr" style="font-size:11px;max-height:160px;overflow:auto">' + esc(disasm(f.extra.prep || new Uint8Array(0)).join('\n') || '—') + '</pre><b>fpgm</b><pre dir="ltr" style="font-size:11px;max-height:120px;overflow:auto">' + esc(disasm(f.extra.fpgm || new Uint8Array(0)).join('\n') || '—') + '</pre></section>' +
      '<section class="card"><div class="row"><label class="f">' + T('گلیف', 'Glyph') + '<input id="ttG" dir="ltr" value="' + esc(gname) + '"></label><button class="b" id="ttShow">↻</button><button class="b" id="ttClr">' + T('حذف hint این گلیف', 'Clear glyph hint') + '</button></div>' + (g ? '<pre dir="ltr" style="font-size:11px;max-height:300px;overflow:auto">' + esc(gi.join('\n') || T('(بدون hint)', '(no hint)')) + '</pre><label class="f">hex<textarea id="ttHex" dir="ltr" rows="3">' + (g.hint ? Array.prototype.map.call(g.hint, function (v) { return ('0' + v.toString(16)).slice(-2); }).join(' ') : '') + '</textarea></label><button class="b p" id="ttSet">' + T('اعمال hex', 'Apply hex') + '</button>' : '<div class="muted">' + T('گلیف پیدا نشد', 'Glyph not found') + '</div>') + '</section>';
    L.body.querySelectorAll('[data-c]').forEach(function (inp) { inp.onchange = function () { var vals = cvt.slice(); vals[+inp.dataset.c] = +inp.value | 0; var b = new Uint8Array(vals.length * 2); vals.forEach(function (v, i) { b[2 * i] = (v >> 8) & 255; b[2 * i + 1] = v & 255; }); f.extra['cvt '] = b; markDirty(); }; });
    L.body.querySelector('#ttShow').onclick = function () { gname = L.body.querySelector('#ttG').value; render(); };
    var cl = L.body.querySelector('#ttClr'); if (cl) cl.onclick = function () { if (g) { delete g.hint; markDirty(); render(); } };
    var st = L.body.querySelector('#ttSet'); if (st) st.onclick = function () { var hx = L.body.querySelector('#ttHex').value.trim().split(/\s+/).filter(Boolean).map(function (x) { return parseInt(x, 16) & 255; }); g.hint = Uint8Array.from(hx); markDirty(); render(); };
  }
  render();
}

/* ---- Color Glyphs ---- */
function openColor() {
  if (!needFont()) return; var f = A.S.font, K = FS.kit, L = K.lab('🎨 Color Glyphs', T('فونت رنگی COLR/CPAL', 'COLR/CPAL color glyphs'), 'clr'); if (!L) return;
  if (!f.colorDefs) f.colorDefs = parseColor(f);
  var D = f.colorDefs, base = Object.keys(D.glyphs)[0] || '';
  function hex(c) { return '#' + [c[0], c[1], c[2]].map(function (v) { return ('0' + v.toString(16)).slice(-2); }).join(''); }
  function render() {
    var lays = D.glyphs[base] || [];
    L.body.innerHTML = '<section class="card"><b>' + T('پالت', 'Palette') + '</b><div class="row" style="flex-wrap:wrap">' + D.palette.map(function (c, i) { return '<label class="f">' + i + '<input type="color" data-p="' + i + '" value="' + hex(c) + '"></label>'; }).join('') + '<button class="b" id="clAddC">＋</button></div></section>' +
      '<section class="card"><div class="row"><label class="f">' + T('گلیف پایه', 'Base glyph') + '<input id="clB" dir="ltr" value="' + esc(base) + '" list="clL"></label><datalist id="clL">' + Object.keys(D.glyphs).map(function (n) { return '<option value="' + esc(n) + '">'; }).join('') + '</datalist><button class="b" id="clGo">↻</button></div>' +
      lays.map(function (l, i) { return '<div class="row"><b>' + (i + 1) + '</b><input data-ln="' + i + '" dir="ltr" value="' + esc(l[0]) + '" style="width:120px"><select data-lc="' + i + '">' + D.palette.map(function (c, k) { return '<option value="' + k + '"' + (k === l[1] ? ' selected' : '') + '>' + k + ' ' + hex(c) + '</option>'; }).join('') + '</select><button class="b" data-ld="' + i + '">✕</button></div>'; }).join('') +
      '<div class="row"><button class="b" id="clAddL"' + (base ? '' : ' disabled') + '>＋ ' + T('لایه', 'Layer') + '</button><button class="b p" id="clSave">💾 ' + T('اعمال روی فونت', 'Apply to font') + '</button></div><canvas id="clV" style="width:100%;height:140px;background:var(--bg);border-radius:10px"></canvas><div id="clO" class="muted"></div></section>';
    var $ = function (s) { return L.body.querySelector(s); };
    L.body.querySelectorAll('[data-p]').forEach(function (i) { i.onchange = function () { var v = i.value, c = D.palette[+i.dataset.p]; c[0] = parseInt(v.slice(1, 3), 16); c[1] = parseInt(v.slice(3, 5), 16); c[2] = parseInt(v.slice(5, 7), 16); preview(); }; });
    $('#clAddC').onclick = function () { D.palette.push([0, 0, 0, 255]); render(); };
    $('#clGo').onclick = function () { base = $('#clB').value; if (!D.glyphs[base]) D.glyphs[base] = []; render(); };
    L.body.querySelectorAll('[data-ln]').forEach(function (i) { i.onchange = function () { lays[+i.dataset.ln][0] = i.value; preview(); }; });
    L.body.querySelectorAll('[data-lc]').forEach(function (i) { i.onchange = function () { lays[+i.dataset.lc][1] = +i.value; preview(); }; });
    L.body.querySelectorAll('[data-ld]').forEach(function (i) { i.onclick = function () { lays.splice(+i.dataset.ld, 1); render(); }; });
    var al = $('#clAddL'); if (al) al.onclick = function () { (D.glyphs[base] = D.glyphs[base] || []).push([base, 0]); render(); };
    $('#clSave').onclick = function () { sync(f); markDirty(); $('#clO').textContent = '✔ COLR ' + (f.extra.COLR ? f.extra.COLR.length : 0) + ' B · CPAL ' + (f.extra.CPAL ? f.extra.CPAL.length : 0) + ' B'; };
    function preview() { var cv = $('#clV'), r = cv.getBoundingClientRect(), d = root.devicePixelRatio || 1; cv.width = r.width * d; cv.height = r.height * d; var c = cv.getContext('2d'); c.setTransform(d, 0, 0, d, 0, 0); var s = (r.height - 20) / (f.upm * 1.2), byName = {}; f.glyphs.forEach(function (g, i) { byName[g.name] = i; }); (D.glyphs[base] || []).forEach(function (l) { var gi = byName[l[0]]; if (gi === undefined) return; var col = D.palette[l[1]] || [0, 0, 0, 255]; c.fillStyle = 'rgba(' + col[0] + ',' + col[1] + ',' + col[2] + ',' + (col[3] / 255) + ')'; c.save(); c.translate(20, r.height - 10 - f.upm * 0.2 * s); c.scale(s, -s); try { c.fill(new Path2D(FS.geom.pathD(FS.shape.outline(f, gi), false)), 'nonzero'); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('tools2.js', e); } c.restore(); }); }
    preview();
  }
  render();
}

/* ---- Macro ---- */
var MACROS = { 'گرد کردن همهٔ مختصات': "font.glyphs.forEach(g=>{(g.contours||[]).forEach(c=>c.forEach(p=>{p.x=Math.round(p.x);p.y=Math.round(p.y);}));}); return 'done';", 'عرض = جعبه + ۲×فاصله (۶۰)': "let n=0; font.glyphs.forEach(g=>{const bs=(g.contours||[]).map(FS.gpro.tightBox).filter(Boolean); if(!bs.length)return; const x0=Math.min(...bs.map(b=>b.x0)),x1=Math.max(...bs.map(b=>b.x1)); const dx=60-x0; g.contours.forEach(c=>c.forEach(p=>p.x+=Math.round(dx))); g.adv=Math.round(x1-x0+120); n++;}); return n+' glyphs';", 'نام گلیف ← uniXXXX': "let n=0; font.glyphs.forEach((g,i)=>{ if(i>0&&g.unicodes&&g.unicodes.length&&g.unicodes[0]<0x10000){ g.name='uni'+('0000'+g.unicodes[0].toString(16).toUpperCase()).slice(-4); n++; }}); return n+' renamed';", 'آینهٔ افقی همهٔ گلیف‌ها': "font.glyphs.forEach(g=>{(g.contours||[]).forEach(c=>{c.forEach(p=>p.x=g.adv-p.x); c.reverse();});}); return 'mirrored';" };
function openMacro() {
  if (!needFont()) return; var f = A.S.font, K = FS.kit, L = K.lab('🧩 Macro', T('اسکریپت جاوااسکریپت روی فونت', 'JavaScript macros on the font'), 'mcr'); if (!L) return; var undo = null;
  L.body.innerHTML = '<section class="card"><div class="muted">' + T('متغیرها: font (مدل فونت)، FS، A (StudioApp). پیش از اجرا یک snapshot برای بازگشت گرفته می‌شود.', 'Variables: font, FS, A. A snapshot is taken before each run so you can undo.') + '</div><select id="mcS"><option value="">' + T('— نمونه‌ها —', '— examples —') + '</option>' + Object.keys(MACROS).map(function (k) { return '<option>' + esc(k) + '</option>'; }).join('') + '</select><textarea id="mcC" dir="ltr" rows="9" style="width:100%;font-family:monospace;font-size:12px">return font.glyphs.length + " glyphs";</textarea><div class="row"><button class="b p" id="mcR">▶ ' + T('اجرا', 'Run') + '</button><button class="b" id="mcU" disabled>↶ ' + T('بازگشت', 'Undo') + '</button></div><pre id="mcO" dir="ltr" style="font-size:12px;white-space:pre-wrap"></pre></section>';
  var $ = function (s) { return L.body.querySelector(s); };
  $('#mcS').onchange = function () { if (MACROS[$('#mcS').value]) $('#mcC').value = MACROS[$('#mcS').value]; };
  $('#mcR').onclick = function () { try { A.flushLayout && A.flushLayout(); undo = FS.io.saveProject(f, A.S.meta); $('#mcU').disabled = false; var fn = new Function('font', 'FS', 'A', $('#mcC').value), r = fn(f, FS, A); markDirty(); f.glyphs.forEach(function (g, i) { if (f.snapshot && !f.snapshot[i]) f.snapshot[i] = []; }); $('#mcO').textContent = '✔ ' + (r === undefined ? '' : (typeof r === 'object' ? JSON.stringify(r) : r)); } catch (e) { $('#mcO').textContent = '✗ ' + e.message; } };
  $('#mcU').onclick = async function () { if (undo) { await root.StudioDebug.openBytes(undo, 'undo.dfproj'); A.toast(T('بازگردانی شد', 'Restored')); } };
}

/* ---- Snapshots ---- */
function openSnap() {
  if (!needFont()) return; var f = A.S.font, K = FS.kit, L = K.lab('🕘 Snapshots', T('نسخه‌بندی پروژه', 'Project versions'), 'snp'); if (!L) return; var ws = A.Host && A.Host.ws;
  function render() {
    var list = []; try { list = ws.list('snapshots').filter(function (x) { return /\.dfproj$/.test(x.name); }).sort(function (a, b) { return a.name < b.name ? 1 : -1; }); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('tools2.js', e); }
    L.body.innerHTML = '<section class="card"><div class="row"><input id="snN" placeholder="' + T('نام نسخه', 'Name') + '" style="flex:1"><button class="b p" id="snS">💾 ' + T('ذخیرهٔ نسخه', 'Save snapshot') + '</button></div><div id="snO" class="muted"></div></section><section class="card">' + (list.length ? list.map(function (x, i) { return '<div class="row" dir="ltr" style="padding:3px 0;border-bottom:1px solid var(--line)"><span class="grow">' + esc(x.name.replace(/\.dfproj$/, '')) + '</span><button class="b" data-d="' + i + '">Δ</button><button class="b" data-r="' + i + '">↩</button></div>'; }).join('') : '<div class="muted">' + T('نسخه‌ای ذخیره نشده', 'No snapshots yet') + '</div>') + '</section>';
    var $ = function (s) { return L.body.querySelector(s); };
    $('#snS').onclick = async function () { try { A.flushLayout && A.flushLayout(); var bytes = FS.io.saveProject(f, A.S.meta); await ws.put(snapKey($('#snN').value || 'snap'), bytes); $('#snO').textContent = '✔ ' + (bytes.length / 1024).toFixed(0) + ' KB'; render(); } catch (e) { $('#snO').textContent = e.message; } };
    L.body.querySelectorAll('[data-r]').forEach(function (b) { b.onclick = async function () { var x = list[+b.dataset.r], u8 = ws.read('snapshots/' + x.name); await root.StudioDebug.openBytes(u8, x.name); }; });
    L.body.querySelectorAll('[data-d]').forEach(function (b) { b.onclick = async function () { try { var x = list[+b.dataset.d], u8 = ws.read('snapshots/' + x.name), r = await FS.io.openAny(u8, x.name), d = diffFonts(r.font, f); $('#snO').innerHTML = T('نسبت به نسخه: ', 'Since snapshot: ') + '+' + d.added.length + ' −' + d.removed.length + ' ~' + d.changed.length + '<div dir="ltr" class="muted" style="font-size:11px">' + esc(d.changed.slice(0, 40).join(' ')) + '</div>'; } catch (e) { $('#snO').textContent = e.message; } }; });
  }
  render();
}

/* ---- FeatureVariations ---- */
function openFV() {
  if (!needFont()) return; var f = A.S.font, K = FS.kit, L = K.lab('🎚️ FeatureVariations', T('جایگزینی گلیف بر پایهٔ محور', 'Axis-based glyph substitution (rvrn)'), 'fvl'); if (!L) return;
  L.body.innerHTML = '<section class="card"><div class="muted">' + T('جایگزینی گلیف هنگام رسیدن محور به بازهٔ مشخص (مثلاً وزن ≥ ۷۰۰). محورها: هر خط «tag min default max».', 'Substitute glyphs when an axis falls in a range (e.g. wght ≥ 700). Axes: one per line “tag min default max”.') + '</div><label class="f">' + T('محورها', 'Axes') + '<textarea id="fvA" dir="ltr" rows="2">wght 100 400 900</textarea></label><label class="f">' + T('قاعده‌ها: «محور از تا : گلیف=گلیف …»', 'Rules: “axis from to : glyph=glyph …”') + '<textarea id="fvR" dir="ltr" rows="4">wght 700 900 : a=A b=B</textarea></label><div class="row"><button class="b p" id="fvG">⚙ ' + T('ساخت', 'Build') + '</button></div><div id="fvO" class="muted"></div></section>';
  L.body.querySelector('#fvG').onclick = function () {
    var o = L.body.querySelector('#fvO'); try {
      var axes = L.body.querySelector('#fvA').value.trim().split('\n').map(function (l) { var p = l.trim().split(/\s+/); return { tag: p[0], min: +p[1], def: +p[2], max: +p[3] }; }), byName = {}; f.glyphs.forEach(function (g, i) { byName[g.name] = i; });
      var defs = L.body.querySelector('#fvR').value.trim().split('\n').filter(Boolean).map(function (l) { var m = /^(\S+)\s+(-?[\d.]+)\s+(-?[\d.]+)\s*:\s*(.+)$/.exec(l.trim()); if (!m) throw new Error('نحو نادرست: ' + l); var ai = axes.findIndex(function (a) { return a.tag === m[1]; }); if (ai < 0) throw new Error('محور ناشناخته ' + m[1]); var ax = axes[ai], lo = FS.shape.fv.normalize([ax], (function () { var q = {}; q[ax.tag] = +m[2]; return q; })())[0], hi = FS.shape.fv.normalize([ax], (function () { var q = {}; q[ax.tag] = +m[3]; return q; })())[0]; var pairs = m[4].trim().split(/\s+/).map(function (p) { var q = p.split('='); if (byName[q[0]] === undefined || byName[q[1]] === undefined) throw new Error('گلیف ناشناخته: ' + p); return [byName[q[0]], byName[q[1]]]; }); return { conds: [{ axis: ai, min: Math.min(lo, hi), max: Math.max(lo, hi) }], pairs: pairs }; });
      A.flushLayout && A.flushLayout(); var lay = FS.layout.open(f); FS.layout.setFV(lay.GSUB, defs); FS.layout.commit(f); f.fvAxes = axes; markDirty(); o.textContent = '✔ ' + defs.length + ' ' + T('رکورد FeatureVariations', 'FeatureVariations records');
    } catch (e) { o.textContent = '✗ ' + e.message; }
  };
}
var old = A.afterTools;
A.afterTools = function (m) {
  if (old) old(m);
  [['ttOpen', '🔬 Hint Inspector', openTT], ['clOpen', '🎨 Color Glyphs', openColor], ['mcOpen', '🧩 Macro', openMacro], ['snOpen', '🕘 Snapshots', openSnap], ['fvOpen', '🎚️ FeatureVariations', openFV]].forEach(function (x) { var d = document.createElement('details'); d.innerHTML = '<summary>' + x[1] + '</summary><button class="b p" id="' + x[0] + '">' + x[1] + '</button>'; m.appendChild(d); d.querySelector('#' + x[0]).onclick = x[2]; });
};
root.StudioTools2 = { openTT: openTT, openColor: openColor, openMacro: openMacro, openSnap: openSnap, openFV: openFV };
})(typeof window !== 'undefined' ? window : globalThis);
