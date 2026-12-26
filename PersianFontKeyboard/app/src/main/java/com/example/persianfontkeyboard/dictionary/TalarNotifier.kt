package com.example.persianfontkeyboard.dictionary

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * اعلان پیام‌های دو تالار عمومی، به سبک تلگرام:
 *  • یک اعلانِ گفتگو برای هر تالار (MessagingStyle) با آواتار و نام فرستنده؛ پیام‌های تازه زیر هم جمع می‌شوند
 *    و شمارنده بالا می‌رود.
 *  • دکمه‌های اعلان: «پاسخ» (جواب مستقیم از داخل اعلان)، «بی‌صدا / صدادار» و «خوانده شد».
 *  • با باز شدن صفحهٔ تالار، اعلان آن تالار برداشته می‌شود.
 */
object TalarNotifier {

    const val CHANNEL_ONLINE = "talar_online_messages"
    const val CHANNEL_OFFLINE = "talar_offline_messages"
    const val CHANNEL_SERVICE = "talar_background"
    const val ID_SERVICE = 7303

    const val ACTION_REPLY = "com.example.persianfontkeyboard.talar.REPLY"
    const val ACTION_MUTE_TOGGLE = "com.example.persianfontkeyboard.talar.MUTE_TOGGLE"
    const val ACTION_READ = "com.example.persianfontkeyboard.talar.READ"
    const val EXTRA_HALL = "hall"
    const val KEY_REPLY_TEXT = "talar_reply_text"

    private const val MAX_LINES = 8
    private const val PERMISSION_REQUEST = 4713

    private class Line(
        val mine: Boolean,
        val senderKey: String,
        val name: String,
        val emoji: String,
        val colorIdx: Int,
        val text: String,
        val at: Long
    )

    private val lock = Any()
    private val lines = HashMap<TalarHall, ArrayList<Line>>()
    private val unread = HashMap<TalarHall, Int>()
    private val people = HashMap<String, Person>()

    private fun notifId(h: TalarHall) = if (h == TalarHall.ONLINE) 7301 else 7302
    private fun channel(h: TalarHall) = if (h == TalarHall.ONLINE) CHANNEL_ONLINE else CHANNEL_OFFLINE

    fun hallTitle(h: TalarHall): String =
        if (h == TalarHall.ONLINE) AppLang.t("تالار عمومی", "Public forum")
        else AppLang.t("تالار عمومی آفلاین", "Offline public hall")

    // ------------------------------------------------------------------ کانال‌ها و مجوز

    fun ensureChannels(c: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ONLINE, AppLang.t("پیام‌های تالار عمومی", "Public forum messages"),
                NotificationManager.IMPORTANCE_HIGH
            )
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_OFFLINE, AppLang.t("پیام‌های تالار عمومی آفلاین", "Offline hall messages"),
                NotificationManager.IMPORTANCE_HIGH
            )
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SERVICE, AppLang.t("اجرای تالارها در پس‌زمینه", "Halls running in the background"),
                NotificationManager.IMPORTANCE_MIN
            ).apply { setShowBadge(false) }
        )
    }

    /** اندروید ۱۳ به بعد: یک‌بار مجوز اعلان را می‌خواهد (اگر کاربر رد کند، دوباره مزاحم نمی‌شود). */
    fun askPermissionOnce(act: Activity) {
        if (Build.VERSION.SDK_INT < 33) return
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        if (TalarNotifyPrefs.askedPermission(act)) return
        TalarNotifyPrefs.setAskedPermission(act)
        ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.POST_NOTIFICATIONS), PERMISSION_REQUEST)
    }

    // ------------------------------------------------------------------ بی‌صدا / صدادار

    /** پنجرهٔ انتخاب «صدادار» یا «بی‌صدا» برای یک تالار. */
    fun showMuteDialog(act: Activity, hall: TalarHall, onChanged: (() -> Unit)? = null) {
        if (act.isFinishing) return
        val muted = TalarNotifyPrefs.isMuted(act, hall)
        val labels = arrayOf(
            AppLang.t("🔔 صدادار — برای هر پیام جدید اعلان بیاید", "🔔 Sound on — notify me about every new message"),
            AppLang.t("🔕 بی‌صدا — فقط وقتی کسی به پیام من جواب داد", "🔕 Muted — only when someone replies to my message")
        )
        AlertDialog.Builder(act)
            .setTitle(hallTitle(hall))
            .setSingleChoiceItems(labels, if (muted) 1 else 0) { dlg, i ->
                val nowMuted = i == 1
                TalarNotifyPrefs.setMuted(act, hall, nowMuted)
                dlg.dismiss()
                Toast.makeText(
                    act,
                    if (nowMuted) AppLang.t("🔕 بی‌صدا شد؛ فقط پاسخ‌ها اعلان می‌شوند.", "🔕 Muted; only replies will notify you.")
                    else AppLang.t("🔔 صدادار شد.", "🔔 Sound on."),
                    Toast.LENGTH_SHORT
                ).show()
                onChanged?.invoke()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ ساخت اعلان

    /** پیام دریافتیِ تازه. [senderKey] برای گروه‌بندی آواتار؛ [colorIdx] رنگ آواتار. */
    fun postIncoming(
        c: Context, hall: TalarHall, senderKey: String, name: String, emoji: String,
        colorIdx: Int, text: String, at: Long
    ) {
        val app = c.applicationContext
        val clean = TalarNotifyPolicy.preview(text, 300)
        if (clean.isEmpty()) return
        synchronized(lock) {
            val list = lines.getOrPut(hall) { ArrayList() }
            list.add(Line(false, senderKey, name, emoji, colorIdx, clean, if (at > 0L) at else System.currentTimeMillis()))
            while (list.size > MAX_LINES) list.removeAt(0)
            unread[hall] = (unread[hall] ?: 0) + 1
        }
        show(app, hall, quiet = false)
    }

    /** پاسخی که از داخل اعلان فرستاده شد (مثل تلگرام زیر پیام‌ها دیده می‌شود و شمارنده صفر می‌شود). */
    private fun postMine(c: Context, hall: TalarHall, text: String) {
        val clean = TalarNotifyPolicy.preview(text, 300)
        synchronized(lock) {
            val list = lines.getOrPut(hall) { ArrayList() }
            list.add(Line(true, "", "", "", 0, clean, System.currentTimeMillis()))
            while (list.size > MAX_LINES) list.removeAt(0)
            unread[hall] = 0
        }
        show(c.applicationContext, hall, quiet = true)
    }

    fun clear(c: Context, hall: TalarHall) {
        synchronized(lock) {
            lines.remove(hall)
            unread.remove(hall)
        }
        try {
            NotificationManagerCompat.from(c.applicationContext).cancel(notifId(hall))
        } catch (_: Exception) {
        }
    }

    private fun avatar(name: String, emoji: String, colorIdx: Int): Bitmap {
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = AvatarFactory.color(colorIdx)
        cv.drawCircle(size / 2f, size / 2f, size / 2f, p)
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.textSize = size * 0.5f
        p.typeface = Typeface.DEFAULT_BOLD
        val trimmed = name.trim()
        val letter = if (trimmed.isEmpty()) "؟" else String(Character.toChars(trimmed.codePointAt(0)))
        val txt = emoji.ifBlank { letter }
        val y = size / 2f - (p.descent() + p.ascent()) / 2f
        cv.drawText(txt, size / 2f, y, p)
        return bmp
    }

    private fun person(l: Line): Person {
        val key = l.senderKey.ifEmpty { l.name }
        synchronized(lock) {
            people[key]?.let { return it }
        }
        val built = Person.Builder()
            .setName(l.name.ifBlank { "—" })
            .setKey(key)
            .setIcon(IconCompat.createWithBitmap(avatar(l.name, l.emoji, l.colorIdx)))
            .build()
        synchronized(lock) {
            if (people.size > 60) people.clear()
            people[key] = built
        }
        return built
    }

    private fun openIntent(c: Context, hall: TalarHall): Intent =
        Intent(c, if (hall == TalarHall.ONLINE) TalarActivity::class.java else OfflineTalarActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    private fun receiverIntent(c: Context, hall: TalarHall, action: String): Intent =
        Intent(c, TalarNotificationReceiver::class.java).setAction(action).putExtra(EXTRA_HALL, hall.key)

    private fun show(c: Context, hall: TalarHall, quiet: Boolean) {
        val nm = NotificationManagerCompat.from(c)
        if (!nm.areNotificationsEnabled()) return
        ensureChannels(c)

        val snapshot: List<Line>
        val count: Int
        synchronized(lock) {
            snapshot = ArrayList(lines[hall] ?: return)
            count = unread[hall] ?: 0
        }
        if (snapshot.isEmpty()) return

        val me = Person.Builder().setName(AppLang.t("شما", "You")).build()
        val style = NotificationCompat.MessagingStyle(me)
            .setConversationTitle(hallTitle(hall))
            .setGroupConversation(true)
        val noPerson: Person? = null
        for (l in snapshot) {
            if (l.mine) style.addMessage(NotificationCompat.MessagingStyle.Message(l.text, l.at, noPerson))
            else style.addMessage(NotificationCompat.MessagingStyle.Message(l.text, l.at, person(l)))
        }

        val base = notifId(hall) * 10
        val immutable = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(c, base, openIntent(c, hall), immutable)
        val mutable = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val replyPi = PendingIntent.getBroadcast(c, base + 1, receiverIntent(c, hall, ACTION_REPLY), mutable)
        val mutePi = PendingIntent.getBroadcast(c, base + 2, receiverIntent(c, hall, ACTION_MUTE_TOGGLE), immutable)
        val readPi = PendingIntent.getBroadcast(c, base + 3, receiverIntent(c, hall, ACTION_READ), immutable)

        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send, AppLang.t("پاسخ", "Reply"), replyPi
        )
            .addRemoteInput(RemoteInput.Builder(KEY_REPLY_TEXT).setLabel(AppLang.t("پاسخ…", "Reply…")).build())
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .setAllowGeneratedReplies(true)
            .build()
        val muted = TalarNotifyPrefs.isMuted(c, hall)
        val muteAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_lock_silent_mode,
            if (muted) AppLang.t("🔔 صدادار", "🔔 Unmute") else AppLang.t("🔕 بی‌صدا", "🔕 Mute"),
            mutePi
        ).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MUTE).setShowsUserInterface(false).build()
        val readAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_agenda, AppLang.t("✓ خوانده شد", "✓ Mark as read"), readPi
        ).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).setShowsUserInterface(false).build()

        val last = snapshot.last()
        val n = NotificationCompat.Builder(c, channel(hall))
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(hallTitle(hall))
            .setContentText(if (last.mine) last.text else last.name + ": " + last.text)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setShowWhen(true)
            .setWhen(last.at)
            .setOnlyAlertOnce(quiet)
            .setContentIntent(open)
            .setDeleteIntent(readPi)
            .addAction(replyAction)
            .addAction(muteAction)
            .addAction(readAction)
        if (count > 0) n.setNumber(count)
        try {
            nm.notify(notifId(hall), n.build())
        } catch (_: SecurityException) {
        }
    }

    /** بعد از عوض شدن بی‌صدا/صدادار، متن دکمه‌ی اعلان باز هم درست باشد. */
    fun refresh(c: Context, hall: TalarHall) = show(c.applicationContext, hall, quiet = true)

    /** ارسال متن بدون باز بودن صفحه (پیام زمان‌بندی‌شده)؛ false یعنی تالار آماده نبود. */
    suspend fun trySend(c: Context, hall: TalarHall, text: String): Boolean = when (hall) {
        TalarHall.ONLINE -> withTimeoutOrNull(8_000L) {
            runCatching { ChatRepository.send(text, null, false) }.isSuccess
        } ?: false
        TalarHall.OFFLINE -> kotlinx.coroutines.withContext(Dispatchers.Main) {
            OfflineTalarEngine.send(text) == OfflineTalarEngine.SendResult.OK
        }
        // پایان مهلت = نوشته در صف محلی Firestore است و خودش همگام می‌شود؛ دوباره فرستادن پیام تکراری می‌سازد
        TalarHall.SAVED -> withTimeoutOrNull(8_000L) {
            runCatching { SavedMessagesRepository.addNote(text) }.isSuccess
        } ?: true
    }

    /** پاسخ مستقیم از داخل اعلان. */
    suspend fun sendReply(c: Context, hall: TalarHall, text: String) {
        val app = c.applicationContext
        val ok = when (hall) {
            TalarHall.ONLINE -> withTimeoutOrNull(8_000L) {
                runCatching { ChatRepository.send(text, null, false) }.isSuccess
            } ?: false
            TalarHall.OFFLINE -> kotlinx.coroutines.withContext(Dispatchers.Main) {
                OfflineTalarEngine.send(text) == OfflineTalarEngine.SendResult.OK
            }
            TalarHall.SAVED -> trySend(c, hall, text)
        }
        if (ok) postMine(app, hall, text) else refresh(app, hall)
    }
}

/** دکمه‌های اعلان تالار: پاسخ، بی‌صدا/صدادار، خوانده شد. */
class TalarNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val hall = TalarHall.fromKey(intent.getStringExtra(TalarNotifier.EXTRA_HALL)) ?: return
        val app = context.applicationContext
        when (intent.action) {
            TalarNotifier.ACTION_READ -> TalarNotifier.clear(app, hall)
            TalarNotifier.ACTION_MUTE_TOGGLE -> {
                TalarNotifyPrefs.setMuted(app, hall, !TalarNotifyPrefs.isMuted(app, hall))
                TalarNotifier.refresh(app, hall)
            }
            TalarNotifier.ACTION_REPLY -> {
                val text = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(TalarNotifier.KEY_REPLY_TEXT)?.toString()?.trim().orEmpty()
                if (text.isEmpty()) return
                val pending = goAsync()
                CoroutineScope(Dispatchers.Default).launch {
                    try {
                        TalarNotifier.sendReply(app, hall, text)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}
