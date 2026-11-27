package com.example.persianfontkeyboard.library.presentation

import com.example.persianfontkeyboard.library.domain.model.PdfSource
import java.util.Locale
import com.example.persianfontkeyboard.AppLang

fun formatSize(bytes: Long): String = when {
    bytes <= 0L -> AppLang.t("حجم نامشخص", "Unknown size")
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

fun PdfSource.label(): String = when (this) {
    PdfSource.LOCAL -> AppLang.t("از گوشی", "From phone")
    PdfSource.LINK -> AppLang.t("لینک", "Link")
    PdfSource.GITHUB -> AppLang.t("گیت‌هاب", "GitHub")
    PdfSource.BUILTIN -> AppLang.t("داخلی اپلیکیشن", "Built-in")
}
