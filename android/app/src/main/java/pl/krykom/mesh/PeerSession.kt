package pl.krykom.mesh

import pl.krykom.proto.hexToBytes
import pl.krykom.proto.toHex
import java.nio.ByteBuffer

/**
 * Link-level frames exchanged over one BLE connection (one GATT write / notification each):
 *  META [0][shortHash 4B]           – who I am
 *  INV  [1][msgId 16B]*             – ids I can give you (priority order)
 *  WANT [2][msgId 16B]*             – ids I am missing
 *  MSG  [3][message bytes]          – one mesh message (<= 240 B)
 */
object Frames {
    const val META: Byte = 0
    const val INV: Byte = 1
    const val WANT: Byte = 2
    const val MSG: Byte = 3

    fun meta(shortHash: Int): ByteArray = ByteBuffer.allocate(5).put(META).putInt(shortHash).array()

    fun idList(kind: Byte, ids: List<String>, maxFrame: Int): List<ByteArray> {
        val perFrame = ((maxFrame - 1) / 16).coerceAtLeast(1)
        return ids.chunked(perFrame).map { chunk ->
            val b = ByteBuffer.allocate(1 + 16 * chunk.size).put(kind)
            chunk.forEach { b.put(it.hexToBytes()) }
            b.array()
        }
    }

    fun parseIds(frame: ByteArray): List<String> =
        (0 until (frame.size - 1) / 16).map { i -> frame.copyOfRange(1 + i * 16, 17 + i * 16).toHex() }

    fun msg(raw: ByteArray): ByteArray = byteArrayOf(MSG) + raw
}

/** One BLE connection, either direction (we are GATT client or GATT server). */
interface Link {
    val address: String
    /** Largest frame that fits in one write/notification (MTU - 3). */
    val maxFrame: Int
    fun send(frame: ByteArray)
    fun close()
}

/** Sync protocol over one link. Must be driven from a single thread. */
class PeerSession(
    val link: Link,
    private val router: Router,
    private val myShortHash: Int,
    private val callbacks: Callbacks,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    interface Callbacks {
        fun onAccepted(stored: Stored, from: PeerSession)
        fun onDropped(reason: DropReason, from: PeerSession) {}
        fun onSentOwn(ids: List<String>) {}
        fun onIdentified(session: PeerSession) {}
    }

    var peerShortHash: Int? = null
        private set
    var lastActivity = clock()
        private set
    /** Ids the peer already has or has been offered – never offered twice. */
    private val offered = HashSet<String>()
    /** Ids the peer offered us (bounded); used to re-ask after the registry changes. */
    private val peerOffered = LinkedHashSet<String>()

    fun start() {
        link.send(Frames.meta(myShortHash))
        offer(router.inventory())
    }

    fun offer(ids: List<String>) {
        val fresh = ids.filter { offered.add(it) }
        if (fresh.isEmpty()) return
        lastActivity = clock()
        Frames.idList(Frames.INV, fresh, link.maxFrame).forEach(link::send)
    }

    /** The registry changed: ask again for offered messages we rejected (e.g. from a code that was unknown then). */
    fun rewant() {
        val want = router.missing(peerOffered.toList())
        if (want.isEmpty()) return
        lastActivity = clock()
        Frames.idList(Frames.WANT, want, link.maxFrame).forEach(link::send)
    }

    fun onFrame(frame: ByteArray) {
        if (frame.isEmpty()) return
        lastActivity = clock()
        when (frame[0]) {
            Frames.META -> if (frame.size >= 5) {
                peerShortHash = ByteBuffer.wrap(frame, 1, 4).int
                callbacks.onIdentified(this)
            }
            Frames.INV -> {
                val ids = Frames.parseIds(frame)
                offered += ids // the peer has them, no need to offer back
                peerOffered += ids
                while (peerOffered.size > 2000) peerOffered.remove(peerOffered.first())
                val want = router.missing(ids)
                if (want.isNotEmpty()) Frames.idList(Frames.WANT, want, link.maxFrame).forEach(link::send)
            }
            Frames.WANT -> {
                val out = router.outgoing(Frames.parseIds(frame))
                out.forEach { (_, raw) -> if (raw.size + 1 <= link.maxFrame) link.send(Frames.msg(raw)) }
                val own = out.map { it.first }.filter { router.get(it)?.own == true }
                if (own.isNotEmpty()) callbacks.onSentOwn(own)
            }
            Frames.MSG -> {
                when (val r = router.receive(frame.copyOfRange(1, frame.size), link.address)) {
                    is Router.Result.Accepted -> { offered += r.stored.id; callbacks.onAccepted(r.stored, this) }
                    is Router.Result.Dropped -> callbacks.onDropped(r.reason, this)
                }
            }
        }
    }
}
