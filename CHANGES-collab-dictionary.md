# دیکشنری مشارکتی — فایل‌های تغییرکرده/جدید
جدید: CollabDictionary.kt, CollabPermissionsTest.kt
ویرایش: DictionaryDb.kt (نسخه DB=9 + MIGRATION_8_9), DictionaryRepository.kt, DictionaryDownload.kt,
DictionaryLink.kt, MyDictionariesActivity.kt, DownloadActivity.kt, AddEditWordActivity.kt,
WordDetailActivity.kt, WordAdapter.kt, firebase/firestore.rules
نکته: firestore.rules را حتماً دوباره Publish کنید (firebase deploy --only firestore:rules).

## رفع کرش فونت ایموجی آیفون
ویرایش: EmojiFontManager.kt, AndroidManifest.xml (largeHeap)
علت: رمزگشایی فایل چندده‌مگابایتی فونت روی نخ اصلی و در RAM (کمبود حافظه / ANR) پس از انتخاب فونت.

## صدا در دیکشنری مشارکتی (بدون Firebase Storage) + انتشار در گیت‌هاب
ویرایش: CollabDictionary.kt, DictionaryDb.kt (نسخه DB=10 + MIGRATION_9_10), DictionaryRepository.kt,
AddEditWordActivity.kt, MyDictionariesActivity.kt, DownloadActivity.kt, firebase/firestore.rules
- صدای کوتاه (کمتر از ۱۸۰ کیلوبایت) به‌صورت Base64 در Firestore (collabDictionaries/{id}/audio/{wordId}) ذخیره می‌شود؛ Storage لازم نیست.
- همگام‌سازی/دانلود، صدای آنلاین واژه‌ها را روی گوشی می‌گیرد.
- اگر صدا بزرگ بود یا ارسال نشد، می‌پرسد «ذخیره بدون صدای آنلاین؟» (صدا فقط محلی می‌ماند).
- آپلود در گیت‌هاب: از گزینه‌های دیکشنری مشارکتی (سازنده/ادمین اصلی).
- فقط firestore.rules را دوباره منتشر کنید.

## تالار کتیبه‌ها (VR): صدا، نقشه، آب‌وهوا
جدید: vr/VrMapLayout.kt, test/VrWeatherSoundTest.kt
ویرایش: vr/VrSound.kt, vr/VrAudio.kt, vr/VrEnv.kt, vr/VrHallRenderer.kt, vr/VrMiniMapView.kt,
vr/VrPrefs.kt, vr/VrHallActivity.kt, vr/VrXrActivity.kt
- صدای قدم واقعی‌تر: پاشنه و بعد پنجه (دو ضربه)، تق کفش روی سنگ، ضربهٔ گرفته روی فرش؛ ۵ نمونهٔ متفاوت.
- نفس: ایستاده = نفس آرام (هر ~۵ ثانیه)؛ راه رفتن = نفس‌نفس که به‌تدریج بالا می‌رود و بعد از ایستادن فرو می‌نشیند. کلید «صدای نفس» در ⚙.
- نقشه: نگه دارید و بکشید تا جای دلخواه ثابت شود (ذخیره می‌شود)، اندازه (کوچک/متوسط/بزرگ) و بازگرداندن به جای اول از ⚙.
- آب‌وهوای جدید «رعد و برق»: برق‌های تصادفی (تکی/دوتایی/سه‌تایی) با صاعقهٔ دیداری، رعد با تأخیر و بلندی متناسب فاصله، ۴ نوع رعد.
- صداهای محیط جدید: آواز پرنده (روز)، جیرجیرک (شب).
