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
import json
import re
import sys
import urllib.request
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


PLAN = NOTES_DIR / "VERSION_PLAN.md"


def plan_data():
    """(نسخهٔ آینده، {تیتر: [موردها]}) از VERSION_PLAN.md."""
    next_version, parts, current = "", {}, None
    if PLAN.is_file():
        for line in clean(PLAN.read_text(encoding="utf-8")):
            t = line.strip()
            if t.startswith("نسخه آینده:"):
                next_version = t.split(":", 1)[1].strip()
            elif t.startswith("## "):
                current = t[3:].strip()
            elif t.startswith("- ") and current:
                parts.setdefault(current, []).append(t)
    return next_version, parts


def write_details(version, lines):
    """RELEASED_NOTES_DETAILS_<نسخه>.md = «جزئیات نسخه»؛ فقط فایل نسخهٔ جاری نوشته می‌شود."""
    next_version, parts = plan_data()
    fa_lines = []
    for line in lines:
        if line.strip().startswith("## 🇬🇧"):
            break
        fa_lines.append(line.strip())
    count, section = {}, ""
    for t in fa_lines:
        if t.startswith("### "):
            section = t
        elif t.startswith("- "):
            key = "new" if "ویژگی" in section else "fix" if "باگ" in section else "better"
            count[key] = count.get(key, 0) + 1
    title = next((t for t in fa_lines if t.startswith("### تغییرات")), f"### تغییرات در نسخه {version} اپلیکیشن")
    n, f, b = count.get("new", 0), count.get("fix", 0), count.get("better", 0)

    def items(key, empty):
        return parts.get(key) or [f"- {empty}"]

    out = [
        title,
        "### ℹ️ اطلاعات و شمارهٔ نسخه",
        f"- نسخهٔ فعلی: {version}",
        f"- نسخهٔ آینده: {next_version or 'شماره‌اش بعداً اعلام می‌شود'}",
        f"- در این نسخه: {n} ویژگی جدید، {f} رفع باگ و {b} بهبود و تغییر دیگر",
        f"- تغییرات گفته‌شده روی نسخهٔ فعلی ({version}) اعمال شده است.",
        "- تغییرات نسخه‌های بعدی در زمان مقرر اعلام می‌شود.",
        "### 💡 پیشنهادهای کاربران (ویژگی، بهبود، رفع باگ و…)",
        *items("پیشنهادها", "هنوز پیشنهادی برای نمایش ثبت نشده است."),
        "### 📝 پیش‌نویس نسخهٔ آینده",
        *items("پیش‌نویس", "پیش‌نویس هنوز منتشر نشده است."),
        "### 💬 دیدگاه‌های دریافتی برای نسخهٔ آینده",
        *items("دیدگاه‌ها", "هنوز دیدگاهی ثبت نشده است."),
        "### 📮 چطور نظر بدهید",
        "- از منوی اصلی، «انتقادات و پیشنهادات» را بزنید یا دکمهٔ «ارسال پیشنهاد» همین صفحه را لمس کنید.",
        "- پیش‌نویس قول قطعی نیست؛ ممکن است موردی تغییر کند یا به نسخهٔ بعدتر برود.",
        "",
        "## 🇬🇧 English",
        f"Changes in version {version} of the application",
        "### ℹ️ Version information",
        f"- Current version: {version}",
        f"- Next version: {next_version or 'number to be announced'}",
        f"- In this version: {n} new features, {f} bug fixes and {b} improvements and other changes",
        f"- The listed changes apply to the current version ({version}).",
        "- Changes for later versions will be announced in due course.",
        "### 💡 User suggestions (features, improvements, bug fixes)",
        *items("Suggestions", "No suggestions have been recorded yet."),
        "### 📝 Draft for the next version",
        *items("Draft", "The draft has not been published yet."),
        "### 💬 Feedback received for the next version",
        *items("Feedback", "No feedback has been recorded yet."),
        "### 📮 How to send your view",
        "- Use “Feedback and suggestions” in the main menu, or “Send a suggestion” on this screen.",
        "- A draft is not a promise; an item may change or move to a later version.",
    ]
    content = "\n".join(out) + "\n"
    path = NOTES_DIR / f"RELEASED_NOTES_DETAILS_{version}.md"
    if not path.is_file() or path.read_text(encoding="utf-8") != content:
        path.write_text(content, encoding="utf-8")
        print(f"release-notes: {path.name} ساخته/به‌روز شد")


def fill_info(version):
    """جاهای خالی جدول اطلاعات (تاریخ، حداقل اندروید، حجم APK) را از مخزن پر می‌کند."""
    text = SRC.read_text(encoding="utf-8")
    new = text
    m = re.search(r"minSdk\s*=?\s*(\d+)", GRADLE.read_text(encoding="utf-8"))
    if m:
        sdk = int(m.group(1))
        android = {21: "5.0", 23: "6.0", 24: "7.0", 26: "8.0", 28: "9", 29: "10"}.get(sdk)
        if android:
            new = new.replace("Android X.X (API XX)", f"Android {android} (API {sdk})")
    try:
        url = "https://api.github.com/repos/ssanssak-hub/Ancient-Iranian-script-download-/releases/latest"
        with urllib.request.urlopen(url, timeout=15) as r:
            rel = json.load(r)
        if norm(rel["tag_name"].lstrip("v")) == version:
            new = new.replace("YYYY-MM-DD", rel["published_at"][:10])
            sizes = [a["size"] for a in rel["assets"] if a["name"].endswith(".apk")]
            if sizes:
                new = new.replace("XX مگابایت", f"{max(sizes) / 1048576:.0f} مگابایت")
    except Exception as e:
        print(f"release-notes: اطلاعات Release دریافت نشد: {e}")
    if new != text:
        SRC.write_text(new, encoding="utf-8")


def main():
    details_only = "--details-only" in sys.argv[1:]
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
    if not details_only:
        fill_info(version)
        lines = clean(SRC.read_text(encoding="utf-8"))
    write_details(version, lines)
    if details_only:
        return 0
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
