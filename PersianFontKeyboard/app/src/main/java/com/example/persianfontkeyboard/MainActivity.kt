package com.example.persianfontkeyboard

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.drawerlayout.widget.DrawerLayout
import com.google.android.material.navigation.NavigationView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var editText: EditText
    private lateinit var customKeyboard: CustomKeyboardView
    private lateinit var scriptLabel: TextView
    private lateinit var fontTypeface: Typeface
    private var currentFontFile: String = FontManager.DEFAULT_FONT_FILE
    private var currentTextSizeSp: Float = 24f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        editText = findViewById(R.id.textDisplay)
        customKeyboard = findViewById(R.id.customKeyboard)
        scriptLabel = findViewById(R.id.scriptLabel)

        // جلوگیری از باز شدن کیبورد پیش‌فرض سیستم، اما امکان انتخاب/جابه‌جایی مکان‌نما باقی می‌ماند
        editText.setShowSoftInputOnFocus(false)
        editText.setTextIsSelectable(true)
        editText.isFocusableInTouchMode = true
        editText.requestFocus()

        customKeyboard.listener = object : CustomKeyboardView.KeyboardListener {
            override fun onCharacter(text: String) {
                insertAtCursor(text)
            }

            override fun onBackspace() {
                deleteBeforeCursor()
            }

            override fun onEnter() {
                insertAtCursor("\n")
            }

            override fun onScriptChanged(scriptName: String, scriptIndex: Int, totalScripts: Int) {
                scriptLabel.text = "خط: $scriptName  (${scriptIndex + 1}/$totalScripts)"
            }
        }

        // ۱) بارگذاری فونتی که کاربر قبلاً انتخاب کرده (یا فونت پیش‌فرض در اولین اجرا)
        applyFont(FontManager.getSelectedFontFile(this))

        val seekBar = findViewById<SeekBar>(R.id.fontSizeSeekBar)
        seekBar.progress = currentTextSizeSp.toInt()
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                val size = progress.coerceAtLeast(10).toFloat()
                currentTextSizeSp = size
                editText.textSize = size
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })

        findViewById<Button>(R.id.btnClear).setOnClickListener {
            editText.setText("")
        }

        findViewById<Button>(R.id.btnExportPdf).setOnClickListener {
            exportPdf()
        }

        findViewById<Button>(R.id.btnExportImage).setOnClickListener {
            exportImage()
        }

        setupDrawerMenu()
    }

    /** راه‌اندازی منوی کناری سمت راست: دکمه‌ی همبرگری، آیتم‌ها، و دکمه‌ی برگشت */
    private fun setupDrawerMenu() {
        val drawerLayout = findViewById<DrawerLayout>(R.id.drawerLayout)
        val navigationView = findViewById<NavigationView>(R.id.navigationView)

        findViewById<ImageButton>(R.id.btnMenu).setOnClickListener {
            drawerLayout.openDrawer(navigationView)
        }

        navigationView.setNavigationItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_select_font -> FontManager.showFontPickerDialog(this) { chosen -> applyFont(chosen) }
                R.id.nav_saved_pdfs -> openSavedFiles(SavedFilesActivity.TYPE_PDF)
                R.id.nav_saved_images -> openSavedFiles(SavedFilesActivity.TYPE_IMAGE)
                R.id.nav_about_dev -> MenuActionsHelper.showAboutDeveloperDialog(this)
                R.id.nav_website -> MenuActionsHelper.showWebsiteDialog(this)
                R.id.nav_about_app -> MenuActionsHelper.showAboutAppDialog(this)
                R.id.nav_feedback -> MenuActionsHelper.showFeedbackDialog(this)
                R.id.nav_update -> MenuActionsHelper.openUpdatePage(this)
                R.id.nav_share_app -> MenuActionsHelper.shareApp(this)
            }
            drawerLayout.closeDrawer(navigationView)
            true
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (drawerLayout.isDrawerOpen(navigationView)) {
                    drawerLayout.closeDrawer(navigationView)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun openSavedFiles(type: String) {
        val intent = Intent(this, SavedFilesActivity::class.java)
        intent.putExtra(SavedFilesActivity.EXTRA_FILE_TYPE, type)
        startActivity(intent)
    }

    /**
     * فونت مشخص‌شده را از assets/fonts بارگذاری و روی کادر متن، کیبورد سفارشی
     * و خروجی PDF/عکس اعمال می‌کند. اگر فایل فونت پیدا نشود (مثلاً حذف شده)
     * به‌طور خودکار به فونت پیش‌فرض برمی‌گردد.
     */
    private fun applyFont(fileName: String) {
        currentFontFile = try {
            fontTypeface = Typeface.createFromAsset(assets, "fonts/$fileName")
            fileName
        } catch (e: Exception) {
            Toast.makeText(this, "فونت انتخاب‌شده پیدا نشد؛ فونت پیش‌فرض بارگذاری شد", Toast.LENGTH_SHORT).show()
            fontTypeface = Typeface.createFromAsset(assets, "fonts/${FontManager.DEFAULT_FONT_FILE}")
            FontManager.DEFAULT_FONT_FILE
        }

        editText.typeface = fontTypeface
        customKeyboard.setFontTypeface(fontTypeface)

        // خواندن فونت در پس‌زمینه و استخراج خودکار همه‌ی یونیکدهای پشتیبانی‌شده‌ی آن
        loadFontCharactersAsync(currentFontFile)
    }

    /**
     * فایل فونت را در یک ترد پس‌زمینه می‌خواند (تا رابط کاربری قفل نشود) و
     * کاراکترهای واقعی پشتیبانی‌شده توسط آن را استخراج می‌کند.
     */
    private fun loadFontCharactersAsync(fileName: String) {
        Thread {
            val codePoints = try {
                val bytes = assets.open("fonts/$fileName").use { it.readBytes() }
                FontUnicodeReader.getSupportedCodePoints(bytes)
            } catch (e: Exception) {
                emptySet()
            }
            val scripts = UnicodeScripts.buildScripts(codePoints)
            Handler(Looper.getMainLooper()).post {
                if (scripts.isEmpty()) {
                    Toast.makeText(this, "هیچ کاراکتری در فونت پیدا نشد", Toast.LENGTH_LONG).show()
                } else {
                    customKeyboard.setScripts(scripts)
                }
            }
        }.start()
    }

    private fun insertAtCursor(text: String) {
        val editable: Editable = editText.text
        val start = editText.selectionStart.coerceAtLeast(0)
        val end = editText.selectionEnd.coerceAtLeast(0)
        editable.replace(minOf(start, end), maxOf(start, end), text)
    }

    private fun deleteBeforeCursor() {
        val editable: Editable = editText.text
        val start = editText.selectionStart
        val end = editText.selectionEnd
        if (start != end) {
            editable.delete(minOf(start, end), maxOf(start, end))
        } else if (start > 0) {
            editable.delete(start - 1, start)
        }
    }

    private fun timestampedFile(prefix: String, ext: String): File {
        val dir = getExternalFilesDir(null) ?: filesDir
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(dir, "${prefix}_${stamp}.${ext}")
    }

    private fun sharePdfOrImage(file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "اشتراک‌گذاری خروجی"))
    }

    private fun exportPdf() {
        try {
            val text = editText.text.toString()
            val file = timestampedFile("text_export", "pdf")
            val density = resources.displayMetrics.density
            val sizePx = currentTextSizeSp * density
            ExportUtils.exportTextToPdf(this, text, fontTypeface, sizePx, file)
            Toast.makeText(this, "فایل PDF ذخیره شد:\n${file.absolutePath}", Toast.LENGTH_LONG).show()
            sharePdfOrImage(file, "application/pdf")
        } catch (e: Exception) {
            Toast.makeText(this, "خطا در ساخت PDF: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun exportImage() {
        try {
            val text = editText.text.toString()
            val file = timestampedFile("text_export", "png")
            val density = resources.displayMetrics.density
            val sizePx = currentTextSizeSp * density
            ExportUtils.exportTextToImage(text, fontTypeface, sizePx, file)
            Toast.makeText(this, "فایل عکس ذخیره شد:\n${file.absolutePath}", Toast.LENGTH_LONG).show()
            sharePdfOrImage(file, "image/png")
        } catch (e: Exception) {
            Toast.makeText(this, "خطا در ساخت عکس: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
