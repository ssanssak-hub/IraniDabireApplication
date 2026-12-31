/* OpenType Feature Builder + Persian/Arabic Glyph Construction Engine — نسخهٔ 2.0.0
   FEA (زیرمجموعه): @class، languagesystem، feature … { sub … by …; sub … from […]; pos A B v; sub a b' c by d; } tag; */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};

/* ---------- توکن‌ساز ---------- */
function tokenize(src) {
  var out = [], i = 0, n = src.length, line = 1;
  while (i < n) {
    var c = src[i];
    if (c === '\n') { line++; i++; continue; } if (/\s/.test(c)) { i++; continue; }
    if (c === '#') { while (i < n && src[i] !== '\n') i++; continue; }
    if ('{}[];=<>\''.indexOf(c) >= 0) { out.push({ t: c, line: line }); i++; continue; }
    var m = /^[@A-Za-z0-9_.\-+*|~!$%^&:\\/]+/.exec(src.slice(i, i + 200));
    if (!m) throw new Error('خط ' + line + ': نویسهٔ نامعتبر «' + c + '»');
    out.push({ t: 'w', v: m[0], line: line }); i += m[0].length;
  }
  return out;
}

/* ---------- تجزیه ---------- */
function parse(src) {
  var tk = tokenize(src), p = 0, classes = {}, features = [], langs = [], warnings = [];
  function peek() { return tk[p]; }
  function next() { return tk[p++]; }
  function err(msg, t) { throw new Error('خط ' + ((t || peek() || tk[tk.length - 1] || { line: 0 }).line) + ': ' + msg); }
  function expect(t) { var x = next(); if (!x || x.t !== t) err('«' + t + '» انتظار می‌رفت', x); return x; }
  function glyphItem() {
    var x = next(); if (!x) err('پایان ناگهانی');
    var item;
    if (x.t === '[') { var names = []; while (peek() && peek().t !== ']') { var w = next(); if (w.t !== 'w') err('نام گلیف انتظار می‌رفت', w); names.push(w.v); } expect(']'); item = { set: names.reduce(function (s, nm) { return s.concat(nm[0] === '@' ? (classes[nm] || err('کلاس ناشناخته ' + nm, w)) : [nm]); }, []) }; }
    else if (x.t === 'w') { if (x.v[0] === '@') { if (!classes[x.v]) err('کلاس ناشناخته ' + x.v, x); item = { set: classes[x.v].slice(), cls: x.v }; } else item = { set: [x.v], single: true }; }
    else err('نام گلیف یا کلاس انتظار می‌رفت', x);
    if (peek() && peek().t === '\'') { next(); item.mark = true; }
    return item;
  }
  function statement(inFeature) {
    var t = peek();
    if (t.t === 'w' && t.v[0] === '@' && tk[p + 1] && tk[p + 1].t === '=') { var nm = next().v; next(); var it = glyphItem(); expect(';'); classes[nm] = it.set; return null; }
    if (t.t === 'w' && t.v === 'languagesystem') { next(); var sc = next().v, lg = next().v; expect(';'); langs.push([sc, lg]); return null; }
    if (t.t === 'w' && t.v === 'feature') {
      next(); var tag = next().v; expect('{'); var body = [];
      while (peek() && peek().t !== '}') { var s = statement(true); if (s) body.push(s); }
      expect('}'); var end = next(); if (!end || end.v !== tag) err('نام پایان feature باید «' + tag + '» باشد', end); expect(';'); features.push({ tag: tag, body: body }); return null;
    }
    if (!inFeature) err('دستور نامعتبر «' + (t.v || t.t) + '»', t);
    if (t.t === 'w' && (t.v === 'script' || t.v === 'language' || t.v === 'lookupflag' || t.v === 'subtable')) { next(); while (peek() && peek().t !== ';') next(); expect(';'); warnings.push('خط ' + t.line + ': «' + t.v + '» نادیده گرفته شد'); return null; }
    if (t.t === 'w' && t.v === 'sub') {
      next(); var lhs = [], line = t.line;
      while (peek() && !(peek().t === 'w' && (peek().v === 'by' || peek().v === 'from')) && peek().t !== ';') lhs.push(glyphItem());
      var kw = next(); if (!kw || kw.t !== 'w') err('«by» یا «from» انتظار می‌رفت', kw);
      var rhs = []; while (peek() && peek().t !== ';') rhs.push(glyphItem()); expect(';');
      return { k: 'sub', mode: kw.v, lhs: lhs, rhs: rhs, line: line };
    }
    if (t.t === 'w' && t.v === 'pos') {
      next(); var a = glyphItem(), b = glyphItem(), val = [], line2 = t.line;
      if (peek() && peek().t === '<') { next(); while (peek() && peek().t !== '>') val.push(parseFloat(next().v)); expect('>'); } else { var vt = next(); val.push(parseFloat((vt || {}).v)); }
      expect(';'); var v = val.length === 1 ? val[0] : val.length >= 3 ? val[2] : NaN; if (isNaN(v)) err('مقدار کرنینگ نامعتبر', t);
      return { k: 'pos', a: a, b: b, v: v, line: line2 };
    }
    err('دستور پشتیبانی‌نشده «' + (t.v || t.t) + '» (فقط sub/pos/@class/languagesystem)', t);
  }
  while (p < tk.length) statement(false);
  return { features: features, langs: langs, warnings: warnings, classes: classes };
}

/* ---------- کامپایل به مدل layout ---------- */
function compile(font, L, src, opts) {
  opts = opts || {}; var ast = parse(src), res = { errors: [], warnings: ast.warnings.slice(), stats: { gsub: 0, gpos: 0, features: 0, nested: 0, pairs: 0, classKern: 0 } };
  var byName = {}; font.glyphs.forEach(function (g, i) { byName[g.name] = i; });
  function id(nm, line) { if (byName[nm] === undefined) throw new Error('خط ' + line + ': گلیف «' + nm + '» در فونت نیست'); return byName[nm]; }
  function ids(item, line) { return item.set.map(function (n) { return id(n, line); }); }
  var scripts = ast.langs.length ? ast.langs.map(function (x) { return x[0].toLowerCase() === 'dflt' ? 'DFLT' : x[0]; }).filter(function (x, i, a) { return a.indexOf(x) === i; }) : (opts.scripts || null);
  var GS = L.GSUB, GP = L.GPOS;
  if (!GS || !GP) throw new Error('مدل layout آماده نیست');
  ast.features.forEach(function (ft) {
    var cur = null, gsubLookups = [], gposLookups = [], classSubs = null, classState = null;
    function flush() { if (cur) { var idx = FS.layout.addLookup(GS, cur.type, cur.rules); gsubLookups.push(idx); res.stats.gsub++; cur = null; } }
    function want(type, mk) { if (!cur || cur.type !== type) { flush(); cur = { type: type, rules: mk() }; } return cur.rules; }
    ft.body.forEach(function (s) {
      try {
        if (s.k === 'sub') {
          var hasMark = s.lhs.some(function (x) { return x.mark; });
          if (hasMark && s.mode === 'by') { /* contextual chaining */
            var first = s.lhs.findIndex(function (x) { return x.mark; }), last = s.lhs.length - 1 - s.lhs.slice().reverse().findIndex(function (x) { return x.mark; });
            for (var q = first; q <= last; q++) if (!s.lhs[q].mark) throw new Error('خط ' + s.line + ': نشانه‌گذاری ورودی باید پیوسته باشد');
            var back = s.lhs.slice(0, first).map(function (x) { return ids(x, s.line); }).reverse(), input = s.lhs.slice(first, last + 1).map(function (x) { return ids(x, s.line); }), ahead = s.lhs.slice(last + 1).map(function (x) { return ids(x, s.line); });
            if (s.rhs.length !== input.length) throw new Error('خط ' + s.line + ': تعداد خروجی (' + s.rhs.length + ') با ورودی نشانه‌دار (' + input.length + ') برابر نیست');
            flush(); var recs = [];
            input.forEach(function (set, si) { var outs = ids(s.rhs[si], s.line), map = {}; if (outs.length === 1) set.forEach(function (g) { map[g] = outs[0]; }); else if (outs.length === set.length) set.forEach(function (g, k) { map[g] = outs[k]; }); else throw new Error('خط ' + s.line + ': اندازهٔ کلاس‌ها برابر نیست'); var li = FS.layout.addLookup(GS, 1, { map: map }); res.stats.nested++; recs.push([si, li]); });
            var chain = want(6, function () { return { chain: [] }; }); chain.chain.push({ back: back, input: input, ahead: ahead, recs: recs }); return;
          }
          if (s.mode === 'from') { if (s.lhs.length !== 1 || s.lhs[0].set.length !== 1) throw new Error('خط ' + s.line + ': «from» فقط یک گلیف ورودی می‌گیرد'); var r3 = want(3, function () { return { map: {} }; }); r3.map[id(s.lhs[0].set[0], s.line)] = s.rhs.reduce(function (a, x) { return a.concat(ids(x, s.line)); }, []); return; }
          if (s.lhs.length === 1 && s.rhs.length === 1) { var src1 = ids(s.lhs[0], s.line), dst = ids(s.rhs[0], s.line), r1 = want(1, function () { return { map: {} }; }); if (dst.length === 1) src1.forEach(function (g) { r1.map[g] = dst[0]; }); else if (dst.length === src1.length) src1.forEach(function (g, k) { r1.map[g] = dst[k]; }); else throw new Error('خط ' + s.line + ': اندازهٔ کلاس مبدأ و مقصد برابر نیست'); return; }
          if (s.lhs.length === 1 && s.rhs.length > 1) { if (s.lhs[0].set.length !== 1) throw new Error('خط ' + s.line + ': جایگزینی چندگانه فقط برای یک گلیف'); var r2 = want(2, function () { return { map: {} }; }); r2.map[id(s.lhs[0].set[0], s.line)] = s.rhs.map(function (x) { if (x.set.length !== 1) throw new Error('خط ' + s.line + ': خروجی چندگانه باید گلیف منفرد باشد'); return id(x.set[0], s.line); }); return; }
          if (s.lhs.length >= 2 && s.rhs.length === 1) {
            var sets = s.lhs.map(function (x) { return ids(x, s.line); }), outs2 = ids(s.rhs[0], s.line), r4 = want(4, function () { return { ligs: [] }; }), total = sets.reduce(function (m, x) { return m * x.length; }, 1); if (total > 20000) throw new Error('خط ' + s.line + ': ترکیب‌های بسیار زیاد'); if (outs2.length !== 1) throw new Error('خط ' + s.line + ': خروجی لیگاچر باید یک گلیف باشد');
            var combos = [[]]; sets.forEach(function (st) { var nx = []; combos.forEach(function (c) { st.forEach(function (g) { nx.push(c.concat([g])); }); }); combos = nx; }); combos.forEach(function (c) { r4.ligs.push({ comps: c, out: outs2[0] }); }); return;
          }
          throw new Error('خط ' + s.line + ': شکل sub پشتیبانی نمی‌شود');
        }
        if (s.k === 'pos') {
          var A = ids(s.a, s.line), B = ids(s.b, s.line);
          if (s.a.single && s.b.single) { FS.layout.setKern(GP, A[0], B[0], s.v); res.stats.pairs++; return; }
          if (!classSubs) classSubs = [];
          /* کلاس‌ها: هر زیرجدول تعارض عضویت را نمی‌پذیرد */
          var sub = classSubs.filter(function (cs) { return A.every(function (g) { return cs.l[g] === undefined || cs.lk[cs.l[g]] === A.join(','); }) && B.every(function (g) { return cs.r[g] === undefined || cs.rk[cs.r[g]] === B.join(','); }); })[0];
          if (!sub) { sub = { l: {}, r: {}, lk: {}, rk: {}, ln: 0, rn: 0, vals: {} }; classSubs.push(sub); }
          var lk = A.join(','), rk = B.join(','), lc = null, rc = null;
          Object.keys(sub.lk).forEach(function (c) { if (sub.lk[c] === lk) lc = +c; }); Object.keys(sub.rk).forEach(function (c) { if (sub.rk[c] === rk) rc = +c; });
          if (lc === null) { lc = ++sub.ln; sub.lk[lc] = lk; A.forEach(function (g) { sub.l[g] = lc; }); } if (rc === null) { rc = ++sub.rn; sub.rk[rc] = rk; B.forEach(function (g) { sub.r[g] = rc; }); }
          sub.vals[lc + ':' + rc] = s.v; res.stats.classKern++; return;
        }
      } catch (e) { res.errors.push(e.message); }
    });
    flush();
    if (classSubs && classSubs.length) {
      var subs = classSubs.map(function (cs) { var c1n = cs.ln + 1, c2n = cs.rn + 1, vals = new Array(c1n * c2n).fill(0); Object.keys(cs.vals).forEach(function (k) { var q = k.split(':'); vals[q[0] * c2n + +q[1]] = cs.vals[k]; }); return { cov: Object.keys(cs.l).map(Number).sort(function (a, b) { return a - b; }), cd1: cs.l, cd2: cs.r, c1n: c1n, c2n: c2n, vals: vals }; });
      var li = FS.layout.addLookup(GP, 2, { classKern: subs }); FS.layout.addFeature(GP, ft.tag, [li], scripts); res.stats.features++;
    }
    if (gsubLookups.length) { FS.layout.addFeature(GS, ft.tag, gsubLookups, scripts); res.stats.features++; }
    if (ft.body.some(function (b) { return b.k === 'pos' && b.a.single && b.b.single; }) && !(GP.features.some(function (f) { return f.tag === ft.tag; }))) FS.layout.addFeature(GP, ft.tag, [GP.ownIdx], scripts);
  });
  return res;
}

/* ---------- تبدیل lookupهای قابل‌ویرایش به متن ---------- */
function describe(font, L, maxLines) {
  maxLines = maxLines || 400; var nm = function (g) { return font.glyphs[g] ? font.glyphs[g].name : 'gid' + g; }, lines = [], n = 0;
  function emit(s) { if (n < maxLines) lines.push(s); n++; }
  [['GSUB', L.GSUB], ['GPOS', L.GPOS]].forEach(function (pair) {
    var tag = pair[0], m = pair[1]; if (!m) return;
    m.features.forEach(function (f, fi) {
      if (f.deleted) return; var any = f.lookups.some(function (li) { return m.lookups[li] && m.lookups[li].editable && m.lookups[li].rules; }); if (!any && tag === 'GSUB') return;
      emit('# ' + tag + ' feature ' + f.tag); emit('feature ' + f.tag + ' {');
      f.lookups.forEach(function (li) {
        var Lk = m.lookups[li]; if (!Lk) return; var r = Lk.rules;
        if (tag === 'GSUB') {
          if (!Lk.editable || !r) { emit('  # lookup ' + li + ' (نوع ' + Lk.type + ' — فقط‌خواندنی)'); return; }
          if (Lk.type === 1) Object.keys(r.map).forEach(function (g) { emit('  sub ' + nm(+g) + ' by ' + nm(r.map[g]) + ';'); });
          else if (Lk.type === 2) Object.keys(r.map).forEach(function (g) { emit('  sub ' + nm(+g) + ' by ' + r.map[g].map(nm).join(' ') + ';'); });
          else if (Lk.type === 3) Object.keys(r.map).forEach(function (g) { emit('  sub ' + nm(+g) + ' from [' + r.map[g].map(nm).join(' ') + '];'); });
          else if (Lk.type === 4) r.ligs.forEach(function (l) { emit('  sub ' + l.comps.map(nm).join(' ') + ' by ' + nm(l.out) + ';'); });
          else emit('  # lookup ' + li + ' (نوع ' + Lk.type + ')');
        } else if (Lk.type === 2) { if (r && r.pairs) emit('  # ' + Object.keys(r.pairs).length + ' جفت کرنینگ (در پنل کرنینگ ویرایش می‌شود)'); else if (r && r.classKern) emit('  # کرنینگ کلاس‌دار: ' + r.classKern.length + ' زیرجدول، ' + r.classKern.reduce(function (s, c) { return s + c.c1n * c.c2n; }, 0) + ' سلول'); else emit('  # lookup ' + li + ' (کرنینگ، فقط‌خواندنی)'); }
        else emit('  # lookup ' + li + ' (نوع ' + Lk.type + ')');
      });
      emit('} ' + f.tag + ';');
    });
  });
  if (n > maxLines) lines.push('# … ' + (n - maxLines) + ' خط دیگر');
  return lines.join('\n');
}

/* ---------- تولید خودکار اتصال حروف ---------- */
var PFB_FORMS4 = ['isol', 'fina', 'init', 'medi'];
function joiningMap(font) {
  var forms = { isol: {}, init: {}, medi: {}, fina: {} }, byName = {}, byUni = {};
  font.glyphs.forEach(function (g, i) { byName[g.name] = i; (g.unicodes || []).forEach(function (u) { if (byUni[u] === undefined) byUni[u] = i; }); });
  var sj = FS.layout.suggestJoining(font); Object.keys(sj).forEach(function (f) { Object.keys(sj[f]).forEach(function (b) { forms[f][b] = sj[f][b]; }); });
  /* فرم‌های ارائهٔ عربی FE70–FEFC: گروه‌بندی بر اساس NFKC پایه */
  var groups = [], cur = null;
  for (var cp = 0xFE70; cp <= 0xFEFC; cp++) { if (byUni[cp] === undefined) { cur = null; continue; } var d = String.fromCodePoint(cp).normalize('NFKC'); if (d.length !== 1 || d.codePointAt(0) === cp) { cur = null; continue; } var base = d.codePointAt(0); if (!cur || cur.base !== base) { cur = { base: base, list: [] }; groups.push(cur); } cur.list.push(byUni[cp]); }
  groups.forEach(function (g) { var bi = byUni[g.base]; if (bi === undefined) return; var l = g.list; if (l.length === 4) { forms.isol[bi] = forms.isol[bi] === undefined ? l[0] : forms.isol[bi]; forms.fina[bi] = forms.fina[bi] === undefined ? l[1] : forms.fina[bi]; forms.init[bi] = forms.init[bi] === undefined ? l[2] : forms.init[bi]; forms.medi[bi] = forms.medi[bi] === undefined ? l[3] : forms.medi[bi]; } else if (l.length === 2) { forms.isol[bi] = forms.isol[bi] === undefined ? l[0] : forms.isol[bi]; forms.fina[bi] = forms.fina[bi] === undefined ? l[1] : forms.fina[bi]; } });
  return forms;
}
function joiningFea(font, opts) {
  var f = joiningMap(font), nm = function (g) { return font.glyphs[g].name; }, out = [];
  ['isol', 'fina', 'medi', 'init'].forEach(function (form) { var ks = Object.keys(f[form]); if (!ks.length) return; out.push('feature ' + form + ' {'); ks.forEach(function (b) { if (+b !== f[form][b]) out.push('  sub ' + nm(+b) + ' by ' + nm(f[form][b]) + ';'); }); out.push('} ' + form + ';'); });
  return out.join('\n');
}

/* ================= موتور ساخت حروف فارسی/عربی ================= */
/* [cp, baseCp, pos('a'|'b'), n, extras{baseF:{form:cp}, none:[forms]}] */
var RECIPES = [
  [0x0628, 0x066E, 'b', 1], [0x067E, 0x066E, 'b', 3], [0x062A, 0x066E, 'a', 2], [0x062B, 0x066E, 'a', 3],
  [0x0646, 0x06BA, 'a', 1, { baseF: { init: 0x066E, medi: 0x066E } }],
  [0x064A, 0x0649, 'b', 2, { baseF: { init: 0x066E, medi: 0x066E } }],
  [0x06CC, 0x0649, 'b', 2, { baseF: { init: 0x066E, medi: 0x066E }, none: ['isol', 'fina'] }],
  [0x062C, 0x062D, 'b', 1], [0x0686, 0x062D, 'b', 3], [0x062E, 0x062D, 'a', 1],
  [0x0630, 0x062F, 'a', 1], [0x0632, 0x0631, 'a', 1], [0x0698, 0x0631, 'a', 3],
  [0x0634, 0x0633, 'a', 3], [0x0636, 0x0635, 'a', 1], [0x0638, 0x0637, 'a', 1], [0x063A, 0x0639, 'a', 1],
  [0x0641, 0x06A1, 'a', 1], [0x0642, 0x066F, 'a', 2]
];
var RIGHT_JOINING = { 0x0630: 1, 0x0632: 1, 0x0698: 1 }; /* فقط isol/fina */
function hex4(cp) { return cp.toString(16).toUpperCase().padStart(4, '0'); }
function findSkeleton(font, byName, byUni, cp, form) {
  var hx = 'uni' + hex4(cp), cand = [];
  if (form === 'isol') { if (byUni[cp] !== undefined) return byUni[cp]; cand.push(hx, hx + '.isol'); }
  else { cand.push(hx + '.' + form); if (byUni[cp] !== undefined) cand.push(font.glyphs[byUni[cp]].name + '.' + form); }
  for (var i = 0; i < cand.length; i++) if (byName[cand[i]] !== undefined) return byName[cand[i]];
  return -1;
}
function bboxOfGlyph(g) { return FS.geo.bbox(g.contours); }
/* opts: {dot (name), scale, gapRatio, clear (fraction of upm), anchor:'bbox'|'centroid'|'frac', frac, dyAbove, dyBelow, overwrite, only:[cps]} */
function persianPlan(font, o) {
  o = o || {}; var byName = {}, byUni = {}; font.glyphs.forEach(function (g, i) { byName[g.name] = i; (g.unicodes || []).forEach(function (u) { if (byUni[u] === undefined) byUni[u] = i; }); });
  var dotGi = o.dot ? byName[o.dot] : undefined; if (dotGi === undefined) throw new Error('گلیف نقطه («' + (o.dot || '') + '») در فونت پیدا نشد'); var D = font.glyphs[dotGi], db = bboxOfGlyph(D); if (!db) throw new Error('گلیف نقطه طرح ندارد');
  var s = o.scale === undefined ? 1 : o.scale, dw = (db.x1 - db.x0) * s, dh = (db.y1 - db.y0) * s, sp = dw * (1 + (o.gapRatio === undefined ? 0.35 : o.gapRatio)), clrB = (o.clearBelow === undefined ? 0.07 : o.clearBelow) * font.upm, clrA = (o.clearAbove === undefined ? 0.12 : o.clearAbove) * font.upm, dxF = o.dxForm || {}, dyF = o.dyForm || {};
  var plan = [], missing = [], only = o.only ? new Set(o.only) : null, jm = null; try { jm = joiningMap(font); } catch (e) { jm = null; }
  RECIPES.forEach(function (r) {
    if (only && !only.has(r[0])) return; var forms = RIGHT_JOINING[r[0]] || [0x0627, 0x062F, 0x0631, 0x0648].indexOf(r[1]) >= 0 ? ['isol', 'fina'] : ['isol', 'init', 'medi', 'fina'], ex = r[4] || {};
    forms.forEach(function (form) {
      var baseCp = (ex.baseF && ex.baseF[form]) || r[1], sk = findSkeleton(font, byName, byUni, baseCp, form); if (sk < 0 && jm && byUni[baseCp] !== undefined && jm[form] && jm[form][byUni[baseCp]] !== undefined) sk = jm[form][byUni[baseCp]];
      var name = form === 'isol' ? 'uni' + hex4(r[0]) : 'uni' + hex4(r[0]) + '.' + form;
      if (sk < 0) { missing.push('اسکلت ' + 'U+' + hex4(baseCp) + ' (' + form + ')'); return; }
      var exist = byName[name] !== undefined || (form === 'isol' && byUni[r[0]] !== undefined); if (exist && !o.overwrite) return;
      var S = font.glyphs[sk], sb = bboxOfGlyph(S); if (!sb) { missing.push('اسکلت خالی: ' + S.name); return; }
      var none = ex.none && ex.none.indexOf(form) >= 0, dots = [];
      if (!none) {
        var cx; if (o.anchor === undefined || o.anchor === 'centroid') { var cen = FS.geo.centroid(S.contours.map(function (c) { return FS.geo.flatten(c, 4); })); cx = cen ? cen.x : (sb.x0 + sb.x1) / 2; } else if (o.anchor === 'frac') cx = sb.x0 + (sb.x1 - sb.x0) * (o.frac === undefined ? 0.5 : o.frac); else cx = (sb.x0 + sb.x1) / 2;
        var above = r[2] === 'a', n = r[3], yRef = (above ? sb.y1 + clrA : sb.y0 - clrB) + (dyF[form] || 0), pts = []; cx += (dxF[form] || 0);
        var h3 = sp * 0.866;
        if (n === 1) pts = [[cx, above ? yRef + dh / 2 : yRef - dh / 2]];
        else if (n === 2) { var yc = above ? yRef + dh / 2 : yRef - dh / 2; pts = [[cx - sp / 2, yc], [cx + sp / 2, yc]]; }
        else { if (above) { var y1 = yRef + dh / 2; pts = [[cx - sp / 2, y1], [cx + sp / 2, y1], [cx, y1 + h3]]; } else { var y2 = yRef - dh / 2; pts = [[cx - sp / 2, y2], [cx + sp / 2, y2], [cx, y2 - h3]]; } }
        dots = pts.map(function (p) { return { dx: Math.round(p[0] - ((db.x0 + db.x1) / 2) * s), dy: Math.round(p[1] - ((db.y0 + db.y1) / 2) * s), s: s }; });
      }
      plan.push({ cp: r[0], form: form, name: name, skeleton: S.name, dots: dots, adv: S.adv, uni: form === 'isol' ? [r[0]] : [] });
    });
  });
  return { plan: plan, missing: missing.filter(function (x, i, a) { return a.indexOf(x) === i; }), dotName: D.name };
}
function persianApply(font, pl) {
  var made = 0, by = {}; font.glyphs.forEach(function (g, i) { by[g.name] = i; });
  pl.plan.forEach(function (p) {
    var gi = by[p.name]; if (gi === undefined) { font.glyphs.push({ name: p.name, adv: p.adv, unicodes: p.uni.slice(), contours: [] }); gi = font.glyphs.length - 1; by[p.name] = gi; } else { font.glyphs[gi].adv = p.adv; if (p.uni.length && !(font.glyphs[gi].unicodes || []).length) font.glyphs[gi].unicodes = p.uni.slice(); }
    var parts = [{ n: p.skeleton, dx: 0, dy: 0 }].concat(p.dots.map(function (d) { return { n: pl.dotName, dx: d.dx, dy: d.dy, sx: d.s, sy: d.s }; }));
    FS.eng.setComp(font, gi, parts); made++;
  });
  return made;
}
FS.fea = { parse: parse, compile: compile, describe: describe, joiningMap: joiningMap, joiningFea: joiningFea, persianPlan: persianPlan, persianApply: persianApply, RECIPES: RECIPES };
if (typeof module !== 'undefined') module.exports = FS;
})(typeof window !== 'undefined' ? window : globalThis);
