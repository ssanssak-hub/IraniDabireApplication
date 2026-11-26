import sys, os, io, zipfile, json, hashlib
from fontTools.ttLib import TTFont
from fontTools.ttLib.sfnt import readTTCHeader

root = sys.argv[1]
ORIG = sys.argv[2] if len(sys.argv) > 2 else '/home/claude/work/test/irani_dAbirI.ttf'
ok = True
def check(name, cond, detail=''):
    global ok
    print(('  PASS ' if cond else '  FAIL ') + name + (f'  — {detail}' if detail else ''))
    ok = ok and bool(cond)

def full_load(data, label):
    f = TTFont(io.BytesIO(data), lazy=False)
    for t in f.keys():
        if t != 'GlyphOrder':
            f[t]  # force decompile
    return f

saved = os.path.join(root, 'saved'); big = os.path.join(root, 'big')
print('== new font exports (', saved, ')')
ttf = full_load(open(os.path.join(saved, 'font.ttf'), 'rb').read(), 'ttf')
cm = ttf.getBestCmap()
check('TTF opens & all tables decompile', True, f"{len(ttf.getGlyphOrder())} glyphs, tables={sorted(k for k in ttf.keys() if k!='GlyphOrder')}")
check('required tables present', all(t in ttf for t in ['head','hhea','maxp','OS/2','hmtx','cmap','loca','glyf','name','post']))
check('maxp.numGlyphs == glyph order', ttf['maxp'].numGlyphs == len(ttf.getGlyphOrder()))
check('hmtx has one metric per glyph', len(ttf['hmtx'].metrics) == len(ttf.getGlyphOrder()))
check('cmap maps Arabic BEH U+0628 + Latin A', 0x628 in cm and 0x41 in cm)
g = ttf['glyf'][cm[0x628]]
check('drawn outline survived (U+0628 has contours)', g.numberOfContours > 0, f"contours={g.numberOfContours}, yMax={g.yMax}")
check('family name set', bool(ttf['name'].getDebugName(1)), repr(ttf['name'].getDebugName(1)))
check('head magic + upm', ttf['head'].magicNumber == 0x5F0F3CF5 and ttf['head'].unitsPerEm == 2048)

w = full_load(open(os.path.join(saved, 'font.woff'), 'rb').read(), 'woff')
check('WOFF decodes & equals TTF glyph set', w.getGlyphOrder() == ttf.getGlyphOrder() and w.flavor == 'woff')
z = zipfile.ZipFile(os.path.join(saved, 'font-webfont.zip')); names = z.namelist()
check('web package zip is valid & has css/ttf/woff', z.testzip() is None and any(n.endswith('.css') for n in names) and any(n.endswith('.ttf') for n in names), f"{len(names)} files")
z = zipfile.ZipFile(os.path.join(saved, 'font-android.zip')); n2 = z.namelist()
check('android package has res/font/*.ttf + xml', z.testzip() is None and any('res/font' in n for n in n2), ', '.join(n2[:4]))
inst = os.path.join(root, 'installed')
if os.path.isdir(inst):
    f0 = os.listdir(inst)
    check('installed-to-app font is a valid TTF', len(f0)==1 and full_load(open(os.path.join(inst, f0[0]), 'rb').read(), 'inst') is not None, str(f0))

print('== real 11k-glyph font round trip (', big, ')')
orig = TTFont(ORIG, lazy=False)
newp = os.path.join(big, os.listdir(big)[0])
new = full_load(open(newp, 'rb').read(), 'big')
oc, nc = orig.getBestCmap(), new.getBestCmap()
check('glyph count preserved', len(orig.getGlyphOrder()) == len(new.getGlyphOrder()), f"{len(orig.getGlyphOrder())} -> {len(new.getGlyphOrder())}")
check('cmap identical', oc == nc, f"{len(oc)} codepoints")
from fontTools.pens.boundsPen import BoundsPen
def bounds(f, gn):
    bp = BoundsPen(f.getGlyphSet()); f.getGlyphSet()[gn].draw(bp); return bp.bounds
comp = sum(1 for g in orig.getGlyphOrder() if orig['glyf'][g].numberOfContours < 0)
bad = []
for gn in orig.getGlyphOrder():
    a, b = bounds(orig, gn), bounds(new, gn)
    if (a is None) != (b is None) or (a and max(abs(x-y) for x, y in zip(a, b)) > 1.5): bad.append(gn)
check('true outline bounds equal (tolerance 1.5 units of 2048) for every glyph', not bad, f"{len(go:=orig.getGlyphOrder())-len(bad)}/{len(go)} equal; {comp} composites flattened to simple outlines by design; diffs={bad[:3]}")
check('advance widths identical', all(orig['hmtx'].metrics[g] == new['hmtx'].metrics[g] for g in orig.getGlyphOrder()))
check('upm / ascender / descender preserved', (orig['head'].unitsPerEm, orig['hhea'].ascent, orig['hhea'].descent) == (new['head'].unitsPerEm, new['hhea'].ascent, new['hhea'].descent))
print('  tables orig:', sorted(k for k in orig.keys() if k!='GlyphOrder'))
print('  tables new :', sorted(k for k in new.keys() if k!='GlyphOrder'))
check('GSUB/GPOS/GDEF layout tables preserved', all(t in new for t in ['GSUB','GPOS','GDEF']))
print('\nOVERALL:', 'ALL PASS' if ok else 'SOME FAILED')
