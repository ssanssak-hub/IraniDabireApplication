package com.example.persianfontkeyboard.library.reader

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.library.presentation.LibraryTheme
import dagger.hilt.android.AndroidEntryPoint

/** صفحهٔ خواننده: PdfRenderer + VerticalPager + هایلایت مجازی + ذخیرهٔ خودکار آخرین صفحه. */
@AndroidEntryPoint
class PdfReaderActivity : ComponentActivity() {

    private val viewModel: ReaderViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        // هنگام مطالعه صفحه خاموش نشود
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            LibraryTheme(this) {
                ReaderScreen(vm = viewModel, onBack = { finish() })
            }
        }
    }

    // هر بار که کاربر کتاب را می‌بندد یا به پس‌زمینه می‌رود، صفحهٔ فعلی ذخیره می‌شود
    override fun onPause() {
        viewModel.saveNow()
        super.onPause()
    }

    companion object {
        const val EXTRA_PDF_ID = "pdf_id"

        /** شمارهٔ صفحه از ۰ برای باز شدن مستقیم (مثلاً از «منبع واژه»)؛ اگر نباشد آخرین صفحهٔ خوانده‌شده. */
        const val EXTRA_START_PAGE = "start_page"
    }
}
