package com.example.persianfontkeyboard

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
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
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class FreeDesignGalleryActivity : AppCompatActivity() {

    private lateinit var adapter: Adapter
    private val executor: ExecutorService = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>(40) {}
    private val selected = LinkedHashSet<String>()
    private var selectionMode = false

    class Item(val file: File, val isProject: Boolean) {
        val key: String get() = file.absolutePath
        val modified: Long
            get() = if (isProject) File(file, FreeDesignProject.JSON_NAME).lastModified() else file.lastModified()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_free_design_gallery)
        MainMenuApply.attach(this, MenuTarget.FREE_DESIGN_UI)

        findViewById<ImageButton>(R.id.btnBackGallery).setOnClickListener {
            if (selectionMode) exitSelectionMode() else finish()
        }
        findViewById<ImageButton>(R.id.btnStartSelectionGallery).setOnClickListener { startSelectionMode() }
        findViewById<ImageButton>(R.id.btnSelectAllGallery).setOnClickListener { selectAll() }
        findViewById<ImageButton>(R.id.btnShareSelectedGallery).setOnClickListener { shareSelected() }
        findViewById<ImageButton>(R.id.btnDeleteSelectedGallery).setOnClickListener { confirmDeleteSelected() }

        adapter = Adapter(
            onOpen = { if (selectionMode) toggleSelection(it) else open(it) },
            onShare = { share(it.file) },
            onDelete = { confirmDelete(it) },
            onRename = { renameProject(it) },
            onToggle = { toggleSelection(it) },
            isSelectionMode = { selectionMode },
            isSelected = { selected.contains(it.key) },
            loadThumb = { item, view -> loadThumb(item, view) }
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

    override fun onDestroy() {
        executor.shutdownNow()
        cache.evictAll()
        super.onDestroy()
    }

    private fun reload() {
        val items = ArrayList<Item>()
        FreeDesignStore.listProjects(this).forEach { items.add(Item(it, true)) }
        FreeDesignStore.list(this).forEach { items.add(Item(it, false)) }
        items.sortByDescending { it.modified }
        val valid = items.map { it.key }.toSet()
        selected.retainAll(valid)
        adapter.submit(items)
        findViewById<TextView>(R.id.galleryEmpty).visibility =
            if (items.isEmpty()) View.VISIBLE else View.GONE
        updateSelectionUi()
    }

    private fun open(item: Item) {
        if (item.isProject) {
            setResult(RESULT_OK, Intent().putExtra(FreeDesignActivity.EXTRA_PROJECT, item.file.absolutePath))
            finish()
            return
        }
        try {
            startActivity(FreeDesignStore.viewIntent(this, item.file))
        } catch (_: Exception) {
            Toast.makeText(this, AppLang.t("برنامه‌ای برای نمایش این فایل پیدا نشد", "No app was found to show this file"), Toast.LENGTH_SHORT).show()
        }
    }

    private fun share(file: File) {
        try {
            startActivity(FreeDesignStore.shareIntent(this, file))
        } catch (_: Exception) {
            Toast.makeText(this, AppLang.t("اشتراک‌گذاری ممکن نشد", "Sharing wasn't possible"), Toast.LENGTH_SHORT).show()
        }
    }

    private fun startSelectionMode() {
        selectionMode = true
        adapter.setSelectionState(true)
        adapter.notifyDataSetChanged()
        updateSelectionUi()
    }

    private fun toggleSelection(item: Item) {
        if (!selectionMode) selectionMode = true
        if (!selected.add(item.key)) selected.remove(item.key)
        if (selected.isEmpty()) selectionMode = false
        adapter.setSelectionState(selectionMode)
        adapter.notifyDataSetChanged()
        updateSelectionUi()
    }

    private fun enterSelectionMode(item: Item) = toggleSelection(item)

    private fun exitSelectionMode() {
        selectionMode = false
        selected.clear()
        adapter.setSelectionState(false)
        adapter.notifyDataSetChanged()
        updateSelectionUi()
    }

    private fun selectAll() {
        val all = adapter.currentItems()
        if (selected.size == all.size) selected.clear()
        else all.forEach { selected.add(it.key) }
        selectionMode = selected.isNotEmpty()
        adapter.setSelectionState(selectionMode)
        adapter.notifyDataSetChanged()
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        val visible = if (selectionMode) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.gallerySelectionCount).apply {
            visibility = visible
            text = AppLang.t("انتخاب: ${selected.size}", "Selected: ${selected.size}")
        }
        findViewById<ImageButton>(R.id.btnStartSelectionGallery).visibility = if (selectionMode) View.GONE else View.VISIBLE
        findViewById<ImageButton>(R.id.btnSelectAllGallery).visibility = visible
        findViewById<ImageButton>(R.id.btnShareSelectedGallery).visibility =
            if (selectionMode && selected.isNotEmpty()) View.VISIBLE else View.GONE
        findViewById<ImageButton>(R.id.btnDeleteSelectedGallery).visibility =
            if (selectionMode && selected.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun confirmDelete(item: Item) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف طراحی", "Delete design"))
            .setMessage(if (item.isProject) AppLang.t("«${FreeDesignProject.getName(item.file)}» حذف شود؟", "Delete “${FreeDesignProject.getName(item.file)}”?")
            else AppLang.t("«${item.file.name}» حذف شود؟", "Delete “${item.file.name}”?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                val ok = if (item.isProject) item.file.deleteRecursively() else item.file.delete()
                if (ok) reload() else Toast.makeText(this, AppLang.t("حذف ناموفق بود", "Deleting failed"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun confirmDeleteSelected() {
        if (selected.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف چند طراحی", "Delete several designs"))
            .setMessage(AppLang.t("${selected.size} طراحی انتخاب شده است. همه حذف شوند؟", "${selected.size} designs are selected. Delete them all?"))
            .setPositiveButton(AppLang.t("حذف همه", "Delete all")) { _, _ ->
                var failed = 0
                selected.toList().forEach { path ->
                    val f = File(path)
                    if (f.isDirectory) { if (!f.deleteRecursively()) failed++ }
                    else if (!f.delete()) failed++
                }
                selected.clear()
                selectionMode = false
                reload()
                if (failed > 0) Toast.makeText(this, AppLang.t("$failed مورد حذف نشد", "$failed items weren't deleted"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun shareSelected() {
        val files = adapter.currentItems().filter { selected.contains(it.key) }
        if (files.isEmpty()) return
        try {
            val zip = FreeDesignStore.createShareArchive(this, files.map { it.file })
            startActivity(FreeDesignStore.shareIntent(this, zip))
        } catch (_: Exception) {
            Toast.makeText(this, AppLang.t("ساخت فایل اشتراک‌گذاری ممکن نشد", "Creating the share file wasn't possible"), Toast.LENGTH_SHORT).show()
        }
    }

    private fun renameProject(item: Item) {
        if (!item.isProject) return
        val input = android.widget.EditText(this).apply {
            setSingleLine(true)
            setText(FreeDesignProject.getName(item.file))
            setSelection(text.length)
            setPadding(16, 4, 16, 4)
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تغییر نام پروژه", "Rename project"))
            .setView(input)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                if (FreeDesignProject.rename(item.file, input.text.toString())) reload()
                else Toast.makeText(this, AppLang.t("تغییر نام انجام نشد", "Renaming failed"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun loadThumb(item: Item, view: ImageView) {
        val key = "${item.key}@${item.modified}"
        view.tag = key
        cache.get(key)?.let { view.setImageBitmap(it); return }
        view.setImageBitmap(null)
        executor.execute {
            val bmp = try { decodeThumb(item) } catch (_: Throwable) { null }
            mainHandler.post {
                if (isFinishing || isDestroyed || view.tag != key) return@post
                if (bmp != null) { cache.put(key, bmp); view.setImageBitmap(bmp) }
                else view.setImageResource(if (FreeDesignStore.isVideo(item.file))
                    android.R.drawable.ic_menu_slideshow else android.R.drawable.ic_menu_gallery)
            }
        }
    }

    private fun decodeThumb(item: Item): Bitmap? {
        val target = 220
        if (item.isProject) {
            val thumb = File(item.file, FreeDesignProject.THUMB_NAME)
            return if (thumb.exists()) decodeSampled(thumb.absolutePath, target) else null
        }
        return when (item.file.extension.lowercase(Locale.US)) {
            "png", "jpg", "jpeg", "webp", "gif" -> decodeSampled(item.file.absolutePath, target)
            "mp4", "webm" -> {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(item.file.absolutePath)
                    val frame = r.getFrameAtTime(0) ?: return null
                    val k = target / maxOf(frame.width, frame.height).toFloat()
                    if (k < 1f) {
                        val scaled = Bitmap.createScaledBitmap(frame,
                            (frame.width * k).toInt().coerceAtLeast(1),
                            (frame.height * k).toInt().coerceAtLeast(1), true)
                        if (scaled !== frame) frame.recycle()
                        scaled
                    } else frame
                } finally { try { r.release() } catch (_: Exception) {} }
            }
            else -> null
        }
    }

    private fun decodeSampled(path: String, target: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth / (sample * 2), bounds.outHeight / (sample * 2)) >= target) sample *= 2
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private class Adapter(
        private val onOpen: (Item) -> Unit,
        private val onShare: (Item) -> Unit,
        private val onDelete: (Item) -> Unit,
        private val onRename: (Item) -> Unit,
        private val onToggle: (Item) -> Unit,
        private val isSelectionMode: () -> Boolean,
        private val isSelected: (Item) -> Boolean,
        private val loadThumb: (Item, ImageView) -> Unit
    ) : RecyclerView.Adapter<Adapter.VH>() {
        private var items: List<Item> = emptyList()
        private var selection = false
        private val fmt = SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.US)

        fun submit(list: List<Item>) { items = list; notifyDataSetChanged() }
        fun currentItems(): List<Item> = items
        fun setSelectionState(value: Boolean) { selection = value }

        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val thumb: ImageView = view.findViewById(R.id.thumb)
            val name: TextView = view.findViewById(R.id.fileName)
            val meta: TextView = view.findViewById(R.id.fileMeta)
            val open: ImageButton = view.findViewById(R.id.btnOpen)
            val share: ImageButton = view.findViewById(R.id.btnShare)
            val rename: ImageButton = view.findViewById(R.id.btnRename)
            val delete: ImageButton = view.findViewById(R.id.btnDelete)
            val check: CheckBox = view.findViewById(R.id.itemCheck)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_free_design, parent, false))

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.name.text = if (item.isProject) FreeDesignProject.getName(item.file) else item.file.name
            holder.meta.text = if (item.isProject) {
                AppLang.t("پروژهٔ قابل ویرایش  ·  ${fmt.format(Date(item.modified))}", "Editable project  ·  ${fmt.format(Date(item.modified))}")
            } else {
                val kind = when (item.file.extension.lowercase(Locale.US)) {
                    "mp4", "webm" -> AppLang.t("فیلم", "Video"); "gif" -> AppLang.t("گیف", "GIF"); "webp" -> AppLang.t("WebP / استیکر", "WebP / sticker")
                    "jpg", "jpeg" -> "JPEG"
                    "psd" -> AppLang.t("PSD (فتوشاپ)", "PSD (Photoshop)"); "ai" -> AppLang.t("AI (ایلاستریتور)", "AI (Illustrator)"); else -> AppLang.t("عکس", "Photo")
                }
                AppLang.t("$kind  ·  ${(item.file.length() / 1024).coerceAtLeast(1)} کیلوبایت  ·  ${fmt.format(Date(item.modified))}", "$kind  ·  ${(item.file.length() / 1024).coerceAtLeast(1)} KB  ·  ${fmt.format(Date(item.modified))}")
            }
            holder.open.setImageResource(if (item.isProject) android.R.drawable.ic_menu_edit else android.R.drawable.ic_menu_view)
            holder.open.contentDescription = if (item.isProject) AppLang.t("ویرایش", "Edit") else AppLang.t("نمایش", "View")
            holder.share.visibility = if (selection) View.GONE else if (item.isProject) View.GONE else View.VISIBLE
            holder.delete.visibility = if (selection) View.GONE else View.VISIBLE
            holder.rename.visibility = if (!selection && item.isProject) View.VISIBLE else View.GONE
            holder.check.visibility = if (selection) View.VISIBLE else View.GONE
            holder.check.isChecked = isSelected(item)
            loadThumb(item, holder.thumb)

            holder.itemView.setOnClickListener { onOpen(item) }
            holder.itemView.setOnLongClickListener { onToggle(item); true }
            holder.open.setOnClickListener { onOpen(item) }
            holder.share.setOnClickListener { onShare(item) }
            holder.delete.setOnClickListener { onDelete(item) }
            holder.rename.setOnClickListener { onRename(item) }
            holder.check.setOnClickListener { onToggle(item) }
        }

        override fun getItemCount(): Int = items.size
    }
}
