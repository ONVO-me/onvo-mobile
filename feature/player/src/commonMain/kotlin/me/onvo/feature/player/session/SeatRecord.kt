package me.onvo.feature.player.session

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The seat this device holds, so that it can be taken back when the system ends the app. */
@Serializable
data class SeatRecord(
    val gameId: String,
    val roomId: String,
    val roomName: String,
    val isHost: Boolean,
    val isAnonymous: Boolean = false,
    val isSpectator: Boolean = false,
    /** What the player is called in this room, without a profile. */
    val nickname: String? = null,
    /** The account in the seat. Null is a guest. */
    val account: String? = null,
    /** UTC milliseconds when the seat was certainly held. */
    val seenAt: Long,
)

internal class SeatRecordStore(
    private val preferences: PlayPreferences,
) {
    private var last: SeatRecord? = null

    fun load(): SeatRecord? {
        val text = preferences[KEY] ?: return null
        return try {
            Json.decodeFromString(SeatRecord.serializer(), text)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** The time alone is only worth a write now and then. */
    fun save(record: SeatRecord) {
        val last = last
        if (last != null && last.copy(seenAt = record.seenAt) == record && record.seenAt - last.seenAt < REFRESH) return
        this.last = record
        preferences[KEY] = Json.encodeToString(SeatRecord.serializer(), record)
    }

    fun clear() {
        last = null
        if (preferences[KEY] != null) preferences[KEY] = null
    }

    private companion object {
        const val KEY = "seat"
        const val REFRESH = 60_000L
    }
}
