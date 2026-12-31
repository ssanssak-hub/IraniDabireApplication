/* رابط استودیو فونت: صفحه‌ها، اتصال به میزبان اندروید، تاریخچه، ذخیرهٔ خودکار */
(function () {
  'use strict';
  var FS = window.FS, H = window.FontStudioHost;
  var $ = function (id) { return document.getElementById(id); };

  /* ---------- میزبان (روی دسکتاپ بدون اندروید هم کار می‌کند؛ برای آزمایش) ---------- */
  var Host = H || (function () {
    var mem = {};
    return {
      info: { lang: 'fa', dark: false, colors: {}, launch: { action: 'none' }, apiVersion: 0 },
      pickFiles: function () { return new Promise(function (res) { var i = document.createElement('input'); i.type = 'file'; i.onchange = function () { var f = i.files[0]; if (!f) return res([]); res([{ name: f.name, size: f.size, _file: f }]); }; i.click(); }); },
      fetchBytes: function (u) { return u._file.arrayBuffer().then(function (b) { return new Uint8Array(b); }); },
      saveFile: function (data, name, mime) { var a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([data], { type: mime })); a.download = name; a.click(); return Promise.resolve({ saved: true, name: name }); },
      shareFile: function () { return Promise.resolve(false); },
      appFonts: { list: function () { return []; }, exportToStudio: function () { return Promise.reject(new Error('no host')); }, install: function () { return Promise.reject(new Error('no host')); } },
      ws: { list: function (d) { return Object.keys(mem).filter(function (k) { return k.indexOf((d ? d + '/' : '')) === 0; }).map(function (k) { return { name: k.split('/').pop(), isDir: false, size: mem[k].length, modified: 0 }; }); }, stat: function (p) { return { exists: !!mem[p] }; }, remove: function (p) { delete mem[p]; return true; }, put: function (p, d) { mem[p] = d; return Promise.resolve(true); }, read: function (p) { return Promise.resolve(mem[p]); }, putText: function () { return true; }, getText: function () { return null; } },
      toast: function (m) { toast(m); }, copyText: function (t) { navigator.clipboard && navigator.clipboard.writeText(t); }, openExternal: function (u) { window.open(u); }, haptic: function () { }, setUnsaved: function () { }, setBackHandler: function () { }, close: function () { }, openManager: function () { }, keepScreenOn: function () { }, on: function () { }
    };
  })();
  /* ---------- قابلیت‌های میزبان (Host.capabilities) ----------
     استودیو قابلیت‌ها را «تشخیص می‌دهد» و نبودن یکی را تحمل می‌کند؛ پس نسخهٔ جدید استودیو روی اپ قدیمی هم کار می‌کند.
     اپ‌های قدیمی تابع capabilities ندارند → فهرست پایهٔ hostApi=1 فرض می‌شود. */
  var CAPS = (function () {
    var list = null;
    try { var c = Host.capabilities && Host.capabilities(); if (c && c.features) list = c.features; } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('app.js', e); }
    if (!list) list = H ? ['pickFiles', 'saveFile', 'shareFile', 'appFonts.list', 'appFonts.export', 'appFonts.install', 'workspace', 'clipboard', 'openExternal', 'haptic', 'orientation', 'keepScreenOn', 'unsavedGuard', 'backHandler', 'manager'] : ['pickFiles', 'saveFile', 'workspace'];
    var set = {}; list.forEach(function (n) { set[n] = 1; });
    return { list: list, has: function (n) { return !!set[n]; } };
  })();
  var fa = (Host.info.lang || 'fa') === 'fa';
  function T(a, b) { return fa ? a : (b || a); }
  document.documentElement.dir = fa ? 'rtl' : 'ltr'; document.documentElement.lang = fa ? 'fa' : 'en';
  if (Host.info.dark) document.documentElement.setAttribute('data-dark', '1');
  (function () { var c = Host.info.colors || {}, r = document.documentElement.style; if (c.background) r.setProperty('--bg', c.background); })();

  /* ---------- وضعیت ---------- */
  var S = { font: null, name: '', meta: {}, hist: [], redo: [], tab: 'start', dirty: false, ttf: null, origBytes: null, page: 0, q: '', filter: 'all', ed: null, testGen: 0 };
  var PAGE = 96;

  function toast(m) { var t = $('toast'); t.textContent = m; t.hidden = false; clearTimeout(toast._t); toast._t = setTimeout(function () { t.hidden = true; }, 2600); }
  function busy(msg) { $('busy').hidden = !msg; $('busyMsg').textContent = msg || ''; return new Promise(function (r) { setTimeout(r, 30); }); }
  function esc(s) { return String(s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }
  function hex(n) { return n.toString(16).toUpperCase().padStart(4, '0'); }
  function modal(html, bind) { $('modalBox').innerHTML = html; $('modal').hidden = false; if (bind) bind($('modalBox')); }
  function closeModal() { $('modal').hidden = true; }
  $('modal').addEventListener('click', function (e) { if (e.target === $('modal')) closeModal(); });
  function ask(msg, yes, no) { return new Promise(function (res) { modal('<p>' + esc(msg) + '</p><div class="row"><button class="b p" id="mY">' + esc(yes || T('بله', 'Yes')) + '</button><button class="b" id="mN">' + esc(no || T('خیر', 'No')) + '</button></div>', function (b) { b.querySelector('#mY').onclick = function () { closeModal(); res(true); }; b.querySelector('#mN').onclick = function () { closeModal(); res(false); }; }); }); }
  function fail(e) { $('busy').hidden = true; console.error(e); modal('<h3 class="err">' + T('خطا', 'Error') + '</h3><p>' + esc(e && e.message || e) + '</p><button class="b" id="mFailOk">' + T('باشه', 'OK') + '</button>', function (b) { b.querySelector('#mFailOk').onclick = closeModal; }); }

  /* ---------- نام‌ها ---------- */
  function getName(id, lid) { lid = lid || 0x409; var r = S.font.names.filter(function (n) { return n.nid === id && n.pid === 3 && n.lid === lid; })[0]; return r ? r.str : ''; }
  function setName(id, val, lid) {
    lid = lid || 0x409; var f = S.font, r = f.names.filter(function (n) { return n.nid === id && n.pid === 3 && n.lid === lid; })[0];
    if (!val) { if (r) f.names.splice(f.names.indexOf(r), 1); return; }
    if (r) r.str = val; else f.names.push({ pid: 3, eid: 1, lid: lid, nid: id, str: val });
  }
  function fam() { return getName(1) || FS.io.famName(S.font); }

  /* ---------- تاریخچه / تغییر ---------- */
  function pushHistory(items) { S.hist.push(items); if (S.hist.length > 200) S.hist.shift(); S.redo = []; refreshUndo(); }
  function refreshUndo() { $('btnUndo').disabled = !S.hist.length; $('btnRedo').disabled = !S.redo.length; }
  function applyItems(items, useAfter) { items.forEach(function (it) { var g = S.font.glyphs[it.gi], old = g.name; FS.editor.restore(g, useAfter ? it.after : it.before); FS.names.renameRefs(S.font, old, g.name); }); if (S.tab === 'glyphs') setTimeout(viewGlyphs, 0); S.ttf = null; if (S.ed) { S.ed.sel = {}; S.ed.draw(); } changed(items[0].gi, true); }
  function undo() { var it = S.hist.pop(); if (!it) return; S.redo.push(it); applyItems(it.slice().reverse(), false); refreshUndo(); }
  function redo() { var it = S.redo.pop(); if (!it) return; S.hist.push(it); applyItems(it, true); refreshUndo(); }
  $('btnUndo').onclick = undo; $('btnRedo').onclick = redo;
  var asTimer = null, lastAS = 0;
  function changed(gi, structural) {
    S.ttf = null; S.dirty = true; Host.setUnsaved(true); refreshUndo();
    var g = S.font.glyphs[gi]; if (g) { var c = document.getElementById('cell' + gi); if (c) drawThumb(c.querySelector('canvas'), g); }
    if (S.tab === 'edit') updateEdHeader();
    clearTimeout(asTimer); var wait = S.font.glyphs.length > 3000 ? 20000 : 4000; asTimer = setTimeout(autosave, wait);
  }
  async function autosave() {
    if (!S.font || !S.dirty || !CAPS.has('workspace')) return;
    try { flushLayout(); await Host.ws.put('autosave/current.dfproj', FS.io.saveProject(S.font, S.meta)); Host.ws.putText('autosave/current.json', JSON.stringify({ name: S.name, family: fam(), glyphs: S.font.glyphs.length, at: Date.now() })); lastAS = Date.now(); } catch (e) { console.warn(e); }
  }
  if (Host.on) { Host.on('pause', function () { clearTimeout(asTimer); autosave(); }); }

  /* ---------- ساخت فونت خروجی (کش‌شده) ---------- */
  function flushLayout() { if (S.font && S.font._layout) { FS.layout.commit(S.font); } }
  function buildTtf() { flushLayout(); if (!S.ttf) S.ttf = FS.sfnt.buildFont(S.font); return S.ttf; }

  /* ---------- باز کردن / ساختن ---------- */
  function openFont(font, name, orig, meta) {
    S.font = font; S.name = name || fam() || 'font'; S.meta = meta || {}; S.hist = []; S.redo = []; S.ttf = null; S.origBytes = orig || null; S.page = 0; S.q = ''; S.dirty = false;
    font.origIds = font.origIds || font.glyphs.map(function (_, i) { return i; });
    refreshUndo(); Host.setUnsaved(false);
    var important = (font.warnings || []).filter(function (w) { return w.indexOf('هینتینگ') < 0; });
    if (important.length) setTimeout(function () { modal('<h3>' + T('نکته', 'Notes') + '</h3><ul>' + important.map(function (w) { return '<li>' + esc(w) + '</li>'; }).join('') + '</ul><button class="b" id="mNoteOk">' + T('باشه', 'OK') + '</button>', function (b) { b.querySelector('#mNoteOk').onclick = closeModal; }); }, 200);
    go('glyphs');
    if (FS.glyphPreview && FS.glyphPreview.load) {
    var _gpT = 0;
    FS.glyphPreview.onUpdate = function () { clearTimeout(_gpT); _gpT = setTimeout(function () { if (S.tab === 'glyphs') viewGlyphs(); else if (S.tab === 'edit' && S.ed) S.ed.draw(); }, 60); };
    FS.glyphPreview.load().then(function () { if (S.tab === 'glyphs') viewGlyphs(); else if (S.ed) S.ed.draw(); }).catch(function () {});
    }
  }
  async function openBytes(u8, name) {
    await busy(T('در حال خواندن فونت…', 'Reading font…'));
    try { var r = await FS.io.openAny(u8, name); $('busy').hidden = true; openFont(r.font, (name || 'font').replace(/\.[^.]+$/, ''), r.via === 'project' ? null : u8, r.meta); }
    catch (e) { fail(e); }
  }
  async function pickAndOpen() {
    var files = await Host.pickFiles({ multiple: false }); if (!files.length) return;
    var f = files[0], u8 = await Host.fetchBytes(f.url || f); openBytes(u8, f.name);
  }
  async function openAppFont(name) {
    await busy(T('در حال باز کردن فونت اپلیکیشن…', 'Opening the app font…'));
    try { var r = await Host.appFonts.exportToStudio(name); $('busy').hidden = true; await openBytes(r.bytes, r.name); S.meta.fromApp = name; } catch (e) { fail(e); }
  }

  var PRESETS = [
    ['latin', 'لاتین و علائم پایه', function () { var a = []; for (var c = 0x21; c <= 0x7E; c++) a.push(c); return a; }],
    ['arabic', 'عربی/فارسی پایه', function () { var a = []; for (var c = 0x0600; c <= 0x06FF; c++) a.push(c); return a; }],
    ['persian', 'فارسی تکمیلی', function () { return [0x067E,0x0686,0x0698,0x06A9,0x06AF,0x06CC,0x06F0,0x06F1,0x06F2,0x06F3,0x06F4,0x06F5,0x06F6,0x06F7,0x06F8,0x06F9,0x200C,0x200D]; }],
    ['pua', 'محدودهٔ کاربر خصوصی پایه', function () { var a = []; for (var c = 0xE000; c <= 0xE0FF; c++) a.push(c); return a; }]
  ];
var UNICODE_GROUPS = [["latin-basic","لاتین پایه","0041-005A,0061-007A,0021-007E"],["latin-1","لاتین-۱ و علائم","0080-00FF"],["latin-ext-a","لاتین گسترده A","0100-017F"],["latin-ext-b","لاتین گسترده B","0180-024F"],["ipa","افزونه‌های آوانگاری IPA","0250-02AF"],["spacing-mod","اصلاح‌کننده‌ها","02B0-02FF"],["combining","علائم ترکیبی","0300-036F"],["greek","یونانی و قبطی","0370-03FF"],["cyrillic","سیریلیک","0400-04FF"],["armenian","ارمنی","0530-058F"],["hebrew","عبری","0590-05FF"],["arabic","عربی","0600-06FF"],["persian-core","فارسی (حروف و ارقام)","067E-06FF,200C-200D"],["syriac","سریانی","0700-074F"],["thaana","تانا","0780-07BF"],["nko","ان‌کو","07C0-07FF"],["samaritan","سامری","0800-083F"],["mandaic","مندایی","0840-085F"],["devanagari","دِواناگری","0900-097F"],["bengali","بنگالی","0980-09FF"],["gurmukhi","گورموخی","0A00-0A7F"],["gujarati","گجراتی","0A80-0AFF"],["oriya","اُریا / اودیا","0B00-0B7F"],["tamil","تامیل","0B80-0BFF"],["telugu","تلوگو","0C00-0C7F"],["kannada","کانّادا","0C80-0CFF"],["malayalam","مالایالام","0D00-0D7F"],["sinhala","سینهالا","0D80-0DFF"],["thai","تایلندی","0E00-0E7F"],["lao","لائو","0E80-0EFF"],["tibetan","تبتی","0F00-0FFF"],["myanmar","میانماری","1000-109F"],["georgian","گرجی","10A0-10FF"],["hangul-jamo","جامو هانگول","1100-11FF"],["ethiopic","اتیوپیایی","1200-137F"],["cherokee","چروکی","13A0-13FF"],["canadian","هجایی بومی کانادا","1400-167F"],["ogham","اوغام","1680-169F"],["runic","رونیک","16A0-16FF"],["tagalog","تاگالوگ","1700-171F"],["hanunoo","هانونو","1720-173F"],["buhid","بوهید","1740-175F"],["tagbanwa","تاگبانوا","1760-177F"],["khmer","خمری","1780-17FF"],["mongolian","مغولی","1800-18AF"],["limbu","لیمبو","1900-194F"],["tai-le","تای‌له","1950-197F"],["new-tai-lue","تای لویی نو","1980-19DF"],["buginese","بوگینی","1A00-1A1F"],["balinese","بالیایی","1B00-1B7F"],["sundanese","سوندانی","1B80-1BBF"],["batak","باتاک","1BC0-1BFF"],["lepcha","لپچا","1C00-1C4F"],["ol-chiki","اول چیکی","1C50-1C7F"],["vedic","نشانه‌های ودایی","1CD0-1CFF"],["phonetic","افزونه آوانگاری","1D00-1D7F"],["letterlike","حروف اصلاح‌کننده آوانگاری","1D80-1DBF"],["musical","نمادهای موسیقی","1D100-1D1FF"],["ancient-greek","یونانی باستانی","1D200-1D24F"],["supp-math","عملگرهای ریاضی","1D400-1D7FF"],["glagolitic","گلاگولیتی","2C00-2C5F"],["coptic","قبطی","2C80-2CFF"],["georgian-supp","گرجی تکمیلی","2D00-2D2F"],["tifinagh","تیفیناغ","2D30-2D7F"],["ethiopic-supp","اتیوپیایی تکمیلی","2D80-2DDF"],["cjk","ایدئوگراف‌های CJK","3400-4DBF"],["yi","یی","A000-A4CF"],["lisu","لیسو","A4D0-A4FF"],["vai","وای","A500-A63F"],["cyrillic-ext","سیریلیک گسترده","A640-A69F"],["bamum","باموم","A6A0-A6FF"],["modifier-tone","اصلاح‌کننده آوا","A700-A71F"],["latin-ext-c","لاتین گسترده C","2C60-2C7F"],["latin-ext-d","لاتین گسترده D","A720-A7FF"],["syloti","سیلوتی ناگری","A800-A82F"],["phags-pa","فگس‌پا","A840-A87F"],["saurashtra","سائوراشترا","A880-A8DF"],["devanagari-ext","دِواناگری گسترده","A8E0-A8FF"],["kayah","کایاه","A900-A92F"],["rejang","رژانگ","A930-A95F"],["javanese","جاوه‌ای","A980-A9DF"],["cham","چام","AA00-AA5F"],["myanmar-ext","میانماری گسترده","AA60-AA7F"],["tai-viet","تای‌ویت","AA80-AADF"],["meetei","میته‌ای مایک","ABC0-ABFF"],["ethiopic-ext","اتیوپیایی گسترده","AB00-AB2F"],["hangul-syllables","هجاهای هانگول","AC00-D7AF"],["private-use","ناحیه خصوصی پایه","E000-F8FF"],["cjk-ext-a","CJK گسترده A","3400-4DBF"],["cjk-ext-b","CJK گسترده B","20000-2A6DF"],["cjk-ext-c","CJK گسترده C","2A700-2B73F"],["cjk-ext-d","CJK گسترده D","2B740-2B81F"],["cjk-ext-e","CJK گسترده E","2B820-2CEAF"],["cjk-ext-f","CJK گسترده F","2CEB0-2EBEF"],["cjk-ext-i","CJK گسترده I","2EBF0-2EE5F"],["cjk-compat","سازگاری CJK","F900-FAFF"],["halfwidth","نیم‌عرض و تمام‌عرض","FF00-FFEF"],["arabic-presentation","ارائه‌های عربی A","FB50-FDFF"],["arabic-presentation-b","ارائه‌های عربی B","FE70-FEFF"],["alphabetic-pres","ارائه‌های الفبایی","FB00-FB4F"],["vertical","فرم‌های عمودی","FE10-FE1F"],["combining-half","علائم ترکیبی نیم‌عرض","FE20-FE2F"],["small-form","فرم‌های کوچک","FE50-FE6F"],["specials","ویژه‌ها","FFF0-FFFF"],["linear-b","خط Linear B","10000-1007F"],["old-italic","ایتالیک باستان","10300-1032F"],["gothic","گوتیک","10330-1034F"],["old-persian","پارسی باستان","103A0-103DF"],["ugaritic","اوگاریتی","10380-1039F"],["old-south-arabian","عربی جنوبی باستان","10A60-10A7F"],["avestan","اوستایی","10B00-10B3F"],["inscriptional-parthian","پارتی کتیبه‌ای","10B40-10B5F"],["inscriptional-pahlavi","پهلوی کتیبه‌ای","10B60-10B7F"],["old-turkic","ترکی باستان","10C00-10C4F"],["brahmi","براهمی","11000-1107F"],["kharoshthi","خروشتی","10A00-10A5F"],["sogdian","سغدی","10F30-10F6F"],["old-sogdian","سغدی باستان","10F00-10F2F"],["manichaean","مانی","10AC0-10AFF"],["nabataean","نَبَطی","10880-108AF"],["palmyrene","پالمیری","10860-1087F"],["hatran","حَطرانی","108E0-108FF"],["elymaic","عیلامی","10FE0-10FFF"],["phoенician","فینیقی","10900-1091F"],["imperial-aramaic","آرامی شاهنشاهی","10840-1085F"],["psalter-pahlavi","پهلوی زبور","10B80-10BAF"],["old-hungarian","مجاری باستان","10C80-10CFF"],["chorasmian","خوارزمی","10FB0-10FDF"],["yezidi","ایزدی","10E80-10EBF"],["mro","Mro","16A40-16A6F"],["bassa","باسا وا","16AD0-16AFF"],["duployan","دوپلویان","1BC00-1BC9F"],["shorthand","علائم شورت‌هند","1BCA0-1BCAF"],["deseret","دزرت","10400-1044F"],["osage","اوساژ","104B0-104FF"],["elbasan","الباسانی","10500-1052F"],["caucasian-albanian","آلبانیایی قفقازی","10530-1056F"],["linear-a","Linear A","10600-1077F"],["lydian","لیدیایی","10920-1093F"],["carian","کاریایی","102A0-102DF"],["lycian","لیکیایی","10280-1029F"],["anatolian","هیروگلیف آناتولیایی","14400-1467F"],["egyptian","هیروگلیف مصری","13000-1342F"],["cuneiform","میخی","12000-123FF"],["mayan","اعداد مایایی","1D2E0-1D2FF"],["mathematical","نمادهای ریاضی","1D400-1D7FF"],["symbols","نمادها و پیکتوگرام‌ها","1F000-1FAFF"],["variation","انتخابگرهای تغییر شکل","FE00-FE0F"],["tags","برچسب‌های یونیکد","E0000-E007F"],["emoji","نمادها و ایموجی‌های اصلی","1F000-1FAFF"],["music","نمادهای موسیقی تکمیلی","1D100-1D1FF"],["ancient","خطوط تاریخی تکمیلی","10300-1032F,10330-1034F,10380-1039F,103A0-103DF,10400-1044F,10840-1085F,10860-108AF,108E0-108FF,10900-1093F,10A00-10A7F,10B00-10B7F,10C00-10CFF,10F00-10FFF"]];

  function parseUnicodeRanges(text) {
    var out = [], seen = {};
    String(text || '').split(/[,\s]+/).filter(Boolean).forEach(function (token) {
      var p = token.replace(/^U\+/i, '').split('-'), a = parseInt(p[0], 16), b = p.length > 1 ? parseInt(p[1], 16) : a;
      if (!isFinite(a) || !isFinite(b) || a < 0 || b > 0x10FFFF || b < a) return;
      for (var u = a; u <= b; u++) if (!seen[u]) { seen[u] = 1; out.push(u); }
    });
    return out;
  }
  function rangesLabel(r) {
    return r.split(',').map(function (x) { var p = x.split('-'); return 'U+' + p[0] + (p[1] ? '–U+' + p[1] : ''); }).join('، ');
  }
  function previewSettingsDialog() {
    var gp = (window.FS && FS.glyphPreview) ? FS.glyphPreview.get() : { type: 'default', family: 'system-ui, sans-serif' };
    var appFonts = [];
    try { if (CAPS.has('appFonts.list')) appFonts = Host.appFonts.list() || []; } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('app.js', e); }
    var defaultOpt = '<option value="__APP_DEFAULT__" ' + (gp.type === 'default' ? 'selected' : '') + '>⭐ ' + T('فونت پیش‌فرض اپلیکیشن', 'Application default font') + '</option>';
    function optOf(f) {
      var canRender = !!(f.renderable && Host.appFonts && typeof Host.appFonts.renderGlyphs === 'function'), locked = !f.exportable && !canRender;
      return '<option value="' + esc(f.name) + '" ' + (locked ? 'disabled ' : '') + (gp.type === 'app' && gp.name === f.name ? 'selected' : '') + '>' + (locked ? '🔒 ' : (!f.exportable ? '🖼 ' : '')) + esc(f.display || f.name) + (f.isDefault ? ' ⭐' : '') + (f.isSelected ? ' ★' : '') + '</option>';
    }
    var groups = [['bundled', T('فونت‌های همراه برنامه', 'Fonts bundled with the app')], ['downloaded', T('فونت‌های دانلودشده 🔒 (رمزنگاری‌شده؛ استودیو به آن‌ها دسترسی ندارد)', 'Downloaded fonts 🔒 (encrypted; not available to the studio)')], ['custom', T('فونت‌های من', 'My fonts')]];
    var appOpts = defaultOpt + groups.map(function (gr) {
      var items = appFonts.filter(function (f) { return f.kind === gr[0]; });
      return items.length ? '<optgroup label="' + esc(gr[1]) + '">' + items.map(optOf).join('') + '</optgroup>' : '';
    }).join('');
    modal('<h3>🔤 ' + T('پیش‌نمایش گلیف با فونت', 'Glyph preview font') + '</h3>' +
      '<div class="muted">' + T('شکل نویسهٔ گلیف با فونت مرجع نمایش داده می‌شود: هم در فهرست گلیف‌های بدون طرح، و هم داخل ویرایشگر (پررنگ برای گلیف خالی، کم‌رنگ و پشت طرح برای گلیف دارای طرح تا راهنمای طراحی باشد).', 'The glyph character is shown with the reference font: in the grid for glyphs without outlines, and inside the editor (strong for empty glyphs, faint behind your outline as a drawing guide).') + '</div>' +
      '<label class="f">' + T('فونت مرجع', 'Reference font') + '<select id="gpType"><option value="default">⭐ ' + T('فونت پیش‌فرض اپلیکیشن', 'Application default font') + '</option><option value="app">📦 ' + T('فونت‌های اپلیکیشن', 'App fonts') + '</option><option value="file">📂 ' + T('فایل فونت از حافظهٔ گوشی', 'Font file from the phone') + '</option><option value="device">📱 ' + T('فونت دستگاه / نام خانواده', 'Device font / family name') + '</option></select></label>' +
      '<div id="gpAppBox"><label class="f">' + T('فونت اپلیکیشن', 'App font') + '<select id="gpApp">' + appOpts + '</select></label><div class="muted">' + T('«فونت پیش‌فرض اپلیکیشن» همان فونت ⭐ همراه برنامه است. فونت‌های رمزنگاری‌شده (🖼) را خود اپلیکیشن رسم می‌کند و فقط تصویر نویسه‌ها به استودیو می‌رسد، نه فایل فونت.', 'The "application default font" is the bundled ⭐ font. Encrypted fonts (🖼) are drawn by the app itself; only glyph images reach the studio, never the font file.') + '</div></div>' +
      '<div id="gpFileBox"><button class="b" id="gpPick">📂 ' + T('انتخاب فایل فونت (TTF/OTF)', 'Choose a font file (TTF/OTF)') + '</button> <span id="gpPicked" class="muted" dir="ltr">' + esc(gp.type === 'file' ? gp.label : '') + '</span><div class="muted">' + T('برای فونت‌هایی که اپلیکیشن به استودیو نمی‌دهد (مثل فونت‌های دانلودیِ رمزنگاری‌شده) می‌توانید همان فونت را به‌صورت فایل انتخاب کنید. فایل در فضای کار استودیو نگه داشته می‌شود.', 'For fonts the app does not share with the studio (e.g. encrypted downloaded fonts) you can pick the same font as a file. It is kept in the studio workspace.') + '</div></div>' +
      '<div class="muted" id="gpDiag" dir="auto" style="margin-top:8px"></div>' +
      '<div id="gpDeviceBox"><label class="f">' + T('نام خانوادهٔ فونت نصب‌شده', 'Installed font family name') + '<input id="gpFamily" dir="ltr" value="' + esc(gp.type === 'device' ? gp.family : 'sans-serif') + '" placeholder="Noto Sans, Roboto, Vazirmatn …"></label>' +
      '<div class="muted">' + T('WebView نمی‌تواند فهرست کامل فونت‌های سیستم را از JavaScript استخراج کند؛ نام خانوادهٔ فونت نصب‌شده را می‌توانید وارد کنید.', 'WebView cannot enumerate every system font from JavaScript; enter the family name of an installed font.') + '</div></div>' +
      '<div class="row"><button class="b p" id="gpSave">' + T('ذخیره و فعال‌سازی', 'Save & activate') + '</button><button class="b" id="gpClose">' + T('بستن', 'Close') + '</button></div>',
      function (b) {
        var typ = b.querySelector('#gpType'), ab = b.querySelector('#gpAppBox'), db = b.querySelector('#gpDeviceBox'), fb = b.querySelector('#gpFileBox'), pickedFile = null;
        function sync() { var app = typ.value === 'app', device = typ.value === 'device', file = typ.value === 'file'; ab.hidden = !app; db.hidden = !device; fb.hidden = !file; }
        typ.value = gp.type === 'app' ? 'app' : (gp.type === 'device' ? 'device' : (gp.type === 'file' ? 'file' : 'default')); sync(); typ.onchange = sync;
        b.querySelector('#gpPick').onclick = async function () {
          try {
            var fl = await Host.pickFiles({ accept: ['.ttf', '.otf', '.ttc', 'font/ttf', 'font/otf'], multiple: false });
            if (!fl || !fl.length) return;
            var by = await Host.fetchBytes(fl[0].url || fl[0]);
            pickedFile = { name: fl[0].name, bytes: by }; b.querySelector('#gpPicked').textContent = fl[0].name;
          } catch (e) { toast(T('خواندن فایل ناموفق بود: ', 'Could not read file: ') + (e.message || e)); }
        };
        (function diag() {
          var d = b.querySelector('#gpDiag'), gq = FS.glyphPreview.get(), lines = [];
          lines.push('🔎 ' + T('وضعیت: ', 'Status: ') + (gq.mode === 'outline' ? T('فونت مرجع بارگذاری شد — ', 'reference font loaded — ') + esc(gq.label) : T('فونت مرجع (طرح‌دار) بارگذاری نشده، از متن سیستم استفاده می‌شود', 'no outline reference font; using system text')));
          if (gq.error) lines.push('⚠️ ' + (gq.error === 'locked' ? T('این نسخهٔ اپلیکیشن فونت‌های رمزنگاری‌شده را برای پیش‌نمایش رسم نمی‌کند؛ اپ را به‌روز کنید یا از «فایل فونت از حافظهٔ گوشی» استفاده کنید.', 'This app version cannot draw encrypted fonts for preview; update the app or use "Font file from the phone".') : esc(gq.error)));
          if (appFonts.length) lines.push(appFonts.map(function (f) {
            var canR = !!(f.renderable && Host.appFonts && typeof Host.appFonts.renderGlyphs === 'function');
            var why = f.exportable ? T('قابل استفاده (طرح برداری)', 'usable (vector outlines)') : (canR ? T('🖼 رمزنگاری‌شده؛ اپ تصویر نویسه‌ها را رسم می‌کند', '🖼 encrypted; the app draws glyph images') : (f.kind === 'bundled' ? T('🔒 نسخهٔ به‌روزشدهٔ دانلودی جایگزین شده و رمزنگاری است؛ اپ را به‌روز کنید', '🔒 replaced by an encrypted updated copy; update the app') : T('🔒 رمزنگاری‌شده؛ برای نمایش، اپ را به‌روز کنید', '🔒 encrypted; update the app to preview it')));
            return esc(f.display || f.name) + (f.isDefault ? ' ⭐' : '') + (f.isSelected ? ' ★' : '') + ': ' + why;
          }).join('<br>'));
          else lines.push(T('فهرست فونت‌های اپ در دسترس نیست (میزبان اندروید پیدا نشد).', 'The app font list is unavailable (no Android host).'));
          d.innerHTML = lines.join('<br>');
        })();
        b.querySelector('#gpClose').onclick = closeModal;
        b.querySelector('#gpSave').onclick = async function () {
          try {
            await busy(T('در حال بارگذاری فونت مرجع…', 'Loading reference font…'));
            if (!FS.glyphPreview) throw new Error('Preview engine unavailable');
            if (typ.value === 'default') {
              await FS.glyphPreview.configure({ type: 'default' });
            } else if (typ.value === 'app') {
              var name = b.querySelector('#gpApp').value;
              if (!name || name === '__APP_DEFAULT__') { await FS.glyphPreview.configure({ type: 'default' }); }
              else await FS.glyphPreview.configure({ type: 'app', name: name });
              if (FS.glyphPreview.get().error) throw new Error(FS.glyphPreview.get().error);
            } else if (typ.value === 'file') {
              if (pickedFile) await FS.glyphPreview.configure({ type: 'file', name: pickedFile.name, bytes: pickedFile.bytes });
              else await FS.glyphPreview.configure({ type: 'file', name: gp.label });
              if (FS.glyphPreview.get().error) throw new Error(FS.glyphPreview.get().error);
            } else {
              var family = b.querySelector('#gpFamily').value.trim() || 'sans-serif';
              await FS.glyphPreview.configure({ type: 'device', family: family });
            }
            $('busy').hidden = true; closeModal();
            if (S.tab === 'edit' && S.ed) S.ed.draw(); else if (S.tab === 'glyphs') viewGlyphs();
            var gq = FS.glyphPreview.get(); if (gq.type === 'default' && gq.mode !== 'outline') toast(T('فونت پیش‌فرض اپ قابل استخراج نبود؛ از فونت رابط استفاده شد.', 'App default font could not be exported; using the UI font.'));
            else toast(T('فونت پیش‌نمایش فعال شد ✔', 'Preview font activated ✔'));
          } catch (e) { $('busy').hidden = true; toast(T('فعال‌سازی فونت ناموفق بود: ', 'Could not activate font: ') + (e.message || e)); }
        };
      });
  }
  function newFontDialog() {
    var rows = UNICODE_GROUPS.map(function (p, i) {
      return '<label class="chk"><input type="checkbox" class="nfg" data-i="' + i + '"> ' + esc(p[1]) + ' <small class="muted" dir="ltr">' + esc(rangesLabel(p[2])) + '</small><span class="sh"></span></label>';
    }).join('');
    modal('<h3>' + T('ساخت فونت جدید', 'New font') + '</h3>' +
      '<label class="f">' + T('نام خانواده', 'Family name') + '<input id="nfName" value="MyFont"></label>' +
      '<label class="f">' + T('واحد در em (UPM)', 'Units per em') + '<select id="nfUpm"><option>1000</option><option selected>2048</option><option>1024</option></select></label>' +
      '<details open><summary>' + T('گروه‌های آمادهٔ یونیکد / خط‌ها', 'Unicode script & block groups') + '</summary>' +
      '<label class="chk"><input type="checkbox" id="nfHints"> 🏷 ' + T('نمایش عنوانِ خط در فونت اصلی اپلیکیشن (کیبورد)', 'Show the script title used by the app\'s main font (keyboard)') + '</label>' +
      '<div class="row"><button class="b" id="nfAll">' + T('انتخاب همه', 'Select all') + '</button><button class="b" id="nfNone">' + T('لغو همه', 'Clear all') + '</button><input id="nfFilter" class="grow" placeholder="' + T('جستجوی خط یا بلوک…', 'Search script/block…') + '"></div>' +
      '<div id="nfGroups" class="list" style="max-height:42vh;overflow:auto">' + rows + '</div></details>' +
      '<details><summary>' + T('محدودهٔ سفارشی', 'Custom Unicode ranges') + '</summary><label class="f">' + T('هگز، مثل 0600-06FF یا 10B00-10B3F (با ویرگول/فاصله)', 'Hex, e.g. 0600-06FF or 10B00-10B3F (comma/space separated)') + '<input id="nfCustom" dir="ltr"></label></details>' +
      '<div class="muted nfT" id="nfTitles"></div>' +
      '<div class="muted" id="nfCount">' + T('گلیف‌های خالی: ۰', 'Empty glyphs: 0') + '</div>' +
      '<div class="row"><button class="b p" id="nfOk">' + T('ساخت', 'Create') + '</button><button class="b" id="nfNo">' + T('انصراف', 'Cancel') + '</button></div>',
      function (b) {
        var groups = b.querySelectorAll('.nfg'), filter = b.querySelector('#nfFilter'), count = b.querySelector('#nfCount');
        Array.prototype.forEach.call(groups, function (c) { var p = UNICODE_GROUPS[+c.dataset.i]; if (p[0] === 'latin-basic' || p[0] === 'arabic' || p[0] === 'latin-1') c.checked = true; });
        function selectedCodes() {
          var seen = {}, out = [];
          Array.prototype.forEach.call(groups, function (c) { if (c.checked) parseUnicodeRanges(UNICODE_GROUPS[+c.dataset.i][2]).forEach(function (u) { if (!seen[u]) { seen[u] = 1; out.push(u); } }); });
          parseUnicodeRanges(b.querySelector('#nfCustom').value).forEach(function (u) { if (!seen[u]) { seen[u] = 1; out.push(u); } });
          return out.sort(function (a, z) { return a - z; });
        }
        var hintsOn = b.querySelector('#nfHints'), titlesBox = b.querySelector('#nfTitles'), hintTimer = 0, rowDone = false;
        try { hintsOn.checked = localStorage.getItem('fs.scriptHints') !== '0'; } catch (e) { hintsOn.checked = true; }
        function updateTitles() {
          clearTimeout(hintTimer);
          if (!hintsOn.checked || !FS.appScripts) { titlesBox.innerHTML = ''; return; }
          hintTimer = setTimeout(function () {
            var codes = selectedCodes(), res = FS.appScripts.build(codes), hid = codes.length - res.reduce(function (n, x) { return n + x.count; }, 0);
            titlesBox.innerHTML = codes.length ? '🏷 ' + T('در فونت اصلی اپ این فونت با این عنوان‌ها دیده می‌شود: ', 'In the app\'s main font these appear under: ') +
              res.map(function (x) { return '<b>' + esc(x.name) + '</b> (' + x.count.toLocaleString() + ')' + (x.note ? ' — ' + esc(T(x.note.fa, x.note.en)) : ''); }).join(T('، ', ', ')) +
              (hid > 0 ? '<br>' + T('پنهان در کیبورد اپ: ', 'Hidden in the app keyboard: ') + hid.toLocaleString() : '') : '';
          }, 150);
        }
        function fillRowHints() {
          if (rowDone || !FS.appScripts) return; rowDone = true;
          var i = 0;
          (function step() {
            var t0 = Date.now();
            while (i < groups.length && Date.now() - t0 < 25) {
              var c = groups[i++], sh = c.parentElement.querySelector('.sh'); if (!sh) continue;
              var res = FS.appScripts.build(parseUnicodeRanges(UNICODE_GROUPS[+c.dataset.i][2]));
              sh.textContent = '🏷 ' + (res.length ? res.map(function (x) { return x.name; }).join(T('، ', ', ')) : T('در کیبورد اپ نمایش داده نمی‌شود', 'Not shown in the app keyboard'));
            }
            if (i < groups.length && b.isConnected) setTimeout(step, 0);
          })();
        }
        function applyHints() {
          b.classList.toggle('nohint', !hintsOn.checked);
          try { localStorage.setItem('fs.scriptHints', hintsOn.checked ? '1' : '0'); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('app.js', e); }
          if (hintsOn.checked) fillRowHints();
          updateTitles();
        }
        hintsOn.onchange = applyHints;
        function updateCount() { count.textContent = T('گلیف‌های خالی: ', 'Empty glyphs: ') + selectedCodes().length.toLocaleString(); updateTitles(); }
        b.querySelector('#nfAll').onclick = function () { Array.prototype.forEach.call(groups, function (x) { x.checked = true; }); updateCount(); };
        b.querySelector('#nfNone').onclick = function () { Array.prototype.forEach.call(groups, function (x) { x.checked = false; }); updateCount(); };
        filter.oninput = function () {
          var q = this.value.trim().toLowerCase();
          Array.prototype.forEach.call(groups, function (c) { c.parentElement.hidden = !!q && c.parentElement.textContent.toLowerCase().indexOf(q) < 0; });
        };
        b.querySelector('#nfCustom').oninput = updateCount;
        Array.prototype.forEach.call(groups, function (c) { c.onchange = updateCount; });
        applyHints();
        b.querySelector('#nfNo').onclick = closeModal;
        b.querySelector('#nfOk').onclick = function () {
          var codes = selectedCodes(), upm = +b.querySelector('#nfUpm').value, name = b.querySelector('#nfName').value.trim() || 'MyFont';
          if (codes.length > 200000) {
            if (!confirm(T('این انتخاب بیش از ۲۰۰هزار کدپوینت دارد و ممکن است WebView حافظهٔ زیادی مصرف کند. ادامه می‌دهید؟', 'This selection contains more than 200,000 code points and may use substantial memory. Continue?'))) return;
          }
          closeModal(); openFont(makeNewFont(name, upm, codes), name);
        };
        updateCount();
      });
  }
  function makeNewFont(name, upm, codes) {
    var asc = Math.round(upm * .8), desc = -Math.round(upm * .2), m = Math.round(upm * .05), w = Math.round(upm * .5), s = Math.round(upm * .05);
    var gl = [{ name: '.notdef', adv: w, unicodes: [], contours: [[{ x: m, y: 0, on: true }, { x: m, y: asc, on: true }, { x: w - m, y: asc, on: true }, { x: w - m, y: 0, on: true }], [{ x: m + s, y: s, on: true }, { x: w - m - s, y: s, on: true }, { x: w - m - s, y: asc - s, on: true }, { x: m + s, y: asc - s, on: true }]] },
      { name: 'space', adv: Math.round(upm * .25), unicodes: [0x20, 0xA0], contours: [] }];
    codes.forEach(function (c) { if (c === 0x20 || c === 0xA0) return; gl.push({ name: 'uni' + hex(c), adv: w, unicodes: [c], contours: [] }); });
    var now = Math.floor(Date.now() / 1000) + 2082844800;
    var f = {
      upm: upm, glyphs: gl, flavor: 'ttf', extra: {}, warnings: [], origGlyphCount: gl.length, origNames: gl.map(function (g) { return g.name; }),
      head: { macStyle: 0, flags: 3, revision: 1, created: [0, now], lowestRecPPEM: 8 }, hhea: { asc: asc, desc: desc, gap: 0 }, post: { italicAngle: 0, underlinePosition: -Math.round(upm * .1), underlineThickness: Math.round(upm * .05), isFixedPitch: 0 },
      os2: { weight: 400, width: 5, fsType: 0, typoAsc: asc, typoDesc: desc, typoGap: 0, winAsc: asc, winDesc: -desc, xHeight: Math.round(upm * .5), capHeight: Math.round(upm * .7), useTypo: true, wws: false, vendor: 'NONE', panose: [], unicodeRange: [0, 0, 0, 0], codePage: [1, 0], familyClass: 0 },
      names: []
    };
    [[1, name], [2, 'Regular'], [4, name], [5, 'Version 1.000'], [6, name.replace(/[^A-Za-z0-9]/g, '') + '-Regular']].forEach(function (n) { f.names.push({ pid: 3, eid: 1, lid: 0x409, nid: n[0], str: n[1] }); });
    f.snapshot = gl.map(function (g) { return JSON.parse(JSON.stringify(g.contours)); });
    return f;
  }

  /* ---------- ناوبری ---------- */
  var TABS = [['glyphs', '▦', 'گلیف‌ها', 'Glyphs'], ['edit', '✎', 'ویرایش', 'Edit'], ['test', 'Aa', 'آزمایش', 'Test'], ['layout', '⇄', 'چیدمان', 'Layout'], ['info', 'ℹ', 'اطلاعات', 'Info'], ['tools', '⚙', 'ابزارها', 'Tools'], ['export', '⇪', 'خروجی', 'Export']];
  function go(tab) {
    var prevTab = S.tab; S.tab = tab; var nav = $('nav'); nav.hidden = tab === 'start';
    if (tab === 'glyphs' && prevTab === 'edit') S.reveal = true; /* برگشت از ویرایشگر: همان‌جا که گلیف آخر بود برگرد، نه اول فهرست */
    nav.innerHTML = TABS.map(function (t) { return '<button data-t="' + t[0] + '" class="' + (t[0] === tab ? 'on' : '') + '"><span>' + t[1] + '</span>' + T(t[2], t[3]) + '</button>'; }).join('');
    nav.querySelectorAll('button').forEach(function (b) { b.onclick = function () { go(b.dataset.t); }; });
    $('sub').textContent = S.font ? fam() + ' · ' + S.font.glyphs.length + ' ' + T('گلیف', 'glyphs') : '';
    var m = $('main'); m.innerHTML = ''; m.scrollTop = 0; S.ed = null;
    ({ start: viewStart, glyphs: viewGlyphs, edit: viewEdit, test: viewTest, layout: function () { return window.StudioApp.viewLayout(); }, info: viewInfo, tools: viewTools, export: viewExport })[tab]();
  }
  Host.setBackHandler && Host.setBackHandler(function () { if (!$('modal').hidden) { closeModal(); return true; } if (S.tab === 'edit') { go('glyphs'); return true; } if (S.tab !== 'glyphs' && S.tab !== 'start' && S.font) { go('glyphs'); return true; } return false; });
  $('btnMenu').onclick = function () {
    modal('<h3>' + T('منو', 'Menu') + '</h3><div class="row">' +
      '<button class="b" id="mNew">🆕 ' + T('فونت جدید', 'New font') + '</button><button class="b" id="mOpen">📂 ' + T('باز کردن فایل', 'Open file') + '</button>' +
      '<button class="b" id="mPreview">🔤 ' + T('پیش‌نمایش گلیف با فونت', 'Glyph preview font') + '</button><button class="b" id="mSaveP">💾 ' + T('ذخیرهٔ پروژه', 'Save project') + '</button><button class="b" id="mHome">🏠 ' + T('صفحهٔ شروع', 'Start page') + '</button>' +
      '<button class="b" id="mMgr">🧰 ' + T('مدیریت استودیو', 'Studio manager') + '</button><button class="b d" id="mClose">✖ ' + T('بستن', 'Close') + '</button></div>',
      function (b) {
        b.querySelector('#mNew').onclick = function () { closeModal(); newFontDialog(); }; b.querySelector('#mOpen').onclick = function () { closeModal(); pickAndOpen(); };
        b.querySelector('#mPreview').onclick = function () { closeModal(); previewSettingsDialog(); };
        b.querySelector('#mSaveP').onclick = function () { closeModal(); if (S.font) saveProject(); }; b.querySelector('#mHome').onclick = function () { closeModal(); go('start'); };
        b.querySelector('#mMgr').onclick = function () { closeModal(); Host.openManager(); }; b.querySelector('#mClose').onclick = function () { closeModal(); Host.close(); };
      });
  };

  /* ---------- شروع ---------- */
  async function viewStart() {
    var m = $('main'); $('sub').textContent = '';
    var fonts = []; try { fonts = (CAPS.has('appFonts.list') && CAPS.has('appFonts.export') ? Host.appFonts.list() : []).filter(function (f) { return f.exportable; }); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('app.js', e); }
    var projects = []; try { projects = (CAPS.has('workspace') ? Host.ws.list('projects') : []).filter(function (x) { return /\.dfproj$/.test(x.name); }); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('app.js', e); }
    var as = null; try { if (CAPS.has('workspace') && Host.ws.stat('autosave/current.dfproj').exists) as = JSON.parse(Host.ws.getText('autosave/current.json') || '{}'); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('app.js', e); }
    m.innerHTML = '<div class="hero"><div style="font-size:46px">🅰️</div><h2>' + T('استودیو ساخت و ویرایش فونت', 'Font Creation & Editing Studio') + '</h2><div class="muted">' + T('ساخت فونت تازه یا ویرایش فونت موجود', 'Create a new font or edit an existing one') + '</div></div>' +
      '<div class="card"><div class="row"><button class="b p grow" id="sNew">🆕 ' + T('ساخت فونت جدید', 'New font') + '</button><button class="b grow" id="sOpen">📂 ' + T('باز کردن فایل (TTF · OTF · WOFF · dfproj · fcp)', 'Open file (TTF · OTF · WOFF · dfproj · fcp)') + '</button></div></div>' +
      (as ? '<div class="card"><h3>♻️ ' + T('بازیابی خودکار', 'Auto-recovery') + '</h3><div class="muted">' + esc(as.family || as.name || '') + ' · ' + (as.glyphs || '?') + ' ' + T('گلیف', 'glyphs') + (as.at ? ' · ' + new Date(as.at).toLocaleString() : '') + '</div><button class="b" id="sRestore">' + T('بازیابی', 'Restore') + '</button></div>' : '') +
      (fonts.length ? '<div class="card"><h3>' + T('فونت‌های اپلیکیشن', 'App fonts') + '</h3><div class="row">' + fonts.map(function (f) { return '<button class="b appf" data-n="' + esc(f.name) + '">' + (f.isSelected ? '★ ' : '') + esc(f.display) + '</button>'; }).join('') + '</div></div>' : '') +
      (projects.length ? '<div class="card"><h3>' + T('پروژه‌های ذخیره‌شده', 'Saved projects') + '</h3><div class="row">' + projects.map(function (p) { return '<button class="b prj" data-n="' + esc(p.name) + '">📁 ' + esc(p.name.replace(/\.dfproj$/, '')) + '</button>'; }).join('') + '</div></div>' : '');
    $('sNew').onclick = newFontDialog; $('sOpen').onclick = pickAndOpen;
    if ($('sRestore')) $('sRestore').onclick = async function () { try { var b = await Host.ws.read('autosave/current.dfproj'); openBytes(b, as.name || 'recovered.dfproj'); } catch (e) { fail(e); } };
    m.querySelectorAll('.appf').forEach(function (b) { b.onclick = function () { openAppFont(b.dataset.n); }; });
    m.querySelectorAll('.prj').forEach(function (b) { b.onclick = async function () { try { openBytes(await Host.ws.read('projects/' + b.dataset.n), b.dataset.n); } catch (e) { fail(e); } }; });
  }
  async function saveProject() {
    try {
      flushLayout(); var data = FS.io.saveProject(S.font, S.meta), base = FS.io.slug(S.name || fam());
      await Host.ws.put('projects/' + base + '.dfproj', data); S.dirty = false; Host.setUnsaved(false); toast(T('پروژه در فضای کاری ذخیره شد', 'Project saved to workspace'));
    } catch (e) { fail(e); }
  }

  /* ---------- گلیف‌ها ---------- */
  function drawThumb(cv, g) {
    var f = S.font, d = 72, ctx = cv.getContext('2d'); if (!cv._init) { cv.width = d * 2; cv.height = d * 2; cv._init = 1; }
    ctx.setTransform(1, 0, 0, 1, 0, 0); ctx.clearRect(0, 0, cv.width, cv.height);
    var asc = Math.max(f.hhea.asc, f.upm * .8), desc = Math.min(f.hhea.desc, -f.upm * .2), s = cv.height * .8 / (asc - desc);
    var ox = (cv.width - g.adv * s) / 2, oy = cv.height * .1 + asc * s;
    ctx.strokeStyle = 'rgba(128,128,128,.35)'; ctx.beginPath(); ctx.moveTo(0, oy); ctx.lineTo(cv.width, oy); ctx.stroke();
    if (!g.contours.length) { if (FS.glyphPreview && FS.glyphPreview.drawThumb) FS.glyphPreview.drawThumb(ctx, f, g, ox, oy, s); return; }
    ctx.setTransform(s, 0, 0, -s, ox, oy); ctx.fillStyle = getComputedStyle(document.body).color; ctx.fill(new Path2D(FS.geom.pathD(g.contours, false)), 'nonzero');
  }
  function matchGlyphs() {
    var f = S.font, q = S.q.trim(), res = [];
    var qc = null; if (q.length === 1) qc = q.codePointAt(0); else if (/^(u\+|0x)?[0-9a-f]{4,6}$/i.test(q)) qc = parseInt(q.replace(/^(u\+|0x)/i, ''), 16);
    f.glyphs.forEach(function (g, i) {
      var ok = true;
      if (S.filter === 'mapped') ok = g.unicodes.length > 0; else if (S.filter === 'unmapped') ok = g.unicodes.length === 0; else if (S.filter === 'empty') ok = g.contours.length === 0 && g.unicodes.length > 0; else if (S.filter === 'filled') ok = g.contours.length > 0;
      if (ok && q) ok = (qc !== null && g.unicodes.indexOf(qc) >= 0) || g.name.toLowerCase().indexOf(q.toLowerCase()) >= 0 || (q.length > 1 && FS.names.unicodeName(g).toLowerCase().indexOf(q.toLowerCase()) >= 0) || String(i) === q;
      if (ok) res.push(i);
    });
    return res;
  }
  function viewGlyphs() {
    var m = $('main'), list = matchGlyphs(), pages = Math.max(1, Math.ceil(list.length / PAGE)), keepTop = m.scrollTop, reveal = !!S.reveal; S.reveal = false;
    if (reveal) { var rp = list.indexOf(S.gi); if (rp >= 0) S.page = Math.floor(rp / PAGE); } /* صفحهٔ گلیفِ آخر (با ‹ › ویرایشگر هم دنبال می‌شود) */
    S.page = Math.min(S.page, pages - 1);
    m.innerHTML = '<div class="row"><input id="gq" class="grow" placeholder="' + T('جستجو: نام (گلیف یا یونیکد)، حرف، کد (مثلاً 0628) یا شمارهٔ گلیف', 'Search: glyph or Unicode name, char, hex code or index') + '" value="' + esc(S.q) + '">' +
      '<select id="gf"><option value="all">' + T('همه', 'All') + '</option><option value="mapped">' + T('دارای کد یونیکد', 'Mapped') + '</option><option value="unmapped">' + T('بدون کد', 'Unmapped') + '</option><option value="empty">' + T('خالی', 'Empty') + '</option><option value="filled">' + T('دارای طرح', 'Drawn') + '</option></select>' +
      '<button class="b p" id="gAdd">＋</button></div><div class="row"><label class="f grow">' + T('نمایش زیر گلیف', 'Label under glyph') + '<select id="gl"><option value="code">' + T('کد یونیکد', 'Code point') + '</option><option value="uni">' + T('نام یونیکد', 'Unicode name') + '</option><option value="name">' + T('نام گلیف', 'Glyph name') + '</option></select></label><button class="b' + (S.renaming ? ' on' : '') + '" id="gRen">✏️ ' + T('تغییر نام', 'Rename') + '</button></div>' + (S.renaming ? '<div class="muted">' + T('برای تغییر نام، روی گلیف بزنید.', 'Tap a glyph to rename it.') + '</div>' : '') + '<div class="muted" style="margin:6px 2px">' + list.length + ' ' + T('گلیف', 'glyphs') + '</div><div class="grid" id="gg"></div>' +
      '<div class="pager"><button class="b" id="gp">‹</button><span>' + (S.page + 1) + ' / ' + pages + '</span><button class="b" id="gn">›</button></div>';
    $('gf').value = S.filter;
    var gg = $('gg'), slice = list.slice(S.page * PAGE, (S.page + 1) * PAGE);
    slice.forEach(function (i) {
      var g = S.font.glyphs[i], c = document.createElement('div'); c.className = 'cell' + (g.contours.length ? '' : ' empty'); c.id = 'cell' + i;
      var lb = FS.names.label(g, labelMode());
      c.innerHTML = '<canvas></canvas><small' + (labelMode() === 'code' ? '' : ' class="long"') + '>' + esc(lb) + '</small>'; c.title = lb; drawThumb(c.firstChild, g);
      c.onclick = function () { if (S.renaming) { renameDialog(i); return; } S.gi = i; go('edit'); }; gg.appendChild(c);
    });
    var t; $('gq').oninput = function () { clearTimeout(t); var v = this.value; t = setTimeout(function () { S.q = v; S.page = 0; viewGlyphs(); var q = $('gq'); q.focus(); q.setSelectionRange(v.length, v.length); }, 350); };
    $('gf').onchange = function () { S.filter = this.value; S.page = 0; viewGlyphs(); };
    $('gl').value = labelMode(); $('gl').onchange = function () { S.label = this.value; try { localStorage.setItem('fs.glyphLabel', this.value); } catch (e) { (FS.swallow) && FS.swallow('app.js', e); } viewGlyphs(); };
    $('gRen').onclick = function () { S.renaming = !S.renaming; viewGlyphs(); };
    $('gp').onclick = function () { if (S.page > 0) { S.page--; viewGlyphs(); } }; $('gn').onclick = function () { if (S.page < pages - 1) { S.page++; viewGlyphs(); } };
    $('gAdd').onclick = addGlyphDialog;
    var cur = reveal ? $('cell' + S.gi) : null;
    if (cur) { cur.classList.add('cur'); cur.scrollIntoView({ block: 'center' }); setTimeout(function () { if (cur.isConnected) cur.scrollIntoView({ block: 'center' }); }, 60); }
    else if (!reveal && keepTop) m.scrollTop = keepTop; /* بازرسم‌های خودکار (پیش‌نمایش فونت…) جای اسکرول را نپرانند */
  }
  function labelMode() {
    if (!S.label) { try { S.label = localStorage.getItem('fs.glyphLabel'); } catch (e) { (FS.swallow) && FS.swallow('app.js', e); } S.label = S.label || 'code'; }
    return S.label;
  }
  /* تنها مسیر تغییر نام از رابط: اعتبارسنجی، ارجاع‌ها و Undo */
  function renameGlyph(gi, name) {
    var g = S.font.glyphs[gi]; name = name.trim();
    if (name === g.name) return true;
    var bad = FS.names.check(S.font, gi, name);
    if (bad) { toast(bad === 'duplicate' ? T('این نام را گلیف دیگری دارد', 'Another glyph already has this name') : T('نام فقط حروف انگلیسی، عدد، نقطه و _ (حداکثر ۶۳) و بدون شروع با عدد یا نقطه', 'Use A-Z, 0-9, . and _ (max 63), not starting with a digit or dot')); return false; }
    var before = FS.editor.snap(g), old = g.name; g.name = name; FS.names.renameRefs(S.font, old, name);
    pushHistory([{ gi: gi, before: before, after: FS.editor.snap(g) }]); changed(gi, true); return true;
  }
  function renameDialog(gi) {
    var g = S.font.glyphs[gi], uni = FS.names.unicodeName(g), sug = FS.names.suggest(g);
    modal('<h3>✏️ ' + T('نام گلیف', 'Glyph name') + '</h3><div class="muted" dir="ltr">' + esc((g.unicodes.length ? 'U+' + hex(g.unicodes[0]) + ' · ' : '') + uni) + '</div><label class="f">' + T('نام (انگلیسی)', 'Name') + '<input id="rnN" dir="ltr" value="' + esc(g.name) + '"></label><div class="row"><button class="b p" id="rnOk">' + T('ذخیره', 'Save') + '</button>' + (sug ? '<button class="b" id="rnU">' + T('از نام یونیکد', 'Use Unicode name') + '</button>' : '') + '<button class="b" id="rnNo">' + T('انصراف', 'Cancel') + '</button></div>', function (b) {
      b.querySelector('#rnNo').onclick = closeModal;
      if (sug) b.querySelector('#rnU').onclick = function () { b.querySelector('#rnN').value = sug; };
      b.querySelector('#rnOk').onclick = function () { if (renameGlyph(gi, b.querySelector('#rnN').value)) { closeModal(); if (S.tab === 'glyphs') viewGlyphs(); } };
    });
  }
  function addGlyphDialog() {
    modal('<h3>' + T('افزودن گلیف', 'Add glyph') + '</h3><label class="f">' + T('کد یونیکد (هگز، مثل 0628) یا یک نویسه', 'Unicode (hex, e.g. 0628) or a character') + '<input id="agC"></label><label class="f">' + T('نام گلیف (اختیاری)', 'Glyph name (optional)') + '<input id="agN"></label><div class="row"><button class="b p" id="agOk">' + T('افزودن', 'Add') + '</button><button class="b" id="agNo">' + T('انصراف', 'Cancel') + '</button></div>', function (b) {
      b.querySelector('#agNo').onclick = closeModal;
      b.querySelector('#agOk').onclick = function () {
        var v = b.querySelector('#agC').value.trim(), nm = b.querySelector('#agN').value.trim(), cp = null;
        if (v) { if ([].concat(Array.from(v)).length === 1 && !/^[0-9a-f]$/i.test(v)) cp = v.codePointAt(0); else cp = parseInt(v.replace(/^(u\+|0x)/i, ''), 16); if (isNaN(cp)) { toast(T('کد نامعتبر', 'Invalid code')); return; } }
        if (cp !== null && S.font.glyphs.some(function (g) { return g.unicodes.indexOf(cp) >= 0; })) { toast(T('این کد قبلاً گلیف دارد', 'That code already has a glyph')); return; }
        var g = { name: nm || (cp !== null ? 'uni' + hex(cp) : 'glyph' + S.font.glyphs.length), adv: Math.round(S.font.upm * .5), unicodes: cp !== null ? [cp] : [], contours: [] };
        S.font.glyphs.push(g); S.font.snapshot.push([]); S.ttf = null; S.dirty = true; closeModal(); S.gi = S.font.glyphs.length - 1; go('edit');
      };
    });
  }

  /* ---------- ویرایش ---------- */
  S.gi = 0;
  function colors() { var cs = getComputedStyle(document.documentElement), dark = document.documentElement.getAttribute('data-dark') === '1'; return { bg: dark ? '#17181c' : '#ffffff', grid: dark ? 'rgba(255,255,255,.07)' : 'rgba(0,0,0,.07)', fill: dark ? 'rgba(180,160,255,.28)' : 'rgba(109,40,217,.18)', stroke: dark ? '#e5e5ee' : '#111', on: dark ? '#e5e5ee' : '#222' }; }
  function updateEdHeader() {
    var g = S.font.glyphs[S.gi]; if (!g || !$('edName')) return;
    $('edName').value = g.name; $('edUni').value = g.unicodes.map(hex).join(','); $('edAdv').value = g.adv;
    var b = FS.sfnt.bboxOf(g.contours); $('edLsb').value = b ? b.x0 : 0; $('edRsb').value = b ? g.adv - b.x1 : 0; $('edTitle').textContent = '#' + S.gi + ' · ' + g.name; $('edTitle').title = $('edUniName').textContent = FS.names.unicodeName(g);
    var pts = 0; g.contours.forEach(function (c) { pts += c.length; });
    if ($('edMetrics')) $('edMetrics').innerHTML = '<span>↔ ' + T('عرض', 'Adv') + ': <b>' + g.adv + '</b></span><span>◀ LSB: <b>' + (b ? b.x0 : 0) + '</b></span><span>RSB ▶: <b>' + (b ? g.adv - b.x1 : 0) + '</b></span><span>▣ ' + T('کادر', 'BBox') + ': <b>' + (b ? (b.x0 + ',' + b.y0 + ' → ' + b.x1 + ',' + b.y1) : '—') + '</b></span><span>• ' + g.contours.length + ' ' + T('مسیر', 'contours') + ' · ' + pts + ' ' + T('نقطه', 'points') + '</span>';
    $('btnPrev').disabled = S.gi <= 0; $('btnNext').disabled = S.gi >= S.font.glyphs.length - 1; $('edSel').textContent = S.ed ? S.ed.selKeys().length : 0;
  }
  function viewEdit() {
    var m = $('main'), f = S.font;
    m.innerHTML = '<div class="row"><button class="b" id="btnPrev">‹</button><b id="edTitle" class="grow" style="text-align:center"></b><button class="b" id="btnNext">›</button></div><div class="muted" id="edUniName" dir="ltr" style="text-align:center"></div>' +
      '<div class="metricsStrip" id="edMetrics"></div>' +
      '<div id="edWrap"><canvas id="cv"></canvas></div>' +
      '<div class="tools" id="tl1"></div><div class="tools" id="tl2"></div>' +
      '<details open><summary>' + T('مشخصات گلیف', 'Glyph properties') + '</summary><div class="row">' +
      '<label class="f grow">' + T('نام', 'Name') + '<input id="edName"></label><label class="f grow">' + T('یونیکد (هگز، با ویرگول)', 'Unicode (hex, comma)') + '<input id="edUni" dir="ltr"></label></div><div class="row">' +
      '<label class="f">' + T('عرض (advance)', 'Advance') + '<input id="edAdv" type="number"></label><label class="f">LSB<input id="edLsb" type="number"></label><label class="f">RSB<input id="edRsb" type="number"></label></div>' +
      '<div class="row"><button class="b" id="edDup">⎘ ' + T('کپی گلیف', 'Duplicate') + '</button><button class="b d" id="edDel">🗑 ' + T('حذف گلیف', 'Delete glyph') + '</button><button class="b" id="edClr">' + T('پاک‌کردن طرح', 'Clear outline') + '</button></div></details>' +
      '<details><summary>' + T('تبدیل‌ها (روی نقاط انتخاب‌شده؛ بدون انتخاب = کل گلیف)', 'Transform (selection; none = whole glyph)') + ' · <span id="edSel">0</span></summary>' +
      '<div class="row"><label class="f">X<input id="trX" type="number" value="0"></label><label class="f">Y<input id="trY" type="number" value="0"></label><button class="b" id="trMove">' + T('جابه‌جایی', 'Move') + '</button></div>' +
      '<div class="row"><label class="f">% X<input id="trSX" type="number" value="100"></label><label class="f">% Y<input id="trSY" type="number" value="100"></label><button class="b" id="trScale">' + T('مقیاس', 'Scale') + '</button></div>' +
      '<div class="row"><label class="f">' + T('زاویه°', 'Angle°') + '<input id="trRot" type="number" value="0"></label><button class="b" id="trRotB">' + T('چرخش', 'Rotate') + '</button><label class="f">' + T('کج°', 'Skew°') + '<input id="trSk" type="number" value="0"></label><button class="b" id="trSkB">' + T('کج‌کردن', 'Skew') + '</button></div>' +
      '<div class="row"><button class="b" id="trFH">⇆ ' + T('قرینه افقی', 'Flip H') + '</button><button class="b" id="trFV">⇅ ' + T('قرینه عمودی', 'Flip V') + '</button><button class="b" id="trRev">↻ ' + T('معکوس جهت', 'Reverse') + '</button><button class="b" id="trRound">' + T('گردکردن', 'Round') + '</button><button class="b" id="trExt">' + T('نقاط حدی', 'Extrema') + '</button></div></details>';
    var cv = $('cv'), ed = S.ed = new FS.editor.GlyphEditor(cv, { font: function () { return S.font; }, colors: colors, changed: changed, pushHistory: pushHistory, advChanged: function (a) { $('edAdv').value = a; }, selChanged: function () { updateEdHeader(); } });
    function resize() { ed.resize(); } setTimeout(function () { ed.resize(); ed.open(S.gi); updateEdHeader(); }, 30); window.onresize = resize;
    /* ۳.۰.۵: ترجیحات قلم (ساده‌سازی، زبری، مهر) و قلم‌های شخصی در localStorage می‌مانند */
    var PREF_KEY = 'fs.penPrefs', CP_KEY = 'fs.customPens';
    function lsGet(k) { try { return JSON.parse(localStorage.getItem(k) || 'null'); } catch (e) { return null; } }
    function lsSet(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('app.js', e); } }
    (function () { var pr = lsGet(PREF_KEY); if (pr) ['simplify', 'curve', 'roughs', 'stamp', 'smooth', 'angles', 'ratios'].forEach(function (k) { if (pr[k] != null) ed.brush[k] = pr[k]; }); })();
    function savePrefs() { lsSet(PREF_KEY, { simplify: ed.brush.simplify, curve: ed.brush.curve, roughs: ed.brush.roughs, stamp: ed.brush.stamp, smooth: ed.brush.smooth, angles: ed.brush.angles, ratios: ed.brush.ratios }); }
    (lsGet(CP_KEY) || []).forEach(function (c) { if (c && c.id && String(c.id).indexOf('cp_') === 0 && c.pts && c.pts.length > 1) FS.shapes.setCustom(c.id, { fa: String(c.name || ''), en: String(c.name || ''), pts: c.pts }); });
    function saveCustoms() { lsSet(CP_KEY, FS.shapes.customList().map(function (c) { return { id: c.id, name: c.fa, pts: c.pts }; })); }
    function stampDef() { var sp = ed.brush.stamp = ed.brush.stamp || {}; var d = { motif: 'leaf', gap: 110, scale: 100, rot: 40, jit: 12, alt: true, stem: true }; for (var k in d) if (sp[k] == null) sp[k] = d[k]; return sp; }
    var tools = [['select', '⬚', 'انتخاب', 'Select'], ['hand', '✋', 'جابه‌جایی نما', 'Pan'], ['pen', '✒', 'قلم', 'Pen'], ['insert', '＋', 'افزودن نقطه', 'Add pt'], ['delete', '✖', 'حذف نقطه', 'Del pt']];
    $('tl1').insertAdjacentHTML('afterend', '<div class="tools" id="tl1b"></div><div class="card tlopt" id="tl3" hidden></div>');
    var drawTools = [['pencil', '✏️', 'مداد', 'Pencil'], ['brush', '🖌', 'قلم‌مو', 'Brush'], ['calli', '🖋', 'خوشنویسی', 'Calligraphy'], ['naskh', '✒️', 'قلم نسخ', 'Naskh'], ['nastaliq', '🪶', 'قلم نستعلیق', 'Nastaliq'], ['thuluth', '🖊', 'قلم ثلث', 'Thuluth'], ['marker', '🖍', 'ماژیک تخت', 'Flat marker'], ['pointed', '📍', 'قلم نوک‌تیز', 'Pointed pen'], ['taper', '🔻', 'قلم مخروطی', 'Taper'], ['hollow', '⭕', 'قلم دوسر (توخالی)', 'Double-line'], ['inline', '🔘', 'قلم این‌لاین', 'Inline'], ['oval', '🥚', 'قلم بیضوی', 'Oval nib'], ['monoline', '〰️', 'تک‌ضخامت گرد (Monoline)', 'Monoline'], ['blackletter', '🏛', 'گوتیک (Blackletter)', 'Blackletter'], ['kufic', '🧱', 'قلم کوفی', 'Kufic'], ['diwani', '🌀', 'قلم دیوانی', 'Diwani'], ['shekasteh', '🌿', 'قلم شکسته', 'Shekasteh'], ['swell', '🐟', 'قلم دوکی (Swell)', 'Swell'], ['flare', '🎺', 'قلم گشاده‌سر (Flare)', 'Flare'], ['wedge', '🗡', 'قلم گوه‌ای (میخی)', 'Wedge'], ['leaf', '🍃', 'قلم برگ', 'Leaf'], ['blade', '🌱', 'قلم تیغهٔ سبز', 'Grass blade'], ['twig', '🌿', 'قلم شاخه', 'Twig'], ['root', '🪴', 'قلم ریشه', 'Root'], ['quill', '🪶', 'قلم پر (Quill)', 'Quill'], ['reed', '🎋', 'قلم نی', 'Reed'], ['inkbrush', '🖌', 'قلم‌موی مرکب', 'Ink brush'], ['wave', '🌊', 'قلم موج', 'Wave'], ['petal', '🌸', 'قلم گلبرگ', 'Petal'], ['feather', '🦚', 'قلم پر پرنده', 'Feather'], ['thorn', '🌵', 'قلم خار', 'Thorn'], ['vine', '🍇', 'قلم پیچک', 'Vine'], ['bamboo', '🎍', 'قلم بامبو', 'Bamboo'], ['needle', '🌲', 'قلم سوزن کاج', 'Pine needle'], ['river', '🏞', 'قلم رود', 'River'], ['shell', '🐚', 'قلم صدف', 'Shell'], ['stamp', '🍂', 'قلم مهر (نقش‌چین)', 'Stamp pen'], ['lasso', '🫧', 'شکل آزاد توپر', 'Freeform fill'], ['shape', '△', 'اشکال هندسی', 'Shapes'], ['eraser', '🧽', 'پاک‌کن مسیر', 'Path eraser']];
    FS.shapes.customList().forEach(function (c) { drawTools.splice(drawTools.length - 3, 0, [c.id, '✨', esc(c.fa), esc(c.en)]); });
    $('tl1').innerHTML = tools.map(function (t) { return '<button class="b' + (ed.tool === t[0] ? ' on' : '') + '" data-t="' + t[0] + '">' + t[1] + ' ' + T(t[2], t[3]) + '</button>'; }).join('');
    $('tl1b').innerHTML = drawTools.map(function (t) { return '<button class="b' + (ed.tool === t[0] ? ' on' : '') + '" data-t="' + t[0] + '">' + t[1] + ' ' + T(t[2], t[3]) + '</button>'; }).join('') +
      '<button class="b" id="btnNewPen">＋ ' + T('قلم شخصی', 'Custom pen') + '</button><button class="b d" id="btnClearDraw">🗑 ' + T('پاک‌کردن طراحی', 'Clear drawing') + '</button>';
    function pickTool(name) {
      ed.setTool(name); notePen(name); if (penLab) penLab();
      document.querySelectorAll('#tl1 button,#tl1b button[data-t]').forEach(function (x) { x.classList.toggle('on', x.dataset.t === name); });
      toolOptions();
    }
    document.querySelectorAll('#tl1 button,#tl1b button[data-t]').forEach(function (b) { b.onclick = function () { pickTool(b.dataset.t); }; });
    if (FS.cubic && FS.cubic.ui) FS.cubic.ui(ed, $, T, toast, function () { updateEdHeader(); document.querySelectorAll('#tl1 button,#tl1b button[data-t]').forEach(function (x) { x.classList.toggle('on', x.dataset.t === ed.tool); }); toolOptions(); });
    $('btnClearDraw').onclick = async function () {
      var g = f.glyphs[S.gi]; if (!g || !g.contours.length) { toast(T('این گلیف طراحی‌ای ندارد', 'This glyph has no drawing')); return; }
      if (!(await ask(T('همهٔ طراحی این گلیف پاک شود؟ (با ↶ برگشت‌پذیر است)', 'Clear the whole drawing of this glyph? (undo with ↶)')))) return;
      if (ed.clearAll()) { updateEdHeader(); toast(T('طراحی پاک شد', 'Drawing cleared')); }
    };
    /* ---------- ۳.۰.۵: آیکن پیش‌نمایش هر قلم و ساخت قلم شخصی ---------- */
    var penNames = {}; drawTools.forEach(function (t) { penNames[t[0]] = T(t[2], t[3]); });
    function penIcon(btn) {
      var k = btn.dataset.t; if (!k || !ed.isFree(k) || k === 'lasso') return;
      var pv = FS.shapes.previewPath(k); if (!pv) return;
      var lab = document.createElement('span'); lab.textContent = penNames[k] || k;
      btn.innerHTML = '<svg class="pv" viewBox="' + pv.x + ' ' + pv.y + ' ' + pv.w + ' ' + pv.h + '" preserveAspectRatio="xMidYMid meet" aria-hidden="true"><path d="' + pv.d + '"/></svg> ';
      btn.appendChild(lab);
    }
    setTimeout(function () { document.querySelectorAll('#tl1b button[data-t]').forEach(penIcon); }, 0);

    /* ---------- ۳.۰.۷: حافظهٔ قلم و قلم پیش‌فرض ----------
       dp.mode: 'last' = آخرین قلم استفاده‌شده (پیش‌فرض)، 'fixed' = قلم انتخابی کاربر، 'off' = غیرفعال (ابزار انتخاب).
       dp.recent = آخرین قلم‌های استفاده‌شده (تازه‌ترین اول). با هر بار ورود به ویرایشگر، قلم پیش‌فرض خودکار انتخاب می‌شود. */
    var DP_KEY = 'fs.penDefault', dp = lsGet(DP_KEY) || {};
    dp.mode = dp.mode === 'fixed' || dp.mode === 'off' ? dp.mode : 'last'; dp.recent = Array.isArray(dp.recent) ? dp.recent.slice(0, 6) : [];
    function saveDp() { lsSet(DP_KEY, dp); }
    function validPen(k) { return !!k && ed.isFree(k) && !!$('tl1b').querySelector('button[data-t="' + k + '"]'); } /* دکمهٔ قلم باید وجود داشته باشد (قلم شخصیِ حذف‌شده معتبر نیست) */
    function notePen(k) {
      if (!ed.isFree(k)) return;
      dp.last = k; dp.recent = [k].concat(dp.recent.filter(function (x) { return x !== k; })).filter(validPen).slice(0, 6); saveDp(); paintRecent(); savePrefs();
    }
    function paintRecent() {
      var box = $('penRecent'); if (!box) return;
      var list = dp.recent.filter(validPen); box.hidden = !list.length;
      box.innerHTML = '<span class="muted">' + T('اخیراً:', 'Recent:') + '</span> ' + list.map(function (k) { return '<button class="b" data-rc="' + k + '">' + (penNames[k] || k) + '</button>'; }).join('');
      box.querySelectorAll('button[data-rc]').forEach(function (b) { b.onclick = function () { pickTool(b.dataset.rc); }; });
    }
    function defaultPen() { var k = dp.mode === 'fixed' ? dp.fixed : dp.mode === 'last' ? dp.last : null; return validPen(k) ? k : null; }
    $('tl1b').insertAdjacentHTML('afterend', '<div class="tools" id="penRecent" hidden></div><details class="card" id="penDefBox"><summary>🖊 ' + T('قلم پیش‌فرض و حافظهٔ قلم', 'Default pen & pen memory') + '</summary>' +
      '<div class="muted">' + T('با ورود به ویرایشگر، قلم پیش‌فرض خودکار انتخاب می‌شود تا بتوانید بلافاصله طراحی کنید.', 'When you open the editor the default pen is selected automatically so you can draw right away.') + '</div>' +
      '<label class="f">' + T('هنگام ورود به ویرایشگر', 'When opening the editor') + '<select id="pdMode"><option value="last">' + T('آخرین قلم استفاده‌شده', 'Last used pen') + '</option><option value="fixed">' + T('یک قلم ثابت (انتخاب من)', 'A fixed pen (my choice)') + '</option><option value="off">' + T('غیرفعال (همان ابزار انتخاب)', 'Off (keep the Select tool)') + '</option></select></label>' +
      '<label class="f" id="pdFixedBox">' + T('قلم ثابت', 'Fixed pen') + '<select id="pdFixed">' + drawTools.filter(function (t) { return ed.isFree(t[0]); }).map(function (t) { return '<option value="' + t[0] + '">' + t[1] + ' ' + T(t[2], t[3]) + '</option>'; }).join('') + '</select></label>' +
      '<div class="row"><button class="b" id="pdSetCur">📌 ' + T('قلم فعلی را پیش‌فرض کن', 'Make the current pen the default') + '</button><button class="b d" id="pdForget">🧹 ' + T('پاک‌کردن حافظهٔ قلم‌ها', 'Clear pen memory') + '</button></div></details>');
    (function () {
      var m = $('pdMode'), fx = $('pdFixed'), fb = $('pdFixedBox');
      function sync() { m.value = dp.mode; fb.hidden = dp.mode !== 'fixed'; if (validPen(dp.fixed)) fx.value = dp.fixed; else if (fx.options.length) { dp.fixed = fx.options[0].value; fx.value = dp.fixed; } }
      m.onchange = function () { dp.mode = m.value; saveDp(); sync(); toast(dp.mode === 'off' ? T('قلم پیش‌فرض غیرفعال شد', 'Default pen disabled') : dp.mode === 'last' ? T('آخرین قلم استفاده‌شده پیش‌فرض است', 'The last used pen is the default') : T('قلم ثابت پیش‌فرض است', 'The fixed pen is the default')); };
      fx.onchange = function () { dp.fixed = fx.value; saveDp(); };
      $('pdSetCur').onclick = function () { if (!ed.isFree(ed.tool)) { toast(T('ابتدا یک قلم را انتخاب کنید', 'Pick a pen first')); return; } dp.mode = 'fixed'; dp.fixed = ed.tool; saveDp(); sync(); toast(T('قلم پیش‌فرض: ', 'Default pen: ') + (penNames[ed.tool] || ed.tool)); };
      $('pdForget').onclick = function () { dp.recent = []; dp.last = null; saveDp(); paintRecent(); toast(T('حافظهٔ قلم‌ها پاک شد', 'Pen memory cleared')); };
      sync(); paintRecent();
      window.StudioApp.setDefaultPen = function (k) { if (!validPen(k)) return false; dp.mode = 'fixed'; dp.fixed = k; saveDp(); sync(); return true; }; /* برای کارت قلم (penorg.js) */
      setTimeout(function () { var k = defaultPen(); if (k && ed.tool === 'select') pickTool(k); }, 80); /* پس از بازشدن گلیف (ed.open در ۳۰ms) و تکمیل ساخت صفحه */
    })();
    function penButton(id, name) {
      var bar = $('tl1b'), bt = bar.querySelector('button[data-t="' + id + '"]');
      if (!bt) { bt = document.createElement('button'); bt.dataset.t = id; bt.onclick = function () { pickTool(id); }; if (window.StudioApp.placePen) window.StudioApp.placePen(bt); else bar.insertBefore(bt, bar.querySelector('button[data-t="lasso"]')); }
      bt.className = 'b' + (ed.tool === id ? ' on' : ''); penNames[id] = name; bt.textContent = name; penIcon(bt);
    }
    $('btnNewPen').onclick = function () { profileEditor(null); };
    /* ---------- ۳.۰.۸: بلوک قلم‌ها: بازشو/بسته‌شو با حافظهٔ انتخاب کاربر ----------
       پیش‌فرض باز است و تنها با لمس عنوان توسط خود کاربر بسته می‌شود (وضعیت در localStorage:‏ fs.penBlockOpen).
       وقتی بسته است، عنوان نام قلم فعال را نشان می‌دهد و ردیف «اخیراً» همچنان در دسترس است. */
    var penLab = null;
    (function () {
      var BK = 'fs.penBlockOpen', bar = $('tl1b'), det = document.createElement('details'), sm = document.createElement('summary');
      det.id = 'penBlock'; det.open = lsGet(BK) !== false;
      penLab = function () {
        var k = ed.tool, nm = ed.isFree(k) ? (penNames[k] || k) : '';
        sm.textContent = '🖌 ' + T('قلم‌ها و ابزارهای طراحی', 'Pens & drawing tools') + ' (' + bar.querySelectorAll('button[data-t]').length + ')' + (nm ? ' — ' + T('فعال: ', 'active: ') + nm : '');
      };
      det.addEventListener('toggle', function () { lsSet(BK, det.open); });
      bar.parentNode.insertBefore(det, bar); det.appendChild(sm); det.appendChild(bar); penLab();
    })();
    function profileEditor(id) {
      var cur = id ? FS.shapes.CUSTOM[id] : null, pts = cur ? cur.pts.map(function (a) { return [a[0], a[1]]; }) : FS.shapes.presetProfile('leaf'), sel = -1, drag = false;
      var presets = [['leaf', 'برگ', 'Leaf'], ['blade', 'تیغه', 'Blade'], ['root', 'ریشه', 'Root'], ['swell', 'دوکی', 'Swell'], ['taper', 'مخروطی', 'Taper'], ['flare', 'گشاده‌سر', 'Flare'], ['petal', 'گلبرگ', 'Petal'], ['thorn', 'خار', 'Thorn'], ['needle', 'سوزن', 'Needle'], ['shell', 'صدف', 'Shell']];
      modal('<h3>' + (id ? T('ویرایش قلم شخصی', 'Edit custom pen') : T('ساخت قلم شخصی', 'New custom pen')) + '</h3>' +
        '<div class="muted">' + T('محور افقی = طول خط (از ابتدا تا انتها)، محور عمودی = ضخامت. روی نمودار بزنید تا نقطه اضافه شود، نقطه‌ها را بکشید، و نقطهٔ انتخاب‌شده را با «حذف نقطه» پاک کنید. نقطهٔ اول و آخر فقط بالا و پایین می‌روند.', 'Horizontal = stroke length (start to end), vertical = width. Tap the graph to add a point, drag points, delete the selected one with “Delete point”. The first and last points only move up/down.') + '</div>' +
        '<canvas id="pfC" width="600" height="240" style="width:100%;max-width:440px;height:auto;touch-action:none;border:1px solid #8886;border-radius:8px;display:block;margin:6px 0"></canvas>' +
        '<div class="tools">' + presets.map(function (p) { return '<button class="b" data-pp="' + p[0] + '">' + T(p[1], p[2]) + '</button>'; }).join('') + '</div>' +
        '<div class="row"><button class="b" id="pfDel">✖ ' + T('حذف نقطه', 'Delete point') + '</button><button class="b" id="pfMir">⇋ ' + T('قرینه', 'Mirror') + '</button><button class="b" id="pfRev">↔ ' + T('برعکس', 'Reverse') + '</button></div>' +
        '<div class="pfpv" id="pfPv"></div>' +
        '<label class="f">' + T('نام قلم', 'Pen name') + '<input id="pfName" maxlength="40" value="' + esc(cur ? cur.fa : '') + '"></label>' +
        '<div class="row"><button class="b p" id="pfOk">' + T('ذخیره', 'Save') + '</button><button class="b" id="pfNo">' + T('انصراف', 'Cancel') + '</button></div>', function (b) {
          var cv2 = b.querySelector('#pfC'), cx = cv2.getContext('2d'), W = cv2.width, H = cv2.height, pad = 24, hh = H / 2 - 18;
          function X(t) { return pad + t * (W - 2 * pad); } function Y(w) { return H / 2 - w * hh; }
          function wAt(t) { return FS.shapes.profileW(pts, t); }
          function clamp2(v, a, c) { return Math.max(a, Math.min(c, v)); }
          function paintPv() {
            FS.shapes.CUSTOM.__pv = { fa: '', en: '', pts: pts }; var pv = FS.shapes.previewPath('__pv', {}, true), box = b.querySelector('#pfPv');
            box.innerHTML = pv ? '<svg class="pv big" viewBox="' + pv.x + ' ' + pv.y + ' ' + pv.w + ' ' + pv.h + '" preserveAspectRatio="xMidYMid meet"><path d="' + pv.d + '"/></svg>' : '';
          }
          function paint() {
            cx.clearRect(0, 0, W, H); cx.lineWidth = 1; cx.strokeStyle = 'rgba(128,128,128,.35)'; cx.beginPath(); cx.moveTo(X(0), H / 2); cx.lineTo(X(1), H / 2);
            for (var g = 0; g <= 4; g++) { cx.moveTo(X(g / 4), 10); cx.lineTo(X(g / 4), H - 10); } cx.stroke();
            cx.beginPath(); var i, t; for (i = 0; i <= 160; i++) { t = i / 160; i ? cx.lineTo(X(t), Y(wAt(t))) : cx.moveTo(X(t), Y(wAt(t))); }
            for (i = 160; i >= 0; i--) { t = i / 160; cx.lineTo(X(t), H - Y(wAt(t))); } cx.closePath(); cx.fillStyle = 'rgba(47,133,90,.28)'; cx.fill(); cx.strokeStyle = '#2f855a'; cx.lineWidth = 2; cx.stroke();
            pts.forEach(function (q, k) { cx.beginPath(); cx.arc(X(q[0]), Y(q[1]), 9, 0, 6.2832); cx.fillStyle = k === sel ? '#f59e0b' : '#fff'; cx.fill(); cx.lineWidth = 2; cx.strokeStyle = '#2f855a'; cx.stroke(); });
            paintPv();
          }
          function pos(e) { var r = cv2.getBoundingClientRect(); return { x: (e.clientX - r.left) * W / r.width, y: (e.clientY - r.top) * H / r.height }; }
          cv2.onpointerdown = function (e) {
            var q = pos(e), best = -1, bd = 26, i; pts.forEach(function (p, k) { var d = Math.hypot(X(p[0]) - q.x, Y(p[1]) - q.y); if (d < bd) { bd = d; best = k; } });
            if (best < 0) { var t = clamp2((q.x - pad) / (W - 2 * pad), 0.02, 0.98), w = clamp2(Math.abs(H / 2 - q.y) / hh, 0.03, 1); i = 1; while (i < pts.length - 1 && pts[i][0] < t) i++; pts.splice(i, 0, [t, w]); best = i; }
            sel = best; drag = true; try { cv2.setPointerCapture(e.pointerId); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('app.js', e); } paint(); e.preventDefault();
          };
          cv2.onpointermove = function (e) {
            if (!drag || sel < 0) return; var q = pos(e), p = pts[sel]; p[1] = clamp2(Math.abs(H / 2 - q.y) / hh, 0.03, 1);
            if (sel > 0 && sel < pts.length - 1) p[0] = clamp2((q.x - pad) / (W - 2 * pad), pts[sel - 1][0] + 0.02, pts[sel + 1][0] - 0.02); paint();
          };
          cv2.onpointerup = cv2.onpointercancel = function () { drag = false; };
          b.querySelectorAll('button[data-pp]').forEach(function (x) { x.onclick = function () { pts = FS.shapes.presetProfile(x.dataset.pp); sel = -1; paint(); }; });
          b.querySelector('#pfDel').onclick = function () { if (sel > 0 && sel < pts.length - 1 && pts.length > 2) { pts.splice(sel, 1); sel = -1; paint(); } else toast(T('نقطهٔ میانی را انتخاب کنید', 'Select a middle point')); };
          b.querySelector('#pfMir').onclick = function () { var left = pts.filter(function (p) { return p[0] < 0.49; }), mid = [0.5, wAt(0.5)]; pts = left.concat([mid], left.slice().reverse().map(function (p) { return [1 - p[0], p[1]]; })); sel = -1; paint(); };
          b.querySelector('#pfRev').onclick = function () { pts = pts.map(function (p) { return [1 - p[0], p[1]]; }).reverse(); sel = -1; paint(); };
          b.querySelector('#pfNo').onclick = function () { delete FS.shapes.CUSTOM.__pv; closeModal(); };
          b.querySelector('#pfOk').onclick = function () {
            var name = b.querySelector('#pfName').value.trim() || T('قلم شخصی', 'Custom pen'), nid = id || 'cp_' + Date.now().toString(36);
            var clean = pts.map(function (p) { return [Math.round(p[0] * 1000) / 1000, Math.round(p[1] * 100) / 100]; }); clean[0][0] = 0; clean[clean.length - 1][0] = 1;
            FS.shapes.setCustom(nid, { fa: name, en: name, pts: clean }); delete FS.shapes.CUSTOM.__pv; saveCustoms(); closeModal(); penButton(nid, name); pickTool(nid); toast(T('قلم ذخیره شد', 'Pen saved'));
          };
          paint();
        });
    }
    function toolOptions() {
      var box = $('tl3'), t = ed.tool, defS = ed.defSize();
      if (!(ed.isFree(t) || t === 'shape' || t === 'eraser')) { box.hidden = true; box.innerHTML = ''; return; }
      box.hidden = false; var h = '';
      function slider(id, label, min, max, val) { return '<label class="f">' + label + ' <b id="' + id + 'V">' + val + '</b><input type="range" id="' + id + '" min="' + min + '" max="' + max + '" value="' + val + '"></label>'; }
      if (ed.isFree(t)) {
        if (t !== 'lasso') h += slider('boSize', T('ضخامت قلم', 'Pen size'), 4, Math.round(f.upm * 0.3), ed.brush.size || defS);
        h += slider('boSm', T('نرمی خط', 'Smoothing'), 0, 6, ed.brush.smooth);
        var NB = FS.shapes.NIBS[t];
        if (NB) {
          ed.brush.angles = ed.brush.angles || {}; ed.brush.ratios = ed.brush.ratios || {};
          var curA = ed.brush.angles[t] != null ? ed.brush.angles[t] : (t === 'calli' ? ed.brush.angle : NB.a), curR = Math.round((ed.brush.ratios[t] != null ? ed.brush.ratios[t] : NB.r) * 100);
          h += slider('boAng', T('زاویهٔ نوک قلم °', 'Nib angle °'), 0, 180, curA);
          h += slider('boRat', T('ضخامت لبهٔ نوک % (کم = تیغه‌ای)', 'Nib edge thickness % (low = chisel)'), 2, 60, curR);
        }
        if (t === 'hollow' || t === 'inline') {
          h += '<label class="chk"><input type="checkbox" id="boOU"' + (ed.brush.overUnder !== false ? ' checked' : '') + '> ' + T('عبور از روی/زیر هم (خط پایینی بریده شود)', 'Over/under crossings (cut the lower line)') + '</label>';
          h += slider('boGap', T('فاصلهٔ زیرگذر', 'Under-pass gap'), 0, Math.max(4, Math.round((ed.brush.size || defS) * 0.3)), ed.brush.gap != null ? ed.brush.gap : Math.round((ed.brush.size || defS) * 0.14));
        }
        if (t === 'stamp') {
          var sp = stampDef();
          h += '<div class="tools">' + FS.shapes.STAMP_MOTIFS.map(function (m) { return '<button class="b' + (sp.motif === m[0] ? ' on' : '') + '" data-mo="' + m[0] + '">' + m[1] + ' ' + T(m[2], m[3]) + '</button>'; }).join('') + '</div>';
          h += slider('stGap', T('فاصلهٔ موتیف‌ها %', 'Spacing %'), 40, 300, sp.gap) + slider('stSc', T('اندازهٔ موتیف %', 'Motif size %'), 30, 250, sp.scale) + slider('stRot', T('زاویه نسبت به خط °', 'Angle to the line °'), 0, 90, sp.rot) + slider('stJit', T('تنوع اندازه و زاویه %', 'Size/angle variation %'), 0, 40, sp.jit);
          h += '<label class="chk"><input type="checkbox" id="stAlt"' + (sp.alt ? ' checked' : '') + '> ' + T('یک‌درمیان دو طرف خط', 'Alternate sides') + '</label>';
          h += '<label class="chk"><input type="checkbox" id="stStem"' + (sp.stem ? ' checked' : '') + '> ' + T('ساقهٔ اصلی (خط نازک زیر موتیف‌ها)', 'Main stem (thin line under the motifs)') + '</label>';
        }
        if (t !== 'lasso' && t !== 'stamp') {
          ed.brush.roughs = ed.brush.roughs || {};
          h += slider('boRough', T('زبری لبه %', 'Edge roughness %'), 0, 100, ed.brush.roughs[t] != null ? ed.brush.roughs[t] : Math.round((FS.shapes.ROUGH0[t] || 0) * 100));
        }
        h += slider('boSimp', T('ساده‌سازی نقاط (۰ = خاموش)', 'Point simplification (0 = off)'), 0, 10, ed.brush.simplify == null ? 2 : ed.brush.simplify);
        h += '<label class="chk"><input type="checkbox" id="boCurve"' + (ed.brush.curve !== false ? ' checked' : '') + '> ' + T('تبدیل لبه‌ها به منحنی (نقطهٔ کمتر)', 'Fit curves (fewer points)') + '</label>';
        if (t.indexOf('cp_') === 0 && FS.shapes.CUSTOM[t]) h += '<div class="row"><button class="b" id="cpEdit">✎ ' + T('ویرایش پروفیل', 'Edit profile') + '</button><button class="b d" id="cpDel">🗑 ' + T('حذف این قلم', 'Delete this pen') + '</button></div>';
        h += '<label class="chk"><input type="checkbox" id="boMerge"' + (ed.brush.merge ? ' checked' : '') + '> ' + T('ادغام خودکار با طرح‌های قبلی (حذف همپوشانی)', 'Auto-merge with existing outlines') + '</label>';
        h += '<div class="muted">' + (t === 'lasso' ? T('دور شکل مورد نظر را با انگشت بکشید؛ مسیر خودکار بسته و پر می‌شود.', 'Draw around a shape; it closes and fills automatically.') : (NB ? T('قلم نوک‌پهن: ضخامت خط به جهت حرکت نسبت به زاویهٔ نوک بستگی دارد؛ هر جاروب یک‌پارچه و بدون حذف طرح ساخته می‌شود.', 'Broad-nib pen: stroke width depends on movement relative to the nib angle; each sweep is built as a clean solid outline.') + ({ monoline: T(' تک‌ضخامت گرد: ضخامت یکنواخت با سر گرد؛ مناسب فونت‌های سن‌سریف و گرد.', ' Monoline: uniform width with round ends; ideal for sans and rounded fonts.'), oval: T(' بیضوی: برای سریف‌های انسان‌گرا (Humanist / Garamond).', ' Oval: for humanist / oldstyle serifs.'), blackletter: T(' گوتیک: نوک پهن و زاویه‌دار برای حروف شکسته.', ' Blackletter: broad angled nib for textura / fraktur.'), kufic: T(' کوفی: افقی‌ها ضخیم، عمودی‌ها نازک.', ' Kufic: thick horizontals, thin verticals.'), diwani: T(' دیوانی: نوک گرد با زاویهٔ تند.', ' Diwani: rounded nib at a steep angle.'), shekasteh: T(' شکسته: نوک بسیار باریک و تند.', ' Shekasteh: very fine, steep nib.'), quill: T(' پر: نوک باریک و زاویه‌دار برای خط‌های ظریف و موی‌نازک.', ' Quill: fine angled nib for delicate hairlines.'), reed: T(' نی: نوک تخت و نسبتاً پهن، حالت قلم‌نی سنتی.', ' Reed: broad flat nib like a traditional reed pen.') }[t] || '') : t === 'pointed' ? T('قلم نوک‌تیز: کشیدن رو به پایین ضخیم، رو به بالا نازک (یا با فشار قلم).', 'Pointed pen: downstrokes thick, upstrokes thin (or pen pressure).') : t === 'taper' ? T('قلم مخروطی: از نازک شروع و به‌تدریج ضخیم می‌شود.', 'Taper: starts thin and grows thicker.') : t === 'hollow' ? T('قلم دوسر: خط توخالی (قاب) می‌کشد؛ ضخامت قلم = ضخامت کل قاب. وقتی از روی خط قبلی (یا روی خودش) رد شوید، خط بالایی کامل می‌ماند و خط زیرین در محل عبور بریده می‌شود تا عبور دیده شود.', 'Double-line pen: draws a hollow outlined stroke. Crossing an earlier line (or itself) keeps the top line whole and cuts the lower one so the crossing is visible.') : t === 'inline' ? T('قلم این‌لاین: خط توپر با شکاف باریک در وسط (سبک نمایشی). عبور از روی هم مثل قلم دوسر است.', 'Inline pen: a solid stroke with a thin channel down the middle. Crossings behave like the double-line pen.') : t === 'swell' ? T('دوکی: از نازک شروع، وسط ضخیم، و دوباره نازک می‌شود (Lens/Swell).', 'Swell: thin at both ends, full in the middle.') : t === 'flare' ? T('گشاده‌سر: دو سر باز و وسط باریک (مثل Optima / گلیفیک).', 'Flare: wide ends, narrow waist (Optima / glyphic style).') : t === 'leaf' ? T('برگ: از نازک شروع، نزدیک یک‌سوم مسیر به بیشترین ضخامت می‌رسد و دوباره نوک‌تیز می‌شود.', 'Leaf: starts thin, swells near the first third and tapers to a point.') : t === 'blade' ? T('تیغهٔ سبز: ته ضخیم و به‌تدریج نوک‌تیز، مثل برگ علف.', 'Grass blade: thick base tapering to a sharp tip.') : t === 'twig' ? T('شاخه: ضخامت با نوسان آرام و نامنظم کم می‌شود و انتها نازک است.', 'Twig: gently irregular width that thins toward a fine end.') : t === 'root' ? T('ریشه: شروع ضخیم، افت سریع و دنبالهٔ نازک با لرزش جزئی.', 'Root: heavy start, quick falloff and a thin trailing hair with slight wobble.') : t === 'inkbrush' ? T('قلم‌موی مرکب: حملهٔ سریع، بدنهٔ پرفشار و پایان خشک؛ به فشار/سرعت حساس است.', 'Ink brush: fast attack, full body and a dry-brush exit; responds to pressure/speed.') : t === 'wave' ? T('موج: ضخامت روی طول مسیر به‌صورت موج تغییر می‌کند.', 'Wave: width oscillates along the stroke.') : t === 'wedge' ? T('گوه‌ای: سر ضخیم و پایان نوک‌تیز، شبیه میخ خط میخی.', 'Wedge: heavy head tapering to a point, like a cuneiform stroke.') : T('با انگشت یا قلم بکشید، نیازی به گذاشتن نقطه نیست. روی اسکرین قلم، فشار هم اثر دارد (قلم‌مو).', 'Just draw — no points needed. Pen pressure is used by the brush.'))) + '</div>';
        if (t === 'stamp') h += '<div class="muted">' + T('قلم مهر: روی مسیر شما برگ، گلبرگ، خار و… می‌چیند؛ با یک ضربهٔ کوتاه فقط یک موتیف گذاشته می‌شود. خروجی یک‌پارچه و قابل ویرایش است.', 'Stamp pen: lays leaves, petals, thorns… along your path; a short tap places a single motif. The result is merged and editable.') + '</div>';
        else if (t.indexOf('cp_') === 0) h += '<div class="muted">' + T('قلم شخصی: ضخامت از ابتدا تا انتهای هر خط طبق پروفیلی که کشیده‌اید تغییر می‌کند.', 'Custom pen: the width follows your profile from the start to the end of each stroke.') + '</div>';
      } else if (t === 'shape') {
        h += '<div class="tools">' + FS.shapes.TYPES.map(function (s2) { return '<button class="b' + (ed.shape.type === s2[0] ? ' on' : '') + '" data-sh="' + s2[0] + '">' + s2[1] + ' ' + T(s2[2], s2[3]) + '</button>'; }).join('') + '</div>';
        var st = ed.shape.type;
        if (st === 'line') h += slider('boThick', T('ضخامت خط', 'Line width'), 4, Math.round(f.upm * 0.3), ed.shape.thick || defS);
        else {
          h += '<label class="chk"><input type="checkbox" id="boHollow"' + (ed.shape.hollow ? ' checked' : '') + '> ' + T('توخالی (حلقه / قاب)', 'Hollow (ring / frame)') + '</label>';
          h += slider('boThick', T('ضخامت دیواره (توخالی)', 'Wall thickness (hollow)'), 4, Math.round(f.upm * 0.3), ed.shape.thick || defS);
          h += '<label class="chk"><input type="checkbox" id="boSquare"' + (ed.shape.square ? ' checked' : '') + '> ' + T('نسبت ۱:۱ (مربع/دایره)', 'Keep 1:1 (square/circle)') + '</label>';
        }
        if (st === 'poly' || st === 'star') h += slider('boSides', T('تعداد ضلع/پر', 'Sides / points'), 3, 12, ed.shape.sides);
        if (st === 'round') h += slider('boRound', T('گردی گوشه %', 'Corner radius %'), 0, 50, ed.shape.round);
        h += '<div class="muted">' + T('روی بوم بکشید تا اندازهٔ شکل مشخص شود؛ با «چسبیدن به شبکه» دقیق‌تر می‌شود.', 'Drag on the canvas to size the shape; enable Snap for precision.') + '</div>';
      } else h += '<div class="muted">' + T('روی هر مسیر بزنید تا همان مسیر حذف شود (با ↶ برگشت‌پذیر است).', 'Tap a path to delete it (undo with ↶).') + '</div>';
      box.innerHTML = h;
      function bind(id, fn) { var el = box.querySelector('#' + id); if (!el) return; el.oninput = el.onchange = function () { var v = el.type === 'checkbox' ? el.checked : +el.value; var lab = box.querySelector('#' + id + 'V'); if (lab) lab.textContent = v; fn(v); }; }
      bind('boSize', function (v) { ed.brush.size = v; }); bind('boSm', function (v) { ed.brush.smooth = v; }); bind('boAng', function (v) { ed.brush.angles = ed.brush.angles || {}; ed.brush.angles[t] = v; if (t === 'calli') ed.brush.angle = v; }); bind('boRat', function (v) { ed.brush.ratios = ed.brush.ratios || {}; ed.brush.ratios[t] = v / 100; }); bind('boMerge', function (v) { ed.brush.merge = v; }); bind('boOU', function (v) { ed.brush.overUnder = v; }); bind('boGap', function (v) { ed.brush.gap = v; });
      bind('boThick', function (v) { if (t === 'shape') ed.shape.thick = v; }); bind('boHollow', function (v) { ed.shape.hollow = v; }); bind('boSquare', function (v) { ed.shape.square = v; });
      bind('boSides', function (v) { ed.shape.sides = v; }); bind('boRound', function (v) { ed.shape.round = v; });
      bind('boRough', function (v) { ed.brush.roughs = ed.brush.roughs || {}; ed.brush.roughs[t] = v; savePrefs(); });
      bind('boSimp', function (v) { ed.brush.simplify = v; savePrefs(); }); bind('boCurve', function (v) { ed.brush.curve = v; savePrefs(); });
      bind('stGap', function (v) { stampDef().gap = v; savePrefs(); }); bind('stSc', function (v) { stampDef().scale = v; savePrefs(); }); bind('stRot', function (v) { stampDef().rot = v; savePrefs(); }); bind('stJit', function (v) { stampDef().jit = v; savePrefs(); });
      bind('stAlt', function (v) { stampDef().alt = v; savePrefs(); }); bind('stStem', function (v) { stampDef().stem = v; savePrefs(); });
      box.querySelectorAll('button[data-mo]').forEach(function (b) { b.onclick = function () { stampDef().motif = b.dataset.mo; savePrefs(); toolOptions(); }; });
      var cpE = box.querySelector('#cpEdit'), cpD = box.querySelector('#cpDel');
      if (cpE) cpE.onclick = function () { profileEditor(t); };
      if (cpD) cpD.onclick = async function () {
        if (!(await ask(T('این قلم شخصی حذف شود؟', 'Delete this custom pen?')))) return;
        FS.shapes.removeCustom(t); saveCustoms(); var bt = $('tl1b').querySelector('button[data-t="' + t + '"]'); if (bt) bt.remove(); pickTool('pencil'); toast(T('قلم حذف شد', 'Pen deleted'));
      };
      box.querySelectorAll('button[data-sh]').forEach(function (b) { b.onclick = function () { ed.shape.type = b.dataset.sh; toolOptions(); }; });
    }
    function tg(id, label, get, set) { var b = document.createElement('button'); b.className = 'b' + (get() ? ' on' : ''); b.textContent = label; b.onclick = function () { set(!get()); b.classList.toggle('on', get()); ed.draw(); }; $('tl2').appendChild(b); }
    (function () { /* آشکار/پنهان نقطه‌ها (مربع‌ها و دایره‌ها و دستگیره‌ها)؛ وضعیت در S.hidePts می‌ماند */
      ed.hidePts = !!S.hidePts; var b = document.createElement('button'); b.id = 'btnHidePts';
      function lab() { b.className = 'b' + (ed.hidePts ? ' on' : ''); b.textContent = ed.hidePts ? '🙈 ' + T('نقطه‌ها: پنهان', 'Points: hidden') : '👁 ' + T('نقطه‌ها: آشکار', 'Points: shown'); }
      b.onclick = function () { ed.hidePts = !ed.hidePts; S.hidePts = ed.hidePts; lab(); ed.draw(); }; lab(); $('tl2').appendChild(b);
    })();
    tg('multi', T('چندانتخابی', 'Multi'), function () { return ed.multi; }, function (v) { ed.multi = v; });
    tg('off', T('قلم: نقطهٔ کنترل', 'Pen: off-curve'), function () { return ed.penOff; }, function (v) { ed.penOff = v; });
    tg('snap', T('چسبیدن به شبکه', 'Snap'), function () { return ed.snapOn; }, function (v) { ed.snapOn = v; });
    tg('grid', T('شبکه', 'Grid'), function () { return ed.showGrid; }, function (v) { ed.showGrid = v; });
    tg('orig', T('طرح اصلی', 'Original'), function () { return ed.showOrig; }, function (v) { ed.showOrig = v; });
    tg('pv', '👁 ' + T('پیش‌نمایش فونت', 'Font preview'), function () { return ed.showPreview !== false && !(FS.glyphPreview && !FS.glyphPreview.get().enabled); }, function (v) { ed.showPreview = v; if (FS.glyphPreview) FS.glyphPreview.setEnabled(v); });
    (function () { var b = document.createElement('button'); b.className = 'b'; b.textContent = '🔤 ' + T('فونت پیش‌نمایش…', 'Preview font…'); b.onclick = function () { previewSettingsDialog(); }; $('tl2').appendChild(b); })();
    tg('nums', T('شماره‌ها', 'Numbers'), function () { return ed.showNums; }, function (v) { ed.showNums = v; });
    var act = [['⟲', 'روشن/خاموش منحنی', 'On/Off curve', function () { ed.toggleOn(); }], ['▣', 'انتخاب همه', 'Select all', function () { ed.selectAll(); updateEdHeader(); }], ['⌫', 'حذف انتخاب', 'Delete sel.', function () { ed.removeKeys(ed.selKeys()); }], ['⎘', 'کپی', 'Copy', function () { toast(ed.copySel() + ' ' + T('مسیر کپی شد', 'contours copied')); }], ['⎗', 'چسباندن', 'Paste', function () { ed.paste(); }], ['⊡', 'فیت', 'Fit', function () { ed.fit(); ed.draw(); }]];
    act.forEach(function (a) { var b = document.createElement('button'); b.className = 'b'; b.textContent = a[0] + ' ' + T(a[1], a[2]); b.onclick = a[3]; $('tl2').appendChild(b); });
    function num(id) { return parseFloat($(id).value) || 0; }
    $('trMove').onclick = function () { var dx = num('trX'), dy = num('trY'); ed.transform(function (x, y) { return [x + dx, y + dy]; }); };
    $('trScale').onclick = function () { var a = num('trSX') / 100, b = num('trSY') / 100; ed.transform(function (x, y) { return [x * a, y * b]; }); };
    $('trRotB').onclick = function () { var r = num('trRot') * Math.PI / 180, c = Math.cos(r), s = Math.sin(r); ed.transform(function (x, y) { return [x * c - y * s, x * s + y * c]; }); };
    $('trSkB').onclick = function () { var k = Math.tan(num('trSk') * Math.PI / 180); ed.transform(function (x, y) { return [x + y * k, y]; }); };
    $('trFH').onclick = function () { ed.transform(function (x, y) { return [-x, y]; }); }; $('trFV').onclick = function () { ed.transform(function (x, y) { return [x, -y]; }); };
    $('trRev').onclick = function () { ed.reverse(); }; $('trRound').onclick = function () { ed.roundAll(); }; $('trExt').onclick = function () { ed.addExtrema(); };
    if (window.StudioApp.afterEdit) window.StudioApp.afterEdit(ed);
    $('btnPrev').onclick = function () { if (S.gi > 0) { S.gi--; ed.open(S.gi); updateEdHeader(); } }; $('btnNext').onclick = function () { if (S.gi < f.glyphs.length - 1) { S.gi++; ed.open(S.gi); updateEdHeader(); } };
    function metaEdit(fn) { var g = f.glyphs[S.gi], before = FS.editor.snap(g); fn(g); var after = FS.editor.snap(g); if (JSON.stringify(before) !== JSON.stringify(after)) { pushHistory([{ gi: S.gi, before: before, after: after }]); changed(S.gi, true); } ed.draw(); updateEdHeader(); }
    $('edName').onchange = function () { if (renameGlyph(S.gi, this.value)) ed.draw(); updateEdHeader(); };
    $('edUni').onchange = function () {
      var arr = this.value.split(/[,\s]+/).filter(Boolean).map(function (s) { return parseInt(s.replace(/^(u\+|0x)/i, ''), 16); }).filter(function (n) { return !isNaN(n) && n > 0 && n <= 0x10FFFF; });
      var dup = arr.filter(function (c) { return f.glyphs.some(function (g, i) { return i !== S.gi && g.unicodes.indexOf(c) >= 0; }); });
      if (dup.length) { toast(T('کد تکراری با گلیف دیگر: U+', 'Duplicate code: U+') + hex(dup[0])); updateEdHeader(); return; }
      metaEdit(function (g) { g.unicodes = arr.sort(function (a, b) { return a - b; }); });
    };
    $('edAdv').onchange = function () { var v = Math.max(0, Math.round(+this.value || 0)); metaEdit(function (g) { g.adv = v; }); };
    $('edLsb').onchange = function () { var v = Math.round(+this.value || 0); metaEdit(function (g) { var b = FS.sfnt.bboxOf(g.contours); if (!b) return; var dx = v - b.x0; g.contours.forEach(function (c) { c.forEach(function (p) { p.x += dx; }); }); g.adv += dx; }); };
    $('edRsb').onchange = function () { var v = Math.round(+this.value || 0); metaEdit(function (g) { var b = FS.sfnt.bboxOf(g.contours); if (b) g.adv = Math.max(0, b.x1 + v); }); };
    $('edClr').onclick = function () { metaEdit(function (g) { g.contours = []; }); };
    $('edDup').onclick = function () { var g = f.glyphs[S.gi], ng = { name: g.name + '.copy', adv: g.adv, unicodes: [], contours: JSON.parse(JSON.stringify(g.contours)) }; f.glyphs.push(ng); f.snapshot.push([]); S.ttf = null; S.gi = f.glyphs.length - 1; go('edit'); toast(T('کپی ساخته شد (بدون کد یونیکد)', 'Copy created (no Unicode)')); };
    $('edDel').onclick = async function () {
      if (S.gi === 0) { toast(T('.notdef قابل حذف نیست', '.notdef cannot be deleted')); return; }
      if (!(await ask(T('این گلیف حذف شود؟ جدول‌های جانبی (GSUB/GPOS/kern) که به ترتیب گلیف‌ها وابسته‌اند هنگام خروجی کنار گذاشته می‌شوند و تاریخچه پاک می‌شود.', 'Delete this glyph? Glyph-order dependent tables (GSUB/GPOS/kern) will be dropped on export, and undo history is cleared.')))) return;
      f.glyphs.splice(S.gi, 1); f.snapshot.splice(S.gi, 1); f.origIds.splice(S.gi, 1); f.reordered = true; S.hist = []; S.redo = []; S.ttf = null; S.dirty = true; S.gi = Math.max(0, S.gi - 1); go('glyphs');
    };
  }

  /* ---------- آزمایش ---------- */
  async function loadFace(fname, bytes) {
    var face = new FontFace(fname, bytes.slice().buffer); await face.load();
    document.fonts.forEach(function (x) { if (x.family === fname) document.fonts.delete(x); }); document.fonts.add(face);
  }
  function viewTest() {
    var m = $('main'), sample = S.testText || 'ابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهیء ۰۱۲۳۴۵۶۷۸۹\nThe quick brown fox jumps over the lazy dog 0123456789';
    m.innerHTML = '<div class="card"><div class="row"><button class="b" data-ts="fa">فارسی</button><button class="b" data-ts="ar">عربی</button><button class="b" data-ts="en">English</button><button class="b" data-ts="num">۱۲۳۴۵۶</button></div><div class="test" id="tOut" contenteditable="true" spellcheck="false"></div>' +
      '<div class="row"><label class="f grow">' + T('اندازه', 'Size') + ' <span id="tSzV">40</span><input id="tSz" type="range" min="12" max="160" value="40"></label><label class="f grow">' + T('ارتفاع خط', 'Line height') + ' <span id="tLhV">1.8</span><input id="tLh" type="range" min="1" max="3" step="0.05" value="1.8"></label></div>' +
      '<div class="row"><label class="f grow">' + T('فاصلهٔ حروف', 'Letter spacing') + ' <span id="tLsV">0</span><input id="tLs" type="range" min="-10" max="20" step="0.5" value="0"></label><label class="f grow">' + T('وزن نمایش', 'Display weight') + ' <select id="tWt"><option>100</option><option>200</option><option>300</option><option selected>400</option><option>500</option><option>600</option><option>700</option><option>800</option><option>900</option></select></label></div>' +
      '<div class="row"><label class="chk"><input type="checkbox" id="tRtl" ' + (fa ? 'checked' : '') + '> RTL</label><label class="chk"><input type="checkbox" id="tOrig"> ' + T('مقایسه با فونت اصلی (زیر)', 'Compare with original (below)') + '</label></div>' +
      '<label class="f">' + T('ویژگی‌های OpenType (مثل "liga" 0, "ss01")', 'OpenType features (e.g. "liga" 0, "ss01")') + '<input id="tFeat" dir="ltr" placeholder=\'"calt" 1\'></label>' +
      '<div class="muted" id="tNote"></div><div class="test" id="tOrigOut" hidden contenteditable="false" style="margin-top:8px;opacity:.75"></div></div>';
    var out = $('tOut'), oo = $('tOrigOut'); out.textContent = sample;
    m.querySelectorAll('[data-ts]').forEach(function (b) { b.onclick = function () { var v = b.dataset.ts === 'fa' ? 'سلام ایران دوست‌داشتنی\nمی‌خواهم فونت فارسی خودم را بسازم.' : b.dataset.ts === 'ar' ? 'مرحبا بكم في عالم الخطوط العربية' : b.dataset.ts === 'en' ? 'The quick brown fox jumps over the lazy dog' : '۱۲۳۴۵۶۷۸۹۰ 1234567890'; out.textContent = v; S.testText = v; }; });
    function style() { var sz = $('tSz').value + 'px', dir = $('tRtl').checked ? 'rtl' : 'ltr', ft = $('tFeat').value.trim(), lh = $('tLh').value, ls = $('tLs').value + 'px', wt = $('tWt').value; $('tSzV').textContent = $('tSz').value; $('tLhV').textContent = lh; $('tLsV').textContent = ls; [out, oo].forEach(function (el) { el.style.fontSize = sz; el.style.direction = dir; el.style.fontFeatureSettings = ft || 'normal'; el.style.lineHeight = lh; el.style.letterSpacing = ls; el.style.fontWeight = wt; }); }
    ['tSz', 'tRtl', 'tFeat', 'tLh', 'tLs', 'tWt'].forEach(function (id) { $(id).oninput = style; }); style();
    out.oninput = function () { S.testText = out.innerText; oo.textContent = out.innerText; };
    async function build() {
      var gen = ++S.testGen; $('tNote').textContent = T('در حال ساخت فونت آزمایشی…', 'Building test font…');
      await new Promise(function (r) { setTimeout(r, 20); });
      try { var ttf = buildTtf(); await loadFace('StudioTest', ttf); if (gen !== S.testGen) return; out.style.fontFamily = '"StudioTest"'; $('tNote').textContent = T('این متن با فونت در حال ویرایش نمایش داده می‌شود.', 'This text uses the font being edited.') + (S.font.lastDropped && S.font.lastDropped.length ? ' ⚠ ' + T('جدول‌های حذف‌شده: ', 'Dropped tables: ') + S.font.lastDropped.join(', ') : ''); }
      catch (e) { $('tNote').textContent = '⚠ ' + e.message; }
    }
    $('tOrig').onchange = async function () { oo.hidden = !this.checked; if (this.checked) { oo.textContent = out.innerText; if (S.origBytes) { try { await loadFace('StudioOrig', S.origBytes); oo.style.fontFamily = '"StudioOrig"'; } catch (e) { oo.textContent = '⚠ ' + e.message; } } else oo.textContent = T('فونت اصلی در دسترس نیست (پروژه یا فونت تازه).', 'No original font available.'); } };
    build();
  }

  /* ---------- اطلاعات ---------- */
  var NAME_FIELDS = [[1, 'خانوادهٔ فونت (Family)', 'Family'], [2, 'زیرخانواده (Subfamily)', 'Subfamily'], [4, 'نام کامل', 'Full name'], [6, 'نام PostScript (بدون فاصله)', 'PostScript name'], [5, 'نسخه', 'Version'], [0, 'حق کپی‌رایت', 'Copyright'], [8, 'سازنده', 'Manufacturer'], [9, 'طراح', 'Designer'], [10, 'توضیحات', 'Description'], [11, 'نشانی سازنده', 'Vendor URL'], [12, 'نشانی طراح', 'Designer URL'], [13, 'مجوز', 'License'], [14, 'نشانی مجوز', 'License URL']];
  function viewInfo() {
    var m = $('main'), f = S.font, o = f.os2;
    m.innerHTML = '<div class="card"><h3>' + T('نام‌ها', 'Names') + '</h3>' + NAME_FIELDS.map(function (n) { return '<label class="f">' + T(n[1], n[2]) + '<input class="nm" data-id="' + n[0] + '" value="' + esc(getName(n[0])) + '"></label>'; }).join('') +
      '<label class="f">' + T('نام فارسی خانواده (اختیاری)', 'Persian family name (optional)') + '<input class="nm" data-id="1" data-lid="1065" value="' + esc(getName(1, 0x429)) + '"></label></div>' +
      '<div class="card"><h3>' + T('اندازه‌ها و فاصله‌های عمودی', 'Metrics') + '</h3><div class="row">' +
      mi('upm', 'UPM', f.upm, true) + mi('asc', 'Ascent (hhea)', f.hhea.asc) + mi('desc', 'Descent (hhea)', f.hhea.desc) + mi('gap', 'LineGap', f.hhea.gap) +
      mi('tasc', 'Typo Ascender', o.typoAsc) + mi('tdesc', 'Typo Descender', o.typoDesc) + mi('tgap', 'Typo LineGap', o.typoGap) + mi('wasc', 'Win Ascent', o.winAsc) + mi('wdesc', 'Win Descent', o.winDesc) + mi('xh', 'x-Height', o.xHeight) + mi('ch', 'Cap Height', o.capHeight) + '</div>' +
      '<div class="row"><button class="b" id="iAuto">⚙ ' + T('محاسبهٔ خودکار از طرح گلیف‌ها', 'Auto-calc from glyph outlines') + '</button></div><div class="muted">' + T('تغییر UPM فقط عدد را عوض می‌کند؛ برای تغییر مقیاس طرح‌ها از «ابزارها» استفاده کنید.', 'Changing UPM only changes the number; use Tools to rescale outlines.') + '</div></div>' +
      '<div class="card"><h3>' + T('سبک و ویژگی‌ها', 'Style & flags') + '</h3><div class="row">' + mi('wt', T('وزن (۱۰۰–۹۰۰)', 'Weight (100–900)'), o.weight) + mi('wd', T('عرض (۱–۹)', 'Width (1–9)'), o.width) + mi('ia', T('زاویهٔ کج (ایتالیک)', 'Italic angle'), f.post.italicAngle) + mi('up', 'Underline pos', f.post.underlinePosition) + mi('ut', 'Underline thick', f.post.underlineThickness) + '</div>' +
      '<label class="chk"><input type="checkbox" id="iBold" ' + (f.head.macStyle & 1 ? 'checked' : '') + '> Bold</label><label class="chk"><input type="checkbox" id="iItal" ' + (f.head.macStyle & 2 ? 'checked' : '') + '> Italic</label><label class="chk"><input type="checkbox" id="iMono" ' + (f.post.isFixedPitch ? 'checked' : '') + '> ' + T('تک‌فاصله (Monospace)', 'Monospace') + '</label><label class="chk"><input type="checkbox" id="iTypo" ' + (o.useTypo ? 'checked' : '') + '> USE_TYPO_METRICS</label>' +
      '<label class="f">' + T('مجوز جاسازی (fsType)', 'Embedding (fsType)') + '<select id="iFs"><option value="0">0 — ' + T('نصب و جاسازی آزاد', 'Installable') + '</option><option value="2">2 — ' + T('محدود', 'Restricted') + '</option><option value="4">4 — Preview &amp; Print</option><option value="8">8 — ' + T('قابل‌ویرایش', 'Editable') + '</option></select></label></div>';
    function mi(id, label, val, ro) { return '<label class="f">' + label + '<input type="number" class="mt" id="mt_' + id + '" value="' + val + '"' + (ro ? ' readonly' : '') + '></label>'; }
    m.querySelectorAll('.nm').forEach(function (i) { i.onchange = function () { setName(+i.dataset.id, i.value.trim(), i.dataset.lid ? +i.dataset.lid : 0x409); S.dirty = true; S.ttf = null; if (i.dataset.id === '1') $('sub').textContent = fam(); }; });
    var map = { asc: function (v) { f.hhea.asc = v; }, desc: function (v) { f.hhea.desc = v; }, gap: function (v) { f.hhea.gap = v; }, tasc: function (v) { o.typoAsc = v; }, tdesc: function (v) { o.typoDesc = v; }, tgap: function (v) { o.typoGap = v; }, wasc: function (v) { o.winAsc = Math.max(0, v); }, wdesc: function (v) { o.winDesc = Math.max(0, v); }, xh: function (v) { o.xHeight = v; }, ch: function (v) { o.capHeight = v; }, wt: function (v) { o.weight = v; }, wd: function (v) { o.width = v; }, ia: function (v) { f.post.italicAngle = v; }, up: function (v) { f.post.underlinePosition = v; }, ut: function (v) { f.post.underlineThickness = v; } };
    m.querySelectorAll('.mt').forEach(function (i) { i.onchange = function () { var k = i.id.slice(3); if (map[k]) { map[k](+i.value || 0); S.dirty = true; S.ttf = null; } }; });
    function flag(id, fn) { $(id).onchange = function () { fn(this.checked); S.dirty = true; S.ttf = null; }; }
    flag('iBold', function (v) { f.head.macStyle = v ? f.head.macStyle | 1 : f.head.macStyle & ~1; }); flag('iItal', function (v) { f.head.macStyle = v ? f.head.macStyle | 2 : f.head.macStyle & ~2; });
    flag('iMono', function (v) { f.post.isFixedPitch = v ? 1 : 0; }); flag('iTypo', function (v) { o.useTypo = v; });
    $('iFs').value = String(o.fsType & 14 || 0); $('iFs').onchange = function () { o.fsType = +this.value; S.dirty = true; S.ttf = null; };
    $('iAuto').onclick = function () {
      var top = 0, bot = 0, xh = 0, ch = 0;
      f.glyphs.forEach(function (g) { var b = FS.sfnt.bboxOf(g.contours); if (!b || !g.unicodes.length) return; top = Math.max(top, b.y1); bot = Math.min(bot, b.y0); if (g.unicodes[0] === 0x78) xh = b.y1; if (g.unicodes[0] === 0x48) ch = b.y1; });
      f.hhea.asc = top; f.hhea.desc = bot; o.typoAsc = top; o.typoDesc = bot; o.winAsc = top; o.winDesc = Math.abs(bot); if (xh) o.xHeight = xh; if (ch) o.capHeight = ch; S.dirty = true; S.ttf = null; viewInfo(); toast(T('محاسبه شد', 'Calculated'));
    };
  }

  /* ---------- ابزارها ---------- */
  function scope() {
    var v = ($('scope') && $('scope').value) || 'all', r = ($('scopeR') && $('scopeR').value || '').trim(), res = [];
    var ranges = r ? r.split(/[,\s]+/).map(function (x) { var p = x.split('-').map(function (y) { return parseInt(y, 16); }); return [p[0], isNaN(p[1]) ? p[0] : p[1]]; }) : null;
    S.font.glyphs.forEach(function (g, i) {
      if (v === 'mapped' && !g.unicodes.length) return; if (v === 'filled' && !g.contours.length) return;
      if (ranges && !g.unicodes.some(function (u) { return ranges.some(function (rg) { return u >= rg[0] && u <= rg[1]; }); })) return;
      res.push(i);
    });
    return res;
  }
  function batch(label, fn) {
    var ids = scope(); if (!ids.length) { toast(T('گلیفی در این محدوده نیست', 'No glyphs in scope')); return; }
    var items = []; ids.forEach(function (i) { var g = S.font.glyphs[i], b = FS.editor.snap(g); fn(g, i); var a = FS.editor.snap(g); if (JSON.stringify(a) !== JSON.stringify(b)) items.push({ gi: i, before: b, after: a }); });
    if (items.length) { pushHistory(items); S.ttf = null; S.dirty = true; Host.setUnsaved(true); }
    toast(label + ': ' + items.length + ' ' + T('گلیف تغییر کرد', 'glyphs changed'));
  }
  function inside(pt, poly) { var c = false; for (var i = 0, j = poly.length - 1; i < poly.length; j = i++) { var a = poly[i], b = poly[j]; if ((a.y > pt.y) !== (b.y > pt.y) && pt.x < (b.x - a.x) * (pt.y - a.y) / (b.y - a.y) + a.x) c = !c; } return c; }
  function fixDirections(g) {
    var cs = g.contours; cs.forEach(function (c, i) { var depth = 0; cs.forEach(function (o, j) { if (i !== j && inside(c[0], o)) depth++; }); var area = FS.editor.signedArea(c), wantCW = depth % 2 === 0; if ((wantCW && area > 0) || (!wantCW && area < 0)) { var f = c[0], r = c.slice(1).reverse(); r.unshift(f); r.forEach(function (p, k) { c[k] = p; }); } });
  }
  function validate() {
    var f = S.font, res = [], seen = {}, names = {}, pointCount = 0, contourCount = 0;
    if (!f.glyphs[0] || f.glyphs[0].name !== '.notdef') res.push(['err', '.notdef اولین گلیف نیست']);
    else if (!f.glyphs[0].contours.length) res.push(['warn', '.notdef خالی است (بهتر است یک شکل ساده داشته باشد)']);
    if (!getName(1)) res.push(['err', 'نام خانواده (Family) خالی است']);
    if (!getName(6)) res.push(['warn', 'نام PostScript خالی است']);
    if (!f.upm || f.upm < 16 || f.upm > 16384) res.push(['warn', 'UPM خارج از محدودهٔ معمول است: ' + f.upm]);
    if (f.hhea.asc <= f.hhea.desc) res.push(['err', 'Ascent باید از Descent بزرگ‌تر باشد']);
    if (f.os2 && f.os2.weight < 1) res.push(['warn', 'وزن فونت نامعتبر است']);
    f.glyphs.forEach(function (g, i) {
      var key = g.name || '';
      if (key) { if (names[key] !== undefined) res.push(['err', 'نام گلیف تکراری: ' + key + ' (#' + names[key] + ' و #' + i + ')']); else names[key] = i; }
      if (g.adv < 0) res.push(['err', '#' + i + ' ' + g.name + ': عرض advance منفی است']);
      if (g.adv === 0 && g.unicodes.length && [0x20,0xA0,0x200B,0x200C,0x200D,0x200E,0x200F,0x2009,0x2003,0x2002].indexOf(g.unicodes[0]) < 0) res.push(['warn', '#' + i + ' ' + g.name + ': advance صفر است']);
      g.unicodes.forEach(function (u) {
        if (!Number.isInteger(u) || u < 0 || u > 0x10FFFF) res.push(['err', '#' + i + ' ' + g.name + ': کد یونیکد نامعتبر']);
        if (seen[u] !== undefined) res.push(['err', 'U+' + hex(u) + ' به دو گلیف داده شده: #' + seen[u] + ' و #' + i]);
        seen[u] = i;
      });
      var b = FS.sfnt.bboxOf(g.contours);
      if (b && (b.x0 < -f.upm * 2 || b.x1 > f.upm * 4 || b.y0 < -f.upm * 2 || b.y1 > f.upm * 3)) res.push(['warn', '#' + i + ' ' + g.name + ': طرح بسیار دور از محدودهٔ معمول است']);
      if (b && g.adv < b.x1) res.push(['warn', '#' + i + ' ' + g.name + ': advance از لبهٔ راست طرح کمتر است']);
      g.contours.forEach(function (c) {
        contourCount++; pointCount += c.length;
        if (c.length < 3) res.push(['warn', '#' + i + ' ' + g.name + ': مسیر با کمتر از ۳ نقطه']);
        if (!c.some(function (p) { return p && p.on; })) res.push(['warn', '#' + i + ' ' + g.name + ': مسیر نقطهٔ روی منحنی ندارد']);
        c.forEach(function (pt) { if (!Number.isFinite(pt.x) || !Number.isFinite(pt.y)) res.push(['err', '#' + i + ' ' + g.name + ': مختصات غیرعددی']); });
      });
      if (b && g.contours.length) {
        var big = g.contours.reduce(function (a, c) { return Math.abs(FS.editor.signedArea(c)) > Math.abs(FS.editor.signedArea(a)) ? c : a; });
        if (FS.editor.signedArea(big) > 0) res.push(['warn', '#' + i + ' ' + g.name + ': جهت مسیر بیرونی ساعت‌گرد نیست']);
      }
      if (g.unicodes.length && !g.contours.length && [0x20,0xA0,0x200B,0x200C,0x200D,0x200E,0x200F,0x2009,0x2003,0x2002].indexOf(g.unicodes[0]) < 0) res.push(['warn', '#' + i + ' ' + g.name + ': کد دارد ولی خالی است']);
    });
    if (!seen[0x20]) res.push(['warn', 'کد فاصله U+0020 در cmap پیدا نشد']);
    if (!seen[0x200C]) res.push(['warn', 'نیم‌فاصله U+200C در cmap پیدا نشد؛ برای فارسی مهم است']);
    if (!seen[0x06CC]) res.push(['warn', 'ی فارسی U+06CC در cmap پیدا نشد']);
    if (!seen[0x06A9]) res.push(['warn', 'ک فارسی U+06A9 در cmap پیدا نشد']);
    if (f.extra && f.extra.fvar) res.push(['warn', 'فونت Variable است؛ خروجی Studio نمونهٔ ثابت خواهد بود']);
    if (f.extra && f.extra['CFF ']) res.push(['warn', 'منبع CFF/OTF است؛ خروجی Studio به TrueType (glyf) تبدیل می‌شود']);
    if (f.lastDropped && f.lastDropped.length) res.push(['warn', 'در آخرین ساخت خروجی این جدول‌ها حذف شدند: ' + f.lastDropped.join(', ')]);
    res.summary = { glyphs: f.glyphs.length, mapped: Object.keys(seen).length, contours: contourCount, points: pointCount };
    return res;
  }
  var BLOCKS = [['لاتین پایه', 0x20, 0x7E], ['لاتین ۱', 0xA0, 0xFF], ['لاتین گسترده A/B', 0x100, 0x24F], ['عربی/فارسی', 0x600, 0x6FF], ['عربی تکمیلی', 0x750, 0x77F], ['عربی گسترده A', 0x8A0, 0x8FF], ['اشکال نمایشی عربی A', 0xFB50, 0xFDFF], ['اشکال نمایشی عربی B', 0xFE70, 0xFEFF], ['عبری (مثلاً پهلوی کتابی)', 0x590, 0x5FF], ['گرجی تکمیلی (دبیره سینک)', 0x2D00, 0x2D2F], ['فاصله‌ها و نشانه‌ها', 0x2000, 0x206F], ['محدودهٔ خصوصی (PUA)', 0xE000, 0xF8FF]];
  var FA_ESSENTIAL = [0x0621, 0x0622, 0x0623, 0x0624, 0x0625, 0x0626, 0x0627, 0x0628, 0x0629, 0x062A, 0x062B, 0x062C, 0x062D, 0x062E, 0x062F, 0x0630, 0x0631, 0x0632, 0x0633, 0x0634, 0x0635, 0x0636, 0x0637, 0x0638, 0x0639, 0x063A, 0x0641, 0x0642, 0x0644, 0x0645, 0x0646, 0x0647, 0x0648, 0x067E, 0x0686, 0x0698, 0x06A9, 0x06AF, 0x06CC, 0x06F0, 0x06F1, 0x06F2, 0x06F3, 0x06F4, 0x06F5, 0x06F6, 0x06F7, 0x06F8, 0x06F9, 0x060C, 0x061B, 0x061F, 0x200C];
  function viewTools() {
    var m = $('main');
    m.innerHTML = '<details open><summary>' + T('عملیات گروهی', 'Batch operations') + '</summary><div class="row"><label class="f">' + T('روی', 'Scope') + '<select id="scope"><option value="all">' + T('همهٔ گلیف‌ها', 'All glyphs') + '</option><option value="mapped">' + T('گلیف‌های دارای کد', 'Mapped') + '</option><option value="filled">' + T('گلیف‌های دارای طرح', 'Drawn') + '</option></select></label><label class="f grow">' + T('محدودهٔ یونیکد (هگز، مثل 0600-06FF,FB50-FDFF)', 'Unicode ranges (hex)') + '<input id="scopeR" dir="ltr"></label></div>' +
      '<div class="row"><label class="f">% <input id="bScale" type="number" value="100"></label><button class="b" id="bScaleB">' + T('تغییر مقیاس طرح‌ها', 'Scale outlines') + '</button><label class="f">Y<input id="bShift" type="number" value="0"></label><button class="b" id="bShiftB">' + T('جابه‌جایی عمودی', 'Shift vertically') + '</button></div>' +
      '<div class="row"><label class="f">LSB<input id="bL" type="number" value="50"></label><label class="f">RSB<input id="bR" type="number" value="50"></label><button class="b" id="bSB">' + T('تنظیم فاصلهٔ کناری', 'Set side bearings') + '</button><label class="f">' + T('عرض ثابت', 'Fixed adv') + '<input id="bAdv" type="number" value="600"></label><button class="b" id="bAdvB">' + T('اعمال', 'Apply') + '</button></div>' +
      '<div class="row"><button class="b" id="bRound">' + T('گردکردن مختصات', 'Round coords') + '</button><button class="b" id="bDir">' + T('اصلاح جهت مسیرها', 'Fix directions') + '</button><button class="b" id="bExt">' + T('افزودن نقاط حدی', 'Add extrema') + '</button><button class="b" id="bCtr">' + T('وسط‌چین کردن طرح در عرض', 'Center in advance') + '</button></div></details>' +
      '<details><summary>' + T('نگاشت یونیکد (cmap)', 'Unicode map (cmap)') + '</summary><div class="row"><input id="cmQ" class="grow" placeholder="' + T('فیلتر: کد یا نام', 'Filter: code or name') + '"><button class="b" id="cmCsv">CSV ⇩</button><button class="b" id="cmImp">CSV ⇧</button></div><div class="row"><label class="f">' + T('کد', 'Code') + '<input id="cmC" dir="ltr" placeholder="06CC"></label><label class="f">' + T('نام یا شمارهٔ گلیف', 'Glyph name/index') + '<input id="cmG" dir="ltr"></label><button class="b" id="cmAdd">' + T('نگاشت', 'Map') + '</button></div><div class="list" id="cmL"></div></details>' +
      '<details><summary>' + T('بررسی سلامت فونت', 'Font health check') + '</summary><div class="row"><button class="b p" id="vRun">🔍 ' + T('بررسی', 'Run check') + '</button><button class="b" id="vReport">⇩ ' + T('گزارش', 'Report') + '</button></div><div class="muted" id="vSummary" style="margin-top:6px"></div><div class="list" id="vL" style="margin-top:6px"></div></details>' +
      '<details><summary>' + T('پوشش یونیکد (فارسی/عربی/پهلوی…)', 'Unicode coverage') + '</summary><div id="covL"></div></details>' +
      '<details><summary>' + T('ورود طرح از SVG به گلیف فعلی', 'Import SVG into current glyph') + '</summary><textarea id="svD" dir="ltr" placeholder="M10 10 L90 10 …  یا محتوای فایل .svg"></textarea><div class="row"><button class="b" id="svFile">' + T('انتخاب فایل SVG', 'Pick SVG file') + '</button><label class="f">' + T('ارتفاع', 'Height') + '<input id="svH" type="number" value="' + Math.round(S.font.upm * .7) + '"></label><label class="f">' + T('کف (y)', 'Bottom y') + '<input id="svY" type="number" value="0"></label><label class="f">LSB<input id="svL" type="number" value="' + Math.round(S.font.upm * .05) + '"></label></div><button class="b p" id="svGo">' + T('وارد کن به گلیف #', 'Import into glyph #') + S.gi + '</button></details>' +
      '<details><summary>' + T('وارد کردن گلیف‌ها از فونت دیگر', 'Import glyphs from another font') + '</summary><div class="muted">' + T('گلیف‌ها بر اساس کد یونیکد جایگزین/افزوده می‌شوند و در صورت تفاوت UPM مقیاس می‌گیرند.', 'Glyphs are matched by Unicode and rescaled if UPM differs.') + '</div><label class="f">' + T('محدودهٔ یونیکد (خالی = همه)', 'Unicode ranges (empty = all)') + '<input id="mgR" dir="ltr" placeholder="0600-06FF"></label><label class="chk"><input type="checkbox" id="mgRep" checked> ' + T('جایگزینی گلیف‌های موجود', 'Replace existing') + '</label><button class="b p" id="mgGo">' + T('انتخاب فونت و ادغام', 'Pick font and merge') + '</button></details>';
    $('bScaleB').onclick = function () { var k = (+$('bScale').value || 100) / 100; batch(T('مقیاس', 'Scale'), function (g) { g.contours.forEach(function (c) { c.forEach(function (p) { p.x = Math.round(p.x * k); p.y = Math.round(p.y * k); }); }); g.adv = Math.round(g.adv * k); }); };
    $('bShiftB').onclick = function () { var dy = Math.round(+$('bShift').value || 0); batch(T('جابه‌جایی', 'Shift'), function (g) { g.contours.forEach(function (c) { c.forEach(function (p) { p.y += dy; }); }); }); };
    $('bSB').onclick = function () { var l = Math.round(+$('bL').value || 0), r = Math.round(+$('bR').value || 0); batch(T('فاصله کناری', 'Bearings'), function (g) { var b = FS.sfnt.bboxOf(g.contours); if (!b) return; var dx = l - b.x0; g.contours.forEach(function (c) { c.forEach(function (p) { p.x += dx; }); }); g.adv = b.x1 + dx + r; }); };
    $('bAdvB').onclick = function () { var a = Math.round(+$('bAdv').value || 0); batch(T('عرض ثابت', 'Fixed advance'), function (g) { g.adv = a; }); };
    $('bRound').onclick = function () { batch(T('گردکردن', 'Round'), function (g) { g.contours.forEach(function (c) { c.forEach(function (p) { p.x = Math.round(p.x); p.y = Math.round(p.y); }); }); }); };
    $('bDir').onclick = function () { batch(T('اصلاح جهت', 'Directions'), function (g) { FS.editor.normalizeGlyph(g); fixDirections(g); }); };
    $('bExt').onclick = function () { batch(T('نقاط حدی', 'Extrema'), function (g) { FS.editor.addExtrema(g); }); };
    $('bCtr').onclick = function () { batch(T('وسط‌چین', 'Center'), function (g) { var b = FS.sfnt.bboxOf(g.contours); if (!b) return; var dx = Math.round((g.adv - (b.x1 - b.x0)) / 2 - b.x0); g.contours.forEach(function (c) { c.forEach(function (p) { p.x += dx; }); }); }); };
    function cmapList() {
      var q = $('cmQ').value.trim().toLowerCase(), rows = []; S.font.glyphs.forEach(function (g, i) { g.unicodes.forEach(function (u) { if (!q || hex(u).toLowerCase().indexOf(q.replace(/^u\+/, '')) >= 0 || g.name.toLowerCase().indexOf(q) >= 0) rows.push([u, i, g.name]); }); });
      rows.sort(function (a, b) { return a[0] - b[0]; }); var L = $('cmL'); L.innerHTML = rows.slice(0, 300).map(function (r) { return '<div><span dir="ltr">U+' + hex(r[0]) + ' ' + esc(String.fromCodePoint(r[0] < 0x20 ? 0xB7 : r[0])) + '</span><span dir="ltr">#' + r[1] + ' ' + esc(r[2]) + '</span><button class="b d cmDel" data-u="' + r[0] + '" data-g="' + r[1] + '">✖</button></div>'; }).join('') + (rows.length > 300 ? '<div class="muted">… ' + (rows.length - 300) + '</div>' : '');
      L.querySelectorAll('.cmDel').forEach(function (b) { b.onclick = function () { var g = S.font.glyphs[+b.dataset.g]; g.unicodes = g.unicodes.filter(function (u) { return u !== +b.dataset.u; }); S.ttf = null; S.dirty = true; cmapList(); }; });
    }
    cmapList(); $('cmQ').oninput = cmapList;
    function findGlyph(s) { s = s.trim(); if (/^#?\d+$/.test(s)) return +s.replace('#', ''); return S.font.glyphs.findIndex(function (g) { return g.name === s; }); }
    $('cmAdd').onclick = function () { var u = parseInt($('cmC').value.replace(/^(u\+|0x)/i, ''), 16), gi = findGlyph($('cmG').value); if (isNaN(u) || gi < 0 || !S.font.glyphs[gi]) { toast(T('ورودی نامعتبر', 'Invalid input')); return; } S.font.glyphs.forEach(function (g) { g.unicodes = g.unicodes.filter(function (x) { return x !== u; }); }); var g = S.font.glyphs[gi]; g.unicodes.push(u); g.unicodes.sort(function (a, b) { return a - b; }); S.ttf = null; S.dirty = true; cmapList(); };
    $('cmCsv').onclick = function () { var rows = ['unicode,glyph']; S.font.glyphs.forEach(function (g) { g.unicodes.forEach(function (u) { rows.push(hex(u) + ',' + g.name); }); }); Host.saveFile(rows.join('\n'), FS.io.slug(fam()) + '-cmap.csv', 'text/csv'); };
    $('cmImp').onclick = async function () { var fl = await Host.pickFiles({}); if (!fl.length) return; var u8 = await Host.fetchBytes(fl[0].url || fl[0]), n = 0; new TextDecoder().decode(u8).split(/\r?\n/).forEach(function (ln) { var p = ln.split(','); var u = parseInt(p[0], 16), gi = p[1] ? S.font.glyphs.findIndex(function (g) { return g.name === p[1].trim(); }) : -1; if (!isNaN(u) && gi >= 0) { S.font.glyphs.forEach(function (g) { g.unicodes = g.unicodes.filter(function (x) { return x !== u; }); }); S.font.glyphs[gi].unicodes.push(u); n++; } }); S.ttf = null; S.dirty = true; cmapList(); toast(n + ' ' + T('نگاشت وارد شد', 'mappings imported')); };
    function renderValidation() { var r = validate(), er = r.filter(function (x) { return x[0] === 'err'; }).length, wa = r.filter(function (x) { return x[0] === 'warn'; }).length; $('vSummary').textContent = r.summary.glyphs + ' ' + T('گلیف', 'glyphs') + ' · ' + r.summary.mapped + ' ' + T('نگاشت', 'mapped') + ' · ' + r.summary.contours + ' ' + T('مسیر', 'contours') + ' · ' + r.summary.points + ' ' + T('نقطه', 'points') + ' · ' + (er ? '✖ ' + er + ' ' + T('خطا', 'errors') : '✔ ' + T('بدون خطای جدی', 'no critical errors')) + (wa ? ' · ⚠ ' + wa + ' ' + T('هشدار', 'warnings') : ''); $('vL').innerHTML = r.length ? r.slice(0, 400).map(function (x) { return '<div class="' + x[0] + '">' + (x[0] === 'err' ? '✖ ' : '⚠ ') + esc(x[1]) + '</div>'; }).join('') + (r.length > 400 ? '<div class="muted">… ' + (r.length - 400) + '</div>' : '') : '<div class="ok">✔ ' + T('مشکلی پیدا نشد', 'No problems found') + '</div>'; return r; }
    $('vRun').onclick = renderValidation;
    $('vReport').onclick = function () { var r = renderValidation(), lines = ['Font Studio Health Report', 'Family: ' + fam(), 'Glyphs: ' + r.summary.glyphs, 'Mapped: ' + r.summary.mapped, 'Contours: ' + r.summary.contours, 'Points: ' + r.summary.points, '', 'Issues:']; r.forEach(function (x) { lines.push((x[0] === 'err' ? '[ERROR] ' : '[WARN] ') + x[1]); }); Host.saveFile(lines.join('\n'), FS.io.slug(fam()) + '-font-health.txt', 'text/plain'); };
    var have = {}; S.font.glyphs.forEach(function (g) { g.unicodes.forEach(function (u) { have[u] = 1; }); });
    var miss = FA_ESSENTIAL.filter(function (u) { return !have[u]; });
    $('covL').innerHTML = BLOCKS.map(function (b) { var n = 0; for (var u in have) if (+u >= b[1] && +u <= b[2]) n++; var tot = b[2] - b[1] + 1; return '<div class="row"><span class="grow">' + esc(b[0]) + ' <small class="muted" dir="ltr">' + hex(b[1]) + '–' + hex(b[2]) + '</small></span><b>' + n + '</b><span class="muted">/ ' + tot + '</span></div>'; }).join('') +
      '<div class="card" style="margin-top:8px"><b>' + T('حروف ضروری فارسی', 'Essential Persian') + ':</b> ' + (miss.length ? '<span class="warn">' + T('کم: ', 'Missing: ') + miss.map(function (u) { return String.fromCodePoint(u) + ' (' + hex(u) + ')'; }).join('، ') + '</span>' : '<span class="ok">✔ ' + T('کامل', 'complete') + '</span>') + '</div>';
    if (window.StudioApp.afterTools) window.StudioApp.afterTools(m);
    $('svFile').onclick = async function () { var fl = await Host.pickFiles({}); if (!fl.length) return; var u8 = await Host.fetchBytes(fl[0].url || fl[0]); $('svD').value = new TextDecoder().decode(u8); };
    $('svGo').onclick = function () {
      var txt = $('svD').value.trim(); if (!txt) return; var d = /<svg|<path|<rect|<circle/i.test(txt) ? FS.svg.pathsFromSvg(txt) : txt; if (!d) { toast(T('مسیری پیدا نشد', 'No path found')); return; }
      var r = FS.svg.toGlyphContours(d, +$('svH').value || S.font.upm * .7, +$('svY').value || 0, +$('svL').value || 0), g = S.font.glyphs[S.gi], before = FS.editor.snap(g);
      if (!r.contours.length) { toast(T('شکلی ساخته نشد', 'Nothing created')); return; }
      g.contours = g.contours.concat(r.contours); FS.editor.normalizeGlyph(g); fixDirections(g); if (!g.adv || g.adv < r.width) g.adv = Math.round(r.width + 2 * (+$('svL').value || 0));
      pushHistory([{ gi: S.gi, before: before, after: FS.editor.snap(g) }]); S.ttf = null; S.dirty = true; toast(T('وارد شد؛ در تب ویرایش ببینید', 'Imported; see Edit tab'));
    };
    $('mgGo').onclick = async function () {
      try {
        var fl = await Host.pickFiles({}); if (!fl.length) return; await busy(T('در حال خواندن و ادغام…', 'Merging…')); var u8 = await Host.fetchBytes(fl[0].url || fl[0]), r = await FS.io.openAny(u8, fl[0].name), src = r.font;
        var rs = $('mgR').value.trim(), ranges = rs ? rs.split(/[,\s]+/).map(function (x) { var p = x.split('-').map(function (y) { return parseInt(y, 16); }); return [p[0], isNaN(p[1]) ? p[0] : p[1]]; }) : null, k = S.font.upm / src.upm, n = 0, added = 0, rep = $('mgRep').checked;
        var byU = {}; S.font.glyphs.forEach(function (g, i) { g.unicodes.forEach(function (u) { byU[u] = i; }); });
        var items = [];
        src.glyphs.forEach(function (sg) {
          sg.unicodes.forEach(function (u) {
            if (ranges && !ranges.some(function (x) { return u >= x[0] && u <= x[1]; })) return;
            var cs = sg.contours.map(function (c) { return c.map(function (p) { return { x: Math.round(p.x * k), y: Math.round(p.y * k), on: p.on }; }); });
            if (byU[u] !== undefined) { if (!rep) return; var g = S.font.glyphs[byU[u]], b = FS.editor.snap(g); g.contours = cs; g.adv = Math.round(sg.adv * k); items.push({ gi: byU[u], before: b, after: FS.editor.snap(g) }); n++; }
            else { S.font.glyphs.push({ name: sg.name, adv: Math.round(sg.adv * k), unicodes: [u], contours: cs }); S.font.snapshot.push([]); byU[u] = S.font.glyphs.length - 1; added++; }
          });
        });
        if (items.length) pushHistory(items); S.ttf = null; S.dirty = true; $('busy').hidden = true; toast(T('جایگزین: ', 'Replaced: ') + n + T('، افزوده: ', ', added: ') + added);
      } catch (e) { fail(e); }
    };
  }

  /* ---------- خروجی ---------- */
  function viewExport() {
    var m = $('main'), base = FS.io.slug(fam());
    m.innerHTML = '<div class="card"><label class="f">' + T('نام فایل خروجی (بدون پسوند)', 'Output file name') + '<input id="xName" dir="ltr" value="' + esc(base) + '"></label><div class="muted" id="xNote"></div></div>' +
      '<div class="card"><h3>' + T('فایل فونت', 'Font files') + '</h3><div class="row">' +
      '<button class="b p" data-x="ttf">TTF</button><button class="b" data-x="woff">WOFF</button><button class="b" data-x="woff2">WOFF2</button><button class="b" data-x="eot">EOT</button><button class="b" data-x="svg">SVG Font</button></div>' +
      '<div class="muted">' + T('خروجی TrueType (glyf) است. WOFF2 با Brotli فشرده می‌شود (رمزگذار داخلی؛ معتبر و سازگار و معمولاً از WOFF کوچک‌تر. تبدیل ویژهٔ glyf انجام نمی‌شود، پس به‌اندازهٔ ابزارهای مرجع کم‌حجم نیست).', 'TrueType (glyf) output. WOFF2 is Brotli-compressed by a built-in encoder (valid, widely compatible, usually smaller than WOFF; no glyf transform, so not as small as reference tools).') + '</div></div>' +
      '<div class="card"><h3>' + T('بسته‌ها', 'Packages') + '</h3><div class="row"><button class="b" data-x="web">🌐 ' + T('بستهٔ وب‌فونت (ZIP: TTF+WOFF+WOFF2+EOT+SVG+CSS+دمو)', 'Web-font package (ZIP)') + '</button><button class="b" data-x="android">🤖 ' + T('بستهٔ اندروید (res/font)', 'Android package (res/font)') + '</button></div></div>' +
      '<div class="card"><h3>' + T('پروژه', 'Project') + '</h3><div class="row"><button class="b" data-x="proj">💾 ' + T('ذخیرهٔ پروژه (.dfproj) روی گوشی', 'Save project (.dfproj)') + '</button><button class="b" data-x="projws">📁 ' + T('ذخیره در فضای کاری استودیو', 'Save in studio workspace') + '</button></div><div class="muted">' + T('پروژه همهٔ ویرایش‌ها و جدول‌های جانبی را نگه می‌دارد و بعداً دوباره باز می‌شود. برای ویرایش، فایل پروژه لازم نیست؛ خود فونت (TTF/OTF/WOFF) هم باز می‌شود.', 'The project keeps all edits; you can also edit a plain font file without any project.') + '</div></div>' +
      '<div class="card"><h3>' + T('اپلیکیشن', 'App') + '</h3><div class="row"><button class="b p" data-x="install">📲 ' + T('افزودن این فونت به فونت‌های اپلیکیشن', 'Add this font to the app') + '</button><button class="b" data-x="share">↗ ' + T('اشتراک‌گذاری TTF', 'Share TTF') + '</button></div></div>';
    [['install', 'appFonts.install'], ['share', 'shareFile'], ['projws', 'workspace'], ['proj', 'saveFile']].forEach(function (p) { var b = m.querySelector('button[data-x="' + p[0] + '"]'); if (b && !CAPS.has(p[1])) b.remove(); });
    var f = S.font; if (!f.glyphs.length) return;
    $('xNote').textContent = f.glyphs.length + ' ' + T('گلیف', 'glyphs') + (S.font.lastDropped && S.font.lastDropped.length ? ' · ⚠ ' + T('جدول‌های ترتیب‌وابسته حذف می‌شوند: ', 'dropped: ') + S.font.lastDropped.join(', ') : '');
    m.querySelectorAll('button[data-x]').forEach(function (b) { b.onclick = function () { doExport(b.dataset.x); }; });
  }
  async function doExport(kind) {
    var name = ($('xName') && $('xName').value.trim()) || FS.io.slug(fam());
    try {
      await busy(T('در حال ساخت…', 'Building…'));
      if (kind === 'proj' || kind === 'projws') {
        flushLayout(); var pj = FS.io.saveProject(S.font, S.meta);
        if (kind === 'projws') { await Host.ws.put('projects/' + name + '.dfproj', pj); S.dirty = false; Host.setUnsaved(false); $('busy').hidden = true; toast(T('ذخیره شد', 'Saved')); return; }
        $('busy').hidden = true; var r0 = await Host.saveFile(pj, name + '.dfproj', 'application/octet-stream'); if (r0.saved) { S.dirty = false; Host.setUnsaved(false); toast(T('ذخیره شد', 'Saved')); } return;
      }
      var ttf = buildTtf(), data, ext, mime = 'application/octet-stream';
      if (S.font.lastDropped && S.font.lastDropped.length) {
        var droppedMsg = T('در این خروجی جدول‌های زیر حذف می‌شوند: ', 'This export will drop these tables: ') + S.font.lastDropped.join(', ') + T('\nادامه می‌دهید؟', '\nContinue?');
        if (!(await ask(droppedMsg, T('ادامه', 'Continue'), T('انصراف', 'Cancel')))) { $('busy').hidden = true; return; }
      }
      if (kind === 'ttf') { data = ttf; ext = 'ttf'; mime = 'font/ttf'; }
      else if (kind === 'woff') { data = await FS.io.toWoff(ttf); ext = 'woff'; mime = 'font/woff'; }
      else if (kind === 'woff2') { data = FS.io.toWoff2(ttf); ext = 'woff2'; mime = 'font/woff2'; }
      else if (kind === 'eot') { data = FS.io.toEot(ttf, S.font); ext = 'eot'; }
      else if (kind === 'svg') { data = FS.io.toSvgFont(S.font); ext = 'svg'; mime = 'image/svg+xml'; }
      else if (kind === 'web') { data = await FS.io.buildWebPackage(S.font, ttf); ext = 'zip'; name += '-webfont'; mime = 'application/zip'; }
      else if (kind === 'android') { data = FS.io.buildAndroidPackage(S.font, ttf); ext = 'zip'; name += '-android'; mime = 'application/zip'; }
      else if (kind === 'share') { $('busy').hidden = true; await Host.shareFile(ttf, name + '.ttf', 'font/ttf'); return; }
      else if (kind === 'install') {
        $('busy').hidden = true; if (!(await ask(T('این فونت به فونت‌های اپلیکیشن اضافه می‌شود (و ممکن است به‌عنوان فونت انتخاب‌شدهٔ استودیوها تنظیم شود). ادامه؟', 'Add this font to the app fonts (it may also become the selected font). Continue?')))) return;
        await busy(T('در حال افزودن…', 'Installing…')); var r = await Host.appFonts.install(ttf, name + '.ttf'); $('busy').hidden = true; toast(r && r.ok ? T('به اپلیکیشن اضافه شد ✔', 'Added to the app ✔') : T('افزودن ناموفق بود', 'Install failed')); return;
      }
      $('busy').hidden = true; var res = await Host.saveFile(data, name + '.' + ext, mime); if (res.saved) toast(T('ذخیره شد ✔', 'Saved ✔'));
      if (S.font.lastDropped && S.font.lastDropped.length) toast(T('هشدار: جدول‌های حذف‌شده: ', 'Warning, dropped: ') + S.font.lastDropped.join(', '));
    } catch (e) { fail(e); }
  }

  /* ---------- راه‌اندازی ---------- */
  window.addEventListener('keydown', function (e) { if ((e.ctrlKey || e.metaKey) && e.key === 'z') { e.preventDefault(); undo(); } else if ((e.ctrlKey || e.metaKey) && e.key === 'y') { e.preventDefault(); redo(); } else if (S.ed && (e.key === 'Delete' || e.key === 'Backspace') && document.activeElement === document.body) S.ed.removeKeys(S.ed.selKeys()); });
  window.StudioApp = { previewDialog: function () { previewSettingsDialog(); }, S: S, T: T, $: $, toast: toast, busy: busy, modal: modal, closeModal: closeModal, ask: ask, fail: fail, esc: esc, hex: hex, go: go, pushHistory: pushHistory, changed: changed, Host: Host, caps: CAPS, fam: fam, fixDirections: fixDirections, flushLayout: flushLayout, fa: fa };
  window.StudioDebug = { S: S, openBytes: openBytes, go: go, FS: FS };
  go('start');
  var L = Host.info.launch || {};
  if (L.action === 'new') newFontDialog(); else if ((L.action === 'editAppDefault' || L.action === 'editAppFont') && L.fontName) openAppFont(L.fontName); else if (L.action === 'openFile') pickAndOpen();
})();
