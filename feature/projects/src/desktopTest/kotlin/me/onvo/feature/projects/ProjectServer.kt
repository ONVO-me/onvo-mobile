package me.onvo.feature.projects

import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import me.onvo.core.error.AppError
import me.onvo.core.error.Refusal
import me.onvo.core.paging.Offsets
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.build.ArchiveDeclaration
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.build.EditStore
import me.onvo.domain.build.GameBuild
import me.onvo.domain.build.GameEdit
import me.onvo.domain.build.GameImpact
import me.onvo.domain.build.GamePlan
import me.onvo.domain.build.GamePlayLink
import me.onvo.domain.build.GameReview
import me.onvo.domain.build.NewGame
import me.onvo.domain.build.Project
import me.onvo.domain.build.ProjectEdits
import me.onvo.domain.build.UpdateNotice
import me.onvo.domain.build.UploadPermit
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GamePackage

const val GAME = "night-shift"

/** A server with one project that remembers what is written to it. */
class ProjectServer : BuildRepository {
    // The project
    var listing = GameManifest("Night Shift", "Cook.", GameCategory.Party, images = persistentListOf("https://cdn.test/a.webp"))
    var live: Int? = null
    var link: Int? = null
    var exists = true
    var isOnline = true
    var decision = GameReview.Decision.Approved
    var isUnheard = false

    /** What the versions hold, first one first. */
    val versions = mutableListOf(listing)
    val latest: Int get() = versions.size
    private var clock = 0
    private val reviews = mutableMapOf<Int, GameReview>()

    /** Everything that was asked to change something. */
    val writes = mutableListOf<String>()
    var known: List<Project> = emptyList()

    /** The next call of this kind answers like this. [Lost] does the work first. */
    private val special = mutableMapOf<String, ArrayDeque<Trouble>>()

    data class Trouble(
        val error: AppError,
        val isDone: Boolean,
    )

    fun next(
        call: String,
        error: AppError,
        isDone: Boolean = false,
    ) {
        special.getOrPut(call) { ArrayDeque() } += Trouble(error, isDone)
    }

    fun next(
        call: String,
        status: Int,
        message: String = "",
    ) = next(call, refused(status, message))

    /** The work is done, but nobody hears about it. */
    fun lose(call: String) = next(call, AppError.Network.NoConnection(), isDone = true)

    fun add() {
        versions += listing
        clock += 1
    }

    fun edit(change: (GameManifest) -> GameManifest) {
        listing = change(listing)
        clock += 1
    }

    private val stamp: String get() = "2026-12-24T21:00:" + clock.toString().padStart(2, '0') + ".000Z"

    private fun <T> answer(
        call: String,
        work: () -> AppResult<T, AppError>,
    ): AppResult<T, AppError> {
        if (!isOnline) return AppResult.Failure(AppError.Network.NoConnection())
        val trouble = special[call]?.removeFirstOrNull() ?: return work()
        if (trouble.isDone) work()
        return AppResult.Failure(trouble.error)
    }

    private fun <T> write(
        call: String,
        details: String,
        work: () -> AppResult<T, AppError>,
    ): AppResult<T, AppError> {
        writes += if (details.isEmpty()) call else "$call $details"
        return answer(call, work)
    }

    private fun draft(
        isFull: Boolean,
        notified: Int? = null,
    ) = Project(
        id = GAME,
        listing = listing,
        latest = latest,
        live = live,
        updatedAt = stamp,
        review = reviews[latest].takeIf { isFull },
        link = link?.let { GamePlayLink("link_" + "a".repeat(40), it, listing.guests) }.takeIf { isFull },
        isListingChanged = (versions.lastOrNull() != listing).takeIf { isFull },
        notified = notified,
    )

    private fun build(version: Int) = GameBuild(
        GAME,
        version,
        "0".repeat(64),
        Instant.parse("2026-12-24T21:00:00Z"),
        versions[version - 1],
        reviews[version],
    )

    override fun projects(isPublished: Boolean?) = PageSource.of(
        cached = { known.takeIf { it.isNotEmpty() }?.let { Page(it) } },
        load = { answer("projects") { AppResult.Success(Page(if (exists) listOf(draft(true)) else emptyList())) } },
    )

    override fun peek(game: String): Project? = known.firstOrNull { it.id == game }

    override suspend fun project(
        game: String,
        isFresh: Boolean,
    ) = answer("project") {
        if (exists) AppResult.Success(draft(true)) else AppResult.Failure(refused(404))
    }

    var edit: GameEdit? = null

    override suspend fun update(edit: GameEdit) = write("update", edit.listing.title) {
        this.edit = edit
        if (edit.base.updatedAt != stamp) return@write AppResult.Failure(refused(409, "This project has changed. Reload before saving."))
        edit { edit.listing }
        AppResult.Success(draft(false))
    }

    override fun builds(game: String) = PageSource { cursor ->
        answer("builds") {
            val offset = Offsets.read(cursor)
            val rows = (latest downTo 1).drop(offset).take(PAGE).map(::build)
            AppResult.Success(Page(rows, Offsets.cursor(offset + PAGE).takeIf { offset + PAGE < latest }))
        }
    }

    override suspend fun reuse(
        version: Int,
        game: String,
    ) = write("reuse", "$version") {
        add()
        AppResult.Success(build(latest))
    }

    override suspend fun review(
        version: Int,
        game: String,
    ) = write("review", "$version") {
        val issues = if (decision == GameReview.Decision.Approved) persistentListOf() else persistentListOf(GameReview.Issue("cover"))
        AppResult.Success(GameReview(version, decision, issues).also { reviews[version] = it })
    }

    override suspend fun impact(game: String) = answer("impact") { AppResult.Success(GameImpact(live, 3, 1)) }

    override suspend fun publish(
        version: Int,
        game: String,
        expecting: Int?,
        notice: UpdateNotice,
    ) = write("publish", "$version for $expecting ${notice.wire}") {
        live = version
        clock += 1
        AppResult.Success(draft(false, notified = if (isUnheard) null else 1))
    }

    override suspend fun unpublish(game: String) = write("unpublish", "") {
        live = null
        clock += 1
        AppResult.Success(draft(false))
    }

    override suspend fun setPlayLink(
        version: Int,
        game: String,
    ) = write("link", "$version") {
        link = version
        AppResult.Success(GamePlayLink("link_" + "a".repeat(40), version, listing.guests))
    }

    override suspend fun removePlayLink(game: String): EmptyResult<AppError> = write("unlink", "") {
        link = null
        AppResult.Success(Unit)
    }

    // Not part of a project page

    override fun observe(game: String): Flow<Project?> = emptyFlow()

    override suspend fun create(game: NewGame): AppResult<Project, AppError> = error("Not here")

    override suspend fun preview(
        game: String,
        version: Int,
    ): AppResult<GamePackage, AppError> = error("Not here")

    override suspend fun requestUpload(
        game: String,
        archive: ArchiveDeclaration,
    ): AppResult<UploadPermit, AppError> = error("Not here")

    override suspend fun commitUpload(
        game: String,
        archive: ArchiveDeclaration,
        key: String,
        uploadId: String,
    ): AppResult<GameBuild, AppError> = error("Not here")

    override val arrivals = MutableSharedFlow<String>(extraBufferCapacity = 4)

    override fun newVersions(game: String): Flow<Int> = emptyFlow()

    override suspend fun loadPlan(): BuildRepository.SavedPlan? = null

    override suspend fun savePlan(
        plan: GamePlan,
        picture: ByteArray?,
    ) = Unit

    companion object {
        const val PAGE = 12

        fun refused(
            status: Int,
            message: String = "",
        ): AppError {
            val refusal = Refusal(status, "refused", message)
            return when {
                status >= 500 -> AppError.Network.ServerError(status, refusal = refusal)
                status == 429 -> AppError.Network.RateLimited(refusal = refusal)
                status == 409 -> AppError.Network.Conflict(refusal = refusal)
                else -> AppError.Network.ClientError(status, refusal = refusal)
            }
        }
    }
}

/** A disk in memory. */
class MemoryEdits : EditStore {
    val edits = mutableMapOf<String, ProjectEdits>()
    val pictures = mutableMapOf<String, ByteArray>()

    override suspend fun load(
        account: String,
        game: String,
    ) = edits["$account/$game"]

    override suspend fun save(
        account: String,
        edits: ProjectEdits,
    ) {
        this.edits["$account/${edits.id}"] = edits
    }

    override suspend fun forget(
        account: String,
        game: String,
    ) {
        edits -= "$account/$game"
    }

    override suspend fun add(
        account: String,
        game: String,
        picture: ByteArray,
    ): String {
        val name = "${pictures.size}.jpg"
        pictures["$account/$game/$name"] = picture
        return name
    }

    override suspend fun read(
        account: String,
        game: String,
        file: String,
    ) = pictures["$account/$game/$file"]

    override fun picture(
        account: String,
        game: String,
        file: String,
    ) = "file:/$account/$game/$file"

    override suspend fun remove(
        account: String,
        game: String,
    ) {
        forget(account, game)
        pictures.keys.removeAll { it.startsWith("$account/$game/") }
    }

    override suspend fun all(account: String) = edits.filterKeys { it.startsWith("$account/") }.values.toList()

    override suspend fun keepOnly(account: String?) {
        edits.keys.removeAll { account == null || !it.startsWith("$account/") }
        pictures.keys.removeAll { account == null || !it.startsWith("$account/") }
    }
}
