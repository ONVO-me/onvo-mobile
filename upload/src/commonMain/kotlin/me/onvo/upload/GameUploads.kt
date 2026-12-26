package me.onvo.upload

import kotlinx.coroutines.flow.StateFlow
import me.onvo.domain.games.GameManifest

/** What the system picker or another app handed over: `content://` addresses on Android, paths on a computer. */
data class PickedFiles(
    val addresses: List<String>,
    val isFolder: Boolean = false,
) {
    constructor(address: String) : this(listOf(address))
}

/** Files that lie in the app now and can become a build. */
data class CheckedGame(
    val id: String,
    /** As the person knows it, such as "Night run.zip". Shown as text only. */
    val fileName: String,
    val source: GameSourceKind,
    val size: GameSize,
    /** Empty when the files say nothing. */
    val suggestedTitle: String,
)

sealed interface CheckResult {
    data class Ready(
        val game: CheckedGame,
    ) : CheckResult

    data class Refused(
        /** Empty when nobody knows it. */
        val fileName: String,
        val refusal: ImportRefusal,
    ) : CheckResult
}

sealed interface UploadTarget {
    /** Makes the project first. The ID is chosen here, so a second try can not make a second game. */
    class NewGame(
        val id: String,
        val listing: GameManifest,
        /** The first picture of the Store page, as the phone has it. */
        val cover: ByteArray? = null,
    ) : UploadTarget

    /** A build takes the listing as it is on the server, so save it first. */
    data class Project(
        val id: String,
        val title: String,
    ) : UploadTarget
}

/** Why nothing moves at the moment. It goes on by itself. */
enum class UploadRest { Offline, Unavailable }

/** The one upload of this account, from the draft to the private build. */
data class GameUpload(
    val game: CheckedGame,
    val project: String,
    val title: String,
    val phase: Phase,
    /** Set while [phase] waits for better times. */
    val rest: UploadRest? = null,
) {
    sealed interface Phase {
        /** The project is being made. */
        data object Creating : Phase

        data class Preparing(
            val part: Float,
        ) : Phase

        data class Sending(
            val part: Float,
        ) : Phase

        data object Verifying : Phase

        /** By hand. What has arrived stays, so it can go on. */
        data object Stopped : Phase

        data class Failed(
            val textKey: String,
        ) : Phase

        data class Done(
            val version: Int,
        ) : Phase
    }

    val isRunning: Boolean get() = phase !is Phase.Stopped && phase !is Phase.Failed && phase !is Phase.Done

    /** All steps together, for a single bar. */
    val progress: Float
        get() =
            when (phase) {
                Phase.Creating, Phase.Stopped, is Phase.Failed -> 0f
                is Phase.Preparing -> 0.15f * phase.part
                is Phase.Sending -> 0.15f + 0.8f * phase.part
                Phase.Verifying -> 0.95f
                is Phase.Done -> 1f
            }
}

/**
 * Brings the files of a game to the server. There is one upload at a time. It belongs to the
 * account and not to a screen: it goes on when the sheet closes or the app is left, and what was
 * begun is still there after the system ended the app.
 */
interface GameUploads {
    val current: StateFlow<GameUpload?>

    /**
     * Copies the files into the app and checks them.
     * @param entry one of [ImportRefusal.choices], for another look at the same files.
     */
    suspend fun check(
        files: PickedFiles,
        entry: String? = null,
    ): CheckResult

    /** The person chose something else. */
    fun discard(game: CheckedGame)

    /** Does nothing while another upload runs. */
    fun start(
        game: CheckedGame,
        target: UploadTarget,
    )

    /** Now instead of later, or again after a stop or a failure. */
    fun goOn()

    fun stop()

    /** Throws the files away. A build that has already been made stays. */
    fun forget()
}
