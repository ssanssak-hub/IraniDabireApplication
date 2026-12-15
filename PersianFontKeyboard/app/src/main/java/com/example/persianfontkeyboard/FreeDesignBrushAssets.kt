package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory

/** Assets اختصاصی قلم‌های منتقل‌شده از KidsDoodle. */
object FreeDesignBrushAssets {
    @Volatile private var tileBitmap: Bitmap? = null

    fun init(context: Context) {
        // فونت حروف اوستایی برای «قلم هوشمند اوستایی»
        runCatching { FreeDesignPensAvestan.init(context) }
        // اتصال «سامانه قلم نوری» به بوم طراحی آزاد (بی‌خطر و چندباره‌قابل‌فراخوانی؛ بیرون از طراحی آزاد اثری ندارد)
        runCatching { FreeDesignStylus.attach(context) }
        if (tileBitmap != null) return
        synchronized(this) {
            if (tileBitmap == null) {
                tileBitmap = context.applicationContext.assets.open("kidsdoodle/tile/tile_0001.jpg").use {
                    BitmapFactory.decodeStream(it)
                }
            }
        }
    }

    fun tile(): Bitmap? = tileBitmap
}
