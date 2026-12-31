/* UFO 3 (.ufoz) — خروجی و ورودی. خروجی: glif با qcurve (درجه‌دو)، fontinfo، lib (glyphOrder)، features.fea (از describe3).
   ورودی: curve مکعبی به درجه‌دو تبدیل می‌شود؛ features.fea و kerning/groups کامپایل می‌شوند. */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
function xesc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
function nameOf(font, nid) { var r = font.names.filter(function (n) { return n.nid === nid && n.pid === 3 && n.lid === 0x409; })[0] || font.names.filter(function (n) { return n.nid === nid; })[0]; return r ? r.str : ''; }
function fileName(name, used) { var n = name.replace(/[\\\/:*?"<>|\x00-\x1f\x7f]/g, '_').replace(/[A-Z]/g, function (c) { return c + '_'; }); if (n[0] === '.') n = '_' + n.slice(1); n = n.slice(0, 200); var k = n.toLowerCase(), i = 1, base = n; while (used[k]) { n = base + String(i++).padStart(15, '0'); k = n.toLowerCase(); } used[k] = 1; return n + '.glif'; }
/* ---------- plist ساده ---------- */
function pl(v, ind) {
  ind = ind || ''; if (typeof v === 'number') return Number.isInteger(v) ? ind + '<integer>' + v + '</integer>' : ind + '<real>' + v + '</real>'; if (typeof v === 'string') return ind + '<string>' + xesc(v) + '</string>'; if (typeof v === 'boolean') return ind + (v ? '<true/>' : '<false/>');
  if (Array.isArray(v)) return ind + '<array>\n' + v.map(function (x) { return pl(x, ind + '  '); }).join('\n') + '\n' + ind + '</array>'.replace(/^/, '');
  return ind + '<dict>\n' + Object.keys(v).map(function (k) { return ind + '  <key>' + xesc(k) + '</key>\n' + pl(v[k], ind + '  '); }).join('\n') + '\n' + ind + '</dict>';
}
function plist(v) { return '<?xml version="1.0" encoding="UTF-8"?>\n<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">\n<plist version="1.0">\n' + pl(v) + '\n</plist>\n'; }
function parsePl(el) {
  var t = el.tagName; if (t === 'integer') return parseInt(el.textContent, 10); if (t === 'real') return parseFloat(el.textContent); if (t === 'string') return el.textContent; if (t === 'true') return true; if (t === 'false') return false;
  if (t === 'array') return Array.prototype.map.call(el.children, parsePl); if (t === 'dict') { var o = {}, k = null; Array.prototype.forEach.call(el.children, function (c) { if (c.tagName === 'key') k = c.textContent; else if (k !== null) { o[k] = parsePl(c); k = null; } }); return o; } return el.textContent;
}
function readPlist(text) { var d = new DOMParser().parseFromString(text, 'text/xml'), r = d.querySelector('plist'); return r && r.children[0] ? parsePl(r.children[0]) : {}; }

/* ---------- خروجی ---------- */
function glif(font, g) {
  var o = ['<?xml version="1.0" encoding="UTF-8"?>', '<glyph name="' + xesc(g.name) + '" format="2">', '  <advance width="' + Math.round(g.adv) + '"/>'];
  (g.unicodes || []).forEach(function (u) { o.push('  <unicode hex="' + ('0000' + u.toString(16).toUpperCase()).slice(-4).replace(/^0+(?=.{4,})/, '') + '"/>'); });
  var cs = g.contours || [], parts = g.comp && g.comp.parts ? g.comp.parts : [];
  if (cs.length || parts.length || (FS.cubic && FS.cubic.valid(g) && g.cub.c.length)) {
    o.push('  <outline>');
    parts.forEach(function (p) { o.push('    <component base="' + xesc(p.n) + '"' + (p.sx !== undefined && p.sx !== 1 ? ' xScale="' + p.sx + '"' : '') + (p.sy !== undefined && p.sy !== 1 ? ' yScale="' + p.sy + '"' : '') + (p.dx ? ' xOffset="' + p.dx + '"' : '') + (p.dy ? ' yOffset="' + p.dy + '"' : '') + '/>'); });
    var cub = FS.cubic && !parts.length && FS.cubic.valid(g) ? FS.cubic.segsOf : null;
    if (cub) { /* بزیهٔ مکعبی اصلی: curve/line بدون تبدیل */
      g.cub.c.forEach(function (c) {
        var sg = FS.cubic.segsOf(c); if (sg.length < 2 && !(sg.length === 1 && sg[0].k === 2)) return; o.push('    <contour>');
        var P = function (p, t) { return '      <point x="' + +(+p.x).toFixed(2) + '" y="' + +(+p.y).toFixed(2) + '"' + (t ? ' type="' + t + '"' : '') + '/>'; }, lastSeg = sg[sg.length - 1];
        o.push(P(c[0], lastSeg.k === 2 ? 'curve' : 'line'));
        sg.forEach(function (s, i) { if (s.k === 2) { o.push(P(c[s.i + 1]), P(c[s.i + 2])); } if (i < sg.length - 1) o.push(P(c[s.j], s.k === 2 ? 'curve' : 'line')); });
        o.push('    </contour>');
      }); cs = [];
    }
    cs.forEach(function (c) {
      if (c.length < 2) return; var k = c.findIndex(function (p) { return p.on; }), pts = k > 0 ? c.slice(k).concat(c.slice(0, k)) : c; o.push('    <contour>');
      pts.forEach(function (p, i) { var prev = pts[(i + pts.length - 1) % pts.length]; var type = p.on ? (prev.on ? 'line' : 'qcurve') : null; o.push('      <point x="' + Math.round(p.x) + '" y="' + Math.round(p.y) + '"' + (type ? ' type="' + type + '"' : '') + '/>'); });
      o.push('    </contour>');
    });
    o.push('  </outline>');
  }
  o.push('</glyph>'); return o.join('\n') + '\n';
}
function toUfo(font) {
  var base = (FS.io.slug ? FS.io.slug(nameOf(font, 1) || 'font') : 'font') + '-' + ((nameOf(font, 2) || 'Regular').replace(/\s/g, '')) + '.ufo', files = [], used = {}, contents = {}, os = font.os2, hh = font.hhea;
  var info = { familyName: nameOf(font, 1) || 'Untitled', styleName: nameOf(font, 2) || 'Regular', unitsPerEm: font.upm, ascender: hh.asc, descender: hh.desc, italicAngle: font.post.italicAngle || 0, openTypeHheaAscender: hh.asc, openTypeHheaDescender: hh.desc, openTypeHheaLineGap: hh.gap, openTypeOS2TypoAscender: os.typoAsc, openTypeOS2TypoDescender: os.typoDesc, openTypeOS2TypoLineGap: os.typoGap, openTypeOS2WinAscent: os.winAsc, openTypeOS2WinDescent: os.winDesc, openTypeOS2WeightClass: os.weight, openTypeOS2WidthClass: os.width, postscriptUnderlinePosition: font.post.underlinePosition, postscriptUnderlineThickness: font.post.underlineThickness };
  if (os.xHeight) info.xHeight = os.xHeight; if (os.capHeight) info.capHeight = os.capHeight; if (nameOf(font, 0)) info.copyright = nameOf(font, 0); if (nameOf(font, 5)) info.openTypeNameVersion = nameOf(font, 5); if (nameOf(font, 13)) info.openTypeNameLicense = nameOf(font, 13); if (nameOf(font, 6)) info.postscriptFontName = nameOf(font, 6); if (nameOf(font, 4)) info.postscriptFullName = nameOf(font, 4);
  files.push({ name: base + '/metainfo.plist', data: plist({ creator: 'com.fontstudio', formatVersion: 3 }) }, { name: base + '/fontinfo.plist', data: plist(info) }, { name: base + '/layercontents.plist', data: plist([['public.default', 'glyphs']]) });
  files.push({ name: base + '/lib.plist', data: plist({ 'public.glyphOrder': font.glyphs.map(function (g) { return g.name; }), 'public.postscriptNames': {} }) });
  font.glyphs.forEach(function (g) { var fn = fileName(g.name, used); contents[g.name] = fn; files.push({ name: base + '/glyphs/' + fn, data: glif(font, g) }); });
  files.push({ name: base + '/glyphs/contents.plist', data: plist(contents) }, { name: base + '/glyphs/layerinfo.plist', data: plist({}) });
  var fea = ''; try { if (FS.fea && FS.fea.describe3 && (font.extra.GSUB || font.extra.GPOS)) fea = FS.fea.describe3(font); } catch (e) { fea = '# features: ' + e.message; }
  if (fea) files.push({ name: base + '/features.fea', data: fea + '\n' });
  return FS.io.makeZip(files);
}

/* ---------- ZIP خواندن ---------- */
async function unzip(u8) {
  var dv = new DataView(u8.buffer, u8.byteOffset, u8.byteLength), e = u8.length - 22; while (e >= 0 && dv.getUint32(e, true) !== 0x06054b50) e--; if (e < 0) throw new Error('فایل ZIP نیست');
  var n = dv.getUint16(e + 10, true), off = dv.getUint32(e + 16, true), out = {}, dec = new TextDecoder();
  for (var i = 0; i < n; i++) {
    var meth = dv.getUint16(off + 10, true), csz = dv.getUint32(off + 20, true), nl = dv.getUint16(off + 28, true), xl = dv.getUint16(off + 30, true), cl = dv.getUint16(off + 32, true), lo = dv.getUint32(off + 42, true), name = dec.decode(u8.subarray(off + 46, off + 46 + nl)); off += 46 + nl + xl + cl;
    var lnl = dv.getUint16(lo + 26, true), lxl = dv.getUint16(lo + 28, true), start = lo + 30 + lnl + lxl, raw = u8.subarray(start, start + csz);
    if (name.slice(-1) === '/') continue;
    if (meth === 0) out[name] = raw.slice(); else if (meth === 8) { var ds = new DecompressionStream('deflate-raw'), w = ds.writable.getWriter(); w.write(raw); w.close(); out[name] = new Uint8Array(await new Response(ds.readable).arrayBuffer()); } else throw new Error('روش فشرده‌سازی پشتیبانی نمی‌شود: ' + meth);
  }
  return out;
}

/* ---------- مکعبی → درجه‌دو ---------- */
function cubicToQuads(p0, c1, c2, p3, tol, depth, out) {
  var qx = (3 * c1.x - p0.x + 3 * c2.x - p3.x) / 4, qy = (3 * c1.y - p0.y + 3 * c2.y - p3.y) / 4, bad = 0;
  [0.25, 0.5, 0.75].forEach(function (t) { var u = 1 - t, cx = u * u * u * p0.x + 3 * u * u * t * c1.x + 3 * u * t * t * c2.x + t * t * t * p3.x, cy = u * u * u * p0.y + 3 * u * u * t * c1.y + 3 * u * t * t * c2.y + t * t * t * p3.y, qx2 = u * u * p0.x + 2 * u * t * qx + t * t * p3.x, qy2 = u * u * p0.y + 2 * u * t * qy + t * t * p3.y; bad = Math.max(bad, Math.hypot(cx - qx2, cy - qy2)); });
  if (bad <= tol || depth >= 6) { out.push({ x: qx, y: qy, on: false }, { x: p3.x, y: p3.y, on: true }); return; }
  var m = function (a, b) { return { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 }; }, a = m(p0, c1), b = m(c1, c2), c = m(c2, p3), ab = m(a, b), bc = m(b, c), mid = m(ab, bc);
  cubicToQuads(p0, a, ab, mid, tol, depth + 1, out); cubicToQuads(mid, bc, c, p3, tol, depth + 1, out);
}
function contourFromGlif(pts) {
  if (pts.length < 2) return null; var k = pts.findIndex(function (p) { return p.type && p.type !== 'move'; }); if (pts[0].type === 'move') k = 0;
  if (k < 0) return pts.map(function (p) { return { x: Math.round(p.x), y: Math.round(p.y), on: false }; }); /* همه off-curve: درجه‌دو ضمنی */
  var rot = pts.slice(k).concat(pts.slice(0, k)), start = rot[0], out = [{ x: start.x, y: start.y, on: true }], prev = start, offs = [], seq = rot.slice(1).concat([start]);
  seq.forEach(function (p, idx) {
    var last = idx === seq.length - 1;
    if (!p.type) { offs.push(p); return; }
    if (p.type === 'line' || p.type === 'move' || (p.type === 'curve' && offs.length === 0)) { if (!last) out.push({ x: p.x, y: p.y, on: true }); }
    else if (p.type === 'qcurve' || (p.type === 'curve' && offs.length === 1)) { offs.forEach(function (o) { out.push({ x: o.x, y: o.y, on: false }); }); if (!last) out.push({ x: p.x, y: p.y, on: true }); }
    else if (p.type === 'curve') { var c1 = offs[0], c2 = offs[offs.length - 1], tmp = []; cubicToQuads(prev, c1, c2, p, 0.9, 0, tmp); if (last) tmp.pop(); tmp.forEach(function (q) { out.push(q); }); }
    prev = p; offs = [];
  });
  return out.map(function (p) { return { x: Math.round(p.x), y: Math.round(p.y), on: p.on }; });
}
function cubicFromGlif(pts) { /* فقط line و curve (۰ یا ۲ دستگیره)؛ وگرنه null */
  if (pts.length < 2) return null; var k = pts.findIndex(function (p) { return p.type && p.type !== 'move'; }); if (k < 0) return null;
  var rot = pts.slice(k).concat(pts.slice(0, k)), start = rot[0], out = [{ x: start.x, y: start.y, on: true, cu: 1 }], offs = [], seq = rot.slice(1).concat([start]), bad = false;
  seq.forEach(function (p, idx) {
    var last = idx === seq.length - 1; if (!p.type) { offs.push(p); return; }
    if (p.type === 'qcurve') { bad = true; return; }
    if (offs.length === 2 && p.type === 'curve') { out.push({ x: offs[0].x, y: offs[0].y, on: false, cu: 1 }, { x: offs[1].x, y: offs[1].y, on: false, cu: 1 }); }
    else if (offs.length !== 0) bad = true;
    if (!last) out.push({ x: p.x, y: p.y, on: true, cu: 1 }); offs = [];
  });
  return bad ? null : out;
}
function parseGlif(text) {
  var d = new DOMParser().parseFromString(text, 'text/xml'), g = d.querySelector('glyph'); if (!g) return null;
  var adv = g.querySelector('advance'), o = { name: g.getAttribute('name'), adv: adv ? Math.round(parseFloat(adv.getAttribute('width') || 0)) : 0, unicodes: [], contours: [], parts: [], cubics: [] };
  g.querySelectorAll(':scope > unicode').forEach(function (u) { o.unicodes.push(parseInt(u.getAttribute('hex'), 16)); });
  var ol = g.querySelector('outline'); if (ol) Array.prototype.forEach.call(ol.children, function (c) {
    if (c.tagName === 'contour') { var pts = Array.prototype.map.call(c.querySelectorAll('point'), function (p) { return { x: parseFloat(p.getAttribute('x')), y: parseFloat(p.getAttribute('y')), type: p.getAttribute('type') }; }), cc = contourFromGlif(pts); if (cc && cc.length >= 3) { o.contours.push(cc); var cu = cubicFromGlif(pts); if (cu) o.cubics.push(cu); else o.cubicBad = true; if (pts.some(function (q) { return q.type === 'curve'; })) o.hasCurve = true; } }
    else if (c.tagName === 'component') o.parts.push({ n: c.getAttribute('base'), sx: parseFloat(c.getAttribute('xScale') || 1), sy: parseFloat(c.getAttribute('yScale') || 1), dx: Math.round(parseFloat(c.getAttribute('xOffset') || 0)), dy: Math.round(parseFloat(c.getAttribute('yOffset') || 0)) });
  });
  return o;
}
async function fromUfo(u8, name) {
  var files = await unzip(u8), dec = new TextDecoder(), keys = Object.keys(files), meta = keys.filter(function (k) { return /metainfo\.plist$/.test(k); })[0]; if (!meta) throw new Error('metainfo.plist پیدا نشد؛ این UFO نیست');
  var root0 = meta.replace(/metainfo\.plist$/, ''), T = function (n) { return files[root0 + n] ? dec.decode(files[root0 + n]) : null; };
  var info = T('fontinfo.plist') ? readPlist(T('fontinfo.plist')) : {}, lib = T('lib.plist') ? readPlist(T('lib.plist')) : {}, layers = T('layercontents.plist') ? readPlist(T('layercontents.plist')) : [['public.default', 'glyphs']], dir = (layers.filter(function (l) { return l[0] === 'public.default'; })[0] || layers[0] || [0, 'glyphs'])[1];
  var contents = readPlist(T(dir + '/contents.plist') || '<plist><dict/></plist>'), order = lib['public.glyphOrder'] || [], names = Object.keys(contents);
  names.sort(function (a, b) { var ia = order.indexOf(a), ib = order.indexOf(b); if (ia < 0) ia = 1e9; if (ib < 0) ib = 1e9; return ia - ib; });
  if (names.indexOf('.notdef') > 0) { names.splice(names.indexOf('.notdef'), 1); names.unshift('.notdef'); }
  var glyphs = [], warn = [];
  names.forEach(function (n) { var t = T(dir + '/' + contents[n]); if (!t) { warn.push('فایل ' + contents[n] + ' نیست'); return; } var g = parseGlif(t); if (!g) return; var gl = { name: g.name, adv: g.adv, unicodes: g.unicodes, contours: g.contours }; if (g.parts.length) gl.comp = { parts: g.parts }; if (g.hasCurve && !g.cubicBad && g.cubics.length && FS.cubic && !g.parts.length) FS.cubic.setFromCubic(gl, g.cubics); glyphs.push(gl); });
  if (!glyphs.length || glyphs[0].name !== '.notdef') glyphs.unshift({ name: '.notdef', adv: Math.round((info.unitsPerEm || 1000) * 0.5), unicodes: [], contours: [] });
  var upm = info.unitsPerEm || 1000, now = Math.floor(Date.now() / 1000) + 2082844800, fam = info.familyName || 'Untitled', sty = info.styleName || 'Regular';
  var nm = []; function N(id, str) { if (str) nm.push({ pid: 3, eid: 1, lid: 0x409, nid: id, str: str }); }
  N(0, info.copyright); N(1, fam); N(2, sty); N(3, (info.openTypeNameVersion || 'Version 1.000') + ';' + fam + '-' + sty); N(4, info.postscriptFullName || (sty === 'Regular' ? fam : fam + ' ' + sty)); N(5, info.openTypeNameVersion || 'Version 1.000'); N(6, info.postscriptFontName || (fam + '-' + sty).replace(/[^A-Za-z0-9\-]/g, '')); N(13, info.openTypeNameLicense);
  var asc = info.openTypeHheaAscender !== undefined ? info.openTypeHheaAscender : (info.ascender !== undefined ? info.ascender : Math.round(upm * 0.8)), desc = info.openTypeHheaDescender !== undefined ? info.openTypeHheaDescender : (info.descender !== undefined ? info.descender : -Math.round(upm * 0.2));
  var font = { upm: upm, glyphs: glyphs, names: nm, extra: {}, head: { macStyle: /bold/i.test(sty) ? 1 : 0, flags: 3, revision: 1, lowestRecPPEM: 8, created: now, modified: now },
    os2: { weight: info.openTypeOS2WeightClass || 400, width: info.openTypeOS2WidthClass || 5, fsType: 0, typoAsc: info.openTypeOS2TypoAscender !== undefined ? info.openTypeOS2TypoAscender : asc, typoDesc: info.openTypeOS2TypoDescender !== undefined ? info.openTypeOS2TypoDescender : desc, typoGap: info.openTypeOS2TypoLineGap || 0, winAsc: info.openTypeOS2WinAscent !== undefined ? info.openTypeOS2WinAscent : Math.max(asc, 0), winDesc: info.openTypeOS2WinDescent !== undefined ? info.openTypeOS2WinDescent : Math.abs(desc), xHeight: info.xHeight || 0, capHeight: info.capHeight || 0, useTypo: false, vendor: 'NONE', familyClass: 0 },
    hhea: { asc: asc, desc: desc, gap: info.openTypeHheaLineGap || 0 }, post: { italicAngle: info.italicAngle || 0, underlinePosition: info.postscriptUnderlinePosition !== undefined ? info.postscriptUnderlinePosition : -Math.round(upm * 0.1), underlineThickness: info.postscriptUnderlineThickness || Math.round(upm * 0.05), isFixedPitch: 0 } };
  font.snapshot = glyphs.map(function (g) { return JSON.parse(JSON.stringify(g.contours)); });
  /* ویژگی‌ها: features.fea + kerning/groups */
  var fea = T('features.fea') || '', kerning = T('kerning.plist') ? readPlist(T('kerning.plist')) : null, groups = T('groups.plist') ? readPlist(T('groups.plist')) : {};
  if (kerning && !/feature\s+kern\b/.test(fea)) {
    var have = {}; glyphs.forEach(function (g) { have[g.name] = 1; }); var cls = {}, lines = [], cn = function (g) { return '@' + g.replace(/[^A-Za-z0-9_.]/g, '_'); }, defd = {};
    Object.keys(groups).forEach(function (g) { if (/^public\.kern[12]\./.test(g)) { var mem = groups[g].filter(function (x) { return have[x]; }); if (mem.length) { cls[g] = mem; lines.push(cn(g) + ' = [' + mem.join(' ') + '];'); defd[g] = 1; } } });
    var pos = []; Object.keys(kerning).forEach(function (a) { Object.keys(kerning[a]).forEach(function (b) { var v = Math.round(kerning[a][b]), A = defd[a] ? cn(a) : (have[a] ? a : null), B = defd[b] ? cn(b) : (have[b] ? b : null); if (A && B && v) pos.push('  pos ' + A + ' ' + B + ' ' + v + ';'); }); });
    if (pos.length) fea = lines.join('\n') + '\nfeature kern {\n' + pos.join('\n') + '\n} kern;\n' + fea;
  }
  font.feaSource = fea; font.importWarnings = warn;
  return font;
}
async function applyFeatures(font) {
  if (!font.feaSource || !font.feaSource.trim()) return null; var lay = FS.layout.open(font), r; try { r = FS.fea.compile(font, lay, font.feaSource, {}); } catch (e) { return { errors: [e.message] }; }
  if (!r.errors.length) FS.layout.commit(font); return r;
}
FS.ufo = { toUfo: toUfo, fromUfo: fromUfo, applyFeatures: applyFeatures, unzip: unzip, readPlist: readPlist, cubicToQuads: cubicToQuads };
if (typeof module !== 'undefined') module.exports = FS;

/* ================= رابط ================= */
var A = root.StudioApp; if (!A || !root.document) return;
function T(a, b) { return A.T(a, b); }
function openLab() {
  var f = A.S.font, K = FS.kit, L = K.lab('📦 UFO', T('ورود و خروج UFO 3 (.ufoz)', 'UFO 3 (.ufoz) import / export'), 'ufo'); if (!L) return;
  L.body.innerHTML = '<section class="card"><div class="muted">' + T('خروجی: ZIP حاوی پوشهٔ .ufo (glif با qcurve، fontinfo، lib، features.fea). ورودی: .ufoz یا ZIP حاوی .ufo؛ منحنی‌های مکعبی به درجه‌دو تبدیل می‌شوند.', 'Export: ZIP with a .ufo folder (glif with qcurve, fontinfo, lib, features.fea). Import: .ufoz or ZIP containing a .ufo; cubic curves are converted to quadratic.') + '</div><div class="row"><button class="b p" id="ufE"' + (f ? '' : ' disabled') + '>⬇ ' + T('خروجی UFO', 'Export UFO') + '</button><button class="b" id="ufI">⬆ ' + T('ورود UFO…', 'Import UFO…') + '</button></div><div id="ufO" class="muted"></div></section>';
  var $ = function (id) { return L.body.querySelector('#' + id); };
  $('ufE').onclick = async function () { try { A.flushLayout && A.flushLayout(); var z = toUfo(f), r = await A.Host.saveFile(z, (FS.io.slug(nameOf(f, 1) || 'font')) + '.ufoz', 'application/zip'); $('ufO').textContent = r && r.saved ? '✔ ' + T('ذخیره شد', 'Saved') : ''; } catch (e) { $('ufO').textContent = e.message; } };
  $('ufI').onclick = async function () {
    try { var files = await A.Host.pickFiles({ accept: ['.ufoz', '.zip'], multiple: false }); if (!files.length) return; var u8 = await A.Host.fetchBytes(files[0].url || files[0]), font = await fromUfo(u8, files[0].name), fr = await applyFeatures(font), bytes = FS.sfnt.buildFont(font);
      $('ufO').textContent = '✔ ' + font.glyphs.length + ' ' + T('گلیف', 'glyphs') + (fr && fr.errors && fr.errors.length ? ' · ' + T('ویژگی‌ها با خطا: ', 'feature errors: ') + fr.errors.slice(0, 2).join(' | ') : ''); await root.StudioDebug.openBytes(bytes, (font.names.filter(function (n) { return n.nid === 1; })[0] || { str: 'ufo' }).str + '.ttf'); } catch (e) { $('ufO').textContent = e.message; }
  };
}
var old = A.afterTools;
A.afterTools = function (m) { if (old) old(m); var d = document.createElement('details'); d.innerHTML = '<summary>📦 UFO</summary><button class="b p" id="ufOpen">📦 UFO</button>'; m.appendChild(d); d.querySelector('#ufOpen').onclick = openLab; };
root.StudioUfo = { open: openLab };
})(typeof window !== 'undefined' ? window : globalThis);
