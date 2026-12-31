/* COLR v1 3.0.0 — رنگ نسخهٔ ۱ (OpenType COLRv1): گرادیان خطی/شعاعی/جاروبی، ترنسفورم، ترکیب (composite)، استفادهٔ مجدد
   مدل: font.colorDefs = { palette:[[r,g,b,a]], glyphs:{base:[[layer,idx]…]} (نسخهٔ ۰), v1:{ base: paintNode } }
   گره‌ها: solid | lin | rad | sweep | glyph | layers | colrglyph | translate | scale | rotate | skew | transform | composite
   خروجی: COLR نسخهٔ ۱ همراه رکوردهای نسخهٔ ۰ (بازگشت‌پذیر برای رندرکننده‌های قدیمی) + CPAL + ClipList */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
var R = Math.round;
var EXT = ['pad', 'repeat', 'reflect'];
var MODES = ['clear', 'src', 'dest', 'src_over', 'dest_over', 'src_in', 'dest_in', 'src_out', 'dest_out', 'src_atop', 'dest_atop', 'xor', 'plus', 'screen', 'overlay', 'darken', 'lighten', 'color_dodge', 'color_burn', 'hard_light', 'soft_light', 'difference', 'exclusion', 'multiply', 'hsl_hue', 'hsl_saturation', 'hsl_color', 'hsl_luminosity'];

/* ------------------------------ نوشتن ------------------------------ */
function B() { this.a = []; this.kids = []; }
B.prototype.u8 = function (v) { this.a.push(v & 255); return this; };
B.prototype.u16 = function (v) { this.a.push((v >> 8) & 255, v & 255); return this; };
B.prototype.i16 = function (v) { return this.u16(v & 0xFFFF); };
B.prototype.u32 = function (v) { this.a.push((v >>> 24) & 255, (v >> 16) & 255, (v >> 8) & 255, v & 255); return this; };
B.prototype.f2 = function (v) { return this.i16(Math.max(-32768, Math.min(32767, R(v * 16384)))); };
B.prototype.fix = function (v) { return this.u32((R(v * 65536)) | 0); };
B.prototype.off24 = function (child) { this.kids.push({ at: this.a.length, bytes: child }); this.a.push(0, 0, 0); return this; };
B.prototype.done = function () {
  var out = this.a.slice(), pos = out.length, i;
  this.kids.forEach(function (k) { k.pos = pos; pos += k.bytes.length; });
  this.kids.forEach(function (k) { out[k.at] = (k.pos >> 16) & 255; out[k.at + 1] = (k.pos >> 8) & 255; out[k.at + 2] = k.pos & 255; for (i = 0; i < k.bytes.length; i++) out.push(k.bytes[i]); });
  return out;
};

function nodeBox(node, names, v1, M, seen) { /* جعبهٔ حاصل از گلیف‌های درون گره (با ترنسفورم). null اگر خالی */
  if (!node) return null; var bb = null;
  function add(b) { if (!b) return; bb = bb ? [Math.min(bb[0], b[0]), Math.min(bb[1], b[1]), Math.max(bb[2], b[2]), Math.max(bb[3], b[3])] : b; }
  function mul(m, n) { return [m[0] * n[0] + m[2] * n[1], m[1] * n[0] + m[3] * n[1], m[0] * n[2] + m[2] * n[3], m[1] * n[2] + m[3] * n[3], m[0] * n[4] + m[2] * n[5] + m[4], m[1] * n[4] + m[3] * n[5] + m[5]]; }
  switch (node.t) {
    case 'glyph': { var gb = names.box(node.glyph); if (gb) { var xs = [], ys = []; [[gb[0], gb[1]], [gb[2], gb[1]], [gb[0], gb[3]], [gb[2], gb[3]]].forEach(function (p) { xs.push(M[0] * p[0] + M[2] * p[1] + M[4]); ys.push(M[1] * p[0] + M[3] * p[1] + M[5]); }); add([Math.min.apply(0, xs), Math.min.apply(0, ys), Math.max.apply(0, xs), Math.max.apply(0, ys)]); } break; }
    case 'layers': (node.layers || []).forEach(function (n) { add(nodeBox(n, names, v1, M, seen)); }); break;
    case 'colrglyph': if (v1[node.glyph] && !seen[node.glyph]) { seen[node.glyph] = 1; add(nodeBox(v1[node.glyph], names, v1, M, seen)); delete seen[node.glyph]; } break;
    case 'composite': add(nodeBox(node.src, names, v1, M, seen)); add(nodeBox(node.backdrop, names, v1, M, seen)); break;
    default: if (node.paint) add(nodeBox(node.paint, names, v1, mul(M, affineOf(node)), seen));
  }
  return bb;
}
function affineOf(n) { /* [xx,yx,xy,yy,dx,dy] */
  var rad = function (d) { return d * Math.PI / 180; }, cx = n.cx || 0, cy = n.cy || 0, m;
  switch (n.t) {
    case 'translate': return [1, 0, 0, 1, n.dx || 0, n.dy || 0];
    case 'scale': { var sx = n.sx === undefined ? 1 : n.sx, sy = n.sy === undefined ? sx : n.sy; return [sx, 0, 0, sy, cx - sx * cx, cy - sy * cy]; }
    case 'rotate': { var c = Math.cos(rad(n.angle || 0)), s = Math.sin(rad(n.angle || 0)); return [c, s, -s, c, cx - c * cx + s * cy, cy - s * cx - c * cy]; }
    case 'skew': { var tx = Math.tan(rad(-(n.ax || 0))), ty = Math.tan(rad(n.ay || 0)); return [1, ty, tx, 1, -tx * cy, -ty * cx]; }
    case 'transform': return n.m.slice();
  }
  return [1, 0, 0, 1, 0, 0];
}
function colorLine(stops, ext) {
  var w = new B(); w.u8(Math.max(0, EXT.indexOf(ext || 'pad'))); var st = stops.slice().sort(function (a, b) { return a.o - b.o; }); w.u16(st.length);
  st.forEach(function (s) { w.f2(s.o).u16(s.pal | 0).f2(s.alpha === undefined ? 1 : s.alpha); }); return w.done();
}
function fw(w, v) { return w.i16(R(v)); }
function serialize(node, ctx, depth) {
  if (depth > 64) throw new Error('عمق paint بیش از حد');
  var w = new B();
  switch (node.t) {
    case 'solid': w.u8(2).u16(node.pal | 0).f2(node.alpha === undefined ? 1 : node.alpha); return w.done();
    case 'lin': { var p0 = node.p0 || [0, 0], p1 = node.p1 || [0, 0], p2 = node.p2 || [p0[0] + (p1[1] - p0[1]), p0[1] - (p1[0] - p0[0])]; w.u8(4).off24(colorLine(node.stops, node.extend)); fw(w, p0[0]); fw(w, p0[1]); fw(w, p1[0]); fw(w, p1[1]); fw(w, p2[0]); fw(w, p2[1]); return w.done(); }
    case 'rad': { w.u8(6).off24(colorLine(node.stops, node.extend)); fw(w, node.c0[0]); fw(w, node.c0[1]); w.u16(R(node.r0 || 0)); fw(w, node.c1[0]); fw(w, node.c1[1]); w.u16(R(node.r1 || 0)); return w.done(); }
    case 'sweep': { w.u8(8).off24(colorLine(node.stops, node.extend)); fw(w, node.c[0]); fw(w, node.c[1]); w.f2((node.a0 || 0) / 180 - 1).f2((node.a1 === undefined ? 360 : node.a1) / 180 - 1); return w.done(); } /* زاویه‌های جاروبی با بایاس ۱٫۰ ذخیره می‌شوند (برای نمایش ۳۶۰°) */
    case 'glyph': { var gid = ctx.gid(node.glyph); w.u8(10).off24(serialize(node.paint, ctx, depth + 1)).u16(gid); return w.done(); }
    case 'colrglyph': w.u8(11).u16(ctx.gid(node.glyph)); return w.done();
    case 'layers': {
      var ls = node.layers || []; if (!ls.length) return serialize({ t: 'solid', pal: 0, alpha: 0 }, ctx, depth + 1);
      if (ls.length > 255) { var chunks = []; for (var i = 0; i < ls.length; i += 255) chunks.push({ t: 'layers', layers: ls.slice(i, i + 255) }); return serialize({ t: 'layers', layers: chunks }, ctx, depth + 1); }
      var first = ctx.layers.length; for (var k = 0; k < ls.length; k++) ctx.layers.push(null);
      for (k = 0; k < ls.length; k++) ctx.layers[first + k] = serialize(ls[k], ctx, depth + 1);
      w.u8(1).u8(ls.length).u32(first); return w.done();
    }
    case 'translate': w.u8(14).off24(serialize(node.paint, ctx, depth + 1)); fw(w, node.dx || 0); fw(w, node.dy || 0); return w.done();
    case 'scale': {
      var sx = node.sx === undefined ? 1 : node.sx, sy = node.sy === undefined ? sx : node.sy, around = node.cx !== undefined || node.cy !== undefined, uni = sx === sy;
      w.u8(around ? (uni ? 22 : 18) : (uni ? 20 : 16)).off24(serialize(node.paint, ctx, depth + 1)); w.f2(sx); if (!uni) w.f2(sy); if (around) { fw(w, node.cx || 0); fw(w, node.cy || 0); } return w.done();
    }
    case 'rotate': { var ar = node.cx !== undefined || node.cy !== undefined; w.u8(ar ? 26 : 24).off24(serialize(node.paint, ctx, depth + 1)).f2((node.angle || 0) / 180); if (ar) { fw(w, node.cx || 0); fw(w, node.cy || 0); } return w.done(); }
    case 'skew': { var as = node.cx !== undefined || node.cy !== undefined; w.u8(as ? 30 : 28).off24(serialize(node.paint, ctx, depth + 1)).f2((node.ax || 0) / 180).f2((node.ay || 0) / 180); if (as) { fw(w, node.cx || 0); fw(w, node.cy || 0); } return w.done(); }
    case 'transform': { var m = new B(); node.m.forEach(function (v) { m.fix(v); }); w.u8(12).off24(serialize(node.paint, ctx, depth + 1)).off24(m.done()); return w.done(); }
    case 'composite': { var mi = MODES.indexOf(node.mode || 'src_over'); w.u8(32).off24(serialize(node.src, ctx, depth + 1)).u8(mi < 0 ? 3 : mi).off24(serialize(node.backdrop, ctx, depth + 1)); return w.done(); }
  }
  throw new Error('نوع paint ناشناخته: ' + node.t);
}

function outlineBox(font, gi) { try { var cs = FS.shape.outline(font, gi), b = FS.sfnt.bboxOf(cs); return b ? [b.x0, b.y0, b.x1, b.y1] : null; } catch (e) { return null; } }

function build(font) {
  var d = font.colorDefs; if (!d) return null; var byName = {}; font.glyphs.forEach(function (g, i) { byName[g.name] = i; });
  var v1 = d.v1 || {}, v1names = Object.keys(v1).filter(function (n) { return byName[n] !== undefined && v1[n]; }).sort(function (a, b) { return byName[a] - byName[b]; });
  var bases = Object.keys(d.glyphs || {}).filter(function (n) { return byName[n] !== undefined && d.glyphs[n].length; }).sort(function (a, b) { return byName[a] - byName[b]; });
  if ((!bases.length && !v1names.length) || !d.palette.length) return null;
  /* ---- نسخهٔ ۰ ---- */
  var layers0 = [], recs = []; bases.forEach(function (n) { recs.push([byName[n], layers0.length, d.glyphs[n].length]); d.glyphs[n].forEach(function (l) { if (byName[l[0]] !== undefined) layers0.push([byName[l[0]], l[1]]); else recs[recs.length - 1][2]--; }); });
  var w = new B(); var hasV1 = v1names.length > 0;
  /* ---- نسخهٔ ۱ ---- */
  var ctx = { layers: [], gid: function (n) { if (byName[n] === undefined) throw new Error('گلیف «' + n + '» در فونت نیست'); return byName[n]; } };
  var bgl = null, layerList = null, clipList = null;
  if (hasV1) {
    var recsB = v1names.map(function (n) { return { gid: byName[n], bytes: serialize(v1[n], ctx, 0), name: n }; });
    var hdr = 4 + recsB.length * 6, bw = new B(); bw.u32(recsB.length); var pos = hdr, parts = [];
    recsB.forEach(function (r) { bw.u16(r.gid).u32(pos); pos += r.bytes.length; parts.push(r.bytes); }); var bo = bw.done(); parts.forEach(function (p) { bo = bo.concat(p); }); bgl = bo;
    if (ctx.layers.length) { var lw = new B(); lw.u32(ctx.layers.length); var lp = 4 + ctx.layers.length * 4; ctx.layers.forEach(function (l) { lw.u32(lp); lp += l.length; }); var lo = lw.done(); ctx.layers.forEach(function (l) { lo = lo.concat(l); }); layerList = lo; }
    var names = { box: function (n) { return byName[n] === undefined ? null : outlineBox(font, byName[n]); } }, clips = [];
    recsB.forEach(function (r) { var bb = nodeBox(v1[r.name], names, v1, [1, 0, 0, 1, 0, 0], {}); if (bb) clips.push({ gid: r.gid, box: [Math.floor(bb[0]), Math.floor(bb[1]), Math.ceil(bb[2]), Math.ceil(bb[3])] }); });
    if (clips.length) { var cw = new B(); cw.u8(1).u32(clips.length); var cb = [], cpos = 5 + clips.length * 7; clips.forEach(function (c) { cw.u16(c.gid).u16(c.gid); cw.a.push((cpos >> 16) & 255, (cpos >> 8) & 255, cpos & 255); var bw2 = new B(); bw2.u8(1); c.box.forEach(function (v) { bw2.i16(v); }); cb = cb.concat(bw2.a); cpos += 9; }); clipList = cw.a.concat(cb); }
  }
  var hdrLen = hasV1 ? 34 : 14, recBytes = recs.length * 6, layBytes = layers0.length * 4, baseRecOff = hdrLen, layRecOff = hdrLen + recBytes, cur = hdrLen + recBytes + layBytes;
  var bglOff = 0, llOff = 0, clOff = 0; if (bgl) { bglOff = cur; cur += bgl.length; } if (layerList) { llOff = cur; cur += layerList.length; } if (clipList) { clOff = cur; cur += clipList.length; }
  w.u16(hasV1 ? 1 : 0).u16(recs.length).u32(recs.length ? baseRecOff : 0).u32(layers0.length ? layRecOff : 0).u16(layers0.length);
  if (hasV1) w.u32(bglOff).u32(llOff).u32(clOff).u32(0).u32(0);
  recs.forEach(function (r) { w.u16(r[0]).u16(r[1]).u16(r[2]); }); layers0.forEach(function (l) { w.u16(l[0]).u16(l[1]); });
  var out = w.a.slice(); [bgl, layerList, clipList].forEach(function (x) { if (x) out = out.concat(x); });
  /* CPAL (یک پالت) */
  var p = []; var p16 = function (v) { p.push((v >> 8) & 255, v & 255); }, p32 = function (v) { p.push((v >>> 24) & 255, (v >> 16) & 255, (v >> 8) & 255, v & 255); };
  p16(0); p16(d.palette.length); p16(1); p16(d.palette.length); p32(14); p16(0); d.palette.forEach(function (c) { p.push(c[2], c[1], c[0], c[3] === undefined ? 255 : c[3]); });
  return { COLR: Uint8Array.from(out), CPAL: Uint8Array.from(p), v1: v1names.length };
}
function sync(font) { var d = font.colorDefs; if (!d) return; var r = build(font); if (!r) { delete font.extra.COLR; delete font.extra.CPAL; return; } font.extra.COLR = r.COLR; font.extra.CPAL = r.CPAL; }

/* ------------------------------ خواندن ------------------------------ */
function parseInto(font, defs, cl, cp) {
  var u8 = cl, dv = new DataView(u8.buffer, u8.byteOffset, u8.byteLength), ver = dv.getUint16(0); if (ver < 1) return;
  var bglO = dv.getUint32(14), llO = dv.getUint32(18), nm = function (g) { return font.glyphs[g] ? font.glyphs[g].name : null; };
  if (!bglO) return; defs.v1 = defs.v1 || {};
  function f2(o) { return dv.getInt16(o) / 16384; }
  function colorLine(o, varF) {
    var ext = EXT[dv.getUint8(o)] || 'pad', n = dv.getUint16(o + 1), stops = [], sz = varF ? 10 : 6;
    for (var i = 0; i < n; i++) { var q = o + 3 + i * sz; stops.push({ o: f2(q), pal: dv.getUint16(q + 2), alpha: f2(q + 4) }); } return { ext: ext, stops: stops };
  }
  var depth = 0;
  function paint(o) {
    if (++depth > 64) { depth--; throw new Error('deep'); }
    var f = dv.getUint8(o), varF = false, node;
    if (f !== 1 && f !== 11 && f !== 12 && f !== 32 && (f % 2) === 1 && f !== 11) { varF = true; f -= 1; }
    switch (f) {
      case 1: { var n = dv.getUint8(o + 1), first = dv.getUint32(o + 2), ls = []; for (var i = 0; i < n; i++) { var po = llO + dv.getUint32(llO + 4 + (first + i) * 4); ls.push(paint(po)); } node = { t: 'layers', layers: ls }; break; }
      case 2: node = { t: 'solid', pal: dv.getUint16(o + 1), alpha: f2(o + 3) }; break;
      case 4: { var c4 = colorLine(o + (dv.getUint8(o + 1) << 16 | dv.getUint16(o + 2)), varF); node = { t: 'lin', stops: c4.stops, extend: c4.ext, p0: [dv.getInt16(o + 4), dv.getInt16(o + 6)], p1: [dv.getInt16(o + 8), dv.getInt16(o + 10)], p2: [dv.getInt16(o + 12), dv.getInt16(o + 14)] }; break; }
      case 6: { var c6 = colorLine(o + (dv.getUint8(o + 1) << 16 | dv.getUint16(o + 2)), varF); node = { t: 'rad', stops: c6.stops, extend: c6.ext, c0: [dv.getInt16(o + 4), dv.getInt16(o + 6)], r0: dv.getUint16(o + 8), c1: [dv.getInt16(o + 10), dv.getInt16(o + 12)], r1: dv.getUint16(o + 14) }; break; }
      case 8: { var c8 = colorLine(o + (dv.getUint8(o + 1) << 16 | dv.getUint16(o + 2)), varF); node = { t: 'sweep', stops: c8.stops, extend: c8.ext, c: [dv.getInt16(o + 4), dv.getInt16(o + 6)], a0: (f2(o + 8) + 1) * 180, a1: (f2(o + 10) + 1) * 180 }; break; }
      case 10: { var sub = o + (dv.getUint8(o + 1) << 16 | dv.getUint16(o + 2)); node = { t: 'glyph', glyph: nm(dv.getUint16(o + 4)), paint: paint(sub) }; break; }
      case 11: node = { t: 'colrglyph', glyph: nm(dv.getUint16(o + 1)) }; break;
      case 12: { var s12 = o + (dv.getUint8(o + 1) << 16 | dv.getUint16(o + 2)), t12 = o + (dv.getUint8(o + 4) << 16 | dv.getUint16(o + 5)), m = []; for (var k = 0; k < 6; k++) m.push(dv.getInt32(t12 + k * 4) / 65536); node = { t: 'transform', m: m, paint: paint(s12) }; break; }
      default: {
        var sub2 = o + (dv.getUint8(o + 1) << 16 | dv.getUint16(o + 2)), pp = function () { return paint(sub2); };
        if (f === 14) node = { t: 'translate', dx: dv.getInt16(o + 4), dy: dv.getInt16(o + 6), paint: pp() };
        else if (f === 16) node = { t: 'scale', sx: f2(o + 4), sy: f2(o + 6), paint: pp() };
        else if (f === 18) node = { t: 'scale', sx: f2(o + 4), sy: f2(o + 6), cx: dv.getInt16(o + 8), cy: dv.getInt16(o + 10), paint: pp() };
        else if (f === 20) node = { t: 'scale', sx: f2(o + 4), paint: pp() };
        else if (f === 22) node = { t: 'scale', sx: f2(o + 4), cx: dv.getInt16(o + 6), cy: dv.getInt16(o + 8), paint: pp() };
        else if (f === 24) node = { t: 'rotate', angle: f2(o + 4) * 180, paint: pp() };
        else if (f === 26) node = { t: 'rotate', angle: f2(o + 4) * 180, cx: dv.getInt16(o + 6), cy: dv.getInt16(o + 8), paint: pp() };
        else if (f === 28) node = { t: 'skew', ax: f2(o + 4) * 180, ay: f2(o + 6) * 180, paint: pp() };
        else if (f === 30) node = { t: 'skew', ax: f2(o + 4) * 180, ay: f2(o + 6) * 180, cx: dv.getInt16(o + 8), cy: dv.getInt16(o + 10), paint: pp() };
        else if (f === 32) { var bd = o + (dv.getUint8(o + 5) << 16 | dv.getUint16(o + 6)); node = { t: 'composite', mode: MODES[dv.getUint8(o + 4)] || 'src_over', src: pp(), backdrop: paint(bd) }; }
        else throw new Error('paint format ' + f);
      }
    }
    depth--; return node;
  }
  var n = dv.getUint32(bglO), skipped = 0;
  for (var i = 0; i < n; i++) { var r = bglO + 4 + i * 6, name = nm(dv.getUint16(r)); if (!name) continue; try { depth = 0; defs.v1[name] = paint(bglO + dv.getUint32(r + 2)); } catch (e) { skipped++; } }
  if (skipped) defs.v1Skipped = skipped;
}

/* ------------------------------ رندر (پیش‌نمایش Canvas) ------------------------------ */
var BLEND = { screen: 'screen', overlay: 'overlay', darken: 'darken', lighten: 'lighten', color_dodge: 'color-dodge', color_burn: 'color-burn', hard_light: 'hard-light', soft_light: 'soft-light', difference: 'difference', exclusion: 'exclusion', multiply: 'multiply', hsl_hue: 'hue', hsl_saturation: 'saturation', hsl_color: 'color', hsl_luminosity: 'luminosity' };
var COMP = { src_over: 'source-over', dest_over: 'destination-over', src_in: 'source-in', dest_in: 'destination-in', src_out: 'source-out', dest_out: 'destination-out', src_atop: 'source-atop', dest_atop: 'destination-atop', xor: 'xor', plus: 'lighter', src: 'copy' };
function rgba(pal, idx, alpha) { var c = pal[idx] || [0, 0, 0, 255]; return 'rgba(' + c[0] + ',' + c[1] + ',' + c[2] + ',' + ((c[3] === undefined ? 255 : c[3]) / 255 * (alpha === undefined ? 1 : alpha)).toFixed(4) + ')'; }
function addStops(grad, stops, pal, from, to) { stops.slice().sort(function (a, b) { return a.o - b.o; }).forEach(function (s) { var o = from + s.o * (to - from); grad.addColorStop(Math.max(0, Math.min(1, o)), rgba(pal, s.pal, s.alpha)); }); }
/* ctx باید در دستگاه مختصات فونت (y رو به بالا: scale(s,-s)) تنظیم شده باشد. bounds: جعبهٔ بزرگ برای پر کردن */
function render(ctx, font, node, opts) {
  var D = font.colorDefs, pal = D.palette, byName = {}, mk = opts.canvas || function (w, h) { var c = document.createElement('canvas'); c.width = w; c.height = h; return c; };
  font.glyphs.forEach(function (g, i) { byName[g.name] = i; });
  var big = [-4 * font.upm, -4 * font.upm, 8 * font.upm, 8 * font.upm], pathCache = {};
  function pathOfGlyph(n) { if (pathCache[n]) return pathCache[n]; var gi = byName[n]; if (gi === undefined) return null; var cs = FS.shape.outline(font, gi); return (pathCache[n] = new Path2D(FS.geom.pathD(cs, false))); }
  function ext(ctxg, stops, extend, makeGrad) {
    /* repeat/reflect: تکرار ایستگاه‌ها روی چند دوره */
    if (extend === 'pad' || !extend) { var g = makeGrad(0, 1); addStops(g, stops, pal, 0, 1); return g; }
    var K = 6, g2 = makeGrad(-K, K + 1), total = 2 * K + 1; for (var k = -K; k <= K; k++) { var rev = extend === 'reflect' && (((k % 2) + 2) % 2 === 1); stops.slice().sort(function (a, b) { return a.o - b.o; }).forEach(function (s) { var o = rev ? 1 - s.o : s.o; g2.addColorStop(Math.max(0, Math.min(1, (k + K + o) / total)), rgba(pal, s.pal, s.alpha)); }); }
    return g2;
  }
  function fillAll(style) { ctx.fillStyle = style; ctx.fillRect(big[0], big[1], big[2] - big[0], big[3] - big[1]); }
  function paint(nd, depth) {
    if (depth > 64 || !nd) return;
    switch (nd.t) {
      case 'solid': fillAll(rgba(pal, nd.pal, nd.alpha)); break;
      case 'lin': {
        var p0 = nd.p0, p1 = nd.p1, p2 = nd.p2 || [p0[0] + (p1[1] - p0[1]), p0[1] - (p1[0] - p0[0])];
        var dx = p2[0] - p0[0], dy = p2[1] - p0[1], l = Math.hypot(dx, dy), p3 = p1;
        if (l > 1e-9) { var nx = -dy / l, ny = dx / l, t = (p1[0] - p0[0]) * nx + (p1[1] - p0[1]) * ny; p3 = [p0[0] + nx * t, p0[1] + ny * t]; }
        if (Math.hypot(p3[0] - p0[0], p3[1] - p0[1]) < 1e-9) { var last = nd.stops.slice().sort(function (a, b) { return a.o - b.o; }); fillAll(rgba(pal, last[last.length - 1].pal, last[last.length - 1].alpha)); break; }
        var vx = p3[0] - p0[0], vy = p3[1] - p0[1];
        fillAll(ext(ctx, nd.stops, nd.extend, function (a, b) { return ctx.createLinearGradient(p0[0] + vx * a, p0[1] + vy * a, p0[0] + vx * b, p0[1] + vy * b); })); break;
      }
      case 'rad': {
        var c0 = nd.c0, c1 = nd.c1, r0 = nd.r0 || 0, r1 = nd.r1 || 0;
        fillAll(ext(ctx, nd.stops, nd.extend, function (a, b) { return ctx.createRadialGradient(c0[0] + (c1[0] - c0[0]) * a, c0[1] + (c1[1] - c0[1]) * a, Math.max(0, r0 + (r1 - r0) * a), c0[0] + (c1[0] - c0[0]) * b, c0[1] + (c1[1] - c0[1]) * b, Math.max(0, r0 + (r1 - r0) * b)); })); break;
      }
      case 'sweep': {
        var a0 = nd.a0 || 0, a1 = nd.a1 === undefined ? 360 : nd.a1, span = a1 - a0, st = nd.stops.slice().sort(function (a, b) { return a.o - b.o; });
        /* گرادیان مخروطی بوم در فضای کاربری، زاویه را از +x به سمت +y می‌شمارد؛ فضای کاربری ما مختصات فونت (y بالا) است، پس همان خلاف‌ساعتگرد COLR است */
        var g = ctx.createConicGradient(a0 * Math.PI / 180, nd.c[0], nd.c[1]), frac = Math.max(1e-6, Math.min(1, Math.abs(span) / 360));
        if (span < 0) { st = st.map(function (s) { return { o: 1 - s.o, pal: s.pal, alpha: s.alpha }; }).sort(function (a, b) { return a.o - b.o; }); }
        g.addColorStop(0, rgba(pal, st[0].pal, st[0].alpha)); st.forEach(function (s) { g.addColorStop(Math.min(1, s.o * frac), rgba(pal, s.pal, s.alpha)); }); g.addColorStop(Math.min(1, frac), rgba(pal, st[st.length - 1].pal, st[st.length - 1].alpha)); if (frac < 1) g.addColorStop(1, rgba(pal, st[st.length - 1].pal, st[st.length - 1].alpha));
        fillAll(g); break;
      }
      case 'glyph': { var p = pathOfGlyph(nd.glyph); if (!p) break; ctx.save(); ctx.clip(p); paint(nd.paint, depth + 1); ctx.restore(); break; }
      case 'layers': (nd.layers || []).forEach(function (n) { paint(n, depth + 1); }); break;
      case 'colrglyph': if (D.v1 && D.v1[nd.glyph]) paint(D.v1[nd.glyph], depth + 1); break;
      case 'composite': {
        var cw = opts.w, ch = opts.h, cb = mk(cw, ch), cs = mk(cw, ch), tr = ctx.getTransform(); var xb = cb.getContext('2d'), xs = cs.getContext('2d');
        function sub(c2d, node2) { c2d.setTransform(tr); var save = ctx; ctx = c2d; try { paint(node2, depth + 1); } finally { ctx = save; } }
        sub(xb, nd.backdrop); sub(xs, nd.src);
        var m = nd.mode || 'src_over', op = BLEND[m] || COMP[m] || 'source-over'; ctx.save(); ctx.setTransform(1, 0, 0, 1, 0, 0); ctx.drawImage(cb, 0, 0);
        if (m === 'clear') { /* خنثی */ } else if (m === 'dest') { /* فقط پس‌زمینه */ } else { ctx.globalCompositeOperation = op; ctx.drawImage(cs, 0, 0); } ctx.restore(); break;
      }
      default: {
        if (!nd.paint) break; ctx.save(); var M = affineOf(nd); ctx.transform(M[0], M[1], M[2], M[3], M[4], M[5]); paint(nd.paint, depth + 1); ctx.restore();
      }
    }
  }
  paint(node, 0);
}

FS.colr1 = { build: build, sync: sync, parseInto: parseInto, render: render, affineOf: affineOf, nodeBox: nodeBox, MODES: MODES };
if (typeof module !== 'undefined') module.exports = FS;

/* ============================ رابط: Color v1 ============================ */
var A = root.StudioApp; if (!A || !root.document) return;
function T(a, b) { return A.T(a, b); }
function esc(x) { return A.esc(String(x)); }
function hexOf(c) { return '#' + [c[0], c[1], c[2]].map(function (v) { return ('0' + v.toString(16)).slice(-2); }).join(''); }
function fromHex(h) { return [parseInt(h.slice(1, 3), 16), parseInt(h.slice(3, 5), 16), parseInt(h.slice(5, 7), 16)]; }

function presetNode(kind, glyph, box, o) {
  var w = box[2] - box[0], h = box[3] - box[1], cx = Math.round((box[0] + box[2]) / 2), cy = Math.round((box[1] + box[3]) / 2), stops = [{ o: 0, pal: o.a }, { o: 1, pal: o.b }];
  if (o.c !== undefined && o.c >= 0) stops = [{ o: 0, pal: o.a }, { o: 0.5, pal: o.c }, { o: 1, pal: o.b }];
  var ang = (o.angle || 0) * Math.PI / 180, vx = Math.sin(ang), vy = Math.cos(ang), L = Math.abs(w * vx) + Math.abs(h * vy), p0 = [Math.round(cx - vx * L / 2), Math.round(cy - vy * L / 2)], p1 = [Math.round(cx + vx * L / 2), Math.round(cy + vy * L / 2)];
  var fill;
  if (kind === 'rad') fill = { t: 'rad', c0: [cx, cy], r0: 0, c1: [cx, cy], r1: Math.round(Math.max(w, h) * 0.75), stops: stops, extend: 'pad' };
  else if (kind === 'sweep') fill = { t: 'sweep', c: [cx, cy], a0: 0, a1: 360, stops: stops, extend: 'pad' };
  else fill = { t: 'lin', p0: p0, p1: p1, stops: stops, extend: 'pad' };
  var main = { t: 'glyph', glyph: glyph, paint: fill };
  if (kind === 'shadow') { var sh = Math.round(Math.max(w, h) * 0.04); return { t: 'layers', layers: [{ t: 'translate', dx: sh, dy: -sh, paint: { t: 'glyph', glyph: glyph, paint: { t: 'solid', pal: o.shadow, alpha: 0.4 } } }, { t: 'glyph', glyph: glyph, paint: { t: 'lin', p0: p0, p1: p1, stops: stops, extend: 'pad' } }] }; }
  return main;
}

function openLab() {
  if (!A.S.font) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return; }
  var f = A.S.font, K = FS.kit, L = K.lab('🌈 Color v1', T('فونت رنگی COLRv1: گرادیان، ترنسفورم، ترکیب', 'COLRv1 color: gradients, transforms, compositing'), 'c1'); if (!L) return;
  if (!f.colorDefs) f.colorDefs = FS.color.parse(f); var D = f.colorDefs; if (!D.v1) D.v1 = {}; if (!D.palette.length) D.palette = [[220, 38, 38, 255], [37, 99, 235, 255], [250, 204, 21, 255], [20, 20, 20, 255]];
  var st = { base: (f.glyphs.filter(function (g) { return g.unicodes && g.unicodes.indexOf(0x41) >= 0; })[0] || f.glyphs[1] || f.glyphs[0]).name, kind: 'lin', a: 0, b: 1, c: -1, angle: 0, shadow: Math.min(3, D.palette.length - 1), chars: '' };
  function gi(n) { for (var i = 0; i < f.glyphs.length; i++) if (f.glyphs[i].name === n) return i; return -1; }
  function resolve(v) { v = v.trim(); if (gi(v) >= 0) return v; if (v.length >= 1) { var cp = v.codePointAt(0); for (var i = 0; i < f.glyphs.length; i++) if (f.glyphs[i].unicodes && f.glyphs[i].unicodes.indexOf(cp) >= 0) return f.glyphs[i].name; } return null; }
  function boxOf(n) { var i = gi(n); return (i >= 0 && outlineBox(f, i)) || [0, 0, f.upm, f.upm]; }
  function dirty() { K.touchLayout(); }
  function palOpts(sel, none) { return (none ? '<option value="-1"' + (sel < 0 ? ' selected' : '') + '>—</option>' : '') + D.palette.map(function (c, i) { return '<option value="' + i + '"' + (i === sel ? ' selected' : '') + '>' + i + ' ' + hexOf(c) + '</option>'; }).join(''); }
  function preview(cv) {
    var ctx = cv.getContext('2d'), W = cv.width, H = cv.height, node = D.v1[st.base]; ctx.clearRect(0, 0, W, H); if (!node) { ctx.fillStyle = '#888'; ctx.font = '14px sans-serif'; ctx.fillText(T('برای این گلیف paint نسخهٔ ۱ تعریف نشده', 'No v1 paint for this glyph'), 12, 24); return; }
    var s = H / (f.upm * 1.3), ox = (W - f.upm * s) / 2; ctx.save(); ctx.setTransform(s, 0, 0, -s, ox, H * 0.78); try { render(ctx, f, node, { w: W, h: H }); } catch (e) { ctx.restore(); ctx.fillStyle = '#c33'; ctx.fillText(e.message, 8, 20); return; } ctx.restore();
  }
  function paint() {
    var node = D.v1[st.base], json = node ? JSON.stringify(node, null, 1) : '';
    L.body.innerHTML = '<section class="card"><b>' + T('پالت (مشترک با Color Glyphs)', 'Palette (shared with Color Glyphs)') + '</b><div class="row" style="flex-wrap:wrap" dir="ltr">' + D.palette.map(function (c, i) { return '<label class="f" style="min-width:64px">' + i + '<input type="color" data-pc="' + i + '" value="' + hexOf(c) + '" style="width:54px"></label>'; }).join('') + '<button class="b" id="c1Add">＋</button></div></section>' +
      '<section class="card"><div class="row" style="flex-wrap:wrap"><label class="f">' + T('گلیف پایه (نام یا حرف)', 'Base glyph (name or char)') + '<input id="c1G" dir="ltr" value="' + esc(st.base) + '" style="width:120px"></label><button class="b" id="c1Go">↻</button></div>' +
      '<canvas id="c1Cv" width="420" height="260" style="width:100%;max-height:260px;border:1px solid #8883;border-radius:8px;background:repeating-conic-gradient(#8881 0 25%,transparent 0 50%) 0 0/16px 16px"></canvas>' + (D.v1Skipped ? '<div class="muted">' + T('بعضی paintهای فایل اصلی خوانده نشد: ', 'Some paints in the source file could not be read: ') + D.v1Skipped + '</div>' : '') + '</section>' +
      '<section class="card"><b>' + T('ساخت سریع', 'Quick build') + '</b><div class="row" style="flex-wrap:wrap"><label class="f">' + T('نوع', 'Type') + '<select id="c1K"><option value="lin"' + (st.kind === 'lin' ? ' selected' : '') + '>' + T('گرادیان خطی', 'Linear') + '</option><option value="rad"' + (st.kind === 'rad' ? ' selected' : '') + '>' + T('گرادیان شعاعی', 'Radial') + '</option><option value="sweep"' + (st.kind === 'sweep' ? ' selected' : '') + '>' + T('جاروبی (Sweep)', 'Sweep') + '</option><option value="shadow"' + (st.kind === 'shadow' ? ' selected' : '') + '>' + T('سایه + گرادیان', 'Shadow + gradient') + '</option></select></label>' +
      '<label class="f">' + T('رنگ A', 'Color A') + '<select id="c1A">' + palOpts(st.a) + '</select></label><label class="f">' + T('رنگ میانی', 'Middle') + '<select id="c1C">' + palOpts(st.c, true) + '</select></label><label class="f">' + T('رنگ B', 'Color B') + '<select id="c1B">' + palOpts(st.b) + '</select></label><label class="f">' + T('زاویهٔ خطی (°)', 'Linear angle (°)') + '<input id="c1An" type="number" value="' + st.angle + '" style="width:70px"></label><label class="f">' + T('رنگ سایه', 'Shadow color') + '<select id="c1S">' + palOpts(st.shadow) + '</select></label></div>' +
      '<div class="row"><button class="b p" id="c1Make">' + T('اعمال روی این گلیف', 'Apply to this glyph') + '</button><button class="b" id="c1Del">' + T('حذف paint این گلیف', 'Remove paint') + '</button></div>' +
      '<label class="f">' + T('اعمال روی چند حرف (مثلاً ABC یا حروف فارسی)', 'Apply to many characters (e.g. ABC)') + '<input id="c1Chars" dir="auto" value="' + esc(st.chars) + '"></label><button class="b" id="c1Many">' + T('اعمال روی همهٔ حروف بالا', 'Apply to all listed characters') + '</button><div id="c1Out" class="muted"></div></section>' +
      '<section class="card"><b>' + T('ویرایش مستقیم درخت paint (JSON)', 'Edit paint tree directly (JSON)') + '</b><div class="muted" dir="ltr">solid · lin · rad · sweep · glyph · layers · colrglyph · translate · scale · rotate · skew · transform · composite</div><textarea id="c1J" dir="ltr" rows="10" style="font:11px monospace;width:100%">' + esc(json) + '</textarea><button class="b p" id="c1Apply">' + T('اعمال JSON', 'Apply JSON') + '</button><div id="c1JE" class="muted"></div><div class="muted">' + T('خروجی: COLR نسخهٔ ۱ همراه رکوردهای نسخهٔ ۰ و ClipList. رندرکننده‌ای که v1 را نشناسد، لایه‌های نسخهٔ ۰ (اگر در Color Glyphs تعریف کرده‌اید) یا خود گلیف را نشان می‌دهد.', 'Output: COLR v1 plus v0 records and a ClipList. Renderers without v1 support fall back to v0 layers (if defined in Color Glyphs) or the plain glyph.') + '</div></section>';
    var q = function (id) { return L.body.querySelector('#' + id); };
    preview(q('c1Cv'));
    L.body.querySelectorAll('[data-pc]').forEach(function (inp) { inp.onchange = function () { var c = fromHex(inp.value), old = D.palette[+inp.dataset.pc]; D.palette[+inp.dataset.pc] = [c[0], c[1], c[2], old[3] === undefined ? 255 : old[3]]; dirty(); preview(q('c1Cv')); }; });
    q('c1Add').onclick = function () { D.palette.push([128, 128, 128, 255]); dirty(); paint(); };
    q('c1Go').onclick = q('c1G').onchange = function () { var n = resolve(q('c1G').value); if (!n) { A.toast(T('گلیف پیدا نشد', 'Glyph not found')); return; } st.base = n; paint(); };
    function readForm() { st.kind = q('c1K').value; st.a = +q('c1A').value; st.b = +q('c1B').value; st.c = +q('c1C').value; st.angle = +q('c1An').value || 0; st.shadow = +q('c1S').value; st.chars = q('c1Chars').value; }
    q('c1Make').onclick = function () { readForm(); D.v1[st.base] = presetNode(st.kind, st.base, boxOf(st.base), st); dirty(); paint(); };
    q('c1Del').onclick = function () { delete D.v1[st.base]; dirty(); paint(); };
    q('c1Many').onclick = function () { readForm(); var n = 0, miss = []; Array.from(st.chars).forEach(function (ch) { var g = resolve(ch); if (!g) { if (ch.trim()) miss.push(ch); return; } D.v1[g] = presetNode(st.kind, g, boxOf(g), st); n++; }); dirty(); q('c1Out').textContent = n + ' ' + T('گلیف رنگی شد', 'glyphs colored') + (miss.length ? ' · ' + T('پیدا نشد: ', 'not found: ') + miss.join(' ') : ''); preview(q('c1Cv')); };
    q('c1Apply').onclick = function () {
      var out = q('c1JE'); try {
        var node = JSON.parse(q('c1J').value), tmp = { glyphs: f.glyphs, upm: f.upm, extra: {}, colorDefs: { palette: D.palette, glyphs: {}, v1: {} } }; tmp.colorDefs.v1[st.base] = node; var r = build(tmp); if (!r) throw new Error('paint خالی'); D.v1[st.base] = node; dirty(); out.textContent = '✔'; paint();
      } catch (e) { out.innerHTML = '<b style="color:#c33">' + esc(e.message) + '</b>'; }
    };
  }
  paint();
}
var oldAT = A.afterTools;
A.afterTools = function (m) { if (oldAT) oldAT(m); var d = document.createElement('details'); d.innerHTML = '<summary>🌈 Color v1 (COLRv1)</summary><button class="b p" id="c1Open">🌈 Color v1</button>'; m.appendChild(d); d.querySelector('#c1Open').onclick = openLab; };
root.StudioColr1 = { open: openLab };
})(typeof window !== 'undefined' ? window : globalThis);
