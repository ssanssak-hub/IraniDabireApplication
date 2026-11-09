package com.example.persianfontkeyboard

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File

/** فیلم‌های ساخته شده: فهرست ویدئوهایی که با زیرنویس ساخته شده‌اند. */
class SubtitleLibraryActivity : AppCompatActivity() {
    private lateinit var list: ListView
    private var files = emptyList<File>()

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_subtitle_library)
        MainMenuApply.attach(this, MenuTarget.SUBTITLE_CREATE)
        list = findViewById(R.id.subtitleLibraryList)
        list.emptyView = findViewById<TextView>(R.id.libraryEmpty)
        // لمس خود ردیف: منوی همهٔ کارها (پخش، اشتراک‌گذاری، ذخیره در گالری، تغییر نام، حذف)
        list.setOnItemClickListener { _, _, position, _ -> files.getOrNull(position)?.let(::showActions) }
        findViewById<Button>(R.id.btnCloseLibrary).setOnClickListener { finish() }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        // فیلمی که در پس‌زمینه ساخته شده، هنگام بازگشت به این صفحه باید دیده شود
        refresh()
    }

    private fun refresh() {
        val dir = getExternalFilesDir("subtitled_videos")
        files = dir?.listFiles()?.filter { it.isFile && it.extension.equals("mp4", true) && it.length() > 0 }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()
        list.adapter = SubtitleLibraryAdapter(this, files, ::play, ::share, ::confirmDelete)
    }

    private fun uriOf(file: File) = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)

    private fun play(file: File) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uriOf(file), "video/mp4")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "برنامه‌ای برای پخش فیلم پیدا نشد", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "پخش فیلم ناموفق بود: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun share(file: File) {
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, uriOf(file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, "اشتراک‌گذاری فیلم"))
        } catch (e: Exception) {
            Toast.makeText(this, "اشتراک‌گذاری ناموفق بود: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showActions(file: File) {
        val items = arrayOf("پخش", "اشتراک‌گذاری", "ذخیره در گالری گوشی", "تغییر نام", "حذف")
        AlertDialog.Builder(this)
            .setTitle(PersianDigits.toPersian(file.nameWithoutExtension))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> play(file)
                    1 -> share(file)
                    2 -> saveToGallery(file)
                    3 -> promptRename(file)
                    4 -> confirmDelete(file)
                }
            }
            .setNegativeButton("بستن", null)
            .showStyled()
    }

    /**
     * فیلم‌ها در پوشهٔ اختصاصی برنامه ساخته می‌شوند که گالری آن را نمی‌بیند و با حذف برنامه هم پاک می‌شود؛
     * این گزینه یک نسخه در پوشهٔ Movies گوشی می‌گذارد.
     */
    private fun saveToGallery(file: File) {
        if (!MediaExport.isSupported()) {
            Toast.makeText(this, "ذخیرهٔ مستقیم در گالری از اندروید ۱۰ به بالا ممکن است؛ از «اشتراک‌گذاری» استفاده کنید", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "در حال ذخیره…", Toast.LENGTH_SHORT).show()
        Thread {
            val ok = MediaExport.saveVideoToGallery(this, file)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                Toast.makeText(
                    this,
                    if (ok) "فیلم در گالری (پوشهٔ Movies/DabireIrani) ذخیره شد" else "ذخیره در گالری ناموفق بود",
                    Toast.LENGTH_LONG
                ).show()
            }
        }.start()
    }

    private fun promptRename(file: File) {
        val input = EditText(this).apply {
            setText(file.nameWithoutExtension)
            setSingleLine(true)
            selectAll()
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("تغییر نام فیلم")
            .setView(input)
            .setPositiveButton("ذخیره", null)
            .setNegativeButton("انصراف", null)
            .showStyled()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            // نویسه‌هایی که در نام فایل مشکل می‌سازند حذف می‌شوند
            val clean = input.text.toString().trim().replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "").take(80)
            val target = File(file.parentFile, "$clean.mp4")
            when {
                clean.isEmpty() -> Toast.makeText(this, "نام معتبر وارد کنید", Toast.LENGTH_SHORT).show()
                clean == file.nameWithoutExtension -> dialog.dismiss()
                target.exists() -> Toast.makeText(this, "فایلی با این نام وجود دارد", Toast.LENGTH_SHORT).show()
                file.renameTo(target) -> {
                    Toast.makeText(this, "نام فیلم تغییر کرد", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    refresh()
                }
                else -> Toast.makeText(this, "تغییر نام ناموفق بود", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this)
            .setTitle("حذف فیلم")
            .setMessage("آیا از حذف «${file.nameWithoutExtension}» مطمئن هستید؟")
            .setPositiveButton("حذف") { _, _ ->
                if (file.delete()) {
                    Toast.makeText(this, "فیلم حذف شد", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "حذف فیلم ناموفق بود", Toast.LENGTH_SHORT).show()
                }
                refresh()
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }
}
