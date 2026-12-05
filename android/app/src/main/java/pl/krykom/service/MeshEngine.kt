package pl.krykom.service

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import pl.krykom.ble.BleTransport
import pl.krykom.ble.TransportListener
import pl.krykom.mesh.DropReason
import pl.krykom.mesh.Link
import pl.krykom.mesh.PeerSession
import pl.krykom.mesh.Router
import pl.krykom.mesh.RouterStats
import pl.krykom.mesh.Stored
import pl.krykom.proto.MeshMessage
import pl.krykom.proto.MsgType
import pl.krykom.proto.Priority
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DiagState(
    val bleStatus: String = "wyłączony",
    val neighbors: List<String> = emptyList(),
    val neighborCount: Int = 0,
    val links: List<String> = emptyList(),
    val stats: RouterStats = RouterStats(),
    val stored: Int = 0,
    val digest: Int = 0,
    val log: List<String> = emptyList(),
)

/** Glue between BLE links and the router. Everything runs on one "mesh" thread. */
class MeshEngine(
    private val router: Router,
    private val onAccepted: (Stored) -> Unit,
    private val onOwnForwarded: (List<String>) -> Unit,
    private val myShortHash: () -> Int,
) : TransportListener, PeerSession.Callbacks {
    private val thread = HandlerThread("mesh").apply { start() }
    val handler = Handler(thread.looper)
    private val sessions = LinkedHashMap<Link, PeerSession>()
    private var transport: BleTransport? = null
    private val logLines = ArrayDeque<String>()
    private val time = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _diag = MutableStateFlow(DiagState())
    val diag: StateFlow<DiagState> = _diag

    private val tick = object : Runnable {
        override fun run() {
            transport?.maintain()
            closeIdleLinks()
            if (System.currentTimeMillis() / 1000 % 60 < 3) router.purgeExpired()
            publishDiag()
            handler.postDelayed(this, 3_000)
        }
    }

    fun startTransport(ctx: Context) = handler.post {
        if (transport != null) return@post
        transport = BleTransport(ctx.applicationContext, handler, this, myShortHash()).also { it.start() }
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    fun stopTransport() = handler.post {
        handler.removeCallbacks(tick)
        transport?.stop()
        transport = null
        sessions.clear()
        publishDiag()
    }

    /** A message created on this phone. */
    fun originate(msg: MeshMessage) {
        router.originate(msg)
        handler.post {
            sessions.values.forEach { it.offer(listOf(msg.id)) }
            if (msg.priority <= Priority.ALERT) transport?.boost()
            transport?.kick()
            log("Wysłano ${typeName(msg.type)}")
            publishDiag()
        }
    }

    /** Registry changed (e.g. a person got registered): re-sync with everyone nearby. */
    fun resync() = handler.post {
        sessions.values.forEach { it.rewant() }
        transport?.kick()
    }

    // ---------- TransportListener ----------

    override fun onLinkUp(link: Link) {
        val s = PeerSession(link, router, myShortHash(), this)
        sessions[link] = s
        s.start()
        publishDiag()
    }

    override fun onFrame(link: Link, frame: ByteArray) {
        sessions[link]?.onFrame(frame)
    }

    override fun onLinkDown(link: Link) {
        sessions.remove(link)
        publishDiag()
    }

    override fun log(line: String) {
        logLines.addFirst("${time.format(Date())} $line")
        while (logLines.size > 60) logLines.removeLast()
    }

    override fun digest(): Int = router.digest()

    override fun isLinkedTo(shortHash: Int) = sessions.values.any { it.peerShortHash == shortHash }

    // ---------- PeerSession.Callbacks ----------

    override fun onAccepted(stored: Stored, from: PeerSession) {
        val m = stored.msg
        log("Odebrano ${typeName(m.type)} (przeskoki ${m.hops})${if (stored.unknownSender) " NIEZNANY NADAWCA" else ""}")
        sessions.values.filter { it !== from }.forEach { it.offer(listOf(stored.id)) }
        if (m.priority <= Priority.ALERT) transport?.boost()
        onAccepted(stored)
        // A registry change can make earlier "unknown code" rejects acceptable: fetch them now.
        if (m.type == MsgType.REGISTRY_UPDATE) resync()
        publishDiag()
    }

    override fun onDropped(reason: DropReason, from: PeerSession) {
        if (reason != DropReason.DUPLICATE) log("Odrzucono: ${reason.label}")
        publishDiag()
    }

    override fun onSentOwn(ids: List<String>) = onOwnForwarded(ids)

    private fun closeIdleLinks() {
        val now = System.currentTimeMillis()
        sessions.entries.filter { (link, s) ->
            link is BleTransport.ClientLink && link.idle && now - s.lastActivity > 20_000
        }.forEach { it.key.close() }
    }

    private fun publishDiag() {
        val t = transport
        val now = System.currentTimeMillis()
        val myDigest = router.digest()
        _diag.value = DiagState(
            bleStatus = t?.status ?: "wyłączony",
            neighbors = t?.neighbors?.values?.sortedByDescending { it.rssi }?.map {
                "%08x  RSSI %d dBm  %ds temu  %s".format(
                    it.shortHash, it.rssi, (now - it.lastSeen) / 1000,
                    if (it.digest == myDigest) "zsynchronizowany" else "do synchronizacji",
                )
            } ?: emptyList(),
            neighborCount = t?.neighborCount() ?: 0,
            links = t?.linkInfo() ?: emptyList(),
            stats = router.stats.snapshot(),
            stored = router.storedCount(),
            digest = myDigest,
            log = logLines.toList(),
        )
    }

    companion object {
        fun typeName(t: Int) = when (t) {
            MsgType.HELLO -> "HELLO"; MsgType.TEXT -> "TEXT"; MsgType.SOS -> "SOS"; MsgType.ALERT -> "ALERT"
            MsgType.ALERT_CANCEL -> "ALERT_CANCEL"; MsgType.STATUS -> "STATUS"; MsgType.STATUS_BATCH -> "STATUS_BATCH"
            MsgType.REGISTRY_UPDATE -> "REGISTRY_UPDATE"; MsgType.REVOKE -> "REVOKE"; MsgType.OFFER -> "OFFER"; MsgType.OFFER_CANCEL -> "OFFER_CANCEL"; else -> "?$t"
        }
    }
}
