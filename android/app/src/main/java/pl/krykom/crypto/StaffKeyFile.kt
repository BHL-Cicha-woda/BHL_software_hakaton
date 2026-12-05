package pl.krykom.crypto

import java.security.KeyFactory
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.spec.PKCS8EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Staff private key file produced by tools/StaffKeyGen.java:
 * "KKSK1" | salt(16) | iv(12) | AES-256-GCM( rawPublic(64) | PKCS8 private key ), key = PBKDF2-SHA256(PIN, salt, 100k).
 */
object StaffKeyFile {
    private val MAGIC = "KKSK1".toByteArray()
    private const val ITERATIONS = 100_000

    class Decoded(val publicKey: ByteArray, val pkcs8: ByteArray) {
        fun privateKey(): PrivateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8))
        fun signer(): Signer = SoftwareSigner(privateKey(), publicKey)
    }

    private fun derive(pin: String, salt: ByteArray): SecretKeySpec {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val k = f.generateSecret(PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)).encoded
        return SecretKeySpec(k, "AES")
    }

    fun encrypt(publicKey: ByteArray, pkcs8: ByteArray, pin: String): ByteArray {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, derive(pin, salt), GCMParameterSpec(128, iv))
        return MAGIC + salt + iv + c.doFinal(publicKey + pkcs8)
    }

    /** Returns null when the file is invalid or the PIN is wrong. */
    fun decrypt(file: ByteArray, pin: String): Decoded? = try {
        require(file.copyOf(5).contentEquals(MAGIC))
        val salt = file.copyOfRange(5, 21)
        val iv = file.copyOfRange(21, 33)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, derive(pin, salt), GCMParameterSpec(128, iv))
        val plain = c.doFinal(file.copyOfRange(33, file.size))
        Decoded(plain.copyOf(64), plain.copyOfRange(64, plain.size))
    } catch (e: Exception) {
        null
    }
}
