# بازی واژگان — پارت ۱: لایهٔ داده و منطق (بدون رابط کاربری)

فقط فایل‌های تازه؛ هیچ فایل موجودی تغییر نکرده است (build.gradle و Manifest دست‌نخورده).

wordgame/domain
- GameText.kt     شکستن واژه به حرف (surrogate، نشانه‌های ترکیبی، ZWNJ/ZWJ) و نرمال‌سازی مقایسه
- ScriptCompat.kt سازگاری واژه با خط، به‌صورت آماریِ خودکار (بدون جدول ثابت) + تشخیص جهت
- GameModels.kt   PlayKey، GameWord، LevelSet (صفحه‌بندی ۲۰تایی)، GameCatalog، Progression، WordMarkKey
- Scoring.kt      امتیاز بر پایهٔ درستی/زمان/راهنما + ستاره

wordgame/data
- GameDatabase.kt Room جدا (word_game.db): پیشرفت مرحله‌ها، نشست، تیک واژه‌ها
- GameWordSource.kt فهرست زبان/خط و مرحله‌ها مستقیم از دیکشنری داخلی (خودکار، آفلاین، کش حافظه)
- GameRepository.kt دروازهٔ ViewModel

پارت ۲: موتور بازی، ViewModel، تنظیمات، راهنما و سرویس تیک‌ها.
