#!/usr/bin/env python3
"""
نسخه‌بندی، اعتبارسنجی و فهرست (meta) فایل تور آموزشی اولیهٔ «دبیره ایرانی».

فایل منبع (همان فایلی که داخل APK می‌رود و به مخزن دانلود هم فرستاده می‌شود):
    PersianFontKeyboard/app/src/main/assets/onboarding/onboarding.json

دستورها:
    python3 onboarding_manifest.py bump  [--file PATH]
        اگر محتوای فایل نسبت به آخرین نسخه تغییر کرده باشد:
          • version  یکی زیاد می‌شود،
          • revision_id  یک شناسهٔ یکتای تازه (UUID) می‌گیرد،
          • content_hash و updated به‌روز می‌شود.
        اگر تغییری نبود، فایل دست‌نخورده می‌ماند (خروجی قطعی/idempotent).

    python3 onboarding_manifest.py check [--file PATH]
        فقط اعتبارسنجی می‌کند و اگر فایل «ویرایش شده ولی bump نشده» باشد با کد ۱ خارج می‌شود.

    python3 onboarding_manifest.py version FILE
        فقط شمارهٔ نسخهٔ فایل را چاپ می‌کند (۰ اگر فایل نبود یا خراب بود).

    python3 onboarding_manifest.py meta  FILE OUTDIR
        فایل کوچک onboarding.meta.json (شناسه، نسخه، SHA-256، حجم) را کنار فایل اصلی می‌سازد.
        اپلیکیشن برای «بررسی نسخهٔ جدید» اول همین فایل کوچک را می‌خواند و فقط اگر نسخه فرق
        داشت کل فایل تور را دانلود می‌کند، و با sha256 آن سلامت فایل دانلودشده را می‌سنجد.

فیلدهای هدر فایل تور:
    schema        نسخهٔ قالب فایل (عدد)
    file_id       شناسهٔ ثابت این فایل (UUID5؛ هرگز عوض نمی‌شود)
    revision_id   شناسهٔ یکتای هر ویرایش (UUID4؛ با هر تغییر محتوا عوض می‌شود)
    version       شمارهٔ نسخه (عدد صحیح؛ با هر تغییر محتوا +۱)
    content_hash  SHA-256 محتوای «معنایی» (همه‌چیز جز version / revision_id / content_hash / updated)
    updated       تاریخ آخرین تغییر (میلادی، به وقت تهران)
    notes         یادداشت تغییرات (در پنجرهٔ بروزرسانی به کاربر نشان داده می‌شود)
    tours         فهرست پیام‌ها

فقط از کتابخانهٔ استاندارد پایتون استفاده می‌شود.
"""
import argparse
import hashlib
import json
import os
import re
import sys
import uuid
from datetime import datetime, timedelta, timezone

DEFAULT_FILE = "PersianFontKeyboard/app/src/main/assets/onboarding/onboarding.json"
MENU_XML = "PersianFontKeyboard/app/src/main/res/menu/drawer_menu.xml"
ONBOARDING_KT_DIR = ("PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard/"
                     "onboarding")
META_NAME = "onboarding.meta.json"

SCHEMA = 2
FILE_ID_SEED = "https://github.com/ssanssak-hub/Ancient-Iranian-script-download-/onboarding/onboarding.json"

# این فیلدها در «content_hash» حساب نمی‌شوند (خودشان با تغییر محتوا عوض می‌شوند)
VOLATILE = ("version", "revision_id", "content_hash", "updated")
HEADER_ORDER = ("schema", "file_id", "revision_id", "version", "content_hash", "updated", "notes")

# حدهای اپلیکیشن (OnboardingStore)
MAX_TITLE = 80
MAX_TEXT = 1000
MAX_ICON = 8
MAX_FILE_BYTES = 400 * 1024   # اپ بیش از ۵۱۲ کیلوبایت را رد می‌کند؛ با حاشیهٔ امن


class Problems:
    def __init__(self):
        self.errors = []
        self.warnings = []

    def err(self, msg):
        self.errors.append(msg)

    def warn(self, msg):
        self.warnings.append(msg)


# ───────────────────────────── کمکی‌ها ─────────────────────────────

def load(path):
    with open(path, "r", encoding="utf-8") as f:
        text = f.read()
    if text.startswith("\ufeff"):
        text = text[1:]
    return json.loads(text)


def dumps(data):
    return json.dumps(data, ensure_ascii=False, indent=2) + "\n"


def canonical(data):
    body = {k: v for k, v in data.items() if k not in VOLATILE}
    return json.dumps(body, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def content_hash(data):
    return hashlib.sha256(canonical(data).encode("utf-8")).hexdigest()


def today_tehran():
    forced = os.environ.get("ONBOARDING_TODAY")
    if forced:
        return forced
    tehran = timezone(timedelta(hours=3, minutes=30))   # ایران ساعت تابستانی ندارد
    return datetime.now(tehran).strftime("%Y-%m-%d")


def norm_item(item):
    s = str(item).strip().lower()
    return s[4:] if s.startswith("nav_") else s


def known_keys():
    """نام آیتم‌های شناخته‌شده برای هشدار (نه خطا): منوی اصلی + دکمه‌های صفحهٔ تور."""
    keys = set()
    try:
        with open(MENU_XML, "r", encoding="utf-8") as f:
            keys.update(re.findall(r'android:id="@\+id/([A-Za-z0-9_]+)"', f.read()))
    except OSError:
        pass
    try:
        for name in sorted(os.listdir(ONBOARDING_KT_DIR)):
            if not name.endswith(".kt"):
                continue
            with open(os.path.join(ONBOARDING_KT_DIR, name), "r", encoding="utf-8") as f:
                keys.update(re.findall(r'"(onboarding_[a-z_]+)"', f.read()))
    except OSError:
        pass
    return keys


# ───────────────────────────── اعتبارسنجی ─────────────────────────────

def validate(data, path):
    p = Problems()
    if not isinstance(data, dict):
        p.err("ریشهٔ فایل باید یک شیء JSON باشد.")
        return p
    tours = data.get("tours")
    if not isinstance(tours, list) or not tours:
        p.err("بخش «tours» باید آرایهٔ غیرخالی باشد.")
        return p

    known = known_keys()
    seen = {}
    valid_enabled = 0
    for i, t in enumerate(tours):
        where = f"tours[{i}]"
        if not isinstance(t, dict):
            p.err(f"{where}: باید شیء باشد.")
            continue
        item = t.get("item")
        text = t.get("text")
        if not isinstance(item, str) or not item.strip():
            p.err(f"{where}: «item» لازم است.")
            continue
        where = f"{where} ({item})"
        if not isinstance(text, str) or not text.strip():
            p.err(f"{where}: «text» لازم است.")
            continue
        if "enabled" in t and not isinstance(t["enabled"], bool):
            p.err(f"{where}: «enabled» باید true/false باشد.")
        title = t.get("title", "")
        icon = t.get("icon", "")
        if not isinstance(title, str) or len(title) > MAX_TITLE:
            p.err(f"{where}: «title» باید رشته‌ای حداکثر {MAX_TITLE} نویسه باشد.")
        if not isinstance(icon, str) or len(icon) > MAX_ICON:
            p.err(f"{where}: «icon» باید یک ایموجی کوتاه (حداکثر {MAX_ICON} نویسه) باشد.")
        if len(text) > MAX_TEXT:
            p.err(f"{where}: متن {len(text)} نویسه است؛ حداکثر {MAX_TEXT}.")
        n = norm_item(item)
        if n in seen:
            p.err(f"{where}: تکراری است (هم‌نام با tours[{seen[n]}]).")
        else:
            seen[n] = i
        if known and re.match(r"^(nav|onboarding)_", item.strip()) and item.strip() not in known:
            p.warn(f"{where}: چنین آیتمی در منو/صفحهٔ تور پیدا نشد؛ اپ بی‌صدا نادیده‌اش می‌گیرد.")
        if t.get("enabled", True):
            valid_enabled += 1
    if valid_enabled == 0:
        p.err("هیچ پیام فعالی در فایل نیست.")

    for k in ("version",):
        if k in data and (not isinstance(data[k], int) or isinstance(data[k], bool) or data[k] < 1):
            p.err(f"«{k}» باید عدد صحیح مثبت باشد.")
    size = os.path.getsize(path) if os.path.exists(path) else 0
    if size > MAX_FILE_BYTES:
        p.err(f"حجم فایل {size} بایت است؛ بیش از حد مجاز ({MAX_FILE_BYTES}).")
    return p


def report(p):
    for w in p.warnings:
        print(f"::warning::{w}")
    for e in p.errors:
        print(f"::error::{e}")


# ───────────────────────────── بازسازی هدر ─────────────────────────────

def ordered(data):
    out = {}
    for k in HEADER_ORDER:
        if k in data:
            out[k] = data[k]
    for k, v in data.items():
        if k not in out and k != "tours":
            out[k] = v
    out["tours"] = data["tours"]
    return out


def stale_reason(data):
    """None اگر فایل سالم و به‌روز باشد؛ وگرنه دلیل کوتاه."""
    if data.get("schema") != SCHEMA:
        return "schema تنظیم نشده"
    if not data.get("file_id"):
        return "file_id ندارد"
    if not data.get("revision_id"):
        return "revision_id ندارد"
    if not data.get("content_hash"):
        return "content_hash ندارد"
    if data["content_hash"] != content_hash(data):
        return "محتوا ویرایش شده ولی نسخه bump نشده"
    return None


def bump(data):
    """(data جدید, changed)"""
    data = dict(data)
    data["schema"] = SCHEMA
    data.setdefault("file_id", str(uuid.uuid5(uuid.NAMESPACE_URL, FILE_ID_SEED)))
    data.setdefault("notes", "")
    old_hash = data.get("content_hash")
    new_hash = content_hash(data)
    if old_hash == new_hash and data.get("revision_id") and isinstance(data.get("version"), int):
        return ordered(data), False
    data["version"] = int(data.get("version") or 0) + 1
    data["revision_id"] = str(uuid.uuid4())
    data["content_hash"] = new_hash
    data["updated"] = today_tehran()
    return ordered(data), True


# ───────────────────────────── فرمان‌ها ─────────────────────────────

def gh_output(**kv):
    path = os.environ.get("GITHUB_OUTPUT")
    if not path:
        return
    with open(path, "a", encoding="utf-8") as f:
        for k, v in kv.items():
            f.write(f"{k}={v}\n")


def cmd_bump(args):
    data = load(args.file)
    p = validate(data, args.file)
    report(p)
    if p.errors:
        return 1
    new, changed = bump(data)
    if changed:
        with open(args.file, "w", encoding="utf-8", newline="\n") as f:
            f.write(dumps(new))
        print(f"🔖 فایل تور تغییر کرده بود → نسخهٔ {new['version']} | revision_id={new['revision_id']}")
    else:
        # اگر فقط قالب‌بندی فرق دارد، همان را یکدست می‌کنیم (بدون bump)
        text = dumps(new)
        with open(args.file, "r", encoding="utf-8", newline="") as f:
            current = f.read()
        if current != text:
            with open(args.file, "w", encoding="utf-8", newline="\n") as f:
                f.write(text)
            print("ℹ️ فقط قالب‌بندی فایل یکدست شد (محتوا همان است؛ نسخه bump نشد).")
        else:
            print(f"✅ تغییری نیست؛ نسخهٔ {new['version']} | revision_id={new['revision_id']}")
    gh_output(changed=str(changed).lower(), version=new["version"], revision_id=new["revision_id"])
    return 0


def cmd_check(args):
    data = load(args.file)
    p = validate(data, args.file)
    report(p)
    if p.errors:
        return 1
    why = stale_reason(data)
    if why:
        print(f"::error::فایل تور آماده نیست: {why}. دستور "
              f"`python3 .github/scripts/onboarding_manifest.py bump` را اجرا کنید.")
        return 1
    print(f"✅ فایل تور سالم و به‌روز است: نسخهٔ {data['version']} | {data['revision_id']}")
    return 0


def cmd_version(args):
    try:
        v = load(args.file).get("version", 0)
        print(v if isinstance(v, int) and not isinstance(v, bool) and v > 0 else 0)
    except Exception:
        print(0)
    return 0


def cmd_meta(args):
    data = load(args.file)
    p = validate(data, args.file)
    report(p)
    if p.errors:
        return 1
    why = stale_reason(data)
    if why:
        print(f"::error::برای ساخت meta ابتدا باید bump انجام شود: {why}")
        return 1
    with open(args.file, "rb") as f:
        raw = f.read()
    entries = sum(1 for t in data["tours"] if t.get("enabled", True))
    meta = {
        "schema": SCHEMA,
        "file": os.path.basename(args.file),
        "file_id": data["file_id"],
        "revision_id": data["revision_id"],
        "version": data["version"],
        "updated": data.get("updated", ""),
        "content_hash": data["content_hash"],
        "sha256": hashlib.sha256(raw).hexdigest(),
        "size": len(raw),
        "entries": entries,
    }
    os.makedirs(args.outdir, exist_ok=True)
    out = os.path.join(args.outdir, META_NAME)
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        f.write(dumps(meta))
    print(f"🧾 {out}: نسخهٔ {meta['version']} • {meta['entries']} پیام • {meta['size']} بایت")
    return 0


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)

    b = sub.add_parser("bump")
    b.add_argument("--file", default=DEFAULT_FILE)
    b.set_defaults(fn=cmd_bump)

    c = sub.add_parser("check")
    c.add_argument("--file", default=DEFAULT_FILE)
    c.set_defaults(fn=cmd_check)

    v = sub.add_parser("version")
    v.add_argument("file")
    v.set_defaults(fn=cmd_version)

    m = sub.add_parser("meta")
    m.add_argument("file")
    m.add_argument("outdir")
    m.set_defaults(fn=cmd_meta)

    args = ap.parse_args()
    sys.exit(args.fn(args))


if __name__ == "__main__":
    main()
