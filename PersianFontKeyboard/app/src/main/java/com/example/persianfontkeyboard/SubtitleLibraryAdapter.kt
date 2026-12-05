package com.example.persianfontkeyboard
import android.content.Context
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageButton
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.*

class SubtitleLibraryAdapter(
    context: Context,
    private val files: List<java.io.File>,
    private val downloaded: Set<java.io.File>,
    private val onView: (java.io.File) -> Unit,
    private val onShare: (java.io.File) -> Unit,
    private val onDelete: (java.io.File) -> Unit
) : ArrayAdapter<java.io.File>(context, 0, files) {
    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val v = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_subtitle_library, parent, false)
        val f = files[position]
        v.findViewById<TextView>(R.id.libraryFileName).text = (if (f in downloaded) "⬇ " else "") + PersianDigits.toPersian(f.nameWithoutExtension)
        val date = SimpleDateFormat("yyyy/MM/dd - HH:mm", Locale.US).format(Date(f.lastModified()))
        val size = try { Formatter.formatShortFileSize(context, f.length()) } catch (_: Exception) { "" }
        v.findViewById<TextView>(R.id.libraryFileDate).text = PersianDigits.toPersian(if (size.isEmpty()) date else "$date  •  $size")
        v.findViewById<ImageButton>(R.id.btnLibraryView).setOnClickListener { onView(f) }
        v.findViewById<ImageButton>(R.id.btnLibraryShare).setOnClickListener { onShare(f) }
        v.findViewById<ImageButton>(R.id.btnLibraryDelete).setOnClickListener { onDelete(f) }
        return v
    }
}
