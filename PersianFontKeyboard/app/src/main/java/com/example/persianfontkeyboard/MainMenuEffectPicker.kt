package com.example.persianfontkeyboard

import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * پنجرهٔ انتخاب جلوه برای منوی اصلی.
 * هر جلوه با «پیش‌نمایش واقعی» (با رنگ، فونت و اندازهٔ فعلی کاربر) نشان داده می‌شود.
 */
object MainMenuEffectPicker {

    private sealed class Row {
        class Header(val title: String) : Row()
        class Item(val effect: MenuEffect) : Row()
    }

    private class Holder(
        val root: View,
        val title: TextView?,
        val preview: MainMenuPreviewView?
    ) : RecyclerView.ViewHolder(root)

    /** @param forText true = افکت متن آیتم‌ها؛ false = قلم زیر آیتم‌ها */
    fun show(
        activity: AppCompatActivity,
        mode: MainMenuMode,
        cfg: MainMenuConfig,
        forText: Boolean,
        onPicked: (String) -> Unit
    ) {
        if (activity.isFinishing) return
        // فهرست افکت‌ها خودکار با فهرست مرکزی هماهنگ می‌شود (افکت تازه: نشانهٔ «جدید»)
        TextEffectCatalog.sync(activity)
        val ui = WelcomeUi
        val textColor = ui.text(activity)
        val secondary = ui.secondary(activity)
        val primary = ui.primary(activity)

        val rows = ArrayList<Row>()
        rows.add(Row.Item(MainMenuEffects.NONE))
        var lastGroup = ""
        val choices = if (forText) MainMenuEffects.textChoices(mode) else MainMenuEffects.penChoices(activity, mode)
        val currentId = if (forText) cfg.textEffectId else cfg.effectId
        for (e in choices) {
            if (e.group != lastGroup) {
                rows.add(Row.Header(e.group))
                lastGroup = e.group
            }
            rows.add(Row.Item(e))
        }

        var dialog: AlertDialog? = null

        val adapter = object : RecyclerView.Adapter<Holder>() {
            override fun getItemCount(): Int = rows.size

            override fun getItemViewType(position: Int): Int =
                if (rows[position] is Row.Header) 0 else 1

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
                if (viewType == 0) {
                    val tv = TextView(activity).apply {
                        textSize = 13.5f
                        setTextColor(primary)
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        textDirection = AppLang.textDirection
                        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                        setPadding(ui.dp(activity, 6), ui.dp(activity, 12), ui.dp(activity, 6), ui.dp(activity, 4))
                        layoutParams = RecyclerView.LayoutParams(
                            RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT
                        )
                    }
                    return Holder(tv, tv, null)
                }
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(ui.dp(activity, 8), ui.dp(activity, 4), ui.dp(activity, 8), ui.dp(activity, 4))
                    layoutParams = RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, ui.dp(activity, 2), 0, ui.dp(activity, 2)) }
                }
                val title = TextView(activity).apply {
                    textSize = 12.5f
                    setTextColor(textColor)
                    textDirection = AppLang.textDirection
                    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                }
                val preview = MainMenuPreviewView(activity)
                row.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(
                    preview,
                    LinearLayout.LayoutParams(ui.dp(activity, 170), ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { marginStart = ui.dp(activity, 8) }
                )
                return Holder(row, title, preview)
            }

            override fun onBindViewHolder(holder: Holder, position: Int) {
                when (val row = rows[position]) {
                    is Row.Header -> holder.title?.text = row.title
                    is Row.Item -> {
                        val selected = row.effect.id == currentId
                        holder.title?.text = TextEffectCatalog.fromLegacyId(row.effect.id)?.let { TextEffectCatalog.label(activity, it) }
                            ?: row.effect.id.removePrefix(MainMenuSettings.PREFIX_SUBTITLE).let { n ->
                                if (row.effect.id.startsWith(MainMenuSettings.PREFIX_SUBTITLE) && TextEffectCatalog.exists(n))
                                    TextEffectCatalog.label(activity, TextEffectCatalog.fromName(n))
                                else row.effect.title
                            }
                        holder.preview?.setConfig(
                            if (forText) cfg.copy(textEffectId = row.effect.id, effectId = MainMenuSettings.EFFECT_NONE)
                            else cfg.copy(effectId = row.effect.id, textEffectId = MainMenuSettings.EFFECT_NONE)
                        )
                        holder.root.background = ui.rounded(
                            activity,
                            ui.withAlpha(primary, if (selected) 36 else 0),
                            10,
                            if (selected) primary else ui.withAlpha(secondary, 90)
                        )
                        holder.root.setOnClickListener {
                            onPicked(row.effect.id)
                            dialog?.dismiss()
                        }
                    }
                }
            }
        }

        val list = RecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity)
            this.adapter = adapter
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (activity.resources.displayMetrics.heightPixels * 0.6f).toInt()
            )
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(activity, 10), ui.dp(activity, 4), ui.dp(activity, 10), 0)
            addView(list)
        }

        val created = AlertDialog.Builder(activity)
            .setTitle(if (forText) AppLang.t("افکت متن آیتم‌ها", "Item text effect") else AppLang.t("قلم زیر آیتم‌ها", "Pen under items"))
            .setView(box)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dialog = created
        created.setOnDismissListener { TextEffectCatalog.markSeen(activity) }
        created.showStyled(MenuTarget.MAIN_MENU_SETTINGS)
    }
}
