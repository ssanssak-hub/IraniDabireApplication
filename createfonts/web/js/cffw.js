/* CFF / OTF writer 2.9.0 — خروجی OpenType-CFF از بزیه‌های درجه‌دو (تبدیل دقیق به مکعبی) + stem hint پست‌اسکریپت (hstem/vstem) */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
function bytes() { var a = []; return { b: a, u8: function (v) { a.push(v & 255); }, u16: function (v) { a.push((v >> 8) & 255, v & 255); }, u32: function (v) { a.push((v >>> 24) & 255, (v >> 16) & 255, (v >> 8) & 255, v & 255); }, push: function (arr) { for (var i = 0; i < arr.length; i++) a.push(arr[i]); }, out: function () { return Uint8Array.from(a); } }; }
/* عدد Type2 */
function t2num(n) {
  n = Math.round(n);
  if (n >= -107 && n <= 107) return [n + 139];
  if (n >= 108 && n <= 1131) { n -= 108; return [(n >> 8) + 247, n & 255]; }
  if (n >= -1131 && n <= -108) { n = -n - 108; return [(n >> 8) + 251, n & 255]; }
  n = Math.max(-32768, Math.min(32767, n)); return [28, (n >> 8) & 255, n & 255];
}
function dnum(n) { n = Math.round(n); return [29, (n >>> 24) & 255, (n >> 16) & 255, (n >> 8) & 255, n & 255]; }
function dreal(x) { var s = x.toExponential ? String(+x.toPrecision(9)) : String(x); if (/e/.test(s)) s = x.toFixed(12).replace(/0+$/, ''); var nib = []; for (var i = 0; i < s.length; i++) { var c = s[i]; nib.push(c === '.' ? 10 : c === '-' ? 14 : +c); } nib.push(15); if (nib.length % 2) nib.push(15); var out = [30]; for (var j = 0; j < nib.length; j += 2) out.push((nib[j] << 4) | nib[j + 1]); return out; }
function index(items) {
  var w = bytes(); w.u16(items.length); if (!items.length) return w.out();
  var total = 1; items.forEach(function (it) { total += it.length; }); var osz = total < 256 ? 1 : total < 65536 ? 2 : total < 16777216 ? 3 : 4; w.u8(osz);
  var off = 1; function wo(v) { for (var k = osz - 1; k >= 0; k--) w.u8((v >> (8 * k)) & 255); } wo(off); items.forEach(function (it) { off += it.length; wo(off); }); items.forEach(function (it) { w.push(it); }); return w.out();
}
/* ---------- مسیر ← charstring ---------- */
function pathOf(contours) { /* هر کانتور: [{t:'M',x,y}, {t:'L',...}, {t:'C',x1,y1,x2,y2,x,y}] */
  var out = [];
  contours.forEach(function (c) {
    var e = FS.geom.normalized(c); if (!e || e.length < 2) return; var k = e.findIndex(function (p) { return p.on; }); if (k < 0) return; e = e.slice(k).concat(e.slice(0, k));
    var R = Math.round, n = e.length, cur = e[0], segs = [{ t: 'M', x: R(cur.x), y: R(cur.y) }], i = 1;
    while (i <= n) {
      var p = e[i % n];
      if (p.on) { if (i < n) segs.push({ t: 'L', x: R(p.x), y: R(p.y) }); cur = p; i++; }
      else { var q = e[(i + 1) % n]; segs.push({ t: 'C', x1: R(cur.x + 2 / 3 * (p.x - cur.x)), y1: R(cur.y + 2 / 3 * (p.y - cur.y)), x2: R(q.x + 2 / 3 * (p.x - q.x)), y2: R(q.y + 2 / 3 * (p.y - q.y)), x: R(q.x), y: R(q.y) }); cur = q; i += 2; }
    }
    if (segs.length > 1) out.push(segs);
  });
  return out;
}
function stemArgs(stems) { var prev = 0, a = []; stems.forEach(function (s) { a.push(s[0] - prev, s[1]); prev = s[0] + s[1]; }); return a; }
function pickStems(list) { var s = list.map(function (t) { return [Math.round(t.l.x), Math.round(t.r.x - t.l.x)]; }).sort(function (a, b) { return a[0] - b[0]; }), out = [], end = -1e9; s.forEach(function (t) { if (t[0] >= end && t[1] > 0) { out.push(t); end = t[0] + t[1]; } }); return out.slice(0, 12); }
function charstring(font, gi, opts) {
  var g = font.glyphs[gi], cs = FS.shape.outline(font, gi), w = Math.round(g.adv), cmd = [], width = (w !== 0 && !opts.cff2) ? t2num(w) : [], pend = width.slice(); function flush(op) { var r = pend.concat(op); pend = []; return r; }
  if (opts.hints && cs.length) {
    try {
      var polys = cs.map(function (c) { return FS.geo.flatten(c, 4); }), vs = pickStems(FS.hint._stemsX(cs, font.upm, polys)), tr = cs.map(function (c) { return c.map(function (p) { return { x: p.y, y: p.x, on: p.on }; }).reverse(); }), hs = pickStems(FS.hint._stemsX(tr, font.upm, tr.map(function (c) { return FS.geo.flatten(c, 4); })));
      if (hs.length) { var a = []; stemArgs(hs).forEach(function (v) { a = a.concat(t2num(v)); }); cmd = cmd.concat(flush(a.concat([1]))); }
      if (vs.length) { var b = []; stemArgs(vs).forEach(function (v) { b = b.concat(t2num(v)); }); cmd = cmd.concat(flush(b.concat([3]))); }
    } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('cffw.js', e); }
  }
  var x = 0, y = 0, cubSegs = FS.cubic ? FS.cubic.cffSegs(g) : null; /* ۳٫۰٫۰: بزیهٔ مکعبی اصلی (بدون تبدیل رفت‌وبرگشتی) */
  (cubSegs || pathOf(cs)).forEach(function (segs) {
    var m = segs[0]; cmd = cmd.concat(flush(t2num(m.x - x).concat(t2num(m.y - y), [21]))); x = m.x; y = m.y;
    var i = 1;
    while (i < segs.length) {
      if (segs[i].t === 'L') { var args = [], n = 0; while (i < segs.length && segs[i].t === 'L' && n < 24) { args = args.concat(t2num(segs[i].x - x), t2num(segs[i].y - y)); x = segs[i].x; y = segs[i].y; i++; n++; } cmd = cmd.concat(args, [5]); }
      else { var ca = [], nc = 0; while (i < segs.length && segs[i].t === 'C' && nc < 8) { var s = segs[i], X1 = Math.round(s.x1), Y1 = Math.round(s.y1), X2 = Math.round(s.x2), Y2 = Math.round(s.y2); ca = ca.concat(t2num(X1 - x), t2num(Y1 - y), t2num(X2 - X1), t2num(Y2 - Y1), t2num(s.x - X2), t2num(s.y - Y2)); x = s.x; y = s.y; i++; nc++; /* دلتا بین مختصات مطلقِ گردشده تا خطا انباشته نشود */ } cmd = cmd.concat(ca, [8]); }
    }
  });
  cmd = cmd.concat(flush(opts.cff2 ? [] : [14])); return Uint8Array.from(cmd);
}
function buildCFF(font, opts) {
  opts = opts || {}; var n = font.glyphs.length, upm = font.upm, ps = (function () { var r = font.names.filter(function (q) { return q.nid === 6; })[0]; return r ? r.str : 'Untitled-Regular'; })();
  var css = font.glyphs.map(function (g, i) { return charstring(font, i, opts); }), enc = new TextEncoder();
  var strings = []; for (var i = 1; i < n; i++) strings.push(enc.encode(font.glyphs[i].name));
  var bb = FS.rules ? FS.rules.bboxAll(font) : { x0: 0, y0: -upm * 0.2, x1: upm, y1: upm }, A = null; try { A = FS.hint.analyze(font); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('cffw.js', e); }
  /* Private DICT */
  var pv = []; if (A && A.stem) pv = pv.concat(dnum(A.stem), [10]); if (A && A.stemX) pv = pv.concat(dnum(A.stemX), [11]); pv = pv.concat(dnum(0), [20], dnum(0), [21]);
  var priv = Uint8Array.from(pv);
  /* FontMatrix با 6 عدد (اپراتور 12 7) */
  function top2(csOff, chOff, privOff) { var t = []; t = t.concat(dnum(bb.x0), dnum(bb.y0), dnum(bb.x1), dnum(bb.y1), [5]); if (upm !== 1000) { var r = dreal(1 / upm), z = dreal(0); t = t.concat(r, z, z, r, z, z, [12, 7]); } t = t.concat(dnum(chOff), [15], dnum(csOff), [17], dnum(priv.length), dnum(privOff), [18]); return Uint8Array.from(t); }
  var header = Uint8Array.from([1, 0, 4, 4]), nameIdx = index([enc.encode(ps)]), strIdx = index(strings), gsub = index([]);
  var cset = bytes(); cset.u8(0); for (var k = 0; k < n - 1; k++) cset.u16(391 + k); var charset = cset.out(), csIdx = index(css);
  var dummy = top2(0, 0, 0), topIdxLen = index([dummy]).length, base = header.length + nameIdx.length + topIdxLen + strIdx.length + gsub.length, chOff = base, csOff = chOff + charset.length, privOff = csOff + csIdx.length;
  var topIdx = index([top2(csOff, chOff, privOff)]), out = new Uint8Array(privOff + priv.length), o = 0; [header, nameIdx, topIdx, strIdx, gsub, charset, csIdx, priv].forEach(function (p) { out.set(p, o); o += p.length; });
  return out;
}
function toOTF(font, opts) {
  opts = opts || { hints: true }; var ttf = FS.sfnt.buildFont(font), rt = FS.sfnt.readTables(ttf), T = {}; Object.keys(rt.tables).forEach(function (k) { T[k] = rt.tables[k]; });
  ['glyf', 'loca', 'cvt ', 'fpgm', 'prep'].forEach(function (k) { delete T[k]; });
  var mp = new Uint8Array(6); mp[2] = 0x50; mp[4] = (font.glyphs.length >> 8) & 255; mp[5] = font.glyphs.length & 255; T.maxp = mp;
  var post = new Uint8Array(32); post.set(T.post.subarray(0, 32)); post[0] = 0; post[1] = 3; post[2] = 0; post[3] = 0; T.post = post;
  T['CFF '] = buildCFF(font, opts); return FS.sfnt.buildSfnt(T, 'cff');
}
FS.cff = Object.assign(FS.cff || {}, { build: buildCFF, toOTF: toOTF, t2num: t2num, charstring: charstring, pathOf: pathOf, index: index, dnum: dnum, dreal: dreal }); /* ادغام: FS.cff.parse (ورود OTF) باید بماند */
if (typeof module !== 'undefined') module.exports = FS;

var A = root.StudioApp; if (!A || !root.document) return;
function T(a, b) { return A.T(a, b); }
function openLab() {
  var f = A.S.font; if (!f) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return; }
  var K = FS.kit, L = K.lab('🅾️ OTF (CFF)', T('خروجی OpenType-CFF', 'OpenType-CFF export'), 'otf'); if (!L) return;
  L.body.innerHTML = '<section class="card"><div class="muted">' + T('بزیه‌های درجه‌دو بدون افت کیفیت به مکعبی تبدیل می‌شوند؛ جدول‌های GSUB/GPOS/GDEF و نام‌ها همراه می‌روند. hint پست‌اسکریپت (hstem/vstem) اختیاری است.', 'Quadratic curves convert losslessly to cubic; GSUB/GPOS/GDEF and names are carried over. PostScript stem hints (hstem/vstem) are optional.') + '</div><label class="chk"><input type="checkbox" id="otH" checked> ' + T('stem hint پست‌اسکریپت', 'PostScript stem hints') + '</label><div class="row"><button class="b p" id="otG">⬇ ' + T('ساخت و ذخیرهٔ OTF', 'Build & save OTF') + '</button></div><div id="otO" class="muted"></div></section>';
  L.body.querySelector('#otG').onclick = async function () { var o = L.body.querySelector('#otO'); try { A.flushLayout && A.flushLayout(); var b = toOTF(f, { hints: L.body.querySelector('#otH').checked }); var r = await A.Host.saveFile(b, FS.io.slug((f.names.filter(function (n) { return n.nid === 1; })[0] || { str: 'font' }).str) + '.otf', 'font/otf'); o.textContent = '✔ ' + (b.length / 1024).toFixed(0) + ' KB'; } catch (e) { o.textContent = e.message; } };
}
var old = A.afterTools;
A.afterTools = function (m) { if (old) old(m); var d = document.createElement('details'); d.innerHTML = '<summary>🅾️ OTF (CFF)</summary><button class="b p" id="otOpen">🅾️ OTF (CFF)</button>'; m.appendChild(d); d.querySelector('#otOpen').onclick = openLab; };
root.StudioOtf = { open: openLab };
})(typeof window !== 'undefined' ? window : globalThis);
