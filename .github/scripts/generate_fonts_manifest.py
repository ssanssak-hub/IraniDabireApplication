#!/usr/bin/env python3
"""
تولید فهرست فونت‌ها برای اپلیکیشن «دبیره ایرانی».

استفاده:
    python3 generate_fonts_manifest.py <پوشه‌ی fonts>

دو فایل در همان پوشه ساخته می‌شود:
  - fonts-manifest.json : فهرست کامل (نام فایل، نام خانواده، نسخه، SHA-256، حجم).
                          اپلیکیشن برای «دانلود» و «تشخیص نسخه‌ی جدید» از همین فایل استفاده می‌کند.
  - fonts.json          : فقط آرایه‌ی نام فایل‌ها (فرمت قدیمی؛ برای سازگاری با نسخه‌های قبلی).

خروجی «قطعی» (deterministic) است: اگر فونت‌ها تغییر نکرده باشند، فایل‌ها هم بایت‌به‌بایت
یکسان می‌مانند و commit تازه‌ای ساخته نمی‌شود. فقط از کتابخانه‌ی استاندارد پایتون استفاده می‌شود.

معیار «نسخه‌ی جدید» در اپلیکیشن:
  نام فایل یکسان باشد و  (revision_milli بزرگ‌تر باشد  یا  revision_milli برابر ولی sha256 فرق کند).
  revision_milli = fontRevision (جدول head) × 1000 با گرد کردن صحیح.
"""
import hashlib
import json
import os
import struct
import sys

FONT_EXTS = (".ttf", ".otf", ".ttc", ".woff", ".woff2")
MANIFEST_NAME = "fonts-manifest.json"
LEGACY_NAME = "fonts.json"


def _sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def _table_dir_offset(data):
    tag = data[0:4]
    if tag == b"ttcf":  # مجموعه‌ی TrueType؛ اولین فونت
        return struct.unpack(">I", data[12:16])[0]
    return 0


def _find_table(data, wanted):
    base = _table_dir_offset(data)
    num = struct.unpack(">H", data[base + 4:base + 6])[0]
    for i in range(num):
        rec = base + 12 + i * 16
        if rec + 16 > len(data):
            break
        tag = data[rec:rec + 4]
        if tag == wanted:
            offset, length = struct.unpack(">II", data[rec + 8:rec + 16])
            return offset, length
    return None


def _decode(raw, platform):
    try:
        if platform in (0, 3):
            return raw.decode("utf-16-be").strip()
        return raw.decode("latin-1").strip()
    except Exception:
        return ""


def _name_strings(data):
    """{nameId: بهترین رشته} با اولویت: Windows انگلیسی ← Windows ← Mac ← بقیه."""
    found = {}
    t = _find_table(data, b"name")
    if not t:
        return found
    off = t[0]
    count, string_off = struct.unpack(">HH", data[off + 2:off + 6])
    best_rank = {}
    for i in range(count):
        r = off + 6 + i * 12
        if r + 12 > len(data):
            break
        platform, _enc, lang, name_id, length, offset = struct.unpack(">HHHHHH", data[r:r + 12])
        start = off + string_off + offset
        if start + length > len(data):
            continue
        text = _decode(data[start:start + length], platform)
        if not text:
            continue
        if platform == 3 and lang == 0x0409:
            rank = 0
        elif platform == 3:
            rank = 1
        elif platform == 1:
            rank = 2
        else:
            rank = 3
        if name_id not in best_rank or rank < best_rank[name_id]:
            best_rank[name_id] = rank
            found[name_id] = text
    return found


def read_font_info(path):
    with open(path, "rb") as f:
        data = f.read()
    family = ""
    version = ""
    revision_milli = 0
    try:
        names = _name_strings(data)
        family = names.get(16) or names.get(1) or ""
        version = names.get(5) or ""
        head = _find_table(data, b"head")
        if head:
            fixed = struct.unpack(">i", data[head[0] + 4:head[0] + 8])[0]
            # همان فرمول اپلیکیشن (FontMeta.kt): گرد کردن صحیح به هزارم
            revision_milli = (fixed * 1000 + 32768) >> 16
    except Exception as exc:  # فونت عجیب؛ ادامه می‌دهیم ولی نسخه صفر می‌ماند
        print("  هشدار: خواندن اطلاعات داخلی %s ممکن نشد (%s)" % (os.path.basename(path), exc), file=sys.stderr)
    return family, version, revision_milli


def build(fonts_dir):
    names = sorted(
        n for n in os.listdir(fonts_dir)
        if os.path.isfile(os.path.join(fonts_dir, n)) and n.lower().endswith(FONT_EXTS)
    )
    fonts = []
    for n in names:
        p = os.path.join(fonts_dir, n)
        family, version, rev = read_font_info(p)
        fonts.append({
            "file": n,
            "family": family or os.path.splitext(n)[0],
            "version": version,
            "revision_milli": rev,
            "sha256": _sha256(p),
            "size": os.path.getsize(p),
        })
    manifest = {"schema": 1, "count": len(fonts), "fonts": fonts}

    with open(os.path.join(fonts_dir, MANIFEST_NAME), "w", encoding="utf-8", newline="\n") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
        f.write("\n")
    with open(os.path.join(fonts_dir, LEGACY_NAME), "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(names, ensure_ascii=False, separators=(",", ":")))
    return manifest


def main():
    if len(sys.argv) != 2 or not os.path.isdir(sys.argv[1]):
        print("استفاده: generate_fonts_manifest.py <پوشه‌ی fonts>", file=sys.stderr)
        return 2
    manifest = build(sys.argv[1])
    print("✅ %s ساخته شد (%d فونت)" % (MANIFEST_NAME, manifest["count"]))
    for item in manifest["fonts"]:
        print("  - %s | %s | rev=%s | %d بایت | %s…" % (
            item["file"], item["family"], item["revision_milli"], item["size"], item["sha256"][:12]))
    return 0


if __name__ == "__main__":
    sys.exit(main())
