#!/usr/bin/env python3
"""
بایگانی خودکار یادداشت انتشار هر نسخه.

release-notes/RELEASE_NOTES.md  ← یادداشت نسخهٔ جاری (همان که ویرایش می‌کنید)
release-notes/RELEASED_NOTES_<نسخه>.md  ← کپی خودکار برای «کنترل تغییرات نسخه»

قواعد:
  • اگر RELEASE_NOTES.md حداقل یک مورد («- ») داشته باشد، فایل RELEASED_NOTES_<نسخه>.md ساخته/به‌روز می‌شود.
  • نسخه از تیتر «### تغییرات در نسخه X اپلیکیشن» (یا «Changes in App Version X») خوانده می‌شود؛
    اگر تیتری نبود، versionName از app/build.gradle استفاده می‌شود.
  • شمارهٔ بیلد در نام فایل نمی‌آید: فقط نسخه‌ای مثل 2.6.5 (حداکثر سه بخش عددی).
  • کامنت‌های راهنما (<!-- -->) و خط‌های «---» در فایل بایگانی نمی‌آیند.
  • فایل نسخه‌های قبلی هرگز حذف یا بازنویسی نمی‌شود (فقط فایل همین نسخه به‌روز می‌شود).
  • ایمنی: اگر نسخهٔ تیتر RELEASE_NOTES.md با versionName در app/build.gradle نخواند (مثلاً نسخه را بالا برده‌اید
    ولی تیتر را عوض نکرده‌اید)، خطا می‌دهد و چیزی نمی‌نویسد تا فایل نسخهٔ قبلی با محتوای جدید بازنویسی نشود.
    (برای رد کردن این بررسی: --lenient)

اجرا:  python3 .github/scripts/archive_release_notes.py [--lenient]
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
NOTES_DIR = ROOT / "release-notes"
SRC = NOTES_DIR / "RELEASE_NOTES.md"
GRADLE = ROOT / "PersianFontKeyboard" / "app" / "build.gradle"

FA_HEAD = re.compile(r"^###\s*تغییرات\s+در\s+نسخه\s*v?(\d[0-9A-Za-z.\-]*)")
EN_HEAD = re.compile(r"(?i)^[-*\s]*changes\s+in\s+(?:app\s+)?(?:version\s+)?v?(\d[0-9A-Za-z.\-]*)")


def clean(text):
    out = []
    for line in text.replace("\r\n", "\n").split("\n"):
        t = line.strip()
        if (t.startswith("<!--") and t.endswith("-->")) or t == "---":
            continue
        out.append(line)
    return out


def norm(version):
    """فقط نسخه (حداکثر سه بخش عددی)؛ شمارهٔ بیلد حذف می‌شود."""
    m = re.match(r"(\d+(?:\.\d+){0,2})", version or "")
    return m.group(1) if m else None


def heading_version(lines):
    for rx in (FA_HEAD, EN_HEAD):
        for line in lines:
            m = rx.search(line.strip())
            if m:
                return m.group(1)
    return None


def gradle_version():
    if GRADLE.is_file():
        m = re.search(r'versionName\s*=?\s*"([^"]+)"', GRADLE.read_text(encoding="utf-8"))
        if m:
            return m.group(1)
    return None


def main():
    lenient = "--lenient" in sys.argv[1:]
    if not SRC.is_file():
        print("release-notes: RELEASE_NOTES.md پیدا نشد")
        return 0
    lines = clean(SRC.read_text(encoding="utf-8"))
    if not any(l.lstrip().startswith("- ") for l in lines):
        print("release-notes: موردی ثبت نشده؛ فایل نسخه ساخته نشد")
        return 0

    head = norm(heading_version(lines))
    app = norm(gradle_version())
    if head and app and head != app:
        print(
            f"❌ release-notes: نسخهٔ تیتر RELEASE_NOTES.md ({head}) با versionName در app/build.gradle ({app}) یکی نیست.\n"
            f"   اگر نسخهٔ جدید است، تیتر «### تغییرات در نسخه {app} اپلیکیشن» را (و تیتر English) اصلاح کنید؛\n"
            f"   وگرنه فایل RELEASED_NOTES_{head}.md با محتوای اشتباه بازنویسی می‌شد.",
            file=sys.stderr,
        )
        if not lenient:
            return 1
    version = head or app
    if not version:
        print("release-notes: نسخه تشخیص داده نشد", file=sys.stderr)
        return 1
    content = "\n".join(lines).strip() + "\n"
    out = NOTES_DIR / f"RELEASED_NOTES_{version}.md"
    if out.is_file() and out.read_text(encoding="utf-8") == content:
        print(f"release-notes: {out.name} از قبل به‌روز است")
    else:
        out.write_text(content, encoding="utf-8")
        print(f"release-notes: {out.name} ساخته/به‌روز شد")
    return 0


if __name__ == "__main__":
    sys.exit(main())
