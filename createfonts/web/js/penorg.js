/* Pen Organizer 3.0.9 — دسته‌بندی قلم‌ها، ⭐ علاقه‌مندی‌ها، جستجو، کارت پیش‌نمایش (نگه‌داشتن انگشت)،
   حافظهٔ تنظیمات هر قلم (ضخامت و نرمی) و بلوک بازشوی «گزینه‌های نمایش و ویرایش».
   همه‌چیز در localStorage می‌ماند و هیچ بخشی خودکار بسته نمی‌شود؛ فقط انتخاب خود کاربر حفظ می‌شود.
   توابع محض روی FS.penorg می‌روند تا بدون DOM تست شوند. */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};

/* دسته‌ها: [شناسه، آیکن، فارسی، انگلیسی، قلم‌ها]. قلم شخصی (cp_*) به «شخصی» و ناشناخته‌ها به «ابزارها» می‌روند. */
var CATS = [
  ['basic', '✏️', 'پایه', 'Basic', ['pencil', 'brush', 'marker', 'monoline', 'inkbrush']],
  ['calli', '✍️', 'خوشنویسی و سنتی', 'Calligraphy', ['calli', 'naskh', 'nastaliq', 'thuluth', 'shekasteh', 'diwani', 'kufic', 'blackletter', 'quill', 'reed', 'pointed', 'oval']],
  ['deco', '🎀', 'تزئینی و ساختاری', 'Decorative', ['taper', 'swell', 'flare', 'wedge', 'hollow', 'inline', 'stamp']],
  ['nature', '🌿', 'طبیعت', 'Nature', ['leaf', 'blade', 'twig', 'root', 'wave', 'petal', 'feather', 'thorn', 'vine', 'bamboo', 'needle', 'river', 'shell']],
  ['custom', '✨', 'قلم‌های شخصی', 'Custom pens', null],
  ['tools', '🧰', 'ابزارها', 'Tools', ['lasso', 'shape', 'eraser']]
];
function catOf(id) {
  if (String(id).indexOf('cp_') === 0) return 'custom';
  for (var i = 0; i < CATS.length; i++) if (CATS[i][4] && CATS[i][4].indexOf(id) >= 0) return CATS[i][0];
  return 'tools';
}
/* تطابق جستجو: بر پایهٔ برچسب نمایشی (هر زبان) و شناسهٔ انگلیسی قلم؛ بدون حساسیت به حروف و نیم‌فاصله */
function norm(s) { return String(s || '').toLowerCase().replace(/[\u200c\u200f\u200e]/g, '').replace(/ي/g, 'ی').replace(/ك/g, 'ک').replace(/\s+/g, ' ').trim(); }
function matches(id, label, q) { q = norm(q); if (!q) return true; return norm(label).indexOf(q) >= 0 || norm(id).indexOf(q) >= 0; }
/* حافظهٔ تنظیمات هر قلم: store شیء ساده (نمایهٔ localStorage)، brush همان ed.brush */
function makeSettings(store, brush, defSmooth) {
  return {
    save: function (tool) { store[tool] = { size: brush.size == null ? null : brush.size, smooth: brush.smooth }; },
    apply: function (tool) { var s = store[tool]; if (!s) return false; brush.size = s.size == null ? undefined : s.size; brush.smooth = s.smooth == null ? defSmooth : s.smooth; return true; },
    reset: function (tool) { var had = !!store[tool]; delete store[tool]; return had; }
  };
}
FS.penorg = { CATS: CATS, catOf: catOf, matches: matches, norm: norm, makeSettings: makeSettings };
if (typeof module !== 'undefined') module.exports = FS;

/* ================= رابط ================= */
var A = root.StudioApp; if (!A || !root.document) return;
function T(a, b) { return A.T(a, b); }
function lsGet(k) { try { return JSON.parse(localStorage.getItem(k) || 'null'); } catch (e) { return null; } }
function lsSet(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('penorg.js', e); } }
var $ = function (id) { return document.getElementById(id); };
function el(tag, cls, html) { var e = document.createElement(tag); if (cls) e.className = cls; if (html != null) e.innerHTML = html; return e; }

var oldAE = A.afterEdit;
A.afterEdit = function (ed) {
  if (oldAE) oldAE(ed);
  var bar = $('tl1b'); if (!bar || $('penOrg')) return;
  var FAV_KEY = 'fs.penFavs', CAT_KEY = 'fs.penCats', SET_KEY = 'fs.penSettings', OPT_KEY = 'fs.optBlockOpen';
  var favs = lsGet(FAV_KEY); favs = Array.isArray(favs) ? favs.filter(function (x) { return typeof x === 'string'; }) : [];
  var catOpen = lsGet(CAT_KEY) || {}, store = lsGet(SET_KEY) || {}, settings = makeSettings(store, ed.brush, ed.brush.smooth);
  var searching = false;

  /* ---- ساخت ساختار ---- */
  var btns = [].slice.call(bar.querySelectorAll('button[data-t]')), actions = [$('btnNewPen'), $('btnClearDraw')].filter(Boolean);
  bar.style.display = 'block';
  while (bar.firstChild) bar.removeChild(bar.firstChild);
  var org = el('div'); org.id = 'penOrg';
  var search = el('input'); search.id = 'penSearch'; search.type = 'search'; search.placeholder = '🔎 ' + T('جستجوی قلم (مثلاً برگ، نسخ، leaf)…', 'Search pens (e.g. leaf, naskh)…'); search.style.cssText = 'width:100%;box-sizing:border-box;margin:2px 0 6px;padding:8px 10px;border-radius:10px;border:1px solid var(--line);background:var(--card);color:inherit;font:inherit';
  var favBox = el('div', 'tools'); favBox.id = 'penFavRow'; favBox.hidden = true;
  var catBox = {}, catDet = {};
  org.appendChild(search); org.appendChild(favBox);
  CATS.forEach(function (c) {
    var d = el('details'); d.dataset.cat = c[0]; d.open = catOpen[c[0]] !== false; d.style.cssText = 'margin:0 0 6px;padding:4px 10px';
    var s = el('summary'); d.appendChild(s); var box = el('div', 'tools'); d.appendChild(box); catBox[c[0]] = box; catDet[c[0]] = d;
    d.addEventListener('toggle', function () { if (searching) return; catOpen[c[0]] = d.open; lsSet(CAT_KEY, catOpen); });
    org.appendChild(d);
  });
  var actBox = el('div', 'tools'); actions.forEach(function (b) { actBox.appendChild(b); }); org.appendChild(actBox);
  bar.appendChild(org);
  function place(bt) { (catBox[catOf(bt.dataset.t)] || catBox.tools).appendChild(bt); refresh(); }
  btns.forEach(function (b) { catBox[catOf(b.dataset.t)].appendChild(b); });
  A.placePen = function (bt) { place(bt); }; /* قلم شخصیِ تازه‌ساخته (penButton در app.js) */

  function labelOf(b) { return (b.textContent || '').trim(); }
  function refresh() { /* شمارندهٔ هر دسته و پنهان‌شدن دستهٔ خالی/بدون نتیجه */
    var q = search.value;
    CATS.forEach(function (c) {
      var all = [].slice.call(catBox[c[0]].querySelectorAll('button[data-t]')), vis = 0;
      all.forEach(function (b) { var ok = matches(b.dataset.t, labelOf(b), q); b.hidden = !ok; if (ok) vis++; });
      catDet[c[0]].hidden = !vis;
      catDet[c[0]].querySelector('summary').textContent = c[1] + ' ' + T(c[2], c[3]) + ' (' + (q ? vis + '/' : '') + all.length + ')';
    });
    var any = CATS.some(function (c) { return !catDet[c[0]].hidden; });
    if (!$('penNoRes')) { var n = el('div', 'muted'); n.id = 'penNoRes'; org.insertBefore(n, actBox); }
    $('penNoRes').textContent = T('قلمی با این نام پیدا نشد', 'No pen matches'); $('penNoRes').hidden = any;
  }
  search.oninput = function () {
    var q = search.value, on = !!norm(q);
    searching = true;
    CATS.forEach(function (c) { catDet[c[0]].open = on ? true : catOpen[c[0]] !== false; }); /* هنگام جستجو همه باز؛ پس از پاک‌کردن، انتخاب کاربر برمی‌گردد */
    refresh(); setTimeout(function () { searching = false; }, 0);
  };

  /* ---- علاقه‌مندی‌ها ---- */
  function origOf(id) { return bar.querySelector('button[data-t="' + id + '"]'); }
  function syncOn() { [].forEach.call(favBox.querySelectorAll('button[data-fav]'), function (b) { b.classList.toggle('on', b.dataset.fav === ed.tool); }); }
  function renderFavs() {
    favs = favs.filter(origOf); favBox.innerHTML = '';
    favBox.hidden = !favs.length; if (!favs.length) return;
    var h = el('span', 'muted', '⭐ ' + T('علاقه‌مندی‌ها:', 'Favorites:')); favBox.appendChild(h);
    favs.forEach(function (id) {
      var o = origOf(id), c = o.cloneNode(true); c.removeAttribute('data-t'); c.removeAttribute('hidden'); c.dataset.fav = id; c.onclick = function () { o.click(); }; favBox.appendChild(c);
    });
    syncOn();
  }
  function toggleFav(id) { var i = favs.indexOf(id); if (i >= 0) favs.splice(i, 1); else favs.unshift(id); lsSet(FAV_KEY, favs); renderFavs(); return i < 0; }

  /* ---- حافظهٔ تنظیمات هر قلم ---- */
  var oSet = ed.setTool;
  ed.setTool = function (t) {
    if (ed.isFree(ed.tool)) { settings.save(ed.tool); lsSet(SET_KEY, store); }
    var r = oSet.apply(this, arguments);
    if (ed.isFree(t)) settings.apply(t);
    syncOn(); return r;
  };
  var t3 = $('tl3'); if (t3) ['input', 'change'].forEach(function (ev) { t3.addEventListener(ev, function () { if (ed.isFree(ed.tool)) { settings.save(ed.tool); lsSet(SET_KEY, store); } }); });
  root.addEventListener('pagehide', function () { if (ed.isFree(ed.tool)) { settings.save(ed.tool); lsSet(SET_KEY, store); } });

  /* ---- کارت قلم (نگه‌داشتن انگشت روی دکمهٔ قلم) ---- */
  function showCard(id) {
    var o = origOf(id); if (!o) return;
    var ov = el('div'); ov.style.cssText = 'position:fixed;inset:0;z-index:70;background:rgba(0,0,0,.5);display:flex;align-items:center;justify-content:center;padding:16px';
    var c = el('div'); c.style.cssText = 'background:var(--card);color:inherit;border:1px solid var(--line);border-radius:16px;padding:14px;max-width:420px;width:100%;box-sizing:border-box';
    var pv = FS.shapes && FS.shapes.previewPath ? FS.shapes.previewPath(id) : null;
    c.innerHTML = '<b>' + labelOf(o).replace(/</g, '&lt;') + '</b>' + (pv ? '<svg class="pv big" viewBox="' + pv.x + ' ' + pv.y + ' ' + pv.w + ' ' + pv.h + '" preserveAspectRatio="xMidYMid meet" aria-hidden="true"><path d="' + pv.d + '"/></svg>' : '') + '<div class="row" id="pcBtns"></div>';
    var row = c.querySelector('#pcBtns');
    function add(txt, fn) { var b = el('button', 'b', txt); b.onclick = function () { fn(); }; row.appendChild(b); return b; }
    var fb = add(favs.indexOf(id) >= 0 ? '⭐ ' + T('حذف از علاقه‌مندی‌ها', 'Remove favorite') : '☆ ' + T('افزودن به علاقه‌مندی‌ها', 'Add to favorites'), function () { var on = toggleFav(id); A.toast(on ? T('به علاقه‌مندی‌ها افزوده شد', 'Added to favorites') : T('از علاقه‌مندی‌ها حذف شد', 'Removed from favorites')); close(); });
    if (ed.isFree(id) && A.setDefaultPen) add('📌 ' + T('قلم پیش‌فرض', 'Make default'), function () { if (A.setDefaultPen(id)) A.toast(T('قلم پیش‌فرض: ', 'Default pen: ') + labelOf(o)); close(); });
    if (store[id]) add('↺ ' + T('بازنشانی تنظیمات این قلم', 'Reset this pen’s settings'), function () { settings.reset(id); lsSet(SET_KEY, store); if (ed.tool === id) { ed.brush.size = undefined; ed.brush.smooth = settings.def; o.click(); } A.toast(T('تنظیمات قلم بازنشانی شد', 'Pen settings reset')); close(); });
    add('✖ ' + T('بستن', 'Close'), close);
    function close() { if (ov.parentNode) ov.parentNode.removeChild(ov); }
    ov.onclick = function (e) { if (e.target === ov) close(); };
    ov.appendChild(c); document.body.appendChild(ov);
  }
  settings.def = ed.brush.smooth;
  var lp = null, lpFired = false, lpX = 0, lpY = 0;
  function penBtn(e) { var b = e.target && e.target.closest ? e.target.closest('button') : null; return b && (b.dataset.t || b.dataset.fav) ? b : null; }
  org.addEventListener('pointerdown', function (e) { var b = penBtn(e); if (!b) return; lpFired = false; lpX = e.clientX; lpY = e.clientY; clearTimeout(lp); lp = setTimeout(function () { lpFired = true; showCard(b.dataset.t || b.dataset.fav); }, 500); });
  org.addEventListener('pointermove', function (e) { if (lp && Math.hypot(e.clientX - lpX, e.clientY - lpY) > 8) { clearTimeout(lp); lp = null; } });
  ['pointerup', 'pointercancel', 'pointerleave'].forEach(function (ev) { org.addEventListener(ev, function () { clearTimeout(lp); lp = null; }); });
  org.addEventListener('click', function (e) { if (lpFired) { lpFired = false; e.stopPropagation(); e.preventDefault(); } }, true); /* لمس طولانی نباید قلم را انتخاب کند */
  org.addEventListener('contextmenu', function (e) { if (penBtn(e)) e.preventDefault(); });

  /* ---- بلوک بازشوی «گزینه‌های نمایش و ویرایش» (ردیف دوم دکمه‌ها) ---- */
  var t2 = $('tl2');
  if (t2 && t2.parentNode && !$('optBlock')) {
    var det = el('details'); det.id = 'optBlock'; det.open = lsGet(OPT_KEY) !== false;
    var sm = el('summary', null, '⚙️ ' + T('گزینه‌های نمایش و ویرایش', 'View & edit options') + ' (' + t2.querySelectorAll('button').length + ')');
    det.addEventListener('toggle', function () { lsSet(OPT_KEY, det.open); });
    t2.parentNode.insertBefore(det, t2); det.appendChild(sm); det.appendChild(t2);
  }

  refresh(); renderFavs();
};
})(typeof window !== 'undefined' ? window : globalThis);
