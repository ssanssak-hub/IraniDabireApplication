/* قالب‌های خروجی/ورودی: WOFF، WOFF2، EOT، SVG، زیپ، بستهٔ وب‌فونت، بستهٔ اندروید، پروژه (.dfproj)، جستجوی فونت داخل فایل ناشناس (مثلاً .fcp) */
(function (root) {
  'use strict';
  var FS = root.FS = root.FS || {};
  var enc = new TextEncoder(), dec = new TextDecoder('utf-8');

  function pad4(n) { return (n + 3) & ~3; }
  function concat(arrs) { var n = 0; arrs.forEach(function (a) { n += a.length; }); var o = new Uint8Array(n), p = 0; arrs.forEach(function (a) { o.set(a, p); p += a.length; }); return o; }
  async function stream(fmt, mode, data) {
    var cs = mode === 'c' ? new CompressionStream(fmt) : new DecompressionStream(fmt);
    var w = cs.writable.getWriter(); w.write(data); w.close();
    var chunks = [], r = cs.readable.getReader();
    for (;;) { var x = await r.read(); if (x.done) break; chunks.push(x.value); }
    return concat(chunks);
  }

  /* ---------- WOFF 1 ---------- */
  async function toWoff(ttf) {
    var T = FS.sfnt.readTables(ttf).tables, tags = Object.keys(T).sort(), n = tags.length, parts = [], sfntSize = 12 + 16 * n;
    var dirLen = 44 + 20 * n, off = dirLen, dir = [];
    for (var i = 0; i < n; i++) {
      var raw = T[tags[i]], comp = raw.length > 64 ? await stream('deflate', 'c', raw) : raw;
      var use = comp.length < raw.length ? comp : raw;
      dir.push({ tag: tags[i], off: off, comp: use.length, orig: raw.length, sum: FS.sfnt.checksum(raw) });
      parts.push(use); off += pad4(use.length); sfntSize += pad4(raw.length);
    }
    var out = new Uint8Array(off), dv = new DataView(out.buffer);
    dv.setUint32(0, 0x774F4646); dv.setUint32(4, 0x00010000); dv.setUint32(8, off); dv.setUint16(12, n); dv.setUint32(16, sfntSize);
    dir.forEach(function (d, i) { var o = 44 + i * 20; for (var k = 0; k < 4; k++) out[o + k] = d.tag.charCodeAt(k); dv.setUint32(o + 4, d.off); dv.setUint32(o + 8, d.comp); dv.setUint32(o + 12, d.orig); dv.setUint32(o + 16, d.sum); out.set(parts[i], d.off); });
    return out;
  }
  async function fromWoff(u8) {
    var dv = new DataView(u8.buffer, u8.byteOffset, u8.byteLength), n = dv.getUint16(12), T = {};
    for (var i = 0; i < n; i++) {
      var o = 44 + i * 20, tag = String.fromCharCode(u8[o], u8[o + 1], u8[o + 2], u8[o + 3]), off = dv.getUint32(o + 4), cl = dv.getUint32(o + 8), ol = dv.getUint32(o + 12);
      var d = u8.subarray(off, off + cl); T[tag] = cl < ol ? await stream('deflate', 'd', d) : d;
    }
    return FS.sfnt.buildSfnt(T, dv.getUint32(4) === 0x4F54544F ? 'cff' : 'ttf');
  }

  /* ---------- WOFF 2 (جریان Brotli فشرده با رمزگذار داخلی؛ حالت ذخیره‌شده فقط جایگزین داده‌های فشرده‌نشدنی است) ---------- */
  var W2_TAGS = ['cmap','head','hhea','hmtx','maxp','name','OS/2','post','cvt ','fpgm','glyf','loca','prep','CFF ','VORG','EBDT','EBLC','gasp','hdmx','kern','LTSH','PCLT','VDMX','vhea','vmtx','BASE','GDEF','GPOS','GSUB','EBSC','JSTF','MATH','CBDT','CBLC','COLR','CPAL','SVG ','sbix','acnt','avar','bdat','bloc','bsln','cvar','fdsc','feat','fmtx','fvar','gvar','hsty','just','lcar','mort','morx','opbd','prop','trak','Zapf','Silf','Glat','Gloc','Feat','Sill'];
  function b128(n) { var b = []; do { b.unshift(n & 127); n = Math.floor(n / 128); } while (n > 0); for (var i = 0; i < b.length - 1; i++) b[i] |= 128; return b; }
  function brotliStored(data) {
    var out = [], first = true, pos = 0;
    while (pos < data.length) {
      var len = Math.min(65536, data.length - pos), bits = [];
      if (first) bits.push(0);          // WBITS=16
      bits.push(0, 0, 0);               // ISLAST=0, MNIBBLES=0 (۴ نیبل)
      for (var i = 0; i < 16; i++) bits.push(((len - 1) >> i) & 1);
      bits.push(1);                     // ISUNCOMPRESSED
      while (bits.length % 8) bits.push(0);
      for (var k = 0; k < bits.length; k += 8) { var v = 0; for (var j = 0; j < 8; j++) v |= bits[k + j] << j; out.push(v); }
      for (var q = 0; q < len; q++) out.push(data[pos + q]);
      pos += len; first = false;
    }
    out.push(first ? 0x06 : 0x03);       // بلوک آخر خالی (اگر داده‌ای نبود: WBITS + ISLAST + ISLASTEMPTY)
    return Uint8Array.from(out);
  }
  /* ---------- Brotli (RFC 7932): رمزگذار واقعی — LZ77 با زنجیرهٔ هش + کد هافمن کانونی ----------
     بدون فرهنگ لغت و بدون مدل‌سازی زمینه؛ خروجی توسط هر رمزگشای استاندارد Brotli باز می‌شود. */
  var BR_INS = [[0, 0], [0, 1], [0, 2], [0, 3], [0, 4], [0, 5], [1, 6], [1, 8], [2, 10], [2, 14], [3, 18], [3, 26], [4, 34], [4, 50], [5, 66], [5, 98], [6, 130], [7, 194], [8, 322], [9, 578], [10, 1090], [12, 2114], [14, 6210], [24, 22594]];
  var BR_CPY = [[0, 2], [0, 3], [0, 4], [0, 5], [0, 6], [0, 7], [0, 8], [0, 9], [1, 10], [1, 12], [2, 14], [2, 18], [3, 22], [3, 30], [4, 38], [4, 54], [5, 70], [5, 102], [6, 134], [7, 198], [8, 326], [9, 582], [10, 1094], [24, 2118]];
  var BR_CELL = [[2, 3, 6], [4, 5, 8], [7, 9, 10]]; /* [insHi][copyHi] ← سلول نماد درج‌ومنطبق با فاصلهٔ صریح */
  var BR_CLORDER = [1, 2, 3, 4, 0, 5, 17, 6, 16, 7, 8, 9, 10, 11, 12, 13, 14, 15];
  var BR_CLCODE = [[0, 2], [7, 4], [3, 3], [2, 2], [1, 2], [15, 4]]; /* کد ایستای طول‌های «کد طول‌ها» (مقدار، تعداد بیت؛ LSB-first) */
  function brCode(tab, v) { var lo = 0, hi = tab.length - 1; while (lo < hi) { var m = (lo + hi + 1) >> 1; if (tab[m][1] <= v) lo = m; else hi = m - 1; } return lo; }
  function brRev(c, n) { var r = 0; for (var i = 0; i < n; i++) { r = (r << 1) | (c & 1); c >>= 1; } return r; }
  function BrWriter() { this.o = []; this.a = 0; this.n = 0; }
  BrWriter.prototype.w = function (v, n) { /* n ≤ 24 */
    if (!n) return; this.a |= (v & ((1 << n) - 1)) << this.n; this.n += n;
    while (this.n >= 8) { this.o.push(this.a & 255); this.a >>>= 8; this.n -= 8; }
  };
  BrWriter.prototype.done = function () { if (this.n > 0) { this.o.push(this.a & 255); this.a = 0; this.n = 0; } return Uint8Array.from(this.o); };
  /* طول‌های هافمن با سقف maxLen (روش افزایش کف شمارنده مثل libbrotli) */
  function brHuffLens(freq, maxLen) {
    var n = freq.length, syms = [], i; for (i = 0; i < n; i++) if (freq[i] > 0) syms.push(i);
    var len = new Uint8Array(n); if (syms.length < 2) return len;
    for (var lim = 1; ; lim *= 2) {
      var leaves = syms.map(function (s) { return { s: s, w: Math.max(freq[s], lim) }; }).sort(function (a, b) { return a.w - b.w || a.s - b.s; });
      var m = leaves.length, W = new Array(2 * m - 1), P = new Array(2 * m - 1);
      for (i = 0; i < m; i++) W[i] = leaves[i].w;
      var qa = 0, qb = m, nxt = m;
      function take() { if (qa < m && (qb >= nxt || W[qa] <= W[qb])) return qa++; return qb++; }
      while (nxt < 2 * m - 1) { var x = take(), y = take(); W[nxt] = W[x] + W[y]; P[x] = nxt; P[y] = nxt; nxt++; }
      var depth = new Array(2 * m - 1); depth[2 * m - 2] = 0; var worst = 0;
      for (i = 2 * m - 3; i >= 0; i--) { depth[i] = depth[P[i]] + 1; }
      for (i = 0; i < m; i++) if (depth[i] > worst) worst = depth[i];
      if (worst <= maxLen) { for (i = 0; i < m; i++) len[leaves[i].s] = depth[i]; return len; }
    }
  }
  function brCanon(len) { /* کدهای کانونی، آمادهٔ نوشتن LSB-first (بیت‌ها وارونه) */
    var maxL = 0, i; for (i = 0; i < len.length; i++) if (len[i] > maxL) maxL = len[i];
    var cnt = new Array(maxL + 2).fill(0), nx = new Array(maxL + 2).fill(0), codes = new Array(len.length).fill(0), c = 0;
    for (i = 0; i < len.length; i++) if (len[i]) cnt[len[i]]++;
    for (var b = 1; b <= maxL; b++) { c = (c + cnt[b - 1]) << 1; nx[b] = c; }
    for (i = 0; i < len.length; i++) if (len[i]) codes[i] = brRev(nx[len[i]]++, len[i]);
    return codes;
  }
  /* دنبالهٔ طول‌ها با کدهای 16 (تکرار غیرصفر) و 17 (تکرار صفر) به معنای زنجیره‌ای RFC */
  function brRepeat(N, factor) { var r = []; (function rec(k) { if (k <= (factor === 8 ? 10 : 6)) { r.push(k - 3); return; } var T = Math.floor((k - 3) / factor) + 2; rec(T); r.push((k - 3) % factor); })(N); return r; }
  function brLenSeq(len, last) { /* [{c: نماد 0..17, e: مقدار بیت اضافه, b: تعداد بیت}] */
    var seq = [], prev = 8, i = 0;
    while (i < last) {
      var v = len[i], j = i; while (j < last && len[j] === v) j++;
      var run = j - i;
      if (v === 0) {
        if (run < 3) { for (var k = 0; k < run; k++) seq.push({ c: 0, b: 0 }); }
        else brRepeat(run, 8).forEach(function (e) { seq.push({ c: 17, e: e, b: 3 }); });
      } else {
        var lead = (v === prev) ? 0 : 1; /* نخستین عضو را صریح می‌نویسیم مگر برابر «قبلیِ غیرصفر» باشد */
        if (lead) { seq.push({ c: v, b: 0 }); prev = v; }
        var rest = run - lead;
        if (rest < 3) { for (var q = 0; q < rest; q++) seq.push({ c: v, b: 0 }); }
        else brRepeat(rest, 4).forEach(function (e) { seq.push({ c: 16, e: e, b: 2 }); });
      }
      i = j;
    }
    return seq;
  }
  function brWriteTree(W, len, alphaBits) { /* کد پیشوندی یک الفبا */
    var used = [], i, last = -1; for (i = 0; i < len.length; i++) if (len[i]) { used.push(i); last = i; }
    if (used.length <= 1) { W.w(1, 2); W.w(0, 2); W.w(used.length ? used[0] : 0, alphaBits); return; } /* ساده: ۱ نماد، صفر بیت برای هر نماد */
    var seq = brLenSeq(len, last + 1), cf = new Array(18).fill(0);
    seq.forEach(function (s) { cf[s.c]++; });
    var cl = brHuffLens(cf, 5), ncl = 0; cf.forEach(function (x) { if (x) ncl++; });
    if (ncl === 1) { cl[cf.findIndex(function (x) { return x > 0; })] = 1; } /* تک‌نمادی: صفر بیت؛ مقدار طول بی‌اهمیت */
    W.w(0, 2); /* HSKIP = 0 */
    var space = 32;
    for (i = 0; i < 18 && space > 0; i++) { var l = cl[BR_CLORDER[i]]; W.w(BR_CLCODE[l][0], BR_CLCODE[l][1]); if (l) space -= (32 >> l); }
    var cc = brCanon(cl);
    seq.forEach(function (s) { if (ncl > 1) W.w(cc[s.c], cl[s.c]); if (s.b) W.w(s.e, s.b); });
  }
  function brCompress(data) {
    var n = data.length, W = new BrWriter(), i;
    var wb = 10; while (wb < 24 && ((1 << wb) - 16) < n) wb++;
    if (wb === 16) W.w(0, 1); else if (wb === 17) W.w(1, 7); else if (wb > 17) { W.w(1, 1); W.w(wb - 17, 3); } else { W.w(1, 1); W.w(0, 3); W.w(wb - 8, 3); }
    if (n === 0) { W.w(3, 2); return W.done(); } /* ISLAST=1, ISLASTEMPTY=1 */
    var maxDist = (1 << wb) - 16, HB = 17, head = new Int32Array(1 << HB).fill(-1), prev = new Int32Array(n), ins = 0;
    function hash(p) { return Math.imul(data[p] | (data[p + 1] << 8) | (data[p + 2] << 16) | (data[p + 3] << 24), 0x1e35a7bd) >>> (32 - HB); }
    function insertTo(pos) { for (; ins < pos; ins++) { if (ins + 4 > n) continue; var h = hash(ins); prev[ins] = head[h]; head[h] = ins; } }
    function find(p, end) {
      if (p + 4 > end) return null;
      var cand = head[hash(p)], bl = 0, bd = 0, depth = 32, maxL = Math.min(end - p, 1 << 20);
      while (cand >= 0 && depth-- > 0) {
        var d = p - cand; if (d > maxDist) break;
        if (data[cand + bl] === data[p + bl]) { var l = 0; while (l < maxL && data[cand + l] === data[p + l]) l++; if (l > bl) { bl = l; bd = d; if (l === maxL) break; } }
        cand = prev[cand];
      }
      var need = bd < 1024 ? 4 : bd < 65536 ? 5 : 6;
      return bl >= need ? { l: bl, d: bd } : null;
    }
    var CH = 1 << 20;
    for (var cs = 0; cs < n; cs += CH) {
      var ce = Math.min(n, cs + CH), isLast = ce === n, lits = [], cI = [], cC = [], cD = [], pos = cs, runStart = cs;
      while (pos < ce) {
        insertTo(pos); var m = find(pos, ce);
        if (m && pos + 1 < ce) { insertTo(pos + 1); var m2 = find(pos + 1, ce); if (m2 && m2.l > m.l + 1) m = null; }
        if (!m) { lits.push(data[pos]); pos++; continue; }
        cI.push(pos - runStart); cC.push(m.l); cD.push(m.d); pos += m.l; runStart = pos;
      }
      /* نمادها */
      var nc = cI.length, sumI = cI.reduce(function (a, b) { return a + b; }, 0), hasTail = lits.length > sumI;
      var litF = new Array(256).fill(0), cmdF = new Array(704).fill(0), dstF = new Array(64).fill(0), cmds = [];
      lits.forEach(function (b) { litF[b]++; });
      function cmdOf(insLen, cpyLen, dist) {
        var ic = brCode(BR_INS, insLen), cc = cpyLen > 0 ? brCode(BR_CPY, cpyLen) : 0, sym, c = { ic: ic, ie: insLen - BR_INS[ic][1], cc: cc, ce: cpyLen > 0 ? cpyLen - BR_CPY[cc][1] : 0, ins: insLen, ds: -1 };
        if (cpyLen === 0 && ic < 8) sym = ic * 8; /* سلول ۰: فاصلهٔ ضمنی، فقط برای درج پایانی */
        else sym = BR_CELL[ic >> 3][cc >> 3] * 64 + (ic & 7) * 8 + (cc & 7);
        c.sym = sym; cmdF[sym]++;
        if (cpyLen > 0) { var v = dist + 3, nb = 31 - Math.clz32(v) - 1, hc = (v >> nb) & 1; c.ds = 16 + 2 * (nb - 1) + hc; c.de = v & ((1 << nb) - 1); c.db = nb; dstF[c.ds]++; }
        return c;
      }
      for (i = 0; i < nc; i++) cmds.push(cmdOf(cI[i], cC[i], cD[i]));
      if (hasTail) cmds.push(cmdOf(lits.length - sumI, 0, 0));
      var mlen = ce - cs, nib = (mlen - 1) < 65536 ? 4 : (mlen - 1) < 1048576 ? 5 : 6;
      W.w(isLast ? 1 : 0, 1); if (isLast) W.w(0, 1);
      W.w(nib - 4, 2); W.w(mlen - 1, nib * 4);
      if (!isLast) W.w(0, 1);
      W.w(0, 1); W.w(0, 1); W.w(0, 1); /* NBLTYPESL/I/D = 1 */
      W.w(0, 2); W.w(0, 4);            /* NPOSTFIX = 0، NDIRECT = 0 */
      W.w(0, 2);                       /* حالت زمینهٔ نوع بلوک ادبی */
      W.w(0, 1); W.w(0, 1);            /* NTREESL = 1، NTREESD = 1 */
      var litL = brHuffLens(litF, 15), cmdL = brHuffLens(cmdF, 15), dstL = brHuffLens(dstF, 15);
      var single = function (L, F) { var k = 0, s = 0; for (var q = 0; q < F.length; q++) if (F[q]) { k++; s = q; } if (k === 1) L[s] = 1; return k <= 1; }; /* الفبای تک‌نمادی: کد ساده، صفر بیت برای هر نماد */
      var oneLit = single(litL, litF), oneCmd = single(cmdL, cmdF), oneDst = single(dstL, dstF);
      brWriteTree(W, litL, 8); brWriteTree(W, cmdL, 10); brWriteTree(W, dstL, 6);
      var litC = brCanon(litL), cmdC = brCanon(cmdL), dstC = brCanon(dstL), li = 0;
      for (i = 0; i < cmds.length; i++) {
        var c = cmds[i];
        if (!oneCmd) W.w(cmdC[c.sym], cmdL[c.sym]);
        W.w(c.ie, BR_INS[c.ic][0]); if (c.ds >= 0) W.w(c.ce, BR_CPY[c.cc][0]); else W.w(0, BR_CPY[c.cc][0]);
        for (var k = 0; k < c.ins; k++) { var b = lits[li++]; if (!oneLit) W.w(litC[b], litL[b]); }
        if (c.ds >= 0) { if (!oneDst) W.w(dstC[c.ds], dstL[c.ds]); W.w(c.de, c.db); }
      }
    }
    return W.done();
  }
  FS.brotli = { compress: brCompress };
  function toWoff2(ttf) {
    var T = FS.sfnt.readTables(ttf).tables, tags = Object.keys(T).sort();
    var gi = tags.indexOf('glyf'), li = tags.indexOf('loca'); if (gi >= 0 && li >= 0) { tags.splice(li, 1); tags.splice(tags.indexOf('glyf') + 1, 0, 'loca'); }
    var dir = [], sfntSize = 12 + 16 * tags.length, blob = [];
    tags.forEach(function (t) {
      var idx = W2_TAGS.indexOf(t), flags = idx >= 0 ? idx : 63;
      if (t === 'glyf' || t === 'loca') flags |= 0xC0;
      var d = [flags]; if (idx < 0) d.push(t.charCodeAt(0), t.charCodeAt(1), t.charCodeAt(2), t.charCodeAt(3));
      b128(T[t].length).forEach(function (b) { d.push(b); });
      dir.push(Uint8Array.from(d)); blob.push(T[t]); sfntSize += pad4(T[t].length);
    });
    var raw = concat(blob), dirBytes = concat(dir), comp = brCompress(raw), stored = brotliStored(raw), hdr = 48; if (stored.length < comp.length) comp = stored; /* داده‌های فشرده‌نشدنی: حالت ذخیره‌شده کوچک‌تر است */
    var total = pad4(hdr + dirBytes.length + comp.length);
    var out = new Uint8Array(total), dv = new DataView(out.buffer);
    dv.setUint32(0, 0x774F4632); dv.setUint32(4, (function (u) { return (u[0] << 24 | u[1] << 16 | u[2] << 8 | u[3]) >>> 0; })(ttf instanceof Uint8Array ? ttf : new Uint8Array(ttf))); dv.setUint32(8, total); dv.setUint16(12, tags.length); dv.setUint32(16 - 0 + 4 - 4 + 4, 0);
    dv.setUint32(16, 0); dv.setUint32(20, 0);
    out.fill(0, 12, 48); dv.setUint16(12, tags.length); dv.setUint32(16, sfntSize); dv.setUint32(20, comp.length); dv.setUint16(24, 1); dv.setUint16(26, 0);
    out.set(dirBytes, hdr); out.set(comp, hdr + dirBytes.length);
    dv.setUint32(8, total);
    return out;
  }

  /* ---------- EOT (مرورگرهای قدیمی) ---------- */
  function toEot(ttf, font) {
    function nm(id) { var r = font.names.filter(function (x) { return x.nid === id && x.pid === 3; }); return (r[0] && r[0].str) || ''; }
    function u16(s) { var b = new Uint8Array(s.length * 2); for (var i = 0; i < s.length; i++) { b[i * 2] = s.charCodeAt(i) & 255; b[i * 2 + 1] = s.charCodeAt(i) >> 8; } return b; }
    var fam = u16(nm(1)), sty = u16(nm(2)), ver = u16(nm(5)), full = u16(nm(4)), o = font.os2;
    var hdrLen = 82 + 2 + fam.length + 2 + 2 + sty.length + 2 + 2 + ver.length + 2 + 2 + full.length + 2 + 2, out = new Uint8Array(hdrLen + ttf.length), dv = new DataView(out.buffer, 0, hdrLen);
    dv.setUint32(0, out.length, true); dv.setUint32(4, ttf.length, true); dv.setUint32(8, 0x00020001, true); dv.setUint32(12, 0, true);
    for (var i = 0; i < 10; i++) out[16 + i] = o.panose[i] || 0;
    out[26] = 1; out[27] = (font.head.macStyle & 2) ? 1 : 0; dv.setUint32(28, o.weight, true); dv.setUint16(32, o.fsType, true); dv.setUint16(34, 0x504C, true);
    for (var u = 0; u < 4; u++) dv.setUint32(36 + u * 4, o.unicodeRange[u] || 0, true);
    dv.setUint32(52, o.codePage[0], true); dv.setUint32(56, o.codePage[1], true);
    var T = FS.sfnt.readTables(ttf).tables; dv.setUint32(60, new DataView(T.head.buffer, T.head.byteOffset).getUint32(8), true);
    var p = 80; dv.setUint16(p, 0, true); p += 2;
    [fam, sty, ver, full].forEach(function (b) { dv.setUint16(p, b.length, true); p += 2; out.set(b, p); p += b.length; dv.setUint16(p, 0, true); p += 2; });
    dv.setUint16(p, 0, true); p += 2;
    out.set(ttf, hdrLen);
    return out;
  }

  /* ---------- هندسه ---------- */
  function explicit(c) {
    var n = c.length, res = [];
    for (var i = 0; i < n; i++) { var a = c[i], b = c[(i + 1) % n]; res.push(a); if (!a.on && !b.on) res.push({ x: (a.x + b.x) / 2, y: (a.y + b.y) / 2, on: true }); }
    return res;
  }
  function rotateToOn(c) { var k = -1; for (var i = 0; i < c.length; i++) if (c[i].on) { k = i; break; } if (k < 0) return null; return c.slice(k).concat(c.slice(0, k)); }
  function normalized(c) { return rotateToOn(explicit(c)); }
  function pathD(contours, flipY, ox, oy, sc) {
    var d = '', s = sc || 1; ox = ox || 0; oy = oy || 0;
    function X(v) { return +(ox + v * s).toFixed(2); } function Y(v) { return +(oy + (flipY ? -v : v) * s).toFixed(2); }
    contours.forEach(function (c0) {
      var c = normalized(c0); if (!c || c.length < 2) return;
      d += 'M' + X(c[0].x) + ' ' + Y(c[0].y); var n = c.length, i = 1;
      while (i <= n) { var p = c[i % n]; if (p.on) { d += 'L' + X(p.x) + ' ' + Y(p.y); i++; } else { var q = c[(i + 1) % n]; d += 'Q' + X(p.x) + ' ' + Y(p.y) + ' ' + X(q.x) + ' ' + Y(q.y); i += 2; } }
      d += 'Z';
    });
    return d;
  }
  function toSvgFont(font) {
    function nm(id) { var r = font.names.filter(function (x) { return x.nid === id && x.pid === 3; }); return (r[0] && r[0].str) || 'Font'; }
    var esc = function (s) { return s.replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); };
    var s = '<?xml version="1.0" standalone="no"?>\n<svg xmlns="http://www.w3.org/2000/svg"><defs>\n<font id="' + esc(nm(6)) + '" horiz-adv-x="' + (font.glyphs[0] ? font.glyphs[0].adv : font.upm) + '">\n<font-face font-family="' + esc(nm(1)) + '" units-per-em="' + font.upm + '" ascent="' + font.hhea.asc + '" descent="' + font.hhea.desc + '"/>\n';
    font.glyphs.forEach(function (g, i) {
      var d = pathD(g.contours, false);
      if (i === 0) { s += '<missing-glyph horiz-adv-x="' + g.adv + '" d="' + d + '"/>\n'; return; }
      (g.unicodes.length ? g.unicodes : [null]).slice(0, 1).forEach(function (u) {
        if (u === null || u < 0x20 || (u >= 0xD800 && u <= 0xDFFF) || u === 0xFFFE || u === 0xFFFF || u > 0x10FFFF) return;
        s += '<glyph glyph-name="' + esc(g.name) + '" unicode="&#x' + u.toString(16) + ';" horiz-adv-x="' + g.adv + '" d="' + d + '"/>\n';
      });
    });
    return enc.encode(s + '</font></defs></svg>\n');
  }

  /* ---------- ZIP (ذخیره‌بدون‌فشرده) ---------- */
  var crcT = null;
  function crc32(u8) { if (!crcT) { crcT = new Uint32Array(256); for (var n = 0; n < 256; n++) { var c = n; for (var k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1; crcT[n] = c >>> 0; } } var c2 = 0xFFFFFFFF; for (var i = 0; i < u8.length; i++) c2 = crcT[(c2 ^ u8[i]) & 255] ^ (c2 >>> 8); return (c2 ^ 0xFFFFFFFF) >>> 0; }
  function makeZip(files) {
    var parts = [], cd = [], off = 0;
    files.forEach(function (f) {
      var nameB = enc.encode(f.name), data = typeof f.data === 'string' ? enc.encode(f.data) : f.data, crc = crc32(data);
      var h = new Uint8Array(30 + nameB.length), dv = new DataView(h.buffer);
      dv.setUint32(0, 0x04034b50, true); dv.setUint16(4, 20, true); dv.setUint16(6, 0x0800, true); dv.setUint32(14, crc, true); dv.setUint32(18, data.length, true); dv.setUint32(22, data.length, true); dv.setUint16(26, nameB.length, true); h.set(nameB, 30);
      var c = new Uint8Array(46 + nameB.length), cv = new DataView(c.buffer);
      cv.setUint32(0, 0x02014b50, true); cv.setUint16(4, 20, true); cv.setUint16(6, 20, true); cv.setUint16(8, 0x0800, true); cv.setUint32(16, crc, true); cv.setUint32(20, data.length, true); cv.setUint32(24, data.length, true); cv.setUint16(28, nameB.length, true); cv.setUint32(42, off, true); c.set(nameB, 46);
      parts.push(h, data); cd.push(c); off += h.length + data.length;
    });
    var cdBytes = concat(cd), end = new Uint8Array(22), ev = new DataView(end.buffer);
    ev.setUint32(0, 0x06054b50, true); ev.setUint16(8, files.length, true); ev.setUint16(10, files.length, true); ev.setUint32(12, cdBytes.length, true); ev.setUint32(16, off, true);
    return concat(parts.concat([cdBytes, end]));
  }

  /* ---------- بستهٔ وب‌فونت و اندروید ---------- */
  function slug(s) { return (s || 'font').replace(/[^A-Za-z0-9]+/g, '-').replace(/^-|-$/g, '').toLowerCase() || 'font'; }
  function famName(font) { var r = font.names.filter(function (x) { return x.nid === 1 && x.pid === 3; }); return (r[0] && r[0].str) || 'MyFont'; }
  async function buildWebPackage(font, ttf, sample) {
    var base = slug(famName(font)), fam = famName(font);
    var woff = await toWoff(ttf), woff2 = toWoff2(ttf), eot = toEot(ttf, font), svg = toSvgFont(font);
    var css = '@font-face {\n  font-family: "' + fam + '";\n  src: url("' + base + '.eot");\n  src: url("' + base + '.eot?#iefix") format("embedded-opentype"),\n       url("' + base + '.woff2") format("woff2"),\n       url("' + base + '.woff") format("woff"),\n       url("' + base + '.ttf") format("truetype"),\n       url("' + base + '.svg#' + base + '") format("svg");\n  font-weight: ' + font.os2.weight + ';\n  font-style: ' + ((font.head.macStyle & 2) ? 'italic' : 'normal') + ';\n  font-display: swap;\n}\n';
    var useW2 = woff2.length < woff.length; /* اگر WOFF2 از WOFF بزرگ‌تر شد (فونت‌های بسیار کوچک/فشرده‌نشدنی) در بسته نمی‌آید */
    if (!useW2) css = css.replace(/ *url\("[^"]*\.woff2"\) format\("woff2"\),\n/, '');
    var html = '<!doctype html><html lang="fa" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>' + fam + '</title><link rel="stylesheet" href="' + base + '.css"><style>body{font-family:"' + fam + '",sans-serif;font-size:28px;padding:24px;line-height:1.8}</style></head><body><p contenteditable="true">' + (sample || 'نمونهٔ متن — The quick brown fox — ۰۱۲۳۴۵۶۷۸۹') + '</p></body></html>';
    return makeZip([{ name: base + '.ttf', data: ttf }, { name: base + '.woff', data: woff }].concat(useW2 ? [{ name: base + '.woff2', data: woff2 }] : []).concat([{ name: base + '.eot', data: eot }, { name: base + '.svg', data: svg }, { name: base + '.css', data: css }, { name: 'demo.html', data: html }]));
  }
  function buildAndroidPackage(font, ttf) {
    var base = slug(famName(font)).replace(/-/g, '_'), fam = famName(font);
    var xml = '<?xml version="1.0" encoding="utf-8"?>\n<font-family xmlns:android="http://schemas.android.com/apk/res/android">\n    <font android:font="@font/' + base + '" android:fontStyle="' + ((font.head.macStyle & 2) ? 'italic' : 'normal') + '" android:fontWeight="' + font.os2.weight + '" />\n</font-family>\n';
    var readme = 'استفادهٔ پروژهٔ اندروید\n=======================\n۱) پوشهٔ res/font را در app/src/main/res کپی کنید.\n۲) XML:   android:fontFamily="@font/' + base + '_family"\n۳) Compose: val ' + base + ' = FontFamily(Font(R.font.' + base + '))\n';
    return makeZip([{ name: 'res/font/' + base + '.ttf', data: ttf }, { name: 'res/font/' + base + '_family.xml', data: xml }, { name: 'README.txt', data: readme }]);
  }

  /* ---------- پروژه (.dfproj) ---------- */
  function b64(u8) { var s = '', st = 0x8000; for (var i = 0; i < u8.length; i += st) s += String.fromCharCode.apply(null, u8.subarray(i, i + st)); return btoa(s); }
  function unb64(s) { var b = atob(s), o = new Uint8Array(b.length); for (var i = 0; i < b.length; i++) o[i] = b.charCodeAt(i); return o; }
  function saveProject(font, meta) {
    var o = {
      format: 'dabireh-font-project', version: 1, colorDefs: font.colorDefs || null, autoCalt: font.autoCalt || null, savedAt: new Date().toISOString(), meta: meta || {},
      upm: font.upm, head: font.head, hhea: font.hhea, os2: font.os2, post: font.post, names: font.names, uvs: font.uvs || [], flavor: font.flavor, ownKern: font.ownKern || null,
      origGlyphCount: font.origGlyphCount, origIds: font.origIds || null, reordered: !!font.reordered, origNames: font.origNames,
      glyphs: font.glyphs.map(function (g) { var f = []; g.contours.forEach(function (c) { f.push(c.map(function (p) { return [p.x, p.y, p.on ? 1 : 0]; })); }); var r = { n: g.name, a: g.adv, u: g.unicodes, c: f }; if (FS.cubic) { var cb = FS.cubic.pack(g); if (cb) r.cb = cb; } return r; }),
      extra: {}
    };
    Object.keys(font.extra).forEach(function (t) { o.extra[t] = b64(font.extra[t]); });
    return enc.encode(JSON.stringify(o));
  }
  function loadProject(u8) {
    var o = JSON.parse(dec.decode(u8));
    if (o.format !== 'dabireh-font-project') throw new Error('پروژهٔ معتبر نیست');
    var font = {
      upm: o.upm, head: o.head, hhea: o.hhea, os2: o.os2, post: o.post, names: o.names, flavor: o.flavor || 'ttf', ownKern: o.ownKern || null, extra: {}, warnings: [],
      origGlyphCount: o.origGlyphCount, origIds: o.origIds, reordered: !!o.reordered, origNames: o.origNames || [],
      glyphs: o.glyphs.map(function (g) { var r = { name: g.n, adv: g.a, unicodes: g.u || [], contours: g.c.map(function (c) { return c.map(function (p) { return { x: p[0], y: p[1], on: !!p[2] }; }); }) }; if (g.cb && FS.cubic) FS.cubic.unpack(r, g.cb); return r; })
    };
    Object.keys(o.extra || {}).forEach(function (t) { font.extra[t] = unb64(o.extra[t]); });
    if (o.colorDefs && o.colorDefs.palette) font.colorDefs = o.colorDefs;
    if (o.autoCalt) font.autoCalt = o.autoCalt;
    font.uvs = o.uvs || [];
    font.snapshot = font.glyphs.map(function (g) { return JSON.parse(JSON.stringify(g.contours)); });
    return { font: font, meta: o.meta || {} };
  }

  /* ---------- ورودی هوشمند ---------- */
  function looksSfnt(u8, o) {
    if (o + 12 > u8.length) return false;
    var s = String.fromCharCode(u8[o], u8[o + 1], u8[o + 2], u8[o + 3]), nt = (u8[o + 4] << 8) | u8[o + 5];
    if (!(s === '\0\x01\0\0' || s === 'OTTO' || s === 'true' || s === 'wOFF')) return false;
    if (nt < 4 || nt > 80) return false;
    var sr = 1; while (sr * 2 <= nt) sr *= 2;
    return s === 'wOFF' ? true : (((u8[o + 6] << 8) | u8[o + 7]) === sr * 16);
  }
  async function scanEmbedded(u8) {
    for (var o = 0; o < u8.length - 12; o++) if (u8[o] <= 0x77 && (u8[o] === 0 || u8[o] === 0x4F || u8[o] === 0x74 || u8[o] === 0x77) && looksSfnt(u8, o)) return u8.subarray(o);
    var tried = 0;
    for (o = 0; o < u8.length - 6 && tried < 60; o++) {
      if (u8[o] === 0x78 && (u8[o + 1] === 0x9C || u8[o + 1] === 0xDA || u8[o + 1] === 0x01 || u8[o + 1] === 0x5E)) {
        tried++;
        try { var d = await stream('deflate', 'd', u8.subarray(o)); var r = await scanEmbeddedRaw(d); if (r) return r; } catch (e) { (typeof FS !== 'undefined' && FS.swallow) && FS.swallow('export.js', e); }
      }
    }
    return null;
  }
  function scanEmbeddedRaw(u8) { for (var o = 0; o < u8.length - 12; o++) if (looksSfnt(u8, o)) return u8.subarray(o); return null; }

  /* name: نام فایل. نتیجه: {font, meta, via} */
  async function openAny(u8, name) {
    var low = (name || '').toLowerCase();
    var head = String.fromCharCode(u8[0], u8[1], u8[2], u8[3]);
    if (low.endsWith('.dfproj') || (u8[0] === 0x7B && dec.decode(u8.subarray(0, 80)).indexOf('dabireh-font-project') > 0)) { var p = loadProject(u8); return { font: p.font, meta: p.meta, via: 'project' }; }
    if (head === 'wOF2') throw new Error('WOFF2 فشرده‌شده با Brotli را نمی‌توان باز کرد؛ فایل TTF/OTF/WOFF همان فونت را باز کنید.');
    if (head === 'wOFF') return { font: FS.sfnt.loadFont(await fromWoff(u8)), via: 'woff' };
    if (looksSfnt(u8, 0) || head === 'ttcf') return { font: FS.sfnt.loadFont(u8), via: 'sfnt' };
    var emb = await scanEmbedded(u8);
    if (emb) { var e2 = String.fromCharCode(emb[0], emb[1], emb[2], emb[3]) === 'wOFF' ? await fromWoff(emb) : emb; var f = FS.sfnt.loadFont(e2); f.warnings.push('فونت از داخل فایل ' + (name || '') + ' بیرون کشیده شد (قالب پروژهٔ اختصاصی ممکن است تنظیمات اضافه‌ای داشته باشد که منتقل نمی‌شود).'); return { font: f, via: 'embedded' }; }
    throw new Error('این قالب شناخته نشد. قالب‌های پشتیبانی‌شده: TTF، OTF، TTC، WOFF، پروژهٔ .dfproj، و فایل‌هایی که فونت داخلشان ذخیره شده (مثل برخی .fcp).');
  }

  FS.io = { toWoff: toWoff, fromWoff: fromWoff, toWoff2: toWoff2, toEot: toEot, toSvgFont: toSvgFont, makeZip: makeZip, buildWebPackage: buildWebPackage, buildAndroidPackage: buildAndroidPackage, saveProject: saveProject, loadProject: loadProject, openAny: openAny, crc32: crc32, famName: famName, slug: slug };
  FS.geom = { explicit: explicit, normalized: normalized, pathD: pathD };
  if (typeof module !== 'undefined') module.exports = FS;
})(typeof window !== 'undefined' ? window : globalThis);
