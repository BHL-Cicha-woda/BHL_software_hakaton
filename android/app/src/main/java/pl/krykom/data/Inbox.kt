package pl.krykom.data

import pl.krykom.alarm.AlarmController
import pl.krykom.mesh.Stored
import pl.krykom.proto.AlertPayload
import pl.krykom.proto.Codes
import pl.krykom.proto.MeshMessage
import pl.krykom.proto.MsgType
import pl.krykom.proto.Priority
import pl.krykom.proto.SimplePayloads
import pl.krykom.proto.SosPayload
import pl.krykom.proto.StatusPayload
import pl.krykom.proto.StatusState
import pl.krykom.proto.Templates
import pl.krykom.proto.toHex
import pl.krykom.registry.Registry
import pl.krykom.service.LocationHelper
import java.util.concurrent.Executors

/** Turns accepted mesh messages into UI data and side effects (alarm, auto-statuses). */
class Inbox(
    private val dao: KryDao,
    private val registry: Registry,
    private val prefs: Prefs,
    private val alarm: AlarmController,
    private val location: LocationHelper,
    private val myCode: () -> Long?,
    /** Send an automatic STATUS (delivered) for a message; set by the app graph. */
    private val autoStatus: (MeshMessage, Int, Long) -> Unit,
) {
    private val io = Executors.newSingleThreadExecutor()

    fun post(block: () -> Unit) { io.execute { runCatching(block) } }

    fun nameOf(code: Long): String = when (code) {
        registry.staffCode -> "Sztab"
        myCode() -> prefs.name.ifEmpty { "Ja" }
        else -> registry.get(code)?.name ?: Codes.format(code)
    }

    /** Registry changes must apply immediately (on the mesh thread) before the next message is verified. */
    fun applyControl(m: MeshMessage) {
        when (m.type) {
            MsgType.REGISTRY_UPDATE -> runCatching { registry.apply(pl.krykom.proto.RegistryUpdatePayload.decode(m.payload)) }
            MsgType.REVOKE -> runCatching { registry.revoke(SimplePayloads.revokedCode(m.payload)) }
        }
    }

    fun onAccepted(s: Stored) = post { handle(s.msg, s.unknownSender) }

    private fun base(m: MeshMessage, own: Boolean, unknown: Boolean = false) = MessageEntity(
        id = m.id, type = m.type, priority = m.priority, sender = m.sender, recipient = m.recipient,
        createdAt = m.createdAt, receivedAt = System.currentTimeMillis() / 1000, expiresAt = m.expiresAt,
        lat = m.lat, lon = m.lon, radiusM = m.radiusM, own = own, unknownSender = unknown, hops = m.hops,
    )

    /** Store a message created on this phone so it shows in the UI. */
    fun storeOwn(m: MeshMessage) = post {
        val e = decodeToEntity(m, own = true, unknown = false) ?: return@post
        dao.insertMessage(e)
        if (m.type == MsgType.ALERT) dao.cancelSeries(e.series, e.id)
        if (m.type == MsgType.OFFER_CANCEL) dao.applyOfferCancels()
    }

    private fun decodeToEntity(m: MeshMessage, own: Boolean, unknown: Boolean): MessageEntity? = runCatching {
        when (m.type) {
            MsgType.TEXT -> base(m, own).copy(text = String(m.payload, Charsets.UTF_8))
            MsgType.SOS -> SosPayload.decode(m.payload).let { base(m, own, unknown).copy(template = it.template, text = it.note) }
            MsgType.OFFER_CANCEL -> base(m, own).copy(text = m.payload.copyOf(16).toHex())
            MsgType.OFFER -> pl.krykom.proto.OfferPayload.decode(m.payload).let { base(m, own, unknown).copy(template = it.resources, text = it.note) }
            MsgType.ALERT -> AlertPayload.decode(m.payload).let {
                base(m, own).copy(text = it.text, template = it.template, level = it.level, series = it.series, version = it.version)
            }
            else -> null
        }
    }.getOrNull()

    private fun handle(m: MeshMessage, unknown: Boolean) {
        val me = myCode()
        val staff = prefs.staffMode
        if (m.sender != registry.staffCode) dao.putLastSeen(LastSeenEntity(m.sender, System.currentTimeMillis(), m.lat, m.lon))

        when (m.type) {
            MsgType.TEXT -> {
                val e = decodeToEntity(m, false, unknown) ?: return
                dao.insertMessage(e)
                if (me != null && m.recipient == me) {
                    alarm.message("Wiadomość od ${nameOf(m.sender)}", e.text)
                    autoStatus(m, StatusState.DELIVERED, m.sender)
                }
                if (staff && m.priority <= Priority.URGENT) alarm.staffSignal("PILNE: ${nameOf(m.sender)}", e.text)
            }
            MsgType.SOS -> {
                val e = decodeToEntity(m, false, unknown) ?: return
                dao.insertMessage(e)
                if (staff && Templates.needsReaction(e.template)) {
                    val who = if (unknown) "NIEZNANY NADAWCA" else nameOf(m.sender)
                    alarm.staffSignal("${Templates.label(e.template)} – $who", e.text)
                }
            }
            MsgType.ALERT -> {
                val e = decodeToEntity(m, false, unknown) ?: return
                // Older versions of the same series are superseded.
                dao.insertMessage(e)
                dao.cancelSeries(e.series, e.id)
                if (!staff && inArea(m)) {
                    alarm.onAlert(e.id, e.level, Templates.label(e.template, prefs.lang), e.text)
                    autoStatus(m, StatusState.DELIVERED, registry.staffCode)
                }
            }
            MsgType.OFFER, MsgType.OFFER_CANCEL -> decodeToEntity(m, false, unknown)?.let { dao.insertMessage(it); dao.applyOfferCancels() }
            MsgType.ALERT_CANCEL -> {
                val ref = m.payload.copyOf(16).toHex()
                val target = dao.message(ref) ?: return
                dao.cancelSeries(target.series, "")
                alarm.dismissIf(listOf(ref))
                if (!staff) alarm.message("Odwołano komunikat", target.text)
            }
            MsgType.STATUS -> {
                val p = runCatching { StatusPayload.decode(m.payload) }.getOrNull() ?: return
                val ref = p.refId.toHex()
                if (me != null && m.recipient == me && m.sender == registry.staffCode && p.state == StatusState.HELP_COMING) {
                    dao.insertMessage(base(m, own = false).copy(template = StatusState.HELP_COMING, text = p.address))
                    alarm.helpComing(p.address)
                    return
                }
                if (me != null && m.recipient == me && p.state >= StatusState.DELIVERED) dao.raiseDelivery(listOf(ref), 2)
                if (staff && m.recipient == registry.staffCode) {
                    val old = dao.status(ref, m.sender)
                    if (old == null || p.state >= old.state) {
                        dao.putStatus(StatusEntity(ref, m.sender, p.state, if (p.response != 0) p.response else old?.response ?: 0,
                            if (m.hasLocation) m.lat else old?.lat ?: 0, if (m.hasLocation) m.lon else old?.lon ?: 0,
                            p.address.ifEmpty { old?.address ?: "" }, System.currentTimeMillis()))
                    }
                    if (p.state == StatusState.RESPONDED && Templates.needsReaction(p.response)) {
                        // Show the reply in "Do reakcji" like a report.
                        val about = dao.message(ref)?.text?.let { "Odpowiedź na: $it" } ?: "Odpowiedź na komunikat"
                        dao.insertMessage(base(m, own = false).copy(type = MsgType.SOS, priority = Priority.SOS, template = p.response,
                            recipient = 0, text = listOf(p.address, about).filter { it.isNotBlank() }.joinToString(" · ")))
                        alarm.staffSignal("${Templates.label(p.response)} – ${nameOf(m.sender)}", p.address)
                    }
                }
            }
        }
    }

    private fun inArea(m: MeshMessage): Boolean {
        if (m.radiusM == 0 || !m.hasLocation) return true
        val (lat, lon) = location.e6()
        if (lat == 0 && lon == 0) return true // unknown position: better warn
        return LocationHelper.distanceM(lat, lon, m.lat, m.lon) <= m.radiusM
    }
}
