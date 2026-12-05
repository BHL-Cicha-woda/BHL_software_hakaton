package pl.krykom.proto

import java.nio.ByteBuffer
import java.security.MessageDigest

/** Personal codes: first 8 bytes of SHA-256(raw public key), shown in Crockford base32. */
object Codes {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    fun fromPublicKey(raw: ByteArray): Long =
        ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(raw), 0, 8).long

    /** 64 bits -> 13 base32 chars, grouped as XXXX-XXXX-XXXXX. */
    fun format(code: Long): String {
        val sb = StringBuilder()
        for (i in 12 downTo 0) {
            val shift = i * 5
            val v = if (shift >= 64) 0 else ((code ushr shift) and 0x1F).toInt()
            sb.append(ALPHABET[v])
        }
        val s = sb.toString()
        return "${s.substring(0, 4)}-${s.substring(4, 8)}-${s.substring(8)}"
    }

    fun parse(text: String): Long? {
        val clean = text.uppercase().filter { it != '-' && !it.isWhitespace() }
            .replace('O', '0').replace('I', '1').replace('L', '1')
        if (clean.length != 13) return null
        var v = 0L
        for (c in clean) {
            val d = ALPHABET.indexOf(c)
            if (d < 0) return null
            v = (v shl 5) or d.toLong()
        }
        // First char carries only 4 significant bits (13*5 = 65).
        if (ALPHABET.indexOf(clean[0]) > 15) return null
        return v
    }

    /** 4-byte short hash put into BLE advertising to recognise neighbours. */
    fun shortHash(code: Long): Int = (code ushr 32).toInt()
}
