package pl.krykom.mesh

import pl.krykom.crypto.EcKeys
import pl.krykom.proto.Codes
import pl.krykom.proto.HelloPayload
import pl.krykom.proto.MeshMessage
import pl.krykom.proto.MsgType
import pl.krykom.proto.Priority
import pl.krykom.proto.ProtoException
import pl.krykom.registry.Registry

enum class DropReason(val label: String) {
    MALFORMED("uszkodzona"),
    DUPLICATE("duplikat"),
    EXPIRED("wygasła"),
    TOO_MANY_HOPS("limit przeskoków"),
    BAD_SIGNATURE("zły podpis"),
    FAKE_STAFF("fałszywy komunikat służb"),
    UNKNOWN_SENDER("nieznany kod"),
    REVOKED("zablokowany kod"),
    RATE_SENDER("limit nadawcy"),
    RATE_NEIGHBOR("limit sąsiada"),
}

/** A message the router keeps for store-and-forward. */
class Stored(val msg: MeshMessage, val own: Boolean, val unknownSender: Boolean) {
    val id: String = msg.id
    val forwardable: Boolean get() = own || msg.hops < msg.maxHops
}

interface RelayStore {
    fun save(s: Stored)
    fun delete(ids: Collection<String>)
    fun loadAll(): List<Stored>
}

class MemoryRelayStore : RelayStore {
    val items = LinkedHashMap<String, Stored>()
    override fun save(s: Stored) { items[s.id] = s }
    override fun delete(ids: Collection<String>) { ids.forEach { items.remove(it) } }
    override fun loadAll() = items.values.toList()
}

class RouterStats {
    var sent = 0; var received = 0; var accepted = 0; var forwarded = 0
    val dropped = sortedMapOf<DropReason, Int>()
    fun drop(r: DropReason) { dropped[r] = (dropped[r] ?: 0) + 1 }
    fun snapshot() = RouterStats().also {
        it.sent = sent; it.received = received; it.accepted = accepted; it.forwarded = forwarded
        it.dropped.putAll(dropped)
    }
}

/**
 * Store-and-forward router. Pure Kotlin (no Android) so it is unit-testable.
 * Flooding with duplicate suppression; neighbours exchange an inventory of ids and fetch what they miss.
 */
class Router(
    private val registry: Registry,
    private val store: RelayStore,
    private val clock: () -> Long = System::currentTimeMillis,
    /** false when the battery policy says "only SOS, do not relay others". */
    var relayEnabled: () -> Boolean = { true },
    var allowUnknownSos: () -> Boolean = { true },
    /** false = no transmission limits at all (settings switch for testing). */
    var rateLimits: () -> Boolean = { true },
) {
    private val stored = LinkedHashMap<String, Stored>()
    private val seen = object : LinkedHashMap<String, Boolean>(1024, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 5000
    }
    /** Ids rejected only because the sender was unknown; they get another chance after a registry change. */
    private val rejectedUnknown = HashSet<String>()
    private val limiter = RateLimiter()
    val stats = RouterStats()
    var lastDrop: Pair<DropReason, String>? = null
        private set

    init {
        registry.onChanged = { forgetUnknownRejects() }
        store.loadAll().forEach { stored[it.id] = it; seen[it.id] = true }
    }

    private fun nowSec() = clock() / 1000

    @Synchronized
    fun forgetUnknownRejects() {
        rejectedUnknown.forEach { seen.remove(it) }
        rejectedUnknown.clear()
    }

    /** A message created on this phone (already signed). */
    @Synchronized
    fun originate(msg: MeshMessage): Stored {
        val s = Stored(msg, own = true, unknownSender = false)
        stored[s.id] = s
        seen[s.id] = true
        store.save(s)
        stats.sent++
        return s
    }

    sealed class Result {
        class Accepted(val stored: Stored) : Result()
        class Dropped(val reason: DropReason) : Result()
    }

    @Synchronized
    fun receive(raw: ByteArray, neighbor: String): Result {
        stats.received++
        val msg = try { MeshMessage.decode(raw) } catch (e: ProtoException) { return drop(DropReason.MALFORMED, "?") }
        val id = msg.id
        if (seen.containsKey(id)) return drop(DropReason.DUPLICATE, id, remember = false)
        if (rateLimits() && !limiter.tryAcquire("n:$neighbor", 60, 60_000, clock())) return drop(DropReason.RATE_NEIGHBOR, id, remember = false)
        if (msg.expiresAt < nowSec()) return drop(DropReason.EXPIRED, id)
        if (msg.hops > msg.maxHops) return drop(DropReason.TOO_MANY_HOPS, id)

        var unknown = false
        when (val v = verify(msg)) {
            null -> {}
            DropReason.UNKNOWN_SENDER -> {
                if (msg.type == MsgType.SOS && allowUnknownSos()) unknown = true
                else { rejectedUnknown += id; return drop(v, id) }
            }
            else -> return drop(v, id)
        }

        if (rateLimits() && msg.sender != registry.staffCode && !senderWithinLimits(msg)) return drop(DropReason.RATE_SENDER, id)

        val s = Stored(msg, own = false, unknownSender = unknown)
        seen[id] = true
        stored[id] = s
        store.save(s)
        stats.accepted++
        return Result.Accepted(s)
    }

    private fun drop(r: DropReason, id: String, remember: Boolean = true): Result {
        if (remember && id != "?") seen[id] = true
        stats.drop(r)
        lastDrop = r to id
        return Result.Dropped(r)
    }

    /** null = OK. */
    private fun verify(msg: MeshMessage): DropReason? {
        if (msg.type in MsgType.STAFF_ONLY) {
            if (msg.sender != registry.staffCode) return DropReason.FAKE_STAFF
            return if (EcKeys.verifyMessage(registry.staffPublicKey, msg)) null else DropReason.FAKE_STAFF
        }
        if (msg.type == MsgType.HELLO) {
            val hello = try { HelloPayload.decode(msg.payload) } catch (e: Exception) { return DropReason.MALFORMED }
            if (Codes.fromPublicKey(hello.publicKey) != msg.sender) return DropReason.BAD_SIGNATURE
            if (!EcKeys.verifyMessage(hello.publicKey, msg)) return DropReason.BAD_SIGNATURE
            registry.learnKey(hello.publicKey)
        }
        val person = registry.get(msg.sender)
        if (person?.revoked == true) return DropReason.REVOKED
        if (!registry.isAllowed(msg.sender)) return DropReason.UNKNOWN_SENDER
        val key = registry.publicKeyFor(msg.sender) ?: return DropReason.UNKNOWN_SENDER
        return if (EcKeys.verifyMessage(key, msg)) null else DropReason.BAD_SIGNATURE
    }

    private fun senderWithinLimits(msg: MeshMessage): Boolean {
        val k = msg.sender.toString()
        val tenMin = 600_000L
        val rules = mutableListOf<Triple<String, Int, Long>>()
        when {
            msg.type == MsgType.STATUS || msg.type == MsgType.HELLO -> rules += Triple("st:$k", 40, tenMin)
            else -> {
                rules += Triple("all:$k", 20, tenMin)
                if (msg.priority == Priority.SOS) rules += Triple("sos:$k", 3, tenMin)
                if (msg.priority == Priority.URGENT) rules += Triple("urg:$k", 5, tenMin)
            }
        }
        return limiter.tryAcquireAll(rules, clock())
    }

    /** Ids this phone offers to neighbours, most important first. */
    @Synchronized
    fun inventory(): List<String> {
        val now = nowSec()
        val relay = relayEnabled()
        return stored.values
            .filter { it.msg.expiresAt >= now && it.forwardable && (it.own || relay) }
            .sortedWith(compareBy({ it.msg.priority }, { it.msg.createdAt }))
            .map { it.id }
    }

    /** Compact fingerprint of the inventory, advertised over BLE so neighbours know when to sync. */
    @Synchronized
    fun digest(): Int = inventory().fold(0) { acc, id -> acc xor id.substring(0, 8).toLong(16).toInt() }

    @Synchronized
    fun isKnown(id: String) = seen.containsKey(id)

    /** From the offered ids, those we do not have yet (keeps the offered order = priority). */
    @Synchronized
    fun missing(offered: List<String>): List<String> = offered.filter { !seen.containsKey(it) }

    /**
     * Raw bytes to send for the requested ids, in priority order. Relayed (not own) messages
     * get hops+1 and count against the radio budget of ~30 relayed messages per minute.
     */
    @Synchronized
    fun outgoing(ids: List<String>): List<Pair<String, ByteArray>> {
        val now = nowSec()
        val relay = relayEnabled()
        return ids.mapNotNull { stored[it] }
            .filter { it.msg.expiresAt >= now && it.forwardable && (it.own || relay) }
            .sortedWith(compareBy({ it.msg.priority }, { it.msg.createdAt }))
            .mapNotNull { s ->
                if (s.own) s.id to s.msg.encode()
                else if (!rateLimits() || limiter.tryAcquire("radio", 30, 60_000, clock())) {
                    stats.forwarded++
                    s.id to s.msg.copy(hops = s.msg.hops + 1).encode()
                } else null
            }
    }

    @Synchronized
    fun get(id: String): Stored? = stored[id]

    @Synchronized
    fun purgeExpired(): Int {
        val now = nowSec()
        val dead = stored.values.filter { it.msg.expiresAt < now }.map { it.id }
        dead.forEach { stored.remove(it) }
        if (dead.isNotEmpty()) store.delete(dead)
        return dead.size
    }

    @Synchronized
    fun storedCount() = stored.size
}
