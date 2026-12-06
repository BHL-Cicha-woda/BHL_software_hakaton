package pl.krykom.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import pl.krykom.mesh.RelayStore
import pl.krykom.mesh.Stored
import pl.krykom.proto.MeshMessage
import pl.krykom.registry.Person
import pl.krykom.registry.RegistryStore

@Dao
interface KryDao {
    // --- relay store ---
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putRelay(e: RelayEntity)
    @Query("DELETE FROM relay WHERE id IN (:ids)") fun deleteRelay(ids: List<String>)
    @Query("SELECT * FROM relay") fun allRelay(): List<RelayEntity>

    // --- messages ---
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertMessage(m: MessageEntity): Long
    @Query("SELECT * FROM messages WHERE id = :id") fun message(id: String): MessageEntity?
    @Query("SELECT * FROM messages WHERE id = :id") fun messageFlow(id: String): Flow<MessageEntity?>
    @Query("UPDATE messages SET delivery = MAX(delivery, :d) WHERE id IN (:ids)") fun raiseDelivery(ids: List<String>, d: Int)
    @Query("UPDATE messages SET handled = 1 WHERE id = :id") fun markHandled(id: String)
    @Query("UPDATE messages SET cancelled = 1 WHERE type = 3 AND series = :series AND id != :exceptId") fun cancelSeries(series: Int, exceptId: String)
    @Query("UPDATE messages SET read = 1 WHERE id = :id") fun markRead(id: String)
    @Query("UPDATE messages SET response = :r, read = 1 WHERE id = :id") fun setResponse(id: String, r: Int)

    @Query("SELECT * FROM messages WHERE type = 3 ORDER BY createdAt DESC LIMIT 30") fun alerts(): Flow<List<MessageEntity>>
    @Query("SELECT * FROM messages WHERE type = 3 ORDER BY createdAt DESC") fun ownAlerts(): Flow<List<MessageEntity>>
    @Query(
        "SELECT * FROM messages WHERE own = 0 AND ((type = 2 AND template IN (0,2,3,4)) OR (type = 1 AND priority <= 2)) " +
            "ORDER BY handled ASC, priority ASC, createdAt DESC LIMIT 200"
    )
    fun toReact(): Flow<List<MessageEntity>>
    /** Live resource offers (type 9 OFFER); template column holds the resource flags. */
    @Query("SELECT * FROM messages WHERE type = 9 AND cancelled = 0 AND expiresAt > :now AND unknownSender = 0 ORDER BY createdAt DESC LIMIT 200")
    fun offers(now: Long): Flow<List<MessageEntity>>
    /** Withdraw offers whose author sent an OFFER_CANCEL (type 10, text = offer id); also works when the cancel arrived first. */
    @Query("UPDATE messages SET cancelled = 1 WHERE type = 9 AND id IN (SELECT c.text FROM messages c WHERE c.type = 10 AND c.sender = messages.sender)")
    fun applyOfferCancels()
    /** Resident: latest unacknowledged "help is on the way" (STATUS entity, template = HELP_COMING). */
    @Query("SELECT * FROM messages WHERE type = 5 AND template = 4 AND recipient = :me AND read = 0 AND createdAt > :since ORDER BY createdAt DESC LIMIT 1")
    fun helpComing(me: Long, since: Long): Flow<MessageEntity?>
    @Query("SELECT * FROM messages WHERE type = 2 ORDER BY createdAt DESC LIMIT 300") fun allReports(): Flow<List<MessageEntity>>
    @Query(
        "SELECT * FROM messages WHERE type = 1 AND ((sender = :me AND recipient = :peer) OR (sender = :peer AND recipient = :me)) " +
            "ORDER BY createdAt ASC"
    )
    fun conversation(me: Long, peer: Long): Flow<List<MessageEntity>>
    @Query("SELECT * FROM messages WHERE type IN (1, 2) AND recipient = 0 AND unknownSender = 0 ORDER BY createdAt ASC LIMIT 200")
    fun neighbourhood(): Flow<List<MessageEntity>>

    // --- persons ---
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putPerson(p: PersonEntity)
    @Query("SELECT * FROM persons") fun allPersons(): List<PersonEntity>
    @Query("SELECT * FROM persons ORDER BY name COLLATE NOCASE") fun persons(): Flow<List<PersonEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putLastSeen(e: LastSeenEntity)
    @Query("SELECT * FROM last_seen") fun lastSeen(): Flow<List<LastSeenEntity>>

    // --- statuses ---
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putStatus(s: StatusEntity)
    @Query("SELECT * FROM statuses WHERE refId = :ref AND person = :person") fun status(ref: String, person: Long): StatusEntity?
    @Query("SELECT * FROM statuses WHERE refId = :ref") fun statusesFor(ref: String): Flow<List<StatusEntity>>
    @Query("SELECT * FROM statuses") fun allStatuses(): Flow<List<StatusEntity>>
}

@Database(
    entities = [RelayEntity::class, MessageEntity::class, PersonEntity::class, LastSeenEntity::class, StatusEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): KryDao

    companion object {
        fun create(ctx: Context): AppDatabase =
            Room.databaseBuilder(ctx, AppDatabase::class.java, "krykom.db")
                .allowMainThreadQueries() // small local DB, prototype
                .fallbackToDestructiveMigration(true)
                .build()
    }
}

class RoomRelayStore(private val dao: KryDao) : RelayStore {
    override fun save(s: Stored) = dao.putRelay(RelayEntity(s.id, s.msg.encode(), s.own, s.unknownSender, s.msg.expiresAt))
    override fun delete(ids: Collection<String>) = dao.deleteRelay(ids.toList())
    override fun loadAll(): List<Stored> = dao.allRelay().mapNotNull {
        runCatching { Stored(MeshMessage.decode(it.raw), it.own, it.unknownSender) }.getOrNull()
    }
}

class RoomRegistryStore(private val dao: KryDao) : RegistryStore {
    override fun loadAll() = dao.allPersons().map { Person(it.code, it.publicKey, it.name, it.phone, it.trust, it.revoked) }
    override fun upsert(p: Person) = dao.putPerson(PersonEntity(p.code, p.publicKey, p.name, p.phone, p.trust, p.revoked))
}
