package me.onvo.play.network

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.onvo.play.contract.DocumentStore
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.PlayService
import me.onvo.play.contract.RoomBenefits
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomLink
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomOptions
import me.onvo.play.contract.RoomPerson
import me.onvo.play.contract.RoomSeatProfile
import me.onvo.play.contract.RoomWait
import me.onvo.play.json.RawJSON
import me.onvo.play.room.RoomAdmission
import me.onvo.play.room.RoomRules

/**
 * The play service over HTTPS and one socket. The member's own token is only ever exchanged for a
 * grant that is limited to this game; the grant never leaves this type.
 *
 * @param api base of the ONVO API, ending in `/v3`. HTTPS, or HTTP on the loopback address.
 * @param sessionID the sign-in this player was opened with. Every call fails with
 *   `session_changed` once another account is signed in.
 * @throws PlayError `invalid_game` or `invalid_endpoint`.
 */
class PlayClient(
    game: PlayGame,
    api: String,
    private val sessionID: String?,
    identity: PlayIdentity,
    private val environment: PlayEnvironment,
) : PlayService {
    private val api = PlayAPI(PlayEndpoint(api, game.id), environment.transport)
    private val grants = PlayGrants(this.api, game.version, sessionID, identity, environment.time)

    override val hasAccount: Boolean = sessionID != null

    // A private build must not touch the saves of the published game.
    override val accountDocuments: DocumentStore? =
        if (game.isPreview || sessionID == null) {
            null
        } else {
            RemoteDocuments { suffix, method, body ->
                grants.use { this.api.play("storage$suffix", method, body, it) }.also { grants.checkSession() }
            }
        }

    override val sharedDocuments: DocumentStore? =
        if (game.isPreview) {
            null
        } else {
            RemoteDocuments(isReadOnly = true) { suffix, method, body -> this.api.call(this.api.endpoint.shared(suffix), method, body) }
        }

    override suspend fun me(): RoomPerson {
        if (!hasAccount) throw PlayError("account_required")
        return get("me")
    }

    override suspend fun people(room: String): List<RoomSeatProfile> {
        if (!RoomRules.isSeat(room)) throw PlayError("invalid_room")
        return get("rooms/$room/people")
    }

    override suspend fun rooms(): List<RoomListing> = get("rooms")

    override suspend fun benefits(): RoomBenefits = get("benefits")

    override suspend fun info(room: String): RoomListing {
        checkRoom(room)
        return get("rooms/$room/info", RawJSON.objectOf())
    }

    override suspend fun create(
        options: RoomOptions,
        progress: (RoomWait) -> Unit,
    ): RoomLink = naming(options, options.guestName, { it.copy(guestName = null) }) {
        enter(RoomAdmission.Door.Create, rawJSON(it), progress)
    }

    override suspend fun join(
        room: String,
        options: RoomJoinOptions,
        progress: (RoomWait) -> Unit,
    ): RoomLink {
        checkRoom(room)
        return naming(options, options.guestName, { it.copy(guestName = null) }) {
            enter(RoomAdmission.Door.Join(room), rawJSON(it), progress)
        }
    }

    /**
     * Older servers refuse a request with a field they do not know, before they do anything with
     * it. There the seat gets its usual label. A name that is not allowed has a code of its own.
     */
    private suspend fun <Options> naming(
        options: Options,
        name: String?,
        withoutName: (Options) -> Options,
        enter: suspend (Options) -> RoomLink,
    ): RoomLink = try {
        enter(options)
    } catch (refusal: PlayError) {
        if (refusal.code != "validation_failed" || refusal.status == null || name == null) throw refusal
        enter(withoutName(options))
    }

    private fun checkRoom(room: String) {
        if (!RoomRules.isRoomID(room)) throw PlayError("invalid_room")
    }

    private suspend inline fun <reified Value> get(
        path: String,
        body: RawJSON? = null,
    ): Value {
        val answer = grants.use { api.play(path, body = body, grant = it) }
        grants.checkSession()
        return answer.decoded()
    }

    private suspend fun enter(
        door: RoomAdmission.Door,
        options: RawJSON,
        progress: (RoomWait) -> Unit,
    ): RoomLink {
        val room = grants.use { RoomAdmission(api, it, environment, progress).enter(door, options) }
        try {
            // Waiting can take minutes. The seat must not outlive the sign-in or the wish to play.
            grants.checkSession()
            currentCoroutineContext().ensureActive()
            return room
        } catch (error: Throwable) {
            withContext(NonCancellable) { room.leave() }
            throw error
        }
    }
}
