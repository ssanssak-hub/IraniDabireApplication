/* هندسهٔ ابزارهای طراحی آزاد و اشکال هندسی (خالص، بدون UI).
   خروجی همه‌جا کانتور درجه‌دو TrueType است: [{x,y,on}] ؛ بیرونی ساعت‌گرد، حفره پادساعت‌گرد (y رو به بالا). */
(function (root) {
  'use strict';
  var FS = root.FS = root.FS || {};

  function P(x, y, on) { return { x: x, y: y, on: !!on }; }
  function area(c) { var s = 0, n = c.length; for (var i = 0; i < n; i++) { var a = c[i], b = c[(i + 1) % n]; s += a.x * b.y - b.x * a.y; } return s / 2; }
  function orient(c, cw) { var a = area(c); if ((cw && a > 0) || (!cw && a < 0)) c.reverse(); return c; }
  function rnd(c) { return c.map(function (p) { return { x: Math.round(p.x), y: Math.round(p.y), on: p.on }; }); }
  function dist(a, b) { return Math.hypot(a.x - b.x, a.y - b.y); }
  function clamp(v, a, b) { return Math.max(a, Math.min(b, v)); }

  /* ---------------- اشکال پایه (داخل کادر x0..x1 , y0..y1) ---------------- */
  function ellipse(cx, cy, rx, ry) {
    var k = 1 / Math.cos(Math.PI / 8), c = [];
    for (var i = 0; i < 8; i++) {
      var a = i * Math.PI / 4, b = a + Math.PI / 8;
      c.push(P(cx + rx * Math.cos(a), cy + ry * Math.sin(a), true));
      c.push(P(cx + rx * k * Math.cos(b), cy + ry * k * Math.sin(b), false));
    }
    return c;
  }
  function roundRect(x0, y0, x1, y1, r) {
    r = clamp(r, 0, Math.min(x1 - x0, y1 - y0) / 2);
    if (r < 1) return [P(x0, y0, 1), P(x1, y0, 1), P(x1, y1, 1), P(x0, y1, 1)];
    return [
      P(x0 + r, y0, 1), P(x1 - r, y0, 1), P(x1, y0, 0), P(x1, y0 + r, 1),
      P(x1, y1 - r, 1), P(x1, y1, 0), P(x1 - r, y1, 1),
      P(x0 + r, y1, 1), P(x0, y1, 0), P(x0, y1 - r, 1),
      P(x0, y0 + r, 1), P(x0, y0, 0)
    ];
  }
  function polygon(cx, cy, rx, ry, n) {
    var c = []; n = Math.max(3, Math.round(n));
    for (var i = 0; i < n; i++) { var a = Math.PI / 2 + 2 * Math.PI * i / n; c.push(P(cx + rx * Math.cos(a), cy + ry * Math.sin(a), true)); }
    return c;
  }
  function star(cx, cy, rx, ry, n, ratio) {
    var c = []; n = Math.max(3, Math.round(n));
    for (var i = 0; i < n * 2; i++) { var a = Math.PI / 2 + Math.PI * i / n, k = i % 2 ? ratio : 1; c.push(P(cx + rx * k * Math.cos(a), cy + ry * k * Math.sin(a), true)); }
    return c;
  }
  function semicircle(x0, y0, x1, y1) {
    var cx = (x0 + x1) / 2, rx = (x1 - x0) / 2, ry = y1 - y0, k = 1 / Math.cos(Math.PI / 8), c = [];
    for (var i = 0; i < 4; i++) {
      var a = i * Math.PI / 4, b = a + Math.PI / 8;
      c.push(P(cx + rx * Math.cos(a), y0 + ry * Math.sin(a), true));
      c.push(P(cx + rx * k * Math.cos(b), y0 + ry * k * Math.sin(b), false));
    }
    c.push(P(x0, y0, true));
    return c;
  }
  function cross(x0, y0, x1, y1) {
    var w = x1 - x0, h = y1 - y0, tx = w / 3, ty = h / 3, a = x0 + tx, b = x1 - tx, c = y0 + ty, d = y1 - ty;
    return [P(a, y0, 1), P(b, y0, 1), P(b, c, 1), P(x1, c, 1), P(x1, d, 1), P(b, d, 1), P(b, y1, 1), P(a, y1, 1), P(a, d, 1), P(x0, d, 1), P(x0, c, 1), P(a, c, 1)];
  }
  function arrow(x0, y0, x1, y1) {
    var w = x1 - x0, h = y1 - y0, hx = x0 + w * 0.58;
    return [P(x0, y0 + h * 0.3, 1), P(hx, y0 + h * 0.3, 1), P(hx, y0, 1), P(x1, y0 + h / 2, 1), P(hx, y1, 1), P(hx, y0 + h * 0.7, 1), P(x0, y0 + h * 0.7, 1)];
  }
  /* نقطهٔ فارسی/عربی: لوزی با گوشه‌های گرد */
  function dot(x0, y0, x1, y1) {
    var mx = (x0 + x1) / 2, my = (y0 + y1) / 2, V = [[mx, y0], [x1, my], [mx, y1], [x0, my]], c = [];
    for (var i = 0; i < 4; i++) {
      var a = V[(i + 3) % 4], b = V[i];
      c.push(P((a[0] + b[0]) / 2, (a[1] + b[1]) / 2, true)); c.push(P(b[0], b[1], false));
    }
    return c;
  }

  /* تو‌رفتگی چندضلعی (همهٔ نقطه‌ها on، ساعت‌گرد) به اندازهٔ t با اتصال تیز؛ اگر نتیجه معتبر نبود null */
  function insetPolygon(c, t) {
    var n = c.length, out = [], a0 = area(c);
    for (var i = 0; i < n; i++) {
      var p0 = c[(i + n - 1) % n], p1 = c[i], p2 = c[(i + 1) % n];
      var l1 = dist(p1, p0) || 1, l2 = dist(p2, p1) || 1;
      var d1x = (p1.x - p0.x) / l1, d1y = (p1.y - p0.y) / l1, d2x = (p2.x - p1.x) / l2, d2y = (p2.y - p1.y) / l2;
      var n1x = d1y, n1y = -d1x, n2x = d2y, n2y = -d2x, k = 1 + n1x * n2x + n1y * n2y;
      if (k < 0.12) k = 0.12;
      out.push({ x: p1.x + (n1x + n2x) / k * t, y: p1.y + (n1y + n2y) / k * t, on: true });
    }
    var a1 = area(out);
    if (!(a1 < 0) || Math.abs(a1) < Math.abs(a0) * 0.03 || Math.abs(a1) > Math.abs(a0)) return null;
    return out;
  }

  var TYPES = [
    ['rect', '▭', 'مستطیل', 'Rectangle'], ['round', '▢', 'مستطیل گرد', 'Rounded rect'], ['ellipse', '◯', 'بیضی / دایره', 'Ellipse / circle'],
    ['triangle', '△', 'مثلث', 'Triangle'], ['rtriangle', '◺', 'مثلث قائم', 'Right triangle'], ['diamond', '◇', 'لوزی', 'Diamond'],
    ['dot', '◆', 'نقطهٔ حرف', 'Letter dot'], ['poly', '⬠', 'چندضلعی منتظم', 'Regular polygon'], ['star', '★', 'ستاره', 'Star'],
    ['semi', '◗', 'نیم‌دایره', 'Semicircle'], ['cross', '✚', 'بعلاوه', 'Cross'], ['arrow', '➜', 'پیکان', 'Arrow'],
    ['para', '▱', 'متوازی‌الاضلاع', 'Parallelogram'], ['trap', '⏢', 'ذوزنقه', 'Trapezoid'], ['line', '╱', 'خط ضخیم', 'Thick line']
  ];

  /* خط ضخیم با سر گرد: دو نقطهٔ ابتدا و انتها */
  function capsule(x0, y0, x1, y1, size) {
    var dx = x1 - x0, dy = y1 - y0, L = Math.hypot(dx, dy), h = size / 2;
    if (L < 1) return [orient(ellipse(x0, y0, h, h), true)];
    dx /= L; dy /= L; var nx = -dy, ny = dx;
    var c = [
      P(x0 + nx * h, y0 + ny * h, 1), P(x1 + nx * h, y1 + ny * h, 1),
      P(x1 + nx * h + dx * h, y1 + ny * h + dy * h, 0), P(x1 + dx * h, y1 + dy * h, 1), P(x1 - nx * h + dx * h, y1 - ny * h + dy * h, 0),
      P(x1 - nx * h, y1 - ny * h, 1), P(x0 - nx * h, y0 - ny * h, 1),
      P(x0 - nx * h - dx * h, y0 - ny * h - dy * h, 0), P(x0 - dx * h, y0 - dy * h, 1), P(x0 + nx * h - dx * h, y0 + ny * h - dy * h, 0)
    ];
    return [rnd(orient(c, true))];
  }

  /* o: { hollow, thick, sides, round(درصد گردی), ratio(نسبت داخلی ستاره), size(برای خط) } */
  function build(type, x0, y0, x1, y1, o) {
    o = o || {};
    if (type === 'line') return capsule(x0, y0, x1, y1, o.size || o.thick || 80);
    var t;
    if (x1 < x0) { t = x0; x0 = x1; x1 = t; } if (y1 < y0) { t = y0; y0 = y1; y1 = t; }
    var w = x1 - x0, h = y1 - y0; if (w < 1 || h < 1) return [];
    var cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, c;
    switch (type) {
      case 'rect': c = [P(x0, y0, 1), P(x1, y0, 1), P(x1, y1, 1), P(x0, y1, 1)]; break;
      case 'round': c = roundRect(x0, y0, x1, y1, Math.min(w, h) * (o.round == null ? 25 : o.round) / 100); break;
      case 'ellipse': c = ellipse(cx, cy, w / 2, h / 2); break;
      case 'triangle': c = [P(x0, y0, 1), P(x1, y0, 1), P(cx, y1, 1)]; break;
      case 'rtriangle': c = [P(x0, y0, 1), P(x1, y0, 1), P(x0, y1, 1)]; break;
      case 'diamond': c = [P(cx, y0, 1), P(x1, cy, 1), P(cx, y1, 1), P(x0, cy, 1)]; break;
      case 'dot': c = dot(x0, y0, x1, y1); break;
      case 'poly': c = polygon(cx, cy, w / 2, h / 2, o.sides || 5); break;
      case 'star': c = star(cx, cy, w / 2, h / 2, o.sides || 5, o.ratio || 0.42); break;
      case 'semi': c = semicircle(x0, y0, x1, y1); break;
      case 'cross': c = cross(x0, y0, x1, y1); break;
      case 'arrow': c = arrow(x0, y0, x1, y1); break;
      case 'para': c = [P(x0, y0, 1), P(x1 - w * 0.25, y0, 1), P(x1, y1, 1), P(x0 + w * 0.25, y1, 1)]; break;
      case 'trap': c = [P(x0, y0, 1), P(x1, y0, 1), P(x1 - w * 0.2, y1, 1), P(x0 + w * 0.2, y1, 1)]; break;
      default: return [];
    }
    var res = [rnd(orient(c, true))];
    if (o.hollow) {
      var tk = o.thick || 80, inner = null, outerPts = res[0];
      if (outerPts.every(function (p) { return p.on; })) inner = insetPolygon(outerPts, tk);
      else {
        var sx = (w - 2 * tk) / w, sy = (h - 2 * tk) / h;
        if (sx > 0.05 && sy > 0.05) {
          inner = type === 'semi'
            ? outerPts.map(function (p) { return { x: cx + (p.x - cx) * sx, y: y0 + tk + (p.y - y0) * sy, on: p.on }; })
            : outerPts.map(function (p) { return { x: cx + (p.x - cx) * sx, y: cy + (p.y - cy) * sy, on: p.on }; });
        }
      }
      if (inner) res.push(rnd(orient(inner, false)));
    }
    return res;
  }

  /* ---------------- طراحی آزاد ---------------- */
  function cleanPts(pts, minD) {
    var out = [pts[0]];
    for (var i = 1; i < pts.length; i++) if (dist(pts[i], out[out.length - 1]) >= minD) out.push(pts[i]);
    var last = pts[pts.length - 1];
    if (out.length > 1 && out[out.length - 1] !== last) { if (dist(last, out[out.length - 2]) >= minD * 0.5) out[out.length - 1] = last; }
    else if (out.length === 1 && dist(last, out[0]) >= minD * 0.5) out.push(last);
    return out;
  }
  function smoothPts(pts, iter, closed) {
    var n = pts.length;
    for (var it = 0; it < iter && n > 2; it++) {
      var r = pts.map(function (p, i) {
        if (!closed && (i === 0 || i === n - 1)) return p;
        var a = pts[(i + n - 1) % n], b = pts[(i + 1) % n];
        return { x: (a.x + 2 * p.x + b.x) / 4, y: (a.y + 2 * p.y + b.y) / 4, w: (a.w + 2 * p.w + b.w) / 4 };
      });
      pts = r;
    }
    return pts;
  }
  function resample(pts, step, closed) {
    var src = closed ? pts.concat([pts[0]]) : pts, cum = [0], i;
    for (i = 1; i < src.length; i++) cum.push(cum[i - 1] + dist(src[i], src[i - 1]));
    var L = cum[cum.length - 1]; if (L < 1e-6) return pts.slice(0, 1);
    var n = Math.max(closed ? 3 : 2, Math.round(L / step) + (closed ? 0 : 1)), out = [], j = 1;
    for (i = 0; i < n; i++) {
      var d = closed ? L * i / n : L * i / (n - 1);
      while (j < src.length - 1 && cum[j] < d) j++;
      var s0 = src[j - 1], s1 = src[j], seg = cum[j] - cum[j - 1] || 1, t = clamp((d - cum[j - 1]) / seg, 0, 1);
      out.push({ x: s0.x + (s1.x - s0.x) * t, y: s0.y + (s1.y - s0.y) * t, w: s0.w + (s1.w - s0.w) * t });
    }
    return out;
  }
  function pathLen(pts) { var L = 0; for (var i = 1; i < pts.length; i++) L += dist(pts[i], pts[i - 1]); return L; }


  /* ---------- قلم‌های نوک‌پهن (جاروب نوک): آیتم‌ها = زاویه، نسبت ضخامت لبه، ضریب اندازه، شکل نوک ----------
     مساحت جاروب‌شدهٔ نوک = اجتماع پوستهٔ محدب نوک در هر دو سر هر قطعهٔ مسیر. همهٔ پوسته‌ها هم‌جهت (ساعتگرد) ساخته می‌شوند؛
     پس هیچ‌گاه همدیگر را خنثی نمی‌کنند (باگ قدیمی: یک نوار بین دو منحنی موازی که با تغییر جهت حرکت وارونه می‌شد). */
  var NIBS = {
    calli:    { a: 35, r: 0.12, sz: 1,    shape: 'rect',    fa: 'خوشنویسی', en: 'Calligraphy' },
    naskh:    { a: 30, r: 0.17, sz: 1,    shape: 'stadium', fa: 'نسخ', en: 'Naskh' },
    nastaliq: { a: 62, r: 0.1,  sz: 1,    shape: 'rect',    fa: 'نستعلیق', en: 'Nastaliq' },
    thuluth:  { a: 45, r: 0.08, sz: 1.45, shape: 'rect',    fa: 'ثلث', en: 'Thuluth' },
    marker:   { a: 0,  r: 0.38, sz: 1,    shape: 'rect',    fa: 'ماژیک تخت', en: 'Flat marker' },
    oval:        { a: 35, r: 0.5,  sz: 1,   shape: 'ellipse', fa: 'قلم بیضوی', en: 'Oval nib' },
    monoline:    { a: 0,  r: 1,    sz: 1,   shape: 'ellipse', fa: 'تک‌ضخامت گرد', en: 'Monoline (round)' },
    blackletter: { a: 40, r: 0.22, sz: 1.2, shape: 'rect',    fa: 'گوتیک (بلک‌لتر)', en: 'Blackletter' },
    kufic:       { a: 90, r: 0.16, sz: 1.1, shape: 'rect',    fa: 'کوفی', en: 'Kufic' },
    diwani:      { a: 50, r: 0.14, sz: 1,   shape: 'stadium', fa: 'دیوانی', en: 'Diwani' },
    shekasteh:   { a: 72, r: 0.07, sz: 1,   shape: 'stadium', fa: 'شکسته نستعلیق', en: 'Shekasteh' },
    quill:       { a: 35, r: 0.09, sz: 1.1, shape: 'stadium', fa: 'قلم پر', en: 'Quill' },
    reed:        { a: 45, r: 0.22, sz: 1.2, shape: 'rect',    fa: 'قلم نی', en: 'Reed' }
  };
  var RIBBON_PENS = { pointed: { fa: 'نوک‌تیز', en: 'Pointed pen' }, taper: { fa: 'مخروطی', en: 'Taper' }, hollow: { fa: 'دوسر (توخالی)', en: 'Double-line (hollow)' },
    swell: { fa: 'دوکی', en: 'Swell (lens)' }, flare: { fa: 'گشاده‌سر', en: 'Flare' }, wedge: { fa: 'گوه‌ای (میخی)', en: 'Wedge' }, inline: { fa: 'این‌لاین', en: 'Inline' },
    leaf: { fa: 'برگ', en: 'Leaf' }, blade: { fa: 'تیغهٔ سبز', en: 'Grass blade' }, twig: { fa: 'شاخه', en: 'Twig' }, root: { fa: 'ریشه', en: 'Root' },
    inkbrush: { fa: 'قلم‌موی مرکب', en: 'Ink brush' }, wave: { fa: 'موج', en: 'Wave' },
    petal: { fa: 'گلبرگ', en: 'Petal' }, feather: { fa: 'پر پرنده', en: 'Feather' }, thorn: { fa: 'خار', en: 'Thorn' }, vine: { fa: 'پیچک', en: 'Vine' },
    bamboo: { fa: 'بامبو', en: 'Bamboo' }, needle: { fa: 'سوزن کاج', en: 'Pine needle' }, river: { fa: 'رود', en: 'River' }, shell: { fa: 'صدف', en: 'Shell' },
    stamp: { fa: 'قلم مهر (نقش‌چین)', en: 'Stamp pen' } };
  function nibPoly(L, T, aDeg, shape) { /* چندضلعی محدب نوک حول مبدأ */
    var a = aDeg * Math.PI / 180, ca = Math.cos(a), sa = Math.sin(a), pts = [], hl = L / 2, ht = Math.max(0.5, T / 2), k;
    function add(x, y) { pts.push({ x: x * ca - y * sa, y: x * sa + y * ca }); }
    if (shape === 'ellipse') { for (k = 0; k < 20; k++) { var te = 2 * Math.PI * k / 20; add(hl * Math.cos(te), ht * Math.sin(te)); } }
    else if (shape === 'stadium') { var r = ht, cx = Math.max(0, hl - r); for (k = 0; k <= 8; k++) { var t = -Math.PI / 2 + Math.PI * k / 8; add(cx + r * Math.cos(t), r * Math.sin(t)); } for (k = 0; k <= 8; k++) { var t2 = Math.PI / 2 + Math.PI * k / 8; add(-cx + r * Math.cos(t2), r * Math.sin(t2)); } }
    else { add(hl, ht); add(-hl, ht); add(-hl, -ht); add(hl, -ht); }
    return pts;
  }
  function hull(pts) { /* پوستهٔ محدب (monotone chain) پادساعتگرد */
    var p = pts.slice().sort(function (a, b) { return a.x - b.x || a.y - b.y; }), n = p.length; if (n < 3) return p;
    function cr(o, a, b) { return (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x); }
    var lo = [], up = [], i;
    for (i = 0; i < n; i++) { while (lo.length >= 2 && cr(lo[lo.length - 2], lo[lo.length - 1], p[i]) <= 0) lo.pop(); lo.push(p[i]); }
    for (i = n - 1; i >= 0; i--) { while (up.length >= 2 && cr(up[up.length - 2], up[up.length - 1], p[i]) <= 0) up.pop(); up.push(p[i]); }
    up.pop(); lo.pop(); return lo.concat(up);
  }
  function sweepNib(rs, nib) {
    var out = [], i, k;
    function shifted(c) { return nib.map(function (q) { return { x: c.x + q.x, y: c.y + q.y }; }); }
    if (rs.length === 1) { out.push(hull(shifted(rs[0]))); return out; }
    for (i = 0; i + 1 < rs.length; i++) { var h = hull(shifted(rs[i]).concat(shifted(rs[i + 1]))); if (h.length >= 3) out.push(h); }
    return out;
  }
  function ribbonContour(rs, tg, hw, capR) { /* نوار با نیم‌عرض hw[i] و سر گرد؛ خروجی ساعتگرد */
    var n = rs.length, left = [], right = [], c = [], q;
    rs.forEach(function (p, i) { var h = Math.max(1, hw[i]); left.push({ x: p.x - tg[i].y * h, y: p.y + tg[i].x * h }); right.push({ x: p.x + tg[i].y * h, y: p.y - tg[i].x * h }); });
    left.forEach(function (p) { c.push(P(p.x, p.y, false)); });
    var te = Math.atan2(tg[n - 1].y, tg[n - 1].x), hE = Math.max(1, hw[n - 1]) * capR, e = rs[n - 1];
    [45, 0, -45].forEach(function (dg) { var a = te + dg * Math.PI / 180; c.push(P(e.x + hE * Math.cos(a), e.y + hE * Math.sin(a), false)); });
    for (q = n - 1; q >= 0; q--) c.push(P(right[q].x, right[q].y, false));
    var ts = Math.atan2(tg[0].y, tg[0].x), hS = Math.max(1, hw[0]) * capR, s0 = rs[0];
    [-135, -180, -225].forEach(function (dg) { var a = ts + dg * Math.PI / 180; c.push(P(s0.x + hS * Math.cos(a), s0.y + hS * Math.sin(a), false)); });
    return c;
  }

  /* ---------- قلم دوسر: عبور از روی/زیر ----------
     مسیر به تکه‌های کوتاه (chunk) شکسته می‌شود. هر تکه دو نوار (چپ و راست) + بدنهٔ بزرگ‌شده با «فاصلهٔ زیرگذر» دارد.
     هر تکه از بدنهٔ تکه‌های «بعدی و غیرمجاور» تفریق می‌شود؛ پس بخش پایینی در محل عبور بریده می‌شود و بخش بالایی کامل می‌ماند
     (مثل گره‌ی روی‌هم‌رفتهٔ نوار). همهٔ تکه‌ها در پایان اجتماع می‌شوند. اگر هیچ عبوری نبود، ring = null. */
  function bboxOf(c) { var x0 = 1e18, y0 = 1e18, x1 = -1e18, y1 = -1e18; c.forEach(function (p) { if (p.x < x0) x0 = p.x; if (p.x > x1) x1 = p.x; if (p.y < y0) y0 = p.y; if (p.y > y1) y1 = p.y; }); return { x0: x0, y0: y0, x1: x1, y1: y1 }; }
  function boxHit(a, b) { return !(a.x0 > b.x1 || b.x0 > a.x1 || a.y0 > b.y1 || b.y0 > a.y1); }
  function circlePoly(x, y, r, n) { var c = []; for (var i = 0; i < n; i++) { var a = 2 * Math.PI * i / n; c.push(P(x + r * Math.cos(a), y + r * Math.sin(a), true)); } return c; }
  function hollowLayers(rs, tg, hw, hi, gap, cum, size, capR) {
    var n = rs.length, U = root.StudioUltraPlus, hwG = hw.map(function (h) { return h + gap; });
    function off(i, h, sg) { return P(rs[i].x - sg * tg[i].y * h, rs[i].y + sg * tg[i].x * h, true); }
    function strip(a, b, H0, H1, s0, s1) { var pts = [], i; for (i = a; i <= b; i++) pts.push(off(i, H0[i], s0)); for (i = b; i >= a; i--) pts.push(off(i, H1[i], s1)); return pts; }
    function capPts(i, h, angs) { var t = Math.atan2(tg[i].y, tg[i].x), r = Math.max(1, h) * capR; return angs.map(function (dg) { var a = t + dg * Math.PI / 180; return P(rs[i].x + r * Math.cos(a), rs[i].y + r * Math.sin(a), true); }); }
    var chunkLen = Math.max(size * 0.9, 1), idx = [0], i, k, j;
    var Ltot = cum[n - 1], Zend = size * 1.6; /* ۳.۰.۳: ابتدا و انتهای خط «اتصال» است نه «زیرگذر»؛ بریده نمی‌شود و با خط دیگر یک‌پارچه می‌شود */
    for (i = 1; i < n - 1; i++) if (cum[i] - cum[idx[idx.length - 1]] >= chunkLen) idx.push(i);
    if (idx[idx.length - 1] !== n - 1) idx.push(n - 1);
    var K = idx.length - 1, pieces = [], bodies = [];
    function endZ(q) { return cum[idx[q + 1]] <= Zend || cum[idx[q]] >= Ltot - Zend; }
    for (k = 0; k < K; k++) {
      var a = idx[k], b = idx[k + 1], ps = [orient(strip(a, b, hw, hi, 1, 1), true), orient(strip(a, b, hw, hi, -1, -1), true)];
      if (k === 0) { var S = [-135, -180, -225]; ps.push(orient([off(0, hw[0], -1)].concat(capPts(0, hw[0], S), [off(0, hw[0], 1), off(0, hi[0], 1)], capPts(0, hi[0], S).reverse(), [off(0, hi[0], -1)]), true)); }
      if (k === K - 1) { var E = [45, 0, -45]; ps.push(orient([off(n - 1, hw[n - 1], 1)].concat(capPts(n - 1, hw[n - 1], E), [off(n - 1, hw[n - 1], -1), off(n - 1, hi[n - 1], -1)], capPts(n - 1, hi[n - 1], E).reverse(), [off(n - 1, hi[n - 1], 1)]), true)); }
      pieces.push(ps); bodies.push(orient(strip(a, b, hwG, hwG, 1, -1), true));
    }
    bodies.push(orient(circlePoly(rs[0].x, rs[0].y, Math.max(1, hwG[0]) * capR, 14), true));
    bodies.push(orient(circlePoly(rs[n - 1].x, rs[n - 1].y, Math.max(1, hwG[n - 1]) * capR, 14), true));
    var keepB = []; for (k = 0; k < K; k++) if (!endZ(k)) keepB.push(bodies[k]);
    var out = { ring: null, body: keepB };
    if (!U || !U.unionContours || K < 4) return out;
    var pb = pieces.map(function (ps) { return ps.map(bboxOf).reduce(function (m, q) { return { x0: Math.min(m.x0, q.x0), y0: Math.min(m.y0, q.y0), x1: Math.max(m.x1, q.x1), y1: Math.max(m.y1, q.y1) }; }); });
    var bb = bodies.map(bboxOf), res = [], any = false;
    for (k = 0; k < K; k++) {
      var J = [];
      if (!endZ(k)) for (j = k + 3; j < K; j++) if (!endZ(j) && cum[idx[j]] - cum[idx[k + 1]] >= size && boxHit(pb[k], bb[j])) J.push(j);
      var last = k === K - 1;
      if (last || !J.length) { res = res.concat(pieces[k]); continue; }
      var inp = pieces[k].concat(J.map(function (q) { return bodies[q]; })), np = pieces[k].length;
      if (boxHit(pb[k], bb[K + 1]) && J.indexOf(K - 1) >= 0) inp.push(bodies[K + 1]);
      var r = U.unionContours(inp, { op: 'subtract', isB: function (cid) { return cid >= np; } });
      if (!r || r.fail) throw new Error('subtract');
      any = true; res = res.concat(r.contours || []);
    }
    if (!any) return out;
    var u = U.unionContours(res); if (u && u.fail) throw new Error('union');
    var fin = (u && !u.same && u.contours) ? u.contours : res;
    fin = fin.filter(function (c) { return c.length >= 3; });
    if (!fin.length) return out;
    out.ring = fin.map(rnd); return out;
  }

  /* ---------- قلم‌های طبیعت: نیم‌عرض نسبی (۰..۱) در هر نقطه از مسیر ----------
     t = نسبت طول پیموده‌شده، s = طول به واحد فونت. نوسان‌ها قطعی‌اند (بدون Math.random)؛ فاز از نقطهٔ شروع می‌آید
     تا هر خط کمی با دیگری فرق کند ولی با تکرار همان خط، همان نتیجه بیاید. */
  var NATURE = { leaf: { soft: 0 }, blade: { soft: 0 }, twig: { soft: 2 }, root: { soft: 2 }, inkbrush: { soft: 1 }, wave: { soft: 0 },
    petal: { soft: 0 }, feather: { soft: 1 }, thorn: { soft: 0 }, vine: { soft: 1 }, bamboo: { soft: 0 }, needle: { soft: 0 }, river: { soft: 2 }, shell: { soft: 0 } };
  var FINE = { feather: 1, bamboo: 1, vine: 1 }; /* جزئیات ریز (بند، دندانه، گره) نیاز به نمونه‌برداری ریزتر مسیر دارد */
  function natureW(kind, i, cum, Lr, size, p0, pw) {
    var s = cum[i], t = Lr > 0 ? s / Lr : 0.5, ph = ((p0.x * 0.013 + p0.y * 0.017) % 6.2832), w, e;
    function ss(a, b, x) { var u = Math.min(1, Math.max(0, (x - a) / (b - a))); return u * u * (3 - 2 * u); }
    if (kind === 'leaf') { w = Math.pow(Math.sin(Math.PI * Math.pow(t, 0.65)), 0.9); return Math.max(0.07, w); } /* اوج حدود ۳۴٪ مسیر؛ دو سر نوک‌تیز */
    if (kind === 'blade') return 0.06 + 0.94 * Math.pow(1 - t, 0.8); /* ته ضخیم، نوک تیز */
    if (kind === 'twig') {
      w = (1 - 0.75 * t) * (1 + 0.12 * (Math.sin(s / (size * 1.7) + ph) + 0.5 * Math.sin(s / (size * 0.6) + 2 * ph)));
      return Math.max(0.08, w * (0.35 + 0.65 * Math.min(1, (1 - t) / 0.12)));
    }
    if (kind === 'root') {
      w = (0.08 + 0.92 * Math.exp(-3.2 * t)) * (1 + 0.1 * Math.sin(s / (size * 0.45) + ph));
      return Math.max(0.06, w);
    }
    if (kind === 'inkbrush') { /* حملهٔ سریع، بدنهٔ پرفشار، پایان خشک؛ فشار/سرعت (p.w) هم اثر دارد */
      e = 1 - Math.exp(-s / (size * 0.6)); w = (0.3 + 0.7 * e) * (0.88 + 0.12 * Math.sin(s / (size * 2.2) + ph)) * (0.25 + 0.75 * (1 - ss(0.72, 1, t)));
      return Math.max(0.08, w * (pw || 1));
    }
    if (kind === 'petal') return Math.max(0.08, Math.pow(Math.sin(Math.PI * Math.pow(t, 0.8)), 0.55)); /* پایهٔ گرد و پهن، اوج حدود ۴۲٪، نوک تیز */
    if (kind === 'feather') { /* تیغهٔ دوکی با لبهٔ مواج (شانه‌های پر) */
      w = 0.1 + 0.9 * Math.sin(Math.PI * Math.pow(t, 0.7));
      return Math.max(0.08, w * (1 - 0.2 * Math.pow(0.5 + 0.5 * Math.sin(2 * Math.PI * s / (size * 1.1) + ph), 2)));
    }
    if (kind === 'thorn') return 0.04 + 0.96 * Math.pow(1 - t, 1.7); /* پایهٔ پهن و نوک بسیار تیز با کاهش مقعر */
    if (kind === 'vine') { /* ساقهٔ نازک با گره‌های برجسته */
      var u = (s / (size * 2.6)) % 1;
      w = (0.2 + 0.07 * Math.sin(2 * Math.PI * s / (size * 3.4) + ph)) * (1 - 0.5 * t) + 0.36 * Math.exp(-Math.pow((u - 0.5) / 0.1, 2)) * (1 - 0.35 * t);
      return Math.max(0.08, w * (0.4 + 0.6 * Math.min(1, (1 - t) / 0.1)));
    }
    if (kind === 'bamboo') { /* بند و میان‌بند: تنگ شدن در گره‌ها و حلقهٔ کوچک کنار هر گره */
      var uu = (s / (size * 2.8)) % 1, dn = Math.min(uu, 1 - uu);
      return Math.max(0.12, 0.62 - 0.36 * Math.exp(-Math.pow(dn / 0.055, 2)) + 0.1 * Math.exp(-Math.pow((dn - 0.09) / 0.04, 2)));
    }
    if (kind === 'needle') return 0.04 + 0.32 * Math.pow(Math.sin(Math.PI * t), 0.8); /* باریک و بلند، دو سر تیز */
    if (kind === 'river') { /* مسیل پیچان که به‌سمت دلتا پهن می‌شود */
      w = (0.5 + 0.3 * Math.sin(2 * Math.PI * s / (size * 5.5) + ph) + 0.15 * Math.sin(2 * Math.PI * s / (size * 2.3) + 2 * ph)) * (0.45 + 0.75 * t);
      return Math.min(1.1, Math.max(0.1, w));
    }
    if (kind === 'shell') return 0.04 + 0.96 * (Math.exp(2.6 * t) - 1) / (Math.exp(2.6) - 1); /* رشد نمایی مارپیچ حلزونی */
    e = 0.3 + 0.7 * Math.min(1, Math.min(s, Lr - s) / (size * 1.2)); /* wave */
    return Math.max(0.1, (0.65 + 0.35 * Math.sin(2 * Math.PI * s / (size * 3.2) + ph)) * e);
  }

  /* ---------- ۳.۰.۵: ابزارهای مشترک قلم‌ها ----------
     noise1: نوفهٔ قطعی (بدون Math.random) برای زبری لبه؛ roughenPath: لرزش جانبی مسیر؛
     simplify: ساده‌سازی نقاط و تبدیل به منحنی درجه‌دو با خطای محدود؛ stampContours: قلم مهر؛
     CUSTOM/profileW: قلم‌های شخصی با پروفیل ضخامت؛ previewPath: نمونهٔ کوچک هر قلم برای دکمه. */
  function noise1(s, size, ph) {
    return 0.5 * Math.sin(s / (size * 0.5) + ph) + 0.35 * Math.sin(s / (size * 0.2) + 2.3 * ph + 1) + 0.15 * Math.sin(s / (size * 0.11) + 4.1 * ph + 2);
  }
  var ROUGH0 = { twig: 0.3, root: 0.2, reed: 0.25 }; /* زبری پیش‌فرض (۰..۱) */
  function phaseOf(p) { return (p.x * 0.013 + p.y * 0.017) % 6.2832; }
  function roughenPath(rs, size, rough) {
    var n = rs.length; if (n < 3 || !(rough > 0)) return rs;
    var ph = phaseOf(rs[0]) + 1.7, cum = [0], i;
    for (i = 1; i < n; i++) cum.push(cum[i - 1] + dist(rs[i], rs[i - 1]));
    var Lr = cum[n - 1], amp = size * 0.08 * rough;
    return rs.map(function (p, i) {
      var a = rs[Math.max(0, i - 1)], b = rs[Math.min(n - 1, i + 1)], dx = b.x - a.x, dy = b.y - a.y, l = Math.hypot(dx, dy) || 1;
      var e = Math.min(1, cum[i] / (size * 0.6), (Lr - cum[i]) / (size * 0.6)), off = amp * noise1(cum[i], size, ph) * e; /* سر و ته ثابت می‌ماند */
      return { x: p.x - dy / l * off, y: p.y + dx / l * off, w: p.w };
    });
  }

  /* --- ساده‌سازی: فقط کانتورهای «همه روی‌منحنی» (چندضلعی‌های جاروب نوک) --- */
  function allOn(c) { for (var i = 0; i < c.length; i++) if (!c[i].on) return false; return true; }
  function lineDist(p, a, b) { var dx = b.x - a.x, dy = b.y - a.y, l2 = dx * dx + dy * dy; if (l2 < 1e-9) return dist(p, a); return Math.abs((p.x - a.x) * dy - (p.y - a.y) * dx) / Math.sqrt(l2); }
  function fitRun(pts, a, b, tol, curve, out) { /* از pts[a] تا pts[b) را می‌سازد؛ نقطهٔ b را فراخوان بعدی می‌نویسد */
    var A = pts[a], B = pts[b], i, worst = -1, wd = 0;
    for (i = a + 1; i < b; i++) { var d = lineDist(pts[i], A, B); if (d > wd) { wd = d; worst = i; } }
    if (wd <= tol || b - a < 2) { out.push(P(A.x, A.y, true)); return; }
    if (curve && b - a >= 3) { /* یک بزیهٔ درجه‌دو؛ نقطهٔ کنترل با کمترین مربعات روی پارامتر طول‌کمان */
      var cum = [0]; for (i = a + 1; i <= b; i++) cum.push(cum[cum.length - 1] + dist(pts[i], pts[i - 1]));
      var Lc = cum[cum.length - 1];
      if (Lc > 1e-6) {
        var nx = 0, ny = 0, dd = 0, t, u, w;
        for (i = a + 1; i < b; i++) { t = cum[i - a] / Lc; u = 1 - t; w = 2 * t * u; nx += w * (pts[i].x - u * u * A.x - t * t * B.x); ny += w * (pts[i].y - u * u * A.y - t * t * B.y); dd += w * w; }
        if (dd > 1e-9) {
          var C = { x: nx / dd, y: ny / dd }, me = 0, mi = -1;
          for (i = a + 1; i < b; i++) { t = cum[i - a] / Lc; u = 1 - t; var e = Math.hypot(pts[i].x - (u * u * A.x + 2 * t * u * C.x + t * t * B.x), pts[i].y - (u * u * A.y + 2 * t * u * C.y + t * t * B.y)); if (e > me) { me = e; mi = i; } }
          if (me <= tol) { out.push(P(A.x, A.y, true)); out.push(P(C.x, C.y, false)); return; }
          if (mi > a && mi < b) worst = mi;
        }
      }
    }
    fitRun(pts, a, worst, tol, curve, out); fitRun(pts, worst, b, tol, curve, out);
  }
  function simplifyContour(c, tol, curve) {
    var n = c.length; if (n < 8 || !allOn(c)) return c;
    var sp = Math.max(tol * 1.2, 1.5), dn = [], a0, l0, m0, z, w; /* نقطه‌چینی لبه‌های بلند تا برازش بین رأس‌ها قوس نزند */
    for (z = 0; z < n; z++) { a0 = c[z]; w = c[(z + 1) % n]; dn.push(a0); l0 = dist(a0, w); m0 = Math.floor(l0 / sp); for (var y = 1; y < m0; y++) dn.push({ x: a0.x + (w.x - a0.x) * y / m0, y: a0.y + (w.y - a0.y) * y / m0, on: true }); }
    c = dn; n = c.length;
    var cum = [0], i, j, k, q;
    for (i = 1; i <= n; i++) cum.push(cum[i - 1] + dist(c[i % n], c[i - 1]));
    var per = cum[n], R = Math.max(6, tol * 4), ang = [];
    for (i = 0; i < n; i++) { /* زاویهٔ چرخش در پنجرهٔ R (برای یافتن گوشه‌های واقعی) */
      var d = 0; j = i; while (d < R && j - i < n / 2) { d += dist(c[(j + 1) % n], c[j % n]); j++; }
      d = 0; k = i; while (d < R && i - k < n / 2) { d += dist(c[((k - 1) % n + n) % n], c[((k % n) + n) % n]); k--; }
      var f = c[j % n], bk = c[((k % n) + n) % n], v1x = c[i].x - bk.x, v1y = c[i].y - bk.y, v2x = f.x - c[i].x, v2y = f.y - c[i].y, l1 = Math.hypot(v1x, v1y), l2 = Math.hypot(v2x, v2y);
      ang.push(l1 < 1e-6 || l2 < 1e-6 ? 0 : Math.acos(clamp((v1x * v2x + v1y * v2y) / (l1 * l2), -1, 1)));
    }
    var order = []; for (i = 0; i < n; i++) if (ang[i] > 0.87) order.push(i);
    order.sort(function (a, b) { return ang[b] - ang[a]; });
    var corners = [];
    order.forEach(function (ix) {
      for (var z = 0; z < corners.length; z++) { var dd = Math.abs(cum[ix] - cum[corners[z]]); if (Math.min(dd, per - dd) < R) return; }
      corners.push(ix);
    });
    function far(ix) { var bi = 0, bd = -1; for (var z = 0; z < n; z++) { var dz = dist(c[z], c[ix]); if (dz > bd) { bd = dz; bi = z; } } return bi; }
    if (corners.length === 0) { corners = [0, far(0)]; } else if (corners.length === 1) corners.push(far(corners[0]));
    corners.sort(function (a, b) { return a - b; });
    var out = [];
    for (q = 0; q < corners.length; q++) {
      var s0 = corners[q], e0 = corners[(q + 1) % corners.length], run = [c[s0]], ix = s0;
      while (ix !== e0) { ix = (ix + 1) % n; run.push(c[ix]); }
      fitRun(run, 0, run.length - 1, tol, curve, out);
    }
    if (out.length < 3) return c;
    return out.map(function (p) { return { x: Math.round(p.x), y: Math.round(p.y), on: p.on }; });
  }
  function flattenContour(c) { /* کانتور TrueType (روی/خارج منحنی) → چندضلعی متراکم همه‌روی‌منحنی */
    var n = c.length, s = -1, i, out = [], cur, seq = [];
    for (i = 0; i < n; i++) if (c[i].on) { s = i; break; }
    if (s < 0) { c = [{ x: (c[n - 1].x + c[0].x) / 2, y: (c[n - 1].y + c[0].y) / 2, on: true }].concat(c); n = c.length; s = 0; }
    for (i = 0; i <= n; i++) seq.push(c[(s + i) % n]);
    cur = seq[0]; out.push({ x: cur.x, y: cur.y, on: true });
    for (i = 1; i < seq.length; i++) {
      var p = seq[i];
      if (p.on) { out.push({ x: p.x, y: p.y, on: true }); cur = p; }
      else {
        var nx = seq[i + 1], e = nx.on ? nx : { x: (p.x + nx.x) / 2, y: (p.y + nx.y) / 2 };
        for (var k = 1; k <= 6; k++) { var t = k / 6, u = 1 - t; out.push({ x: u * u * cur.x + 2 * t * u * p.x + t * t * e.x, y: u * u * cur.y + 2 * t * u * p.y + t * t * e.y, on: true }); }
        cur = e; if (nx.on) i++;
      }
    }
    out.pop(); /* نقطهٔ بستن تکراری است */
    return out;
  }
  function simplify(cs, o) {
    o = o || {}; var tol = o.tol == null ? 1 : o.tol; if (!(tol > 0)) return cs;
    var out = cs.map(function (c) {
      if (allOn(c)) { var r = simplifyContour(c, tol, o.curve !== false); return r.length >= 3 ? r : c; }
      if (c.length < 12 || o.curve === false) return c; /* منحنی‌های کوچک (برگ/نقطهٔ مهر) دست‌نخورده می‌مانند */
      var f = simplifyContour(flattenContour(c), tol, true); return (f.length >= 3 && f.length < c.length * 0.8) ? f : c;
    });
    if (cs.body) out.body = cs.body;
    return out;
  }

  /* --- قلم مهر: موتیف‌ها روی مسیر چیده می‌شوند --- */
  var STAMP_MOTIFS = [['leaf', '🍃', 'برگ', 'Leaf'], ['petal', '🌸', 'گلبرگ', 'Petal'], ['thorn', '🌵', 'خار', 'Thorn'], ['seed', '🫘', 'دانه', 'Seed'], ['dot', '⚫', 'نقطه', 'Dot'], ['diamond', '◆', 'لوزی', 'Diamond']];
  var CENTERED = { dot: 1, diamond: 1 };
  function motifPoly(m, L) { /* مختصات محلی: پایه در (0,0)، نوک در (L,0) */
    if (m === 'leaf') return [P(0, 0, 1), P(L * 0.5, L * 0.5, 0), P(L, 0, 1), P(L * 0.5, -L * 0.5, 0)];
    if (m === 'petal') return [P(0, 0, 1), P(L * 0.45, L * 0.85, 0), P(L, 0, 1), P(L * 0.45, -L * 0.85, 0)];
    if (m === 'thorn') { var h = L * 0.22; return [P(0, -h, 1), P(L * 0.55, -h * 0.2, 0), P(L, 0, 1), P(L * 0.55, h * 0.2, 0), P(0, h, 1)]; }
    if (m === 'seed') return ellipse(L / 2, 0, L / 2, L * 0.28);
    if (m === 'dot') return ellipse(L / 2, 0, L / 2, L / 2);
    return [P(0, 0, 1), P(L / 2, L * 0.3, 1), P(L, 0, 1), P(L / 2, -L * 0.3, 1)];
  }
  function stampContours(rs, tg, cum, size, o) {
    var st = o.stamp || {}, motif = st.motif || 'leaf', gap = (st.gap == null ? 110 : st.gap) / 100, sc = (st.scale == null ? 100 : st.scale) / 100,
      rot = (st.rot == null ? 40 : st.rot) * Math.PI / 180, jit = (st.jit == null ? 12 : st.jit) / 100, alt = st.alt !== false, stem = st.stem !== false;
    var n = rs.length, Lr = cum[n - 1], Lm = size * sc, step = Math.max(size * 0.25, size * gap), stemH = Math.max(1, size * 0.06), out = [], k, ph = phaseOf(rs[0]);
    function at(s) {
      var j = 1; while (j < n - 1 && cum[j] < s) j++;
      var s0 = cum[j - 1], sg = (cum[j] - s0) || 1, t = clamp((s - s0) / sg, 0, 1), a = rs[j - 1], b = rs[j];
      var tx = tg[j - 1].x + (tg[j].x - tg[j - 1].x) * t, ty = tg[j - 1].y + (tg[j].y - tg[j - 1].y) * t, l = Math.hypot(tx, ty) || 1;
      return { x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t, tx: tx / l, ty: ty / l };
    }
    function hash(k, m) { var v = Math.sin(k * 78.233 + m * 12.9898 + ph) * 43758.5453; return v - Math.floor(v) - 0.5; }
    if (stem && Lr > 1) out.push(rnd(orient(ribbonContour(rs, tg, rs.map(function () { return stemH; }), 1.08), true)));
    for (k = 0; k * step <= Lr + 1e-6 && k < 400; k++) {
      var q = at(Math.min(k * step, Lr)), centered = !!CENTERED[motif], side = alt ? (k % 2 ? -1 : 1) : 1;
      var L2 = Math.max(2, Lm * (1 + jit * 2 * hash(k, 1))), th = Math.atan2(q.ty, q.tx) + (centered ? 0 : side * (rot + jit * 0.6 * hash(k, 2)));
      var base = (stem && !centered) ? stemH * 0.6 * side : 0, ox = q.x - q.ty * base, oy = q.y + q.tx * base, ca = Math.cos(th), sa = Math.sin(th), sh = centered ? -L2 / 2 : 0;
      out.push(rnd(orient(motifPoly(motif, L2).map(function (p) { var lx = p.x + sh, ly = p.y; return P(ox + lx * ca - ly * sa, oy + lx * sa + ly * ca, p.on); }), true)));
    }
    return out;
  }
  function stampTap(x, y, o, size) {
    var o2 = { stamp: {} }, s = o.stamp || {}; for (var k in s) o2.stamp[k] = s[k]; o2.stamp.stem = false;
    return stampContours([{ x: x, y: y, w: 1 }, { x: x + 1, y: y, w: 1 }], [{ x: 1, y: 0 }, { x: 1, y: 0 }], [0, 1], size, o2);
  }

  /* --- قلم شخصی: پروفیل ضخامت [[t,w],…] با درون‌یابی هرمیت --- */
  var CUSTOM = {};
  function profileW(pts, t) {
    var n = pts.length; if (!n) return 1; if (t <= pts[0][0]) return pts[0][1]; if (t >= pts[n - 1][0]) return pts[n - 1][1];
    var i = 1; while (i < n - 1 && pts[i][0] < t) i++;
    function slope(j) { var a = Math.max(0, j - 1), b = Math.min(n - 1, j + 1); return (pts[b][1] - pts[a][1]) / ((pts[b][0] - pts[a][0]) || 1e-6); }
    var a0 = pts[i - 1], b0 = pts[i], h = (b0[0] - a0[0]) || 1e-6, u = (t - a0[0]) / h, u2 = u * u, u3 = u2 * u, m0 = slope(i - 1) * h, m1 = slope(i) * h;
    var v = (2 * u3 - 3 * u2 + 1) * a0[1] + (u3 - 2 * u2 + u) * m0 + (-2 * u3 + 3 * u2) * b0[1] + (u3 - u2) * m1;
    return clamp(v, 0.03, 1.2);
  }
  var PRESETS = {
    leaf: function (t) { return Math.max(0.07, Math.pow(Math.sin(Math.PI * Math.pow(t, 0.65)), 0.9)); },
    blade: function (t) { return 0.06 + 0.94 * Math.pow(1 - t, 0.8); },
    root: function (t) { return 0.08 + 0.92 * Math.exp(-3.2 * t); },
    swell: function (t) { return 0.1 + 0.9 * Math.sin(Math.PI * t); },
    taper: function (t) { return 0.1 + 0.9 * t; },
    flare: function (t) { return 0.38 + 0.62 * Math.pow(Math.abs(2 * t - 1), 1.5); },
    petal: function (t) { return Math.max(0.08, Math.pow(Math.sin(Math.PI * Math.pow(t, 0.8)), 0.55)); },
    thorn: function (t) { return 0.04 + 0.96 * Math.pow(1 - t, 1.7); },
    needle: function (t) { return 0.04 + 0.32 * Math.pow(Math.sin(Math.PI * t), 0.8); },
    shell: function (t) { return 0.04 + 0.96 * (Math.exp(2.6 * t) - 1) / (Math.exp(2.6) - 1); }
  };
  function presetProfile(name) { var f = PRESETS[name] || PRESETS.leaf, out = []; for (var i = 0; i <= 8; i++) out.push([i / 8, Math.round(f(i / 8) * 100) / 100]); return out; }
  function setCustom(id, def) { PV_CACHE = {}; CUSTOM[id] = { fa: def.fa, en: def.en || def.fa, pts: def.pts }; RIBBON_PENS[id] = { fa: def.fa, en: def.en || def.fa }; }
  function removeCustom(id) { delete CUSTOM[id]; delete RIBBON_PENS[id]; }
  function customList() { return Object.keys(CUSTOM).filter(function (k) { return k.indexOf('cp_') === 0; }).map(function (k) { return { id: k, fa: CUSTOM[k].fa, en: CUSTOM[k].en, pts: CUSTOM[k].pts }; }); }
  function isPen(t) { return !!(NIBS[t] || RIBBON_PENS[t]); }

  /* --- نمونهٔ کوچک هر قلم (برای آیکن دکمه) --- */
  var PV_CACHE = {};
  function contoursToPath(cs) {
    var d = '', f = function (p) { return (Math.round(p.x * 10) / 10) + ',' + (Math.round(-p.y * 10) / 10); };
    cs.forEach(function (c) {
      var n = c.length; if (n < 3) return;
      var s = -1, i, seq = [], start;
      for (i = 0; i < n; i++) if (c[i].on) { s = i; break; }
      if (s >= 0) { start = c[s]; for (i = 1; i <= n; i++) seq.push(c[(s + i) % n]); }
      else { start = { x: (c[n - 1].x + c[0].x) / 2, y: (c[n - 1].y + c[0].y) / 2, on: true }; for (i = 0; i < n; i++) seq.push(c[i]); seq.push(start); }
      d += 'M' + f(start);
      for (i = 0; i < seq.length; i++) {
        var p = seq[i];
        if (p.on) d += 'L' + f(p);
        else { var nx = seq[i + 1]; if (nx.on) { d += 'Q' + f(p) + ' ' + f(nx); i++; } else d += 'Q' + f(p) + ' ' + f({ x: (p.x + nx.x) / 2, y: (p.y + nx.y) / 2 }); }
      }
      d += 'Z';
    });
    return d;
  }
  function previewPath(kind, o, nocache) {
    var key = kind + '|' + JSON.stringify(o || {}); if (!nocache && PV_CACHE[key]) return PV_CACHE[key];
    var pts = [], i, oo = { kind: kind, size: 56, smooth: 2 }, k;
    for (i = 0; i <= 26; i++) { var t = i / 26; pts.push({ x: t * 330, y: 36 * Math.sin(t * Math.PI * 1.6 - 0.4), p: 0.5, t: i * 12 }); }
    for (k in (o || {})) oo[k] = o[k];
    var cs; try { cs = stroke(pts, oo); } catch (e) { return null; }
    if (!cs || !cs.length) return null;
    var x0 = 1e18, y0 = 1e18, x1 = -1e18, y1 = -1e18;
    cs.forEach(function (c) { c.forEach(function (p) { if (p.x < x0) x0 = p.x; if (p.x > x1) x1 = p.x; if (-p.y < y0) y0 = -p.y; if (-p.y > y1) y1 = -p.y; }); });
    var r = { d: contoursToPath(cs), x: x0 - 4, y: y0 - 4, w: x1 - x0 + 8, h: y1 - y0 + 8 };
    if (!nocache) PV_CACHE[key] = r; return r;
  }

  function dotShape(kind, x, y, h) { /* ضربهٔ کوتاه: دوسر/این‌لاین حلقه می‌دهد، بقیه دایرهٔ توپر */
    var out = [rnd(orient(ellipse(x, y, h, h), true))];
    if (kind === 'hollow' || kind === 'inline') { var hi = Math.max(1, h * (kind === 'inline' ? 0.2 : 0.5)); out.push(rnd(orient(ellipse(x, y, hi, hi), false))); }
    return out;
  }
  /* pts: [{x,y,p?,t?}] با مختصات فونت. o: { kind:'pencil'|'brush'|'calli'|'lasso', size, smooth(0..5), angle(°) } */
  function stroke(raw, o) {
    o = o || {};
    var kind = o.kind || 'pencil', size = Math.max(2, o.size || 60), sm = clamp(o.smooth == null ? 2 : o.smooth, 0, 6);
    if (!raw || !raw.length) return [];
    /* عرض هر نقطه: فشار قلم یا سرعت (برای قلم‌مو) */
    var pts = raw.map(function (p, i) {
      var w = 1;
      if (kind === 'brush') {
        if (p.p != null && p.p > 0 && p.p !== 0.5) w = clamp(0.2 + p.p * 0.95, 0.2, 1.15);
        else if (i > 0 && p.t != null && raw[i - 1].t != null) {
          var dt = Math.max(1, p.t - raw[i - 1].t), v = dist(p, raw[i - 1]) / dt;
          w = clamp(1.15 - 0.5 * v / (size * 0.02), 0.35, 1.15);
        } else w = 0.8;
      }
      return { x: p.x, y: p.y, w: w };
    });
    var closed = kind === 'lasso';
    pts = cleanPts(pts, Math.max(1, size * 0.08));
    var cx = pts[0].x, cy = pts[0].y;
    function nibDot(px, py) { var nb = NIBS[kind], Ln = size * nb.sz, poly = nibPoly(Ln, Math.max(1, Ln * (o.ratio == null ? nb.r : o.ratio)), o.angle == null ? nb.a : o.angle, nb.shape); return [rnd(orient(hull(poly.map(function (q) { return { x: px + q.x, y: py + q.y }; })).map(function (p) { return P(p.x, p.y, true); }), true))]; }
    if (!closed && pts.length < 2) {
      if (kind === 'stamp') return stampTap(cx, cy, o, size);
      if (NIBS[kind]) return nibDot(cx, cy);
      var h0 = size / 2 * (pts[0].w || 1); return dotShape(kind, cx, cy, h0);
    }
    pts = smoothPts(pts, Math.round(sm * 1.5), closed);
    var L = pathLen(pts) + (closed ? dist(pts[pts.length - 1], pts[0]) : 0);
    /* ۳.۰.۳: اگر انتهای خط نزدیک ابتدای همان خط رها شد، حلقه بسته می‌شود (بدون درز و بریدگی) */
    var loop = !closed && pts.length >= 4 && L > size * 3.5 && dist(pts[0], pts[pts.length - 1]) < size * 0.9;
    if (loop) { pts.push({ x: pts[0].x, y: pts[0].y, w: pts[0].w }); L = pathLen(pts); }
    if (closed) {
      if (pts.length < 3 || L < size) return [];
      var step = Math.max(size * 0.35, L / 60);
      var rp = resample(pts, step, true);
      if (rp.length < 3) return [];
      return [rnd(orient(rp.map(function (p) { return P(p.x, p.y, false); }), true))];
    }
    if (L < size * 0.4) { var mid = pts[Math.floor(pts.length / 2)]; if (kind === 'stamp') return stampTap(mid.x, mid.y, o, size); if (NIBS[kind]) return nibDot(mid.x, mid.y); var hh = size / 2; return dotShape(kind, mid.x, mid.y, hh); }
    var rs = FINE[kind] ? resample(pts, Math.max(size * 0.06, L / 400), false) : (NIBS[kind] || kind === 'stamp') ? resample(pts, Math.max(size * 0.15, L / 140), false) : resample(pts, Math.max(size * 0.4, L / 60), false), n = rs.length;
    if (n < 2) return [];
    var rough = o.rough != null ? clamp(o.rough, 0, 1) : (ROUGH0[kind] || 0); /* ۳.۰.۵: زبری لبه */
    if (rough > 0 && kind !== 'stamp') rs = roughenPath(rs, size, rough);
    /* مماس‌ها */
    var tg = rs.map(function (p, i) {
      var a = rs[Math.max(0, i - 1)], b = rs[Math.min(n - 1, i + 1)], dx = b.x - a.x, dy = b.y - a.y, l = Math.hypot(dx, dy) || 1; return { x: dx / l, y: dy / l };
    });
    if (loop) { var ax = tg[0].x + tg[n - 1].x, ay = tg[0].y + tg[n - 1].y, al = Math.hypot(ax, ay) || 1; tg[0] = tg[n - 1] = { x: ax / al, y: ay / al }; } /* مماس یکسان در درز حلقه */
    var cum = [0]; for (var i = 1; i < n; i++) cum.push(cum[i - 1] + dist(rs[i], rs[i - 1]));
    var Lr = cum[n - 1];
    if (kind === 'stamp') return stampContours(rs, tg, cum, size, o);
    /* قلم‌های نوک‌پهن: جاروب نوک (بدون وارونگی و بدون حذف طرح) */
    if (NIBS[kind]) {
      var nb = NIBS[kind], ang = o.angle == null ? nb.a : o.angle, ratio = o.ratio == null ? nb.r : o.ratio, Lnib = size * nb.sz;
      var poly = nibPoly(Lnib, Math.max(1, Lnib * ratio), ang, nb.shape), hulls = sweepNib(rs, poly);
      return hulls.map(function (h) { return rnd(orient(h.map(function (p) { return P(p.x, p.y, true); }), true)); });
    }
    function sm01(a, b, t) { return a + (b - a) * t; }
    /* نیم‌عرض هر نقطه برای قلم‌های نواری */
    var hw = rs.map(function (p, i) {
      var w = p.w;
      if (kind === 'brush') { var e = Math.min(cum[i], Lr - cum[i]); w *= 0.3 + 0.7 * Math.min(1, e / (size * 1.5)); }
      else if (kind === 'pointed') {
        var down = Math.max(0, -tg[i].y); w = 0.1 + 0.9 * Math.pow(down, 1.3);
        if (raw[0].p != null && raw[0].p > 0 && raw[0].p !== 0.5) w = Math.max(w, 0.1 + 0.9 * clamp(raw[Math.min(raw.length - 1, Math.round(i / (n - 1) * (raw.length - 1)))].p || 0.5, 0, 1));
        var e2 = Math.min(cum[i], Lr - cum[i]); w *= 0.2 + 0.8 * Math.min(1, e2 / (size * 1.2));
      } else if (kind === 'taper') w = 0.1 + 0.9 * (Lr > 0 ? cum[i] / Lr : 1);
      else if (kind === 'wedge') w = 1 - 0.92 * (Lr > 0 ? cum[i] / Lr : 0);
      else if (kind === 'swell') w = 0.1 + 0.9 * Math.sin(Math.PI * (Lr > 0 ? cum[i] / Lr : 0.5));
      else if (kind === 'flare') w = 0.38 + 0.62 * Math.pow(Math.abs(2 * (Lr > 0 ? cum[i] / Lr : 0.5) - 1), 1.5);
      else if (CUSTOM[kind]) w = profileW(CUSTOM[kind].pts, Lr > 0 ? cum[i] / Lr : 0.5);
      else if (NATURE[kind]) w = natureW(kind, i, cum, Lr, size, rs[0], p.w);
      return Math.max(1, size / 2 * w);
    });
    if (rough > 0) { var phw = phaseOf(rs[0]) + 0.6; hw = hw.map(function (h, i) { return Math.max(1, h * (1 + 0.3 * rough * noise1(cum[i], size, phw))); }); }
    if (NATURE[kind] && NATURE[kind].soft) for (var it2 = 0; it2 < NATURE[kind].soft; it2++) hw = hw.map(function (h, i) { return (hw[Math.max(0, i - 1)] + 2 * h + hw[Math.min(n - 1, i + 1)]) / 4; });
    if (kind === 'pointed') for (var it = 0; it < 3; it++) hw = hw.map(function (h, i) { return (hw[Math.max(0, i - 1)] + 2 * h + hw[Math.min(n - 1, i + 1)]) / 4; });
    var c = ribbonContour(rs, tg, hw, 1.08);
    if (kind === 'hollow' || kind === 'inline') {
      var hi = hw.map(function (h) { return Math.max(1, h * (kind === 'inline' ? 0.2 : 0.5)); }), inner = ribbonContour(rs, tg, hi, 1.08);
      var ring = [rnd(orient(c, true)), rnd(orient(inner, false))];
      var L2 = null;
      if (o.overUnder !== false) { /* عبور از روی/زیر: بخش زیرین بریده می‌شود و فاصلهٔ دیداری می‌ماند */
        try {
          var gap = o.gap != null ? o.gap : Math.round(size * 0.14); L2 = hollowLayers(rs, tg, hw, hi, gap, cum, size, 1.08);
          if (L2.ring) ring = L2.ring; ring.body = L2.body;
        } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('shapes.js', e); }
      }
      /* ۳.۱.۰: حلقهٔ بسته (بدون عبور از روی خود) سر و ته ندارد؛ دو لبهٔ بستهٔ بدون کلاهک، تا در درز دایرهٔ اضافه نماند */
      if (loop && !(L2 && L2.ring)) {
        var closedRing = [], area = function (q) { for (var s = 0, k = 0; k < q.length; k++) { var u = q[k], v = q[(k + 1) % q.length]; s += u.x * v.y - v.x * u.y; } return Math.abs(s); };
        [1, -1].forEach(function (sg) {
          var edge = function (h) { return rs.slice(0, n - 1).map(function (p, i) { return P(p.x - sg * tg[i].y * h[i], p.y + sg * tg[i].x * h[i], false); }); };
          var a = edge(hw), b = edge(hi); if (area(a) < area(b)) { var t = a; a = b; b = t; }
          closedRing.push(rnd(orient(a, true)), rnd(orient(b, false)));
        });
        if (L2) closedRing.body = L2.body;
        return closedRing;
      }
      return ring;
    }
    return [rnd(orient(c, true))];
  }

  FS.shapes = { simplify: simplify, ROUGH0: ROUGH0, STAMP_MOTIFS: STAMP_MOTIFS, CUSTOM: CUSTOM, profileW: profileW, presetProfile: presetProfile, setCustom: setCustom, removeCustom: removeCustom, customList: customList, isPen: isPen, previewPath: previewPath, contoursToPath: contoursToPath, hollowLayers: hollowLayers, NIBS: NIBS, RIBBON_PENS: RIBBON_PENS, nibPoly: nibPoly, sweepNib: sweepNib, build: build, stroke: stroke, capsule: capsule, ellipse: ellipse, TYPES: TYPES, area: area };
  if (typeof module !== 'undefined') module.exports = FS;
})(typeof window !== 'undefined' ? window : globalThis);
