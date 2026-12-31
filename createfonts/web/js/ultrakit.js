/* Ultra Kit 2.0.0 — کمک‌کنندهٔ مشترک رابط برای Ultra 5 / 6 / 7 */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {}, A = root.StudioApp;
if (!A) return;
var S = A.S;
function T(a, b) { return A.T ? A.T(a, b) : a; }
function esc(s) { return A.esc ? A.esc(s) : String(s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }
function num(v, d) { var x = Number(v); return Number.isFinite(x) ? x : d; }
function card(title, desc, body, out) { return '<section class="card ul-card"><h3>' + title + '</h3><div class="muted">' + desc + '</div>' + body + (out ? '<div class="ul-out" id="' + out + '"></div>' : '') + '</section>'; }
function field(id, label, value, attrs, type) { return '<label class="f">' + esc(label) + '<input id="' + id + '" type="' + (type || 'number') + '" dir="ltr" value="' + esc(value) + '" ' + (attrs || '') + '></label>'; }
function text(id, label, value, ph, w) { return '<label class="f">' + esc(label) + '<input id="' + id + '" type="text" dir="auto" value="' + esc(value || '') + '" placeholder="' + esc(ph || '') + '" style="' + (w ? 'width:' + w : '') + '"></label>'; }
function area(id, label, value, rows, ph) { return '<label class="f">' + esc(label) + '<textarea id="' + id + '" rows="' + (rows || 4) + '" dir="auto" placeholder="' + esc(ph || '') + '" style="width:100%;box-sizing:border-box;font-family:monospace">' + esc(value || '') + '</textarea></label>'; }
function chk(id, label, on) { return '<label class="chk"><input id="' + id + '" type="checkbox" ' + (on ? 'checked' : '') + '>' + esc(label) + '</label>'; }
function sel(id, label, opts, val) { return '<label class="f">' + esc(label) + '<select id="' + id + '">' + opts.map(function (o) { return '<option value="' + esc(o[0]) + '"' + (String(o[0]) === String(val) ? ' selected' : '') + '>' + esc(o[1]) + '</option>'; }).join('') + '</select></label>'; }
function btn(id, label, primary) { return '<button class="b' + (primary ? ' p' : '') + '" id="' + id + '">' + label + '</button>'; }
function guard(fn) { return function () { var self = this, args = arguments; Promise.resolve().then(function () { return fn.apply(self, args); }).catch(function (e) { try { A.busy(''); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('ultrakit.js', e); } A.fail(e); }); }; }
function say(m, id, html) { var el = m.querySelector('#' + id); if (el) el.innerHTML = html; }
function touch(gi) {
  S.ttf = null; S.dirty = true;
  try { A.Host && A.Host.setUnsaved && A.Host.setUnsaved(true); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('ultrakit.js', e); }
  try { if (S.ed) { S.ed.sel = {}; S.ed.draw(); } } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('ultrakit.js', e); }
  if (A.changed && S.font && S.font.glyphs.length) A.changed(Math.max(0, Math.min((gi | 0), S.font.glyphs.length - 1)), true);
}
function touchLayout() { S.ttf = null; S.dirty = true; try { A.Host.setUnsaved(true); } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('ultrakit.js', e); } }
function gname(gi) { var g = S.font && S.font.glyphs[gi]; return g ? g.name : '#' + gi; }
function idxByName(f) { var m = {}; f.glyphs.forEach(function (g, i) { m[g.name] = i; }); return m; }
function idxByUni(f) { var m = {}; f.glyphs.forEach(function (g, i) { (g.unicodes || []).forEach(function (u) { if (m[u] === undefined) m[u] = i; }); }); return m; }
function textToGlyphs(f, str) { var u = idxByUni(f), out = []; Array.from(String(str || '')).forEach(function (ch) { var c = ch.codePointAt(0); if (/\s/.test(ch)) return; if (u[c] !== undefined && out.indexOf(u[c]) < 0) out.push(u[c]); }); return out; }
function namesToGlyphs(f, str) { var n = idxByName(f), out = []; String(str || '').split(/[\s,;]+/).forEach(function (x) { if (x && n[x] !== undefined && out.indexOf(n[x]) < 0) out.push(n[x]); }); return out; }
function lab(title, sub, id) {
  var f = S.font; if (!f) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return null; }
  var m = document.createElement('div'); m.className = 'fs-lab ul-lab';
  m.innerHTML = '<div class="fs-lab-head"><div><h2>' + title + '</h2><div class="muted">' + esc(A.fam()) + ' · UPM ' + f.upm + ' · ' + f.glyphs.length + ' glyphs' + (sub ? ' · ' + sub : '') + '</div></div><button class="b" id="' + id + 'Close">✕</button></div><div id="' + id + 'Body" class="ul-body"></div>';
  document.body.appendChild(m); m.querySelector('#' + id + 'Close').onclick = function () { m.remove(); };
  return { m: m, body: m.querySelector('#' + id + 'Body') };
}
function download(bytes, name, mime) { return A.Host.saveFile(bytes, name, mime || 'application/octet-stream'); }
async function pickBytes() { var files = await A.Host.pickFiles({ multiple: false }); if (!files || !files.length) return null; var f = files[0], u8 = await A.Host.fetchBytes(f.url || f); return { name: f.name, bytes: u8 }; }
function sanitizeName(s) { return String(s || 'font').replace(/[^\w\-.]+/g, '_'); }
function cloneFont(font) {
  var o = {}; Object.keys(font).forEach(function (k) { if (k === 'glyphs' || k === 'snapshot' || k === '_layout') return; var v = font[k]; o[k] = (v && typeof v === 'object' && !(v instanceof Uint8Array) && k !== 'extra') ? JSON.parse(JSON.stringify(v)) : v; });
  o.glyphs = font.glyphs.map(function (g) { var c = { name: g.name, adv: g.adv, unicodes: (g.unicodes || []).slice(), contours: JSON.parse(JSON.stringify(g.contours)) }; if (g.comp) c.comp = JSON.parse(JSON.stringify(g.comp)); if (g.cub && FS.cubic && FS.cubic.valid(g)) c.cub = JSON.parse(JSON.stringify(g.cub)); return c; });
  o.extra = {}; Object.keys(font.extra || {}).forEach(function (k) { o.extra[k] = font.extra[k]; });
  return o;
}
function table(head, rows, cls) { return '<div style="overflow:auto;max-height:340px"><table class="ul-tbl ' + (cls || '') + '" style="border-collapse:collapse;width:100%;font-size:12px"><thead><tr>' + head.map(function (h) { return '<th style="text-align:start;padding:3px 6px;border-bottom:1px solid #8884">' + h + '</th>'; }).join('') + '</tr></thead><tbody>' + rows.map(function (r) { return '<tr>' + r.map(function (c) { return '<td style="padding:3px 6px;border-bottom:1px solid #8882;vertical-align:top">' + c + '</td>'; }).join('') + '</tr>'; }).join('') + '</tbody></table></div>'; }
function chain(name, fn) { var old = A.afterTools; A.afterTools = function (mm) { if (old) old(mm); fn(mm); }; }
function panel(mm, id, title, desc, openLabel, fn) { var d = document.createElement('details'); d.innerHTML = '<summary>' + title + '</summary><div class="muted">' + desc + '</div><button class="b p" id="' + id + '">' + openLabel + '</button>'; mm.appendChild(d); d.querySelector('#' + id).onclick = fn; }
function runItems(idx, fn, msg) {
  return (async function () {
    var items = [], errors = [], t0 = Date.now(), count = 0;
    for (var k = 0; k < idx.length; k++) {
      var gi = idx[k], g = S.font.glyphs[gi], before = FS.editor.snap(g), r = 0;
      try { r = fn(g, gi) || 0; count += r; var after = FS.editor.snap(g); if (JSON.stringify(before) !== JSON.stringify(after)) items.push({ gi: gi, before: before, after: after }); }
      catch (e) { try { FS.editor.restore(g, before); } catch (_) { throw e; } errors.push({ gi: gi, error: e && e.message ? e.message : String(e) }); }
      if (Date.now() - t0 > 400 && k % 8 === 7) { await A.busy(msg + ' ' + (k + 1) + '/' + idx.length); t0 = Date.now(); }
    }
    await A.busy('');
    if (items.length) { A.pushHistory(items); touch(items[0].gi); }
    return { changed: items.length, errors: errors, count: count };
  })();
}
FS.kit = { T: T, esc: esc, num: num, card: card, field: field, text: text, area: area, chk: chk, sel: sel, btn: btn, guard: guard, say: say, touch: touch, touchLayout: touchLayout, gname: gname, idxByName: idxByName, idxByUni: idxByUni, textToGlyphs: textToGlyphs, namesToGlyphs: namesToGlyphs, lab: lab, download: download, pickBytes: pickBytes, sanitizeName: sanitizeName, cloneFont: cloneFont, table: table, chain: chain, panel: panel, runItems: runItems };
})(window);
