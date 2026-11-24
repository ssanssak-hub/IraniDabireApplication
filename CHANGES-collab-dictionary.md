# دیکشنری مشارکتی — فایل‌های تغییرکرده/جدید
جدید: CollabDictionary.kt, CollabPermissionsTest.kt
ویرایش: DictionaryDb.kt (نسخه DB=9 + MIGRATION_8_9), DictionaryRepository.kt, DictionaryDownload.kt,
DictionaryLink.kt, MyDictionariesActivity.kt, DownloadActivity.kt, AddEditWordActivity.kt,
WordDetailActivity.kt, WordAdapter.kt, firebase/firestore.rules
نکته: firestore.rules را حتماً دوباره Publish کنید (firebase deploy --only firestore:rules).

## رفع کرش فونت ایموجی آیفون
ویرایش: EmojiFontManager.kt, AndroidManifest.xml (largeHeap)
علت: رمزگشایی فایل چندده‌مگابایتی فونت روی نخ اصلی و در RAM (کمبود حافظه / ANR) پس از انتخاب فونت.

## صدا در دیکشنری مشارکتی + انتشار در گیت‌هاب
جدید: firebase/storage.rules
ویرایش: app/build.gradle (firebase-storage-ktx), CollabDictionary.kt, DictionaryRepository.kt,
AddEditWordActivity.kt, MyDictionariesActivity.kt, firebase/firestore.rules
- صدای ضبط‌شده/انتخاب‌شده در Firebase Storage (collabAudio/…) ذخیره و لینکش در audioUrl واژه نوشته می‌شود؛ همه می‌شنوند.
- قوانین Storage: همان دسترسی Firestore (باز بودن، قفل واژه، سازنده/ادمین اصلی) + حداکثر ۳ مگابایت + فقط audio/*.
- آپلود در گیت‌هاب: از گزینه‌های دیکشنری مشارکتی (سازنده/ادمین اصلی)؛ اول همگام‌سازی و دریافت صدا، بعد جریان عادی آپلود.
- قوانین Storage را در Firebase Console ← Storage ← Rules منتشر کنید (یا firebase deploy --only storage).
