package com.example.persianfontkeyboard

private const val GROUP_MAIN = "صفحهٔ اصلی"
private const val GROUP_SECTIONS = "بخش‌های اصلی برنامه"
private const val GROUP_TOOLS = "ابزارها و آموزش"
private const val GROUP_MEDIA = "زیرنویس و عکس"
private const val GROUP_INFO = "اطلاعات و بروزرسانی"

/**
 * جاهایی از برنامه که کاربر می‌تواند «ظاهر منو اصلی» (فونت، رنگ، افکت، سایه، جعبه، حرکت و …) را
 * علاوه بر خود منو روی آن‌ها هم اعمال کند. پیش‌فرض: هیچ‌کدام (فقط منو اصلی).
 *
 * انتخاب هر مورد در [MainMenuConfig.targets] ذخیره می‌شود؛ یعنی برای «منو اصلی ثابت» و
 * «منو اصلی متحرک» جدا از هم نگه داشته می‌شود و فقط وقتی اثر دارد که همان نوع منو فعال باشد.
 */
enum class MenuTarget(val key: String, val title: String, val group: String) {
    // ---- صفحهٔ اصلی ----
    TEXT_FRAME("text_frame", "کادر متن صفحهٔ اصلی (بالای برنامه)", GROUP_MAIN),

    SHORTCUT_BAR("shortcut_bar", "نوار میانبرها و دکمه‌های بالای صفحه (در سبک متن / هر دو)", GROUP_MAIN),
    SHORTCUT_SETTINGS("shortcut_settings", "تنظیمات میانبرها", GROUP_MAIN),
    WELCOME("welcome", "نام من و خوش‌آمدگویی (پنجرهٔ تنظیمات)", GROUP_MAIN),

    // ---- بخش‌های اصلی برنامه (همهٔ آیتم‌ها و پنجره‌های درون هر بخش) ----
    TEXT_SETTINGS("text_settings", "تنظیمات متن (همهٔ آیتم‌های درون آن)", GROUP_SECTIONS),
    SWIPE_TYPING("swipe_typing", "تایپ کشیدنی (تنظیمات و آیتم‌های درون آن)", GROUP_SECTIONS),
    SPEAKING_APP("speaking_app", "اپلیکیشن سخنگو (TalkBack)", GROUP_SECTIONS),
    HANDWRITING("handwriting", "واژه با دست‌خط (همهٔ صفحه‌ها و پنجره‌ها)", GROUP_SECTIONS),
    DICTIONARY("dictionary", "فرهنگ واژگان (همهٔ صفحه‌ها و پنجره‌ها)", GROUP_SECTIONS),
    FREE_DESIGN_UI("free_design_ui", "طراحی آزاد (کل صفحه، گالری و پنجره‌ها)", GROUP_SECTIONS),
    SAVED_TEXTS("saved_texts", "متن‌های ذخیره‌شده", GROUP_SECTIONS),
    SUBTITLE_CREATE("subtitle_create", "ایجاد زیرنویس فیلم (همهٔ آیتم‌ها، کتابخانه و زیرنویس خودکار)", GROUP_SECTIONS),
    FONT_MANAGER("font_manager", "افزودن و انتخاب فونت", GROUP_SECTIONS),
    THEME_PICKER("theme_picker", "انتخاب تم اپلیکیشن (پنجرهٔ تم و تنظیمات تم متحرک / چندرسانه‌ای)", GROUP_SECTIONS),
    MAIN_MENU_SETTINGS("main_menu_settings", "تنظیمات منو اصلی (همین پنجره)", GROUP_SECTIONS),

    // ---- ابزارها و آموزش ----
    FREE_DESIGN_TEXT("free_design_text", "متن مستقل در طراحی آزاد", GROUP_TOOLS),
    SCRIPT_CONVERTER("script_converter", "تبدیل متن به دبیره‌های باستانی", GROUP_TOOLS),
    ALPHABET_TABLE("alphabet_table", "جدول آموزشی دبیره‌ها", GROUP_TOOLS),
    COMPARE_SCRIPTS("compare_scripts", "مقایسهٔ دبیره‌ها", GROUP_TOOLS),
    DAILY_WORD("daily_word", "واژهٔ روز", GROUP_TOOLS),
    QUIZ("quiz", "کوییز و تمرین دبیره‌ها", GROUP_TOOLS),
    REVIEW_CARDS("review_cards", "کارت‌های مرور واژگان", GROUP_TOOLS),
    WORD_GAME("word_game", "بازی واژگان", GROUP_TOOLS),
    PRINT_SYSTEM("print_system", "سامانه چاپگری", GROUP_TOOLS),

    // ---- زیرنویس و عکس ----
    SUBTITLE_LOOK("subtitle_look", "ظاهر زیرنویس (در ایجاد زیرنویس فیلم)", GROUP_MEDIA),
    WRITE_ON_IMAGE("write_on_image", "نوشتن روی عکس", GROUP_MEDIA),

    // ---- اطلاعات و بروزرسانی ----
    WEB_VERSION("web_version", "نسخه وب اپلیکیشن", GROUP_INFO),
    WEBSITE("website", "سازندگان و مخلفات", GROUP_INFO),
    ABOUT_APP("about_app", "درباره اپلیکیشن", GROUP_INFO),
    UPDATE("update", "استعلام نسخه جدید", GROUP_INFO),
    CHANGELOG("changelog", "تغییرات نسخه", GROUP_INFO),
    ONBOARDING("onboarding", "تور آموزشی اولیه", GROUP_INFO),
    ABOUT_DEV("about_dev", "اطلاعات سازنده و نرم‌افزار", GROUP_INFO),
    FEEDBACK("feedback", "انتقادات و پیشنهادات", GROUP_INFO);

    companion object {
        fun fromKey(key: String): MenuTarget? = values().firstOrNull { it.key == key }

        /** گروه‌ها به ترتیب نمایش. */
        fun groups(): List<String> = values().map { it.group }.distinct()

        fun inGroup(group: String): List<MenuTarget> = values().filter { it.group == group }

        /**
         * محل‌هایی که یک «صفحهٔ کامل» (Activity) هستند و با [MainMenuApply.attach] ثبت می‌شوند؛ لایهٔ تم متحرک /
         * چندرسانه‌ای فقط روی همین‌ها (نه پنجره‌ها) بر اساس «اولویت در تداخل» ([MenuLookPolicy]) خاموش می‌شود.
         */
        val SCREEN_LEVEL: Set<MenuTarget> by lazy {
            setOf(
                SCRIPT_CONVERTER, ALPHABET_TABLE, COMPARE_SCRIPTS, DAILY_WORD, QUIZ, REVIEW_CARDS, WORD_GAME,
                PRINT_SYSTEM, WRITE_ON_IMAGE, ONBOARDING, HANDWRITING, DICTIONARY, FREE_DESIGN_UI, SAVED_TEXTS,
                SUBTITLE_CREATE, FONT_MANAGER
            )
        }

        /** فقط کلیدهای معتبر را نگه می‌دارد (برای سازگاری با نسخه‌های بعدی/قبلی). */
        fun sanitize(keys: Set<String>): Set<String> {
            val valid = values().map { it.key }.toSet()
            return keys.filterTo(HashSet()) { it in valid }
        }
    }
}
