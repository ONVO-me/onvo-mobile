package me.onvo.feature.player.session

import kotlinx.coroutines.flow.Flow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.domain.games.GamePackage
import me.onvo.domain.rooms.Room
import me.onvo.feature.player.host.GameDocument
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.PlayService
import me.onvo.play.contract.ReleaseNotice
import me.onvo.play.network.PlayIdentity
import me.onvo.play.session.GameSession

/** Who is playing, for the play service and for the saves on this device. */
interface PlayAccount : PlayIdentity {
    /** The same for every sign-in of one person. Null when signed out. */
    suspend fun accountID(): String?

    /** Somebody signed in or out. */
    val changes: Flow<Unit>
}

/** What the player asks the rest of the app about games. */
interface PlayCatalog {
    /** What a card on some screen already knows. */
    fun known(gameId: String): Game?

    /** The card as it is now. A fresh one also names the build that is live. */
    suspend fun card(
        gameId: String,
        fresh: Boolean,
    ): AppResult<Game, AppError>

    /** A private build of the creator's own. */
    suspend fun preview(
        gameId: String,
        version: Int,
    ): AppResult<Game, AppError>

    /** The files of a private link, or of a build when there is a version. They are not on the edge. */
    suspend fun files(
        gameId: String,
        previewVersion: Int?,
    ): AppResult<GamePackage, AppError>

    /** A room before anybody enters it. */
    suspend fun room(
        gameId: String,
        roomId: String,
    ): AppResult<Room, AppError>

    suspend fun recordPlay(
        gameId: String,
        version: Int,
    )

    /**
     * The live version of a game, until the connection ends. The first value is the current state.
     * @throws NoReleases when the game is no longer in the Store, so there will be no newer build.
     */
    fun releases(gameId: String): Flow<ReleaseNotice>

    class NoReleases : Exception()
}

/** One build of a game that is ready to run. */
class PlayLaunch(
    val game: Game,
    val document: GameDocument,
    /** There was no connection. The game starts from this device. */
    val isOffline: Boolean,
)

/**
 * The engine of one build of a game. A new build gets a new one, because rooms and grants belong
 * to a build.
 */
class PlayEngine(
    val game: PlayGame,
    val session: GameSession,
    val service: PlayService,
)

/** Everything between the tap and a page: the newest card, the verified files, the document. */
interface PlayLauncher {
    /**
     * @param needsCurrent rooms only accept the build that is live now, so the card has to be fresh.
     *   Otherwise a stored game starts at once, and the release stream reports a newer one.
     * @throws PlayFailureException
     */
    suspend fun launch(
        gameId: String,
        previewVersion: Int?,
        card: Game?,
        needsCurrent: Boolean,
        isSignedIn: Boolean,
        /** Runs once after resolving access and the release, before the document download. */
        onResolved: suspend (Game) -> Unit = {},
        /** From any thread. */
        progress: (Double) -> Unit,
    ): PlayLaunch

    /** The document for a game that already ran, from the stored copy. */
    suspend fun document(
        game: Game,
        isPreview: Boolean,
    ): GameDocument

    fun engine(
        game: Game,
        isPreview: Boolean,
        sessionID: String?,
        accountID: String?,
    ): PlayEngine

    /** Downloads a game before it is opened. Errors do not matter, playing tries again. */
    suspend fun prefetch(game: Game)

    /** Bytes this build takes on the device. Null when it is not stored. */
    suspend fun size(game: Game): Long?

    /** @return false when it is still there, because its files are in use. */
    suspend fun remove(game: Game): Boolean
}

/** Small choices that stay on this device. */
interface PlayPreferences {
    operator fun get(key: String): String?

    operator fun set(
        key: String,
        value: String?,
    )
}

class MemoryPreferences : PlayPreferences {
    private val values = mutableMapOf<String, String>()

    override fun get(key: String): String? = values[key]

    override fun set(
        key: String,
        value: String?,
    ) {
        if (value == null) values -= key else values[key] = value
    }
}
