package com.example.persianfontkeyboard

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File

/**
 * لیست فایل‌های PDF یا عکسی که با دکمه‌های «ذخیره PDF» / «ذخیره عکس» در صفحه‌ی
 * اصلی ساخته شده‌اند. فایل‌هایی که کاربر حذف کرده (چه از داخل برنامه، چه از
 * مدیر فایل گوشی) دیگر روی دیسک وجود ندارند و بنابراین در این لیست هم دیده نمی‌شوند.
 */
class SavedFilesActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_FILE_TYPE = "extra_file_type"
        const val TYPE_PDF = "pdf"
        const val TYPE_IMAGE = "image"
    }

    private lateinit var adapter: SavedFileAdapter
    private lateinit var fileType: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_saved_files)

        fileType = intent.getStringExtra(EXTRA_FILE_TYPE) ?: TYPE_PDF
        findViewById<TextView>(R.id.savedFilesTitle).text =
            if (fileType == TYPE_PDF) "پی‌دی‌اف‌های ذخیره‌شده" else "عکس‌های ذخیره‌شده"

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        adapter = SavedFileAdapter(
            onOpen = { file -> openFile(file) },
            onShare = { file -> shareFile(file) },
            onDelete = { file -> confirmDelete(file) }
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
    }

    private fun loadFiles() {
        val dir = getExternalFilesDir(null)
        val extension = if (fileType == TYPE_PDF) ".pdf" else ".png"
        val files = dir?.listFiles { f -> f.isFile && f.name.endsWith(extension) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

        adapter.submitList(files)
        findViewById<TextView>(R.id.emptyText).visibility =
            if (files.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun mimeType(): String = if (fileType == TYPE_PDF) "application/pdf" else "image/png"

    private fun openFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType())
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
                type = mimeType()
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "اشتراک‌گذاری فایل"))
        } catch (e: Exception) {
            Toast.makeText(this, "اشتراک‌گذاری ممکن نشد", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this)
            .setTitle("حذف فایل")
            .setMessage("آیا از حذف «${file.name}» مطمئن هستید؟")
            .setPositiveButton("حذف") { _, _ ->
                if (file.delete()) {
                    Toast.makeText(this, "فایل حذف شد", Toast.LENGTH_SHORT).show()
                    loadFiles()
                } else {
                    Toast.makeText(this, "حذف فایل ناموفق بود", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }
}
