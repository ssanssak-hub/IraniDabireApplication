package com.example.persianfontkeyboard.assistant

import android.content.Intent
import android.net.Uri
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog

object AiModelUi {
    fun show(act: ComponentActivity) {
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }
        val info = TextView(act).also { box.addView(it) }
        val wifi = CheckBox(act).apply { text = "فقط با وای‌فای"; isChecked = true }
        fun button(label: String, action: () -> Unit) = box.addView(Button(act).apply { text = label; setOnClickListener { action() } })
        fun run(work: () -> String) {
            info.text = "صبر کنید…"
            Thread {
                val result = runCatching(work).getOrElse { "خطا: ${it.message}" }
                act.runOnUiThread { info.text = result }
            }.start()
        }
        val pick = act.activityResultRegistry.register("ai_model_pick", ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) run { act.contentResolver.openInputStream(uri)!!.use { AiModel.install(act.applicationContext, it) } }
        }
        box.addView(wifi)
        button("دانلود / ادامه: Qwen3 0.6B (حدود ۳۴۴ مگابایت)") {
            run { AiModel.download(act.applicationContext, AiModel.SMALL, wifi.isChecked) }
        }
        button("دانلود / ادامه: Qwen2.5 1.5B (حدود ۱٫۶ گیگابایت، رم ۶ به بالا)") {
            run { AiModel.download(act.applicationContext, AiModel.LARGE, wifi.isChecked) }
        }
        button("توقف دانلود") { run { AiModel.pause() } }
        button("وضعیت") { run { AiModel.status(act.applicationContext) } }
        button("افزودن دستی فایل .litertlm") { pick.launch(arrayOf("*/*")) }
        button("صفحهٔ Gemma 3 1B (نیاز به ورود و پذیرش مجوز)") {
            act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AiModel.GEMMA_PAGE)))
        }
        button("آزمایش با ۵۰ جمله (چند دقیقه)") { evaluate(act, info) }
        button("حذف مدل") { run { AiModel.delete(act.applicationContext) } }
        val dialog = AlertDialog.Builder(act).setTitle("مدل هوش مصنوعی (روی گوشی)")
            .setView(ScrollView(act).apply { addView(box) }).setPositiveButton("بستن", null).create()
        dialog.setOnDismissListener { pick.unregister() }
        dialog.show()
        run { AiModel.status(act.applicationContext) }
    }

    private fun evaluate(act: ComponentActivity, info: TextView) {
        val context = act.applicationContext
        info.text = "بار کردن مدل…"
        AiRuntime.executor.execute {
            val result = runCatching {
                var right = 0
                val start = System.currentTimeMillis()
                AiEval.cases.forEachIndexed { i, (sentence, label) ->
                    check(info.isAttachedToWindow) { "متوقف شد" }
                    if (AiEval.label(AiRuntime.ask(context, AiEval.system, sentence)) == label) right++
                    act.runOnUiThread { info.text = "${i + 1} از ${AiEval.cases.size}" }
                }
                "درست: $right از ${AiEval.cases.size}، میانگین ${(System.currentTimeMillis() - start) / AiEval.cases.size} میلی‌ثانیه"
            }.getOrElse { "خطا: ${it.message}" }
            act.runOnUiThread { info.text = result }
        }
    }
}
