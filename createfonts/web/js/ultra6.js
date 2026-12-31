/* Font Studio Ultra 6 (2.0.0) — Subsetter · Composite Engine · Font Diff · Optical Kerning · Glyph Similarity */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {}, A = root.StudioApp, K = FS.kit;
if (!A || !K) return;
var S = A.S, T = K.T, esc = K.esc, num = K.num, card = K.card, field = K.field, chk = K.chk, sel = K.sel, btn = K.btn, guard = K.guard, say = K.say, text = K.text, area = K.area, table = K.table;

/* ====================================================================== Subsetter */
var PRESETS = { latin: 'U+0020-007E, U+00A0-00FF, U+2010-2027', arabic: 'U+0020-0040, U+0600-06FF, U+0750-077F, U+200C-200F, U+FB50-FDFF, U+FE70-FEFF', digits: 'U+0030-0039, U+06F0-06F9, U+0660-0669' };
function openSubset() {
  var L = K.lab('✂️ ' + T('Subsetter کامل OpenType', 'Full OpenType Subsetter'), '', 'ss'); if (!L) return; var m = L.m, body = L.body, f = S.font, last = null;
  body.innerHTML = card('🎯 ' + T('انتخاب گلیف‌ها', 'Glyph selection'), T('بر اساس متن، بازهٔ یونیکد، نام گلیف، ویژگی OpenType یا اسکریپت. بستهٔ GSUB به‌طور خودکار گلیف‌های لازم را اضافه می‌کند و اندیس‌ها در GSUB/GPOS/GDEF/kern بازنویسی می‌شود. فونت فعلی دست‌نخورده می‌ماند.', 'By text, Unicode ranges, glyph names, OpenType features or scripts. GSUB closure adds required glyphs and glyph indices are rewritten in GSUB/GPOS/GDEF/kern. The current font stays untouched.'),
    area('ssText', T('متن (هر نویسهٔ استفاده‌شده نگه داشته می‌شود)', 'Text (every character used is kept)'), '', 3) +
    text('ssRanges', T('بازه‌های یونیکد', 'Unicode ranges'), '', 'U+0600-06FF, U+0020-007E') +
    '<div class="row">' + btn('ssPLat', 'Latin') + btn('ssPAr', T('عربی/فارسی', 'Arabic/Persian')) + btn('ssPDig', T('ارقام', 'Digits')) + '</div>' +
    text('ssNames', T('نام گلیف (اختیاری)', 'Glyph names (optional)'), '', 'A B uni0628') +
    text('ssFeat', T('فقط این ویژگی‌ها (خالی = همه)', 'Only these features (empty = all)'), '', 'kern liga init medi fina') +
    text('ssScr', T('فقط این اسکریپت‌ها (خالی = همه)', 'Only these scripts (empty = all)'), '', 'arab latn DFLT') +
    '<div class="row">' + chk('ssClo', T('بستهٔ GSUB (closure)', 'GSUB closure'), true) + chk('ssPrune', T('حذف یونیکدهای انتخاب‌نشده از cmap', 'Prune cmap to selection'), true) + chk('ssGdef', T('نگه‌داشتن GDEF', 'Keep GDEF'), true) + chk('ssKern', T('نگه‌داشتن kern قدیمی', 'Keep legacy kern'), true) + chk('ssSp', T('نگه‌داشتن space', 'Keep space'), true) + chk('ssAll', T('همهٔ گلیف‌های دارای یونیکد', 'All glyphs with unicode'), false) + '</div>' +
    '<div class="row">' + btn('ssPrev', '👁️ ' + T('پیش‌نمایش', 'Preview'), true) + btn('ssBuild', '⬇️ ' + T('ساخت و دانلود', 'Build & download')) + btn('ssRepl', '🔁 ' + T('جایگزین فونت فعلی', 'Replace current font')) + '</div>', 'ssOut');
  function opts() { var v = function (id) { return body.querySelector('#' + id).value; }, c = function (id) { return body.querySelector('#' + id).checked; }, tags = function (s) { var a = s.split(/[\s,;]+/).filter(Boolean); return a.length ? a : null; };
    return { text: v('ssText'), ranges: FS.subset.parseRanges(v('ssRanges')), names: v('ssNames').split(/[\s,;]+/).filter(Boolean), features: tags(v('ssFeat')), scripts: tags(v('ssScr')), closure: c('ssClo'), pruneCmap: c('ssPrune'), keepGDEF: c('ssGdef'), keepKern: c('ssKern'), keepSpace: c('ssSp'), all: c('ssAll') }; }
  body.querySelector('#ssPLat').onclick = function () { body.querySelector('#ssRanges').value = PRESETS.latin; }; body.querySelector('#ssPAr').onclick = function () { body.querySelector('#ssRanges').value = PRESETS.arabic; }; body.querySelector('#ssPDig').onclick = function () { body.querySelector('#ssRanges').value = PRESETS.digits; };
  async function run() { await A.busy(T('در حال subset…', 'Subsetting…')); try { await new Promise(function (r) { setTimeout(r, 20); }); var r = FS.subset.run(f, opts()), bytes = FS.sfnt.buildFont(r.font); last = { r: r, bytes: bytes }; return last; } finally { await A.busy(''); } }
  body.querySelector('#ssPrev').onclick = guard(async function () { var x = await run(), rp = x.r.report; say(m, 'ssOut', '<b>' + rp.kept + ' / ' + rp.total + '</b> ' + T('گلیف', 'glyphs') + ' · ' + T('بسته افزود: ', 'closure added: ') + rp.closureAdded + ' · ' + T('حجم تقریبی: ', 'size: ') + (x.bytes.length / 1024).toFixed(1) + ' KB' + (rp.GSUB ? ' · GSUB ' + rp.GSUB.lookups + ' lookups/' + rp.GSUB.features + ' features' : '') + (rp.GPOS ? ' · GPOS ' + rp.GPOS.lookups + '/' + rp.GPOS.features : '') + (rp.dropped.length ? ' · ' + T('حذف‌شده: ', 'dropped: ') + esc(rp.dropped.join(', ')) : '')); });
  body.querySelector('#ssBuild').onclick = guard(async function () { var x = await run(); await K.download(x.bytes, K.sanitizeName(A.fam()) + '-subset.ttf', 'font/ttf'); say(m, 'ssOut', '✔ ' + x.r.report.kept + ' ' + T('گلیف · ', 'glyphs · ') + (x.bytes.length / 1024).toFixed(1) + ' KB'); });
  body.querySelector('#ssRepl').onclick = guard(async function () {
    var ok = await A.ask(T('فونت فعلی با نسخهٔ subset جایگزین می‌شود و تاریخچهٔ Undo پاک می‌شود. ادامه؟', 'Replace the current font with the subset and clear undo history?'), T('جایگزین کن', 'Replace'), T('انصراف', 'Cancel')); if (!ok) return;
    var x = await run(), nf = FS.sfnt.loadFont(x.bytes.buffer.slice(x.bytes.byteOffset, x.bytes.byteOffset + x.bytes.byteLength)); S.font = nf; S.hist = []; S.redo = []; S.ttf = null; S.page = 0; S.q = ''; S.dirty = true; S.gi = 0; m.remove(); A.go('glyphs');
  });
}

/* ====================================================================== Composite Engine */
function openComposite() {
  var L = K.lab('🧬 ' + T('موتور Composite Glyph', 'Composite Glyph Engine'), '', 'cg'); if (!L) return; var m = L.m, body = L.body, f = S.font, plan = null, comps = null;
  function stats() { var n = f.glyphs.filter(function (g) { return g.comp && g.comp.parts && g.comp.parts.length; }).length; return n + ' ' + T('گلیف composite از ', 'composite glyphs of ') + f.glyphs.length; }
  body.innerHTML =
    card('📊 ' + T('وضعیت', 'Status'), T('گلیف composite در جدول glyf به‌صورت ارجاع به گلیف‌های دیگر ذخیره می‌شود (حجم کمتر، ویرایش پایه روی همه اثر می‌گذارد). اگر طرح یک composite دستی ویرایش شود خودکار به طرح معمولی ذخیره می‌شود.', 'Composites are stored in glyf as references to other glyphs (smaller, base edits propagate). If a composite outline is edited manually it is written as a plain outline automatically.'), '<div id="cgStat">' + stats() + '</div><div class="row">' + btn('cgSync', '🔄 ' + T('همگام‌سازی با گلیف‌های پایه', 'Sync with base glyphs'), true) + btn('cgDecAll', T('تبدیل همهٔ composite‌ها به طرح معمولی', 'Decompose all')) + btn('cgDecCur', T('فقط گلیف فعلی', 'Current glyph only')) + '</div>', 'cgOut') +
    card('✨ ' + T('تولید دسته‌ای حروف تکیه‌دار (accent)', 'Batch accent generation'), T('از تجزیهٔ یونیکد (مثل Á = A + ́) حروف لاتین گمشده را می‌سازد؛ علامت روی مرکز پایه می‌نشیند.', 'Builds missing Latin accented letters from Unicode decomposition (e.g. Á = A + ´), centering the mark over the base.'),
      '<div class="row">' + field('cgGap', T('فاصلهٔ علامت (×UPM)', 'Mark gap (×UPM)'), '0.03', 'step="0.01" style="width:90px"') + chk('cgOver', T('بازنویسی موجودها', 'Overwrite existing'), false) + '</div><div class="row">' + btn('cgPlan', '👁️ ' + T('پیش‌نمایش', 'Preview'), true) + btn('cgMake', '✨ ' + T('ساخت', 'Build')) + '</div>', 'cgAOut') +
    card('✍️ ' + T('ساخت composite برای گلیف فعلی', 'Make composite for the current glyph'), T('هر خط: نام‌گلیف dx dy [sx sy] — مثلاً «A 0 0» و «acutecomb 300 120».', 'One per line: glyphname dx dy [sx sy], e.g. "A 0 0" and "acutecomb 300 120".'), area('cgParts', 'parts', '', 4, 'A 0 0\nacutecomb 300 120') + '<div class="row">' + btn('cgSet', T('اعمال روی گلیف فعلی', 'Apply to current glyph'), true) + '</div>', 'cgPOut') +
    card('🔎 ' + T('گلیف‌های قابل composite شدن', 'Glyphs that can become composites'), T('گلیف‌هایی که کانتورهایشان نسخهٔ جابه‌جاشدهٔ گلیف‌های تک‌کانتوری دیگر است (مثل نقطه‌ها). تبدیل، ظاهر را تغییر نمی‌دهد.', 'Glyphs whose contours are translated copies of other single-contour glyphs (e.g. dots). Conversion does not change appearance.'), btn('cgFind', T('جستجو', 'Search'), true) + '<div id="cgList"></div>', 'cgFOut');
  var out = function (id, h) { say(m, id, h); };
  body.querySelector('#cgSync').onclick = guard(async function () {
    var idx = []; f.glyphs.forEach(function (g, i) { if (g.comp) idx.push(i); }); var map = K.idxByName(f), res = await K.runItems(idx, function (g) { var ex = FS.sfnt.expandComp(g, map, f.glyphs); if (ex) { g.contours = ex; return 1; } return 0; }, T('همگام‌سازی…', 'Syncing…')); out('cgOut', '✔ ' + idx.length + ' ' + T('composite بررسی شد؛ ', 'checked; ') + res.changed + ' ' + T('تغییر کرد (Undo دارد)', 'changed (undoable)'));
  });
  body.querySelector('#cgDecAll').onclick = guard(function () { var n = 0; f.glyphs.forEach(function (g) { if (FS.eng.decompose(g)) n++; }); S.ttf = null; K.touchLayout(); out('cgOut', '✔ ' + n + ' ' + T('composite به طرح معمولی تبدیل شد', 'decomposed')); body.querySelector('#cgStat').textContent = stats(); });
  body.querySelector('#cgDecCur').onclick = guard(function () { var g = f.glyphs[S.gi]; out('cgOut', FS.eng.decompose(g) ? '✔ ' + esc(g.name) : T('این گلیف composite نیست', 'Not a composite')); S.ttf = null; body.querySelector('#cgStat').textContent = stats(); });
  function planAcc() { plan = FS.eng.autoAccents(f, { gap: num(body.querySelector('#cgGap').value, 0.03), overwrite: body.querySelector('#cgOver').checked }); out('cgAOut', plan.length + ' ' + T('گلیف ساخته می‌شود: ', 'glyphs will be built: ') + esc(plan.slice(0, 30).map(function (p) { return String.fromCodePoint(p.cp); }).join(' ')) + (plan.length > 30 ? ' …' : '')); }
  body.querySelector('#cgPlan').onclick = guard(planAcc);
  body.querySelector('#cgMake').onclick = guard(function () { planAcc(); if (!plan.length) return; var n = FS.eng.applyAccentPlan(f, plan); S.ttf = null; S.dirty = true; K.touchLayout(); out('cgAOut', '✔ ' + n + ' ' + T('گلیف composite ساخته شد (افزودن گلیف Undo ندارد)', 'composite glyphs built (not undoable)')); body.querySelector('#cgStat').textContent = stats(); });
  body.querySelector('#cgSet').onclick = guard(async function () {
    var parts = body.querySelector('#cgParts').value.split('\n').map(function (l) { return l.trim().split(/\s+/); }).filter(function (p) { return p[0]; }).map(function (p) { return { n: p[0], dx: num(p[1], 0), dy: num(p[2], 0), sx: p[3] === undefined ? 1 : num(p[3], 1), sy: p[4] === undefined ? (p[3] === undefined ? 1 : num(p[3], 1)) : num(p[4], 1) }; });
    if (!parts.length) { out('cgPOut', T('هیچ جزئی وارد نشده', 'No parts')); return; } var map = K.idxByName(f), bad = parts.filter(function (p) { return map[p.n] === undefined; }); if (bad.length) { out('cgPOut', '<span style="color:#c33">' + T('گلیف ناموجود: ', 'Unknown glyph: ') + esc(bad[0].n) + '</span>'); return; }
    var gi = S.gi, res = await K.runItems([gi], function (g) { FS.eng.setComp(f, gi, parts); return 1; }, ''); out('cgPOut', '✔ ' + esc(f.glyphs[gi].name) + ' ← ' + parts.length + ' ' + T('جزء', 'parts'));
  });
  body.querySelector('#cgFind').onclick = guard(async function () { await A.busy(T('در حال جستجو…', 'Searching…')); try { await new Promise(function (r) { setTimeout(r, 20); }); comps = FS.eng.similar(f, {}).composable; } finally { await A.busy(''); }
    body.querySelector('#cgList').innerHTML = comps.length ? '<div class="row"><b>' + comps.length + '</b> ' + T('گلیف', 'glyphs') + '</div>' + table(['', T('گلیف', 'Glyph'), T('اجزا', 'Parts')], comps.slice(0, 120).map(function (c, i) { return ['<input type="checkbox" data-cm="' + i + '" checked>', esc(K.gname(c.gi)), esc(c.parts.map(function (p) { return p.n + '(' + p.dx + ',' + p.dy + ')'; }).join(' + '))]; })) + '<div class="row">' + btn('cgConv', '🧬 ' + T('تبدیل انتخاب‌شده‌ها', 'Convert selected'), true) + '</div>' : T('موردی پیدا نشد.', 'None found.');
    var cb = body.querySelector('#cgConv'); if (cb) cb.onclick = guard(function () { var n = 0; body.querySelectorAll('[data-cm]').forEach(function (c) { if (!c.checked) return; var x = comps[+c.dataset.cm]; try { FS.eng.setComp(f, x.gi, x.parts); n++; } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('ultra6.js', e); } }); S.ttf = null; K.touchLayout(); out('cgFOut', '✔ ' + n + ' ' + T('گلیف composite شد', 'glyphs converted')); body.querySelector('#cgStat').textContent = stats(); });
  });
}

/* ====================================================================== Font Diff */
function openDiff() {
  var L = K.lab('🔀 ' + T('مقایسهٔ نسخه‌ها (Font Diff)', 'Font Diff / Version Compare'), '', 'fdf'); if (!L) return; var m = L.m, body = L.body, f = S.font, other = null, otherName = '';
  body.innerHTML = card('📂 ' + T('فونت مقایسه', 'Font to compare'), T('فونت فعلی «جدید» حساب می‌شود و با فایل انتخابی (نسخهٔ قبلی) مقایسه می‌شود.', 'The current font is treated as the newer one and compared with the chosen (older) file.'),
    '<div class="row">' + btn('dfPick', '📂 ' + T('انتخاب فایل فونت', 'Pick font file'), true) + (S.origBytes ? btn('dfOrig', '🕘 ' + T('مقایسه با نسخهٔ اصلی بازشده', 'Compare with the originally opened file')) : '') + '</div><div id="dfName" class="muted"></div>', 'dfOut') + '<div id="dfRes"></div>';
  async function compare(old, name) {
    await A.busy(T('در حال مقایسه…', 'Comparing…')); var d; try { await new Promise(function (r) { setTimeout(r, 20); }); if (S.font._layout) FS.layout.commit(S.font); d = FS.eng.diffFonts(old, f); } finally { await A.busy(''); }
    var lay = Object.keys(d.layout).map(function (t) { var x = d.layout[t]; return [t, x.a + ' → ' + x.b, (x.delta >= 0 ? '+' : '') + x.delta, esc((x.features.added.length ? '+' + x.features.added.join(',') : '') + ' ' + (x.features.removed.length ? '−' + x.features.removed.join(',') : '')), t === 'GPOS' ? x.pairsA + ' → ' + x.pairsB : '']; });
    body.querySelector('#dfRes').innerHTML = card('📈 ' + T('خلاصه', 'Summary') + ' — ' + esc(name), '', '<pre dir="ltr" style="font-size:14px;margin:6px 0">' + esc(d.summary) + '</pre><div class="row">' + btn('dfCopy', T('کپی گزارش', 'Copy report')) + '</div>') +
      (d.added.length || d.removed.length ? card('🧩 ' + T('گلیف‌های اضافه/حذف‌شده', 'Added / removed glyphs'), '', (d.added.length ? '<div><b style="color:#2a7">+' + d.added.length + '</b> ' + esc(d.added.slice(0, 60).join(' ')) + (d.added.length > 60 ? ' …' : '') + '</div>' : '') + (d.removed.length ? '<div><b style="color:#c33">−' + d.removed.length + '</b> ' + esc(d.removed.slice(0, 60).join(' ')) + (d.removed.length > 60 ? ' …' : '') + '</div>' : '')) : '') +
      (d.changed.length ? card('✏️ ' + T('گلیف‌های تغییریافته', 'Changed glyphs') + ' (' + d.changed.length + ')', T('لمس نام = باز کردن در ویرایشگر (فونت فعلی)', 'tap a name to open it in the editor'), table([T('گلیف', 'Glyph'), T('تغییر', 'Change')], d.changed.slice(0, 250).map(function (c) { return ['<a href="#" data-go="' + c.gj + '">' + esc(c.name) + '</a>', esc(c.reasons.join(' · '))]; }))) : '') +
      (d.metrics.length || d.names.length ? card('📐 ' + T('متریک و نام‌ها', 'Metrics & names'), '', '<div dir="ltr" style="font-size:12px">' + d.metrics.concat(d.names).slice(0, 80).map(esc).join('<br>') + '</div>') : '') +
      (lay.length ? card('🔧 ' + T('جدول‌های layout', 'Layout tables'), '', table(['table', 'lookups', 'Δ', 'features', 'kern pairs'], lay)) : '');
    var cp = body.querySelector('#dfCopy'); if (cp) cp.onclick = function () { var txt = d.summary + '\n\n' + d.metrics.join('\n') + '\n' + d.names.join('\n'); try { A.Host.copyText(txt); A.toast(T('کپی شد', 'Copied')); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('ultra6.js', e); } };
    body.querySelectorAll('a[data-go]').forEach(function (a) { a.onclick = function (e) { e.preventDefault(); S.gi = +a.dataset.go; m.remove(); A.go('edit'); }; });
  }
  body.querySelector('#dfPick').onclick = guard(async function () { var pk = await K.pickBytes(); if (!pk) return; var of = FS.sfnt.loadFont(pk.bytes.buffer.slice(pk.bytes.byteOffset, pk.bytes.byteOffset + pk.bytes.byteLength)); body.querySelector('#dfName').textContent = pk.name; await compare(of, pk.name); });
  var ob = body.querySelector('#dfOrig'); if (ob) ob.onclick = guard(async function () { var of = FS.sfnt.loadFont(S.origBytes.buffer ? S.origBytes.buffer.slice(S.origBytes.byteOffset, S.origBytes.byteOffset + S.origBytes.byteLength) : S.origBytes); await compare(of, T('نسخهٔ اصلی', 'original')); });
}

/* ====================================================================== Optical Kerning */
var OKPREV = null;
function openOptical() {
  var L = K.lab('👁️ ' + T('کرنینگ نوری پیشرفته', 'Advanced Optical Kerning'), '', 'ok'); if (!L) return; var m = L.m, body = L.body, f = S.font, res = null;
  var LAT = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz';
  body.innerHTML = card('⚙️ ' + T('تنظیمات', 'Settings'), T('فاصلهٔ واقعی جوهر در چند عمق/اندازه سنجیده می‌شود (نه فقط کادر گلیف) و با جفت مرجع مقایسه می‌شود؛ از برخورد جوهر (over-kern) جلوگیری می‌شود.', 'The real ink distance is measured at several depths/sizes (not just glyph boxes) and compared with a reference pair; ink collisions (over-kern) are prevented.'),
    text('okL', T('نویسه‌های اول (چپ)', 'First glyphs (left)'), LAT, '') + text('okR', T('نویسه‌های دوم (راست)', 'Second glyphs (right)'), LAT, '') +
    '<div class="row">' + text('okRefL', T('جفت مرجع (حروف کوچک)', 'Reference (lowercase)'), 'nn', '', '90px') + text('okRefU', T('جفت مرجع (حروف بزرگ)', 'Reference (uppercase)'), 'HH', '', '90px') + chk('okRtl', T('راست‌به‌چپ', 'Right-to-left'), false) + chk('okPos', T('اجازهٔ مقدار مثبت', 'Allow positive values'), false) + '</div>' +
    '<div class="row">' + field('okStr', T('قدرت (۰–۱)', 'Strength'), '0.8', 'step="0.05" style="width:80px"') + field('okMax', T('بیشینه (×UPM)', 'Max (×UPM)'), '0.12', 'step="0.01" style="width:90px"') + field('okMin', T('کمینه برای پیشنهاد', 'Min to suggest'), '0.008', 'step="0.002" style="width:90px"') + field('okGap', T('حداقل فاصلهٔ جوهر', 'Min ink gap'), '0.03', 'step="0.005" style="width:90px"') + '</div>' +
    '<div class="row">' + btn('okRun', '🔬 ' + T('محاسبهٔ پیشنهادها', 'Compute suggestions'), true) + btn('okCls', '🧩 ' + T('پیشنهاد کلاس', 'Suggest classes')) + btn('okRev', '↶ ' + T('بازگردانی آخرین اعمال', 'Revert last apply')) + '</div>', 'okOut') + '<div id="okList"></div>';
  function pairsOf(str) { var u = K.idxByUni(f); var cs = Array.from(str).map(function (c) { return u[c.codePointAt(0)]; }); return cs.length >= 2 ? [[cs[0], cs[1]]] : []; }
  body.querySelector('#okRun').onclick = guard(async function () {
    var l = K.textToGlyphs(f, body.querySelector('#okL').value), r = K.textToGlyphs(f, body.querySelector('#okR').value); if (!l.length || !r.length) { say(m, 'okOut', T('نویسه‌ای پیدا نشد', 'No glyphs found')); return; }
    var upm = f.upm, o = { strength: num(body.querySelector('#okStr').value, 0.8), max: num(body.querySelector('#okMax').value, 0.12) * upm, min: num(body.querySelector('#okMin').value, 0.008) * upm, minGap: num(body.querySelector('#okGap').value, 0.03) * upm, rtl: body.querySelector('#okRtl').checked, allowPositive: body.querySelector('#okPos').checked, refLower: pairsOf(body.querySelector('#okRefL').value), refUpper: pairsOf(body.querySelector('#okRefU').value) };
    await A.busy(T('در حال محاسبه…', 'Computing…')); try { await new Promise(function (rr) { setTimeout(rr, 20); }); res = FS.eng.opticalKern(f, l, r, o); } finally { await A.busy(''); }
    var lay = FS.layout.open(f); res.pairs.forEach(function (p) { p.cur = FS.layout.getKern(lay.GPOS, p.a, p.b).total; });
    var rows = res.pairs.filter(function (p) { return p.value !== p.cur; }).sort(function (x, y) { return Math.abs(y.value - y.cur) - Math.abs(x.value - x.cur); }); res.rows = rows;
    say(m, 'okOut', res.considered + ' ' + T('جفت بررسی شد، ', 'pairs examined, ') + rows.length + ' ' + T('پیشنهاد متفاوت از کرنینگ فعلی', 'suggestions differ from current kerning'));
    body.querySelector('#okList').innerHTML = rows.length ? card('📋 ' + T('پیشنهادها', 'Suggestions') + ' (' + T('۴۰۰ مورد اول', 'first 400') + ')', '', '<div class="row">' + btn('okAll', T('انتخاب همه', 'Select all')) + btn('okNone', T('هیچ', 'None')) + btn('okApply', '✔ ' + T('اعمال انتخاب‌شده‌ها', 'Apply selected'), true) + '</div>' + table(['', T('جفت', 'Pair'), T('فعلی', 'Current'), T('پیشنهاد', 'Suggested')], rows.slice(0, 400).map(function (p, i) { return ['<input type="checkbox" data-op="' + i + '" checked>', esc(K.gname(p.a) + ' + ' + K.gname(p.b)), p.cur, '<b>' + p.value + '</b>']; })), 'okAOut') : '';
    var ba = body.querySelector('#okApply'); if (!ba) return;
    body.querySelector('#okAll').onclick = function () { body.querySelectorAll('[data-op]').forEach(function (c) { c.checked = true; }); }; body.querySelector('#okNone').onclick = function () { body.querySelectorAll('[data-op]').forEach(function (c) { c.checked = false; }); };
    ba.onclick = guard(function () { var lay2 = FS.layout.open(f), prev = [], n = 0; body.querySelectorAll('[data-op]').forEach(function (c) { if (!c.checked) return; var p = rows[+c.dataset.op]; prev.push([p.a, p.b, FS.layout.getKern(lay2.GPOS, p.a, p.b).total]); FS.layout.setKern(lay2.GPOS, p.a, p.b, p.value); n++; }); FS.layout.commit(f); K.touchLayout(); OKPREV = prev; say(m, 'okAOut', '✔ ' + n + ' ' + T('جفت اعمال شد (برای بازگردانی از دکمهٔ بالا)', 'pairs applied (use the revert button above)')); });
  });
  body.querySelector('#okRev').onclick = guard(function () { if (!OKPREV || !OKPREV.length) { say(m, 'okOut', T('چیزی برای بازگردانی نیست', 'Nothing to revert')); return; } var lay = FS.layout.open(f); OKPREV.forEach(function (p) { FS.layout.setKern(lay.GPOS, p[0], p[1], p[2]); }); FS.layout.commit(f); K.touchLayout(); say(m, 'okOut', '✔ ' + OKPREV.length + ' ' + T('جفت بازگردانده شد', 'pairs reverted')); OKPREV = null; });
  body.querySelector('#okCls').onclick = guard(function () {
    var l = K.textToGlyphs(f, body.querySelector('#okL').value), r = K.textToGlyphs(f, body.querySelector('#okR').value), gl = FS.eng.suggestClasses(f, l, 'first', {}), gr = FS.eng.suggestClasses(f, r, 'second', {}); var fmt = function (gs) { return gs.map(function (g) { return '<div dir="ltr">[' + esc(g.map(K.gname).join(' ')) + ']</div>'; }).join('') || '—'; };
    body.querySelector('#okList').innerHTML = card('🧩 ' + T('کلاس‌های پیشنهادی', 'Suggested classes'), T('گلیف‌هایی که لبهٔ جوهرشان شبیه است. در ماتریس کلاس‌دار از آن‌ها استفاده کنید.', 'Glyphs with similar ink edges; use them in the class matrix.'), '<b>' + T('گلیف اول (لبهٔ راست)', 'First glyph (right edge)') + '</b>' + fmt(gl) + '<b>' + T('گلیف دوم (لبهٔ چپ)', 'Second glyph (left edge)') + '</b>' + fmt(gr));
  });
}

/* ====================================================================== Glyph Similarity */
function openSimilar() {
  var L = K.lab('🧿 ' + T('یابندهٔ شباهت و گلیف تکراری', 'Glyph Similarity / Duplicate Finder'), '', 'gs'); if (!L) return; var m = L.m, body = L.body, f = S.font, res = null;
  body.innerHTML = card('🔍 ' + T('اسکن', 'Scan'), T('تکراری دقیق، تقریباً-تکراری، آینه/چرخشی و گلیف‌هایی که می‌توانند component شوند را پیدا می‌کند (مقایسه روی هندسهٔ واقعی، نه نام).', 'Finds exact duplicates, near duplicates, mirrored/rotated glyphs and glyphs that can become components (geometry-based).'),
    '<div class="row">' + field('gsNear', T('تلورانس تقریبی (×UPM)', 'Near tolerance (×UPM)'), '0.004', 'step="0.001" style="width:100px"') + btn('gsRun', '🔍 ' + T('اسکن', 'Scan'), true) + '</div>', 'gsOut') + '<div id="gsRes"></div>';
  body.querySelector('#gsRun').onclick = guard(async function () {
    await A.busy(T('در حال اسکن شباهت…', 'Scanning…')); try { await new Promise(function (r) { setTimeout(r, 20); }); res = FS.eng.similar(f, { near: num(body.querySelector('#gsNear').value, 0.004) * f.upm }); } finally { await A.busy(''); }
    var gn = K.gname, link = function (gi) { return '<a href="#" data-go="' + gi + '">' + esc(gn(gi)) + '</a>'; };
    say(m, 'gsOut', res.exact.length + ' ' + T('گروه دقیق', 'exact groups') + ' · ' + res.near.length + ' ' + T('تقریبی', 'near') + ' · ' + res.mirror.length + ' ' + T('آینه/چرخش', 'mirror/rotate') + ' · ' + res.contains.length + ' ' + T('شامل-شدن', 'containment') + ' · ' + res.composable.length + ' ' + T('قابل component', 'composable'));
    var KIND = { mirrorH: T('آینهٔ افقی', 'mirror H'), mirrorV: T('آینهٔ عمودی', 'mirror V'), rot180: T('چرخش ۱۸۰°', 'rot 180°') };
    body.querySelector('#gsRes').innerHTML =
      (res.exact.length ? card('🟰 ' + T('تکراری دقیق', 'Exact duplicates'), '', table([T('گروه', 'Group')], res.exact.slice(0, 120).map(function (g) { return [g.map(link).join(' = ')]; }))) : '') +
      (res.near.length ? card('≈ ' + T('تقریباً تکراری', 'Near duplicates'), '', table([T('جفت', 'Pair'), T('بیشترین اختلاف', 'Max deviation')], res.near.slice(0, 150).map(function (x) { return [link(x.a) + ' ≈ ' + link(x.b), x.d.toFixed(1)]; }))) : '') +
      (res.mirror.length ? card('🪞 ' + T('آینه / چرخیده', 'Mirrored / rotated'), '', table([T('جفت', 'Pair'), T('نوع', 'Kind')], res.mirror.slice(0, 150).map(function (x) { return [link(x.a) + ' ↔ ' + link(x.b), KIND[x.kind]]; }))) : '') +
      (res.contains.length ? card('⊃ ' + T('گلیف کوچک داخل گلیف بزرگ', 'Small glyph inside big glyph'), T('مثلاً نقطه داخل حرف نقطه‌دار.', 'e.g. a dot inside a dotted letter.'), table([T('بزرگ', 'Big'), T('کوچک', 'Small'), 'dx,dy'], res.contains.slice(0, 150).map(function (x) { return [link(x.big), link(x.small), x.dx + ',' + x.dy]; }))) : '') +
      (res.composable.length ? card('🧬 ' + T('قابل تبدیل به composite', 'Convertible to composite'), T('برای تبدیل از «موتور Composite Glyph» استفاده کنید.', 'Use the Composite Glyph Engine to convert.'), table([T('گلیف', 'Glyph'), T('اجزا', 'Parts')], res.composable.slice(0, 120).map(function (x) { return [link(x.gi), esc(x.parts.map(function (p) { return p.n; }).join(' + '))]; }))) : '');
    body.querySelectorAll('a[data-go]').forEach(function (a) { a.onclick = function (e) { e.preventDefault(); S.gi = +a.dataset.go; m.remove(); A.go('edit'); }; });
  });
}

K.chain('ultra6', function (mm) {
  var d = document.createElement('details');
  d.innerHTML = '<summary>🧰 ' + T('Font Studio Ultra 6 — Subset · Composite · Diff · کرنینگ نوری · شباهت', 'Font Studio Ultra 6 — Subset · Composite · Diff · Optical Kerning · Similarity') + '</summary><div class="muted">' + T('Subsetter با بازنویسی GSUB/GPOS، موتور composite، مقایسهٔ نسخه‌ها، کرنینگ نوری و یابندهٔ گلیف‌های مشابه.', 'Subsetter with GSUB/GPOS rewriting, composite engine, version diff, optical kerning and similarity finder.') + '</div><div class="row"><button class="b p" id="u6ss">✂️ Subsetter</button><button class="b p" id="u6cg">🧬 Composite</button><button class="b p" id="u6df">🔀 Font Diff</button><button class="b p" id="u6ok">👁️ ' + T('کرنینگ نوری', 'Optical kerning') + '</button><button class="b p" id="u6gs">🧿 ' + T('شباهت گلیف‌ها', 'Similarity') + '</button></div>';
  mm.appendChild(d); d.querySelector('#u6ss').onclick = openSubset; d.querySelector('#u6cg').onclick = openComposite; d.querySelector('#u6df').onclick = openDiff; d.querySelector('#u6ok').onclick = openOptical; d.querySelector('#u6gs').onclick = openSimilar;
});
root.StudioUltra6 = { openSubset: openSubset, openComposite: openComposite, openDiff: openDiff, openOptical: openOptical, openSimilar: openSimilar };
})(window);
