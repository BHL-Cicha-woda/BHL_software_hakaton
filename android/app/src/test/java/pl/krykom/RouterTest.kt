package pl.krykom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.krykom.crypto.EcKeys
import pl.krykom.crypto.SoftwareSigner
import pl.krykom.mesh.DropReason
import pl.krykom.mesh.Link
import pl.krykom.mesh.MemoryRelayStore
import pl.krykom.mesh.MessageFactory
import pl.krykom.mesh.PeerSession
import pl.krykom.mesh.Router
import pl.krykom.mesh.Stored
import pl.krykom.proto.AlertPayload
import pl.krykom.proto.HelloPayload
import pl.krykom.proto.MeshMessage
import pl.krykom.proto.MsgType
import pl.krykom.proto.Priority
import pl.krykom.proto.RegistryUpdatePayload
import pl.krykom.proto.SimplePayloads
import pl.krykom.proto.SosPayload
import pl.krykom.registry.MemoryRegistryStore
import pl.krykom.registry.Person
import pl.krykom.registry.Registry

class RouterTest {
    private var now = 1_800_000_000_000L
    private val clock = { now }
    private val factory = MessageFactory(clock)
    private val staff = SoftwareSigner(EcKeys.generate())
    private val alice = SoftwareSigner(EcKeys.generate())
    private val bob = SoftwareSigner(EcKeys.generate())
    private val stranger = SoftwareSigner(EcKeys.generate())

    private fun node(vararg known: SoftwareSigner): Router {
        val reg = Registry(MemoryRegistryStore(), staff.publicKey)
        known.forEach { reg.add(Person(it.code, it.publicKey, "p")) }
        return Router(reg, MemoryRelayStore(), clock)
    }

    private fun text(s: SoftwareSigner, t: String = "hej", prio: Int = Priority.NORMAL) =
        factory.build(s, MsgType.TEXT, prio, t.toByteArray())

    private fun dropReason(r: Router.Result) = (r as Router.Result.Dropped).reason

    @Test fun acceptsRegisteredRejectsUnknown() {
        val r = node(alice)
        assertTrue(r.receive(text(alice).encode(), "n1") is Router.Result.Accepted)
        assertEquals(DropReason.UNKNOWN_SENDER, dropReason(r.receive(text(stranger).encode(), "n1")))
        assertTrue(r.inventory().size == 1) // the unknown one is not stored nor forwarded
    }

    @Test fun rejectsDuplicatesAndExpiredAndForgedSignature() {
        val r = node(alice)
        val m = text(alice)
        r.receive(m.encode(), "n1")
        assertEquals(DropReason.DUPLICATE, dropReason(r.receive(m.copy(hops = 1).encode(), "n2")))
        val old = factory.build(alice, MsgType.TEXT, Priority.NORMAL, "x".toByteArray(), ttlSec = 10)
        now += 20_000
        assertEquals(DropReason.EXPIRED, dropReason(r.receive(old.encode(), "n1")))
        // Bob's key signing a message that claims to be from Alice
        val forged = text(bob).let { MeshMessage(MsgType.TEXT, 4, sender = alice.code, createdAt = it.createdAt, expiresAt = it.expiresAt, payload = it.payload, signature = it.signature) }
        assertEquals(DropReason.BAD_SIGNATURE, dropReason(r.receive(forged.encode(), "n1")))
    }

    @Test fun fakeStaffAlertRejected_realOneAccepted() {
        val r = node(alice)
        val payload = AlertPayload(2, 10, 1, 1, "Ewakuacja").encode()
        val fake = factory.build(alice, MsgType.ALERT, Priority.ALERT, payload, senderOverride = staff.code)
        assertEquals(DropReason.FAKE_STAFF, dropReason(r.receive(fake.encode(), "n1")))
        val fake2 = factory.build(alice, MsgType.ALERT, Priority.ALERT, payload)
        assertEquals(DropReason.FAKE_STAFF, dropReason(r.receive(fake2.encode(), "n1")))
        val real = factory.build(staff, MsgType.ALERT, Priority.ALERT, payload)
        assertTrue(r.receive(real.encode(), "n1") is Router.Result.Accepted)
    }

    @Test fun unknownSosIsRelayedButFlagged() {
        val r = node()
        val sos = factory.build(stranger, MsgType.SOS, Priority.SOS, SosPayload(0).encode())
        val res = r.receive(sos.encode(), "n1")
        assertTrue((res as Router.Result.Accepted).stored.unknownSender)
        r.allowUnknownSos = { false }
        val sos2 = factory.build(stranger, MsgType.SOS, Priority.SOS, SosPayload(0).encode())
        assertEquals(DropReason.UNKNOWN_SENDER, dropReason(r.receive(sos2.encode(), "n1")))
    }

    @Test fun revokedCodeIsRejected() {
        val r = node(alice)
        val revoke = factory.build(staff, MsgType.REVOKE, Priority.ALERT, SimplePayloads.revoke(alice.code))
        assertTrue(r.receive(revoke.encode(), "n1") is Router.Result.Accepted)
        // the app applies it on accept:
        val reg = Registry(MemoryRegistryStore(), staff.publicKey).also { it.add(Person(alice.code, alice.publicKey, "a")); it.revoke(alice.code) }
        val r2 = Router(reg, MemoryRelayStore(), clock)
        assertEquals(DropReason.REVOKED, dropReason(r2.receive(text(alice).encode(), "n1")))
    }

    @Test fun registryUpdateLetsEarlierRejectThrough_andHelloFillsKey() {
        val reg = Registry(MemoryRegistryStore(), staff.publicKey)
        val r = Router(reg, MemoryRelayStore(), clock)
        val m = text(alice)
        assertEquals(DropReason.UNKNOWN_SENDER, dropReason(r.receive(m.encode(), "n1")))
        // staff registered only the code (manual entry), key comes with HELLO
        reg.apply(RegistryUpdatePayload(alice.code, 1, null, "Alicja"))
        val hello = factory.build(alice, MsgType.HELLO, Priority.STATUS, HelloPayload(alice.publicKey, "Alicja").encode())
        assertTrue(r.receive(hello.encode(), "n1") is Router.Result.Accepted)
        assertTrue(r.receive(m.encode(), "n2") is Router.Result.Accepted)
    }

    @Test fun senderRateLimitForSos() {
        val r = node(alice)
        val results = (1..4).map {
            r.receive(factory.build(alice, MsgType.SOS, Priority.SOS, SosPayload(0).encode()).encode(), "n$it")
        }
        assertEquals(3, results.count { it is Router.Result.Accepted })
        assertEquals(DropReason.RATE_SENDER, dropReason(results.last()))
        now += 11 * 60_000
        assertTrue(r.receive(factory.build(alice, MsgType.SOS, Priority.SOS, SosPayload(0).encode()).encode(), "n9") is Router.Result.Accepted)
    }

    @Test fun rateLimitsCanBeSwitchedOff() {
        val r = node(alice)
        r.rateLimits = { false }
        val results = (1..10).map {
            r.receive(factory.build(alice, MsgType.SOS, Priority.SOS, SosPayload(0).encode()).encode(), "n1")
        }
        assertTrue(results.all { it is Router.Result.Accepted })
    }

    @Test fun lowBatteryRelaysOnlyOwnMessages() {
        val r = node(alice, bob)
        r.receive(text(alice).encode(), "n1")
        val own = r.originate(text(bob))
        r.relayEnabled = { false }
        assertEquals(listOf(own.id), r.inventory())
        r.relayEnabled = { true }
        assertEquals(2, r.inventory().size)
    }

    @Test fun outgoingIsPriorityOrderedAndIncrementsHops() {
        val r = node(alice)
        val normal = text(alice, "zwykła")
        val urgent = text(alice, "jest ranny", Priority.URGENT)
        r.receive(normal.encode(), "n1"); r.receive(urgent.encode(), "n1")
        assertEquals(listOf(urgent.id, normal.id), r.inventory())
        val out = r.outgoing(listOf(normal.id, urgent.id))
        assertEquals(urgent.id, out.first().first)
        assertEquals(1, MeshMessage.decode(out.first().second).hops)
    }

    @Test fun hopLimitStopsForwarding() {
        val r = node(alice)
        val m = text(alice).copy(hops = 8)
        assertTrue(r.receive(m.encode(), "n1") is Router.Result.Accepted)
        assertTrue(r.inventory().isEmpty())
    }

    // --- three phones A - B - C, A and C not in range ---

    private class Pipe(override val address: String) : Link {
        lateinit var other: PeerSession
        val queue = ArrayDeque<ByteArray>()
        override val maxFrame = 244
        override fun send(frame: ByteArray) { queue.addLast(frame) }
        override fun close() {}
    }

    private fun connect(a: Router, b: Router, accepted: MutableList<Stored>): () -> Unit {
        val cb = object : PeerSession.Callbacks { override fun onAccepted(stored: Stored, from: PeerSession) { accepted += stored } }
        val la = Pipe("b"); val lb = Pipe("a")
        val sa = PeerSession(la, a, 1, cb, clock); val sb = PeerSession(lb, b, 2, cb, clock)
        la.other = sb; lb.other = sa
        sa.start(); sb.start()
        return {
            while (la.queue.isNotEmpty() || lb.queue.isNotEmpty()) {
                la.queue.removeFirstOrNull()?.let(sb::onFrame)
                lb.queue.removeFirstOrNull()?.let(sa::onFrame)
            }
        }
    }

    @Test fun messageTravelsAtoCthroughB() {
        val a = node(alice, bob); val b = node(alice, bob); val c = node(alice, bob)
        val msg = factory.build(alice, MsgType.TEXT, Priority.NORMAL, "do Boba".toByteArray(), recipient = bob.code)
        a.originate(msg)
        val got = mutableListOf<Stored>()
        connect(a, b, got)()
        connect(b, c, got)()
        assertTrue(c.isKnown(msg.id))
        assertEquals(1, c.get(msg.id)!!.msg.hops) // A sends hops=0, B relays with hops=1
        // a fake message from a stranger injected at A never reaches C
        val fake = text(stranger)
        a.originate(fake)
        connect(a, b, got)(); connect(b, c, got)()
        assertTrue(!c.isKnown(fake.id))
        assertEquals(1, b.stats.dropped[DropReason.UNKNOWN_SENDER])
    }

    @Test fun afterRegistrationRejectedMessageIsFetchedInSameSession() {
        val a = node(alice); val regB = Registry(MemoryRegistryStore(), staff.publicKey)
        val b = Router(regB, MemoryRelayStore(), clock)
        val msg = text(alice, "zanim mnie zarejestrowano")
        a.originate(msg)
        val got = mutableListOf<Stored>()
        val cb = object : PeerSession.Callbacks { override fun onAccepted(stored: Stored, from: PeerSession) { got += stored } }
        val la = Pipe("b"); val lb = Pipe("a")
        val sa = PeerSession(la, a, 1, cb, clock); val sb = PeerSession(lb, b, 2, cb, clock)
        fun pump() { while (la.queue.isNotEmpty() || lb.queue.isNotEmpty()) { la.queue.removeFirstOrNull()?.let(sb::onFrame); lb.queue.removeFirstOrNull()?.let(sa::onFrame) } }
        sa.start(); sb.start(); pump()
        assertEquals(1, b.stats.dropped[DropReason.UNKNOWN_SENDER])
        regB.add(Person(alice.code, alice.publicKey, "Alicja")) // REGISTRY_UPDATE arrived
        sb.rewant(); pump()
        assertTrue(b.isKnown(msg.id) && got.any { it.id == msg.id })
    }
}
