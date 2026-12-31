package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.content.Context
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

/**
 * «سبک‌های ذخیره‌شدهٔ متن»: ترکیب قلم، متریال، برجستگی، منحنی، مسیر، افکت، رنگ‌بندی، شفافیت و دورخط
 * با یک نام ذخیره می‌شود و با یک لمس روی هر متنِ دیگر (طراحی آزاد یا ویرایشگر اصلی) اعمال می‌شود.
 * متن، اندازه، جای متن و چرخش جزو سبک نیستند.
 */
object BrushStyleStore {

    private const val PREFS = "brush_style_store"
    private const val KEY = "styles"
    private const val MAX = 60

    class Saved(val id: Long, val name: String, val json: JSONObject) {
        /** توضیح کوتاه برای فهرست: نام قلم، انحنا/مسیر، افکت. */
        fun summary(): String {
            val parts = ArrayList<String>()
            json.optJSONObject("brush")?.optString("pen", "")?.takeIf { it.isNotEmpty() }?.let {
                parts.add(FreeDesignPens.byId(it).title.substringAfter(": ").ifBlank { it })
            }
            if (json.optString("pk", "").isNotEmpty()) parts.add(TextPathPresets.title(json.optString("pk")))
            else if (kotlin.math.abs(json.optDouble("curve", 0.0)) > 0.5) parts.add(AppLang.t("منحنی", "curve"))
            if (json.optString("fx", "NONE") != "NONE") parts.add(TextEffectCatalog.fromName(json.optString("fx")).displayName)
            return parts.joinToString(" • ")
        }
    }

    /** JSON سبک از روی یک متن (بدون متن، اندازه و چرخش). */
    fun styleJsonOf(o: FreeDesignTextObject): JSONObject = BrushBlockCodec.toJson(o).apply {
        remove("text"); remove("scale"); remove("rd")
    }

    fun list(ctx: Context): List<Saved> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        return try {
            val a = JSONArray(raw)
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                val st = o.optJSONObject("style") ?: return@mapNotNull null
                Saved(o.optLong("id", i.toLong()), o.optString("name", ""), st)
            }
        } catch (_: Exception) { emptyList() }
    }

    private fun write(ctx: Context, items: List<Saved>) {
        val a = JSONArray()
        for (s in items.take(MAX)) a.put(JSONObject().put("id", s.id).put("name", s.name).put("style", s.json))
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, a.toString()).apply()
    }

    fun save(ctx: Context, name: String, o: FreeDesignTextObject): Saved {
        val s = Saved(System.currentTimeMillis(), name.trim().ifEmpty { AppLang.t("سبک بی‌نام", "Untitled style") }, styleJsonOf(o))
        write(ctx, listOf(s) + list(ctx))
        return s
    }

    fun delete(ctx: Context, id: Long) = write(ctx, list(ctx).filter { it.id != id })

    /** سبک را روی [o] اعمال می‌کند (در جا)؛ متن، اندازه، جا و چرخش دست‌نخورده می‌مانند. */
    fun applyTo(o: FreeDesignTextObject, s: Saved) {
        val j = JSONObject(s.json.toString()).put("text", "x")
        val t = BrushBlockCodec.fromJson(j)
        o.color = t.color; o.alpha = t.alpha
        o.outlineWidth = t.outlineWidth; o.outlineColor = t.outlineColor; o.useShadow = t.useShadow
        o.curveAngle = t.curveAngle; o.fxName = t.fxName
        o.style = t.style; o.brush = t.brush
        o.pathKind = t.pathKind; o.pathAmp = t.pathAmp
    }

    /** پنجرهٔ نام‌گذاری و ذخیره. */
    fun showSaveDialog(activity: AppCompatActivity, o: FreeDesignTextObject, onSaved: (Saved) -> Unit = {}) {
        val box = EditText(activity).apply {
            setSingleLine()
            hint = AppLang.t("نام سبک", "Style name")
            setText(AppLang.t("سبک ", "Style ") + (list(activity).size + 1))
            selectAll()
        }
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("ذخیرهٔ سبک متن", "Save text style"))
            .setView(box)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val s = save(activity, box.text.toString(), o)
                android.widget.Toast.makeText(activity, AppLang.t("سبک ذخیره شد", "Style saved"), android.widget.Toast.LENGTH_SHORT).show()
                onSaved(s)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    /** فهرست سبک‌ها؛ لمس = اعمال، لمس طولانی = حذف. */
    fun showPicker(activity: AppCompatActivity, onPick: (Saved) -> Unit) {
        val items = list(activity)
        if (items.isEmpty()) {
            android.widget.Toast.makeText(activity, AppLang.t("هنوز سبکی ذخیره نشده است", "No saved styles yet"), android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val labels = items.map { it.name + (it.summary().takeIf { s -> s.isNotEmpty() }?.let { s -> "\n$s" } ?: "") }.toTypedArray()
        val dlg = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("سبک‌های ذخیره‌شده (نگه‌داشتن = حذف)", "Saved styles (long-press = delete)"))
            .setItems(labels) { _, i -> onPick(items[i]) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dlg.setOnShowListener {
            dlg.listView.setOnItemLongClickListener { _, _, pos, _ ->
                AlertDialog.Builder(activity)
                    .setMessage(AppLang.t("«${items[pos].name}» حذف شود؟", "Delete “${items[pos].name}”?"))
                    .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> delete(activity, items[pos].id); dlg.dismiss() }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showPersian()
                true
            }
        }
        dlg.showPersian()
    }
}
