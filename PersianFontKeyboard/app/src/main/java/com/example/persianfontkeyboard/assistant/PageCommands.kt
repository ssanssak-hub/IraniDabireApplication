package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import com.example.persianfontkeyboard.AppLang

/**
 * دستورهای مخصوص صفحه: همان دکمهٔ واقعی صفحه را می‌زنند.
 * دکمهٔ پنهان‌شده هم پیدا می‌شود، چون نوار پخش‌کننده خودش مخفی می‌شود.
 */
fun pageCommands(act: Activity): List<VoiceCommand> {
    fun search(v: View, test: (View) -> Boolean): View? = if (test(v)) v
        else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { search(g.getChildAt(it), test) } }

    fun button(vararg labels: String): View? =
        search(act.window.decorView) { it is Button && it.text.toString() in labels }

    fun press(view: View?, done: String): String {
        checkNotNull(view) { "دکمه پیدا نشد" }
        check(view.isEnabled && view.performClick()) { "دکمه واکنشی نداشت" }
        return done
    }

    fun command(id: String, vararg phrases: String, run: () -> String): VoiceCommand {
        val said = phrases.map { AssistantCore.normalize(it) }.toSet()
        return VoiceCommand(id, phrases.first(), matches = { _, t -> t in said }, run = run)
    }

    return when (act.javaClass.simpleName) {
        "AudioStudioActivity" -> {
            val play = AppLang.t("پخش", "Play")
            val pause = AppLang.t("مکث", "Pause")
            listOf(
                command("compose", "ساخت آهنگ", "ساخت آهنگ و نما", "ساخت آهنگ با ابزارها") {
                    press(button(AppLang.t("ساخت آهنگ و نما با ابزارها", "Compose with instruments")), "باز کردم")
                },
                command("play", "پخش کن", "آهنگ رو پخش کن", "پخش", "ادامه بده") {
                    if (button(pause) != null) "در حال پخش است" else press(button(play), "پخش شد")
                },
                command("pause", "مکث کن", "مکث", "نگهش دار", "صبر کن") {
                    val b = button(pause)
                    if (b == null) "پخشی در جریان نیست" else press(b, "مکث شد")
                },
                command("stop", "توقف کن", "توقف", "قطعش کن", "آهنگ رو قطع کن") {
                    press(button(AppLang.t("توقف", "Stop")), "متوقف شد")
                },
                command("next", "آهنگ بعدی", "بعدی", "برو بعدی") {
                    press(button(AppLang.t("بعدی", "Next")), "آهنگ بعدی")
                },
                command("previous", "آهنگ قبلی", "قبلی", "برو قبلی") {
                    press(button(AppLang.t("قبلی", "Previous")), "آهنگ قبلی")
                },
                command("forward", "ده ثانیه جلو", "۱۰ ثانیه جلو", "10 ثانیه جلو", "بزن جلو") {
                    press(button(AppLang.t("۱۰ ثانیه جلو", "Forward 10 seconds")), "جلو رفت")
                },
                command("rewind", "ده ثانیه عقب", "۱۰ ثانیه عقب", "10 ثانیه عقب", "بزن عقب") {
                    press(button(AppLang.t("۱۰ ثانیه عقب", "Back 10 seconds")), "عقب رفت")
                }
            )
        }
        "SatelliteTvPlayerActivity" -> listOf(
            command("nextChannel", "کانال بعدی", "بعدی", "بزن بعدی", "برو کانال بعدی") { press(button("⏭"), "کانال بعدی") },
            command("previousChannel", "کانال قبلی", "قبلی", "بزن قبلی", "برو کانال قبلی") { press(button("⏮"), "کانال قبلی") },
            command("play", "پخش کن", "پخش", "ادامه بده") {
                if (button("⏸") != null) "در حال پخش است" else press(button("▶"), "پخش شد")
            },
            command("pause", "مکث کن", "مکث", "توقف کن", "نگهش دار") {
                val b = button("⏸")
                if (b == null) "پخشی در جریان نیست" else press(b, "مکث شد")
            },
            command("fullscreen", "تمام صفحه کن", "تمام صفحه", "صفحه کامل") {
                val label = AppLang.t("تمام صفحه", "Full screen")
                press(search(act.window.decorView) { it is TextView && it.contentDescription?.toString() == label }, "باشه")
            }
        )
        else -> emptyList()
    }
}
