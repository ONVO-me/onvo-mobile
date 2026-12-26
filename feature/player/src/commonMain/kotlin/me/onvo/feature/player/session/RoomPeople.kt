package me.onvo.feature.player.session

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomPerson
import me.onvo.play.contract.RoomSeatProfile
import me.onvo.play.contract.RoomSnapshot

/** The public profiles behind the seats of a room. */
class RoomPeople(
    private val scope: CoroutineScope,
    private val lookUp: suspend (room: String) -> List<RoomSeatProfile>,
) {
    private val seats = MutableStateFlow<Map<String, RoomPerson>>(emptyMap())
    val bySeat: StateFlow<Map<String, RoomPerson>> = seats.asStateFlow()

    /** The names of new people arrived. */
    var onNames: () -> Unit = {}

    /** The membership that was looked up last. World updates and moderation do not change it. */
    private var known: Membership? = null

    private data class Membership(
        val room: String,
        val seats: List<String>,
    )

    /** One lookup for everybody, each time somebody comes or goes. */
    fun follow(room: RoomSnapshot?) {
        val membership = room?.let { Membership(it.id, it.members.map { member -> member.id }) }
        if (membership == known) return
        known = membership
        val visible =
            room
                ?.members
                .orEmpty()
                .filter { !it.guest && it.anonymous != true }
                .map { it.id }
                .toSet()
        // People who stay keep their name while the new list is on its way.
        seats.value = seats.value.filterKeys { it in visible }
        if (membership == null || visible.isEmpty()) return
        scope.launch {
            val rows =
                try {
                    lookUp(membership.room)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: PlayError) {
                    // The next change of the room asks again.
                    if (known == membership) known = null
                    return@launch
                }
            if (known != membership) return@launch
            seats.value = rows.filter { it.seat in visible }.distinctBy { it.seat }.associate { it.seat to it.profile }
            onNames()
        }
    }

    /** "Lina", "@lina", a nickname, "Guest 4F2A": the same names the browser player shows. */
    fun name(
        seat: String,
        room: RoomSnapshot?,
    ): String {
        val member = room?.member(seat)
        val person = seats.value[seat]
        if (person != null && member != null) return person.displayName?.takeIf { it.isNotEmpty() } ?: "@${person.username}"
        return member?.nickname ?: PlayerWords.seatName(seat, isAnonymous = member?.anonymous == true, isGuest = member?.guest == true)
    }
}
