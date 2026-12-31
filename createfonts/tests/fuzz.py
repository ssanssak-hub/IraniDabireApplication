# bidi استودیو (UAX #9) در برابر FriBidi روی رشته‌های تصادفی. اجرا: python3 fuzz.py <seed> <count>
import ctypes, ctypes.util, json, os, random, subprocess, sys

seed, count = int(sys.argv[1]), int(sys.argv[2])
rnd = random.Random(seed)
# FriBidi در دو حالت از استاندارد دور می‌شود (FSI بدون حرف قوی؛ پرانتز داخل embedding)،
# پس پرانتزها و کنترل‌های صریح جدا از هم آزموده می‌شوند و FSI کنار گذاشته شده است
COMMON = 'abz' 'אב' 'ابتسی' '123' '۱۲' '٣٤' '+-' '%$' ',.:/' '!?"' '  \t' '\u064e\u0651' '\u200c\u200e\u200f\u061c'
ALPHABETS = [COMMON + '()[]{}<>', COMMON + '\u202a\u202b\u202c\u202d\u202e' '\u2066\u2067\u2069']
# سطح نویسه‌هایی که قاعدهٔ X9 حذف می‌کند در استاندارد تعریف‌نشده است
REMOVED = set('\u200c\u202a\u202b\u202c\u202d\u202e')

fb = ctypes.CDLL(ctypes.util.find_library('fribidi') or 'libfribidi.so.0')


def reference(s, direction):
    n = len(s)
    cps = (ctypes.c_uint32 * n)(*map(ord, s))
    types, brackets, levels = (ctypes.c_uint32 * n)(), (ctypes.c_uint32 * n)(), (ctypes.c_int8 * n)()
    fb.fribidi_get_bidi_types(cps, n, types)
    fb.fribidi_get_bracket_types(cps, n, types, brackets)
    # FRIBIDI_PAR_ON / LTR / RTL
    base = ctypes.c_uint32({'auto': 0x40, 'ltr': 0x110, 'rtl': 0x111}[direction])
    if not fb.fribidi_get_par_embedding_levels_ex(types, brackets, n, ctypes.byref(base), levels):
        raise RuntimeError('fribidi failed')
    # قاعدهٔ L1 (فاصلهٔ پایان خط و پیش از tab) که FriBidi در این تابع اعمال نمی‌کند
    para = 1 if base.value & 1 else 0
    reset = True
    for i in range(n - 1, -1, -1):
        if s[i] == '\t':
            levels[i], reset = para, True
        elif reset and (s[i] == ' ' or s[i] in REMOVED or s[i] in '\u2066\u2067\u2068\u2069'):
            levels[i] = para
        else:
            reset = False
    return list(levels), para


# مورد ثابت: کنترل حذف‌شده (X9) میان RLI و tab نباید L1 را متوقف کند
cases = [('\u202ba\u2067\u202d\t', 'ltr')]
for k in range(count):
    alpha = ALPHABETS[k % 2]
    cases.append((''.join(rnd.choice(alpha) for _ in range(rnd.randint(1, 14))), rnd.choice(['auto', 'ltr', 'rtl'])))
here = os.path.dirname(os.path.abspath(__file__))
node = "const {load}=require(process.argv[1]); const FS=load(['shaper']); const c=JSON.parse(require('fs').readFileSync(0,'utf8'));" \
       "console.log(JSON.stringify(c.map(([s,d])=>{const r=FS.shape.bidi(Array.from(s).map(x=>({u:x.codePointAt(0)})),d);return [Array.from(r.levels),r.base];})))"
got = json.loads(subprocess.run(['node', '-e', node, os.path.join(here, 'load.js')], input=json.dumps(cases), capture_output=True, text=True, check=True).stdout)

fails = []
for (s, d), (levels, base) in zip(cases, got):
    want, para = reference(s, d)
    if base != para or any(levels[i] != want[i] for i, ch in enumerate(s) if ch not in REMOVED):
        fails.append((s, d, levels, want))
for s, d, a, b in fails[:8]:
    print('FAIL', d, ' '.join('%04X' % ord(c) for c in s), 'studio=%s ref=%s' % (a, b))
print('OK bidi: %d/%d برابر (seed %d)' % (len(cases) - len(fails), len(cases), seed))
sys.exit(1 if fails else 0)
