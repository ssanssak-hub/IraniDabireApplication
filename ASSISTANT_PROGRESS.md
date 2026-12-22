# پیشرفت دستیار صوتی
مرحلهٔ فعلی: ۷ (بازبینی کد انجام شد؛ آزمون گوشی مانده، DEVICE_TESTS.md) (راهنمای صفحه‌های اصلی) (کد نوشته شده؛ تست هسته قبول؛ برنامه build و روی گوشی آزمایش نشده)

## تصمیم‌ها
- AssistantCore مستقل از اندروید؛ هر صفحه با register دستور ثبت می‌کند.
- دستیار پیش‌فرض خاموش؛ لمس یا نگه‌داشتن 🎙 تنظیمات را باز می‌کند.
- در املا و تأیید، میکروفون خودکار دوباره گوش می‌دهد. پایان حرف فعلاً با انرژی صدا (نه silero).

- مرحلهٔ ۳: بیدارباش از روی متن تشخیص‌داده‌شده (WakeGate)؛ پاسخ صوتی با TextToSpeech اندروید؛ تمرین بدون اجرای واقعی («آموزش»، «رد کن»).
- محدودیت: بین دو ضبط فاصلهٔ کوتاهی هست؛ ضبط‌های بی‌پنجرهٔ دیگر برنامه بررسی نشده.

- مرحلهٔ ۴: AssistantHost روی همهٔ صفحه‌ها (بدون مدیریتی)؛ برو به، شماره‌ها، «… را بزن»، دستور ترکیبی با «سپس».
- بخش ۲: پنجره‌ها (WindowInspector، اندروید ۱۰+)، ببند، برو بالا/پایین، میانبر شخصی، «عکس کن و بفرست».
- مانده از ۴: دستور اختصاصی و آزمایش هر صفحه روی گوشی.
- مرحلهٔ ۶: مدل هوش مصنوعی هم دکمهٔ واردکردن دستی داشته باشد.

- مرحلهٔ ۵: Guide.kt برای ۱۱ صفحه، از نام دکمه‌های کد؛ بقیهٔ صفحه‌ها راهنما ندارند.

- مرحلهٔ ۶: LiteRT-LM 0.20.0 (Apache 2.0، minSdk 24، Maven) به‌جای llama.cpp که build بومی می‌خواهد و کنار whisper.cpp ممکن است در ggml تداخل کند. حجم APK حدود ۲۰ مگابایت برای arm64 بیشتر می‌شود.
- مدل پیش‌فرض Qwen3 0.6B (Apache 2.0، بدون ورود). Gemma 3 1B پشت مجوز است و دستی اضافه می‌شود. نشانی دانلود و اجرای مدل‌ها آزمایش نشده‌اند.
- مدل فقط برای جمله‌های نفهمیده، پیش‌فرض خاموش، خروجی JSON سخت‌گیرانه و همیشه با تأیید.
- رفع شد: هر دکمه با نامش، برو به و راهنما برای صفحه‌های کاربری، توقف/ادامهٔ دانلود، میکروفون باز بین ضبط‌ها.
- رفع شد: ارسال عکسِ متن طراحی‌دار، توضیح TalkBack، SCREENS.md.
- مانده: silero (واسط جدا ندارد)، آزمون روی گوشی و TalkBack، آزمون ۵۰ جمله، مرحلهٔ ۸ (اختیاری).

## دستورها
فارسی کردن کیبورد، خروجی عکس فروهر، پاک کردن متن (با تأیید)، طراحی آزاد، فایل‌های ذخیره‌شده، برگرد، بنویس، املا، نقطه، خط بعد، آخری را پاک کن، دوباره، لغو، کمک، دیگه گوش نده

## باقی‌مانده
آزمایش روی گوشی؛ بررسی کارهای هر صفحه (مرحلهٔ ۰)؛ مرحلهٔ ۷.

## ایده‌ها
لرزش کوتاه در شروع و پایان ضبط؛ پیشنهاد نزدیک‌ترین دستور («منظورتان … بود؟»).

## صفحه‌ها (از Manifest، 112 مورد)
- .AlphabetTableActivity
- .AppIconActivity
- .AudioStudioActivity
- .AutoSubtitleActivity
- .DailyWordActivity
- .EmojiFontActivity
- .EmojiMakerActivity
- .EmojiSystemActivity
- .FontDownloadActivity
- .FreeDesignActivity
- .FreeDesignGalleryActivity
- .HomeWidgetsActivity
- .ImageStudioLibraryActivity
- .ImageTextEditorActivity
- .LanguageRestartActivity
- .LiveMovieActivity
- .LiveMoviePlayerActivity
- .MainActivity
- .PahlaviWordsActivity
- .QuizActivity
- .ReviewCardsActivity
- .SatelliteTvActivity
- .SatelliteTvPlayerActivity
- .SavedFilesActivity
- .ScriptCompareActivity
- .ScriptConverterActivity
- .StickerSystemActivity
- .SubtitleBurnActivity
- .SubtitleLibraryActivity
- .dictionary.AddEditWordActivity
- .dictionary.AdminDictionaryManagerActivity
- .dictionary.AdminFeaturesActivity
- .dictionary.AdminLearningActivity
- .dictionary.AdminMessagesActivity
- .dictionary.AdminPanelActivity
- .dictionary.AdminPdfManagerActivity
- .dictionary.AdminQualityActivity
- .dictionary.ArTranslateActivity
- .dictionary.AuthActivity
- .dictionary.BatchRecordActivity
- .dictionary.BroadcastActivity
- .dictionary.CommentsFeedActivity
- .dictionary.CommentsHubActivity
- .dictionary.CorrectionsActivity
- .dictionary.DictionaryHubActivity
- .dictionary.DictionaryMergeActivity
- .dictionary.DictionaryQrActivity
- .dictionary.DownloadActivity
- .dictionary.GithubBrowserActivity
- .dictionary.ImportReceiverActivity
- .dictionary.InboxActivity
- .dictionary.InscriptionSearchActivity
- .dictionary.LanguagesActivity
- .dictionary.LearningBrowseActivity
- .dictionary.LearningFilesActivity
- .dictionary.MyAdminMessagesActivity
- .dictionary.MyDictionariesActivity
- .dictionary.MyStatsActivity
- .dictionary.MySubmissionsActivity
- .dictionary.OfflineTalarActivity
- .dictionary.OfflineTalarCameraActivity
- .dictionary.PdfExportActivity
- .dictionary.PendingDictionariesActivity
- .dictionary.PendingWordsActivity
- .dictionary.PrivacyPolicyActivity
- .dictionary.ProfileEditActivity
- .dictionary.QuickWordsActivity
- .dictionary.ReportsActivity
- .dictionary.SavedMessagesActivity
- .dictionary.SpeechEngineActivity
- .dictionary.StatsActivity
- .dictionary.SttEngineActivity
- .dictionary.StudyActivity
- .dictionary.TalarActivity
- .dictionary.TalarMembersActivity
- .dictionary.UserProfileActivity
- .dictionary.UsersActivity
- .dictionary.VrLobbyActivity
- .dictionary.WordCommentsActivity
- .dictionary.WordDetailActivity
- .dictionary.WordSearchActivity
- .dictionary.vr.VrHallActivity
- .dictionary.vr.VrXrActivity
- .fontstudio.FontStudioHostActivity
- .fontstudio.FontStudioHubActivity
- .handwriting.HandwritingHubActivity
- .handwriting.HandwritingListActivity
- .handwriting.HandwritingQuickActivity
- .handwriting.HandwritingWordActivity
- .library.presentation.ExternalPdfActivity
- .library.presentation.LibraryActivity
- .library.reader.PdfReaderActivity
- .mediatext.MediaToTextActivity
- .onboarding.OnboardingActivity
- .onboarding.OnboardingEditActivity
- .physical.PhysicalInputActivity
- .print.PrintSystemActivity
- .print.ScanEditorActivity
- .qr.QrTextActivity
- .security.LockActivity
- .security.SecurityActivity
- .stylus.StylusSystemActivity
- .translate.TranslateCameraActivity
- .translate.TranslateConversationActivity
- .translate.TranslateDubSettingsActivity
- .translate.TranslateEngineActivity
- .translate.TranslateFileActivity
- .translate.TranslatePackBatchActivity
- .translate.TranslatePacksActivity
- .wordgame.learn.IraniLearnActivity
- .wordgame.ui.ChoiceGameActivity
- .wordgame.ui.WordGameActivity

## بازبینی هنگام ادغام (۱۴۰۵/۱۰/۰۱)
رفع شد: کرش املا بدون کادر متن؛ اجرای دستور پشت قفل برنامه؛ دستیار روی صفحه‌های قفل/امنیت/مدیریتی؛ روشن‌شدن خودکار دوباره پس از «دیگه گوش نده»؛ دکمهٔ شناور هنگام خاموش‌بودن دستیار؛ ساخت TTS در همهٔ صفحه‌ها؛ فایل مدل در پشتیبان گوگل.
