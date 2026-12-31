/* Font Studio Ultra 5 (2.0.0) — Variable Font Lab · Kerning Class Matrix · Font Doctor · Persian Glyph Construction */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {}, A = root.StudioApp, K = FS.kit;
if (!A || !K) return;
var S = A.S, T = K.T, esc = K.esc, num = K.num, card = K.card, field = K.field, chk = K.chk, sel = K.sel, btn = K.btn, guard = K.guard, say = K.say, text = K.text, area = K.area, table = K.table;

/* ====================================================================== Variable Font Lab */
var DS = { axes: [], masters: [], instances: [], defIndex: 0, vec: null, sample: 'HBAaeoxS1', loc: {}, rtl: false };
root.StudioDS = DS;
var AX_PRESETS = { wght: { tag: 'wght', name: 'Weight', min: 400, def: 400, max: 700, map: '' }, wdth: { tag: 'wdth', name: 'Width', min: 75, def: 100, max: 100, map: '' }, slnt: { tag: 'slnt', name: 'Slant', min: -12, def: 0, max: 0, map: '' }, opsz: { tag: 'opsz', name: 'Optical size', min: 8, def: 14, max: 144, map: '' }, cust: { tag: 'CUST', name: 'Custom', min: 0, def: 0, max: 100, map: '' } };
var WNAMES = { 100: 'Thin', 200: 'ExtraLight', 300: 'Light', 400: 'Regular', 500: 'Medium', 600: 'SemiBold', 700: 'Bold', 800: 'ExtraBold', 900: 'Black' };
function parseMap(s) { var out = []; String(s || '').split(/[,;]+/).forEach(function (p) { var q = p.split(':'); if (q.length === 2 && isFinite(+q[0]) && isFinite(+q[1])) out.push([+q[0], +q[1]]); }); return out; }
function defLoc() { var o = {}; DS.axes.forEach(function (a) { o[a.tag] = a.def; }); return o; }
function toDS() {
  var axes = DS.axes.map(function (a) { return { tag: String(a.tag || 'XXXX').padEnd(4, ' ').slice(0, 4), name: a.name, min: +a.min, def: +a.def, max: +a.max, map: parseMap(a.map) }; });
  return { axes: axes, masters: DS.masters.map(function (m) { var l = {}; axes.forEach(function (a, i) { var v = m.loc[DS.axes[i].tag]; l[a.tag] = v === undefined ? a.def : +v; }); return { name: m.name, font: m.font, loc: l }; }), instances: DS.instances.map(function (i) { var l = {}; axes.forEach(function (a, k) { var v = i.loc[DS.axes[k].tag]; l[a.tag] = v === undefined ? a.def : +v; }); return { name: i.name, loc: l }; }), defIndex: DS.defIndex };
}
function openVFL(focus) {
  var L = K.lab('🎚️ ' + T('Variable Font Lab + مدیریت Master/Designspace', 'Variable Font Lab + Master/Designspace Manager'), '', 'vf'); if (!L) return; var m = L.m, body = L.body;
  var cv = null;
  function axisRows() { return DS.axes.map(function (a, i) { return '<tr><td><input data-ax="' + i + '" data-k="tag" value="' + esc(a.tag) + '" size="4" dir="ltr" maxlength="4"></td><td><input data-ax="' + i + '" data-k="name" value="' + esc(a.name) + '" size="10"></td><td><input data-ax="' + i + '" data-k="min" type="number" value="' + a.min + '" style="width:64px"></td><td><input data-ax="' + i + '" data-k="def" type="number" value="' + a.def + '" style="width:64px"></td><td><input data-ax="' + i + '" data-k="max" type="number" value="' + a.max + '" style="width:64px"></td><td><input data-ax="' + i + '" data-k="map" value="' + esc(a.map || '') + '" placeholder="avar: 0:0, 0.5:0.7, 1:1" dir="ltr" size="16"></td><td><button class="b" data-axdel="' + i + '">✕</button></td></tr>'; }).join(''); }
  function locInputs(o, kind, i) { return DS.axes.map(function (a) { return '<input data-' + kind + '="' + i + '" data-tag="' + esc(a.tag) + '" type="number" value="' + (o.loc[a.tag] === undefined ? a.def : o.loc[a.tag]) + '" style="width:62px" title="' + esc(a.tag) + '">'; }).join(' '); }
  function render() {
    var axHead = ['tag', T('نام', 'Name'), 'min', 'default', 'max', 'avar', ''].map(function (h) { return '<th style="text-align:start">' + h + '</th>'; }).join('');
    var mRows = DS.masters.map(function (mm, i) { return '<tr><td><input type="radio" name="vfdef" data-def="' + i + '"' + (i === DS.defIndex ? ' checked' : '') + '></td><td><input data-mn="' + i + '" value="' + esc(mm.name) + '" size="10"></td><td>' + locInputs(mm, 'ml', i) + '</td><td>' + mm.font.glyphs.length + '</td><td><button class="b" data-mdel="' + i + '">✕</button> <button class="b" data-mrest="' + i + '" title="' + T('بازگرداندن طرح این master به ویرایشگر', 'Restore this master into the editor') + '">↩</button></td></tr>'; }).join('');
    var iRows = DS.instances.map(function (o, i) { return '<tr><td><input data-in="' + i + '" value="' + esc(o.name) + '" size="14"></td><td>' + locInputs(o, 'il', i) + '</td><td><button class="b" data-idel="' + i + '">✕</button> <button class="b" data-iuse="' + i + '">👁</button></td></tr>'; }).join('');
    var sl = DS.axes.map(function (a) { var v = DS.loc[a.tag] === undefined ? a.def : DS.loc[a.tag]; return '<label class="f">' + esc(a.name) + ' (' + esc(a.tag) + ') <b id="vfv_' + esc(a.tag) + '">' + v + '</b><input data-sl="' + esc(a.tag) + '" type="range" min="' + a.min + '" max="' + a.max + '" step="any" value="' + v + '"></label>'; }).join('');
    body.innerHTML =
      card('📏 ' + T('محورها (axes)', 'Axes'), T('محورهای استاندارد wght / wdth / slnt / opsz یا محور سفارشی (۴ نویسه). ستون avar نگاشت قطعه‌ای مختصات نرمال (۱- تا ۱) است.', 'Registered axes or custom (4-letter) axes. The avar column is a piecewise map on normalized coords (-1..1).'),
        '<div style="overflow:auto"><table style="width:100%;font-size:12px"><thead><tr>' + axHead + '</tr></thead><tbody>' + axisRows() + '</tbody></table></div><div class="row">' + Object.keys(AX_PRESETS).map(function (k) { return '<button class="b" data-addax="' + k + '">+ ' + k + '</button>'; }).join('') + '</div>') +
      card('🧩 ' + T('Masterها', 'Masters'), T('هر master یک فونت کامل با توپولوژی یکسان است (همان گلیف‌ها، همان تعداد کانتور/نقطه و نوع on/off). master پیش‌فرض (رادیو) باید در موقعیت default محورها باشد.', 'Each master is a complete font with identical topology. The default master (radio) sits at the axes defaults.'),
        '<div style="overflow:auto"><table style="width:100%;font-size:12px"><thead><tr><th></th><th>' + T('نام', 'Name') + '</th><th>' + DS.axes.map(function (a) { return esc(a.tag); }).join(' · ') + '</th><th>glyphs</th><th></th></tr></thead><tbody>' + mRows + '</tbody></table></div>' +
        '<div class="row">' + btn('vfCap', '📸 ' + T('ثبت فونت فعلی به‌عنوان master', 'Capture current font as master'), true) + btn('vfLoad', '📂 ' + T('بارگذاری master از فایل', 'Load master from file')) + '</div>', 'vfMOut') +
      card('🔍 ' + T('بررسی سازگاری و توپولوژی', 'Compatibility & topology'), T('تعداد گلیف، نام، کانتور، نقطه و نوع نقطه را بین مسترها مقایسه می‌کند. ساخت Variable Font بدون سازگاری کامل انجام نمی‌شود.', 'Compares glyph count, names, contours, points and on/off types between masters.'), btn('vfChk', T('بررسی', 'Check'), true), 'vfCOut') +
      card('🏷️ ' + T('Instanceهای نام‌گذاری‌شده', 'Named instances'), T('نمونه‌های مشخصی که در fvar ثبت می‌شوند (مثل Light / Bold).', 'Named instances stored in fvar (e.g. Light / Bold).'),
        '<div style="overflow:auto"><table style="width:100%;font-size:12px"><tbody>' + iRows + '</tbody></table></div><div class="row">' + btn('vfAddI', '+ ' + T('افزودن instance', 'Add instance')) + btn('vfAutoI', '✨ ' + T('ساخت خودکار از محور wght', 'Auto from wght axis')) + '</div>') +
      card('👁️ ' + T('تست instanceها قبل از export', 'Test instances before export'), T('درون‌یابی با همان مدل gvar؛ نمایش اولیه بدون shaping (اتصال حروف اعمال نمی‌شود).', 'Interpolated with the same variation model as gvar; unshaped preview.'),
        area('vfSample', T('متن نمونه', 'Sample text'), DS.sample, 2) + '<div class="row">' + chk('vfRtl', T('راست‌به‌چپ', 'Right-to-left'), DS.rtl) + btn('vfPrep', T('آماده‌سازی / به‌روزرسانی پیش‌نمایش', 'Prepare / refresh preview'), true) + '</div>' + sl +
        '<canvas id="vfCv" width="900" height="260" style="width:100%;max-height:200px;border:1px solid #8884;border-radius:8px;background:#fff"></canvas>', 'vfPOut') +
      card('⚙️ ' + T('ساخت Variable Font', 'Build Variable Font'), T('fvar + gvar + avar + HVAR + MVAR + STAT و نام‌های instance تولید می‌شود. نتیجه بدون تغییر در فونت ویرایش‌شدهٔ شما ذخیره می‌شود.', 'Writes fvar + gvar + avar + HVAR + MVAR + STAT and instance names. Your current font stays untouched.'), btn('vfBuild', '⚙️ ' + T('ساخت و دانلود (TrueType)', 'Build & download (TrueType)'), true) + (FS.cff2 ? btn('vfBuild2', '🅾️ ' + T('ساخت و دانلود (OpenType-CFF2، بزیهٔ مکعبی)', 'Build & download (OpenType-CFF2, cubic)')) : ''), 'vfBOut');
    cv = body.querySelector('#vfCv');
    if (DS.vec) drawPreview();
  }
  function drawPreview() {
    if (!cv || !DS.vec) return; var ds = toDS(), base = ds.masters[ds.defIndex].font, ctx = cv.getContext('2d'), W = cv.width, H = cv.height; ctx.fillStyle = '#fff'; ctx.fillRect(0, 0, W, H); ctx.fillStyle = '#111';
    var uni = K.idxByUni(base), chars = Array.from(DS.sample || '').filter(function (c) { return !/\n/.test(c); }), loc = {}; ds.axes.forEach(function (a, i) { var v = DS.loc[DS.axes[i].tag]; loc[a.tag] = v === undefined ? a.def : +v; });
    var sc = H * 0.55 / base.upm, x = DS.rtl ? W - 20 : 20, y = H * 0.72;
    chars.forEach(function (ch) { var gi = uni[ch.codePointAt(0)]; if (gi === undefined) return; var it = FS.vf.interpolate(ds, DS.vec, loc, gi), w = it.adv * sc; if (DS.rtl) x -= w; var d = FS.geom.pathD(it.contours, true, x, y, sc); ctx.fill(new Path2D(d)); if (!DS.rtl) x += w; });
  }
  body.addEventListener('change', function (e) {
    var t = e.target, d = t.dataset;
    if (d.ax !== undefined) { DS.axes[+d.ax][d.k] = (d.k === 'tag' || d.k === 'name' || d.k === 'map') ? t.value : num(t.value, 0); DS.vec = null; return; }
    if (d.mn !== undefined) { DS.masters[+d.mn].name = t.value; return; }
    if (d.ml !== undefined) { DS.masters[+d.ml].loc[d.tag] = num(t.value, 0); DS.vec = null; return; }
    if (d.def !== undefined) { DS.defIndex = +d.def; DS.vec = null; return; }
    if (d.in !== undefined) { DS.instances[+d.in].name = t.value; return; }
    if (d.il !== undefined) { DS.instances[+d.il].loc[d.tag] = num(t.value, 0); return; }
    if (t.id === 'vfSample') { DS.sample = t.value; drawPreview(); }
    if (t.id === 'vfRtl') { DS.rtl = t.checked; drawPreview(); }
  });
  body.addEventListener('input', function (e) { var t = e.target; if (t.dataset.sl) { DS.loc[t.dataset.sl] = +t.value; var b = body.querySelector('#vfv_' + t.dataset.sl); if (b) b.textContent = (+t.value).toFixed(1); drawPreview(); } if (t.id === 'vfSample') { DS.sample = t.value; drawPreview(); } });
  body.addEventListener('click', guard(async function (e) {
    var t = e.target.closest('button'); if (!t) return; var d = t.dataset;
    if (d.addax) { var p = JSON.parse(JSON.stringify(AX_PRESETS[d.addax])); if (DS.axes.some(function (a) { return a.tag === p.tag; }) && d.addax !== 'cust') { A.toast(T('این محور قبلاً هست', 'Axis already exists')); return; } if (d.addax === 'cust') p.tag = 'CST' + (DS.axes.length + 1); DS.axes.push(p); DS.masters.forEach(function (mm) { mm.loc[p.tag] = p.def; }); DS.instances.forEach(function (o) { o.loc[p.tag] = p.def; }); DS.vec = null; render(); return; }
    if (d.axdel !== undefined) { var ax = DS.axes.splice(+d.axdel, 1)[0]; DS.masters.forEach(function (mm) { delete mm.loc[ax.tag]; }); DS.vec = null; render(); return; }
    if (d.mdel !== undefined) { DS.masters.splice(+d.mdel, 1); if (DS.defIndex >= DS.masters.length) DS.defIndex = 0; DS.vec = null; render(); return; }
    if (d.idel !== undefined) { DS.instances.splice(+d.idel, 1); render(); return; }
    if (d.iuse !== undefined) { var inst = DS.instances[+d.iuse]; DS.axes.forEach(function (a) { DS.loc[a.tag] = inst.loc[a.tag] === undefined ? a.def : inst.loc[a.tag]; }); render(); return; }
    if (d.mrest !== undefined) {
      var mf = DS.masters[+d.mrest].font; if (mf.glyphs.length !== S.font.glyphs.length) { A.toast(T('تعداد گلیف‌ها یکسان نیست', 'Glyph count differs')); return; }
      var res = await K.runItems(S.font.glyphs.map(function (_, i) { return i; }), function (g, gi) { var s = mf.glyphs[gi]; g.contours = JSON.parse(JSON.stringify(s.contours)); g.adv = s.adv; return 1; }, T('بازگردانی master…', 'Restoring master…')); say(m, 'vfMOut', res.changed + ' ' + T('گلیف بازگردانی شد (قابل Undo)', 'glyphs restored (undoable)')); return;
    }
    switch (t.id) {
      case 'vfCap': { if (!DS.axes.length) { A.toast(T('اول حداقل یک محور بسازید', 'Add an axis first')); return; } var nm = 'Master ' + (DS.masters.length + 1); DS.masters.push({ name: nm, font: K.cloneFont(S.font), loc: defLoc() }); DS.vec = null; render(); say(m, 'vfMOut', T('از فونت فعلی ثبت شد؛ موقعیت را در جدول تنظیم کنید.', 'Captured; set its location in the table.')); break; }
      case 'vfLoad': { var pk = await K.pickBytes(); if (!pk) break; var f = FS.sfnt.loadFont(pk.bytes.buffer.slice(pk.bytes.byteOffset, pk.bytes.byteOffset + pk.bytes.byteLength)); DS.masters.push({ name: pk.name.replace(/\.\w+$/, ''), font: f, loc: defLoc() }); DS.vec = null; render(); break; }
      case 'vfChk': {
        if (DS.masters.length < 2) { say(m, 'vfCOut', T('حداقل دو master لازم است.', 'At least two masters needed.')); break; }
        var iss = FS.vf.checkCompat(toDS()); say(m, 'vfCOut', iss.length ? '<b style="color:#c33">' + iss.length + ' ' + T('مشکل سازگاری', 'compatibility issues') + '</b>' + table([T('master', 'Master'), T('گلیف', 'Glyph'), T('مشکل', 'Issue')], iss.slice(0, 200).map(function (x) { return [esc(x.master), esc(x.glyph), esc(x.msg)]; })) : '✔ ' + T('همهٔ masterها کاملاً سازگارند', 'All masters are fully compatible')); break;
      }
      case 'vfAddI': DS.instances.push({ name: 'Instance ' + (DS.instances.length + 1), loc: defLoc() }); render(); break;
      case 'vfAutoI': {
        var wa = DS.axes.filter(function (a) { return a.tag === 'wght'; })[0]; if (!wa) { A.toast(T('محور wght تعریف نشده', 'No wght axis')); break; }
        Object.keys(WNAMES).map(Number).forEach(function (w) { if (w >= wa.min && w <= wa.max && !DS.instances.some(function (o) { return o.loc.wght === w; })) { var l = defLoc(); l.wght = w; DS.instances.push({ name: WNAMES[w], loc: l }); } }); render(); break;
      }
      case 'vfPrep': { if (DS.masters.length < 2) { say(m, 'vfPOut', T('حداقل دو master لازم است.', 'At least two masters needed.')); break; } var iss2 = FS.vf.checkCompat(toDS()); if (iss2.length) { say(m, 'vfPOut', T('ابتدا ناسازگاری‌ها را رفع کنید (بررسی سازگاری).', 'Fix compatibility first.')); break; } await A.busy(T('آماده‌سازی مدل تغییر…', 'Preparing variation model…')); try { DS.vec = FS.vf.prepare(toDS()); } finally { await A.busy(''); } drawPreview(); say(m, 'vfPOut', '✔ ' + T('آماده است؛ لغزنده‌ها را حرکت دهید.', 'Ready; move the sliders.')); break; }
      case 'vfBuild2': {
        var ds2 = toDS(); if (ds2.masters.length < 2) { say(m, 'vfBOut', T('حداقل دو master لازم است.', 'At least two masters needed.')); break; }
        var def2 = ds2.masters[ds2.defIndex], bad2 = ds2.axes.filter(function (a) { return def2.loc[a.tag] !== a.def; }); if (bad2.length) { say(m, 'vfBOut', '<b style="color:#c33">' + T('master پیش‌فرض باید روی default همهٔ محورها باشد: ', 'The default master must sit at the default of every axis: ') + bad2.map(function (a) { return esc(a.tag); }).join(', ') + '</b>'); break; }
        await A.busy(T('در حال ساخت Variable Font (CFF2)…', 'Building variable font (CFF2)…'));
        var r2; try { r2 = FS.cff2.buildVariable(ds2, {}); } catch (e) { await A.busy(''); if (e.issues) { say(m, 'vfBOut', '<b style="color:#c33">' + T('توپولوژی بزیه در masterها یکسان نیست', 'Bézier topology differs between masters') + '</b>' + table([T('master', 'Master'), T('گلیف', 'Glyph'), T('مشکل', 'Issue')], e.issues.slice(0, 100).map(function (x) { return [esc(x.master), esc(x.glyph), esc(x.msg)]; }))); break; } throw e; }
        await A.busy(''); await K.download(r2.bytes, K.sanitizeName(A.fam()) + '-VF-CFF2.otf', 'font/otf');
        say(m, 'vfBOut', '✔ ' + T('ساخته شد (CFF2): ', 'Built (CFF2): ') + (r2.bytes.length / 1024).toFixed(1) + ' KB · ' + ds2.axes.length + ' axes · ' + ds2.masters.length + ' masters · ' + r2.regions + ' regions'); break;
      }
      case 'vfBuild': {
        var ds = toDS(); if (ds.masters.length < 2) { say(m, 'vfBOut', T('حداقل دو master لازم است.', 'At least two masters needed.')); break; }
        var def = ds.masters[ds.defIndex], bad = ds.axes.filter(function (a) { return def.loc[a.tag] !== a.def; }); if (bad.length) { say(m, 'vfBOut', '<b style="color:#c33">' + T('master پیش‌فرض باید روی default همهٔ محورها باشد: ', 'The default master must sit at the default of every axis: ') + bad.map(function (a) { return esc(a.tag); }).join(', ') + '</b>'); break; }
        await A.busy(T('در حال ساخت Variable Font…', 'Building variable font…'));
        var r; try { r = FS.vf.buildBytes(ds, {}); } catch (e) { await A.busy(''); if (e.issues) { say(m, 'vfBOut', '<b style="color:#c33">' + T('masterها سازگار نیستند', 'Masters not compatible') + '</b>' + table([T('master', 'Master'), T('گلیف', 'Glyph'), T('مشکل', 'Issue')], e.issues.slice(0, 100).map(function (x) { return [esc(x.master), esc(x.glyph), esc(x.msg)]; }))); break; } throw e; }
        await A.busy(''); await K.download(r.bytes, K.sanitizeName(A.fam()) + '-VF.ttf', 'font/ttf');
        say(m, 'vfBOut', '✔ ' + T('ساخته شد: ', 'Built: ') + (r.bytes.length / 1024).toFixed(1) + ' KB · ' + ds.axes.length + ' axes · ' + ds.masters.length + ' masters · ' + ds.instances.length + ' instances'); break;
      }
    }
  }));
  render();
}

/* ====================================================================== Kerning Class Matrix */
function openKC() {
  var L = K.lab('🧮 ' + T('ماتریس کرنینگ کلاس‌دار', 'Kerning Class Matrix'), '', 'kc'); if (!L) return; var m = L.m, body = L.body, f = S.font;
  var lay = FS.layout.open(f), G = lay.GPOS, cur = null, subIdx = 0, undoStack = [];
  function classLookups() { var o = []; G.lookups.forEach(function (lk, i) { if (lk.type === 2 && lk.editable && lk.rules && lk.rules.classKern) o.push(i); }); return o; }
  function members(cd, c) { return Object.keys(cd).filter(function (g) { return cd[g] === c; }).map(Number); }
  function nm(g) { return f.glyphs[g] ? f.glyphs[g].name : '#' + g; }
  function renderTop() {
    var cl = classLookups();
    body.innerHTML = card('📋 ' + T('lookupهای کرنینگ کلاس‌دار', 'Class-kerning lookups'), T('lookup را انتخاب کنید یا یک lookup خالی بسازید. تغییر یک سلول روی همهٔ جفت‌های آن دو کلاس اثر می‌گذارد.', 'Pick a lookup or create an empty one. Editing a cell affects every pair of those two classes.'),
      '<div class="row">' + sel('kcLk', T('lookup', 'Lookup'), cl.map(function (i) { return [i, '#' + i + ' · ' + G.lookups[i].rules.classKern.length + ' subtable(s)']; }).concat([['new', '＋ ' + T('جدید', 'New')]]), cl.length ? cl[0] : 'new') + sel('kcSub', T('زیرجدول', 'Subtable'), [[0, '0']], 0) + btn('kcOpen', T('بارگذاری', 'Load'), true) + '</div>' +
      '<div class="row">' + btn('kcAuto', '🪄 ' + T('تبدیل جفت‌های تکراری به کلاس', 'Convert repeated pairs to classes')) + btn('kcRed', '🧹 ' + T('یافتن و حذف جفت‌های زائد', 'Find & remove redundant pairs')) + '</div>', 'kcTop') + '<div id="kcEd"></div>';
    var lk = body.querySelector('#kcLk'), sb = body.querySelector('#kcSub');
    function fillSub() { var v = lk.value; sb.innerHTML = v === 'new' ? '<option value="0">0</option>' : G.lookups[+v].rules.classKern.map(function (_, i) { return '<option value="' + i + '">' + i + '</option>'; }).join(''); }
    lk.onchange = fillSub; fillSub();
    body.querySelector('#kcOpen').onclick = guard(function () { var v = lk.value; if (v === 'new') { var idx = FS.layout.addLookup(G, 2, { classKern: [{ cov: [], cd1: {}, cd2: {}, c1n: 1, c2n: 1, vals: [0] }] }); FS.layout.addFeature(G, 'kern', [idx], null); cur = idx; subIdx = 0; } else { cur = +v; subIdx = +sb.value; } renderEd(); });
    body.querySelector('#kcAuto').onclick = guard(autoClasses); body.querySelector('#kcRed').onclick = guard(redundant);
  }
  function sub() { return G.lookups[cur].rules.classKern[subIdx]; }
  function renderEd() {
    var s = sub(), rows = [], c;
    function memTxt(cd, k) { var mm = members(cd, k).map(nm); return mm.join(' '); }
    var head = '<th></th>'; for (c = 0; c < s.c2n; c++) head += '<th style="min-width:70px"><div style="font-weight:normal;font-size:10px;max-width:90px;overflow:hidden">' + (c ? '<input data-r="' + c + '" value="' + esc(memTxt(s.cd2, c)) + '" style="width:84px" title="' + T('اعضای کلاس راست', 'Right class members') + '">' : T('سایر', 'other')) + '</div>' + c + '</th>';
    for (var r = 0; r < s.c1n; r++) { var tds = '<th><div style="font-size:10px">' + (r ? '<input data-l="' + r + '" value="' + esc(memTxt(s.cd1, r)) + '" style="width:84px" title="' + T('اعضای کلاس چپ', 'Left class members') + '">' : T('سایر', 'other')) + '</div>' + r + '</th>'; for (c = 0; c < s.c2n; c++) tds += '<td><input data-v="' + r + ':' + c + '" type="number" value="' + (s.vals[r * s.c2n + c] || 0) + '" style="width:62px"></td>'; rows.push('<tr>' + tds + '</tr>'); }
    body.querySelector('#kcEd').innerHTML = card('🧮 ' + T('ماتریس', 'Matrix') + ' (' + (s.c1n - 1) + '×' + (s.c2n - 1) + ')', T('ردیف = گلیف اول (چپ)، ستون = گلیف دوم (راست). مقادیر به واحد UPM.', 'Rows = first glyph, columns = second glyph; values in font units.'),
      '<div style="overflow:auto;max-height:420px"><table style="font-size:11px;border-collapse:collapse"><thead><tr>' + head + '</tr></thead><tbody>' + rows.join('') + '</tbody></table></div>' +
      '<div class="row">' + btn('kcAddL', '+ ' + T('کلاس چپ', 'Left class')) + btn('kcAddR', '+ ' + T('کلاس راست', 'Right class')) + field('kcDr', T('ردیف', 'Row'), '', 'style="width:70px"') + field('kcDc', T('ستون (خالی=کل ردیف)', 'Col (empty=whole row)'), '', 'style="width:90px"') + field('kcDv', 'Δ', '10', 'style="width:70px"') + btn('kcDapply', T('افزودن Δ', 'Add Δ')) + field('kcMul', T('ضرب در', 'Scale ×'), '1.1', 'step="0.05" style="width:70px"') + btn('kcMulGo', T('اعمال ضریب', 'Apply scale')) + '</div>' +
      '<div class="row">' + btn('kcSave', '💾 ' + T('اعمال روی GPOS', 'Commit to GPOS'), true) + '</div>', 'kcEdOut');
    var ed = body.querySelector('#kcEd');
    ed.onchange = function (e) {
      var t = e.target, d = t.dataset, s2 = sub();
      if (d.v) { var q = d.v.split(':'); s2.vals[q[0] * s2.c2n + +q[1]] = Math.round(num(t.value, 0)); G.lookups[cur].dirty = true; G.dirty = true; return; }
      if (d.l || d.r) { var side = d.l ? 'cd1' : 'cd2', k = +(d.l || d.r), names = K.namesToGlyphs(f, t.value), cd = s2[side]; Object.keys(cd).forEach(function (g) { if (cd[g] === k) delete cd[g]; }); names.forEach(function (g) { cd[g] = k; }); if (d.l) { var oldCov = {}; s2.cov.forEach(function (g) { oldCov[g] = 1; }); Object.keys(cd).forEach(function (g) { oldCov[g] = 1; }); s2.cov = Object.keys(oldCov).map(Number).sort(function (a, b) { return a - b; }); } G.lookups[cur].dirty = true; G.dirty = true; say(m, 'kcEdOut', names.length + ' ' + T('گلیف در کلاس', 'glyphs in class') + ' ' + k); }
    };
    function resize(addL, addR) { var s2 = sub(), nc1 = s2.c1n + addL, nc2 = s2.c2n + addR, nv = new Array(nc1 * nc2).fill(0); for (var a = 0; a < s2.c1n; a++) for (var b = 0; b < s2.c2n; b++) nv[a * nc2 + b] = s2.vals[a * s2.c2n + b] || 0; s2.c1n = nc1; s2.c2n = nc2; s2.vals = nv; G.lookups[cur].dirty = true; G.dirty = true; renderEd(); }
    ed.querySelector('#kcAddL').onclick = function () { resize(1, 0); }; ed.querySelector('#kcAddR').onclick = function () { resize(0, 1); };
    ed.querySelector('#kcDapply').onclick = function () { var s2 = sub(), r = parseInt(ed.querySelector('#kcDr').value, 10), c = ed.querySelector('#kcDc').value, dv = Math.round(num(ed.querySelector('#kcDv').value, 0)); if (!(r >= 0 && r < s2.c1n)) { say(m, 'kcEdOut', T('ردیف نامعتبر', 'Bad row')); return; } for (var cc = 0; cc < s2.c2n; cc++) { if (c !== '' && cc !== parseInt(c, 10)) continue; s2.vals[r * s2.c2n + cc] = (s2.vals[r * s2.c2n + cc] || 0) + dv; } G.lookups[cur].dirty = true; G.dirty = true; renderEd(); };
    ed.querySelector('#kcMulGo').onclick = function () { var s2 = sub(), k = num(ed.querySelector('#kcMul').value, 1); s2.vals = s2.vals.map(function (v) { return Math.round((v || 0) * k); }); G.lookups[cur].dirty = true; G.dirty = true; renderEd(); };
    ed.querySelector('#kcSave').onclick = guard(function () { FS.layout.commit(f); K.touchLayout(); lay = FS.layout.open(f); G = lay.GPOS; say(m, 'kcEdOut', '✔ ' + T('در GPOS ذخیره شد (با «ساخت فایل» در خروجی می‌آید)', 'Committed to GPOS (included on export)')); setTimeout(renderTop, 600); });
  }
  /* ---- تبدیل جفت‌ها به کلاس ---- */
  function collectPairs() {
    var pairs = {}, srcs = []; FS.layout.kernLookups(G).forEach(function (i) { var lk = G.lookups[i]; if (lk.editable && lk.rules && lk.rules.pairs) { srcs.push(i); Object.keys(lk.rules.pairs).forEach(function (k) { pairs[k] = (pairs[k] || 0) + lk.rules.pairs[k]; }); } });
    return { pairs: pairs, srcs: srcs };
  }
  function planClasses() {
    var P = collectPairs(), byA = {}; Object.keys(P.pairs).forEach(function (k) { var a = Math.floor(k / 65536), b = k % 65536; (byA[a] = byA[a] || {})[b] = P.pairs[k]; });
    var sigA = {}; Object.keys(byA).forEach(function (a) { var s = JSON.stringify(Object.keys(byA[a]).map(Number).sort(function (x, y) { return x - y; }).map(function (b) { return [b, byA[a][b]]; })); (sigA[s] = sigA[s] || []).push(+a); });
    var left = []; Object.keys(sigA).forEach(function (s) { if (sigA[s].length >= 2 && JSON.parse(s).length >= 2) left.push(sigA[s]); });
    return { P: P, byA: byA, left: left };
  }
  function autoClasses() {
    var pl = planClasses(); if (!pl.left.length) { say(m, 'kcTop', T('جفت تکراری قابل ادغام پیدا نشد (باید چند گلیف اول با کرنینگ یکسان باشند).', 'No mergeable repeated pairs found.')); return; }
    var leftOf = {}; pl.left.forEach(function (g, i) { g.forEach(function (a) { leftOf[a] = i + 1; }); });
    var rights = {}; pl.left.forEach(function (g, i) { Object.keys(pl.byA[g[0]]).forEach(function (b) { (rights[b] = rights[b] || []).push([i + 1, pl.byA[g[0]][b]]); }); });
    var sigB = {}; Object.keys(rights).forEach(function (b) { var s = JSON.stringify(rights[b].sort(function (x, y) { return x[0] - y[0]; })); (sigB[s] = sigB[s] || []).push(+b); });
    var cd1 = {}, cd2 = {}, rc = 0, rightClassVals = []; Object.keys(leftOf).forEach(function (a) { cd1[a] = leftOf[a]; });
    Object.keys(sigB).forEach(function (s) { rc++; sigB[s].forEach(function (b) { cd2[b] = rc; }); rightClassVals[rc] = JSON.parse(s); });
    var c1n = pl.left.length + 1, c2n = rc + 1, vals = new Array(c1n * c2n).fill(0); rightClassVals.forEach(function (arr, c) { arr.forEach(function (x) { vals[x[0] * c2n + c] = x[1]; }); });
    var covered = 0; pl.left.forEach(function (g) { g.forEach(function (a) { covered += Object.keys(pl.byA[a]).length; }); }); var cells = 0; vals.forEach(function (v) { if (v) cells++; });
    var ed = body.querySelector('#kcEd'); ed.innerHTML = card('🪄 ' + T('پیشنهاد تبدیل', 'Conversion preview'), T('جفت‌های هم‌ارز در ', 'Equivalent pairs in ') + pl.left.length + T(' کلاس چپ و ', ' left classes and ') + rc + T(' کلاس راست ادغام می‌شوند.', ' right classes get merged.'), '<div>' + covered + ' ' + T('جفت', 'pairs') + ' → ' + cells + ' ' + T('سلول ماتریس', 'matrix cells') + ' (' + Math.round(100 - 100 * cells / covered) + '%' + T(' کمتر', ' smaller') + ')</div><div class="row">' + btn('kcAutoGo', '✔ ' + T('اعمال تبدیل', 'Apply conversion'), true) + '</div>', 'kcAOut');
    ed.querySelector('#kcAutoGo').onclick = guard(function () {
      var cov = Object.keys(cd1).map(Number).sort(function (a, b) { return a - b; }), idx = FS.layout.addLookup(G, 2, { classKern: [{ cov: cov, cd1: cd1, cd2: cd2, c1n: c1n, c2n: c2n, vals: vals }] });
      var kfs = G.features.map(function (ft, i) { return ft.tag === 'kern' && !ft.deleted ? i : -1; }).filter(function (i) { return i >= 0; }); if (kfs.length) kfs.forEach(function (i) { if (G.features[i].lookups.indexOf(idx) < 0) G.features[i].lookups.push(idx); }); else FS.layout.addFeature(G, 'kern', [idx], null);
      var removed = 0; pl.P.srcs.forEach(function (i) { var pr = G.lookups[i].rules.pairs; Object.keys(pr).forEach(function (k) { var a = Math.floor(k / 65536); if (leftOf[a]) { delete pr[k]; removed++; } }); G.lookups[i].dirty = true; }); G.dirty = true;
      FS.layout.commit(f); K.touchLayout(); lay = FS.layout.open(f); G = lay.GPOS; say(m, 'kcAOut', '✔ ' + removed + ' ' + T('جفت حذف و در کلاس‌ها ذخیره شد', 'pairs replaced by classes')); setTimeout(renderTop, 800);
    });
  }
  function redundant() {
    var P = collectPairs(), classL = classLookups(), red = [], zero = [];
    Object.keys(P.pairs).forEach(function (k) { var a = Math.floor(k / 65536), b = k % 65536, v = P.pairs[k]; if (v === 0) { zero.push(k); return; } var cv = 0, has = false; classL.forEach(function (i) { var r = FS.layout.evalClassKern(G.lookups[i].rules.classKern, a, b); if (r !== null) { cv += r; has = true; } }); if (has && cv === v) red.push(k); });
    var ed = body.querySelector('#kcEd'); ed.innerHTML = card('🧹 ' + T('جفت‌های زائد', 'Redundant pairs'), T('جفت‌هایی که مقدارشان صفر است یا دقیقاً برابر مقدار کلاس‌دار موجود است.', 'Pairs that are zero or identical to what the class lookup already provides.'), '<div>' + red.length + ' ' + T('برابر کلاس', 'equal to class value') + ' · ' + zero.length + ' ' + T('صفر', 'zero') + '</div><div class="row">' + btn('kcRedGo', T('حذف همه', 'Remove all'), true) + '</div>', 'kcROut');
    ed.querySelector('#kcRedGo').onclick = guard(function () { var n = 0; P.srcs.forEach(function (i) { var pr = G.lookups[i].rules.pairs; red.concat(zero).forEach(function (k) { if (pr[k] !== undefined) { delete pr[k]; n++; } }); G.lookups[i].dirty = true; }); G.dirty = true; FS.layout.commit(f); K.touchLayout(); lay = FS.layout.open(f); G = lay.GPOS; say(m, 'kcROut', '✔ ' + n + ' ' + T('جفت حذف شد', 'pairs removed')); });
  }
  renderTop();
}

/* ====================================================================== Font Doctor */
function openDoctor() {
  var L = K.lab('🩺 Font Doctor — ' + T('پیش‌پرواز و رفع خودکار', 'Preflight & Auto-Fix'), '', 'fd'); if (!L) return; var m = L.m, body = L.body, f = S.font, issues = [], undoMetrics = null;
  var SEV = { err: ['#c33', T('خطا', 'Error')], warn: ['#d80', T('هشدار', 'Warning')], info: ['#58a', T('اطلاع', 'Info')] };
  body.innerHTML = card('🔬 ' + T('اسکن', 'Scan'), T('جهت کانتور، خودبرخوردی، نقطهٔ تکراری، کانتور ریز، مختصات حدی، extrema جاافتاده، advance نامعتبر، نام/یونیکد تکراری، .notdef، متریک OS/2 و hhea، ارجاع‌های خراب GSUB/GPOS، گلیف‌های یتیم و component شکسته.', 'Contour direction, self-intersection, duplicate points, tiny contours, extreme coords, missing extrema, invalid advance, duplicate names/unicodes, .notdef, OS/2 & hhea metrics, broken GSUB/GPOS refs, orphans and broken components.'), btn('fdScan', '🔬 ' + T('اسکن کامل', 'Full scan'), true), 'fdSum') + '<div id="fdList"></div><div id="fdFix"></div>';
  function summary() {
    var by = {}; issues.forEach(function (i) { var k = i.id; (by[k] = by[k] || { n: 0, sev: i.sev, fix: i.fix, msg: i.msg }).n++; });
    var rows = Object.keys(by).map(function (k) { var b = by[k]; return ['<span style="color:' + SEV[b.sev][0] + '">●</span> ' + SEV[b.sev][1], esc(k), b.n, b.fix ? '✔' : '—', esc(b.msg.slice(0, 70))]; });
    say(m, 'fdSum', issues.length ? '<b>' + issues.length + ' ' + T('مورد یافت شد', 'issues found') + '</b>' + table([T('شدت', 'Severity'), 'id', '#', T('رفع ایمن', 'Safe fix'), T('نمونه', 'Sample')], rows) : '✔ ' + T('هیچ مشکلی پیدا نشد', 'No issues found'));
    var list = issues.slice(0, 150).map(function (i) { return [i.gi >= 0 ? '<a href="#" data-go="' + i.gi + '">' + esc(K.gname(i.gi)) + '</a>' : '—', esc(i.id), esc(i.msg)]; });
    body.querySelector('#fdList').innerHTML = issues.length ? card('📋 ' + T('فهرست (۱۵۰ مورد اول؛ لمس = باز کردن گلیف)', 'List (first 150; tap = open glyph)'), '', table([T('گلیف', 'Glyph'), 'id', T('شرح', 'Details')], list)) : '';
    var fixable = issues.filter(function (i) { return i.fix; }), cnt = {}; fixable.forEach(function (i) { cnt[i.fix] = (cnt[i.fix] || 0) + 1; });
    body.querySelector('#fdFix').innerHTML = fixable.length ? card('🛠️ Fix All Safe — ' + T('پیش‌نمایش', 'Preview'), T('فقط اصلاحات ایمن؛ تغییرات گلیف‌ها با Undo برنمی‌گردد جز متریک که دکمهٔ جدا دارد (Undo همان Undo اصلی اپ است).', 'Only safe fixes; glyph changes are undoable with the app Undo.'),
      table([T('نوع رفع', 'Fix'), T('تعداد', 'Count')], Object.keys(cnt).map(function (k) { return [esc(k), cnt[k]]; })) + '<div class="row">' + Object.keys(cnt).map(function (k) { return chk('fdc_' + k, k, k !== 'extrema'); }).join('') + '</div><div class="row">' + btn('fdFixGo', '🛠️ ' + T('اجرای رفع ایمن', 'Apply safe fixes'), true) + btn('fdUndoM', '↶ ' + T('Undo متریک', 'Undo metrics')) + '</div>', 'fdFOut') : '';
    var go = body.querySelector('#fdFixGo'); if (go) go.onclick = guard(applyFix);
    var um = body.querySelector('#fdUndoM'); if (um) um.onclick = function () { if (undoMetrics) { undoMetrics(); undoMetrics = null; K.touchLayout(); say(m, 'fdFOut', T('متریک بازگردانده شد', 'Metrics restored')); } };
  }
  async function applyFix() {
    var chosen = {}; body.querySelectorAll('[id^=fdc_]').forEach(function (c) { if (c.checked) chosen[c.id.slice(4)] = 1; });
    var perGlyph = {}; issues.forEach(function (i) { if (i.fix && chosen[i.fix] && i.fix !== 'winMetrics' && i.gi >= 0) (perGlyph[i.gi] = perGlyph[i.gi] || []).push(i.fix); });
    var order = ['compBroken', 'badUni', 'dupUni', 'dupName', 'badName', 'dupPts', 'tiny', 'dir', 'extrema', 'adv'];
    var idx = Object.keys(perGlyph).map(Number).sort(function (a, b) { return a - b; });
    var res = await K.runItems(idx, function (g, gi) { var n = 0, fx = perGlyph[gi].filter(function (x, i, a) { return a.indexOf(x) === i; }).sort(function (a, b) { return order.indexOf(a) - order.indexOf(b); }); fx.forEach(function (id) { n += FS.eng.fixGlyph(f, gi, id); }); return n; }, T('رفع مشکل‌ها…', 'Fixing…'));
    var extra = ''; if (chosen.winMetrics && issues.some(function (i) { return i.fix === 'winMetrics'; })) { undoMetrics = FS.eng.fixFontMetrics(f); K.touchLayout(); extra = ' · ' + T('متریک win اصلاح شد', 'win metrics fixed'); }
    say(m, 'fdFOut', '✔ ' + res.changed + ' ' + T('گلیف اصلاح شد', 'glyphs fixed') + extra + (res.errors.length ? ' · ' + res.errors.length + ' ' + T('خطا', 'errors') : '') + ' — ' + T('دوباره اسکن کنید.', 'rescan to verify.'));
  }
  body.addEventListener('click', function (e) { var a = e.target.closest('a[data-go]'); if (a) { e.preventDefault(); S.gi = +a.dataset.go; m.remove(); A.go('edit'); } });
  body.querySelector('#fdScan').onclick = guard(async function () { await A.busy(T('در حال اسکن…', 'Scanning…')); try { await new Promise(function (r) { setTimeout(r, 30); }); issues = FS.eng.diagnose(f); } finally { await A.busy(''); } summary(); });
}

/* ====================================================================== Persian Glyph Construction */
function openPersian() {
  var L = K.lab('🧱 ' + T('موتور ساخت حروف فارسی/عربی', 'Persian/Arabic Glyph Construction Engine'), '', 'pe'); if (!L) return; var m = L.m, body = L.body, f = S.font;
  var dotGuess = '', dotScore = 1e9; f.glyphs.forEach(function (g) { if (g.contours.length !== 1 || /accent|above|below|combining|comb$/i.test(g.name) || !/(^|[_.])dot($|[_.])|nukta|point/i.test(g.name)) return; var b = FS.geo.bbox(g.contours); if (!b || b.x1 - b.x0 > f.upm * 0.2 || b.y1 - b.y0 > f.upm * 0.2) return; var sc = (/arabic|uni06|persian/i.test(g.name) ? 0 : 1e6) + g.name.length; if (sc < dotScore) { dotScore = sc; dotGuess = g.name; } });
  var recs = FS.fea.RECIPES.map(function (r) { return chk('peR' + r[0], String.fromCodePoint(r[0]) + ' ' + r[3] + (r[2] === 'a' ? '↑' : '↓') + ' (U+' + r[0].toString(16).toUpperCase() + ')', true); }).join('');
  body.innerHTML =
    card('⚙️ ' + T('تنظیمات', 'Settings'), T('هر حرف نقطه‌دار از «اسکلت بی‌نقطه» + گلیف نقطه ساخته می‌شود و به‌صورت composite واقعی ذخیره می‌شود؛ اسکلت‌ها با نام uniXXXX.init/medi/fina یا یونیکد پایه (مثل U+066E) پیدا می‌شوند.', 'Each dotted letter is built from a dotless skeleton + dot glyph and stored as a real composite. Skeletons are found as uniXXXX.init/medi/fina or by base codepoint (e.g. U+066E).'),
      text('peDot', T('نام گلیف نقطه', 'Dot glyph name'), dotGuess, 'arabic_dot') +
      '<div class="row">' + field('peScale', T('مقیاس نقطه', 'Dot scale'), '1', 'step="0.05" style="width:80px"') + field('peGap', T('فاصلهٔ نقطه‌ها (نسبت)', 'Dot gap ratio'), '0.35', 'step="0.05" style="width:90px"') + field('peClA', T('فاصلهٔ بالا (×UPM)', 'Clearance above'), '0.12', 'step="0.01" style="width:90px"') + field('peClB', T('فاصلهٔ پایین (×UPM)', 'Clearance below'), '0.07', 'step="0.01" style="width:90px"') + '</div>' +
      '<div class="row">' + sel('peAn', T('مرکز نقطه‌ها', 'Dot anchor'), [['centroid', T('مرکز جرم', 'Centroid')], ['bbox', T('مرکز کادر', 'Bbox center')], ['frac', T('کسر عرض', 'Width fraction')]], 'centroid') + field('peFrac', T('کسر عرض', 'Fraction'), '0.5', 'step="0.05" style="width:80px"') + '</div>' +
      '<div class="row">' + ['isol', 'init', 'medi', 'fina'].map(function (fm) { return field('peDx_' + fm, 'dx ' + fm, '0', 'style="width:70px"') + field('peDy_' + fm, 'dy ' + fm, '0', 'style="width:70px"'); }).join('') + '</div>' +
      '<details><summary>' + T('حروف', 'Letters') + '</summary><div class="row">' + recs + '</div></details>' +
      '<div class="row">' + chk('peOver', T('بازنویسی گلیف‌های موجود', 'Overwrite existing glyphs'), false) + chk('peFeat', T('ساخت خودکار ویژگی‌های isol/init/medi/fina', 'Auto-build isol/init/medi/fina features'), true) + '</div>' +
      '<div class="row">' + btn('pePrev', '👁️ ' + T('پیش‌نمایش طرح', 'Preview plan'), true) + btn('peGo', '🧱 ' + T('ساخت گلیف‌ها', 'Build glyphs')) + '</div>', 'peOut') + '<div id="peList"></div>';
  function opts() {
    var only = []; FS.fea.RECIPES.forEach(function (r) { if (body.querySelector('#peR' + r[0]).checked) only.push(r[0]); }); var dx = {}, dy = {}; ['isol', 'init', 'medi', 'fina'].forEach(function (fm) { dx[fm] = num(body.querySelector('#peDx_' + fm).value, 0); dy[fm] = num(body.querySelector('#peDy_' + fm).value, 0); });
    return { dot: body.querySelector('#peDot').value.trim(), scale: num(body.querySelector('#peScale').value, 1), gapRatio: num(body.querySelector('#peGap').value, 0.35), clearAbove: num(body.querySelector('#peClA').value, 0.12), clearBelow: num(body.querySelector('#peClB').value, 0.07), anchor: body.querySelector('#peAn').value, frac: num(body.querySelector('#peFrac').value, 0.5), dxForm: dx, dyForm: dy, overwrite: body.querySelector('#peOver').checked, only: only };
  }
  var plan = null;
  function preview() {
    try { plan = FS.fea.persianPlan(f, opts()); } catch (e) { say(m, 'peOut', '<b style="color:#c33">' + esc(e.message) + '</b>'); return; }
    say(m, 'peOut', plan.plan.length + ' ' + T('گلیف ساخته خواهد شد', 'glyphs will be built') + (plan.missing.length ? ' · <span style="color:#d80">' + T('اسکلت یافت نشد: ', 'Missing skeletons: ') + esc(plan.missing.join('، ')) + '</span>' : ''));
    body.querySelector('#peList').innerHTML = card('📋 ' + T('طرح', 'Plan'), '', table([T('گلیف', 'Glyph'), T('اسکلت', 'Skeleton'), T('نقطه‌ها (dx,dy)', 'Dots (dx,dy)')], plan.plan.map(function (p) { return [esc(p.name), esc(p.skeleton), p.dots.map(function (d) { return d.dx + ',' + d.dy; }).join(' · ') || '—']; })));
  }
  body.querySelector('#pePrev').onclick = guard(preview);
  body.querySelector('#peGo').onclick = guard(async function () {
    preview(); if (!plan || !plan.plan.length) return; var o = opts(), n = FS.fea.persianApply(f, plan), extra = '';
    if (body.querySelector('#peFeat').checked) { try { var fea = FS.fea.joiningFea(f, {}); if (fea) { var lay = FS.layout.open(f), r = FS.fea.compile(f, lay, fea, {}); FS.layout.commit(f); extra = ' · ' + T('ویژگی‌های اتصال: ', 'joining features: ') + r.stats.features + (r.errors.length ? ' (' + r.errors.length + ' ' + T('خطا', 'errors') + ')' : ''); } } catch (e) { extra = ' · ' + T('ویژگی‌ها ساخته نشد: ', 'features failed: ') + esc(e.message); } }
    S.ttf = null; S.dirty = true; try { A.Host.setUnsaved(true); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('ultra5.js', e); } S.gi = f.glyphs.findIndex(function (g) { return g.name === plan.plan[0].name; }); say(m, 'peOut', '✔ ' + n + ' ' + T('گلیف ساخته شد (composite)', 'glyphs built (composite)') + extra + ' — ' + T('برای دیدن در فهرست به تب «گلیف‌ها» بروید. (افزودن گلیف با Undo برنمی‌گردد.)', 'see them in the Glyphs tab (adding glyphs is not undoable).'));
    try { A.go('glyphs'); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('ultra5.js', e); }
  });
}

/* ====================================================================== پنل ابزارها */
K.chain('ultra5', function (mm) {
  var d = document.createElement('details');
  d.innerHTML = '<summary>🚀 ' + T('Font Studio Ultra 5 — Variable Font · کرنینگ کلاس‌دار · Font Doctor · حروف فارسی', 'Font Studio Ultra 5 — Variable Font · Class Kerning · Font Doctor · Persian Glyphs') + '</summary><div class="muted">' + T('ساخت Variable Font واقعی، ماتریس کرنینگ، پیش‌پرواز با رفع خودکار و موتور ساخت حروف فارسی.', 'Real variable fonts, kerning matrix, preflight with auto-fix and Persian glyph construction.') + '</div><div class="row"><button class="b p" id="u5vf">🎚️ Variable Font Lab</button><button class="b p" id="u5kc">🧮 ' + T('کرنینگ کلاس‌دار', 'Class kerning') + '</button><button class="b p" id="u5fd">🩺 Font Doctor</button><button class="b p" id="u5pe">🧱 ' + T('حروف فارسی', 'Persian glyphs') + '</button></div>';
  mm.appendChild(d); d.querySelector('#u5vf').onclick = function () { openVFL(); }; d.querySelector('#u5kc').onclick = openKC; d.querySelector('#u5fd').onclick = openDoctor; d.querySelector('#u5pe').onclick = openPersian;
});
root.StudioUltra5 = { openVFL: openVFL, openKC: openKC, openDoctor: openDoctor, openPersian: openPersian };
})(window);
