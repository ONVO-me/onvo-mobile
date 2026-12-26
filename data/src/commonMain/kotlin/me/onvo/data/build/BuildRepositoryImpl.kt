package me.onvo.data.build

import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.map
import me.onvo.core.result.onSuccess
import me.onvo.data.account.LoginWork
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.jsonBody
import me.onvo.data.games.gamePackage
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.build.ArchiveDeclaration
import me.onvo.domain.build.GameBuild
import me.onvo.domain.build.GameEdit
import me.onvo.domain.build.GameImpact
import me.onvo.domain.build.GamePlan
import me.onvo.domain.build.GamePlayLink
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.NewGame
import me.onvo.domain.build.Project
import me.onvo.domain.build.UpdateNotice
import me.onvo.domain.build.UploadPermit
import me.onvo.domain.games.GamePackage
import me.onvo.domain.session.SessionScopedCache

class BuildRepositoryImpl(
    private val api: Api,
    private val plans: PlanKeeper,
    private val scope: CoroutineScope,
) : BuildRepository,
    SessionScopedCache {
    private val shelf = ProjectShelf()
    private val arrived = MutableSharedFlow<String>(extraBufferCapacity = 16)
    override val arrivals: Flow<String> = arrived.asSharedFlow()

    // Writes of one login stand in line: two publications must not overtake each other.
    private val work = LoginWork(scope, shelf::clear)

    override fun clearSession() {
        work.end()
        scope.launch { plans.leave() }
    }

    // Projects

    override fun projects(isPublished: Boolean?): PageSource<Project> {
        val pages =
            api.offsetPage({ offset ->
                val state = isPublished?.let { if (it) "published" else "unpublished" }
                ApiRequest.get("games/mine", "state" to state, "limit" to PAGE, "offset" to offset, cached = offset == 0)
            }) { it.project() }
        return PageSource.of(
            cached = { pages.cached()?.let { page -> page.copy(items = page.items.map(shelf::remember)) } },
            load = { cursor ->
                val asked = shelf.mark()
                pages.load(cursor).map { page -> page.copy(items = page.items.map { shelf.read(it, asked) }) }
            },
        )
    }

    override fun peek(game: String): Project? = shelf.peek(game)

    override fun observe(game: String): Flow<Project?> = shelf.observe(game)

    override suspend fun project(
        game: String,
        isFresh: Boolean,
    ): AppResult<Project, AppError> {
        work.check()
        val asked = shelf.mark()
        val request = ApiRequest.get("games/$game/draft", cached = true)
        val result = if (isFresh) api.fresh(request) { it.project() } else api.load(request) { it.project() }
        if (result is AppResult.Failure && result.error.status == 404) shelf.forget(game, asked)
        return result.map { shelf.read(it, asked) }
    }

    override suspend fun create(game: NewGame): AppResult<Project, AppError> = work.turn { make(game) }.onSuccess { arrived.tryEmit(it.id) }

    private suspend fun make(game: NewGame): AppResult<Project, AppError> {
        val first = send(game)
        if (first !is AppResult.Failure || !(first.error.isUnclear || first.error.status == 409)) return first
        // Ours from an earlier request, or made by an agent that got this ID.
        val existing = project(game.id, isFresh = true)
        return when {
            existing is AppResult.Success -> existing
            first.error.isUnclear && (existing as AppResult.Failure).error.status == 404 -> send(game)
            else -> first
        }
    }

    private suspend fun send(game: NewGame): AppResult<Project, AppError> = api.post("games", game.body()) { it.project() }.map { shelf.write(it) }

    /** The request may have arrived, although there is no answer. */
    private val AppError.isUnclear: Boolean get() = isOffline || (status ?: 0) >= 500

    override suspend fun update(edit: GameEdit): AppResult<Project, AppError> = work.turn {
        if (edit.isEmpty) return@turn AppResult.success(edit.base)
        api.patch("games/${edit.base.id}", edit.body()) { it.project() }.map { answer ->
            // The newest version still has the old listing, unless there is none.
            shelf.write(answer) { it.copy(isListingChanged = it.latest > 0) }
        }
    }

    // Builds

    override fun builds(game: String): PageSource<GameBuild> = api.offsetPage({ offset ->
        ApiRequest.get("games/$game/builds", "limit" to PAGE, "offset" to offset, cached = offset == 0)
    }) { it.gameBuild() }

    override suspend fun preview(
        game: String,
        version: Int,
    ): AppResult<GamePackage, AppError> = api.get("games/$game/builds/$version") { it.gamePackage() }

    override suspend fun requestUpload(
        game: String,
        archive: ArchiveDeclaration,
    ): AppResult<UploadPermit, AppError> = api.post("games/$game/builds/upload", archive.body()) {
        UploadPermit(
            uploadId = it.text("upload_id") ?: it.missing("upload_id"),
            token = it.text("upload_token") ?: it.missing("upload_token"),
            url = it.text("upload_url") ?: it.missing("upload_url"),
        )
    }

    override suspend fun commitUpload(
        game: String,
        archive: ArchiveDeclaration,
        key: String,
        uploadId: String,
    ): AppResult<GameBuild, AppError> = work.turn {
        val upload = JsonObject(archive.body() + jsonBody("upload_id" to uploadId, "key" to key))
        // The server compares the whole archive before it answers.
        api.post("games/$game/builds", jsonBody("upload" to upload), slow = true) { it.gameBuild() }.onSuccess(::take)
    }.onSuccess { arrived.tryEmit(it.game) }

    override suspend fun reuse(
        version: Int,
        game: String,
    ): AppResult<GameBuild, AppError> = work.turn {
        api.post("games/$game/builds/reuse", jsonBody("version" to version)) { it.gameBuild() }.onSuccess(::take)
    }

    /** A build is made with the listing as it is saved. */
    private fun take(build: GameBuild) = shelf.change(build.game) { project ->
        if (build.version <= project.latest) project else project.copy(latest = build.version, review = build.review, isListingChanged = false)
    }

    // Release

    override suspend fun review(
        version: Int,
        game: String,
    ): AppResult<GameReview, AppError> = work.turn {
        api.post("games/$game/review", jsonBody("version" to version)) { it.gameReview() }.onSuccess { review ->
            shelf.change(game) { if (it.latest == review.version) it.copy(review = review) else it }
        }
    }

    override suspend fun impact(game: String): AppResult<GameImpact, AppError> = api.get("games/$game/impact") { it.gameImpact() }

    override suspend fun publish(
        version: Int,
        game: String,
        expecting: Int?,
        notice: UpdateNotice,
    ): AppResult<Project, AppError> = work.turn {
        // The server puts all files on the edge before it answers.
        api.post("games/$game/publish", publishBody(version, expecting, notice.wire), slow = true) { it.project() }.map { shelf.write(it) }
    }

    override suspend fun unpublish(game: String): AppResult<Project, AppError> =
        work.turn { api.post("games/$game/unpublish") { it.project() }.map { shelf.write(it) } }

    override suspend fun setPlayLink(
        version: Int,
        game: String,
    ): AppResult<GamePlayLink, AppError> = work.turn {
        api.post("games/$game/play-link", jsonBody("version" to version)) { it.gamePlayLink() }.onSuccess { link ->
            shelf.change(game) { it.copy(link = link) }
        }
    }

    override suspend fun removePlayLink(game: String): EmptyResult<AppError> =
        work.turn { api.delete("games/$game/play-link").onSuccess { shelf.change(game) { it.copy(link = null) } } }

    override fun newVersions(game: String): Flow<Int> = flow {
        var known = peek(game)?.latest
        while (true) {
            when (val look = project(game, isFresh = true)) {
                is AppResult.Success -> {
                    val before = known
                    known = look.value.latest
                    if (before != null && look.value.latest > before) emit(look.value.latest)
                }
                // The agent has not made the game yet. Any other trouble says nothing.
                is AppResult.Failure -> if (look.error.status == 404 && known == null) known = 0
            }
            delay(LOOK_EVERY)
        }
    }

    // The plan

    override suspend fun loadPlan(): BuildRepository.SavedPlan? = plans.load()

    override suspend fun savePlan(
        plan: GamePlan,
        picture: ByteArray?,
    ) = plans.save(plan, picture)

    private companion object {
        const val PAGE = 24
        val LOOK_EVERY = 3500.milliseconds
    }
}
