package com.example.persianfontkeyboard.wordgame.learn

import android.content.Context

/** تنظیمات و پیشرفت «آموزش دبیره ایرانی» (SharedPreferences). */
object LearnSettings {
    private const val PREF = "irani_learn"
    private fun p(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun qScript(c: Context) = p(c).getInt("q_script", 3)
    fun setQScript(c: Context, v: Int) = p(c).edit().putInt("q_script", v).apply()
    fun aScript(c: Context) = p(c).getInt("a_script", 0)
    fun setAScript(c: Context, v: Int) = p(c).edit().putInt("a_script", v).apply()

    /** 0 = به سبک بازی واژگان (مهره/گزینه)، 1 = نوشتن */
    fun inputMode(c: Context) = p(c).getInt("input_mode", 0)
    fun setInputMode(c: Context, v: Int) = p(c).edit().putInt("input_mode", v).apply()

    fun minPercent(c: Context) = p(c).getInt("min_percent", 50)
    fun setMinPercent(c: Context, v: Int) = p(c).edit().putInt("min_percent", v.coerceIn(0, 100)).apply()
    fun maxScore(c: Context) = p(c).getInt("max_score", 100)
    fun setMaxScore(c: Context, v: Int) = p(c).edit().putInt("max_score", v.coerceIn(1, 10000)).apply()

    fun lockStages(c: Context) = p(c).getBoolean("lock_stages", true)
    fun setLockStages(c: Context, v: Boolean) = p(c).edit().putBoolean("lock_stages", v).apply()

    /** اصلاح خودکار k,g / c,ɟ؛ فقط با اجازهٔ کاربر (پیش‌فرض خاموش). */
    fun autoFixKg(c: Context) = p(c).getBoolean("auto_fix_kg", false)
    fun setAutoFixKg(c: Context, v: Boolean) = p(c).edit().putBoolean("auto_fix_kg", v).apply()

    /** اعمال خودکار دستور ذ (پیش‌فرض روشن). */
    fun zalRule(c: Context) = p(c).getBoolean("zal_rule", true)
    fun setZalRule(c: Context, v: Boolean) = p(c).edit().putBoolean("zal_rule", v).apply()

    /** IGi برای هر واژه‌ای که به «گی» ختم می‌شود (پیش‌فرض خاموش؛ رنگی ← rAnGi و با روشن‌بودن rAnIGi). */
    fun igiRule(c: Context) = p(c).getBoolean("igi_rule", false)
    fun setIgiRule(c: Context, v: Boolean) = p(c).edit().putBoolean("igi_rule", v).apply()

    /** ـُو (ضمه + و) ← Uv در مبدل فارسی ← دبیره (پیش‌فرض روشن). */
    fun uvRule(c: Context) = p(c).getBoolean("uv_rule", true)
    fun setUvRule(c: Context, v: Boolean) = p(c).edit().putBoolean("uv_rule", v).apply()

    /** «ی» میانجی ← P و e (پیش‌فرض خاموش). */
    fun ezafeRule(c: Context) = p(c).getBoolean("ezafe_rule", false)
    fun setEzafeRule(c: Context, v: Boolean) = p(c).edit().putBoolean("ezafe_rule", v).apply()

    /** تشخیص شناسه: م، ند و «ه + ام/ای/ایم/اید/اند» (پیش‌فرض خاموش). */
    fun shenaseRule(c: Context) = p(c).getBoolean("shenase_rule", false)
    fun setShenaseRule(c: Context, v: Boolean) = p(c).edit().putBoolean("shenase_rule", v).apply()

    /** شناخت پسوند «مان» (ساختمان ← sAxtIman)؛ پیش‌فرض خاموش. */
    fun manRule(c: Context) = p(c).getBoolean("man_rule", false)
    fun setManRule(c: Context, v: Boolean) = p(c).edit().putBoolean("man_rule", v).apply()

    /** حذف «ی» پس از مصوت (خدای ما ← xUdaP ma)؛ پیش‌فرض روشن. */
    fun dropYeRule(c: Context) = p(c).getBoolean("drop_ye_rule", true)
    fun setDropYeRule(c: Context, v: Boolean) = p(c).edit().putBoolean("drop_ye_rule", v).apply()

    /** لاتینِ واو عطف: o به‌جای va. */
    fun vavAsO(c: Context) = p(c).getBoolean("vav_o", false)
    fun setVavAsO(c: Context, v: Boolean) = p(c).edit().putBoolean("vav_o", v).apply()

    /** دو «ی» ← iy و خروجی فارسی با یک «ی» (پیش‌فرض روشن). */
    fun yyRule(c: Context) = p(c).getBoolean("yy_rule", true)
    fun setYyRule(c: Context, v: Boolean) { p(c).edit().putBoolean("yy_rule", v).apply(); loadRules(c) }

    /** گزینش کاربر برای واژه‌های دوگانه (خود، روی، خوی، پهلوی). */
    fun homograph(c: Context, word: String) = p(c).getInt("homo_$word", 0)
    fun setHomograph(c: Context, word: String, i: Int) { p(c).edit().putInt("homo_$word", i).apply(); loadRules(c) }

    /** دفتر خطاها: هر خط «فارسی، غلط، درست». */
    fun errorLog(c: Context) = p(c).getString("error_log", "").orEmpty()
    fun addError(c: Context, fa: String, wrong: String, right: String) {
        val lines = (errorLog(c).lines() + "$fa\t$wrong\t$right").filter { it.isNotBlank() }.takeLast(500)
        p(c).edit().putString("error_log", lines.joinToString("\n")).apply()
    }
    fun clearErrors(c: Context) = p(c).edit().remove("error_log").apply()

    // فهرست‌های استثنا: فقط تفاوت با پیش‌فرض ذخیره می‌شود تا واژه‌های تازهٔ برنامه هم برسند
    private val listKeys = listOf("man_add", "man_del", "ye_add", "ye_del")
    private val boolKeys = listOf("igi_rule", "man_rule", "drop_ye_rule", "uv_rule", "ezafe_rule", "shenase_rule",
        "auto_fix_kg", "vav_o", "yy_rule", "zal_rule", "loose_latin")

    private fun words(c: Context, key: String) =
        p(c).getString(key, "").orEmpty().split(Regex("\\s+")).filter { it.isNotEmpty() }

    private fun defaults(man: Boolean) = if (man) DabirehCore.defaultNotMan else DabirehCore.defaultKeepYe

    fun ruleList(c: Context, man: Boolean): List<String> {
        val k = if (man) "man" else "ye"
        val removed = words(c, "${k}_del").toSet()
        return (defaults(man) + words(c, "${k}_add")).distinct().filter { it !in removed }
    }

    fun setRuleList(c: Context, man: Boolean, text: String) {
        val k = if (man) "man" else "ye"
        val now = text.split(Regex("[\\s،,]+")).filter { it.isNotEmpty() }
        p(c).edit().putString("${k}_add", (now - defaults(man).toSet()).joinToString(" "))
            .putString("${k}_del", (defaults(man) - now.toSet()).joinToString(" ")).apply()
        loadRules(c)
    }

    fun optionsHidden(c: Context) = p(c).getBoolean("conv_options_hidden", false)
    fun setOptionsHidden(c: Context, v: Boolean) = p(c).edit().putBoolean("conv_options_hidden", v).apply()

    /** گزینه‌های مبدل را به [DabirehCore] می‌دهد؛ مبدل و دستیار صوتی هر دو از همین می‌خوانند. */
    fun loadRules(c: Context) {
        DabirehCore.igiDefault = igiRule(c)
        DabirehCore.uvDefault = uvRule(c)
        DabirehCore.manSuffix = manRule(c)
        DabirehCore.dropYe = dropYeRule(c)
        DabirehCore.ezafeDefault = ezafeRule(c)
        DabirehCore.shenaseDefault = shenaseRule(c)
        DabirehCore.fixKgDefault = autoFixKg(c)
        DabirehCore.vavAsO = vavAsO(c)
        DabirehCore.yyDefault = yyRule(c)
        DabirehWords.choice = DabirehWords.homographs.keys.associateWith { homograph(c, it) }
        DabirehCore.sharedExceptions = exceptionMap(c)
        DabirehWords.userReverse = exceptions(c).associate { it.second to it.first }
        DabirehCore.setRuleLists(ruleList(c, true), ruleList(c, false))
    }

    fun knownText(c: Context): String = p(c).getString("known_words", null)
        ?: DabirehCore.defaultKnown.entries.joinToString("\n") { "${it.key}=${it.value}" }
    fun setKnownText(c: Context, v: String) { p(c).edit().putString("known_words", v).apply(); loadKnown(c) }
    fun loadKnown(c: Context) {
        loadRules(c)
        DabirehCore.userKnown = knownText(c).lines().mapNotNull { line ->
            val word = line.substringBefore('=', "").trim()
            val v = line.substringAfter('=', "").trim()
            if (word.isEmpty() || v.isEmpty()) null
            else DabirehCore.normalizePersian(word) to (if (DabirehCore.isArabicScript(v)) DabirehCore.persianToKeys(v) else v)
        }.toMap()
    }

    private fun voice(c: Context) = c.getSharedPreferences("dabireh_write", Context.MODE_PRIVATE)

    /** همهٔ داده‌های کاربر در یک متن JSON. */
    fun backup(c: Context): String = org.json.JSONObject()
        .put("known_words", knownText(c)).put("user_exc", p(c).getString("user_exc", ""))
        .put("phrases", voice(c).getString("phrases", "")).put("say", voice(c).getString("say", ""))
        .put("rules", org.json.JSONObject().also { r ->
            boolKeys.forEach { if (p(c).contains(it)) r.put(it, p(c).getBoolean(it, false)) }
            listKeys.forEach { r.put(it, p(c).getString(it, "")) }
        }).toString()

    fun restore(c: Context, text: String): Boolean = runCatching {
        val j = org.json.JSONObject(text.trim())
        p(c).edit().putString("user_exc", j.getString("user_exc")).apply()
        voice(c).edit().putString("phrases", j.getString("phrases")).putString("say", j.getString("say")).apply()
        // پشتیبان‌های قدیمی بخش rules ندارند
        j.optJSONObject("rules")?.let { r ->
            val e = p(c).edit()
            boolKeys.forEach { if (r.has(it)) e.putBoolean(it, r.getBoolean(it)) }
            listKeys.forEach { if (r.has(it)) e.putString(it, r.getString(it)) }
            e.apply()
        }
        setKnownText(c, j.getString("known_words"))
    }.isSuccess

    /** استثناهای شخصی مبدل: «واژهٔ فارسی ← نگارش دبیره»؛ بر همهٔ قاعده‌ها مقدم‌اند. */
    fun exceptions(c: Context): List<Pair<String, String>> =
        p(c).getString("user_exc", "").orEmpty().lines().mapNotNull { l ->
            val i = l.indexOf('\t')
            if (i <= 0 || i == l.length - 1) null else l.substring(0, i) to l.substring(i + 1)
        }

    /** کلید: واژهٔ فارسی بی‌اعراب و نرمال‌شده؛ مقدار: کلیدهای دبیره. */
    fun exceptionMap(c: Context): Map<String, String> = exceptions(c).associate { DabirehCore.canonPersian(it.first) to it.second }

    private fun saveExceptions(c: Context, list: List<Pair<String, String>>) =
        p(c).edit().putString("user_exc", list.joinToString("\n") { it.first + "\t" + it.second }).apply()

    fun setException(c: Context, fa: String, keys: String) {
        val key = DabirehCore.canonPersian(fa)
        saveExceptions(c, exceptions(c).filter { DabirehCore.canonPersian(it.first) != key } + (fa.trim() to keys.trim()))
    }

    fun removeException(c: Context, fa: String) {
        val key = DabirehCore.canonPersian(fa)
        saveExceptions(c, exceptions(c).filter { DabirehCore.canonPersian(it.first) != key })
    }

    fun looseLatin(c: Context) = p(c).getBoolean("loose_latin", true)
    fun setLooseLatin(c: Context, v: Boolean) = p(c).edit().putBoolean("loose_latin", v).apply()

    fun config(c: Context) = QuizConfig(qScript(c), aScript(c), minPercent(c), maxScore(c), looseLatin(c))

    // پیشرفت هر مرحله
    fun bestPercent(c: Context, id: String) = p(c).getInt("best_$id", -1)
    fun passed(c: Context, id: String) = p(c).getBoolean("pass_$id", false)
    fun record(c: Context, id: String, percent: Int, passed: Boolean) {
        val e = p(c).edit()
        if (percent > bestPercent(c, id)) e.putInt("best_$id", percent)
        if (passed) e.putBoolean("pass_$id", true)
        e.apply()
    }
    fun markDone(c: Context, id: String) = p(c).edit().putBoolean("pass_$id", true).apply()
    fun resetProgress(c: Context) {
        val e = p(c).edit()
        for (k in p(c).all.keys) if (k.startsWith("best_") || k.startsWith("pass_")) e.remove(k)
        e.apply()
    }
}
