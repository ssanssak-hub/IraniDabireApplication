package com.example.persianfontkeyboard.dictionary

/**
 * توکن Sec-MS-GEC نسخهٔ ۲ برای Microsoft Edge TTS.
 *
 * مایکروسافت از اکتبر ۲۰۲۶ توکن نسخهٔ ۱ (SHA-256 ساده) را با HTTP 403 رد می‌کند و توکنی به شکل
 * «‹۱۶ هگز CS64›-‹۶۴ هگز SHA-256 دست‌کاری‌شده›» می‌خواهد (همراه Sec-MS-GEC-Version=2-…).
 * این فایل پورت وفادار rany2/edge-tts (drm.py، generate_sec_ms_gec_v2) است و با توکن واقعی ثبت‌شده از
 * مرورگر Edge بایت‌به‌بایت راستی‌آزمایی شده است (آزمون NeuralTtsTest).
 *
 * همهٔ ثابت‌ها عمداً دست‌کاری‌شده‌اند؛ هرگز با SHA-256 استاندارد جایگزین نکنید و ثابت‌ها را «اصلاح» نکنید.
 * حسابِ ۳۲بیتی روی Long با ماسک انجام می‌شود؛ سرریز ۶۴بیتی بیت‌های پایین را تغییر نمی‌دهد.
 */
object EdgeGec {
    private const val M = 0xffffffffL
    private const val WIN_EPOCH = 11_644_473_600L

    private val INIT = longArrayOf(
        0x6a09e667L, 0xbb67ae85L, 0x3c6ef372L, 0xa54ff53aL, 0x510e527fL, 0x9b05688cL, 0x1f83d9abL, 0x5be0cd19L
    )
    private val STATE = longArrayOf(
        0xfd9fbea2L, 0x91243ce7L, 0xbe499094L, 0xcd2e1e0aL, 0x6c006f49L, 0x04bd35abL, 0xfeb0a7e4L, 0x03effbd2L
    )
    private val SCHED = longArrayOf(
        0xeb24bf9eL, 0x1558691fL, 0xa0c09ee2L, 0x0cfa32baL, 0xa622ee8cL, 0xd1dd9491L, 0xc0dd25a0L,
        0xf9e70ab6L, 0xf0c31573L, 0x7058ce4eL, 0x7188e606L, 0x00e5ab33L, 0xd258b060L, 0x72766564L
    )
    private val K = longArrayOf(
        0x428a2f98L, 0x71374491L, 0xb5c0fbcfL, 0xe9b5dba5L, 0x3956c25bL, 0x59f111f1L, 0x923f82a4L, 0xab1c5ed5L,
        0xd807aa98L, 0x12835b01L, 0x243185beL, 0x550c7dc3L, 0x72be5d74L, 0x80deb1feL, 0x9bdc06a7L, 0xc19bf174L,
        0xe49b69c1L, 0xefbe4786L, 0x0fc19dc6L, 0x240ca1ccL, 0x2de92c6fL, 0x4a7484aaL, 0x5cb0a9dcL, 0x76f988daL,
        0x983e5152L, 0xa831c66dL, 0xb00327c8L, 0xbf597fc7L, 0xc6e00bf3L, 0xd5a79147L, 0x06ca6351L, 0x14292967L,
        0x27b70a85L, 0x2e1b2138L, 0x4d2c6dfcL, 0x53380d13L, 0x650a7354L, 0x766a0abbL, 0x81c2c92eL, 0x92722c85L,
        0xa2bfe8a1L, 0xa81a664bL, 0xc24b8b70L, 0xc76c51a3L, 0xd192e819L, 0xd6990624L, 0xf40e3585L, 0x106aa070L,
        0x19a4c116L, 0x1e376c08L, 0x2748774cL, 0x34b0bcb5L, 0x391c0cb3L, 0x4ed8aa4aL, 0x5b9cca4fL, 0x682e6ff3L,
        0x748f82eeL, 0x78a5636fL, 0x84c87814L, 0x8cc70208L, 0x90befffaL, 0xa4506cebL, 0xbef9a3f7L, 0xc67178f2L
    )
    private const val ADJ = 0xc9dc06a7L
    private const val S0ADJ = 0x059c0b80L
    private const val S1ADJ = 0x000b92c0L

    private val CO = arrayOf(
        longArrayOf(0xe82e91b1L, 0xb32700d0L), longArrayOf(0x44de24c6L, 0x88dff51dL),
        longArrayOf(0x3beb65bcL, 0x29514038L), longArrayOf(0xc89c5933L, 0xb328cbdfL),
        longArrayOf(0x8d1ec211L, 0xd405b4d5L), longArrayOf(0x314ef5d5L, 0x26e55f3cL),
        longArrayOf(0xe92491b1L, 0x607801c6L), longArrayOf(0xf0a5b9d5L, 0x82b2c1fbL),
        longArrayOf(0x06064cf3L, 0xfa51a3daL), longArrayOf(0xda79fa60L, 0x207cc464L),
        longArrayOf(0xbed20560L, 0x3c3c74f3L), longArrayOf(0x89f9c9f8L, 0xd2d14b61L),
        longArrayOf(0x35fa38c6L, 0xbb04a2c1L), longArrayOf(0xcb49e3c6L, 0xc5626167L)
    )
    private const val FACTOR = 0x82893933L
    private const val ADJ0 = 0xf2f90b1aL
    private const val ADJ1 = 0x0b1a0000L

    private fun rol16(x: Long): Long {
        val v = x and M
        return ((v shl 16) or (v ushr 16)) and M
    }

    private fun rotr(v: Long, n: Int): Long = ((v ushr n) or (v shl (32 - n))) and M

    private fun s0(v: Long): Long = ((v ushr 7) xor (v shl 25) xor (v ushr 18) xor (v shl 14) xor (v ushr 3)) and M
    private fun s1(v: Long): Long = ((v ushr 17) xor (v shl 15) xor (v ushr 19) xor (v shl 13) xor (v ushr 10)) and M

    private fun rounds(st: LongArray, w: LongArray, first: Int): LongArray {
        var a = st[0]; var b = st[1]; var c = st[2]; var d = st[3]
        var e = st[4]; var f = st[5]; var g = st[6]; var h = st[7]
        for (i in first until 64) {
            val k = if (first == 14 && i == 14) ADJ else K[i]
            val t1 = h + (rotr(e, 6) xor rotr(e, 11) xor rotr(e, 25)) + (g xor (e and (f xor g))) + k + w[i]
            val t2 = (rotr(a, 2) xor rotr(a, 13) xor rotr(a, 22)) + ((a and b) or (c and (a or b)))
            h = g; g = f; f = e; e = (d + t1) and M
            d = c; c = b; b = a; a = (t1 + t2) and M
        }
        return longArrayOf(a, b, c, d, e, f, g, h)
    }

    private fun expand(w: LongArray, first: Int) {
        for (i in first until 64) w[i] = (s1(w[i - 2]) + w[i - 7] + s0(w[i - 15]) + w[i - 16]) and M
    }

    private fun init(data: ByteArray): LongArray {
        val w = LongArray(64)
        var x = 0L
        for (i in 0 until 3) x = (x shl 8) or (data[i].toLong() and 0xff)
        w[14] = x
        x = 0L
        for (i in 3 until 7) x = (x shl 8) or (data[i].toLong() and 0xff)
        w[15] = x
        for (i in 16 until 30) {
            var v = SCHED[i - 16]
            if (i - 2 >= 14) v += if (i == 16) (s1(w[i - 2]) xor S1ADJ) else s1(w[i - 2])
            if (i - 7 >= 14) v += w[i - 7]
            if (i - 15 >= 14) v += if (i == 29) (s0(w[i - 15]) xor S0ADJ) else s0(w[i - 15])
            w[i] = v and M
        }
        w[30] = (s1(w[28]) + w[23] + s0(w[15]) + w[14] + ADJ - K[14]) and M
        expand(w, 31)
        val wk = rounds(STATE, w, 14)
        return LongArray(8) { (INIT[it] + wk[it]) and M }
    }

    private fun sha(data: ByteArray): LongArray {
        val length = 57L + data.size
        val padLen = ((((55L - length) % 64) + 64) % 64).toInt()
        val restLen = data.size - 7
        val p = ByteArray(restLen + 1 + padLen + 8)
        System.arraycopy(data, 7, p, 0, restLen)
        p[restLen] = 0x80.toByte()
        val bits = length * 8
        for (i in 0 until 8) p[p.size - 1 - i] = (bits ushr (8 * i)).toByte()
        val st = init(data)
        var o = 0
        while (o < p.size) {
            val w = LongArray(64)
            for (j in 0 until 16) {
                val q = o + j * 4
                w[j] = ((p[q].toLong() and 0xff) shl 24) or ((p[q + 1].toLong() and 0xff) shl 16) or
                    ((p[q + 2].toLong() and 0xff) shl 8) or (p[q + 3].toLong() and 0xff)
            }
            expand(w, 16)
            val wk = rounds(st, w, 0)
            for (i in 0 until 8) st[i] = (st[i] + wk[i]) and M
            o += 64
        }
        return st
    }

    private fun bswap(v: Long): Long =
        ((v and 0xffL) shl 24) or ((v and 0xff00L) shl 8) or ((v ushr 8) and 0xff00L) or (v ushr 24)

    private fun cs64(data: ByteArray, state: LongArray): LongArray {
        val keyA = bswap(state[0]) or 1L
        val keyB = bswap(state[1]) or 1L
        val fac = longArrayOf((keyA * FACTOR) and M, (keyB * FACTOR) and M)
        val pre = ByteArray(data.size + 1)
        System.arraycopy(data, 0, pre, 1, data.size)
        var nw = (pre.size + 3) / 4
        if (nw % 2 == 1) nw++
        val total = 14 + nw
        val terms = LongArray(total)
        val offs = LongArray(total)
        for (i in 0 until 14) {
            terms[i] = (CO[i][0] * fac[i % 2]) and M
            offs[i] = CO[i][1]
        }
        for (i in 0 until nw) {
            var word = 0L
            for (b in 0 until 4) {
                val idx = i * 4 + b
                val by = if (idx < pre.size) (pre[idx].toLong() and 0xff) else 0L
                word = word or (by shl (8 * b))
            }
            var term = word * (if (i % 2 == 0) keyA else keyB)
            var off = rol16(word) * (if (i % 2 == 0) 0xef0569fbL else 0xc31713dbL)
            if (i == 0) {
                term += ADJ0 * fac[0]
                off += ADJ1
            }
            terms[14 + i] = term and M
            offs[14 + i] = off and M
        }
        var swapAcc = 0L
        var swapLast = 0L
        var st = 0L
        var acc = 0L
        var i = 0
        while (i < total) {
            val x = terms[i]
            val y = terms[i + 1]
            var t = rol16((offs[i] + x) and M)
            var q = (t * 0x76f50f34L) and M
            swapAcc += (rol16(q) * 0xc3efea97L + q) and M
            t = rol16((offs[i + 1] + y) and M)
            q = (t * 0x1881ce3cL) and M
            swapLast = (rol16(q) * 0x35bd1ec9L + q) and M
            swapAcc = (swapAcc + swapLast) and M
            st = (st * keyA + x) and M
            st = (rol16(st) * 0xcf98b111L) and M
            st = (rol16(st) * 0x87085b9fL) and M
            st = (rol16(st) * 0x12ceb96dL) and M
            st = (rol16(st) * 0x257e1d83L) and M
            acc += st
            t = (st * keyB + y) and M
            t = (rol16(t) * 0xa27416f5L) and M
            t = (rol16(t) * 0xd38396ffL) and M
            st = (rol16((rol16(t) * 0x7c932b89L) and M) * 0xbfa49f69L) and M
            acc = (acc + st) and M
            i += 2
        }
        return longArrayOf(swapLast xor st, swapAcc xor acc)
    }

    private fun hex8(v: Long): String = String.format(java.util.Locale.ROOT, "%08X", v and M)

    /** «‹16 هگز›-‹64 هگز›» برای بازهٔ ۵دقیقه‌ای که [unixSeconds] در آن است. */
    fun token(trustedClientToken: String, unixSeconds: Long): String {
        var ticks = unixSeconds + WIN_EPOCH
        ticks -= ticks % 300
        val data = ((ticks * 10_000_000L).toString() + trustedClientToken).toByteArray(Charsets.UTF_8)
        val st = sha(data)
        val c = cs64(data, st)
        val sb = StringBuilder(hex8(bswap(c[0]))).append(hex8(bswap(c[1]))).append('-')
        for (s in st) sb.append(hex8(s))
        return sb.toString()
    }
}
