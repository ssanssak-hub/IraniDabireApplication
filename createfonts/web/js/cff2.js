/* CFF2 3.0.0 — خواندن CFF2 (شامل فونت متغیر: نمونهٔ پیش‌فرض) و خروجی OpenType-CFF2
   خروجی ایستا: جدول CFF2 بدون عرض در charstring. خروجی متغیر: VarStore + blend بر پایهٔ مدل تغییر Designspace
   (همان مدل fontTools.varLib.models در varfont.js)، fvar/avar/HVAR/MVAR/STAT از varfont.js. */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
var R = Math.round;

/* ---------------------------- خواندن ---------------------------- */
function readIndex32(u8, o) {
  var dv = new DataView(u8.buffer, u8.byteOffset, u8.byteLength), count = dv.getUint32(o);
  if (count === 0) return { items: [], end: o + 4 };
  var os = u8[o + 4], offs = [], p = o + 5;
  for (var i = 0; i <= count; i++) { var v = 0; for (var k = 0; k < os; k++) v = v * 256 + u8[p++]; offs.push(v); }
  var base = p - 1, items = []; for (i = 0; i < count; i++) items.push(u8.subarray(base + offs[i], base + offs[i + 1]));
  return { items: items, end: base + offs[count] };
}
function readDict(d) {
  var res = {}, st = [], i = 0;
  while (i < d.length) {
    var b = d[i];
    if (b <= 21) { var op = b; i++; if (b === 12) { op = 1200 + d[i++]; } res[op] = st; st = []; }
    else if (b === 28) { st.push((d[i + 1] << 8 | d[i + 2]) << 16 >> 16); i += 3; }
    else if (b === 29) { st.push((d[i + 1] << 24 | d[i + 2] << 16 | d[i + 3] << 8 | d[i + 4])); i += 5; }
    else if (b === 30) { var s = ''; i++; var done = false; while (!done && i < d.length) { var by = d[i++]; [by >> 4, by & 15].forEach(function (n) { if (done) return; if (n < 10) s += n; else if (n === 10) s += '.'; else if (n === 11) s += 'E'; else if (n === 12) s += 'E-'; else if (n === 14) s += '-'; else if (n === 15) done = true; }); } st.push(parseFloat(s)); }
    else if (b >= 32 && b <= 246) { st.push(b - 139); i++; }
    else if (b >= 247 && b <= 250) { st.push((b - 247) * 256 + d[i + 1] + 108); i += 2; }
    else if (b >= 251 && b <= 254) { st.push(-(b - 251) * 256 - d[i + 1] - 108); i += 2; }
    else i++;
  }
  return res;
}
function bias(n) { return n < 1240 ? 107 : n < 33900 ? 1131 : 32768; }
function parseVarStore(u8, off) { /* → {regionCounts:[k per ItemVariationData], axisCount, regions} */
  var dv = new DataView(u8.buffer, u8.byteOffset, u8.byteLength), b = off + 2, fmt = dv.getUint16(b), rl = b + dv.getUint32(b + 2), n = dv.getUint16(b + 6), counts = [];
  for (var i = 0; i < n; i++) { var o = b + dv.getUint32(b + 8 + i * 4); counts.push(dv.getUint16(o + 4)); }
  return { regionCounts: counts, axisCount: dv.getUint16(rl), regionTotal: dv.getUint16(rl + 2) };
}

function runCharstring(cs, gsubrs, lsubrs, nRegions) {
  var stack = [], contours = [], cur = null, x = 0, y = 0, nStems = 0, ended = false, vsi = 0;
  function K() { return nRegions[vsi] === undefined ? 0 : nRegions[vsi]; }
  function move(dx, dy) { if (cur && cur.length) contours.push(cur); x += dx; y += dy; cur = [{ x: x, y: y, on: true, t: 'm' }]; }
  function line(dx, dy) { if (!cur) move(0, 0); x += dx; y += dy; cur.push({ x: x, y: y, on: true, t: 'l' }); }
  function curve(a, b, c, d, e, f) { if (!cur) move(0, 0); var x1 = x + a, y1 = y + b, x2 = x1 + c, y2 = y1 + d; x = x2 + e; y = y2 + f; cur.push({ x: x1, y: y1, on: false, t: 'c' }, { x: x2, y: y2, on: false, t: 'c' }, { x: x, y: y, on: true, t: 'c' }); }
  function exec(code, depth) {
    var i = 0;
    while (i < code.length && !ended) {
      var b = code[i++];
      if (b >= 32 || b === 28) {
        if (b === 28) { stack.push((code[i] << 8 | code[i + 1]) << 16 >> 16); i += 2; }
        else if (b <= 246) stack.push(b - 139);
        else if (b <= 250) stack.push((b - 247) * 256 + code[i++] + 108);
        else if (b <= 254) stack.push(-(b - 251) * 256 - code[i++] - 108);
        else { stack.push(((code[i] << 24 | code[i + 1] << 16 | code[i + 2] << 8 | code[i + 3])) / 65536); i += 4; }
        continue;
      }
      var s = stack, n;
      switch (b) {
        case 1: case 3: case 18: case 23: nStems += s.length >> 1; stack = []; break;
        case 19: case 20: nStems += s.length >> 1; stack = []; i += (nStems + 7) >> 3; break;
        case 21: move(s[s.length - 2], s[s.length - 1]); stack = []; break;
        case 22: move(s[s.length - 1], 0); stack = []; break;
        case 4: move(0, s[s.length - 1]); stack = []; break;
        case 5: for (n = 0; n + 1 < s.length; n += 2) line(s[n], s[n + 1]); stack = []; break;
        case 6: case 7: { var h = b === 6; for (n = 0; n < s.length; n++) { if (h) line(s[n], 0); else line(0, s[n]); h = !h; } stack = []; break; }
        case 8: for (n = 0; n + 5 < s.length; n += 6) curve(s[n], s[n + 1], s[n + 2], s[n + 3], s[n + 4], s[n + 5]); stack = []; break;
        case 24: for (n = 0; n + 7 < s.length; n += 6) curve(s[n], s[n + 1], s[n + 2], s[n + 3], s[n + 4], s[n + 5]); line(s[n], s[n + 1]); stack = []; break;
        case 25: for (n = 0; n + 7 < s.length; n += 2) line(s[n], s[n + 1]); curve(s[n], s[n + 1], s[n + 2], s[n + 3], s[n + 4], s[n + 5]); stack = []; break;
        case 26: { n = 0; var dx1 = 0; if (s.length & 1) dx1 = s[n++]; for (; n + 3 < s.length; n += 4) { curve(dx1, s[n], s[n + 1], s[n + 2], 0, s[n + 3]); dx1 = 0; } stack = []; break; }
        case 27: { n = 0; var dy1 = 0; if (s.length & 1) dy1 = s[n++]; for (; n + 3 < s.length; n += 4) { curve(s[n], dy1, s[n + 1], s[n + 2], s[n + 3], 0); dy1 = 0; } stack = []; break; }
        case 30: case 31: { var hor = b === 31; n = 0; while (n + 3 < s.length) { var last = (s.length - n === 5) ? s[n + 4] : 0; if (hor) curve(s[n], 0, s[n + 1], s[n + 2], last, s[n + 3]); else curve(0, s[n], s[n + 1], s[n + 2], s[n + 3], last); hor = !hor; n += 4; } stack = []; break; }
        case 10: { var idx = stack.pop() + bias(lsubrs.length); if (lsubrs[idx] && depth < 16) exec(lsubrs[idx], depth + 1); break; }
        case 29: { var gi = stack.pop() + bias(gsubrs.length); if (gsubrs[gi] && depth < 16) exec(gsubrs[gi], depth + 1); break; }
        case 11: return;
        case 14: ended = true; break;
        case 15: vsi = stack.pop() | 0; break; /* vsindex */
        case 16: { var nb = stack.pop() | 0, k = K(); stack.length = Math.max(0, stack.length - nb * k); break; } /* blend: فقط مقدار پیش‌فرض می‌ماند */
        case 12: {
          var b2 = code[i++];
          if (b2 === 35) { curve(s[0], s[1], s[2], s[3], s[4], s[5]); curve(s[6], s[7], s[8], s[9], s[10], s[11]); }
          else if (b2 === 34) { curve(s[0], 0, s[1], s[2], s[3], 0); curve(s[4], 0, s[5], -s[2], s[6], 0); }
          else if (b2 === 36) { curve(s[0], s[1], s[2], s[3], s[4], 0); curve(s[5], 0, s[6], s[7], s[8], -(s[1] + s[3] + s[7])); }
          else if (b2 === 37) { var dx = s[0] + s[2] + s[4] + s[6] + s[8], dy = s[1] + s[3] + s[5] + s[7] + s[9]; curve(s[0], s[1], s[2], s[3], s[4], s[5]); if (Math.abs(dx) > Math.abs(dy)) curve(s[6], s[7], s[8], s[9], s[10], -dy); else curve(s[6], s[7], s[8], s[9], -dx, s[10]); }
          stack = []; break;
        }
        default: stack = [];
      }
    }
  }
  exec(cs, 0);
  if (cur && cur.length) contours.push(cur);
  return contours;
}

function parse(t) {
  var u8 = t, hdr = u8[2], topLen = (u8[3] << 8) | u8[4];
  if (u8[0] !== 2) throw new Error('نسخهٔ CFF2 نامعتبر است');
  var top = readDict(u8.subarray(hdr, hdr + topLen)), gs = readIndex32(u8, hdr + topLen).items;
  var cs = readIndex32(u8, top[17][0]).items, vs = top[24] ? parseVarStore(u8, top[24][0]) : null, counts = vs ? vs.regionCounts : [];
  var fda = top[1236] ? readIndex32(u8, top[1236][0]).items : [], privs = [];
  fda.forEach(function (fd) {
    var d = readDict(fd), p = d[18], subrs = [], vsi = 0;
    if (p && p[0] > 0) { var pd = readDict(u8.subarray(p[1], p[1] + p[0])); if (pd[19]) subrs = readIndex32(u8, p[1] + pd[19][0]).items; if (pd[22]) vsi = pd[22][0]; }
    privs.push({ subrs: subrs, vsi: vsi });
  });
  if (!privs.length) privs.push({ subrs: [], vsi: 0 });
  var sel = new Uint16Array(cs.length), fo = top[1237] ? top[1237][0] : -1;
  if (fo >= 0) {
    var fmt = u8[fo], dv = new DataView(u8.buffer, u8.byteOffset, u8.byteLength);
    if (fmt === 0) for (var i = 0; i < cs.length; i++) sel[i] = u8[fo + 1 + i];
    else if (fmt === 3) { var nr = dv.getUint16(fo + 1), p3 = fo + 3; for (var r = 0; r < nr; r++) { var first = dv.getUint16(p3), fd = u8[p3 + 2], nxt = dv.getUint16(p3 + 3); for (var g = first; g < nxt && g < cs.length; g++) sel[g] = fd; p3 += 3; } }
    else if (fmt === 4) { var nr4 = dv.getUint32(fo + 1), p4 = fo + 5; for (var r4 = 0; r4 < nr4; r4++) { var f4 = dv.getUint32(p4), fd4 = dv.getUint16(p4 + 4), n4 = dv.getUint32(p4 + 6); for (var g4 = f4; g4 < n4 && g4 < cs.length; g4++) sel[g4] = fd4; p4 += 6; } }
  }
  var glyphs = [];
  for (var gi = 0; gi < cs.length; gi++) {
    var pv = privs[sel[gi]] || privs[0], ctr = [];
    var nreg = counts.slice(); /* vsindex پیش‌فرض از Private */
    try { ctr = runCharstring(cs[gi], gs, pv.subrs, counts, pv.vsi); } catch (e) { ctr = []; }
    glyphs.push({ contours: ctr, width: 0 });
  }
  return { glyphs: glyphs, isVariable: !!vs, regionCounts: counts };
}
/* runCharstring باید vsindex پیش‌فرض Private را هم بداند */
var _run = runCharstring; runCharstring = function (cs, gs, ls, counts, vsi0) { return _run2(cs, gs, ls, counts, vsi0); };
function _run2(cs, gs, ls, counts, vsi0) {
  /* vsindex آغازین = Private؛ با جابه‌جایی آرایه، اندیس صفر همان را نشان دهد */
  var c2 = counts.slice(); if (vsi0 && counts[vsi0] !== undefined) { c2 = counts.slice(); c2[0] = counts[vsi0]; }
  return _run(cs, gs, ls, c2);
}

/* ---------------------------- نوشتن ---------------------------- */
function bytes() { var a = []; return { b: a, u8: function (v) { a.push(v & 255); }, u16: function (v) { a.push((v >> 8) & 255, v & 255); }, u32: function (v) { a.push((v >>> 24) & 255, (v >> 16) & 255, (v >> 8) & 255, v & 255); }, push: function (arr) { for (var i = 0; i < arr.length; i++) a.push(arr[i]); }, out: function () { return Uint8Array.from(a); } }; }
function index32(items) {
  var w = bytes(); w.u32(items.length); if (!items.length) return w.out();
  var total = 1; items.forEach(function (it) { total += it.length; }); var osz = total < 256 ? 1 : total < 65536 ? 2 : total < 16777216 ? 3 : 4; w.u8(osz);
  var off = 1; function wo(v) { for (var k = osz - 1; k >= 0; k--) w.u8((v >>> (8 * k)) & 255); } wo(off); items.forEach(function (it) { off += it.length; wo(off); }); items.forEach(function (it) { w.push(it); }); return w.out();
}
function t2num(n) { return FS.cff.t2num(n); }
function t2numF(v) { /* عدد Type2: صحیح یا ثابت 16.16 */
  if (Math.abs(v - R(v)) < 1e-6) return t2num(R(v));
  var f = R(v * 65536); return [255, (f >>> 24) & 255, (f >> 16) & 255, (f >> 8) & 255, f & 255];
}
function dnum(n) { return FS.cff.dnum(n); }
function dreal(x) { return FS.cff.dreal(x); }
function concat(parts) { var n = 0; parts.forEach(function (p) { n += p.length; }); var o = new Uint8Array(n), q = 0; parts.forEach(function (p) { o.set(p, q); q += p.length; }); return o; }

/* قطعه‌های Type2 یک گلیف (بزیهٔ مکعبی اصلی یا تبدیل از درجه‌دو) */
function segsFor(font, gi) {
  var g = font.glyphs[gi], cs = FS.cubic && FS.cubic.cffSegs(g); if (cs) return cs;
  return FS.cff.pathOf(FS.shape.outline(font, gi));
}
/* ساخت VarStore (ItemVariationStore با یک ItemVariationData بدون آیتم؛ ناحیه‌ها = supports مدل) */
function f2(v) { return Math.max(-32768, Math.min(32767, Math.round(v * 16384))) & 0xFFFF; }
function buildVarStore(axes, model) {
  var S = model.supports.length - 1, w = bytes();
  var regList = bytes(); regList.u16(axes.length); regList.u16(S);
  for (var s = 1; s <= S; s++) axes.forEach(function (ax) { var t = model.supports[s][ax.tag] || [0, 0, 0]; regList.u16(f2(t[0])); regList.u16(f2(t[1])); regList.u16(f2(t[2])); });
  var rl = regList.out(), data = bytes(); data.u16(0); data.u16(0); data.u16(S); for (var i = 0; i < S; i++) data.u16(i);
  var dd = data.out(), hdrLen = 2 + 4 + 2 + 4;
  w.u16(1); w.u32(hdrLen); w.u16(1); w.u32(hdrLen + rl.length); w.push(rl); w.push(dd);
  var body = w.out(), out = bytes(); out.u16(body.length); out.push(body); return out.out();
}

/* دستورهای یک گلیف برای یک master: [{op:[bytes], args:[n…]}] (فقط rmoveto/rlineto/rrcurveto) */
function opsOf(segs, maxArgs) {
  var ops = [], x = 0, y = 0;
  segs.forEach(function (c) {
    var m = c[0]; ops.push({ op: [21], args: [m.x - x, m.y - y] }); x = m.x; y = m.y;
    var i = 1;
    while (i < c.length) {
      if (c[i].t === 'L') { var a = []; while (i < c.length && c[i].t === 'L' && a.length + 2 <= maxArgs) { a.push(c[i].x - x, c[i].y - y); x = c[i].x; y = c[i].y; i++; } ops.push({ op: [5], args: a }); }
      else { var b = []; while (i < c.length && c[i].t === 'C' && b.length + 6 <= maxArgs) { var s = c[i]; b.push(s.x1 - x, s.y1 - y, s.x2 - s.x1, s.y2 - s.y1, s.x - s.x2, s.y - s.y2); x = s.x; y = s.y; i++; } ops.push({ op: [8], args: b }); }
    }
  });
  return ops;
}
function sigOf(segs) { return segs.map(function (c) { return c.map(function (s) { return s.t; }).join(''); }).join('|'); }

/* charstring یک گلیف؛ mv = null (ایستا) یا {model, segsByMaster:[…به ترتیب model.order]} */
function charstringStatic(font, gi, opts) {
  return FS.cff.charstring(font, gi, { hints: !!opts.hints, cff2: true });
}
function charstringVar(model, perMaster, GetDeltas) {
  var S = model.supports.length - 1, maxArgs = Math.max(6, Math.floor(480 / (S + 1)) - Math.floor(480 / (S + 1)) % 6);
  var opLists = perMaster.map(function (segs) { return opsOf(segs, maxArgs); }), base = opLists[0], out = [];
  base.forEach(function (op, oi) {
    var n = op.args.length, vals = [], j;
    for (j = 0; j < n; j++) vals.push(opLists.map(function (ol) { return [ol[oi].args[j]]; }));
    var dl = vals.map(function (v) { return GetDeltas(model, v); }); /* dl[j][s][0] */
    var j2 = 0;
    while (j2 < n) {
      var varies = function (jj) { for (var s = 1; s <= S; s++) if (Math.abs(dl[jj][s][0]) > 1e-9) return true; return false; };
      if (!varies(j2)) { out = out.concat(t2num(dl[j2][0][0])); j2++; continue; }
      var e = j2; while (e < n && varies(e)) e++; var run = e - j2;
      for (j = j2; j < e; j++) out = out.concat(t2num(dl[j][0][0]));
      for (j = j2; j < e; j++) for (var s2 = 1; s2 <= S; s2++) out = out.concat(t2numF(dl[j][s2][0]));
      out = out.concat(t2num(run), [16]); j2 = e;
    }
    out = out.concat(op.op);
  });
  return Uint8Array.from(out);
}

function topAndFont(upm, csOff, fdaOff, vsOff, privSize, privOff) {
  var t = []; if (upm !== 1000) { var r = dreal(1 / upm), z = dreal(0); t = t.concat(r, z, z, r, z, z, [12, 7]); }
  t = t.concat(dnum(csOff), [17], dnum(fdaOff), [12, 36]); if (vsOff) t = t.concat(dnum(vsOff), [24]);
  var fd = [].concat(dnum(privSize), dnum(privOff), [18]);
  return { top: Uint8Array.from(t), fd: Uint8Array.from(fd) };
}
function assemble(font, css, vsBytes, privBytes) {
  var upm = font.upm, dummy = topAndFont(upm, 0, 0, vsBytes ? 1 : 0, 0, 0), topLen = dummy.top.length, hdr = Uint8Array.from([2, 0, 5, (topLen >> 8) & 255, topLen & 255]);
  var gsub = index32([]), csIdx = index32(css), fdaLen = index32([dummy.fd]).length;
  var vsOff = vsBytes ? hdr.length + topLen + gsub.length : 0, csOff = hdr.length + topLen + gsub.length + (vsBytes ? vsBytes.length : 0), fdaOff = csOff + csIdx.length, privOff = fdaOff + fdaLen;
  var tf = topAndFont(upm, csOff, fdaOff, vsOff, privBytes.length, privOff), fda = index32([tf.fd]);
  return concat([hdr, tf.top, gsub, vsBytes || new Uint8Array(0), csIdx, fda, privBytes]);
}
function privateDict(font) {
  var pv = []; try { var A = FS.hint.analyze(font); if (A && A.stem) pv = pv.concat(dnum(A.stem), [10]); if (A && A.stemX) pv = pv.concat(dnum(A.stemX), [11]); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('cff2.js', e); }
  return Uint8Array.from(pv);
}
function buildCFF2(font, opts) { opts = opts || {}; var css = font.glyphs.map(function (g, i) { return charstringStatic(font, i, opts); }); return assemble(font, css, null, privateDict(font)); }

function wrapOTF(font, cff2, extraTables) {
  var ttf = FS.sfnt.buildFont(font), rt = FS.sfnt.readTables(ttf), T = {};
  Object.keys(rt.tables).forEach(function (k) { T[k] = rt.tables[k]; });
  ['glyf', 'loca', 'cvt ', 'fpgm', 'prep', 'gvar', 'cvar'].forEach(function (k) { delete T[k]; });
  var mp = new Uint8Array(6); mp[2] = 0x50; mp[4] = (font.glyphs.length >> 8) & 255; mp[5] = font.glyphs.length & 255; T.maxp = mp;
  var post = new Uint8Array(32); post.set(T.post.subarray(0, 32)); post[0] = 0; post[1] = 3; post[2] = 0; post[3] = 0; T.post = post;
  T['CFF2'] = cff2; if (extraTables) Object.keys(extraTables).forEach(function (k) { T[k] = extraTables[k]; });
  return FS.sfnt.buildSfnt(T, 'cff');
}
function toOTF2(font, opts) { opts = opts || { hints: true }; return wrapOTF(font, buildCFF2(font, opts)); }

/* ---- فونت متغیر CFF2 از Designspace ---- */
function checkCubicCompat(ds) {
  var base = ds.masters[ds.defIndex].font, issues = [], n = base.glyphs.length;
  ds.masters.forEach(function (m, mi) {
    if (mi === ds.defIndex) return; if (m.font.glyphs.length !== n) { issues.push({ master: m.name, glyph: '*', msg: 'تعداد گلیف‌ها فرق دارد' }); return; }
    for (var gi = 0; gi < n; gi++) {
      var a = base.glyphs[gi], b = m.font.glyphs[gi];
      if (a.name !== b.name) { issues.push({ master: m.name, glyph: a.name, msg: 'نام گلیف فرق دارد (' + b.name + ')' }); continue; }
      var sa = sigOf(segsFor(base, gi)), sb = sigOf(segsFor(m.font, gi));
      if (sa !== sb) issues.push({ master: m.name, glyph: a.name, msg: 'توپولوژی بزیه (تعداد/نوع قطعه‌ها) یکسان نیست' });
    }
  });
  return issues;
}
function buildVariable(ds, opts) {
  opts = opts || {}; var VF = FS.vf, base = ds.masters[ds.defIndex].font, issues = checkCubicCompat(ds);
  if (issues.length && !opts.force) { var e = new Error('masters not compatible'); e.issues = issues; throw e; }
  var axes = ds.axes, locs = ds.masters.map(function (m) { return VF.normLoc(axes, m.loc, false); }), model = VF.buildModel(axes, locs), S = model.supports.length - 1;
  /* charstring هر گلیف */
  var css = base.glyphs.map(function (g, gi) {
    var per = model.order.map(function (mi) { return segsFor(ds.masters[mi].font, gi); });
    return charstringVar(model, per, VF.getDeltas);
  });
  var vs = buildVarStore(axes, model), cff2 = assemble(base, css, vs, new Uint8Array(0));
  /* جدول‌های متغیر */
  var out = {}; Object.keys(base).forEach(function (k) { if (k !== 'glyphs' && k !== 'extra' && k !== 'names') out[k] = base[k]; });
  out.glyphs = base.glyphs; out.names = base.names.slice(); out.extra = {}; Object.keys(base.extra).forEach(function (k) { out.extra[k] = base.extra[k]; });
  ['hdmx', 'LTSH', 'VDMX', 'cvt ', 'fpgm', 'prep'].forEach(function (t) { delete out.extra[t]; });
  var fv = VF.buildFvar(ds, out); out.extra.fvar = fv.fvar;
  var av = VF.buildAvar(axes); if (av) out.extra.avar = av; else delete out.extra.avar;
  var advVec = { model: model, glyphs: base.glyphs.map(function (g, gi) { var vals = model.order.map(function (mi) { return [0, 0, ds.masters[mi].font.glyphs[gi].adv, 0, 0, 0, 0, 0]; }); return { deltas: VF.getDeltas(model, vals) }; }) };
  var hv = VF.buildHVAR(ds, advVec); if (hv) out.extra.HVAR = hv; else delete out.extra.HVAR;
  var mv = VF.buildMVAR(ds, model); if (mv) out.extra.MVAR = mv; else delete out.extra.MVAR;
  out.extra.STAT = VF.buildSTAT(ds, fv.nameIds, 2); delete out.extra.gvar; out.glyphs.forEach(function (g) { delete g.hint; delete g._hh; }); out.isVariable = true;
  return { bytes: wrapOTF(out, cff2), model: model, issues: issues, regions: S };
}

FS.cff2 = { parse: parse, build: buildCFF2, toOTF: toOTF2, buildVariable: buildVariable, checkCubicCompat: checkCubicCompat, buildVarStore: buildVarStore, _index32: index32 };
if (typeof module !== 'undefined') module.exports = FS;

/* ---------------------------- رابط ---------------------------- */
var A = root.StudioApp; if (!A || !root.document) return;
function T(a, b) { return A.T(a, b); }
function openLab() {
  var f = A.S.font; if (!f) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return; }
  var K = FS.kit, L = K.lab('🅾️ OTF CFF2', T('خروجی OpenType-CFF2', 'OpenType-CFF2 export'), 'otf2'); if (!L) return;
  var nCub = f.glyphs.filter(function (g) { return FS.cubic && FS.cubic.valid(g); }).length;
  L.body.innerHTML = '<section class="card"><div class="muted">' + T('CFF2 (OpenType ۱٫۸): بدون عرض در charstring، بدون endchar، با پشتیبانی blend برای فونت متغیر. بزیهٔ مکعبی اصلی (' + nCub + ' گلیف) بدون تبدیل نوشته می‌شود؛ بقیه از روی درجه‌دو به مکعبی ارتقا می‌یابند. فونت متغیر CFF2 را از «Variable Font Lab» بسازید.', 'CFF2 (OpenType 1.8): no widths in charstrings, no endchar, blend for variable fonts. Native cubic outlines (' + nCub + ' glyphs) are written untouched; others are elevated from quadratic. Build variable CFF2 from the Variable Font Lab.') + '</div><label class="chk"><input type="checkbox" id="o2H" checked> ' + T('stem hint پست‌اسکریپت', 'PostScript stem hints') + '</label><div class="row"><button class="b p" id="o2G">⬇ ' + T('ساخت و ذخیرهٔ OTF (CFF2)', 'Build & save OTF (CFF2)') + '</button></div><div id="o2O" class="muted"></div></section>';
  L.body.querySelector('#o2G').onclick = async function () { var o = L.body.querySelector('#o2O'); try { A.flushLayout && A.flushLayout(); var b = toOTF2(f, { hints: L.body.querySelector('#o2H').checked }); await A.Host.saveFile(b, FS.io.slug((f.names.filter(function (n) { return n.nid === 1; })[0] || { str: 'font' }).str) + '-CFF2.otf', 'font/otf'); o.textContent = '✔ ' + (b.length / 1024).toFixed(0) + ' KB'; } catch (e) { o.textContent = e.message; } };
}
var old = A.afterTools;
A.afterTools = function (m) { if (old) old(m); var d = document.createElement('details'); d.innerHTML = '<summary>🅾️ OTF CFF2</summary><button class="b p" id="o2Open">🅾️ OTF CFF2</button>'; m.appendChild(d); d.querySelector('#o2Open').onclick = openLab; };
root.StudioCff2 = { open: openLab };
})(typeof window !== 'undefined' ? window : globalThis);
