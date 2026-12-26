package me.onvo.domain.rooms

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.state.LoadState
import me.onvo.domain.games.GameRef

/** Invitations to play that were sent in a post or a story. */
interface InvitesRepository {
    /**
     * How the invitation stands, while its card is on screen. Everybody who shows it sees the
     * same. "Not found" means that the invitation is over.
     *
     * Only people with a part in it wait for news, so an invitation that this person answered or
     * sent is read again every 22 seconds. Needs an account.
     */
    fun live(source: InviteSource): Flow<LoadState<RoomInvite>>

    /** Reads it now, for a retry. */
    suspend fun refresh(source: InviteSource)

    /**
     * Shows the answer at once and takes it back when the server does not accept it.
     *
     * @param note what to remember, so that the app can tell when the room is open.
     */
    suspend fun setInterested(
        source: InviteSource,
        isOn: Boolean,
        note: AnsweredInvite,
    ): InviteAnswer

    /** The first "I'm in" since the sign-in. Its card explains what happens next. */
    val firstAnswer: StateFlow<InviteSource?>

    // The side of the sender

    /**
     * Gives the invitation a public room, which tells everyone who wanted to play.
     *
     * @param isNew the room has just been opened. The directory may need some seconds to know it.
     */
    suspend fun attach(
        source: InviteSource,
        room: String,
        isNew: Boolean = false,
    ): AttachResult

    /** The card stays as a plain game. Nobody can answer or join any more. */
    suspend fun cancel(source: InviteSource): AttachResult

    /** What this person changed. Posts and stories that are on screen still hold the old card. */
    val changes: StateFlow<ImmutableMap<InviteSource, InviteChange>>

    /** The card as it is now. */
    fun current(
        ref: GameRef,
        source: InviteSource?,
    ): GameRef = source?.let { changes.value[it] }?.applyTo(ref) ?: ref

    // "The room is open"

    /** Rooms to tell about, oldest first. Whoever shows one takes it with [showed]. */
    val opened: StateFlow<ImmutableList<OpenedInvite>>

    fun showed(invite: OpenedInvite)

    /**
     * Asks for every answered invitation. Call it when the app comes to the front.
     *
     * @param isNews the server said that something changed, so no answer is young enough.
     */
    suspend fun checkAnswered(isNews: Boolean = false)
}
