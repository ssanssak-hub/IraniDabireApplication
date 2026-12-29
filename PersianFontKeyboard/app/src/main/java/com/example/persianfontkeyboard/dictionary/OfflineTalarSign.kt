package com.example.persianfontkeyboard.dictionary

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/**
 * امضای پیام‌های تالار آفلاین (ECDSA P-256).
 * اولین کلیدی که از یک شناسه دیده شود به آن شناسه سنجاق می‌شود؛ پس از آن پیام بی‌امضا یا با کلید دیگر رد می‌شود.
 */
object OfflineTalarSign {
    fun newKeys(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

    fun unhex(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    fun privateKey(h: String): PrivateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(unhex(h)))

    private fun publicKey(h: String): PublicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(unhex(h)))

    /** متن امضاشده: همهٔ محتوای پیام جز شمارندهٔ پرش و خود امضا. */
    private fun body(m: OfflineMsg): ByteArray = OfflineTalarProtocol.encode(m.copy(hop = 0, pk = "", sg = ""))

    fun sign(m: OfflineMsg, priv: PrivateKey, pub: String, now: Long): OfflineMsg {
        // همان شکلی که گیرنده می‌خواند امضا و فرستاده می‌شود
        val n = OfflineTalarProtocol.decode(OfflineTalarProtocol.encode(m.copy(pk = "", sg = "")), now)?.copy(hop = m.hop) ?: m
        val s = Signature.getInstance("SHA256withECDSA")
        s.initSign(priv)
        s.update(body(n))
        return n.copy(pk = pub, sg = hex(s.sign()))
    }

    /** آیا امضای پیام با کلید همراهش می‌خواند؟ */
    fun verify(m: OfflineMsg): Boolean = try {
        val s = Signature.getInstance("SHA256withECDSA")
        s.initVerify(publicKey(m.pk))
        s.update(body(m))
        s.verify(unhex(m.sg))
    } catch (_: Exception) {
        false
    }

    /** [pinned] کلیدی است که قبلاً از این فرستنده دیده شده (یا null). */
    fun allowed(m: OfflineMsg, pinned: String?): Boolean =
        if (m.sg.isEmpty()) pinned == null else (pinned == null || pinned == m.pk) && verify(m)
}
