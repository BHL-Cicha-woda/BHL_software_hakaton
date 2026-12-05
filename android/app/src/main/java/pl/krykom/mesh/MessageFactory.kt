package pl.krykom.mesh

import pl.krykom.crypto.Signer
import pl.krykom.crypto.signedBy
import pl.krykom.proto.MeshMessage
import pl.krykom.proto.MsgType

object Ttl {
    const val HOUR = 3600L
    const val TEXT = 24 * HOUR
    const val STATUS = 6 * HOUR
    const val HELLO = 24 * HOUR
    const val REGISTRY = 30 * 24 * HOUR
    const val ALERT_DEFAULT = 6 * HOUR
    const val OFFER = 12 * HOUR
}

/** Builds and signs messages created on this phone. */
class MessageFactory(private val clock: () -> Long = System::currentTimeMillis) {
    fun build(
        signer: Signer,
        type: Int,
        priority: Int,
        payload: ByteArray,
        recipient: Long = MeshMessage.BROADCAST,
        ttlSec: Long = defaultTtl(type),
        lat: Int = 0,
        lon: Int = 0,
        radiusM: Int = 0,
        maxHops: Int = if (type == MsgType.ALERT) 15 else 8,
        senderOverride: Long? = null,
    ): MeshMessage {
        require(payload.size <= MeshMessage.MAX_PAYLOAD) { "payload too large" }
        val now = clock() / 1000
        val unsigned = MeshMessage(
            type = type, priority = priority, maxHops = maxHops,
            sender = senderOverride ?: signer.code, recipient = recipient,
            createdAt = now, expiresAt = now + ttlSec,
            lat = lat, lon = lon, radiusM = radiusM, payload = payload,
        )
        return unsigned.signedBy(signer)
    }

    companion object {
        fun defaultTtl(type: Int) = when (type) {
            MsgType.STATUS, MsgType.STATUS_BATCH -> Ttl.STATUS
            MsgType.HELLO -> Ttl.HELLO
            MsgType.REGISTRY_UPDATE, MsgType.REVOKE -> Ttl.REGISTRY
            MsgType.ALERT, MsgType.ALERT_CANCEL -> Ttl.ALERT_DEFAULT
            MsgType.OFFER -> Ttl.OFFER
            else -> Ttl.TEXT
        }
    }
}
