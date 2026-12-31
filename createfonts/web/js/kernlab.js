/* Kerning Studio 2.9.0 — پیش‌نمایش زنده، فهرست جفت‌های متن و ویرایش مقدار هر جفت (RTL هم) */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
/* جفت‌های مجاور به ترتیب منطقی متن (گلیف‌های خروجی GSUB، بدون علامت و پنهان) */
function pairsOf(font, text, opts) {
  var res = FS.shape.run(font, text, Object.assign({ features: { kern: false } }, opts || {})), seq = res.glyphs.filter(function (g) { return !g.hidden && !g.mark && font.glyphs[g.gi].adv > 0; }).sort(function (a, b) { return a.cluster - b.cluster; }), out = [];
  var L = FS.layout.open(font).GPOS;
  for (var i = 0; i + 1 < seq.length; i++) { var a = seq[i], b = seq[i + 1], k = FS.layout.getKern(L, a.gi, b.gi); out.push({ a: a.gi, b: b.gi, an: a.name, bn: b.name, value: k.total, own: k.own }); }
  return out;
}
function setPair(font, a, b, value) { var L = FS.layout.open(font).GPOS; FS.layout.setKern(L, a, b, value); FS.layout.commit(font); }
FS.kernlab = { pairsOf: pairsOf, setPair: setPair };
if (typeof module !== 'undefined') module.exports = FS;

var A = root.StudioApp; if (!A || !root.document) return;
function T(a, b) { return A.T(a, b); }
function esc(s) { return A.esc(String(s)); }
function openLab() {
  var f = A.S.font; if (!f) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return; }
  var K = FS.kit, L = K.lab('↔️ Kerning Studio', T('کرنینگ دیداری', 'Visual kerning'), 'ksd'); if (!L) return;
  var sel = 0, text = 'AVATAR To Wa Yo — سلام بابا';
  L.body.innerHTML = '<section class="card"><input id="ksT" dir="auto" style="width:100%" value="' + esc(text) + '"><canvas id="ksV" style="width:100%;height:150px;background:var(--bg);border-radius:10px;margin-top:6px"></canvas><div id="ksP" class="row" style="flex-wrap:wrap"></div></section><section class="card" id="ksE"></section>';
  var $ = function (id) { return L.body.querySelector('#' + id); }, paths = {};
  function gpath(gi) { if (!paths[gi]) { try { paths[gi] = new Path2D(FS.geom.pathD(FS.shape.outline(f, gi), false)); } catch (e) { paths[gi] = new Path2D(); } } return paths[gi]; }
  function draw(pairs) {
    var cv = $('ksV'), r = cv.getBoundingClientRect(), d = root.devicePixelRatio || 1; cv.width = Math.max(10, r.width * d); cv.height = Math.max(10, r.height * d); var c = cv.getContext('2d'); c.setTransform(d, 0, 0, d, 0, 0);
    var res = FS.shape.run(f, text, {}), s = Math.min(70 / f.upm * 1.0, (r.width - 24) / Math.max(res.width, 1)), x0 = res.rtl ? r.width - 12 - res.width * s : 12, base = r.height * 0.7;
    c.fillStyle = getComputedStyle(document.documentElement).getPropertyValue('--fg') || '#000';
    res.glyphs.forEach(function (g) { if (g.hidden) return; c.save(); c.translate(x0 + g.x * s, base - g.y * s); c.scale(s, -s); c.fill(gpath(g.gi), 'nonzero'); c.restore(); });
    var p = pairs[sel]; if (p) { var vis = res.glyphs.filter(function (g) { return !g.hidden && !g.mark && f.glyphs[g.gi].adv > 0; }).sort(function (a, b) { return a.cluster - b.cluster; }), ga = null; for (var i = 0; i + 1 < vis.length; i++) if (vis[i].gi === p.a && vis[i + 1].gi === p.b) { ga = vis[i]; var gb = vis[i + 1]; var xa = x0 + Math.min(ga.x, gb.x) * s, xb = x0 + Math.max(ga.x + ga.adv, gb.x + gb.adv) * s; c.fillStyle = 'rgba(14,165,233,.18)'; c.fillRect(xa, base - f.hhea.asc * s, xb - xa, (f.hhea.asc - f.hhea.desc) * s); break; } }
  }
  function render() {
    A.flushLayout && A.flushLayout(); var pairs = []; try { pairs = pairsOf(f, text); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('kernlab.js', e); }
    if (sel >= pairs.length) sel = 0;
    $('ksP').innerHTML = pairs.map(function (p, i) { return '<button class="b' + (i === sel ? ' p' : '') + '" data-i="' + i + '" dir="ltr" style="padding:2px 6px">' + esc(p.an) + ' ' + esc(p.bn) + ' <small>' + p.value + '</small></button>'; }).join('');
    var p = pairs[sel];
    $('ksE').innerHTML = p ? '<div dir="ltr"><b>' + esc(p.an) + ' → ' + esc(p.bn) + '</b> <span class="muted">' + T('کل', 'total') + ' ' + p.value + ' · ' + T('سهم این ابزار', 'own') + ' ' + p.own + '</span></div><div class="row" dir="ltr">' + [-50, -10, -1, 1, 10, 50].map(function (d) { return '<button class="b" data-d="' + d + '">' + (d > 0 ? '+' : '') + d + '</button>'; }).join('') + '<input id="ksN" type="number" value="' + p.value + '" style="width:90px"><button class="b" id="ksR">↺ 0</button></div>' : '<div class="muted">' + T('جفتی برای ویرایش نیست', 'No pair to edit') + '</div>';
    $('ksP').querySelectorAll('[data-i]').forEach(function (b) { b.onclick = function () { sel = +b.dataset.i; render(); }; });
    if (p) { $('ksE').querySelectorAll('[data-d]').forEach(function (b) { b.onclick = function () { setPair(f, p.a, p.b, p.value + (+b.dataset.d)); A.S.ttf = null; A.S.dirty = true; render(); }; }); $('ksN').onchange = function () { setPair(f, p.a, p.b, +$('ksN').value || 0); A.S.ttf = null; A.S.dirty = true; render(); }; $('ksR').onclick = function () { setPair(f, p.a, p.b, 0); A.S.ttf = null; A.S.dirty = true; render(); }; }
    draw(pairs);
  }
  $('ksT').oninput = function () { text = $('ksT').value; sel = 0; render(); };
  render();
}
var old = A.afterTools;
A.afterTools = function (m) { if (old) old(m); var d = document.createElement('details'); d.innerHTML = '<summary>↔️ Kerning Studio</summary><button class="b p" id="ksOpen">↔️ Kerning Studio</button>'; m.appendChild(d); d.querySelector('#ksOpen').onclick = openLab; };
root.StudioKern = { open: openLab };
})(typeof window !== 'undefined' ? window : globalThis);
