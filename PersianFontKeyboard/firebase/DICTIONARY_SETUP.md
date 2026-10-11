# راه‌اندازی Firebase برای «فرهنگ واژگان»

بدون این سه کار، جستجوی محلی و ورود از فایل کار می‌کند ولی بخش آنلاین (ثبت‌نام، ارسال واژه، جستجوی آنلاین) خطا می‌دهد.

## ۱) قوانین Firestore
کنسول Firebase ← Firestore Database ← Rules ← محتوای `firebase/firestore.rules` را جایگزین کنید ← Publish.
(قوانین قبلی فقط `/words` و `/users` را داشت و `admins`، `reports` و `dictionaries` را نداشت.)

## ۲) ایندکس جستجوی آنلاین
Firestore ← Indexes ← Composite ← Add index:
- Collection ID: `words`
- فیلد ۱: `status` (Ascending)
- فیلد ۲: `searchTerms` (Array contains)
- Query scope: Collection

یا اولین بار که «جستجوی آنلاین» را می‌زنید، لینک ساخت ایندکس در Logcat (خطای FAILED_PRECONDITION) چاپ می‌شود.

## ۳) ساخت ادمین
نیازی به Cloud Function یا Custom Claim نیست.
۱. در اپ با ایمیل خودتان ثبت‌نام کنید.
۲. Authentication ← Users ← مقدار «User UID» را کپی کنید.
۳. Firestore ← Start collection: `admins` ← Document ID = همان UID ← یک فیلد دلخواه (مثلاً `role` = `admin`).
۴. اپ را ببندید و دوباره باز کنید؛ در صفحهٔ «فرهنگ واژگان» دکمهٔ «پنل ادمین» می‌آید.

## Authentication
Email/Password از قبل فعال است. اگر ایمیل‌های بازیابی گذرواژه نمی‌رسند، در Authentication ← Templates بررسی کنید.

## دانلود دیکشنری (فاز ۲)
هر دیکشنریِ قابل‌دانلود یک سند در مجموعهٔ `dictionaries` است (از کنسول بسازید) و فایل JSON آن را روی GitHub Releases (یا هر نشانی https) بگذارید.
فیلدهای سند:
- `name` (string)، `description`، `language` (مثلاً `Old Persian - پارسی باستان`)، `script`، `direction` (`rtl`/`ltr`)
- `authorName`، `wordCount` (number)، `version` (number؛ با افزایش آن دکمهٔ «به‌روزرسانی» ظاهر می‌شود)
- `sizeBytes` (number، برای نوار پیشرفت)، `level` (`basic` / `intermediate` / `advanced`)
- `updatedAt` (timestamp)
- `status` = `approved` (الزامی، وگرنه برنامه نمی‌بیند)
- `downloadUrl` = نشانی https فایل JSON (همان قالب ورود/خروجی برنامه)

## فاز ۶: مدیریت، انتشار و اعلان‌ها
**قوانین Firestore را دوباره منتشر کنید** (فایل `firestore.rules` تغییر کرد: `contributors`، زیرمجموعهٔ `chunks`، نقش مشارکت‌کننده).

- **انتشار دیکشنری شخصی:** کاربر از «دیکشنری‌های من ← گزینه‌ها ← انتشار عمومی» می‌فرستد؛ در `dictionaries` با `status=pending` ساخته می‌شود و ادمین در «پنل ادمین ← دیکشنری‌های در انتظار» (با پیش‌نمایش) تأیید یا رد می‌کند. سپس در صفحهٔ «دانلود دیکشنری» دیده می‌شود. حداکثر ۵۰۰۰ واژه.
- **مشارکت‌کنندهٔ مورداعتماد:** ادمین در «مدیریت کاربران» نقش کاربر را به مشارکت‌کننده ارتقا می‌دهد؛ واژه‌های او بدون صف تأیید منتشر می‌شوند.
- **رتبه و نشان‌ها:** از مجموعهٔ `contributors` می‌آید (با هر تأیید واژه یکی اضافه می‌شود).
- **اعلان‌ها:** سوییچ «اعلان‌های فرهنگ واژگان» در صفحهٔ اصلی (هر ۶ ساعت یک‌بار با WorkManager؛ نیازی به سرور ندارد).
- شمارش‌های آمار (Count query) نیازی به ایندکس جدید ندارند.

## فاز ۷: امتیاز، نظرات و پشتیبان ابری
قوانین Firestore باز هم تغییر کرد: دوباره `firestore.rules` را Publish کنید (زیرمجموعه‌های `votes`، `comments` و `users/{uid}/backups`).
- لایک و نظر فقط روی واژه‌های **عمومی تأییدشده** (که از جستجوی آنلاین به گوشی آمده‌اند) دیده می‌شود.
- پشتیبان ابری خصوصی است و با حذف حساب پاک می‌شود. واژه‌های عمومی و نظرهایی که قبلاً ارسال کرده‌اید با حذف حساب پاک نمی‌شوند.
