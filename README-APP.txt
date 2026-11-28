تغییرات اپلیکیشن برای پیش‌نمایش گلیف با فونت‌های رمزنگاری‌شده (استودیوی فونت 2.3.0)

فقط دو فایل ویرایش شده (هیچ فایل جدیدی ساخته نشده). مسیرها نسبت به ریشهٔ مخزن (Persian-font-keyboard--main/) است؛ روی فایل‌های همان مسیر جایگزین کنید:
  PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard/fontstudio/FontStudioBridge.kt
  PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard/fontstudio/FontStudioShim.kt
یا patch را اعمال کنید:  patch -p1 < font-studio-render.patch  (از داخل پوشهٔ Persian-font-keyboard--main)

چه چیزی اضافه شد
1) FontStudioBridge.renderGlyphs(reqId, fontName, cpsJson, emPx)  — @JavascriptInterface
   - با Typeface خود اپ (FontManager.createTypefaceOrNull؛ شامل رمزنگاری‌شده‌ها) هر نویسه را در یک PNG شفاف رسم می‌کند.
   - فایل/بایت فونت هرگز برنامه را ترک نمی‌کند؛ فقط تصویر نویسه.
   - فقط نام‌هایی که در FontManager.listAvailableFonts هستند پذیرفته می‌شوند.
   - سقف: 64 نویسه در هر درخواست (تصویر کوچک ≤200px) و 8 نویسه برای تصویر بزرگ (تا 640px).
   - نویسه‌ای که فونت گلیف ندارد (Paint.hasGlyph) در خروجی نمی‌آید تا گلیف جایگزین سیستم نشان داده نشود.
   - رویداد: glyphsRendered {reqId, em, items:[{cp, adv(em), png(base64)}]} یا error.
2) getAppFonts() فیلد "renderable": true هم برمی‌گرداند.
3) FEATURES فقط یک مورد «اضافه» شد: "appFonts.render" (طبق قانون «فقط اضافه می‌شود»).
4) FontStudioShim: FontStudioHost.appFonts.renderGlyphs(name, cps, em) → Promise<{em, items}>.

نکته: کد با کامپایلر ساخته/اجرا نشد (در محیط من Kotlin نبود)؛ یک بار Build بگیرید. استودیوی 2.3.0 با اپ قدیمی هم کار می‌کند (فقط پیش‌نمایش فونت‌های رمزنگاری‌شده در دسترس نمی‌ماند).
