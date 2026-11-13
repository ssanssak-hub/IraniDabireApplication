package com.example.persianfontkeyboard

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File
import java.util.Locale

/** یک فایل فونت که روی گوشی پیدا شده؛ یا [file] دارد (مسیر مستقیم) یا [uri] (پوشهٔ انتخاب‌شده با SAF). */
data class PhoneFont(
    val name: String,
    val group: String,
    val file: File?,
    val uri: Uri?
)

/**
 * پیدا کردن فونت‌های موجود در گوشی:
 *  1) پوشه‌ای که کاربر یک بار انتخاب کرده (مثلاً پوشهٔ Fonts) — روی همهٔ نسخه‌های اندروید جواب می‌دهد
 *     و دسترسی آن ماندگار ذخیره می‌شود.
 *  2) پوشه‌های معمول Fonts / fonts در حافظهٔ گوشی (روی اندروید ۱۱ به بالا معمولاً بدون انتخاب پوشه دیده نمی‌شوند).
 *  3) فونت‌های سیستم گوشی (/system/fonts) که همیشه قابل خواندن‌اند.
 */
object PhoneFonts {
    val GROUP_CHOSEN: String get() = AppLang.t("پوشهٔ انتخاب‌شده", "Chosen folder")
    val GROUP_STORAGE: String get() = AppLang.t("پوشهٔ Fonts حافظهٔ گوشی", "The phone's Fonts folder")
    val GROUP_SYSTEM: String get() = AppLang.t("فونت‌های سیستم گوشی", "Phone system fonts")

    private const val PREFS = "font_prefs"
    private const val KEY_TREE = "phone_fonts_tree_uri"
    private const val MAX_ITEMS = 700
    private const val MAX_DEPTH = 3

    fun savedTreeUri(context: Context): Uri? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TREE, null)?.let { Uri.parse(it) }

    fun saveTreeUri(context: Context, uri: Uri?) {
        val e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (uri == null) e.remove(KEY_TREE) else e.putString(KEY_TREE, uri.toString())
        e.apply()
    }

    /** این تابع باید در یک ترد پس‌زمینه صدا زده شود. */
    fun scan(context: Context): List<PhoneFont> {
        val result = ArrayList<PhoneFont>()
        val seen = HashSet<String>()

        // ۱) پوشهٔ انتخاب‌شده توسط کاربر
        val tree = savedTreeUri(context)
        if (tree != null) {
            try {
                val rootId = DocumentsContract.getTreeDocumentId(tree)
                walk(context, tree, rootId, 0, result)
            } catch (_: Exception) {
            }
        }

        // ۲) پوشه‌های معمول فونت در حافظهٔ گوشی
        @Suppress("DEPRECATION")
        val root: File? = try { Environment.getExternalStorageDirectory() } catch (_: Exception) { null }
        if (root != null) {
            val candidates = listOf(
                "Fonts", "fonts", "Font", "font",
                "Download/Fonts", "Download/fonts", "Documents/Fonts", "Documents/fonts"
            )
            for (rel in candidates) {
                addDirectory(File(root, rel), GROUP_STORAGE, result, seen)
            }
        }

        // ۳) فونت‌های سیستم
        for (path in listOf("/system/fonts", "/system/font", "/product/fonts", "/system_ext/fonts", "/vendor/fonts")) {
            addDirectory(File(path), GROUP_SYSTEM, result, seen)
        }

        return result.sortedWith(
            compareBy<PhoneFont>({ groupOrder(it.group) }, { it.name.lowercase(Locale.ROOT) })
        )
    }

    private fun groupOrder(group: String): Int = when (group) {
        GROUP_CHOSEN -> 0
        GROUP_STORAGE -> 1
        else -> 2
    }

    private fun addDirectory(dir: File, group: String, out: MutableList<PhoneFont>, seen: MutableSet<String>) {
        try {
            if (!dir.isDirectory) return
            val files = dir.listFiles() ?: return
            for (f in files) {
                if (out.size >= MAX_ITEMS) return
                if (f.isFile && f.canRead() && FontManager.isFontName(f.name) && seen.add(f.absolutePath)) {
                    out.add(PhoneFont(f.name, group, f, null))
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun walk(context: Context, tree: Uri, docId: String, depth: Int, out: MutableList<PhoneFont>) {
        if (depth > MAX_DEPTH || out.size >= MAX_ITEMS) return
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val cursor = try {
            context.contentResolver.query(children, cols, null, null, null)
        } catch (_: Exception) {
            null
        } ?: return
        val subDirs = ArrayList<String>()
        cursor.use { c ->
            while (c.moveToNext()) {
                if (out.size >= MAX_ITEMS) break
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                val mime = c.getString(2) ?: ""
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    subDirs.add(id)
                } else if (FontManager.isFontName(name)) {
                    out.add(PhoneFont(name, GROUP_CHOSEN, null, DocumentsContract.buildDocumentUriUsingTree(tree, id)))
                }
            }
        }
        for (sub in subDirs) walk(context, tree, sub, depth + 1, out)
    }

    /** فونت پیداشده را به حافظهٔ برنامه کپی و به‌عنوان فونت استودیوها انتخاب می‌کند. */
    fun importFont(context: Context, font: PhoneFont): FontManager.ImportResult {
        val f = font.file
        if (f != null) return FontManager.importFont(context, f)
        val u = font.uri ?: return FontManager.ImportResult.Failure(AppLang.t("فایل پیدا نشد", "File not found"))
        return FontManager.importFont(context, u)
    }
}
