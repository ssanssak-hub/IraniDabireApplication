/* Faithful in-page stand-in for FontStudioBridge.kt (window.AndroidStudio).
   Mirrors validation rules: ID_RE, sequential chunk index, ws path normalisation, workspace quota. */
(function () {
  'use strict';
  var ORIGIN = 'https://appassets.androidplatform.net';
  var ID_RE = /^[A-Za-z0-9_-]{1,64}$/;
  var M = window.__mock = {
    stages: {}, io: {}, ws: {}, saved: [], shared: [], installed: [], toasts: [], unsaved: [], copied: [],
    externals: [], closed: 0, managerOpened: 0, calls: {}, csp: [], errors: [],
    nextPick: [], appFonts: [], fontBlobs: {}, launch: { action: 'none' }, lang: 'fa'
  };
  function count(n) { M.calls[n] = (M.calls[n] || 0) + 1; }
  function u8FromB64(s) { var b = atob(s), u = new Uint8Array(b.length); for (var i = 0; i < b.length; i++) u[i] = b.charCodeAt(i); return u; }
  function emit(o) { setTimeout(function () { window.FontStudioHost && window.FontStudioHost.__emit && window.FontStudioHost.__emit(JSON.stringify(o)); }, 8); }
  function safeName(n) { var s = String(n).replace(/[\\/:*?"<>|\u0000-\u001f]/g, '_').trim().replace(/^\.+|\.+$/g, '').slice(0, 120); return s || 'file'; }
  function norm(p) {   /* FontStudioManifest.normalize */
    var s = String(p).trim().replace(/\\/g, '/'); while (s.indexOf('./') === 0) s = s.slice(2);
    if (!s || s[0] === '/' || s.indexOf(':') >= 0) return null;
    var parts = s.split('/'); for (var i = 0; i < parts.length; i++) if (!parts[i] || parts[i] === '.' || parts[i] === '..') return null;
    return parts.join('/');
  }
  function concat(parts, size) { var o = new Uint8Array(size), p = 0; parts.forEach(function (a) { o.set(a, p); p += a.length; }); return o; }
  function stageBytes(id) { var st = M.stages[id]; return (ID_RE.test(id) && st && st.done) ? concat(st.parts, st.size) : null; }

  document.addEventListener('securitypolicyviolation', function (e) { M.csp.push(e.violatedDirective + ' | ' + (e.sample || e.blockedURI || '')); });

  var origFetch = window.fetch.bind(window);
  window.fetch = function (u, o) {
    var url = new URL(typeof u === 'string' ? u : u.url, location.href);
    if (url.origin === ORIGIN && (url.pathname.indexOf('/__io/') === 0 || url.pathname.indexOf('/__ws/') === 0)) {
      var key = decodeURIComponent(url.pathname), io = key.indexOf('/__io/') === 0;
      var bytes = (io ? M.io : M.ws)[key.slice(6)];
      return Promise.resolve(bytes ? new Response(bytes, { status: 200 }) : new Response('', { status: 404 }));
    }
    return origFetch(u, o);
  };

  function wsKeys() { return Object.keys(M.ws); }
  function wsUsed() { return wsKeys().reduce(function (n, k) { return n + M.ws[k].length; }, 0); }

  window.AndroidStudio = {
    capabilities: function () { count('capabilities'); return JSON.stringify({ apiVersion: 1, features: M.features }); },
    hostInfo: function () {
      count('hostInfo');
      return JSON.stringify({
        apiVersion: 1, appId: 'irani.script.keyboards', appVersionName: '2.6.0', appVersionCode: 1, androidSdk: 34,
        lang: M.lang, rtl: M.lang === 'fa', dark: false, density: 2.75, packageVersionCode: 7, packageVersionName: '1.4.1', packageSigned: false,
        wsQuotaBytes: 1073741824, maxFileBytes: 419430400,
        colors: { background: '#F4F4F8', toolbar: '#2A2F3A', toolbarText: '#FFFFFF', text: '#111111' },
        launch: M.launch
      });
    },
    pickFiles: function (reqId, acceptJson, multiple) {
      count('pickFiles'); if (!ID_RE.test(reqId)) return;
      setTimeout(function () {
        var files = [], list = M.nextPick.splice(0, M.nextPick.length);
        list.forEach(function (f) {
          var id = Math.random().toString(16).slice(2, 18), name = safeName(f.name), bytes = f.bytes instanceof Uint8Array ? f.bytes : u8FromB64(f.b64);
          M.io['in/' + id + '/' + name] = bytes;
          files.push({ id: id, name: name, size: bytes.length, mime: '', url: ORIGIN + '/__io/in/' + id + '/' + encodeURIComponent(name) });
        });
        emit({ type: 'filesPicked', reqId: reqId, files: files });
      }, 5);
    },
    stageBegin: function (id) { count('stageBegin'); if (!ID_RE.test(id)) return false; M.stages[id] = { parts: [], next: 0, size: 0, done: false }; return true; },
    stageChunk: function (id, index, b64) {
      count('stageChunk'); var st = M.stages[id]; if (!st || index !== st.next) return false;
      try { var u = u8FromB64(b64); st.parts.push(u); st.size += u.length; st.next++; return true; } catch (e) { return false; }
    },
    stageEnd: function (id) { count('stageEnd'); var st = M.stages[id]; if (!st) return JSON.stringify({ ok: false }); st.done = true; return JSON.stringify({ ok: true, size: st.size, url: ORIGIN + '/__io/stage/' + id }); },
    stageDiscard: function (id) { count('stageDiscard'); delete M.stages[id]; },
    saveStaged: function (reqId, stageId, name, mime) {
      count('saveStaged'); if (!ID_RE.test(reqId)) return;
      var b = stageBytes(stageId);
      if (!b) { emit({ type: 'saveDone', reqId: reqId, error: 'stage not found' }); return; }
      M.saved.push({ name: safeName(name), mime: mime, bytes: b });
      emit({ type: 'saveDone', reqId: reqId, saved: true, name: safeName(name) });
    },
    shareStaged: function (stageId, name, mime) { count('shareStaged'); var b = stageBytes(stageId); if (!b) return false; M.shared.push({ name: safeName(name), mime: mime, bytes: b }); return true; },
    getAppFonts: function () { count('getAppFonts'); return JSON.stringify(M.appFonts); },
    exportAppFont: function (reqId, fontName) {
      count('exportAppFont'); if (!ID_RE.test(reqId)) return;
      var f = M.appFonts.filter(function (x) { return x.name === fontName; })[0], blob = M.fontBlobs[fontName];
      if (!f || !f.exportable || !blob) { emit({ type: 'appFontReady', reqId: reqId, error: 'protected or missing' }); return; }
      var n = safeName(fontName); M.io['appfont/' + n] = blob;
      emit({ type: 'appFontReady', reqId: reqId, name: n, size: blob.length, url: ORIGIN + '/__io/appfont/' + encodeURIComponent(n) });
    },
    installFontToApp: function (reqId, stageId, displayName) {
      count('installFontToApp'); if (!ID_RE.test(reqId)) return;
      var b = stageBytes(stageId);
      if (!b) { emit({ type: 'fontInstalled', reqId: reqId, error: 'stage not found' }); return; }
      M.installed.push({ name: safeName(displayName), bytes: b }); emit({ type: 'fontInstalled', reqId: reqId, ok: true, fileName: safeName(displayName) });
    },
    wsList: function (dir) {
      count('wsList'); var d = (!dir || dir === '/' || dir === '.') ? '' : norm(dir); if (d === null) return '[]';
      var seen = {}, out = [];
      wsKeys().forEach(function (k) {
        if (d && k.indexOf(d + '/') !== 0) return; var rest = d ? k.slice(d.length + 1) : k, seg = rest.split('/')[0], isDir = rest.indexOf('/') >= 0;
        if (seen[seg]) return; seen[seg] = 1; out.push({ name: seg, isDir: isDir, size: isDir ? 0 : M.ws[k].length, modified: Date.now() });
      });
      out.sort(function (a, b) { return a.name.toLowerCase() < b.name.toLowerCase() ? -1 : 1; });
      return JSON.stringify(out);
    },
    wsStat: function (p) {
      count('wsStat'); var n = norm(p); if (n === null) return JSON.stringify({ exists: false });
      if (M.ws[n]) return JSON.stringify({ exists: true, isDir: false, size: M.ws[n].length, modified: Date.now() });
      var dir = wsKeys().some(function (k) { return k.indexOf(n + '/') === 0; });
      return JSON.stringify(dir ? { exists: true, isDir: true, size: 0, modified: Date.now() } : { exists: false });
    },
    wsUsage: function () { return JSON.stringify({ used: wsUsed(), quota: 1073741824 }); },
    wsDelete: function (p) { var n = norm(p); if (n === null) return false; var hit = false; wsKeys().forEach(function (k) { if (k === n || k.indexOf(n + '/') === 0) { delete M.ws[k]; hit = true; } }); return hit; },
    wsMove: function (a, b) { var x = norm(a), y = norm(b); if (x === null || y === null || !M.ws[x]) return false; M.ws[y] = M.ws[x]; delete M.ws[x]; return true; },
    wsPutStaged: function (stageId, p) {
      count('wsPutStaged'); var n = norm(p), b = stageBytes(stageId); if (n === null || !b) return false;
      if (wsUsed() - (M.ws[n] ? M.ws[n].length : 0) + b.length > 1073741824) return false;
      M.ws[n] = b; delete M.stages[stageId]; return true;
    },
    wsPutText: function (p, t) { count('wsPutText'); var n = norm(p); if (n === null) return false; var b = new TextEncoder().encode(t); if (b.length > 4194304) return false; M.ws[n] = b; return true; },
    wsGetText: function (p) { var n = norm(p); if (n === null || !M.ws[n] || M.ws[n].length > 4194304) return null; return new TextDecoder().decode(M.ws[n]); },
    toast: function (m) { M.toasts.push(String(m)); },
    copyText: function (t) { M.copied.push(String(t)); },
    pasteText: function () { return M.copied.length ? M.copied[M.copied.length - 1] : ''; },
    openExternal: function (u) { try { var x = new URL(u); if (x.protocol !== 'https:') return false; M.externals.push(u); return true; } catch (e) { return false; } },
    setKeepScreenOn: function () { }, setOrientation: function () { }, haptic: function () { },
    setUnsaved: function (on) { M.unsaved.push(!!on); },
    close: function () { M.closed++; }, openManager: function () { M.managerOpened++; },
    log: function (lvl, msg) { if (lvl === 'error') M.errors.push(msg); }
  };
  /* ---- preload (survives page reloads in tests) + helpers ---- */
  function b64FromU8(u) { var s = '', st = 0x8000; for (var i = 0; i < u.length; i += st) s += String.fromCharCode.apply(null, u.subarray(i, Math.min(i + st, u.length))); return btoa(s); }
  M.b64 = b64FromU8;
  M.dumpWs = function () { var o = {}; Object.keys(M.ws).forEach(function (k) { o[k] = b64FromU8(M.ws[k]); }); return o; };
  M.dumpSaved = function () { return M.saved.map(function (f) { return { name: f.name, mime: f.mime, b64: b64FromU8(f.bytes) }; }); };
  M.dumpInstalled = function () { return M.installed.map(function (f) { return { name: f.name, b64: b64FromU8(f.bytes) }; }); };
  var P = window.__preload || {};
  if (P.ws) Object.keys(P.ws).forEach(function (k) { M.ws[k] = u8FromB64(P.ws[k]); });
  if (P.appFonts) M.appFonts = P.appFonts;
  if (P.fontBlobs) Object.keys(P.fontBlobs).forEach(function (k) { M.fontBlobs[k] = u8FromB64(P.fontBlobs[k]); });
  if (P.launch) M.launch = P.launch;
  if (P.lang) M.lang = P.lang;
  M.features = P.features || ['pickFiles', 'saveFile', 'shareFile', 'appFonts.list', 'appFonts.export', 'appFonts.install', 'workspace'];
})();
