package pl.krykom.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.spec.ECGenParameterSpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

/** The personal key pair lives in Android Keystore and never leaves the phone. */
class KeystoreSigner private constructor(private val privateKey: PrivateKey, override val publicKey: ByteArray) : Signer {
    override val code: Long = pl.krykom.proto.Codes.fromPublicKey(publicKey)
    override fun sign(data: ByteArray): ByteArray = EcKeys.signRaw(privateKey, data)

    companion object {
        private const val ALIAS = "krykom_personal"

        fun load(): KeystoreSigner? {
            val ks = keyStore()
            val key = ks.getKey(ALIAS, null) as? PrivateKey ?: return null
            return KeystoreSigner(key, EcKeys.rawPublic(ks.getCertificate(ALIAS).publicKey))
        }

        fun create(): KeystoreSigner {
            val g = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
            g.initialize(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build()
            )
            g.generateKeyPair()
            return load()!!
        }

        fun loadOrCreate() = load() ?: create()
    }
}

/**
 * Staff private key imported from the PIN-protected file. Stored on disk wrapped with an
 * AES-GCM key from Android Keystore, so a copied app folder is useless on another phone.
 */
class StaffKeyStore(ctx: Context, private val expectedPublicKey: ByteArray) {
    private val file = File(ctx.filesDir, "staff_key.wrapped")
    private val wrapAlias = "krykom_staff_wrap"

    private fun wrapKey(): SecretKey {
        val ks = keyStore()
        (ks.getKey(wrapAlias, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder(wrapAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return g.generateKey()
    }

    /** Returns an error message or null on success. */
    fun import(fileBytes: ByteArray, pin: String): String? {
        val dec = StaffKeyFile.decrypt(fileBytes, pin) ?: return "Zły PIN albo uszkodzony plik klucza"
        if (!dec.publicKey.contentEquals(expectedPublicKey)) return "Ten klucz nie należy do sztabu wbudowanego w aplikację"
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, wrapKey())
        file.writeBytes(c.iv + c.doFinal(dec.pkcs8))
        return null
    }

    fun load(): Signer? = try {
        val bytes = file.readBytes()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, bytes.copyOf(12)))
        val pkcs8 = c.doFinal(bytes.copyOfRange(12, bytes.size))
        StaffKeyFile.Decoded(expectedPublicKey, pkcs8).signer()
    } catch (e: Exception) {
        null
    }

    fun clear() { file.delete() }
}
