/* Tools Hub 2.4.0 — مرکز ابزارها: دسته‌بندی، جستجو و میان‌بر + بازرس جدول‌های فونت */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {}, A = root.StudioApp;
if (!A) return;
var S = A.S;
function T(a, b) { return A.T ? A.T(a, b) : a; }
function esc(s) { return A.esc(String(s)); }

/* دسته‌ها: [کلید، آیکون، فارسی، انگلیسی] */
var CATS = [
  ['glyph', '✏️', 'طراحی و ویرایش گلیف', 'Glyph design & editing'],
  ['geom', '📐', 'هندسه و کانتور', 'Geometry & outlines'],
  ['space', '↔️', 'فاصله‌گذاری و کرنینگ', 'Spacing & kerning'],
  ['otl', '🔠', 'OpenType و شکل‌دهی', 'OpenType & shaping'],
  ['fa', '🧱', 'فارسی و عربی', 'Persian & Arabic'],
  ['var', '🎚️', 'Variable Font و Master', 'Variable fonts & masters'],
  ['hint', '📏', 'Hinting و متریک', 'Hinting & metrics'],
  ['test', '🧪', 'آزمایش و پیش‌نمایش', 'Test & preview'],
  ['uni', '🔤', 'یونیکد و نگاشت', 'Unicode & mapping'],
  ['qa', '🩺', 'کنترل کیفیت و مقایسه', 'Quality & comparison'],
  ['out', '📦', 'خروجی و بسته‌بندی', 'Output & packaging'],
  ['inspect', '🔍', 'بازرس فونت', 'Font inspector']
];

/* میان‌بر دکمه‌های موجود: [شناسهٔ دکمه، دسته، آیکون+عنوان فارسی، انگلیسی، توضیح، برچسب‌های جستجو] */
var SHORT = [
  ['fvOpen', 'var', '🎚️ FeatureVariations', 'FeatureVariations', 'جایگزینی گلیف بر پایهٔ محور (rvrn) برای فونت متغیر', 'featurevariations rvrn variable axis substitution'],
  ['snOpen', 'out', '🕘 Snapshots', 'Snapshots', 'ذخیره و بازگردانی نسخه‌های پروژه و مقایسهٔ تغییرات', 'snapshot version history diff'],
  ['mcOpen', 'out', '🧩 Macro', 'Macro', 'اسکریپت جاوااسکریپت روی مدل فونت با بازگشت خودکار', 'macro script javascript automation'],
  ['clOpen', 'out', '🎨 Color Glyphs', 'Color Glyphs', 'فونت رنگی COLR/CPAL: پالت و لایه‌ها با پیش‌نمایش', 'color colr cpal layers palette emoji'],
  ['ttOpen', 'hint', '🔬 Hint Inspector', 'Hint Inspector', 'دیس‌اسمبلر دستورهای TrueType، ویرایش CVT و دستور هر گلیف', 'hint truetype cvt fpgm prep disassemble instructions'],
  ['ttdOpen', 'hint', '🐞 TrueType Debugger', 'TrueType Debugger', 'اجرای گام‌به‌گام hint: step/over/out، breakpoint، برگشت به عقب، پشته، حافظه، CVT، نقاط و رسم زندهٔ طرح (مطابق FreeType)', 'hint truetype debugger step breakpoint stack storage cvt fpgm prep freetype'],
  ['o2Open', 'out', '🅾️ OTF CFF2', 'OTF CFF2', 'خروجی OpenType-CFF2 (ایستا)؛ فونت متغیر CFF2 از Variable Font Lab', 'cff2 otf opentype variable blend cubic export'],
  ['c1Open', 'out', '🌈 Color v1 (COLRv1)', 'Color v1 (COLRv1)', 'رنگ نسخهٔ ۱: گرادیان خطی/شعاعی/جاروبی، ترنسفورم، ترکیب و ClipList با پیش‌نمایش', 'colrv1 color gradient sweep radial linear composite clip emoji'],
  ['caOpen', 'fa', '🔁 Auto calt (فارسی)', 'Auto calt (Persian)', 'ساخت خودکار calt فارسی از روی نسخه‌های جایگزین (.short .high .low .alt) و دستهٔ حرف همسایه', 'calt contextual alternates persian farsi teeth dandaneh auto'],
  ['otOpen', 'out', '🅾️ OTF (CFF)', 'OTF (CFF)', 'خروجی OpenType-CFF با stem hint پست‌اسکریپت (تبدیل دقیق درجه‌دو ← مکعبی)', 'otf cff opentype postscript export hstem vstem'],
  ['ufOpen', 'out', '📦 UFO (.ufoz)', 'UFO (.ufoz)', 'ورود و خروج UFO 3 با features.fea، kerning و تبدیل منحنی مکعبی به درجه‌دو', 'ufo ufoz glif export import designspace'],
  ['ksOpen', 'space', '↔️ Kerning Studio', 'Kerning Studio', 'کرنینگ دیداری: پیش‌نمایش زنده، فهرست جفت‌های متن و ویرایش هر جفت (RTL هم)', 'kerning visual pair preview rtl'],
  ['lfOpen', 'otl', '🔡 Latin Features', 'Latin Features', 'ویزارد: small caps، کسرها، بالانویس/زیرنویس و ارقام جدولی/تناسبی', 'smcp frac numr dnom sups subs tnum pnum small caps fractions'],
  ['prOpen', 'fa', '🇮🇷 Persian Toolkit', 'Persian Toolkit', 'بررسی کامل بودن فونت فارسی، ارقام locl برای FAR/URD و کشیده‌سازی (jalt)', 'persian farsi arabic digits kashida jalt locl check'],
  ['unOpen', 'uni', '🔤 Unicode Manager', 'Unicode Manager', 'بلوک‌ها، نام نویسه‌ها، پوشش فونت و افزودن گلیف‌های مفقود (پیش‌تنظیم فارسی)', 'unicode block name coverage codepoint missing persian'],
  ['shOpen', 'test', '🧪 Font Test Lab', 'Font Test Lab', 'متن واقعی با shaping GSUB/GPOS؛ بررسی اتصال، اعراب، لیگاچر، کرنینگ و مقایسه با موتور مرورگر', 'test shaping preview persian arabic rtl lab'],
  ['pComp', 'glyph', '🧩 Component Glyph', 'Component glyph', 'ساخت گلیف از اجزا (همزه، نقطه، اعراب)', 'component composite accent'],
  ['u6cg', 'glyph', '🧬 Composite', 'Composite engine', 'composite واقعی و accent دسته‌ای', 'composite accent'],
  ['pBatch', 'glyph', '⚡ Batch Glyph Generator', 'Batch generator', 'تولید دسته‌ای گلیف', 'batch generate'],
  ['ulOpen', 'geom', '⚖️ وزن · Offset · پاک‌سازی نقاط · نام‌ها', 'Weight · Offset · cleanup · names', 'ضخیم/نازک‌سازی، ساده‌سازی نقاط، فاصله خودکار، نام‌گذاری', 'weight offset embolden simplify cleanup'],
  ['upOpen', 'geom', '🧩 حذف همپوشانی · ناحیه‌های هم‌ترازی', 'Remove overlap · alignment zones', 'boolean union و overshoot', 'overlap boolean union zones'],
  ['u3Open', 'geom', '✒️ ایتالیک · مرکزدهی نوری · درون‌یابی', 'Italic · optical center · interpolate', 'اُبلیق، وسط‌چین اپتیکال، درون‌یابی هندسی', 'italic oblique interpolation'],
  ['u4Open', 'geom', '🧠 هندسه و متریک پیشرفته', 'Advanced geometry & metrics', 'extrema، اسکن کیفیت، متریک', 'extrema geometry scan'],
  ['pKern', 'space', '↔️ Smart Kerning', 'Smart kerning', 'ساخت خودکار جفت‌کرنینگ', 'kerning pair'],
  ['u5kc', 'space', '🧮 کرنینگ کلاس‌دار', 'Class kerning', 'ماتریس، تبدیل جفت به کلاس', 'class kerning matrix'],
  ['u6ok', 'space', '👁 کرنینگ نوری', 'Optical kerning', 'کرنینگ بر پایهٔ شکل', 'optical kerning'],
  ['u7fb', 'otl', '🧾 Feature Compiler', 'Feature compiler', 'کامپایلر کامل FEA: lookup نام‌دار، lookupflag، mark/cursive/ligature، contextual، rsub، GDEF', 'fea feature gsub gpos compiler markclass cursive lookupflag'],
  ['pMark', 'otl', '◌ Mark Positioning', 'Mark positioning', 'Mark-to-Base / Mark-to-Mark', 'mark anchor gpos'],
  ['pJoin', 'fa', '🔗 اتصال خودکار حروف', 'Auto joining', 'init/medi/fina/isol و GSUB', 'joining init medi fina isol'],
  ['u5pe', 'fa', '🧱 موتور ساخت حروف فارسی', 'Persian letter engine', 'ساخت حروف از اسکلت + نقطه', 'persian arabic letters skeleton dots'],
  ['u5vf', 'var', '🎚️ Variable Font Lab', 'Variable Font Lab', 'محورها، Masterها، export', 'variable axes fvar gvar'],
  ['u7ds', 'var', '🗂️ Master / Designspace', 'Master / Designspace', 'مدیریت Master و Designspace', 'master designspace'],
  ['pVar', 'var', '🎚️ Variable (سریع)', 'Variable (quick)', 'نسخهٔ سبک آزمایشگاه Variable', 'variable'],
  ['u7ah', 'hint', '📏 Auto Hinting', 'Auto hinting', 'hinting محور Y و X (ساقه‌های عمودی)، blue zone، cvt/prep/gasp', 'hinting cvt prep gasp truetype x y stem'],
  ['u5fd', 'qa', '🩺 Font Doctor', 'Font Doctor', 'بررسی و Fix All Safe', 'doctor validate preflight fix'],
  ['fsOpenLab', 'qa', '🛠️ Font Pro Lab', 'Font Pro Lab', 'Preflight، پیش‌نمایش زنده، پوشش', 'preflight preview coverage'],
  ['u6df', 'qa', '🟰 Font Diff', 'Font Diff', 'مقایسهٔ دو نسخه', 'diff compare'],
  ['pCmp', 'qa', '↔️ قبل/بعد', 'Before / after', 'مقایسهٔ تغییرات', 'compare before after'],
  ['u6gs', 'qa', '≈ شباهت گلیف', 'Glyph similarity', 'تکراری/آینه/شبیه', 'similar duplicate mirror'],
  ['rlOpen', 'qa', '📋 Font Rules', 'Font Rules', 'قواعد سلامت فونت (name، متریک عمودی، سبک، گلیف، فارسی) با اصلاح خودکار موارد ایمن', 'rules doctor fontbakery ots validate metrics name'],
  ['u6ss', 'out', '✂️ Subsetter', 'Subsetter', 'زیرمجموعه با بازنویسی GSUB/GPOS', 'subset']
];

/* پنل‌های <details> قدیمی: تشخیص با متن عنوان */
var PANELS = [
  [/عملیات گروهی|Batch operations/i, 'glyph'],
  [/ورود طرح از SVG|Import SVG/i, 'glyph'],
  [/وارد کردن گلیف|Import glyphs/i, 'glyph'],
  [/ردیابی تصویر|tracing/i, 'glyph'],
  [/نگاشت یونیکد|cmap/i, 'uni'],
  [/پوشش یونیکد|Unicode coverage/i, 'uni'],
  [/گروه‌های آمادهٔ یونیکد|Unicode script/i, 'uni'],
  [/سلامت|health/i, 'qa'],
  [/OpenType|ویژگی|feature/i, 'otl']
];
var HIDE = /Font Studio|Font Pro Lab|Test Lab|Font Rules|Unicode Manager|Persian Toolkit|Latin Features|Kerning Studio|UFO|OTF (CFF)|Hint Inspector|Color Glyphs|Macro|Snapshots|FeatureVariations/; // لانچرهای قدیمی که جایگزین شده‌اند

function hubBuild(m) {
  var kids = Array.prototype.slice.call(m.children);
  var park = document.createElement('div'); park.hidden = true; // نگه‌داری لانچرهای اصلی (handlerها سالم می‌مانند)
  var groups = {}, wrap = document.createElement('div');
  wrap.className = 'hub';
  var q = document.createElement('input');
  q.type = 'search'; q.className = 'grow'; q.style.width = '100%'; q.style.marginBottom = '8px';
  q.placeholder = T('🔎 جستجوی ابزار… (kerning، hinting، فارسی، variable…)', '🔎 Search tools… (kerning, hinting, variable…)');
  wrap.appendChild(q);
  CATS.forEach(function (c) {
    var d = document.createElement('details'); d.className = 'hub-cat';
    d.innerHTML = '<summary>' + c[1] + ' ' + T(c[2], c[3]) + ' <small class="muted hubN"></small></summary><div class="hub-body"></div>';
    wrap.appendChild(d); groups[c[0]] = d;
  });
  var rest = [];
  kids.forEach(function (k) {
    if (k.tagName !== 'DETAILS') { rest.push(k); return; }
    var s = (k.querySelector('summary') || {}).textContent || '';
    if (HIDE.test(s)) { park.appendChild(k); return; }
    var hit = null; PANELS.forEach(function (p) { if (!hit && p[0].test(s)) hit = p[1]; });
    if (hit) groups[hit].querySelector('.hub-body').appendChild(k); else rest.push(k);
  });
  SHORT.forEach(function (s) {
    var src = m.querySelector('#' + s[0]) || park.querySelector('#' + s[0]);
    if (!src) return;
    var b = document.createElement('button'); b.className = 'b hub-tool';
    b.dataset.q = (s[2] + ' ' + s[3] + ' ' + s[4] + ' ' + s[5]).toLowerCase();
    b.innerHTML = '<b>' + esc(T(s[2], s[3])) + '</b><br><small class="muted">' + esc(s[4]) + '</small>';
    b.onclick = function () { src.click(); };
    var body = groups[s[1]].querySelector('.hub-body');
    var g = body.querySelector('.hub-grid');
    if (!g) { g = document.createElement('div'); g.className = 'hub-grid'; body.insertBefore(g, body.firstChild); }
    g.appendChild(b);
  });
  // بازرس
  var ins = groups.inspect.querySelector('.hub-body');
  ins.innerHTML = '<div class="muted">' + T('جدول‌های داخل فونت فعلی را ببینید (cmap، GSUB، GPOS، glyf، name …).', 'Browse the tables inside the current font (cmap, GSUB, GPOS, glyf, name …).') + '</div><button class="b p" id="hubInsGo">🔍 ' + T('بازرسی جدول‌ها', 'Inspect tables') + '</button><div id="hubIns"></div>';
  rest.forEach(function (k) { groups.out.querySelector('.hub-body').appendChild(k); });
  m.innerHTML = ''; m.appendChild(wrap); m.appendChild(park);
  CATS.forEach(function (c) { // شمارندهٔ هر دسته؛ دستهٔ خالی پنهان
    var d = groups[c[0]], n = d.querySelectorAll('.hub-tool,.hub-body>details').length;
    if (!n && c[0] !== 'inspect') d.hidden = true; else d.querySelector('.hubN').textContent = n ? '(' + n + ')' : '';
  });
  groups.glyph.open = true;
  q.oninput = function () {
    var v = q.value.trim().toLowerCase();
    CATS.forEach(function (c) {
      var d = groups[c[0]], any = false;
      d.querySelectorAll('.hub-tool').forEach(function (b) { var ok = !v || b.dataset.q.indexOf(v) >= 0; b.hidden = !ok; any = any || ok; });
      d.querySelectorAll('.hub-body>details').forEach(function (p) { var ok = !v || p.textContent.toLowerCase().indexOf(v) >= 0; p.hidden = !ok; any = any || ok; });
      if (c[0] === 'inspect' && v) any = /inspect|table|cmap|glyf|بازرس|جدول/.test(v);
      d.hidden = !!v && !any; if (v && any) d.open = true;
    });
  };
  wrap.querySelector('#hubInsGo').onclick = function () { inspect().catch(function (e) { A.toast(String(e && e.message || e)); }); };
}

/* بازرس جدول‌ها: فهرست sfnt + پیش‌نمایش هگز */
var DESC = { cmap: 'نگاشت یونیکد', glyf: 'طرح گلیف‌ها', loca: 'اندیس گلیف', head: 'سرآیند', hhea: 'متریک افقی', hmtx: 'عرض‌ها', maxp: 'سقف‌ها', name: 'نام‌ها', 'OS/2': 'متریک/وزن', post: 'نام گلیف‌ها', GSUB: 'جایگزینی', GPOS: 'جای‌گذاری/کرنینگ', GDEF: 'تعریف گلیف', kern: 'کرنینگ قدیمی', fvar: 'محورهای Variable', gvar: 'تغییرات گلیف', avar: 'نگاشت محور', HVAR: 'تغییر عرض', MVAR: 'تغییر متریک', STAT: 'سبک', 'CFF ': 'طرح CFF', cvt: 'cvt', fpgm: 'fpgm', prep: 'prep', gasp: 'gasp', DSIG: 'امضا' };
async function inspect() {
  if (!S.font) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return; }
  await A.busy(T('در حال ساخت فونت…', 'Building font…'));
  var bytes; try { bytes = FS.sfnt.buildFont(S.font); if (bytes && bytes.then) bytes = await bytes; } finally { await A.busy(''); }
  if (!(bytes instanceof Uint8Array)) bytes = new Uint8Array(bytes);
  var dv = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength), n = dv.getUint16(4), rows = [];
  for (var i = 0; i < n; i++) {
    var o = 12 + i * 16, tag = String.fromCharCode(bytes[o], bytes[o + 1], bytes[o + 2], bytes[o + 3]);
    rows.push({ tag: tag, off: dv.getUint32(o + 8), len: dv.getUint32(o + 12) });
  }
  var out = document.getElementById('hubIns');
  out.innerHTML = '<div class="muted" dir="ltr" style="margin:6px 0">' + bytes.length.toLocaleString() + ' bytes · ' + n + ' tables</div>' + rows.map(function (r, i) {
    return '<div class="row hubRow" data-i="' + i + '" style="padding:5px 0;border-bottom:1px solid var(--line);cursor:pointer"><b dir="ltr" style="min-width:56px">' + esc(r.tag) + '</b><span class="grow muted">' + esc(DESC[r.tag] || '') + '</span><span dir="ltr">' + r.len.toLocaleString() + ' B</span></div>';
  }).join('') + '<div id="hubDec" style="margin-top:8px"></div><pre id="hubHex" dir="ltr" style="font-size:11px;overflow:auto;max-height:220px;white-space:pre"></pre>';
  out.querySelectorAll('.hubRow').forEach(function (el) {
    el.onclick = function () {
      var r = rows[+el.dataset.i], lines = [];
      for (var p = 0; p < Math.min(r.len, 256); p += 16) {
        var h = '', c = '';
        for (var k = 0; k < 16 && p + k < Math.min(r.len, 256); k++) { var b = bytes[r.off + p + k]; h += (b < 16 ? '0' : '') + b.toString(16) + ' '; c += b > 31 && b < 127 ? String.fromCharCode(b) : '.'; }
        lines.push(('0000' + p.toString(16)).slice(-4) + '  ' + (h + '                                                ').slice(0, 48) + ' ' + c);
      }
      document.getElementById('hubDec').innerHTML = FS.inspect ? FS.inspect.decode(r.tag, bytes.subarray(r.off, r.off + r.len), S.font) : '';
      document.getElementById('hubHex').textContent = r.tag + ' @' + r.off + ' (' + r.len + ' B)\n' + lines.join('\n');
    };
  });
}

var old = A.afterTools;
A.afterTools = function (m) { if (old) old(m); try { hubBuild(m); } catch (e) { console.error('hub', e); } };
root.StudioHub = { inspect: inspect, CATS: CATS };
})(window);
