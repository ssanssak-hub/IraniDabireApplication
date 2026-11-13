package com.example.persianfontkeyboard.library.presentation

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.library.reader.PdfReaderActivity
import dagger.hilt.android.AndroidEntryPoint

/**
 * صفحهٔ کتابخانهٔ PDF (Compose). از «فرهنگ واژگان» و «جدول آموزشی دبیره‌ها» باز می‌شود.
 * رنگ‌ها از همان تم انتخابی اپلیکیشن گرفته می‌شوند.
 */
@AndroidEntryPoint
class LibraryActivity : ComponentActivity() {

    // زبان و جهت انتخاب‌شدهٔ برنامه (فارسی/English) برای این صفحه هم اعمال شود
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.example.persianfontkeyboard.AppLang.wrap(newBase))
    }

    private val viewModel: LibraryViewModel by viewModels()

    // انتخاب PDF با Storage Access Framework؛ بعد از انتخاب، فایل داخل حافظهٔ خصوصی کپی می‌شود
    private val pickPdf =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.importFromUri(uri.toString())
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)

        val startTab = intent.getIntExtra(EXTRA_START_TAB, TAB_MY_FILES)
        setContent {
            LibraryTheme(this) {
                LibraryScreen(
                    vm = viewModel,
                    startTab = startTab,
                    onBack = { finish() },
                    onOpen = { id ->
                        startActivity(
                            Intent(this, PdfReaderActivity::class.java)
                                .putExtra(PdfReaderActivity.EXTRA_PDF_ID, id)
                        )
                    },
                    onPickPdf = { pickPdf.launch(arrayOf("application/pdf")) }
                )
            }
        }
    }

    companion object {
        const val EXTRA_START_TAB = "library_start_tab"

        fun intent(context: Context, startTab: Int = TAB_MY_FILES): Intent =
            Intent(context, LibraryActivity::class.java).putExtra(EXTRA_START_TAB, startTab)
    }
}

/** تم Material3 ساخته‌شده از رنگ‌های تم فعلی برنامه + جهت راست‌به‌چپ. */
@Composable
fun LibraryTheme(context: Context, content: @Composable () -> Unit) {
    val scheme = remember { buildColorScheme(context) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

private fun buildColorScheme(ctx: Context): ColorScheme {
    fun c(attr: Int) = Color(ThemeManager.themeColor(ctx, attr))
    val base = if (ThemeManager.isDark(ctx)) darkColorScheme() else lightColorScheme()
    val background = c(R.attr.appBackground)
    val surface = c(R.attr.appSurface)
    val text = c(R.attr.appText)
    val secondary = c(R.attr.appSecondaryText)
    val toolbar = c(R.attr.appToolbar)
    val toolbarText = c(R.attr.appToolbarText)
    val accent = c(R.attr.appAccent)
    val onAccent = c(R.attr.appOnAccent)
    return base.copy(
        background = background,
        onBackground = text,
        surface = background,
        onSurface = text,
        surfaceVariant = surface,
        onSurfaceVariant = secondary,
        surfaceContainerHighest = surface,
        surfaceContainerHigh = surface,
        surfaceContainer = surface,
        surfaceContainerLow = surface,
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = toolbar,
        onPrimaryContainer = toolbarText
    )
}
