// بارگذاری ماژول‌های بدون DOM به همان ترتیب web/index.html
const fs = require('fs'), path = require('path');
const WEB = process.env.FS_WEB || path.join(__dirname, '..', 'web');
const PURE = new Set('macnames sfnt cff export appscripts shapes editor cubic layout otl fsgeom subset varfont hint engines fea fea3 trace shaper rules unidata calt ufo cffw cff2 tools2 ttdebug colr1'.split(' '));
const html = fs.readFileSync(path.join(WEB, 'index.html'), 'utf8');
for (const [, f] of html.matchAll(/src="js\/([\w-]+)\.js"/g)) {
  if (!PURE.has(f)) continue;
  try { (0, eval)(fs.readFileSync(path.join(WEB, 'js', f + '.js'), 'utf8')); } catch (e) { if (f === 'shapes' || f === 'editor') throw e; }
}
module.exports = globalThis.FS;
