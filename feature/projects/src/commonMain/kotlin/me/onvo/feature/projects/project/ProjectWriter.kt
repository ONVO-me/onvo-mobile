package me.onvo.feature.projects.project

import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.domain.build.Artwork
import me.onvo.domain.build.GameBuild
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.Project
import me.onvo.domain.build.ProjectEdits
import me.onvo.domain.build.ProjectFailure
import me.onvo.domain.build.UpdateNotice
import me.onvo.domain.build.file
import me.onvo.domain.build.gallery

/**
 * Everything that changes a project on the server. One thing runs at a time. Nothing is shown
 * before the server has answered, and steps that are done stay done when a later one fails.
 *
 * Every function returns why it failed, or null when it is done.
 */
class ProjectWriter internal constructor(
    private val model: ProjectModel,
) {
    private val id = model.id
    private val services = model.services
    private val board = services.board
    private val api = services.builds

    private val project: Project? get() = model.state.value.project
    private val edits: ProjectEdits? get() = model.state.value.edits

    private fun now(work: Work) = model.update { it.copy(work = work) }

    private fun set(project: Project) = model.update { it.copy(project = project) }

    // Saving

    /** Saves the edits. A listing that changed elsewhere ends in `conflict` and [ProjectFailure.Conflict]. */
    suspend fun save(): ProjectFailure? = model.run(Work.Saving) {
        saveSteps().or { return@run it }
        Step.Done(ProjectNotice.Saved)
    }

    private suspend fun saveSteps(): Step<Unit> {
        val mine = edits?.takeIf { it.hasChanges } ?: return DONE
        now(Work.Saving)
        board.keep(mine)
        sendPictures().or { return it }
        now(Work.Saving)
        return update(canRetry = true)
    }

    /** Three at a time. Each one that arrived is remembered, so a retry goes on after it. */
    private suspend fun sendPictures(): Step<Unit> {
        val waiting = edits?.artwork.orEmpty().filter { it.file != null && it.fileId == null }
        if (waiting.isEmpty()) return DONE
        now(Work.Pictures(0f))
        val shares = FloatArray(waiting.size)
        val turns = Semaphore(3)
        val ends =
            coroutineScope {
                waiting
                    .mapIndexed { index, art ->
                        async {
                            turns.withPermit {
                                send(art) { share ->
                                    // Comes from any thread, and each picture writes only its own place.
                                    shares[index] = maxOf(shares[index], share)
                                    model.update {
                                        if (it.work is Work.Pictures) {
                                            it.copy(
                                                work = Work.Pictures(shares.sum() / shares.size),
                                            )
                                        } else {
                                            it
                                        }
                                    }
                                }
                            }
                        }
                    }.awaitAll()
            }
        return ends.firstOrNull { it is Step.Failed } ?: DONE
    }

    private suspend fun send(
        art: Artwork,
        onProgress: (Float) -> Unit,
    ): Step<Unit> {
        val picture = art.file?.let { board.readPicture(id, it) } ?: return Step.Failed(ProjectFailure.Image)
        return when (val answer = services.upload(picture, onProgress)) {
            is AppResult.Success -> {
                changeArtwork(art.key) { it.copy(fileId = answer.value) }
                edits?.let { board.keep(it) }
                DONE
            }
            is AppResult.Failure -> {
                val error = answer.error
                // An error without a status came from the picture itself.
                Step.Failed(if (error.status == null && !error.isOffline) ProjectFailure.Image else ProjectFailure.of(error))
            }
        }
    }

    private fun changeArtwork(
        picture: String,
        change: (Artwork) -> Artwork,
    ) = model.update { state ->
        val edits = state.edits ?: return@update state
        state.copy(edits = edits.copy(artwork = edits.artwork.map { if (it.key == picture) change(it) else it }.toImmutableList()))
    }

    private suspend fun update(canRetry: Boolean): Step<Unit> {
        val mine = edits ?: return DONE
        val before = project ?: return DONE
        if (mine.conflictsWith(before)) {
            // The answer would be a success, because the edit goes with the newer time stamp.
            model.update { it.copy(conflict = before) }
            return Step.Failed(ProjectFailure.Conflict)
        }
        if (mine.isArtworkChanged && mine.artwork.gallery(mine.savedImages) == null) return Step.Failed(ProjectFailure.Image)
        val untitled = services.untitled(mine.form.mainLanguage)
        val changes = mine.editOf(before, untitled)
        if (!changes.isEmpty) {
            when (val answer = api.update(changes)) {
                is AppResult.Success -> set(before.taking(answer.value))
                is AppResult.Failure -> return explain(ProjectFailure.of(answer.error), mine, untitled, canRetry)
            }
        }
        return finishSaving()
    }

    /** Looks what the server has, because it may have the edit already, or something newer. */
    private suspend fun explain(
        failure: ProjectFailure,
        mine: ProjectEdits,
        untitled: String,
        canRetry: Boolean,
    ): Step<Unit> {
        if (failure == ProjectFailure.Image) {
            // An upload is only good for a while. The next attempt sends the pictures again.
            model.update { it.copy(edits = it.edits?.withoutUploads()) }
            model.keep()
        }
        if (failure != ProjectFailure.Conflict && failure != ProjectFailure.ImageGone && !failure.isUnclear) return Step.Failed(failure)
        val theirs = api.project(id, isFresh = true).getOrNull() ?: return Step.Failed(failure)
        set(theirs)
        val isNewer = theirs.updatedAt != mine.savedAt
        return when {
            isNewer && mine.isSavedIn(theirs, untitled) -> finishSaving()
            mine.conflictsWith(theirs) -> {
                model.update { it.copy(conflict = theirs) }
                Step.Failed(ProjectFailure.Conflict)
            }
            isNewer && canRetry -> {
                // Only a version was added, which also counts as a change of the project.
                model.update { it.copy(edits = it.edits?.movedTo(theirs)) }
                update(canRetry = false)
            }
            else -> Step.Failed(failure)
        }
    }

    private suspend fun finishSaving(): Step<Unit> {
        val saved = project ?: return DONE
        model.update { it.copy(edits = ProjectEdits.of(saved), conflict = null, isRestored = false) }
        board.apply(saved)
        board.drop(id)
        model.read()
        return DONE
    }

    // Versions

    /**
     * The newest version with the saved listing in it. Makes one from the same files when the
     * listing moved on, because a version never changes.
     */
    private suspend fun currentVersion(): Step<GameBuild> {
        val latest = project?.latest?.takeIf { it > 0 } ?: return Step.Failed(ProjectFailure.Missing)
        val newest = model.build(latest).step().or { return it }
        if (newest.manifest == project?.listing) return Step.Done(newest)
        now(Work.Version)
        val made = reuseSteps(newest.version).or { return it }
        return if (made.manifest == project?.listing) Step.Done(made) else Step.Failed(ProjectFailure.DraftMoved)
    }

    private suspend fun reuseSteps(number: Int): Step<GameBuild> {
        val before = project?.latest ?: 0
        val made =
            when (val answer = api.reuse(number, id)) {
                is AppResult.Success -> answer.value
                is AppResult.Failure -> {
                    val failure = Step.Failed(ProjectFailure.of(answer.error))
                    // Asking twice would make two versions. Look first whether the first one is there.
                    if (!failure.reason.isUnclear) return failure
                    val fresh = model.read().getOrNull()?.takeIf { it.latest > before } ?: return failure
                    model.builds.refresh().join()
                    val found = model.builds.items.firstOrNull { it.version == fresh.latest && it.manifest == fresh.listing }
                    return if (found != null) Step.Done(found) else failure
                }
            }
        model.read()
        model.builds.refresh().join()
        return Step.Done(made)
    }

    /** A new private version from the files of an older one and the saved listing. */
    suspend fun reuse(number: Int): ProjectFailure? = model.run(Work.Version) {
        val made = reuseSteps(number).or { return@run it }
        Step.Done(ProjectNotice.VersionMade(made.version))
    }

    // Play link

    /** Saves, makes a version when it has to, and puts it on the link. */
    suspend fun goLive(): ProjectFailure? = model.run(Work.Saving) {
        saveSteps().or { return@run it }
        now(Work.Version)
        val build = currentVersion().or { return@run it }
        link(build.version)
    }

    /** Puts one version on the link, as it is. */
    suspend fun setLink(number: Int): ProjectFailure? = model.run(Work.Link) { link(number) }

    private suspend fun link(number: Int): Step<ProjectNotice> {
        now(Work.Link)
        when (val answer = api.setPlayLink(number, id)) {
            is AppResult.Success -> project?.let { set(it.copy(link = answer.value)) }
            is AppResult.Failure -> {
                val failure = ProjectFailure.of(answer.error)
                if (!failure.isUnclear ||
                    model
                        .read()
                        .getOrNull()
                        ?.link
                        ?.version != number
                ) {
                    return Step.Failed(failure)
                }
            }
        }
        model.read()
        return Step.Done(ProjectNotice.LinkLive(number))
    }

    suspend fun removeLink(): ProjectFailure? = model.run(Work.Unlinking) {
        when (val answer = api.removePlayLink(id)) {
            is AppResult.Success -> project?.let { set(it.copy(link = null)) }
            is AppResult.Failure -> {
                val failure = ProjectFailure.of(answer.error)
                val fresh = if (failure.isUnclear) model.read().getOrNull() else null
                if (fresh == null || fresh.link != null) return@run Step.Failed(failure)
            }
        }
        model.read()
        Step.Done(ProjectNotice.LinkRemoved)
    }

    // Store

    /** Checks the newest version, or an older one as it is. */
    suspend fun review(number: Int? = null): ProjectFailure? = model.run(Work.Review) {
        val version = number ?: currentVersion().or { return@run it }.version
        now(Work.Review)
        val review = api.review(version, id).step().or { return@run it }
        project?.takeIf { it.latest == version }?.let { set(it.copy(review = review)) }
        afterRelease()
        Step.Done(if (review.decision == GameReview.Decision.Approved) ProjectNotice.Approved else ProjectNotice.ChangesRequested)
    }

    /** [live] is the Store version the person saw while deciding. */
    suspend fun publish(
        number: Int,
        live: Int?,
        restartsPlayers: Boolean,
    ): ProjectFailure? = model.run(Work.Publishing(number)) {
        val notice = if (restartsPlayers) UpdateNotice.Reload else UpdateNotice.Notify
        when (val answer = api.publish(number, id, live, notice)) {
            is AppResult.Success -> {
                project?.let { set(it.taking(answer.value)) }
                afterRelease()
                Step.Done(ProjectNotice.Published(number, isUnheard = answer.value.notified == null))
            }
            is AppResult.Failure -> {
                val failure = ProjectFailure.of(answer.error)
                // The server puts the files on the edge first, which can take longer than the app
                // waits for an answer. The project says how it ended.
                val isDone =
                    when (failure) {
                        ProjectFailure.Offline -> live != number && isPublished(number)
                        ProjectFailure.Server -> live != number && model.read().getOrNull()?.live == number
                        else -> false
                    }
                afterRelease()
                if (isDone) Step.Done(ProjectNotice.Published(number)) else Step.Failed(failure)
            }
        }
    }

    private suspend fun isPublished(number: Int): Boolean {
        repeat(18) {
            if (model.read().getOrNull()?.live == number) return true
            delay(5.seconds)
        }
        return false
    }

    private suspend fun afterRelease() {
        val versions = model.builds.refresh()
        model.read()
        versions.join()
    }

    suspend fun removeFromStore(): ProjectFailure? = model.run(Work.Removing) {
        when (val answer = api.unpublish(id)) {
            is AppResult.Success -> project?.let { set(it.taking(answer.value)) }
            is AppResult.Failure -> {
                val failure = ProjectFailure.of(answer.error)
                val fresh = if (failure.isUnclear) model.read().getOrNull() else null
                if (fresh == null || fresh.live != null) return@run Step.Failed(failure)
            }
        }
        afterRelease()
        Step.Done(ProjectNotice.Removed)
    }

    private companion object {
        val DONE = Step.Done(Unit)
    }
}
