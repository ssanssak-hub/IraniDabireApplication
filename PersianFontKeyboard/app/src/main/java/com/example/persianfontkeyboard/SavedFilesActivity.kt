package com.example.persianfontkeyboard

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.library.sync.PdfSync
import kotlinx.coroutines.launch
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File

/**
 * لیست فایل‌های PDF، عکس یا متنی که از قبل ذخیره شده‌اند. فایل‌هایی که کاربر
 * حذف کرده (چه از داخل برنامه، چه از مدیر فایل گوشی) دیگر روی دیسک وجود
 * ندارند و بنابراین در این لیست هم دیده نمی‌شوند.
 *
 * برای نوع متن، دکمه‌ی «باز کردن» به‌جای نمایش با برنامه‌ی دیگر، متن را
 * مستقیماً به صفحه‌ی اصلی برمی‌گرداند تا در ویرایشگر بارگذاری شود.
 */
class SavedFilesActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_FILE_TYPE = "extra_file_type"
        const val EXTRA_RESULT_FILE_PATH = "extra_result_file_path"
        const val TYPE_PDF = "pdf"
        const val TYPE_IMAGE = "image"
        const val TYPE_TEXT = "text"
    }

    private lateinit var adapter: SavedFileAdapter
    private lateinit var fileType: String

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_saved_files)
        MainMenuApply.attach(this, MenuTarget.SAVED_TEXTS)

        fileType = intent.getStringExtra(EXTRA_FILE_TYPE) ?: TYPE_PDF
        findViewById<TextView>(R.id.savedFilesTitle).text = when (fileType) {
            TYPE_PDF -> "پی‌دی‌اف‌های ذخیره‌شده"
            TYPE_TEXT -> "متن‌های ذخیره‌شده"
            else -> "عکس‌های ذخیره‌شده"
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        adapter = SavedFileAdapter(
            onOpen = { file -> openFile(file) },
            onShare = { file -> shareFile(file) },
            onDelete = { file -> confirmDelete(file) },
            onRename = if (fileType == TYPE_PDF) { file -> promptRename(file) } else null,
            onPrint = { file -> com.example.persianfontkeyboard.print.PrintHelper.onPrintFileClicked(this, file) }
        )

        findViewById<RecyclerView>(R.id.recyclerFiles).apply {
            layoutManager = LinearLayoutManager(this@SavedFilesActivity)
            adapter = this@SavedFilesActivity.adapter
        }

        loadFiles()
    }

    override fun onResume() {
        super.onResume()
        loadFiles()
        if (fileType == TYPE_PDF) {
            // تطبیق با «فایل‌های من» (فرهنگ واژگان)؛ ممکن است فایل‌های قدیمیِ کتابخانه به این فهرست بیایند
            lifecycleScope.launch {
                PdfSync.reconcile(applicationContext)
                loadFiles()
            }
        }
    }

    private fun loadFiles() {
        val dir = getExternalFilesDir(null)
        val files: List<File> = if (fileType == TYPE_IMAGE) {
            // عکس‌ها (PNG) در پوشه‌ی اصلی و استیکرهای WebP در پوشه‌ی Stickers
            val pngs = dir?.listFiles { f -> f.isFile && f.name.endsWith(".png") }?.toList() ?: emptyList()
            val stickers = File(dir, StickerUtils.FOLDER)
                .listFiles { f -> f.isFile && f.name.endsWith(".webp") }?.toList() ?: emptyList()
            (pngs + stickers).sortedByDescending { it.lastModified() }
        } else {
            val extension = if (fileType == TYPE_PDF) ".pdf" else ".txt"
            dir?.listFiles { f -> f.isFile && f.name.endsWith(extension) }
                ?.sortedByDescending { it.lastModified() }
                ?: emptyList()
        }

        adapter.submitList(files)
        findViewById<TextView>(R.id.emptyText).visibility =
            if (files.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun mimeType(file: File): String = when {
        fileType == TYPE_PDF -> "application/pdf"
        fileType == TYPE_TEXT -> "text/plain"
        file.name.endsWith(".webp") -> "image/webp"
        else -> "image/png"
    }

    private fun openFile(file: File) {
        if (fileType == TYPE_TEXT) {
            // به‌جای باز کردن با برنامه‌ی دیگر، متن را به صفحه‌ی اصلی برمی‌گردانیم
            val result = Intent().putExtra(EXTRA_RESULT_FILE_PATH, file.absolutePath)
            setResult(RESULT_OK, result)
            finish()
            return
        }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType(file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "برنامه‌ای برای بازکردن این فایل پیدا نشد", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType(file)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "اشتراک‌گذاری فایل"))
        } catch (e: Exception) {
            Toast.makeText(this, "اشتراک‌گذاری ممکن نشد", Toast.LENGTH_SHORT).show()
        }
    }

    /** تغییر نام PDF؛ نام همان فایل در «فایل‌های من» هم عوض می‌شود. */
    private fun promptRename(file: File) {
        val input = EditText(this).apply {
            setText(file.nameWithoutExtension)
            setSelectAllOnFocus(true)
            setSingleLine()
            setPadding(48, 24, 48, 24)
        }
        AlertDialog.Builder(this)
            .setTitle("تغییر نام")
            .setMessage("نام در «فایل‌های من» (فرهنگ واژگان) هم عوض می‌شود.")
            .setView(input)
            .setPositiveButton("ثبت") { _, _ ->
                val n = input.text.toString().trim()
                if (n.isEmpty()) return@setPositiveButton
                lifecycleScope.launch {
                    PdfSync.renameSaved(this@SavedFilesActivity, file, n).fold(
                        onSuccess = {
                            Toast.makeText(this@SavedFilesActivity, "نام تغییر کرد", Toast.LENGTH_SHORT).show()
                            loadFiles()
                        },
                        onFailure = {
                            Toast.makeText(this@SavedFilesActivity, "تغییر نام ممکن نشد", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this)
            .setTitle("حذف فایل")
            .setMessage(
                "آیا از حذف «${file.name}» مطمئن هستید؟" +
                    if (fileType == TYPE_PDF) "\nاز «فایل‌های من» در فرهنگ واژگان هم حذف می‌شود." else ""
            )
            .setPositiveButton("حذف") { _, _ ->
                if (fileType == TYPE_PDF) {
                    lifecycleScope.launch {
                        val ok = PdfSync.deleteSaved(this@SavedFilesActivity, file)
                        Toast.makeText(
                            this@SavedFilesActivity,
                            if (ok) "فایل حذف شد" else "حذف فایل ناموفق بود",
                            Toast.LENGTH_SHORT
                        ).show()
                        loadFiles()
                    }
                } else if (file.delete()) {
                    Toast.makeText(this, "فایل حذف شد", Toast.LENGTH_SHORT).show()
                    loadFiles()
                } else {
                    Toast.makeText(this, "حذف فایل ناموفق بود", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }
}
