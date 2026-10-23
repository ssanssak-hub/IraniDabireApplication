package com.example.persianfontkeyboard.library.presentation

import com.example.persianfontkeyboard.library.domain.model.PdfSource
import java.util.Locale

fun formatSize(bytes: Long): String = when {
    bytes <= 0L -> "حجم نامشخص"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

fun PdfSource.label(): String = when (this) {
    PdfSource.LOCAL -> "از گوشی"
    PdfSource.LINK -> "لینک"
    PdfSource.GITHUB -> "گیت‌هاب"
}
