package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.RadioButton
import android.widget.TextView

/**
 * هر ردیف، اسم فونت را با فونت خودش نشان می‌دهد تا کاربر قبل از انتخاب،
 * شکل واقعی فونت را ببیند.
 */
class FontListAdapter(
    context: Context,
    private val fontFiles: List<String>,
    private var selectedFile: String
) : ArrayAdapter<String>(context, 0, fontFiles) {

    private val typefaceCache = mutableMapOf<String, Typeface?>()

    fun setSelected(file: String) {
        selectedFile = file
        notifyDataSetChanged()
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: LayoutInflater.from(context)
            .inflate(R.layout.item_font_choice, parent, false)

        val fileName = fontFiles[position]
        val nameText = view.findViewById<TextView>(R.id.fontNameText)
        val radio = view.findViewById<RadioButton>(R.id.radioSelected)

        nameText.text = FontManager.displayName(fileName)
        nameText.typeface = typefaceCache.getOrPut(fileName) {
            try {
                Typeface.createFromAsset(context.assets, "fonts/$fileName")
            } catch (e: Exception) {
                null
            }
        } ?: Typeface.DEFAULT

        radio.isChecked = (fileName == selectedFile)

        return view
    }
}
