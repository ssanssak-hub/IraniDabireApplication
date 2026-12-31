/* موتور کامل OpenType Layout (GSUB / GPOS / GDEF) — نسخهٔ 2.0.0
   خواندن کامل همهٔ نوع‌های lookup، بستهٔ glyph (closure)، بازنویسی اندیس گلیف‌ها (Subset) و نوشتن دوباره.
   خالص و بدون وابستگی به UI؛ در Node هم قابل تست است. */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};

/* ---------- نویسندهٔ جدول با آفست ---------- */
function W() { this.h = []; this.kids = []; }
W.prototype.u8 = function (v) { this.h.push(v & 255); return this; };
W.prototype.u16 = function (v) { if (v < 0 || v > 65535) throw new Error('OVF16'); this.h.push(v >> 8, v & 255); return this; };
W.prototype.i16 = function (v) { v = Math.max(-32768, Math.min(32767, Math.round(v))); this.h.push((v >> 8) & 255, v & 255); return this; };
W.prototype.u32 = function (v) { this.h.push((v >>> 24) & 255, (v >>> 16) & 255, (v >>> 8) & 255, v & 255); return this; };
W.prototype.raw = function (u8) { for (var i = 0; i < u8.length; i++) this.h.push(u8[i]); return this; };
W.prototype.off = function (bytes) { if (!bytes) { this.h.push(0, 0); return this; } this.kids.push({ at: this.h.length, bytes: bytes }); this.h.push(0, 0); return this; };
W.prototype.out = function () {
  var total = this.h.length, i, k; for (i = 0; i < this.kids.length; i++) total += this.kids[i].bytes.length;
  var out = new Uint8Array(total), pos = this.h.length, seen = {}; for (i = 0; i < this.h.length; i++) out[i] = this.h[i];
  for (i = 0; i < this.kids.length; i++) {
    k = this.kids[i]; var key = k.bytes.length <= 40 ? Array.prototype.join.call(k.bytes, ',') : null, p;
    if (key !== null && seen[key] !== undefined) p = seen[key]; else { p = pos; out.set(k.bytes, pos); pos += k.bytes.length; if (key !== null) seen[key] = p; }
    if (p > 65535) throw new Error('OVF-OFFSET');
    out[k.at] = p >> 8; out[k.at + 1] = p & 255;
  }
  return out.subarray(0, pos);
};
function cat(parts) { var n = 0; parts.forEach(function (p) { n += p.length; }); var o = new Uint8Array(n), q = 0; parts.forEach(function (p) { o.set(p, q); q += p.length; }); return o; }

/* ---------- خواننده ---------- */
function R(u8) { this.u8 = u8; this.dv = new DataView(u8.buffer, u8.byteOffset, u8.byteLength); }
R.prototype.u16 = function (o) { return this.dv.getUint16(o); };
R.prototype.i16 = function (o) { return this.dv.getInt16(o); };
R.prototype.u32 = function (o) { return this.dv.getUint32(o); };
function tag4(r, o) { return String.fromCharCode(r.u8[o], r.u8[o + 1], r.u8[o + 2], r.u8[o + 3]); }
function covRead(r, o) {
  var f = r.u16(o), out = [], i;
  if (f === 1) { var n = r.u16(o + 2); for (i = 0; i < n; i++) out.push(r.u16(o + 4 + 2 * i)); }
  else { var rc = r.u16(o + 2); for (i = 0; i < rc; i++) { var s = r.u16(o + 4 + 6 * i), e = r.u16(o + 6 + 6 * i); for (var g = s; g <= e; g++) out.push(g); } }
  return out;
}
function covWrite(gids) {
  var a = gids.slice(), w = new W();
  var sorted = a.every(function (g, i) { return i === 0 || g > a[i - 1]; });
  if (!sorted) throw new Error('coverage not sorted');
  var ranges = [], i = 0; while (i < a.length) { var j = i; while (j + 1 < a.length && a[j + 1] === a[j] + 1) j++; ranges.push([a[i], a[j], i]); i = j + 1; }
  if (4 + 6 * ranges.length < 4 + 2 * a.length) { w.u16(2).u16(ranges.length); ranges.forEach(function (x) { w.u16(x[0]).u16(x[1]).u16(x[2]); }); }
  else { w.u16(1).u16(a.length); a.forEach(function (g) { w.u16(g); }); }
  return w.out();
}
function cdRead(r, o) {
  var f = r.u16(o), m = {}, i;
  if (f === 1) { var s = r.u16(o + 2), n = r.u16(o + 4); for (i = 0; i < n; i++) { var c = r.u16(o + 6 + 2 * i); if (c) m[s + i] = c; } }
  else { var rc = r.u16(o + 2); for (i = 0; i < rc; i++) { var a = r.u16(o + 4 + 6 * i), b = r.u16(o + 6 + 6 * i), c2 = r.u16(o + 8 + 6 * i); if (c2) for (var g = a; g <= b; g++) m[g] = c2; } }
  return m;
}
function cdWrite(m) {
  var gl = Object.keys(m).map(Number).filter(function (g) { return m[g]; }).sort(function (a, b) { return a - b; }), w = new W(), rg = [], i = 0;
  while (i < gl.length) { var j = i; while (j + 1 < gl.length && gl[j + 1] === gl[j] + 1 && m[gl[j + 1]] === m[gl[i]]) j++; rg.push([gl[i], gl[j], m[gl[i]]]); i = j + 1; }
  w.u16(2).u16(rg.length); rg.forEach(function (x) { w.u16(x[0]).u16(x[1]).u16(x[2]); }); return w.out();
}
function devSize(r, o) {
  var s = r.u16(o), e = r.u16(o + 2), f = r.u16(o + 4);
  if (f === 0x8000) return 6;
  if (f < 1 || f > 3) return 6;
  var bits = [0, 2, 4, 8][f], n = e - s + 1; return 6 + 2 * Math.ceil(n * bits / 16);
}
function devRead(r, o) { return r.u8.slice(o, o + devSize(r, o)); }
function popc(v) { var c = 0; while (v) { c += v & 1; v >>= 1; } return c; }

/* ValueRecord: {x,y,xa,ya, d:[xPlaDev,yPlaDev,xAdvDev,yAdvDev]} */
function vrRead(r, o, fmt, base) {
  var v = {}, p = o, devs = [null, null, null, null];
  if (fmt & 1) { v.x = r.i16(p); p += 2; } if (fmt & 2) { v.y = r.i16(p); p += 2; } if (fmt & 4) { v.xa = r.i16(p); p += 2; } if (fmt & 8) { v.ya = r.i16(p); p += 2; }
  for (var i = 0; i < 4; i++) if (fmt & (16 << i)) { var of = r.u16(p); p += 2; if (of) devs[i] = devRead(r, base + of); }
  if (devs.some(function (d) { return d; })) v.d = devs;
  return v;
}
function vrWrite(w, v, fmt) {
  v = v || {};
  if (fmt & 1) w.i16(v.x || 0); if (fmt & 2) w.i16(v.y || 0); if (fmt & 4) w.i16(v.xa || 0); if (fmt & 8) w.i16(v.ya || 0);
  for (var i = 0; i < 4; i++) if (fmt & (16 << i)) w.off(v.d && v.d[i] ? v.d[i] : null);
}
function anchorRead(r, o) {
  var f = r.u16(o), a = { f: f, x: r.i16(o + 2), y: r.i16(o + 4) };
  if (f === 2) a.ap = r.u16(o + 6);
  if (f === 3) { var xo = r.u16(o + 6), yo = r.u16(o + 8); a.xd = xo ? devRead(r, o + xo) : null; a.yd = yo ? devRead(r, o + yo) : null; }
  return a;
}
function anchorWrite(a) {
  var w = new W(); w.u16(a.f || 1).i16(a.x).i16(a.y);
  if (a.f === 2) w.u16(a.ap || 0); else if (a.f === 3) { w.off(a.xd || null).off(a.yd || null); }
  return w.out();
}

/* ---------- خواندن Lookup ---------- */
function recs(r, o, n) { var out = []; for (var i = 0; i < n; i++) out.push([r.u16(o + 4 * i), r.u16(o + 4 * i + 2)]); return out; }
function covList(r, o, offs) { return offs.map(function (x) { return covRead(r, o + x); }); }
function u16s(r, o, n) { var a = []; for (var i = 0; i < n; i++) a.push(r.u16(o + 2 * i)); return a; }

function readContext(r, o, chain) {
  var f = r.u16(o), S = { kind: f, chain: !!chain }, i, j;
  if (f === 1) {
    S.cov = covRead(r, o + r.u16(o + 2)); var n = r.u16(o + 4); S.sets = [];
    for (i = 0; i < n; i++) {
      var so = r.u16(o + 6 + 2 * i); if (!so) { S.sets.push(null); continue; } so += o; var rc = r.u16(so), rules = [];
      for (j = 0; j < rc; j++) {
        var ro = so + r.u16(so + 2 + 2 * j), p = ro, rule = {};
        if (chain) { var bc = r.u16(p); rule.back = u16s(r, p + 2, bc); p += 2 + 2 * bc; var ic = r.u16(p); rule.input = u16s(r, p + 2, ic - 1); p += 2 + 2 * (ic - 1); var ac = r.u16(p); rule.ahead = u16s(r, p + 2, ac); p += 2 + 2 * ac; var sc = r.u16(p); rule.recs = recs(r, p + 2, sc); }
        else { var gc = r.u16(p), sc2 = r.u16(p + 2); rule.input = u16s(r, p + 4, gc - 1); rule.recs = recs(r, p + 4 + 2 * (gc - 1), sc2); }
        rules.push(rule);
      }
      S.sets.push(rules);
    }
  } else if (f === 2) {
    S.cov = covRead(r, o + r.u16(o + 2)); var p0 = o + 4;
    if (chain) { S.cdB = cdRead(r, o + r.u16(p0)); S.cdI = cdRead(r, o + r.u16(p0 + 2)); S.cdA = cdRead(r, o + r.u16(p0 + 4)); p0 += 6; } else { S.cdI = cdRead(r, o + r.u16(p0)); p0 += 2; }
    var cn = r.u16(p0); S.sets = [];
    for (i = 0; i < cn; i++) {
      var so2 = r.u16(p0 + 2 + 2 * i); if (!so2) { S.sets.push(null); continue; } so2 += o; var rc2 = r.u16(so2), rules2 = [];
      for (j = 0; j < rc2; j++) {
        var ro2 = so2 + r.u16(so2 + 2 + 2 * j), q = ro2, rl = {};
        if (chain) { var b2 = r.u16(q); rl.back = u16s(r, q + 2, b2); q += 2 + 2 * b2; var i2 = r.u16(q); rl.input = u16s(r, q + 2, i2 - 1); q += 2 + 2 * (i2 - 1); var a2 = r.u16(q); rl.ahead = u16s(r, q + 2, a2); q += 2 + 2 * a2; rl.recs = recs(r, q + 2, r.u16(q)); }
        else { var g2 = r.u16(q), s2 = r.u16(q + 2); rl.input = u16s(r, q + 4, g2 - 1); rl.recs = recs(r, q + 4 + 2 * (g2 - 1), s2); }
        rules2.push(rl);
      }
      S.sets.push(rules2);
    }
  } else if (f === 3) {
    var p = o + 2;
    if (chain) { var bc3 = r.u16(p); S.backC = covList(r, o, u16s(r, p + 2, bc3)); p += 2 + 2 * bc3; var ic3 = r.u16(p); S.inputC = covList(r, o, u16s(r, p + 2, ic3)); p += 2 + 2 * ic3; var ac3 = r.u16(p); S.aheadC = covList(r, o, u16s(r, p + 2, ac3)); p += 2 + 2 * ac3; S.recs = recs(r, p + 2, r.u16(p)); }
    else { var gc3 = r.u16(p), sc3 = r.u16(p + 2); S.inputC = covList(r, o, u16s(r, p + 4, gc3)); S.recs = recs(r, p + 4 + 2 * gc3, sc3); }
  } else throw new Error('ctx fmt ' + f);
  return S;
}

function readSub(r, kind, type, o) {
  var f = r.u16(o), S = { fmt: f }, i, j, n;
  if (kind === 'GSUB') {
    if (type === 1) { var cov = covRead(r, o + r.u16(o + 2)); S.map = {}; if (f === 1) { var d = r.i16(o + 4); cov.forEach(function (g) { S.map[g] = (g + d) & 0xFFFF; }); } else { n = r.u16(o + 4); cov.forEach(function (g, k) { if (k < n) S.map[g] = r.u16(o + 6 + 2 * k); }); } }
    else if (type === 2 || type === 3) { var c2 = covRead(r, o + r.u16(o + 2)); n = r.u16(o + 4); S.map = {}; c2.forEach(function (g, k) { if (k >= n) return; var so = o + r.u16(o + 6 + 2 * k), cn = r.u16(so); S.map[g] = u16s(r, so + 2, cn); }); }
    else if (type === 4) { var c4 = covRead(r, o + r.u16(o + 2)); n = r.u16(o + 4); S.ligs = {}; c4.forEach(function (g, k) { if (k >= n) return; var ls = o + r.u16(o + 6 + 2 * k), lc = r.u16(ls), arr = []; for (j = 0; j < lc; j++) { var lo = ls + r.u16(ls + 2 + 2 * j), cc = r.u16(lo + 2); arr.push({ out: r.u16(lo), comps: u16s(r, lo + 4, cc - 1) }); } S.ligs[g] = arr; }); }
    else if (type === 5) S = readContext(r, o, false);
    else if (type === 6) S = readContext(r, o, true);
    else if (type === 8) { S.cov = covRead(r, o + r.u16(o + 2)); var bc = r.u16(o + 4); S.backC = covList(r, o, u16s(r, o + 6, bc)); var p = o + 6 + 2 * bc, ac = r.u16(p); S.aheadC = covList(r, o, u16s(r, p + 2, ac)); p += 2 + 2 * ac; var sn = r.u16(p); S.subs = u16s(r, p + 2, sn); }
    else throw new Error('GSUB type ' + type);
  } else {
    if (type === 1) {
      S.cov = covRead(r, o + r.u16(o + 2)); S.vf = r.u16(o + 4);
      if (f === 1) { S.val = vrRead(r, o + 6, S.vf, o); } else { var vn = r.u16(o + 6), sz = 2 * popc(S.vf); S.vals = []; for (i = 0; i < vn; i++) S.vals.push(vrRead(r, o + 8 + i * sz, S.vf, o)); }
    } else if (type === 2) {
      S.cov = covRead(r, o + r.u16(o + 2)); S.vf1 = r.u16(o + 4); S.vf2 = r.u16(o + 6); var s1 = 2 * popc(S.vf1), s2 = 2 * popc(S.vf2);
      if (f === 1) { var pn = r.u16(o + 8); S.sets = []; for (i = 0; i < pn; i++) { var ps = o + r.u16(o + 10 + 2 * i), pc = r.u16(ps), arr2 = []; for (j = 0; j < pc; j++) { var rp = ps + 2 + j * (2 + s1 + s2); arr2.push({ g: r.u16(rp), v1: vrRead(r, rp + 2, S.vf1, o), v2: vrRead(r, rp + 2 + s1, S.vf2, o) }); } S.sets.push(arr2); } }
      else { S.cd1 = cdRead(r, o + r.u16(o + 8)); S.cd2 = cdRead(r, o + r.u16(o + 10)); S.c1n = r.u16(o + 12); S.c2n = r.u16(o + 14); S.m = []; var rs = s1 + s2, base = o + 16; for (i = 0; i < S.c1n; i++) { var row = []; for (j = 0; j < S.c2n; j++) { var q = base + (i * S.c2n + j) * rs; row.push({ v1: vrRead(r, q, S.vf1, o), v2: vrRead(r, q + s1, S.vf2, o) }); } S.m.push(row); } }
    } else if (type === 3) {
      S.cov = covRead(r, o + r.u16(o + 2)); n = r.u16(o + 4); S.e = [];
      for (i = 0; i < n; i++) { var en = r.u16(o + 6 + 4 * i), ex = r.u16(o + 8 + 4 * i); S.e.push({ en: en ? anchorRead(r, o + en) : null, ex: ex ? anchorRead(r, o + ex) : null }); }
    } else if (type === 4 || type === 6) {
      S.c1 = covRead(r, o + r.u16(o + 2)); S.c2 = covRead(r, o + r.u16(o + 4)); S.cc = r.u16(o + 6);
      var ma = o + r.u16(o + 8), ba = o + r.u16(o + 10), mn = r.u16(ma); S.marks = [];
      for (i = 0; i < mn; i++) { var ao = r.u16(ma + 4 + 4 * i); S.marks.push({ cls: r.u16(ma + 2 + 4 * i), a: ao ? anchorRead(r, ma + ao) : null }); }
      var bn = r.u16(ba); S.bases = [];
      for (i = 0; i < bn; i++) { var row2 = []; for (j = 0; j < S.cc; j++) { var bo = r.u16(ba + 2 + 2 * (i * S.cc + j)); row2.push(bo ? anchorRead(r, ba + bo) : null); } S.bases.push(row2); }
    } else if (type === 5) {
      S.c1 = covRead(r, o + r.u16(o + 2)); S.c2 = covRead(r, o + r.u16(o + 4)); S.cc = r.u16(o + 6);
      var ma5 = o + r.u16(o + 8), la = o + r.u16(o + 10), mn5 = r.u16(ma5); S.marks = [];
      for (i = 0; i < mn5; i++) { var ao5 = r.u16(ma5 + 4 + 4 * i); S.marks.push({ cls: r.u16(ma5 + 2 + 4 * i), a: ao5 ? anchorRead(r, ma5 + ao5) : null }); }
      var ln = r.u16(la); S.ligs = [];
      for (i = 0; i < ln; i++) { var lo2 = la + r.u16(la + 2 + 2 * i), cn2 = r.u16(lo2), comps = []; for (j = 0; j < cn2; j++) { var row3 = []; for (var k = 0; k < S.cc; k++) { var o3 = r.u16(lo2 + 2 + 2 * (j * S.cc + k)); row3.push(o3 ? anchorRead(r, lo2 + o3) : null); } comps.push(row3); } S.ligs.push(comps); }
    } else if (type === 7) S = readContext(r, o, false);
    else if (type === 8) S = readContext(r, o, true);
    else throw new Error('GPOS type ' + type);
  }
  S.fmt = S.fmt || f; return S;
}

function parse(bytes, kind) {
  var m = { kind: kind, scripts: [], features: [], lookups: [], version: 0x00010000, fv: null };
  if (!bytes || bytes.length < 10) return m;
  var r = new R(bytes), EXT = kind === 'GSUB' ? 7 : 9, sl = r.u16(4), fl = r.u16(6), ll = r.u16(8), i, k;
  m.version = r.u32(0);
  function ls(o) { var n = r.u16(o + 4); return { req: r.u16(o + 2), feats: u16s(r, o + 6, n) }; }
  if (sl) { var sc = r.u16(sl); for (i = 0; i < sc; i++) { var so = sl + r.u16(sl + 2 + 6 * i + 4), dl = r.u16(so), lc = r.u16(so + 2), s = { tag: tag4(r, sl + 2 + 6 * i), def: dl ? ls(so + dl) : null, langs: [] }; for (k = 0; k < lc; k++) s.langs.push({ tag: tag4(r, so + 4 + 6 * k), ls: ls(so + r.u16(so + 8 + 6 * k)) }); m.scripts.push(s); } }
  if (fl) { var fc = r.u16(fl); for (i = 0; i < fc; i++) { var fo = fl + r.u16(fl + 2 + 6 * i + 4), n2 = r.u16(fo + 2); var ftag = tag4(r, fl + 2 + 6 * i), po = r.u16(fo), pb = null; if (po) { var pa = fo + po, plen = /^ss\d\d$/.test(ftag) ? 4 : ftag === 'size' ? 10 : /^cv\d\d$/.test(ftag) ? 14 + 3 * r.u16(pa + 12) : 0; if (plen && pa + plen <= bytes.length) pb = bytes.slice(pa, pa + plen); } /* FeatureParams خام: ssXX / size / cvXX */
      m.features.push({ tag: ftag, lookups: u16s(r, fo + 4, n2), params: po ? true : false, pbytes: pb }); } }
  if (ll) {
    var n = r.u16(ll);
    for (i = 0; i < n; i++) {
      var lo = ll + r.u16(ll + 2 + 2 * i), type = r.u16(lo), flag = r.u16(lo + 2), cnt = r.u16(lo + 4), subs = [], eff = type;
      for (k = 0; k < cnt; k++) {
        var so2 = lo + r.u16(lo + 6 + 2 * k);
        if (type === EXT) { eff = r.u16(so2 + 2); so2 = so2 + r.u32(so2 + 4); }
        subs.push(readSub(r, kind, eff, so2));
      }
      m.lookups.push({ type: eff, flag: flag, markSet: (flag & 0x10) ? r.u16(lo + 6 + 2 * cnt) : null, subs: subs });
    }
  }
  return m;
}

/* ---------- نوشتن ---------- */
function writeRecs(w, rs) { rs.forEach(function (x) { w.u16(x[0]).u16(x[1]); }); }
function writeContext(S) {
  var w = new W(), i;
  if (S.kind === 1) {
    var sets = S.sets, n = S.cov.length;
    w.u16(1).off(covWrite(S.cov)).u16(n);
    for (i = 0; i < n; i++) {
      var rules = sets[i]; if (!rules || !rules.length) { w.u16(0); continue; }
      var sw = new W(); sw.u16(rules.length);
      rules.forEach(function (rl) { var rw = new W(); if (S.chain) { rw.u16(rl.back.length); rl.back.forEach(function (g) { rw.u16(g); }); rw.u16(rl.input.length + 1); rl.input.forEach(function (g) { rw.u16(g); }); rw.u16(rl.ahead.length); rl.ahead.forEach(function (g) { rw.u16(g); }); rw.u16(rl.recs.length); writeRecs(rw, rl.recs); } else { rw.u16(rl.input.length + 1).u16(rl.recs.length); rl.input.forEach(function (g) { rw.u16(g); }); writeRecs(rw, rl.recs); } sw.off(rw.out()); });
      w.off(sw.out());
    }
  } else if (S.kind === 2) {
    w.u16(2).off(covWrite(S.cov)); if (S.chain) { w.off(cdWrite(S.cdB)).off(cdWrite(S.cdI)).off(cdWrite(S.cdA)); } else w.off(cdWrite(S.cdI));
    w.u16(S.sets.length);
    S.sets.forEach(function (rules) {
      if (!rules || !rules.length) { w.u16(0); return; }
      var sw = new W(); sw.u16(rules.length);
      rules.forEach(function (rl) { var rw = new W(); if (S.chain) { rw.u16(rl.back.length); rl.back.forEach(function (g) { rw.u16(g); }); rw.u16(rl.input.length + 1); rl.input.forEach(function (g) { rw.u16(g); }); rw.u16(rl.ahead.length); rl.ahead.forEach(function (g) { rw.u16(g); }); rw.u16(rl.recs.length); writeRecs(rw, rl.recs); } else { rw.u16(rl.input.length + 1).u16(rl.recs.length); rl.input.forEach(function (g) { rw.u16(g); }); writeRecs(rw, rl.recs); } sw.off(rw.out()); });
      w.off(sw.out());
    });
  } else {
    w.u16(3);
    if (S.chain) { w.u16(S.backC.length); S.backC.forEach(function (c) { w.off(covWrite(c)); }); w.u16(S.inputC.length); S.inputC.forEach(function (c) { w.off(covWrite(c)); }); w.u16(S.aheadC.length); S.aheadC.forEach(function (c) { w.off(covWrite(c)); }); w.u16(S.recs.length); writeRecs(w, S.recs); }
    else { w.u16(S.inputC.length).u16(S.recs.length); S.inputC.forEach(function (c) { w.off(covWrite(c)); }); writeRecs(w, S.recs); }
  }
  return w.out();
}
function sortedKeys(o) { return Object.keys(o).map(Number).sort(function (a, b) { return a - b; }); }
function chunkArr(a, n) { var r = []; for (var i = 0; i < a.length; i += n) r.push(a.slice(i, i + n)); return r; }

function writeSub(kind, type, S) {
  var w = new W(), i, out = [];
  if (kind === 'GSUB') {
    if (type === 1) {
      var ks = sortedKeys(S.map); if (!ks.length) return [];
      return chunkArr(ks, 4000).map(function (part) { var d0 = (S.map[part[0]] - part[0]) & 0xFFFF, same = part.every(function (g) { return ((S.map[g] - g) & 0xFFFF) === d0; }), x = new W(); if (same) x.u16(1).off(covWrite(part)).i16(d0 > 32767 ? d0 - 65536 : d0); else { x.u16(2).off(covWrite(part)).u16(part.length); part.forEach(function (g) { x.u16(S.map[g]); }); } return x.out(); });
    }
    if (type === 2 || type === 3) { var k2 = sortedKeys(S.map); if (!k2.length) return []; return chunkArr(k2, 3000).map(function (part) { var x = new W(); x.u16(1).off(covWrite(part)).u16(part.length); part.forEach(function (g) { var sw = new W(); sw.u16(S.map[g].length); S.map[g].forEach(function (o) { sw.u16(o); }); x.off(sw.out()); }); return x.out(); }); }
    if (type === 4) { var k4 = sortedKeys(S.ligs).filter(function (g) { return S.ligs[g].length; }); if (!k4.length) return []; return chunkArr(k4, 1500).map(function (part) { var x = new W(); x.u16(1).off(covWrite(part)).u16(part.length); part.forEach(function (g) { var ls = new W(); ls.u16(S.ligs[g].length); S.ligs[g].forEach(function (l) { var lw = new W(); lw.u16(l.out).u16(l.comps.length + 1); l.comps.forEach(function (c) { lw.u16(c); }); ls.off(lw.out()); }); x.off(ls.out()); }); return x.out(); }); }
    if (type === 5 || type === 6) return [writeContext(S)];
    if (type === 8) { w.u16(1).off(covWrite(S.cov)).u16(S.backC.length); S.backC.forEach(function (c) { w.off(covWrite(c)); }); w.u16(S.aheadC.length); S.aheadC.forEach(function (c) { w.off(covWrite(c)); }); w.u16(S.subs.length); S.subs.forEach(function (g) { w.u16(g); }); return [w.out()]; }
    throw new Error('writeSub GSUB ' + type);
  }
  if (type === 1) {
    if (S.val !== undefined && !S.vals) { w.u16(1).off(covWrite(S.cov)).u16(S.vf); vrWrite(w, S.val, S.vf); }
    else { w.u16(2).off(covWrite(S.cov)).u16(S.vf).u16(S.vals.length); S.vals.forEach(function (v) { vrWrite(w, v, S.vf); }); }
    return [w.out()];
  }
  if (type === 2) {
    if (S.fmt === 1) {
      var firsts = S.cov, sets = S.sets, groups = [], cur = [], cnt = 0;
      firsts.forEach(function (g, i) { var n = sets[i].length; if (cnt + n > 6000 && cur.length) { groups.push(cur); cur = []; cnt = 0; } cur.push(i); cnt += n; }); if (cur.length) groups.push(cur);
      return groups.map(function (idxs) { var x = new W(); x.u16(1).off(covWrite(idxs.map(function (i) { return firsts[i]; }))).u16(S.vf1).u16(S.vf2).u16(idxs.length); idxs.forEach(function (i) { var pw = new W(); pw.u16(sets[i].length); sets[i].forEach(function (p) { pw.u16(p.g); vrWrite(pw, p.v1, S.vf1); vrWrite(pw, p.v2, S.vf2); }); x.off(pw.out()); }); return x.out(); });
    }
    w.u16(2).off(covWrite(S.cov)).u16(S.vf1).u16(S.vf2).off(cdWrite(S.cd1)).off(cdWrite(S.cd2)).u16(S.c1n).u16(S.c2n);
    S.m.forEach(function (row) { row.forEach(function (c) { vrWrite(w, c.v1, S.vf1); vrWrite(w, c.v2, S.vf2); }); });
    return [w.out()];
  }
  if (type === 3) { w.u16(1).off(covWrite(S.cov)).u16(S.e.length); S.e.forEach(function (e) { w.off(e.en ? anchorWrite(e.en) : null).off(e.ex ? anchorWrite(e.ex) : null); }); return [w.out()]; }
  if (type === 4 || type === 6) {
    var ma = new W(); ma.u16(S.marks.length); S.marks.forEach(function (mk) { ma.u16(mk.cls).off(mk.a ? anchorWrite(mk.a) : null); });
    var ba = new W(); ba.u16(S.bases.length); S.bases.forEach(function (row) { row.forEach(function (a) { ba.off(a ? anchorWrite(a) : null); }); });
    w.u16(1).off(covWrite(S.c1)).off(covWrite(S.c2)).u16(S.cc).off(ma.out()).off(ba.out()); return [w.out()];
  }
  if (type === 5) {
    var ma5 = new W(); ma5.u16(S.marks.length); S.marks.forEach(function (mk) { ma5.u16(mk.cls).off(mk.a ? anchorWrite(mk.a) : null); });
    var la = new W(); la.u16(S.ligs.length); S.ligs.forEach(function (comps) { var lw = new W(); lw.u16(comps.length); comps.forEach(function (row) { row.forEach(function (a) { lw.off(a ? anchorWrite(a) : null); }); }); la.off(lw.out()); });
    w.u16(1).off(covWrite(S.c1)).off(covWrite(S.c2)).u16(S.cc).off(ma5.out()).off(la.out()); return [w.out()];
  }
  if (type === 7 || type === 8) return [writeContext(S)];
  throw new Error('writeSub GPOS ' + type);
}

function serialize(m) {
  var kind = m.kind, EXT = kind === 'GSUB' ? 7 : 9;
  var scripts = m.scripts.slice().sort(function (a, b) { return a.tag < b.tag ? -1 : a.tag > b.tag ? 1 : 0; });
  function lsw(l) { var w = new W(); w.u16(0).u16(l.req === undefined ? 0xFFFF : l.req).u16(l.feats.length); l.feats.forEach(function (x) { w.u16(x); }); return w.out(); }
  var sw = new W(); sw.u16(scripts.length);
  var sblobs = scripts.map(function (s) {
    var langs = s.langs.slice().sort(function (a, b) { return a.tag < b.tag ? -1 : a.tag > b.tag ? 1 : 0; }), w = new W();
    w.off(s.def ? lsw(s.def) : null).u16(langs.length); langs.forEach(function (l) { w.raw(tagBytes(l.tag)); w.off(lsw(l.ls)); }); return w.out();
  });
  scripts.forEach(function (s, i) { sw.raw(tagBytes(s.tag)).off(sblobs[i]); });
  var fw = new W(); fw.u16(m.features.length);
  m.features.forEach(function (f) { fw.raw(tagBytes(f.tag)); var x = new W(); x.u16(0).u16(f.lookups.length); f.lookups.forEach(function (l) { x.u16(l); }); fw.off(x.out()); });
  /* Lookup list: همهٔ زیرجدول‌ها با Extension */
  var lw = new W(), subBlobs = [], items = [];
  m.lookups.forEach(function (L) { var blobs = []; L.subs.forEach(function (S) { writeSub(kind, L.type, S).forEach(function (b) { blobs.push(b); }); }); items.push(blobs); });
  lw.u16(m.lookups.length);
  var lookupBlobs = [], extChunks = [], headerSize = 0;
  /* ساخت دستی: Lookup(type=EXT) -> subtable(ext) -> داده؛ آفست‌ها 32-بیتی */
  var lookupStub = [];
  m.lookups.forEach(function (L, i) { var cnt = items[i].length, hasMs = (L.flag & 0x10) && L.markSet !== null && L.markSet !== undefined; lookupStub.push({ L: L, cnt: cnt, hasMs: !!hasMs, size: 6 + 2 * cnt + (hasMs ? 2 : 0) }); });
  var listHdr = 2 + 2 * m.lookups.length, pos = listHdr, stubPos = [];
  lookupStub.forEach(function (s) { stubPos.push(pos); pos += s.size; });
  var extStart = pos, extPos = [], p2 = extStart;
  items.forEach(function (blobs) { var arr = []; blobs.forEach(function () { arr.push(p2); p2 += 8; }); extPos.push(arr); });
  var dataStart = p2, dataPos = [], p3 = dataStart;
  items.forEach(function (blobs) { var arr = []; blobs.forEach(function (b) { arr.push(p3); p3 += b.length; }); dataPos.push(arr); });
  var total = p3, out = new Uint8Array(total), dv = new DataView(out.buffer);
  dv.setUint16(0, m.lookups.length); m.lookups.forEach(function (L, i) { if (stubPos[i] > 65535) throw new Error('OVF-LOOKUPLIST'); dv.setUint16(2 + 2 * i, stubPos[i]); });
  lookupStub.forEach(function (s, i) {
    var o = stubPos[i]; dv.setUint16(o, EXT); dv.setUint16(o + 2, s.L.flag); dv.setUint16(o + 4, s.cnt);
    for (var j = 0; j < s.cnt; j++) { var eo = extPos[i][j]; dv.setUint16(o + 6 + 2 * j, eo - o); dv.setUint16(eo, 1); dv.setUint16(eo + 2, s.L.type); dv.setUint32(eo + 4, dataPos[i][j] - eo); out.set(items[i][j], dataPos[i][j]); }
    if (s.hasMs) dv.setUint16(o + 6 + 2 * s.cnt, s.L.markSet);
  });
  var scriptList = sw.out(), featureList = fw.out(), lookupList = out;
  var hdr = 10, so = hdr, fo = so + scriptList.length, lo = fo + featureList.length, all = new Uint8Array(lo + lookupList.length), hd = new DataView(all.buffer);
  hd.setUint32(0, 0x00010000); hd.setUint16(4, so); hd.setUint16(6, fo); hd.setUint16(8, lo);
  all.set(scriptList, so); all.set(featureList, fo); all.set(lookupList, lo); return all;
}
function tagBytes(t) { var o = new Uint8Array(4); for (var i = 0; i < 4; i++) o[i] = (t.charCodeAt(i) || 32) & 255; return o; }

/* ---------- ارجاع‌های گلیف و نگاشت ---------- */
/* mapGlyphs: هر شناسهٔ گلیف را با f(g) (undefined = حذف) بازنویسی می‌کند. چیزهایی که بی‌معنا می‌شوند حذف می‌شوند. */
function mapCov(c, f) { var o = []; c.forEach(function (g) { var n = f(g); if (n !== undefined) o.push(n); }); return o.sort(function (a, b) { return a - b; }).filter(function (g, i, a) { return i === 0 || g !== a[i - 1]; }); }
function mapCD(cd, f) { var o = {}; Object.keys(cd).forEach(function (g) { var n = f(+g); if (n !== undefined) o[n] = cd[g]; }); return o; }
function mapCtxSub(S, f, lkMap) {
  function mapRecs(rs) { return rs.map(function (x) { return [x[0], lkMap(x[1])]; }); }
  if (S.kind === 1) {
    var cov = [], sets = [];
    S.cov.forEach(function (g, i) {
      var n = f(g); if (n === undefined || !S.sets[i]) return;
      var rules = S.sets[i].map(function (rl) {
        var ok = true; function mg(a) { return a.map(function (x) { var y = f(x); if (y === undefined) ok = false; return y; }); }
        var nr = { input: mg(rl.input), recs: mapRecs(rl.recs) }; if (S.chain) { nr.back = mg(rl.back); nr.ahead = mg(rl.ahead); }
        return ok ? nr : null;
      }).filter(Boolean);
      if (rules.length) { cov.push([n, rules]); }
    });
    cov.sort(function (a, b) { return a[0] - b[0]; });
    if (!cov.length) return null;
    return { fmt: 1, kind: 1, chain: S.chain, cov: cov.map(function (x) { return x[0]; }), sets: cov.map(function (x) { return x[1]; }) };
  }
  if (S.kind === 2) {
    var ncov = mapCov(S.cov, f); if (!ncov.length) return null;
    var T = { fmt: 2, kind: 2, chain: S.chain, cov: ncov, cdI: mapCD(S.cdI, f), sets: S.sets.map(function (rules) { return rules ? rules.map(function (rl) { var n = { input: rl.input, recs: mapRecs(rl.recs) }; if (S.chain) { n.back = rl.back; n.ahead = rl.ahead; } return n; }) : null; }) };
    if (S.chain) { T.cdB = mapCD(S.cdB, f); T.cdA = mapCD(S.cdA, f); }
    return T;
  }
  var ok3 = true; function mc(a) { return a.map(function (c) { var n = mapCov(c, f); if (!n.length) ok3 = false; return n; }); }
  var T3 = { fmt: 3, kind: 3, chain: S.chain, inputC: mc(S.inputC), recs: mapRecs(S.recs) }; if (S.chain) { T3.backC = mc(S.backC); T3.aheadC = mc(S.aheadC); }
  return ok3 ? T3 : null;
}
function mapSub(kind, type, S, f, lkMap) {
  var i, o;
  if (kind === 'GSUB') {
    if (type === 1) { o = {}; Object.keys(S.map).forEach(function (g) { var a = f(+g), b = f(S.map[g]); if (a !== undefined && b !== undefined) o[a] = b; }); return Object.keys(o).length ? { fmt: 2, map: o } : null; }
    if (type === 2 || type === 3) { o = {}; Object.keys(S.map).forEach(function (g) { var a = f(+g); if (a === undefined) return; var outs = S.map[g].map(f); if (type === 2 && outs.some(function (x) { return x === undefined; })) return; if (type === 3) outs = outs.filter(function (x) { return x !== undefined; }); if (outs.length) o[a] = outs; }); return Object.keys(o).length ? { fmt: 1, map: o } : null; }
    if (type === 4) { o = {}; Object.keys(S.ligs).forEach(function (g) { var a = f(+g); if (a === undefined) return; var ls = S.ligs[g].map(function (l) { var out = f(l.out), cs = l.comps.map(f); return (out === undefined || cs.some(function (x) { return x === undefined; })) ? null : { out: out, comps: cs }; }).filter(Boolean); if (ls.length) o[a] = ls; }); return Object.keys(o).length ? { fmt: 1, ligs: o } : null; }
    if (type === 5 || type === 6) return mapCtxSub(S, f, lkMap);
    if (type === 8) { var cov = [], subs = []; S.cov.forEach(function (g, i) { var a = f(g), b = f(S.subs[i]); if (a !== undefined && b !== undefined) { cov.push([a, b]); } }); cov.sort(function (x, y) { return x[0] - y[0]; }); if (!cov.length) return null; var ok = true; function mc8(a) { return a.map(function (c) { var n = mapCov(c, f); if (!n.length) ok = false; return n; }); } var bk = mc8(S.backC), ak = mc8(S.aheadC); return ok ? { fmt: 1, cov: cov.map(function (x) { return x[0]; }), backC: bk, aheadC: ak, subs: cov.map(function (x) { return x[1]; }) } : null; }
    throw new Error('mapSub GSUB ' + type);
  }
  if (type === 1) {
    var cv = [], vs = []; S.cov.forEach(function (g, i) { var a = f(g); if (a !== undefined) { cv.push(a); vs.push(S.vals ? S.vals[i] : S.val); } });
    if (!cv.length) return null; var idx = cv.map(function (_, i) { return i; }).sort(function (a, b) { return cv[a] - cv[b]; });
    var T = { fmt: S.fmt, cov: idx.map(function (i) { return cv[i]; }), vf: S.vf };
    if (S.vals) T.vals = idx.map(function (i) { return vs[i]; }); else T.val = S.val; return T;
  }
  if (type === 2) {
    if (S.fmt === 1) { var arr = []; S.cov.forEach(function (g, i) { var a = f(g); if (a === undefined) return; var ps = S.sets[i].map(function (p) { var b = f(p.g); return b === undefined ? null : { g: b, v1: p.v1, v2: p.v2 }; }).filter(Boolean); if (ps.length) arr.push([a, ps]); }); if (!arr.length) return null; arr.sort(function (x, y) { return x[0] - y[0]; }); arr.forEach(function (x) { x[1].sort(function (p, q) { return p.g - q.g; }); }); return { fmt: 1, cov: arr.map(function (x) { return x[0]; }), sets: arr.map(function (x) { return x[1]; }), vf1: S.vf1, vf2: S.vf2 }; }
    var nc = mapCov(S.cov, f); if (!nc.length) return null; return { fmt: 2, cov: nc, vf1: S.vf1, vf2: S.vf2, cd1: mapCD(S.cd1, f), cd2: mapCD(S.cd2, f), c1n: S.c1n, c2n: S.c2n, m: S.m };
  }
  if (type === 3) { var c3 = [], e3 = []; S.cov.forEach(function (g, i) { var a = f(g); if (a !== undefined) { c3.push([a, S.e[i]]); } }); if (!c3.length) return null; c3.sort(function (x, y) { return x[0] - y[0]; }); return { fmt: 1, cov: c3.map(function (x) { return x[0]; }), e: c3.map(function (x) { return x[1]; }) }; }
  if (type === 4 || type === 6) {
    var marks = [], mc = []; S.c1.forEach(function (g, i) { var a = f(g); if (a !== undefined) marks.push([a, S.marks[i]]); }); var bs = []; S.c2.forEach(function (g, i) { var a = f(g); if (a !== undefined) bs.push([a, S.bases[i]]); });
    if (!marks.length || !bs.length) return null; marks.sort(function (x, y) { return x[0] - y[0]; }); bs.sort(function (x, y) { return x[0] - y[0]; });
    return { fmt: 1, cc: S.cc, c1: marks.map(function (x) { return x[0]; }), marks: marks.map(function (x) { return x[1]; }), c2: bs.map(function (x) { return x[0]; }), bases: bs.map(function (x) { return x[1]; }) };
  }
  if (type === 5) {
    var m5 = []; S.c1.forEach(function (g, i) { var a = f(g); if (a !== undefined) m5.push([a, S.marks[i]]); }); var l5 = []; S.c2.forEach(function (g, i) { var a = f(g); if (a !== undefined) l5.push([a, S.ligs[i]]); });
    if (!m5.length || !l5.length) return null; m5.sort(function (x, y) { return x[0] - y[0]; }); l5.sort(function (x, y) { return x[0] - y[0]; });
    return { fmt: 1, cc: S.cc, c1: m5.map(function (x) { return x[0]; }), marks: m5.map(function (x) { return x[1]; }), c2: l5.map(function (x) { return x[0]; }), ligs: l5.map(function (x) { return x[1]; }) };
  }
  if (type === 7 || type === 8) return mapCtxSub(S, f, lkMap);
  throw new Error('mapSub GPOS ' + type);
}

/* ---------- closure روی GSUB ---------- */
function ctxRecs(S) {
  var out = []; function add(rs) { rs.forEach(function (x) { out.push(x[1]); }); }
  if (S.kind === 3) add(S.recs); else (S.sets || []).forEach(function (rules) { (rules || []).forEach(function (rl) { add(rl.recs); }); });
  return out;
}
function nestedLookups(L) { var out = []; L.subs.forEach(function (S) { if (S.kind !== undefined) ctxRecs(S).forEach(function (x) { out.push(x); }); }); return out; }
/* مجموعهٔ بستهٔ گلیف: set (Set) را با خروجی lookupهای مجاز گسترش می‌دهد */
function closureGSUB(m, set, lookupIdxs) {
  var changed = true, guard = 0;
  while (changed && guard++ < 50) {
    changed = false;
    lookupIdxs.forEach(function (li) {
      var L = m.lookups[li]; if (!L) return;
      function add(g) { if (!set.has(g)) { set.add(g); changed = true; } }
      L.subs.forEach(function (S) {
        if (L.type === 1) Object.keys(S.map).forEach(function (g) { if (set.has(+g)) add(S.map[g]); });
        else if (L.type === 2 || L.type === 3) Object.keys(S.map).forEach(function (g) { if (set.has(+g)) S.map[g].forEach(add); });
        else if (L.type === 4) Object.keys(S.ligs).forEach(function (g) { if (set.has(+g)) S.ligs[g].forEach(function (l) { if (l.comps.every(function (c) { return set.has(c); })) add(l.out); }); });
        else if (L.type === 8) S.cov.forEach(function (g, i) { if (set.has(g)) add(S.subs[i]); });
      });
    });
  }
  return set;
}
/* lookupهای قابل‌دسترس از ویژگی‌های انتخاب‌شده، همراه با lookupهای تو‌در‌تو */
function reachableLookups(m, featIdxs) {
  var seen = {}, stack = [];
  featIdxs.forEach(function (fi) { m.features[fi].lookups.forEach(function (l) { if (!seen[l]) { seen[l] = 1; stack.push(l); } }); });
  while (stack.length) { var l = stack.pop(), L = m.lookups[l]; if (!L) continue; nestedLookups(L).forEach(function (x) { if (!seen[x]) { seen[x] = 1; stack.push(x); } }); }
  return Object.keys(seen).map(Number).sort(function (a, b) { return a - b; });
}

/* ---------- Subset کامل یک جدول ---------- */
/* opts: {keepFeatures:Set|null (برچسب‌ها)، keepScripts:Set|null} ؛ glyphMap: تابع old->new|undefined ؛ glyphSet برای closure را بیرون می‌سازیم. */
function subsetTable(m, f, opts) {
  opts = opts || {};
  var keepF = opts.keepFeatures || null, keepS = opts.keepScripts || null;
  var featKeep = [];
  /* برچسب ویژگی‌های قابل‌دسترس از اسکریپت‌های انتخاب‌شده */
  var reachableFeat = null;
  if (keepS) { reachableFeat = {}; m.scripts.forEach(function (s) { if (!keepS.has(s.tag)) return; [s.def].concat(s.langs.map(function (l) { return l.ls; })).forEach(function (ls) { if (!ls) return; ls.feats.forEach(function (x) { reachableFeat[x] = 1; }); if (ls.req !== 0xFFFF && ls.req !== undefined) reachableFeat[ls.req] = 1; }); }); }
  m.features.forEach(function (ft, i) { if ((!keepF || keepF.has(ft.tag)) && (!reachableFeat || reachableFeat[i])) featKeep.push(i); });
  var lks = reachableLookups(m, featKeep), lkNew = {}; lks.forEach(function (l, i) { lkNew[l] = i; });
  function lkMap(l) { return lkNew[l]; }
  var out = { kind: m.kind, version: m.version, scripts: [], features: [], lookups: [] };
  lks.forEach(function (li) {
    var L = m.lookups[li], subs = [];
    L.subs.forEach(function (S) { var T = mapSub(m.kind, L.type, S, f, lkMap); if (T) subs.push(T); });
    out.lookups.push({ type: L.type, flag: L.flag, markSet: L.markSet, subs: subs, orig: li });
  });
  /* ویژگی‌ها: فقط lookupهای غیرخالی؛ سپس lookupهای بی‌مصرف حذف و اندیس‌ها فشرده می‌شوند */
  var nonEmpty = out.lookups.map(function (L) { return L.subs.length > 0; });
  var fSel = [];
  featKeep.forEach(function (fi) { var ft = m.features[fi], ls = ft.lookups.map(lkMap).filter(function (x) { return x !== undefined && nonEmpty[x]; }); if (!ls.length) return; fSel.push({ old: fi, tag: ft.tag, lookups: ls.filter(function (x, i, a) { return a.indexOf(x) === i; }) }); });
  var used = {}, stack = []; fSel.forEach(function (ft) { ft.lookups.forEach(function (l) { if (!used[l]) { used[l] = 1; stack.push(l); } }); });
  while (stack.length) { var cl = stack.pop(); nestedLookups(out.lookups[cl]).forEach(function (x) { if (nonEmpty[x] && !used[x]) { used[x] = 1; stack.push(x); } }); }
  var keepIdx = Object.keys(used).map(Number).sort(function (a, b) { return a - b; }), fin = {}; keepIdx.forEach(function (l, i) { fin[l] = i; });
  var finalLookups = keepIdx.map(function (l) {
    var L = out.lookups[l];
    L.subs.forEach(function (S) { if (S.kind === undefined) return; var fix = function (rs) { for (var q = rs.length - 1; q >= 0; q--) { if (fin[rs[q][1]] === undefined) rs.splice(q, 1); else rs[q][1] = fin[rs[q][1]]; } };
      if (S.kind === 3) fix(S.recs); else (S.sets || []).forEach(function (rules) { (rules || []).forEach(function (rl) { fix(rl.recs); }); }); });
    return L;
  });
  out.lookups = finalLookups;
  var fNew = {}; fSel.forEach(function (ft) { fNew[ft.old] = out.features.length; out.features.push({ tag: ft.tag, lookups: ft.lookups.map(function (x) { return fin[x]; }).sort(function (a, b) { return a - b; }) }); });
  function mapLS(l) { var fe = l.feats.map(function (x) { return fNew[x]; }).filter(function (x) { return x !== undefined; }), rq = l.req === 0xFFFF || l.req === undefined || fNew[l.req] === undefined ? 0xFFFF : fNew[l.req]; return (fe.length || rq !== 0xFFFF) ? { req: rq, feats: fe } : null; }
  m.scripts.forEach(function (s) {
    if (keepS && !keepS.has(s.tag)) return;
    var d = s.def ? mapLS(s.def) : null, langs = []; s.langs.forEach(function (lg) { var x = mapLS(lg.ls); if (x) langs.push({ tag: lg.tag, ls: x }); });
    if (d || langs.length) out.scripts.push({ tag: s.tag, def: d, langs: langs });
  });
  return out;
}

/* ---------- GDEF ---------- */
function parseGDEF(bytes) {
  if (!bytes || bytes.length < 12) return null;
  var r = new R(bytes), ver = r.u32(0), g = { ver: ver, glyphClass: null, attach: null, lig: null, markClass: null, markSets: null, varStore: null }, o;
  if ((o = r.u16(4))) g.glyphClass = cdRead(r, o);
  if ((o = r.u16(6))) { var c = covRead(r, o + r.u16(o)), n = r.u16(o + 2); g.attach = { cov: c, pts: c.map(function (_, i) { var po = o + r.u16(o + 4 + 2 * i), pc = r.u16(po); return u16s(r, po + 2, pc); }) }; }
  if ((o = r.u16(8))) { var c2 = covRead(r, o + r.u16(o)); g.lig = { cov: c2, lg: c2.map(function (_, i) { var lo = o + r.u16(o + 4 + 2 * i), cn = r.u16(lo), arr = []; for (var k = 0; k < cn; k++) { var co = lo + r.u16(lo + 2 + 2 * k), f = r.u16(co), cr = { f: f, v: r.i16(co + 2) }; if (f === 3) { var dof = r.u16(co + 4); cr.d = dof ? devRead(r, co + dof) : null; } arr.push(cr); } return arr; }) }; }
  if ((o = r.u16(10))) g.markClass = cdRead(r, o);
  if (ver >= 0x00010002 && bytes.length >= 14 && (o = r.u16(12))) { var mc = r.u16(o + 2); g.markSets = []; for (var i = 0; i < mc; i++) g.markSets.push(covRead(r, o + r.u32(o + 4 + 4 * i))); }
  if (ver >= 0x00010003 && bytes.length >= 18) { var vo = r.u32(14); if (vo) g.varStore = bytes.slice(vo); }
  return g;
}
function mapGDEF(g, f) {
  var o = { ver: g.ver, glyphClass: g.glyphClass ? mapCD(g.glyphClass, f) : null, markClass: g.markClass ? mapCD(g.markClass, f) : null, attach: null, lig: null, markSets: null, varStore: g.varStore };
  if (g.attach) { var p = []; g.attach.cov.forEach(function (x, i) { var n = f(x); if (n !== undefined) p.push([n, g.attach.pts[i]]); }); p.sort(function (a, b) { return a[0] - b[0]; }); if (p.length) o.attach = { cov: p.map(function (x) { return x[0]; }), pts: p.map(function (x) { return x[1]; }) }; }
  if (g.lig) { var q = []; g.lig.cov.forEach(function (x, i) { var n = f(x); if (n !== undefined) q.push([n, g.lig.lg[i]]); }); q.sort(function (a, b) { return a[0] - b[0]; }); if (q.length) o.lig = { cov: q.map(function (x) { return x[0]; }), lg: q.map(function (x) { return x[1]; }) }; }
  if (g.markSets) o.markSets = g.markSets.map(function (c) { return mapCov(c, f); });
  return o;
}
function serializeGDEF(g) {
  var w = new W(); w.u32(g.markSets ? Math.max(g.ver, 0x00010002) : 0x00010000);
  var nm = g.markSets ? true : false;
  w.off(g.glyphClass && Object.keys(g.glyphClass).length ? cdWrite(g.glyphClass) : null);
  if (g.attach) { var a = new W(); a.off(covWrite(g.attach.cov)).u16(g.attach.cov.length); g.attach.pts.forEach(function (pt) { var pw = new W(); pw.u16(pt.length); pt.forEach(function (x) { pw.u16(x); }); a.off(pw.out()); }); w.off(a.out()); } else w.off(null);
  if (g.lig) { var l = new W(); l.off(covWrite(g.lig.cov)).u16(g.lig.cov.length); g.lig.lg.forEach(function (carets) { var lw = new W(); lw.u16(carets.length); carets.forEach(function (c) { var cw = new W(); cw.u16(c.f).i16(c.v); if (c.f === 3) cw.off(c.d || null); lw.off(cw.out()); }); l.off(lw.out()); }); w.off(l.out()); } else w.off(null);
  w.off(g.markClass && Object.keys(g.markClass).length ? cdWrite(g.markClass) : null);
  if (nm) { var msw = new W(); msw.u16(1).u16(g.markSets.length); var base = 4 + 4 * g.markSets.length, pos = base, offs = [], blobs = g.markSets.map(function (c) { var b = covWrite(c); offs.push(pos); pos += b.length; return b; }); offs.forEach(function (o) { msw.u32(o); }); var head = msw.out(), res = cat([head].concat(blobs)); w.off(res); }
  return w.out();
}

/* ---------- kern (قدیمی، فرمت 0) ---------- */
function parseKern(bytes) {
  if (!bytes || bytes.length < 4) return null; var r = new R(bytes), ver = r.u16(0), n = r.u16(2), o = 4, subs = [];
  if (ver !== 0) return null;
  for (var i = 0; i < n; i++) { var len = r.u16(o + 2), cov = r.u16(o + 4), fmt = cov >> 8; if (fmt !== 0 || !(cov & 1)) return null; var np = r.u16(o + 6), pairs = []; for (var k = 0; k < np; k++) pairs.push([r.u16(o + 14 + 6 * k), r.u16(o + 16 + 6 * k), r.i16(o + 18 + 6 * k)]); subs.push(pairs); o += len; }
  return subs;
}
function serializeKern(subs) {
  var w = new W(); w.u16(0).u16(subs.length); var out = [w.out()];
  subs.forEach(function (pairs) { var s = new W(); var n = pairs.length, sr = 1, es = 0; while (sr * 2 <= n) { sr *= 2; es++; } s.u16(0).u16(14 + 6 * n).u16(1).u16(n).u16(sr * 6).u16(es).u16(n * 6 - sr * 6); pairs.forEach(function (p) { s.u16(p[0]).u16(p[1]).i16(p[2]); }); out.push(s.out()); });
  return cat(out);
}

/* ---------- جمع‌آوری ارجاع‌ها برای اعتبارسنجی ---------- */
function glyphRefs(m) {
  var set = new Set(); function add(g) { set.add(g); }
  m.lookups.forEach(function (L) { L.subs.forEach(function (S) {
    if (S.map) Object.keys(S.map).forEach(function (g) { add(+g); [].concat(S.map[g]).forEach(add); });
    if (S.ligs && !Array.isArray(S.ligs)) Object.keys(S.ligs).forEach(function (g) { add(+g); S.ligs[g].forEach(function (l) { add(l.out); l.comps.forEach(add); }); });
    ['cov', 'c1', 'c2'].forEach(function (k) { if (S[k]) S[k].forEach(add); });
    ['cd1', 'cd2', 'cdI', 'cdB', 'cdA'].forEach(function (k) { if (S[k]) Object.keys(S[k]).forEach(function (g) { add(+g); }); });
    ['backC', 'inputC', 'aheadC'].forEach(function (k) { if (S[k]) S[k].forEach(function (c) { c.forEach(add); }); });
    if (S.subs) S.subs.forEach(add);
    if (S.sets && S.fmt === 1 && L.type === 2) S.sets.forEach(function (ps) { ps.forEach(function (p) { add(p.g); }); });
    if (S.kind === 1 && S.sets) S.sets.forEach(function (rules) { (rules || []).forEach(function (rl) { (rl.input || []).forEach(add); (rl.back || []).forEach(add); (rl.ahead || []).forEach(add); }); });
  }); });
  return set;
}
function maxLookupRef(m) { var mx = 0; m.features.forEach(function (f) { f.lookups.forEach(function (l) { mx = Math.max(mx, l + 1); }); }); return mx; }

FS.otl = { nestedLookups: nestedLookups, parse: parse, serialize: serialize, subsetTable: subsetTable, closureGSUB: closureGSUB, reachableLookups: reachableLookups, parseGDEF: parseGDEF, mapGDEF: mapGDEF, serializeGDEF: serializeGDEF, parseKern: parseKern, serializeKern: serializeKern, glyphRefs: glyphRefs, mapSub: mapSub, maxLookupRef: maxLookupRef, W: W, covWrite: covWrite, cdWrite: cdWrite, cat: cat };
if (typeof module !== 'undefined') module.exports = FS;
})(typeof window !== 'undefined' ? window : globalThis);
