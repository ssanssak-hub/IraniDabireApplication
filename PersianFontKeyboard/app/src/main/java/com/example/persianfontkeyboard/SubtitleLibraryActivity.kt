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
    private var downloaded = emptySet<File>()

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
        val made = dir?.listFiles()?.filter { it.isFile && it.extension.equals("mp4", true) && it.length() > 0 } ?: emptyList()
        // فیلم‌های دانلودشده (پخش زنده فیلم) هم همین‌جا نشان داده می‌شوند
        val dl = try { MovieStore.list(this) } catch (_: Exception) { emptyList() }
        downloaded = dl.toSet()
        files = (made + dl).sortedByDescending { it.lastModified() }
        list.adapter = SubtitleLibraryAdapter(this, files, downloaded, ::play, ::share, ::confirmDelete)
    }

    private fun uriOf(file: File) = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)

    private fun play(file: File) {
        try {
            // پلیر خود برنامه (سرعت، زیرنویس، مینی‌پلیر، …)
            startActivity(Intent(this, LiveMoviePlayerActivity::class.java)
                .putExtra(LiveMoviePlayerActivity.EXTRA_MODE, LiveMoviePlayerActivity.MODE_FILE)
                .putExtra(LiveMoviePlayerActivity.EXTRA_FILE, file.absolutePath)
                .putExtra(LiveMoviePlayerActivity.EXTRA_TITLE, file.nameWithoutExtension))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, AppLang.t("برنامه‌ای برای پخش فیلم پیدا نشد", "No app was found to play the video"), Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, AppLang.t("پخش فیلم ناموفق بود: ${e.message}", "Playing the video failed: ${e.message}"), Toast.LENGTH_LONG).show()
        }
    }

    /** فهرست پخش: همهٔ فیلم‌های این صفحه پشت‌سرهم، از فیلم انتخاب‌شده. */
    private fun playList(file: File) {
        startActivity(Intent(this, LiveMoviePlayerActivity::class.java)
            .putExtra(LiveMoviePlayerActivity.EXTRA_MODE, LiveMoviePlayerActivity.MODE_FILE)
            .putExtra(LiveMoviePlayerActivity.EXTRA_FILE, file.absolutePath)
            .putExtra(LiveMoviePlayerActivity.EXTRA_PLAYLIST, files.map { it.absolutePath }.toTypedArray())
            .putExtra(LiveMoviePlayerActivity.EXTRA_TITLE, file.nameWithoutExtension))
    }

    private fun share(file: File) {
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = MovieStore.mimeOf(file)
                putExtra(Intent.EXTRA_STREAM, uriOf(file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, AppLang.t("اشتراک‌گذاری فیلم", "Share video")))
        } catch (e: Exception) {
            Toast.makeText(this, AppLang.t("اشتراک‌گذاری ناموفق بود: ${e.message}", "Sharing failed: ${e.message}"), Toast.LENGTH_LONG).show()
        }
    }

    private fun showActions(file: File) {
        val items = arrayOf(AppLang.t("پخش", "Play"), AppLang.t("اشتراک‌گذاری", "Share"), AppLang.t("ذخیره در گالری گوشی", "Save to the phone gallery"), AppLang.t("تغییر نام", "Rename"), AppLang.t("حذف", "Delete"), AppLang.t("پخش همهٔ فهرست از اینجا (فهرست پخش)", "Play the whole list from here (playlist)"))
        AlertDialog.Builder(this)
            .setTitle(PersianDigits.toPersian(file.nameWithoutExtension))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> play(file)
                    1 -> share(file)
                    2 -> saveToGallery(file)
                    3 -> promptRename(file)
                    4 -> confirmDelete(file)
                    5 -> playList(file)
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /**
     * فیلم‌ها در پوشهٔ اختصاصی برنامه ساخته می‌شوند که گالری آن را نمی‌بیند و با حذف برنامه هم پاک می‌شود؛
     * این گزینه یک نسخه در پوشهٔ Movies گوشی می‌گذارد.
     */
    private fun saveToGallery(file: File) {
        if (!MediaExport.isSupported()) {
            Toast.makeText(this, AppLang.t("ذخیرهٔ مستقیم در گالری از اندروید ۱۰ به بالا ممکن است؛ از «اشتراک‌گذاری» استفاده کنید", "Direct saving to the gallery is possible on Android 10 and above; use “Share”"), Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, AppLang.t("در حال ذخیره…", "Saving…"), Toast.LENGTH_SHORT).show()
        Thread {
            val ok = MediaExport.saveVideoToGallery(this, file, MovieStore.mimeOf(file))
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                Toast.makeText(
                    this,
                    if (ok) AppLang.t("فیلم در گالری (پوشهٔ Movies/DabireIrani) ذخیره شد", "The video was saved in the gallery (Movies/DabireIrani folder)") else AppLang.t("ذخیره در گالری ناموفق بود", "Saving to the gallery failed"),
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
            .setTitle(AppLang.t("تغییر نام فیلم", "Rename video"))
            .setView(input)
            .setPositiveButton(AppLang.t("ذخیره", "Save"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            // نویسه‌هایی که در نام فایل مشکل می‌سازند حذف می‌شوند
            val clean = input.text.toString().trim().replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "").take(80)
            val target = File(file.parentFile, "$clean.${file.extension}")
            when {
                clean.isEmpty() -> Toast.makeText(this, AppLang.t("نام معتبر وارد کنید", "Enter a valid name"), Toast.LENGTH_SHORT).show()
                clean == file.nameWithoutExtension -> dialog.dismiss()
                target.exists() -> Toast.makeText(this, AppLang.t("فایلی با این نام وجود دارد", "A file with this name exists"), Toast.LENGTH_SHORT).show()
                file.renameTo(target) -> {
                    Toast.makeText(this, AppLang.t("نام فیلم تغییر کرد", "The video was renamed"), Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    refresh()
                }
                else -> Toast.makeText(this, AppLang.t("تغییر نام ناموفق بود", "Renaming failed"), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف فیلم", "Delete video"))
            .setMessage(AppLang.t("آیا از حذف «${file.nameWithoutExtension}» مطمئن هستید؟", "Are you sure you want to delete “${file.nameWithoutExtension}”?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                if (file.delete()) {
                    // اگر فیلم دانلودی بود، از فهرست دانلودها هم برداشته شود
                    try {
                        MovieDownloadManager.ensure(this)
                        MovieDownloadManager.all().firstOrNull { it.finalPath == file.absolutePath }?.let { MovieDownloadManager.remove(it.id, false) }
                    } catch (_: Exception) {}
                    Toast.makeText(this, AppLang.t("فیلم حذف شد", "Video deleted"), Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, AppLang.t("حذف فیلم ناموفق بود", "Deleting the video failed"), Toast.LENGTH_SHORT).show()
                }
                refresh()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
