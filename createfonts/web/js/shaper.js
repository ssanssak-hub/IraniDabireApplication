/* Shaper 2.4.0 — موتور shaping واقعی (GSUB/GPOS/GDEF + اتصال عربی/فارسی) و Font Test Lab
   لایهٔ خالص (FS.shape) بدون UI و قابل تست در Node؛ UI در انتها. */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};

/* ---------- نوع اتصال یونیکد (عربی/فارسی/سریانی ساده) ---------- */
var R_SET = {}, D_SET = {}, T_SET = {};
function addR(a, b) { for (var i = a; i <= (b || a); i++) R_SET[i] = 1; }
function addD(a, b) { for (var i = a; i <= (b || a); i++) D_SET[i] = 1; }
function addT(a, b) { for (var i = a; i <= (b || a); i++) T_SET[i] = 1; }
addD(0x620); addD(0x626); addD(0x628); addD(0x62A, 0x62E); addD(0x633, 0x63F); addD(0x640, 0x647); addD(0x649, 0x64A);
addD(0x66E, 0x66F); addD(0x678, 0x687); addD(0x69A, 0x6BF); addD(0x6C1, 0x6C2); addD(0x6CC); addD(0x6CE); addD(0x6D0, 0x6D1); addD(0x6FA, 0x6FC); addD(0x6FF); addD(0x750, 0x758); addD(0x75C, 0x76A); addD(0x76D, 0x770); addD(0x772); addD(0x777); addD(0x77A, 0x77F);
addR(0x622, 0x625); addR(0x627); addR(0x629); addR(0x62F, 0x632); addR(0x648); addR(0x671, 0x673); addR(0x675, 0x677); addR(0x688, 0x699); addR(0x6C0); addR(0x6C3, 0x6CB); addR(0x6CD); addR(0x6CF); addR(0x6D2, 0x6D3); addR(0x6D5); addR(0x6EE, 0x6EF); addR(0x759, 0x75B); addR(0x76B, 0x76C); addR(0x771); addR(0x773, 0x776); addR(0x778, 0x779);
addT(0x610, 0x61A); addT(0x64B, 0x65F); addT(0x670); addT(0x6D6, 0x6DC); addT(0x6DF, 0x6E4); addT(0x6E7, 0x6E8); addT(0x6EA, 0x6ED); addT(0x200C, 0x200C - 0); delete T_SET[0x200C]; addT(0x200B, 0x200B); addT(0x8D3, 0x8E1); addT(0x8E3, 0x8FF);
/* سریانی */ addD(0x712, 0x714); addR(0x710); addR(0x715, 0x719); addD(0x71A, 0x71D); addR(0x71E); addD(0x71F, 0x727); addR(0x728, 0x729); addR(0x72A); addD(0x72B); addR(0x72C); addD(0x72D, 0x72E); addR(0x72F); addT(0x711); addT(0x730, 0x74A); addR(0x74D); addD(0x74E, 0x74F);
/* مغولی و N'Ko */ addD(0x1820, 0x1878); addT(0x180B, 0x180D); addT(0x180F, 0x180F); addD(0x7CA, 0x7EA); addT(0x7EB, 0x7F3);
var C_SET = { 0x200D: 1, 0x180A: 1, 0x7FA: 1 }, DALATH_RISH = { 0x715: 1, 0x716: 1, 0x72A: 1, 0x72F: 1 };
function jt(u) { return D_SET[u] ? 'D' : R_SET[u] ? 'R' : T_SET[u] ? 'T' : C_SET[u] ? 'C' : 'U'; }
function isRTLch(u) { return (u >= 0x590 && u <= 0x8FF) || (u >= 0xFB1D && u <= 0xFDFF) || (u >= 0xFE70 && u <= 0xFEFF) || (u >= 0x10800 && u <= 0x10FFF) || (u >= 0x1EE00 && u <= 0x1EEFF); }
function isArab(u) { return (u >= 0x600 && u <= 0x6FF) || (u >= 0x750 && u <= 0x77F) || (u >= 0x8A0 && u <= 0x8FF) || (u >= 0xFB50 && u <= 0xFDFF) || (u >= 0xFE70 && u <= 0xFEFF); }
function isJoin(u) { return isArab(u) || (u >= 0x700 && u <= 0x74F) || (u >= 0x1800 && u <= 0x18AF) || (u >= 0x7C0 && u <= 0x7FF); }
function isDigit(u) { return (u >= 0x30 && u <= 0x39) || (u >= 0x660 && u <= 0x669) || (u >= 0x6F0 && u <= 0x6F9); }
function isLatinLetter(u) { return (u >= 0x41 && u <= 0x5A) || (u >= 0x61 && u <= 0x7A) || (u >= 0xC0 && u <= 0x24F) || (u >= 0x370 && u <= 0x58F && !isRTLch(u)); }

/* کلاس ترکیبی اصلاح‌شدهٔ اعراب (UAX #53 / HarfBuzz): شدّه = 26 تا به حرف نزدیک‌تر بنشیند */
var CC = { 0x618: 30, 0x619: 31, 0x61A: 32, 0x64B: 27, 0x64C: 28, 0x64D: 29, 0x64E: 30, 0x64F: 31, 0x650: 32, 0x651: 26, 0x652: 34, 0x653: 230, 0x654: 230, 0x655: 220, 0x656: 220, 0x657: 230, 0x658: 230, 0x659: 230, 0x65A: 230, 0x65B: 230, 0x65C: 220, 0x65D: 230, 0x65E: 230, 0x65F: 220, 0x670: 35, 0x6E3: 220, 0x6EA: 220, 0x6ED: 220 };
(function () { var i; for (i = 0x610; i <= 0x617; i++) CC[i] = 230; for (i = 0x6D6; i <= 0x6DC; i++) CC[i] = 230; for (i = 0x6DF; i <= 0x6E2; i++) CC[i] = 230; CC[0x6E4] = 230; CC[0x6E7] = 230; CC[0x6E8] = 230; CC[0x6EB] = 230; CC[0x6EC] = 230; })();
function reorderMarks(cps) {
  var out = [], i = 0;
  while (i < cps.length) {
    if (!CC[cps[i].u]) { out.push(cps[i++]); continue; }
    var j = i; while (j < cps.length && CC[cps[j].u]) j++;
    var seg = cps.slice(i, j).map(function (c, k) { return { c: c, k: k }; });
    seg.sort(function (a, b) { return CC[a.c.u] - CC[b.c.u] || a.k - b.k; });
    seg.forEach(function (x) { out.push(x.c); }); i = j;
  }
  return out;
}

/* ---------- آماده‌سازی فونت (کش) ---------- */
function prep(font) {
  var key = [font.extra && font.extra.GSUB, font.extra && font.extra.GPOS, font.extra && font.extra.GDEF, font.glyphs.length];
  var c = font._shp;
  if (c && c.k[0] === key[0] && c.k[1] === key[1] && c.k[2] === key[2] && c.k[3] === key[3] && c.stamp === glyphStamp(font)) return c;
  var cmap = {}; font.glyphs.forEach(function (g, i) { (g.unicodes || []).forEach(function (u) { if (cmap[u] === undefined) cmap[u] = i; }); });
  c = { k: key, stamp: glyphStamp(font), cmap: cmap,
    gsub: font.extra && font.extra.GSUB ? FS.otl.parse(font.extra.GSUB, 'GSUB') : null,
    gpos: font.extra && font.extra.GPOS ? FS.otl.parse(font.extra.GPOS, 'GPOS') : null,
    gdef: font.extra && font.extra.GDEF ? FS.otl.parseGDEF(font.extra.GDEF) : null, kernMap: null,
    fvG: font.extra && font.extra.GSUB ? parseFV(font.extra.GSUB) : null, fvP: font.extra && font.extra.GPOS ? parseFV(font.extra.GPOS) : null };
  try { var kt = font.extra && font.extra.kern ? FS.otl.parseKern(font.extra.kern) : null; if (kt) { c.kernMap = {}; kt.forEach(function (pairs) { pairs.forEach(function (p) { c.kernMap[p[0] + ',' + p[1]] = (c.kernMap[p[0] + ',' + p[1]] || 0) + p[2]; }); }); } } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('shaper.js', e); }
  font._shp = c; return c;
}
function glyphStamp(font) { var h = font.glyphs.length; for (var i = 0; i < font.glyphs.length; i += 1) { var g = font.glyphs[i]; h = (h * 31 + (g.adv | 0) + (g.unicodes ? g.unicodes.length : 0) * 7) | 0; } return h; }


/* ---------- FeatureVariations (GSUB/GPOS نسخهٔ ۱٫۱) و rvrn ---------- */
function parseFV(b) {
  try {
    if (!b || b.length < 14) return null; var dv = new DataView(b.buffer, b.byteOffset, b.byteLength); if (dv.getUint16(0) !== 1 || dv.getUint16(2) < 1) return null;
    var off = dv.getUint32(10); if (!off) return null; var n = dv.getUint32(off + 4), recs = [];
    for (var i = 0; i < n; i++) {
      var cso = dv.getUint32(off + 8 + i * 8), fso = dv.getUint32(off + 12 + i * 8), conds = [], subs = {};
      if (cso) { var cs = off + cso, cc = dv.getUint16(cs); for (var j = 0; j < cc; j++) { var cp = cs + dv.getUint32(cs + 2 + 4 * j); if (dv.getUint16(cp) === 1) conds.push({ axis: dv.getUint16(cp + 2), min: dv.getInt16(cp + 4) / 16384, max: dv.getInt16(cp + 6) / 16384 }); else conds.push({ bad: true }); } }
      if (fso) { var fs = off + fso, sc = dv.getUint16(fs + 4); for (var q = 0; q < sc; q++) { var fi = dv.getUint16(fs + 6 + 6 * q), ft = fs + dv.getUint32(fs + 8 + 6 * q), lc = dv.getUint16(ft + 2), lk = []; for (var z = 0; z < lc; z++) lk.push(dv.getUint16(ft + 4 + 2 * z)); subs[fi] = lk; } }
      recs.push({ conds: conds, subs: subs });
    }
    return recs;
  } catch (e) { return null; }
}
function fvSelect(recs, coords) { if (!recs) return null; for (var i = 0; i < recs.length; i++) { var r = recs[i]; if (r.conds.every(function (c) { if (c.bad) return false; var v = coords[c.axis] || 0; return v >= c.min && v <= c.max; })) return r.subs; } return null; }
/* مختصات نرمال‌شده از location کاربر؛ axes: [{tag,min,def,max}]، avar: {tag:[[from,to],...]} */
function normCoords(axes, loc, avar) {
  return (axes || []).map(function (a) {
    var v = loc && loc[a.tag] !== undefined ? loc[a.tag] : a.def; v = Math.max(a.min, Math.min(a.max, v)); var n = v === a.def ? 0 : v < a.def ? (v - a.def) / (a.def - a.min) : (v - a.def) / (a.max - a.def);
    var seg = avar && avar[a.tag]; if (seg && seg.length) { for (var i = 1; i < seg.length; i++) { if (n <= seg[i][0]) { var f0 = seg[i - 1][0], f1 = seg[i][0]; n = f1 === f0 ? seg[i][1] : seg[i - 1][1] + (seg[i][1] - seg[i - 1][1]) * (n - f0) / (f1 - f0); break; } } }
    return n;
  });
}

/* ---------- انتخاب lookupها از script/language ---------- */
function lookupsFor(model, scripts, lang, subst) {
  var out = {}; if (!model) return out;
  var sc = null, i;
  for (i = 0; i < scripts.length && !sc; i++) sc = model.scripts.filter(function (s) { return s.tag === scripts[i]; })[0];
  if (!sc) return out;
  var ls = sc.def;
  if (lang) { var l = sc.langs.filter(function (x) { return x.tag === lang; })[0]; if (l) ls = l.ls; }
  if (!ls) return out;
  var idx = ls.feats.slice(); if (ls.req !== 0xFFFF && ls.req !== undefined) idx.push(ls.req);
  idx.forEach(function (fi) { var f = model.features[fi]; if (!f) return; (out[f.tag] = out[f.tag] || []); (subst && subst[fi] ? subst[fi] : f.lookups).forEach(function (l) { if (out[f.tag].indexOf(l) < 0) out[f.tag].push(l); }); });
  return out;
}

/* ---------- ماشین اعمال lookup ---------- */
function Ctx(font, P, kind, opts) { this.font = font; this.P = P; this.kind = kind; this.model = P[kind]; this.gdef = P.gdef; this.stat = opts.stat; this.rtl = opts.rtl; }
Ctx.prototype.cls = function (g) { return this.gdef && this.gdef.glyphClass ? this.gdef.glyphClass[g] || 0 : 0; };
Ctx.prototype.skip = function (L, g) {
  var f = L.flag, c = this.cls(g);
  if (c === 1 && (f & 2)) return true; if (c === 2 && (f & 4)) return true; if (c === 3 && (f & 8)) return true;
  if (c === 3 && (f & 0xFF00) && this.gdef && this.gdef.markClass && (this.gdef.markClass[g] || 0) !== (f >> 8)) return true;
  if (c === 3 && (f & 0x10) && this.gdef && this.gdef.markSets) { var ms = this.gdef.markSets[L.markSet]; if (!ms || ms.indexOf(g) < 0) return true; }
  return false;
};
function inCov(cov, g) { return cov ? cov.indexOf(g) : -1; }
function nextIdx(ctx, L, G, i, dir) { i += dir; while (i >= 0 && i < G.length && ctx.skip(L, G[i].g)) i += dir; return (i >= 0 && i < G.length) ? i : -1; }
function cdOf(cd, g) { return cd[g] || 0; }

/* تطبیق زنجیره (کانتکست) — خروجی: آرایهٔ اندیس‌های ورودی یا null */
function matchCtx(ctx, L, S, G, i, chain) {
  var g = G[i].g, k, j, p, pos = [i], need;
  function run(inputTest, inArr, backTest, back, aheadTest, ahead) {
    pos = [i]; var q = i, n;
    for (n = 0; n < inArr.length; n++) { q = nextIdx(ctx, L, G, q, 1); if (q < 0 || !inputTest(G[q].g, inArr[n], n)) return null; pos.push(q); }
    var e = q, b = i;
    if (chain) {
      for (n = 0; n < back.length; n++) { b = nextIdx(ctx, L, G, b, -1); if (b < 0 || !backTest(G[b].g, back[n], n)) return null; }
      for (n = 0; n < ahead.length; n++) { e = nextIdx(ctx, L, G, e, 1); if (e < 0 || !aheadTest(G[e].g, ahead[n], n)) return null; }
    }
    return pos;
  }
  var eq = function (x, y) { return x === y; };
  if (S.kind === 1) {
    var ci = inCov(S.cov, g); if (ci < 0 || !S.sets[ci]) return null;
    for (k = 0; k < S.sets[ci].length; k++) { var r = S.sets[ci][k]; if (run(eq, r.input, eq, r.back || [], eq, r.ahead || [])) return { pos: pos.slice(), recs: r.recs }; }
    return null;
  }
  if (S.kind === 2) {
    if (inCov(S.cov, g) < 0) return null; var cl = cdOf(S.cdI, g), set = S.sets[cl]; if (!set) return null;
    for (k = 0; k < set.length; k++) {
      var r2 = set[k];
      if (run(function (x, c) { return cdOf(S.cdI, x) === c; }, r2.input, function (x, c) { return cdOf(S.cdB, x) === c; }, r2.back || [], function (x, c) { return cdOf(S.cdA, x) === c; }, r2.ahead || [])) return { pos: pos.slice(), recs: r2.recs };
    }
    return null;
  }
  if (S.kind === 3) {
    var inC = S.inputC; if (inCov(inC[0], g) < 0) return null;
    if (run(function (x, c, n) { return inCov(inC[n + 1], x) >= 0; }, inC.slice(1), function (x, c, n) { return inCov(S.backC[n], x) >= 0; }, S.backC || [], function (x, c, n) { return inCov(S.aheadC[n], x) >= 0; }, S.aheadC || [])) return { pos: pos.slice(), recs: S.recs };
  }
  return null;
}

/* ---------- GSUB ---------- */
function applyGSUBAt(ctx, L, G, i, depth) {
  var g = G[i].g, si, S, ci, n;
  for (si = 0; si < L.subs.length; si++) {
    S = L.subs[si];
    switch (L.type) {
      case 1: if (S.map[g] !== undefined) { G[i].g = S.map[g]; G[i].sub = 1; return { next: i + 1, d: 0 }; } break;
      case 2: if (S.map[g] && S.map[g].length) { var seq = S.map[g], first = G[i], extra = []; first.g = seq[0]; first.sub = 1; for (n = 1; n < seq.length; n++) extra.push({ g: seq[n], u: first.u, cl: first.cl, f: first.f, only: first.only, form: first.form, sub: 1, dx: 0, dy: 0, xa: 0, ya: 0, miss: false }); G.splice.apply(G, [i + 1, 0].concat(extra)); return { next: i + seq.length, d: seq.length - 1 }; } break;
      case 3: if (S.map[g] && S.map[g].length) { G[i].g = S.map[g][0]; G[i].sub = 1; return { next: i + 1, d: 0 }; } break;
      case 4: if (S.ligs[g]) {
        var arr = S.ligs[g];
        for (var li = 0; li < arr.length; li++) {
          var lg = arr[li], q = i, idxs = [i], ok = true;
          for (n = 0; n < lg.comps.length; n++) { q = nextIdx(ctx, L, G, q, 1); if (q < 0 || G[q].g !== lg.comps[n]) { ok = false; break; } idxs.push(q); }
          if (!ok) continue;
          var marksKept = [], last = idxs[idxs.length - 1], cnt = idxs.length;
          // نشانه‌های بین اجزا باقی می‌مانند و به جزء مربوط وصل می‌شوند
          for (var a = i + 1; a <= last; a++) if (idxs.indexOf(a) < 0) { G[a].ligComp = idxs.filter(function (x) { return x < a; }).length; marksKept.push(G[a]); }
          var anyBase = idxs.some(function (x) { return G[x].isBase; }); var head = G[i]; if (anyBase) head.isBase = true; head.g = lg.out; head.ligN = cnt; head.sub = 1; head.lig = true;
          G.splice(i + 1, last - i, ...marksKept);
          return { next: i + 1 + marksKept.length, d: -(last - i - marksKept.length) };
        }
      } break;
      case 5: case 6: {
        var m = matchCtx(ctx, L, S, G, i, L.type === 6);
        if (m) return applyRecs(ctx, m, G, i, depth, applyGSUBAt);
      } break;
      case 8: {
        if (inCov(S.cov, g) >= 0) {
          var okb = true, b = i, e = i, n2;
          for (n2 = 0; n2 < S.backC.length; n2++) { b = nextIdx(ctx, L, G, b, -1); if (b < 0 || inCov(S.backC[n2], G[b].g) < 0) { okb = false; break; } }
          for (n2 = 0; okb && n2 < S.aheadC.length; n2++) { e = nextIdx(ctx, L, G, e, 1); if (e < 0 || inCov(S.aheadC[n2], G[e].g) < 0) { okb = false; break; } }
          if (okb) { G[i].g = S.subs[inCov(S.cov, g)]; G[i].sub = 1; return { next: i - 1, d: 0 }; }
        }
      } break;
    }
  }
  return null;
}
function applyRecs(ctx, m, G, i, depth, fn) {
  if (depth > 6) return { next: i + 1, d: 0 };
  var pos = m.pos.slice(), total = 0;
  m.recs.forEach(function (r) {
    var p = pos[r[0]]; if (p === undefined) return;
    var L = ctx.model.lookups[r[1]]; if (!L) return;
    var res = fn(ctx, L, G, p, depth + 1);
    if (res && res.d) { total += res.d; for (var t = r[0] + 1; t < pos.length; t++) pos[t] += res.d; }
  });
  var lastp = pos[pos.length - 1];
  return { next: lastp + 1, d: total };
}
function runGSUB(ctx, li, G, tag) {
  var L = ctx.model.lookups[li]; if (!L) return;
  var rev = L.type === 8, i = rev ? G.length - 1 : 0, guard = 0;
  while (i >= 0 && i < G.length && guard++ < 100000) {
    var gl = G[i];
    if (ctx.skip(L, gl.g) || (tag && gl.f && gl.f[tag] === false) || (tag && gl.only && !gl.only[tag])) { i += rev ? -1 : 1; continue; }
    var r = applyGSUBAt(ctx, L, G, i, 0);
    if (r) { ctx.stat['GSUB:' + tag] = (ctx.stat['GSUB:' + tag] || 0) + 1; i = rev ? i - 1 : r.next; } else i += rev ? -1 : 1;
  }
}

/* ---------- GPOS ---------- */
function addV(G, i, v, adv) { if (!v) return false; var g = G[i], ch = false; if (v.x) { g.dx += v.x; ch = true; } if (v.y) { g.dy += v.y; ch = true; } if (v.xa) { g.xa += v.xa; ch = true; } if (v.ya) { g.ya += v.ya; ch = true; } return ch; }
function anchorAt(a) { return a ? { x: a.x, y: a.y } : null; }
function applyGPOSAt(ctx, L, G, i, depth) {
  var g = G[i].g, si, S, ci, j;
  for (si = 0; si < L.subs.length; si++) {
    S = L.subs[si];
    switch (L.type) {
      case 1: ci = inCov(S.cov, g); if (ci >= 0) { addV(G, i, S.fmt === 1 ? S.val : S.vals[ci]); return { next: i + 1, d: 0 }; } break;
      case 2: ci = inCov(S.cov, g); if (ci < 0) break; j = nextIdx(ctx, L, G, i, 1); if (j < 0) break;
        var g2 = G[j].g, v1 = null, v2 = null, found = false;
        if (S.fmt === 1) { var set = S.sets[ci] || []; for (var k = 0; k < set.length; k++) if (set[k].g === g2) { v1 = set[k].v1; v2 = set[k].v2; found = true; break; } }
        else { var c1 = cdOf(S.cd1, g), c2 = cdOf(S.cd2, g2); if (S.m[c1] && S.m[c1][c2]) { v1 = S.m[c1][c2].v1; v2 = S.m[c1][c2].v2; found = true; } }
        if (found) { addV(G, i, v1); var had = addV(G, j, v2); return { next: had ? j + 1 : j, d: 0 }; } break;
      case 3: ci = inCov(S.cov, g); if (ci < 0 || !S.e[ci].ex) break; j = nextIdx(ctx, L, G, i, 1); if (j < 0) break;
        var cj = inCov(S.cov, G[j].g); if (cj < 0 || !S.e[cj].en) break;
        var ex = S.e[ci].ex, en = S.e[cj].en, gi_ = G[i], gj_ = G[j], dd; // منطق HarfBuzz (حرکت افقی)
        if (!ctx.rtl) { gi_.xa = ex.x + gi_.dx - gi_.baseAdv; dd = en.x + gj_.dx; gj_.xa -= dd; gj_.dx -= dd; }
        else { dd = ex.x + gi_.dx; gi_.xa -= dd; gi_.dx -= dd; gj_.xa = en.x + gj_.dx - gj_.baseAdv; }
        var yoff = en.y - ex.y;
        if (L.flag & 1) { gi_.dy += yoff; gi_.curParent = gj_; } else { gj_.dy -= yoff; gj_.curParent = gi_; }
        return { next: j, d: 0 };
      case 4: case 6: {
        ci = inCov(S.c1, g); if (ci < 0) break; var mk = S.marks[ci]; if (!mk || !mk.a) break;
        var b = i - 1;
        if (L.type === 4) { while (b >= 0 && ctx.cls(G[b].g) === 3) b--; if (b >= 0 && G[b].ligN && false) b = -1; }
        else { b = i - 1; while (b >= 0 && ctx.skip(L, G[b].g)) b--; if (b >= 0 && ctx.cls(G[b].g) !== 3) b = -1; }
        if (b < 0) break;
        var bi = inCov(S.c2, G[b].g); if (bi < 0) break; var an = S.bases[bi] && S.bases[bi][mk.cls]; if (!an) break;
        G[i].att = { to: G[b], ax: an.x - mk.a.x, ay: an.y - mk.a.y }; return { next: i + 1, d: 0 };
      }
      case 5: {
        ci = inCov(S.c1, g); if (ci < 0) break; var mk5 = S.marks[ci]; if (!mk5 || !mk5.a) break;
        var b5 = i - 1; while (b5 >= 0 && ctx.cls(G[b5].g) === 3) b5--; if (b5 < 0) break;
        var li = inCov(S.c2, G[b5].g); if (li < 0 || !S.ligs[li]) break;
        var comps = S.ligs[li], comp = Math.min(G[i].ligComp !== undefined ? G[i].ligComp : comps.length - 1, comps.length - 1), an5 = comps[comp] && comps[comp][mk5.cls]; if (!an5) break;
        G[i].att = { to: G[b5], ax: an5.x - mk5.a.x, ay: an5.y - mk5.a.y }; return { next: i + 1, d: 0 };
      }
      case 7: case 8: { var m = matchCtx(ctx, L, S, G, i, L.type === 8); if (m) return applyRecs(ctx, m, G, i, depth, applyGPOSAt); } break;
    }
  }
  return null;
}
function runGPOS(ctx, li, G, tag) {
  var L = ctx.model.lookups[li]; if (!L) return; var i = 0, guard = 0;
  while (i < G.length && guard++ < 100000) {
    if (ctx.skip(L, G[i].g) && L.type !== 3) { i++; continue; }
    if (tag && G[i].f && G[i].f[tag] === false) { i++; continue; }
    var r = applyGPOSAt(ctx, L, G, i, 0);
    if (r) { ctx.stat['GPOS:' + tag] = (ctx.stat['GPOS:' + tag] || 0) + 1; i = Math.max(r.next, i + 1); } else i++;
  }
}

/* ---------- bidi کامل (UAX #9) ---------- */
var BRK = { 0x28: 0x29, 0x5B: 0x5D, 0x7B: 0x7D, 0x2045: 0x2046, 0x207D: 0x207E, 0x208D: 0x208E, 0x2308: 0x2309, 0x230A: 0x230B, 0x2329: 0x232A, 0x2768: 0x2769, 0x276A: 0x276B, 0x276C: 0x276D, 0x276E: 0x276F, 0x2770: 0x2771, 0x2772: 0x2773, 0x2774: 0x2775, 0x27C5: 0x27C6, 0x27E6: 0x27E7, 0x27E8: 0x27E9, 0x27EA: 0x27EB, 0x27EC: 0x27ED, 0x27EE: 0x27EF, 0x2983: 0x2984, 0x2985: 0x2986, 0x2987: 0x2988, 0x2989: 0x298A, 0x298B: 0x298C, 0x2991: 0x2992, 0x2993: 0x2994, 0x2995: 0x2996, 0x2997: 0x2998, 0x29D8: 0x29D9, 0x29DA: 0x29DB, 0x29FC: 0x29FD, 0x2E22: 0x2E23, 0x2E24: 0x2E25, 0x2E26: 0x2E27, 0x2E28: 0x2E29, 0x3008: 0x3009, 0x300A: 0x300B, 0x300C: 0x300D, 0x300E: 0x300F, 0x3010: 0x3011, 0x3014: 0x3015, 0x3016: 0x3017, 0x3018: 0x3019, 0x301A: 0x301B, 0xFE59: 0xFE5A, 0xFE5B: 0xFE5C, 0xFE5D: 0xFE5E, 0xFF08: 0xFF09, 0xFF3B: 0xFF3D, 0xFF5B: 0xFF5D, 0xFF5F: 0xFF60, 0xFF62: 0xFF63 }, BRKR = {};
Object.keys(BRK).forEach(function (k) { BRKR[BRK[k]] = +k; });
function bcanon(u) { return u === 0x2329 ? 0x3008 : u === 0x232A ? 0x3009 : u; }
var EXPL = { 0x202A: 'LRE', 0x202B: 'RLE', 0x202C: 'PDF', 0x202D: 'LRO', 0x202E: 'RLO', 0x2066: 'LRI', 0x2067: 'RLI', 0x2068: 'FSI', 0x2069: 'PDI' };
function btype(u) {
  if (EXPL[u]) return EXPL[u];
  if (u === 0x200E) return 'L'; if (u === 0x200F) return 'R'; if (u === 0x61C) return 'AL';
  if ((u >= 0x30 && u <= 0x39) || (u >= 0x6F0 && u <= 0x6F9) || u === 0xB2 || u === 0xB3 || u === 0xB9) return 'EN';
  if ((u >= 0x660 && u <= 0x669) || u === 0x66B || u === 0x66C || (u >= 0x600 && u <= 0x605) || u === 0x6DD) return 'AN';
  if (u === 0x2B || u === 0x2D) return 'ES';
  if (u === 0x23 || u === 0x24 || u === 0x25 || (u >= 0xA2 && u <= 0xA5) || u === 0xB0 || u === 0xB1 || u === 0x66A || (u >= 0x20A0 && u <= 0x20CF) || (u >= 0x2030 && u <= 0x2034)) return 'ET';
  if (u === 0x2C || u === 0x2E || u === 0x2F || u === 0x3A || u === 0xA0 || u === 0x60C || u === 0x202F) return 'CS';
  if (u === 0xA || u === 0xD || u === 0x2029) return 'B'; if (u === 9 || u === 0x1F) return 'S';
  if (u === 0x20 || (u >= 0x2000 && u <= 0x200A) || u === 0x1680 || u === 0x2028 || u === 0x3000) return 'WS';
  if (u === 0x200B || u === 0x200C || u === 0x200D || u === 0xAD) return 'BN';
  if (T_SET[u] || (u >= 0x300 && u <= 0x36F) || (u >= 0x591 && u <= 0x5BD) || u === 0x5BF || u === 0x5C1 || u === 0x5C2 || u === 0x5C4 || u === 0x5C5 || u === 0x5C7 || (u >= 0x1AB0 && u <= 0x1AFF)) return 'NSM';
  if ((u >= 0x600 && u <= 0x6FF) || (u >= 0x700 && u <= 0x77F) || (u >= 0x780 && u <= 0x7BF) || (u >= 0x8A0 && u <= 0x8FF) || (u >= 0xFB50 && u <= 0xFDFF) || (u >= 0xFE70 && u <= 0xFEFF) || (u >= 0x1EE00 && u <= 0x1EEFF)) return 'AL';
  if ((u >= 0x590 && u <= 0x5FF) || (u >= 0x7C0 && u <= 0x7FF) || (u >= 0xFB1D && u <= 0xFB4F) || (u >= 0x10800 && u <= 0x10FFF) || (u >= 0x1E800 && u <= 0x1EFFF)) return 'R';
  if (u < 0x80) return (u >= 0x41 && u <= 0x5A) || (u >= 0x61 && u <= 0x7A) ? 'L' : 'ON';
  if ((u >= 0xA1 && u <= 0xBF && u !== 0xAA && u !== 0xB5 && u !== 0xBA) || u === 0xD7 || u === 0xF7 || (u >= 0x2010 && u <= 0x2027) || (u >= 0x2035 && u <= 0x205E) || (u >= 0x2190 && u <= 0x2BFF) || (u >= 0x3001 && u <= 0x3004) || (u >= 0x3008 && u <= 0x3020)) return 'ON';
  return 'L';
}
function bidiLevels(cps, dir) {
  var n = cps.length, T0 = cps.map(function (c) { return btype(c.u); }), ty = T0.slice(), lv = new Array(n), i;
  function firstStrong(a, b) { var depth = 0; for (var k = a; k < b; k++) { var t = T0[k]; if (t === 'LRI' || t === 'RLI' || t === 'FSI') depth++; else if (t === 'PDI') { if (depth) depth--; } else if (!depth && (t === 'L' || t === 'R' || t === 'AL')) return t === 'L' ? 0 : 1; } return -1; }
  var base = dir === 'rtl' ? 1 : dir === 'ltr' ? 0 : Math.max(0, firstStrong(0, n));
  // matching PDI
  var match = new Array(n), st = []; for (i = 0; i < n; i++) { if (T0[i] === 'LRI' || T0[i] === 'RLI' || T0[i] === 'FSI') st.push(i); else if (T0[i] === 'PDI' && st.length) { match[st.pop()] = i; } }
  // X1–X8
  var stack = [{ l: base, o: null, iso: false }], ov = 0, oi = 0, vi = 0, MAX = 125;
  function nextOdd(l) { return (l + 1) | 1; } function nextEven(l) { return (l + 2) & ~1; }
  for (i = 0; i < n; i++) {
    var t = T0[i], top = stack[stack.length - 1];
    if (t === 'RLE' || t === 'LRE' || t === 'RLO' || t === 'LRO' || t === 'RLI' || t === 'LRI' || t === 'FSI') {
      var isI = t === 'RLI' || t === 'LRI' || t === 'FSI', rtlx = t === 'RLE' || t === 'RLO' || t === 'RLI';
      if (t === 'FSI') { var e2 = match[i] === undefined ? n : match[i]; rtlx = firstStrong(i + 1, e2) === 1; }
      lv[i] = top.l; if (isI) { if (top.o) ty[i] = top.o; }
      var nl = rtlx ? nextOdd(top.l) : nextEven(top.l);
      if (nl <= MAX && !ov && !oi) { if (isI) vi++; stack.push({ l: nl, o: (t === 'RLO' ? 'R' : t === 'LRO' ? 'L' : null), iso: isI }); } else { if (isI) oi++; else if (!oi) ov++; }
      ty[i] = isI ? ty[i] : 'BN'; continue;
    }
    if (t === 'PDI') {
      if (oi) oi--; else if (vi) { ov = 0; while (!stack[stack.length - 1].iso) stack.pop(); stack.pop(); vi--; }
      top = stack[stack.length - 1]; lv[i] = top.l; if (top.o) ty[i] = top.o; continue;
    }
    if (t === 'PDF') { if (oi) { } else if (ov) ov--; else if (!top.iso && stack.length >= 2) stack.pop(); lv[i] = top.l; ty[i] = 'BN'; continue; }
    if (t === 'B') { lv[i] = base; continue; }
    lv[i] = top.l; if (t === 'BN') continue; if (top.o) ty[i] = top.o;
  }
  // رشته‌های ایزوله و W/N/I
  var removed = ty.map(function (t) { return t === 'BN'; }), idx = [], seqs = [], j, elv = lv.slice(); /* elv: سطح‌های صریح برای sos/eos */
  for (i = 0; i < n; i++) if (!removed[i]) idx.push(i);
  var runs = [], cur = null; idx.forEach(function (k) { if (!cur || lv[k] !== cur.l) { cur = { l: lv[k], ix: [] }; runs.push(cur); } cur.ix.push(k); });
  var runOf = {}; runs.forEach(function (r, ri) { r.ix.forEach(function (k) { runOf[k] = ri; }); });
  runs.forEach(function (r, ri) {
    var first = r.ix[0]; if (T0[first] === 'PDI') { var isMatched = false; for (var q in match) if (match[q] === first) isMatched = true; if (isMatched) return; }
    var seq = { l: r.l, ix: r.ix.slice() }, last = r, guard = 0;
    while (guard++ < 1000) { var lk = last.ix[last.ix.length - 1]; if ((T0[lk] === 'LRI' || T0[lk] === 'RLI' || T0[lk] === 'FSI') && match[lk] !== undefined && runOf[match[lk]] !== undefined) { last = runs[runOf[match[lk]]]; seq.ix = seq.ix.concat(last.ix); } else break; }
    seqs.push(seq);
  });
  seqs.forEach(function (sq) {
    var ix = sq.ix, m = ix.length, e = sq.l % 2 ? 'R' : 'L', tt = ix.map(function (k) { return ty[k]; });
    var prevL = -1, nextL = -1, a = ix[0], b = ix[m - 1];
    for (j = a - 1; j >= 0; j--) if (!removed[j]) { prevL = elv[j]; break; } for (j = b + 1; j < n; j++) if (!removed[j]) { nextL = elv[j]; break; }
    if (T0[b] === 'LRI' || T0[b] === 'RLI' || T0[b] === 'FSI') nextL = -1; if (prevL < 0) prevL = base; if (nextL < 0) nextL = base;
    var sos = Math.max(sq.l, prevL) % 2 ? 'R' : 'L', eos = Math.max(sq.l, nextL) % 2 ? 'R' : 'L', k;
    for (k = 0; k < m; k++) if (tt[k] === 'NSM') { tt[k] = k === 0 ? sos : (/^(LRI|RLI|FSI|PDI)$/.test(tt[k - 1]) ? 'ON' : tt[k - 1]); }
    for (k = 0; k < m; k++) if (tt[k] === 'EN') { var s0 = sos; for (j = k - 1; j >= 0; j--) if (tt[j] === 'L' || tt[j] === 'R' || tt[j] === 'AL') { s0 = tt[j]; break; } if (s0 === 'AL') tt[k] = 'AN'; }
    for (k = 0; k < m; k++) if (tt[k] === 'AL') tt[k] = 'R';
    for (k = 1; k < m - 1; k++) { if (tt[k] === 'ES' && tt[k - 1] === 'EN' && tt[k + 1] === 'EN') tt[k] = 'EN'; else if (tt[k] === 'CS' && tt[k - 1] === tt[k + 1] && (tt[k - 1] === 'EN' || tt[k - 1] === 'AN')) tt[k] = tt[k - 1]; }
    for (k = 0; k < m; k++) if (tt[k] === 'ET') { var s1 = k; while (s1 < m && tt[s1] === 'ET') s1++; var adj = (k > 0 && tt[k - 1] === 'EN') || (s1 < m && tt[s1] === 'EN'); if (adj) for (j = k; j < s1; j++) tt[j] = 'EN'; k = s1 - 1; }
    for (k = 0; k < m; k++) if (tt[k] === 'ES' || tt[k] === 'ET' || tt[k] === 'CS') tt[k] = 'ON';
    for (k = 0; k < m; k++) if (tt[k] === 'EN') { var s2 = sos; for (j = k - 1; j >= 0; j--) if (tt[j] === 'L' || tt[j] === 'R') { s2 = tt[j]; break; } if (s2 === 'L') tt[k] = 'L'; }
    function strongDir(t) { return t === 'L' ? 'L' : (t === 'R' || t === 'EN' || t === 'AN') ? 'R' : null; }
    /* N0: جفت‌کردن براکت‌ها */
    var stk = [], prs = [], q0;
    for (k = 0; k < m; k++) { var chb = cps[ix[k]].u; if (tt[k] !== 'ON') continue;
      if (BRK[chb] !== undefined) { if (stk.length >= 63) break; stk.push({ c: bcanon(BRK[chb]), k: k }); }
      else if (BRKR[chb] !== undefined) { var cc0 = bcanon(chb); for (q0 = stk.length - 1; q0 >= 0; q0--) if (stk[q0].c === cc0) { prs.push([stk[q0].k, k]); stk.length = q0; break; } } }
    prs.sort(function (a, b) { return a[0] - b[0]; });
    prs.forEach(function (pr) {
      var foundE = false, foundO = false, opp = e === 'L' ? 'R' : 'L';
      for (j = pr[0] + 1; j < pr[1]; j++) { var d0 = strongDir(tt[j]); if (d0 === e) foundE = true; else if (d0) foundO = true; }
      var dirB = null;
      if (foundE) dirB = e; else if (foundO) { var ctxd = sos; for (j = pr[0] - 1; j >= 0; j--) { var d1 = strongDir(tt[j]); if (d1) { ctxd = d1; break; } } dirB = ctxd === opp ? opp : e; }
      if (dirB) { tt[pr[0]] = dirB; tt[pr[1]] = dirB; [pr[0], pr[1]].forEach(function (pp) { for (var q1 = pp + 1; q1 < m && T0[ix[q1]] === 'NSM'; q1++) tt[q1] = dirB; }); }
    });
    for (k = 0; k < m; k++) if (/^(B|S|WS|ON|FSI|LRI|RLI|PDI)$/.test(tt[k])) {
      var s3 = k; while (s3 < m && /^(B|S|WS|ON|FSI|LRI|RLI|PDI)$/.test(tt[s3])) s3++;
      var before = k === 0 ? sos : strongDir(tt[k - 1]), after = s3 === m ? eos : strongDir(tt[s3]), dirN = before && before === after ? before : e;
      for (j = k; j < s3; j++) tt[j] = dirN; k = s3 - 1;
    }
    for (k = 0; k < m; k++) { var L2 = sq.l, t3 = tt[k]; if (L2 % 2 === 0) { if (t3 === 'R') L2 += 1; else if (t3 === 'AN' || t3 === 'EN') L2 += 2; } else if (t3 === 'L' || t3 === 'EN' || t3 === 'AN') L2 += 1; lv[ix[k]] = L2; }
  });
  for (i = 0; i < n; i++) if (removed[i]) { lv[i] = i > 0 ? lv[i - 1] : base; }
  // L1: فاصله‌های انتهای خط و جداکننده‌ها به سطح پایه برمی‌گردند
  for (i = n - 1; i >= 0; i--) { if (/^(WS|FSI|LRI|RLI|PDI|BN|LRE|RLE|LRO|RLO|PDF)$/.test(T0[i])) lv[i] = base; else break; }
  for (i = 0; i < n; i++) if (T0[i] === 'S' || T0[i] === 'B') { lv[i] = base; for (j = i - 1; j >= 0 && /^(WS|FSI|LRI|RLI|PDI|BN|LRE|RLE|LRO|RLO|PDF)$/.test(T0[j]); j--) lv[j] = base; }
  return { levels: lv, base: base };
}

/* ---------- تشخیص خط (script) ---------- */
var INDIC = [
  { s: 0x900, e: 0x97F, old: 'deva', nw: 'dev2', pre: [0x93F], ra: [0x930], reph: true }, { s: 0x980, e: 0x9FF, old: 'beng', nw: 'bng2', pre: [0x9BF, 0x9C7, 0x9C8], ra: [0x9B0, 0x9F0], reph: true },
  { s: 0xA00, e: 0xA7F, old: 'guru', nw: 'gur2', pre: [0xA3F], ra: [0xA30], reph: true }, { s: 0xA80, e: 0xAFF, old: 'gujr', nw: 'gjr2', pre: [0xABF], ra: [0xAB0], reph: true },
  { s: 0xB00, e: 0xB7F, old: 'orya', nw: 'ory2', pre: [], ra: [0xB30], reph: true }, { s: 0xB80, e: 0xBFF, old: 'taml', nw: 'tml2', pre: [0xBC6, 0xBC7, 0xBC8], ra: [0xBB0], reph: false },
  { s: 0xD80, e: 0xDFF, old: 'sinh', nw: 'sinh', pre: [0xDD9, 0xDDB], ra: [0xDBB], reph: false, sinh: true },
  { s: 0xC00, e: 0xC7F, old: 'telu', nw: 'tel2', pre: [], ra: [0xC30], reph: true }, { s: 0xC80, e: 0xCFF, old: 'knda', nw: 'knd2', pre: [], ra: [0xCB0], reph: true }, { s: 0xD00, e: 0xD7F, old: 'mlym', nw: 'mlm2', pre: [0xD46, 0xD47, 0xD48], ra: [0xD30], reph: false }];
function indicCfg(u) { for (var i = 0; i < INDIC.length; i++) if (u >= INDIC[i].s && u <= INDIC[i].e) return INDIC[i]; return null; }
function isDI(u) { return (u >= 0x200B && u <= 0x200F) || (u >= 0x202A && u <= 0x202E) || (u >= 0x2060 && u <= 0x206F) || u === 0xFEFF || u === 0xAD || u === 0x34F || (u >= 0x180B && u <= 0x180E) || (u >= 0xFE00 && u <= 0xFE0F) || (u >= 0xE0000 && u <= 0xE0FFF); }
function scriptOf(u) {
  if (isArab(u)) return { tag: 'arab', kind: 'arab' };
  if (u >= 0x700 && u <= 0x74F) return { tag: 'syrc', kind: 'arab' }; if (u >= 0x1800 && u <= 0x18AF) return { tag: 'mong', kind: 'arab' }; if (u >= 0x7C0 && u <= 0x7FF) return { tag: 'nko ', kind: 'arab' };
  if ((u >= 0x1100 && u <= 0x11FF) || (u >= 0xA960 && u <= 0xA97F) || (u >= 0xD7B0 && u <= 0xD7FF) || (u >= 0xAC00 && u <= 0xD7A3) || (u >= 0x3130 && u <= 0x318F)) return { tag: 'hang', kind: 'hangul' };
  if ((u >= 0x1780 && u <= 0x17FF) || (u >= 0x19E0 && u <= 0x19FF)) return { tag: 'khmr', kind: 'khmer' };
  if ((u >= 0x1000 && u <= 0x109F) || (u >= 0xA9E0 && u <= 0xA9FF) || (u >= 0xAA60 && u <= 0xAA7F)) return { tag: 'mym2', kind: 'myanmar' };
  if (u >= 0xF00 && u <= 0xFFF) return { tag: 'tibt', kind: 'simple' };
  var ic = indicCfg(u); if (ic) return { tag: ic.nw, kind: 'indic', cfg: ic };
  if (u >= 0xE00 && u <= 0xE7F) return { tag: 'thai', kind: 'thai' }; if (u >= 0xE80 && u <= 0xEFF) return { tag: 'lao ', kind: 'thai' };
  if ((u >= 0x590 && u <= 0x5FF) || (u >= 0xFB1D && u <= 0xFB4F)) return { tag: 'hebr', kind: 'simple' };
  if (u >= 0x780 && u <= 0x7BF) return { tag: 'thaa', kind: 'simple' };
  if ((u >= 0x400 && u <= 0x52F) || (u >= 0x2DE0 && u <= 0x2DFF) || (u >= 0xA640 && u <= 0xA69F)) return { tag: 'cyrl', kind: 'simple' };
  if ((u >= 0x370 && u <= 0x3FF) || (u >= 0x1F00 && u <= 0x1FFF)) return { tag: 'grek', kind: 'simple' };
  if (u >= 0x530 && u <= 0x58F) return { tag: 'armn', kind: 'simple' }; if ((u >= 0x10A0 && u <= 0x10FF)) return { tag: 'geor', kind: 'simple' };
  if (u >= 0x1200 && u <= 0x139F) return { tag: 'ethi', kind: 'simple' };
  if ((u >= 0x4E00 && u <= 0x9FFF) || (u >= 0x3400 && u <= 0x4DBF)) return { tag: 'hani', kind: 'simple' }; if (u >= 0x3040 && u <= 0x30FF) return { tag: 'kana', kind: 'simple' };
  var t = btype(u); if (u < 0x80 ? (t === 'L') : (t === 'L' && !(u >= 0x2000 && u <= 0x2BFF))) return { tag: 'latn', kind: 'simple' };
  return null; // مشترک (فاصله، علائم، رقم): از همسایه به ارث می‌برد
}

/* ---------- Indic: خوشه‌بندی هجا و بازچینی ---------- */
function icat(u, cfg) {
  if (u === 0x200D) return 'ZWJ'; if (u === 0x200C) return 'ZWNJ'; var o = u - cfg.s;
  if (cfg.sinh) { if (u >= 0xD9A && u <= 0xDC6) return 'C'; if (u >= 0xD85 && u <= 0xD96) return 'V'; if (u === 0xDCA) return 'H'; if ((u >= 0xDCF && u <= 0xDDF) || u === 0xDF2 || u === 0xDF3) return 'M'; if (u === 0xD82 || u === 0xD83) return 'SM'; return 'X'; }
  if (o < 0 || o > 0x7F) return 'X';
  if (o === 0x4D) return 'H'; if (o === 0x3C) return 'N';
  if ((o >= 0x15 && o <= 0x39) || (o >= 0x58 && o <= 0x5F) || (cfg.s === 0x900 && o >= 0x78 && o <= 0x7F) || (cfg.s === 0xB00 && o === 0x71) || (cfg.s === 0xD00 && o === 0x3A)) return 'C';
  if ((o >= 0x04 && o <= 0x14) || o === 0x60 || o === 0x61 || (cfg.s === 0xD00 && o <= 0x0C)) return 'V';
  if ((o >= 0x3E && o <= 0x4C) || (o >= 0x55 && o <= 0x57) || o === 0x62 || o === 0x63) return 'M';
  if (o <= 0x03 || (o >= 0x51 && o <= 0x54) || (cfg.s === 0xA00 && (o === 0x70 || o === 0x71)) || (cfg.s === 0xA00 && o === 0x3C)) return 'SM';
  return 'X';
}
function indicSyllables(cps, cfg) {
  var cat = cps.map(function (c) { return icat(c.u, cfg); }), out = [], i = 0, n = cps.length;
  while (i < n) {
    var a = i, c = cat[i];
    if (c === 'C' || c === 'V') {
      if (c === 'C') {
        for (;;) { i++; if (cat[i] === 'N') i++; if (cat[i] === 'H') { i++; if (cat[i] === 'ZWJ' || cat[i] === 'ZWNJ') i++; if (cat[i] === 'C') continue; } break; }
        if (cat[i - 1] === 'H' || cat[i - 1] === 'ZWJ' || cat[i - 1] === 'ZWNJ') { /* هجا با هلنت پایان یافت */ } else { while (cat[i] === 'M' || cat[i] === 'N' || cat[i] === 'H' || cat[i] === 'ZWJ') { i++; } }
      } else { i++; if (cat[i] === 'N') i++; while (cat[i] === 'M' || cat[i] === 'H' || cat[i] === 'ZWJ') i++; }
      while (cat[i] === 'SM') i++;
      out.push({ a: a, b: i, type: c === 'C' ? 'cons' : 'vowel' });
    } else { i++; while (cat[i] === 'SM' || cat[i] === 'N' || cat[i] === 'M') i++; out.push({ a: a, b: i, type: 'other' }); }
  }
  return { syl: out, cat: cat };
}
function wouldSub(ctxS, P, tags, seqGlyphs, tl) {
  var any = false;
  tags.forEach(function (tag) { (tl[tag] || []).forEach(function (li) { if (any) return; var L = ctxS.model.lookups[li]; if (!L) return; var tmp = seqGlyphs.map(function (g) { return { g: g, f: {} }; }); for (var i = 0; i < tmp.length && !any; i++) { var before = tmp.map(function (x) { return x.g; }).join(','); var r; try { r = applyGSUBAt(ctxS, L, tmp, i, 0); } catch (e) { r = null; } if (r && (tmp.length !== seqGlyphs.length || tmp.map(function (x) { return x.g; }).join(',') !== before)) any = true; } }); });
  return any;
}

/* تجزیهٔ ماترای دوقسمتی و همخوان‌های نقطه‌دارِ مستثنا (مثل HarfBuzz) */
var IND_DEC = { 0xDDA: [0xDD9, 0xDCA], 0xDDC: [0xDD9, 0xDCF], 0xDDD: [0xDD9, 0xDCF, 0xDCA], 0xDDE: [0xDD9, 0xDDF], 0x958: [0x915, 0x93C], 0x959: [0x916, 0x93C], 0x95A: [0x917, 0x93C], 0x95B: [0x91C, 0x93C], 0x95C: [0x921, 0x93C], 0x95D: [0x922, 0x93C], 0x95E: [0x92B, 0x93C], 0x95F: [0x92F, 0x93C],
  0x9CB: [0x9C7, 0x9BE], 0x9CC: [0x9C7, 0x9D7], 0x9DC: [0x9A1, 0x9BC], 0x9DD: [0x9A2, 0x9BC], 0x9DF: [0x9AF, 0x9BC], 0xA33: [0xA32, 0xA3C], 0xA36: [0xA38, 0xA3C], 0xA59: [0xA16, 0xA3C], 0xA5A: [0xA17, 0xA3C], 0xA5B: [0xA1C, 0xA3C], 0xA5E: [0xA2B, 0xA3C],
  0xB48: [0xB47, 0xB56], 0xB4B: [0xB47, 0xB3E], 0xB4C: [0xB47, 0xB57], 0xB5C: [0xB21, 0xB3C], 0xB5D: [0xB22, 0xB3C], 0xBCA: [0xBC6, 0xBBE], 0xBCB: [0xBC7, 0xBBE], 0xBCC: [0xBC6, 0xBD7],
  0xC48: [0xC46, 0xC56], 0xCC0: [0xCBF, 0xCD5], 0xCC7: [0xCC6, 0xCD5], 0xCC8: [0xCC6, 0xCD6], 0xCCA: [0xCC6, 0xCC2], 0xCCB: [0xCC6, 0xCC2, 0xCD5], 0xD4A: [0xD46, 0xD3E], 0xD4B: [0xD47, 0xD3E], 0xD4C: [0xD46, 0xD57] };
function decomposeIndic(cps, cmap) {
  var out = []; cps.forEach(function (c) { var d = IND_DEC[c.u]; if (d && d.every(function (x) { return cmap[x] !== undefined; })) d.forEach(function (x) { out.push({ u: x, cl: c.cl }); }); else out.push(c); }); return out;
}

/* ---------- خمر / میانمار / هانگول ---------- */
var KH_DEC = { 0x17BE: [0x17C1, 0x17BE], 0x17BF: [0x17C1, 0x17BF], 0x17C0: [0x17C1, 0x17C0], 0x17C4: [0x17C1, 0x17C4], 0x17C5: [0x17C1, 0x17C5] };
function decomposeKhmer(cps, cmap) { var out = []; cps.forEach(function (c) { var d = KH_DEC[c.u]; if (d && cmap[d[0]] !== undefined) d.forEach(function (x) { out.push({ u: x, cl: c.cl }); }); else out.push(c); }); return out; }
function khCat(u) { if (u === 0x179A) return 'Ra'; if (u >= 0x1780 && u <= 0x17A2) return 'C'; if (u >= 0x17A3 && u <= 0x17B3) return 'V'; if (u === 0x17D2) return 'Coeng'; if (u === 0x200D) return 'ZWJ'; if (u === 0x200C) return 'ZWNJ'; if (u >= 0x17C1 && u <= 0x17C3) return 'VPre'; return 'M'; }
function khmerReorder(G, allowAll) {
  var n = G.length, i = 0; function isB(c) { return c === 'C' || c === 'Ra' || c === 'V'; }
  function syl(s, e) {
    var k, q; for (k = s; k < e; k++) allowAll(G[k], ['pres', 'abvs', 'blws', 'psts']);
    var nc = 0;
    for (q = s + 1; q < e; q++) {
      if (khCat(G[q].u) === 'Coeng' && nc <= 2 && q + 1 < e) {
        nc++;
        if (khCat(G[q + 1].u) === 'Ra') { var pair = G.splice(q, 2); pair.forEach(function (x) { x.only.pref = true; }); G.splice.apply(G, [s, 0].concat(pair)); for (k = q + 2; k < e; k++) G[k].only.cfar = true; break; }
        G[q].only.blwf = G[q + 1].only.blwf = true; G[q].only.abvf = G[q + 1].only.abvf = true; G[q].only.pstf = G[q + 1].only.pstf = true; q++;
      }
    }
    for (q = s + 1; q < e; q++) if (khCat(G[q].u) === 'VPre') { var t = G.splice(q, 1)[0]; G.splice(s, 0, t); } /* ماترای پیش‌پایه به ابتدای هجا */
  }
  while (i < n) {
    if (!isB(khCat(G[i].u))) { allowAll(G[i], ['pres', 'abvs', 'blws', 'psts']); i++; continue; }
    var j = i + 1;
    while (j < n) { var c = khCat(G[j].u); if (c === 'Coeng') j += (j + 1 < n && isB(khCat(G[j + 1].u))) ? 2 : 1; else if (c === 'M' || c === 'VPre' || c === 'ZWJ' || c === 'ZWNJ') j++; else break; }
    syl(i, j); i = j;
  }
}
function mmCat(u) {
  if (u === 0x1031) return 'VPre'; if (u === 0x103C) return 'MR'; if (u === 0x1039) return 'Vir'; if (u === 0x103A) return 'Asat';
  if ((u >= 0x1000 && u <= 0x1021) || (u >= 0x1023 && u <= 0x1027) || u === 0x1029 || u === 0x102A || u === 0x103F || (u >= 0x1050 && u <= 0x1055) || (u >= 0x105A && u <= 0x105D) || u === 0x1061 || u === 0x1065 || u === 0x1066 || (u >= 0x106E && u <= 0x1070) || (u >= 0x1075 && u <= 0x1081) || u === 0x108E || (u >= 0xA9E0 && u <= 0xA9E4) || (u >= 0xA9E7 && u <= 0xA9EF) || (u >= 0xA9FA && u <= 0xA9FE) || (u >= 0xAA60 && u <= 0xAA6F) || (u >= 0xAA71 && u <= 0xAA76) || u === 0xAA7A || u === 0xAA7E || u === 0xAA7F || u === 0x1022 || u === 0x1028) return 'C';
  return 'M';
}
function myanmarReorder(G, allowAll) { /* فقط وقتی فونت جدول mym2 دارد (مثل HarfBuzz) */
  var n = G.length, i = 0;
  while (i < n) {
    allowAll(G[i], ['pres', 'abvs', 'blws', 'psts', 'rphf', 'pref', 'blwf', 'pstf', 'half']);
    if (mmCat(G[i].u) !== 'C') { i++; continue; }
    var j = i + 1; while (j < n) { var c = mmCat(G[j].u); if (c === 'C') { if (mmCat(G[j - 1].u) === 'Vir') j++; else break; } else { allowAll(G[j], ['pres', 'abvs', 'blws', 'psts', 'rphf', 'pref', 'blwf', 'pstf', 'half']); j++; } }
    var s = i, kin = (G[s].u === 0x1004 && s + 3 < j && G[s + 1].u === 0x103A && G[s + 2].u === 0x1039 && mmCat(G[s + 3].u) === 'C') ? 3 : 0, b = s + kin, q;
    for (q = b + 1; q < j; q++) if (G[q].u === 0x103C) { var mr = G.splice(q, 1)[0]; G.splice(b, 0, mr); break; }
    for (q = b + 1; q < j; q++) if (G[q].u === 0x1031) { var vp = G.splice(q, 1)[0]; G.splice(b, 0, vp); break; }
    i = j;
  }
}

/* ---------- شکل‌دهی یک run ---------- */
var STAGES_AR = [['ccmp', 'locl'], ['isol', 'fina', 'fin2', 'fin3', 'medi', 'med2', 'init'], ['rlig', 'rclt', 'calt', 'liga', 'clig', 'mset']];
var STAGES_LT = [['ccmp', 'locl'], ['rlig', 'rclt', 'liga', 'clig', 'calt']];
var POS_FEATS = ['kern', 'dist', 'curs', 'mark', 'mkmk', 'abvm', 'blwm'], VPOS = ['vkrn', 'vpal', 'dist', 'curs', 'mark', 'mkmk', 'abvm', 'blwm'];
var BASIC_IN = ['nukt', 'akhn', 'rphf', 'rkrf', 'pref', 'blwf', 'abvf', 'half', 'pstf', 'vatu', 'cjct'], PRES_IN = ['pres', 'abvs', 'blws', 'psts', 'haln', 'calt', 'clig', 'liga', 'rlig'];
var MIRROR = { 0x28: 0x29, 0x29: 0x28, 0x5B: 0x5D, 0x5D: 0x5B, 0x7B: 0x7D, 0x7D: 0x7B, 0x3C: 0x3E, 0x3E: 0x3C, 0xAB: 0xBB, 0xBB: 0xAB };
Object.keys(BRK).forEach(function (k) { MIRROR[k] = BRK[k]; MIRROR[BRK[k]] = +k; });
function shapeRun(font, P, cps, rtl, sc, o, stat) {
  var tag = sc.tag, kind = sc.kind, vertical = !!o.vertical;
  if (kind === 'indic') cps = decomposeIndic(cps, P.cmap);
  if (kind === 'khmer') cps = decomposeKhmer(cps, P.cmap);
  var G = cps.map(function (c) { var u = c.u; if (rtl && MIRROR[u] && P.cmap[MIRROR[u]] !== undefined) u = MIRROR[u]; var gi = P.cmap[u]; return { g: gi === undefined ? 0 : gi, u: c.u, cl: c.cl, f: {}, dx: 0, dy: 0, xa: 0, ya: 0, miss: gi === undefined }; });
  var ar = kind === 'arab', i;
  var userOn = function (t) { return o.features[t] === undefined ? true : !!o.features[t]; };
  function allowAll(x, extra) { x.only = {}; ['rvrn', 'ccmp', 'locl', 'rlig', 'rclt', 'calt', 'liga', 'clig', 'mset', 'vert', 'vrt2', 'vrtr'].concat(extra || []).forEach(function (f) { x.only[f] = true; }); o.userTags.forEach(function (f) { x.only[f] = true; }); }
  if (kind === 'thai') { // سارا‌ام → نیکهیت + سارا‌آ، و جابه‌جایی علامت تُن
    for (i = G.length - 1; i >= 0; i--) { if (G[i].u === 0xE33 || G[i].u === 0xEB3) { var nk = G[i].u === 0xE33 ? 0xE4D : 0xECD, aa = G[i].u === 0xE33 ? 0xE32 : 0xEB2; var gn = P.cmap[nk], ga = P.cmap[aa]; if (gn !== undefined && ga !== undefined) { var tone = (i > 0 && ((G[i - 1].u >= 0xE48 && G[i - 1].u <= 0xE4B) || (G[i - 1].u >= 0xEC8 && G[i - 1].u <= 0xECB))) ? G.splice(i - 1, 1)[0] : null; var at = tone ? i - 1 : i; var nikh = { g: gn, u: nk, cl: G[at].cl, f: {}, dx: 0, dy: 0, xa: 0, ya: 0 }; G[at].g = ga; G[at].u = aa; G.splice(at, 0, nikh); if (tone) G.splice(at + 1, 0, tone); } } }
  }
  if (ar) {
    var types = cps.map(function (c) { return jt(c.u); });
    for (i = 0; i < G.length; i++) {
      var t = types[i]; if (t === 'T') continue;
      var p = i - 1; while (p >= 0 && types[p] === 'T') p--; var n = i + 1; while (n < G.length && types[n] === 'T') n++;
      var prevJ = p >= 0 && (types[p] === 'D' || types[p] === 'C') && (t === 'D' || t === 'R'), nextJ = n < G.length && (t === 'D' || t === 'C') && (types[n] === 'D' || types[n] === 'R' || types[n] === 'C');
      if (t === 'C') { prevJ = p >= 0 && (types[p] === 'D'); nextJ = n < G.length && (types[n] === 'D' || types[n] === 'R'); }
      var form = t === 'U' ? null : prevJ && nextJ ? 'medi' : prevJ ? 'fina' : nextJ ? 'init' : 'isol';
      if (tag === 'syrc' && cps[i].u === 0x710 && !prevJ && p >= 0) { var pu = cps[p].u; form = DALATH_RISH[pu] ? 'fin3' : (types[p] === 'R' || types[p] === 'D') ? 'fin2' : form; } /* آلاف پایانی: fin2 پس از حرف راست‌چسب، fin3 پس از دالث/ریش */
      allowAll(G[i]); if (form) G[i].only[form] = true; G[i].form = form;
    }
  }
  if (kind === 'khmer') khmerReorder(G, allowAll);
  if (kind === 'myanmar') myanmarReorder(G, allowAll);
  if (kind === 'hangul') G.forEach(function (x) { allowAll(x); var u = x.u; if ((u >= 0x1100 && u <= 0x115F) || (u >= 0xA960 && u <= 0xA97C)) x.only.ljmo = true; else if ((u >= 0x1160 && u <= 0x11A7) || (u >= 0xD7B0 && u <= 0xD7C6)) x.only.vjmo = true; else if ((u >= 0x11A8 && u <= 0x11FF) || (u >= 0xD7CB && u <= 0xD7FB)) x.only.tjmo = true; });
  var base = G.map(function (x) { return x.g; });
  var ctxS = new Ctx(font, P, 'gsub', { stat: stat, rtl: rtl }), ctxP = new Ctx(font, P, 'gpos', { stat: stat, rtl: rtl });
  var scripts = kind === 'indic' ? [sc.cfg.nw, sc.cfg.old, 'DFLT', 'latn'] : [tag, 'DFLT', 'latn'];
  var tl = lookupsFor(P.gsub, scripts, o.lang, o.fvG), tp = lookupsFor(P.gpos, scripts, o.lang, o.fvP);
  function on(t, def) { return o.features[t] === undefined ? def : !!o.features[t]; }
  function runStage(st) { var jobs = []; st.forEach(function (t) { if (!on(t, true) || !tl[t]) return; tl[t].forEach(function (li) { jobs.push([li, t]); }); }); jobs.sort(function (a, b) { return a[0] - b[0]; }); jobs.forEach(function (j) { runGSUB(ctxS, j[0], G, j[1]); }); }
  var userTail = o.userTags.filter(function (t) { return !POS_FEATS.concat(VPOS, ['isol', 'init', 'medi', 'fina']).includes(t); });
  if (P.gsub) {
    runStage(['rvrn']); /* جایگزینی‌های FeatureVariations پیش از همهٔ ویژگی‌ها */
    if (kind === 'indic') {
      var cfg = sc.cfg, sy = indicSyllables(cps, cfg), cat = sy.cat, syls = sy.syl;
      G.forEach(function (x) { allowAll(x); });
      syls.forEach(function (S) {
        S.base = -1; if (S.type !== 'cons') return;
        var c0 = S.a, e0 = S.b - 1, hasReph = cfg.reph && cfg.ra.indexOf(cps[S.a].u) >= 0 && cat[S.a + 1] === 'H' && S.b - S.a > 2 && cat.slice(S.a + 2, S.b).indexOf('C') >= 0;
        var start = hasReph ? S.a + 2 : S.a, bi = -1, k;
        for (k = S.b - 1; k >= start; k--) if (cat[k] === 'C') { bi = k; break; }
        while (bi > start) { // اگر این همخوان شکل زیرین/پسین دارد، پایه را به چپ ببر
          var pk = bi - 1; while (pk >= start && cat[pk] === 'N') pk--; if (!(pk >= start && cat[pk] === 'H')) break;
          var cb = bi - 1; while (cb >= start && cat[cb] !== 'C') cb--; if (cb < start) break;
          if (wouldSub(ctxS, P, ['blwf', 'pstf', 'vatu'], [G[pk].g, G[bi].g], tl) || wouldSub(ctxS, P, ['blwf', 'pstf', 'vatu'], [G[cb].g, G[pk].g, G[bi].g], tl)) bi = cb; else break;
        }
        S.base = bi < 0 ? start : bi; S.reph = hasReph; if (hasReph) { G[S.a].only.rphf = true; G[S.a].isReph = true; G[S.a + 1].isReph = true; } G[S.base].isBase = true;
        for (k = S.a; k < S.b; k++) { G[k].syl = S; if (k < S.base) G[k].only.half = true; if (k > S.base) { G[k].only.blwf = true; G[k].only.pstf = true; G[k].only.abvf = true; G[k].only.vatu = true; } if (cat[k] === 'M' && cfg.pre.indexOf(cps[k].u) >= 0) G[k].isPre = true; }
        BASIC_IN.forEach(function (t) { for (k = S.a; k < S.b; k++) if (t !== 'rphf' && t !== 'half' && t !== 'blwf' && t !== 'pstf' && t !== 'abvf' && t !== 'vatu') G[k].only[t] = true; });
      });
      runStage(['ccmp', 'locl']); runStage(BASIC_IN);
      // بازچینی نهایی: ماترای پیش‌پایه به ابتدای هجا، ری‌فِ به بعد از پایه
      var seen = []; for (i = 0; i < G.length; i++) { var sy1 = G[i].syl; if (sy1 && seen.indexOf(sy1) < 0) seen.push(sy1); }
      seen.forEach(function (S) {
        var idx = []; for (var k = 0; k < G.length; k++) if (G[k].syl === S) idx.push(k); if (!idx.length) return;
        var a0 = idx[0], b0 = idx[idx.length - 1], seg = G.slice(a0, b0 + 1), rest;
        var pre = seg.filter(function (x) { return x.isPre; }), formed = S.reph && seg.some(function (x) { return x.isReph && x.sub; }), reph = formed ? seg.filter(function (x) { return x.isReph; }) : [];
        rest = seg.filter(function (x) { return pre.indexOf(x) < 0 && reph.indexOf(x) < 0; });
        var gb = rest.filter(function (x) { return x.isBase; })[0], bpos = gb ? rest.indexOf(gb) : rest.length - 1;
        if (reph.length) rest.splice.apply(rest, [bpos + 1, 0].concat(reph));
        var out2 = pre.concat(rest); for (var q = 0; q < out2.length; q++) G[a0 + q] = out2[q];
      });
      G.forEach(function (x) { allowAll(x, PRES_IN.concat(['half'])); });
      runStage(['pres', 'abvs', 'blws', 'psts', 'haln']); runStage(['calt', 'clig', 'liga', 'rlig'].concat(userTail));
    } else {
      var stages = (kind === 'khmer' ? [['ccmp', 'locl'], ['pref'], ['blwf'], ['abvf'], ['pstf'], ['cfar'], ['pres', 'abvs', 'blws', 'psts', 'clig', 'calt', 'rlig', 'liga']] : kind === 'hangul' ? [['ccmp', 'locl'], ['ljmo', 'vjmo', 'tjmo'], ['calt', 'clig', 'liga', 'rlig']] : kind === 'myanmar' ? [['ccmp', 'locl'], ['rphf'], ['pref'], ['blwf'], ['pstf'], ['pres', 'abvs', 'blws', 'psts', 'clig', 'calt', 'rlig', 'liga']] : (ar ? STAGES_AR : STAGES_LT)).map(function (s) { return s.slice(); });
      if (vertical) stages[0] = stages[0].concat(['vert', 'vrt2', 'vrtr']);
      var last = stages[stages.length - 1]; userTail.forEach(function (t) { if (last.indexOf(t) < 0) last.push(t); });
      stages.forEach(runStage);
    }
  }
  G.forEach(function (x) { var gl = font.glyphs[x.g]; x.baseAdv = vertical ? (gl && gl.vadv != null ? gl.vadv : (font.hhea.asc - font.hhea.desc)) : (gl ? gl.adv : 0); x.hAdv = gl ? gl.adv : 0; x.xa = 0; if (isDI(x.u) && !x.sub) { x.hide = true; x.miss = false; x.baseAdv = 0; x.hAdv = 0; } x.adv = x.baseAdv; });
  var zero = P.gdef && P.gdef.glyphClass;
  if (P.gpos) {
    var jobs2 = []; (vertical ? VPOS : POS_FEATS).concat(o.userTags).forEach(function (t) { if (!tp[t] || !on(t, (vertical ? VPOS : POS_FEATS).indexOf(t) >= 0)) return; tp[t].forEach(function (li) { jobs2.push([li, t]); }); });
    jobs2.sort(function (a, b) { return a[0] - b[0]; }); jobs2.forEach(function (j) { runGPOS(ctxP, j[0], G, j[1]); });
  }
  // جدول kern قدیمی: فقط اگر GPOS کرنینگ نداشت
  var hasGposKern = !!(tp[vertical ? 'vkrn' : 'kern'] && tp[vertical ? 'vkrn' : 'kern'].length);
  if (!vertical && !hasGposKern && P.kernMap && on('kern', true)) {
    for (i = 0; i + 1 < G.length; i++) { var kv = P.kernMap[G[i].g + ',' + G[i + 1].g]; if (kv) { G[i].xa += kv; stat['KERN:kern'] = (stat['KERN:kern'] || 0) + 1; } }
  }
  G.forEach(function (x) { x.adv = x.hide ? 0 : (!vertical && zero && kind !== 'indic' && ctxS.cls(x.g) === 3) ? 0 : x.baseAdv + (vertical ? x.ya : x.xa); });
  return { G: G, base: base };
}

/* ---------- نرمال‌سازی یونیکد (ترکیب/تجزیهٔ کانونی مثل HarfBuzz) ---------- */
var NORM_PAIRS = "1t,lc,5c;1t,ld,5d;1t,le,5e;1t,lf,5f;1t,lk,5g;1t,lm,5h;1v,mf,5j;1x,lc,5k;1x,ld,5l;1x,le,5m;1x,lk,5n;21,lc,5o;21,ld,5p;21,le,5q;21,lk,5r;26,lf,5t;27,lc,5u;27,ld,5v;27,le,5w;27,lf,5x;27,lk,5y;2d,lc,61;2d,ld,62;2d,le,63;2d,lk,64;2h,ld,65;2p,lc,68;2p,ld,69;2p,le,6a;2p,lf,6b;2p,lk,6c;2p,lm,6d;2r,mf,6f;2t,lc,6g;2t,ld,6h;2t,le,6i;2t,lk,6j;2x,lc,6k;2x,ld,6l;2x,le,6m;2x,lk,6n;32,lf,6p;33,lc,6q;33,ld,6r;33,le,6s;33,lf,6t;33,lk,6u;39,lc,6x;39,ld,6y;39,le,6z;39,lk,70;3d,ld,71;3d,lk,73;1t,lg,74;2p,lg,75;1t,li,76;2p,li,77;1t,mg,78;2p,mg,79;1v,ld,7a;2r,ld,7b;1v,le,7c;2r,le,7d;1v,lj,7e;2r,lj,7f;1v,lo,7g;2r,lo,7h;1w,lo,7i;2s,lo,7j;1x,lg,7m;2t,lg,7n;1x,li,7o;2t,li,7p;1x,lj,7q;2t,lj,7r;1x,mg,7s;2t,mg,7t;1x,lo,7u;2t,lo,7v;1z,le,7w;2v,le,7x;1z,li,7y;2v,li,7z;1z,lj,80;2v,lj,81;1z,mf,82;2v,mf,83;20,le,84;2w,le,85;21,lf,88;2x,lf,89;21,lg,8a;2x,lg,8b;21,li,8c;2x,li,8d;21,mg,8e;2x,mg,8f;21,lj,8g;22,le,8k;2y,le,8l;23,mf,8m;2z,mf,8n;24,ld,8p;30,ld,8q;24,mf,8r;30,mf,8s;24,lo,8t;30,lo,8u;26,ld,8z;32,ld,90;26,mf,91;32,mf,92;26,lo,93;32,lo,94;27,lg,98;33,lg,99;27,li,9a;33,li,9b;27,ln,9c;33,ln,9d;2a,ld,9g;36,ld,9h;2a,mf,9i;36,mf,9j;2a,lo,9k;36,lo,9l;2b,ld,9m;37,ld,9n;2b,le,9o;37,le,9p;2b,mf,9q;37,mf,9r;2b,lo,9s;37,lo,9t;2c,mf,9u;38,mf,9v;2c,lo,9w;38,lo,9x;2d,lf,a0;39,lf,a1;2d,lg,a2;39,lg,a3;2d,li,a4;39,li,a5;2d,lm,a6;39,lm,a7;2d,ln,a8;39,ln,a9;2d,mg,aa;39,mg,ab;2f,le,ac;3b,le,ad;2h,le,ae;3d,le,af;2h,lk,ag;2i,ld,ah;3e,ld,ai;2i,lj,aj;3e,lj,ak;2i,lo,al;3e,lo,am;27,m3,bk;33,m3,bl;2d,m3,bz;39,m3,c0;1t,lo,ct;2p,lo,cu;21,lo,cv;2x,lo,cw;27,lo,cx;33,lo,cy;2d,lo,cz;39,lo,d0;64,lg,d1;70,lg,d2;64,ld,d3;70,ld,d4;64,lo,d5;70,lo,d6;64,lc,d7;70,lc,d8;5g,lg,da;6c,lg,db;fa,lg,dc;fb,lg,dd;5i,lg,de;6e,lg,df;1z,lo,di;2v,lo,dj;23,lo,dk;2z,lo,dl;27,mg,dm;33,mg,dn;dm,lg,do;dn,lg,dp;c7,lo,dq;ia,lo,dr;2y,lo,ds;1z,ld,dw;2v,ld,dx;26,lc,e0;32,lc,e1;5h,ld,e2;6d,ld,e3;5i,ld,e4;6e,ld,e5;60,ld,e6;6w,ld,e7;1t,lr,e8;2p,lr,e9;1t,lt,ea;2p,lt,eb;1x,lr,ec;2t,lr,ed;1x,lt,ee;2t,lt,ef;21,lr,eg;2x,lr,eh;21,lt,ei;2x,lt,ej;27,lr,ek;33,lr,el;27,lt,em;33,lt,en;2a,lr,eo;36,lr,ep;2a,lt,eq;36,lt,er;2d,lr,es;39,lr,et;2d,lt,eu;39,lt,ev;2b,me,ew;37,me,ex;2c,me,ey;38,me,ez;20,lo,f2;2w,lo,f3;1t,lj,fa;2p,lj,fb;1x,mf,fc;2t,mf,fd;5y,lg,fe;6u,lg,ff;5x,lg,fg;6t,lg,fh;27,lj,fi;33,lj,fj;fi,lg,fk;fj,lg,fl;2h,lg,fm;3d,lg,fn;4o,ld,p1;pd,ld,p2;ph,ld,p4;pj,ld,p5;pl,ld,p6;pr,ld,p8;px,ld,pa;q1,ld,pb;qy,ld,pc;pl,lk,q2;px,lk,q3;q9,ld,q4;qd,ld,q5;qf,ld,q6;qh,ld,q7;qz,ld,q8;qh,lk,qy;qt,lk,qz;qn,ld,r0;qt,ld,r1;qx,ld,r2;r6,ld,r7;r6,lk,r8;t1,lc,sg;t1,lk,sh;sz,ld,sj;sm,lk,sn;t6,ld,ss;t4,lc,st;tf,li,su;t4,li,t5;u0,li,u1;tx,lc,uo;tx,lk,up;tv,ld,ur;uu,lk,uv;u2,ld,v0;u0,lc,v1;ub,li,v2;vo,lr,vq;vp,lr,vr;t2,li,xt;ty,li,xu;sw,li,y8;ts,li,y9;sw,lk,ya;ts,lk,yb;t1,li,ye;tx,li,yf;yg,lk,yi;yh,lk,yj;t2,lk,yk;ty,lk,yl;t3,lk,ym;tz,lk,yn;t4,lg,yq;u0,lg,yr;t4,lk,ys;u0,lk,yt;ta,lk,yu;u6,lk,yv;yw,lk,yy;yx,lk,yz;tp,lk,z0;ul,lk,z1;tf,lg,z2;ub,lg,z3;tf,lk,z4;ub,lk,z5;tf,ln,z6;ub,ln,z7;tj,lk,z8;uf,lk,z9;tn,lk,zc;uj,lk,zd;17r,18z,17m;17r,190,17n;18o,190,17o;17r,191,17p;18q,190,17q;1cl,190,1c0;1c1,190,1c2;1ci,190,1cj;36t,372,36u;5c5,5dh,5c6;5c7,5dh,5c8;5c9,5dh,5ca;5cb,5dh,5cc;5cd,5dh,5ce;5ch,5dh,5ci;5dm,5dh,5dn;5do,5dh,5dp;5dq,5dh,5ds;5dr,5dh,5dt;5du,5dh,5dv;1t,md,5xc;2p,md,5xd;1u,lj,5xe;2q,lj,5xf;1u,mb,5xg;2q,mb,5xh;1u,mp,5xi;2q,mp,5xj;5j,ld,5xk;6f,ld,5xl;1w,lj,5xm;2s,lj,5xn;1w,mb,5xo;2s,mb,5xp;1w,mp,5xq;2s,mp,5xr;1w,mf,5xs;2s,mf,5xt;1w,ml,5xu;2s,ml,5xv;7m,lc,5xw;7n,lc,5xx;7m,ld,5xy;7n,ld,5xz;1x,ml,5y0;2t,ml,5y1;1x,mo,5y2;2t,mo,5y3;fc,li,5y4;fd,li,5y5;1y,lj,5y6;2u,lj,5y7;1z,lg,5y8;2v,lg,5y9;20,lj,5ya;2w,lj,5yb;20,mb,5yc;2w,mb,5yd;20,lk,5ye;2w,lk,5yf;20,mf,5yg;2w,mf,5yh;20,mm,5yi;2w,mm,5yj;21,mo,5yk;2x,mo,5yl;5r,ld,5ym;6n,ld,5yn;23,ld,5yo;2z,ld,5yp;23,mb,5yq;2z,mb,5yr;23,mp,5ys;2z,mp,5yt;24,mb,5yu;30,mb,5yv;5yu,lg,5yw;5yv,lg,5yx;24,mp,5yy;30,mp,5yz;24,ml,5z0;30,ml,5z1;25,ld,5z2;31,ld,5z3;25,lj,5z4;31,lj,5z5;25,mb,5z6;31,mb,5z7;26,lj,5z8;32,lj,5z9;26,mb,5za;32,mb,5zb;26,mp,5zc;32,mp,5zd;26,ml,5ze;32,ml,5zf;5x,ld,5zg;6t,ld,5zh;5x,lk,5zi;6t,lk,5zj;98,lc,5zk;99,lc,5zl;98,ld,5zm;99,ld,5zn;28,ld,5zo;34,ld,5zp;28,lj,5zq;34,lj,5zr;2a,lj,5zs;36,lj,5zt;2a,mb,5zu;36,mb,5zv;5zu,lg,5zw;5zv,lg,5zx;2a,mp,5zy;36,mp,5zz;2b,lj,600;37,lj,601;2b,mb,602;37,mb,603;9m,lj,604;9n,lj,605;9s,lj,606;9t,lj,607;602,lj,608;603,lj,609;2c,lj,60a;38,lj,60b;2c,mb,60c;38,mb,60d;2c,mp,60e;38,mp,60f;2c,ml,60g;38,ml,60h;2d,mc,60i;39,mc,60j;2d,mo,60k;39,mo,60l;2d,ml,60m;39,ml,60n;a0,ld,60o;a1,ld,60p;a2,lk,60q;a3,lk,60r;2e,lf,60s;3a,lf,60t;2e,mb,60u;3a,mb,60v;2f,lc,60w;3b,lc,60x;2f,ld,60y;3b,ld,60z;2f,lk,610;3b,lk,611;2f,lj,612;3b,lj,613;2f,mb,614;3b,mb,615;2g,lj,616;3c,lj,617;2g,lk,618;3c,lk,619;2h,lj,61a;3d,lj,61b;2i,le,61c;3e,le,61d;2i,mb,61e;3e,mb,61f;2i,mp,61g;3e,mp,61h;2w,mp,61i;38,lk,61j;3b,lm,61k;3d,lm,61l;an,lj,61n;1t,mb,61s;2p,mb,61t;1t,ll,61u;2p,ll,61v;5e,ld,61w;6a,ld,61x;5e,lc,61y;6a,lc,61z;5e,ll,620;6a,ll,621;5e,lf,622;6a,lf,623;61s,le,624;61t,le,625;76,ld,626;77,ld,627;76,lc,628;77,lc,629;76,ll,62a;77,ll,62b;76,lf,62c;77,lf,62d;61s,li,62e;61t,li,62f;1x,mb,62g;2t,mb,62h;1x,ll,62i;2t,ll,62j;1x,lf,62k;2t,lf,62l;5m,ld,62m;6i,ld,62n;5m,lc,62o;6i,lc,62p;5m,ll,62q;6i,ll,62r;5m,lf,62s;6i,lf,62t;62g,le,62u;62h,le,62v;21,ll,62w;2x,ll,62x;21,mb,62y;2x,mb,62z;27,mb,630;33,mb,631;27,ll,632;33,ll,633;5w,ld,634;6s,ld,635;5w,lc,636;6s,lc,637;5w,ll,638;6s,ll,639;5w,lf,63a;6s,lf,63b;630,le,63c;631,le,63d;bk,ld,63e;bl,ld,63f;bk,lc,63g;bl,lc,63h;bk,ll,63i;bl,ll,63j;bk,lf,63k;bl,lf,63l;bk,mb,63m;bl,mb,63n;2d,mb,63o;39,mb,63p;2d,ll,63q;39,ll,63r;bz,ld,63s;c0,ld,63t;bz,lc,63u;c0,lc,63v;bz,ll,63w;c0,ll,63x;bz,lf,63y;c0,lf,63z;bz,mb,640;c0,mb,641;2h,lc,642;3d,lc,643;2h,mb,644;3d,mb,645;2h,ll,646;3d,ll,647;2h,lf,648;3d,lf,649;q9,lv,64g;q9,lw,64h;64g,lc,64i;64h,lc,64j;64g,ld,64k;64h,ld,64l;64g,n6,64m;64h,n6,64n;pd,lv,64o;pd,lw,64p;64o,lc,64q;64p,lc,64r;64o,ld,64s;64p,ld,64t;64o,n6,64u;64p,n6,64v;qd,lv,64w;qd,lw,64x;64w,lc,64y;64x,lc,64z;64w,ld,650;64x,ld,651;ph,lv,654;ph,lw,655;654,lc,656;655,lc,657;654,ld,658;655,ld,659;qf,lv,65c;qf,lw,65d;65c,lc,65e;65d,lc,65f;65c,ld,65g;65d,ld,65h;65c,n6,65i;65d,n6,65j;pj,lv,65k;pj,lw,65l;65k,lc,65m;65l,lc,65n;65k,ld,65o;65l,ld,65p;65k,n6,65q;65l,n6,65r;qh,lv,65s;qh,lw,65t;65s,lc,65u;65t,lc,65v;65s,ld,65w;65t,ld,65x;65s,n6,65y;65t,n6,65z;pl,lv,660;pl,lw,661;660,lc,662;661,lc,663;660,ld,664;661,ld,665;660,n6,666;661,n6,667;qn,lv,668;qn,lw,669;668,lc,66a;669,lc,66b;668,ld,66c;669,ld,66d;pr,lv,66g;pr,lw,66h;66g,lc,66i;66h,lc,66j;66g,ld,66k;66h,ld,66l;qt,lv,66o;qt,lw,66p;66o,lc,66q;66p,lc,66r;66o,ld,66s;66p,ld,66t;66o,n6,66u;66p,n6,66v;px,lw,66x;66x,lc,66z;66x,ld,671;66x,n6,673;qx,lv,674;qx,lw,675;674,lc,676;675,lc,677;674,ld,678;675,ld,679;674,n6,67a;675,n6,67b;q1,lv,67c;q1,lw,67d;67c,lc,67e;67d,lc,67f;67c,ld,67g;67d,ld,67h;67c,n6,67i;67d,n6,67j;q9,lc,67k;qd,lc,67m;qf,lc,67o;qh,lc,67q;qn,lc,67s;qt,lc,67u;qx,lc,67w;64g,n9,680;64h,n9,681;64i,n9,682;64j,n9,683;64k,n9,684;64l,n9,685;64m,n9,686;64n,n9,687;64o,n9,688;64p,n9,689;64q,n9,68a;64r,n9,68b;64s,n9,68c;64t,n9,68d;64u,n9,68e;64v,n9,68f;65c,n9,68g;65d,n9,68h;65e,n9,68i;65f,n9,68j;65g,n9,68k;65h,n9,68l;65i,n9,68m;65j,n9,68n;65k,n9,68o;65l,n9,68p;65m,n9,68q;65n,n9,68r;65o,n9,68s;65p,n9,68t;65q,n9,68u;65r,n9,68v;674,n9,68w;675,n9,68x;676,n9,68y;677,n9,68z;678,n9,690;679,n9,691;67a,n9,692;67b,n9,693;67c,n9,694;67d,n9,695;67e,n9,696;67f,n9,697;67g,n9,698;67h,n9,699;67i,n9,69a;67j,n9,69b;q9,li,69c;q9,lg,69d;67k,n9,69e;q9,n9,69f;q4,n9,69g;q9,n6,69i;69i,n9,69j;pd,li,69k;pd,lg,69l;pd,lc,69m;pd,n9,69o;4o,n6,69t;67o,n9,69u;qf,n9,69v;q6,n9,69w;qf,n6,69y;69y,n9,69z;ph,lc,6a0;pj,lc,6a2;pj,n9,6a4;69r,lc,6a5;69r,ld,6a6;69r,n6,6a7;qh,li,6a8;qh,lg,6a9;qy,lc,6aa;qh,n6,6ae;qy,n6,6af;pl,li,6ag;pl,lg,6ah;pl,lc,6ai;6bi,lc,6al;6bi,ld,6am;6bi,n6,6an;qt,li,6ao;qt,lg,6ap;qz,lc,6aq;qp,lv,6as;qp,lw,6at;qt,n6,6au;qz,n6,6av;px,li,6aw;px,lg,6ax;px,lc,6ay;pt,lw,6b0;4o,lc,6b1;67w,n9,6b6;qx,n9,6b7;r2,n9,6b8;qx,n6,6ba;6ba,n9,6bb;pr,lc,6bc;q1,lc,6be;q1,n9,6bg;6mo,mw,6my;6mq,mw,6mz;6ms,mw,6ni;6og,mw,6od;6ok,mw,6oe;6oi,mw,6of;6pv,mw,6pw;6q0,mw,6q1;6q3,mw,6q4;6qr,mw,6qs;6qt,mw,6qu;6rg,mw,6rl;6rn,mw,6ro;6rp,mw,6rr;6rs,mw,6rt;1p,mw,6sg;6sh,mw,6si;6rx,mw,6st;1o,mw,6su;1q,mw,6sv;6sk,mw,6sw;6sl,mw,6sx;6sy,mw,6t0;6sz,mw,6t1;6t2,mw,6t4;6t3,mw,6t5;6t6,mw,6tc;6t7,mw,6td;6te,mw,6tg;6tf,mw,6th;6ti,mw,6tk;6tj,mw,6tl;6ua,mw,6uk;6ug,mw,6ul;6uh,mw,6um;6uj,mw,6un;6t8,mw,6w0;6t9,mw,6w1;6tt,mw,6w2;6tu,mw,6w3;6uq,mw,6wa;6ur,mw,6wb;6us,mw,6wc;6ut,mw,6wd;9jf,9ll,9jg;9jh,9ll,9ji;9jj,9ll,9jk;9jl,9ll,9jm;9jn,9ll,9jo;9jp,9ll,9jq;9jr,9ll,9js;9jt,9ll,9ju;9jv,9ll,9jw;9jx,9ll,9jy;9jz,9ll,9k0;9k1,9ll,9k2;9k4,9ll,9k5;9k6,9ll,9k7;9k8,9ll,9k9;9kf,9ll,9kg;9kf,9lm,9kh;9ki,9ll,9kj;9ki,9lm,9kk;9kl,9ll,9km;9kl,9lm,9kn;9ko,9ll,9kp;9ko,9lm,9kq;9kr,9ll,9ks;9kr,9lm,9kt;9ja,9ll,9lg;9lp,9ll,9lq;9m3,9ll,9m4;9m5,9ll,9m6;9m7,9ll,9m8;9m9,9ll,9ma;9mb,9ll,9mc;9md,9ll,9me;9mf,9ll,9mg;9mh,9ll,9mi;9mj,9ll,9mk;9ml,9ll,9mm;9mn,9ll,9mo;9mp,9ll,9mq;9ms,9ll,9mt;9mu,9ll,9mv;9mw,9ll,9mx;9n3,9ll,9n4;9n3,9lm,9n5;9n6,9ll,9n7;9n6,9lm,9n8;9n9,9ll,9na;9n9,9lm,9nb;9nc,9ll,9nd;9nc,9lm,9ne;9nf,9ll,9ng;9nf,9lm,9nh;9ly,9ll,9o4;9nz,9ll,9o7;9o0,9ll,9o8;9o1,9ll,9o9;9o2,9ll,9oa;9od,9ll,9oe", NORM_CCC = "lc,lw,6e;lx,lx,6g;ly,m1,64;m2,m2,6g;m3,m3,60;m4,m8,64;m9,ma,5m;mb,me,64;mf,mg,5m;mh,mr,64;ms,mw,1;mx,n0,64;n1,n8,6e;n9,n9,6o;na,na,6e;nb,nd,64;ne,ng,6e;nh,ni,64;nk,nm,6e;nn,nq,64;nr,nr,6e;ns,ns,6g;nt,nu,64;nv,nv,6e;nw,nw,6h;nx,ny,6i;nz,nz,6h;o0,o1,6i;o2,o2,6h;o3,of,6e;w3,w7,6e;13l,13l,64;13m,13p,6e;13q,13q,64;13r,13t,6e;13u,13u,66;13v,13v,64;13w,141,6e;142,147,64;148,149,6e;14a,14a,64;14b,14c,6e;14d,14d,66;14e,14e,6c;14f,14f,6e;14g,14g,a;14h,14h,b;14i,14i,c;14j,14j,d;14k,14k,e;14l,14l,f;14m,14m,g;14n,14n,h;14o,14o,i;14p,14q,j;14r,14r,k;14s,14s,l;14t,14t,m;14v,14v,n;14x,14x,o;14y,14y,p;150,150,6e;151,151,64;153,153,i;1e9,1e9,10;1f4,1f4,6e;1f5,1f5,64;1f6,1f7,6e;1f8,1f8,64;1f9,1fa,6e;1fb,1fd,64;1fe,1fe,6e;1ff,1fg,64;1fh,1fh,6e;1fi,1fi,64;1fj,1fl,6e;1fm,1fm,64;1fn,1fn,6e;1fo,1fo,64;1fp,1fp,6e;1fq,1fq,64;1fr,1fr,6e;1fs,1fs,64;1ft,1fu,6e;1kb,1kh,6e;1ki,1ki,64;1kj,1kj,6e;1kt,1kt,64;1li,1ll,6e;1ln,1lv,6e;1lx,1lz,6e;1m1,1m5,6e;1nd,1nf,64;1p4,1p4,6e;1p5,1p7,64;1p8,1pb,6e;2t4,2t5,2v;2t6,2t6,9;2tk,2tn,2z;2wo,2wp,3a;2wq,2wq,9;2x4,2x7,3e;2zc,2zd,64;305,305,64;307,307,64;309,309,60;31t,31t,3l;31u,31u,3m;31w,31w,3o;322,325,3m;328,328,3m;32a,32b,6e;32c,32c,9;32e,32f,6e;346,346,64;37b,37b,7;37d,37e,9;39p,39p,64;3tp,3tr,6e;4k4,4k5,9;4l0,4l0,9;4pe,4pe,9;4pp,4pp,6e;4vd,4vd,6c;4zd,4zd,66;4ze,4ze,6e;4zf,4zf,64;55j,55j,6e;55k,55k,64;57k,57k,9;585,58c,6e;58f,58f,64;59s,59w,6e;59x,5a2,64;5a3,5a4,6e;5a5,5a5,64;5a7,5a8,64;5a9,5aa,6e;5ab,5ac,64;5ad,5ah,6e;5ai,5ai,64;5aj,5am,6e;5dg,5dg,7;5dw,5dw,9;5ez,5ez,6e;5f0,5f0,64;5f1,5f7,6e;5gq,5gr,9;5ie,5ie,7;5iq,5ir,9;5kn,5kn,7;5ow,5oy,6e;5p0,5p0,1;5p1,5p5,64;5p6,5p7,6e;5p8,5pb,64;5pc,5pc,6e;5pe,5pk,1;5pp,5pp,64;5pw,5pw,6e;5q0,5q1,6e;5vk,5vl,6e;5vm,5vm,64;5vn,5vt,6e;5vu,5vu,64;5vv,5vw,6e;5vx,5vx,6i;5vy,5vy,5y;5vz,5vz,64;5w0,5w0,5m;5w1,5x1,6e;5x2,5x2,6g;5x3,5x4,6c;5x5,5x5,64;5x6,5x6,62;5x7,5x7,6e;5x8,5x8,6h;5x9,5x9,64;5xa,5xa,6e;5xb,5xb,64;6hc,6hd,6e;6he,6hf,1;6hg,6hj,6e;6hk,6hm,1;6hn,6ho,6e;6ht,6ht,6e;6hx,6hy,1;6hz,6hz,6e;6i0,6i0,64;6i1,6i1,6e;6i2,6i3,1;6i4,6i7,64;6i8,6i8,6e;8vj,8vl,6e;8zj,8zj,9;928,933,6e;9ii,9ii,62;9ij,9ij,6c;9ik,9ik,6g;9il,9il,66;9im,9in,68;9ll,9lm,8;wvj,wvj,6e;wvo,wvx,6e;wwu,wwv,6e;wz4,wz5,6e;x6u,x6u,9;x7w,x7w,9;xc4,xc4,9;xcw,xdd,6e;xez,xf1,64;xg3,xg3,9;xir,xir,7;xj4,xj4,9;xps,xps,6e;xpu,xpv,6e;xpw,xpw,64;xpz,xq0,6e;xq6,xq7,6e;xq9,xq9,6e;xrq,xrq,9;xyl,xyl,9;1dlq,1dlq,q", COMP = null, DECOMP = null, CCCR = null;
function initNorm() {
  if (COMP) return; COMP = {}; DECOMP = {}; CCCR = [];
  NORM_PAIRS.split(';').forEach(function (e) { var a = e.split(',').map(function (x) { return parseInt(x, 36); }); COMP[a[0] * 0x110000 + a[1]] = a[2]; DECOMP[a[2]] = [a[0], a[1]]; });
  NORM_CCC.split(';').forEach(function (e) { var a = e.split(',').map(function (x) { return parseInt(x, 36); }); CCCR.push(a); });
}
function ccc(u) { var lo = 0, hi = CCCR.length - 1; while (lo <= hi) { var m = (lo + hi) >> 1, r = CCCR[m]; if (u < r[0]) hi = m - 1; else if (u > r[1]) lo = m + 1; else return r[2]; } return 0; }
function normalizeCps(cps, cmap) {
  initNorm(); var out = [], i;
  function dec(c) { if (cmap[c.u] === undefined && DECOMP[c.u]) { var d = DECOMP[c.u]; return dec({ u: d[0], cl: c.cl }).concat(dec({ u: d[1], cl: c.cl })); } return [c]; }
  cps.forEach(function (c) { dec(c).forEach(function (x) { out.push(x); }); });
  for (i = 0; i < out.length;) { // ترتیب علامت‌ها بر پایهٔ ccc (پایدار)
    if (!ccc(out[i].u)) { i++; continue; } var j = i; while (j < out.length && ccc(out[j].u)) j++;
    if (j - i > 1) { var seg = out.slice(i, j).map(function (c, k) { return { c: c, k: k }; }); seg.sort(function (a, b) { return ccc(a.c.u) - ccc(b.c.u) || a.k - b.k; }); seg.forEach(function (x, k) { out[i + k] = x.c; }); } i = j;
  }
  for (i = 0; i < out.length; i++) { // ترکیب: فقط اگر فونت گلیف ترکیبی را دارد
    if (ccc(out[i].u)) continue; var j2 = i + 1, last = 0;
    while (j2 < out.length) { var c2 = ccc(out[j2].u); if (!c2) break; var comp = (last === 0 || last < c2) ? COMP[out[i].u * 0x110000 + out[j2].u] : undefined; if (comp !== undefined && cmap[comp] !== undefined) { out[i] = { u: comp, cl: out[i].cl }; out.splice(j2, 1); } else { last = c2; j2++; } }
  }
  /* هانگول: ترکیب/تجزیهٔ الگوریتمی جامو ↔ هجا (فقط وقتی فونت گلیف را دارد) */
  var H = [], k;
  out.forEach(function (c) { var S = c.u - 0xAC00; if (S >= 0 && S < 11172 && cmap[c.u] === undefined) { var L = 0x1100 + Math.floor(S / 588), V = 0x1161 + Math.floor((S % 588) / 28), T = 0x11A7 + (S % 28); if (cmap[L] !== undefined && cmap[V] !== undefined && (T === 0x11A7 || cmap[T] !== undefined)) { H.push({ u: L, cl: c.cl }, { u: V, cl: c.cl }); if (T !== 0x11A7) H.push({ u: T, cl: c.cl }); return; } } H.push(c); });
  out = [];
  H.forEach(function (c) {
    var pv = out[out.length - 1];
    if (pv && pv.u >= 0x1100 && pv.u <= 0x1112 && c.u >= 0x1161 && c.u <= 0x1175) { var sy = 0xAC00 + ((pv.u - 0x1100) * 21 + (c.u - 0x1161)) * 28; if (cmap[sy] !== undefined) { out[out.length - 1] = { u: sy, cl: pv.cl }; return; } }
    if (pv && pv.u >= 0xAC00 && pv.u <= 0xD7A3 && (pv.u - 0xAC00) % 28 === 0 && c.u >= 0x11A8 && c.u <= 0x11C2) { var sy2 = pv.u + (c.u - 0x11A7); if (cmap[sy2] !== undefined) { out[out.length - 1] = { u: sy2, cl: pv.cl }; return; } }
    out.push(c);
  });
  return out;
}

/* ---------- نقطهٔ ورود: bidi کامل، تقسیم به run، بازچینی بصری ---------- */
function shape(font, text, opts) {
  opts = opts || {}; var P = prep(font), stat = {}, o = { features: opts.features || {}, lang: opts.lang || null, userTags: [], vertical: !!opts.vertical };
  var coords = opts.coords || (opts.axes ? normCoords(opts.axes, opts.location, opts.avar) : []); o.fvG = fvSelect(P.fvG, coords); o.fvP = fvSelect(P.fvP, coords);
  var DEFT = ['kern', 'liga', 'calt', 'rlig', 'clig', 'ccmp', 'locl', 'curs', 'mark', 'mkmk', 'dist', 'isol', 'init', 'medi', 'fina', 'rclt', 'mset', 'abvm', 'blwm', 'vert', 'vrt2', 'vrtr', 'vkrn', 'vpal', 'rvrn', 'nukt', 'akhn', 'rphf', 'rkrf', 'pref', 'blwf', 'abvf', 'half', 'pstf', 'vatu', 'cjct', 'pres', 'abvs', 'blws', 'psts', 'haln'];
  Object.keys(o.features).forEach(function (t) { if (o.features[t] && DEFT.indexOf(t) < 0) o.userTags.push(t); });
  var cps = [], cl = 0; Array.from(String(text)).forEach(function (ch) { cps.push({ u: ch.codePointAt(0), cl: cl++ }); });
  if (opts.normalize !== false) cps = normalizeCps(cps, P.cmap);
  var levels, baseRTL = false;
  if (o.vertical) levels = cps.map(function () { return 0; }); else { var bd = bidiLevels(cps, opts.dir || 'auto'); levels = bd.levels; baseRTL = bd.base === 1; }
  function hasTag(t) { return !!((P.gsub && P.gsub.scripts.some(function (x) { return x.tag === t; })) || (P.gpos && P.gpos.scripts.some(function (x) { return x.tag === t; }))); }
  var hasMym2 = !!(P.gsub && P.gsub.scripts.some(function (x) { return x.tag === 'mym2'; })) || !!(P.gpos && P.gpos.scripts.some(function (x) { return x.tag === 'mym2'; }));
  var sc = cps.map(function (c) { if (c.u === 0x20 && opts.spaceScript !== 'inherit') return { tag: 'latn', kind: 'simple' }; /* مثل Blink: فاصله جدا و با latn شکل می‌گیرد */ var r = scriptOf(c.u); if (r && r.kind === 'myanmar' && !hasMym2) return { tag: 'mymr', kind: 'simple' }; if (r && r.kind === 'indic' && !hasTag(r.cfg.nw) && !hasTag(r.cfg.old)) return { tag: r.tag, kind: 'simple' }; /* بدون جدول خط، HarfBuzz از shaper پیش‌فرض استفاده می‌کند */ return r; }), k, prev = null;
  for (k = 0; k + 1 < cps.length; k++) if ((cps[k].u === 0x200D || cps[k].u === 0x200C) && sc[k + 1] && sc[k + 1].kind === 'arab') sc[k] = sc[k + 1]; // ZWJ/ZWNJ قبل از حرف عربی به همان خط تعلق دارد
  for (k = 0; k < sc.length; k++) { if (sc[k]) prev = sc[k]; else if (prev) sc[k] = prev; }
  prev = null; for (k = sc.length - 1; k >= 0; k--) { if (sc[k]) prev = sc[k]; else sc[k] = prev || { tag: 'latn', kind: 'simple' }; }
  for (k = 0; k + 1 < cps.length; k++) if ((cps[k].u === 0x200D || cps[k].u === 0x200C) && sc[k + 1].kind === 'arab' && sc[k].kind === 'arab') levels[k] = levels[k + 1]; /* جداکنندهٔ اتصال همراه حرف بعدی */
  var runs = [], cur = null;
  cps.forEach(function (c, i) { var s = sc[i]; if (!cur || cur.lv !== levels[i] || cur.sc.tag !== s.tag) { cur = { lv: levels[i], sc: s, cps: [] }; runs.push(cur); } cur.cps.push(c); });
  var out = [];
  runs.forEach(function (run) {
    var rtl = run.lv % 2 === 1; if (run.sc.kind === 'arab') run.cps = reorderMarks(run.cps);
    var res = shapeRun(font, P, run.cps, rtl, run.sc, o, stat);
    res.G.forEach(function (g) { g.lvl = run.lv; g.rtl = rtl; out.push(g); });
  });
  if (!o.vertical) { // L2: بازچینی بصری روی سطح گلیف
    var maxL = 0, minOdd = 999; out.forEach(function (g) { if (g.lvl > maxL) maxL = g.lvl; if (g.lvl % 2 && g.lvl < minOdd) minOdd = g.lvl; });
    for (var L = maxL; L >= minOdd && L > 0; L--) { var i2 = 0; while (i2 < out.length) { if (out[i2].lvl >= L) { var j2 = i2; while (j2 < out.length && out[j2].lvl >= L) j2++; var seg = out.slice(i2, j2).reverse(); for (var q = 0; q < seg.length; q++) out[i2 + q] = seg[q]; i2 = j2; } else i2++; } }
  }
  var pen = 0, asc = font.hhea.asc;
  if (o.vertical) out.forEach(function (g) { g.x0 = -g.hAdv / 2; g.X = g.x0 + g.dx; g.Y = -pen - asc + g.dy; pen += g.adv; });
  else { out.forEach(function (g) { g.x0 = pen; g.X = pen + g.dx; g.Y = g.dy; pen += g.adv; }); }
  var done = new Set();
  function resolve(g) { if (!g.att || done.has(g)) return; done.add(g); resolve(g.att.to); g.X = g.att.to.X + g.att.ax; g.Y = g.att.to.Y + g.att.ay; g.attached = true; }
  out.forEach(resolve);
  var doneC = new Set();
  function resolveCur(g) { if (!g.curParent || doneC.has(g)) return; doneC.add(g); resolveCur(g.curParent); g.Y += g.curParent.Y; }
  out.forEach(resolveCur);
  var glyphs = out.map(function (g) { return { gi: g.g, name: font.glyphs[g.g] ? font.glyphs[g.g].name : '.notdef', u: g.u, cluster: g.cl, x: g.X, y: g.Y, adv: g.adv, form: g.form || null, mark: !!g.att, lig: !!g.lig, miss: g.miss, hidden: !!g.hide, subbed: !!g.sub, level: g.lvl }; });
  var scripts = runs.map(function (r) { return r.sc.tag; }).filter(function (v, i, a) { return a.indexOf(v) === i; });
  return { glyphs: glyphs, width: o.vertical ? 0 : pen, height: o.vertical ? pen : 0, vertical: o.vertical, rtl: baseRTL, stat: stat, runs: runs.length, scripts: scripts };
}

/* ---------- گزارش بررسی‌ها ---------- */
function report(font, text, res) {
  var P = prep(font), items = [], chars = Array.from(text).map(function (c) { return c.codePointAt(0); });
  var arab = chars.filter(isArab), joinable = chars.filter(function (u) { return jt(u) === 'D'; });
  function add(ok, fa, en, detail) { items.push({ ok: ok, fa: fa, en: en, detail: detail || '' }); }
  var miss = res.glyphs.filter(function (g) { return g.miss; }).map(function (g) { return 'U+' + g.u.toString(16).toUpperCase(); });
  add(!miss.length, 'همهٔ نویسه‌ها در cmap هستند', 'All characters mapped', miss.length ? miss.filter(function (v, i, a) { return a.indexOf(v) === i; }).join(' ') : '');
  if (arab.length) {
    add(res.rtl, 'جهت راست‌به‌چپ تشخیص داده شد', 'RTL detected');
    var forms = res.glyphs.filter(function (g) { return g.form && g.form !== 'isol' && g.subbed; }).length;
    var expect = joinable.length ? 1 : 0;
    add(!joinable.length || forms > 0 || !P.gsub, 'اتصال حروف (init/medi/fina) اعمال شد', 'Joining forms applied', forms + ' glyph');
    if (!P.gsub) add(false, 'جدول GSUB وجود ندارد؛ حروف متصل نمی‌شوند', 'No GSUB table: letters will not join');
  }
  var mg = res.glyphs.filter(function (g) { return T_SET[g.u]; }), att = mg.filter(function (g) { return g.mark; }).length;
  if (mg.length) { add(att >= mg.length, 'اعراب روی حروف جای‌گذاری شد', 'Marks positioned', att + '/' + mg.length); if (!P.gpos) add(false, 'GPOS ندارد؛ اعراب جای‌گذاری نمی‌شوند', 'No GPOS: marks are not positioned'); }
  (res.scripts || []).forEach(function (tg) { var ic = INDIC.filter(function (x) { return x.nw === tg; })[0], complex = tg === 'arab' || tg === 'thai' || tg === 'lao ' || ic; if (!complex || !P.gsub) return; var have = P.gsub.scripts.some(function (x) { return x.tag === tg || (ic && x.tag === ic.old); }); add(have, 'GSUB برای خط «' + tg.trim() + '» تعریف شده است', 'GSUB defines script “' + tg.trim() + '”', have ? '' : 'DFLT?'); });
  var st = res.stat, keys = Object.keys(st);
  var sub = keys.filter(function (k) { return k.indexOf('GSUB') === 0; }), pos = keys.filter(function (k) { return k.indexOf('GPOS') === 0; });
  add(sub.length > 0 ? true : (P.gsub ? null : false), 'GSUB فعال بود', 'GSUB applied', sub.map(function (k) { return k.slice(5) + '×' + st[k]; }).join(' '));
  add(pos.length > 0 ? true : (P.gpos ? null : false), 'GPOS فعال بود', 'GPOS applied', pos.map(function (k) { return k.slice(5) + '×' + st[k]; }).join(' '));
  add(res.glyphs.some(function (g) { return g.lig; }) ? true : null, 'لیگاچر', 'Ligatures', res.glyphs.filter(function (g) { return g.lig; }).length + '');
  add(st['GPOS:kern'] || st['KERN:kern'] ? true : null, 'کرنینگ', 'Kerning', st['GPOS:kern'] ? 'kern×' + st['GPOS:kern'] : st['KERN:kern'] ? 'kern table×' + st['KERN:kern'] : '');
  return items;
}

/* کانتورهای کامل یک گلیف (اجزای composite هم باز می‌شوند) */
function outline(font, gi, depth) {
  var g = font.glyphs[gi]; if (!g) return []; var out = (g.contours || []).slice();
  if (g.comp && g.comp.parts && g.comp.parts.length && (depth || 0) < 6) {
    var P = prep(font); if (!P.byName) { P.byName = {}; font.glyphs.forEach(function (x, i) { if (P.byName[x.name] === undefined) P.byName[x.name] = i; }); }
    g.comp.parts.forEach(function (pt) { var bi = P.byName[pt.n]; if (bi === undefined || bi === gi) return; var sx = pt.sx === undefined ? 1 : pt.sx, sy = pt.sy === undefined ? 1 : pt.sy; outline(font, bi, (depth || 0) + 1).forEach(function (c) { out.push(c.map(function (p) { return { x: p.x * sx + (pt.dx || 0), y: p.y * sy + (pt.dy || 0), on: p.on }; })); }); });
  }
  return out;
}
FS.shape = { fv: { parse: parseFV, select: fvSelect, normalize: normCoords }, outline: outline, bidi: bidiLevels, scriptOf: scriptOf, run: shape, report: report, prep: prep, joinType: jt, isArab: isArab };
if (typeof module !== 'undefined') module.exports = FS;

/* ================= رابط Font Test Lab ================= */
var A = root.StudioApp; if (!A || !root.document) return;
var S = A.S, K = FS.kit;
function T(a, b) { return A.T(a, b); }
var SAMPLES = ['नमस्ते हिन्दी — क्षत्रिय श्री कर्म किताब', 'สวัสดีครับ ภาษาไทย น้ำ ที่', 'שָׁלוֹם עולם hello 123', 'سال ۱۴۰۵ و 2026 — \u2067abc\u2069 ok','سلام دنیا، این یک متن آزمایشی برای بررسی فونت است.', 'مُحَمَّدٌ رَسُولُ اللَّهِ — بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ', 'گچ پژ چای ژاله ۱۲۳۴۵۶۷۸۹۰ ۰۱۲', 'Hamburgefonts AV To Wa 12:30 — mixed متن فارسی English', 'لا لله الا الله ﷲ ئ ؤ أ إ آ ة ي ك'];
function openLab() {
  var f = S.font; if (!f) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return; }
  var L = K.lab('🧪 Font Test Lab', T('shaping واقعی GSUB/GPOS', 'Real GSUB/GPOS shaping'), 'shl'); if (!L) return;
  var P = null, feats = {};
  L.body.innerHTML = '<section class="card"><textarea id="shT" dir="auto" rows="3">' + A.esc(SAMPLES[4]) + '</textarea>' +
    '<div class="row"><select id="shS">' + SAMPLES.map(function (s, i) { return '<option value="' + i + '"' + (i === 4 ? ' selected' : '') + '>' + T('نمونه ', 'Sample ') + (i + 1) + '</option>'; }).join('') + '</select>' +
    '<select id="shD"><option value="auto">Auto</option><option value="rtl">RTL</option><option value="ltr">LTR</option><option value="ttb">↓ ' + T('عمودی', 'Vertical') + '</option></select>' +
    '<label class="f">' + T('اندازه', 'Size') + '<input id="shZ" type="range" min="24" max="200" value="72"></label></div>' +
    '<div class="row"><label class="chk"><input id="shG" type="checkbox">' + T('نمایش مرز گلیف‌ها', 'Glyph boxes') + '</label><label class="chk"><input id="shC" type="checkbox" checked>' + T('مقایسه با موتور مرورگر', 'Compare with browser engine') + '</label></div>' +
    '<div id="shF" class="row"></div></section>' +
    '<section class="card"><canvas id="shV" style="width:100%;height:170px;background:var(--bg);border-radius:10px"></canvas><canvas id="shB" style="width:100%;height:120px;background:var(--bg);border-radius:10px;margin-top:6px"></canvas><div id="shW" class="muted"></div></section><section class="card"><div class="row"><label class="f">' + T('نمایش', 'View') + '<select id="shM"><option value="n">' + T('عادی', 'Normal') + '</option><option value="w">' + T('آبشاری (اندازه‌ها)', 'Waterfall') + '</option><option value="p">' + T('پاراگراف', 'Paragraph') + '</option></select></label><button class="b" id="shRef">📂 ' + T('فونت مرجع…', 'Reference font…') + '</button><button class="b" id="shRefX" hidden>✕</button></div><div id="shRI" class="muted"></div><canvas id="shX" style="width:100%;height:0;background:var(--bg);border-radius:10px"></canvas></section>' +
    '<section class="card"><h3>' + T('نتیجهٔ بررسی‌ها', 'Checks') + '</h3><div id="shR"></div></section><section class="card"><details><summary>' + T('ردیف گلیف‌ها', 'Glyph run') + '</summary><div id="shRun"></div></details></section>';
  var $ = function (id) { return L.body.querySelector('#' + id); }, bf = null, bfPromise = null;
  A.flushLayout && A.flushLayout();
  P = FS.shape.prep(f);
  var tags = {}; [P.gsub, P.gpos].forEach(function (m) { if (m) m.features.forEach(function (x) { tags[x.tag] = 1; }); });
  var skipDef = ['ccmp', 'locl', 'isol', 'init', 'medi', 'fina', 'rlig', 'rclt', 'calt', 'liga', 'clig', 'mset', 'kern', 'curs', 'mark', 'mkmk', 'dist', 'abvm', 'blwm', 'nukt', 'akhn', 'rphf', 'rkrf', 'pref', 'blwf', 'abvf', 'half', 'pstf', 'vatu', 'cjct', 'pres', 'abvs', 'blws', 'psts', 'haln', 'vert', 'vrt2', 'vkrn', 'vpal'];
  var ftHTML = Object.keys(tags).sort().map(function (t) { var def = skipDef.indexOf(t) >= 0; return '<label class="chk"><input type="checkbox" data-t="' + t + '" ' + (def ? 'checked' : '') + '><span dir="ltr">' + t + '</span></label>'; }).join('');
  $('shF').innerHTML = ftHTML || '<span class="muted">' + T('این فونت ویژگی OpenType ندارد', 'No OpenType features in this font') + '</span>';
  var paths = {};
  function gpath(gi) { if (!paths[gi]) { var g = f.glyphs[gi]; try { paths[gi] = new Path2D(FS.geom.pathD(FS.shape.outline(f, gi), false)); } catch (e) { paths[gi] = new Path2D(); } } return paths[gi]; }
  function fit(cv) { var r = cv.getBoundingClientRect(), d = root.devicePixelRatio || 1; cv.width = Math.max(10, r.width * d); cv.height = Math.max(10, r.height * d); var c = cv.getContext('2d'); c.setTransform(d, 0, 0, d, 0, 0); c.clearRect(0, 0, r.width, r.height); return { c: c, w: r.width, h: r.height }; }
  function ink() { return getComputedStyle(document.documentElement).getPropertyValue('--fg') || '#000'; }
  async function ensureBrowserFont() {
    if (bf) return bf; var bytes = FS.sfnt.buildFont(f); if (bytes && bytes.then) bytes = await bytes;
    var face = new FontFace('fsTestLab' + Date.now(), bytes); await face.load(); document.fonts.add(face); bf = face.family; return bf;
  }
  var busy = 0;
  async function render() {
    var my = ++busy, txt = $('shT').value, size = +$('shZ').value;
    feats = {}; L.body.querySelectorAll('#shF input').forEach(function (i) { feats[i.dataset.t] = i.checked; });
    var dirV = $('shD').value, vert = dirV === 'ttb', res; try { res = FS.shape.run(f, txt, { dir: vert ? 'auto' : dirV, vertical: vert, features: feats }); } catch (e) { $('shR').textContent = 'Error: ' + e.message; return; }
    $('shV').style.height = vert ? '380px' : '170px';
    var v = fit($('shV')), s, base, startX;
    if (vert) {
      s = Math.min(size / f.upm, (v.h - 24) / Math.max(res.height, 1)); size = s * f.upm; var cx = v.w / 2;
      v.c.strokeStyle = '#8886'; v.c.beginPath(); v.c.moveTo(cx, 0); v.c.lineTo(cx, v.h); v.c.stroke(); v.c.fillStyle = ink();
      res.glyphs.forEach(function (g) { if (g.hidden) return; v.c.save(); v.c.translate(cx + g.x * s, 12 + (-g.y) * s); v.c.scale(s, -s); v.c.fill(gpath(g.gi), 'nonzero'); v.c.restore(); });
    } else {
    s = Math.min(size / f.upm, (v.w - 24) / Math.max(res.width, 1)); base = v.h * 0.68; var right = res.rtl; startX = right ? v.w - 12 - res.width * s : 12;
    size = s * f.upm; // متن بلند برای جا شدن در یک خط کوچک می‌شود
    v.c.strokeStyle = '#8886'; v.c.beginPath(); v.c.moveTo(0, base); v.c.lineTo(v.w, base); v.c.stroke();
    v.c.fillStyle = ink();
    res.glyphs.forEach(function (g) {
      if (g.hidden) return;
      v.c.save(); v.c.translate(startX + g.x * s, base - g.y * s); v.c.scale(s, -s); v.c.fill(gpath(g.gi), 'nonzero'); v.c.restore();
      if ($('shG').checked) { v.c.strokeStyle = g.mark ? '#e11d48aa' : '#0ea5e9aa'; v.c.strokeRect(startX + (g.x) * s, base - f.hhea.asc * s, g.adv * s, (f.hhea.asc - f.hhea.desc) * s); }
    });
    }
    var cw = '';
    if (vert) { fit($('shB')); cw = T('مقایسه با مرورگر برای حالت عمودی غیرفعال است', 'Browser comparison is off in vertical mode'); }
    else if ($('shC').checked) {
      try {
        var fam = await ensureBrowserFont(); if (my !== busy) return;
        var b = fit($('shB')); b.c.fillStyle = ink(); b.c.font = size + 'px "' + fam + '"'; b.c.direction = res.rtl ? 'rtl' : 'ltr'; b.c.textAlign = res.rtl ? 'right' : 'left';
        b.c.fillText(txt, res.rtl ? b.w - 12 : 12, b.h * 0.68);
        var mw = b.c.measureText(txt).width, ours = res.width * s, diff = Math.abs(mw - ours);
        cw = T('عرض موتور مرورگر', 'Browser width') + ': ' + mw.toFixed(1) + 'px · ' + T('استودیو', 'Studio') + ': ' + ours.toFixed(1) + 'px · ' + (diff < 1.5 ? '✓ ' + T('یکسان', 'match') : '⚠ Δ' + diff.toFixed(1) + 'px');
      } catch (e) { cw = T('مقایسه ممکن نشد: ', 'Compare failed: ') + e.message; }
    } else { fit($('shB')); }
    $('shW').textContent = cw;
    $('shR').innerHTML = FS.shape.report(f, txt, res).map(function (i) { return '<div class="row" style="padding:3px 0"><b style="color:' + (i.ok === null ? '#9ca3af' : i.ok ? '#16a34a' : '#dc2626') + '">' + (i.ok === null ? '–' : i.ok ? '✓' : '✗') + '</b><span class="grow">' + A.esc(T(i.fa, i.en)) + '</span><small class="muted" dir="ltr">' + A.esc(i.detail) + '</small></div>'; }).join('');
    renderExtras(txt, res, dirV);
    $('shRun').innerHTML = K.table(['#', 'glyph', 'U+', 'adv', 'x', 'y', ''], res.glyphs.map(function (g, i) { return [i, A.esc(g.name), g.u.toString(16).toUpperCase(), Math.round(g.adv), Math.round(g.x), Math.round(g.y), (g.form || '') + (g.mark ? ' ◌' : '') + (g.lig ? ' lig' : '')]; }));
  }

  var refFont = null, refName = '';
  function drawLine(c, font, text, x0, base, px, rtlW, dirOpt) {
    var r = FS.shape.run(font, text, { dir: dirOpt }), s = px / font.upm, sx = r.rtl ? rtlW - r.width * s : x0; c.save();
    r.glyphs.forEach(function (g) { if (g.hidden) return; c.save(); c.translate(sx + g.x * s, base - g.y * s); c.scale(s, -s); try { c.fill(new Path2D(FS.geom.pathD(FS.shape.outline(font, g.gi), false)), 'nonzero'); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('shaper.js', e); } c.restore(); }); c.restore(); return r.width * s;
  }
  function renderExtras(txt, res, dirV) {
    var mode = $('shM').value, cv = $('shX'), r = cv.getBoundingClientRect(), W = r.width || 300, d = root.devicePixelRatio || 1, ink = getComputedStyle(document.documentElement).getPropertyValue('--fg') || '#000', dirOpt = dirV === 'ttb' ? 'auto' : dirV, hgt;
    var lh = function (font, px) { return px * ((font.hhea.asc - font.hhea.desc + font.hhea.gap) / font.upm); };
    var lines = [];
    if (refFont) { var px = Math.min(72, Math.max(24, +$('shZ').value / 2)); hgt = lh(f, px) + lh(refFont, px) + 24; lines.push('cmp'); }
    else if (mode === 'w') { hgt = 12; [10, 12, 14, 16, 20, 24, 32, 48].forEach(function (z) { hgt += lh(f, z) + 4; }); }
    else if (mode === 'p') { hgt = 20; }
    else { cv.style.height = '0px'; $('shRI').textContent = ''; return; }
    var sample = txt; while (sample.length < 220) sample += ' ' + txt;
    var wrap = function (px, font) { var words = sample.split(/\s+/), out = [], cur = ''; words.forEach(function (w) { var t = cur ? cur + ' ' + w : w; if (FS.shape.run(font, t, { dir: dirOpt }).width * px / font.upm > W - 24 && cur) { out.push(cur); cur = w; } else cur = t; }); if (cur) out.push(cur); return out; };
    var plines = mode === 'p' && !refFont ? wrap(18, f) : null; if (plines) hgt = 16 + plines.length * lh(f, 18);
    cv.style.height = Math.ceil(hgt) + 'px'; r = cv.getBoundingClientRect(); cv.width = Math.max(10, r.width * d); cv.height = Math.max(10, r.height * d); var c = cv.getContext('2d'); c.setTransform(d, 0, 0, d, 0, 0); c.fillStyle = ink;
    if (refFont) {
      var y = 8, fit = function (font) { var w = FS.shape.run(font, txt, { dir: dirOpt }).width / font.upm; return w; }, w1 = fit(f), w2 = fit(refFont), px2 = Math.min(px, (W - 24) / Math.max(w1, w2, 0.01));
      y += lh(f, px2) * 0.78; var a = drawLine(c, f, txt, 12, y, px2, W - 12, dirOpt); y += lh(f, px2) * 0.22 + lh(refFont, px2) * 0.78; var b = drawLine(c, refFont, txt, 12, y, px2, W - 12, dirOpt);
      $('shRI').textContent = T('بالا: فونت شما — پایین: ', 'Top: your font — bottom: ') + refName + ' · ' + T('اختلاف عرض', 'width delta') + ': ' + (a - b).toFixed(1) + 'px';
    } else if (mode === 'w') {
      var yy = 6; [10, 12, 14, 16, 20, 24, 32, 48].forEach(function (z) { yy += lh(f, z) * 0.8; drawLine(c, f, txt, 12, yy, z, W - 12, dirOpt); yy += lh(f, z) * 0.2 + 4; }); $('shRI').textContent = '10 · 12 · 14 · 16 · 20 · 24 · 32 · 48 px';
    } else if (plines) {
      var yp = 10; plines.forEach(function (ln) { yp += lh(f, 18) * 0.8; drawLine(c, f, ln, 12, yp, 18, W - 12, dirOpt); yp += lh(f, 18) * 0.2; }); $('shRI').textContent = plines.length + ' ' + T('خط', 'lines');
    }
  }
  $('shM').onchange = function () { again(); };
  $('shRef').onclick = async function () { try { var files = await A.Host.pickFiles({ accept: ['.ttf', '.otf', 'font/ttf', 'font/otf'], multiple: false }); if (!files.length) return; var u8 = await A.Host.fetchBytes(files[0].url || files[0]), rr = await FS.io.openAny(u8, files[0].name); refFont = rr.font; refName = files[0].name; $('shRefX').hidden = false; again(); } catch (e) { A.toast(String(e && e.message || e)); } };
  $('shRefX').onclick = function () { refFont = null; $('shRefX').hidden = true; again(); };
  FS.shape._setRef = function (font, name) { refFont = font; refName = name || 'ref'; again(); };
  var t; var again = function () { clearTimeout(t); t = setTimeout(function () { render().catch(function (e) { A.toast(String(e && e.message || e)); }); }, 120); };
  ['shT', 'shD', 'shZ', 'shG', 'shC'].forEach(function (id) { $(id).oninput = again; $(id).onchange = again; });
  L.body.querySelectorAll('#shF input').forEach(function (i) { i.onchange = again; });
  $('shS').onchange = function () { $('shT').value = SAMPLES[+$('shS').value]; again(); };
  again();
}
var old = A.afterTools;
A.afterTools = function (m) { if (old) old(m); var d = document.createElement('details'); d.innerHTML = '<summary>🧪 Font Test Lab</summary><button class="b p" id="shOpen">🧪 Font Test Lab</button>'; m.appendChild(d); d.querySelector('#shOpen').onclick = openLab; };
root.StudioShaper = { openLab: openLab };
})(typeof window !== 'undefined' ? window : globalThis);
