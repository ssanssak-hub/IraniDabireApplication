package com.example.persianfontkeyboard

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class SubtitleLineAdapter(
    private val onEdit: (Int) -> Unit,
    private val onDelete: (Int) -> Unit
) : RecyclerView.Adapter<SubtitleLineAdapter.ViewHolder>() {

    private var items: List<SubtitleLine> = emptyList()

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val timeRange: TextView = view.findViewById(R.id.lineTimeRange)
        val text: TextView = view.findViewById(R.id.lineText)
        val btnDelete: ImageButton = view.findViewById(R.id.btnDeleteLine)
    }

    fun submitList(newItems: List<SubtitleLine>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_subtitle_line, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val line = items[position]
        holder.timeRange.text =
            "${AssSubtitleBuilder.formatForDisplay(line.startSeconds)} → ${AssSubtitleBuilder.formatForDisplay(line.endSeconds)}"
        holder.text.text = line.text
        holder.itemView.setOnClickListener { onEdit(position) }
        holder.btnDelete.setOnClickListener { onDelete(position) }
    }

    override fun getItemCount(): Int = items.size
}
