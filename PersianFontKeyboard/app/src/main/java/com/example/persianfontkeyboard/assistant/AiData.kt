package com.example.persianfontkeyboard.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** تاریخچهٔ آزمون ۵۰ جمله‌ای و گزارش خطاها؛ فقط روی گوشی و بیرون از پشتیبان‌گیری. */
object AiData {
    private fun file(c: Context, name: String) = File(c.noBackupFilesDir, name)
    fun now(): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

    @Synchronized fun error(c: Context, text: String) {
        runCatching {
            val f = file(c, "ai_errors.log")
            val lines = (if (f.exists()) f.readLines() else emptyList()) + "${now()}  ${text.replace('\n', ' ').take(300)}"
            f.writeText(lines.takeLast(60).joinToString("\n"))
        }
    }

    @Synchronized fun errors(c: Context): String = runCatching { file(c, "ai_errors.log").readText() }.getOrDefault("")

    @Synchronized fun clearErrors(c: Context) { file(c, "ai_errors.log").delete() }

    class Run(val time: String, val model: String, val right: Int, val done: Int, val millis: Long, val failures: List<String>) {
        fun line() = "$time • $model\nدرست $right از $done • میانگین ${String.format(Locale.US, "%.1f", millis / 1000.0)} ثانیه"
    }

    @Synchronized fun runs(c: Context): List<Run> = runCatching {
        val all = JSONArray(file(c, "ai_eval.json").readText())
        (0 until all.length()).map { i ->
            val o = all.getJSONObject(i)
            val f = o.getJSONArray("failures")
            Run(o.getString("time"), o.getString("model"), o.getInt("right"), o.getInt("done"), o.getLong("millis"),
                (0 until f.length()).map { f.getString(it) })
        }
    }.getOrDefault(emptyList())

    /** تازه‌ترین آزمون اول؛ حداکثر ۳۰ مورد. */
    @Synchronized fun addRun(c: Context, run: Run) {
        val all = JSONArray()
        (listOf(run) + runs(c)).take(30).forEach {
            all.put(JSONObject().put("time", it.time).put("model", it.model).put("right", it.right)
                .put("done", it.done).put("millis", it.millis).put("failures", JSONArray(it.failures)))
        }
        runCatching { file(c, "ai_eval.json").writeText(all.toString()) }
    }

    @Synchronized fun clearRuns(c: Context) { file(c, "ai_eval.json").delete() }
}
