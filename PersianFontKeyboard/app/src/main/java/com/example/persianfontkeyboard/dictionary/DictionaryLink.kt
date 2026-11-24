package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import com.example.persianfontkeyboard.AppLang

/**
 * لینک مستقیم و QR دیکشنری.
 *  - دیکشنری منتشرشده/دانلودشده:  dabirelrani://dictionary/<شناسه>   (با باز شدن، صفحهٔ دانلود همان دیکشنری می‌آید)
 *  - دیکشنری کوچک و منتشرنشده:    dabirelrani://dictionary/inline?d=<متن فشرده‌شده>  (خودِ واژه‌ها داخل لینک/QR است)
 */
object DictionaryLink {
    const val SCHEME = "dabirelrani"
    const val HOST = "dictionary"
    private const val INLINE = "inline"

    /** بیشینهٔ طول لینک برای این‌که QR با دوربین‌های معمولی هم خوانده شود. */
    const val MAX_LINK_CHARS = 1900
    private const val MAX_INLINE_WORDS = 300
    private const val MAX_UNZIPPED = 400_000

    sealed class Parsed {
        class Remote(val id: String) : Parsed()
        class Inline(val file: DictFile) : Parsed()
    }

    class LinkInfo(val link: String, val note: String)

    fun remoteLink(remoteId: String): String = "$SCHEME://$HOST/${Uri.encode(remoteId)}"

    /** شناسهٔ آنلاین دیکشنری (اگر دانلود یا منتشر شده باشد)، وگرنه null. */
    fun remoteIdOf(c: Context, d: DictionaryEntity): String? =
        if (d.kind == DictKind.DOWNLOADED && d.id.startsWith("dl_")) d.id.removePrefix("dl_")
        else if (d.kind == DictKind.COLLAB && d.remoteId.isNotBlank()) d.remoteId   // دیکشنری مشارکتی: لینک صفحهٔ دانلود
        else DictionaryPublisher.remoteId(c, d.id)

    // ------------------------------------------------------------------ ساخت

    /** لینک فشردهٔ شامل خود واژه‌ها؛ اگر برای QR بزرگ شد null. */
    fun inlineLink(
        name: String, description: String, language: String, script: String, direction: String,
        words: List<WordEntity>
    ): String? {
        if (words.isEmpty() || words.size > MAX_INLINE_WORDS) return null
        val dictLang = if (language == "multi" || language.isBlank()) "multi" else LanguageCatalog.label(language)
        val o = JsonObject()
        o.addProperty("n", name)
        if (description.isNotBlank()) o.addProperty("d", description.take(200))
        o.addProperty("l", dictLang)
        if (script.isNotBlank()) o.addProperty("s", script)
        if (direction == "ltr") o.addProperty("r", "ltr")
        val arr = JsonArray()
        for (w in words) {
            val a = JsonArray()
            a.add(w.term)
            a.add(w.farsi)
            a.add(w.phonetic)
            a.add(w.english)
            a.add(w.iranianWriting)
            val wl = LanguageCatalog.label(w.language)
            a.add(if (dictLang == "multi" || wl != dictLang) wl else "")
            a.add(if (w.script != script) w.script else "")
            arr.add(a)
        }
        o.add("w", arr)
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(o.toString().toByteArray(Charsets.UTF_8)) }
        val payload = Base64.encodeToString(bos.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val link = "$SCHEME://$HOST/$INLINE?d=$payload"
        return if (link.length <= MAX_LINK_CHARS) link else null
    }

    /** لینک/QR یک دیکشنری: اول لینک آنلاین، وگرنه لینک فشرده (برای دیکشنری کوچک). */
    suspend fun forDictionary(c: Context, repo: DictionaryRepository, d: DictionaryEntity): LinkInfo {
        val remote = remoteIdOf(c, d)
        if (remote != null) {
            return LinkInfo(
                remoteLink(remote),
                AppLang.t("با اسکن این QR یا بازکردن لینک، دیکشنری در برنامهٔ گیرنده برای دانلود باز می‌شود. ", "By scanning this QR or opening the link, the dictionary opens for download in the receiving app. ") +
                    AppLang.t("اگر دیکشنری تازه منتشر شده، تا تأیید ادمین دیگران نمی‌توانند آن را دانلود کنند.", "If the dictionary was just published, others can't download it until the admin approves it.")
            )
        }
        val words = repo.wordsOf(d.id)
        if (words.isEmpty()) throw IllegalStateException(AppLang.t("دیکشنری خالی است.", "The dictionary is empty."))
        val link = inlineLink(d.name, d.description, d.language, d.script, d.direction, words)
            ?: throw IllegalStateException(
                AppLang.t("این دیکشنری (${words.size} واژه) برای QR بزرگ است. یا آن را «انتشار عمومی» کنید تا لینک آنلاین بگیرد، ", "This dictionary (${words.size} words) is too big for a QR. Either “publish publicly” to get an online link, ") +
                    AppLang.t("یا فایل JSON بفرستید.", "or send the JSON file.")
            )
        return LinkInfo(
            link,
            AppLang.t("واژه‌های این دیکشنری مستقیم داخل QR هستند و بدون اینترنت هم وارد برنامهٔ گیرنده می‌شوند. ", "This dictionary's words are directly inside the QR and are imported into the receiving app even without internet. ") +
                AppLang.t("(توجه: صدا و تصویر در QR نیست؛ برای آن‌ها فایل JSON را بفرستید.)", "(Note: audio and images aren't in the QR; send the JSON file for them.)")
        )
    }

    fun forWord(w: WordEntity): LinkInfo {
        val link = inlineLink(AppLang.t("واژهٔ دریافتی", "Received word"), "", "multi", "", "rtl", listOf(w))
            ?: throw IllegalStateException(AppLang.t("این واژه برای QR بیش از حد بلند است.", "This word is too long for a QR."))
        return LinkInfo(link, AppLang.t("با اسکن این QR، واژه در یک دیکشنری تازه در برنامهٔ گیرنده ذخیره می‌شود.", "By scanning this QR, the word is saved in a new dictionary in the receiving app."))
    }

    // ------------------------------------------------------------------ خواندن

    fun parse(text: String): Parsed? {
        val t = text.trim()
        if (!t.startsWith("$SCHEME://", ignoreCase = true)) return null
        val u = try {
            Uri.parse(t)
        } catch (e: Exception) {
            return null
        }
        if (!u.host.equals(HOST, ignoreCase = true)) return null
        val seg = u.pathSegments.firstOrNull().orEmpty()
        if (seg == INLINE) {
            val d = u.getQueryParameter("d") ?: return null
            return decodeInline(d)?.let { Parsed.Inline(it) }
        }
        return if (seg.isNotBlank()) Parsed.Remote(seg) else null
    }

    private fun readLimited(ins: java.io.InputStream, max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = ins.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) throw IllegalArgumentException(AppLang.t("داده بیش از حد بزرگ است.", "The data is too large."))
        }
        return out.toByteArray()
    }

    private fun str(a: JsonArray, i: Int): String =
        if (i < a.size() && !a[i].isJsonNull) a[i].asString else ""

    private fun decodeInline(b64: String): DictFile? = try {
        val bytes = Base64.decode(b64, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val json = GZIPInputStream(ByteArrayInputStream(bytes)).use { readLimited(it, MAX_UNZIPPED) }
        val o = JsonParser.parseString(String(json, Charsets.UTF_8)).asJsonObject
        val dictLang = o.get("l")?.asString.orEmpty()
        val dictScript = o.get("s")?.asString.orEmpty()
        val words = ArrayList<WordJson>()
        val arr = o.getAsJsonArray("w") ?: JsonArray()
        for (el in arr) {
            if (words.size >= MAX_INLINE_WORDS) break
            val a = el.asJsonArray
            words.add(
                WordJson(
                    term = str(a, 0), farsi = str(a, 1), phonetic = str(a, 2), english = str(a, 3),
                    iranianWriting = str(a, 4).ifBlank { null },
                    language = str(a, 5).ifBlank { dictLang.ifBlank { null } },
                    script = str(a, 6).ifBlank { dictScript.ifBlank { null } }
                )
            )
        }
        DictFile(
            DictMeta(
                name = o.get("n")?.asString, description = o.get("d")?.asString,
                language = dictLang, script = dictScript,
                direction = o.get("r")?.asString ?: "rtl", version = 1, wordCount = words.size
            ),
            words
        )
    } catch (e: Exception) {
        null
    }

    // ------------------------------------------------------------------ QR

    fun qrBitmap(text: String, size: Int = 900): Bitmap {
        val level = if (text.length > 700) ErrorCorrectionLevel.L else ErrorCorrectionLevel.M
        val hints = mapOf(
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to level
        )
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val w = m.width
        val h = m.height
        val px = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) px[y * w + x] = if (m.get(x, y)) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** متن QR را از یک تصویر (مثلاً اسکرین‌شات) می‌خواند؛ اگر نشد null. */
    fun decodeBitmap(bm: Bitmap): String? {
        val w = bm.width
        val h = bm.height
        val px = IntArray(w * h)
        bm.getPixels(px, 0, w, 0, 0, w, h)
        val reader = MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                    DecodeHintType.TRY_HARDER to true
                )
            )
        }
        return try {
            reader.decodeWithState(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w, h, px)))).text
        } catch (e: Exception) {
            null
        }
    }
}
