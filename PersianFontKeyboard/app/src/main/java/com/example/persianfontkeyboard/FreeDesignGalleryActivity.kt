package com.example.persianfontkeyboard

import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FreeDesignGalleryActivity : AppCompatActivity() {

    private lateinit var adapter: Adapter

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_free_design_gallery)

        findViewById<ImageButton>(R.id.btnBackGallery).setOnClickListener { finish() }

        adapter = Adapter(
            onOpen = { open(it) },
            onShare = { share(it) },
            onDelete = { confirmDelete(it) }
        )
        findViewById<RecyclerView>(R.id.recyclerDesigns).apply {
            layoutManager = LinearLayoutManager(this@FreeDesignGalleryActivity)
            adapter = this@FreeDesignGalleryActivity.adapter
        }
        reload()
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        val files = FreeDesignStore.list(this)
        adapter.submit(files)
        findViewById<TextView>(R.id.galleryEmpty).visibility =
            if (files.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun open(file: File) {
        try {
            startActivity(FreeDesignStore.viewIntent(this, file))
        } catch (_: Exception) {
            Toast.makeText(this, "برنامه‌ای برای نمایش این فایل پیدا نشد", Toast.LENGTH_SHORT).show()
        }
    }

    private fun share(file: File) {
        try {
            startActivity(FreeDesignStore.shareIntent(this, file))
        } catch (_: Exception) {
            Toast.makeText(this, "اشتراک‌گذاری ممکن نشد", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this)
            .setTitle("حذف طراحی")
            .setMessage("«${file.name}» حذف شود؟")
            .setPositiveButton("حذف") { _, _ ->
                if (file.delete()) reload()
                else Toast.makeText(this, "حذف ناموفق بود", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private class Adapter(
        val onOpen: (File) -> Unit,
        val onShare: (File) -> Unit,
        val onDelete: (File) -> Unit
    ) : RecyclerView.Adapter<Adapter.VH>() {
        private var items: List<File> = emptyList()
        private val fmt = SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.US)

        fun submit(list: List<File>) {
            items = list
            notifyDataSetChanged()
        }

        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val thumb: ImageView = view.findViewById(R.id.thumb)
            val name: TextView = view.findViewById(R.id.fileName)
            val meta: TextView = view.findViewById(R.id.fileMeta)
            val open: ImageButton = view.findViewById(R.id.btnOpen)
            val share: ImageButton = view.findViewById(R.id.btnShare)
            val delete: ImageButton = view.findViewById(R.id.btnDelete)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_free_design, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val file = items[position]
            holder.name.text = file.name
            val kind = when (file.extension.lowercase(Locale.US)) {
                "mp4", "webm" -> "فیلم"
                "gif" -> "گیف / استیکر"
                "webp" -> "WebP"
                "jpg", "jpeg" -> "JPEG"
                else -> "عکس"
            }
            val kb = (file.length() / 1024).coerceAtLeast(1)
            holder.meta.text = "$kind  ·  $kb کیلوبایت  ·  ${fmt.format(Date(file.lastModified()))}"
            holder.thumb.setImageBitmap(null)
            if (file.extension.lowercase(Locale.US) in setOf("png", "jpg", "jpeg", "webp", "gif")) {
                try {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                    holder.thumb.setImageBitmap(BitmapFactory.decodeFile(file.absolutePath, opts))
                } catch (_: Exception) {}
            } else {
                holder.thumb.setImageResource(android.R.drawable.ic_menu_slideshow)
            }
            holder.open.setOnClickListener { onOpen(file) }
            holder.share.setOnClickListener { onShare(file) }
            holder.delete.setOnClickListener { onDelete(file) }
        }

        override fun getItemCount(): Int = items.size
    }
}
