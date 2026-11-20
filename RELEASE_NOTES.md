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
- ✨ افزوه شدن دانلود ، ساخت و ارسال ایموجی متحرک در تالار عمومی و نظرات و ویرایشگر اصلی اپلیکیشن  همچنین ارسال به برنامه‌های دیگر
- 🎙️ افزوده شدن آیکون «موتور تبدیل صدا به متن» و «موتور گفتار» به بالای صفحهٔ اصلی، کیبورد اپلیکیشن و صفحهٔ تبدیل دبیره 
- 🎤 افزوده شدن «موتور تبدیل صدا به متن» به فرهنگ واژگان
- 🎲 افزوده شدن بازی واژگان و ده ها امکانات دیگر 
- 📋 افزودن شدن امکان اضافه کردن دست خط ویژه خودتان برای هر واژه
- 🗃️ افزودن شدن قابلیت دانلود و ارسال استیکر ثابت و متحرک 
- 🎲 افزوده شدن swipe type با تایپ کشیدنی
- 🌐 افزوده شدن زبان انگلیسی به اپلیکیشن 
- 🗣️ افزوده شدن آیتم «اپلیکیشن سخنگو» به منوی اصلی: توضیح کامل، وضعیت TalkBack، تنظیمات اعلام‌ها، خواندن هر کلید کیبورد با لمس و خواندن متن کادر اصلی
- 📜 افزوده شدن تور اولیه آموزشی برای اپلیکشین
- 🖍️ افزوده شدن دست کم ۵۰ قلم ۳ بعدی ثابت 
- 🗨️ افزوده شدن تالار عمومی برای چت و پروفایل شخصی
- 🕹️ امکان چت با هوش مصنوعی
- 🤖 امکان ترجمه بصورت آنلاین و تطابق نوشته با واقعیت مجازی
- 🖨️ افزودن شدن قابلیت تبدیل متن و qr code و برعکس 
- 🖨️ امکان چاپ سه بعدی و دو بعدی
- 🔦 افزوده شدن «برش و حکاکی لیزری» (کنار چاپ سه‌بعدی در سامانه چاپگری) با خروجی G-code برای لیزر دیود، CO2 و CNC: عکس، SVG، DXF، متن فارسی و انگلیسی، شکل، بارکد و QR، برش لایه‌ای مدل سه‌بعدی، تست متریال، پیش‌نمایش مسیر، پل نگهدارنده، جبران کرف و ارسال مستقیم از راه Wi-Fi
- 🖋️ افزوده شدن آیتم «سامانه قلم نوری» (Stylus / S-Pen) به منوی اصلی: نوشتن و نقاشی با قلم نوری با حساسیت به فشار، شیب و سرعت؛ ۷ نوع قلم (مداد و قلم‌مو با بافت دانه‌دار)، ته قلم و دکمهٔ کنار قلم با کار قابل تنظیم (پاک‌کن، برگرداندن، قطره‌چکان رنگ، جابه‌جایی بوم)، نشانگر شناور (Hover)، رد کف دست، حالت انگشت، حالت بدون تأخیر، واسنجی و آزمون فشار با منحنی پاسخ، پاک‌کن پیکسلی و خط‌به‌خط، چهار لایه، چند صفحه با خروجی PDF، پریست‌های قلم، صاف‌کردن خودکار خط راست/دایره/مستطیل با نگه‌داشتن قلم، تشخیص دست‌خط فارسی/انگلیسی/عربی به متن و درج در ویرایشگر اصلی، ارسال به «طراحی آزاد» و «نوشتن روی عکس»، ساخت استیکر، حاشیه‌نویسی روی عکس و اسکرین‌شات (با «اشتراک» از برنامه‌های دیگر)، برگرداندن و جلو بردن، بزرگ‌نمایی، ذخیره در گالری، اشتراک و ذخیرهٔ خودکار
- ✍️ نوشتن با دست‌خط در فرهنگ واژگان: دکمهٔ «✍» کنار کیبورد اپلیکیشن (در جست‌وجو، افزودن و ویرایش واژه، تالار و نظرها) دست‌خط فارسی، انگلیسی و عربی را با قلم نوری یا انگشت به متن تبدیل می‌کند؛ در «ساخت واژه با دست‌خط» هم دکمهٔ «تشخیص دست‌خط و نوشتن واژه» دست‌خط کشیده‌شده را به املای واژه تبدیل می‌کند
- 🗃️ افزودن شدن قابلیت آپلود و دانلود آهنگ فایل یادگیری از و به مخزن اپلیکیشن برای زبان ها و دبیره های باستانی 
- 🧩 افزوده شدن آیتم «ویجت صفحه اصلی» به منوی اصلی: افزودن مستقیم ویجت‌های «واژهٔ روز دبیره»، «واژهٔ روز فرهنگ واژگان» و ویجت تازهٔ «دسترسی سریع» به صفحهٔ خانهٔ گوشی، با تنظیم تم (کاغذی، تیره، فیروزه‌ای، شیشه‌ای، خودکار)، اندازهٔ نوشته، نمایش نگارش ایرانی، دکمهٔ تلفظ و معنی و انتخاب منبع واژه
### 🐛 باگ
- 🛠 رفع خطای بیلد و ستاره‌دار کردن واژه‌ها در واژگان کاربردی (ذخیره در پشتیبان هم می‌آید)
- 🔄 رفع چندین باگ در ناهمسانی حروف و اتصالات حروف در هام دبیره یا خط پهلوی کتابی
- 📚 رفع باگ در عدم هنگام سازی قلم های سه بعدی ثابت در تنظیمات منو اصلی
### 🔧 بهبودها
- ✅ بهبود در ساختار اپلیکیشن و UX و فونت پیشفرض اپلیکیشن
- 🏆 بهبود در حالت minimize کتابخانه و امکان بزرگ نمایی کردن
- 👾 امکان اضافه شدن اضافه کردن واکنش یا ریکت متحرک و ثابت به پیام ها
- 🖨️ بهبود در کارکرد چاپ سه بعدی
- 💾 تنظیمات «سامانه قلم نوری» در پشتیبان‌گیری و بازیابی هم ذخیره می‌شود و پیام راهنمای آن به تور آموزشی اولیه (فارسی و English) افزوده شد
- 🔐 افزوده شدن سیستم امنیتی یا قفل بیومتریک برای قفل کردن اپلیکشین 

## 🇬🇧 English
### ✨ New features
- ✨ Added downloading, creating, and sending animated emoji in the public forum, comments, and the app’s main editor, as well as sending to other apps
- 🎙️ Added the “Speech to text” and “Speech engine” icons to the top of the main screen, the app keyboard and the script converter 
- 🎤 Added the “Speech to text” engine to the dictionary
- 🎲 Added a word game and dozens of other features
- 📋 You can now add your own handwriting for every word
- 🗃️ Added the ability to download and send static and animated stickers
- 🎲 Added swipe typing to the app keyboard
- 🌐 Added English to the app: new “زبان / Language” item in the main menu; switching to English makes the whole app English and left-to-right
- 🗣️ Added the “Talking app” item to the main menu: full description, TalkBack status, announcement settings, reading every keyboard key on touch and reading the main text box
- 📜 Added an intro tour for the app (also available in English)
- 🖍️ Added at least 50 fixed 3D pens
- 🗨️ Added a public forum for chat and a personal profile
- 🕹️ AI chat
- 🤖 Online translation and matching text with augmented reality
- 🖨️ 3D and 2D printing
- 🔦 Added “Laser cutting and engraving” (next to 3D printing in the printing system) with G-code output for diode lasers, 
- 🖋️ Added the “Stylus system” (S-Pen) item to the main menu: write and draw with a stylus that reacts to pressure, tilt and speed; 7 pen types (pencil and brush with a grain texture), a configurable pen eraser end and side button (eraser, undo, color picker, pan), hover cursor, palm rejection, finger mode, low-latency mode, pressure calibration and test with a response curve, pixel and whole-stroke eraser, four layers, multiple pages with PDF export, pen presets, automatic snapping of lines/circles/rectangles when you hold the pen, handwriting recognition (Persian/English/Arabic) into text inserted in the main editor, sending to Free Design and Write on Image, sticker creation, annotating photos and screenshots (via “Share” from other apps), undo/redo, zoom, saving to the gallery, sharing and auto-save
- ✍️ Handwriting input in the Dictionary: the “✍” button next to the app keyboard (in word search, add/edit word, the forum and comments) turns Persian, English and Arabic handwriting into text with a stylus or finger; in “Create a word by handwriting” a “Recognize the handwriting as the word” button turns the drawn handwriting into the word’s spelling
- 🗃️ Upload and download learning audio files to and from the app repository for ancient languages and scripts
- 📠 Added text-to-QR-code conversion and vice versa
- 🔐 Added biometrics system for locking application 
- 🧩 Added the “Home screen widget” item to the main menu: add the “Script word of the day” and “Dictionary word of the day” widgets and the new “Quick access” widget straight to your home screen, with theme (Paper, Dark, Teal, Glass, Auto), text size, Iranian-script writing, pronunciation button and meaning options, and a choice of word source
### 🐛 Bug fixes
- 🛠 Fixed a build error and starring words in Common Words (it is also included in backups)
- 🔄 Fixed several bugs in letter mismatches and joins in Ham-Dabireh / Book Pahlavi script
- 📚 Fixed fixed 3D pens not syncing in the main menu settings
### 🔧 Improvements
- ✅ Improved the app structure, UX and the default app font
- 🏆 Improved the library's minimize mode and added zoom
- 👾 Added the ability to add animated and static reactions to messages
- 🖨️ Improved 3D printing
- 💾 Stylus system settings are now included in backup and restore, and its guide message was added to the intro tour (Persian and English)
