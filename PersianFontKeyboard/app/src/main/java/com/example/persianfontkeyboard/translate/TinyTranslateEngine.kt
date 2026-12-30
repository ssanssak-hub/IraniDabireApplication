package com.example.persianfontkeyboard.translate

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** در ترجمهٔ زنده (زیرنویس/کپشن) در context گذاشته می‌شود تا موتور سریع‌ترین حالت را بردارد. */
object LiveMode : CoroutineContext.Element, CoroutineContext.Key<LiveMode> {
    override val key: CoroutineContext.Key<*> get() = this
}

/** گیرندهٔ ترجمهٔ نیمه‌کاره (متن تجمعی)؛ روی نخ پس‌زمینه صدا زده می‌شود. */
class PartialSink(val onText: (String) -> Unit) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<PartialSink>
}

/** ترجمهٔ آفلاین با بسته‌های دانلودی tinytranslate (مستقیم بین دو زبان، بدون واسطهٔ انگلیسی). */
object TinyTranslateEngine : TEngine {
    override val id = TEngineIds.TINY
    override val maxChunk = 900

    private const val PREFS = "tinytranslate_prefs"

    // پرچم‌های کنترل، مطابق tinytranslate.h
    const val CTRL_SPEAKER_FEMALE = 1
    const val CTRL_INFORMAL = 2
    const val CTRL_FORMAL = 4
    const val CTRL_SPEAKER_MALE = 32

    private val mutex = Mutex()
    private val native by lazy { TinyTranslateNative() }
    private var core = 0L
    /** حداکثر دو جهت در حافظه (مثلاً fa→en و en→fa برای مکالمه)؛ ترتیب = قدیمی‌ترین اول. */
    private val loaded = LinkedHashMap<String, Long>(4, 0.75f, true)

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun beam(c: Context): Int = p(c).getInt("beam", 2)
    fun setBeam(c: Context, v: Int) = style(c, "beam", v)
    fun formality(c: Context): Int = p(c).getInt("formality", 0)
    fun setFormality(c: Context, v: Int) = style(c, "formality", v)
    fun speaker(c: Context): Int = p(c).getInt("speaker", 0)
    fun setSpeaker(c: Context, v: Int) = style(c, "speaker", v)

    /** زمان آخرین تغییر کیفیت/لحن؛ ترجمه‌های ذخیره‌شدهٔ قدیمی‌ترِ این موتور دوباره ساخته می‌شوند. */
    fun styleChangedAt(c: Context): Long = p(c).getLong("style_ts", 0L)
    private fun style(c: Context, k: String, v: Int) =
        p(c).edit().putInt(k, v).putLong("style_ts", System.currentTimeMillis()).apply()

    override suspend fun available(ctx: Context, from: String, to: String): Boolean =
        from != to && TinyTranslatePacks.ready(ctx, from, to) && TinyTranslateNative.available

    private fun translator(ctx: Context, from: String, to: String): Long {
        val key = "$from>$to"
        loaded[key]?.let { return it }
        fun path(n: String) = TinyTranslatePacks.file(ctx, n).absolutePath
        if (core == 0L) core = native.nCoreLoad(path(TinyTranslatePacks.CORE))
        check(core != 0L) { "tinytranslate core: " + native.nLastError() }
        while (loaded.size >= 2) {
            val eldest = loaded.keys.first()
            loaded.remove(eldest)?.let { native.nFree(it) }
        }
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        val h = native.nLoad(core, path(from), path("${from}_in"), path(to), path("${to}_out"), threads)
        check(h != 0L) { "tinytranslate: " + native.nLastError() }
        loaded[key] = h
        return h
    }

    override suspend fun translate(ctx: Context, text: String, from: String, to: String): String =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                // اگر حین انتظار برای نوبت، فایل‌ها حذف شده باشند
                check(TinyTranslatePacks.ready(ctx, from, to)) { "tinytranslate: files removed" }
                val h = translator(ctx, from, to)
                val context = currentCoroutineContext()
                val sink = context[PartialSink]
                val beam = if (context[LiveMode] != null) 1 else beam(ctx)
                val ctrl = formality(ctx) or speaker(ctx)
                // سطر به سطر تا پاراگراف‌بندی متن حفظ شود و لغو ترجمه زودتر اثر کند
                val done = ArrayList<String>()
                for (line in text.split('\n')) {
                    context.ensureActive()
                    if (line.isBlank()) {
                        done.add(line)
                        continue
                    }
                    val bytes = line.toByteArray(Charsets.UTF_8)
                    var last = ""
                    if (sink == null) {
                        val out = native.nTranslate(h, bytes, beam, ctrl)
                            ?: error(AppLang.t("موتور tinytranslate خروجی نداد", "tinytranslate returned nothing"))
                        last = String(out, Charsets.UTF_8)
                    } else {
                        val stream = native.nStreamNew(h, bytes, beam, ctrl)
                        check(stream != 0L) { "tinytranslate stream failed" }
                        try {
                            while (true) {
                                context.ensureActive()
                                last = String(native.nStreamNext(stream) ?: break, Charsets.UTF_8)
                                sink.onText((done + last).joinToString("\n"))
                            }
                        } finally {
                            native.nStreamFree(stream)
                        }
                    }
                    done.add(last)
                }
                done.joinToString("\n")
            }
        }

    /** پیش از حذف یا جایگزینی فایل‌ها صدا بزنید. */
    suspend fun release() = withContext(Dispatchers.Default) {
        mutex.withLock {
            loaded.values.forEach { native.nFree(it) }
            loaded.clear()
            if (core != 0L) native.nCoreFree(core)
            core = 0L
        }
    }
}
