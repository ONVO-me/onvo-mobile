package me.onvo.feature.studio.importing

import androidx.compose.runtime.Immutable
import me.onvo.domain.build.Project
import me.onvo.domain.games.GameCategory
import me.onvo.feature.studio.plan.PlanPicture
import me.onvo.upload.CheckedGame
import me.onvo.upload.GameUpload
import me.onvo.upload.ImportRefusal
import me.onvo.upload.PickedFiles

/** What the import is opened with. */
@Immutable
data class ImportRequest(
    /** Adds a version to this project. Null makes a new game. */
    val gameId: String? = null,
    /** Read right away, such as a file that another app shared. */
    val files: PickedFiles? = null,
    /** The person decides between a new game and one of the projects. */
    val canChoose: Boolean = false,
)

@Immutable
data class ImportState(
    val files: Files = Files.None,
    val target: Target = Target.New,
    val canChoose: Boolean = false,
    val details: Details = Details(),
    /** The upload of the account, whoever began it. It takes the place of everything else. */
    val upload: GameUpload? = null,
    val isMember: Boolean = false,
) {
    sealed interface Files {
        data object None : Files

        data object Checking : Files

        data class Ready(
            val game: CheckedGame,
        ) : Files

        data class Refused(
            val fileName: String,
            val refusal: ImportRefusal,
        ) : Files
    }

    sealed interface Target {
        data object New : Target

        data class Existing(
            val project: Project,
        ) : Target

        /** It was asked for by its ID and is being read. */
        data class Unknown(
            val id: String,
            val hasFailed: Boolean = false,
        ) : Target
    }

    /** The listing that a new game starts with. The rest is on its page. */
    data class Details(
        val title: String = "",
        val category: GameCategory = GameCategory.Adventure,
        val players: Int = 8,
        val cover: PlanPicture? = null,
    )

    val game: CheckedGame? get() = (files as? Files.Ready)?.game
    val canSend: Boolean get() = game != null && target !is Target.Unknown && upload == null
}

sealed interface ImportIntent {
    data class Read(
        val files: PickedFiles,
    ) : ImportIntent

    /** Another look at the same files, with this page as the first one. */
    data class UseEntry(
        val path: String,
    ) : ImportIntent

    data object RemoveFiles : ImportIntent

    data class ChooseProject(
        /** Null makes a new game. */
        val project: Project?,
    ) : ImportIntent

    data object RetryProject : ImportIntent

    data class Rename(
        val title: String,
    ) : ImportIntent

    data class SetCategory(
        val category: GameCategory,
    ) : ImportIntent

    data class SetPlayers(
        val count: Int,
    ) : ImportIntent

    data class SetCover(
        val picture: PlanPicture?,
    ) : ImportIntent

    data object Send : ImportIntent

    data object GoOn : ImportIntent

    data object Stop : ImportIntent

    /** Throws the files of a stopped or failed upload away, to begin with others. */
    data object Forget : ImportIntent
}

sealed interface ImportEffect {
    data class Done(
        val game: String,
        val version: Int,
    ) : ImportEffect

    data object Refused : ImportEffect

    data object Failed : ImportEffect
}
