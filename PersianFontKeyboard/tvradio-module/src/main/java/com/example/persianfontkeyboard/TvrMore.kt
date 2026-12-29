package com.example.persianfontkeyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.security.PinStore
import com.example.persianfontkeyboard.security.SecurityActivity
import org.json.JSONObject
import java.util.Calendar

/** پوشه، یادداشت، کانال پنهان، حالت کودک، گزارش مصرف و امتیاز منبع‌ها. */
object TvrMore {
    private fun p(c: Context) = c.applicationContext.getSharedPreferences("tvr_more", Context.MODE_PRIVATE)
    private fun t(fa: String, en: String) = AppLang.t(fa, en)
    private fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_LONG).show()

    /** پوشه‌ای که الان نمایش داده می‌شود؛ null = همه */
    var folder: String? = null

    fun kids(c: Context) = p(c).getBoolean("kids", false)
    private fun limitMin(c: Context) = p(c).getInt("limit", 0)
    private fun hidden(c: Context): Set<String> = p(c).getStringSet("hidden", emptySet())!!.toSet()
    private fun folderOf(c: Context, key: String) = p(c).getString("f:$key", "").orEmpty()

    fun filter(c: Context, list: List<StreamItem>): List<StreamItem> {
        val h = hidden(c)
        val k = kids(c)
        val f = folder
        return list.filter {
            it.key !in h && (!k || it.info.category == StreamCategory.KIDS) && (f == null || folderOf(c, it.key) == f)
        }
    }

    private fun message(act: AppCompatActivity, title: String, body: String) {
        AlertDialog.Builder(act).setTitle(title).setMessage(body).setPositiveButton(t("بستن", "Close"), null).showStyled()
    }

    private fun ask(act: AppCompatActivity, title: String, initial: String, number: Boolean, ok: (String) -> Unit) {
        val e = EditText(act)
        e.setText(initial)
        if (number) e.inputType = InputType.TYPE_CLASS_NUMBER
        AlertDialog.Builder(act).setTitle(title).setView(e)
            .setPositiveButton(t("ذخیره", "Save")) { _, _ -> ok(e.text.toString().trim()) }
            .setNegativeButton(t("انصراف", "Cancel"), null)
            .showStyled()
    }

    fun setFolder(act: AppCompatActivity, item: StreamItem, done: () -> Unit) {
        ask(act, t("نام پوشه (خالی = حذف از پوشه)", "Folder name (empty = remove)"), folderOf(act, item.key), false) {
            if (it.isEmpty()) p(act).edit().remove("f:" + item.key).apply()
            else p(act).edit().putString("f:" + item.key, it).apply()
            done()
        }
    }

    fun note(act: AppCompatActivity, item: StreamItem) {
        ask(act, t("📝 یادداشت کانال", "📝 Channel note"), p(act).getString("n:" + item.key, "").orEmpty(), false) {
            p(act).edit().putString("n:" + item.key, it).apply()
        }
    }

    fun hide(act: AppCompatActivity, item: StreamItem, done: () -> Unit) {
        p(act).edit().putStringSet("hidden", HashSet(hidden(act) + item.key)).apply()
        toast(act, t("پنهان شد؛ از «ابزارهای تازه» برمی‌گردد", "Hidden; restore it from “More tools”"))
        done()
    }

    private fun chooseFolder(act: AppCompatActivity, done: () -> Unit) {
        val names = p(act).all.entries.filter { it.key.startsWith("f:") }.map { it.value.toString() }.distinct().sorted()
        val labels = listOf(t("همهٔ کانال‌ها", "All channels")) + names
        AlertDialog.Builder(act).setTitle(t("📂 پوشه‌ها", "📂 Folders"))
            .setItems(labels.toTypedArray()) { _, i ->
                folder = if (i == 0) null else labels[i]
                done()
            }.showStyled()
    }

    // ---------------- حالت کودک

    private fun hasAppPin(c: Context) = PinStore.hasPin(c)

    private fun enableKids(act: AppCompatActivity, pin: String, done: () -> Unit) {
        ask(act, t("سقف تماشای روزانه به دقیقه (۰ = بدون سقف)", "Daily limit in minutes (0 = none)"), "0", true) { m ->
            p(act).edit().putBoolean("kids", true).putString("pin", pin).putInt("limit", m.toIntOrNull() ?: 0).apply()
            folder = null
            done()
        }
    }

    /** اگر رمز برنامه ساخته شده باشد همان رمز خروج است؛ وگرنه رمز جداگانه گرفته می‌شود. */
    private fun startKids(act: AppCompatActivity, done: () -> Unit) {
        if (hasAppPin(act)) {
            toast(act, t("خروج با رمز برنامه انجام می‌شود", "Exit uses the app PIN"))
            enableKids(act, "", done)
        } else ask(act, t("رمز خروج (دست‌کم ۴ رقم)", "Exit code (4+ digits)"), "", true) { pin ->
            if (pin.length < 4) toast(act, t("رمز کوتاه است", "Code is too short"))
            else enableKids(act, pin, done)
        }
    }

    fun exitKids(act: AppCompatActivity, done: () -> Unit) {
        val own = p(act).getString("pin", "").orEmpty()
        val leave = {
            p(act).edit().putBoolean("kids", false).apply()
            done()
        }
        // رمز برنامه برداشته شده و رمز جداگانه‌ای هم نیست
        if (!hasAppPin(act) && own.isEmpty()) {
            leave()
            return
        }
        ask(act, t("رمز خروج از حالت کودک", "Kids mode exit code"), "", true) { typed ->
            if (own.isNotEmpty() && typed == own) leave()
            else if (hasAppPin(act)) {
                when (PinStore.verify(act, typed)) {
                    is PinStore.Result.Ok -> leave()
                    is PinStore.Result.LockedOut -> toast(act, t("چند بار اشتباه شد؛ کمی بعد امتحان کنید", "Too many tries; wait a while"))
                    else -> toast(act, t("رمز نادرست است", "Wrong code"))
                }
            } else toast(act, t("رمز نادرست است", "Wrong code"))
        }
    }

    // ---------------- زمان تماشا و مصرف

    private var startMs = 0L
    private var startBytes = 0L
    private var limiter: Runnable? = null
    private val main = Handler(Looper.getMainLooper())

    private fun day(back: Int): String {
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_YEAR, -back)
        return "" + c.get(Calendar.YEAR) + "/" + (c.get(Calendar.MONTH) + 1) + "/" + c.get(Calendar.DAY_OF_MONTH)
    }

    private fun bytes() = TrafficStats.getUidRxBytes(android.os.Process.myUid())

    fun playerStarted(act: AppCompatActivity) {
        startMs = System.currentTimeMillis()
        startBytes = bytes()
        if (!kids(act) || limitMin(act) <= 0) return
        val left = limitMin(act) * 60L - p(act).getLong("sec:" + day(0), 0L)
        val r = Runnable {
            toast(act, t("زمان تماشای امروز تمام شد", "Today's viewing time is over"))
            act.finish()
        }
        limiter = r
        main.postDelayed(r, if (left > 0) left * 1000 else 0)
    }

    fun playerStopped(c: Context) {
        limiter?.let { main.removeCallbacks(it) }
        limiter = null
        if (startMs == 0L) return
        val sec = (System.currentTimeMillis() - startMs) / 1000
        val used = bytes() - startBytes
        startMs = 0L
        val d = day(0)
        val s = p(c)
        s.edit().putLong("sec:$d", s.getLong("sec:$d", 0L) + sec)
            .putLong("rx:$d", s.getLong("rx:$d", 0L) + if (used > 0) used else 0L).apply()
    }

    private fun report(act: AppCompatActivity) {
        val lines = (0..6).map { back ->
            val d = day(back)
            val min = p(act).getLong("sec:$d", 0L) / 60
            val mb = p(act).getLong("rx:$d", 0L) / (1024 * 1024)
            d + "   " + t("$min دقیقه، حدود $mb مگابایت", "$min min, about $mb MB")
        }
        message(act, t("📊 مصرف ۷ روز", "📊 Last 7 days"), lines.joinToString("\n"))
    }

    // ---------------- امتیاز منبع‌ها (از نتیجهٔ «بررسی سلامت»)

    private fun scores(act: AppCompatActivity, all: List<StreamItem>) {
        val ok = HashMap<String, Int>()
        val total = HashMap<String, Int>()
        for (item in all) for (v in item.variants) {
            val s = TvrHealth.status(act, v.url)
            if (s != TvrHealth.OK && s != TvrHealth.DEAD) continue
            total[v.sourceId] = (total[v.sourceId] ?: 0) + 1
            if (s == TvrHealth.OK) ok[v.sourceId] = (ok[v.sourceId] ?: 0) + 1
        }
        val repos = TvrCustomRepos.all(act)
        val lines = total.keys.sortedByDescending { (ok[it] ?: 0) * 100 / total.getValue(it) }.map { id ->
            val name = TvrPresets.byId(id)?.title(AppLang.isEnglish) ?: repos.firstOrNull { it.id == id }?.title ?: id
            val good = ok[id] ?: 0
            "" + (good * 100 / total.getValue(id)) + "% (" + good + "/" + total.getValue(id) + ")  " + name
        }
        message(
            act, t("⭐ امتیاز منبع‌ها", "⭐ Source scores"),
            if (lines.isEmpty()) t("اول «بررسی سلامت لینک‌ها» را اجرا کنید", "Run “Check link health” first") else lines.joinToString("\n")
        )
    }

    // ---------------- اشتراک و پشتیبان

    private fun shareFavorites(act: AppCompatActivity, all: List<StreamItem>) {
        val favs = TvrStore.favorites(act)
        val list = filter(act, all).filter { it.key in favs && !TvrParental.isLocked(act, it) }
        if (list.isEmpty()) {
            toast(act, t("کانالی برای اشتراک نیست", "Nothing to share"))
            return
        }
        val text = list.joinToString("\n\n") { it.name + "\n" + it.best.url.substringBefore('?') }
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        act.startActivity(Intent.createChooser(i, t("اشتراک", "Share")))
    }

    private fun backup(act: AppCompatActivity) {
        val o = JSONObject()
        for ((k, v) in p(act).all) if (k.startsWith("f:") || k.startsWith("n:")) o.put(k, v.toString())
        for (k in hidden(act)) o.put("h:$k", "1")
        val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("tvr", o.toString()))
        toast(act, t("کپی شد", "Copied"))
    }

    private fun restore(act: AppCompatActivity, done: () -> Unit) {
        val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        try {
            val o = JSONObject(text)
            val e = p(act).edit()
            val h = HashSet(hidden(act))
            var n = 0
            for (k in o.keys()) {
                if (k.startsWith("f:") || k.startsWith("n:")) { e.putString(k, o.getString(k)); n++ }
                else if (k.startsWith("h:")) { h.add(k.substring(2)); n++ }
            }
            e.putStringSet("hidden", h).apply()
            toast(act, t("$n مورد بازیابی شد", "$n entries restored"))
            done()
        } catch (_: Exception) {
            toast(act, t("اول متن پشتیبان را کپی کنید", "Copy the backup text first"))
        }
    }

    fun menu(act: AppCompatActivity, all: List<StreamItem>, done: () -> Unit) {
        val labels = arrayOf(
            t("📂 دیدن پوشه‌ها", "📂 Folders"),
            t("🧸 حالت کودک", "🧸 Kids mode"),
            t("📊 گزارش مصرف", "📊 Usage report"),
            t("⭐ امتیاز منبع‌ها", "⭐ Source scores"),
            t("👁 برگرداندن کانال‌های پنهان", "👁 Unhide all channels"),
            t("📤 اشتراک متنی علاقه‌مندی‌ها", "📤 Share favorites as text"),
            t("💾 پشتیبان پوشه، یادداشت و پنهان‌ها", "💾 Back up folders, notes, hidden"),
            t("♻ بازیابی آن‌ها", "♻ Restore them"),
            t("🛡 امنیت و پاسداری (قفل برنامه)", "🛡 Security (app lock)"),
            if (TvrParental.biometricOn(act)) t("👆 اثر انگشت برای قفل والدین: روشن", "👆 Fingerprint for parental lock: on")
            else t("👆 اثر انگشت برای قفل والدین: خاموش", "👆 Fingerprint for parental lock: off")
        )
        AlertDialog.Builder(act).setItems(labels) { _, i ->
            when (i) {
                0 -> chooseFolder(act, done)
                1 -> startKids(act, done)
                2 -> report(act)
                3 -> scores(act, all)
                4 -> { p(act).edit().remove("hidden").apply(); done() }
                5 -> shareFavorites(act, all)
                6 -> backup(act)
                7 -> restore(act, done)
                8 -> act.startActivity(Intent(act, SecurityActivity::class.java))
                9 -> TvrParental.toggleBiometric(act)
            }
        }.showStyled()
    }
}
