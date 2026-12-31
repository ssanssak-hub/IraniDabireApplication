/* Variable Font Lab + Designspace/Master Manager (موتور) — نسخهٔ 2.0.0
   ds = { axes:[{tag,name,min,def,max,map:[[from,to],...]}], masters:[{name,font,loc:{tag:value}}], instances:[{name,loc}] }
   مدل تغییر دقیقاً همان الگوریتم fontTools.varLib.models است (supports + deltaWeights). */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
function be16(v) { return [(v >> 8) & 255, v & 255]; }
function fx(v) { return Math.round(v * 65536) | 0; }
function f2(v) { var x = Math.round(v * 16384); return Math.max(-32768, Math.min(32767, x)); }
function u32(v) { return [(v >>> 24) & 255, (v >>> 16) & 255, (v >>> 8) & 255, v & 255]; }
function tagB(t) { var o = []; for (var i = 0; i < 4; i++) o.push((t.charCodeAt(i) || 32) & 255); return o; }
function cat(parts) { var n = 0; parts.forEach(function (p) { n += p.length; }); var o = new Uint8Array(n), q = 0; parts.forEach(function (p) { o.set(p, q); q += p.length; }); return o; }

/* ---------- نرمال‌سازی ---------- */
function normAxis(ax, v) {
  v = Math.max(ax.min, Math.min(ax.max, v));
  var n = v < ax.def ? (v - ax.def) / (ax.def - ax.min) : v > ax.def ? (v - ax.def) / (ax.max - ax.def) : 0;
  if (ax.map && ax.map.length) { /* avar: نگاشت قطعه‌ای روی مقدار نرمال */ var m = ax.map.slice().sort(function (a, b) { return a[0] - b[0]; }); if (n <= m[0][0]) return m[0][1] + (n - m[0][0]); for (var i = 1; i < m.length; i++) if (n <= m[i][0]) { var a = m[i - 1], b = m[i]; return a[1] + (b[1] - a[1]) * (n - a[0]) / (b[0] - a[0]); } return m[m.length - 1][1] + (n - m[m.length - 1][0]); }
  return n;
}
/* مقدار نرمال بدون avar (برای مکان‌های مسترها) */
function normPlain(ax, v) { var c = { min: ax.min, def: ax.def, max: ax.max }; return normAxis(c, v); }
function normLoc(axes, loc, useAvar) { var o = {}; axes.forEach(function (ax) { var v = loc[ax.tag] === undefined ? ax.def : loc[ax.tag]; var n = useAvar ? normAxis(ax, v) : normPlain(ax, v); if (n) o[ax.tag] = n; }); return o; }

/* ---------- مدل تغییر ---------- */
function supportScalar(loc, support) {
  var s = 1;
  for (var axis in support) {
    var lo = support[axis][0], pk = support[axis][1], up = support[axis][2], v = loc[axis] || 0;
    if (pk === 0) continue; if (v === pk) continue; if (v <= lo || up <= v) return 0;
    s *= v < pk ? (v - lo) / (pk - lo) : (v - up) / (pk - up);
  }
  return s;
}
function sortKey(locs, axisOrder) {
  var axisPoints = {}; locs.forEach(function (l) { var ks = Object.keys(l); if (ks.length === 1) { (axisPoints[ks[0]] = axisPoints[ks[0]] || { 0: 1 })[l[ks[0]]] = 1; } });
  return function (loc) {
    var ks = Object.keys(loc), rank = ks.length, on = ks.filter(function (a) { return axisPoints[a] && axisPoints[a][loc[a]]; }).length;
    var ordered = axisOrder.filter(function (a) { return loc[a] !== undefined; }).concat(ks.filter(function (a) { return axisOrder.indexOf(a) < 0; }).sort());
    return [rank, -on, ordered.map(function (a) { var i = axisOrder.indexOf(a); return i < 0 ? 65536 : i; }), ordered, ordered.map(function (a) { return loc[a] < 0 ? -1 : loc[a] > 0 ? 1 : 0; }), ordered.map(function (a) { return Math.abs(loc[a]); })];
  };
}
function cmpArr(a, b) { for (var i = 0; i < Math.min(a.length, b.length); i++) { var x = a[i], y = b[i]; if (Array.isArray(x)) { var c = cmpArr(x, y); if (c) return c; } else if (x < y) return -1; else if (x > y) return 1; } return a.length - b.length; }
function buildModel(axes, masterLocs /* normalized, one must be {} */) {
  var order = axes.map(function (a) { return a.tag; }), key = sortKey(masterLocs, order);
  var idx = masterLocs.map(function (_, i) { return i; }).sort(function (a, b) { return cmpArr(key(masterLocs[a]), key(masterLocs[b])); });
  var locs = idx.map(function (i) { return masterLocs[i]; });
  if (Object.keys(locs[0]).length) throw new Error('No default master');
  var mn = {}, mx = {}; locs.forEach(function (l) { Object.keys(l).forEach(function (k) { mn[k] = Math.min(l[k], mn[k] === undefined ? l[k] : mn[k]); mx[k] = Math.max(l[k], mx[k] === undefined ? l[k] : mx[k]); }); });
  var regions = locs.map(function (l) { var r = {}; Object.keys(l).forEach(function (a) { r[a] = l[a] > 0 ? [0, l[a], mx[a]] : [mn[a], l[a], 0]; }); return r; });
  regions.forEach(function (region, i) {
    var la = Object.keys(region);
    for (var p = 0; p < i; p++) {
      var pr = regions[p], pk = Object.keys(pr); if (pk.length !== la.length || !pk.every(function (a) { return region[a]; })) continue;
      var rel = la.every(function (a) { var l = region[a][0], pe = region[a][1], u = region[a][2], pv = pr[a][1]; return pv === pe || (l < pv && pv < u); }); if (!rel) continue;
      var best = {}, bestR = -1;
      pk.forEach(function (a) { var val = pr[a][1], lo = region[a][0], lv = region[a][1], up = region[a][2], nl = lo, nu = up, ratio; if (val < lv) { nl = val; ratio = (val - lv) / (lo - lv); } else if (lv < val) { nu = val; ratio = (val - lv) / (up - lv); } else return; if (ratio > bestR) { best = {}; bestR = ratio; } if (ratio === bestR) best[a] = [nl, lv, nu]; });
      Object.keys(best).forEach(function (a) { region[a] = best[a]; });
    }
  });
  var dw = locs.map(function (l, i) { var w = {}; for (var j = 0; j < i; j++) { var s = supportScalar(l, regions[j]); if (s) w[j] = s; } return w; });
  return { order: idx, locs: locs, supports: regions, deltaWeights: dw };
}
function getDeltas(model, vals /* in sorted order, each = array of numbers */) {
  var out = [];
  vals.forEach(function (v, i) { var d = v.slice(); Object.keys(model.deltaWeights[i]).forEach(function (j) { var w = model.deltaWeights[i][j], o = out[j]; for (var k = 0; k < d.length; k++) d[k] -= o[k] * w; }); out.push(d); });
  return out;
}

/* ---------- هماهنگی مسترها ---------- */
function flatPts(g) { var o = []; g.contours.forEach(function (c) { c.forEach(function (p) { o.push(p); }); }); return o; }
function checkCompat(ds) {
  var base = ds.masters[ds.defIndex].font, issues = [], n = base.glyphs.length;
  ds.masters.forEach(function (m, mi) {
    if (mi === ds.defIndex) return; var f = m.font;
    if (f.glyphs.length !== n) { issues.push({ master: m.name, glyph: '*', msg: 'تعداد گلیف‌ها متفاوت است (' + f.glyphs.length + ' / ' + n + ')' }); return; }
    for (var i = 0; i < n; i++) {
      var a = base.glyphs[i], b = f.glyphs[i];
      if (a.name !== b.name) { issues.push({ master: m.name, glyph: a.name, gi: i, msg: 'نام گلیف متفاوت: ' + b.name }); continue; }
      if (a.contours.length !== b.contours.length) { issues.push({ master: m.name, glyph: a.name, gi: i, msg: 'تعداد کانتور ' + a.contours.length + ' ≠ ' + b.contours.length }); continue; }
      for (var c = 0; c < a.contours.length; c++) {
        var ca = a.contours[c], cb = b.contours[c];
        if (ca.length !== cb.length) { issues.push({ master: m.name, glyph: a.name, gi: i, msg: 'کانتور ' + (c + 1) + ': تعداد نقطه ' + ca.length + ' ≠ ' + cb.length }); break; }
        var bad = -1; for (var p = 0; p < ca.length; p++) if (!!ca[p].on !== !!cb[p].on) { bad = p; break; }
        if (bad >= 0) { issues.push({ master: m.name, glyph: a.name, gi: i, msg: 'کانتور ' + (c + 1) + ': نوع نقطهٔ ' + (bad + 1) + ' (on/off) فرق دارد' }); break; }
      }
    }
  });
  return issues;
}

/* ---------- ساخت دادهٔ هر گلیف ---------- */
function glyphVectors(ds) {
  var base = ds.masters[ds.defIndex].font, n = base.glyphs.length, axes = ds.axes;
  var locs = ds.masters.map(function (m) { return normLoc(axes, m.loc, false); });
  var model = buildModel(axes, locs), res = [];
  for (var gi = 0; gi < n; gi++) {
    var vecs = model.order.map(function (mi) { var g = ds.masters[mi].font.glyphs[gi], pts = flatPts(g), v = []; pts.forEach(function (p) { v.push(p.x, p.y); }); /* phantom: lsb-pt, adv-pt, top, bottom */ v.push(0, 0, g.adv, 0, 0, 0, 0, 0); return v; });
    res.push({ model: model, deltas: getDeltas(model, vecs), npts: vecs[0].length / 2 - 4 });
  }
  return { model: model, glyphs: res };
}

/* ---------- gvar ---------- */
function packDeltas(vals) {
  var out = [], i = 0, n = vals.length;
  while (i < n) {
    var v = vals[i];
    if (v === 0) { var j = i; while (j < n && vals[j] === 0 && j - i < 64) j++; out.push(0x80 | (j - i - 1)); i = j; }
    else if (v >= -128 && v <= 127) { var j2 = i; while (j2 < n && vals[j2] >= -128 && vals[j2] <= 127 && j2 - i < 64 && !(vals[j2] === 0 && j2 + 1 < n && vals[j2 + 1] === 0)) j2++; out.push(j2 - i - 1); for (var k = i; k < j2; k++) out.push(vals[k] & 255); i = j2; }
    else { var j3 = i; while (j3 < n && (vals[j3] < -128 || vals[j3] > 127) && j3 - i < 64) j3++; out.push(0x40 | (j3 - i - 1)); for (var k2 = i; k2 < j3; k2++) out.push((vals[k2] >> 8) & 255, vals[k2] & 255); i = j3; }
  }
  return out;
}
function buildGvar(ds, vec) {
  var axes = ds.axes, n = vec.glyphs.length, model = vec.model, blobs = [];
  for (var gi = 0; gi < n; gi++) {
    var gl = vec.glyphs[gi], tuples = [];
    for (var s = 1; s < model.supports.length; s++) {
      var d = gl.deltas[s], dx = [], dy = [], nz = false;
      for (var k = 0; k < d.length; k += 2) { var x = Math.round(d[k]), y = Math.round(d[k + 1]); dx.push(x); dy.push(y); if (x || y) nz = true; }
      if (!nz) continue;
      var sup = model.supports[s], peak = [], start = [], end = [], inter = false;
      axes.forEach(function (ax) { var t = sup[ax.tag] || [0, 0, 0]; peak.push(t[1]); start.push(t[0]); end.push(t[2]); if (t[0] !== Math.min(t[1], 0) || t[2] !== Math.max(t[1], 0)) inter = true; });
      var data = [0].concat(packDeltas(dx)).concat(packDeltas(dy));
      tuples.push({ peak: peak, start: start, end: end, inter: inter, data: data });
    }
    if (!tuples.length) { blobs.push(new Uint8Array(0)); continue; }
    var hdr = [], ser = [];
    tuples.forEach(function (t) { var idx = 0x8000 | 0x2000 | (t.inter ? 0x4000 : 0); hdr.push.apply(hdr, be16(t.data.length).concat(be16(idx))); t.peak.forEach(function (v) { hdr.push.apply(hdr, be16(f2(v) & 0xFFFF)); }); if (t.inter) { t.start.forEach(function (v) { hdr.push.apply(hdr, be16(f2(v) & 0xFFFF)); }); t.end.forEach(function (v) { hdr.push.apply(hdr, be16(f2(v) & 0xFFFF)); }); } ser.push.apply(ser, t.data); });
    var head = be16(tuples.length).concat(be16(4 + hdr.length)), all = head.concat(hdr).concat(ser); if (all.length % 2) all.push(0);
    blobs.push(Uint8Array.from(all));
  }
  var total = 0; blobs.forEach(function (b) { total += b.length; }); var long = total > 0x1FFFE, off = [0], pos = 0; blobs.forEach(function (b) { pos += b.length; off.push(pos); });
  var offBytes = []; off.forEach(function (o) { if (long) offBytes.push.apply(offBytes, u32(o)); else offBytes.push.apply(offBytes, be16(o / 2)); });
  var hdrLen = 20, dataOff = hdrLen + offBytes.length;
  var head2 = [].concat(be16(1), be16(0), be16(axes.length), be16(0), u32(0), be16(n), be16(long ? 1 : 0), u32(dataOff));
  return cat([Uint8Array.from(head2), Uint8Array.from(offBytes)].concat(blobs));
}

/* ---------- ItemVariationStore (HVAR / MVAR) ---------- */
function ivs(axes, model, rowsByItem /* [item][k] k=1..S-1 sorted supports */) {
  var S = model.supports.length - 1, regs = [];
  for (var s = 1; s <= S; s++) { var sup = model.supports[s], r = []; axes.forEach(function (ax) { var t = sup[ax.tag] || [0, 0, 0]; r.push.apply(r, be16(f2(t[0]) & 0xFFFF).concat(be16(f2(t[1]) & 0xFFFF), be16(f2(t[2]) & 0xFFFF))); }); regs.push(r); }
  var regionList = [].concat(be16(axes.length), be16(S)); regs.forEach(function (r) { regionList = regionList.concat(r); });
  var data = [].concat(be16(rowsByItem.length), be16(S), be16(S)); for (var i = 0; i < S; i++) data = data.concat(be16(i));
  rowsByItem.forEach(function (row) { for (var k = 0; k < S; k++) data = data.concat(be16(Math.max(-32768, Math.min(32767, Math.round(row[k] || 0))) & 0xFFFF)); });
  var hdrLen = 2 + 4 + 2 + 4, rlOff = hdrLen, dOff = rlOff + regionList.length;
  return Uint8Array.from([].concat(be16(1), u32(rlOff), be16(1), u32(dOff), regionList, data));
}
function buildHVAR(ds, vec) {
  var rows = vec.glyphs.map(function (g) { var r = []; for (var s = 1; s < g.deltas.length; s++) { var d = g.deltas[s]; r.push(d[d.length - 6]); } return r; }); /* phantom 1.x */
  if (!rows.some(function (r) { return r.some(function (v) { return Math.round(v); }); })) return null;
  var store = ivs(ds.axes, vec.model, rows), hdr = [].concat(be16(1), be16(0), u32(20), u32(0), u32(0), u32(0));
  return cat([Uint8Array.from(hdr), store]);
}
function metricVals(f) {
  var o = f.os2 || {}, h = f.hhea || {}, v = { hasc: h.asc, hdsc: h.desc, hlgp: h.gap, hcla: o.winAsc, hcld: o.winDesc };
  if (o.xHeight) v.xhgt = o.xHeight; if (o.capHeight) v.cpht = o.capHeight; return v;
}
function buildMVAR(ds, model) {
  var tags = ['hasc', 'hdsc', 'hlgp', 'hcla', 'hcld', 'xhgt', 'cpht'], per = ds.masters.map(function (m) { return metricVals(m.font); }), recs = [], rows = [];
  tags.forEach(function (t) {
    if (!per.every(function (v) { return v[t] !== undefined; })) return;
    var vecs = model.order.map(function (mi) { return [per[mi][t]]; }), d = getDeltas(model, vecs), row = []; for (var s = 1; s < d.length; s++) row.push(d[s][0]);
    if (row.some(function (x) { return Math.round(x); })) { recs.push(t); rows.push(row); }
  });
  if (!recs.length) return null;
  var store = ivs(ds.axes, model, rows), recBytes = []; recs.forEach(function (t, i) { recBytes = recBytes.concat(tagB(t), be16(0), be16(i)); });
  var hdrLen = 12, storeOff = hdrLen + recBytes.length;
  return cat([Uint8Array.from([].concat(be16(1), be16(0), be16(0), be16(8), be16(recs.length), be16(storeOff), recBytes)), store]);
}

/* ---------- fvar / avar / STAT / name ---------- */
function addName(font, str, state) { var id = state.next++; font.names.push({ pid: 3, eid: 1, lid: 0x409, nid: id, str: str }); return id; }
function buildFvar(ds, font) {
  var st = { next: Math.max(256, font.names.reduce(function (m, n) { return Math.max(m, n.nid + 1); }, 256)) };
  var axBytes = [], instBytes = [], axes = ds.axes, nameIds = {};
  axes.forEach(function (ax) { var nid = addName(font, ax.name || ax.tag, st); nameIds[ax.tag] = nid; axBytes = axBytes.concat(tagB(ax.tag), u32(fx(ax.min)), u32(fx(ax.def)), u32(fx(ax.max)), be16(0), be16(nid)); });
  var insts = ds.instances || [], instSize = 4 + 4 * axes.length;
  insts.forEach(function (ins) { var nid = addName(font, ins.name, st); instBytes = instBytes.concat(be16(nid), be16(0)); axes.forEach(function (ax) { var v = ins.loc[ax.tag]; instBytes = instBytes.concat(u32(fx(v === undefined ? ax.def : v))); }); });
  var hdr = [].concat(be16(1), be16(0), be16(16), be16(2), be16(axes.length), be16(20), be16(insts.length), be16(instSize));
  return { fvar: Uint8Array.from(hdr.concat(axBytes, instBytes)), nameIds: nameIds };
}
function buildAvar(axes) {
  if (!axes.some(function (a) { return a.map && a.map.length; })) return null;
  var b = [].concat(be16(1), be16(0), be16(0), be16(axes.length));
  axes.forEach(function (ax) { var m = (ax.map && ax.map.length) ? ax.map.slice().sort(function (a, c) { return a[0] - c[0]; }) : [[-1, -1], [0, 0], [1, 1]]; if (!m.some(function (p) { return p[0] === 0; })) m.push([0, 0]); m.sort(function (a, c) { return a[0] - c[0]; }); b = b.concat(be16(m.length)); m.forEach(function (p) { b = b.concat(be16(f2(p[0]) & 0xFFFF), be16(f2(p[1]) & 0xFFFF)); }); });
  return Uint8Array.from(b);
}
function buildSTAT(ds, nameIds, elided) {
  var axes = ds.axes, des = []; axes.forEach(function (ax, i) { des = des.concat(tagB(ax.tag), be16(nameIds[ax.tag]), be16(i)); });
  var hdr = 20, designOff = hdr, b = [].concat(be16(1), be16(2), be16(8), be16(axes.length), u32(designOff), be16(0), u32(0), be16(elided));
  return Uint8Array.from(b.concat(des));
}

/* ---------- ساخت نهایی ---------- */
function build(ds, opts) {
  opts = opts || {}; var base = ds.masters[ds.defIndex].font;
  var issues = checkCompat(ds); if (issues.length && !opts.force) { var e = new Error('masters not compatible'); e.issues = issues; throw e; }
  var vec = glyphVectors(ds);
  var out = {}; Object.keys(base).forEach(function (k) { if (k !== 'glyphs' && k !== 'extra' && k !== 'names') out[k] = base[k]; });
  out.glyphs = base.glyphs; out.names = base.names.slice(); out.extra = {}; Object.keys(base.extra).forEach(function (k) { out.extra[k] = base.extra[k]; });
  ['hdmx', 'LTSH', 'VDMX', 'cvt ', 'fpgm', 'prep', 'gasp'].forEach(function (t) { if (t !== 'gasp') delete out.extra[t]; });
  var fv = buildFvar(ds, out); out.extra.fvar = fv.fvar; out.extra.gvar = buildGvar(ds, vec);
  var av = buildAvar(ds.axes); if (av) out.extra.avar = av; else delete out.extra.avar;
  var hv = buildHVAR(ds, vec); if (hv) out.extra.HVAR = hv; else delete out.extra.HVAR;
  var mv = buildMVAR(ds, vec.model); if (mv) out.extra.MVAR = mv; else delete out.extra.MVAR;
  out.extra.STAT = buildSTAT(ds, fv.nameIds, 2);
  out.glyphs.forEach(function (g) { delete g.hint; delete g._hh; });
  out.isVariable = true; return { font: out, model: vec.model, issues: issues };
}
function buildBytes(ds, opts) { var r = build(ds, opts); FS.sfnt.setNoCompact(true); try { return { bytes: FS.sfnt.buildFont(r.font), model: r.model, issues: r.issues }; } finally { FS.sfnt.setNoCompact(false); } }

/* ---------- درون‌یابی برای پیش‌نمایش ---------- */
function prepare(ds) { return glyphVectors(ds); }
function interpolate(ds, vec, loc, gi) {
  var nl = normLoc(ds.axes, loc, true), base = ds.masters[ds.defIndex].font.glyphs[gi], g = vec.glyphs[gi], pts = flatPts(base), x = new Array(pts.length * 2 + 8), i, k;
  for (i = 0; i < pts.length; i++) { x[2 * i] = pts[i].x; x[2 * i + 1] = pts[i].y; } x[2 * pts.length] = 0; x[2 * pts.length + 1] = 0; x[2 * pts.length + 2] = base.adv; for (k = 2 * pts.length + 3; k < x.length; k++) x[k] = 0;
  for (var s = 1; s < vec.model.supports.length; s++) { var sc = supportScalar(nl, vec.model.supports[s]); if (!sc) continue; var d = g.deltas[s]; for (k = 0; k < d.length; k++) x[k] += sc * d[k]; }
  var out = [], p = 0; base.contours.forEach(function (c) { out.push(c.map(function (q) { var r = { x: x[2 * p], y: x[2 * p + 1], on: q.on }; p++; return r; })); });
  return { contours: out, adv: x[2 * pts.length + 2] };
}
FS.vf = { buildFvar: buildFvar, buildAvar: buildAvar, buildSTAT: buildSTAT, buildMVAR: buildMVAR, buildHVAR: buildHVAR, normLoc: normLoc, buildModel: buildModel, supportScalar: supportScalar, checkCompat: checkCompat, build: build, buildBytes: buildBytes, prepare: prepare, interpolate: interpolate, getDeltas: getDeltas };
if (typeof module !== 'undefined') module.exports = FS;
})(typeof window !== 'undefined' ? window : globalThis);
