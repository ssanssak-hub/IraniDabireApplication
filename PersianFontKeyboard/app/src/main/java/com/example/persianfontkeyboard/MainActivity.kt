package com.example.persianfontkeyboard

import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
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
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.FileProvider
import androidx.drawerlayout.widget.DrawerLayout
import com.google.android.material.navigation.NavigationView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

class MainActivity : AppCompatActivity() {

    private lateinit var editText: EditText
    private lateinit var textScrollView: ScrollView
    private lateinit var customKeyboard: CustomKeyboardView
    private lateinit var scriptLabel: TextView
    private lateinit var systemKeyboardButton: Button
    private lateinit var appKeyboardButton: Button
    private lateinit var appKeyboardContainer: View
    private var systemKeyboardEnabled = false
    private var appKeyboardVisible = true
    private lateinit var fontTypeface: Typeface

    private var currentFontFile: String = ""

    private var currentTextSizeSp: Float = 24f
    private var isDarkMode: Boolean = false
    private var lastFoundIndex: Int = -1

    private data class EditSnapshot(
        val text: String,
        val selectionStart: Int,
        val selectionEnd: Int
    )

    private val undoStack = ArrayDeque<EditSnapshot>()
    private val redoStack = ArrayDeque<EditSnapshot>()

    private var restoringHistory = false
    private var lastSnapshotText = ""
    private var fontLoadGeneration = 0

    private val appPrefs: SharedPreferences by lazy {
        getSharedPreferences("app_prefs", MODE_PRIVATE)
    }

    private val draftPrefs: SharedPreferences by lazy {
        getSharedPreferences("draft_prefs", MODE_PRIVATE)
    }

    private val draftSaveHandler = Handler(Looper.getMainLooper())

    private val draftSaveRunnable = Runnable {
        draftPrefs.edit()
            .putString("draft_text", editText.text.toString())
            .apply()
    }

    private val backgroundPickerLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri == null) return@registerForActivityResult

            if (KeyboardBackgroundManager.saveSelectedImage(this, uri)) {
                KeyboardBackgroundManager.showSettings(this) {
                    applyKeyboardBackground()
                    KeyboardBackgroundManager.applyWholeApp(this)
                    Toast.makeText(
                        this,
                        "تنظیمات پس‌زمینه اعمال شد؛ تصویر در خروجی‌ها استفاده نمی‌شود.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                Toast.makeText(
                    this,
                    "انتخاب تصویر ناموفق بود.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

    private val converterLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val text = result.data?.getStringExtra(ScriptConverterActivity.EXTRA_RESULT_TEXT)
                if (!text.isNullOrEmpty()) {
                    editText.requestFocus()
                    insertAtCursor(text)
                }
            }
        }

    private val backupCreateLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            if (uri == null) return@registerForActivityResult
            Thread {
                try {
                    val count = contentResolver.openOutputStream(uri)?.use { out ->
                        BackupManager.writeBackup(this, out)
                    } ?: throw IllegalStateException("فایل مقصد باز نشد")
                    runOnUiThread {
                        Toast.makeText(
                            this,
                            "پشتیبان ساخته شد ($count متن + تنظیمات)",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        Toast.makeText(this, "پشتیبان‌گیری ناموفق بود: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }

    private val backupRestoreLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            Thread {
                try {
                    val result = contentResolver.openInputStream(uri)?.use { input ->
                        BackupManager.restoreBackup(this, input)
                    } ?: throw IllegalArgumentException("فایل باز نشد")
                    runOnUiThread {
                        Toast.makeText(
                            this,
                            "بازیابی انجام شد (${result.texts} متن، ${result.settings} تنظیم)",
                            Toast.LENGTH_LONG
                        ).show()
                        // تم، فونت و رنگ‌ها باید دوباره خوانده شوند
                        recreate()
                    }
                } catch (e: IllegalArgumentException) {
                    runOnUiThread { Toast.makeText(this, e.message ?: "فایل پشتیبان معتبر نیست", Toast.LENGTH_LONG).show() }
                } catch (e: Exception) {
                    runOnUiThread { Toast.makeText(this, "بازیابی ناموفق بود: ${e.message}", Toast.LENGTH_LONG).show() }
                }
            }.start()
        }

    private val savedTextLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->

            if (result.resultCode == RESULT_OK) {

                val path = result.data?.getStringExtra(
                    SavedFilesActivity.EXTRA_RESULT_FILE_PATH
                )

                if (path != null) {
                    try {
                        val content = File(path).readText()

                        editText.setText(content)
                        editText.setTextColor(TextColorManager.getColor(this))
                        editText.setSelection(editText.text.length)

                    } catch (e: Exception) {
                        Toast.makeText(
                            this,
                            "خطا در بازخوانی فایل متن",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {

        ThemeManager.apply(this)

        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_main)

        editText = findViewById(R.id.textDisplay)
        textScrollView = findViewById(R.id.textScrollView)
        customKeyboard = findViewById(R.id.customKeyboard)
        scriptLabel = findViewById(R.id.scriptLabel)
        systemKeyboardButton = findViewById(R.id.btnSystemKeyboard)
        appKeyboardButton = findViewById(R.id.btnAppKeyboard)
        appKeyboardContainer = findViewById(R.id.appKeyboardContainer)
        systemKeyboardEnabled = appPrefs.getBoolean("system_keyboard_enabled", false)
        appKeyboardVisible = !systemKeyboardEnabled
        appKeyboardContainer.visibility = if (appKeyboardVisible) View.VISIBLE else View.GONE
        updateSystemKeyboardButton()
        updateAppKeyboardButton()
        systemKeyboardButton.setOnClickListener { toggleSystemKeyboard() }
        appKeyboardButton.setOnClickListener { toggleAppKeyboard() }

        applyKeyboardBackground()
        KeyboardBackgroundManager.applyWholeApp(this)

        findViewById<TextView>(R.id.versionText).text =
            "نسخه: ${AppInfo.fullVersion}"

        editText.setShowSoftInputOnFocus(systemKeyboardEnabled)
        editText.setTextIsSelectable(true)
        editText.isFocusable = true
        editText.isFocusableInTouchMode = true
        editText.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && !systemKeyboardEnabled) hideSystemKeyboard()
        }
        editText.requestFocus()
        if (!systemKeyboardEnabled) hideSystemKeyboard()

        val restoredText =
            savedInstanceState?.getString("editor_text")
                ?: draftPrefs.getString("draft_text", "")
                ?: ""

        editText.setText(restoredText)

        val restoredSelection =
            savedInstanceState?.getInt(
                "selection_start",
                restoredText.length
            ) ?: restoredText.length

        editText.setSelection(
            restoredSelection.coerceIn(
                0,
                editText.text.length
            )
        )

        currentTextSizeSp =
            savedInstanceState
                ?.getInt("font_size_sp", 24)
                ?.coerceAtLeast(10)
                ?.toFloat()
                ?: TextSizeManager.get(this)

        editText.textSize = currentTextSizeSp

        applyTextColor(TextColorManager.getColor(this))

        lastSnapshotText = editText.text.toString()

        editText.addTextChangedListener(
            object : TextWatcher {

                override fun beforeTextChanged(
                    s: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int
                ) {

                    if (
                        !restoringHistory &&
                        s != null &&
                        s.toString() != lastSnapshotText
                    ) {

                        undoStack.addLast(
                            EditSnapshot(
                                lastSnapshotText,
                                start.coerceAtMost(s.length),
                                start.coerceAtMost(s.length)
                            )
                        )

                        while (undoStack.size > 100) {
                            undoStack.removeFirst()
                        }

                        redoStack.clear()
                    }
                }

                override fun afterTextChanged(s: Editable?) {

                    if (!restoringHistory) {
                        lastSnapshotText = s?.toString() ?: ""
                    }

                    draftSaveHandler.removeCallbacks(
                        draftSaveRunnable
                    )

                    draftSaveHandler.postDelayed(
                        draftSaveRunnable,
                        400
                    )
                }

                override fun onTextChanged(
                    s: CharSequence?,
                    start: Int,
                    before: Int,
                    count: Int
                ) {
                }
            }
        )

        isDarkMode = ThemeManager.isDark(this)

        customKeyboard.listener =
            object : CustomKeyboardView.KeyboardListener {

                override fun onCharacter(text: String) {
                    insertAtCursor(text)
                }

                override fun onBackspace() {
                    deleteBeforeCursor()
                }

                override fun onEnter() {
                    insertAtCursor("\n")
                }

                override fun onScriptChanged(
                    scriptName: String,
                    scriptIndex: Int,
                    totalScripts: Int
                ) {

                    val scriptNote = customKeyboard.currentScriptNote()

                    scriptLabel.text =
                        "خط: $scriptName  (${scriptIndex + 1}/$totalScripts)" +
                                if (scriptNote.isNotEmpty()) "\n$scriptNote" else ""

                    appPrefs.edit()
                        .putString(
                            "last_script_name",
                            scriptName
                        )
                        .apply()

                    applyEditorDirection(
                        UnicodeScripts.isRtl(
                            customKeyboard.currentScript()
                        )
                    )
                }
            }

        customKeyboard.setCharacterTextColor(TextColorManager.getColor(this))

        val selectedFont = FontManager.getSelectedFontFile(this)

        if (selectedFont != null) {
            applyFont(selectedFont)
        } else {
            Toast.makeText(
                this,
                "هیچ فونتی در پوشه fonts پیدا نشد",
                Toast.LENGTH_LONG
            ).show()
        }

        val seekBar =
            findViewById<SeekBar>(R.id.fontSizeSeekBar)

        seekBar.progress = currentTextSizeSp.toInt()

        seekBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {

                override fun onProgressChanged(
                    sb: SeekBar,
                    progress: Int,
                    fromUser: Boolean
                ) {

                    val size =
                        progress.coerceAtLeast(10).toFloat()

                    currentTextSizeSp = size

                    editText.textSize = size

                    // برای استفاده‌ی صفحه‌ی تبدیل به دبیره‌های باستانی و کارت اسم
                    TextSizeManager.set(this@MainActivity, size)
                }

                override fun onStartTrackingTouch(
                    sb: SeekBar
                ) {
                }

                override fun onStopTrackingTouch(
                    sb: SeekBar
                ) {
                }
            }
        )

        findViewById<ImageButton>(
            R.id.btnSearch
        ).setOnClickListener {
            showSearchDialog()
        }

        findViewById<Button>(
            R.id.btnClear
        ).setOnClickListener {

            if (editText.text.isEmpty()) {
                return@setOnClickListener
            }

            AlertDialog.Builder(this)
                .setTitle("پاک کردن متن")
                .setMessage("متن فعلی پاک شود؟")
                .setPositiveButton("پاک کردن") { _, _ ->

                    editText.setText("")

                    draftPrefs.edit()
                        .remove("draft_text")
                        .apply()
                }
                .setNegativeButton(
                    "انصراف",
                    null
                )
                .show()
        }

        findViewById<Button>(
            R.id.btnExportPdf
        ).setOnClickListener {
            exportPdf()
        }

        findViewById<Button>(
            R.id.btnExportImage
        ).setOnClickListener {
            exportImage()
        }

        findViewById<Button>(
            R.id.btnTextColor
        ).setOnClickListener {
            TextColorManager.showPicker(
                this,
                TextColorManager.getColor(this)
            ) { color ->
                applyTextColor(color)
            }
        }

        setupDrawerMenu()

        // ═══════════════════════════════════════════════════════
        // ✅ نمایش خودکار Changelog بعد از آپدیت
        // ═══════════════════════════════════════════════════════
        val lastInstalledVersion = appPrefs.getString("last_installed_version", "") ?: ""
        val justUpdated = lastInstalledVersion.isNotEmpty() &&
                lastInstalledVersion != AppInfo.fullVersion

        if (justUpdated) {
            draftSaveHandler.postDelayed({
                if (!isFinishing && !isDestroyed) {
                    ChangelogHelper.show(this)
                    appPrefs.edit()
                        .putString("last_seen_changelog", getCurrentChangelogTag())
                        .apply()
                    updateChangelogBadge()
                }
            }, 1500L)
        }

        appPrefs.edit()
            .putString("last_installed_version", AppInfo.fullVersion)
            .apply()

        // ═══════════════════════════════════════════════════════
        // ✅ جدید: بروزرسانی خودکار واقعی (چک + دانلود + نصب)
        // ═══════════════════════════════════════════════════════
        // savedInstanceState == null یعنی اجرای تازهٔ اپ؛ در چرخش صفحه یا تغییر تم
        // (recreate) چک و دانلود دوباره اجرا نمی‌شود.
        if (savedInstanceState == null && UpdateChecker.isAutoUpdateEnabled(this)) {
            // چک دوره‌ای پس‌زمینه (اگر قبلاً زمان‌بندی شده باشد، دست نمی‌خورد)
            UpdateWorker.schedule(this)
        }

        if (savedInstanceState == null && !justUpdated && UpdateChecker.isAutoUpdateEnabled(this)) {
            draftSaveHandler.postDelayed({
                if (!isFinishing && !isDestroyed) {
                    MenuActionsHelper.autoUpdate(this)
                }
            }, 2000L)
        }
    }

    /** راه‌اندازی منوی کناری سمت راست */
    private fun setupDrawerMenu() {

        val drawerLayout =
            findViewById<DrawerLayout>(
                R.id.drawerLayout
            )

        val navigationView =
            findViewById<NavigationView>(
                R.id.navigationView
            )

        navigationView.menu
            .findItem(R.id.nav_about_app)
            .title =
            "درباره اپلیکیشن (${AppInfo.fullVersion})"

        val autoUpdateItem = navigationView.menu.findItem(R.id.nav_auto_update)
        autoUpdateItem.isChecked = UpdateChecker.isAutoUpdateEnabled(this)

        updateChangelogBadge()

        findViewById<ImageButton>(
            R.id.btnMenu
        ).setOnClickListener {
            drawerLayout.openDrawer(navigationView)
        }

        navigationView.setNavigationItemSelectedListener { item ->

            when (item.itemId) {

                R.id.nav_system_keyboard -> {
                    toggleSystemKeyboard()
                }

                R.id.nav_select_font ->
                    FontManager.showFontPickerDialog(
                        this
                    ) { chosen ->
                        applyFont(chosen)
                    }

                R.id.nav_write_on_image ->
                    startActivity(
                        Intent(
                            this,
                            ImageTextEditorActivity::class.java
                        )
                    )

                R.id.nav_subtitle_burn ->
                    startActivity(
                        Intent(
                            this,
                            SubtitleBurnActivity::class.java
                        )
                    )

                R.id.nav_toggle_dark ->
                    ThemeManager.showPicker(
                        this,
                        onPickBackground = {
                            backgroundPickerLauncher.launch("image/*")
                        }
                    )

                R.id.nav_script_converter ->
                    converterLauncher.launch(
                        Intent(this, ScriptConverterActivity::class.java)
                    )

                R.id.nav_send_to_converter -> {
                    val text = editText.text.toString()
                    if (text.isBlank()) {
                        Toast.makeText(this, "ابتدا در ویرایشگر اصلی متنی بنویسید", Toast.LENGTH_SHORT).show()
                    } else {
                        converterLauncher.launch(
                            Intent(this, ScriptConverterActivity::class.java)
                                // محدود به ۱۰۰ هزار نویسه برای امنیت Intent
                                .putExtra(ScriptConverterActivity.EXTRA_EDITOR_TEXT, text.take(100_000))
                                .putExtra(ScriptConverterActivity.EXTRA_AUTO_INSERT, true)
                        )
                    }
                }

                R.id.nav_alphabet_table ->
                    startActivity(
                        Intent(this, AlphabetTableActivity::class.java)
                    )

                R.id.nav_search_text ->
                    showSearchDialog()

                R.id.nav_undo ->
                    undoEdit()

                R.id.nav_redo ->
                    redoEdit()

                R.id.nav_save_text ->
                    saveTextToFile()

                R.id.nav_export_transparent ->
                    exportTransparentImage()

                R.id.nav_clear_quick_chars ->
                    showClearQuickCharsDialog()

                R.id.nav_screenshot ->
                    takeScreenshot()

                R.id.nav_saved_texts ->
                    openSavedTexts()

                R.id.nav_saved_pdfs ->
                    openSavedFiles(
                        SavedFilesActivity.TYPE_PDF
                    )

                R.id.nav_saved_images ->
                    openSavedFiles(
                        SavedFilesActivity.TYPE_IMAGE
                    )

                R.id.nav_backup ->
                    backupCreateLauncher.launch(BackupManager.suggestedFileName())

                R.id.nav_restore ->
                    confirmRestore()

                R.id.nav_about_dev ->
                    MenuActionsHelper.showAboutDeveloperDialog(
                        this
                    )

                R.id.nav_web_version ->
                    MenuActionsHelper.openWebVersion(this)

                R.id.nav_website ->
                    MenuActionsHelper.showWebsiteDialog(
                        this
                    )

                R.id.nav_about_app ->
                    MenuActionsHelper.showAboutAppDialog(
                        this
                    )

                R.id.nav_feedback ->
                    MenuActionsHelper.showFeedbackDialog(
                        this
                    )

                // ✅ بروزرسانی دستی (چک + دیالوگ + منتظر تأیید کاربر)
                R.id.nav_update ->
                    MenuActionsHelper.openUpdatePage(this)

                // ✅ کلیک روی changelog
                R.id.nav_changelog -> {
                    ChangelogHelper.show(this)
                    appPrefs.edit()
                        .putString("last_seen_changelog", getCurrentChangelogTag())
                        .apply()
                    item.title = "تغییرات نسخه"
                }

                // ✅ بروزرسانی خودکار (toggle)
                R.id.nav_auto_update -> {
                    val newState = !item.isChecked
                    item.isChecked = newState
                    UpdateChecker.setAutoUpdateEnabled(this, newState)

                    if (!newState) {
                        UpdateWorker.cancel(this)
                        Toast.makeText(this, "بروزرسانی خودکار غیرفعال شد", Toast.LENGTH_LONG).show()
                    } else {
                        enableAutoUpdateFlow()
                    }
                }

                R.id.nav_share_app ->
                    MenuActionsHelper.shareApp(
                        this
                    )
            }

            drawerLayout.closeDrawer(navigationView)

            true
        }
    }

    /**
     * اسکرین‌شات از صفحهٔ اصلی برنامه: ابتدا منو بسته می‌شود تا در عکس نیفتد، سپس عکس PNG
     * در همان پوشهٔ «عکس‌های ذخیره‌شده» ذخیره و پنجرهٔ اشتراک‌گذاری باز می‌شود.
     */
    private fun takeScreenshot() {
        Handler(Looper.getMainLooper()).postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            var bitmap: android.graphics.Bitmap? = null
            try {
                val root = window.decorView
                if (root.width <= 0 || root.height <= 0) throw IllegalStateException("صفحه آماده نیست")
                bitmap = android.graphics.Bitmap.createBitmap(
                    root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888
                )
                root.draw(android.graphics.Canvas(bitmap))

                val dir = getExternalFilesDir(null) ?: filesDir
                if (!dir.exists()) dir.mkdirs()
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
                val file = File(dir, "screenshot_$stamp.png")
                java.io.FileOutputStream(file).use { out ->
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                }
                Toast.makeText(
                    this,
                    "اسکرین‌شات ذخیره شد و در «عکس‌های ذخیره‌شده» هست",
                    Toast.LENGTH_LONG
                ).show()

                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send, "اشتراک‌گذاری اسکرین‌شات"))
            } catch (e: Exception) {
                Toast.makeText(this, "گرفتن اسکرین‌شات ناموفق بود: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                bitmap?.recycle()
            }
        }, 400L)
    }

    /** تگ changelog نسخه فعلی */
    private fun getCurrentChangelogTag(): String = "v${AppInfo.fullVersion}"

    /** بروزرسانی نشانگر قرمز کنار آیتم «تغییرات نسخه» */
    private fun updateChangelogBadge() {
        val navigationView = findViewById<NavigationView>(R.id.navigationView) ?: return
        val item = navigationView.menu.findItem(R.id.nav_changelog) ?: return

        val lastSeen = appPrefs.getString("last_seen_changelog", "") ?: ""
        val current = getCurrentChangelogTag()

        item.title = if (lastSeen != current) {
            "تغییرات نسخه 🔴"
        } else {
            "تغییرات نسخه"
        }
    }

    private fun showClearQuickCharsDialog() {

        val recents = QuickCharsManager.recents(this)
        val favorites = QuickCharsManager.favorites(this)

        if (recents.isEmpty() && favorites.isEmpty()) {
            Toast.makeText(
                this,
                "تاریخچه‌ای برای حذف وجود ندارد",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        // هر ردیف: (کاراکتر، آیا از محبوب‌هاست)
        val entries =
            favorites.map { it to true } + recents.map { it to false }

        fun label(entry: Pair<String, Boolean>): String {
            val hex = "U+%04X".format(entry.first.codePointAt(0))
            val kind = if (entry.second) "★ محبوب" else "اخیر"
            return "$kind:   ${entry.first}    ($hex)"
        }

        val checked = BooleanArray(entries.size)

        AlertDialog.Builder(this)
            .setTitle("حذف تاریخچه کاراکترها")
            .setMultiChoiceItems(
                entries.map { label(it) }.toTypedArray(),
                checked
            ) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("حذف انتخاب‌شده‌ها") { _, _ ->

                val favRemove = mutableListOf<String>()
                val recentRemove = mutableListOf<String>()

                entries.forEachIndexed { index, entry ->
                    if (checked[index]) {
                        if (entry.second) favRemove += entry.first
                        else recentRemove += entry.first
                    }
                }

                if (favRemove.isEmpty() && recentRemove.isEmpty()) {
                    Toast.makeText(
                        this,
                        "موردی انتخاب نشده است",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    QuickCharsManager.removeFavorites(this, favRemove)
                    QuickCharsManager.removeRecents(this, recentRemove)
                    customKeyboard.refreshQuickRows()
                    Toast.makeText(
                        this,
                        "${favRemove.size + recentRemove.size} مورد حذف شد",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .setNeutralButton("حذف همه") { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle("حذف همه")
                    .setMessage("همه‌ی کاراکترهای اخیر و محبوب پاک شوند؟")
                    .setPositiveButton("حذف") { _, _ ->
                        QuickCharsManager.clearAll(this)
                        customKeyboard.refreshQuickRows()
                        Toast.makeText(
                            this,
                            "همه حذف شد",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .setNegativeButton("انصراف", null)
                    .show()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun confirmRestore() {
        AlertDialog.Builder(this)
            .setTitle("بازیابی از پشتیبان")
            .setMessage(
                "تنظیمات فعلی با تنظیمات فایل پشتیبان جایگزین می‌شود. " +
                        "متن‌های پشتیبان به متن‌های فعلی اضافه می‌شوند و هیچ متنی بازنویسی نمی‌شود."
            )
            .setPositiveButton("انتخاب فایل") { _, _ ->
                backupRestoreLauncher.launch(
                    arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
                )
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun openSavedTexts() {

        val intent =
            Intent(
                this,
                SavedFilesActivity::class.java
            )

        intent.putExtra(
            SavedFilesActivity.EXTRA_FILE_TYPE,
            SavedFilesActivity.TYPE_TEXT
        )

        savedTextLauncher.launch(intent)
    }

    private fun openSavedFiles(type: String) {

        val intent =
            Intent(
                this,
                SavedFilesActivity::class.java
            )

        intent.putExtra(
            SavedFilesActivity.EXTRA_FILE_TYPE,
            type
        )

        startActivity(intent)
    }

    private fun saveTextToFile() {

        val text = editText.text.toString()

        if (text.isBlank()) {
            Toast.makeText(
                this,
                "متنی برای ذخیره وجود ندارد",
                Toast.LENGTH_SHORT
            ).show()

            return
        }

        try {

            val file =
                timestampedFile(
                    "text_note",
                    "txt"
                )

            file.writeText(text)

            Toast.makeText(
                this,
                "متن ذخیره شد",
                Toast.LENGTH_SHORT
            ).show()

        } catch (e: Exception) {

            Toast.makeText(
                this,
                "خطا در ذخیره‌ی متن: ${e.message}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun showSearchDialog() {

        val input =
            EditText(this).apply {
                hint = "متن مورد نظر برای جستجو"
                gravity = Gravity.END
                textDirection =
                    android.view.View.TEXT_DIRECTION_RTL
            }

        lastFoundIndex = -1

        val dialog =
            AlertDialog.Builder(this)
                .setTitle("جستجو در متن")
                .setView(input)
                .setPositiveButton(
                    "بعدی",
                    null
                )
                .setNegativeButton(
                    "بستن",
                    null
                )
                .create()

        dialog.setOnShowListener {

            dialog.getButton(
                AlertDialog.BUTTON_POSITIVE
            ).setOnClickListener {

                val query =
                    input.text.toString()

                if (query.isEmpty()) {
                    return@setOnClickListener
                }

                val text =
                    editText.text.toString()

                val searchFrom =
                    if (lastFoundIndex >= 0) {
                        lastFoundIndex + 1
                    } else {
                        0
                    }

                var foundIndex =
                    text.indexOf(
                        query,
                        searchFrom,
                        ignoreCase = true
                    )

                if (foundIndex < 0) {
                    foundIndex =
                        text.indexOf(
                            query,
                            0,
                            ignoreCase = true
                        )
                }

                if (foundIndex >= 0) {

                    lastFoundIndex =
                        foundIndex

                    editText.requestFocus()

                    editText.setSelection(
                        foundIndex,
                        foundIndex + query.length
                    )

                } else {

                    Toast.makeText(
                        this,
                        "چیزی پیدا نشد",
                        Toast.LENGTH_SHORT
                    ).show()

                    lastFoundIndex = -1
                }
            }
        }

        dialog.show()
    }

    private fun applyTextColor(color: Int) {
        editText.setTextColor(color)
        customKeyboard.setCharacterTextColor(color)
    }

    private fun applyKeyboardBackground() {
        KeyboardBackgroundManager.apply(
            this,
            textScrollView,
            customKeyboard
        )
    }

    private fun applyFont(fileName: String) {

        currentFontFile = try {

            fontTypeface =
                Typeface.createFromAsset(
                    assets,
                    "fonts/$fileName"
                )

            fileName

        } catch (e: Exception) {

            val fallbackFont =
                FontManager.getDefaultFontFile(this)

            if (fallbackFont == null) {

                Toast.makeText(
                    this,
                    "هیچ فونتی در پوشه fonts پیدا نشد",
                    Toast.LENGTH_LONG
                ).show()

                return
            }

            Toast.makeText(
                this,
                "فونت انتخاب‌شده پیدا نشد؛ اولین فونت موجود بارگذاری شد",
                Toast.LENGTH_SHORT
            ).show()

            try {

                fontTypeface =
                    Typeface.createFromAsset(
                        assets,
                        "fonts/$fallbackFont"
                    )

                fallbackFont

            } catch (fallbackException: Exception) {

                Toast.makeText(
                    this,
                    "خطا در بارگذاری فونت",
                    Toast.LENGTH_LONG
                ).show()

                return
            }
        }

        editText.typeface = fontTypeface

        customKeyboard.setFontTypeface(
            fontTypeface
        )

        loadFontCharactersAsync(
            currentFontFile
        )
    }

    private fun loadFontCharactersAsync(
        fileName: String
    ) {

        val generation =
            ++fontLoadGeneration

        Thread(
            {

                val codePoints =
                    try {

                        val bytes =
                            assets.open(
                                "fonts/$fileName"
                            ).use {
                                it.readBytes()
                            }

                        FontUnicodeReader
                            .getSupportedCodePoints(
                                bytes
                            )

                    } catch (e: Exception) {

                        emptySet()
                    }

                val scripts =
                    UnicodeScripts.buildScripts(
                        codePoints
                    )

                val savedScriptName =
                    appPrefs.getString(
                        "last_script_name",
                        null
                    )

                Handler(
                    Looper.getMainLooper()
                ).post {

                    if (
                        generation != fontLoadGeneration ||
                        isFinishing ||
                        isDestroyed
                    ) {
                        return@post
                    }

                    if (scripts.isEmpty()) {

                        Toast.makeText(
                            this,
                            "هیچ کاراکتری در فونت پیدا نشد",
                            Toast.LENGTH_LONG
                        ).show()

                    } else {

                        customKeyboard.setScripts(
                            scripts,
                            savedScriptName
                        )
                    }
                }

            },
            "font-loader-$generation"
        ).start()
    }

    private fun updateAppKeyboardButton() {
        if (!::appKeyboardButton.isInitialized) return
        appKeyboardButton.text = if (appKeyboardVisible) "بستن کیبورد اپلیکیشن" else "استفاده از کیبورد اپلیکیشن"
    }

    private fun toggleAppKeyboard() {
        appKeyboardVisible = !appKeyboardVisible
        appKeyboardContainer.visibility = if (appKeyboardVisible) View.VISIBLE else View.GONE
        if (appKeyboardVisible) {
            systemKeyboardEnabled = false
            appPrefs.edit().putBoolean("system_keyboard_enabled", false).apply()
            editText.setShowSoftInputOnFocus(false)
            hideSystemKeyboard()
        } else {
            editText.setShowSoftInputOnFocus(systemKeyboardEnabled)
        }
        updateAppKeyboardButton()
        updateSystemKeyboardButton()
    }

    private fun updateSystemKeyboardButton() {
        if (!::systemKeyboardButton.isInitialized) return
        systemKeyboardButton.text = if (systemKeyboardEnabled) "بستن کیبورد گوشی" else "استفاده از کیبورد گوشی"
        findViewById<NavigationView>(R.id.navigationView).menu.findItem(R.id.nav_system_keyboard).title =
            if (systemKeyboardEnabled) "کیبورد گوشی: فعال (برای غیرفعال‌سازی لمس کنید)" else "دسترسی به کیبورد گوشی: غیرفعال"
    }

    private fun toggleSystemKeyboard() {
        systemKeyboardEnabled = !systemKeyboardEnabled
        appPrefs.edit().putBoolean("system_keyboard_enabled", systemKeyboardEnabled).apply()
        editText.setShowSoftInputOnFocus(systemKeyboardEnabled)
        updateSystemKeyboardButton()
        if (systemKeyboardEnabled) {
            appKeyboardVisible = false
            appKeyboardContainer.visibility = View.GONE
            updateAppKeyboardButton()
            editText.requestFocus()
            editText.post {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT)
            }
            Toast.makeText(this, "کیبورد گوشی فعال شد؛ برای بستن آن از دکمهٔ بالا استفاده کنید یا دکمهٔ بازگشت گوشی را بزنید.", Toast.LENGTH_LONG).show()
        } else {
            hideSystemKeyboard()
            editText.setShowSoftInputOnFocus(false)
            Toast.makeText(this, "کیبورد گوشی غیرفعال شد؛ برای نمایش کیبورد اپلیکیشن دکمهٔ آن را بزنید.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun hideSystemKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(editText.windowToken, 0)
    }

    private fun ensureEditorFocused() {
        if (!editText.hasFocus()) {
            editText.requestFocus()
        }
        hideSystemKeyboard()
    }

    /**
     * اگر فوکوس از دست رفته باشد، انتخاب نامعتبر است (−۱).
     * به‌جای چسباندن درج به ایندکس ۰ (سمت چپ)، به انتهای منطقی متن می‌رویم.
     */
    private fun editorSelection(): Pair<Int, Int> {
        ensureEditorFocused()
        val len = editText.length()
        var start = editText.selectionStart
        var end = editText.selectionEnd
        if (start < 0 || end < 0) {
            start = len
            end = len
            if (len >= 0) {
                editText.setSelection(len)
            }
        }
        val left = minOf(start, end).coerceIn(0, len)
        val right = maxOf(start, end).coerceIn(0, len)
        return left to right
    }

    private fun applyEditorDirection(rtl: Boolean) {
        editText.textDirection =
            if (rtl) View.TEXT_DIRECTION_RTL
            else View.TEXT_DIRECTION_LTR
        editText.gravity =
            Gravity.TOP or if (rtl) Gravity.END else Gravity.START
        editText.textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        editText.requestLayout()
    }

    private fun insertAtCursor(text: String) {

        val editable: Editable =
            editText.text

        val (left, right) = editorSelection()

        editable.replace(left, right, text)

        val pos = (left + text.length).coerceAtMost(editText.length())
        editText.setSelection(pos)
    }

    private fun deleteBeforeCursor() {

        val editable: Editable =
            editText.text

        val (left, right) = editorSelection()

        if (left != right) {

            editable.delete(left, right)
            editText.setSelection(left.coerceIn(0, editText.length()))
            return
        }

        val start = left

        if (start <= 0) {
            return
        }

        // نویسه‌ی راست‌به‌چپ‌شده‌ی پهلوی کتابی (RLO + نویسه + PDF) یک‌جا حذف می‌شود
        val bookStart = BookPahlavi.deleteStart(editable, start)
        if (bookStart >= 0) {
            editable.delete(bookStart, start)
            editText.setSelection(bookStart.coerceIn(0, editText.length()))
            return
        }

        var deleteStart =
            Character.offsetByCodePoints(
                editable,
                start,
                -1
            )

        while (deleteStart > 0) {

            val cp =
                Character.codePointAt(
                    editable,
                    deleteStart
                )

            val type =
                Character.getType(cp)

            if (
                type ==
                Character.NON_SPACING_MARK.toInt() ||

                type ==
                Character.COMBINING_SPACING_MARK.toInt() ||

                cp == 0xFE0F
            ) {

                deleteStart =
                    Character.offsetByCodePoints(
                        editable,
                        deleteStart,
                        -1
                    )

            } else {

                break
            }
        }

        editable.delete(
            deleteStart,
            start
        )
        editText.setSelection(deleteStart.coerceIn(0, editText.length()))
    }

    private fun restoreSnapshot(
        snapshot: EditSnapshot
    ) {

        restoringHistory = true

        editText.setText(
            snapshot.text
        )

        val pos =
            snapshot.selectionStart.coerceIn(
                0,
                editText.text.length
            )

        editText.setSelection(pos)

        restoringHistory = false

        lastSnapshotText =
            snapshot.text
    }

    private fun undoEdit() {

        if (undoStack.isEmpty()) {

            Toast.makeText(
                this,
                "عملی برای بازگردانی وجود ندارد",
                Toast.LENGTH_SHORT
            ).show()

            return
        }

        val current =
            EditSnapshot(
                editText.text.toString(),
                editText.selectionStart,
                editText.selectionEnd
            )

        redoStack.addLast(current)

        restoreSnapshot(
            undoStack.removeLast()
        )
    }

    private fun redoEdit() {

        if (redoStack.isEmpty()) {

            Toast.makeText(
                this,
                "عملی برای تکرار وجود ندارد",
                Toast.LENGTH_SHORT
            ).show()

            return
        }

        val current =
            EditSnapshot(
                editText.text.toString(),
                editText.selectionStart,
                editText.selectionEnd
            )

        undoStack.addLast(current)

        restoreSnapshot(
            redoStack.removeLast()
        )
    }

    override fun onSaveInstanceState(
        outState: Bundle
    ) {

        outState.putString(
            "editor_text",
            editText.text.toString()
        )

        outState.putInt(
            "selection_start",
            editText.selectionStart.coerceAtLeast(0)
        )

        outState.putInt(
            "font_size_sp",
            currentTextSizeSp.toInt()
        )

        outState.putString(
            "font_file",
            currentFontFile
        )

        super.onSaveInstanceState(outState)
    }

    /** آیا کاربر برای دادن دسترسی نصب به تنظیمات رفته و منتظر برگشتش هستیم؟ */
    private var awaitingInstallAccess = false

    // اجازهٔ اعلان (اندروید ۱۳+) برای «نسخهٔ جدید آماده است»؛ بعد از پاسخ، مرحلهٔ بعد ادامه پیدا می‌کند
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            continueEnableAutoUpdate()
        }

    /** مرحلهٔ ۱ فعال‌سازی: اجازهٔ اعلان (اگر لازم باشد) */
    private fun enableAutoUpdateFlow() {
        val needsNotificationPermission =
            android.os.Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED

        if (needsNotificationPermission) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            continueEnableAutoUpdate()
        }
    }

    /** مرحلهٔ ۲ فعال‌سازی: دسترسی نصب برنامه‌ها */
    private fun continueEnableAutoUpdate() {
        if (UpdateChecker.hasInstallAccess(this)) {
            finishEnablingAutoUpdate()
        } else {
            // دسترسی نصب هنوز داده نشده؛ از کاربر بخواه
            UpdateChecker.requestInstallAccess(
                this,
                onOpenSettings = { awaitingInstallAccess = true },
                onCancel = { revertAutoUpdate("بدون دسترسی نصب، بروزرسانی خودکار فعال نمی‌شود") }
            )
        }
    }

    /** همه‌چیز آماده است: زمان‌بندی پس‌زمینه + چک فوری */
    private fun finishEnablingAutoUpdate() {
        UpdateWorker.schedule(this)
        Toast.makeText(
            this,
            "بروزرسانی خودکار فعال شد\n(نسخهٔ جدید هر چند ساعت و هر بار باز شدن اپ بررسی می‌شود)",
            Toast.LENGTH_LONG
        ).show()
        MenuActionsHelper.autoUpdate(this)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        // کاربر روی اعلان «نسخهٔ جدید آماده است» زده
        if (intent.getBooleanExtra(UpdateWorker.EXTRA_CHECK_UPDATE, false) &&
            UpdateChecker.isAutoUpdateEnabled(this)
        ) {
            MenuActionsHelper.autoUpdate(this)
        }
    }

    override fun onResume() {
        super.onResume()

        if (awaitingInstallAccess) {
            awaitingInstallAccess = false
            if (UpdateChecker.hasInstallAccess(this)) {
                finishEnablingAutoUpdate()
            } else {
                revertAutoUpdate("دسترسی نصب داده نشد؛ بروزرسانی خودکار غیرفعال ماند")
            }
        }
    }

    /** برگرداندن سوئیچ بروزرسانی خودکار به حالت خاموش */
    private fun revertAutoUpdate(message: String) {
        UpdateChecker.setAutoUpdateEnabled(this, false)
        UpdateWorker.cancel(this)
        findViewById<NavigationView>(R.id.navigationView)
            ?.menu?.findItem(R.id.nav_auto_update)?.isChecked = false
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {

        fontLoadGeneration++

        draftSaveHandler.removeCallbacks(
            draftSaveRunnable
        )

        super.onDestroy()
    }

    private fun timestampedFile(
        prefix: String,
        ext: String
    ): File {

        val dir =
            getExternalFilesDir(null)
                ?: filesDir

        if (!dir.exists()) {
            dir.mkdirs()
        }

        val stamp =
            SimpleDateFormat(
                "yyyyMMdd_HHmmss_SSS",
                Locale.US
            ).format(Date())

        var file =
            File(
                dir,
                "${prefix}_${stamp}.${ext}"
            )

        var counter = 1

        while (file.exists()) {

            file =
                File(
                    dir,
                    "${prefix}_${stamp}_${counter}.${ext}"
                )

            counter++
        }

        return file
    }

    private fun sharePdfOrImage(
        file: File,
        mimeType: String
    ) {

        val uri =
            FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                file
            )

        val intent =
            Intent(Intent.ACTION_SEND).apply {

                type = mimeType

                putExtra(
                    Intent.EXTRA_STREAM,
                    uri
                )

                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

        startActivity(
            Intent.createChooser(
                intent,
                "اشتراک‌گذاری خروجی"
            )
        )
    }

    private fun exportPdf() {

        try {

            val text =
                editText.text.toString()

            val file =
                timestampedFile(
                    "text_export",
                    "pdf"
                )

            val density =
                resources.displayMetrics.density

            val sizePx =
                currentTextSizeSp * density

            ExportUtils.exportTextToPdf(
                this,
                text,
                fontTypeface,
                sizePx,
                TextColorManager.getColor(this),
                file
            )

            Toast.makeText(
                this,
                "فایل PDF ذخیره شد:\n${file.absolutePath}",
                Toast.LENGTH_LONG
            ).show()

            sharePdfOrImage(
                file,
                "application/pdf"
            )

        } catch (e: Exception) {

            Toast.makeText(
                this,
                "خطا در ساخت PDF: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun exportImage() {

        try {

            val text =
                editText.text.toString()

            val file =
                timestampedFile(
                    "text_export",
                    "png"
                )

            val density =
                resources.displayMetrics.density

            val sizePx =
                currentTextSizeSp * density

            ExportUtils.exportTextToImage(
                text,
                fontTypeface,
                sizePx,
                TextColorManager.getColor(this),
                file
            )

            Toast.makeText(
                this,
                "فایل عکس ذخیره شد:\n${file.absolutePath}",
                Toast.LENGTH_LONG
            ).show()

            sharePdfOrImage(
                file,
                "image/png"
            )

        } catch (e: Exception) {

            Toast.makeText(
                this,
                "خطا در ساخت عکس: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun exportTransparentImage() {

        val text = editText.text.toString()

        if (text.isBlank()) {
            Toast.makeText(
                this,
                "ابتدا متنی بنویسید",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        try {

            val sizePx =
                currentTextSizeSp * resources.displayMetrics.density

            val color = TextColorManager.getColor(this)

            var bitmap =
                ExportUtils.renderTransparentBitmap(
                    text,
                    fontTypeface,
                    sizePx,
                    color
                )

            // استیکر باید بوم ۵۱۲×۵۱۲ را خوب پر کند؛ متن کوچک را برداری (نه با بزرگ‌کردن پیکسل) بزرگ‌تر رسم می‌کنیم
            val longest = maxOf(bitmap.width, bitmap.height)
            if (longest < 400) {
                val k = 480f / longest
                bitmap.recycle()
                bitmap = ExportUtils.renderTransparentBitmap(
                    text,
                    fontTypeface,
                    sizePx * k,
                    color
                )
            }

            val file = StickerUtils.saveSticker(this, bitmap)
            bitmap.recycle()

            Toast.makeText(
                this,
                "استیکر WebP ذخیره شد:\n${file.absolutePath}",
                Toast.LENGTH_LONG
            ).show()

            startActivity(StickerUtils.shareIntent(this, file))

        } catch (e: Exception) {

            Toast.makeText(
                this,
                "خطا در ساخت استیکر: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
