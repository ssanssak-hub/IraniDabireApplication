package com.example.persianfontkeyboard.stylus

/** رسم قرینه (آینه‌ای): هر خط، هم‌زمان در جاهای آینه‌شده هم کشیده می‌شود. */
enum class SymmetryMode {
    NONE, VERTICAL, HORIZONTAL, QUAD;

    /** آینه‌های اضافه بر خطِ اصلی: (آینهٔ چپ‌وراست، آینهٔ بالاوپایین). */
    fun mirrors(): List<Pair<Boolean, Boolean>> = when (this) {
        NONE -> emptyList()
        VERTICAL -> listOf(true to false)
        HORIZONTAL -> listOf(false to true)
        QUAD -> listOf(true to false, false to true, true to true)
    }

    fun next(): SymmetryMode = values()[(ordinal + 1) % values().size]
}

fun mirrorCoord(v: Float, size: Float, flip: Boolean): Float = if (flip) size - v else v
