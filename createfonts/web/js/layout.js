/* موتور جدول‌های چیدمان OpenType (GSUB / GPOS)
   روش: جدول اصلی دست‌نخورده می‌ماند؛ ویژگی‌ها/اسکریپت‌ها از نو نوشته می‌شوند، lookupهای ویرایش‌نشده همان‌جا می‌مانند
   و lookupهای تازه/ویرایش‌شده با «لفافِ Extension» به انتهای جدول اضافه می‌شوند (ایمن برای فونت‌های بزرگ). */
(function (root) {
  'use strict';
  var FS = root.FS = root.FS || {};

  /* ---------- نویسندهٔ بایت ---------- */
  function BW() { this.b = new Uint8Array(256); this.n = 0; }
  BW.prototype.ens = function (k) { if (this.n + k > this.b.length) { var nb = new Uint8Array(Math.max(this.b.length * 2, this.n + k)); nb.set(this.b.subarray(0, this.n)); this.b = nb; } };
  BW.prototype.u16 = function (v) { if (v < 0 || v > 65535) throw new Error('OVF16'); this.ens(2); this.b[this.n++] = v >> 8; this.b[this.n++] = v & 255; };
  BW.prototype.i16 = function (v) { v = Math.max(-32768, Math.min(32767, Math.round(v))); this.u16(v & 0xFFFF); };
  BW.prototype.u32 = function (v) { this.ens(4); this.b[this.n++] = (v >>> 24) & 255; this.b[this.n++] = (v >>> 16) & 255; this.b[this.n++] = (v >>> 8) & 255; this.b[this.n++] = v & 255; };
  BW.prototype.tag = function (t) { this.ens(4); for (var i = 0; i < 4; i++) this.b[this.n++] = (t.charCodeAt(i) || 32) & 255; };
  BW.prototype.bytes = function (u8) { this.ens(u8.length); this.b.set(u8, this.n); this.n += u8.length; };
  BW.prototype.out = function () { return this.b.slice(0, this.n); };

  /* ---------- Coverage / ClassDef ---------- */
  function readCoverage(dv, o) {
    var f = dv.getUint16(o), res = [];
    if (f === 1) { var n = dv.getUint16(o + 2); for (var i = 0; i < n; i++) res.push(dv.getUint16(o + 4 + i * 2)); }
    else if (f === 2) { var rc = dv.getUint16(o + 2); for (var r = 0; r < rc; r++) { var s = dv.getUint16(o + 4 + r * 6), e = dv.getUint16(o + 6 + r * 6); for (var g = s; g <= e && res.length < 70000; g++) res.push(g); } }
    return res;
  }
  function covMap(dv, o) { var m = {}; readCoverage(dv, o).forEach(function (g, i) { m[g] = i; }); return m; }
  function readClassDef(dv, o) {
    var f = dv.getUint16(o), m = {};
    if (f === 1) { var s = dv.getUint16(o + 2), n = dv.getUint16(o + 4); for (var i = 0; i < n; i++) { var c = dv.getUint16(o + 6 + i * 2); if (c) m[s + i] = c; } }
    else if (f === 2) { var rc = dv.getUint16(o + 2); for (var r = 0; r < rc; r++) { var a = dv.getUint16(o + 4 + r * 6), b = dv.getUint16(o + 6 + r * 6), c2 = dv.getUint16(o + 8 + r * 6); if (c2) for (var g = a; g <= b; g++) m[g] = c2; } }
    return m;
  }
  function serCoverage(gids) {
    gids = Array.from(new Set(gids)).sort(function (a, b) { return a - b; });
    var ranges = [], i = 0; while (i < gids.length) { var j = i; while (j + 1 < gids.length && gids[j + 1] === gids[j] + 1) j++; ranges.push([gids[i], gids[j], i]); i = j + 1; }
    var w = new BW();
    if (4 + 6 * ranges.length < 4 + 2 * gids.length) { w.u16(2); w.u16(ranges.length); ranges.forEach(function (r) { w.u16(r[0]); w.u16(r[1]); w.u16(r[2]); }); }
    else { w.u16(1); w.u16(gids.length); gids.forEach(function (g) { w.u16(g); }); }
    return w.out();
  }

  /* ---------- خواندن ---------- */
  function parseTable(bytes, kind) {
    var m = { kind: kind, bytes: bytes || null, scripts: [], features: [], lookups: [], lookupListStart: 0, lookupHdrSize: 0, dirty: false };
    if (!bytes || bytes.length < 10) return m;
    var dv = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength), EXT = kind === 'GSUB' ? 7 : 9;
    var sl = dv.getUint16(4), fl = dv.getUint16(6), ll = dv.getUint16(8);
    function langsys(o) { var req = dv.getUint16(o + 2), n = dv.getUint16(o + 4), f = []; for (var i = 0; i < n; i++) f.push(dv.getUint16(o + 6 + i * 2)); return { req: req, feats: f }; }
    if (sl) { var sc = dv.getUint16(sl); for (var i = 0; i < sc; i++) {
      var tag = FS.sfnt.tagStr(dv, sl + 2 + i * 6), so = sl + dv.getUint16(sl + 6 + i * 6), dl = dv.getUint16(so), lc = dv.getUint16(so + 2), s = { tag: tag, def: dl ? langsys(so + dl) : null, langs: [] };
      for (var k = 0; k < lc; k++) s.langs.push({ tag: FS.sfnt.tagStr(dv, so + 4 + k * 6), ls: langsys(so + dv.getUint16(so + 8 + k * 6)) });
      m.scripts.push(s);
    } }
    if (fl) { var fc = dv.getUint16(fl); for (var q = 0; q < fc; q++) { var fo = fl + dv.getUint16(fl + 2 + q * 6 + 4), n2 = dv.getUint16(fo + 2), lk = []; for (var z = 0; z < n2; z++) lk.push(dv.getUint16(fo + 4 + z * 2)); m.features.push({ tag: FS.sfnt.tagStr(dv, fl + 2 + q * 6), lookups: lk, oldIdx: q }); } }
    if (ll) {
      m.lookupListStart = ll; var n = dv.getUint16(ll); m.lookupHdrSize = 2 + 2 * n;
      for (var li = 0; li < n; li++) {
        var lo = ll + dv.getUint16(ll + 2 + li * 2), type = dv.getUint16(lo), flag = dv.getUint16(lo + 2), cnt = dv.getUint16(lo + 4), subs = [], ext = type === EXT, eff = type;
        for (var j = 0; j < cnt; j++) { var so2 = lo + dv.getUint16(lo + 6 + j * 2); if (ext) { eff = dv.getUint16(so2 + 2); subs.push(so2 + dv.getUint32(so2 + 4)); } else subs.push(so2); }
        var markSet = (flag & 0x10) ? dv.getUint16(lo + 6 + cnt * 2) : null;
        var L = { old: true, idx: li, off: lo, type: eff, flag: flag, markSet: markSet, subs: subs, dirty: false, rules: null, editable: false, evals: null };
        try { readRules(dv, kind, L); } catch (e) { L.rules = null; L.editable = false; }
        m.lookups.push(L);
      }
    }
    m._dv = dv; return m;
  }
  function readRules(dv, kind, L) {
    var t = L.type, subs = L.subs;
    if (kind === 'GSUB') {
      if (t === 1) { var map = {}; subs.forEach(function (o) { var f = dv.getUint16(o), cov = readCoverage(dv, o + dv.getUint16(o + 2)); if (f === 1) { var d = dv.getInt16(o + 4); cov.forEach(function (g) { map[g] = (g + d) & 0xFFFF; }); } else if (f === 2) { var n = dv.getUint16(o + 4); cov.forEach(function (g, i) { if (i < n) map[g] = dv.getUint16(o + 6 + i * 2); }); } else throw 0; }); L.rules = { map: map }; L.editable = true; }
      else if (t === 2 || t === 3) { var mm = {}; subs.forEach(function (o) { if (dv.getUint16(o) !== 1) throw 0; var cov = readCoverage(dv, o + dv.getUint16(o + 2)), n = dv.getUint16(o + 4); cov.forEach(function (g, i) { if (i >= n) return; var so = o + dv.getUint16(o + 6 + i * 2), c = dv.getUint16(so), arr = []; for (var k = 0; k < c; k++) arr.push(dv.getUint16(so + 2 + k * 2)); mm[g] = arr; }); }); L.rules = { map: mm }; L.editable = true; }
      else if (t === 4) { var ligs = []; subs.forEach(function (o) { if (dv.getUint16(o) !== 1) throw 0; var cov = readCoverage(dv, o + dv.getUint16(o + 2)), n = dv.getUint16(o + 4); cov.forEach(function (g, i) { if (i >= n) return; var lso = o + dv.getUint16(o + 6 + i * 2), lc = dv.getUint16(lso); for (var k = 0; k < lc; k++) { var lo = lso + dv.getUint16(lso + 2 + k * 2), out = dv.getUint16(lo), cc = dv.getUint16(lo + 2), comps = [g]; for (var c = 0; c < cc - 1; c++) comps.push(dv.getUint16(lo + 4 + c * 2)); ligs.push({ comps: comps, out: out }); } }); }); L.rules = { ligs: ligs }; L.editable = true; }
    } else if (kind === 'GPOS' && t === 2) {
      var evals = [], simple = true, pairs = {};
      subs.forEach(function (o) {
        var f = dv.getUint16(o), cov = covMap(dv, o + dv.getUint16(o + 2)), v1 = dv.getUint16(o + 4), v2 = dv.getUint16(o + 6), s1 = 2 * pc(v1), s2 = 2 * pc(v2), xo = 2 * pc(v1 & 3);
        if (f === 1) {
          var pn = dv.getUint16(o + 8);
          evals.push({ f: 1, cov: cov, get: function (a, b) { var ci = cov[a]; if (ci === undefined || ci >= pn) return null; var ps = o + dv.getUint16(o + 10 + ci * 2), c = dv.getUint16(ps), lo = 0, hi = c - 1, rs = 2 + s1 + s2; while (lo <= hi) { var mid = (lo + hi) >> 1, r = ps + 2 + mid * rs, g2 = dv.getUint16(r); if (g2 === b) return (v1 & 4) ? dv.getInt16(r + 2 + xo) : 0; if (g2 < b) lo = mid + 1; else hi = mid - 1; } return null; } });
          if (!((v1 === 4 || v1 === 0) && v2 === 0)) simple = false;
          else { var pc2 = pn; Object.keys(cov).forEach(function (a) { var ci = cov[a]; if (ci >= pc2) return; var ps = o + dv.getUint16(o + 10 + ci * 2), c = dv.getUint16(ps); for (var k = 0; k < c; k++) { var r = ps + 2 + k * (2 + s1 + s2); pairs[(+a) * 65536 + dv.getUint16(r)] = (v1 & 4) ? dv.getInt16(r + 2) : 0; } }); }
        } else if (f === 2) {
          simple = false; var cd1 = readClassDef(dv, o + dv.getUint16(o + 8)), cd2 = readClassDef(dv, o + dv.getUint16(o + 10)), c1n = dv.getUint16(o + 12), c2n = dv.getUint16(o + 14), rs2 = s1 + s2, base = o + 16;
          evals.push({ f: 2, cov: cov, get: function (a, b) { if (cov[a] === undefined) return null; var c1 = cd1[a] || 0, c2 = cd2[b] || 0; if (c1 >= c1n || c2 >= c2n) return null; var p = base + (c1 * c2n + c2) * rs2; return (v1 & 4) ? dv.getInt16(p + xo) : 0; } });
        } else throw 0;
      });
      L.evals = evals; if (simple && subs.length) { L.rules = { pairs: pairs }; L.editable = true; }
      else if (subs.length && subs.every(function (o) { var f = dv.getUint16(o), v1 = dv.getUint16(o + 4), v2 = dv.getUint16(o + 6); return f === 2 && (v1 === 4 || v1 === 0) && v2 === 0; })) {
        var cks = subs.map(function (o) {
          var v1 = dv.getUint16(o + 4), cov = readCoverage(dv, o + dv.getUint16(o + 2)), cd1 = readClassDef(dv, o + dv.getUint16(o + 8)), cd2 = readClassDef(dv, o + dv.getUint16(o + 10)), c1n = dv.getUint16(o + 12), c2n = dv.getUint16(o + 14), vals = [], rs = v1 ? 2 : 0;
          for (var i = 0; i < c1n * c2n; i++) vals.push(v1 ? dv.getInt16(o + 16 + i * rs) : 0);
          return { cov: cov, cd1: cd1, cd2: cd2, c1n: c1n, c2n: c2n, vals: vals };
        });
        L.rules = { classKern: cks }; L.editable = true;
      }
    }
  }
  function pc(v) { var c = 0; while (v) { c += v & 1; v >>= 1; } return c; }

  /* ---------- نوشتن ---------- */
  function chunk(arr, size) { var r = []; for (var i = 0; i < arr.length; i += size) r.push(arr.slice(i, i + size)); return r; }
  function serSingle(map) {
    var ins = Object.keys(map).map(Number).sort(function (a, b) { return a - b; }), res = [];
    chunk(ins, 4000).forEach(function (part) {
      var d0 = (map[part[0]] - part[0]) & 0xFFFF, same = part.every(function (g) { return ((map[g] - g) & 0xFFFF) === d0; }), w = new BW(), cov = serCoverage(part);
      if (same) { w.u16(1); w.u16(6); w.i16(d0 > 32767 ? d0 - 65536 : d0); w.bytes(cov); }
      else { w.u16(2); w.u16(6 + 2 * part.length); w.u16(part.length); part.forEach(function (g) { w.u16(map[g]); }); w.bytes(cov); }
      res.push(w.out());
    });
    return res;
  }
  function serSeq(map) {
    var ins = Object.keys(map).map(Number).sort(function (a, b) { return a - b; }), res = [];
    chunk(ins, 3000).forEach(function (part) {
      var w = new BW(), n = part.length, hdr = 6 + 2 * n, offs = [], pos = hdr; part.forEach(function (g) { offs.push(pos); pos += 2 + 2 * map[g].length; });
      w.u16(1); w.u16(pos); w.u16(n); offs.forEach(function (o) { w.u16(o); });
      part.forEach(function (g) { w.u16(map[g].length); map[g].forEach(function (x) { w.u16(x); }); }); w.bytes(serCoverage(part)); res.push(w.out());
    });
    return res;
  }
  function serLig(ligs) {
    var by = {}; ligs.forEach(function (l) { if (l.comps.length >= 2) (by[l.comps[0]] = by[l.comps[0]] || []).push(l); });
    var firsts = Object.keys(by).map(Number).sort(function (a, b) { return a - b; }), groups = [], cur = [], est = 0;
    firsts.forEach(function (g) { var sz = 4 + by[g].reduce(function (s, l) { return s + 6 + 2 * l.comps.length; }, 0); if (est + sz > 45000 && cur.length) { groups.push(cur); cur = []; est = 0; } cur.push(g); est += sz + 2; });
    if (cur.length) groups.push(cur);
    return groups.map(function (part) {
      var w = new BW(), n = part.length, pos = 6 + 2 * n, setBytes = [], offs = [];
      part.forEach(function (g) {
        var L = by[g].slice().sort(function (a, b) { return b.comps.length - a.comps.length; }), sw = new BW(), lp = 2 + 2 * L.length, lo = [];
        L.forEach(function (l) { lo.push(lp); lp += 4 + 2 * (l.comps.length - 1); });
        sw.u16(L.length); lo.forEach(function (o) { sw.u16(o); });
        L.forEach(function (l) { sw.u16(l.out); sw.u16(l.comps.length); for (var i = 1; i < l.comps.length; i++) sw.u16(l.comps[i]); });
        var b = sw.out(); offs.push(pos); pos += b.length; setBytes.push(b);
      });
      w.u16(1); w.u16(pos); w.u16(n); offs.forEach(function (o) { w.u16(o); }); setBytes.forEach(function (b) { w.bytes(b); }); w.bytes(serCoverage(part)); return w.out();
    });
  }
  function serPairs(pairs) {
    var by = {}; Object.keys(pairs).forEach(function (k) { var a = Math.floor(k / 65536), b = k % 65536; if (pairs[k]) (by[a] = by[a] || []).push([b, pairs[k]]); });
    var firsts = Object.keys(by).map(Number).sort(function (a, b) { return a - b; }), groups = [], cur = [], cnt = 0;
    firsts.forEach(function (a) { if (cnt + by[a].length > 6000 && cur.length) { groups.push(cur); cur = []; cnt = 0; } cur.push(a); cnt += by[a].length; });
    if (cur.length) groups.push(cur);
    return groups.map(function (part) {
      var w = new BW(), n = part.length, pos = 10 + 2 * n, offs = [];
      part.forEach(function (a) { offs.push(pos); pos += 2 + 4 * by[a].length; });
      w.u16(1); w.u16(pos); w.u16(4); w.u16(0); w.u16(n); offs.forEach(function (o) { w.u16(o); });
      part.forEach(function (a) { var L = by[a].sort(function (x, y) { return x[0] - y[0]; }); w.u16(L.length); L.forEach(function (p) { w.u16(p[0]); w.i16(p[1]); }); });
      w.bytes(serCoverage(part)); return w.out();
    });
  }

  function serClassDef(map) {
    var gl = Object.keys(map).map(Number).filter(function (g) { return map[g]; }).sort(function (a, b) { return a - b; }), w = new BW(), ranges = [], i = 0;
    while (i < gl.length) { var j = i; while (j + 1 < gl.length && gl[j + 1] === gl[j] + 1 && map[gl[j + 1]] === map[gl[i]]) j++; ranges.push([gl[i], gl[j], map[gl[i]]]); i = j + 1; }
    w.u16(2); w.u16(ranges.length); ranges.forEach(function (r) { w.u16(r[0]); w.u16(r[1]); w.u16(r[2]); }); return w.out();
  }
  /* هر زیرجدول: {cov:[glyphs], cd1:{g:class}, cd2:{g:class}, c1n, c2n, vals:Int16[c1n*c2n]} */
  function serClassKern(subs) {
    return subs.map(function (s) {
      var cov = serCoverage(s.cov), a = serClassDef(s.cd1), b = serClassDef(s.cd2), w = new BW(), hdr = 16, n = s.c1n * s.c2n;
      w.u16(2); w.u16(hdr + 2 * n); w.u16(4); w.u16(0); w.u16(hdr + 2 * n + cov.length); w.u16(hdr + 2 * n + cov.length + a.length); w.u16(s.c1n); w.u16(s.c2n);
      for (var i = 0; i < n; i++) w.i16(s.vals[i] || 0);
      w.bytes(cov); w.bytes(a); w.bytes(b); return w.out();
    });
  }
  function evalClassKern(subs, a, b) {
    for (var i = 0; i < subs.length; i++) {
      var s = subs[i]; if (s.covSet === undefined) { s.covSet = {}; s.cov.forEach(function (g) { s.covSet[g] = 1; }); }
      if (!s.covSet[a]) continue;
      var c1 = s.cd1[a] || 0, c2 = s.cd2[b] || 0; if (c1 >= s.c1n || c2 >= s.c2n) continue;
      return s.vals[c1 * s.c2n + c2] || 0;
    }
    return null;
  }

  /* GSUB نوع 6 قالب 3 (chaining contextual by coverage). rules.chain = [{back:[[g..]..],input:[[g..]..],ahead:[[g..]..],recs:[[seqIdx,lookupIdx]..]}] */
  function serChain(rules) {
    return rules.map(function (r) {
      var covs = [], w = new BW(), hdr = 2 + 2 + 2 * r.back.length + 2 + 2 * r.input.length + 2 + 2 * r.ahead.length + 2 + 4 * r.recs.length, pos = hdr, offs = {}, bytes = [];
      function put(list, key) { offs[key] = list.map(function (c) { var b = serCoverage(c.slice().sort(function (a, b2) { return a - b2; })); var o = pos; pos += b.length; bytes.push(b); return o; }); }
      put(r.back, 'b'); put(r.input, 'i'); put(r.ahead, 'a');
      w.u16(3); w.u16(r.back.length); offs.b.forEach(function (o) { w.u16(o); }); w.u16(r.input.length); offs.i.forEach(function (o) { w.u16(o); }); w.u16(r.ahead.length); offs.a.forEach(function (o) { w.u16(o); });
      w.u16(r.recs.length); r.recs.forEach(function (x) { w.u16(x[0]); w.u16(x[1]); }); bytes.forEach(function (b) { w.bytes(b); }); return w.out();
    });
  }
  function devTable(pairs) { /* pairs: [[ppem, delta]…] ← جدول Device با deltaFormat کمینه */
    var ps = pairs.slice().sort(function (a, b) { return a[0] - b[0]; }), s = ps[0][0], e = ps[ps.length - 1][0], vals = [], i, k;
    for (i = s; i <= e; i++) vals.push(0); ps.forEach(function (p) { vals[p[0] - s] = p[1]; });
    var mn = Math.min.apply(null, vals), mx = Math.max.apply(null, vals), fmt = (mn >= -2 && mx <= 1) ? 1 : (mn >= -8 && mx <= 7) ? 2 : 3, per = fmt === 1 ? 8 : fmt === 2 ? 4 : 2, bits = 16 / per, w = new BW();
    w.u16(s); w.u16(e); w.u16(fmt);
    for (i = 0; i < vals.length; i += per) { var word = 0; for (k = 0; k < per; k++) { var v = (i + k < vals.length ? vals[i + k] : 0) & ((1 << bits) - 1); word = (word << bits) | v; } w.u16(word & 0xFFFF); }
    return w.out();
  }
  function serAnchor(a) {
    if (a.dx || a.dy) { var xd = a.dx ? devTable(a.dx) : null, yd = a.dy ? devTable(a.dy) : null, w3 = new BW(), off = 10; w3.u16(3); w3.i16(a.x || 0); w3.i16(a.y || 0); w3.u16(xd ? off : 0); if (xd) off += xd.length; w3.u16(yd ? off : 0); if (xd) w3.bytes(xd); if (yd) w3.bytes(yd); return w3.out(); }
    var w = new BW(); w.u16(1); w.i16(a.x || 0); w.i16(a.y || 0); return w.out();
  }
  function serMarkBase(r) {
    /* MarkBasePos (4) و MarkMarkPos (6) ساختار یکسان دارند. */
    var marks = Object.keys(r.marks || {}).map(Number).sort(function (a, b) { return a - b; }), bases = Object.keys(r.bases || {}).map(Number).sort(function (a, b) { return a - b; }), cc = Math.max(1, r.classCount || 1);
    var mc = serCoverage(marks), bc = serCoverage(bases);
    var ma = new BW(); ma.u16(marks.length); var mp = 2 + 4 * marks.length, mblobs = marks.map(function (g) { return serAnchor(r.marks[g] || {}); });
    marks.forEach(function (g, i) { var a = r.marks[g] || {}; ma.u16(a.cls || 0); ma.u16(mp); mp += mblobs[i].length; });
    mblobs.forEach(function (b) { ma.bytes(b); });
    var ba = new BW(); ba.u16(bases.length); var bp = 2 + 2 * cc * bases.length, pool = new BW();
    bases.forEach(function (g) { var m = r.bases[g] || {}; for (var c = 0; c < cc; c++) { var a = m[c]; if (a) { ba.u16(bp + pool.n); pool.bytes(serAnchor(a)); } else ba.u16(0); } });
    ba.bytes(pool.out());
    var mab = ma.out(), bab = ba.out(), fin = new BW(), hdr = 12;
    fin.u16(1); fin.u16(hdr); fin.u16(hdr + mc.length); fin.u16(cc); fin.u16(hdr + mc.length + bc.length); fin.u16(hdr + mc.length + bc.length + mab.length);
    fin.bytes(mc); fin.bytes(bc); fin.bytes(mab); fin.bytes(bab); return [fin.out()];
  }

  /* ---------- سریالایزرهای تکمیلی (Feature Compiler 3): GPOS 1/2(کامل)/3/5/8 و GSUB 8 ---------- */
  var DEVK = [['dxp', 0x10], ['dyp', 0x20], ['dxa', 0x40], ['dya', 0x80]];
  function vrFormat(vs) { var f = 0; vs.forEach(function (v) { if (!v) return; if (v.x) f |= 1; if (v.y) f |= 2; if (v.xa) f |= 4; if (v.ya) f |= 8; DEVK.forEach(function (d) { if (v[d[0]]) f |= d[1]; }); }); return f; }
  /* pool/base: برای فیلدهای Device آفست نسبت به ابتدای جدول والد = base + محل در pool */
  function vrWrite(w, v, f, pool, base) { v = v || {}; if (f & 1) w.i16(v.x || 0); if (f & 2) w.i16(v.y || 0); if (f & 4) w.i16(v.xa || 0); if (f & 8) w.i16(v.ya || 0); DEVK.forEach(function (d) { if (!(f & d[1])) return; if (v[d[0]] && pool) { w.u16(base + pool.n); pool.bytes(devTable(v[d[0]])); } else w.u16(0); }); }
  function vrSize(f) { var n = 0; for (var b = 1; b <= 0x80; b <<= 1) if (f & b) n++; return 2 * n; }
  function vrDevLen(vs, f) { var n = 0; vs.forEach(function (v) { if (!v) return; DEVK.forEach(function (d) { if ((f & d[1]) && v[d[0]]) n += devTable(v[d[0]]).length; }); }); return n; }
  function serSinglePos(map) {
    var gl = Object.keys(map).map(Number).sort(function (a, b) { return a - b; }), res = [];
    chunk(gl, 3000).forEach(function (part) {
      var vf = vrFormat(part.map(function (g) { return map[g]; })) || 4, key = function (v) { return JSON.stringify([v.x || 0, v.y || 0, v.xa || 0, v.ya || 0, v.dxp || 0, v.dyp || 0, v.dxa || 0, v.dya || 0]); }, same = part.every(function (g) { return key(map[g]) === key(map[part[0]]); }), w = new BW(), cov = serCoverage(part);
      var pool = new BW();
      if (same) { var base1 = 6 + vrSize(vf) + cov.length; w.u16(1); w.u16(6 + vrSize(vf)); w.u16(vf); vrWrite(w, map[part[0]], vf, pool, base1); w.bytes(cov); w.bytes(pool.out()); }
      else { var base2 = 8 + part.length * vrSize(vf) + cov.length; w.u16(2); w.u16(8 + part.length * vrSize(vf)); w.u16(vf); w.u16(part.length); part.forEach(function (g) { vrWrite(w, map[g], vf, pool, base2); }); w.bytes(cov); w.bytes(pool.out()); }
      res.push(w.out());
    });
    return res;
  }
  function serPairsV(pairs) { // pairs: { a*65536+b : [v1, v2] }
    var by = {}, all1 = [], all2 = []; Object.keys(pairs).forEach(function (k) { var a = Math.floor(k / 65536), b = k % 65536, p = pairs[k]; (by[a] = by[a] || []).push([b, p[0] || null, p[1] || null]); all1.push(p[0]); all2.push(p[1]); });
    var vf1 = vrFormat(all1) || 4, vf2 = vrFormat(all2), firsts = Object.keys(by).map(Number).sort(function (a, b) { return a - b; }), groups = [], cur = [], cnt = 0, rs = 2 + vrSize(vf1) + vrSize(vf2);
    firsts.forEach(function (a) { if (cnt + by[a].length > 5000 && cur.length) { groups.push(cur); cur = []; cnt = 0; } cur.push(a); cnt += by[a].length; }); if (cur.length) groups.push(cur);
    return groups.map(function (part) {
      var w = new BW(), n = part.length, pos = 10 + 2 * n, offs = []; part.forEach(function (a) { offs.push(pos); pos += 2 + rs * by[a].length + by[a].reduce(function (acc, p) { return acc + vrDevLen([p[1]], vf1) + vrDevLen([p[2]], vf2); }, 0); });
      w.u16(1); w.u16(pos); w.u16(vf1); w.u16(vf2); w.u16(n); offs.forEach(function (o) { w.u16(o); });
      part.forEach(function (a) { var Ls = by[a].sort(function (x, y) { return x[0] - y[0]; }), pool = new BW(), base = 2 + Ls.length * rs; w.u16(Ls.length); Ls.forEach(function (p) { w.u16(p[0]); vrWrite(w, p[1], vf1, pool, base); vrWrite(w, p[2], vf2, pool, base); }); w.bytes(pool.out()); });
      w.bytes(serCoverage(part)); return w.out();
    });
  }
  function serCursive(cur) { // cur: { g: { en:{x,y}|null, ex:{x,y}|null } }
    var gl = Object.keys(cur).map(Number).sort(function (a, b) { return a - b; }), cov = serCoverage(gl), n = gl.length, hdr = 6 + 4 * n, w = new BW(), pool = new BW(), base = hdr + cov.length;
    w.u16(1); w.u16(6 + 4 * n); w.u16(n);
    gl.forEach(function (g) { var r = cur[g], eo = 0, xo = 0; if (r.en) { eo = base + pool.n; pool.bytes(serAnchor(r.en)); } if (r.ex) { xo = base + pool.n; pool.bytes(serAnchor(r.ex)); } w.u16(eo); w.u16(xo); });
    w.bytes(cov); w.bytes(pool.out()); return [w.out()];
  }
  function serMarkLig(r) { // r.marks {g:{cls,x,y}}, r.ligs {g:[ {cls:{x,y}} ... per component ]}, r.classCount
    var marks = Object.keys(r.marks).map(Number).sort(function (a, b) { return a - b; }), ligs = Object.keys(r.ligs).map(Number).sort(function (a, b) { return a - b; }), cc = Math.max(1, r.classCount || 1);
    var mc = serCoverage(marks), lc = serCoverage(ligs);
    var ma = new BW(); ma.u16(marks.length); var mp = 2 + 4 * marks.length, mblobs = marks.map(function (g) { return serAnchor(r.marks[g]); }); marks.forEach(function (g, i) { var a = r.marks[g]; ma.u16(a.cls || 0); ma.u16(mp); mp += mblobs[i].length; }); mblobs.forEach(function (b) { ma.bytes(b); });
    var la = new BW(); la.u16(ligs.length); var attachBlobs = ligs.map(function (g) {
      var comps = r.ligs[g], w = new BW(), hdr = 2 + 2 * cc * comps.length, pool = new BW(); w.u16(comps.length);
      comps.forEach(function (cm) { for (var c = 0; c < cc; c++) { var a = cm && cm[c]; if (a) { w.u16(hdr + pool.n); pool.bytes(serAnchor(a)); } else w.u16(0); } });
      w.bytes(pool.out()); return w.out();
    });
    var lp = 2 + 2 * ligs.length; attachBlobs.forEach(function (b) { la.u16(lp); lp += b.length; }); attachBlobs.forEach(function (b) { la.bytes(b); });
    var mab = ma.out(), lab = la.out(), fin = new BW(), hdr2 = 12;
    fin.u16(1); fin.u16(hdr2); fin.u16(hdr2 + mc.length); fin.u16(cc); fin.u16(hdr2 + mc.length + lc.length); fin.u16(hdr2 + mc.length + lc.length + mab.length);
    fin.bytes(mc); fin.bytes(lc); fin.bytes(mab); fin.bytes(lab); return [fin.out()];
  }
  function serRev(rules) { // rules: [{ cov:[...], subs:[...], back:[[...]], ahead:[[...]] }]  (هر قاعده یک زیرجدول)
    return rules.map(function (r) {
      var idx = r.cov.map(function (g, i) { return [g, r.subs[i]]; }).sort(function (a, b) { return a[0] - b[0]; }), cov = idx.map(function (x) { return x[0]; }), subs = idx.map(function (x) { return x[1]; });
      var hdr = 2 + 2 + 2 + 2 * r.back.length + 2 + 2 * r.ahead.length + 2 + 2 * subs.length, pos = hdr, bytes = [], w = new BW();
      function put(c) { var b = serCoverage(c.slice().sort(function (a, b2) { return a - b2; })), o = pos; pos += b.length; bytes.push(b); return o; }
      var co = put(cov), bo = r.back.map(put), ao = r.ahead.map(put);
      w.u16(1); w.u16(co); w.u16(r.back.length); bo.forEach(function (o) { w.u16(o); }); w.u16(r.ahead.length); ao.forEach(function (o) { w.u16(o); }); w.u16(subs.length); subs.forEach(function (g) { w.u16(g); });
      bytes.forEach(function (b) { w.bytes(b); }); return w.out();
    });
  }

  function serLookupSubs(L, kind) {
    var r = L.rules; if (!r) throw new Error('lookup بدون قاعده');
    if (kind === 'GSUB') { if (L.type === 1) return serSingle(r.map); if (L.type === 2 || L.type === 3) return serSeq(r.map); if (L.type === 4) return serLig(r.ligs); if (L.type === 6 && r.chain) return serChain(r.chain); if (L.type === 8 && r.rev) return serRev(r.rev); }
    else {
      if (L.type === 1 && r.single) return serSinglePos(r.single);
      if (L.type === 2) { var out = []; if (r.vpairs && Object.keys(r.vpairs).length) out = out.concat(serPairsV(r.vpairs)); if (r.classKern) out = out.concat(serClassKern(r.classKern)); if (out.length) return out; return serPairs(r.pairs || {}); }
      if (L.type === 3 && r.cur) return serCursive(r.cur);
      if (L.type === 5 && r.marks) return serMarkLig(r);
      if (L.type === 4 || L.type === 6) return serMarkBase(r);
      if (L.type === 8 && r.chain) return serChain(r.chain);
    }
    throw new Error('نوع lookup پشتیبانی نمی‌شود');
  }

  function build(m) {
    var kind = m.kind, B = m.bytes, EXT = kind === 'GSUB' ? 7 : 9;
    /* ویژگی‌ها: حذف‌شده‌ها کنار، مرتب بر اساس برچسب، نگاشت اندیس قدیمی→جدید */
    var feats = m.features.filter(function (f) { return !f.deleted; });
    var order = feats.map(function (f, i) { return i; }).sort(function (a, b) { return feats[a].tag < feats[b].tag ? -1 : feats[a].tag > feats[b].tag ? 1 : a - b; });
    var newIndexOf = new Map(); order.forEach(function (oi, ni) { newIndexOf.set(feats[oi], ni); });
    var remap = {}; m.features.forEach(function (f, oi) { if (!f.deleted) remap[oi] = newIndexOf.get(f); });
    var sortedF = order.map(function (i) { return feats[i]; });
    function mapList(l) { return l.map(function (i) { return remap[i]; }).filter(function (x) { return x !== undefined; }).sort(function (a, b) { return a - b; }); }
    /* ScriptList */
    var sw = new BW(), scripts = m.scripts.slice().sort(function (a, b) { return a.tag < b.tag ? -1 : a.tag > b.tag ? 1 : 0; });
    function lsBytes(ls) { var w = new BW(); w.u16(0); w.u16(ls.req === 0xFFFF || remap[ls.req] === undefined ? 0xFFFF : remap[ls.req]); var l = mapList(ls.feats); w.u16(l.length); l.forEach(function (x) { w.u16(x); }); return w.out(); }
    var sBlobs = scripts.map(function (s) {
      var langs = s.langs.slice().sort(function (a, b) { return a.tag < b.tag ? -1 : a.tag > b.tag ? 1 : 0; }), w = new BW(), hdr = 4 + 6 * langs.length, parts = [], pos = hdr, dOff = 0;
      if (s.def) { var d = lsBytes(s.def); dOff = pos; parts.push(d); pos += d.length; }
      var lo = langs.map(function (l) { var b = lsBytes(l.ls), o = pos; parts.push(b); pos += b.length; return o; });
      w.u16(dOff); w.u16(langs.length); langs.forEach(function (l, i) { w.tag(l.tag); w.u16(lo[i]); }); parts.forEach(function (p) { w.bytes(p); }); return w.out();
    });
    var spos = 2 + 6 * scripts.length; sw.u16(scripts.length); scripts.forEach(function (s, i) { sw.tag(s.tag); sw.u16(spos); spos += sBlobs[i].length; }); sBlobs.forEach(function (b) { sw.bytes(b); });
    var scriptList = sw.out();
    /* FeatureList */
    var fw = new BW(), fpos = 2 + 6 * sortedF.length; fw.u16(sortedF.length);
    var fBlobs = sortedF.map(function (f) { var w = new BW(); w.u16(f.pbytes ? 4 + 2 * f.lookups.length : 0); w.u16(f.lookups.length); f.lookups.forEach(function (x) { w.u16(x); }); if (f.pbytes) w.bytes(f.pbytes); return w.out(); });
    sortedF.forEach(function (f, i) { fw.tag(f.tag); fw.u16(fpos); fpos += fBlobs[i].length; }); fBlobs.forEach(function (b) { fw.bytes(b); });
    var featureList = fw.out();
    /* Lookupها */
    var n = m.lookups.length, oldList = m.lookupListStart, oldHdr = m.lookupHdrSize, stubs = [], realBlobs = [], items = [];
    m.lookups.forEach(function (L) {
      if (L.old && !L.dirty) { items.push({ keep: true, L: L }); return; }
      var subs = serLookupSubs(L, kind); var it = { keep: false, L: L, subs: subs, realIdx: [] };
      subs.forEach(function (s) { it.realIdx.push(realBlobs.length); realBlobs.push(s); });
      var k = subs.length, hasMs = (L.flag & 0x10) && L.markSet !== null && L.markSet !== undefined; it.stubLen = 6 + (hasMs ? 2 : 0) + 10 * k; it.k = k; it.hasMs = !!hasMs; items.push(it);
    });
    var stubsLen = items.reduce(function (s, it) { return s + (it.keep ? 0 : it.stubLen); }, 0);
    var P_script = 10, P_feat = P_script + scriptList.length, P_ll = P_feat + featureList.length, P_stubs = P_ll + 2 + 2 * n, P_old = P_stubs + stubsLen;
    var oldRegion = (B && oldList) ? B.subarray(oldList + oldHdr) : new Uint8Array(0), P_real = P_old + oldRegion.length; if (P_real & 1) P_real++;
    /* مکان واقعی هر subtable تازه */
    var realPos = [], p = P_real; realBlobs.forEach(function (b) { realPos.push(p); p += b.length; if (p & 1) p++; });
    var total = p, llw = new BW();
    llw.u16(n); var sp = P_stubs;
    items.forEach(function (it) {
      if (it.keep) { var o = (P_old - P_ll) + (it.L.off - (oldList + oldHdr)); if (o > 65535) throw new Error('جدول ' + kind + ' این فونت برای ویرایش بیش‌ازحد بزرگ است (جای کافی برای افزودن lookup نیست).'); llw.u16(o); }
      else { llw.u16(sp - P_ll); sp += it.stubLen; }
    });
    /* نوشتن دقیق stubها (محاسبهٔ آفست‌ها به‌صورت صریح) */
    var stubW = new BW(), cursor = P_stubs;
    items.forEach(function (it) {
      if (it.keep) return; var L = it.L, hdr = 6 + 2 * it.k + (it.hasMs ? 2 : 0), base = cursor;
      stubW.u16(EXT); stubW.u16(L.flag); stubW.u16(it.k); for (var j = 0; j < it.k; j++) stubW.u16(hdr + 8 * j); if (it.hasMs) stubW.u16(L.markSet);
      for (var q = 0; q < it.k; q++) { var extAbs = base + hdr + 8 * q; stubW.u16(1); stubW.u16(L.type); stubW.u32(realPos[it.realIdx[q]] - extAbs); }
      cursor += it.stubLen;
    });
    var res = new Uint8Array(total), hdrW = new BW();
    hdrW.u16(1); hdrW.u16(0); hdrW.u16(P_script); hdrW.u16(P_feat); hdrW.u16(P_ll);
    res.set(hdrW.out(), 0); res.set(scriptList, P_script); res.set(featureList, P_feat); res.set(llw.out(), P_ll); res.set(stubW.out(), P_stubs); res.set(oldRegion, P_old);
    realBlobs.forEach(function (b, i) { res.set(b, realPos[i]); });
    if (kind === 'GSUB' && m.fvDefs && m.fvDefs.length) res = withFV(res, m, newIndexOf);
    return res;
  }


  /* ---------- FeatureVariations (GSUB 1.1): defs = [{conds:[{axis,min,max}], lookups:[lookupObj…]}] روی ویژگی rvrn ---------- */
  function withFV(res, m, newIndexOf) {
    var fi = newIndexOf.get(m.fvFeature); if (fi === undefined) return res;
    var recs = m.fvDefs.map(function (d) {
      var cs = new BW(), n = d.conds.length; cs.u16(n); var off = 2 + 4 * n, conds = d.conds.map(function (c) { var b = new BW(); b.u16(1); b.u16(c.axis); b.i16(Math.max(-16384, Math.min(16384, Math.round(c.min * 16384)))); b.i16(Math.max(-16384, Math.min(16384, Math.round(c.max * 16384)))); return b.out(); });
      conds.forEach(function (b) { cs.u32(off); off += b.length; }); conds.forEach(function (b) { cs.bytes(b); });
      var ft = new BW(); ft.u16(0); ft.u16(d.lookups.length); d.lookups.forEach(function (lk) { ft.u16(m.lookups.indexOf(lk)); });
      var fs = new BW(); fs.u16(1); fs.u16(0); fs.u16(1); fs.u16(fi); fs.u32(12); fs.bytes(ft.out());
      return { cond: cs.out(), sub: fs.out() };
    });
    var hdr = 8 + 8 * recs.length, body = new BW(), pos = hdr, fvw = new BW(); fvw.u16(1); fvw.u16(0); fvw.u32(recs.length);
    var offs = recs.map(function (r) { var o = [pos, pos + r.cond.length]; pos += r.cond.length + r.sub.length; return o; });
    offs.forEach(function (o) { fvw.u32(o[0]); fvw.u32(o[1]); }); recs.forEach(function (r) { fvw.bytes(r.cond); fvw.bytes(r.sub); });
    var fv = fvw.out(), dv = new DataView(res.buffer, res.byteOffset, res.byteLength), out = new Uint8Array(res.length + 4 + fv.length), hw = new BW();
    hw.u16(1); hw.u16(1); hw.u16(dv.getUint16(4) + 4); hw.u16(dv.getUint16(6) + 4); hw.u16(dv.getUint16(8) + 4); hw.u32(res.length + 4);
    out.set(hw.out(), 0); out.set(res.subarray(10), 14); out.set(fv, res.length + 4); return out;
  }
  function setFV(m, defs) { /* defs: [{conds, pairs:[[from,to]…]}] ← lookup تکی برای هر رکورد می‌سازد و rvrn را به همهٔ script‌ها می‌افزاید */
    if (m.kind !== 'GSUB') throw new Error('FeatureVariations فقط برای GSUB');
    if (!m.fvFeature || m.fvFeature.deleted) { m.features.push({ tag: 'rvrn', lookups: [], oldIdx: -1 }); m.fvFeature = m.features[m.features.length - 1]; var fi = m.features.length - 1; if (!m.scripts.length) ensureScript(m, 'DFLT'); m.scripts.forEach(function (s) { [s.def].concat(s.langs.map(function (l) { return l.ls; })).forEach(function (ls) { if (ls) ls.feats.push(fi); }); }); }
    m.fvDefs = defs.map(function (d) { var map = {}; d.pairs.forEach(function (p) { map[p[0]] = p[1]; }); var Lk = addLookup(m, 1, { map: map }); return { conds: d.conds, lookups: [m.lookups[m.lookups.length - 1]] }; });
    m.dirty = true;
  }
  function attachFV(m, bytes) { /* پس از parse: FV موجود را به مدل برمی‌گرداند تا بازسازی آن را حفظ کند */
    if (!bytes || bytes.length < 14 || m.kind !== 'GSUB') return; var dv = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength); if (dv.getUint16(2) < 1) return; var off = dv.getUint32(10); if (!off) return;
    try {
      var n = dv.getUint32(off + 4), defs = [], featIdx = null;
      for (var i = 0; i < n; i++) {
        var cso = dv.getUint32(off + 8 + i * 8), fso = dv.getUint32(off + 12 + i * 8), conds = [], lks = [];
        if (cso) { var cs = off + cso, cc = dv.getUint16(cs); for (var j = 0; j < cc; j++) { var cp = cs + dv.getUint32(cs + 2 + 4 * j); if (dv.getUint16(cp) === 1) conds.push({ axis: dv.getUint16(cp + 2), min: dv.getInt16(cp + 4) / 16384, max: dv.getInt16(cp + 6) / 16384 }); } }
        if (fso) { var fs = off + fso, sc = dv.getUint16(fs + 4); for (var q = 0; q < sc; q++) { var f1 = dv.getUint16(fs + 6 + 6 * q), ft = fs + dv.getUint32(fs + 8 + 6 * q), lc = dv.getUint16(ft + 2); if (featIdx === null) featIdx = f1; for (var z = 0; z < lc; z++) lks.push(m.lookups[dv.getUint16(ft + 4 + 2 * z)]); } }
        defs.push({ conds: conds, lookups: lks.filter(Boolean) });
      }
      if (featIdx !== null && m.features[featIdx]) { m.fvFeature = m.features[featIdx]; m.fvDefs = defs; }
    } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('layout.js', e); }
  }

  /* ---------- API ---------- */
  function open(font) {
    if (!font._layout) { font._layout = { GSUB: parseTable(font.extra.GSUB, 'GSUB'), GPOS: parseTable(font.extra.GPOS, 'GPOS') }; attachFV(font._layout.GSUB, font.extra.GSUB); font._layout.GPOS.ownIdx = (font.ownKern && font.ownKern.GPOS != null) ? font.ownKern.GPOS : -1; }
    return font._layout;
  }
  function commit(font) {
    var L = font._layout; if (!L) return;
    ['GSUB', 'GPOS'].forEach(function (k) {
      var m = L[k]; if (!m || !m.dirty) return;
      if (!m.features.some(function (f) { return !f.deleted; }) && !m.lookups.some(function (l) { return l.old; })) { delete font.extra[k]; }
      else font.extra[k] = build(m);
      var own = m.ownIdx; L[k] = parseTable(font.extra[k], k); L[k].ownIdx = own === undefined ? -1 : own; if (k === 'GSUB') attachFV(L[k], font.extra[k]);
      if (k === 'GPOS') font.ownKern = { GPOS: L[k].ownIdx };
    });
    font.layoutEdited = true;
  }
  function newModel(kind) { return parseTable(null, kind); }
  function addLookup(m, type, rules) { var L = { old: false, idx: m.lookups.length, type: type, flag: 0, markSet: null, subs: [], dirty: true, rules: rules, editable: true, evals: null }; m.lookups.push(L); m.dirty = true; return L.idx; }
  function ensureScript(m, tag) { var s = m.scripts.filter(function (x) { return x.tag === tag; })[0]; if (!s) { s = { tag: tag, def: { req: 0xFFFF, feats: [] }, langs: [] }; m.scripts.push(s); } if (!s.def) s.def = { req: 0xFFFF, feats: [] }; return s; }
  /* افزودن lookup به یک ویژگی. اگر در اسکریپت مقصد از قبل ویژگی همین برچسب هست، lookup داخل همان ویژگی ادغام می‌شود
     (HarfBuzz برای هر برچسب فقط یک ویژگی را می‌خواند). ویژگی مشترک با اسکریپت‌های دیگر کپی می‌شود تا آن‌ها تغییر نکنند. */
  function addFeature(m, tag, lookupIdxs, scriptTags) {
    var add = lookupIdxs.slice(), tags = scriptTags && scriptTags.length ? scriptTags : (m.scripts.length ? m.scripts.map(function (s) { return s.tag; }) : ['DFLT']);
    var clones = {}, fresh = null, first = -1;
    function merged(l) { var r = l.slice(); add.forEach(function (x) { if (r.indexOf(x) < 0) r.push(x); }); return r.sort(function (a, b) { return a - b; }); }
    tags.forEach(function (t) {
      var s = ensureScript(m, t);
      [s.def].concat(s.langs.map(function (l) { return l.ls; })).forEach(function (ls) {
        var pos = -1, fi = -1;
        ls.feats.forEach(function (x, i) { if (pos < 0 && m.features[x] && m.features[x].tag === tag && !m.features[x].deleted) { pos = i; fi = x; } });
        if (pos >= 0) {
          if (clones[fi] === undefined) { m.features.push({ tag: tag, lookups: merged(m.features[fi].lookups), oldIdx: -1, pbytes: m.features[fi].pbytes || null }); clones[fi] = m.features.length - 1; }
          ls.feats[pos] = clones[fi]; if (first < 0) first = clones[fi];
        } else {
          if (fresh === null) { m.features.push({ tag: tag, lookups: add.slice().sort(function (a, b) { return a - b; }), oldIdx: -1 }); fresh = m.features.length - 1; }
          if (ls.feats.indexOf(fresh) < 0) ls.feats.push(fresh); if (first < 0) first = fresh;
        }
      });
    });
    m.dirty = true; return first;
  }
  function removeFeature(m, fi) { m.features[fi].deleted = true; m.scripts.forEach(function (s) { [s.def].concat(s.langs.map(function (l) { return l.ls; })).forEach(function (ls) { if (ls) ls.feats = ls.feats.filter(function (x) { return x !== fi; }); }); }); m.dirty = true; }

  /* ---------- کرنینگ ---------- */
  function kernLookups(m) { var s = {}; m.features.forEach(function (f) { if (f.tag === 'kern' && !f.deleted) f.lookups.forEach(function (i) { s[i] = 1; }); }); return Object.keys(s).map(Number).sort(function (a, b) { return a - b; }).filter(function (i) { return m.lookups[i] && m.lookups[i].type === 2; }); }
  function lookupValue(L, a, b) {
    if (L.rules && L.rules.classKern && (L.dirty || !L.evals)) return evalClassKern(L.rules.classKern, a, b);
    if (L.dirty || !L.evals) { var v = L.rules && L.rules.pairs ? L.rules.pairs[a * 65536 + b] : undefined; return v === undefined ? null : v; }
    for (var i = 0; i < L.evals.length; i++) { var r = L.evals[i].get(a, b); if (r !== null) return r; } return null;
  }
  function ourLookup(m) { var i = m.ownIdx; if (i === undefined || i < 0) return -1; var L = m.lookups[i]; return (L && L.editable && L.rules && L.rules.pairs && kernLookups(m).indexOf(i) >= 0) ? i : -1; }
  function getKern(m, a, b) {
    var ours = ourLookup(m), base = 0, own = 0;
    kernLookups(m).forEach(function (i) { var v = lookupValue(m.lookups[i], a, b); if (v === null) return; if (i === ours) own = v; else base += v; });
    return { base: base, own: own, total: base + own };
  }
  function setKern(m, a, b, value) {
    var k = getKern(m, a, b), delta = Math.round(value) - k.base, ours = ourLookup(m);
    if (ours < 0) {
      if (!delta) return;
      var idx = addLookup(m, 2, { pairs: {} }); ours = idx; m.ownIdx = idx;
      var kf = m.features.map(function (f, i) { return f.tag === 'kern' && !f.deleted ? i : -1; }).filter(function (i) { return i >= 0; });
      if (kf.length) kf.forEach(function (i) { m.features[i].lookups.push(idx); }); else addFeature(m, 'kern', [idx], null);
    }
    var L = m.lookups[ours];
    if (!L.rules.pairs) L.rules.pairs = {};
    var key = a * 65536 + b; if (delta) L.rules.pairs[key] = delta; else delete L.rules.pairs[key];
    L.dirty = true; m.dirty = true;
  }
  function ownPairs(m) { var o = ourLookup(m); if (o < 0) return []; var p = m.lookups[o].rules.pairs; return Object.keys(p).map(function (k) { return [Math.floor(k / 65536), k % 65536, p[k]]; }); }

  /* ---------- پیشنهاد اتصال حروف (isol/init/medi/fina) از روی نام گلیف‌ها ---------- */
  function suggestJoining(font) {
    var byName = {}; font.glyphs.forEach(function (g, i) { byName[g.name] = i; });
    var forms = { isol: {}, init: {}, medi: {}, fina: {} };
    font.glyphs.forEach(function (g, i) {
      var mm = /^(.*)\.(isol|init|medi|fina)$/.exec(g.name) || /^(.*)[._-](isolated|initial|medial|final)$/.exec(g.name); if (!mm) return;
      var form = { isolated: 'isol', initial: 'init', medial: 'medi', final: 'fina' }[mm[2]] || mm[2], base = byName[mm[1]]; if (base === undefined || base === i) return;
      forms[form][base] = i;
    });
    return forms;
  }

  FS.layout = { setFV: setFV, open: open, commit: commit, build: build, parse: parseTable, newModel: newModel, addLookup: addLookup, addFeature: addFeature, removeFeature: removeFeature, getKern: getKern, setKern: setKern, ownPairs: ownPairs, kernLookups: kernLookups, suggestJoining: suggestJoining, ensureScript: ensureScript, evalClassKern: evalClassKern, serClassKern: serClassKern, BW: BW, serCoverage: serCoverage, readCoverage: readCoverage, readClassDef: readClassDef, serClassDef: serClassDef };
  if (typeof module !== 'undefined') module.exports = FS;
})(typeof window !== 'undefined' ? window : globalThis);
