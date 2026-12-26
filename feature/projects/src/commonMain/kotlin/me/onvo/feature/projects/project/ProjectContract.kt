package me.onvo.feature.projects.project

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.build.Artwork
import me.onvo.domain.build.GameBuild
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.ListingForm
import me.onvo.domain.build.ListingLanguage
import me.onvo.domain.build.Project
import me.onvo.domain.build.ProjectEdits
import me.onvo.domain.build.ProjectFailure
import me.onvo.feature.projects.release.Release
import me.onvo.feature.projects.release.ReleaseState
import me.onvo.navigation.GameFocus

/** Everything that opens above a project page. */
@Immutable
sealed interface ProjectSheet {
    data class Editor(
        val kind: EditorKind,
    ) : ProjectSheet

    data object History : ProjectSheet

    data class Version(
        val number: Int,
    ) : ProjectSheet

    data object Step : ProjectSheet

    data object Code : ProjectSheet

    data object Conflict : ProjectSheet

    /** The game went into the Store for the first time, or came back to it. */
    data class Celebration(
        val version: Int,
    ) : ProjectSheet
}

enum class EditorKind(
    val titleKey: String,
) {
    Details("studio.section.listing"),
    Artwork("studio.section.artwork"),
    Players("studio.section.players"),
    Display("studio.section.display"),
}

/** One of the editors while it is open. What is typed is in the edits of the project. */
@Immutable
data class EditorState(
    val kind: EditorKind,
    /** What was there when the editor opened. Closing without saving goes back to it. */
    val start: ProjectEdits,
    val failure: ProjectFailure? = null,
    /** Asks whether to throw the changes away. */
    val isAsking: Boolean = false,
    /** Names what has to be repaired. Before the first attempt to save it would only disturb. */
    val showsProblems: Boolean = false,
    // Details
    val language: ListingLanguage = start.form.mainLanguage,
    // Players
    val showsAdvanced: Boolean = false,
    // Artwork
    val isReading: Boolean = false,
    val problem: String? = null,
    /** The pictures before the last change. */
    val undo: ImmutableList<Artwork>? = null,
)

/** One version while its details are open. */
@Immutable
data class VersionState(
    val number: Int,
    val build: GameBuild? = null,
    /** Why it could not be read. */
    val problem: ProjectFailure? = null,
    /** Why the review did not work. */
    val failure: ProjectFailure? = null,
)

/** The parts of the page a link can lead to. */
enum class ProjectPlace { Link, Store, Page, Builds }

@Immutable
data class ProjectState(
    val id: String = "",
    val model: ProjectModelState = ProjectModelState(),
    val isOnline: Boolean = true,
    val isRefreshing: Boolean = false,
    /** From the page upwards. */
    val sheets: ImmutableList<ProjectSheet> = persistentListOf(),
    val editor: EditorState? = null,
    val version: VersionState? = null,
    val release: ReleaseState? = null,
    /** Why the last check for the Store did not start or end. */
    val storeFailure: ProjectFailure? = null,
    val conflictFailure: ProjectFailure? = null,
    val isAskingToDiscard: Boolean = false,
    /** The address behind the play link. */
    val linkUrl: String? = null,
) {
    val project: Project? get() = model.project
    val form: ListingForm? get() = model.form

    /** The large button at the top is about the link already. */
    val isLinkNext: Boolean get() = model.nextStep.let { it == Project.NextStep.CreateLink || it == Project.NextStep.UpdateLink }

    /** One thing at a time, and nothing without a connection. */
    val canWrite: Boolean get() = isOnline && model.work == null

    val isEditorDirty: Boolean
        get() {
            val start = editor?.start ?: return false
            val now = model.edits ?: return false
            return now.form != start.form || now.artwork != start.artwork
        }
}

sealed interface ProjectIntent {
    // The page
    data class Visible(
        val isVisible: Boolean,
    ) : ProjectIntent

    data object Refresh : ProjectIntent

    data object RefreshVersions : ProjectIntent

    data object Retry : ProjectIntent

    /** The one thing the page suggests. */
    data object TakeStep : ProjectIntent

    data object Preview : ProjectIntent

    data object Share : ProjectIntent

    data object OpenGame : ProjectIntent

    data class OpenStore(
        val focus: GameFocus? = null,
    ) : ProjectIntent

    data object AddFiles : ProjectIntent

    // The play link
    data object CopyLink : ProjectIntent

    /** Hands the address to other apps. */
    data object SendLink : ProjectIntent

    data object OpenLink : ProjectIntent

    data object CopyId : ProjectIntent

    data class CopyChecksum(
        val checksum: String,
    ) : ProjectIntent

    data object OpenAgent : ProjectIntent

    // Sheets
    data class Open(
        val sheet: ProjectSheet,
    ) : ProjectIntent

    data object CloseSheet : ProjectIntent

    data class OpenRelease(
        val release: Release,
    ) : ProjectIntent

    /** Opens the place where an issue of the check is repaired. */
    data class Repair(
        val issue: GameReview.Issue,
    ) : ProjectIntent

    // Edits
    data object Save : ProjectIntent

    data object AskToDiscard : ProjectIntent

    /** The question of the page or of the open editor went away. Also comes before [Discard]. */
    data object KeepEditing : ProjectIntent

    /** Names what the person was asked about, because the question is closed by then. */
    data class Discard(
        val inEditor: Boolean,
    ) : ProjectIntent

    data object KeepMine : ProjectIntent

    data object LoadTheirs : ProjectIntent

    // Editors
    data class Change(
        val change: (ListingForm) -> ListingForm,
    ) : ProjectIntent

    data class ShowLanguage(
        val language: ListingLanguage,
    ) : ProjectIntent

    data object RemoveTranslation : ProjectIntent

    data class ShowAdvanced(
        val isShown: Boolean,
    ) : ProjectIntent

    data object SaveEditor : ProjectIntent

    // Pictures

    /** [replacing] is the picture that the first new one takes the place of. */
    data class AddPictures(
        val replacing: String? = null,
        val read: suspend () -> List<ByteArray>?,
    ) : ProjectIntent

    data class MovePicture(
        val id: String,
        val to: Int,
    ) : ProjectIntent

    data class RemovePicture(
        val id: String,
    ) : ProjectIntent

    data object UndoPictures : ProjectIntent

    // Versions
    data class BuildShown(
        val build: GameBuild,
    ) : ProjectIntent

    data object LoadMoreBuilds : ProjectIntent

    data object RetryBuilds : ProjectIntent

    data object RetryVersion : ProjectIntent

    data class PlayVersion(
        val number: Int,
    ) : ProjectIntent

    /** Null checks the newest version, and makes one when the listing moved on. */
    data class Review(
        val number: Int? = null,
    ) : ProjectIntent

    // Releases
    data class RestartPlayers(
        val restarts: Boolean,
    ) : ProjectIntent

    data object RecountPlayers : ProjectIntent

    data object RunRelease : ProjectIntent
}

sealed interface ProjectEffect {
    data class Tell(
        val notice: ProjectNotice,
    ) : ProjectEffect

    data class Fail(
        val failure: ProjectFailure,
    ) : ProjectEffect

    /** A game page: the public one, or the one behind the play link. */
    data class OpenGame(
        val id: String,
        val focus: GameFocus? = null,
    ) : ProjectEffect

    data class ShareGame(
        val id: String,
    ) : ProjectEffect

    /** [doneKey] says that it worked. */
    data class Copy(
        val text: String,
        val doneKey: String,
    ) : ProjectEffect

    data class Send(
        val url: String,
    ) : ProjectEffect

    /** A private version, which only its creator can start. */
    data class PlayPrivate(
        val id: String,
        val version: Int,
    ) : ProjectEffect

    data class AddFiles(
        val id: String,
    ) : ProjectEffect

    data class ConnectAgent(
        val id: String,
    ) : ProjectEffect

    data class ScrollTo(
        val place: ProjectPlace,
    ) : ProjectEffect

    data class Feel(
        val isGood: Boolean,
    ) : ProjectEffect
}
