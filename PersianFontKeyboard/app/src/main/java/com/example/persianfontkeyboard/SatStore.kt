package com.example.persianfontkeyboard

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** یک پلی‌لیست آمادهٔ عمومی (پروژهٔ متن‌باز iptv-org). */
data class SatPreset(
    val id: String,
    val fa: String,
    val en: String,
    val url: String,
    val hint: SatOrigin?,
    val defaultOn: Boolean,
    /** آدرس‌های جایگزین (آینه) وقتی آدرس اصلی باز نشد یا منقضی/جابه‌جا شده بود */
    val mirrors: List<String> = emptyList(),
    /** نسخهٔ فهرست منبع‌ها که این منبع در آن اضافه شد (برای روشن‌شدن خودکار منبع‌های تازهٔ پیش‌فرض‌روشن) */
    val addedIn: Int = 1,
    /** گروه ثابت همهٔ کانال‌های این منبع (مثلاً رادیو)؛ خالی = گروه خود پلی‌لیست */
    val group: String = "",
    /** کد کشور برای کانال‌هایی که خودشان کشور ندارند */
    val country: String = ""
) {
    fun title(english: Boolean) = if (english) en else fa
}

object SatPresets {
    /** آدرسی که با این پیشوند شروع شود، فایلی داخل assets برنامه است (نه اینترنت). */
    const val ASSET_PREFIX = "asset://"
    private const val BASE = "https://iptv-org.github.io/iptv/"
    private const val SL_RAW = "https://raw.githubusercontent.com/streamline-iptv/iptv-playlists/dist/"
    private const val SL_CDN = "https://cdn.jsdelivr.net/gh/streamline-iptv/iptv-playlists@dist/"
    // فهرست‌های فارسی و استانی (پروژهٔ متن‌باز shayanline/iptv-iran، مجوز MIT؛ هر دو هفته با دریافت واقعی تصویر آزموده می‌شود)
    private const val IR_RAW = "https://raw.githubusercontent.com/shayanline/iptv-iran/main/playlists/"
    private const val IR_CDN = "https://cdn.jsdelivr.net/gh/shayanline/iptv-iran@main/playlists/"

    /** هر بار منبع آماده‌ای اضافه شود این شماره بالا می‌رود. */
    const val VERSION = 5

    // دایرکتوری آزاد و همگانی radio-browser.info (خروجی M3U)؛ چند سرور آینه دارد
    private fun radioBrowser(id: String, fa: String, en: String, query: String, hint: SatOrigin?, on: Boolean, country: String = "", limit: Int = 500): SatPreset {
        val tail = "/m3u/stations/$query?hidebroken=true&order=clickcount&reverse=true&limit=$limit"
        return SatPreset(
            id, fa, en, "https://de1.api.radio-browser.info$tail", hint, on,
            mirrors = listOf("https://de2.api.radio-browser.info$tail", "https://fi1.api.radio-browser.info$tail"),
            addedIn = 5, group = SatRadio.GROUP, country = country
        )
    }

    private const val TW_RAW = "https://raw.githubusercontent.com/kgkaku/IRIB-Live-Channels-Playlist/main/irib.m3u"
    private const val TW_CDN = "https://cdn.jsdelivr.net/gh/kgkaku/IRIB-Live-Channels-Playlist@main/irib.m3u"

    private val radios: List<SatPreset> = listOf(
        SatPreset("radio_irib", "📻 رادیوهای سراسری صداوسیما (تلوبیون)", "📻 IRIB national radios (Telewebion)", TW_RAW, SatOrigin.IRANIAN, true,
            mirrors = listOf(TW_CDN), addedIn = 5, country = "ir"),
        SatPreset("radio_seda", "📻 ایران‌صدا: سراسری، استانی و رادیو تصویری", "📻 Iranseda: national, provincial and visual radios",
            SatRadio.IRANSEDA_URL, SatOrigin.IRANIAN, true, addedIn = 5, country = "ir"),
        radioBrowser("radio_ir", "📻 رادیوهای ایران", "📻 Radios of Iran", "bycountrycodeexact/IR", SatOrigin.IRANIAN, true, "ir"),
        radioBrowser("radio_fa", "📻 رادیوهای فارسی‌زبان جهان", "📻 Persian-language radios worldwide", "bylanguageexact/persian", SatOrigin.IRANIAN, true),
        radioBrowser("radio_af", "📻 رادیوهای افغانستان", "📻 Radios of Afghanistan", "bycountrycodeexact/AF", SatOrigin.AFGHAN, true, "af"),
        radioBrowser("radio_tj", "📻 رادیوهای تاجیکستان", "📻 Radios of Tajikistan", "bycountrycodeexact/TJ", SatOrigin.AFGHAN, true, "tj"),
        radioBrowser("radio_tr", "📻 منطقه: ترکیه", "📻 Region: Türkiye", "bycountrycodeexact/TR", null, true, "tr", 150),
        radioBrowser("radio_iq", "📻 منطقه: عراق", "📻 Region: Iraq", "bycountrycodeexact/IQ", null, true, "iq", 150),
        radioBrowser("radio_az", "📻 منطقه: آذربایجان", "📻 Region: Azerbaijan", "bycountrycodeexact/AZ", null, true, "az", 150),
        radioBrowser("radio_ar", "📻 رادیوهای عربی", "📻 Arabic radios", "bylanguageexact/arabic", null, true, limit = 200),
        radioBrowser("radio_world", "📻 پرشنونده‌ترین رادیوهای جهان", "📻 Most played radios in the world", "topclick", null, true, limit = 300),
        radioBrowser("radio_en", "📻 رادیوهای انگلیسی", "📻 English radios", "bylanguageexact/english", null, false, limit = 300)
    )

    val all: List<SatPreset> = radios + listOf(
        SatPreset("ir", "ایران (صداوسیما و …)", "Iran (IRIB and more)", BASE + "countries/ir.m3u", SatOrigin.IRANIAN, true),
        SatPreset(
            "fas", "فارسی‌زبان در سراسر جهان", "Persian-language worldwide", BASE + "languages/fas.m3u", SatOrigin.IRANIAN, true,
            mirrors = listOf("https://raw.githubusercontent.com/iptv-org/iptv/gh-pages/languages/fas.m3u")
        ),
        // فهرست‌های فارسی بیشتر؛ همه به‌طور پیش‌فرض روشن‌اند و لینک‌های تکراری با فهرست‌های دیگر یکی می‌شوند
        SatPreset(
            "ir_provincial", "شبکه‌های استانی صداوسیما (آبادان، دنا، فارس، اصفهان، …)", "IRIB provincial networks (Abadan, Dena, Fars, Isfahan, …)",
            IR_RAW + "categories/irib-provincial.m3u", SatOrigin.IRANIAN, true, mirrors = listOf(IR_CDN + "categories/irib-provincial.m3u"), addedIn = 4
        ),
        SatPreset(
            "ir_national", "شبکه‌های سراسری سیما", "IRIB national networks",
            IR_RAW + "categories/irib-national.m3u", SatOrigin.IRANIAN, true, mirrors = listOf(IR_CDN + "categories/irib-national.m3u"), addedIn = 4
        ),
        SatPreset(
            "ir_international", "شبکه‌های برون‌مرزی صداوسیما", "IRIB international networks",
            IR_RAW + "categories/irib-international.m3u", SatOrigin.IRANIAN, true, mirrors = listOf(IR_CDN + "categories/irib-international.m3u"), addedIn = 4
        ),
        SatPreset(
            "fa_all", "همهٔ شبکه‌های فارسی (فهرست کامل ایران، ماهواره و استانی)", "All Persian channels (full Iran list: satellite, provincial)",
            IR_RAW + "fa/iran.m3u", SatOrigin.IRANIAN, true, mirrors = listOf(IR_CDN + "fa/iran.m3u"), addedIn = 4
        ),
        SatPreset(
            "fa_sat_general", "ماهوارهٔ فارسی — عمومی", "Persian satellite — general",
            IR_RAW + "categories/sat-general.m3u", SatOrigin.IRANIAN, true, mirrors = listOf(IR_CDN + "categories/sat-general.m3u"), addedIn = 4
        ),
        SatPreset(
            "fa_sat_news", "ماهوارهٔ فارسی — خبر", "Persian satellite — news",
            IR_RAW + "categories/sat-news.m3u", SatOrigin.IRANIAN, true, mirrors = listOf(IR_CDN + "categories/sat-news.m3u"), addedIn = 4
        ),
        SatPreset(
            "fa_sat_movies", "ماهوارهٔ فارسی — فیلم و سریال", "Persian satellite — movies & series",
            IR_RAW + "categories/sat-movies.m3u", SatOrigin.IRANIAN, true, mirrors = listOf(IR_CDN + "categories/sat-movies.m3u"), addedIn = 4
        ),
        SatPreset(
            "fa_sat_music", "ماهوارهٔ فارسی — موسیقی", "Persian satellite — music",
            IR_RAW + "categories/sat-music.m3u", SatOrigin.IRANIAN, true, mirrors = listOf(IR_CDN + "categories/sat-music.m3u"), addedIn = 4
        ),
        SatPreset(
            "fa_sat_sports", "ماهوارهٔ فارسی — ورزش", "Persian satellite — sports",
            IR_RAW + "categories/sat-sports.m3u", SatOrigin.IRANIAN, true, mirrors = listOf(IR_CDN + "categories/sat-sports.m3u"), addedIn = 4
        ),
        SatPreset(
            "fa_sat_kids", "ماهوارهٔ فارسی — کودک", "Persian satellite — kids",
            IR_RAW + "categories/sat-kids.m3u", SatOrigin.IRANIAN, true, mirrors = listOf(IR_CDN + "categories/sat-kids.m3u"), addedIn = 4
        ),
        SatPreset(
            "fa_sat_doc", "ماهوارهٔ فارسی — مستند", "Persian satellite — documentary",
            IR_RAW + "categories/sat-documentary.m3u", SatOrigin.IRANIAN, true, mirrors = listOf(IR_CDN + "categories/sat-documentary.m3u"), addedIn = 4
        ),
        SatPreset(
            "fa_islamic", "فارسی — مذهبی", "Persian — religious",
            IR_RAW + "categories/religious-islamic.m3u", SatOrigin.IRANIAN, false, mirrors = listOf(IR_CDN + "categories/religious-islamic.m3u"), addedIn = 4
        ),
        // فهرست رسمی و رایگان Free-TV برای ایران
        SatPreset(
            "freetv_ir", "Free-TV — ایران (رسمی و رایگان)", "Free-TV — Iran (official, free)",
            "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlists/playlist_iran.m3u8", SatOrigin.IRANIAN, true, addedIn = 4
        ),
        SatPreset("prs", "دری (افغانستان)", "Dari (Afghan Persian)", BASE + "languages/prs.m3u", SatOrigin.AFGHAN, true),
        SatPreset("af", "افغانستان", "Afghanistan", BASE + "countries/af.m3u", SatOrigin.AFGHAN, true),
        SatPreset("tj", "تاجیکستان", "Tajikistan", BASE + "countries/tj.m3u", SatOrigin.AFGHAN, false),
        SatPreset("pus", "پشتو", "Pashto", BASE + "languages/pus.m3u", SatOrigin.AFGHAN, false),
        SatPreset("kur", "کردی", "Kurdish", BASE + "languages/kur.m3u", null, false),
        SatPreset("aze", "آذربایجانی", "Azerbaijani", BASE + "languages/aze.m3u", null, false),
        SatPreset("tur", "ترکی", "Turkish", BASE + "languages/tur.m3u", null, false),
        SatPreset("ara", "عربی", "Arabic", BASE + "languages/ara.m3u", null, false),
        SatPreset("eng", "انگلیسی", "English", BASE + "languages/eng.m3u", null, false),
        SatPreset("world", "همهٔ شبکه‌های جهان (فهرست کامل؛ حجیم)", "All channels worldwide (full list; large)", BASE + "index.m3u", null, true),
        SatPreset("rus", "روسی", "Russian", BASE + "languages/rus.m3u", null, false),
        SatPreset("fra", "فرانسوی", "French", BASE + "languages/fra.m3u", null, false),
        SatPreset("deu", "آلمانی", "German", BASE + "languages/deu.m3u", null, false),
        SatPreset("spa", "اسپانیایی", "Spanish", BASE + "languages/spa.m3u", null, false),
        SatPreset("hin", "هندی", "Hindi", BASE + "languages/hin.m3u", null, false),
        SatPreset("urd", "اردو", "Urdu", BASE + "languages/urd.m3u", null, false),
        SatPreset("heb", "عبری", "Hebrew", BASE + "languages/heb.m3u", null, false),
        SatPreset("uzb", "ازبکی", "Uzbek", BASE + "languages/uzb.m3u", SatOrigin.AFGHAN, false),
        SatPreset("tgk", "تاجیکی", "Tajik", BASE + "languages/tgk.m3u", SatOrigin.AFGHAN, false),
        SatPreset("iq", "عراق", "Iraq", BASE + "countries/iq.m3u", null, false),
        SatPreset("sa", "عربستان سعودی", "Saudi Arabia", BASE + "countries/sa.m3u", null, false),
        SatPreset("ae", "امارات", "United Arab Emirates", BASE + "countries/ae.m3u", null, false),
        SatPreset("kw", "کویت", "Kuwait", BASE + "countries/kw.m3u", null, false),
        SatPreset("qa", "قطر", "Qatar", BASE + "countries/qa.m3u", null, false),
        SatPreset("tr_c", "کشور ترکیه", "Türkiye (country)", BASE + "countries/tr.m3u", null, false),
        SatPreset("az_c", "کشور آذربایجان", "Azerbaijan (country)", BASE + "countries/az.m3u", null, false),
        SatPreset("pk", "پاکستان", "Pakistan", BASE + "countries/pk.m3u", null, false),
        SatPreset("uz", "ازبکستان", "Uzbekistan", BASE + "countries/uz.m3u", SatOrigin.AFGHAN, false),
        SatPreset("cat_news", "دستهٔ اخبار (همهٔ زبان‌ها)", "Category: News (all languages)", BASE + "categories/news.m3u", null, false),
        SatPreset("cat_sports", "دستهٔ ورزشی", "Category: Sports", BASE + "categories/sports.m3u", null, false),
        SatPreset("cat_movies", "دستهٔ فیلم", "Category: Movies", BASE + "categories/movies.m3u", null, false),
        SatPreset("cat_music", "دستهٔ موسیقی", "Category: Music", BASE + "categories/music.m3u", null, false),
        SatPreset("cat_kids", "دستهٔ کودک", "Category: Kids", BASE + "categories/kids.m3u", null, false),
        SatPreset("cat_doc", "دستهٔ مستند", "Category: Documentary", BASE + "categories/documentary.m3u", null, false),
        SatPreset("cat_edu", "دستهٔ آموزشی", "Category: Education", BASE + "categories/education.m3u", null, false),
        SatPreset("cat_rel", "دستهٔ مذهبی", "Category: Religious", BASE + "categories/religious.m3u", null, false),
        // فقط وقتی بزرگسال «کانال‌های ۱۸+» را روشن کرده باشد دانلود می‌شود (SatParental.adultEnabled)
        SatPreset("nsfw", "🔞 کانال‌های ۱۸+ (فقط بزرگسالان)", "🔞 18+ channels (adults only)", BASE + "index.nsfw.m3u", null, false, addedIn = 2),
        // منبع‌های ۱۸+ بیشتر؛ مثل «nsfw» فقط وقتی بزرگسال با رمز برنامه حالت ۱۸+ را روشن کرده دانلود می‌شوند (SatPresets.isAdult)
        SatPreset(
            "nsfw_xxx", "🔞 دستهٔ XXX (فقط بزرگسالان)", "🔞 Category XXX (adults only)", BASE + "categories/xxx.m3u", null, false,
            mirrors = listOf("https://raw.githubusercontent.com/iptv-org/iptv/gh-pages/categories/xxx.m3u"), addedIn = 3
        ),
        // فهرست‌های ۱۸+ شخص ثالث (غیررسمی؛ پایداری و محتوایشان در اختیار نگه‌دارندهٔ آن‌هاست)
        SatPreset(
            "nsfw_moexin", "🔞 فهرست Moexin (فقط بزرگسالان)", "🔞 Moexin list (adults only)",
            "https://raw.githubusercontent.com/Moexin/IPTV/main/Adult.m3u", null, false, addedIn = 4
        ),
        SatPreset(
            "nsfw_jaychou", "🔞 فهرست jaychou123 (فقط بزرگسالان)", "🔞 jaychou123 list (adults only)",
            "https://raw.githubusercontent.com/wliqi495-create/jaychou123/main/18%2B.m3u", null, false, addedIn = 4
        ),
        // فهرست‌های ۱۸+ شخص ثالث دیگر (غیررسمی؛ برخی ممکن است قدیمی یا از کار افتاده باشند؛ همه فقط در حالت ۱۸+ با رمز برنامه دانلود می‌شوند)
        SatPreset(
            "nsfw_iptvmate_xxx", "🔞 فهرست IPTVMate — XXX (فقط بزرگسالان)", "🔞 IPTVMate list — XXX (adults only)",
            "https://iptvmate.net/files/xxx.m3u", null, false, addedIn = 4
        ),
        SatPreset(
            "nsfw_iptvmate_adult", "🔞 فهرست IPTVMate — Adult (فقط بزرگسالان)", "🔞 IPTVMate list — Adult (adults only)",
            "https://iptvmate.net/files/adult.m3u", null, false, addedIn = 4
        ),
        SatPreset(
            "nsfw_sacuar", "🔞 فهرست sacuar (فقط بزرگسالان)", "🔞 sacuar list (adults only)",
            "https://raw.githubusercontent.com/sacuar/MyIPTV/main/Play1.m3u", null, false, addedIn = 4
        ),
        SatPreset(
            "nsfw_adultm3u_1", "🔞 فهرست adultm3u (۱) (فقط بزرگسالان)", "🔞 adultm3u list (1) (adults only)",
            "https://adultm3u.com/dl/x-adultm3u-com-07-03-2022.m3u", null, false, addedIn = 4
        ),
        SatPreset(
            "nsfw_adultm3u_2", "🔞 فهرست adultm3u (۲) (فقط بزرگسالان)", "🔞 adultm3u list (2) (adults only)",
            "https://adultm3u.com/dl/x-adultm3u-com-07-03-2022-2.m3u", null, false, addedIn = 4
        ),
        // کانال‌های ۱۸+ تکی که کاربر داده؛ داخل خود برنامه است (assets/sat_adult_extra.m3u) و آدرس پلی‌لیست ندارد
        SatPreset(
            "nsfw_extra", "🔞 کانال‌های ۱۸+ همراه برنامه (فقط بزرگسالان)", "🔞 Built-in 18+ channels (adults only)",
            SatPresets.ASSET_PREFIX + "sat_adult_extra.m3u", null, false, addedIn = 4
        ),
        // فهرست جداگانه با کانال‌های رایگان و رسمی (پروژهٔ Free-TV)
        SatPreset("freetv", "Free-TV (کانال‌های رایگان و رسمی جهان)", "Free-TV (free, official channels worldwide)", "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8", null, false),
        // فهرست‌های Streamline (پروژهٔ متن‌باز streamline-iptv؛ شاخهٔ dist مرتب به‌روز می‌شود)
        SatPreset(
            "sl_all", "Streamline (همهٔ کانال‌ها؛ حجیم)", "Streamline (all channels; large)", SL_RAW + "index.m3u", null, true,
            mirrors = listOf(SL_CDN + "index.m3u"), addedIn = 2
        ),
        SatPreset(
            "sl_us", "Streamline — آمریکا", "Streamline — United States", SL_RAW + "countries/us.m3u", null, true,
            mirrors = listOf(SL_CDN + "countries/us.m3u"), addedIn = 2
        ),
        SatPreset(
            "sl_uk", "Streamline — بریتانیا", "Streamline — United Kingdom", SL_CDN + "countries/uk.m3u", null, true,
            mirrors = listOf(SL_RAW + "countries/uk.m3u"), addedIn = 2
        )
    )

    fun byId(id: String): SatPreset? = all.firstOrNull { it.id == id }

    /** منبع‌هایی که فقط در حالت ۱۸+ (با رمز برنامه) دانلود می‌شوند. */
    fun isAdult(id: String): Boolean = id.startsWith("nsfw")
}

/**
 * اشتراک/فهرست شخصی کاربر.
 * kind: «m3u» (لینک M3U، با نام کاربری/رمز اختیاری)، «xtream» (Xtream Codes) یا «file» (فایل M3U واردشده از گوشی؛ url = مسیر فایل).
 */
data class SatAccount(
    val id: String,
    val title: String,
    val kind: String,
    val url: String,
    val user: String = "",
    val pass: String = "",
    val userAgent: String = "",
    /** فقط Xtream: قالب لینک پخش (m3u8 یا ts) */
    val output: String = "m3u8"
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("kind", kind).put("url", url)
        .put("user", user).put("pass", pass).put("ua", userAgent).put("out", output)

    companion object {
        fun fromJson(o: JSONObject) = SatAccount(
            id = o.optString("id"), title = o.optString("title"), kind = o.optString("kind", "m3u"),
            url = o.optString("url"), user = o.optString("user"), pass = o.optString("pass"),
            userAgent = o.optString("ua"), output = o.optString("out", "m3u8").ifBlank { "m3u8" }
        )

        fun newId(): String = "acc_" + UUID.randomUUID().toString().take(8)
    }
}

/**
 * ذخیره‌سازی تنظیمات «تماشای آنلاین شبکه‌های ماهواره‌ای».
 *
 * رمزها (اشتراک‌ها و رمز تک‌تک کانال‌ها) فقط در EncryptedSharedPreferences نگه داشته می‌شوند؛ اگر Keystore
 * گوشی در دسترس نباشد رمز ذخیره نمی‌شود (به‌جای ذخیرهٔ نارمز).
 */
object SatStore {
    private const val PREFS = "satellite_tv"
    private const val SECURE = "satellite_tv_secure"

    @Volatile private var secureCache: SharedPreferences? = null
    @Volatile private var secureTried = false

    private fun prefs(ctx: Context): SharedPreferences = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun secure(ctx: Context): SharedPreferences? {
        if (secureTried) return secureCache
        synchronized(this) {
            if (secureTried) return secureCache
            secureCache = try {
                val app = ctx.applicationContext
                val key = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
                EncryptedSharedPreferences.create(
                    app, SECURE, key,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            } catch (_: Exception) {
                null
            }
            secureTried = true
            return secureCache
        }
    }

    fun secureAvailable(ctx: Context): Boolean = secure(ctx) != null

    // ------------------------------------------------------------------ منبع‌های فعال

    fun enabledIds(ctx: Context): Set<String> {
        val p = prefs(ctx)
        val saved = p.getStringSet("enabled_ids", null)
        if (saved != null) {
            // منبع‌های پیش‌فرض‌روشنی که در نسخه‌های تازه‌تر اضافه شده‌اند، یک بار برای کاربران قدیمی هم روشن می‌شوند
            val ver = p.getInt("preset_ver", 1)
            if (ver < SatPresets.VERSION) {
                val merged = saved.toMutableSet()
                SatPresets.all.filter { it.defaultOn && it.addedIn > ver }.forEach { merged.add(it.id) }
                p.edit().putStringSet("enabled_ids", HashSet(merged)).putInt("preset_ver", SatPresets.VERSION).apply()
                return merged
            }
            return saved.toSet()
        }
        return SatPresets.all.filter { it.defaultOn }.map { it.id }.toSet()
    }

    fun setEnabledIds(ctx: Context, ids: Set<String>) {
        prefs(ctx).edit().putStringSet("enabled_ids", HashSet(ids)).putInt("preset_ver", SatPresets.VERSION).apply()
    }

    // ------------------------------------------------------------------ اشتراک‌ها

    fun accounts(ctx: Context): List<SatAccount> {
        val raw = try { secure(ctx)?.getString("accounts", null) } catch (_: Exception) { null }
            ?: prefs(ctx).getString("accounts_nopass", null)
            ?: return emptyList()
        return try {
            val a = JSONArray(raw)
            (0 until a.length()).map { SatAccount.fromJson(a.getJSONObject(it)) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun accountById(ctx: Context, id: String): SatAccount? = accounts(ctx).firstOrNull { it.id == id }

    private fun writeAccounts(ctx: Context, list: List<SatAccount>): Boolean {
        val sec = secure(ctx)
        return if (sec != null) {
            val a = JSONArray(); list.forEach { a.put(it.toJson()) }
            sec.edit().putString("accounts", a.toString()).apply()
            prefs(ctx).edit().remove("accounts_nopass").apply()
            true
        } else {
            // بدون ذخیرهٔ امن، رمز هرگز نوشته نمی‌شود
            val a = JSONArray(); list.forEach { a.put(it.copy(pass = "").toJson()) }
            prefs(ctx).edit().putString("accounts_nopass", a.toString()).apply()
            false
        }
    }

    /** اشتراک را ذخیره/به‌روز می‌کند و فعالش می‌کند. false = رمز ذخیره نشد (ذخیرهٔ امن در دسترس نیست). */
    fun saveAccount(ctx: Context, acc: SatAccount): Boolean {
        val list = accounts(ctx).filter { it.id != acc.id } + acc
        val ok = writeAccounts(ctx, list)
        setEnabledIds(ctx, enabledIds(ctx) + acc.id)
        return ok
    }

    fun deleteAccount(ctx: Context, id: String) {
        writeAccounts(ctx, accounts(ctx).filter { it.id != id })
        setEnabledIds(ctx, enabledIds(ctx) - id)
    }

    // ------------------------------------------------------------------ رمز اختصاصی کانال

    /** نام کاربری و رمز یک کانال خاص (احراز هویت ساده HTTP)؛ null اگر تنظیم نشده. */
    fun channelCred(ctx: Context, key: String): Pair<String, String>? {
        val v = try { secure(ctx)?.getString("cred_$key", null) } catch (_: Exception) { null } ?: return null
        val i = v.indexOf('\n')
        if (i < 0) return null
        return v.substring(0, i) to v.substring(i + 1)
    }

    /** false = ذخیرهٔ امن در دسترس نیست و چیزی ذخیره نشد. */
    fun setChannelCred(ctx: Context, key: String, user: String, pass: String): Boolean {
        val sec = secure(ctx) ?: return false
        val e = sec.edit()
        if (user.isBlank() && pass.isBlank()) e.remove("cred_$key") else e.putString("cred_$key", user.trim() + "\n" + pass)
        e.apply()
        return true
    }

    // ------------------------------------------------------------------ علاقه‌مندی و اخیر

    fun favorites(ctx: Context): Set<String> = prefs(ctx).getStringSet("favorites", emptySet())!!.toSet()

    /** true = حالا در علاقه‌مندی‌هاست. */
    fun toggleFavorite(ctx: Context, key: String): Boolean {
        val s = HashSet(favorites(ctx))
        val now = if (s.contains(key)) { s.remove(key); false } else { s.add(key); true }
        prefs(ctx).edit().putStringSet("favorites", s).apply()
        return now
    }

    fun recents(ctx: Context): List<String> =
        prefs(ctx).getString("recents", "")!!.split('\n').filter { it.isNotBlank() }

    /** از «آخرین دیده‌شده» هر کلیدی را که [drop] برایش true بدهد برمی‌دارد. */
    fun dropRecents(ctx: Context, drop: (String) -> Boolean) {
        val l = recents(ctx).filterNot(drop)
        prefs(ctx).edit().putString("recents", l.joinToString("\n")).apply()
    }

    fun addRecent(ctx: Context, key: String) {
        val l = ArrayList(recents(ctx)); l.remove(key); l.add(0, key)
        prefs(ctx).edit().putString("recents", l.take(30).joinToString("\n")).apply()
    }

    // ------------------------------------------------------------------ تنظیمات پخش

    /** سقف کیفیت تصویر؛ ۰ = خودکار، -۱ = صرفه‌جویی در داده */
    fun maxHeight(ctx: Context): Int = prefs(ctx).getInt("max_height", 0)
    fun setMaxHeight(ctx: Context, h: Int) { prefs(ctx).edit().putInt("max_height", h).apply() }

    /** زمان آخرین به‌روزرسانی موفق فهرست‌ها از اینترنت (میلی‌ثانیه)؛ ۰ = هرگز */
    fun lastUpdate(ctx: Context): Long = prefs(ctx).getLong("last_update", 0L)
    fun setLastUpdate(ctx: Context, ms: Long) { prefs(ctx).edit().putLong("last_update", ms).apply() }

    fun noticeAccepted(ctx: Context): Boolean = prefs(ctx).getBoolean("notice_v1", false)
    fun setNoticeAccepted(ctx: Context) { prefs(ctx).edit().putBoolean("notice_v1", true).apply() }

    /** آخرین لینک سالم هر کانال (شمارهٔ لینک در فهرست کیفیت‌ها) */
    fun lastVariant(ctx: Context, key: String): Int = prefs(ctx).getInt("variant_$key", 0)
    fun setLastVariant(ctx: Context, key: String, idx: Int) { prefs(ctx).edit().putInt("variant_$key", idx).apply() }
}
