package pl.krykom.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Raw messages kept by the router for store-and-forward. */
@Entity(tableName = "relay")
class RelayEntity(
    @PrimaryKey val id: String,
    val raw: ByteArray,
    val own: Boolean,
    val unknownSender: Boolean,
    val expiresAt: Long,
)

/** Decoded messages shown in the UI (inbox, chat, alerts, reports). */
@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val type: Int,
    val priority: Int,
    val sender: Long,
    val recipient: Long,
    val createdAt: Long,
    val receivedAt: Long,
    val expiresAt: Long,
    val lat: Int = 0,
    val lon: Int = 0,
    val radiusM: Int = 0,
    val text: String = "",
    val template: Int = -1,
    val level: Int = 0,
    val series: Int = 0,
    val version: Int = 0,
    val own: Boolean = false,
    val unknownSender: Boolean = false,
    val hops: Int = 0,
    /** Staff: report taken care of ("Przyjęte"). */
    val handled: Boolean = false,
    /** Alert cancelled or replaced by a newer version. */
    val cancelled: Boolean = false,
    /** Own messages: 0 = w drodze, 1 = przekazano, 2 = dostarczono. */
    val delivery: Int = 0,
    /** Resident: alert acknowledged. */
    val read: Boolean = false,
    /** Resident: response template sent for this alert, -1 = none. */
    val response: Int = -1,
)

@Entity(tableName = "persons")
class PersonEntity(
    @PrimaryKey val code: Long,
    val publicKey: ByteArray?,
    val name: String,
    val phone: String,
    val trust: Int,
    val revoked: Boolean,
)

/** Last time anything was heard from a code (and where). */
@Entity(tableName = "last_seen")
data class LastSeenEntity(
    @PrimaryKey val code: Long,
    val at: Long,
    val lat: Int,
    val lon: Int,
)

/** Staff view: latest state of each person for each alert. */
@Entity(tableName = "statuses", primaryKeys = ["refId", "person"])
data class StatusEntity(
    val refId: String,
    val person: Long,
    val state: Int,
    val response: Int,
    val lat: Int,
    val lon: Int,
    val address: String,
    val updatedAt: Long,
)
