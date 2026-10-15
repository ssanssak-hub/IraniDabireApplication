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

    fun show(
        activity: AppCompatActivity,
        mode: MainMenuMode,
        cfg: MainMenuConfig,
        onPicked: (String) -> Unit
    ) {
        if (activity.isFinishing) return
        val ui = WelcomeUi
        val textColor = ui.text(activity)
        val secondary = ui.secondary(activity)
        val primary = ui.primary(activity)

        val rows = ArrayList<Row>()
        rows.add(Row.Item(MainMenuEffects.NONE))
        var lastGroup = ""
        for (e in MainMenuEffects.forMode(activity, mode)) {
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
                        textDirection = View.TEXT_DIRECTION_RTL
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
                    textDirection = View.TEXT_DIRECTION_RTL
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
                        val selected = row.effect.id == cfg.effectId
                        holder.title?.text = row.effect.title
                        holder.preview?.setConfig(cfg.copy(effectId = row.effect.id))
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
            .setTitle("انتخاب جلوه")
            .setView(box)
            .setNegativeButton("بستن", null)
            .create()
        dialog = created
        created.show()
    }
}
