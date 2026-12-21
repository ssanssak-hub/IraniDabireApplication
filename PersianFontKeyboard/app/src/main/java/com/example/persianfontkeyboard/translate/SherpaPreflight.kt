package com.example.persianfontkeyboard.translate

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import java.io.File

/**
 * بررسی مدل sherpa پیش از سپردن آن به کتابخانهٔ بومی.
 *
 * ریشهٔ کرشی که هنگام «ترجمهٔ زنده» با مدل‌هایی مثل Shenava رخ می‌داد: sherpa-onnx اگر متادیتای لازم در فایل
 * ONNX نباشد یا نوع مدل را نشناسد، خطا نمی‌دهد و مستقیم `_Exit(-1)` را صدا می‌زند؛ پس کل برنامه (و پخش فیلم)
 * یکباره بسته می‌شد و هیچ try/catch جاوایی نمی‌توانست جلویش را بگیرد. اینجا همان شرط‌ها را از روی متادیتای فایل
 * پیش از ساخت تشخیص‌گر می‌سنجیم و در صورت ناسازگاری یک خطای جاوایی با پیام روشن می‌دهیم.
 *
 * اگر متادیتا خوانده نشد ([OnnxMeta.read] = null) قضاوتی نمی‌کنیم و مدل مثل قبل بارگذاری می‌شود.
 */
internal object SherpaPreflight {

    /** انواع «transducer» آیسفال که sherpa از روی متادیتای encoder می‌شناسد. */
    private val ICEFALL = setOf("conformer", "zipformer", "zipformer2", "zapformer")

    /** انواع transducer مدل‌های NeMo (مثل Parakeet و بسیاری از مدل‌های Fast-Conformer). */
    private val NEMO_RNNT = setOf("EncDecRNNTBPEModel", "EncDecHybridRNNTCTCBPEModel")

    private val NEMO_CTC = setOf("EncDecCTCModelBPE", "EncDecCTCModel", "EncDecHybridRNNTCTCBPEModel")

    private val WHISPER_KEYS = listOf(
        "n_text_layer", "n_text_ctx", "n_text_state", "n_vocab", "sot", "eot", "sot_sequence", "no_timestamps"
    )

    private val NEMO_TRANSDUCER_KEYS = listOf(
        "vocab_size", "subsampling_factor", "normalize_type", "pred_rnn_layers", "pred_hidden"
    )

    private val NEMO_CTC_KEYS = listOf("vocab_size", "subsampling_factor", "normalize_type")

    private val PARAFORMER_KEYS = listOf("vocab_size", "lfr_window_size", "lfr_window_shift", "neg_mean", "inv_stddev")

    fun meta(path: String): Map<String, String>? = if (path.isBlank()) null else OnnxMeta.read(File(path))

    /** مدل را رد می‌کند؛ پیام برای کاربر است. */
    fun refuse(faDetail: String, enDetail: String): Nothing = throw IllegalStateException(
        AppLang.t(
            "این مدل با ساختار مورد انتظار sherpa-onnx نمی‌خواند ($faDetail). اگر بدون این بررسی بارگذاری می‌شد، " +
                "خودِ sherpa کل برنامه را می‌بست. مدل دیگری انتخاب کنید یا نسخهٔ سازگار با sherpa-onnx آن را دانلود کنید.",
            "This model doesn't match the layout sherpa-onnx expects ($enDetail). Without this check sherpa itself would " +
                "have closed the whole app. Choose another model or download a sherpa-onnx compatible build of it."
        )
    )

    private fun missing(m: Map<String, String>, keys: List<String>): List<String> = keys.filter { m[it].isNullOrBlank() }

    /** فایل‌های لازم هستند و خوانده می‌شوند. */
    fun requireFile(path: String, label: String) {
        val f = File(path)
        if (path.isBlank() || !f.isFile || f.length() == 0L) {
            refuse("فایل $label پیدا نشد یا خالی است", "the $label file is missing or empty")
        }
    }

    /**
     * transducer: نوع را از متادیتای encoder می‌خواند. خروجی "nemo_transducer" یعنی باید `modelType` را همان بگذاریم؛
     * null یعنی به تشخیص خودکار sherpa بسپار (آیسفال، یا متادیتا خوانده نشد).
     */
    fun transducerType(enc: String, dec: String): String? {
        val em = meta(enc) ?: return null
        val mt = em["model_type"].orEmpty()
        return when {
            mt in ICEFALL -> {
                val dm = meta(dec)
                if (dm != null) {
                    val miss = missing(dm, listOf("vocab_size", "context_size"))
                    if (miss.isNotEmpty()) refuse("متادیتای decoder ناقص است: ${miss.joinToString()}", "decoder metadata is incomplete: ${miss.joinToString()}")
                }
                null
            }
            mt in NEMO_RNNT -> {
                val all = HashMap<String, String>(em)
                meta(dec)?.let { all.putAll(it) }
                val miss = missing(all, NEMO_TRANSDUCER_KEYS)
                if (miss.isNotEmpty()) refuse("متادیتای NeMo ناقص است: ${miss.joinToString()}", "NeMo metadata is incomplete: ${miss.joinToString()}")
                "nemo_transducer"
            }
            mt.isEmpty() -> refuse("متادیتای model_type در فایل encoder نیست", "no model_type metadata in the encoder file")
            else -> refuse("نوع «$mt» پشتیبانی نمی‌شود", "model_type “$mt” isn't supported")
        }
    }

    /** مدل جریانی (streaming) transducer: نبودن model_type در encoder قطعاً به بسته‌شدن برنامه می‌انجامد. */
    fun onlineTransducer(enc: String, dec: String) {
        val em = meta(enc) ?: return
        if (em["model_type"].isNullOrBlank()) {
            refuse("متادیتای model_type در فایل encoder نیست", "no model_type metadata in the encoder file")
        }
        meta(dec)?.let { dm ->
            val miss = missing(dm, listOf("vocab_size", "context_size"))
            if (miss.isNotEmpty()) refuse("متادیتای decoder ناقص است: ${miss.joinToString()}", "decoder metadata is incomplete: ${miss.joinToString()}")
        }
    }

    /** فایل‌های encoder/decoder که در شاخهٔ Whisper می‌روند واقعاً Whisper باشند. */
    fun requireWhisper(enc: String) {
        val em = meta(enc) ?: return
        val isWhisper = em["model_type"].orEmpty().startsWith("whisper")
        val miss = missing(em, WHISPER_KEYS)
        if (!isWhisper && miss.isNotEmpty()) {
            refuse(
                "این مدل Whisper نیست و نوع دیگرش شناخته نشد",
                "this isn't a Whisper model and its real type isn't recognized"
            )
        }
        if (miss.isNotEmpty()) refuse("متادیتای Whisper ناقص است: ${miss.joinToString()}", "Whisper metadata is incomplete: ${miss.joinToString()}")
    }

    /**
     * مدل تک‌فایلی (CTC و مانند آن): نوع را از متادیتا می‌خواند. خروجی یکی از
     * "nemo"، "zipformer_ctc"، "wenet"، "telespeech"، "paraformer" یا null (متادیتا نبود/نامشخص).
     */
    fun singleFileFamily(model: String): String? {
        val m = meta(model) ?: return null
        return when (m["model_type"].orEmpty()) {
            in NEMO_CTC -> "nemo"
            "zipformer2_ctc" -> "zipformer_ctc"
            "wenet_ctc" -> "wenet"
            "telespeech_ctc" -> "telespeech"
            "paraformer" -> "paraformer"
            else -> null
        }
    }

    /** پیش از ساخت شاخهٔ NeMo CTC: اگر متادیتا خوانده شد باید کامل باشد. */
    fun requireNemoCtc(model: String) {
        val m = meta(model) ?: return
        if (m["model_type"].orEmpty() !in NEMO_CTC) {
            refuse(
                "نوع این مدل تک‌فایلی شناخته نشد (model_type=${m["model_type"].orEmpty().ifBlank { "—" }})",
                "the type of this single-file model isn't recognized (model_type=${m["model_type"].orEmpty().ifBlank { "—" }})"
            )
        }
        val miss = missing(m, NEMO_CTC_KEYS)
        if (miss.isNotEmpty()) refuse("متادیتای NeMo ناقص است: ${miss.joinToString()}", "NeMo metadata is incomplete: ${miss.joinToString()}")
    }

    fun requireParaformer(model: String) {
        val m = meta(model) ?: return
        val miss = missing(m, PARAFORMER_KEYS)
        if (miss.isNotEmpty()) refuse("متادیتای Paraformer ناقص است: ${miss.joinToString()}", "Paraformer metadata is incomplete: ${miss.joinToString()}")
    }
}

/**
 * محافظ «حلقهٔ کرش» برای مدل‌های sherpa.
 *
 * حتی با [SherpaPreflight] ممکن است مدلی ناشناخته کتابخانهٔ بومی را بیندازد (یا حافظه تمام شود) و برنامه بسته شود.
 * پیش از بارگذاری نام مدل را می‌نویسیم و بعد از نخستین رمزگشایی موفق (یا بستن عادی) پاک می‌کنیم. اگر در اجرای بعدی
 * هنوز نوشته شده بود، یعنی بارگذاری آن مدل برنامه را کشته؛ آن را مسدود می‌کنیم تا کاربر در حلقهٔ «باز می‌شود و
 * دوباره بسته می‌شود» نیفتد. با حذف یا نصب دوبارهٔ مدل، مسدودی برداشته می‌شود.
 */
internal object SherpaCrashGuard {
    private const val PREFS = "sherpa_crash_guard"
    private const val PENDING = "pending"
    private const val BLOCKED = "blocked"

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * نسخهٔ منطق انتخاب تشخیص‌گر. با رفع باگ «non-streaming» (مدل آفلاین به تشخیص‌گر جریانی داده می‌شد و برنامه را می‌بست)،
     * مدل‌هایی که به‌خاطر همان باگ مسدود شده بودند (مثل Shenava rizeh-pizeh) یک‌بار آزاد می‌شوند تا کاربر مجبور به
     * حذف و نصب دوبارهٔ مدل نباشد. اگر مدلی واقعاً ناسازگار باشد، دوباره خودش مسدود می‌شود.
     */
    private const val REV = 2
    private const val REV_KEY = "rev"

    @Synchronized
    private fun migrate(c: Context) {
        val sp = p(c)
        if (sp.getInt(REV_KEY, 1) >= REV) return
        sp.edit().remove(BLOCKED).remove(PENDING).putInt(REV_KEY, REV).commit()
    }

    private fun blocked(c: Context): Set<String> {
        migrate(c)
        return p(c).getStringSet(BLOCKED, emptySet()) ?: emptySet()
    }

    /** فقط می‌پرسد: آیا این مدل پیش‌تر برنامه را بسته و مسدود شده؟ (بدون تغییر دادن چیزی؛ برای فهرست موتور تبدیل صدا به متن) */
    @Synchronized
    fun isBlocked(c: Context, id: String): Boolean = id in blocked(c)

    /** null = اجازهٔ بارگذاری؛ وگرنه پیام مسدودی. */
    @Synchronized
    fun begin(c: Context, id: String): String? {
        migrate(c)
        val sp = p(c)
        val pending = sp.getString(PENDING, null)
        var set = blocked(c)
        if (pending != null) {
            // بارگذاری یا نخستین رمزگشایی قبلی هرگز تمام نشد: برنامه وسط کار کشته شده است
            set = set + pending
            sp.edit().putStringSet(BLOCKED, set).remove(PENDING).commit()
        }
        if (id in set) {
            return AppLang.t(
                "این مدل دفعهٔ قبل هنگام بارگذاری یا نخستین تشخیص، برنامه را بست (ناسازگاری یا کمبود حافظه)، پس خاموش شد. " +
                    "آن را حذف و دوباره نصب کنید، یا مدل دیگری انتخاب کنید.",
                "This model closed the app last time while loading or on its first recognition (incompatible or out of memory), " +
                    "so it was switched off. Delete and install it again, or choose another model."
            )
        }
        sp.edit().putString(PENDING, id).commit()
        return null
    }

    /** بارگذاری و نخستین رمزگشایی بی‌مشکل گذشت (یا خطای جاوایی داد که یعنی برنامه نمرده است). */
    @Synchronized
    fun end(c: Context, id: String) {
        val sp = p(c)
        if (sp.getString(PENDING, null) == id) sp.edit().remove(PENDING).commit()
    }

    /** با حذف یا نصب دوبارهٔ مدل، مسدودی برداشته می‌شود. */
    @Synchronized
    fun clear(c: Context, id: String) {
        val sp = p(c)
        val e = sp.edit()
        if (id in blocked(c)) e.putStringSet(BLOCKED, blocked(c) - id)
        if (sp.getString(PENDING, null) == id) e.remove(PENDING)
        e.commit()
    }
}
