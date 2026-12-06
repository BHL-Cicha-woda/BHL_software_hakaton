package pl.krykom.service

import pl.krykom.crypto.EcKeys
import pl.krykom.crypto.Signer
import pl.krykom.crypto.SoftwareSigner
import pl.krykom.data.KryDao
import pl.krykom.data.Inbox
import pl.krykom.data.MessageEntity
import pl.krykom.data.Prefs
import pl.krykom.mesh.MessageFactory
import pl.krykom.mesh.Ttl
import pl.krykom.power.PowerPolicy
import pl.krykom.priority.KeywordDetector
import pl.krykom.proto.AlertPayload
import pl.krykom.proto.HelloPayload
import pl.krykom.proto.MeshMessage
import pl.krykom.proto.MsgType
import pl.krykom.proto.Priority
import pl.krykom.proto.RegistryUpdatePayload
import pl.krykom.proto.SimplePayloads
import pl.krykom.proto.SosPayload
import pl.krykom.proto.StatusPayload
import pl.krykom.proto.StatusState
import pl.krykom.proto.hexToBytes
import pl.krykom.proto.utf8Limited
import pl.krykom.registry.Person
import pl.krykom.registry.Registry
import pl.krykom.registry.Trust
import java.security.SecureRandom

/** Everything the UI can send. Returns null on success or a short Polish error. */
class Messenger(
    private val prefs: Prefs,
    private val registry: Registry,
    private val engine: MeshEngine,
    private val inbox: Inbox,
    private val dao: KryDao,
    private val power: PowerPolicy,
    private val location: LocationHelper,
    private val keywords: KeywordDetector,
    private val personal: () -> Signer?,
    private val staff: () -> Signer?,
) {
    private val factory = MessageFactory()

    private fun send(msg: MeshMessage, showInUi: Boolean = true) {
        engine.originate(msg)
        if (showInUi) inbox.storeOwn(msg)
    }

    private fun lowBatteryBlock(): String? =
        if (power.isRelay()) null else "Oszczędzanie baterii: możesz wysłać tylko SOS"

    fun textMaxBytes() = MeshMessage.MAX_PAYLOAD

    // ---------------- resident ----------------

    fun sendText(text: String, recipient: Long): String? {
        val me = personal() ?: return "Brak kodu osobistego"
        lowBatteryBlock()?.let { return it }
        val t = text.trim().ifEmpty { return "Pusta wiadomość" }
        val (lat, lon) = location.e6()
        send(factory.build(me, MsgType.TEXT, keywords.priorityFor(t), utf8Limited(t, MeshMessage.MAX_PAYLOAD), recipient, lat = lat, lon = lon))
        return null
    }

    /** SOS button and one-tap templates; always allowed, also on low battery. */
    fun sendTemplate(template: Int, note: String = ""): String? {
        val me = personal() ?: return "Brak kodu osobistego"
        val (lat, lon) = location.e6()
        send(factory.build(me, MsgType.SOS, pl.krykom.proto.Templates.priorityOf(template), SosPayload(template, note).encode(), lat = lat, lon = lon))
        return null
    }

    private fun status(ref: MeshMessage?, refId: String, state: Int, response: Int, address: String, recipient: Long) {
        val me = personal() ?: return
        val (lat, lon) = location.e6()
        val payload = StatusPayload(ref?.msgId ?: refId.hexToBytes(), state, response, address).encode()
        send(factory.build(me, MsgType.STATUS, Priority.STATUS, payload, recipient, lat = lat, lon = lon), showInUi = false)
    }

    /** Announcement that this person can share resources; carries the current position when known. */
    fun sendOffer(resources: Int, note: String, ttlHours: Int = 12): String? {
        val me = personal() ?: return "Brak kodu osobistego"
        if (resources == 0) return "Wybierz, czym możesz się podzielić"
        lowBatteryBlock()?.let { return it }
        val (lat, lon) = location.e6() // (0, 0) = no fix: still sent, people arrange details in chat
        send(factory.build(me, MsgType.OFFER, Priority.NORMAL, pl.krykom.proto.OfferPayload(resources, note.trim()).encode(),
            ttlSec = ttlHours * Ttl.HOUR, lat = lat, lon = lon))
        return null
    }

    /** Author withdraws their offer; the cancel lives as long as the offer would, so late copies are hidden too. */
    fun cancelOffer(offer: MessageEntity): String? {
        val me = personal() ?: return "Brak kodu osobistego"
        if (offer.sender != me.code) return "To nie jest Twoje ogłoszenie"
        val ttl = (offer.expiresAt - System.currentTimeMillis() / 1000).coerceAtLeast(Ttl.HOUR)
        send(factory.build(me, MsgType.OFFER_CANCEL, Priority.NORMAL, SimplePayloads.cancel(offer.id.hexToBytes()), ttlSec = ttl))
        return null
    }

    /** Automatic "delivered" receipts (skipped in battery-saving mode). */
    fun autoStatus(m: MeshMessage, state: Int, recipient: Long) {
        if (!power.isRelay()) return
        status(m, m.id, state, 0, "", recipient)
    }

    fun markAlertRead(alert: MessageEntity) {
        if (alert.read) return
        dao.markRead(alert.id)
        if (power.isRelay()) status(null, alert.id, StatusState.READ, 0, "", registry.staffCode)
    }

    /** Reply to a staff alert: one tap, with location. Allowed on low battery (life-critical). */
    fun respondToAlert(alert: MessageEntity, response: Int, address: String) {
        dao.setResponse(alert.id, response)
        status(null, alert.id, StatusState.RESPONDED, response, address, registry.staffCode)
    }

    fun sendHello() {
        val me = personal() ?: return
        send(factory.build(me, MsgType.HELLO, Priority.STATUS, HelloPayload(me.publicKey, prefs.name).encode()), showInUi = false)
        prefs.lastHelloAt = System.currentTimeMillis()
    }

    fun helloIfDue() { if (System.currentTimeMillis() - prefs.lastHelloAt > 6 * 3600_000L) sendHello() }

    // ---------------- staff ----------------

    fun sendAlert(level: Int, template: Int, text: String, radiusM: Int, ttlHours: Int, series: Int = SecureRandom().nextInt(), version: Int = 1): String? {
        val s = staff() ?: return "Brak klucza sztabu"
        val (lat, lon) = if (radiusM > 0) location.e6() else (0 to 0)
        if (radiusM > 0 && lat == 0 && lon == 0) return "Brak lokalizacji – wybierz „Cały obszar”"
        val payload = AlertPayload(level, template, series, version, text).encode()
        send(factory.build(s, MsgType.ALERT, Priority.ALERT, payload, ttlSec = ttlHours * Ttl.HOUR, lat = lat, lon = lon, radiusM = radiusM))
        return null
    }

    fun updateAlert(old: MessageEntity, text: String): String? {
        val ttlH = ((old.expiresAt - System.currentTimeMillis() / 1000) / 3600).toInt().coerceAtLeast(1)
        return sendAlert(old.level, old.template, text, old.radiusM, ttlH, old.series, old.version + 1)
    }

    /** Staff tells the SOS sender that help is on the way (signed with the staff key, sent with priority). */
    fun sendHelpComing(report: MessageEntity, note: String): String? {
        val s = staff() ?: return "Brak klucza sztabu"
        val payload = StatusPayload(report.id.hexToBytes(), StatusState.HELP_COMING, 0, note.trim()).encode()
        send(factory.build(s, MsgType.STATUS, Priority.URGENT, payload, report.sender), showInUi = false)
        dao.setResponse(report.id, StatusState.HELP_COMING)
        dao.markHandled(report.id)
        return null
    }

    fun cancelAlert(alert: MessageEntity): String? {
        val s = staff() ?: return "Brak klucza sztabu"
        send(factory.build(s, MsgType.ALERT_CANCEL, Priority.ALERT, SimplePayloads.cancel(alert.id.hexToBytes())), showInUi = false)
        dao.cancelSeries(alert.series, "")
        return null
    }

    fun registerPerson(code: Long, publicKey: ByteArray?, name: String, phone: String): String? {
        val s = staff() ?: return "Brak klucza sztabu"
        registry.add(Person(code, publicKey, name, phone, Trust.REGISTERED))
        send(factory.build(s, MsgType.REGISTRY_UPDATE, Priority.ALERT, RegistryUpdatePayload(code, Trust.REGISTERED, publicKey, name).encode()), showInUi = false)
        engine.resync()
        return null
    }

    fun revoke(code: Long): String? {
        val s = staff() ?: return "Brak klucza sztabu"
        registry.revoke(code)
        send(factory.build(s, MsgType.REVOKE, Priority.ALERT, SimplePayloads.revoke(code)), showInUi = false)
        return null
    }

    // ---------------- demo attacks (diagnostics) ----------------

    /** ALERT that claims to be from staff but is signed with the personal key. */
    fun sendFakeAlert(): String? {
        val me = personal() ?: return "Brak kodu osobistego"
        val payload = AlertPayload(2, 10, 666, 1, "FAŁSZYWY ALARM: wszyscy na most!").encode()
        engine.originate(factory.build(me, MsgType.ALERT, Priority.ALERT, payload, senderOverride = registry.staffCode))
        return null
    }

    /** TEXT from a freshly generated code that no registry knows. */
    fun sendFromUnknownCode(): String? {
        val stranger = SoftwareSigner(EcKeys.generate())
        engine.originate(factory.build(stranger, MsgType.TEXT, Priority.URGENT, "Spam od nieznanego kodu – pomocy!".toByteArray()))
        return null
    }
}
