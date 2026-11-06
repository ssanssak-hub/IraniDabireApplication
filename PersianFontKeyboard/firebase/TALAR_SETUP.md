# تالار گفتگو + Claude (پارت ۳)

## ۱) قوانین Firestore
`firebase/firestore.rules` را منتشر کنید (کالکشن‌های جدید: `chatRooms/public/messages`, `chatBans`).
ایندکس جدیدی لازم نیست.

## ۲) سرور Claude (فقط برای پاسخ‌دادن Claude؛ چت بین کاربران بدون سرور هم کار می‌کند)
کلید Anthropic هرگز داخل اپ نمی‌گذارید؛ پیام کاربر با توکن ورودش به سرور می‌رود و سرور جواب را در تالار می‌نویسد.
1. فایل `server/chat-ai/api/chat-ai.js` را داخل پروژهٔ Vercel موجود (`dabire-email-server`، پوشهٔ `api/`) کپی کنید
   (یا پوشهٔ `server/chat-ai` را جداگانه دیپلوی کنید و آدرس را در `ChatRepository.kt` → `URL_AI` عوض کنید).
2. `firebase-admin` در dependencies باشد (در `server/chat-ai/package.json` هست).
3. در Vercel → Settings → Environment Variables:
   - `ANTHROPIC_API_KEY` = کلید API شما
   - `FIREBASE_SERVICE_ACCOUNT` = JSON سرویس‌اکانت (اگر سرور فعلی قبلاً Admin SDK را با متغیر دیگری راه‌اندازی می‌کند،
     تابع `initAdmin()` را با همان روش جایگزین کنید)
   - اختیاری: `CLAUDE_MODEL` (پیش‌فرض `claude-sonnet-5-5`)، `CHAT_AI_DAILY_LIMIT` (۳۰ در روز برای هر کاربر)،
     `CHAT_AI_MIN_GAP_MS` (۸۰۰۰)
4. دیپلوی کنید. تست: در تالار بنویسید «@claude سلام».

## نحوهٔ صدا زدن Claude
`@claude` در متن، کلید 🤖 کنار کادر نوشتن، پاسخ دادن به پیام Claude، یا منوی پیام ← «پرسیدن از Claude دربارهٔ این پیام».

## مدیریت
ادمین از منوی هر پیام می‌تواند پیام را حذف یا نوشتن آن کاربر را محدود/آزاد کند (`chatBans/{uid}`).
مصرف روزانهٔ Claude در `aiUsage/{uid}` ثبت می‌شود (فقط سرور دسترسی دارد).
