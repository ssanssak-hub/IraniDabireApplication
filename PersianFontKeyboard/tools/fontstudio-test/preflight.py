#!/usr/bin/env python3
"""
بررسی پیش از انتشار بستهٔ «استودیو ساخت و ویرایش فونت».

  python tools/fontstudio-test/preflight.py <پوشهٔ createfonts> [--previous-version N]

پوشه باید font-studio.zip و fontstudio.meta.json را داشته باشد (همان چیزی که در مخزن منتشر می‌کنید).
بررسی‌ها: ۱) شبیه‌ساز نصب اپ  ۲) سیاست «بدون آپدیت اپ» (policy.json)  ۳) قواعد ایستا (CSP، کد بیرونی)
۴) تست واقعی UI در Chromium با شیم/CSP/فهرست قابلیت‌هایی که مستقیم از سورس Kotlin اپ خوانده می‌شود
۵) اعتبارسنجی فایل‌های فونت خروجی (در صورت نصب بودن fontTools).
کد خروج ۰ = همه چیز درست.
"""
import sys, os, re, json, subprocess, tempfile, zipfile, shutil, hashlib
from pathlib import Path

HERE = Path(__file__).resolve().parent
PROJ = HERE.parents[1]                                    # .../PersianFontKeyboard
KT = PROJ / 'app/src/main/java/com/example/persianfontkeyboard/fontstudio'
BIGFONT = PROJ / 'app/src/main/assets/fonts/irani_dAbirI.ttf'
failures, warnings = [], []


def ok(msg): print('  ✓', msg)
def bad(msg): print('  ✗', msg); failures.append(msg)
def warn(msg): print('  !', msg); warnings.append(msg)


def main():
    a = sys.argv[1:]
    if not a or a[0].startswith('-'):
        print(__doc__); sys.exit(2)
    pub = Path(a[0]).resolve()
    prev = int(a[a.index('--previous-version') + 1]) if '--previous-version' in a else None
    zip_p, meta_p = pub / 'font-studio.zip', pub / 'fontstudio.meta.json'
    for p in (zip_p, meta_p):
        if not p.is_file(): print('فایل پیدا نشد:', p); sys.exit(2)
    work = Path(tempfile.mkdtemp(prefix='fs-preflight-'))

    # ---- 0) آنچه از سورس اپ خوانده می‌شود ----
    print('\n[0] خواندن قرارداد از سورس اپ')
    shim = re.search(r'const val JS = """(.*?)"""', (KT / 'FontStudioShim.kt').read_text('utf-8'), re.S).group(1)
    if '$' in shim: bad('شیم نباید نویسهٔ $ داشته باشد')
    (work / 'host.js').write_text(shim, 'utf-8')
    ph = (KT / 'FontStudioPathHandler.kt').read_text('utf-8')
    csp = ''.join(re.findall(r'"((?:[^"\\]|\\.)*)"', re.search(r'const val CSP = (.*?)\n\n', ph, re.S).group(1)))
    (work / 'csp.txt').write_text(csp, 'utf-8')
    br = (KT / 'FontStudioBridge.kt').read_text('utf-8')
    fm = re.search(r'val FEATURES = listOf\((.*?)\)', br, re.S)
    features = re.findall(r'"([^"]+)"', fm.group(1)) if fm else []
    api = int(re.search(r'const val API_VERSION = (\d+)', br).group(1))
    ok(f'API_VERSION={api}, {len(features)} قابلیت اپ، CSP و host.js خوانده شد') if features else warn('FEATURES در Bridge.kt نیست (اپ قدیمی؟)')

    # ---- 1) شبیه‌ساز نصب ----
    print('\n[1] شبیه‌ساز دانلود/نصب اپ')
    r = subprocess.run([sys.executable, str(HERE / 'app_sim.py'), str(meta_p), str(zip_p)], capture_output=True, text=True)
    print(''.join('    ' + l + '\n' for l in r.stdout.strip().splitlines()))
    ok('نصب‌کننده بسته را می‌پذیرد') if r.returncode == 0 else bad('شبیه‌ساز نصب اپ رد کرد')

    # ---- 2) سیاست ----
    print('[2] سیاست «بدون آپدیت اپ»')
    pol = json.loads((HERE / 'policy.json').read_text('utf-8'))
    z = zipfile.ZipFile(zip_p); man = json.loads(z.read('manifest.json').decode('utf-8'))
    (ok if man.get('minAppVersionCode', 0) <= pol['maxMinApp'] else bad)(f"minAppVersionCode={man.get('minAppVersionCode')} (سقف {pol['maxMinApp']}) — بالاتر یعنی اپ‌های قدیمی بسته را رد می‌کنند")
    (ok if man.get('hostApi', 1) <= pol['maxHostApi'] else bad)(f"hostApi={man.get('hostApi')} (سقف {pol['maxHostApi']})")
    if prev is not None:
        (ok if man['versionCode'] > prev else bad)(f"versionCode={man['versionCode']} باید از نسخهٔ منتشرشدهٔ قبلی ({prev}) بزرگ‌تر باشد")
    if man.get('hostApi', 1) > api: bad('hostApi بسته از API_VERSION اپ فعلی بزرگ‌تر است')

    # ---- 3) قواعد ایستا ----
    print('[3] قواعد ایستا (CSP / کد بیرونی)')
    pkg = work / 'pkg'; z.extractall(pkg)
    rules = [
        (r'\son(?:click|change|input|load|error|submit|key\w+|mouse\w+|touch\w+|focus|blur)\s*=\s*\\?["\']', 'event handler درون‌خطی (CSP می‌بندد؛ از addEventListener یا .onclick = fn استفاده کنید)'),
        (r'\beval\s*\(|new\s+Function\s*\(|set(?:Timeout|Interval)\s*\(\s*["\']', 'eval / رشته‌اجرایی (CSP می‌بندد)'),
        (r'(?:src|href)\s*=\s*\\?["\']https?://|fetch\(\s*["\'`]https?://|url\(\s*["\']?https?://|importScripts|new\s+WebSocket|XMLHttpRequest|sendBeacon', 'درخواست/منبع اینترنتی (اپ همه‌چیز بیرونی را مسدود می‌کند)'),
    ]
    n = 0
    for f in pkg.rglob('*'):
        if f.suffix.lower() in ('.html', '.htm', '.js', '.mjs', '.css'):
            t = f.read_text('utf-8', 'ignore'); n += 1
            if f.suffix.lower() in ('.html', '.htm') and re.search(r'<script(?![^>]*\ssrc=)', t): bad(f'{f.name}: اسکریپت inline')
            for rx, why in rules:
                for m in re.finditer(rx, t):
                    bad(f"{f.relative_to(pkg)}: {why} ← {t[max(0, m.start()-20):m.end()+25]!r}"); break
    ok(f'{n} فایل متنی بررسی شد') if not failures else None

    # ---- 4) E2E ----
    print('\n[4] تست واقعی UI (Chromium، همان CSP/شیم/قابلیت‌های اپ)')
    out = work / 'out'
    env = dict(os.environ)
    cmd = ['node', str(HERE / 'e2e.js'), '--pkg', str(pkg), '--out', str(out), '--label', 'PREFLIGHT', '--bigfont', str(BIGFONT),
           '--csp', str(work / 'csp.txt'), '--shim', str(work / 'host.js'), '--features', ','.join(features)]
    r = subprocess.run(cmd, capture_output=True, text=True, env=env)
    if r.returncode != 0 and not (out / 'results.json').exists():
        bad('اجرای تست ناموفق بود (playwright نصب است؟ راهنمای README): ' + (r.stderr or r.stdout)[-300:])
    else:
        res = json.loads((out / 'results.json').read_text('utf-8'))
        for x in res['results']:
            (print('    ✓ ' + x['name']) if x['ok'] else (print('    ✗ ' + x['name'] + ' — ' + x['note']), failures.append('E2E: ' + x['name'])))
        if res['pageErrors']: bad('خطای صفحه: ' + res['pageErrors'][0])

    # ---- 5) اعتبار فایل‌های فونت ----
    print('\n[5] اعتبارسنجی فونت‌های خروجی')
    try:
        import fontTools  # noqa
        r = subprocess.run([sys.executable, str(HERE / 'validate.py'), str(out), str(BIGFONT)], capture_output=True, text=True)
        print(''.join('    ' + l + '\n' for l in r.stdout.strip().splitlines() if 'PASS' in l or 'FAIL' in l))
        if 'FAIL' in r.stdout or r.returncode != 0: bad('اعتبارسنجی فونت خروجی ناموفق')
    except ImportError:
        warn('fontTools نصب نیست (pip install fonttools)؛ اعتبارسنجی فونت رد شد')

    shutil.rmtree(work, ignore_errors=True)
    print('\n' + ('=' * 60))
    if failures:
        print(f'✗ آمادهٔ انتشار نیست — {len(failures)} مشکل:'); [print('   -', f) for f in failures]; sys.exit(1)
    print('✓ آمادهٔ انتشار: نصب، سیاست، CSP، UI و خروجی فونت همه درست است.' + (f' ({len(warnings)} هشدار)' if warnings else ''))


if __name__ == '__main__':
    main()
