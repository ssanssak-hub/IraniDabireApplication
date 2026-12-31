/* Persian Auto-calt 3.0.0 — ساخت خودکار calt فارسی
   ۱) فرم‌های واقعی هر حرف (isol/init/medi/fina) با شکل‌دهنده کشف می‌شود (نه از روی نام گلیف)؛
   ۲) نسخه‌های جایگزین با پسوند (مثل .short .high .low .alt) خودکار پیدا می‌شود؛
   ۳) قوانین بر پایهٔ «دستهٔ حرف همسایه» (دندانه‌دار، بلند، کاسه‌ای، جیمی، سین‌دار…) به FEA calt تبدیل و کامپایل می‌شود؛
   ۴) نسخهٔ جایگزین ناموجود را می‌توان به‌صورت کپی قابل‌ویرایش از فرم پایه ساخت.
   قانون = { name, suffix, targets:[حروف], forms:['init','medi'…], next:[حروف]|null, nextForms:['medi','fina'], prev:[حروف]|null, prevForms:['init','medi'], on } */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};

/* ---------- دسته‌بندی زبانی حروف (بر اساس شکل حرف در وسط/آغاز کلمه) ---------- */
var CLASSES = {
  tooth: { fa: 'دندانه‌دار (ب پ ت ث ن ی ئ)', en: 'Toothed (beh family, noon, yeh)', letters: 'ب پ ت ث ن ی ئ' },
  sin: { fa: 'سین‌دار (س ش)', en: 'Sin family (س ش)', letters: 'س ش' },
  jeem: { fa: 'جیمی (ج چ ح خ)', en: 'Jeem family (ج چ ح خ)', letters: 'ج چ ح خ' },
  tall: { fa: 'بلند (ا ل ک گ ط ظ)', en: 'Tall / ascending (ا ل ک گ ط ظ)', letters: 'ا آ ل ک گ ط ظ' },
  bowl: { fa: 'کاسه‌ای (ف ق م ه ع غ ص ض)', en: 'Bowl / loop (ف ق م ه ع غ ص ض)', letters: 'ف ق م ه ع غ ص ض' },
  dal: { fa: 'دال/رای (د ذ ر ز ژ و)', en: 'Dal/reh/waw (right-joining)', letters: 'د ذ ر ز ژ و' }
};
function lettersOf(v) { if (Array.isArray(v)) return v; if (CLASSES[v]) return CLASSES[v].letters.split(' '); return Array.from(String(v)).filter(function (c) { return c.trim(); }); }

/* قالب‌های آمادهٔ قانون: [کلید، فارسی، انگلیسی، قانون پیش‌فرض] */
var TEMPLATES = [
  ['teethRun', 'دندانه‌های پیاپی', 'Consecutive teeth', { suffix: '.short', targets: 'tooth', forms: ['init', 'medi'], next: 'tooth', nextForms: ['medi', 'fina'] }],
  ['beforeTall', 'پیش از حرف بلند', 'Before tall letters', { suffix: '.high', targets: 'tooth sin jeem bowl'.split(' ').reduce(function (a, k) { return a.concat(lettersOf(k)); }, []), forms: ['init', 'medi'], next: 'tall', nextForms: ['medi', 'fina'] }],
  ['beforeBowl', 'پیش از حرف کاسه‌ای', 'Before bowl letters', { suffix: '.low', targets: 'tooth sin'.split(' ').reduce(function (a, k) { return a.concat(lettersOf(k)); }, []), forms: ['init', 'medi'], next: 'bowl', nextForms: ['medi', 'fina'] }],
  ['afterJeem', 'پس از حرف جیمی', 'After jeem-family', { suffix: '.afterjeem', targets: 'tooth sin'.split(' ').reduce(function (a, k) { return a.concat(lettersOf(k)); }, []), forms: ['medi', 'fina'], prev: 'jeem', prevForms: ['init', 'medi'] }],
  ['doubled', 'حرف تکراری', 'Doubled letter', { suffix: '.alt', targets: 'tooth sin jeem bowl'.split(' ').reduce(function (a, k) { return a.concat(lettersOf(k)); }, []), forms: ['init', 'medi'], next: 'same', nextForms: ['medi', 'fina'] }],
  ['finaAfterTooth', 'فرم پایانی پس از دندانه', 'Final form after teeth', { suffix: '.alt', targets: 'tooth sin jeem bowl dal'.split(' ').reduce(function (a, k) { return a.concat(lettersOf(k)); }, []), forms: ['fina'], prev: 'tooth', prevForms: ['init', 'medi'] }]
];
var FORMS = ['isol', 'init', 'medi', 'fina'];

/* ---------- فرم‌های هر حرف از روی شکل‌دهنده ---------- */
function formsOf(font, ch) {
  var S = FS.shape, u = ch.codePointAt(0), type = S.joinType(u), out = {}, P = ch === 'ب' ? 'ت' : 'ب'; /* حرف همراه باید با خود حرف فرق داشته باشد تا شناسایی دوپهلو نشود */
  function pick(txt, idx) { /* گلیف مربوط به نویسهٔ idx (cluster) */
    var r = S.run(font, txt, {}), g = r.glyphs.filter(function (q) { return q.cluster === idx && !q.hidden; })[0] || r.glyphs.filter(function (q) { return q.u === u && !q.hidden; })[0];
    return g && g.gi > 0 ? { gi: g.gi, name: font.glyphs[g.gi].name } : null;
  }
  out.isol = pick(ch, 0);
  if (type === 'D' || type === 'R') out.fina = pick(P + ch, 1);
  if (type === 'D') { out.init = pick(ch + P, 0); out.medi = pick(P + ch + P, 1); }
  return out;
}
var formCache = null, formCacheFont = null;
function allForms(font, letters) {
  var m = {}; letters.forEach(function (ch) { m[ch] = formsOf(font, ch); }); return m;
}

/* ---------- کشف نسخه‌های جایگزین (name.suffix) ---------- */
function discoverAlternates(font) {
  var by = {}, res = {}; font.glyphs.forEach(function (g, i) { by[g.name] = i; });
  font.glyphs.forEach(function (g, i) {
    var dot = g.name.lastIndexOf('.'); if (dot <= 0) return; var base = g.name.slice(0, dot), suf = g.name.slice(dot);
    if (by[base] === undefined) return; (res[suf] = res[suf] || []).push({ base: base, alt: g.name, gi: i });
  });
  return res;
}

/* ---------- ساخت FEA و آمار ---------- */
function planRules(font, rules, opts) {
  opts = opts || {}; var by = {}; font.glyphs.forEach(function (g, i) { by[g.name] = i; });
  var allLetters = {}; rules.forEach(function (r) { if (r.on === false) return; [r.targets, r.next, r.prev].forEach(function (x) { if (x && x !== 'same') lettersOf(x).forEach(function (c) { allLetters[c] = 1; }); }); });
  var F = allForms(font, Object.keys(allLetters)), lines = [], stats = [], missing = [], used = {};
  function glyphsFor(letters, forms) { var set = [], seen = {}; letters.forEach(function (c) { (forms || []).forEach(function (f) { var g = F[c] && F[c][f]; if (g && !seen[g.name]) { seen[g.name] = 1; set.push(g.name); } }); }); return set; }
  rules.forEach(function (r) {
    if (r.on === false) return; var st = { name: r.name || r.suffix, pairs: 0, missing: 0, rules: 0 };
    var tl = lettersOf(r.targets), forms = r.forms || ['init', 'medi'];
    function emit(tg, nextSet, prevSet) {
      var T = [], A = [], seen = {};
      tg.forEach(function (c) { forms.forEach(function (f) { var g = F[c] && F[c][f]; if (!g || seen[g.name]) return; seen[g.name] = 1; var alt = g.name + r.suffix; if (by[alt] === undefined) { missing.push({ base: g.name, alt: alt, gi: g.gi }); st.missing++; if (!opts.createMissing) return; } T.push(g.name); A.push(alt); }); });
      if (!T.length) return; st.pairs += T.length; st.rules++;
      var ctx = (prevSet && prevSet.length ? '[' + prevSet.join(' ') + '] ' : '') + '[' + T.join(' ') + ']\'' + (nextSet && nextSet.length ? ' [' + nextSet.join(' ') + ']' : '');
      lines.push('  sub ' + ctx + ' by [' + A.join(' ') + '];'); A.forEach(function (x) { used[x] = 1; });
    }
    if (r.next === 'same') { tl.forEach(function (c) { emit([c], glyphsFor([c], r.nextForms || ['medi', 'fina']), r.prev ? glyphsFor(lettersOf(r.prev), r.prevForms || ['init', 'medi']) : null); }); }
    else emit(tl, r.next ? glyphsFor(lettersOf(r.next), r.nextForms || ['medi', 'fina']) : null, r.prev ? glyphsFor(lettersOf(r.prev), r.prevForms || ['init', 'medi']) : null);
    stats.push(st);
  });
  var fea = lines.length ? 'languagesystem DFLT dflt;\nlanguagesystem arab dflt;\nfeature calt {\n  script arab;\n' + lines.join('\n') + '\n} calt;' : '';
  return { fea: fea, stats: stats, missing: missing, rules: lines.length, used: Object.keys(used) };
}

/* ---------- ساخت نسخهٔ جایگزین ناموجود به‌صورت کپی از فرم پایه ---------- */
function createMissing(font, missing) {
  var by = {}; font.glyphs.forEach(function (g, i) { by[g.name] = i; }); var made = 0;
  missing.forEach(function (m) {
    if (by[m.alt] !== undefined) return; var b = font.glyphs[m.gi]; if (!b) return;
    var g = { name: m.alt, adv: b.adv, unicodes: [], contours: JSON.parse(JSON.stringify(b.contours)) }; if (b.comp) g.comp = JSON.parse(JSON.stringify(b.comp));
    font.glyphs.push(g); if (font.snapshot) font.snapshot.push([]); by[m.alt] = font.glyphs.length - 1; made++;
  });
  return made;
}

/* ---------- اعمال روی فونت: جایگزینی قوانین خودکار قبلی ---------- */
function apply(font, rules, opts) {
  opts = opts || {}; var p0 = planRules(font, rules, { createMissing: false }), made = 0;
  if (opts.createMissing && p0.missing.length) made = createMissing(font, p0.missing);
  var P = planRules(font, rules, { createMissing: true });
  if (!P.fea) return { ok: false, message: 'هیچ جفتی برای قانون‌ها پیدا نشد (نسخهٔ جایگزین ندارند؟)', plan: P, made: made };
  var L = FS.layout.open(font), GS = L.GSUB, detached = 0;
  var prev = font.autoCalt;
  if (prev && prev.idx && prev.count === GS.lookups.length) { /* هیچ lookup دیگری بعد از آخرین اعمال اضافه نشده؛ قوانین قبلی را از calt جدا کن */
    GS.features.forEach(function (ft) { if (!ft.deleted && ft.tag === 'calt') { var before = ft.lookups.length; ft.lookups = ft.lookups.filter(function (x) { return prev.idx.indexOf(x) < 0; }); detached += before - ft.lookups.length; } }); GS.dirty = true;
  }
  var n0 = GS.lookups.length, r = FS.fea.compile(font, L, P.fea, {});
  if (r.errors.length) return { ok: false, message: r.errors.join(' | '), plan: P, made: made };
  var idx = []; for (var i = n0; i < GS.lookups.length; i++) idx.push(i);
  FS.layout.commit(font); var L2 = FS.layout.open(font);
  font.autoCalt = { idx: idx, count: L2.GSUB.lookups.length, fea: P.fea, rules: JSON.parse(JSON.stringify(rules)) };
  return { ok: true, plan: P, made: made, detached: detached, lookups: idx.length, warn: prev && !detached ? 'قوانین خودکار قبلی قابل‌تشخیص نبود (lookupها از آن زمان تغییر کرده‌اند)؛ قوانین تازه افزوده شد و قبلی‌ها فعال مانده‌اند' : '' };
}
function remove(font) {
  var prev = font.autoCalt; if (!prev) return false; var L = FS.layout.open(font), GS = L.GSUB; if (prev.count !== GS.lookups.length) return false;
  GS.features.forEach(function (ft) { if (!ft.deleted && ft.tag === 'calt') ft.lookups = ft.lookups.filter(function (x) { return prev.idx.indexOf(x) < 0; }); }); GS.dirty = true; FS.layout.commit(font); delete font.autoCalt; return true;
}

/* پیش‌نمایش متنی: دنبالهٔ نام گلیف‌ها */
function names(font, text, features) { var r = FS.shape.run(font, text, { features: features || {} }); return r.glyphs.filter(function (g) { return !g.hidden; }).map(function (g) { return font.glyphs[g.gi].name; }); }

FS.calt = { CLASSES: CLASSES, TEMPLATES: TEMPLATES, lettersOf: lettersOf, formsOf: formsOf, discoverAlternates: discoverAlternates, plan: planRules, createMissing: createMissing, apply: apply, remove: remove, names: names };
if (typeof module !== 'undefined') module.exports = FS;

/* ============================ رابط ============================ */
var A = root.StudioApp; if (!A || !root.document) return;
function T(a, b) { return A.T(a, b); }
function esc(x) { return A.esc(String(x)); }
function openLab() {
  if (!A.S.font) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return; }
  var f = A.S.font, K = FS.kit, L = K.lab('🔁 Auto calt', T('calt خودکار فارسی', 'Automatic Persian calt'), 'cal'); if (!L) return;
  var st = { rules: TEMPLATES.map(function (t) { var d = t[3]; return { key: t[0], name: T(t[1], t[2]), suffix: d.suffix, targets: d.targets, forms: d.forms.slice(), next: d.next || null, nextForms: (d.nextForms || ['medi', 'fina']).slice(), prev: d.prev || null, prevForms: (d.prevForms || ['init', 'medi']).slice(), on: false }; }), create: false, text: 'بیبی سیب نبی بلند کتاب سبیل ثبت', custom: '' };
  var alts = discoverAlternates(f); Object.keys(alts).forEach(function (suf) { st.rules.forEach(function (r) { if (r.suffix === suf) r.on = true; }); });
  if (f.autoCalt && f.autoCalt.rules) st.rules = f.autoCalt.rules.map(function (r, i) { var o = JSON.parse(JSON.stringify(r)); o.name = o.name || o.suffix; return o; });
  function listLetters(v) { return Array.isArray(v) ? v.join(' ') : (CLASSES[v] ? CLASSES[v].letters : v); }
  function render() {
    A.flushLayout && A.flushLayout(); var P = FS.calt.plan(f, st.rules, { createMissing: st.create }), sufKeys = Object.keys(alts).sort();
    var before = names(f, st.text), after = before;
    var rows = st.rules.map(function (r, i) { var s = P.stats.filter(function (x) { return x.name === (r.name || r.suffix); })[0]; return '<tr><td><input type="checkbox" data-on="' + i + '"' + (r.on !== false ? ' checked' : '') + '></td><td dir="auto">' + esc(r.name) + '</td><td><input data-suf="' + i + '" dir="ltr" value="' + esc(r.suffix) + '" style="width:90px"></td><td>' + (s ? s.pairs + ' ' + T('جفت', 'pairs') + (s.missing ? ' · <span style="color:#d97706">' + s.missing + ' ' + T('نسخه ناموجود', 'missing') + '</span>' : '') : '—') + '</td></tr>'; }).join('');
    L.body.innerHTML = '<section class="card"><b>' + T('نسخه‌های جایگزین پیداشده در فونت', 'Alternates found in this font') + '</b><div class="muted" dir="ltr">' + (sufKeys.length ? sufKeys.map(function (k) { return esc(k) + ' ×' + alts[k].length; }).join(' · ') : '—') + '</div></section>' +
      '<section class="card"><b>' + T('قانون‌ها', 'Rules') + '</b><div style="overflow:auto"><table style="font-size:12px;width:100%"><thead><tr><th></th><th>' + T('قانون', 'Rule') + '</th><th>' + T('پسوند', 'Suffix') + '</th><th>' + T('نتیجه', 'Result') + '</th></tr></thead><tbody>' + rows + '</tbody></table></div>' +
      '<label class="chk"><input type="checkbox" id="calCr"' + (st.create ? ' checked' : '') + '> ' + T('نسخهٔ جایگزین ناموجود را به‌صورت کپی قابل‌ویرایش از فرم پایه بساز', 'Create missing alternates as editable copies of the base form') + '</label>' +
      '<div class="row"><button class="b p" id="calGo">⚙ ' + T('ساخت و اعمال calt', 'Build & apply calt') + '</button><button class="b" id="calRm">' + T('حذف قوانین خودکار', 'Remove auto rules') + '</button></div><div id="calO" class="muted"></div></section>' +
      '<section class="card"><b>FEA</b><textarea dir="ltr" rows="8" readonly style="font:11px monospace;width:100%">' + esc(P.fea || '—') + '</textarea></section>' +
      '<section class="card"><b>' + T('آزمایش', 'Test') + '</b><label class="f">' + T('متن', 'Text') + '<input id="calT" dir="rtl" value="' + esc(st.text) + '"></label><div id="calP" dir="ltr" style="font:11px monospace;word-break:break-all"></div></section>';
    var q = function (id) { return L.body.querySelector('#' + id); };
    L.body.querySelectorAll('[data-on]').forEach(function (c) { c.onchange = function () { st.rules[+c.dataset.on].on = c.checked; render(); }; });
    L.body.querySelectorAll('[data-suf]').forEach(function (c) { c.onchange = function () { st.rules[+c.dataset.suf].suffix = c.value.trim() || '.alt'; render(); }; });
    q('calCr').onchange = function () { st.create = q('calCr').checked; render(); };
    q('calT').onchange = function () { st.text = q('calT').value; render(); };
    q('calGo').onclick = function () { var r = FS.calt.apply(f, st.rules, { createMissing: st.create }); q('calO').innerHTML = r.ok ? '✔ ' + r.lookups + ' lookup · ' + (r.made ? r.made + ' ' + T('گلیف جایگزین ساخته شد', 'alternate glyphs created') + ' · ' : '') + (r.detached ? T('قوانین خودکار قبلی جایگزین شد', 'previous auto rules replaced') : '') : '<b style="color:#c33">' + esc(r.message) + '</b>'; if (r.ok) { A.S.ttf = null; A.S.dirty = true; render(); q('calO').innerHTML = '✔ ' + r.lookups + ' lookup' + (r.warn ? ' · <b style="color:#d97706">' + esc(r.warn) + '</b>' : ''); } };
    q('calRm').onclick = function () { var ok = FS.calt.remove(f); A.S.ttf = null; A.S.dirty = true; q('calO').textContent = ok ? '✔' : T('قوانین خودکار قبلی قابل‌تشخیص نبود (lookupها از آن زمان تغییر کرده‌اند)', 'Previous auto rules not identifiable (lookups changed since)'); };
    var out = (function () { var b = FS.calt.names(f, st.text, { calt: false }), a2 = FS.calt.names(f, st.text); return [b, a2]; })();
    q('calP').innerHTML = '<div>' + T('بدون calt', 'without calt') + ': ' + esc(out[0].join(' ')) + '</div><div style="color:#16a34a">' + T('با calt', 'with calt') + ': ' + esc(out[1].join(' ')) + '</div>';
  }
  function names(font, text, feats) { return FS.calt.names(font, text, feats); }
  render();
}
var oldCA = A.afterTools;
A.afterTools = function (m) { if (oldCA) oldCA(m); var d = document.createElement('details'); d.innerHTML = '<summary>🔁 Auto calt (فارسی)</summary><button class="b p" id="caOpen">🔁 Auto calt</button>'; m.appendChild(d); d.querySelector('#caOpen').onclick = openLab; };
root.StudioCalt = { open: openLab };
})(typeof window !== 'undefined' ? window : globalThis);
