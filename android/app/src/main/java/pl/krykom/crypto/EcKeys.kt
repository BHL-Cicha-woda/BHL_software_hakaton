package pl.krykom.crypto

import pl.krykom.proto.Codes
import pl.krykom.proto.MeshMessage
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec

/** ECDSA P-256 helpers. Public keys travel as raw X||Y (64 B), signatures as raw r||s (64 B). */
object EcKeys {
    private val params: ECParameterSpec by lazy {
        val p = AlgorithmParameters.getInstance("EC")
        p.init(ECGenParameterSpec("secp256r1"))
        p.getParameterSpec(ECParameterSpec::class.java)
    }

    fun generate(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    fun rawPublic(key: PublicKey): ByteArray {
        val w = (key as ECPublicKey).w
        return to32(w.affineX) + to32(w.affineY)
    }

    fun publicFromRaw(raw: ByteArray): PublicKey {
        require(raw.size == 64) { "public key must be 64 bytes" }
        val point = ECPoint(BigInteger(1, raw.copyOfRange(0, 32)), BigInteger(1, raw.copyOfRange(32, 64)))
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, params))
    }

    fun signRaw(key: PrivateKey, data: ByteArray): ByteArray {
        val s = Signature.getInstance("SHA256withECDSA")
        s.initSign(key)
        s.update(data)
        return derToRaw(s.sign())
    }

    fun verify(rawPub: ByteArray, data: ByteArray, rawSig: ByteArray): Boolean = try {
        val s = Signature.getInstance("SHA256withECDSA")
        s.initVerify(publicFromRaw(rawPub))
        s.update(data)
        rawSig.size == 64 && s.verify(rawToDer(rawSig))
    } catch (e: Exception) {
        false
    }

    fun verifyMessage(rawPub: ByteArray, msg: MeshMessage): Boolean = verify(rawPub, msg.signedBytes(), msg.signature)

    private fun to32(v: BigInteger): ByteArray {
        val b = v.toByteArray()
        return when {
            b.size == 32 -> b
            b.size > 32 -> b.copyOfRange(b.size - 32, b.size)
            else -> ByteArray(32 - b.size) + b
        }
    }

    fun derToRaw(der: ByteArray): ByteArray {
        // SEQUENCE { INTEGER r, INTEGER s }
        var i = 2
        if (der[1].toInt() and 0x80 != 0) i += der[1].toInt() and 0x7F
        val rLen = der[i + 1].toInt(); val r = BigInteger(1, der.copyOfRange(i + 2, i + 2 + rLen)); i += 2 + rLen
        val sLen = der[i + 1].toInt(); val s = BigInteger(1, der.copyOfRange(i + 2, i + 2 + sLen))
        return to32(r) + to32(s)
    }

    fun rawToDer(raw: ByteArray): ByteArray {
        fun int(b: ByteArray): ByteArray {
            val v = BigInteger(1, b).toByteArray() // adds leading 0 when needed
            return byteArrayOf(0x02, v.size.toByte()) + v
        }
        val body = int(raw.copyOfRange(0, 32)) + int(raw.copyOfRange(32, 64))
        return byteArrayOf(0x30, body.size.toByte()) + body
    }
}

/** Anything that can sign messages as a given code. */
interface Signer {
    val publicKey: ByteArray
    val code: Long get() = Codes.fromPublicKey(publicKey)
    fun sign(data: ByteArray): ByteArray
}

class SoftwareSigner(private val privateKey: PrivateKey, override val publicKey: ByteArray) : Signer {
    constructor(kp: KeyPair) : this(kp.private, EcKeys.rawPublic(kp.public))
    override val code: Long = Codes.fromPublicKey(publicKey)
    override fun sign(data: ByteArray): ByteArray = EcKeys.signRaw(privateKey, data)
}

fun MeshMessage.signedBy(signer: Signer): MeshMessage = copy(signature = signer.sign(signedBytes()))
