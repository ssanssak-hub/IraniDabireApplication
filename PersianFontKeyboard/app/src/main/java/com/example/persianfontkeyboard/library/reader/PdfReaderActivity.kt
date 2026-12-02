package com.example.persianfontkeyboard.library.reader

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import androidx.core.util.Consumer
import androidx.lifecycle.Lifecycle
import androidx.core.app.PictureInPictureModeChangedInfo
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.library.presentation.LibraryTheme
import dagger.hilt.android.AndroidEntryPoint
import com.example.persianfontkeyboard.AppLang

/**
 * صفحهٔ خواننده: PdfRenderer + VerticalPager + هایلایت مجازی + ذخیرهٔ خودکار آخرین صفحه.
 *
 * پنجرهٔ کوچک (مینیمایز): با آیکن بالای صفحه، PDF به یک پنجرهٔ شناور سیستم (Picture-in-Picture) تبدیل می‌شود.
 *  - مجوز اضافه لازم نیست و روی همهٔ صفحه‌ها و برنامه‌ها می‌ماند.
 *  - کاربر آن را با انگشت جابه‌جا می‌کند و با دو انگشت/گوشه‌ها اندازه‌اش را عوض می‌کند (پویا).
 *  - دکمه‌های «صفحهٔ قبل»، «صفحهٔ بعد» و «بستن» روی خود پنجره هستند؛ ضربدر سیستم هم آن را می‌بندد.
 *    (روی دستگاه‌هایی که بیش از ۳ دکمه را می‌پذیرند، «بزرگ‌نمایی/کوچک‌نمایی» هم اضافه می‌شود.)
 *  - زوم و جای صفحه که در صفحهٔ کامل تنظیم شده، در پنجرهٔ کوچک هم دیده می‌شود.
 *  - لمس خود پنجره آن را دوباره به صفحهٔ کامل برمی‌گرداند.
 */
@AndroidEntryPoint
class PdfReaderActivity : ComponentActivity() {

    // زبان و جهت انتخاب‌شدهٔ برنامه (فارسی/English) برای این صفحه هم اعمال شود
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.example.persianfontkeyboard.AppLang.wrap(newBase))
    }

    private val viewModel: ReaderViewModel by viewModels()

    private var actionReceiver: BroadcastReceiver? = null

    private val pipListener = Consumer<PictureInPictureModeChangedInfo> { info ->
        viewModel.setMini(info.isInPictureInPictureMode)
        if (info.isInPictureInPictureMode) registerActionReceiver() else unregisterActionReceiver()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        // هنگام مطالعه صفحه خاموش نشود
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        addOnPictureInPictureModeChangedListener(pipListener)

        // لبه‌تا‌لبه: صفحه بدون پرش وقتی نوار وضعیت/ناوبری مخفی یا ظاهر می‌شود
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        // نوارهای سیستم (وضعیت و ناوبری) وقتی نوار ابزار مخفی است یا «تمام‌صفحه» روشن است پنهان می‌شوند
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(viewModel.barsVisible, viewModel.fullScreen, viewModel.mini) { bars, full, mini ->
                    !mini && (full || !bars)
                }.collect { hide -> applySystemBars(hide) }
            }
        }
        setContent {
            LibraryTheme(this) {
                ReaderScreen(
                    vm = viewModel,
                    onBack = { finish() },
                    onMinimize = { enterMiniWindow() }
                )
            }
        }
    }

    private fun applySystemBars(hide: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (hide) {
            // کشیدن از لبه، نوارها را موقت نشان می‌دهد و خودشان دوباره پنهان می‌شوند
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    /** PDF را به پنجرهٔ شناور و قابل جابه‌جایی کوچک می‌کند. */
    private fun enterMiniWindow() {
        val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        if (!supported) {
            Toast.makeText(this, AppLang.t("این دستگاه پنجرهٔ شناور را پشتیبانی نمی‌کند", "This device doesn't support the floating window"), Toast.LENGTH_LONG).show()
            return
        }
        viewModel.saveNow()
        try {
            viewModel.setMini(true)
            if (!enterPictureInPictureMode(buildPipParams())) viewModel.setMini(false)
        } catch (e: Exception) {
            viewModel.setMini(false)
            Toast.makeText(
                this,
                AppLang.t("پنجرهٔ شناور فعال نیست؛ در تنظیمات گوشی برای این برنامه «تصویر در تصویر» را روشن کنید", "The floating window isn't active; in the phone settings turn on “Picture-in-picture” for this app"),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun buildPipParams(): PictureInPictureParams {
        // نسبت پنجره از شکل صفحهٔ فعلی PDF؛ سیستم فقط نسبت‌های بین ۱:۲٫۳۹ و ۲٫۳۹:۱ را می‌پذیرد
        val aspect = viewModel.currentAspect.coerceIn(0.43f, 2.38f)
        val rational = Rational((aspect * 1000).toInt().coerceAtLeast(1), 1000)
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(rational)
            .setActions(buildActions())
        // PDF محتوای ثابت است، نه ویدیو؛ تغییر اندازهٔ بدون پرش/محو شدن، موقع کوچک و بزرگ کردن پنجره
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) builder.setSeamlessResizeEnabled(true)
        return builder.build()
    }

    private fun buildActions(): List<RemoteAction> {
        fun action(cmd: Int, iconRes: Int, title: String): RemoteAction {
            val intent = Intent(ACTION_MINI).setPackage(packageName).putExtra(EXTRA_CMD, cmd)
            val pi = PendingIntent.getBroadcast(
                this, cmd, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            return RemoteAction(Icon.createWithResource(this, iconRes), title, title, pi)
        }
        val base = listOf(
            action(CMD_PREV, android.R.drawable.ic_media_previous, AppLang.t("صفحهٔ قبل", "Previous page")),
            action(CMD_NEXT, android.R.drawable.ic_media_next, AppLang.t("صفحهٔ بعد", "Next page")),
            action(CMD_CLOSE, android.R.drawable.ic_menu_close_clear_cancel, AppLang.t("بستن", "Close"))
        )
        // لمس‌کردن داخل پنجرهٔ شناور سیستم به برنامه نمی‌رسد؛ پس زوم از طریق دکمه‌های همین پنجره است.
        // فقط روی دستگاه‌هایی که سیستم بیش از ۳ دکمه را می‌پذیرد اضافه می‌شود.
        return if (maxNumPictureInPictureActions >= 5) {
            listOf(
                action(CMD_ZOOM_OUT, com.example.persianfontkeyboard.R.drawable.ic_pdf_zoom_out, AppLang.t("کوچک‌نمایی", "Zoom out")),
                base[0],
                base[1],
                action(CMD_ZOOM_IN, com.example.persianfontkeyboard.R.drawable.ic_pdf_zoom_in, AppLang.t("بزرگ‌نمایی", "Zoom in")),
                base[2]
            )
        } else base
    }

    private fun registerActionReceiver() {
        if (actionReceiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.getIntExtra(EXTRA_CMD, 0)) {
                    CMD_PREV -> viewModel.requestPageDelta(-1)
                    CMD_NEXT -> viewModel.requestPageDelta(+1)
                    CMD_CLOSE -> closeMiniWindow()
                    CMD_ZOOM_IN -> viewModel.zoomStep(+1)
                    CMD_ZOOM_OUT -> viewModel.zoomStep(-1)
                }
            }
        }
        actionReceiver = r
        ContextCompat.registerReceiver(
            this, r, IntentFilter(ACTION_MINI), ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun unregisterActionReceiver() {
        actionReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        actionReceiver = null
    }

    /** پنجرهٔ کوچک را کامل می‌بندد (برنامه و صفحهٔ خواننده هم بسته می‌شوند). */
    private fun closeMiniWindow() {
        viewModel.saveNow()
        finishAndRemoveTask()
    }

    // وقتی کاربر پنجرهٔ شناور را با ضربدر می‌بندد، صفحه به حالت CREATED می‌رود و باید کامل بسته شود
    override fun onStop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode &&
            !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        ) {
            closeMiniWindow()
        }
        super.onStop()
    }

    // هر بار که کاربر کتاب را می‌بندد یا به پس‌زمینه می‌رود، صفحهٔ فعلی ذخیره می‌شود
    override fun onPause() {
        viewModel.saveNow()
        super.onPause()
    }

    override fun onDestroy() {
        removeOnPictureInPictureModeChangedListener(pipListener)
        unregisterActionReceiver()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PDF_ID = "pdf_id"

        /** شمارهٔ صفحه از ۰ برای باز شدن مستقیم (مثلاً از «منبع واژه»)؛ اگر نباشد آخرین صفحهٔ خوانده‌شده. */
        const val EXTRA_START_PAGE = "start_page"

        private const val ACTION_MINI = "com.example.persianfontkeyboard.PDF_MINI_ACTION"
        private const val EXTRA_CMD = "cmd"
        private const val CMD_PREV = 1
        private const val CMD_NEXT = 2
        private const val CMD_CLOSE = 3
        private const val CMD_ZOOM_IN = 4
        private const val CMD_ZOOM_OUT = 5
    }
}
