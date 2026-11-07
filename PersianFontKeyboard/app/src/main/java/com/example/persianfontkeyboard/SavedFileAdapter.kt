package com.example.persianfontkeyboard

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.DiffUtil
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SavedFileAdapter(
    private val onOpen: (File) -> Unit,
    private val onShare: (File) -> Unit,
    private val onDelete: (File) -> Unit,
    /** فقط برای PDFها داده می‌شود؛ null یعنی دکمهٔ تغییر نام نمایش داده نشود. */
    private val onRename: ((File) -> Unit)? = null,
    /** آیکون چاپ؛ null یعنی نمایش داده نشود. */
    private val onPrint: ((File) -> Unit)? = null
) : RecyclerView.Adapter<SavedFileAdapter.ViewHolder>() {

    private var items: List<File> = emptyList()
    private val dateFormat = SimpleDateFormat("yyyy/MM/dd - HH:mm", Locale.US)

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.fileName)
        val date: TextView = view.findViewById(R.id.fileDate)
        val btnOpen: ImageButton = view.findViewById(R.id.btnOpenFile)
        val btnShare: ImageButton = view.findViewById(R.id.btnShareFile)
        val btnDelete: ImageButton = view.findViewById(R.id.btnDeleteFile)
        val btnRename: ImageButton = view.findViewById(R.id.btnRenameFile)
        val btnPrint: ImageButton = view.findViewById(R.id.btnPrintFile)
    }

    fun submitList(newItems: List<File>) {
        val oldItems = items
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldItems.size
            override fun getNewListSize() = newItems.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                oldItems[oldItemPosition].absolutePath == newItems[newItemPosition].absolutePath
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                val a = oldItems[oldItemPosition]
                val b = newItems[newItemPosition]
                return a.lastModified() == b.lastModified() && a.length() == b.length()
            }
        })
        items = newItems.toList()
        diff.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_saved_file, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val file = items[position]
        holder.name.text = file.name
        holder.date.text = dateFormat.format(Date(file.lastModified()))
        holder.btnOpen.setOnClickListener { onOpen(file) }
        holder.btnShare.setOnClickListener { onShare(file) }
        holder.btnDelete.setOnClickListener { onDelete(file) }
        val rename = onRename
        holder.btnRename.visibility = if (rename != null) View.VISIBLE else View.GONE
        holder.btnRename.setOnClickListener { rename?.invoke(file) }
        val print = onPrint
        holder.btnPrint.visibility = if (print != null) View.VISIBLE else View.GONE
        holder.btnPrint.setOnClickListener { print?.invoke(file) }
    }

    override fun getItemCount(): Int = items.size
}
