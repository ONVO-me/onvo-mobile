package me.onvo.feature.projects.project

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isForbidden
import me.onvo.core.error.isNotFound
import me.onvo.core.paging.Offsets
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.core.state.Debouncer
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.build.GameBuild
import me.onvo.domain.build.GameImpact
import me.onvo.domain.build.ListingLanguage
import me.onvo.domain.build.Project
import me.onvo.domain.build.ProjectBoard
import me.onvo.domain.build.ProjectEdits
import me.onvo.domain.build.ProjectFailure
import me.onvo.domain.games.Game

/** What a project page works with. */
class ProjectServices(
    val board: ProjectBoard,
    val builds: BuildRepository,
    /** The Store card of a published game, for its numbers. */
    val card: suspend (game: String) -> AppResult<Game, AppError>,
    /** Agents that can touch this game. */
    val agents: suspend (game: String) -> AppResult<List<AgentAccess>, AppError>,
    /** Sends a picture for a game page. Returns the ID of the file. Progress comes on any thread. */
    val upload: suspend (picture: ByteArray, onProgress: (Float) -> Unit) -> AppResult<String, AppError>,
    /** What an empty name is saved as, in the main language of the game. */
    val untitled: (ListingLanguage) -> String,
    val now: () -> Instant = Clock.System::now,
)

/**
 * One project: the saved listing, the edits on this phone, the versions, and the one thing that is
 * running. It outlives its page while something runs, see [ProjectModels]. Writing is in
 * [ProjectWriter]. Call it from the main thread, where [scope] runs too.
 */
class ProjectModel internal constructor(
    val id: String,
    internal val services: ProjectServices,
    internal val scope: CoroutineScope,
) {
    private val board = services.board
    private val current = MutableStateFlow(ProjectModelState())
    val state: StateFlow<ProjectModelState> = current.asStateFlow()

    private val pending = Channel<ProjectNotice>(Channel.BUFFERED)
    val notices: Flow<ProjectNotice> = pending.receiveAsFlow()

    /** An open sheet. News wait until it is closed. */
    var isInterrupted = false

    internal val builds = PagedList(scope, services.builds.builds(id)) { it.version }
    private val keeping = Debouncer(scope, 500.milliseconds)
    val writer = ProjectWriter(this)

    /** Answers to older questions are dropped. */
    private var reads = 0

    init {
        board.project(id)?.let { known ->
            val kept = board.edits(id)
            update {
                it.copy(
                    project = known,
                    edits = kept ?: ProjectEdits.of(known),
                    isRestored = kept != null,
                    phase = ProjectModelState.Phase.Ready,
                )
            }
        }
        scope.launch { builds.state.collect { rows -> update { it.copy(builds = rows) } } }
        scope.launch { board.uploads.collect { game -> if (game == id) reload() } }
    }

    internal fun update(change: (ProjectModelState) -> ProjectModelState) = current.update(change)

    internal fun tell(notice: ProjectNotice) {
        pending.trySend(notice)
    }

    // Reading

    suspend fun load() {
        board.readEdits()
        if (state.value.phase is ProjectModelState.Phase.Failed) update { it.copy(phase = ProjectModelState.Phase.Loading) }
        if (state.value.project == null) services.builds.peek(id)?.let(::take)
        reload()
    }

    /** The listing and the versions. They belong together: one alone may tell the wrong next step. */
    suspend fun reload() = coroutineScope {
        val versions = builds.refresh()
        val answer = read()
        if (answer is AppResult.Failure) show(answer.error)
        versions.join()
    }

    /** The server's own word. */
    internal suspend fun read(): AppResult<Project, AppError> {
        reads += 1
        val mine = reads
        return when (val answer = services.builds.project(id, isFresh = true)) {
            is AppResult.Failure -> answer
            is AppResult.Success -> {
                if (mine == reads) take(answer.value)
                answer
            }
        }
    }

    private fun show(error: AppError) {
        if (error.isNotFound || error.isForbidden) {
            update { it.copy(phase = ProjectModelState.Phase.Missing) }
            board.forget(id)
        } else if (state.value.project == null) {
            update { it.copy(phase = ProjectModelState.Phase.Failed(error)) }
        }
    }

    /** Shows what the server has now. Edits stay on top of it, or ask when both sides changed. */
    private fun take(fresh: Project) {
        update { it.copy(project = fresh, phase = ProjectModelState.Phase.Ready) }
        board.apply(fresh)
        if (state.value.edits == null) board.edits(id)?.let { kept -> update { it.copy(edits = kept, isRestored = true) } }
        val mine = state.value.edits
        if (mine == null || !mine.hasChanges) return update { it.copy(edits = ProjectEdits.of(fresh)) }
        // While saving, the save itself finds out.
        if (state.value.work != null) return
        update { if (mine.conflictsWith(fresh)) it.copy(conflict = fresh) else it.copy(edits = mine.movedTo(fresh)) }
    }

    // Versions

    /** Any version, also one that the list has not reached yet. */
    suspend fun build(number: Int): AppResult<GameBuild, AppError> {
        builds.items.firstOrNull { it.version == number }?.let { return AppResult.Success(it) }
        val latest = state.value.project?.latest ?: number
        // The list counts from the newest one, so a version is as far down as it is old.
        return when (val answer = services.builds.builds(id).load(Offsets.cursor((latest - number).coerceAtLeast(0)))) {
            is AppResult.Failure -> answer
            is AppResult.Success ->
                answer.value.items
                    .firstOrNull { it.version == number }
                    ?.let { AppResult.Success(it) }
                    ?: AppResult.Failure(AppError.Local.NotFound())
        }
    }

    fun loadMoreBuilds(after: GameBuild? = null) {
        if (after == null) builds.loadMore() else builds.loadMore(after)
    }

    /** Asked by the person. Says so when nothing is new. */
    suspend fun refreshVersions() {
        val before = state.value.project?.latest
        reload()
        val now = state.value.project?.latest
        if (before == null || now == null || state.value.phase != ProjectModelState.Phase.Ready) return
        if (now >
            before
        ) {
            tell(ProjectNotice.VersionArrived(now))
        } else if (builds.state.value.refreshError == null) {
            tell(ProjectNotice.UpToDate)
        }
    }

    // Edits

    /** Every change of a form comes through here, and a moment later to the disk. */
    fun edit(change: (ProjectEdits) -> ProjectEdits) {
        val now = state.value
        val edits = now.edits ?: return
        if (now.work != null) return
        val next = change(edits)
        if (next == edits) return
        update { it.copy(edits = next) }
        keeping { keep() }
    }

    /** At once, because the app goes to the background or a sheet closes. */
    suspend fun keep() {
        state.value.edits?.let { board.keep(it) }
    }

    fun keepNow() {
        keeping.cancel()
        scope.launch { keep() }
    }

    suspend fun discard() {
        keeping.cancel()
        update { now -> now.copy(conflict = null, isRestored = false, edits = now.project?.let(ProjectEdits::of) ?: now.edits) }
        board.drop(id)
    }

    /** Puts the newer listing below the edits. The next save sends them on top of it. */
    fun keepMine() = update { now ->
        val theirs = now.conflict ?: return@update now
        now.copy(edits = now.edits?.movedTo(theirs), conflict = null)
    }

    // Agents and numbers

    /** Looks for versions that an agent sent, while somebody looks at the page. */
    suspend fun watchAgents() {
        while (true) {
            askAgents()
            delay(pauseForAgents())
        }
    }

    private fun pauseForAgents(): Duration {
        val now = services.now()
        val state = state.value
        return when {
            state.agents.any { it.isPending(now) } -> 3_500.milliseconds
            state.deployingAgent(now) != null -> 8.seconds
            // An agent may be connected elsewhere at any moment, which matters most for an empty game.
            state.project?.latest == 0 -> 15.seconds
            else -> 60.seconds
        }
    }

    private val isBusy: Boolean get() = state.value.hasEdits || state.value.work != null || isInterrupted

    private suspend fun askAgents() {
        val found = services.agents(id).getOrNull() ?: return
        update { it.copy(agents = found.toImmutableList()) }
        val before = state.value.project?.latest ?: return
        if (isBusy) return
        // An agent for the whole account belongs to no project, so the list tells no version for it.
        val newest =
            found.mapNotNull { it.latestVersion }.maxOrNull()
                ?: if (state.value.deployingAgent(services.now()) !=
                    null
                ) {
                    services.builds
                        .project(id, isFresh = true)
                        .getOrNull()
                        ?.latest
                } else {
                    null
                }
        if (newest == null || newest <= before || isBusy) return
        reload()
        val now = state.value.project?.latest ?: return
        if (now > before) tell(ProjectNotice.VersionArrived(now))
    }

    /** Who is playing right now. */
    suspend fun impact(): AppResult<GameImpact, AppError> = services.builds.impact(id)

    suspend fun watchNumbers() {
        while (true) {
            readNumbers()
            delay(30.seconds)
        }
    }

    suspend fun readNumbers() = coroutineScope {
        val project = state.value.project ?: return@coroutineScope
        if (project.live == null && project.link == null) return@coroutineScope
        val people = async { impact().getOrNull() }
        val card = if (project.live != null) services.card(id).getOrNull() else null
        // Without an answer the last number of people would be a guess.
        val now = people.await()
        update { it.copy(card = card ?: it.card, impact = now, hasAskedNumbers = true) }
    }

    /** Runs one piece of work. It goes on when the page is left. Null when it is done. */
    internal suspend fun run(
        first: Work,
        steps: suspend () -> Step<ProjectNotice?>,
    ): ProjectFailure? {
        // Null would tell the caller that its work is done.
        if (state.value.work != null) return ProjectFailure.Busy
        update { it.copy(work = first) }
        return scope
            .async {
                val end =
                    try {
                        steps()
                    } finally {
                        update { it.copy(work = null) }
                    }
                when (end) {
                    is Step.Done -> {
                        end.value?.let(::tell)
                        null
                    }
                    is Step.Failed -> {
                        if (end.reason == ProjectFailure.Missing) reload()
                        end.reason
                    }
                }
            }.await()
    }
}
