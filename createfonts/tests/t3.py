# شکل‌دهی استودیو در برابر رندر خود Chromium (HarfBuzz): عرض و پیکسل
# اجرا: python3 t3.py <font> '<JSON list of strings>'
import json, sys
from _browser import studio, b64

font, texts = sys.argv[1], json.loads(sys.argv[2])
JS = r"""async ([b, texts]) => {
  const face = new FontFace('REF', Uint8Array.from(atob(b), c => c.charCodeAt(0)).buffer);
  await face.load(); document.fonts.add(face);
  const F = StudioDebug.S.font, upm = F.upm, px = 96, k = px / upm, H = 260, PAD = 60;
  const canvas = w => { const c = document.createElement('canvas'); c.width = w; c.height = H; return c.getContext('2d', {willReadFrequently: true}); };
  return texts.map(t => {
    const res = StudioDebug.FS.shape.run(F, t), m = canvas(10);
    m.font = px + 'px REF'; m.direction = res.rtl ? 'rtl' : 'ltr';
    const ref = m.measureText(t).width, W = Math.ceil(Math.max(ref, res.width * k)) + PAD * 2;
    const a = canvas(W), s = canvas(W), base = 170;
    a.font = px + 'px REF'; a.direction = res.rtl ? 'rtl' : 'ltr'; a.textAlign = 'left'; a.fillText(t, PAD, base);
    const path = new Path2D();
    for (const g of res.glyphs) {
      if (g.hidden) continue;
      for (const c0 of StudioDebug.FS.shape.outline(F, g.gi)) {
        const c = StudioDebug.FS.geom.normalized(c0); if (!c) continue;
        const X = p => PAD + (g.x + p.x) * k, Y = p => base - (g.y + p.y) * k, n = c.length;
        path.moveTo(X(c[0]), Y(c[0]));
        for (let i = 1; i <= n;) {
          const p = c[i % n];
          if (p.on) { path.lineTo(X(p), Y(p)); i++; }
          else { const q = c[(i + 1) % n]; path.quadraticCurveTo(X(p), Y(p), X(q), Y(q)); i += 2; }
        }
        path.closePath();
      }
    }
    s.fill(path, 'nonzero');
    const A = a.getImageData(0, 0, W, H).data, B = s.getImageData(0, 0, W, H).data;
    let ink = 0, diff = 0;
    for (let i = 3; i < A.length; i += 4) { const x = A[i] > 127, y = B[i] > 127; if (x || y) ink++; if (x !== y) diff++; }
    return {t, ref, got: res.width * k, ink, diff: ink ? diff / ink : 1, miss: res.glyphs.some(g => g.miss)};
  });
}"""
bad = 0
with studio(font) as (page, errors):
    for r in page.evaluate(JS, [b64(font), texts]):
        # تا ۸٪ اختلاف برای لبه‌های ضدلرزش و hinting
        ok = not r['miss'] and r['ink'] > 0 and abs(r['ref'] - r['got']) <= 1 and r['diff'] <= 0.08
        bad += not ok
        print('%s %s width=%.1f/%.1f pixel-diff=%.1f%%' % ('OK' if ok else 'FAIL', r['t'], r['got'], r['ref'], r['diff'] * 100))
    for e in errors:
        print('FAIL', e)
sys.exit(1 if bad or errors else 0)
