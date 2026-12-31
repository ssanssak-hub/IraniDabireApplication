/* TrueType Step Debugger 3.0.0 — مفسر کامل دستورهای TrueType (مدل رفتاری FreeType، مفسر نسخهٔ ۳۵) با اجرای گام‌به‌گام
   FS.ttdbg.Machine(ctx, ppem): fpgm ← prep ← برنامهٔ گلیف؛ step / stepOver / stepOut / run / goto (برگشت با اجرای دوباره)
   ctx = { upm, fpgm, prep, cvt:[FUnit], maxp:{storage,fdefs,idefs,stack,twilight}, glyph(gi)→{pts:[{x,y,on}], ends:[…], instr, adv, lsb, xMin,…} } */
(function (root) {
'use strict';
var FS = root.FS = root.FS || {};
var ON = 1, TOUCH_X = 8, TOUCH_Y = 16, R_FPGM = 1, R_PREP = 2, R_GLYPH = 3;

/* ---------- ریاضی ثابت‌ممیز FreeType ---------- */
function sgn(a) { return a < 0 ? -1 : 1; }
function mulFix(a, b) { var s = sgn(a) * sgn(b); a = Math.abs(a); b = Math.abs(b); return s * Math.floor((a * b + 0x8000) / 65536); }
function mulDiv(a, b, c) { var s = sgn(a) * sgn(b) * sgn(c); a = Math.abs(a); b = Math.abs(b); c = Math.abs(c); return c > 0 ? s * Math.floor((a * b + (c >> 1)) / c) : s * 0x7FFFFFFF; }
function mulDivNR(a, b, c) { var s = sgn(a) * sgn(b) * sgn(c); a = Math.abs(a); b = Math.abs(b); c = Math.abs(c); return c > 0 ? s * Math.floor(a * b / c) : s * 0x7FFFFFFF; }
function divFix(a, b) { var s = sgn(a) * sgn(b); a = Math.abs(a); b = Math.abs(b); return b === 0 ? s * 0x7FFFFFFF : s * Math.floor((a * 65536 + (b >> 1)) / b); }
function sh14(p) { return p >= 0 ? Math.floor((p + 0x2000) / 16384) : -Math.floor((-p + 0x2000) / 16384); }
function mulFix14(a, b) { return sh14(a * b); }
function dot14(ax, ay, bx, by) { return sh14(ax * bx + ay * by); }
function pixRound(x) { return (x + 32) & -64; } function pixFloor(x) { return x & -64; } function pixCeil(x) { return (x + 63) & -64; } function padRound(x, n) { return (x + (n >> 1)) & -n; }
function i32(v) { return v | 0; }

function normLen(x_, y_) { /* FT_Vector_NormLen */
  var sx = x_ < 0 ? -1 : 1, sy = y_ < 0 ? -1 : 1, x = Math.abs(x_) >>> 0, y = Math.abs(y_) >>> 0;
  if (x === 0) return [0, y > 0 ? sy * 0x10000 : 0]; if (y === 0) return [x > 0 ? sx * 0x10000 : 0, 0];
  var l = (x > y ? x + (y >>> 1) : y + (x >>> 1)) >>> 0, shift = 31 - (31 - Math.clz32(l));
  shift = 31 - (31 - Math.clz32(l)); shift -= 15 + (l >= (0xAAAAAAAA >>> shift) ? 1 : 0);
  if (shift > 0) { x = (x << shift) >>> 0; y = (y << shift) >>> 0; l = (x > y ? x + (y >>> 1) : y + (x >>> 1)) >>> 0; }
  else { x = x >>> (-shift); y = y >>> (-shift); l = l >>> (-shift); }
  var b = 0x10000 - (l | 0), xs = x | 0, ys = y | 0, u, v, z;
  do {
    u = (xs + (Math.imul(xs, b) >> 16)) >>> 0; v = (ys + (Math.imul(ys, b) >> 16)) >>> 0;
    z = -((Math.imul(u, u) + Math.imul(v, v)) | 0); z = Math.trunc(z / 0x200);
    z = Math.trunc(Math.imul(z, (0x10000 + b) >> 8) / 0x10000); b += z;
  } while (z > 0);
  return [sx < 0 ? -u : u, sy < 0 ? -v : v];
}
function normalize(vx, vy) { if (vx === 0 && vy === 0) return null; var r = normLen(vx, vy); return [Math.trunc(r[0] / 4), Math.trunc(r[1] / 4)]; }

/* ---------- طول دستورها ---------- */
var OPLEN = new Array(256);
(function () { for (var i = 0; i < 256; i++) OPLEN[i] = 1; OPLEN[0x40] = -1; OPLEN[0x41] = -2; for (i = 0xB0; i <= 0xB7; i++) OPLEN[i] = 2 + (i - 0xB0); for (i = 0xB8; i <= 0xBF; i++) OPLEN[i] = 3 + (i - 0xB8) * 2; })();
function opLength(code, ip) { var o = code[ip], l = OPLEN[o]; if (l >= 0) return l; if (ip + 1 >= code.length) return 1; return l === -1 ? 2 + code[ip + 1] : 2 + 2 * code[ip + 1]; }

/* ---------- ماشین ---------- */
function Zone(n) { return { n: n, ox: new Array(n).fill(0), oy: new Array(n).fill(0), cx: new Array(n).fill(0), cy: new Array(n).fill(0), ux: new Array(n).fill(0), uy: new Array(n).fill(0), tags: new Array(n).fill(0), ends: [] }; }
function defaultGS() { return { rp0: 0, rp1: 0, rp2: 0, dx: 0x4000, dy: 0, px: 0x4000, py: 0, fx: 0x4000, fy: 0, loop: 1, minDist: 64, round: 1, autoFlip: true, cvCutIn: 68, swCutIn: 0, swValue: 0, deltaBase: 9, deltaShift: 3, instCtrl: 0, scanCtrl: 0, scanType: 0, gep0: 1, gep1: 1, gep2: 1 }; }

function Machine(ctx, ppem, opts) {
  opts = opts || {}; this.ctx = ctx; this.ppem = ppem; this.upm = ctx.upm; this.opts = opts;
  this.scale = divFix(ppem * 64, ctx.upm); this.version = opts.version || 35; this.grayscale = opts.grayscale !== false;
  var mp = ctx.maxp || {}; this.storage = new Array(Math.max(mp.storage || 0, 1)).fill(0);
  this.cvt = (ctx.cvt || []).map(function (v) { return 0; }); var self = this; (ctx.cvt || []).forEach(function (v, i) { self.cvt[i] = mulFix(v, self.scale); });
  this.twilight = Zone((mp.twilight || 0) + 4); this.pts = Zone(0); this.defs = {}; this.idefs = {};
  this.stackSize = (mp.stack || 256) + 32; this.stack = []; this.GS = defaultGS(); this.defGS = defaultGS(); this.codes = { 1: ctx.fpgm || new Uint8Array(0), 2: ctx.prep || new Uint8Array(0), 3: new Uint8Array(0) };
  this.range = 0; this.code = this.codes[3]; this.ip = 0; this.callStack = []; this.steps = 0; this.done = true; this.error = null; this.halted = ''; this.log = [];
  this.compFn(); this.zp0 = this.pts; this.zp1 = this.pts; this.zp2 = this.pts;
}
var M = Machine.prototype;
M.compFn = function () { var G = this.GS; if (G.fx === 0x4000) this.fdp = G.px; else if (G.fy === 0x4000) this.fdp = G.py; else this.fdp = (G.px * G.fx + G.py * G.fy) >> 14; if (Math.abs(this.fdp) < 0x400) this.fdp = 0x4000; };
M.zone = function (i) { return i === 0 ? this.twilight : this.pts; };
M.setZones = function () { this.zp0 = this.zone(this.GS.gep0); this.zp1 = this.zone(this.GS.gep1); this.zp2 = this.zone(this.GS.gep2); };
M.fail = function (msg) { this.error = msg; this.done = true; return false; };

/* ---------- رُند ---------- */
M.round = function (d) {
  var G = this.GS, v;
  switch (G.round) {
    case 0: if (d >= 0) { v = pixFloor(d) + 32; if (v < 0) v = 32; } else { v = -(pixFloor(-d) + 32); if (v > 0) v = -32; } return v;
    case 1: if (d >= 0) { v = pixRound(d); if (v < 0) v = 0; } else { v = -pixRound(-d); if (v > 0) v = 0; } return v;
    case 2: if (d >= 0) { v = padRound(d, 32); if (v < 0) v = 0; } else { v = -padRound(-d, 32); if (v > 0) v = 0; } return v;
    case 3: if (d >= 0) { v = pixFloor(d); if (v < 0) v = 0; } else { v = -pixFloor(-d); if (v > 0) v = 0; } return v;
    case 4: if (d >= 0) { v = pixCeil(d); if (v < 0) v = 0; } else { v = -pixCeil(-d); if (v > 0) v = 0; } return v;
    case 5: return d;
    case 6: { var P = this.sPeriod, Ph = this.sPhase, T = this.sThresh;
      if (d >= 0) { v = ((d - Ph + T) & -P); v += Ph; if (v < 0) v = Ph; } else { v = -(((T - Ph - d) & -P)); v -= Ph; if (v > 0) v = -Ph; } return v; }
    case 7: { var P7 = this.sPeriod, Ph7 = this.sPhase, T7 = this.sThresh;
      if (d >= 0) { v = Math.trunc((d - Ph7 + T7) / P7) * P7; v += Ph7; if (v < 0) v = Ph7; } else { v = -(Math.trunc((T7 - Ph7 - d) / P7) * P7); v -= Ph7; if (v > 0) v = -Ph7; } return v; }
  }
  return d;
};
M.roundNone = function (d) { return d; };
M.superRound = function (period0, sel) {
  var p = period0, ph, th;
  switch (sel & 0xC0) { case 0: p = period0 / 2; break; case 0x40: p = period0; break; case 0x80: p = period0 * 2; break; case 0xC0: p = period0; break; }
  switch (sel & 0x30) { case 0: ph = 0; break; case 0x10: ph = p / 4; break; case 0x20: ph = p / 2; break; default: ph = p * 3 / 4; }
  if ((sel & 0x0F) === 0) th = p - 1; else th = Math.trunc(((sel & 0x0F) - 4) * p / 8);
  this.sPeriod = Math.trunc(p) >> 8; this.sPhase = Math.trunc(ph) >> 8; this.sThresh = th >> 8;
};

/* ---------- تصویر و حرکت ---------- */
M.proj = function (dx, dy) { return dot14(dx, dy, this.GS.px, this.GS.py); };
M.dual = function (dx, dy) { return dot14(dx, dy, this.GS.dx, this.GS.dy); };
M.move = function (z, p, dist) { var G = this.GS, v = G.fx; if (v !== 0) { z.cx[p] = i32(z.cx[p] + mulDiv(dist, v, this.fdp)); z.tags[p] |= TOUCH_X; } v = G.fy; if (v !== 0) { z.cy[p] = i32(z.cy[p] + mulDiv(dist, v, this.fdp)); z.tags[p] |= TOUCH_Y; } };
M.moveOrig = function (z, p, dist) { var G = this.GS, v = G.fx; if (v !== 0) z.ox[p] = i32(z.ox[p] + mulDiv(dist, v, this.fdp)); v = G.fy; if (v !== 0) z.oy[p] = i32(z.oy[p] + mulDiv(dist, v, this.fdp)); };
M.moveZp2 = function (p, dx, dy, touch) { var G = this.GS, z = this.zp2; if (G.fx !== 0) { z.cx[p] += dx; if (touch) z.tags[p] |= TOUCH_X; } if (G.fy !== 0) { z.cy[p] += dy; if (touch) z.tags[p] |= TOUCH_Y; } };
M.dispOf = function (isRp1) { var G = this.GS, z, p; if (isRp1) { z = this.zp0; p = G.rp1; } else { z = this.zp1; p = G.rp2; } var d = this.proj(z.cx[p] - z.ox[p], z.cy[p] - z.oy[p]); return { dx: mulDiv(d, G.fx, this.fdp), dy: mulDiv(d, G.fy, this.fdp), z: z, p: p }; };

/* ---------- آماده‌سازی و اجرا ---------- */
M.start = function (range, code, resetGS) {
  this.range = range; this.code = code; this.codes[range] = code; this.ip = 0; this.callStack = []; this.stack = []; this.steps = 0; this.done = false; this.error = null; this.halted = '';
  if (resetGS) { this.GS = JSON.parse(JSON.stringify(resetGS)); this.GS.rp0 = this.GS.rp1 = this.GS.rp2 = 0; this.GS.gep0 = this.GS.gep1 = this.GS.gep2 = 1; this.GS.px = this.GS.dx = this.GS.fx = 0x4000; this.GS.py = this.GS.dy = this.GS.fy = 0; this.GS.round = 1; this.GS.loop = 1; }
  this.compFn(); this.setZones();
};
M.runAll = function (range, code, resetGS, max) { this.start(range, code, resetGS); var n = 0; while (!this.done && n++ < (max || 2000000)) this.step(); return !this.error; };
M.prepare = function () {
  /* fpgm: تعریف تابع‌ها؛ prep: GS و cvt و twilight */
  var ok = true; this.GS = defaultGS();
  if (this.codes[1].length) { this.runAll(R_FPGM, this.codes[1], defaultGS()); if (this.error) { this.fpgmError = this.error; ok = false; } }
  this.twilight = Zone((this.ctx.maxp && this.ctx.maxp.twilight || 0) + 4); this.storage.fill(0);
  var pcv = this.ctx.cvt || [], self = this; this.cvt = pcv.map(function (v) { return mulFix(v, self.scale); });
  this.pts = Zone(0); this.setZones();
  if (this.codes[2].length) { this.runAll(R_PREP, this.codes[2], defaultGS()); if (this.error) { this.prepError = this.error; ok = false; } }
  this.defGS = JSON.parse(JSON.stringify(this.GS)); if (this.GS.instCtrl & 2) this.defGS = defaultGS();
  this.prepGS = JSON.parse(JSON.stringify(this.GS)); this.prepCvt = this.cvt.slice(); this.prepStorage = this.storage.slice(); this.prepTwilight = JSON.parse(JSON.stringify(this.twilight));
  return ok;
};
M.loadGlyph = function (gi) {
  var g = this.ctx.glyph(gi); if (!g) return false; var n = g.pts.length + 4, z = Zone(n), s = this.scale, i;
  for (i = 0; i < g.pts.length; i++) { z.ux[i] = g.pts[i].x; z.uy[i] = g.pts[i].y; z.tags[i] = g.pts[i].on ? ON : 0; }
  var pp1x = g.xMin - g.lsb, pp2x = pp1x + g.adv, asc = this.ctx.ascender || this.upm * 0.8, desc = this.ctx.descender || -this.upm * 0.2;
  z.ux[n - 4] = pp1x; z.uy[n - 4] = 0; z.ux[n - 3] = pp2x; z.uy[n - 3] = 0; z.ux[n - 2] = pp1x; z.uy[n - 2] = g.yMax + (asc - g.yMax); z.ux[n - 1] = pp1x; z.uy[n - 1] = desc;
  for (i = 0; i < n; i++) { z.ox[i] = z.cx[i] = mulFix(z.ux[i], s); z.oy[i] = z.cy[i] = mulFix(z.uy[i], s); }
  z.ends = g.ends.slice(); z.nReal = g.pts.length;
  /* phantom: گرد کردن مثل TT_Hint_Glyph (org دست‌نخورده) */
  z.cx[n - 4] = pixRound(z.cx[n - 4]); z.cx[n - 3] = pixRound(z.cx[n - 3]); z.cy[n - 2] = pixRound(z.cy[n - 2]); z.cy[n - 1] = pixRound(z.cy[n - 1]);
  this.pts = z; this.glyphInstr = g.instr || new Uint8Array(0); this.glyphInfo = g;
  if (this.prepCvt) { this.cvt = this.prepCvt.slice(); this.storage = this.prepStorage.slice(); this.twilight = JSON.parse(JSON.stringify(this.prepTwilight)); }
  this.start(R_GLYPH, this.glyphInstr, this.defGS); this.setZones();
  this.pointsBefore = { cx: z.cx.slice(), cy: z.cy.slice() };
  if ((this.prepGS && this.prepGS.instCtrl & 1)) { this.done = true; this.halted = 'glyph instructions disabled (INSTCTRL)'; }
  return true;
};
M.snapshot = function () { var z = this.pts; return { cx: z.cx.slice(), cy: z.cy.slice(), tags: z.tags.slice(), stack: this.stack.slice(), cvt: this.cvt.slice(), storage: this.storage.slice(), tw: { cx: this.twilight.cx.slice(), cy: this.twilight.cy.slice() } }; };

/* ---------- حلقهٔ اجرا ---------- */
M.pop = function () { if (!this.stack.length) { if (this.opts.pedantic) { this.fail('Too few arguments'); } return 0; } return this.stack.pop(); };
M.args = function (n) { var a = new Array(n); for (var i = n - 1; i >= 0; i--) a[i] = this.pop(); return a; };
M.push = function (v) { if (this.stack.length >= this.stackSize) { this.fail('Stack overflow'); return; } this.stack.push(v | 0); };
M.skipCode = function () { this.ip += this.length; if (this.ip < this.code.length) { this.opcode = this.code[this.ip]; this.length = opLength(this.code, this.ip); if (this.ip + this.length <= this.code.length) return true; } return this.fail('Code overflow'); };
M.gotoRange = function (range, ip) { this.range = range; this.code = this.codes[range]; this.ip = ip; };
M.callDef = function (def, count) { if (this.callStack.length >= 32) return this.fail('Stack overflow (call depth)'); this.callStack.push({ range: this.range, ip: this.ip + 1, count: count, def: def }); this.gotoRange(def.range, def.start); this.stepIns = false; };

M.step = function () {
  if (this.done) return false; var code = this.code;
  if (this.ip >= code.length) { if (this.callStack.length > 0) return this.fail('Code overflow'); this.done = true; return false; }
  this.opcode = code[this.ip]; this.length = opLength(code, this.ip); this.stepIns = true; this.lastIp = this.ip; this.lastRange = this.range;
  if (this.ip + this.length > code.length) return this.fail('Code overflow');
  this.steps++; this.exec(this.opcode);
  if (this.error) return false; if (this.stepIns) this.ip += this.length;
  if (this.ip >= this.code.length && this.callStack.length === 0 && !this.error) this.done = true;
  return !this.done;
};
M.stepOver = function (max) { var d = this.callStack.length, n = 0; max = max || 5e6; this.step(); while (!this.done && this.callStack.length > d && n++ < max) this.step(); };
M.stepOut = function (max) { var d = this.callStack.length, n = 0; max = max || 5e6; if (!d) { this.run(max); return; } while (!this.done && this.callStack.length >= d && n++ < max) this.step(); };
M.run = function (max, breaks) { var n = 0; max = max || 5e6; while (!this.done && n++ < max) { this.step(); if (breaks && !this.done && breaks[this.range + ':' + this.ip]) break; } };

M.exec = function (op) {
  var G = this.GS, a, i, p, z, d;
  if (op >= 0xB0 && op <= 0xB7) { var c = op - 0xB0 + 1; for (i = 0; i < c; i++) this.push(this.code[this.ip + 1 + i]); return; }
  if (op >= 0xB8 && op <= 0xBF) { var c2 = op - 0xB8 + 1; for (i = 0; i < c2; i++) this.push(((this.code[this.ip + 1 + 2 * i] << 8) | this.code[this.ip + 2 + 2 * i]) << 16 >> 16); return; }
  if (op >= 0xC0 && op <= 0xDF) { this.insMDRP(op); return; }
  if (op >= 0xE0) { this.insMIRP(op); return; }
  switch (op) {
    case 0x00: case 0x01: { var A = (op & 1) << 14, B = A ^ 0x4000; G.px = G.dx = G.fx = A; G.py = G.dy = G.fy = B; this.compFn(); return; }
    case 0x02: case 0x03: { var A2 = (op & 1) << 14, B2 = A2 ^ 0x4000; G.px = G.dx = A2; G.py = G.dy = B2; this.compFn(); return; }
    case 0x04: case 0x05: { var A3 = (op & 1) << 14, B3 = A3 ^ 0x4000; G.fx = A3; G.fy = B3; this.compFn(); return; }
    case 0x06: case 0x07: { a = this.args(2); var v = this.sxvtl(a[1], a[0], op); if (v) { G.px = G.dx = v[0]; G.py = G.dy = v[1]; this.compFn(); } return; }
    case 0x08: case 0x09: { a = this.args(2); var v2 = this.sxvtl(a[1], a[0], op); if (v2) { G.fx = v2[0]; G.fy = v2[1]; this.compFn(); } return; }
    case 0x0A: { a = this.args(2); var nv = normalize(a[0] << 16 >> 16, a[1] << 16 >> 16); if (nv) { G.px = G.dx = nv[0]; G.py = G.dy = nv[1]; } this.compFn(); return; }
    case 0x0B: { a = this.args(2); var nv2 = normalize(a[0] << 16 >> 16, a[1] << 16 >> 16); if (nv2) { G.fx = nv2[0]; G.fy = nv2[1]; } this.compFn(); return; }
    case 0x0C: this.push(G.px); this.push(G.py); return;
    case 0x0D: this.push(G.fx); this.push(G.fy); return;
    case 0x0E: G.fx = G.px; G.fy = G.py; this.compFn(); return;
    case 0x0F: this.insISECT(); return;
    case 0x10: G.rp0 = this.pop() & 0xFFFF; return; case 0x11: G.rp1 = this.pop() & 0xFFFF; return; case 0x12: G.rp2 = this.pop() & 0xFFFF; return;
    case 0x13: case 0x14: case 0x15: case 0x16: { var zi = this.pop(); if (zi !== 0 && zi !== 1) return this.fail('Invalid zone'); if (op === 0x13) G.gep0 = zi; else if (op === 0x14) G.gep1 = zi; else if (op === 0x15) G.gep2 = zi; else { G.gep0 = G.gep1 = G.gep2 = zi; } this.setZones(); return; }
    case 0x17: { var l = this.pop(); if (l < 0) return this.fail('Bad argument'); G.loop = Math.min(l, 0xFFFF); return; }
    case 0x18: G.round = 1; return; case 0x19: G.round = 0; return; case 0x3D: G.round = 2; return; case 0x7C: G.round = 4; return; case 0x7D: G.round = 3; return; case 0x7A: G.round = 5; return;
    case 0x76: this.superRound(0x4000, this.pop()); G.round = 6; return;
    case 0x77: this.superRound(0x2D41, this.pop()); G.round = 7; return;
    case 0x1A: G.minDist = this.pop(); return;
    case 0x1B: { var nIfs = 1; do { if (!this.skipCode()) return; if (this.opcode === 0x58) nIfs++; else if (this.opcode === 0x59) nIfs--; } while (nIfs !== 0); return; }
    case 0x58: { var cond = this.pop(); if (cond !== 0) return; var n2 = 1, out = false; do { if (!this.skipCode()) return; if (this.opcode === 0x58) n2++; else if (this.opcode === 0x1B) out = n2 === 1; else if (this.opcode === 0x59) { n2--; out = n2 === 0; } } while (!out); return; }
    case 0x59: return;
    case 0x1C: { var o = this.pop(); this.ip += o; if (o === 0 || this.ip < 0 || this.ip > this.code.length) return this.fail('Bad jump'); this.stepIns = false; return; }
    case 0x78: { a = this.args(2); if (a[1] !== 0) { this.ip += a[0]; if (a[0] === 0 || this.ip < 0 || this.ip > this.code.length) return this.fail('Bad jump'); this.stepIns = false; } return; }
    case 0x79: { a = this.args(2); if (a[1] === 0) { this.ip += a[0]; if (a[0] === 0 || this.ip < 0 || this.ip > this.code.length) return this.fail('Bad jump'); this.stepIns = false; } return; }
    case 0x1D: G.cvCutIn = this.pop(); return; case 0x1E: G.swCutIn = this.pop(); return; case 0x1F: G.swValue = mulFix(this.pop(), this.scale); return;
    case 0x20: { var t = this.pop(); this.push(t); this.push(t); return; } case 0x21: this.pop(); return; case 0x22: this.stack = []; return;
    case 0x23: { a = this.args(2); this.push(a[1]); this.push(a[0]); return; }
    case 0x24: this.push(this.stack.length); return;
    case 0x25: { var k = this.pop(); if (k <= 0 || k > this.stack.length) return this.fail('Invalid reference'); this.push(this.stack[this.stack.length - k]); return; }
    case 0x26: { var k2 = this.pop(); if (k2 <= 0 || k2 > this.stack.length) return this.fail('Invalid reference'); var el = this.stack.splice(this.stack.length - k2, 1)[0]; this.stack.push(el); return; }
    case 0x8A: { a = this.args(3); this.push(a[1]); this.push(a[2]); this.push(a[0]); return; }
    case 0x27: { a = this.args(2); var p1 = a[0], p2 = a[1]; if (p1 >= this.zp1.n || p2 >= this.zp0.n) return this.fail('Invalid reference'); var dd = Math.trunc(this.proj(this.zp0.cx[p2] - this.zp1.cx[p1], this.zp0.cy[p2] - this.zp1.cy[p1]) / 2); this.move(this.zp1, p1, dd); this.move(this.zp0, p2, -dd); return; }
    case 0x29: { var pt = this.pop(); if (pt >= this.zp0.n || pt < 0) return this.fail('Invalid reference'); var mask = 0xFF; if (G.fx !== 0) mask &= ~TOUCH_X; if (G.fy !== 0) mask &= ~TOUCH_Y; this.zp0.tags[pt] &= mask; return; }
    case 0x2A: { a = this.args(2); var def = this.defs[a[1]]; if (!def) return this.fail('Invalid reference'); if (a[0] > 0) this.callDef(def, a[0]); return; }
    case 0x2B: { var fn = this.pop(), def2 = this.defs[fn]; if (!def2) return this.fail('Invalid reference'); this.callDef(def2, 1); return; }
    case 0x2C: { var fnum = this.pop(); if (this.range === R_GLYPH) return this.fail('Nested DEFS'); var rec = { range: this.range, start: this.ip + 1, opc: fnum }; do { if (!this.skipCode()) return; if (this.opcode === 0x89 || this.opcode === 0x2C) return this.fail('Nested DEFS'); } while (this.opcode !== 0x2D); rec.end = this.ip; this.defs[fnum] = rec; return; }
    case 0x2D: { var cs = this.callStack; if (!cs.length) return this.fail('ENDF without call'); var top = cs[cs.length - 1]; top.count--; this.stepIns = false; if (top.count > 0) { this.ip = top.def.start; } else { cs.pop(); this.gotoRange(top.range, top.ip); } return; }
    case 0x89: { var opc = this.pop(); if (this.range === R_GLYPH) return this.fail('Nested DEFS'); var r2 = { range: this.range, start: this.ip + 1, opc: opc }; do { if (!this.skipCode()) return; if (this.opcode === 0x89 || this.opcode === 0x2C) return this.fail('Nested DEFS'); } while (this.opcode !== 0x2D); r2.end = this.ip; this.idefs[opc] = r2; return; }
    case 0x2E: case 0x2F: { var p0 = this.pop(); if (p0 >= this.zp0.n) return this.fail('Invalid reference'); var dist = 0; if (op & 1) { var cd = this.proj(this.zp0.cx[p0], this.zp0.cy[p0]); dist = this.round(cd) - cd; } this.move(this.zp0, p0, dist); G.rp0 = G.rp1 = p0; return; }
    case 0x3E: case 0x3F: { a = this.args(2); var pnt = a[0], ci = a[1]; if (pnt >= this.zp0.n || ci < 0 || ci >= this.cvt.length) return this.fail('Invalid reference'); var dst = this.cvt[ci];
      if (G.gep0 === 0) { var zz = this.zp0; zz.ox[pnt] = mulFix14(dst, G.fx); zz.oy[pnt] = mulFix14(dst, G.fy); zz.cx[pnt] = zz.ox[pnt]; zz.cy[pnt] = zz.oy[pnt]; }
      var od = this.proj(this.zp0.cx[pnt], this.zp0.cy[pnt]); if (op & 1) { if (Math.abs(dst - od) > G.cvCutIn) dst = od; dst = this.round(dst); } this.move(this.zp0, pnt, dst - od); G.rp0 = G.rp1 = pnt; return; }
    case 0x3A: case 0x3B: { a = this.args(2); var pm = a[0]; if (pm >= this.zp1.n || G.rp0 >= this.zp0.n) return this.fail('Invalid reference'); if (G.gep1 === 0) { this.zp1.ox[pm] = this.zp0.ox[G.rp0]; this.zp1.oy[pm] = this.zp0.oy[G.rp0]; this.moveOrig(this.zp1, pm, a[1]); this.zp1.cx[pm] = this.zp1.ox[pm]; this.zp1.cy[pm] = this.zp1.oy[pm]; }
      var dm = this.proj(this.zp1.cx[pm] - this.zp0.cx[G.rp0], this.zp1.cy[pm] - this.zp0.cy[G.rp0]); this.move(this.zp1, pm, a[1] - dm); G.rp1 = G.rp0; G.rp2 = pm; if (op & 1) G.rp0 = pm; return; }
    case 0x30: case 0x31: this.insIUP(op); return;
    case 0x32: case 0x33: { var disp = this.dispOf(op & 1); var cnt = G.loop; if (this.stack.length < cnt) { G.loop = 1; return this.fail('Too few arguments'); } while (G.loop > 0) { var ps = this.pop(); if (ps >= this.zp2.n || ps < 0) { if (this.opts.pedantic) return this.fail('Invalid reference'); } else this.moveZp2(ps, disp.dx, disp.dy, true); G.loop--; } G.loop = 1; return; }
    case 0x34: case 0x35: { var cn = this.pop(); var disp2 = this.dispOf(op & 1); var zz2 = this.zp2, st, lim; if (G.gep2 === 0) { if (cn !== 0 && cn >= 1) { } } var nc = zz2.ends.length; if (G.gep2 === 1 && cn >= nc) return this.fail('Invalid reference'); st = cn === 0 ? 0 : zz2.ends[cn - 1] + 1; lim = G.gep2 === 0 ? zz2.n : zz2.ends[cn] + 1; for (i = st; i < lim; i++) { if (disp2.z !== zz2 || disp2.p !== i) this.moveZp2(i, disp2.dx, disp2.dy, true); } return; }
    case 0x36: case 0x37: { var zn = this.pop(); if (zn !== 0 && zn !== 1) return this.fail('Invalid zone'); var disp3 = this.dispOf(op & 1), zz3 = this.zp2, lim2 = G.gep2 === 0 ? zz3.n : (G.gep2 === 1 && zz3.ends.length > 0 ? zz3.ends[zz3.ends.length - 1] + 1 : 0); for (i = 0; i < lim2; i++) { if (disp3.z !== zz3 || disp3.p !== i) this.moveZp2(i, disp3.dx, disp3.dy, false); } return; }
    case 0x38: { var amt = this.pop(), dx = mulFix14(amt, G.fx), dy = mulFix14(amt, G.fy); if (this.stack.length < G.loop) { G.loop = 1; return this.fail('Too few arguments'); } while (G.loop > 0) { var ps2 = this.pop(); if (ps2 >= this.zp2.n || ps2 < 0) { if (this.opts.pedantic) return this.fail('Invalid reference'); } else this.moveZp2(ps2, dx, dy, true); G.loop--; } G.loop = 1; return; }
    case 0x39: this.insIP(); return;
    case 0x3C: { if (this.stack.length < G.loop) { G.loop = 1; return this.fail('Too few arguments'); } while (G.loop > 0) { var pa = this.pop(); if (pa >= this.zp1.n || G.rp0 >= this.zp0.n) { if (this.opts.pedantic) return this.fail('Invalid reference'); } else { var di = this.proj(this.zp1.cx[pa] - this.zp0.cx[G.rp0], this.zp1.cy[pa] - this.zp0.cy[G.rp0]); this.move(this.zp1, pa, -di); } G.loop--; } G.loop = 1; return; }
    case 0x42: { a = this.args(2); if (a[0] < 0 || a[0] >= this.storage.length) return this.fail('Invalid reference'); this.storage[a[0]] = a[1]; return; }
    case 0x43: { var ix = this.pop(); if (ix < 0 || ix >= this.storage.length) { if (this.opts.pedantic) return this.fail('Invalid reference'); this.push(0); } else this.push(this.storage[ix]); return; }
    case 0x44: { a = this.args(2); if (a[0] < 0 || a[0] >= this.cvt.length) { if (this.opts.pedantic) return this.fail('Invalid reference'); return; } this.cvt[a[0]] = a[1]; return; }
    case 0x70: { a = this.args(2); if (a[0] < 0 || a[0] >= this.cvt.length) { if (this.opts.pedantic) return this.fail('Invalid reference'); return; } this.cvt[a[0]] = mulFix(a[1], this.scale); return; }
    case 0x45: { var ci2 = this.pop(); if (ci2 < 0 || ci2 >= this.cvt.length) { if (this.opts.pedantic) return this.fail('Invalid reference'); this.push(0); } else this.push(this.cvt[ci2]); return; }
    case 0x46: case 0x47: { var gp = this.pop(); if (gp >= this.zp2.n || gp < 0) return this.fail('Invalid reference'); this.push((op & 1) ? this.dual(this.zp2.ox[gp], this.zp2.oy[gp]) : this.proj(this.zp2.cx[gp], this.zp2.cy[gp])); return; }
    case 0x48: { a = this.args(2); var sp = a[0]; if (sp >= this.zp2.n || sp < 0) return this.fail('Invalid reference'); var kk = this.proj(this.zp2.cx[sp], this.zp2.cy[sp]); this.move(this.zp2, sp, a[1] - kk); if (G.gep2 === 0) { this.zp2.ox[sp] = this.zp2.cx[sp]; this.zp2.oy[sp] = this.zp2.cy[sp]; } return; }
    case 0x49: case 0x4A: { a = this.args(2); var L = a[0], K = a[1]; if (K >= this.zp1.n || L >= this.zp0.n) return this.fail('Invalid reference'); var D;
      if (op & 1) D = this.proj(this.zp0.cx[L] - this.zp1.cx[K], this.zp0.cy[L] - this.zp1.cy[K]);
      else if (G.gep0 === 0 || G.gep1 === 0) D = this.dual(this.zp0.ox[L] - this.zp1.ox[K], this.zp0.oy[L] - this.zp1.oy[K]);
      else D = mulFix(this.dual(this.zp0.ux[L] - this.zp1.ux[K], this.zp0.uy[L] - this.zp1.uy[K]), this.scale);
      this.push(D); return; }
    case 0x4B: this.push(this.ppem); return; case 0x4C: this.push(this.ppem); return;
    case 0x4D: G.autoFlip = true; return; case 0x4E: G.autoFlip = false; return; case 0x4F: this.pop(); return;
    case 0x50: a = this.args(2); this.push(a[0] < a[1] ? 1 : 0); return; case 0x51: a = this.args(2); this.push(a[0] <= a[1] ? 1 : 0); return;
    case 0x52: a = this.args(2); this.push(a[0] > a[1] ? 1 : 0); return; case 0x53: a = this.args(2); this.push(a[0] >= a[1] ? 1 : 0); return;
    case 0x54: a = this.args(2); this.push(a[0] === a[1] ? 1 : 0); return; case 0x55: a = this.args(2); this.push(a[0] !== a[1] ? 1 : 0); return;
    case 0x56: this.push((this.round(this.pop()) & 127) === 64 ? 1 : 0); return; case 0x57: this.push((this.round(this.pop()) & 127) === 0 ? 1 : 0); return;
    case 0x5A: a = this.args(2); this.push(a[0] && a[1] ? 1 : 0); return; case 0x5B: a = this.args(2); this.push(a[0] || a[1] ? 1 : 0); return; case 0x5C: this.push(this.pop() ? 0 : 1); return;
    case 0x5D: case 0x71: case 0x72: this.insDELTAP(op); return;
    case 0x73: case 0x74: case 0x75: this.insDELTAC(op); return;
    case 0x5E: G.deltaBase = this.pop() & 0xFFFF; return; case 0x5F: { var ds = this.pop(); if (ds > 6 || ds < 0) return this.fail('Bad argument'); G.deltaShift = ds; return; }
    case 0x60: a = this.args(2); this.push(i32(a[0] + a[1])); return; case 0x61: a = this.args(2); this.push(i32(a[0] - a[1])); return;
    case 0x62: { a = this.args(2); if (a[1] === 0) return this.fail('Divide by zero'); this.push(mulDivNR(a[0], 64, a[1])); return; }
    case 0x63: a = this.args(2); this.push(mulDiv(a[0], a[1], 64)); return;
    case 0x64: this.push(Math.abs(this.pop())); return; case 0x65: this.push(-this.pop()); return; case 0x66: this.push(pixFloor(this.pop())); return; case 0x67: this.push(pixCeil(this.pop())); return;
    case 0x68: case 0x69: case 0x6A: case 0x6B: this.push(this.round(this.pop())); return; case 0x6C: case 0x6D: case 0x6E: case 0x6F: this.push(this.pop()); return;
    case 0x7E: case 0x7F: this.pop(); return;
    case 0x80: { if (this.stack.length < G.loop) { G.loop = 1; return this.fail('Too few arguments'); } while (G.loop > 0) { var pf = this.pop(); if (pf >= this.pts.n || pf < 0) { if (this.opts.pedantic) return this.fail('Invalid reference'); } else this.pts.tags[pf] ^= ON; G.loop--; } G.loop = 1; return; }
    case 0x81: case 0x82: { a = this.args(2); if (a[0] >= this.pts.n || a[1] >= this.pts.n || a[0] < 0) return this.fail('Invalid reference'); for (i = a[0]; i <= a[1]; i++) { if (op === 0x81) this.pts.tags[i] |= ON; else this.pts.tags[i] &= ~ON; } return; }
    case 0x85: G.scanCtrl = this.pop(); return; case 0x8D: G.scanType = this.pop(); return;
    case 0x86: case 0x87: this.insSDPVTL(op); return;
    case 0x88: { var sel = this.pop(), K2 = 0; if (sel & 1) K2 = this.version; if ((sel & 32) && this.grayscale) K2 |= 1 << 12; this.push(K2); return; }
    case 0x8B: a = this.args(2); this.push(Math.max(a[0], a[1])); return; case 0x8C: a = this.args(2); this.push(Math.min(a[0], a[1])); return;
    case 0x8E: { a = this.args(2); var K3 = a[1], L3 = a[0]; if (K3 < 1 || K3 > 3) return this.fail('Bad argument'); var Kf = 1 << (K3 - 1); if (L3 !== 0 && L3 !== Kf) return this.fail('Bad argument'); if (this.range === R_PREP) { G.instCtrl &= ~Kf; G.instCtrl |= L3; } return; }
    case 0x40: { var cnt2 = this.code[this.ip + 1]; for (i = 0; i < cnt2; i++) this.push(this.code[this.ip + 2 + i]); return; }
    case 0x41: { var cnt3 = this.code[this.ip + 1]; for (i = 0; i < cnt3; i++) this.push(((this.code[this.ip + 2 + 2 * i] << 8) | this.code[this.ip + 3 + 2 * i]) << 16 >> 16); return; }
  }
  /* ناشناخته → IDEF */
  var idef = this.idefs[op]; if (idef) { this.callDef(idef, 1); return; }
  return this.fail('Invalid opcode 0x' + op.toString(16));
};

M.sxvtl = function (aIdx1, aIdx2, aOpc) {
  if (aIdx2 >= this.zp1.n || aIdx1 >= this.zp2.n || aIdx1 < 0 || aIdx2 < 0) { this.fail('Invalid reference'); return null; }
  var A = this.zp1.cx[aIdx2] - this.zp2.cx[aIdx1], B = this.zp1.cy[aIdx2] - this.zp2.cy[aIdx1];
  if (A === 0 && B === 0) { A = 0x4000; aOpc = 0; } if (aOpc & 1) { var C = B; B = A; A = -C; }
  return normalize(A, B);
};
M.insSDPVTL = function (op) {
  var a = this.args(2), p1 = a[1], p2 = a[0], G = this.GS, aOpc = op; if (p2 >= this.zp1.n || p1 >= this.zp2.n || p1 < 0 || p2 < 0) return this.fail('Invalid reference');
  var A = this.zp1.ox[p2] - this.zp2.ox[p1], B = this.zp1.oy[p2] - this.zp2.oy[p1], C;
  if (A === 0 && B === 0) { A = 0x4000; aOpc = 0; } if (aOpc & 1) { C = B; B = A; A = -C; } var nv = normalize(A, B); if (nv) { G.dx = nv[0]; G.dy = nv[1]; }
  A = this.zp1.cx[p2] - this.zp2.cx[p1]; B = this.zp1.cy[p2] - this.zp2.cy[p1]; if (A === 0 && B === 0) { A = 0x4000; aOpc = 0; } if (aOpc & 1) { C = B; B = A; A = -C; } nv = normalize(A, B); if (nv) { G.px = nv[0]; G.py = nv[1]; }
  this.compFn();
};
M.insISECT = function () {
  var a = this.args(5), G = this.GS, point = a[0], a0 = a[1], a1 = a[2], b0 = a[3], b1 = a[4], z0 = this.zp0, z1 = this.zp1, z2 = this.zp2;
  if (b0 >= z0.n || b1 >= z0.n || a0 >= z1.n || a1 >= z1.n || point >= z2.n) return this.fail('Invalid reference');
  var dbx = z0.cx[b1] - z0.cx[b0], dby = z0.cy[b1] - z0.cy[b0], dax = z1.cx[a1] - z1.cx[a0], day = z1.cy[a1] - z1.cy[a0], dx = z0.cx[b0] - z1.cx[a0], dy = z0.cy[b0] - z1.cy[a0];
  z2.tags[point] |= TOUCH_X | TOUCH_Y;
  var disc = mulDiv(dax, -dby, 0x40) + mulDiv(day, dbx, 0x40), dotp = mulDiv(dax, dbx, 0x40) + mulDiv(day, dby, 0x40);
  if (19 * Math.abs(disc) > Math.abs(dotp)) { var val = mulDiv(dx, -dby, 0x40) + mulDiv(dy, dbx, 0x40); z2.cx[point] = z1.cx[a0] + mulDiv(val, dax, disc); z2.cy[point] = z1.cy[a0] + mulDiv(val, day, disc); }
  else { z2.cx[point] = Math.trunc((z1.cx[a0] + z1.cx[a1] + z0.cx[b0] + z0.cx[b1]) / 4); z2.cy[point] = Math.trunc((z1.cy[a0] + z1.cy[a1] + z0.cy[b0] + z0.cy[b1]) / 4); }
};
M.insMDRP = function (op) {
  var G = this.GS, point = this.pop(), z0 = this.zp0, z1 = this.zp1, orgDist, dist; if (point >= z1.n || G.rp0 >= z0.n || point < 0) return this.fail('Invalid reference');
  if (G.gep0 === 0 || G.gep1 === 0) orgDist = this.dual(z1.ox[point] - z0.ox[G.rp0], z1.oy[point] - z0.oy[G.rp0]);
  else orgDist = mulFix(this.dual(z1.ux[point] - z0.ux[G.rp0], z1.uy[point] - z0.uy[G.rp0]), this.scale);
  if (G.swCutIn > 0 && orgDist < G.swValue + G.swCutIn && orgDist > G.swValue - G.swCutIn) orgDist = orgDist >= 0 ? G.swValue : -G.swValue;
  dist = (op & 4) ? this.round(orgDist) : orgDist;
  if (op & 8) { var md = G.minDist; if (orgDist >= 0) { if (dist < md) dist = md; } else { if (dist > -md) dist = -md; } }
  var od = this.proj(z1.cx[point] - z0.cx[G.rp0], z1.cy[point] - z0.cy[G.rp0]); this.move(z1, point, dist - od);
  G.rp1 = G.rp0; G.rp2 = point; if (op & 16) G.rp0 = point;
};
M.insMIRP = function (op) {
  var G = this.GS, a = this.args(2), point = a[0], cvtEntry = a[1] + 1, z0 = this.zp0, z1 = this.zp1, cvtDist, dist;
  if (point >= z1.n || point < 0 || cvtEntry < 0 || cvtEntry > this.cvt.length || G.rp0 >= z0.n) { G.rp1 = G.rp0; if (op & 16) G.rp0 = point; G.rp2 = point; return this.fail('Invalid reference'); }
  cvtDist = cvtEntry === 0 ? 0 : this.cvt[cvtEntry - 1];
  var delta = cvtDist - G.swValue; if (Math.abs(delta) < G.swCutIn) cvtDist = cvtDist >= 0 ? G.swValue : -G.swValue;
  if (G.gep1 === 0) { z1.ox[point] = z0.ox[G.rp0] + mulFix14(cvtDist, G.fx); z1.oy[point] = z0.oy[G.rp0] + mulFix14(cvtDist, G.fy); z1.cx[point] = z1.ox[point]; z1.cy[point] = z1.oy[point]; }
  var orgDist = this.dual(z1.ox[point] - z0.ox[G.rp0], z1.oy[point] - z0.oy[G.rp0]), curDist = this.proj(z1.cx[point] - z0.cx[G.rp0], z1.cy[point] - z0.cy[G.rp0]);
  if (G.autoFlip) { if ((orgDist ^ cvtDist) < 0) cvtDist = -cvtDist; }
  if (op & 4) { if (G.gep0 === G.gep1) { if (Math.abs(cvtDist - orgDist) > G.cvCutIn) cvtDist = orgDist; } dist = this.round(cvtDist); } else dist = cvtDist;
  if (op & 8) { var md = G.minDist; if (orgDist >= 0) { if (dist < md) dist = md; } else { if (dist > -md) dist = -md; } }
  this.move(z1, point, dist - curDist);
  G.rp1 = G.rp0; if (op & 16) G.rp0 = point; G.rp2 = point;
};
M.insIP = function () {
  var G = this.GS, z0 = this.zp0, z1 = this.zp1, z2 = this.zp2, twilight = G.gep0 === 0 || G.gep1 === 0 || G.gep2 === 0;
  if (this.stack.length < G.loop) { G.loop = 1; return this.fail('Too few arguments'); }
  if (G.rp1 >= z0.n) { G.loop = 1; return this.fail('Invalid reference'); }
  var bx = twilight ? z0.ox[G.rp1] : z0.ux[G.rp1], by = twilight ? z0.oy[G.rp1] : z0.uy[G.rp1], cbx = z0.cx[G.rp1], cby = z0.cy[G.rp1], oldRange, curRange;
  if (G.rp2 >= z1.n) { oldRange = 0; curRange = 0; }
  else { oldRange = twilight ? this.dual(z1.ox[G.rp2] - bx, z1.oy[G.rp2] - by) : this.dual(z1.ux[G.rp2] - bx, z1.uy[G.rp2] - by); curRange = this.proj(z1.cx[G.rp2] - cbx, z1.cy[G.rp2] - cby); }
  for (; G.loop > 0; G.loop--) {
    var pt = this.pop(); if (pt >= z2.n || pt < 0) { if (this.opts.pedantic) { G.loop = 1; return this.fail('Invalid reference'); } continue; }
    var orgD = twilight ? this.dual(z2.ox[pt] - bx, z2.oy[pt] - by) : this.dual(z2.ux[pt] - bx, z2.uy[pt] - by), curD = this.proj(z2.cx[pt] - cbx, z2.cy[pt] - cby), nd;
    if (orgD) { nd = oldRange ? mulDiv(orgD, curRange, oldRange) : orgD; } else nd = 0;
    this.move(z2, pt, nd - curD);
  }
  G.loop = 1;
};
M.insDELTAP = function (op) {
  var G = this.GS, nump = this.pop(), P = this.ppem;
  for (var k = 1; k <= nump; k++) {
    if (this.stack.length < 2) return this.fail('Too few arguments'); var A = this.pop() & 0xFFFF, B = this.pop();
    if (A < this.zp0.n) { var C = (B & 0xF0) >> 4; if (op === 0x71) C += 16; else if (op === 0x72) C += 32; C += G.deltaBase; if (P === C) { var Bv = (B & 0xF) - 8; if (Bv >= 0) Bv++; Bv *= 1 << (6 - G.deltaShift); this.move(this.zp0, A, Bv); } }
  }
};
M.insDELTAC = function (op) {
  var G = this.GS, nump = this.pop(), P = this.ppem;
  for (var k = 1; k <= nump; k++) {
    if (this.stack.length < 2) return this.fail('Too few arguments'); var A = this.pop(), B = this.pop();
    if (A < 0 || A >= this.cvt.length) { if (this.opts.pedantic) return this.fail('Invalid reference'); continue; }
    var C = (B & 0xF0) >> 4; if (op === 0x74) C += 16; else if (op === 0x75) C += 32; C += G.deltaBase;
    if (P === C) { var Bv = (B & 0xF) - 8; if (Bv >= 0) Bv++; Bv *= 1 << (6 - G.deltaShift); this.cvt[A] += Bv; }
  }
};
M.insIUP = function (op) {
  var z = this.pts; if (!z.ends.length) return; var xdir = (op & 1) !== 0, mask = xdir ? TOUCH_X : TOUCH_Y, org = xdir ? z.ox : z.oy, cur = xdir ? z.cx : z.cy, orus = xdir ? z.ux : z.uy, nPts = z.nReal;
  function shift(p1, p2, p) { var d = cur[p] - org[p]; if (d !== 0) { var i; for (i = p1; i < p; i++) cur[i] += d; for (i = p + 1; i <= p2; i++) cur[i] += d; } }
  function interp(p1, p2, ref1, ref2) {
    if (p1 > p2) return; if (ref1 >= nPts || ref2 >= nPts) return;
    var orus1 = orus[ref1], orus2 = orus[ref2], t; if (orus1 > orus2) { t = orus1; orus1 = orus2; orus2 = t; t = ref1; ref1 = ref2; ref2 = t; }
    var org1 = org[ref1], org2 = org[ref2], cur1 = cur[ref1], cur2 = cur[ref2], d1 = cur1 - org1, d2 = cur2 - org2, i, x;
    if (cur1 === cur2 || orus1 === orus2) { for (i = p1; i <= p2; i++) { x = org[i]; if (x <= org1) x += d1; else if (x >= org2) x += d2; else x = cur1; cur[i] = x; } }
    else { var scale = 0, sv = false; for (i = p1; i <= p2; i++) { x = org[i]; if (x <= org1) x += d1; else if (x >= org2) x += d2; else { if (!sv) { sv = true; scale = divFix(cur2 - cur1, orus2 - orus1); } x = cur1 + mulFix(orus[i] - orus1, scale); } cur[i] = x; } }
  }
  var contour = 0, point = 0;
  do {
    var end = z.ends[contour], first = point; if (end >= nPts) end = nPts - 1;
    while (point <= end && (z.tags[point] & mask) === 0) point++;
    if (point <= end) {
      var firstT = point, curT = point; point++;
      while (point <= end) { if ((z.tags[point] & mask) !== 0) { interp(curT + 1, point - 1, curT, point); curT = point; } point++; }
      if (curT === firstT) shift(first, end, curT); else { interp(curT + 1, end, curT, firstT); if (firstT > 0) interp(first, firstT - 1, curT, firstT); }
    }
    contour++;
  } while (contour < z.ends.length);
};

/* ---------- ورودی از فایل sfnt (TTF) و از مدل استودیو ---------- */
function fromSfnt(u8) {
  var rt = FS.sfnt.readTables(u8), T = rt.tables, dv = function (t) { return new DataView(T[t].buffer, T[t].byteOffset, T[t].byteLength); };
  var head = dv('head'), upm = head.getUint16(18), locFmt = head.getInt16(50), maxp = dv('maxp'), nG = maxp.getUint16(4), hhea = dv('hhea'), nH = hhea.getUint16(34), hmtx = dv('hmtx');
  var cvt = []; if (T['cvt ']) { var cd = dv('cvt '); for (var i = 0; i + 1 < T['cvt '].length; i += 2) cvt.push(cd.getInt16(i)); }
  var loca = dv('loca'), glyf = dv('glyf'); function off(g) { return locFmt ? loca.getUint32(g * 4) : loca.getUint16(g * 2) * 2; }
  var info = { upm: upm, fpgm: T.fpgm || new Uint8Array(0), prep: T.prep || new Uint8Array(0), cvt: cvt, ascender: hhea.getInt16(4), descender: hhea.getInt16(6), numGlyphs: nG,
    maxp: { storage: maxp.getUint16(18), fdefs: maxp.getUint16(20), idefs: maxp.getUint16(22), stack: maxp.getUint16(24), twilight: maxp.getUint16(16) } };
  info.glyph = function (gi) {
    var o = off(gi), e = off(gi + 1); if (e <= o) return null; var nc = glyf.getInt16(o); if (nc < 0) return null;
    var xMin = glyf.getInt16(o + 2), yMin = glyf.getInt16(o + 4), xMax = glyf.getInt16(o + 6), yMax = glyf.getInt16(o + 8), p = o + 10, ends = [];
    for (var c = 0; c < nc; c++) { ends.push(glyf.getUint16(p)); p += 2; } var n = nc ? ends[nc - 1] + 1 : 0, il = glyf.getUint16(p); p += 2; var instr = new Uint8Array(T.glyf.buffer, T.glyf.byteOffset + p, il).slice(); p += il;
    var flags = []; while (flags.length < n) { var f = T.glyf[p++]; flags.push(f); if (f & 8) { var r = T.glyf[p++]; while (r--) flags.push(f); } }
    var xs = [], ys = [], v = 0; for (i = 0; i < n; i++) { var f2 = flags[i]; if (f2 & 2) { var d = T.glyf[p++]; v += (f2 & 16) ? d : -d; } else if (!(f2 & 16)) { v += glyf.getInt16(p); p += 2; } xs.push(v); } v = 0;
    for (i = 0; i < n; i++) { var f3 = flags[i]; if (f3 & 4) { var d2 = T.glyf[p++]; v += (f3 & 32) ? d2 : -d2; } else if (!(f3 & 32)) { v += glyf.getInt16(p); p += 2; } ys.push(v); }
    var pts = []; for (i = 0; i < n; i++) pts.push({ x: xs[i], y: ys[i], on: !!(flags[i] & 1) });
    var adv = gi < nH ? hmtx.getUint16(gi * 4) : hmtx.getUint16((nH - 1) * 4), lsb = gi < nH ? hmtx.getInt16(gi * 4 + 2) : hmtx.getInt16(nH * 4 + (gi - nH) * 2);
    return { pts: pts, ends: ends, instr: instr, adv: adv, lsb: lsb, xMin: xMin, yMin: yMin, xMax: xMax, yMax: yMax };
  };
  return info;
}
function fromFont(font) { /* مدل استودیو: hint هر گلیف (g.hint) + fpgm/prep/cvt از font.extra */
  var cb = font.extra['cvt '], cvt = []; if (cb) for (var i = 0; i + 1 < cb.length; i += 2) cvt.push(((cb[i] << 8) | cb[i + 1]) << 16 >> 16);
  var hi = font.hintInfo || {};
  return { upm: font.upm, fpgm: font.extra.fpgm || new Uint8Array(0), prep: font.extra.prep || new Uint8Array(0), cvt: cvt, ascender: font.hhea.asc, descender: font.hhea.desc, numGlyphs: font.glyphs.length,
    maxp: { storage: Math.max(hi.storage || 0, 64), fdefs: Math.max(hi.fdefs || 0, 64), idefs: 0, stack: Math.max(hi.stack || 0, 256), twilight: Math.max(hi.twilight || 0, 16) },
    glyph: function (gi) {
      var g = font.glyphs[gi]; if (!g) return null; var cs = FS.sfnt.csOf(g), pts = [], ends = [], b = FS.sfnt.bboxOf(cs) || { x0: 0, y0: 0, x1: 0, y1: 0 };
      cs.forEach(function (c) { c.forEach(function (p) { pts.push({ x: Math.round(p.x), y: Math.round(p.y), on: !!p.on }); }); ends.push(pts.length - 1); });
      var ok = g.hint && g.hint.length && g._hh === FS.sfnt.hashCs(cs);
      return { pts: pts, ends: ends, instr: ok ? g.hint : new Uint8Array(0), adv: Math.round(g.adv), lsb: b.x0, xMin: b.x0, yMin: b.y0, xMax: b.x1, yMax: b.y1, stale: !!(g.hint && g.hint.length && !ok) };
    } };
}

FS.ttdbg = { Machine: Machine, fromSfnt: fromSfnt, fromFont: fromFont, normLen: normLen, normalize: normalize, opLength: opLength, math: { mulFix: mulFix, mulDiv: mulDiv, divFix: divFix } };
if (typeof module !== 'undefined') module.exports = FS;

/* ============================ رابط دیباگر ============================ */
var A = root.StudioApp; if (!A || !root.document) return;
function T(a, b) { return A.T(a, b); }
function esc(s) { return A.esc(String(s)); }
function hex(n, w) { return ('0000' + (n >>> 0).toString(16).toUpperCase()).slice(-w); }
function f26(v) { return (v / 64).toFixed(2); }

function openDebugger() {
  if (!A.S.font) { A.toast(T('ابتدا یک فونت باز کنید', 'Open a font first')); return; }
  var K = FS.kit, L = K.lab('🐞 TrueType Debugger', T('اجرای گام‌به‌گام hint', 'Step-by-step hint execution'), 'ttd'); if (!L) return;
  var st = { src: 'studio', info: null, refName: '', glyph: 'H', ppem: 12, prog: 'glyph', n: 0, m: null, prev: null, bps: {}, fn: 0 };
  function info() { if (st.src === 'ref' && st.info) return st.info; A.flushLayout && A.flushLayout(); return FS.ttdbg.fromFont(A.S.font); }
  function glyphIndex() {
    var v = st.glyph.trim(); if (/^#\d+$/.test(v)) return +v.slice(1); var f = A.S.font, gi = -1;
    if (st.src === 'studio') { f.glyphs.forEach(function (g, i) { if (gi < 0 && g.name === v) gi = i; }); if (gi < 0 && v.length === 1) f.glyphs.forEach(function (g, i) { if (gi < 0 && g.unicodes && g.unicodes.indexOf(v.codePointAt(0)) >= 0) gi = i; }); }
    else if (/^\d+$/.test(v)) gi = +v;
    return gi;
  }
  function build() { /* ماشین تازه تا گام st.n */
    var inf = info(), m = new Machine(inf, st.ppem), gi = glyphIndex(); st.err = '';
    if (st.prog === 'fpgm') { m.GS = defaultGS(); m.start(R_FPGM, m.codes[1], defaultGS()); }
    else {
      m.GS = defaultGS(); if (m.codes[1].length) { m.runAll(R_FPGM, m.codes[1], defaultGS()); }
      if (st.prog === 'prep') { m.twilight = Zone((inf.maxp.twilight || 0) + 4); m.pts = Zone(0); m.setZones(); m.start(R_PREP, m.codes[2], defaultGS()); }
      else { m.prepare(); if (gi < 0 || !m.loadGlyph(gi)) { st.err = T('گلیف پیدا نشد یا مرکب است', 'Glyph not found or composite'); } else if (m.glyphInfo && m.glyphInfo.stale) st.err = T('hint این گلیف با طرح فعلی هم‌خوان نیست', 'Hint is stale for the current outline'); }
    }
    st.prev = m.snapshot(); var k = 0; while (k < st.n && !m.done) { st.prev = m.snapshot(); m.step(); k++; } st.n = k; st.m = m; st.gi = gi;
  }
  function act(fn) { var m = st.m; st.prev = m.snapshot(); var before = m.steps; fn(m); st.n += m.steps - before; render(); }
  function dis(code) { var lines = FS.tt.disasm(code), map = {}; lines.forEach(function (l, i) { map[parseInt(l.slice(0, 4), 16)] = i; }); return { lines: lines, map: map }; }
  function draw(cv, m) {
    var z = m.pts, ctx = cv.getContext('2d'), W = cv.width, H = cv.height; ctx.clearRect(0, 0, W, H); if (!z || !z.nReal) return;
    var xs = [], ys = []; for (var i = 0; i < z.nReal; i++) { xs.push(z.cx[i] / 64, z.ox[i] / 64); ys.push(z.cy[i] / 64, z.oy[i] / 64); }
    var x0 = Math.min.apply(0, xs) - 1, x1 = Math.max.apply(0, xs) + 1, y0 = Math.min.apply(0, ys) - 1, y1 = Math.max.apply(0, ys) + 1, s = Math.min((W - 20) / (x1 - x0), (H - 20) / (y1 - y0)), ox = 10 - x0 * s + ((W - 20) - (x1 - x0) * s) / 2, oy = H - 10 + y0 * s - ((H - 20) - (y1 - y0) * s) / 2;
    function X(v) { return ox + v / 64 * s; } function Y(v) { return oy - v / 64 * s; }
    ctx.strokeStyle = 'rgba(128,128,128,.25)'; ctx.lineWidth = 1; for (var gx = Math.floor(x0); gx <= x1; gx++) { ctx.beginPath(); ctx.moveTo(ox + gx * s, 0); ctx.lineTo(ox + gx * s, H); ctx.stroke(); } for (var gy = Math.floor(y0); gy <= y1; gy++) { ctx.beginPath(); ctx.moveTo(0, oy - gy * s); ctx.lineTo(W, oy - gy * s); ctx.stroke(); }
    function cont(xa, ya) { var cs = [], st0 = 0; z.ends.forEach(function (e) { var c = []; for (var k = st0; k <= e && k < z.nReal; k++) c.push({ x: xa[k], y: ya[k], on: !!(z.tags[k] & ON) }); st0 = e + 1; if (c.length) cs.push(c); }); return cs; }
    ctx.save(); ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.strokeStyle = 'rgba(120,120,120,.8)'; ctx.setLineDash([4, 3]); ctx.lineWidth = 1.2; ctx.stroke(new Path2D(FS.geom.pathD(cont(z.ox, z.oy), true, ox, oy, s / 64))); ctx.setLineDash([]);
    ctx.fillStyle = 'rgba(220,38,38,.18)'; ctx.strokeStyle = '#dc2626'; ctx.lineWidth = 1.6; var pth = new Path2D(FS.geom.pathD(cont(z.cx, z.cy), true, ox, oy, s / 64)); ctx.fill(pth); ctx.stroke(pth);
    ctx.font = '10px monospace'; for (var p = 0; p < z.nReal; p++) {
      var chg = st.prev && st.prev.cx && (st.prev.cx[p] !== z.cx[p] || st.prev.cy[p] !== z.cy[p]), tch = z.tags[p] & (TOUCH_X | TOUCH_Y);
      ctx.fillStyle = chg ? '#f59e0b' : (tch ? '#2563eb' : '#64748b'); ctx.beginPath(); if (z.tags[p] & ON) ctx.rect(X(z.cx[p]) - 3, Y(z.cy[p]) - 3, 6, 6); else ctx.arc(X(z.cx[p]), Y(z.cy[p]), 3, 0, 6.3); ctx.fill(); ctx.fillStyle = '#334155'; ctx.fillText(p, X(z.cx[p]) + 4, Y(z.cy[p]) - 4);
    }
    var rp = [m.GS.rp0, m.GS.rp1, m.GS.rp2]; ['0', '1', '2'].forEach(function (k, i) { if (m.GS['gep' + i] === 1 && rp[i] < z.nReal) { ctx.strokeStyle = ['#16a34a', '#9333ea', '#0891b2'][i]; ctx.lineWidth = 2; ctx.beginPath(); ctx.arc(X(z.cx[rp[i]]), Y(z.cy[rp[i]]), 7 + i * 2, 0, 6.3); ctx.stroke(); } });
    ctx.restore();
  }
  function render() {
    var m = st.m, G = m.GS, code = m.code, D = dis(code), cur = D.map[m.ip] === undefined ? -1 : D.map[m.ip], from = Math.max(0, cur - 8), to = Math.min(D.lines.length, cur + 14);
    var rangeName = { 1: 'fpgm', 2: 'prep', 3: 'glyph' }[m.range] || '?';
    var listing = D.lines.slice(from, to).map(function (l, k) { var idx = from + k, ip = parseInt(l.slice(0, 4), 16), bp = st.bps[m.range + ':' + ip]; return '<div data-bp="' + ip + '" style="cursor:pointer;padding:0 4px;' + (idx === cur ? 'background:#fde68a;color:#000;font-weight:bold' : '') + '">' + (bp ? '🔴' : '&nbsp;&nbsp;') + esc(l) + '</div>'; }).join('');
    var stackH = m.stack.slice().reverse().slice(0, 24).map(function (v, i) { return '<div>' + (m.stack.length - 1 - i) + ': <b>' + v + '</b> <span class="muted">(' + f26(v) + ')</span></div>'; }).join('') || '<span class="muted">—</span>';
    var calls = m.callStack.map(function (c, i) { return '<div>' + i + ': ' + ({ 1: 'fpgm', 2: 'prep', 3: 'glyph' }[c.range]) + '@' + hex(c.ip, 4) + ' ×' + c.count + ' → fn ' + c.def.opc + '</div>'; }).join('') || '<span class="muted">—</span>';
    var gsRows = [['rp0/1/2', G.rp0 + ' / ' + G.rp1 + ' / ' + G.rp2], ['zp0/1/2', G.gep0 + ' / ' + G.gep1 + ' / ' + G.gep2], ['proj', (G.px / 16384).toFixed(4) + ', ' + (G.py / 16384).toFixed(4)], ['free', (G.fx / 16384).toFixed(4) + ', ' + (G.fy / 16384).toFixed(4)], ['dual', (G.dx / 16384).toFixed(4) + ', ' + (G.dy / 16384).toFixed(4)], ['round', ['half', 'grid', 'double', 'down', 'up', 'off', 'super', 'super45'][G.round]], ['loop', G.loop], ['min dist', f26(G.minDist)], ['cvt cut-in', f26(G.cvCutIn)], ['sw cut-in/val', f26(G.swCutIn) + ' / ' + f26(G.swValue)], ['auto flip', G.autoFlip], ['delta base/shift', G.deltaBase + ' / ' + G.deltaShift], ['instruct ctrl', G.instCtrl]].map(function (r) { return '<tr><td>' + r[0] + '</td><td>' + r[1] + '</td></tr>'; }).join('');
    var stor = m.storage.map(function (v, i) { return v ? '<span style="margin-inline-end:8px">' + i + '=' + v + '</span>' : ''; }).join('') || '<span class="muted">—</span>';
    var base = m.prepCvt || m.ctx.cvt.map(function (v) { return mulFix(v, m.scale); }), cv = m.cvt.map(function (v, i) { return (v !== base[i] ? '<b style="color:#d97706">' : '<span>') + i + '=' + f26(v) + (v !== base[i] ? '</b>' : '</span>') + ' '; }).slice(0, 400).join('');
    var z = m.pts, rows = ''; for (var p = 0; p < z.n && p < 400; p++) { var chg = st.prev && st.prev.cx && (st.prev.cx[p] !== z.cx[p] || st.prev.cy[p] !== z.cy[p]); rows += '<tr' + (chg ? ' style="background:#fde68a;color:#000"' : '') + '><td>' + p + (p >= z.nReal ? 'ᵖ' : '') + '</td><td>' + (z.tags[p] & ON ? 'on' : 'off') + '</td><td>' + f26(z.ox[p]) + ',' + f26(z.oy[p]) + '</td><td>' + f26(z.cx[p]) + ',' + f26(z.cy[p]) + '</td><td>' + ((z.tags[p] & TOUCH_X ? 'x' : '') + (z.tags[p] & TOUCH_Y ? 'y' : '')) + '</td></tr>'; }
    var status = m.error ? '<b style="color:#c33">⚠ ' + esc(m.error) + '</b>' : (m.done ? '<b style="color:#16a34a">✔ ' + T('پایان برنامه', 'Program finished') + (m.halted ? ' — ' + esc(m.halted) : '') + '</b>' : '');
    L.body.innerHTML = '<section class="card"><div class="row" style="flex-wrap:wrap"><label class="f">' + T('گلیف (نام، حرف یا #اندیس)', 'Glyph (name, char or #index)') + '<input id="ttdG" dir="ltr" value="' + esc(st.glyph) + '" style="width:110px"></label><label class="f">ppem<input id="ttdP" type="number" min="6" max="200" value="' + st.ppem + '" style="width:70px"></label><label class="f">' + T('برنامه', 'Program') + '<select id="ttdR"><option value="glyph"' + (st.prog === 'glyph' ? ' selected' : '') + '>glyph</option><option value="prep"' + (st.prog === 'prep' ? ' selected' : '') + '>prep (CVT)</option><option value="fpgm"' + (st.prog === 'fpgm' ? ' selected' : '') + '>fpgm</option></select></label><button class="b" id="ttdLoad">' + T('بارگذاری TTF هینت‌دار مرجع', 'Load hinted reference TTF') + '</button>' + (st.src === 'ref' ? '<span class="muted">' + esc(st.refName) + ' <a href="#" id="ttdUseStudio">' + T('برگشت به فونت استودیو', 'back to studio font') + '</a></span>' : '') + '</div>' +
      '<div class="row" style="flex-wrap:wrap;margin-top:6px"><button class="b" id="ttdReset">⏮</button><button class="b" id="ttdBack">◀ ' + T('عقب', 'Back') + '</button><button class="b p" id="ttdStep">▶ ' + T('گام', 'Step') + '</button><button class="b" id="ttdOver">⤵ ' + T('عبور', 'Over') + '</button><button class="b" id="ttdOut">⤴ ' + T('خروج', 'Out') + '</button><button class="b" id="ttdRun">⏭ ' + T('اجرا تا breakpoint/پایان', 'Run to breakpoint/end') + '</button><label class="f">' + T('برو به گام', 'Go to step') + '<input id="ttdN" type="number" min="0" value="' + st.n + '" style="width:80px"></label></div>' +
      '<div class="muted" dir="ltr" style="margin-top:4px">step ' + st.n + ' · ' + rangeName + '@' + hex(m.ip, 4) + ' · stack ' + m.stack.length + ' · calls ' + m.callStack.length + ' · ppem ' + st.ppem + ' ' + status + (st.err ? ' <b style="color:#d97706">' + esc(st.err) + '</b>' : '') + '</div></section>' +
      '<section class="card"><canvas id="ttdCv" width="640" height="300" style="width:100%;max-height:300px;background:var(--bg,#fff);border:1px solid #8883;border-radius:8px"></canvas><div class="muted">' + T('خاکستری: اصلی مقیاس‌شده · قرمز: فعلی · نارنجی: نقطه‌ای که این گام جابه‌جا کرد · آبی: لمس‌شده · حلقه‌ها: rp0 (سبز) rp1 (بنفش) rp2 (فیروزه‌ای)', 'Grey: scaled original · red: current · orange: moved by last step · blue: touched · rings: rp0/rp1/rp2') + '</div></section>' +
      '<section class="card"><b>' + T('کد', 'Code') + '</b> <span class="muted">' + T('(روی خط بزنید: breakpoint)', '(tap a line: breakpoint)') + '</span><div dir="ltr" style="font:11px monospace;overflow:auto;max-height:260px">' + listing + '</div></section>' +
      '<section class="card"><div class="row" style="align-items:flex-start;flex-wrap:wrap"><div style="min-width:130px" dir="ltr"><b>Stack</b><div style="font:12px monospace">' + stackH + '</div></div><div style="min-width:130px" dir="ltr"><b>Call stack</b><div style="font:12px monospace">' + calls + '</div></div><div style="min-width:180px" dir="ltr"><b>Graphics state</b><table style="font-size:12px">' + gsRows + '</table></div></div></section>' +
      '<section class="card" dir="ltr"><b>Storage</b><div style="font:12px monospace;word-break:break-all">' + stor + '</div><b>CVT</b> <span class="muted">(26.6 → px; ' + T('تغییرکرده نارنجی', 'changed in orange') + ')</span><div style="font:11px monospace;word-break:break-all;max-height:120px;overflow:auto">' + cv + '</div></section>' +
      '<section class="card" dir="ltr"><b>Points</b> <span class="muted">org → cur (px)</span><div style="overflow:auto;max-height:260px"><table style="font:11px monospace;border-collapse:collapse;width:100%"><thead><tr><th>#</th><th></th><th>org</th><th>cur</th><th>touch</th></tr></thead><tbody>' + rows + '</tbody></table></div></section>';
    draw(L.body.querySelector('#ttdCv'), m);
    var q = function (id) { return L.body.querySelector('#' + id); };
    q('ttdG').onchange = function () { st.glyph = q('ttdG').value; st.n = 0; build(); render(); };
    q('ttdP').onchange = function () { st.ppem = Math.max(6, Math.min(200, +q('ttdP').value || 12)); build(); render(); };
    q('ttdR').onchange = function () { st.prog = q('ttdR').value; st.n = 0; build(); render(); };
    q('ttdReset').onclick = function () { st.n = 0; build(); render(); };
    q('ttdBack').onclick = function () { st.n = Math.max(0, st.n - 1); build(); render(); };
    q('ttdStep').onclick = function () { act(function (mm) { mm.step(); }); };
    q('ttdOver').onclick = function () { act(function (mm) { mm.stepOver(); }); };
    q('ttdOut').onclick = function () { act(function (mm) { mm.stepOut(); }); };
    q('ttdRun').onclick = function () { act(function (mm) { mm.run(5e6, st.bps); }); };
    q('ttdN').onchange = function () { st.n = Math.max(0, +q('ttdN').value | 0); build(); render(); };
    L.body.querySelectorAll('[data-bp]').forEach(function (el) { el.onclick = function () { var k = m.range + ':' + el.dataset.bp; if (st.bps[k]) delete st.bps[k]; else st.bps[k] = 1; render(); }; });
    q('ttdLoad').onclick = async function () { var f = await K.pickBytes(); if (!f) return; try { st.info = FS.ttdbg.fromSfnt(f.bytes); st.src = 'ref'; st.refName = f.name; st.glyph = '#' + Math.min(36, st.info.numGlyphs - 1); st.n = 0; build(); render(); } catch (e) { A.toast(T('فایل TTF معتبر نیست: ', 'Invalid TTF: ') + e.message); } };
    var us = q('ttdUseStudio'); if (us) us.onclick = function (e) { e.preventDefault(); st.src = 'studio'; st.glyph = 'H'; st.n = 0; build(); render(); };
  }
  build(); render();
}
A.ttdebugOpen = openDebugger;
var oldT = A.afterTools;
A.afterTools = function (m) { if (oldT) oldT(m); var d = document.createElement('details'); d.innerHTML = '<summary>🐞 TrueType Debugger</summary><button class="b p" id="ttdOpen">🐞 TrueType Debugger</button>'; m.appendChild(d); d.querySelector('#ttdOpen').onclick = openDebugger; };
root.StudioTTDebug = { open: openDebugger };
})(typeof window !== 'undefined' ? window : globalThis);
