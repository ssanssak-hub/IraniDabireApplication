رفع خطای بیلد release (compileReleaseKotlin)

خطا:
  Too many arguments for constructor(text, langTag, farsi): SpeechSettings.Plan
  فایل: mediatext/CastDubRenderer.kt خط 112

علت:
  سازندهٔ SpeechSettings.Plan فقط ۳ آرگومان داشت،
  ولی دوبله (CastDubRenderer، CastVoices، AheadDubber) صدا، افکت و سرعت هم می‌فرستد.
  کامپایلر روی اولین خطا متوقف شده بود؛ دو فایل دیگر هم همین مشکل را داشتند.

کار انجام‌شده:
  به Plan سه پارامتر اختیاری اضافه شد (پیش‌فرض‌ها رفتار قبلی را عوض نمی‌کنند):
    voice: String = ""
    fxId: String? = null
    rate: Float = 0
  AudioHelper و NeuralTts این مقدارها را موقع ساخت صدا استفاده می‌کنند
  (صدای مرد/زن گوینده، افکت همان گوینده، و سرعت بیشتر برای جا شدن جمله در بازه).

جایگذاری:
  این سه فایل را در ریشهٔ ریپو جایگزین کنید و دوباره بیلد بگیرید:
    PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard/dictionary/SpeechSettings.kt
    PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard/dictionary/AudioHelper.kt
    PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard/dictionary/NeuralTts.kt

کامیت: 5992842665d2f98b83cbfa8978d53444fe861bff (main)
