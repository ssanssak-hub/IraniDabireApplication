# پوشهٔ release-notes

| فایل | کاربرد |
|---|---|
| `RELEASE_NOTES.md` | یادداشت نسخهٔ جاری؛ همین فایل را ویرایش کنید («تغییرات نسخه» منوی اصلی) |
| `RELEASED_NOTES_<نسخه>.md` | بایگانی خودکار هر نسخه، مثلاً `RELEASED_NOTES_2.6.5.md` («کنترل تغییرات نسخه» منوی اصلی) |
| `VERSION_PLAN.md` | پیشنهادهای کاربران، پیش‌نویس و دیدگاه‌های نسخهٔ آینده |
| `RELEASED_NOTES_DETAILS_<نسخه>.md` | «جزئیات نسخه»؛ خودکار از دو فایل بالا ساخته می‌شود |

- فایل‌های `RELEASED_NOTES_<نسخه>.md` را دستی نسازید؛ هنگام بیلد (Gradle)، هنگام commit (هوک `.githooks/pre-commit`) و بعد از push (workflow `archive-release-notes.yml` که فایل را commit می‌کند) خودکار ساخته/به‌روز می‌شوند.
- نسخه از تیتر `### تغییرات در نسخه X اپلیکیشن` خوانده می‌شود؛ شمارهٔ بیلد لازم نیست.
- برای نسخهٔ جدید: شمارهٔ نسخه در تیتر `RELEASE_NOTES.md` را عوض کنید و تغییرات را بنویسید؛ فایل نسخه‌های قبلی دست‌نخورده می‌ماند.
- اجرای دستی: `python3 .github/scripts/archive_release_notes.py`
- **بررسی ایمنی:** اگر نسخهٔ تیتر `RELEASE_NOTES.md` با `versionName` در `app/build.gradle` یکی نباشد، بیلد/commit/workflow با پیام روشن متوقف می‌شود تا فایل نسخهٔ قبلی بازنویسی نشود. (رد کردن: `-PreleaseNotesLenient` در Gradle یا `--lenient` در اسکریپت)
