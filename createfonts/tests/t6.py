# Glyph Pro: نتیجهٔ Boolean و چاقو با ماسک پیکسلی مقایسه می‌شود، به‌اضافهٔ هم‌ترازی و گوشه‌ها
import sys
from _browser import studio

JS = r"""() => {
  const P = StudioDebug.FS.gpro, out = [];
  const check = (name, ok, info) => out.push([!!ok, name, info || '']);
  const box = (x, y, w, h) => [{x, y, on: true}, {x, y: y + h, on: true}, {x: x + w, y: y + h, on: true}, {x: x + w, y, on: true}];
  const glyph = (...c) => ({name: 't', adv: 600, unicodes: [], contours: c});
  const mask = cs => {
    const cv = document.createElement('canvas'); cv.width = cv.height = 600;
    const x = cv.getContext('2d'), path = new Path2D();
    for (const c0 of cs) {
      const c = StudioDebug.FS.geom.normalized(c0), n = c.length; path.moveTo(c[0].x, c[0].y);
      for (let i = 1; i <= n;) { const p = c[i % n];
        if (p.on) { path.lineTo(p.x, p.y); i++; } else { const q = c[(i + 1) % n]; path.quadraticCurveTo(p.x, p.y, q.x, q.y); i += 2; } }
      path.closePath();
    }
    x.fill(path, 'nonzero');
    const d = x.getImageData(0, 0, 600, 600).data, m = [];
    for (let i = 3; i < d.length; i += 4) m.push(d[i] > 127);
    return m;
  };
  const differ = (a, b) => a.reduce((n, v, i) => n + (v !== b[i]), 0);
  const A = box(100, 100, 200, 200), B = box(200, 200, 200, 200), ma = mask([A]), mb = mask([B]);
  const ops = {union: (a, b) => a || b, subtract: (a, b) => a && !b, intersect: (a, b) => a && b, exclude: (a, b) => a !== b};
  for (const [op, f] of Object.entries(ops)) {
    const g = glyph(box(100, 100, 200, 200), box(200, 200, 200, 200)), r = P.booleanOp(g, [1], op);
    const d = r.ok ? differ(mask(g.contours), ma.map((v, i) => f(v, mb[i]))) : -1;
    check('boolean ' + op, r.ok && d >= 0 && d <= 400, r.ok ? d + ' px' : r.msg);
  }
  let g = glyph(box(100, 100, 200, 200)), r = P.knifeCut(g, {x: 200, y: 0}, {x: 200, y: 500});
  check('knife: two pieces', r.ok && g.contours.length === 2, r.msg || g.contours.length);
  check('knife: same ink', differ(mask(g.contours), ma) <= 400);
  g = glyph(box(100, 100, 200, 200));
  check('knife: miss is refused', !P.knifeCut(g, {x: 500, y: 0}, {x: 500, y: 500}).ok && g.contours.length === 1);
  const xs = i => Math.min(...g.contours[i].map(p => p.x));
  g = glyph(box(50, 0, 40, 40), box(120, 100, 40, 40), box(400, 200, 40, 40));
  P.alignContours(g, [0, 1, 2], 'l'); check('align left', xs(0) === 50 && xs(1) === 50 && xs(2) === 50);
  g = glyph(box(0, 0, 40, 40), box(50, 0, 40, 40), box(400, 0, 40, 40));
  P.alignContours(g, [0, 1, 2], 'dh'); check('distribute horizontally', xs(1) === 200, xs(1));
  g = glyph(box(0, 0, 100, 100)); P.centerInAdvance(g); check('center in advance', xs(0) === 250, xs(0));
  g = glyph(box(100, 100, 200, 200)); let n = P.roundCorners(g, null, 40, false);
  let area = mask(g.contours).filter(Boolean).length;
  check('round corners', n === 4 && area < 40000 && area > 38000, n + ' / ' + area);
  g = glyph(box(100, 100, 200, 200)); n = P.roundCorners(g, null, 40, true); area = mask(g.contours).filter(Boolean).length;
  check('chamfer corners', n === 4 && Math.abs(area - (40000 - 4 * 800)) <= 400, n + ' / ' + area);
  return out;
}"""
bad = 0
with studio() as (page, errors):
    for ok, name, info in page.evaluate(JS):
        bad += not ok
        print('OK' if ok else 'FAIL', name, info)
    for e in errors:
        print('FAIL', e)
sys.exit(1 if bad or errors else 0)
