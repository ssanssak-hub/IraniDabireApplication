/* E2E: runs a studio package inside a sandbox that mirrors the Android host
   (same origin, same CSP header, real host.js shim, bridge contract mock). */
const fs = require('fs'), path = require('path');
const { chromium } = require('playwright');

const args = process.argv.slice(2);
const opt = (k, d) => { const i = args.indexOf('--' + k); return i >= 0 ? args[i + 1] : d; };
const PKG = path.resolve(opt('pkg'));            // folder containing manifest.json + web/
const OUT = path.resolve(opt('out', './out'));
const LABEL = opt('label', 'run');
const BIG = path.resolve(opt('bigfont'));
const FEATURES = opt('features', '').split(',').filter(Boolean);
const ORIGIN = 'https://appassets.androidplatform.net';
const CSP = fs.readFileSync(opt('csp'), 'utf8');
const SHIM = fs.readFileSync(opt('shim'), 'utf8');
const MOCK = fs.readFileSync(path.join(__dirname, 'mock_bridge.js'), 'utf8');
fs.mkdirSync(OUT, { recursive: true });

const MIME = { html: 'text/html', js: 'text/javascript', css: 'text/css', json: 'application/json', svg: 'image/svg+xml', png: 'image/png', wasm: 'application/wasm' };
const results = [], pageErrors = [], consoleErrors = [], blocked = [];
let persist = { ws: {} };

async function step(name, fn) {
  const t0 = Date.now(), e0 = pageErrors.length;
  try {
    const note = await fn();
    const newErr = pageErrors.slice(e0);
    if (newErr.length) throw new Error('page error: ' + newErr[0]);
    results.push({ name, ok: true, note: note || '', ms: Date.now() - t0 });
  } catch (e) { results.push({ name, ok: false, note: String(e.message || e).split('\n')[0].slice(0, 220), ms: Date.now() - t0 }); }
}

async function newPage(browser, pre = {}, shimTail = '') {
  const ctx = await browser.newContext({ viewport: { width: 412, height: 860 }, deviceScaleFactor: 2, locale: 'fa-IR' });
  await ctx.route('**/*', route => {
    const u = new URL(route.request().url());
    if (u.origin === ORIGIN) {
      if (u.pathname === '/__host/host.js')
        return route.fulfill({ status: 200, contentType: 'text/javascript', body: SHIM + '\n' + shimTail, headers: { 'Cache-Control': 'no-store' } });
      if (u.pathname.startsWith('/studio/')) {
        const rel = decodeURIComponent(u.pathname.slice('/studio/'.length));
        const f = path.join(PKG, rel);
        if (!f.startsWith(PKG) || !fs.existsSync(f) || !fs.statSync(f).isFile()) { blocked.push('404 ' + u.pathname); return route.fulfill({ status: 404, body: '' }); }
        const ext = path.extname(f).slice(1).toLowerCase(), h = { 'X-Content-Type-Options': 'nosniff', 'Cache-Control': 'no-store' };
        if (ext === 'html') h['Content-Security-Policy'] = CSP;
        return route.fulfill({ status: 200, contentType: MIME[ext] || 'application/octet-stream', body: fs.readFileSync(f), headers: h });
      }
    }
    if (!/favicon\.ico$/.test(u.pathname)) blocked.push('403 ' + u.href.slice(0, 120));
    return route.fulfill({ status: 403, body: 'Blocked' });
  });
  const page = await ctx.newPage();
  page.on('pageerror', e => pageErrors.push(String(e.message || e).slice(0, 200)));
  page.on('console', m => { if (m.type() === 'error') consoleErrors.push(m.text().slice(0, 220)); });
  await page.addInitScript('window.__preload=' + JSON.stringify({ ws: persist.ws, features: FEATURES.length ? FEATURES : undefined, ...pre }) + ';');
  await page.addInitScript(MOCK);
  await page.goto(ORIGIN + '/studio/web/index.html', { waitUntil: 'load' });
  return page;
}
const glyphCount = page => page.evaluate(() => window.StudioDebug && window.StudioDebug.S.font ? window.StudioDebug.S.font.glyphs.length : -1);
const waitFont = (page, ms = 120000) => page.waitForFunction(() => window.StudioDebug && window.StudioDebug.S.font && window.StudioDebug.S.tab === 'glyphs', null, { timeout: ms });
const tab = (page, t) => page.click(`#nav button[data-t="${t}"]`);
const mock = (page, fn, a) => page.evaluate(fn, a);
async function savePersist(page) { persist.ws = await page.evaluate(() => window.__mock.dumpWs()); }
async function dumpFiles(page, label, kind) {
  const list = await page.evaluate(k => k === 'saved' ? window.__mock.dumpSaved() : window.__mock.dumpInstalled(), kind);
  const dir = path.join(OUT, label); fs.mkdirSync(dir, { recursive: true });
  list.forEach(f => fs.writeFileSync(path.join(dir, f.name), Buffer.from(f.b64, 'base64')));
  return list.map(f => f.name);
}
async function exportKind(page, kind, expectCount) {
  await tab(page, 'export');
  await page.click(`button[data-x="${kind}"]`);
  const t0 = Date.now();
  while (Date.now() - t0 < 90000) {
    if (await page.evaluate(n => window.__mock.saved.length >= n, expectCount)) return;
    if (await page.locator('#mY:visible').count()) await page.click('#mY');
    await page.waitForTimeout(120);
  }
  throw new Error('export ' + kind + ' did not finish');
}

(async () => {
  const browser = await chromium.launch({ args: ['--no-sandbox'] });
  const bigB64 = fs.readFileSync(BIG).toString('base64');
  const appFont = { name: 'irani_dAbirI.ttf', display: 'Irani Dabireh', kind: 'bundled', exportable: true, isDefault: true, isSelected: true };
  const protectedFont = { name: 'locked.ttf', display: 'Locked', kind: 'downloaded', exportable: false, isDefault: false, isSelected: false };
  let page;

  // ---------------- boot ----------------
  await step('01 boot: start page renders under host CSP', async () => {
    page = await newPage(browser, { appFonts: [appFont, protectedFont] });
    await page.waitForSelector('#sNew', { timeout: 15000 });
    const info = await page.evaluate(() => ({ lang: FontStudioHost.info.lang, api: FontStudioHost.apiVersion, dir: document.documentElement.dir }));
    if (info.lang !== 'fa' || info.dir !== 'rtl') throw new Error('bad host info ' + JSON.stringify(info));
    return 'host.js attached, rtl';
  });
  await step('02 boot: zero CSP violations / console errors', async () => {
    const csp = await page.evaluate(() => window.__mock.csp);
    if (csp.length) throw new Error('CSP: ' + csp[0]);
    if (consoleErrors.length) throw new Error('console: ' + consoleErrors[0]);
  });
  await step('03 start page lists only exportable app fonts', async () => {
    const n = await page.locator('.appf').count();
    if (n !== 1) throw new Error('expected 1 app font button, got ' + n);
  });

  // ---------------- new font ----------------
  await step('04 new font: dialog -> create -> glyph grid', async () => {
    await page.click('#sNew'); await page.fill('#nfName', 'تست‌فونت'); await page.click('#nfOk'); await waitFont(page, 20000);
    const n = await glyphCount(page); if (n < 40) throw new Error('too few glyphs: ' + n);
    return n + ' glyphs';
  });
  await step('05 draw outlines on 3 glyphs (state) + mark dirty', async () => {
    await page.evaluate(() => {
      const S = StudioDebug.S, A = StudioApp;
      const sq = (x, y, w, h) => [{ x, y, on: true }, { x: x + w, y, on: true }, { x: x + w, y: y + h, on: true }, { x, y: y + h, on: true }];
      let k = 0;
      S.font.glyphs.forEach((g, i) => { if (g.unicodes && g.unicodes.some(u => [0x628, 0x41, 0x6CC].includes(u))) { g.contours = [sq(100, 0, 600, 900 + k * 40)]; g.adv = 800; A.changed(i, true); k++; } });
      return k;
    });
    const un = await page.evaluate(() => window.__mock.unsaved.includes(true));
    if (!un) throw new Error('Host.setUnsaved(true) never reached the app');
  });
  await step('06 edit tab renders canvas editor', async () => { await tab(page, 'edit'); await page.waitForSelector('#main canvas', { timeout: 8000 }); });
  await step('07 test tab renders', async () => { await tab(page, 'test'); await page.waitForTimeout(300); });
  await step('08 layout tab renders', async () => { await tab(page, 'layout'); await page.waitForTimeout(500); });
  await step('09 info tab renders', async () => { await tab(page, 'info'); await page.waitForTimeout(300); });

  // ---------------- tools / pro ----------------
  await step('10 Pro Lab: health report + save JSON + live preview (FontFace/blob)', async () => {
    await tab(page, 'tools'); await page.evaluate(() => document.querySelectorAll('#main details').forEach(d => d.open = true));
    const before = await page.evaluate(() => window.__mock.saved.length);
    await page.click('#fsOpenLab'); await page.waitForSelector('#fsRun');
    await page.click('#fsRun'); await page.click('#fsSave');
    await page.waitForFunction(n => window.__mock.saved.length > n, before, { timeout: 8000 });
    await page.click('#fsBuildPreview');
    await page.waitForFunction(() => /✔/.test(document.getElementById('fsPreviewState').textContent), null, { timeout: 15000 });
    await page.click('#fsClose');
  });
  const proBtn = async (id, closeId) => { await tab(page, 'tools'); await page.evaluate(() => document.querySelectorAll('#main details').forEach(d => d.open = true)); await page.click('#' + id); if (closeId) { await page.waitForSelector('#' + closeId, { timeout: 4000 }); await page.click('#' + closeId); } else await page.waitForTimeout(250); };
  await step('11 Pro: auto joining', () => proBtn('pJoin'));
  await step('12 Pro: smart kerning', () => proBtn('pKern'));
  await step('13 Pro: mark positioning dialog', () => proBtn('pMark', 'mkNo'));
  await step('14 Pro: component dialog', () => proBtn('pComp', 'cpNo'));
  await step('15 Pro: batch glyph generator creates glyphs', async () => {
    const n0 = await glyphCount(page); await tab(page, 'tools'); await page.evaluate(() => document.querySelectorAll('#main details').forEach(d => d.open = true));
    await page.click('#pBatch'); await page.waitForSelector('#bgGo'); await page.click('#bgGo'); await page.waitForTimeout(500);
    const n1 = await glyphCount(page); if (n1 <= n0) throw new Error('no glyphs generated ' + n0 + '->' + n1); return n0 + '->' + n1;
  });
  await step('16 Pro: before/after + variable lab dialogs', async () => { await proBtn('pCmp', 'cmpNo'); await proBtn('pVar', 'vfNo'); });
  await step('17 Pro tools mark the project unsaved (Host.setUnsaved)', async () => {
    await mock(page, () => { window.__mock.unsaved.length = 0; });
    await tab(page, 'tools'); await page.evaluate(() => document.querySelectorAll('#main details').forEach(d => d.open = true));
    await page.click('#pBatch'); await page.waitForSelector('#bgGo'); await page.fill('#bgA', '0750'); await page.fill('#bgB', '0760'); await page.click('#bgGo'); await page.waitForTimeout(400);
    const ok = await page.evaluate(() => window.__mock.unsaved.includes(true));
    if (!ok) throw new Error('Pro tool changed the font but Host.setUnsaved(true) was never called');
  });

  // ---------------- Ultra Plus (1.7.0) ----------------
  await step('17a Ultra Plus: opens, Remove Overlap merges overlapping contours, Undo restores', async () => {
    await tab(page, 'tools'); await page.evaluate(() => document.querySelectorAll('#main details').forEach(d => d.open = true));
    await mock(page, () => { window.__mock.unsaved.length = 0; });
    const gi = await page.evaluate(() => {
      const S = StudioDebug.S, A = StudioApp, rect = (x, y, w, h) => [{ x, y, on: true }, { x, y: y + h, on: true }, { x: x + w, y: y + h, on: true }, { x: x + w, y, on: true }];
      const i = S.font.glyphs.findIndex(g => g.unicodes && g.unicodes.includes(0x41)); const g = S.font.glyphs[i];
      g.contours = [rect(100, 0, 400, 300), rect(300, 100, 400, 300)]; g.adv = 900; S.gi = i; A.changed(i, true); return i;
    });
    await page.click('#upOpen'); await page.waitForSelector('#oGo');
    await page.selectOption('#oSc', 'cur'); await page.click('#oScan');
    await page.waitForFunction(() => /1\s/.test(document.getElementById('oOut').textContent), null, { timeout: 8000 });
    await page.click('#oGo');
    await page.waitForFunction(() => /✔/.test(document.getElementById('oOut').textContent), null, { timeout: 8000 });
    const n = await page.evaluate(i => StudioDebug.S.font.glyphs[i].contours.length, gi);
    if (n !== 1) throw new Error('expected 1 merged contour, got ' + n);
    if (!(await page.evaluate(() => window.__mock.unsaved.includes(true)))) throw new Error('Host.setUnsaved(true) not called');
    await page.evaluate(() => document.getElementById('upClose').click());
    await page.evaluate(() => document.getElementById('btnUndo').click());
    const n2 = await page.evaluate(i => StudioDebug.S.font.glyphs[i].contours.length, gi);
    if (n2 !== 2) throw new Error('undo did not restore 2 contours, got ' + n2);
  });
  await step('17b Ultra Plus: zones detect + snap near-miss baseline points, Undo restores', async () => {
    await tab(page, 'tools'); await page.evaluate(() => document.querySelectorAll('#main details').forEach(d => d.open = true));
    const gi = await page.evaluate(() => {
      const S = StudioDebug.S, A = StudioApp, i = S.font.glyphs.findIndex(g => g.unicodes && g.unicodes.includes(0x41)), g = S.font.glyphs[i];
      const ys = [-3, 2, 0, 0, 0, 4, 0, -2];
      g.contours = ys.map((d, k) => [{ x: 50 + k * 100, y: d, on: true }, { x: 50 + k * 100, y: 400, on: true }, { x: 100 + k * 100, y: 400, on: true }, { x: 100 + k * 100, y: d, on: true }]);
      g.adv = 1000; S.gi = i; A.changed(i, true); return i;
    });
    await page.click('#upOpen'); await page.waitForSelector('#zDet');
    await page.selectOption('#zSc', 'cur'); await page.fill('#zTol', '6'); await page.fill('#zMin', '3'); await page.click('#zDet');
    await page.waitForSelector('.zr', { timeout: 5000 });
    await page.click('#zGo'); await page.waitForFunction(() => /✔/.test(document.getElementById('zOut').textContent), null, { timeout: 8000 });
    const bad = await page.evaluate(i => StudioDebug.S.font.glyphs[i].contours.filter(c => c.some(p => p.y !== 0 && p.y !== 400)).length, gi);
    if (bad) throw new Error(bad + ' contours still off the baseline');
    await page.evaluate(() => document.getElementById('upClose').click());
    await page.evaluate(() => document.getElementById('btnUndo').click());
    const back = await page.evaluate(i => StudioDebug.S.font.glyphs[i].contours.some(c => c.some(p => p.y === -3)), gi);
    if (!back) throw new Error('undo did not restore the original points');
  });

  // ---------------- export ----------------
  let saved = await page.evaluate(() => window.__mock.saved.length);
  for (const k of ['ttf', 'woff', 'woff2', 'eot', 'svg', 'web', 'android', 'proj']) {
    await step('18 export ' + k + ' -> Host.saveFile', async () => { await exportKind(page, k, ++saved); const s = await page.evaluate(() => window.__mock.saved.slice(-1)[0]); if (!s.bytes.length) throw new Error('empty file'); return s.name + ' ' + s.bytes.length + 'B'; });
  }
  await step('19 install font into app (Host.appFonts.install)', async () => {
    await tab(page, 'export'); await page.click('button[data-x="install"]'); await page.waitForSelector('#mY'); await page.click('#mY');
    await page.waitForFunction(() => window.__mock.installed.length >= 1, null, { timeout: 15000 });
    await page.waitForFunction(() => /✔/.test(document.getElementById('toast').textContent), null, { timeout: 5000 });
  });
  await step('20 share TTF (Host.shareFile)', async () => { await tab(page, 'export'); await page.click('button[data-x="share"]'); await page.waitForFunction(() => window.__mock.shared.length >= 1, null, { timeout: 15000 }); });
  await step('21 save project to workspace + autosave on pause', async () => {
    await tab(page, 'export'); await page.click('button[data-x="projws"]'); await page.waitForFunction(() => Object.keys(window.__mock.ws).some(k => /^projects\/.*\.dfproj$/.test(k)), null, { timeout: 15000 });
    await page.evaluate(() => { StudioApp.changed(0, false); FontStudioHost.__emit(JSON.stringify({ type: 'pause' })); });
    await page.waitForFunction(() => !!window.__mock.ws['autosave/current.dfproj'], null, { timeout: 15000 });
  });
  const savedNames = await dumpFiles(page, 'saved', 'saved'); await dumpFiles(page, 'installed', 'installed');
  await savePersist(page);
  const glyphsBefore = await glyphCount(page);

  // ---------------- reload: persistence ----------------
  await step('22 reload -> saved project + auto-recovery offered', async () => {
    await page.context().close(); page = await newPage(browser, { appFonts: [appFont] });
    await page.waitForSelector('#sRestore', { timeout: 10000 }); if (!(await page.locator('.prj').count())) throw new Error('saved project not listed');
  });
  await step('23 restore auto-recovery -> same glyph count', async () => {
    await page.click('#sRestore'); await waitFont(page, 30000); const n = await glyphCount(page); if (n !== glyphsBefore) throw new Error('glyphs ' + n + ' != ' + glyphsBefore); return n + ' glyphs';
  });
  await step('24 open saved project from workspace', async () => {
    await page.context().close(); page = await newPage(browser); await page.waitForSelector('.prj'); await page.click('.prj'); await waitFont(page, 30000);
  });

  // ---------------- error dialog (CSP inline-handler regression) ----------------
  await step('25 error dialog: OK button actually closes it', async () => {
    await page.evaluate(() => StudioApp.fail(new Error('boom')));
    await page.waitForSelector('#modalBox button'); await page.click('#modalBox button'); await page.waitForTimeout(200);
    if (!(await page.evaluate(() => document.getElementById('modal').hidden))) { const c = await page.evaluate(() => window.__mock.csp); throw new Error('modal still open after clicking OK; CSP: ' + (c[0] || 'n/a')); }
  });
  await step('26 back button: closes modal first, then leaves tab', async () => {
    await page.evaluate(() => StudioApp.modal('<b>x</b>'));
    const r1 = await page.evaluate(() => FontStudioHost.__back()); if (!r1) throw new Error('back ignored with modal open');
    await tab(page, 'export'); const r2 = await page.evaluate(() => FontStudioHost.__back()); if (!r2) throw new Error('back ignored on export tab');
  });

  // ---------------- open real files / app fonts ----------------
  await step('27 menu -> open file: pickFiles -> filesPicked -> fetchBytes (real 11k-glyph font)', async () => {
    await page.context().close(); page = await newPage(browser);
    await page.waitForSelector('#sOpen'); await mock(page, b => { window.__mock.nextPick.push({ name: 'irani_dAbirI.ttf', b64: b }); }, bigB64);
    await page.click('#sOpen'); await waitFont(page); const n = await glyphCount(page); if (n !== 11037) throw new Error('glyphs ' + n); return n + ' glyphs';
  });
  await step('28 big font: export TTF round-trip', async () => { await exportKind(page, 'ttf', 1); const s = await page.evaluate(() => window.__mock.saved[0]); return s.bytes.length + 'B'; });
  await dumpFiles(page, 'big', 'saved');
  await step('29 launch=editAppFont opens the app font automatically', async () => {
    await page.context().close(); page = await newPage(browser, { appFonts: [appFont], fontBlobs: { 'irani_dAbirI.ttf': bigB64 }, launch: { action: 'editAppFont', fontName: 'irani_dAbirI.ttf' } });
    await waitFont(page); const n = await glyphCount(page); if (n !== 11037) throw new Error('glyphs ' + n);
  });
  await step('30 launch=new opens the new-font dialog', async () => {
    await page.context().close(); page = await newPage(browser, { launch: { action: 'new' } }); await page.waitForSelector('#nfName', { timeout: 8000 });
  });
  await step('31 launch=openFile opens the file picker flow', async () => {
    await page.context().close();
    page = await newPage(browser, { launch: { action: 'openFile' } });
    await page.waitForFunction(() => (window.__mock.calls.pickFiles || 0) >= 1, null, { timeout: 8000 });
  });
  await step('32 protected app font cannot be exported', async () => {
    const err = await page.evaluate(async () => { try { await FontStudioHost.appFonts.exportToStudio('locked.ttf'); return ''; } catch (e) { return e.message; } });
    if (!err) throw new Error('protected font was exported');
  });
  await step('33 English UI (LTR) boots', async () => {
    await page.context().close(); page = await newPage(browser, { lang: 'en' }); await page.waitForSelector('#sNew');
    if ((await page.evaluate(() => document.documentElement.dir)) !== 'ltr') throw new Error('not ltr');
  });

  // ---------------- capabilities / compatibility across app versions ----------------
  const makeFont = async p => { await p.click('#sNew'); await p.click('#nfOk'); await waitFont(p, 20000); await tab(p, 'export'); };
  const hasBtn = (p, x) => p.locator(`button[data-x="${x}"]`).count();
  await step('35 app WITH capabilities(): features reported, all export buttons shown', async () => {
    await page.context().close(); page = await newPage(browser, { appFonts: [appFont] });
    const n = await page.evaluate(() => (FontStudioHost.capabilities() || { features: [] }).features.length);
    if (n < 5) throw new Error('capabilities() returned ' + n + ' features');
    await makeFont(page); for (const x of ['ttf', 'install', 'share', 'projws', 'proj']) if (!(await hasBtn(page, x))) throw new Error('missing button ' + x);
    return n + ' features';
  });
  await step('36 OLD app (no capabilities()): studio falls back to hostApi=1 baseline, nothing breaks', async () => {
    await page.context().close(); page = await newPage(browser, { appFonts: [appFont] }, 'delete window.FontStudioHost.capabilities; delete window.FontStudioHost.has;');
    if (await page.evaluate(() => typeof FontStudioHost.capabilities) !== 'undefined') throw new Error('legacy simulation failed');
    await makeFont(page); for (const x of ['ttf', 'install', 'share', 'projws']) if (!(await hasBtn(page, x))) throw new Error('legacy host lost button ' + x);
    await exportKind(page, 'ttf', await page.evaluate(() => window.__mock.saved.length) + 1);
  });
  await step('37 RESTRICTED app: unsupported features are hidden, core export still works', async () => {
    await page.context().close();
    page = await newPage(browser, { ws: {}, appFonts: [appFont] }, "window.FontStudioHost.capabilities=function(){return {apiVersion:1,features:['pickFiles','saveFile']};};");
    await page.waitForSelector('#sNew'); if (await page.locator('.appf').count()) throw new Error('app-font card shown without appFonts capability');
    await makeFont(page); for (const x of ['install', 'share', 'projws']) if (await hasBtn(page, x)) throw new Error('button not hidden: ' + x);
    if (!(await hasBtn(page, 'ttf'))) throw new Error('ttf export missing'); await exportKind(page, 'ttf', 1);
    await page.evaluate(() => { StudioApp.changed(0, false); FontStudioHost.__emit(JSON.stringify({ type: 'pause' })); }); await page.waitForTimeout(400);
    if (await page.evaluate(() => Object.keys(window.__mock.ws).length)) throw new Error('autosave wrote to workspace without capability');
  });
  await step('38 every Host.* member the studio calls exists in the real host.js', async () => {
    const dir = path.join(PKG, 'web', 'js'), used = {};
    fs.readdirSync(dir).filter(f => f.endsWith('.js')).forEach(f => { const t = fs.readFileSync(path.join(dir, f), 'utf8'); let m; const re = /\bHost\.([A-Za-z_]+)(?:\.([A-Za-z_]+))?/g; while ((m = re.exec(t))) used[(m[1] === 'appFonts' || m[1] === 'ws') && m[2] ? m[1] + '.' + m[2] : m[1]] = f; });
    await page.context().close(); page = await newPage(browser);
    const missing = await page.evaluate(u => Object.keys(u).filter(k => { const p = k.split('.'); let o = FontStudioHost; for (const s of p) { if (o == null || !(s in o)) return true; o = o[s]; } return false; }), used);
    if (missing.length) throw new Error('studio uses host members that do not exist: ' + missing.join(', '));
    return Object.keys(used).length + ' members checked';
  });
  await step('39 no blocked/external requests during whole run', async () => {
    if (blocked.length) throw new Error(blocked.slice(0, 3).join(' ; '));
  });

  await browser.close();
  fs.writeFileSync(path.join(OUT, 'results.json'), JSON.stringify({ label: LABEL, results, pageErrors, consoleErrors: consoleErrors.slice(0, 20), blocked: blocked.slice(0, 20), savedNames }, null, 1));
  const pass = results.filter(r => r.ok).length;
  console.log(`\n=== ${LABEL}: ${pass}/${results.length} passed ===`);
  results.forEach(r => console.log((r.ok ? ' PASS ' : ' FAIL ') + r.name + (r.note ? '  — ' + r.note : '') + `  [${r.ms}ms]`));
  if (pageErrors.length) console.log('\npageErrors:', pageErrors.slice(0, 5));
  process.exit(0);
})().catch(e => { console.error('HARNESS ERROR', e); process.exit(2); });
