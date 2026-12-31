/* Subsetter واقعی فونت — نسخهٔ 2.0.0
   انتخاب بر اساس متن / بازهٔ یونیکد / نام / ویژگی / اسکریپت، closure روی GSUB،
   بازنویسی کامل اندیس گلیف‌ها در GSUB، GPOS، GDEF و kern. فونت اصلی دست‌نخورده می‌ماند (مدل تازه برمی‌گردد). */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};

function parseRanges(s) {
  var out = [];
  String(s || '').split(/[\s,;]+/).forEach(function (t) {
    if (!t) return; t = t.replace(/^U\+/i, '').replace(/^0x/i, '');
    var m = /^([0-9a-f]+)(?:-(?:U\+)?([0-9a-f]+))?$/i.exec(t); if (!m) return;
    var a = parseInt(m[1], 16), b = m[2] ? parseInt(m[2], 16) : a; if (!isNaN(a) && !isNaN(b)) out.push([Math.min(a, b), Math.max(a, b)]);
  });
  return out;
}
function codepoints(text) { var out = []; for (var ch of String(text || '')) out.push(ch.codePointAt(0)); return out; }

/* opts: {text, ranges:[[a,b]], names:[...], gids:[...], all:boolean, features:[tags]|null, scripts:[tags]|null,
          closure:true, notdef:true, pruneCmap:true, keepGDEF:true, keepKern:true, keepSpace:true} */
function run(font, opts) {
  opts = opts || {};
  var glyphs = font.glyphs, n = glyphs.length, seed = new Set(), want = new Set(), i;
  var cps = {}; codepoints(opts.text).forEach(function (c) { cps[c] = 1; });
  var ranges = opts.ranges || [];
  glyphs.forEach(function (g, gi) {
    (g.unicodes || []).forEach(function (u) {
      var hit = opts.all || cps[u]; if (!hit) for (var k = 0; k < ranges.length; k++) if (u >= ranges[k][0] && u <= ranges[k][1]) { hit = true; break; }
      if (hit) { seed.add(gi); want.add(u); }
    });
  });
  if (opts.names && opts.names.length) { var nm = {}; opts.names.forEach(function (x) { nm[x] = 1; }); glyphs.forEach(function (g, gi) { if (nm[g.name]) seed.add(gi); }); }
  (opts.gids || []).forEach(function (g) { if (g >= 0 && g < n) seed.add(g); });
  if (opts.notdef !== false) seed.add(0);
  if (opts.keepSpace) glyphs.forEach(function (g, gi) { if ((g.unicodes || []).indexOf(32) >= 0) seed.add(gi); });
  var set = new Set(seed);

  var layout = { GSUB: null, GPOS: null }, report = { seed: seed.size, closureAdded: 0, dropped: [] };
  var kf = opts.features ? new Set(opts.features) : null, ks = opts.scripts ? new Set(opts.scripts) : null;
  var gsub = font.extra.GSUB ? FS.otl.parse(font.extra.GSUB, 'GSUB') : null, gpos = font.extra.GPOS ? FS.otl.parse(font.extra.GPOS, 'GPOS') : null;
  function selFeat(m) { var out = []; var reach = null; if (ks) { reach = {}; m.scripts.forEach(function (s) { if (!ks.has(s.tag)) return;[s.def].concat(s.langs.map(function (l) { return l.ls; })).forEach(function (ls) { if (!ls) return; ls.feats.forEach(function (x) { reach[x] = 1; }); if (ls.req !== 0xFFFF) reach[ls.req] = 1; }); }); } m.features.forEach(function (ft, k) { if ((!kf || kf.has(ft.tag)) && (!reach || reach[k])) out.push(k); }); return out; }
  if (gsub && opts.closure !== false) {
    var lks = FS.otl.reachableLookups(gsub, selFeat(gsub)), before = set.size;
    FS.otl.closureGSUB(gsub, set, lks); report.closureAdded = set.size - before;
  }
  var keep = []; for (i = 0; i < n; i++) if (set.has(i)) keep.push(i);
  var newId = new Array(n); keep.forEach(function (o, k) { newId[o] = k; });
  function f(g) { return newId[g]; }
  var extra = {}; Object.keys(font.extra).forEach(function (t) { extra[t] = font.extra[t]; });
  ['MATH', 'JSTF', 'BASE', 'kern'].forEach(function (t) { if (t in extra) { report.dropped.push(t); delete extra[t]; } });
  function doTable(m, tag) {
    if (!m) return; var o = FS.otl.subsetTable(m, f, { keepFeatures: kf, keepScripts: ks });
    if (!o.lookups.length || !o.features.length) { delete extra[tag]; report.dropped.push(tag + '(empty)'); return; }
    extra[tag] = FS.otl.serialize(o); report[tag] = { lookups: o.lookups.length, features: o.features.length };
  }
  doTable(gsub, 'GSUB'); doTable(gpos, 'GPOS');
  if (font.extra.GDEF && opts.keepGDEF !== false) { var gd = FS.otl.parseGDEF(font.extra.GDEF); if (gd) extra.GDEF = FS.otl.serializeGDEF(FS.otl.mapGDEF(gd, f)); } else delete extra.GDEF;
  if (font.extra.kern && opts.keepKern !== false) {
    var kn = FS.otl.parseKern(font.extra.kern);
    if (kn) { var ks2 = kn.map(function (pairs) { return pairs.map(function (p) { var a = f(p[0]), b = f(p[1]); return a === undefined || b === undefined ? null : [a, b, p[2]]; }).filter(Boolean).sort(function (x, y) { return x[0] - y[0] || x[1] - y[1]; }); }).filter(function (p) { return p.length; }); if (ks2.length) { extra.kern = FS.otl.serializeKern(ks2); report.dropped = report.dropped.filter(function (x) { return x !== 'kern'; }); } }
  }
  var out = {};
  Object.keys(font).forEach(function (k) { if (k !== 'glyphs' && k !== 'extra' && k !== '_layout') out[k] = font[k]; });
  out.glyphs = keep.map(function (o) { var g = glyphs[o], c = {}; Object.keys(g).forEach(function (k) { c[k] = g[k]; }); c.unicodes = (g.unicodes || []).filter(function (u) { return opts.pruneCmap === false ? true : (opts.all || want.has(u)); }); delete c._bbox; return c; });
  out.extra = extra; out._layout = null; out.ownKern = undefined; out.origGlyphCount = out.glyphs.length; out.origIds = out.glyphs.map(function (_, k) { return k; }); out.reordered = false; out.layoutEdited = false;
  report.kept = out.glyphs.length; report.total = n; report.map = newId;
  return { font: out, report: report };
}
FS.subset = { run: run, parseRanges: parseRanges, codepoints: codepoints };
if (typeof module !== 'undefined') module.exports = FS;
})(typeof window !== 'undefined' ? window : globalThis);
