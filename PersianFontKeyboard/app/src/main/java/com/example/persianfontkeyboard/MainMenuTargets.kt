package com.example.persianfontkeyboard

private const val GROUP_MAIN = "صفحهٔ اصلی"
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

        /** فقط کلیدهای معتبر را نگه می‌دارد (برای سازگاری با نسخه‌های بعدی/قبلی). */
        fun sanitize(keys: Set<String>): Set<String> {
            val valid = values().map { it.key }.toSet()
            return keys.filterTo(HashSet()) { it in valid }
        }
    }
}
