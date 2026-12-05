package pl.krykom.registry

import pl.krykom.proto.Codes
import pl.krykom.proto.RegistryUpdatePayload
import java.util.concurrent.ConcurrentHashMap

object Trust {
    const val UNKNOWN = 0
    const val REGISTERED = 1
    const val VERIFIED = 2

    fun label(t: Int) = when (t) { VERIFIED -> "ZWERYFIKOWANY"; REGISTERED -> "ZAREJESTROWANY"; else -> "NIEZNANY" }
}

data class Person(
    val code: Long,
    val publicKey: ByteArray?,
    val name: String,
    val phone: String = "",
    val trust: Int = Trust.REGISTERED,
    val revoked: Boolean = false,
)

/** Persistence for the registry (Room on the phone, in-memory in tests). */
interface RegistryStore {
    fun loadAll(): List<Person>
    fun upsert(p: Person)
}

class MemoryRegistryStore : RegistryStore {
    val items = mutableMapOf<Long, Person>()
    override fun loadAll() = items.values.toList()
    override fun upsert(p: Person) { items[p.code] = p }
}

/**
 * Local whitelist of codes. Messages are accepted only from codes present here (and not revoked).
 * Public keys may arrive later through HELLO (code = hash of key, so the binding is self-checking).
 */
class Registry(private val store: RegistryStore, val staffPublicKey: ByteArray) {
    val staffCode: Long = Codes.fromPublicKey(staffPublicKey)
    private val people = ConcurrentHashMap<Long, Person>()
    private val learnedKeys = ConcurrentHashMap<Long, ByteArray>()

    /** Called when the registry changes in a way that could make earlier rejects acceptable. */
    var onChanged: (() -> Unit)? = null

    init {
        store.loadAll().forEach { people[it.code] = it }
    }

    fun get(code: Long): Person? = people[code]
    fun all(): List<Person> = people.values.sortedBy { it.name.lowercase() }
    fun isAllowed(code: Long): Boolean = code == staffCode || people[code]?.revoked == false

    fun publicKeyFor(code: Long): ByteArray? = when (code) {
        staffCode -> staffPublicKey
        else -> people[code]?.publicKey ?: learnedKeys[code]
    }

    fun add(p: Person) {
        val existing = people[p.code]
        val merged = p.copy(
            publicKey = p.publicKey ?: existing?.publicKey ?: learnedKeys[p.code],
            phone = p.phone.ifEmpty { existing?.phone ?: "" },
        ) // a fresh add by staff also lifts an earlier block (p.revoked == false)
        people[p.code] = merged
        store.upsert(merged)
        onChanged?.invoke()
    }

    fun apply(update: RegistryUpdatePayload) {
        val key = update.publicKey
        if (key != null && Codes.fromPublicKey(key) != update.code) return // inconsistent, ignore
        add(Person(update.code, key, update.name, trust = update.trust))
    }

    fun revoke(code: Long) {
        val p = people[code] ?: Person(code, null, "Zablokowany", trust = Trust.UNKNOWN)
        val r = p.copy(revoked = true)
        people[code] = r
        store.upsert(r)
    }

    /** Remember a key announced by HELLO. Returns true if this filled a missing key for a registered code. */
    fun learnKey(publicKey: ByteArray): Boolean {
        val code = Codes.fromPublicKey(publicKey)
        if (learnedKeys.containsKey(code)) return false
        learnedKeys[code] = publicKey
        val p = people[code]
        if (p != null && p.publicKey == null) {
            val withKey = p.copy(publicKey = publicKey)
            people[code] = withKey
            store.upsert(withKey)
            onChanged?.invoke()
            return true
        }
        return false
    }
}
