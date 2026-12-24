package com.example.persianfontkeyboard.dictionary.vr

/** شخصیت‌های تاریخی: مدل سه‌بعدی ساده، رو به -Z و پا روی مبدأ. چهره‌ها برداشت هنری‌اند. */
internal enum class VrHero(val title: String, val robe: Int, val trim: Int, val hair: Int, val beard: Float) {
    CYRUS("کوروش بزرگ", 0xD9C9A0, 0x6B2A7A, 0x4A2E1C, 0.20f),
    DARIUS("داریوش", 0x1F3A7A, 0xD4AF37, 0x17110D, 0.34f),
    SURENA("سورنا", 0x7A4A32, 0xB58B45, 0x1C130E, 0.10f),
    NADER("نادرشاه", 0x8E1F1F, 0xD4AF37, 0x120D0A, 0.30f),
    REZA("رضا شاه", 0x5C5B3C, 0xB09A55, 0x55504A, 0f);
}

internal object VrCharacters {
    /** مانع ویترین استوانهٔ کوروش: بازیکن از نزدیک‌ترین ضلع بیرون رانده می‌شود. */
    fun pushOutOfCase(x: Float, z: Float): FloatArray {
        val x0 = 1.4f; val x1 = 3.4f; val z0 = 6.3f; val z1 = 7.7f
        if (x <= x0 || x >= x1 || z <= z0 || z >= z1) return floatArrayOf(x, z)
        val near = minOf(x - x0, x1 - x, z - z0, z1 - z)
        return when (near) {
            x - x0 -> floatArrayOf(x0, z)
            x1 - x -> floatArrayOf(x1, z)
            z - z0 -> floatArrayOf(x, z0)
            else -> floatArrayOf(x, z1)
        }
    }

    fun mesh(h: VrHero): FloatArray {
        val m = VrMeshBuilder()
        fun box(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, c: Int) =
            m.box(x, y, z, sx, sy, sz, rgbF(c, 0), rgbF(c, 1), rgbF(c, 2))
        fun tube(y: Float, r: Float, len: Float, c: Int, x: Float = 0f) {
            m.cylinder(x, y, 0f, r, len, 1, 16, rgbF(c, 0), rgbF(c, 1), rgbF(c, 2))
            m.disc(x, y + len, 0f, 0f, r, 16, rgbF(c, 0), rgbF(c, 1), rgbF(c, 2))
        }
        val skin = 0xC68E6A
        val robed = h == VrHero.CYRUS || h == VrHero.DARIUS
        val boot = if (h == VrHero.REZA) 0x1A120C else 0x4A3020
        for (s in floatArrayOf(-0.11f, 0.11f)) {
            box(s, 0.05f, -0.05f, 0.15f, 0.1f, 0.27f, boot)
            tube(0.08f, 0.075f, 0.42f, boot, s)
            tube(0.48f, 0.09f, 0.42f, h.robe, s)
        }
        // تنه: دامن چین‌دار برای هخامنشیان، نیم‌تنه برای دیگران
        val hem = if (robed) 0.18f else 0.62f
        for (i in 0 until 5) tube(hem + i * (0.92f - hem) / 5, 0.29f - i * 0.022f, (0.92f - hem) / 5, h.robe)
        tube(0.92f, 0.2f, 0.52f, h.robe)
        tube(0.92f, 0.21f, 0.08f, h.trim)                       // کمربند
        box(0f, 1.38f, 0f, 0.56f, 0.14f, 0.27f, h.robe)         // شانه
        box(0f, 1.2f, -0.2f, 0.07f, 0.45f, 0.02f, h.trim)
        for (s in floatArrayOf(-0.31f, 0.31f)) {
            tube(0.92f, 0.065f, 0.5f, h.robe, s)
            tube(0.92f, 0.072f, 0.07f, h.trim, s)
            tube(0.81f, 0.05f, 0.11f, skin, s)
        }
        if (h != VrHero.SURENA) box(0f, 0.95f, 0.23f, 0.5f, 0.95f, 0.04f, h.trim)     // شنل
        else for (i in 0 until 6) tube(1.02f + i * 0.065f, 0.213f, 0.02f, h.trim)     // زره پولکی
        // گردن و سر گرد
        tube(1.44f, 0.07f, 0.08f, skin)
        listOf(0.09f, 0.125f, 0.14f, 0.14f, 0.125f, 0.095f).forEachIndexed { i, r -> tube(1.50f + i * 0.045f, r, 0.045f, skin) }
        for (s in floatArrayOf(-0.052f, 0.052f)) {
            box(s, 1.66f, -0.14f, 0.045f, 0.022f, 0.012f, 0xEDE6DA)
            box(s, 1.66f, -0.148f, 0.018f, 0.02f, 0.008f, 0x22140C)
            box(s, 1.69f, -0.142f, 0.065f, 0.016f, 0.015f, h.hair)
        }
        box(0f, 1.63f, -0.152f, 0.035f, 0.07f, 0.035f, skin)
        box(0f, 1.583f, -0.14f, if (h == VrHero.REZA) 0.13f else 0.11f, 0.025f, 0.03f, h.hair)   // سبیل
        box(0f, 1.557f, -0.132f, 0.055f, 0.012f, 0.01f, 0x8E4A3C)
        if (h.beard > 0f) for (i in 0 until 4) {
            box(0f, 1.535f - i * h.beard / 4, -0.11f - i * 0.012f, 0.17f - i * 0.018f, h.beard / 4, 0.06f, h.hair)
        }
        box(0f, 1.62f, 0.09f, if (h == VrHero.SURENA) 0.4f else 0.27f, 0.2f, 0.12f, h.hair)      // موی پشت
        when (h) {
            VrHero.CYRUS -> { tube(1.73f, 0.145f, 0.09f, h.trim); tube(1.75f, 0.15f, 0.035f, 0xD4AF37) }
            VrHero.DARIUS -> {
                tube(1.73f, 0.15f, 0.15f, h.trim)
                for (i in -2..2) box(i * 0.058f, 1.905f, -0.12f, 0.035f, 0.055f, 0.04f, h.trim)
            }
            VrHero.SURENA -> { tube(1.73f, 0.125f, 0.05f, h.hair); tube(1.72f, 0.147f, 0.025f, h.trim) }
            VrHero.NADER -> {
                tube(1.73f, 0.15f, 0.12f, h.robe); tube(1.76f, 0.155f, 0.03f, h.trim)
                for (s in floatArrayOf(-0.08f, 0.08f)) box(s, 1.91f, 0f, 0.08f, 0.13f, 0.18f, h.robe)
                box(0f, 1.87f, -0.15f, 0.03f, 0.14f, 0.02f, h.trim)        // جقه
            }
            VrHero.REZA -> {
                tube(1.73f, 0.145f, 0.11f, h.robe); tube(1.74f, 0.15f, 0.035f, 0x7A1F1F)
                box(0f, 1.735f, -0.17f, 0.22f, 0.018f, 0.09f, 0x1A120C)    // لبهٔ کلاه
                box(0f, 1.81f, -0.15f, 0.04f, 0.05f, 0.01f, h.trim)
                for (i in 0 until 4) box(0f, 1.05f + i * 0.1f, -0.215f, 0.028f, 0.028f, 0.015f, h.trim)
            }
        }
        return m.toArray()
    }
}
