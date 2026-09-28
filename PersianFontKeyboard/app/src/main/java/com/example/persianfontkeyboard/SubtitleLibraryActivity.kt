package com.example.persianfontkeyboard

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.ListView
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
        list = findViewById(R.id.subtitleLibraryList)
        findViewById<Button>(R.id.btnCloseLibrary).setOnClickListener { finish() }
        refresh()
    }

    private fun refresh() {
        val dir = getExternalFilesDir("subtitled_videos")
        files = dir?.listFiles()?.filter { it.isFile && it.extension.equals("mp4", true) }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()
        list.adapter = SubtitleLibraryAdapter(this, files, ::play, ::share, ::confirmDelete)
    }

    private fun play(file: File) {
        startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(FileProvider.getUriForFile(this@SubtitleLibraryActivity, "$packageName.fileprovider", file), "video/mp4")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }

    private fun share(file: File) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(this@SubtitleLibraryActivity, "$packageName.fileprovider", file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "اشتراک‌گذاری فیلم"))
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
            .show()
    }
}
