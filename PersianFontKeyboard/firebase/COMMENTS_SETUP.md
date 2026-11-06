# راه‌اندازی «ارسال نظر برای واژگان» (پارت ۱)

1. `firebase/firestore.rules` را در Firebase Console ← Firestore ← Rules منتشر کنید.
2. `firebase/firestore.indexes.json` را منتشر کنید (`firebase deploy --only firestore:indexes`)
   یا هنگام اولین خطای «ایندکس ساخته نشده» لینک داخل لاگ را باز کنید.
   دو ایندکس لازم است: `comments (collection group) createdAt` و `comments authorId+createdAt`.
3. برنامه را بسازید. هیچ Cloud Function یا سرور جدیدی لازم نیست.

## ساختار داده
- واژه‌های عمومی (`remote:…`): مثل قبل `words/{id}/comments` (نظرهای قدیمی حفظ می‌شوند).
- همهٔ واژه‌های دیگر: `wordThreads/{t_<sha1>}/comments`؛ کلید از «زبان|دبیره|واژهٔ نرمال‌شده» ساخته می‌شود،
  پس یک واژه در همهٔ دستگاه‌ها و دیکشنری‌ها یک گفتگوی مشترک دارد.
- هر نظر: `text, authorId, authorName, likeCount, createdAt, parentId?, replyToName?, editedAt?`
  (+ `wordTerm/wordFarsi/wordLanguage/wordScript` برای فهرست سراسری).
- ویرایش: فقط نویسنده و فقط `text` و `editedAt`. حذف: نویسنده یا ادمین.
