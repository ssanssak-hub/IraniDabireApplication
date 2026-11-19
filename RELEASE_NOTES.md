این نسخهٔ اصلاح‌شدهٔ همان فایل اصلی است؛ هیچ موردی حذف یا خلاصه نشده و فقط غلط‌های تایپی، دسته‌بندی، هماهنگی فارسی/انگلیسی و کامل‌بودن جمله‌ها اصلاح شده است.

```markdown
<!-- ╔══════════════════════════════════════════════════════════════╗ -->
<!-- ║            📝 راهنمای یادداشت انتشار (RELEASE_NOTES)         ║ -->
<!-- ╚══════════════════════════════════════════════════════════════╝ -->
<!--  -->
<!-- 🔹 قبل از هر انتشار، تغییرات را زیر همین تیترها با جملات ساده بنویسید. -->
<!-- 🔹 هر مورد باید با «- » شروع شود (خط تیره + فاصله). -->
<!-- 🔹 تیتری که موردی ندارد را پاک کنید تا در Release خالی دیده نشود. -->
<!-- 🔹 خطوطی که مثل همین خط داخل کامنت هستند در Release نمایش داده نمی‌شوند. -->
<!-- 🔹 هر کامنت باید فقط یک خط باشد، و از خط جداکننده (سه خط تیره) استفاده نکنید. -->
<!-- 🔹 تا وقتی موردی ننویسید یا فایل را عوض نکنید، از پیام کامیت‌ها استفاده می‌شود. -->
<!--  -->
<!-- ┌────────────────── پیشوندهای کامیت (وقتی این فایل خالی است) ──────────────────┐ -->
<!-- │ feat:      ✨ ویژگی جدید            ← مثال: feat: افزودن انتخاب تم            │ -->
<!-- │ fix:       🐛 رفع باگ               ← مثال: fix: رفع کرش هنگام چرخش صفحه       │ -->
<!-- │ docs:      📚 مستندات               ← مثال: docs: بروزرسانی راهنما             │ -->
<!-- │ style:     🔧 ظاهر و چیدمان          ← مثال: style: بهبود فاصله دکمه‌ها         │ -->
<!-- │ refactor:  🔧 مرتب‌سازی کد           ← مثال: refactor: ساده‌سازی کیبورد         │ -->
<!-- │ perf:      🔧 سرعت و بهینه‌سازی      ← مثال: perf: بارگذاری سریع‌تر فونت        │ -->
<!-- │ chore:     ⚙️ کار فنی (نمایش داده نمی‌شود)                                     │ -->
<!-- │ build:     ⚙️ تنظیمات بیلد (نمایش داده نمی‌شود)                                │ -->
<!-- │ ci:        ⚙️ workflow (نمایش داده نمی‌شود)                                    │ -->
<!-- │ بدون پیشوند: 📌 سایر تغییرات                                                   │ -->
<!-- └──────────────────────────────────────────────────────────────────────────────┘ -->
<!--  -->
<!-- قالب کامل: نوع(محدوده): توضیح ← مثال: fix(keyboard): رفع نمایش اشتباه حرف U -->
<!-- پیشوند باید با حروف کوچک باشد و بلافاصله بعدش «:» بیاید. -->
<!--  -->
<!-- ────────────────────────── از اینجا به پایین را پر کنید ────────────────────────── -->
### تغییرات در نسخه جدید اپلیکیشن

### ✨ ویژگی‌های جدید
- ✨ افزوده شدن دانلود، ساخت و ارسال ایموجی متحرک در تالار عمومی، نظرات و ویرایشگر اصلی اپلیکیشن، و همچنین ارسال به برنامه‌های دیگر
- 🎙️ افزوده شدن آیکون «موتور تبدیل صدا به متن» و «موتور گفتار» به بالای صفحهٔ اصلی، کیبورد اپلیکیشن و صفحهٔ تبدیل دبیره
- 🎤 افزوده شدن «موتور تبدیل صدا به متن» به فرهنگ واژگان
- 🎲 افزوده شدن بازی واژگان و ده‌ها امکان دیگر
- 📋 افزوده شدن امکان اضافه‌کردن دست‌خط ویژهٔ خودتان برای هر واژه
- 🗃️ افزوده شدن قابلیت دانلود و ارسال استیکر ثابت و متحرک
- 🎲 افزوده شدن تایپ کشیدنی (Swipe Type)
- 🌐 افزوده شدن زبان انگلیسی به اپلیکیشن؛ آیتم «زبان / Language» در منوی اصلی، با تغییر کل اپلیکیشن به انگلیسی و چیدمان چپ‌به‌راست
- 🗣️ افزوده شدن آیتم «اپلیکیشن سخنگو» به منوی اصلی: توضیح کامل، وضعیت TalkBack، تنظیمات اعلان‌ها، خواندن هر کلید کیبورد با لمس و خواندن متن کادر اصلی
- 📜 افزوده شدن تور آموزشی اولیه برای اپلیکیشن (همچنین در انگلیسی)
- 🖍️ افزوده شدن دست‌کم ۵۰ قلم سه‌بعدی ثابت
- 🗨️ افزوده شدن تالار عمومی برای چت و پروفایل شخصی
- 🕹️ امکان چت با هوش مصنوعی
- 🤖 امکان ترجمهٔ آنلاین و تطبیق نوشته با واقعیت مجازی
- 🖨️ افزوده شدن قابلیت تبدیل متن به QR Code و برعکس
- 🖨️ امکان چاپ سه‌بعدی و دوبعدی
- 🔦 افزوده شدن «برش و حکاکی لیزری» (کنار چاپ سه‌بعدی در سامانهٔ چاپگری) با خروجی G-code برای لیزر دیود، CO₂ و CNC: عکس، SVG، DXF، متن فارسی و انگلیسی، شکل، بارکد و QR، برش لایه‌ای مدل سه‌بعدی، تست متریال، پیش‌نمایش مسیر، پل نگه‌دارنده، جبران کرف و ارسال مستقیم از راه Wi-Fi
- 🗃️ افزوده شدن قابلیت آپلود و دانلود فایل‌های صوتی یادگیری از و به مخزن اپلیکیشن برای زبان‌ها و دبیره‌های باستانی
- 🔐 افزوده شدن سیستم امنیتی یا قفل بیومتریک برای قفل‌کردن اپلیکیشن
- 🧩 افزوده شدن آیتم «ویجت صفحه اصلی» به منوی اصلی: افزودن مستقیم ویجت‌های «واژهٔ روز دبیره»، «واژهٔ روز فرهنگ واژگان» و ویجت تازهٔ «دسترسی سریع» به صفحهٔ خانهٔ گوشی، با تنظیم تم (کاغذی، تیره، فیروزه‌ای، شیشه‌ای، خودکار)، اندازهٔ نوشته، نمایش نگارش ایرانی، دکمهٔ تلفظ و معنی و انتخاب منبع واژه

### 🐛 باگ‌ها
- 🛠 رفع خطای بیلد و ستاره‌دار کردن واژه‌ها در «واژگان کاربردی» (این تغییر در پشتیبان نیز ذخیره می‌شود)
- 🔄 رفع چندین باگ در ناهمسانی و اتصال حروف در هام دبیره یا خط پهلوی کتابی
- 📚 رفع باگ همگام‌نشدن قلم‌های سه‌بعدی ثابت در تنظیمات منوی اصلی

### 🔧 بهبودها
- ✅ بهبود ساختار اپلیکیشن، تجربهٔ کاربری (UX) و فونت پیش‌فرض اپلیکیشن
- 🏆 بهبود حالت کوچک‌شده (Minimize) کتابخانه و امکان بزرگ‌نمایی
- 👾 افزودن امکان واکنش (ری‌اکت) ثابت و متحرک به پیام‌ها
- 🖨️ بهبود عملکرد چاپ سه‌بعدی

## 🇬🇧 English

### ✨ New features
- ✨ Added downloading, creating, and sending animated emoji in the public forum, comments, and the app’s main editor, as well as sending to other apps
- 🎙️ Added the “Speech to text” and “Speech engine” icons to the top of the main screen, the app keyboard, and the script converter
- 🎤 Added the “Speech to text” engine to the dictionary
- 🎲 Added a word game and dozens of other features
- 📋 You can now add your own handwriting for every word
- 🗃️ Added the ability to download and send static and animated stickers
- 🎲 Added swipe typing to the app keyboard
- 🌐 Added English to the app: new “زبان / Language” item in the main menu; switching to English makes the whole app English and left-to-right
- 🗣️ Added the “Talking app” item to the main menu: full description, TalkBack status, announcement settings, reading every keyboard key on touch, and reading the main text box
- 📜 Added an intro tour for the app (also available in English)
- 🖍️ Added at least 50 fixed 3D pens
- 🗨️ Added a public forum for chat and a personal profile
- 🕹️ AI chat
- 🤖 Online translation and matching text with virtual reality
- 🖨️ Added text-to-QR-code conversion and vice versa
- 🖨️ 3D and 2D printing
- 🔦 Added “Laser cutting and engraving” (next to 3D printing in the printing system) with G-code output for diode lasers, CO₂ lasers, and CNC: photos, SVG, DXF, Persian and English text, shapes, barcodes and QR codes, layered 3D model cutting, material testing, path preview, support bridges, kerf compensation, and direct Wi-Fi sending
- 🗃️ Upload and download learning audio files to and from the app repository for ancient languages and scripts
- 🔐 Added a biometric lock system for the app
- 🧩 Added the “Home screen widget” item to the main menu: add the “Script word of the day” and “Dictionary word of the day” widgets and the new “Quick access” widget straight to your home screen, with theme (Paper, Dark, Teal, Glass, Auto), text size, Iranian-script writing, pronunciation button and meaning options, and a choice of word source

### 🐛 Bug fixes
- 🛠 Fixed a build error and starring words in Common Words (it is also included in backups)
- 🔄 Fixed several bugs in letter mismatches and joins in Ham-Dabireh / Book Pahlavi script
- 📚 Fixed an issue where fixed 3D pens were not syncing in the main menu settings

### 🔧 Improvements
- ✅ Improved the app structure, UX, and the default app font
- 🏆 Improved the library’s minimize mode and added zoom
- 👾 Added the ability to add animated and static reactions to messages
- 🖨️ Improved 3D printing performance
```
