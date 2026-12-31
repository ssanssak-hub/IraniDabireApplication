/* Feature Compiler 3.0 — کامپایلر FEA تقریباً کامل (جایگزین FS.fea.compile)
   پشتیبانی: @class، markClass، anchorDef، valueRecordDef، languagesystem، script/language/include_dflt/exclude_dflt،
   lookup نام‌دار و ارجاع، lookupflag (RightToLeft/IgnoreBase/IgnoreLigatures/IgnoreMarks/MarkAttachmentType/UseMarkFilteringSet)،
   sub: single/multiple/alternate/ligature/contextual(chain با lookup ارجاعی و درون‌خطی)/ignore/rsub(reverse chain)،
   pos: single/pair(گلیف و کلاس، ValueRecord کامل)/enum/cursive/mark-to-base/mark-to-ligature/mark-to-mark/contextual/ignore،
   table GDEF { GlyphClassDef; LigatureCaretByPos }، بازه‌های گلیف (a-z، name001-name020)، \cid. */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {}; FS.fea = FS.fea || {};

/* ---------- توکن‌ساز ---------- */
function tokenize(src) {
  var out = [], i = 0, n = src.length, line = 1, m;
  while (i < n) {
    var c = src[i];
    if (c === '\n') { line++; i++; continue; } if (/\s/.test(c)) { i++; continue; }
    if (c === '#') { while (i < n && src[i] !== '\n') i++; continue; }
    if (c === '"') { var j = i + 1; while (j < n && src[j] !== '"') { if (src[j] === '\n') line++; j++; } out.push({ t: 's', v: src.slice(i + 1, j), line: line }); i = j + 1; continue; }
    if ('{}[]();=<>\','.indexOf(c) >= 0) { out.push({ t: c, line: line }); i++; continue; }
    m = /^0[xX][0-9a-fA-F]+/.exec(src.slice(i, i + 20)); if (m) { out.push({ t: 'n', v: parseInt(m[0], 16), line: line }); i += m[0].length; continue; }
    m = /^-?\d+(\.\d+)?(?![A-Za-z_.@\\])/.exec(src.slice(i, i + 40));
    if (m) { out.push({ t: 'n', v: parseFloat(m[0]), line: line }); i += m[0].length; continue; }
    m = /^[@A-Za-z_.\\][A-Za-z0-9_.\-+*:~^|\\]*/.exec(src.slice(i, i + 300));
    if (!m) throw new Error('خط ' + line + ': نویسهٔ نامعتبر «' + c + '»');
    out.push({ t: 'w', v: m[0], line: line }); i += m[0].length;
  }
  return out;
}

/* ---------- تجزیه ---------- */
function parse(src, font, warnings) {
  var tk = tokenize(src), p = 0, classes = {}, markClasses = {}, anchorDefs = {}, vrDefs = {}, top = [], langs = [];
  var byName = {}; font.glyphs.forEach(function (g, i) { byName[g.name] = i; });
  function peek(k) { return tk[p + (k || 0)]; } function next() { return tk[p++]; }
  function err(msg, t) { throw new Error('خط ' + ((t || peek() || tk[tk.length - 1] || { line: 0 }).line) + ': ' + msg); }
  function expect(t, what) { var x = next(); if (!x || x.t !== t) err('«' + (what || t) + '» انتظار می‌رفت', x); return x; }
  function isW(v, k) { var t = peek(k); return t && t.t === 'w' && (v === undefined || t.v === v); }
  function skipStmt() { var d = 0; while (peek()) { var t = next(); if (t.t === '{') d++; else if (t.t === '}') { d--; if (d <= 0) { if (isW()) next(); if (peek() && peek().t === ';') next(); return; } } else if (t.t === ';' && d === 0) return; } }
  function expandRange(a, b, line) {
    var out = [], m1, m2;
    if (a.length === 1 && b.length === 1) { for (var c = a.charCodeAt(0); c <= b.charCodeAt(0); c++) out.push(String.fromCharCode(c)); return out; }
    m1 = /^(.*?)(\d+)(.*)$/.exec(a); m2 = /^(.*?)(\d+)(.*)$/.exec(b);
    if (m1 && m2 && m1[1] === m2[1] && m1[3] === m2[3]) { var w = m1[2].length === m2[2].length ? m1[2].length : 0; for (var k = +m1[2]; k <= +m2[2]; k++) { var s = String(k); while (w && s.length < w) s = '0' + s; out.push(m1[1] + s + m1[3]); } return out; }
    err('بازهٔ گلیف «' + a + '-' + b + '» پشتیبانی نمی‌شود', { line: line });
  }
  function resolveWord(w, line) {
    if (w[0] === '@') { if (classes[w]) return classes[w].slice(); if (markClasses[w]) return markClasses[w].map(function (x) { return x.g; }); err('کلاس ناشناخته ' + w, { line: line }); }
    if (w[0] === '\\') { var gi = +w.slice(1); if (!font.glyphs[gi]) err('CID ' + gi + ' وجود ندارد', { line: line }); return [font.glyphs[gi].name]; }
    if (byName[w] !== undefined) return [w];
    var ix = w.indexOf('-', 1);
    while (ix > 0) { var a = w.slice(0, ix), b = w.slice(ix + 1); if ((byName[a] !== undefined || a.length === 1) && (byName[b] !== undefined || b.length === 1)) { try { return expandRange(a, b, line); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('fea3.js', e); } } ix = w.indexOf('-', ix + 1); }
    return [w];
  }
  function glyphItem() {
    var x = next(); if (!x) err('پایان ناگهانی'); var item;
    if (x.t === '[') { var names = []; while (peek() && peek().t !== ']') { var w = next(); if (w.t !== 'w') err('نام گلیف انتظار می‌رفت', w); names = names.concat(resolveWord(w.v, w.line)); } expect(']'); item = { set: names, line: x.line }; }
    else if (x.t === 'w') { var r = resolveWord(x.v, x.line); item = { set: r, single: r.length === 1 && x.v[0] !== '@', line: x.line }; }
    else err('نام گلیف یا کلاس انتظار می‌رفت', x);
    if (peek() && peek().t === '\'') { next(); item.mark = true; }
    while (isW('lookup')) { next(); var nm = next(); if (!nm || nm.t !== 'w') err('نام lookup انتظار می‌رفت', nm); (item.lookups = item.lookups || []).push(nm.v); }
    return item;
  }
  function devicePairs() { /* پس از « < device » */
    var pairs = []; if (isW('NULL')) { next(); expect('>'); return null; }
    while (peek() && peek().t !== '>') { if (peek().t === ',') { next(); continue; } var p1 = next(), p2 = next(); if (!p1 || !p2 || p1.t !== 'n' || p2.t !== 'n') err('جفت «ppem delta» در device انتظار می‌رفت', p1); pairs.push([p1.v, p2.v]); }
    expect('>'); return pairs.length ? pairs : null;
  }
  function deviceEntry() { expect('<'); var w = next(); if (!w || w.v !== 'device') err('«device» انتظار می‌رفت', w); return devicePairs(); }
  function anchor() {
    expect('<'); var w = next(); if (!w || w.v !== 'anchor') err('«anchor» انتظار می‌رفت', w); var a;
    var t = next();
    if (t.t === 'n') {
      var y = next(); if (!y || y.t !== 'n') err('مختصات y انتظار می‌رفت', y); a = { x: t.v, y: y.v }; var devs = [];
      while (peek() && peek().t !== '>') { var z = peek(); if (z.t === 'w' && z.v === 'contourpoint') { next(); next(); warnings.push('خط ' + z.line + ': contourpoint نادیده گرفته شد'); } else if (z.t === '<') devs.push(deviceEntry()); else next(); }
      if (devs[0]) a.dx = devs[0]; if (devs[1]) a.dy = devs[1];
    }
    else if (t.t === 'w' && t.v === 'NULL') a = null; else if (t.t === 'w' && anchorDefs[t.v] !== undefined) a = anchorDefs[t.v]; else err('anchor نامعتبر', t);
    expect('>'); return a;
  }
  function valueRecord() {
    var t = peek(); if (!t) err('مقدار انتظار می‌رفت');
    if (t.t === 'n') { next(); return { xa: t.v }; }
    expect('<'); var a = next(), v;
    if (a.t === 'w') { if (a.v === 'NULL') v = {}; else if (vrDefs[a.v]) v = vrDefs[a.v]; else err('valueRecord ناشناخته ' + a.v, a); }
    else if (a.t === 'n') { var b = next(), c = next(), d = next(); if (!b || !c || !d || b.t !== 'n' || c.t !== 'n' || d.t !== 'n') err('ValueRecord باید چهار عدد داشته باشد', b); v = { x: a.v, y: b.v, xa: c.v, ya: d.v }; }
    else err('ValueRecord نامعتبر', a);
    var keys = ['dxp', 'dyp', 'dxa', 'dya'], di = 0; v = Object.assign({}, v); while (peek() && peek().t === '<') { var dp = deviceEntry(); if (dp && di < 4) v[keys[di]] = dp; di++; }
    expect('>'); return v;
  }
  function skipAngle() { var d = 0; do { var t = next(); if (t.t === '<') d++; else if (t.t === '>') d--; } while (d > 0 && peek()); }
  function startsValue() { var t = peek(); return t && (t.t === 'n' || (t.t === '<' && !(peek(1) && peek(1).v === 'anchor'))); }
  function items(stopFn) { var r = []; while (peek() && !stopFn(peek())) r.push(glyphItem()); return r; }
  function statement(inFeature) {
    var t = peek();
    if (t.t === 'w' && t.v[0] === '@' && peek(1) && peek(1).t === '=') { var nm = next().v; next(); var it = glyphItem(); expect(';'); classes[nm] = it.set; return null; }
    if (t.t !== 'w') err('دستور نامعتبر «' + t.t + '»', t);
    var kw = t.v, line = t.line;
    switch (kw) {
      case 'languagesystem': { next(); var sc = next().v, lg = next().v; expect(';'); langs.push([sc, lg]); return null; }
      case 'include': next(); skipStmt(); warnings.push('خط ' + line + ': include پشتیبانی نمی‌شود'); return null;
      case 'anchorDef': { next(); var x = next(), y = next(); while (peek().t !== 'w') next(); var an = next().v; expect(';'); anchorDefs[an] = { x: x.v, y: y.v }; return null; }
      case 'valueRecordDef': { next(); var vr = valueRecord(), vn = next().v; expect(';'); vrDefs[vn] = vr; return null; }
      case 'markClass': {
        next(); var it2 = glyphItem(), a = anchor(), cn = next(); if (!cn || cn.v[0] !== '@') err('نام کلاس نشانه (@…) انتظار می‌رفت', cn); expect(';');
        var arr = markClasses[cn.v] = markClasses[cn.v] || []; it2.set.forEach(function (g) { arr.push({ g: g, a: a }); }); classes[cn.v] = classes[cn.v] || []; it2.set.forEach(function (g) { classes[cn.v].push(g); }); return null;
      }
      case 'feature': {
        next(); var tag = next().v;
        if (peek().t === ';') { next(); return { k: 'featureref', tag: tag, line: line }; }
        var ext = false; if (isW('useExtension')) { next(); ext = true; } expect('{'); var body = [];
        while (peek() && peek().t !== '}') { var s = statement(true); if (s) body.push(s); }
        expect('}'); var end = next(); if (!end || end.v !== tag) err('نام پایان feature باید «' + tag + '» باشد', end); expect(';'); return { k: 'feature', tag: tag, body: body, line: line };
      }
      case 'lookup': {
        next(); var ln = next().v;
        if (peek().t === ';') { next(); return { k: 'lookupref', name: ln, line: line }; }
        if (isW('useExtension')) next(); expect('{'); var lb = [];
        while (peek() && peek().t !== '}') { var s2 = statement(true); if (s2) lb.push(s2); }
        expect('}'); var e2 = next(); if (!e2 || e2.v !== ln) err('نام پایان lookup باید «' + ln + '» باشد', e2); expect(';'); return { k: 'lookup', name: ln, body: lb, line: line };
      }
      case 'table': {
        next(); var tn = next().v; expect('{'); var tb = [];
        while (peek() && peek().t !== '}') {
          var h = next(); if (h.t !== 'w') err('دستور جدول نامعتبر', h);
          if (h.v === 'GlyphClassDef' && tn === 'GDEF') { var parts = []; var cur = []; while (peek() && peek().t !== ';') { if (peek().t === ',') { next(); parts.push(cur); cur = []; } else cur = cur.concat(glyphItem().set); } parts.push(cur); expect(';'); tb.push({ k: 'gcd', parts: parts, line: h.line }); }
          else if (h.v === 'LigatureCaretByPos' && tn === 'GDEF') { var lg2 = glyphItem(), cs = []; while (peek().t === 'n') cs.push(next().v); expect(';'); tb.push({ k: 'caret', set: lg2.set, carets: cs, line: h.line }); }
          else { while (peek() && peek().t !== ';') next(); expect(';'); warnings.push('خط ' + h.line + ': «' + h.v + '» در table ' + tn + ' نادیده گرفته شد'); }
        }
        expect('}'); next(); expect(';'); return { k: 'table', name: tn, body: tb, line: line };
      }
      case 'featureNames': {
        next(); expect('{'); var nms = [];
        while (peek() && peek().t !== '}') { var nw = next(); if (nw.v !== 'name') err('«name» انتظار می‌رفت', nw); var nn = []; while (peek().t === 'n') nn.push(next().v); var str = next(); if (!str || str.t !== 's') err('رشتهٔ نام انتظار می‌رفت', str); expect(';'); nms.push({ pid: nn.length ? nn[0] : 3, eid: nn.length > 1 ? nn[1] : 1, lid: nn.length > 2 ? nn[2] : 0x409, str: str.v }); }
        expect('}'); if (peek() && peek().t === ';') next(); return { k: 'fnames', names: nms, line: line };
      }
      case 'parameters': { next(); var nums = []; while (peek() && peek().t !== ';') nums.push(next().v); expect(';'); return { k: 'sizeparams', nums: nums, line: line }; }
      case 'sizemenuname': { next(); var sp = []; while (peek().t === 'n') sp.push(next().v); var sn = next(); expect(';'); return { k: 'sizename', name: { pid: sp.length ? sp[0] : 3, eid: sp.length > 1 ? sp[1] : 1, lid: sp.length > 2 ? sp[2] : 0x409, str: sn.v }, line: line }; }
      case 'cvParameters': case 'size': skipStmt(); warnings.push('خط ' + line + ': «' + kw + '» نادیده گرفته شد'); return null;
    }
    if (!inFeature) err('دستور نامعتبر «' + kw + '»', t);
    if (kw === 'script') { next(); var st = next().v; expect(';'); return { k: 'script', tag: st, line: line }; }
    if (kw === 'language') { next(); var lt = next().v, inc = true, req = false; while (peek().t === 'w') { var o = next().v; if (o === 'exclude_dflt') inc = false; else if (o === 'required') req = true; } expect(';'); return { k: 'language', tag: lt, include: inc, required: req, line: line }; }
    if (kw === 'subtable') { next(); expect(';'); return { k: 'subtable', line: line }; }
    if (kw === 'lookupflag') {
      next(); var flag = 0, mat = null, ufs = null, first = true;
      while (peek() && peek().t !== ';') { var f = next();
        if (f.t === 'n') flag |= f.v; else if (f.v === 'RightToLeft') flag |= 1; else if (f.v === 'IgnoreBaseGlyphs') flag |= 2; else if (f.v === 'IgnoreLigatures') flag |= 4; else if (f.v === 'IgnoreMarks') flag |= 8;
        else if (f.v === 'MarkAttachmentType') mat = glyphItem().set; else if (f.v === 'UseMarkFilteringSet') ufs = glyphItem().set; else err('lookupflag نامعتبر «' + f.v + '»', f); }
      expect(';'); return { k: 'flag', flag: flag, mat: mat, ufs: ufs, line: line };
    }
    if (kw === 'ignore') {
      next(); var kind = next().v, rules = []; if (kind !== 'sub' && kind !== 'substitute' && kind !== 'pos' && kind !== 'position') err('«sub» یا «pos» بعد از ignore', t);
      for (;;) { rules.push(items(function (x) { return x.t === ';' || x.t === ','; })); if (peek().t === ',') { next(); continue; } break; } expect(';');
      return { k: 'ignore', pos: kind[0] === 'p', rules: rules, line: line };
    }
    if (kw === 'sub' || kw === 'substitute' || kw === 'rsub' || kw === 'reversesub') {
      next(); var lhs = items(function (x) { return x.t === ';' || (x.t === 'w' && (x.v === 'by' || x.v === 'from')); }), mode = peek().t === ';' ? null : next().v, rhs = [];
      if (mode) { while (peek() && peek().t !== ';') { if (isW('NULL')) { next(); continue; } rhs.push(glyphItem()); } } expect(';');
      return { k: kw[0] === 'r' ? 'rsub' : 'sub', mode: mode, lhs: lhs, rhs: rhs, line: line };
    }
    if (kw === 'pos' || kw === 'position' || kw === 'enum') {
      var isEnum = kw === 'enum'; next(); if (isEnum) { var pw = next(); if (pw.v !== 'pos' && pw.v !== 'position') err('«pos» بعد از enum', pw); }
      var sub = peek();
      if (sub.t === 'w' && sub.v === 'cursive') { next(); var cg = glyphItem(), en = anchor(), ex = anchor(); expect(';'); return { k: 'cursive', g: cg.set, en: en, ex: ex, line: line }; }
      if (sub.t === 'w' && (sub.v === 'base' || sub.v === 'mark' || sub.v === 'ligature')) {
        next(); var tg = glyphItem(), comps = [[]], cur2 = comps[0];
        while (peek() && peek().t !== ';') {
          if (isW('ligComponent')) { next(); cur2 = []; comps.push(cur2); continue; }
          var an2 = anchor(); var mk = next(); if (!mk || mk.v !== 'mark') err('«mark» انتظار می‌رفت', mk); var mc = next(); if (!mc || mc.v[0] !== '@') err('کلاس نشانه (@…) انتظار می‌رفت', mc); cur2.push({ a: an2, cls: mc.v });
        }
        expect(';'); if (sub.v === 'ligature') return { k: 'marklig', g: tg.set, comps: comps, line: line };
        return { k: sub.v === 'base' ? 'markbase' : 'markmark', g: tg.set, att: comps[0], line: line };
      }
      var its = [];
      while (peek() && peek().t !== ';') { var gi = glyphItem(); if (startsValue()) gi.vr = valueRecord(); its.push(gi); } expect(';');
      return { k: 'pos', items: its, isEnum: isEnum, line: line };
    }
    err('دستور پشتیبانی‌نشده «' + kw + '»', t);
  }
  while (p < tk.length) { var s = statement(false); if (s) top.push(s); }
  return { top: top, langs: langs, classes: classes, markClasses: markClasses };
}

/* ---------- include: فایل‌های مجازی با «### file: name» ---------- */
function splitSections(src) { var files = {}, main = [], cur = null; src.split(/\r?\n/).forEach(function (ln) { var m = /^###\s*file:\s*(.+?)\s*$/.exec(ln); if (m) { cur = m[1]; files[cur] = []; } else (cur ? files[cur] : main).push(ln); }); Object.keys(files).forEach(function (k) { files[k] = files[k].join('\n'); }); return { main: main.join('\n'), files: files }; }
function expandIncludes(src, files, depth) {
  if (depth > 8) throw new Error('include بیش از حد تودرتو است');
  return src.replace(/^[ \t]*include\s*\(\s*([^)]*?)\s*\)\s*;?/gm, function (m, name) { name = name.replace(/^["']|["']$/g, ''); var base = name.split('/').pop(), t = files[name] !== undefined ? files[name] : files[base]; if (t === undefined) throw new Error('فایل include «' + name + '» تعریف نشده (با «### file: ' + base + '» در همین متن بنویسید)'); return expandIncludes(t, files, depth + 1); });
}

/* ---------- کامپایل ---------- */
var TYPEKEY = { sub1: ['GSUB', 1], sub2: ['GSUB', 2], sub3: ['GSUB', 3], sub4: ['GSUB', 4], chain: ['GSUB', 6], rev: ['GSUB', 8], pos1: ['GPOS', 1], pos2: ['GPOS', 2], cur: ['GPOS', 3], mbase: ['GPOS', 4], mlig: ['GPOS', 5], mmark: ['GPOS', 6], pchain: ['GPOS', 8] };
function compile(font, L, src, opts) {
  opts = opts || {}; var res = { errors: [], warnings: [], stats: { gsub: 0, gpos: 0, features: 0, nested: 0, pairs: 0, classKern: 0, lookups: 0 } };
  var sec = splitSections(src); src = expandIncludes(sec.main, Object.assign({}, sec.files, opts.includes || {}), 0);
  var ast = parse(src, font, res.warnings), GS = L.GSUB, GP = L.GPOS; if (!GS || !GP) throw new Error('مدل layout آماده نیست');
  var byName = {}; font.glyphs.forEach(function (g, i) { byName[g.name] = i; });
  function id(nm, line) { if (byName[nm] === undefined) throw new Error('خط ' + line + ': گلیف «' + nm + '» در فونت نیست'); return byName[nm]; }
  function ids(set, line) { return set.map(function (n) { return id(n, line); }); }
  var gdef = null, gdefDirty = false;
  function G() { if (!gdef) gdef = FS.otl.parseGDEF(font.extra.GDEF) || { ver: 0x00010000, glyphClass: null, attach: null, lig: null, markClass: null, markSets: null, varStore: null }; return gdef; }
  var named = {}, markDefs = ast.markClasses;
  function model(tbl) { return tbl === 'GSUB' ? GS : GP; }
  /* حالت فعلی ساخت lookup */
  var ST = null; // { flag, mat, ufs, pending, out(list of {tbl, idx}) , kindKey }
  function newState(out) { return { flag: 0, mat: null, ufs: null, pending: null, out: out }; }
  function finalFlag(st) {
    var flag = st.flag, ms = null;
    if (st.mat) { var g = G(), cls = 1; if (g.markClass) Object.keys(g.markClass).forEach(function (k) { cls = Math.max(cls, g.markClass[k] + 1); }); g.markClass = g.markClass || {}; ids(st.mat, 0).forEach(function (x) { g.markClass[x] = cls; }); flag |= (cls << 8); gdefDirty = true; }
    if (st.ufs) { var g2 = G(); g2.markSets = g2.markSets || []; g2.markSets.push(ids(st.ufs, 0).sort(function (a, b) { return a - b; })); ms = g2.markSets.length - 1; flag |= 0x10; gdefDirty = true; }
    return { flag: flag, markSet: ms };
  }
  function finish() {
    var st = ST, pd = st.pending; if (!pd) return; st.pending = null;
    var tt = TYPEKEY[pd.key], tbl = tt[0], m = model(tbl), rules = pd.rules;
    if (pd.classSubs && pd.classSubs.length) rules.classKern = pd.classSubs.map(function (cs) { var c1n = cs.ln + 1, c2n = cs.rn + 1, vals = new Array(c1n * c2n).fill(0); Object.keys(cs.vals).forEach(function (k) { var q = k.split(':'); vals[q[0] * c2n + +q[1]] = cs.vals[k]; }); return { cov: Object.keys(cs.l).map(Number).sort(function (a, b) { return a - b; }), cd1: cs.l, cd2: cs.r, c1n: c1n, c2n: c2n, vals: vals }; });
    if (rules.classMap) rules.classCount = Object.keys(rules.classMap).length;
    var idx = FS.layout.addLookup(m, tt[1], rules), ff = finalFlag({ flag: pd.flag, mat: pd.mat, ufs: pd.ufs }), Lk = m.lookups[idx]; Lk.flag = ff.flag; Lk.markSet = ff.markSet;
    res.stats[tbl === 'GSUB' ? 'gsub' : 'gpos']++; res.stats.lookups++; st.out.push({ tbl: tbl, idx: idx });
  }
  function want(key, mk) { var st = ST; if (st.pending && (st.pending.key !== key || st.pending.flag !== st.flag || st.pending.mat !== st.mat || st.pending.ufs !== st.ufs || st.pending.breakNext)) finish(); if (!st.pending) st.pending = { key: key, flag: st.flag, mat: st.mat, ufs: st.ufs, rules: mk(), classSubs: null }; return st.pending; }
  function anonLookup(key, rules) { var tt = TYPEKEY[key], idx = FS.layout.addLookup(model(tt[0]), tt[1], rules); res.stats.nested++; return idx; }
  function resolveNamed(name, tbl, line) { var n = named[name]; if (!n) throw new Error('خط ' + line + ': lookup «' + name + '» تعریف نشده است'); if (n.tbl !== tbl) throw new Error('خط ' + line + ': lookup «' + name + '» از نوع ' + n.tbl + ' است'); return n.idx; }
  function combos(sets, line) { var c = [[]]; sets.forEach(function (st) { var nx = []; c.forEach(function (x) { st.forEach(function (g) { nx.push(x.concat([g])); }); }); c = nx; if (c.length > 20000) throw new Error('خط ' + line + ': ترکیب‌های بسیار زیاد'); }); return c; }
  function vIsXa(v) { return v && !v.x && !v.y && !v.ya && !v.dxp && !v.dyp && !v.dxa && !v.dya; }

  /* ---------- sub ---------- */
  function doSub(s) {
    var hasCtx = s.lhs.some(function (x) { return x.mark || x.lookups; }), line = s.line;
    if (hasCtx) return doChain(s.lhs, s, false);
    if (s.mode === 'from') { if (s.lhs.length !== 1) throw new Error('خط ' + line + ': «from» فقط یک گلیف ورودی می‌گیرد'); var r3 = want('sub3', function () { return { map: {} }; }).rules; var alts = s.rhs.reduce(function (a, x) { return a.concat(ids(x.set, line)); }, []); ids(s.lhs[0].set, line).forEach(function (g) { r3.map[g] = alts.slice(); }); return; }
    if (!s.mode) throw new Error('خط ' + line + ': «by» یا «from» انتظار می‌رفت');
    if (s.lhs.length === 1 && s.rhs.length === 1) { var src1 = ids(s.lhs[0].set, line), dst = ids(s.rhs[0].set, line), r1 = want('sub1', function () { return { map: {} }; }).rules; if (dst.length === 1) src1.forEach(function (g) { r1.map[g] = dst[0]; }); else if (dst.length === src1.length) src1.forEach(function (g, k) { r1.map[g] = dst[k]; }); else throw new Error('خط ' + line + ': اندازهٔ کلاس مبدأ و مقصد برابر نیست'); return; }
    if (s.lhs.length === 1 && s.rhs.length > 1) { var r2 = want('sub2', function () { return { map: {} }; }).rules, outs = s.rhs.map(function (x) { if (x.set.length !== 1) throw new Error('خط ' + line + ': خروجی چندگانه باید گلیف منفرد باشد'); return id(x.set[0], line); }); ids(s.lhs[0].set, line).forEach(function (g) { r2.map[g] = outs.slice(); }); return; }
    if (s.lhs.length >= 2 && s.rhs.length === 1) { var sets = s.lhs.map(function (x) { return ids(x.set, line); }), o2 = ids(s.rhs[0].set, line); if (o2.length !== 1) throw new Error('خط ' + line + ': خروجی لیگاچر باید یک گلیف باشد'); var r4 = want('sub4', function () { return { ligs: [] }; }).rules; combos(sets, line).forEach(function (c) { r4.ligs.push({ comps: c, out: o2[0] }); }); return; }
    throw new Error('خط ' + line + ': شکل sub پشتیبانی نمی‌شود');
  }
  /* قاعدهٔ زنجیره‌ای (GSUB 6 / GPOS 8) از آیتم‌های دارای نشانه */
  function doChain(its, s, isPos) {
    var line = s.line, key = isPos ? 'pchain' : 'chain', tbl = isPos ? 'GPOS' : 'GSUB';
    var first = its.findIndex(function (x) { return x.mark || x.lookups; }), last = its.length - 1 - its.slice().reverse().findIndex(function (x) { return x.mark || x.lookups; });
    if (first < 0) { first = 0; last = its.length - 1; }
    for (var q = first; q <= last; q++) if (!its[q].mark && !its[q].lookups && !isPos) throw new Error('خط ' + line + ': آیتم‌های نشانه‌دار باید پیوسته باشند');
    var back = its.slice(0, first).map(function (x) { return ids(x.set, line); }).reverse(), input = its.slice(first, last + 1).map(function (x) { return ids(x.set, line); }), ahead = its.slice(last + 1).map(function (x) { return ids(x.set, line); }), recs = [];
    var run = its.slice(first, last + 1);
    run.forEach(function (x, i) { (x.lookups || []).forEach(function (nm) { recs.push([i, resolveNamed(nm, tbl, line)]); }); });
    if (!isPos && s.k === 'sub' && s.mode === 'by' && !run.some(function (x) { return x.lookups; })) { // جایگزینی درون‌خطی
      var n = run.length, rhs = s.rhs;
      if (n === 1 && rhs.length === 1) { var o = ids(rhs[0].set, line), mp = {}; if (o.length === 1) input[0].forEach(function (g) { mp[g] = o[0]; }); else if (o.length === input[0].length) input[0].forEach(function (g, k) { mp[g] = o[k]; }); else throw new Error('خط ' + line + ': اندازهٔ کلاس‌ها برابر نیست'); recs.push([0, anonLookup('sub1', { map: mp })]); }
      else if (n === 1 && rhs.length > 1) { var o3 = rhs.map(function (x) { return id(x.set[0], line); }), m3 = {}; input[0].forEach(function (g) { m3[g] = o3.slice(); }); recs.push([0, anonLookup('sub2', { map: m3 })]); }
      else if (rhs.length === 1) { var o4 = id(rhs[0].set[0], line); recs.push([0, anonLookup('sub4', { ligs: combos(input, line).map(function (c) { return { comps: c, out: o4 }; }) })]); }
      else if (rhs.length === n) { input.forEach(function (set, si) { var outs = ids(rhs[si].set, line), mp2 = {}; if (outs.length === 1) set.forEach(function (g) { mp2[g] = outs[0]; }); else if (outs.length === set.length) set.forEach(function (g, k) { mp2[g] = outs[k]; }); else throw new Error('خط ' + line + ': اندازهٔ کلاس‌ها برابر نیست'); recs.push([si, anonLookup('sub1', { map: mp2 })]); }); }
      else throw new Error('خط ' + line + ': تعداد خروجی با ورودی نشان‌دار نمی‌خواند');
    }
    if (isPos) run.forEach(function (x, i) { if (x.vr) { var mp3 = {}; ids(x.set, line).forEach(function (g) { mp3[g] = x.vr; }); recs.push([i, anonLookup('pos1', { single: mp3 })]); } });
    want(key, function () { return { chain: [] }; }).rules.chain.push({ back: back, input: input, ahead: ahead, recs: recs });
  }
  function doRsub(s) {
    var line = s.line, mk = s.lhs.filter(function (x) { return x.mark; }); if (mk.length !== 1) throw new Error('خط ' + line + ': rsub دقیقاً یک گلیف نشان‌دار می‌خواهد');
    var fi = s.lhs.indexOf(mk[0]), back = s.lhs.slice(0, fi).map(function (x) { return ids(x.set, line); }).reverse(), ahead = s.lhs.slice(fi + 1).map(function (x) { return ids(x.set, line); }), cov = ids(mk[0].set, line), dst = s.rhs.length ? ids(s.rhs[0].set, line) : [];
    var subs = dst.length === 1 ? cov.map(function () { return dst[0]; }) : dst.length === cov.length ? dst : null; if (!subs) throw new Error('خط ' + line + ': اندازهٔ کلاس‌ها در rsub برابر نیست');
    want('rev', function () { return { rev: [] }; }).rules.rev.push({ cov: cov, subs: subs, back: back, ahead: ahead });
  }
  function doIgnore(s) {
    var tbl = s.pos ? 'pchain' : 'chain';
    s.rules.forEach(function (its) { var line = s.line; var first = its.findIndex(function (x) { return x.mark; }), last = its.length - 1 - its.slice().reverse().findIndex(function (x) { return x.mark; }); if (first < 0) throw new Error('خط ' + line + ': ignore به گلیف نشان‌دار (\') نیاز دارد');
      want(tbl, function () { return { chain: [] }; }).rules.chain.push({ back: its.slice(0, first).map(function (x) { return ids(x.set, line); }).reverse(), input: its.slice(first, last + 1).map(function (x) { return ids(x.set, line); }), ahead: its.slice(last + 1).map(function (x) { return ids(x.set, line); }), recs: [] }); });
  }
  /* ---------- pos ---------- */
  function doPos(s) {
    var its = s.items, line = s.line;
    if (its.some(function (x) { return x.mark || x.lookups; })) return doChain(its, s, true);
    if (its.length === 1 && its[0].vr) { var r = want('pos1', function () { return { single: {} }; }).rules; ids(its[0].set, line).forEach(function (g) { r.single[g] = its[0].vr; }); return; }
    if (its.length === 2) {
      var A = ids(its[0].set, line), B = ids(its[1].set, line), v1 = its[0].vr && its[1].vr ? its[0].vr : (its[1].vr || its[0].vr), v2 = its[0].vr && its[1].vr ? its[1].vr : null;
      if (!v1) throw new Error('خط ' + line + ': مقدار کرنینگ/جای‌گذاری انتظار می‌رفت');
      if (!s.isEnum && vIsXa(v1) && !v2 && A.length === 1 && B.length === 1 && ST.flag === 0 && !ST.mat && !ST.ufs && ST.legacyKern) { FS.layout.setKern(GP, A[0], B[0], v1.xa || 0); res.stats.pairs++; ST.usedOwn = true; return; }
      var pd = want('pos2', function () { return { vpairs: {} }; });
      if (!s.isEnum && vIsXa(v1) && !v2 && (A.length > 1 || B.length > 1)) { // کلاس‌ها: جدول فرمت ۲
        pd.classSubs = pd.classSubs || []; var lk = A.join(','), rk = B.join(','), sub = pd.classSubs.filter(function (cs) { return A.every(function (g) { return cs.l[g] === undefined || cs.lk[cs.l[g]] === lk; }) && B.every(function (g) { return cs.r[g] === undefined || cs.rk[cs.r[g]] === rk; }); })[0];
        if (!sub) { sub = { l: {}, r: {}, lk: {}, rk: {}, ln: 0, rn: 0, vals: {} }; pd.classSubs.push(sub); } var lc = null, rc = null;
        Object.keys(sub.lk).forEach(function (c) { if (sub.lk[c] === lk) lc = +c; }); Object.keys(sub.rk).forEach(function (c) { if (sub.rk[c] === rk) rc = +c; });
        if (lc === null) { lc = ++sub.ln; sub.lk[lc] = lk; A.forEach(function (g) { sub.l[g] = lc; }); } if (rc === null) { rc = ++sub.rn; sub.rk[rc] = rk; B.forEach(function (g) { sub.r[g] = rc; }); }
        sub.vals[lc + ':' + rc] = v1.xa || 0; res.stats.classKern++; return;
      }
      if (A.length * B.length > 60000) throw new Error('خط ' + line + ': جفت‌های بسیار زیاد');
      A.forEach(function (a) { B.forEach(function (b) { pd.rules.vpairs[a * 65536 + b] = [v1, v2]; }); }); res.stats.pairs += A.length * B.length; return;
    }
    throw new Error('خط ' + line + ': شکل pos پشتیبانی نمی‌شود');
  }
  function markCls(rules, name, line) {
    if (!markDefs[name]) throw new Error('خط ' + line + ': markClass ' + name + ' تعریف نشده است');
    rules.classMap = rules.classMap || {}; if (rules.classMap[name] === undefined) { var k = Object.keys(rules.classMap).length; rules.classMap[name] = k; markDefs[name].forEach(function (d) { if (d.a) rules.marks[id(d.g, line)] = { cls: k, x: d.a.x, y: d.a.y, dx: d.a.dx, dy: d.a.dy }; }); }
    return rules.classMap[name];
  }
  function doMarkBase(s, key) {
    var rules = want(key, function () { return { marks: {}, bases: {}, classMap: {} }; }).rules;
    s.att.forEach(function (at) { var ci = markCls(rules, at.cls, s.line); if (at.a) ids(s.g, s.line).forEach(function (g) { (rules.bases[g] = rules.bases[g] || {})[ci] = at.a; }); });
  }
  function doMarkLig(s) {
    var rules = want('mlig', function () { return { marks: {}, ligs: {}, classMap: {} }; }).rules, gl = ids(s.g, s.line);
    var comps = s.comps.map(function (cm) { var o = {}; cm.forEach(function (at) { var ci = markCls(rules, at.cls, s.line); if (at.a) o[ci] = at.a; }); return o; });
    gl.forEach(function (g) { rules.ligs[g] = comps; });
  }
  function doCursive(s) { var rules = want('cur', function () { return { cur: {} }; }).rules; ids(s.g, s.line).forEach(function (g) { rules.cur[g] = { en: s.en, ex: s.ex }; }); }

  function body(list, ctx) { // ctx: feature collector یا null
    list.forEach(function (s) {
      try {
        switch (s.k) {
          case 'flag': finish(); ST.flag = s.flag; ST.mat = s.mat; ST.ufs = s.ufs; break;
          case 'subtable': if (ST.pending) ST.pending.breakNext = true; finish(); break;
          case 'featureref': if (!ctx) throw new Error('خط ' + s.line + ': ارجاع ویژگی فقط داخل feature'); ctx.refs.push(s.tag); break;
          case 'fnames': if (!ctx) throw new Error('خط ' + s.line + ': featureNames فقط داخل feature'); ctx.names = (ctx.names || []).concat(s.names); break;
          case 'sizeparams': if (!ctx) throw new Error('خط ' + s.line + ': parameters فقط داخل feature size'); ctx.size = s.nums; break;
          case 'sizename': if (!ctx) throw new Error('خط ' + s.line + ': sizemenuname فقط داخل feature size'); ctx.sizeName = s.name; break;
          case 'script': case 'language': if (!ctx) throw new Error('خط ' + s.line + ': ' + s.k + ' فقط داخل feature'); finish(); ctx.target(s); break;
          case 'lookupref': { finish(); var n = named[s.name]; if (!n) throw new Error('خط ' + s.line + ': lookup «' + s.name + '» تعریف نشده است'); ST.out.push(n); break; }
          case 'lookup': defineLookup(s, ctx); break;
          case 'sub': doSub(s); break; case 'rsub': doRsub(s); break; case 'ignore': doIgnore(s); break;
          case 'pos': doPos(s); break; case 'cursive': doCursive(s); break;
          case 'markbase': doMarkBase(s, 'mbase'); break; case 'markmark': doMarkBase(s, 'mmark'); break; case 'marklig': doMarkLig(s); break;
        }
      } catch (e) { res.errors.push(e.message); }
    });
    finish();
  }
  function defineLookup(s, ctx) {
    finish(); var saved = ST, out = []; ST = newState(out); ST.legacyKern = false; body(s.body, null); ST = saved;
    if (out.length > 1) { res.errors.push('خط ' + s.line + ': lookup «' + s.name + '» باید یک نوع و یک lookupflag داشته باشد'); return; } if (!out.length) return;
    named[s.name] = out[0]; if (ctx) ST.out.push(out[0]);
  }
  /* ---------- اتصال به ویژگی‌ها ---------- */
  function attachLang(m, tag, lookups, script, lang) {
    var sc = FS.layout.ensureScript(m, script), ls;
    if (lang === 'dflt') { FS.layout.addFeature(m, tag, lookups, [script]); return; }
    var lt = (lang + '    ').slice(0, 4), rec = sc.langs.filter(function (x) { return x.tag === lt; })[0]; if (!rec) { rec = { tag: lt, ls: { req: 0xFFFF, feats: [] } }; sc.langs.push(rec); } ls = rec.ls;
    var pos = -1; ls.feats.forEach(function (x, i) { if (pos < 0 && m.features[x] && m.features[x].tag === tag && !m.features[x].deleted) pos = i; });
    if (pos >= 0) { var old = m.features[ls.feats[pos]]; m.features.push({ tag: tag, lookups: old.lookups.concat(lookups.filter(function (x) { return old.lookups.indexOf(x) < 0; })).sort(function (a, b) { return a - b; }), oldIdx: -1 }); ls.feats[pos] = m.features.length - 1; }
    else { m.features.push({ tag: tag, lookups: lookups.slice().sort(function (a, b) { return a - b; }), oldIdx: -1 }); ls.feats.push(m.features.length - 1); }
    m.dirty = true;
  }
  var langsystems = ast.langs.map(function (x) { return { s: x[0].toLowerCase() === 'dflt' ? 'DFLT' : x[0], l: x[1].toLowerCase() === 'dflt' ? 'dflt' : x[1] }; });
  function compileFeature(ft) {
    var out = [], saved = ST; ST = newState(out); ST.legacyKern = ft.body.length >= 0;
    var T = {}, curKey = null, gl = [];
    var ctx = { target: function (s) {
      if (s.k === 'script') { var key = s.tag + '|dflt'; if (!T[key]) T[key] = { s: s.tag, l: 'dflt', lookups: gl.slice(), done: false }; curKey = key; curScript = s.tag; }
      else { if (!curScript) throw new Error('خط ' + s.line + ': language بدون script قبلی'); var k2 = curScript + '|' + s.tag; if (!T[k2]) T[k2] = { s: curScript, l: s.tag, lookups: s.include && T[curScript + '|dflt'] ? T[curScript + '|dflt'].lookups.slice() : [], done: false }; curKey = k2; }
    } }, curScript = null, consumed = 0;
    ctx.refs = []; ctx.names = null; ctx.size = null; ctx.sizeName = null;
    // lookupهای ساخته‌شده هنگام ساخت در out انباشته می‌شوند؛ آن‌ها را بر اساس هدف جاری تقسیم می‌کنیم
    var origFinish = finish; var mapped = [];
    ST.out = { push: function (x) { mapped.push(x); if (curKey) T[curKey].lookups.push(x); else gl.push(x); } };
    body(ft.body, ctx);
    if (ft.tag === 'aalt' && ctx.refs.length) { /* aalt خودکار: همهٔ جایگزین‌های ویژگی‌های ارجاعی */
      var amap = {}; ctx.refs.forEach(function (rt) { GS.features.forEach(function (f) { if (f.deleted || f.tag !== rt) return; f.lookups.forEach(function (li) { var Lk = GS.lookups[li]; if (!Lk || !Lk.rules || !Lk.rules.map) return; Object.keys(Lk.rules.map).forEach(function (g) { var v = Lk.rules.map[g], list = Array.isArray(v) ? v : [v]; amap[g] = amap[g] || []; list.forEach(function (x) { if (x !== +g && amap[g].indexOf(x) < 0) amap[g].push(x); }); }); }); }); });
      if (Object.keys(amap).length) { var ai = FS.layout.addLookup(GS, 3, { map: amap }); res.stats.gsub++; res.stats.lookups++; mapped.push({ tbl: 'GSUB', idx: ai }); (curKey ? T[curKey].lookups : gl).push({ tbl: 'GSUB', idx: ai }); }
      else res.warnings.push('خط ' + ft.line + ': aalt هیچ جایگزینی پیدا نکرد (ویژگی‌های ارجاعی باید پیش از aalt تعریف شده باشند)');
    }
    ST.out = out; var ownUsed = ST.usedOwn; ST = saved;
    function attachList(list, script, lang) { var gs = list.filter(function (x) { return x.tbl === 'GSUB'; }).map(function (x) { return x.idx; }), gp = list.filter(function (x) { return x.tbl === 'GPOS'; }).map(function (x) { return x.idx; }); if (ownUsed && GP.ownIdx >= 0 && gp.indexOf(GP.ownIdx) < 0) gp.push(GP.ownIdx); if (gs.length) { attachLang(GS, ft.tag, gs, script, lang); } if (gp.length) { attachLang(GP, ft.tag, gp, script, lang); } return gs.length || gp.length; }
    var keys = Object.keys(T), any = false;
    if (!keys.length) {
      var list = gl; var gs2 = list.filter(function (x) { return x.tbl === 'GSUB'; }).map(function (x) { return x.idx; }), gp2 = list.filter(function (x) { return x.tbl === 'GPOS'; }).map(function (x) { return x.idx; });
      if (ownUsed && GP.ownIdx >= 0 && gp2.indexOf(GP.ownIdx) < 0) gp2.push(GP.ownIdx);
      var scripts = langsystems.length ? langsystems.map(function (x) { return x.s; }).filter(function (x, i, a) { return a.indexOf(x) === i; }) : null;
      if (gs2.length) { FS.layout.addFeature(GS, ft.tag, gs2, scripts); any = true; } if (gp2.length) { FS.layout.addFeature(GP, ft.tag, gp2, scripts); any = true; }
    } else {
      keys.forEach(function (k) { var t = T[k]; if (attachList(t.lookups, t.s, t.l)) any = true; });
      var covered = {}; keys.forEach(function (k) { covered[T[k].s] = 1; }); var rest = (langsystems.length ? langsystems : [{ s: 'DFLT', l: 'dflt' }]).filter(function (x) { return !covered[x.s]; }); rest.forEach(function (x) { if (attachList(gl, x.s, x.l)) any = true; });
    }
    function nextNid() { var mx = 255; font.names.forEach(function (n) { if (n.nid > mx) mx = n.nid; }); return mx + 1; }
    if (ctx.names && ctx.names.length) {
      var nid = nextNid(); ctx.names.forEach(function (r) { font.names.push({ pid: r.pid === 1 ? 3 : r.pid, eid: r.pid === 1 ? 1 : r.eid, lid: r.pid === 1 ? 0x409 : r.lid, nid: nid, str: r.str }); });
      [GS, GP].forEach(function (m) { var mine = mapped.filter(function (x) { return model(x.tbl) === m; }).map(function (x) { return x.idx; }); m.features.forEach(function (f) { if (!f.deleted && f.tag === ft.tag && f.lookups.some(function (l) { return mine.indexOf(l) >= 0; })) { f.pbytes = new Uint8Array([0, 0, nid >> 8, nid & 255]); m.dirty = true; } }); });
    }
    if (ft.tag === 'size' && ctx.size) {
      var nums = ctx.size, snid = 0; if (ctx.sizeName) { snid = nextNid(); font.names.push({ pid: 3, eid: 1, lid: 0x409, nid: snid, str: ctx.sizeName.str }); }
      var pb = []; [Math.round(nums[0] * 10), nums[1] || 0, snid, Math.round((nums[2] || 0) * 10), Math.round((nums[3] || 0) * 10)].forEach(function (v) { pb.push((v >> 8) & 255, v & 255); });
      (langsystems.length ? langsystems.map(function (x) { return x.s; }).filter(function (x, i, a) { return a.indexOf(x) === i; }) : ['DFLT']).forEach(function (sc) { var scr = FS.layout.ensureScript(GP, sc); GP.features.push({ tag: 'size', lookups: [], oldIdx: -1, pbytes: new Uint8Array(pb) }); (scr.def || (scr.def = { req: 0xFFFF, feats: [] })).feats.push(GP.features.length - 1); }); GP.dirty = true; any = true;
    }
    if (any) res.stats.features++;
  }
  /* ---------- اجرای بالادست ---------- */
  ST = newState([]); ST.legacyKern = false;
  var deferred = [];
  ast.top.forEach(function (s) {
    if (s.k === 'feature' && s.tag === 'aalt') { deferred.push(s); return; }
    try {
      if (s.k === 'lookup') { defineLookup(s, null); }
      else if (s.k === 'feature') compileFeature(s);
      else if (s.k === 'table') {
        if (s.name === 'GDEF') s.body.forEach(function (b) {
          try {
            if (b.k === 'gcd') { var g = G(), map = {}; [1, 2, 3, 4].forEach(function (c, i) { (b.parts[i] || []).forEach(function (n) { map[id(n, b.line)] = c; }); }); g.glyphClass = map; gdefDirty = true; }
            else if (b.k === 'caret') { var g3 = G(); g3.lig = g3.lig || { cov: [], lg: [] }; ids(b.set, b.line).forEach(function (gi) { var at = g3.lig.cov.indexOf(gi); var carets = b.carets.map(function (v) { return { f: 1, v: v }; }); if (at >= 0) g3.lig.lg[at] = carets; else { g3.lig.cov.push(gi); g3.lig.lg.push(carets); } }); var ord = g3.lig.cov.map(function (x, i) { return i; }).sort(function (a, b2) { return g3.lig.cov[a] - g3.lig.cov[b2]; }); g3.lig = { cov: ord.map(function (i) { return g3.lig.cov[i]; }), lg: ord.map(function (i) { return g3.lig.lg[i]; }) }; gdefDirty = true; }
          } catch (e) { res.errors.push(e.message); }
        }); else res.warnings.push('خط ' + s.line + ': table ' + s.name + ' پشتیبانی نمی‌شود');
      }
    } catch (e) { res.errors.push(e.message); }
  });
  deferred.forEach(function (s) { try { compileFeature(s); } catch (e) { res.errors.push(e.message); } });
  if (gdefDirty && !res.errors.length) font.extra.GDEF = FS.otl.serializeGDEF(gdef);
  return res;
}

/* ---------- Decompile: هر نوع lookup ← متن FEA (از روی جدول‌های باینری) ---------- */
function describe3(font, L) {
  var out = [], warn = [];
  function gn(g) { var x = font.glyphs[g]; return x ? x.name : 'glyph' + g; }
  function set(a) { return a.length === 1 ? gn(a[0]) : '[' + a.map(gn).join(' ') + ']'; }
  function vr(v) { if (!v) return null; var k = [v.x || 0, v.y || 0, v.xa || 0, v.ya || 0]; if (!k[0] && !k[1] && !k[3]) return String(k[2]); return '<' + k.join(' ') + '>'; }
  function anc(a) { return a ? '<anchor ' + (a.x || 0) + ' ' + (a.y || 0) + '>' : '<anchor NULL>'; }
  var classNo = 0;
  function classOf(name, glyphs) { out.push('@' + name + ' = [' + glyphs.map(gn).join(' ') + '];'); return '@' + name; }
  function classes(cd, allGlyphs, prefix) { var by = {}; Object.keys(cd).forEach(function (g) { (by[cd[g]] = by[cd[g]] || []).push(+g); }); return by; }
  ['GSUB', 'GPOS'].forEach(function (kind) {
    var bytes = font.extra && font.extra[kind]; if (!bytes) return; var m = FS.otl.parse(bytes, kind), names = {};
    // ترتیب: lookupهای ارجاع‌شده پیش از ارجاع‌دهنده
    var order = [], seen = {};
    function visit(i) { if (seen[i]) return; seen[i] = 1; var Lk = m.lookups[i]; if (!Lk) return; (FS.otl.nestedLookups ? FS.otl.nestedLookups(Lk) : []).forEach(visit); order.push(i); }
    m.lookups.forEach(function (_, i) { visit(i); });
    order.forEach(function (i) {
      var Lk = m.lookups[i], name = 'L_' + kind + '_' + i; names[i] = name; var body = [], t = Lk.type;
      var fl = Lk.flag, ms = null; if (fl & 0x10 && Lk.markSet != null) { var gd = FS.otl.parseGDEF(font.extra.GDEF); if (gd && gd.markSets && gd.markSets[Lk.markSet]) ms = classOf('MS_' + kind + '_' + i, gd.markSets[Lk.markSet]); }
      body.push('  lookupflag ' + ((fl & 0xF) || (ms ? '' : 0)) + (ms ? (fl & 0xF ? ' ' : '') + 'UseMarkFilteringSet ' + ms : '') + ((fl & 0xFF00) ? ' ' + (fl & 0xFF00) : '') + ';');
      function ctxRule(Sx, c, chain) {
        function mk(arr, idxStart, recs) { return arr.map(function (g, j) { var r = recs.filter(function (q) { return q[0] === j; }).map(function (q) { return ' lookup ' + (names[q[1]] || ('L_' + kind + '_' + q[1])); }).join(''); return set(Array.isArray(g) ? g : [g]) + "'" + r; }); }
        var recs = c.recs || [], back = (c.back || []).slice().reverse().map(function (g) { return set(Array.isArray(g) ? g : [g]); }), ahead = (c.ahead || []).map(function (g) { return set(Array.isArray(g) ? g : [g]); });
        var inp = c.input.map(function (g, j) { var r = recs.filter(function (q) { return q[0] === j; }).map(function (q) { return ' lookup ' + (names[q[1]] || ('L_' + kind + '_' + q[1])); }).join(''); return set(Array.isArray(g) ? g : [g]) + "'" + r; });
        var line = back.concat(inp, ahead).join(' ');
        return recs.length ? (kind === 'GSUB' ? '  sub ' : '  pos ') + line + ';' : '  ignore ' + (kind === 'GSUB' ? 'sub ' : 'pos ') + line + ';';
      }
      Lk.subs.forEach(function (S, si) {
        try {
          if (kind === 'GSUB') {
            if (t === 1) Object.keys(S.map).forEach(function (g) { body.push('  sub ' + gn(+g) + ' by ' + gn(S.map[g]) + ';'); });
            else if (t === 2) Object.keys(S.map).forEach(function (g) { body.push('  sub ' + gn(+g) + ' by ' + S.map[g].map(gn).join(' ') + ';'); });
            else if (t === 3) Object.keys(S.map).forEach(function (g) { body.push('  sub ' + gn(+g) + ' from [' + S.map[g].map(gn).join(' ') + '];'); });
            else if (t === 4) Object.keys(S.ligs).forEach(function (g) { S.ligs[g].forEach(function (lg) { body.push('  sub ' + gn(+g) + ' ' + lg.comps.map(gn).join(' ') + ' by ' + gn(lg.out) + ';'); }); });
            else if (t === 8) body.push('  rsub ' + S.backC.slice().reverse().map(function (c) { return set(c); }).concat([set(S.cov) + "'"], S.aheadC.map(function (c) { return set(c); })).join(' ') + ' by ' + set(S.subs) + ';');
            else if (t === 5 || t === 6) ctxSub(S, body, ctxRule, t === 6);
          } else {
            if (t === 1) { if (S.fmt === 1) body.push('  pos ' + set(S.cov) + ' ' + (vr(S.val) || 0) + ';'); else S.cov.forEach(function (g, k) { body.push('  pos ' + gn(g) + ' ' + (vr(S.vals[k]) || 0) + ';'); }); }
            else if (t === 2) {
              if (S.fmt === 1) S.cov.forEach(function (g, k) { (S.sets[k] || []).forEach(function (p) { var v1 = vr(p.v1), v2 = vr(p.v2); if (v2) body.push('  pos ' + gn(g) + ' ' + (v1 || '<0 0 0 0>') + ' ' + gn(p.g) + ' ' + v2 + ';'); else if (v1) body.push('  pos ' + gn(g) + ' ' + gn(p.g) + ' ' + v1 + ';'); }); });
              else {
                var c1 = classes(S.cd1), c2 = classes(S.cd2), nm1 = {}, nm2 = {};
                Object.keys(c1).forEach(function (k) { if (+k > 0 || true) nm1[k] = classOf('K1_' + i + '_' + si + '_' + k, c1[k].filter(function (g) { return S.cov.indexOf(g) >= 0; }).concat(+k === 0 ? S.cov.filter(function (g) { return S.cd1[g] === undefined; }) : [])); });
                S.cov.filter(function (g) { return S.cd1[g] === undefined; }).length && (nm1[0] = nm1[0] || classOf('K1_' + i + '_' + si + '_0', S.cov.filter(function (g) { return S.cd1[g] === undefined; })));
                Object.keys(c2).forEach(function (k) { if (+k > 0) nm2[k] = classOf('K2_' + i + '_' + si + '_' + k, c2[k]); });
                Object.keys(S.m).forEach(function (a) { Object.keys(S.m[a]).forEach(function (b) { var e = S.m[a][b]; if (!e || (+b === 0) || !nm1[a] || !nm2[b]) { if (e && (vr(e.v1) && vr(e.v1) !== '0')) warn.push('class pair ' + a + '/' + b + ' (کلاس 0) در lookup ' + i + ' حذف شد'); return; } var v1 = vr(e.v1), v2 = vr(e.v2); if (!v1 && !v2) return; if (v2) body.push('  pos ' + nm1[a] + ' ' + (v1 || '<0 0 0 0>') + ' ' + nm2[b] + ' ' + v2 + ';'); else if (v1 !== '0') body.push('  pos ' + nm1[a] + ' ' + nm2[b] + ' ' + v1 + ';'); }); });
              }
            }
            else if (t === 3) S.cov.forEach(function (g, k) { var e = S.e[k] || {}; body.push('  pos cursive ' + gn(g) + ' ' + anc(e.en) + ' ' + anc(e.ex) + ';'); });
            else if (t === 4 || t === 6) {
              var mcn = {}, groups = {};
              S.c1.forEach(function (g, k) { var mk = S.marks[k]; if (!mk || !mk.a) return; var key = mk.cls + '|' + mk.a.x + '|' + mk.a.y; (groups[key] = groups[key] || { cls: mk.cls, a: mk.a, g: [] }).g.push(g); });
              Object.keys(groups).forEach(function (key) { var gr = groups[key], nm = 'MC_' + i + '_' + si + '_' + gr.cls; if (!mcn[gr.cls]) mcn[gr.cls] = nm; out.push('markClass [' + gr.g.map(gn).join(' ') + '] ' + anc(gr.a) + ' @' + nm + ';'); });
              S.c2.forEach(function (g, bi) { var parts = []; Object.keys(S.bases[bi] || {}).forEach(function (c) { if (S.bases[bi][c] && mcn[c]) parts.push(anc(S.bases[bi][c]) + ' mark @' + mcn[c]); }); if (parts.length) body.push('  pos ' + (t === 4 ? 'base ' : 'mark ') + gn(g) + ' ' + parts.join(' ') + ';'); });
            }
            else if (t === 5) {
              var mcl = {}, grp2 = {};
              S.c1.forEach(function (g, k) { var mk = S.marks[k]; if (!mk || !mk.a) return; var key = mk.cls + '|' + mk.a.x + '|' + mk.a.y; (grp2[key] = grp2[key] || { cls: mk.cls, a: mk.a, g: [] }).g.push(g); });
              Object.keys(grp2).forEach(function (key) { var gr = grp2[key], nm = 'MC_' + i + '_' + si + '_' + gr.cls; mcl[gr.cls] = nm; out.push('markClass [' + gr.g.map(gn).join(' ') + '] ' + anc(gr.a) + ' @' + nm + ';'); });
              S.c2.forEach(function (g, li) { var comps = (S.ligs[li] || []).map(function (cm) { var ps = []; Object.keys(cm || {}).forEach(function (c) { if (cm[c] && mcl[c]) ps.push(anc(cm[c]) + ' mark @' + mcl[c]); }); return ps.join(' '); }); body.push('  pos ligature ' + gn(g) + ' ' + comps.join(' ligComponent ') + ';'); });
            }
            else if (t === 7 || t === 8) ctxSub(S, body, ctxRule, true);
          }
        } catch (e) { body.push('  # ' + e.message); }
      });
      if (body.length < 2) body.push('  # (خالی یا پشتیبانی‌نشده: نوع ' + t + ')');
      out.push('lookup ' + name + ' {'); out = out.concat(body); out.push('} ' + name + ';');
    });
    // ویژگی‌ها: برای هر (script, lang) فهرست lookup
    var byFeat = {};
    function addTo(fi, sc, lg, req) { var f = m.features[fi]; if (!f || !f.lookups.length) return; (byFeat[f.tag] = byFeat[f.tag] || {}); var key = sc + '|' + lg; (byFeat[f.tag][key] = byFeat[f.tag][key] || []); f.lookups.forEach(function (l) { if (byFeat[f.tag][key].indexOf(l) < 0) byFeat[f.tag][key].push(l); }); }
    m.scripts.forEach(function (sc) { if (sc.def) sc.def.feats.forEach(function (fi) { addTo(fi, sc.tag, 'dflt'); }); sc.langs.forEach(function (lg) { lg.ls.feats.forEach(function (fi) { addTo(fi, sc.tag, lg.tag); }); }); });
    var langs = []; m.scripts.forEach(function (sc) { langs.push('languagesystem ' + sc.tag + ' dflt;'); sc.langs.forEach(function (lg) { langs.push('languagesystem ' + sc.tag + ' ' + lg.tag.trim() + ';'); }); });
    out.unshift.apply(out, ['# ' + kind + ' (decompile خودکار)'].concat(langs.filter(function (x, i, a) { return a.indexOf(x) === i && !(kind === 'GPOS' && false); })));
    Object.keys(byFeat).sort().forEach(function (tag) {
      var keys = Object.keys(byFeat[tag]), sameAll = keys.length > 1 && keys.every(function (k) { return JSON.stringify(byFeat[tag][k]) === JSON.stringify(byFeat[tag][keys[0]]); });
      out.push('feature ' + tag + ' {');
      var allDflt = keys.length === m.scripts.length && keys.every(function (k) { return /\|dflt$/.test(k); });
      if ((sameAll || keys.length === 1) && allDflt) byFeat[tag][keys[0]].forEach(function (l) { out.push('  lookup ' + names[l] + ';'); });
      else keys.forEach(function (k) { var q = k.split('|'); out.push('  script ' + q[0] + ';'); out.push('  language ' + (q[1] === 'dflt' ? 'dflt' : q[1].trim()) + (q[1] === 'dflt' ? '' : ' exclude_dflt') + ';'); byFeat[tag][k].forEach(function (l) { out.push('  lookup ' + names[l] + ';'); }); });
      out.push('} ' + tag + ';');
    });
  });
  function ctxSub(S, body, ctxRule, chain) {
    if (S.kind === 1) { S.cov.forEach(function (g, k) { (S.sets[k] || []).forEach(function (r) { body.push(ctxRule(S, { input: [[g]].concat((r.input || []).map(function (x) { return [x]; })), back: (r.back || []).map(function (x) { return [x]; }), ahead: (r.ahead || []).map(function (x) { return [x]; }), recs: r.recs || [] }, chain)); }); }); }
    else if (S.kind === 3) body.push(ctxRule(S, { input: S.inputC, back: S.backC || [], ahead: S.aheadC || [], recs: S.recs || [] }, chain));
    else if (S.kind === 2) {
      var ci = classes(S.cdI), cb = S.cdB ? classes(S.cdB) : {}, ca = S.cdA ? classes(S.cdA) : {};
      function cls(map, k) { return map[k] ? map[k] : null; }
      S.cov.forEach(function (g0) { var k0 = S.cdI[g0] || 0; (S.sets[k0] || []).forEach(function (r) {
        var firstSet = (ci[k0] || [g0]).filter(function (x) { return S.cov.indexOf(x) >= 0; });
        var inp = [firstSet].concat((r.input || []).map(function (c) { return ci[c] || []; })), bk = (r.back || []).map(function (c) { return cb[c] || []; }), ah = (r.ahead || []).map(function (c) { return ca[c] || []; });
        if (inp.some(function (x) { return !x.length; }) || bk.some(function (x) { return !x.length; }) || ah.some(function (x) { return !x.length; })) { warn.push('قاعدهٔ کلاس‌دار با کلاس 0 حذف شد'); return; }
        var key = JSON.stringify([k0, r]); if (ctxSub._seen && ctxSub._seen[key]) return; (ctxSub._seen = ctxSub._seen || {})[key] = 1;
        body.push(ctxRule(S, { input: inp, back: bk, ahead: ah, recs: r.recs || [] }, chain)); }); });
    }
  }
  try { /* کلاس‌های GDEF */
    var gd = font.extra && font.extra.GDEF ? FS.otl.parseGDEF(font.extra.GDEF) : null;
    if (gd && gd.glyphClass) { var cl = [[], [], [], []]; Object.keys(gd.glyphClass).forEach(function (g) { var c = gd.glyphClass[g]; if (c >= 1 && c <= 4) cl[c - 1].push(+g); });
      out.push('table GDEF {'); out.push('  GlyphClassDef ' + cl.map(function (a) { return a.length ? '[' + a.map(gn).join(' ') + ']' : ''; }).join(', ') + ';'); out.push('} GDEF;'); }
  } catch (e) { warn.push('GDEF: ' + e.message); }
  if (warn.length) out.push('# هشدارها: ' + warn.filter(function (x, i, a) { return a.indexOf(x) === i; }).join(' | '));
  return out.join('\n');
}

var old = FS.fea.compile; FS.fea.compile2 = old; FS.fea.describe2 = FS.fea.describe; FS.fea.describe3 = describe3; FS.fea.compile = compile; FS.fea.parse3 = parse; FS.fea.tokenize3 = tokenize;
if (typeof module !== 'undefined') module.exports = FS;
})(typeof window !== 'undefined' ? window : globalThis);
