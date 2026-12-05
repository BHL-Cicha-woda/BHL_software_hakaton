package pl.krykom.proto

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom

object MsgType {
    const val HELLO = 0
    const val TEXT = 1
    const val SOS = 2
    const val ALERT = 3
    const val ALERT_CANCEL = 4
    const val STATUS = 5
    const val STATUS_BATCH = 6
    const val REGISTRY_UPDATE = 7
    const val REVOKE = 8
    /** Resident announcement: "I can share water/food/power…", with the sender's position in the header. */
    const val OFFER = 9
    /** Author withdraws their own OFFER; payload = 16-byte id of the offer. */
    const val OFFER_CANCEL = 10

    /** Types that must carry a valid staff signature. */
    val STAFF_ONLY = setOf(ALERT, ALERT_CANCEL, REGISTRY_UPDATE, REVOKE)
}

object Priority {
    const val SOS = 0
    const val ALERT = 1
    const val URGENT = 2
    const val STATUS = 3
    const val NORMAL = 4
}

class ProtoException(msg: String) : Exception(msg)

/**
 * One mesh message in the compact binary format (big-endian), see docs/FORMAT.md.
 *
 * For non-ALERT messages the area fields carry the sender's position (radius 0),
 * for ALERT they describe the target area (radius 0 = everyone).
 */
class MeshMessage(
    val type: Int,
    val priority: Int,
    val hops: Int = 0,
    val maxHops: Int = 8,
    val msgId: ByteArray = newId(),
    val sender: Long,
    val recipient: Long = BROADCAST,
    val createdAt: Long,
    val expiresAt: Long,
    val lat: Int = 0,
    val lon: Int = 0,
    val radiusM: Int = 0,
    val payload: ByteArray = ByteArray(0),
    val signature: ByteArray = ByteArray(0),
    val version: Int = VERSION,
) {
    val id: String get() = msgId.toHex()
    val hasLocation: Boolean get() = lat != 0 || lon != 0

    fun encode(): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_SIZE + payload.size + 1 + signature.size).order(ByteOrder.BIG_ENDIAN)
        writeHeader(buf, includeHops = true)
        buf.put(payload)
        buf.put(signature.size.toByte())
        buf.put(signature)
        return buf.array()
    }

    /** Everything except `hops` and the signature section. */
    fun signedBytes(): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_SIZE - 1 + payload.size).order(ByteOrder.BIG_ENDIAN)
        writeHeader(buf, includeHops = false)
        buf.put(payload)
        return buf.array()
    }

    private fun writeHeader(buf: ByteBuffer, includeHops: Boolean) {
        buf.put(version.toByte())
        buf.put(type.toByte())
        buf.put(priority.toByte())
        if (includeHops) buf.put(hops.toByte())
        buf.put(maxHops.toByte())
        buf.put(msgId)
        buf.putLong(sender)
        buf.putLong(recipient)
        buf.putInt(createdAt.toInt())
        buf.putInt(expiresAt.toInt())
        buf.putInt(lat)
        buf.putInt(lon)
        buf.putShort(radiusM.toShort())
        buf.putShort(payload.size.toShort())
    }

    fun copy(hops: Int = this.hops, signature: ByteArray = this.signature) = MeshMessage(
        type, priority, hops, maxHops, msgId, sender, recipient, createdAt, expiresAt,
        lat, lon, radiusM, payload, signature, version
    )

    companion object {
        const val VERSION = 1
        const val HEADER_SIZE = 57
        const val MAX_SIZE = 240
        const val SIG_SIZE = 64
        /** Max payload so that a signed message still fits into MAX_SIZE. */
        const val MAX_PAYLOAD = MAX_SIZE - HEADER_SIZE - 1 - SIG_SIZE
        const val BROADCAST = 0L

        private val rnd = SecureRandom()
        fun newId(): ByteArray = ByteArray(16).also { rnd.nextBytes(it) }

        fun decode(bytes: ByteArray): MeshMessage {
            if (bytes.size < HEADER_SIZE + 1) throw ProtoException("too short")
            if (bytes.size > MAX_SIZE) throw ProtoException("too long")
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val version = buf.get().toInt() and 0xFF
            if (version != VERSION) throw ProtoException("bad version $version")
            val type = buf.get().toInt() and 0xFF
            val priority = buf.get().toInt() and 0xFF
            val hops = buf.get().toInt() and 0xFF
            val maxHops = buf.get().toInt() and 0xFF
            val id = ByteArray(16).also { buf.get(it) }
            val sender = buf.long
            val recipient = buf.long
            val createdAt = buf.int.toLong() and 0xFFFFFFFFL
            val expiresAt = buf.int.toLong() and 0xFFFFFFFFL
            val lat = buf.int
            val lon = buf.int
            val radius = buf.short.toInt() and 0xFFFF
            val payloadLen = buf.short.toInt() and 0xFFFF
            if (buf.remaining() < payloadLen + 1) throw ProtoException("payload truncated")
            val payload = ByteArray(payloadLen).also { buf.get(it) }
            val sigLen = buf.get().toInt() and 0xFF
            if (buf.remaining() != sigLen) throw ProtoException("bad signature length")
            val sig = ByteArray(sigLen).also { buf.get(it) }
            return MeshMessage(type, priority, hops, maxHops, id, sender, recipient, createdAt, expiresAt,
                lat, lon, radius, payload, sig, version)
        }
    }
}

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
fun String.hexToBytes(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

fun degToE6(deg: Double): Int = Math.round(deg * 1e6).toInt()
fun e6ToDeg(v: Int): Double = v / 1e6
