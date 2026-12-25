package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.atomic.AtomicBoolean

/** یک پرسش، دو مدل، پاسخ‌ها زیر هم. مدل‌های گوشی یکی‌یکی بار می‌شوند. */
object ChatCompare {
    private const val ONLINE = "\u0000online"

    fun show(act: Activity, question: String, past: List<Pair<String, String>>,
             start: (AtomicBoolean) -> Unit, end: (AtomicBoolean) -> Unit, use: (String) -> Unit) {
        val app = act.applicationContext
        val ids = AiModel.installed(app) + (if (AiOnline.enabled(app)) listOf(ONLINE) else emptyList())
        if (ids.size < 2) {
            Toast.makeText(act, "برای مقایسه دو مدل لازم است (دو مدل روی گوشی، یا یکی به‌همراه مدل آنلاین)", Toast.LENGTH_LONG).show()
            return
        }
        fun name(id: String) = when {
            id == ONLINE -> "☁ ${AiOnline.host(app)}"
            AiModel.isCustom(id) -> AiModel.customName(app, id)
            else -> AiModel.title(id)
        }
        val checked = BooleanArray(ids.size) { it < 2 }
        AlertDialog.Builder(act).setTitle("دو مدل را انتخاب کنید")
            .setMultiChoiceItems(ids.map { name(it) }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("مقایسه") { _, _ ->
                val chosen = ids.filterIndexed { i, _ -> checked[i] }
                if (chosen.size != 2) Toast.makeText(act, "دقیقاً دو مدل انتخاب کنید", Toast.LENGTH_SHORT).show()
                else run(act, app, question, past, chosen.map { it to name(it) }, start, end, use)
            }
            .setNegativeButton("لغو", null).show()
    }

    private fun run(act: Activity, app: Context, question: String, past: List<Pair<String, String>>,
                    models: List<Pair<String, String>>, start: (AtomicBoolean) -> Unit, end: (AtomicBoolean) -> Unit,
                    use: (String) -> Unit) {
        val cancel = AtomicBoolean(false)
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 16) }
        val status = TextView(act).also { box.addView(it) }
        val dialog = AlertDialog.Builder(act).setTitle("⚖ مقایسهٔ دو مدل").setView(ScrollView(act).apply { addView(box) })
            .setNegativeButton("بستن", null).setOnDismissListener { cancel.set(true) }.create()
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()
        start(cancel)
        AiRuntime.executor.execute {
            val original = AiModel.activeId(app)
            try {
                for ((id, label) in models) {
                    if (cancel.get()) break
                    act.runOnUiThread { status.text = "در حال پرسیدن از $label…" }
                    val begun = System.currentTimeMillis()
                    val result = runCatching {
                        val system = ChatLogic.SYSTEM + ChatSettings.system(app)
                        val answer = if (id == ONLINE) {
                            AiOnline.askRemote(app, system, ChatLogic.prompt(past, question, null, emptyList(), ChatStore.memory(app), 24_000), { cancel.get() })
                        } else {
                            AiModel.activate(app, id)
                            AiRuntime.ask(app, system, ChatLogic.prompt(past, question, null, emptyList(), ChatStore.memory(app), AiModel.contextChars(app)), { cancel.get() })
                        }
                        ChatLogic.clean(answer)
                    }
                    val seconds = (System.currentTimeMillis() - begun) / 1000
                    act.runOnUiThread {
                        if (cancel.get() || act.isDestroyed) return@runOnUiThread
                        val answer = result.getOrDefault("")
                        box.addView(TextView(act).apply {
                            textSize = 16f; setPadding(0, 32, 0, 0); setTextIsSelectable(true)
                            text = "— $label (${StarPill.digits(seconds)} ثانیه) —\n" +
                                answer.ifEmpty { result.exceptionOrNull()?.message ?: "جوابی نیامد" }
                        })
                        if (answer.isNotEmpty()) box.addView(Button(act).apply {
                            text = "همین پاسخ در گفت‌وگو بماند"
                            setOnClickListener { dialog.dismiss(); use(answer) }
                        })
                    }
                }
            } finally {
                // مدل انتخابی کاربر برمی‌گردد
                if (original != AiModel.activeId(app)) AiModel.activate(app, original)
                act.runOnUiThread { status.text = ""; end(cancel) }
            }
        }
    }
}
