#!/usr/bin/env python3
"""Faithful port of the app's install pipeline (FontStudioRemote.parseMeta/downloadAndInstall hash check +
FontStudioInstaller.installFromStream + FontStudioManifest.parse) so a package can be checked off-device.
Usage: app_sim.py <meta.json> <font-studio.zip> [installedVersionCode]
Constants mirror: BuildConfig.APPLICATION_ID, VERSION_CODE (1 in build.gradle fallback), FontStudioBridge.API_VERSION."""
import sys, json, re, hashlib, zipfile, posixpath

APP_ID, APP_VERSION_CODE, API_VERSION = 'irani.script.keyboards', 1, 1
ALLOWED_EXT = set('html htm js mjs css json wasm map txt md png jpg jpeg webp svg gif ico woff woff2 ttf otf bin dat csv'.split())
MAX_ENTRIES, MAX_TOTAL, MAX_FILE, MAX_MANIFEST, MAX_META = 6000, 400 << 20, 120 << 20, 2 << 20, 32 * 1024


class Fail(Exception):
    pass


def android_opt_int(o, key, fallback=0):
    """org.json (Android) JSON.toInteger: Integer/Number -> int; String -> (int)Double.parseDouble or null -> fallback."""
    v = o.get(key)
    if isinstance(v, bool) or v is None:
        return fallback
    if isinstance(v, (int, float)):
        return int(v)
    if isinstance(v, str):
        try:
            return int(float(v))
        except ValueError:
            return fallback
    return fallback


def opt_str(o, key, fb=''):
    v = o.get(key)
    return fb if v is None else (str(v) if not isinstance(v, str) else v)


def parse_meta(raw: bytes):
    if len(raw) > MAX_META:
        raise Fail('فهرست نسخه بیش از حد بزرگ است.')
    o = json.loads(raw.decode('utf-8').lstrip('\ufeff'))
    v = android_opt_int(o, 'version', 0)
    if v <= 0:
        raise Fail('فهرست نسخهٔ مخزن معتبر نیست.  (parseMeta: optInt("version") = %d; مقدار فایل: %r)' % (v, o.get('version')))
    zip_name = opt_str(o, 'zip', 'font-studio.zip').strip()
    if not re.fullmatch(r'[A-Za-z0-9._-]{1,80}\.zip', zip_name):
        raise Fail('نام فایل بسته معتبر نیست.')
    return dict(version=v, versionName=opt_str(o, 'versionName'), sha256=opt_str(o, 'sha256').strip().lower(),
                size=android_opt_int(o, 'size', 0), zip=zip_name, minApp=android_opt_int(o, 'minAppVersionCode', 0))


def normalize(p):
    s = p.strip().replace('\\', '/')
    while s.startswith('./'):
        s = s[2:]
    if not s or s.startswith('/') or ':' in s:
        return None
    parts = s.split('/')
    if any(x in ('', '.', '..') for x in parts):
        return None
    return '/'.join(parts)


def parse_manifest(text):
    o = json.loads(text.lstrip('\ufeff'))
    fo = o.get('files')
    if not isinstance(fo, dict):
        raise Fail('فهرست فایل‌ها (files) در مانیفست نیست')
    files = {}
    for k, h in fo.items():
        path = normalize(k)
        if path is None:
            raise Fail('مسیر نامعتبر در مانیفست: ' + k)
        h = str(h).strip().lower()
        if not re.fullmatch(r'[0-9a-f]{64}', h):
            raise Fail('SHA-256 نامعتبر برای ' + k)
        files[path] = h
    entry = normalize(opt_str(o, 'entry', 'web/index.html'))
    if entry is None:
        raise Fail('مسیر ورودی نامعتبر است')
    if entry not in files:
        raise Fail('صفحهٔ ورودی (%s) در فهرست فایل‌ها نیست' % entry)
    m = dict(id=opt_str(o, 'id').strip(), appId=opt_str(o, 'applicationId').strip(), versionCode=android_opt_int(o, 'versionCode', 0),
             versionName=opt_str(o, 'versionName').strip(), minApp=android_opt_int(o, 'minAppVersionCode', 0),
             hostApi=android_opt_int(o, 'hostApi', 1), entry=entry, files=files)
    if m['id'] != 'font-studio':
        raise Fail('این بسته مربوط به استودیو فونت نیست')
    if m['versionCode'] <= 0:
        raise Fail('شمارهٔ نسخهٔ بسته نامعتبر است')
    return m


def install(zip_path):
    z = zipfile.ZipFile(zip_path)
    manifest = None
    hashes, total, n = {}, 0, 0
    for info in z.infolist():
        n += 1
        if n > MAX_ENTRIES:
            raise Fail('تعداد فایل‌های زیپ بیش از حد است.')
        if info.is_dir():
            continue
        raw = info.filename
        if raw.startswith('__MACOSX/') or raw.endswith('.DS_Store') or raw.endswith('Thumbs.db'):
            continue
        name = normalize(raw)
        if name is None:
            raise Fail('مسیر نامعتبر در زیپ: ' + raw)
        data = z.read(info)
        if name == 'manifest.json':
            manifest = data
        elif name == 'manifest.sig':
            pass
        else:
            ext = name.rsplit('.', 1)[-1].lower() if '.' in name else ''
            if ext not in ALLOWED_EXT:
                raise Fail('نوع فایل مجاز نیست: ' + name)
            if len(data) > MAX_FILE or (total := total + len(data)) > MAX_TOTAL:
                raise Fail('حجم بسته بیش از حد مجاز است.')
            hashes[name] = hashlib.sha256(data).hexdigest()
    if manifest is None:
        raise Fail('این فایل بستهٔ استودیو نیست (manifest.json پیدا نشد).')
    m = parse_manifest(manifest.decode('utf-8'))
    if m['appId'] != APP_ID:
        raise Fail('این بسته برای برنامهٔ دیگری ساخته شده')
    if m['minApp'] > APP_VERSION_CODE:
        raise Fail('نیاز به نسخهٔ جدیدتر اپلیکیشن')
    if m['hostApi'] > API_VERSION:
        raise Fail('رابط میزبان جدیدتر لازم است')
    for path, h in m['files'].items():
        got = hashes.get(path)
        if got is None:
            raise Fail('فایل «%s» در زیپ نیست.' % path)
        if got != h:
            raise Fail('فایل «%s» خراب یا دستکاری‌شده است.' % path)
    for path in hashes:
        if path not in m['files']:
            raise Fail('فایل اضافه‌ای در زیپ هست که در مانیفست نیست: ' + path)
    return m


def main():
    meta_path, zip_path = sys.argv[1], sys.argv[2]
    installed = int(sys.argv[3]) if len(sys.argv) > 3 else 0
    ok = True
    print('1) check(): read fontstudio.meta.json')
    try:
        meta = parse_meta(open(meta_path, 'rb').read())
        print('   OK  version=%d versionName=%r zip=%s size=%d' % (meta['version'], meta['versionName'], meta['zip'], meta['size']))
    except Fail as e:
        print('   ✗ FetchException:', e); print('\nRESULT: ✗ app cannot even read the version index'); sys.exit(1)
    print('2) downloadAndInstall(): size + SHA-256 of downloaded zip')
    blob = open(zip_path, 'rb').read()
    got = hashlib.sha256(blob).hexdigest()
    if meta['size'] and meta['size'] != len(blob):
        print('   note: meta.size=%d but real size=%d (the app only logs size for progress)' % (meta['size'], len(blob)))
    if meta['sha256'] and got != meta['sha256']:
        print('   ✗ SHA mismatch'); sys.exit(1)
    print('   OK  sha256 matches', got[:16] + '…')
    print('3) FontStudioInstaller.installFromFile(): manifest, appId, per-file SHA-256, extras')
    try:
        m = install(zip_path)
    except Fail as e:
        print('   ✗ InstallException:', e); print('\nRESULT: ✗ install rejected'); sys.exit(1)
    print('   OK  installed versionCode=%d versionName=%s, %d files' % (m['versionCode'], m['versionName'], len(m['files'])))
    print('4) Version bookkeeping (FontStudioRemote.check):')
    if meta['version'] != m['versionCode']:
        print('   ✗ meta.version=%d but installed manifest.versionCode=%d → app would offer the same "update" forever' % (meta['version'], m['versionCode']))
        ok = False
    else:
        print('   OK  meta.version == manifest.versionCode == %d → Kind.UP_TO_DATE after install' % m['versionCode'])
    print('\nRESULT:', '✓ full pipeline passes' if ok else '✗ inconsistent versions')
    sys.exit(0 if ok else 1)


if __name__ == '__main__':
    main()
