پوشهٔ فایل‌های موتور تبدیل صدا به متن / Speech-to-text engine files folder

فارسی:
هر فایل مدل یا بستهٔ گفتار (با پسوند gz، zip، bin یا هر قالب دیگر) را اینجا بگذارید تا هنگام ساخت برنامه
داخل خود اپلیکیشن قرار بگیرد. در صفحهٔ «موتور تبدیل صدا به متن» ← «فایل‌های موتور» دیده می‌شود و می‌توانید آن را
انتخاب کنید. نوع فایل از روی محتوا تشخیص داده می‌شود (gz باز می‌شود؛ مدل Whisper و Vosk شناخته می‌شوند).
اگر این پوشه خالی باشد (فقط همین فایل راهنما) هیچ مشکلی پیش نمی‌آید.

English:
Put any model / speech pack file (gz, zip, bin or any other format) here and it is bundled into the app at
build time. It shows up under “Speech-to-text engine” → “Engine files” where you can select it. The type is
detected from the content (gz is unpacked; Whisper and Vosk models are recognized). An empty folder
(just this README) is perfectly fine.

tinyasr (.tzf / .tzf.gz): مدل‌های Zipformer از github.com/dkaraush/tinyasr (همان موتور رونویسی تلگرام).
برای اجرا علاوه بر فایل .tzf به فایل silero_vad.onnx هم نیاز است (هر دو را اینجا بگذارید یا در صفحهٔ موتور اضافه/دانلود کنید).
/ tinyasr .tzf models (the Telegram transcription engine) also need silero_vad.onnx; put both here or add/download them
in the engine page.
