package com.example.persianfontkeyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.max
import kotlin.math.pow

/**
 * یک افکت صدا. دو بخش دارد:
 *  - پارامترهای «پیش‌نمایش زنده» (گام و سرعت پخش + افکت‌های داخلی اندروید: اکولایزر، بیس، ویرایزر، ریورب)
 *  - [ff]: زنجیرهٔ فیلتر FFmpeg که روی «خروجی ساخته‌شده» اعمال می‌شود.
 * همهٔ افکت‌ها با هم فرق دارند و زنجیره‌های FFmpeg آن‌ها روی FFmpeg ۶ آزمایش شده‌اند.
 *
 * @param pitch گام پخش زنده (۱ = بدون تغییر)
 * @param speed سرعت پخش زنده (۱ = بدون تغییر)
 * @param bass قدرت BassBoost از ۰ تا ۱۰۰۰
 * @param virt قدرت Virtualizer از ۰ تا ۱۰۰۰
 * @param reverb شمارهٔ PresetReverb: ۰ هیچ، ۱ اتاق کوچک، ۲ اتاق متوسط، ۳ اتاق بزرگ، ۴ سالن متوسط، ۵ سالن بزرگ، ۶ پلیت
 * @param eq پنج عدد بین ۱- و ۱ (نسبت به بازهٔ اکولایزر دستگاه) یا null
 */
class AudioFx(
    val id: String,
    val title: String,
    val category: String,
    val pitch: Float,
    val speed: Float,
    val bass: Int,
    val virt: Int,
    val reverb: Int,
    val eq: FloatArray?,
    val ff: String,
    /** true = افکتی که کاربر ساخته (در «تنظیم آهنگ» و «موتور گفتار» مشترک است و حذف‌شدنی). */
    val custom: Boolean = false
)

object AudioFxLibrary {
    private val raw: List<AudioFx> = listOf(
        AudioFx("none", AppLang.t("بدون افکت", "No effect"), "", 1f, 1f, 0, 0, 0, null,
            "anull"),
        AudioFx("kid", AppLang.t("کودکانه", "Childlike"), AppLang.t("صدا و گام", "Voice and pitch"), 1.35f, 1f, 0, 0, 0, null,
            "aresample=44100,asetrate=59535,aresample=44100,atempo=0.740741"),
        AudioFx("woman", AppLang.t("زیرتر (زنانه)", "Higher (female)"), AppLang.t("صدا و گام", "Voice and pitch"), 1.18f, 1f, 0, 0, 0, null,
            "aresample=44100,asetrate=52038,aresample=44100,atempo=0.847458"),
        AudioFx("man", AppLang.t("بم‌تر (مردانه)", "Deeper (male)"), AppLang.t("صدا و گام", "Voice and pitch"), 0.85f, 1f, 0, 0, 0, null,
            "aresample=44100,asetrate=37485,aresample=44100,atempo=1.176471"),
        AudioFx("giant", AppLang.t("غول", "Giant"), AppLang.t("صدا و گام", "Voice and pitch"), 0.66f, 1f, 300, 0, 1, null,
            "aresample=44100,asetrate=29106,aresample=44100,atempo=1.515152,bass=g=4"),
        AudioFx("chipmunk", AppLang.t("سنجاب", "Chipmunk"), AppLang.t("صدا و گام", "Voice and pitch"), 1.7f, 1f, 0, 0, 0, null,
            "aresample=44100,asetrate=74970,aresample=44100,atempo=0.588235"),
        AudioFx("robot", AppLang.t("رباتی", "Robotic"), AppLang.t("صدا و گام", "Voice and pitch"), 0.97f, 1f, 0, 700, 1, null,
            "tremolo=f=55:d=1,aecho=0.8:0.88:6:0.5"),
        AudioFx("alien", AppLang.t("بیگانه", "Alien"), AppLang.t("صدا و گام", "Voice and pitch"), 1.1f, 1f, 0, 800, 1, null,
            "vibrato=f=9:d=0.5,aecho=0.7:0.6:25:0.5"),
        AudioFx("echo", AppLang.t("اکو", "Echo"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 0, 0, 4, null,
            "aecho=0.8:0.88:420:0.35"),
        AudioFx("smallroom", AppLang.t("اتاق کوچک", "Small room"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 0, 0, 1, null,
            "aecho=0.8:0.85:30|50:0.25|0.18"),
        AudioFx("hall", AppLang.t("سالن بزرگ", "Large hall"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 0, 0, 5, null,
            "aecho=0.8:0.9:60|120|220|380:0.35|0.28|0.2|0.12"),
        AudioFx("cathedral", AppLang.t("کلیسا", "Church"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 200, 300, 5, null,
            "aecho=0.8:0.9:80|180|320|560|900:0.4|0.32|0.26|0.18|0.12,lowpass=f=7000"),
        AudioFx("tunnel", AppLang.t("تونل", "Tunnel"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 0, 0, 2, null,
            "aecho=0.8:0.88:35|70|105:0.5|0.38|0.28,highpass=f=120"),
        AudioFx("cave", AppLang.t("غار", "Cave"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 200, 0, 3, floatArrayOf(0.2f, 0.1f, -0.2f, -0.5f, -0.8f),
            "aecho=0.7:0.8:150|300|450|700:0.45|0.35|0.25|0.18,lowpass=f=4500"),
        AudioFx("bath", AppLang.t("حمام", "Bathroom"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 0, 0, 1, floatArrayOf(-0.2f, 0f, 0f, 0.3f, 0.4f),
            "aecho=0.8:0.9:20|40|60:0.55|0.45|0.35,treble=g=3"),
        AudioFx("underwater", AppLang.t("زیرآبی", "Underwater"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 300, 400, 3, floatArrayOf(0.5f, 0.3f, -0.4f, -0.8f, -1.0f),
            "lowpass=f=700,chorus=0.6:0.9:50|60:0.4|0.32:0.25|0.4:2|1.3,aecho=0.6:0.6:100:0.4"),
        AudioFx("dream", AppLang.t("رویایی", "Dreamy"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 0, 900, 5, floatArrayOf(0f, 0f, 0f, 0.2f, 0.3f),
            "chorus=0.7:0.9:55|75:0.4|0.3:0.25|0.4:2|2.3,aecho=0.7:0.75:200|400:0.35|0.25"),
        AudioFx("space", AppLang.t("فضایی", "Spacey"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 0, 1000, 5, null,
            "flanger=delay=5:depth=4:speed=0.3,aecho=0.7:0.8:350|700:0.4|0.3,extrastereo=m=1.8"),
        AudioFx("bassboost", AppLang.t("بیس تقویت‌شده", "Boosted bass"), AppLang.t("رنگ صدا", "Tone"), 1f, 1f, 800, 0, 0, floatArrayOf(0.8f, 0.5f, 0f, 0f, 0f),
            "bass=g=10:f=90,volume=0.7,alimiter=limit=0.95:level=0"),
        AudioFx("bassreduce", AppLang.t("بیس کم", "Low bass"), AppLang.t("رنگ صدا", "Tone"), 1f, 1f, 0, 0, 0, floatArrayOf(-1.0f, -0.7f, 0f, 0f, 0f),
            "highpass=f=180"),
        AudioFx("bright", AppLang.t("روشن و شفاف", "Bright and clear"), AppLang.t("رنگ صدا", "Tone"), 1f, 1f, 0, 0, 0, floatArrayOf(-0.2f, 0f, 0.1f, 0.5f, 0.7f),
            "treble=g=6:f=4000,equalizer=f=3000:t=q:w=1:g=3"),
        AudioFx("warm", AppLang.t("گرم", "Warm"), AppLang.t("رنگ صدا", "Tone"), 1f, 1f, 300, 0, 0, floatArrayOf(0.4f, 0.3f, 0f, -0.3f, -0.5f),
            "bass=g=4,treble=g=-3,lowpass=f=9000"),
        AudioFx("dark", AppLang.t("تاریک", "Dark"), AppLang.t("رنگ صدا", "Tone"), 1f, 1f, 0, 0, 0, floatArrayOf(0.2f, 0.1f, -0.3f, -0.8f, -1.0f),
            "lowpass=f=2800"),
        AudioFx("fullbody", AppLang.t("ضخیم", "Thick"), AppLang.t("رنگ صدا", "Tone"), 1f, 1f, 300, 0, 0, floatArrayOf(0.5f, 0.6f, 0.1f, 0f, 0f),
            "equalizer=f=150:t=q:w=1:g=5,equalizer=f=400:t=q:w=1:g=3"),
        AudioFx("vocalfocus", AppLang.t("صدای متمرکز", "Focused sound"), AppLang.t("رنگ صدا", "Tone"), 1f, 1f, 0, 0, 0, floatArrayOf(-0.8f, -0.3f, 0.5f, 0.4f, -0.6f),
            "highpass=f=120,lowpass=f=5200,equalizer=f=1800:t=q:w=1.2:g=5"),
        AudioFx("airy", AppLang.t("هوادار", "Airy"), AppLang.t("رنگ صدا", "Tone"), 1f, 1f, 0, 0, 0, floatArrayOf(-1.0f, -0.6f, 0f, 0.5f, 0.8f),
            "highpass=f=300,treble=g=5,equalizer=f=9000:t=q:w=1:g=3"),
        AudioFx("oldphone", AppLang.t("تلفن قدیمی", "Old telephone"), AppLang.t("قدیمی و لوفای", "Old and lo-fi"), 1f, 1f, 0, 0, 0, floatArrayOf(-1.0f, -0.4f, 0.6f, 0.1f, -1.0f),
            "highpass=f=400,lowpass=f=3200,volume=1.3"),
        AudioFx("radio", AppLang.t("رادیویی", "Radio"), AppLang.t("قدیمی و لوفای", "Old and lo-fi"), 1f, 1f, 0, 0, 0, floatArrayOf(-0.9f, -0.3f, 0.3f, 0.4f, -0.7f),
            "highpass=f=250,lowpass=f=5200,acompressor=threshold=0.125:ratio=4:attack=5:release=60,volume=1.2"),
        AudioFx("gramophone", AppLang.t("گرامافون", "Gramophone"), AppLang.t("قدیمی و لوفای", "Old and lo-fi"), 1f, 1f, 0, 0, 1, floatArrayOf(-0.8f, -0.2f, 0.3f, 0f, -0.8f),
            "highpass=f=200,lowpass=f=4800,vibrato=f=0.8:d=0.08,aecho=0.7:0.6:12:0.35"),
        AudioFx("cassette", AppLang.t("نوار کاست", "Cassette tape"), AppLang.t("قدیمی و لوفای", "Old and lo-fi"), 1f, 1f, 0, 0, 0, floatArrayOf(0f, 0f, 0f, -0.2f, -0.6f),
            "lowpass=f=9000,highpass=f=40,vibrato=f=5:d=0.12,volume=0.95"),
        AudioFx("bit8", AppLang.t("۸ بیتی", "8-bit"), AppLang.t("قدیمی و لوفای", "Old and lo-fi"), 1f, 1f, 0, 0, 0, null,
            "acrusher=bits=6:mode=lin:aa=0,lowpass=f=7000"),
        AudioFx("lofi", AppLang.t("لوفای مطالعه", "Study lo-fi"), AppLang.t("قدیمی و لوفای", "Old and lo-fi"), 0.99f, 1f, 0, 0, 1, floatArrayOf(0.2f, 0.2f, 0f, -0.5f, -0.8f),
            "lowpass=f=3800,acrusher=bits=12:mode=log:aa=1,vibrato=f=0.6:d=0.12,aecho=0.7:0.5:90:0.25,volume=1.05"),
        AudioFx("wide", AppLang.t("استریو پهن", "Wide stereo"), AppLang.t("استریو و حرکت", "Stereo and motion"), 1f, 1f, 0, 1000, 0, null,
            "extrastereo=m=2.2,volume=0.75"),
        AudioFx("mono", AppLang.t("مونو", "Mono"), AppLang.t("استریو و حرکت", "Stereo and motion"), 1f, 1f, 0, 0, 0, null,
            "pan=stereo|c0=0.5*c0+0.5*c1|c1=0.5*c0+0.5*c1"),
        AudioFx("d8", AppLang.t("حرکت ۸D (چرخشی)", "8D motion (rotating)"), AppLang.t("استریو و حرکت", "Stereo and motion"), 1f, 1f, 0, 1000, 0, null,
            "apulsator=mode=sine:hz=0.18:amount=0.9"),
        AudioFx("chorus", AppLang.t("کر", "Chorus"), AppLang.t("استریو و حرکت", "Stereo and motion"), 1f, 1f, 0, 300, 0, null,
            "chorus=0.7:0.9:55|60:0.4|0.32:0.25|0.4:2|1.3"),
        AudioFx("flanger", AppLang.t("فلنجر", "Flanger"), AppLang.t("استریو و حرکت", "Stereo and motion"), 1f, 1f, 0, 200, 0, null,
            "flanger=delay=3:depth=6:speed=0.4:regen=20"),
        AudioFx("phaser", AppLang.t("فازر", "Phaser"), AppLang.t("استریو و حرکت", "Stereo and motion"), 1f, 1f, 0, 200, 0, null,
            "aphaser=in_gain=0.6:out_gain=0.8:delay=3:decay=0.5:speed=0.6"),
        AudioFx("tremolo", AppLang.t("لرزش (ترمولو)", "Tremolo"), AppLang.t("استریو و حرکت", "Stereo and motion"), 1f, 1f, 0, 0, 0, null,
            "tremolo=f=6:d=0.6"),
        AudioFx("vibrato", AppLang.t("ویبراتو", "Vibrato"), AppLang.t("استریو و حرکت", "Stereo and motion"), 1f, 1f, 0, 0, 0, null,
            "vibrato=f=5.5:d=0.45"),
        AudioFx("slow", AppLang.t("آهسته", "Slow"), AppLang.t("سرعت", "Speed"), 1f, 0.8f, 0, 0, 0, null,
            "atempo=0.8"),
        AudioFx("fast", AppLang.t("تند", "Fast"), AppLang.t("سرعت", "Speed"), 1f, 1.25f, 0, 0, 0, null,
            "atempo=1.25"),
        AudioFx("nightcore", AppLang.t("نایت‌کور", "Nightcore"), AppLang.t("سرعت", "Speed"), 1.25f, 1.25f, 0, 0, 0, null,
            "aresample=44100,asetrate=55125,aresample=44100"),
        AudioFx("slowedreverb", AppLang.t("اسلود + ریورب", "Slowed + reverb"), AppLang.t("سرعت", "Speed"), 0.88f, 0.88f, 0, 0, 5, null,
            "aresample=44100,asetrate=38808,aresample=44100,aecho=0.8:0.9:90|250|450:0.35|0.25|0.18,lowpass=f=9000"),
        AudioFx("compress", AppLang.t("یکنواخت‌سازی بلندی", "Loudness leveling"), AppLang.t("دینامیک و حال‌وهوا", "Dynamics and mood"), 1f, 1f, 0, 0, 0, null,
            "acompressor=threshold=0.08:ratio=3:attack=20:release=250,volume=1.25"),
        AudioFx("loud", AppLang.t("تقویت صدا", "Volume boost"), AppLang.t("دینامیک و حال‌وهوا", "Dynamics and mood"), 1f, 1f, 0, 0, 0, null,
            "volume=1.7,alimiter=limit=0.95:level=0"),
        AudioFx("quiet", AppLang.t("کاهش صدا", "Volume reduction"), AppLang.t("دینامیک و حال‌وهوا", "Dynamics and mood"), 1f, 1f, 0, 0, 0, null,
            "volume=0.5"),
        AudioFx("normalize", AppLang.t("نرمال‌سازی هوشمند", "Smart normalization"), AppLang.t("دینامیک و حال‌وهوا", "Dynamics and mood"), 1f, 1f, 0, 0, 0, null,
            "dynaudnorm=f=200:g=15"),
        AudioFx("sleep", AppLang.t("خواب‌آور", "Sleepy"), AppLang.t("دینامیک و حال‌وهوا", "Dynamics and mood"), 1f, 1f, 0, 0, 4, floatArrayOf(0.3f, 0.2f, -0.3f, -0.8f, -1.0f),
            "lowpass=f=2200,aecho=0.7:0.6:300:0.3,volume=0.85"),
        AudioFx("meditation", AppLang.t("مدیتیشن", "Meditation"), AppLang.t("دینامیک و حال‌وهوا", "Dynamics and mood"), 1f, 1f, 0, 300, 5, floatArrayOf(0.3f, 0.2f, 0f, -0.4f, -0.6f),
            "lowpass=f=4500,aecho=0.8:0.9:500|1000:0.3|0.2,chorus=0.6:0.9:70:0.3:0.2:1.5"),
        AudioFx("studio", AppLang.t("استودیویی", "Studio"), AppLang.t("دینامیک و حال‌وهوا", "Dynamics and mood"), 1f, 1f, 100, 0, 1, floatArrayOf(0.2f, 0f, 0f, 0.3f, 0.2f),
            "equalizer=f=100:t=q:w=1:g=2,equalizer=f=3500:t=q:w=1:g=2,acompressor=threshold=0.1:ratio=2.5:attack=15:release=200,aecho=0.8:0.9:40:0.15"),

        // ───── افکت‌های جدید (همهٔ زنجیره‌ها روی FFmpeg ۶ آزمایش شده‌اند) ─────
        AudioFx("stadium", AppLang.t("ورزشگاه", "Stadium"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 0, 400, 5, null,
            "aecho=0.8:0.9:200|400|800:0.3|0.25|0.2,lowpass=f=6000"),
        AudioFx("concert", AppLang.t("کنسرت زنده", "Live concert"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 300, 500, 5, null,
            "aecho=0.8:0.9:70|140|240:0.3|0.22|0.15,extrastereo=m=1.4,bass=g=3:f=100"),
        AudioFx("muffled", AppLang.t("پشت دیوار", "Behind a wall"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 300, 0, 1, floatArrayOf(0.5f, 0.3f, -0.5f, -0.9f, -1.0f),
            "lowpass=f=900,bass=g=6:f=100,volume=0.9"),
        AudioFx("swell", AppLang.t("موج رویایی", "Dreamy wave"), AppLang.t("فضا و اکو", "Space and echo"), 1f, 1f, 0, 700, 4, null,
            "tremolo=f=0.25:d=0.5,aecho=0.7:0.8:250|500:0.35|0.25,extrastereo=m=1.5"),
        AudioFx("ghost", AppLang.t("روح", "Ghost"), AppLang.t("صدا و گام", "Voice and pitch"), 0.92f, 1f, 0, 600, 3, null,
            "vibrato=f=4:d=0.3,aecho=0.6:0.7:300|600:0.5|0.4,lowpass=f=3000"),
        AudioFx("demon", AppLang.t("شیطانی", "Demonic"), AppLang.t("صدا و گام", "Voice and pitch"), 0.75f, 1f, 300, 0, 1, null,
            "aresample=44100,asetrate=33075,aresample=44100,atempo=1.333333,aecho=0.8:0.88:6:0.4"),
        AudioFx("crystal", AppLang.t("بلورین", "Crystalline"), AppLang.t("رنگ صدا", "Tone"), 1f, 1f, 0, 300, 0, floatArrayOf(-0.2f, 0f, 0.2f, 0.6f, 0.9f),
            "crystalizer=i=2.5,treble=g=3:f=6000"),
        AudioFx("boombox", AppLang.t("بومباکس", "Boombox"), AppLang.t("رنگ صدا", "Tone"), 1f, 1f, 600, 0, 0, floatArrayOf(0.7f, 0.4f, 0f, 0.2f, 0.1f),
            "bass=g=7:f=90,treble=g=2,acompressor=threshold=0.1:ratio=3:attack=10:release=150,volume=1.1"),
        AudioFx("megaphone", AppLang.t("بلندگوی دستی", "Handheld speaker"), AppLang.t("قدیمی و لوفای", "Old and lo-fi"), 1f, 1f, 0, 0, 0, floatArrayOf(-1.0f, -0.6f, 0.5f, 0.4f, -0.9f),
            "highpass=f=500,lowpass=f=3500,acompressor=threshold=0.1:ratio=6:attack=5:release=50,volume=1.4"),
        AudioFx("haas", AppLang.t("عمق استریو (هاس)", "Stereo depth (Haas)"), AppLang.t("استریو و حرکت", "Stereo and motion"), 1f, 1f, 0, 400, 0, null,
            "adelay=0|22,volume=0.9"),
        AudioFx("karaoke", AppLang.t("حذف صدای خواننده (کارائوکه)", "Vocal removal (karaoke)"), AppLang.t("ویژه و اصلاح", "Special and fixes"), 1f, 1f, 0, 0, 0, null,
            "pan=stereo|c0=c0-c1|c1=c1-c0"),
        AudioFx("denoise", AppLang.t("کاهش نویز", "Noise reduction"), AppLang.t("ویژه و اصلاح", "Special and fixes"), 1f, 1f, 0, 0, 0, null,
            "highpass=f=60,afftdn=nr=12:nf=-30"),
        AudioFx("pitchup2", AppLang.t("گام +۲ نیم‌پرده", "Pitch +2 semitones"), AppLang.t("ویژه و اصلاح", "Special and fixes"), 1.1225f, 1f, 0, 0, 0, null,
            "aresample=44100,asetrate=49501,aresample=44100,atempo=0.890899"),
        AudioFx("pitchdown2", AppLang.t("گام −۲ نیم‌پرده", "Pitch −2 semitones"), AppLang.t("ویژه و اصلاح", "Special and fixes"), 0.8909f, 1f, 0, 0, 0, null,
            "aresample=44100,asetrate=39290,aresample=44100,atempo=1.122462")
    )

    /** افکت‌های داخلی، گروه‌بندی‌شده بر اساس دسته (ترتیب دسته‌ها = ترتیب اولین ظهور). */
    private val builtin: List<AudioFx> = run {
        val order = raw.map { it.category }.distinct()
        raw.sortedBy { order.indexOf(it.category) }
    }

    // ───────── افکت‌های کاربر: یک منبع مشترک برای «تنظیم آهنگ» و «موتور گفتار» ─────────
    // هر دو صفحه فهرست را از همین‌جا می‌خوانند؛ پس افکتی که در یکی اضافه (یا حذف) شود
    // خودکار در دیگری هم هست.

    private const val PREFS = "audio_fx_custom"
    private const val KEY = "list"

    @Volatile private var appCtx: Context? = null
    @Volatile private var loaded = false
    @Volatile private var customList: List<AudioFx> = emptyList()
    @Volatile private var merged: List<AudioFx> = builtin

    /** پیش از هر استفاده صدا زده می‌شود (Application، صفحه‌ها و AudioHelper). */
    fun attach(ctx: Context) {
        if (appCtx == null) appCtx = ctx.applicationContext
        ensureLoaded()
    }

    @Synchronized
    private fun ensureLoaded() {
        if (loaded) return
        val c = appCtx ?: return
        loaded = true
        customList = readCustom(c)
        merged = builtin + customList
    }

    /** لیست کامل: افکت‌های داخلی + افکت‌های ساخته‌شدهٔ کاربر. */
    val all: List<AudioFx> get() { ensureLoaded(); return merged }

    /** فقط افکت‌هایی که کاربر ساخته. */
    val customEffects: List<AudioFx> get() { ensureLoaded(); return customList }

    /** فرکانس مرکزی پنج باند اکولایزر دستی (برای خروجی FFmpeg). */
    val eqFreqs = intArrayOf(60, 230, 910, 3600, 12000)

    val none: AudioFx get() = builtin[0]

    fun byId(id: String?): AudioFx = all.firstOrNull { it.id == id } ?: none

    private fun customCategory() = AppLang.t("افکت‌های من", "My effects")

    fun makeCustom(
        title: String, pitch: Float, speed: Float, bass: Int, virt: Int, reverb: Int, eq: FloatArray?, ff: String
    ): AudioFx = AudioFx(
        "u_" + System.currentTimeMillis().toString(36) + (1000..9999).random(),
        title.trim(), customCategory(),
        pitch.coerceIn(0.5f, 2f), speed.coerceIn(0.5f, 2f),
        bass.coerceIn(0, 1000), virt.coerceIn(0, 1000), reverb.coerceIn(0, 6),
        eq, ff.ifBlank { "anull" }, true
    )

    @Synchronized
    fun addCustom(ctx: Context, fx: AudioFx): AudioFx {
        attach(ctx)
        customList = customList + fx
        merged = builtin + customList
        persist()
        return fx
    }

    @Synchronized
    fun removeCustom(ctx: Context, id: String): Boolean {
        attach(ctx)
        if (customList.none { it.id == id }) return false
        customList = customList.filter { it.id != id }
        merged = builtin + customList
        persist()
        return true
    }

    private fun readCustom(c: Context): List<AudioFx> {
        val s = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        val out = ArrayList<AudioFx>()
        try {
            val arr = JSONArray(s)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val title = o.optString("title")
                if (id.isBlank() || title.isBlank()) continue
                val ea = o.optJSONArray("eq")
                val eq = if (ea != null && ea.length() == 5) FloatArray(5) { ea.optDouble(it, 0.0).toFloat().coerceIn(-1f, 1f) } else null
                out.add(
                    AudioFx(
                        id, title, customCategory(),
                        o.optDouble("pitch", 1.0).toFloat().coerceIn(0.5f, 2f),
                        o.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 2f),
                        o.optInt("bass", 0).coerceIn(0, 1000),
                        o.optInt("virt", 0).coerceIn(0, 1000),
                        o.optInt("reverb", 0).coerceIn(0, 6),
                        eq, o.optString("ff", "anull").ifBlank { "anull" }, true
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun persist() {
        val c = appCtx ?: return
        val arr = JSONArray()
        for (f in customList) {
            val o = JSONObject()
            o.put("id", f.id)
            o.put("title", f.title)
            o.put("pitch", f.pitch.toDouble())
            o.put("speed", f.speed.toDouble())
            o.put("bass", f.bass)
            o.put("virt", f.virt)
            o.put("reverb", f.reverb)
            val e = f.eq
            if (e != null) {
                val ea = JSONArray()
                for (v in e) ea.put(v.toDouble())
                o.put("eq", ea)
            }
            o.put("ff", f.ff)
            arr.put(o)
        }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    // ───────── ساخت زنجیرهٔ FFmpeg برای افکت‌های ساخته‌شده ─────────

    fun tempoChain(t: Double): String {
        var rest = t
        val out = ArrayList<String>()
        while (rest > 2.0) { out.add("atempo=2.0"); rest /= 2.0 }
        while (rest < 0.5) { out.add("atempo=0.5"); rest /= 0.5 }
        out.add(String.format(Locale.US, "atempo=%.6f", rest))
        return out.joinToString(",")
    }

    fun reverbEcho(n: Int): String = when (n) {
        1 -> "aecho=0.8:0.85:30|50:0.25|0.18"
        2 -> "aecho=0.8:0.88:45|90:0.3|0.2"
        3 -> "aecho=0.8:0.9:70|140|260:0.32|0.24|0.16"
        4 -> "aecho=0.8:0.9:60|120|220:0.35|0.28|0.2"
        5 -> "aecho=0.8:0.9:60|120|220|380:0.35|0.28|0.2|0.12"
        6 -> "aecho=0.8:0.9:20|35|55:0.45|0.35|0.25"
        else -> ""
    }

    /**
     * زنجیرهٔ FFmpeg یک افکت تازه: افکت پایه + گام (نیم‌پرده) + سرعت (بدون تغییر گام) + بیس + فضای استریو
     * + ریورب (۰ = هیچ) + فیلتر اضافهٔ دلخواه.
     */
    fun buildChain(base: AudioFx, semis: Int, tempo: Double, bass: Int, virt: Int, reverb: Int, extra: String): String {
        val parts = ArrayList<String>()
        if (base.ff != "anull") parts.add(base.ff)
        if (semis != 0) {
            val r = 2.0.pow(semis / 12.0)
            parts.add(String.format(Locale.US, "aresample=44100,asetrate=%d,aresample=44100", Math.round(44100 * r)))
            parts.add(tempoChain(1.0 / r))
        }
        if (kotlin.math.abs(tempo - 1.0) > 0.005) parts.add(tempoChain(tempo))
        if (bass > 0) parts.add(String.format(Locale.US, "bass=g=%.1f:f=100", bass / 1000f * 12f))
        if (virt > 0) parts.add(String.format(Locale.US, "extrastereo=m=%.2f", 1f + virt / 1000f * 1.5f))
        val echo = reverbEcho(reverb)
        if (echo.isNotEmpty()) parts.add(echo)
        if (extra.isNotBlank()) parts.add(extra.trim().trim(','))
        return if (parts.isEmpty()) "anull" else parts.joinToString(",")
    }

    val reverbNames = listOf(AppLang.t("بدون ریورب", "No reverb"), AppLang.t("اتاق کوچک", "Small room"), AppLang.t("اتاق متوسط", "Medium room"), AppLang.t("اتاق بزرگ", "Big room"), AppLang.t("سالن متوسط", "Medium hall"), AppLang.t("سالن بزرگ", "Large hall"), AppLang.t("پلیت", "Plate"))
}
