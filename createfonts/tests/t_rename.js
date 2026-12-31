// نام گلیف: برچسب‌ها، اعتبارسنجی و به‌روزشدن ارجاع‌های نام‌محور
const assert = require('assert');
const { load } = require('./load.js');
const FS = load(['unidata', 'uniman', 'glyphnames']), N = FS.names;
const g = (name, unicodes, parts) => ({ name, unicodes: unicodes || [], contours: [], comp: parts && { parts: parts.map(n => ({ n })) } });
const font = { glyphs: [g('.notdef'), g('beh', [0x628]), g('uni0628.init'), g('x', [], ['beh'])],
  colorDefs: { glyphs: { beh: [['x', 0]], x: [['beh', 1]] }, v1: { beh: { t: 'glyph', glyph: 'beh' }, x: { t: 'layers', layers: [{ t: 'colrglyph', glyph: 'beh' }] } } } };

assert.strictEqual(N.label(font.glyphs[1], 'code'), 'U+0628');
assert.strictEqual(N.label(font.glyphs[1], 'uni'), 'ARABIC LETTER BEH');
assert.strictEqual(N.label(font.glyphs[2], 'uni'), 'ARABIC LETTER BEH.init');
assert.strictEqual(N.label(font.glyphs[3], 'uni'), 'x');
assert.strictEqual(N.suggest(font.glyphs[2]), 'arabic_letter_beh.init');
assert.strictEqual(N.check(font, 1, 'beh2'), '');
assert.strictEqual(N.check(font, 1, 'x'), 'duplicate');
['', '1a', '.a', 'ب', 'a b', 'a'.repeat(64)].forEach(n => assert.strictEqual(N.check(font, 1, n), 'invalid', n));

N.renameRefs(font, 'beh', 'be');
assert.strictEqual(font.glyphs[3].comp.parts[0].n, 'be');
assert.deepStrictEqual(font.colorDefs.glyphs, { be: [['x', 0]], x: [['be', 1]] });
assert.strictEqual(font.colorDefs.v1.be.glyph, 'be');
assert.strictEqual(font.colorDefs.v1.x.layers[0].glyph, 'be');
console.log('OK names');
