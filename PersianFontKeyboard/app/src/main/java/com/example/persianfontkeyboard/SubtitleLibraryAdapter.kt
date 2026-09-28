package com.example.persianfontkeyboard
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.*
class SubtitleLibraryAdapter(context:Context,private val files:List<java.io.File>):ArrayAdapter<java.io.File>(context,0,files){
 override fun getView(position:Int,convertView:View?,parent:ViewGroup):View{ val v=convertView?:LayoutInflater.from(context).inflate(R.layout.item_subtitle_library,parent,false); val f=files[position]; v.findViewById<TextView>(R.id.libraryFileName).text=PersianDigits.toPersian(f.nameWithoutExtension); v.findViewById<TextView>(R.id.libraryFileDate).text=PersianDigits.toPersian(SimpleDateFormat("yyyy/MM/dd - HH:mm",Locale.US).format(Date(f.lastModified()))); return v }
}
