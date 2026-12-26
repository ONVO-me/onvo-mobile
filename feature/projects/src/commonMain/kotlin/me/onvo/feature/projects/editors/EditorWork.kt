package me.onvo.feature.projects.editors

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import me.onvo.domain.build.Artwork
import me.onvo.domain.build.ListingForm
import me.onvo.domain.build.ListingLanguage
import me.onvo.domain.build.ListingWords
import me.onvo.domain.build.ProjectBoard
import me.onvo.domain.build.pickedArtwork
import me.onvo.domain.games.GameLimits
import me.onvo.feature.projects.project.EditorKind
import me.onvo.feature.projects.project.EditorState
import me.onvo.feature.projects.project.ProjectModel

/**
 * What happens inside the four editors. Every change goes to the edits of the project at once, and
 * nothing on the server changes before Save.
 */
internal class EditorWork(
    private val model: ProjectModel,
    private val board: ProjectBoard,
    private val scope: CoroutineScope,
    private val editor: () -> EditorState?,
    private val update: ((EditorState) -> EditorState) -> Unit,
    private val onEnd: () -> Unit,
    private val feel: (isGood: Boolean) -> Unit,
) {
    private var reading: Job? = null
    private val art: ImmutableList<Artwork> get() =
        model.state.value.edits
            ?.artwork ?: EMPTY

    /** A picture that is ready after the editor was closed would change a page nobody edits. */
    fun stop() {
        reading?.cancel()
        reading = null
    }

    fun change(change: (ListingForm) -> ListingForm) = model.edit { it.copy(form = change(it.form)) }

    // Leaving

    fun askToClose() {
        if (model.state.value.work == null) update { it.copy(isAsking = true) }
    }

    fun keepEditing() = update { it.copy(isAsking = false) }

    /** Takes back what changed since the editor was opened, and nothing from before. */
    fun discard() {
        val start = editor()?.start ?: return
        keepEditing()
        stop()
        model.edit { start }
        model.keepNow()
        onEnd()
    }

    fun save() {
        val state = editor() ?: return
        if (model.state.value.work != null || state.isReading) return
        if (!isReady(state)) return feel(false)
        update { it.copy(failure = null) }
        scope.launch {
            val failure = model.writer.save()
            if (editor() == null) return@launch
            feel(failure == null)
            if (failure == null) onEnd() else update { it.copy(failure = failure) }
        }
    }

    /** Shows the place that has to be repaired first. */
    private fun isReady(state: EditorState): Boolean {
        val problems =
            model.state.value.form
                ?.problems
                .orEmpty()
        return when (state.kind) {
            EditorKind.Details -> {
                val unnamed = problems.firstNotNullOfOrNull { it as? ListingForm.Problem.NoName } ?: return true
                update { it.copy(language = unnamed.language, showsProblems = true) }
                false
            }
            EditorKind.Players -> {
                if (problems.all { it is ListingForm.Problem.NoName }) return true
                update { it.copy(showsAdvanced = true, showsProblems = true) }
                false
            }
            EditorKind.Artwork, EditorKind.Display -> true
        }
    }

    // Details

    fun show(language: ListingLanguage) = update { it.copy(language = language) }

    fun removeTranslation() {
        val state = editor() ?: return
        change { if (state.language == it.mainLanguage) it else it.with(state.language, ListingWords()) }
        model.state.value.form
            ?.let { show(it.mainLanguage) }
    }

    fun showAdvanced(isShown: Boolean) = update { it.copy(showsAdvanced = isShown) }

    // Pictures

    /** Every change can be taken back once. The files of removed pictures stay until then. */
    private fun changeArt(change: (List<Artwork>) -> List<Artwork>) {
        val before = art
        model.edit { it.copy(artwork = change(it.artwork).toImmutableList()) }
        update { it.copy(problem = null, undo = if (art == before) it.undo else before) }
    }

    fun movePicture(
        id: String,
        to: Int,
    ) {
        val from = art.indexOfFirst { it.key == id }
        if (from < 0 || to !in art.indices || from == to) return
        changeArt { it.toMutableList().apply { add(to, removeAt(from)) } }
    }

    fun removePicture(id: String) = changeArt { art -> art.filterNot { it.key == id } }

    fun undo() {
        val before = editor()?.undo ?: return
        model.edit { it.copy(artwork = before) }
        update { it.copy(undo = null) }
    }

    fun addPictures(
        replacing: String?,
        read: suspend () -> List<ByteArray>?,
    ) {
        if (reading?.isActive == true) return
        update { it.copy(isReading = true, problem = null) }
        reading =
            scope.launch {
                val problem = add(replacing, read)
                update { it.copy(isReading = false, problem = problem) }
            }
    }

    /** All or none. Returns the key of what went wrong. */
    private suspend fun add(
        replacing: String?,
        read: suspend () -> List<ByteArray>?,
    ): String? {
        val pictures = read() ?: return "studio.art.error.open"
        if (pictures.isEmpty()) return null
        if (replacing == null && pictures.size > GameLimits.images - art.size) return "studio.art.error.count"
        val added =
            pictures.map { picture ->
                val file = board.addPicture(model.id, picture) ?: return "errors.diskFull"
                pickedArtwork(file)
            }
        changeArt { art ->
            val index = art.indexOfFirst { it.key == replacing }
            if (index >= 0) art.toMutableList().apply { set(index, added.first()) } else art + added
        }
        return null
    }

    private companion object {
        val EMPTY = emptyList<Artwork>().toImmutableList()
    }
}
