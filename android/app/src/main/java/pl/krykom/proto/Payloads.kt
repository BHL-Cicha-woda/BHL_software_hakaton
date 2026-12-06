package pl.krykom.proto

import java.nio.ByteBuffer

/** Truncates UTF-8 text to [max] bytes without cutting a character in half. */
fun utf8Limited(text: String, max: Int): ByteArray {
    var bytes = text.toByteArray(Charsets.UTF_8)
    if (bytes.size <= max) return bytes
    var end = max
    while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) end--
    bytes = bytes.copyOf(end)
    return bytes
}

private fun ByteBuffer.restString(): String {
    val b = ByteArray(remaining()); get(b); return String(b, Charsets.UTF_8)
}

object AlertLevel {
    const val INFO = 0
    const val WARNING = 1
    const val ALARM = 2
}

/** ALERT: level, template, series (stable across updates), version, text. */
data class AlertPayload(val level: Int, val template: Int, val series: Int, val version: Int, val text: String) {
    fun encode(): ByteArray {
        val t = utf8Limited(text, MeshMessage.MAX_PAYLOAD - 7)
        return ByteBuffer.allocate(7 + t.size).put(level.toByte()).put(template.toByte())
            .putInt(series).put(version.toByte()).put(t).array()
    }
    companion object {
        fun decode(p: ByteArray): AlertPayload {
            val b = ByteBuffer.wrap(p)
            return AlertPayload(b.get().toInt(), b.get().toInt() and 0xFF, b.int, b.get().toInt() and 0xFF, b.restString())
        }
    }
}

/** SOS / template report: template code + optional note (e.g. "za: Jan, ul. Lipowa 3"). */
data class SosPayload(val template: Int, val note: String = "") {
    fun encode(): ByteArray = byteArrayOf(template.toByte()) + utf8Limited(note, MeshMessage.MAX_PAYLOAD - 1)
    companion object {
        fun decode(p: ByteArray): SosPayload {
            val b = ByteBuffer.wrap(p)
            return SosPayload(b.get().toInt() and 0xFF, b.restString())
        }
    }
}

object StatusState {
    const val DELIVERED = 1
    const val READ = 2
    const val RESPONDED = 3
    /** Staff -> resident who sent an SOS: help is on the way; address field carries the note (e.g. ETA). */
    const val HELP_COMING = 4
}

/** STATUS: reference to a message, state, optional response template and address/floor. */
data class StatusPayload(val refId: ByteArray, val state: Int, val response: Int = 0, val address: String = "") {
    fun encode(): ByteArray {
        val a = utf8Limited(address, MeshMessage.MAX_PAYLOAD - 18)
        return ByteBuffer.allocate(18 + a.size).put(refId).put(state.toByte()).put(response.toByte()).put(a).array()
    }
    companion object {
        fun decode(p: ByteArray): StatusPayload {
            val b = ByteBuffer.wrap(p)
            val ref = ByteArray(16).also { b.get(it) }
            return StatusPayload(ref, b.get().toInt(), b.get().toInt() and 0xFF, b.restString())
        }
    }
}

/** REGISTRY_UPDATE: adds one person. Public key is optional (manual code entry, key learned from HELLO). */
data class RegistryUpdatePayload(val code: Long, val trust: Int, val publicKey: ByteArray?, val name: String) {
    fun encode(): ByteArray {
        val keyLen = publicKey?.size ?: 0
        val n = utf8Limited(name, 40)
        val b = ByteBuffer.allocate(10 + keyLen + n.size).putLong(code).put(trust.toByte())
            .put(if (publicKey != null) 1 else 0)
        if (publicKey != null) b.put(publicKey)
        return b.put(n).array()
    }
    companion object {
        fun decode(p: ByteArray): RegistryUpdatePayload {
            val b = ByteBuffer.wrap(p)
            val code = b.long
            val trust = b.get().toInt()
            val hasKey = b.get().toInt() == 1
            val key = if (hasKey) ByteArray(64).also { b.get(it) } else null
            return RegistryUpdatePayload(code, trust, key, b.restString())
        }
    }
}

/** HELLO: self-authenticating announcement with the public key (code = hash of key). */
data class HelloPayload(val publicKey: ByteArray, val name: String) {
    fun encode(): ByteArray = publicKey + utf8Limited(name, 40)
    companion object {
        fun decode(p: ByteArray): HelloPayload =
            HelloPayload(p.copyOf(64), String(p.copyOfRange(64, p.size), Charsets.UTF_8))
    }
}

/** REVOKE: block a code. ALERT_CANCEL: reference to the alert being cancelled. */
object SimplePayloads {
    fun revoke(code: Long): ByteArray = ByteBuffer.allocate(8).putLong(code).array()
    fun revokedCode(p: ByteArray): Long = ByteBuffer.wrap(p).long
    fun cancel(refId: ByteArray): ByteArray = refId.copyOf(16)
}

/** Resources a resident can share (bit flags, so one offer can list several). */
object Resources {
    const val WATER = 1
    const val FOOD = 2
    const val POWER = 4
    const val MEDS = 8
    const val SHELTER = 16
    const val TRANSPORT = 32

    val all = listOf(WATER, FOOD, POWER, MEDS, SHELTER, TRANSPORT)

    fun label(r: Int) = when (r) {
        WATER -> "Woda"; FOOD -> "Jedzenie"; POWER -> "Prąd / ładowanie"; MEDS -> "Leki / apteczka"
        SHELTER -> "Nocleg / schronienie"; TRANSPORT -> "Transport"; else -> "?"
    }

    fun list(mask: Int) = all.filter { mask and it != 0 }
}

/** OFFER: resource flags + optional note (e.g. "20 l wody, klatka B"). Coordinates travel in the header. */
data class OfferPayload(val resources: Int, val note: String = "") {
    fun encode(): ByteArray = byteArrayOf(resources.toByte()) + utf8Limited(note, MeshMessage.MAX_PAYLOAD - 1)
    companion object {
        fun decode(p: ByteArray): OfferPayload {
            val b = ByteBuffer.wrap(p)
            return OfferPayload(b.get().toInt() and 0xFF, b.restString())
        }
    }
}
