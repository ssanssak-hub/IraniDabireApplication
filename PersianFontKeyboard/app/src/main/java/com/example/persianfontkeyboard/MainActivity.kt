package com.example.persianfontkeyboard

import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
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
    private lateinit var textScrollView: ScrollView
    private lateinit var customKeyboard: CustomKeyboardView
    private lateinit var scriptLabel: TextView
    private lateinit var fontTypeface: Typeface
    private var currentFontFile: String = FontManager.DEFAULT_FONT_FILE
    private var currentTextSizeSp: Float = 24f
    private var isDarkMode: Boolean = false
    private var lastFoundIndex: Int = -1

    private val appPrefs: SharedPreferences by lazy { getSharedPreferences("app_prefs", MODE_PRIVATE) }
    private val draftPrefs: SharedPreferences by lazy { getSharedPreferences("draft_prefs", MODE_PRIVATE) }

    private val draftSaveHandler = Handler(Looper.getMainLooper())
    private val draftSaveRunnable = Runnable {
        draftPrefs.edit().putString("draft_text", editText.text.toString()).apply()
    }

    /** برای بازگردانی متن انتخاب‌شده از صفحه‌ی «متن‌های ذخیره‌شده» به ویرایشگر اصلی */
    private val savedTextLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val path = result.data?.getStringExtra(SavedFilesActivity.EXTRA_RESULT_FILE_PATH)
            if (path != null) {
                try {
                    val content = File(path).readText()
                    editText.setText(content)
                    editText.setSelection(editText.text.length)
                } catch (e: Exception) {
                    Toast.makeText(this, "خطا در بازخوانی فایل متن", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        editText = findViewById(R.id.textDisplay)
        textScrollView = findViewById(R.id.textScrollView)
        customKeyboard = findViewById(R.id.customKeyboard)
        scriptLabel = findViewById(R.id.scriptLabel)

        // جلوگیری از باز شدن کیبورد پیش‌فرض سیستم، اما امکان انتخاب/جابه‌جایی مکان‌نما باقی می‌ماند
        editText.setShowSoftInputOnFocus(false)
        editText.setTextIsSelectable(true)
        editText.isFocusableInTouchMode = true
        editText.requestFocus()

        // ۲) بازگردانی پیش‌نویس ذخیره‌شده (اگر برنامه قبل از بستن دوباره باز شود)
        val savedDraft = draftPrefs.getString("draft_text", "")
        if (!savedDraft.isNullOrEmpty()) {
            editText.setText(savedDraft)
            editText.setSelection(editText.text.length)
        }
        editText.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                draftSaveHandler.removeCallbacks(draftSaveRunnable)
                draftSaveHandler.postDelayed(draftSaveRunnable, 400)
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        // ۴) اعمال حالت تیره‌ی ذخیره‌شده (فقط روی کادر متن)
        applyDarkMode(appPrefs.getBoolean("dark_mode_enabled", false), persist = false)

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
                // ۵) به‌خاطر سپردن آخرین خط انتخابی برای اجرای بعدی برنامه
                appPrefs.edit().putString("last_script_name", scriptName).apply()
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

        findViewById<ImageButton>(R.id.btnSearch).setOnClickListener { showSearchDialog() }

        findViewById<Button>(R.id.btnClear).setOnClickListener {
            editText.setText("")
            draftPrefs.edit().remove("draft_text").apply()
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

        // عنوان آیتم حالت تیره باید با وضعیت فعلی هم‌خوان باشد
        navigationView.menu.findItem(R.id.nav_toggle_dark).title =
            if (isDarkMode) "غیرفعال کردن حالت تیره" else "فعال کردن حالت تیره"

        findViewById<ImageButton>(R.id.btnMenu).setOnClickListener {
            drawerLayout.openDrawer(navigationView)
        }

        navigationView.setNavigationItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_select_font -> FontManager.showFontPickerDialog(this) { chosen -> applyFont(chosen) }
                R.id.nav_write_on_image -> startActivity(Intent(this, ImageTextEditorActivity::class.java))
                R.id.nav_toggle_dark -> {
                    applyDarkMode(!isDarkMode)
                    item.title = if (isDarkMode) "غیرفعال کردن حالت تیره" else "فعال کردن حالت تیره"
                }
                R.id.nav_search_text -> showSearchDialog()
                R.id.nav_save_text -> saveTextToFile()
                R.id.nav_saved_texts -> openSavedTexts()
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

    private fun openSavedTexts() {
        val intent = Intent(this, SavedFilesActivity::class.java)
        intent.putExtra(SavedFilesActivity.EXTRA_FILE_TYPE, SavedFilesActivity.TYPE_TEXT)
        savedTextLauncher.launch(intent)
    }

    /** ۳) ذخیره‌ی متن فعلی به‌عنوان یک فایل متنی ساده، برای بازیابی بعدی */
    private fun saveTextToFile() {
        val text = editText.text.toString()
        if (text.isBlank()) {
            Toast.makeText(this, "متنی برای ذخیره وجود ندارد", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val file = timestampedFile("text_note", "txt")
            file.writeText(text)
            Toast.makeText(this, "متن ذخیره شد", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "خطا در ذخیره‌ی متن: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    /** ۱) جستجوی چرخشی یک عبارت داخل متن؛ با هر بار زدن «بعدی» به مورد بعدی می‌رود */
    private fun showSearchDialog() {
        val input = EditText(this).apply {
            hint = "متن مورد نظر برای جستجو"
            gravity = Gravity.END
            textDirection = android.view.View.TEXT_DIRECTION_RTL
        }
        lastFoundIndex = -1

        val dialog = AlertDialog.Builder(this)
            .setTitle("جستجو در متن")
            .setView(input)
            .setPositiveButton("بعدی", null)
            .setNegativeButton("بستن", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val query = input.text.toString()
                if (query.isEmpty()) return@setOnClickListener

                val text = editText.text.toString()
                val searchFrom = if (lastFoundIndex >= 0) lastFoundIndex + 1 else 0
                var foundIndex = text.indexOf(query, searchFrom, ignoreCase = true)
                if (foundIndex < 0) {
                    foundIndex = text.indexOf(query, 0, ignoreCase = true)
                }

                if (foundIndex >= 0) {
                    lastFoundIndex = foundIndex
                    editText.requestFocus()
                    editText.setSelection(foundIndex, foundIndex + query.length)
                } else {
                    Toast.makeText(this, "چیزی پیدا نشد", Toast.LENGTH_SHORT).show()
                    lastFoundIndex = -1
                }
            }
        }
        dialog.show()
    }

    /** ۴) حالت تیره فقط روی کادر نوشتن اعمال می‌شود */
    private fun applyDarkMode(enabled: Boolean, persist: Boolean = true) {
        isDarkMode = enabled
        if (persist) {
            appPrefs.edit().putBoolean("dark_mode_enabled", enabled).apply()
        }
        if (enabled) {
            textScrollView.setBackgroundColor(0xFF1E1E1E.toInt())
            editText.setBackgroundColor(0xFF1E1E1E.toInt())
            editText.setTextColor(0xFFEDEDED.toInt())
            editText.setHintTextColor(0xFF8A8A8A.toInt())
        } else {
            textScrollView.setBackgroundColor(0xFFFFFFFF.toInt())
            editText.setBackgroundColor(0x00000000)
            editText.setTextColor(0xFF000000.toInt())
            editText.setHintTextColor(0xFF9E9E9E.toInt())
        }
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
            val savedScriptName = appPrefs.getString("last_script_name", null)
            Handler(Looper.getMainLooper()).post {
                if (scripts.isEmpty()) {
                    Toast.makeText(this, "هیچ کاراکتری در فونت پیدا نشد", Toast.LENGTH_LONG).show()
                } else {
                    customKeyboard.setScripts(scripts, savedScriptName)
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
