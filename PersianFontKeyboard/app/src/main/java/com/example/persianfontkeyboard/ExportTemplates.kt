package com.example.persianfontkeyboard

import android.content.Context
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * «قالب من»: ذخیرهٔ نام‌دارِ همهٔ تنظیمات خروجی (مدت، نرخ فریم، مکث، امضا، تیرگی/تاری و موارد ویژهٔ هر بخش
 * مثل سبک انیمیشن و پس‌زمینه) تا با یک لمس برگردد. منطق کدگذاری خالص و آزمون‌پذیر است.
 */
object ExportTemplates {

    const val MAX = 20
    private const val PREFS = "export_templates"

    class Template(val name: String, val values: Map<String, String>)

    // ------------------------------------------------------------------ کدگذاری خالص

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String) = try { URLDecoder.decode(s, "UTF-8") } catch (_: Exception) { s }

    fun encode(list: List<Template>): String = list.joinToString("\n") { t ->
        (listOf(enc(t.name)) + t.values.map { (k, v) -> enc(k) + "=" + enc(v) }).joinToString("\t")
    }

    fun decode(text: String?): List<Template> {
        if (text.isNullOrBlank()) return emptyList()
        val out = ArrayList<Template>()
        for (line in text.split('\n')) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            val name = dec(parts[0]).trim()
            if (name.isEmpty()) continue
            val m = LinkedHashMap<String, String>()
            for (p in parts.drop(1)) {
                val i = p.indexOf('=')
                if (i <= 0) continue
                m[dec(p.substring(0, i))] = dec(p.substring(i + 1))
            }
            out.add(Template(name, m))
        }
        return out.take(MAX)
    }

    /** قالب هم‌نام جایگزین می‌شود و تازه‌ترین در انتها می‌ماند؛ بیش از [MAX] قدیمی‌ترین‌ها حذف می‌شوند. */
    fun upsert(list: List<Template>, t: Template): List<Template> =
        (list.filter { it.name != t.name } + t).takeLast(MAX)

    fun remove(list: List<Template>, name: String): List<Template> = list.filter { it.name != name }

    fun cleanName(s: String): String = s.replace('\t', ' ').replace('\n', ' ').trim().take(30)

    // ------------------------------------------------------------------ تنظیمات پایه (خالص)

    fun optsToMap(o: AnimExportSettings.Opts): Map<String, String> = mapOf(
        "dur" to o.durationMs.toString(), "fps" to o.fps.toString(),
        "hold" to o.holdMs.toString(), "fit" to o.fit.toString()
    )

    fun mapToOpts(m: Map<String, String>, base: AnimExportSettings.Opts): AnimExportSettings.Opts =
        AnimExportSettings.Opts(
            durationMs = (m["dur"]?.toLongOrNull() ?: base.durationMs).coerceIn(0L, 120_000L),
            fps = m["fps"]?.toIntOrNull()?.takeIf { it in AnimExportSettings.FPS_CHOICES } ?: base.fps,
            holdMs = (m["hold"]?.toLongOrNull() ?: base.holdMs).coerceIn(0L, 5_000L),
            fit = m["fit"]?.toBooleanStrictOrNull() ?: base.fit
        )

    // ------------------------------------------------------------------ با اندروید

    fun load(ctx: Context): List<Template> =
        decode(ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", null))

    fun save(ctx: Context, list: List<Template>) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("list", encode(list)).apply()
    }

    /** وضعیت فعلی (تنظیمات خروجی + امضا + تیرگی/تاری + موارد ویژهٔ هر بخش) را به نقشه تبدیل می‌کند. */
    fun capture(ctx: Context, opts: AnimExportSettings.Opts, extras: Map<String, String>): Map<String, String> {
        val sig = ExportSignature.load(ctx)
        val m = LinkedHashMap<String, String>()
        m.putAll(optsToMap(opts))
        m["sig_on"] = sig.enabled.toString()
        m["sig_text"] = sig.text
        m["sig_corner"] = sig.corner.id
        m["sig_size"] = sig.sizePct.toString()
        m["sig_anim"] = sig.animated.toString()
        m["dim"] = SharedBackgrounds.exportDim(ctx).toString()
        m["blur"] = SharedBackgrounds.exportBlur(ctx).toString()
        for ((k, v) in extras) m["x_$k"] = v
        return m
    }

    /** امضا و تیرگی/تاری را از قالب برمی‌گرداند (مدت و نرخ فریم را صدازننده اعمال می‌کند). */
    fun applyShared(ctx: Context, m: Map<String, String>) {
        val cur = ExportSignature.load(ctx)
        ExportSignature.save(ctx, ExportSignature.Config(
            enabled = m["sig_on"]?.toBooleanStrictOrNull() ?: cur.enabled,
            text = m["sig_text"] ?: cur.text,
            corner = m["sig_corner"]?.let { ExportSignature.Corner.byId(it) } ?: cur.corner,
            sizePct = m["sig_size"]?.toIntOrNull()?.takeIf { it in ExportSignature.SIZE_CHOICES } ?: cur.sizePct,
            animated = m["sig_anim"]?.toBooleanStrictOrNull() ?: cur.animated
        ))
        val dim = m["dim"]?.toIntOrNull()
        val blur = m["blur"]?.toIntOrNull()
        if (dim != null || blur != null) {
            SharedBackgrounds.setReadability(ctx, dim ?: SharedBackgrounds.exportDim(ctx), blur ?: SharedBackgrounds.exportBlur(ctx))
        }
    }

    /** موارد ویژهٔ بخش (کلیدهای «x_…») بدون پیشوند. */
    fun extrasOf(m: Map<String, String>): Map<String, String> =
        m.filterKeys { it.startsWith("x_") }.mapKeys { it.key.removePrefix("x_") }
}
