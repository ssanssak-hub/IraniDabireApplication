package com.example.persianfontkeyboard.glyphrender

import android.content.Context
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * کش «امضای شکل» واژه‌های فرهنگ روی دیسک؛ تا جست‌وجوی شکلی از بار دوم به بعد دوباره آنها را رندر نکند.
 * با هر به‌روزرسانی برنامه (ممکن است فونت عوض شود) کش خودکار بی‌اعتبار می‌شود.
 */
object ShapeSigCache {
    private const val VERSION = 3
    private const val MAX_PER_SCRIPT = 8000
    private const val Q = 8000f

    private val lock = Any()
    private val mem = HashMap<String, HashMap<String, GlyphCompare.Entry>>()
    private val loaded = HashSet<String>()
    private val dirty = HashSet<String>()

    private fun file(ctx: Context, id: String) = File(ctx.applicationContext.filesDir, "shape_sig_${id.filter { it.isLetterOrDigit() || it == '_' }}.bin")

    private fun stamp(ctx: Context): Long = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime
    } catch (_: Throwable) { 0L }

    private fun ensure(ctx: Context, id: String): HashMap<String, GlyphCompare.Entry> {
        mem[id]?.let { if (id in loaded) return it }
        val map = mem.getOrPut(id) { HashMap() }
        loaded.add(id)
        try {
            val f = file(ctx, id)
            if (f.isFile) {
                DataInputStream(BufferedInputStream(FileInputStream(f))).use { d ->
                    if (d.readInt() == VERSION && d.readLong() == stamp(ctx)) {
                        val n = d.readInt()
                        repeat(n) {
                            val text = d.readUTF()
                            val aspect = d.readFloat()
                            val c = d.readShort().toInt()
                            val pts = FloatArray(c * 2) { d.readShort() / Q }
                            val sig = com.example.persianfontkeyboard.handwriting.ShapeSig(pts, aspect, 1)
                            map[text] = GlyphCompare.Entry(sig, com.example.persianfontkeyboard.handwriting.ShapeMatcher.density(sig))
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            map.clear()
        }
        return map
    }

    fun get(ctx: Context, scriptId: String, text: String): GlyphCompare.Entry? = synchronized(lock) { ensure(ctx, scriptId)[text] }

    fun put(ctx: Context, scriptId: String, text: String, e: GlyphCompare.Entry) = synchronized(lock) {
        val m = ensure(ctx, scriptId)
        if (m.size >= MAX_PER_SCRIPT && text !in m) return@synchronized
        m[text] = e
        dirty.add(scriptId)
    }

    /** تغییرهای تازه را روی دیسک می‌نویسد (روی نخ پس‌زمینه صدا بزنید). */
    fun flush(ctx: Context) {
        val app = ctx.applicationContext
        val work = synchronized(lock) {
            val ids = dirty.toList(); dirty.clear()
            ids.map { it to HashMap(mem[it] ?: HashMap()) }
        }
        for ((id, m) in work) {
            try {
                DataOutputStream(BufferedOutputStream(FileOutputStream(file(app, id)))).use { d ->
                    d.writeInt(VERSION); d.writeLong(stamp(app)); d.writeInt(m.size)
                    for ((t, e) in m) {
                        d.writeUTF(t); d.writeFloat(e.sig.aspect)
                        d.writeShort(e.sig.count)
                        for (v in e.sig.pts) d.writeShort((v * Q).toInt().coerceIn(-32000, 32000))
                    }
                }
            } catch (_: Throwable) { }
        }
    }

    fun clear(ctx: Context) = synchronized(lock) {
        mem.clear(); loaded.clear(); dirty.clear()
        ctx.applicationContext.filesDir.listFiles { f -> f.name.startsWith("shape_sig_") }?.forEach { it.delete() }
    }
}
