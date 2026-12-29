package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.content.Context
import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar
import android.icu.util.ULocale
import android.media.AudioManager
import android.os.BatteryManager

/** دستورهای گوشی (صدا، تاریخ، باتری) و دستورهای مخصوص صفحه. مجوز تازه‌ای نمی‌خواهند. */
fun deviceCommands(context: Context): List<VoiceCommand> {
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun command(id: String, example: String, vararg more: String, run: () -> String): VoiceCommand {
        val said = (more.toList() + example).map { AssistantCore.normalize(it) }.toSet()
        return VoiceCommand(id, example, matches = { _, t -> t in said }, run = run)
    }

    fun volume(direction: Int, message: String): String {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return message
    }

    fun today(pattern: String, offset: Int = 0): String {
        val locale = ULocale("fa_IR@calendar=persian")
        val day = Calendar.getInstance(locale).apply { add(Calendar.DATE, offset) }
        return SimpleDateFormat(pattern, locale).format(day.time)
    }

    val device = listOf(
        command("volumeUp", "صدا را زیاد کن", "صدا رو زیاد کن", "صداشو زیاد کن", "بلندتر کن") {
            volume(AudioManager.ADJUST_RAISE, "صدا زیاد شد")
        },
        command("volumeDown", "صدا را کم کن", "صدا رو کم کن", "صداشو کم کن", "آرومتر کن") {
            volume(AudioManager.ADJUST_LOWER, "صدا کم شد")
        },
        command("mute", "بی‌صدا کن", "صدا را قطع کن", "صدا رو قطع کن") {
            volume(AudioManager.ADJUST_MUTE, "صدای پخش قطع شد")
        },
        command("unmute", "صدا را وصل کن", "صدا رو وصل کن", "از بی صدا دربیار") {
            volume(AudioManager.ADJUST_UNMUTE, "صدای پخش وصل شد")
        },
        command("date", "امروز چندمه", "تاریخ امروز", "تاریخ رو بگو", "امروز چه تاریخیه") {
            "امروز ${today("d MMMM y")} است"
        },
        command("weekday", "امروز چند شنبه است", "امروز چند شنبه‌ست", "امروز چند شنبه") {
            "امروز ${today("EEEE")} است"
        },
        command("tomorrow", "فردا چندمه", "تاریخ فردا", "فردا چه روزیه") {
            "فردا ${today("EEEE d MMMM", 1)} است"
        },
        command("yesterday", "دیروز چندم بود", "تاریخ دیروز", "دیروز چندمه") {
            "دیروز ${today("EEEE d MMMM", -1)} بود"
        },
        command("volumeLevel", "صدا چنده", "حجم صدا چقدره", "صدا چقدره") {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            "صدای پخش ${audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max} درصد است"
        },
        command("storage", "حافظه خالی چقدره", "چقدر حافظه خالی دارم", "فضای خالی چقدره") {
            val free = android.os.StatFs(android.os.Environment.getDataDirectory().path).availableBytes
            "فضای خالی گوشی ${"%.1f".format(free / 1e9)} گیگابایت است"
        },
        command("battery", "باتری چقدره", "شارژ چقدره", "چقدر شارژ دارم", "باتری چند درصده") {
            val level = (context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (level in 0..100) "باتری $level درصد است" else "میزان باتری خوانده نشد"
        }
    )
    return device + (context as? Activity)?.let(::pageCommands).orEmpty()
}
