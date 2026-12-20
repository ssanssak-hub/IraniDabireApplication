package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.AppLang
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * تبدیل مدل «خام» Piper (دو فایل `x.onnx` و `x.onnx.json` از Hugging Face: rhasspy/piper-voices) به قالب sherpa-onnx.
 *
 * همان کاری که اسکریپت رسمی sherpa-onnx (scripts/piper) با پایتون می‌کند، ولی روی خود گوشی و بدون کتابخانهٔ onnx:
 *  ۱) از `phoneme_id_map` فایل tokens.txt ساخته می‌شود (هر خط «نماد شناسه»)؛
 *  ۲) به فایل ONNX این فراداده افزوده می‌شود: model_type=vits، comment=piper، language، voice (صدای espeak)، has_espeak=1،
 *     n_speakers، sample_rate. فراداده در قالب protobuf است (ModelProto.metadata_props = فیلد ۱۴)؛ چون protobuf ادغام
 *     پیوسته را می‌پذیرد، افزودن این رکوردها به «انتهای» فایل کافی است و نیازی به خواندن کل مدل نیست؛
 *  ۳) پوشهٔ espeak-ng-data (مشترک بین همهٔ مدل‌های Piper) کنار مدل گذاشته می‌شود.
 */
object PiperConvert {

    class Meta(
        val tokens: String,
        val sampleRate: Int,
        val numSpeakers: Int,
        val espeakVoice: String,
        val language: String
    )

    /** خواندن `x.onnx.json`؛ در خطا IllegalArgumentException با پیام قابل‌نمایش. */
    fun parseConfig(json: String): Meta {
        val o = try {
            JSONObject(json)
        } catch (e: Exception) {
            throw IllegalArgumentException(AppLang.t("فایل json مدل خوانده نشد.", "The model's json file couldn't be read."))
        }
        val type = o.optString("phoneme_type", "espeak")
        if (type.isNotEmpty() && type != "espeak") {
            throw IllegalArgumentException(
                AppLang.t(
                    "این مدل Piper از نوع «$type» است؛ فقط مدل‌های مبتنی بر espeak پشتیبانی می‌شوند.",
                    "This Piper model uses “$type”; only espeak-based models are supported."
                )
            )
        }
        val map = o.optJSONObject("phoneme_id_map")
            ?: throw IllegalArgumentException(AppLang.t("phoneme_id_map در json مدل نیست.", "The model's json has no phoneme_id_map."))
        val sb = StringBuilder()
        val keys = map.keys()
        while (keys.hasNext()) {
            val s = keys.next()
            val ids = map.optJSONArray(s) ?: continue
            if (ids.length() == 0) continue
            // نماد فاصله به‌صورت «  ۳» (دو فاصله) نوشته می‌شود؛ sherpa خط با نمادِ فقط-فاصله را درست می‌خواند
            sb.append(s).append(' ').append(ids.getInt(0)).append('\n')
        }
        val espeak = o.optJSONObject("espeak")?.optString("voice").orEmpty()
        if (espeak.isBlank()) throw IllegalArgumentException(AppLang.t("صدای espeak در json مدل نیست.", "The model's json has no espeak voice."))
        val sr = o.optJSONObject("audio")?.optInt("sample_rate", 0) ?: 0
        if (sr <= 0) throw IllegalArgumentException(AppLang.t("نرخ نمونه‌برداری در json مدل نیست.", "The model's json has no sample rate."))
        val lang = o.optJSONObject("language")?.optString("name_english").orEmpty().ifBlank { espeak }
        return Meta(sb.toString(), sr, o.optInt("num_speakers", 1).coerceAtLeast(1), espeak, lang)
    }

    fun metadataFor(m: Meta): List<Pair<String, String>> = listOf(
        "model_type" to "vits",
        "comment" to "piper",
        "language" to m.language,
        "voice" to m.espeakVoice,
        "has_espeak" to "1",
        "n_speakers" to m.numSpeakers.toString(),
        "sample_rate" to m.sampleRate.toString()
    )

    private fun varint(out: ByteArrayOutputStream, value: Int) {
        var v = value
        while (v >= 0x80) {
            out.write((v and 0x7F) or 0x80)
            v = v ushr 7
        }
        out.write(v)
    }

    /**
     * رکوردهای ModelProto.metadata_props (فیلد ۱۴، نوع length-delimited ← برچسب 0x72) که به انتهای فایل ONNX افزوده می‌شوند.
     * هر رکورد StringStringEntryProto است: key = فیلد ۱ (0x0A)، value = فیلد ۲ (0x12).
     */
    fun metadataBytes(pairs: List<Pair<String, String>>): ByteArray {
        val all = ByteArrayOutputStream()
        for ((k, v) in pairs) {
            val kb = k.toByteArray(Charsets.UTF_8)
            val vb = v.toByteArray(Charsets.UTF_8)
            val entry = ByteArrayOutputStream()
            entry.write(0x0A); varint(entry, kb.size); entry.write(kb)
            entry.write(0x12); varint(entry, vb.size); entry.write(vb)
            all.write(0x72)
            varint(all, entry.size())
            all.write(entry.toByteArray())
        }
        return all.toByteArray()
    }

    /**
     * مدل خام را به پوشهٔ [outDir] در قالب sherpa تبدیل می‌کند (پوشه از نو ساخته می‌شود).
     * null = موفق، وگرنه پیام خطا. مسدودکننده و سنگین (کپی چند ده مگابایت) است؛ روی نخ پس‌زمینه صدا بزنید.
     */
    fun convert(onnx: File, json: File, espeakData: File, outDir: File): String? {
        return try {
            val meta = parseConfig(json.readText(Charsets.UTF_8))
            if (!espeakData.isDirectory) {
                return AppLang.t("پوشهٔ espeak-ng-data برای تبدیل پیدا نشد.", "The espeak-ng-data folder for the conversion wasn't found.")
            }
            outDir.deleteRecursively()
            outDir.mkdirs()
            val outOnnx = File(outDir, onnx.name)
            FileInputStream(onnx).use { ins -> FileOutputStream(outOnnx).use { ins.copyTo(it) } }
            FileOutputStream(outOnnx, true).use { it.write(metadataBytes(metadataFor(meta))) }
            File(outDir, "tokens.txt").writeText(meta.tokens, Charsets.UTF_8)
            espeakData.copyRecursively(File(outDir, "espeak-ng-data"), overwrite = true)
            null
        } catch (e: IllegalArgumentException) {
            e.message
        } catch (e: Exception) {
            AppLang.t("تبدیل مدل ناموفق بود: ", "Converting the model failed: ") + (e.message ?: e.javaClass.simpleName)
        }
    }
}
