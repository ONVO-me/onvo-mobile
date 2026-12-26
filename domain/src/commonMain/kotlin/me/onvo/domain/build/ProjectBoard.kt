package me.onvo.domain.build

import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.result.AppResult
import me.onvo.domain.session.SessionScopedCache

/** What everybody can know about the own games of this login. */
data class ProjectBoardState(
    /** Newest change first. */
    val projects: ImmutableList<Project> = persistentListOf(),
    val phase: Phase = Phase.Idle,
    /** All pages are here, so the counts are right. */
    val isComplete: Boolean = false,
    /** The list is there, and reading it again did not work. */
    val refreshError: AppError? = null,
    /** Edits that wait on this phone, by game. */
    val edits: ImmutableMap<String, ProjectEdits> = persistentMapOf(),
) {
    sealed interface Phase {
        data object Idle : Phase

        data object Loading : Phase

        data object Loaded : Phase

        /** There is nothing to show. A failed refresh is in [refreshError] instead. */
        data class Failed(val error: AppError) : Phase
    }

    fun project(id: String): Project? = projects.firstOrNull { it.id == id }
}

/**
 * The own games of one login. The list, open project pages and an import share it, so a change in
 * one place is right everywhere. Call it from the main thread, where [scope] runs too.
 */
class ProjectBoard(
    private val builds: BuildRepository,
    private val store: EditStore,
    private val scope: CoroutineScope,
    /** Who is signed in. Null for guests. */
    private val account: () -> String?,
    private val now: () -> Instant = Clock.System::now,
) : SessionScopedCache {
    private val current = MutableStateFlow(ProjectBoardState())
    val state: StateFlow<ProjectBoardState> = current.asStateFlow()

    private val arrived = MutableSharedFlow<String>(extraBufferCapacity = 16)

    /** Games that got a version from outside of their page, such as an import. */
    val uploads: SharedFlow<String> = arrived.asSharedFlow()

    private var loading: Job? = null
    private var loadedAt: Instant? = null

    /**
     * Changes made here while a page was on its way. Its older rows must not undo them. Null
     * stands for a game that is gone.
     */
    private val changes = mutableMapOf<String, Project?>()

    /** Read on their own by a project page or an import. */
    private val applied = mutableSetOf<String>()
    private var hasReadEdits = false
    private var hasReadCache = false

    /** Answers for an account that signed out are dropped. */
    private var login = 0

    init {
        scope.launch { builds.arrivals.collect(::readAgain) }
    }

    fun project(id: String): Project? = current.value.project(id)

    fun edits(id: String): ProjectEdits? = current.value.edits[id]

    // Loading

    /** On every appearance. Asks again only after a while. */
    suspend fun load() {
        readEdits()
        val state = current.value
        val last = loadedAt
        if (state.phase == ProjectBoardState.Phase.Loaded && state.refreshError == null && last != null && now() - last < FRESH) return
        refresh()
    }

    suspend fun refresh() {
        val job = loading?.takeIf { it.isActive } ?: scope.launch { read(login) }.also { loading = it }
        job.join()
    }

    private suspend fun read(mine: Int) {
        if (current.value.projects.isEmpty()) current.update { it.copy(phase = ProjectBoardState.Phase.Loading) }
        val source = builds.projects()
        if (loadedAt == null && !hasReadCache) {
            hasReadCache = true
            val known = source.cached()
            if (mine != login) return
            if (known != null) showKnown(known)
        }
        changes.clear()

        val found = LinkedHashMap<String, Project>()
        val isFirst = loadedAt == null
        var cursor: String? = null
        while (true) {
            val answer = source.load(cursor)
            if (mine != login) return
            when (answer) {
                is AppResult.Failure -> return failed(answer.error)
                is AppResult.Success -> {
                    val page = answer.value
                    // Without a connection the answer is the list of last time.
                    page.savedBecause?.let { reason ->
                        showKnown(page)
                        return failed(reason)
                    }
                    // A game that was saved between two pages comes twice.
                    page.items.forEach { draft -> if (draft.id !in found) found[draft.id] = draft }
                    cursor = page.next.takeIf { page.items.isNotEmpty() && it != cursor }
                }
            }
            if (isFirst || cursor == null) show(found.values.toList())
            if (cursor == null) break
        }
        loadedAt = now()
        current.update { it.copy(isComplete = true, refreshError = null) }
    }

    private fun failed(error: AppError) = current.update {
        if (it.projects.isEmpty()) it.copy(phase = ProjectBoardState.Phase.Failed(error)) else it.copy(refreshError = error)
    }

    /** The list of last time. A project page that was opened first is already here and newer. */
    private fun showKnown(page: Page<Project>) {
        val rows = page.items.filter { project(it.id) == null && it.id !in changes }
        if (rows.isEmpty()) return
        current.update { it.copy(projects = (it.projects + rows).toImmutableList(), phase = ProjectBoardState.Phase.Loaded) }
    }

    private fun show(answer: List<Project>) {
        val rows = answer.filterNot { it.id in changes }.toMutableList()
        rows.addAll(0, changes.values.filterNotNull())
        for (known in current.value.projects) {
            if (known.id in changes) continue
            val index = rows.indexOfFirst { it.id == known.id }
            when {
                index >= 0 -> if (rows[index].updatedAt < known.updatedAt) rows[index] = known
                known.id in applied -> rows += known
            }
        }
        val sorted = rows.sortedByDescending { it.updatedAt }.toImmutableList()
        current.update { it.copy(projects = sorted, phase = ProjectBoardState.Phase.Loaded) }
    }

    // Changes

    /** Something newer about one game, from its page or an import. */
    fun apply(project: Project) {
        changes[project.id] = project
        applied += project.id
        current.update { state ->
            val rows = state.projects.toMutableList()
            val index = rows.indexOfFirst { it.id == project.id }
            if (index >= 0) {
                val isNewer = rows[index].updatedAt != project.updatedAt
                rows.removeAt(index)
                rows.add(if (isNewer) 0 else index, project)
            } else {
                rows.add(0, project)
            }
            state.copy(projects = rows.toImmutableList(), phase = ProjectBoardState.Phase.Loaded)
        }
    }

    /** The server does not know the game any more. */
    fun forget(id: String) {
        changes[id] = null
        applied -= id
        current.update { state -> state.copy(projects = state.projects.filterNot { it.id == id }.toImmutableList()) }
    }

    /** An import or an agent changed a game outside of its page. The page and the list read it again. */
    private fun readAgain(game: String) {
        arrived.tryEmit(game)
        val mine = login
        scope.launch {
            val answer = builds.project(game, isFresh = true)
            if (answer is AppResult.Success && mine == login) apply(answer.value)
        }
    }

    // Edits on this phone

    suspend fun readEdits() {
        val owner = account() ?: return
        if (hasReadEdits) return
        hasReadEdits = true
        val mine = login
        store.keepOnly(owner)
        val kept = store.all(owner)
        if (mine != login) return
        current.update { state -> state.copy(edits = (kept.associateBy { it.id } + state.edits).toImmutableMap()) }
    }

    /** Keeps edits, or lets them go when nothing is left of them. */
    suspend fun keep(value: ProjectEdits) {
        val owner = account() ?: return
        if (value.hasChanges) {
            current.update { it.copy(edits = (it.edits + (value.id to value)).toImmutableMap()) }
            store.save(owner, value)
        } else {
            current.update { it.copy(edits = (it.edits - value.id).toImmutableMap()) }
            store.forget(owner, value.id)
        }
    }

    suspend fun drop(id: String) {
        val owner = account() ?: return
        current.update { it.copy(edits = (it.edits - id).toImmutableMap()) }
        store.remove(owner, id)
    }

    /** Keeps a picture for [Artwork.Source.Picked]. Null when there is no room for it. */
    suspend fun addPicture(
        game: String,
        picture: ByteArray,
    ): String? = account()?.let { store.add(it, game, picture) }

    suspend fun readPicture(
        game: String,
        file: String,
    ): ByteArray? = account()?.let { store.read(it, game, file) }

    /** Where the image loader finds a picture of this phone. */
    fun pictureAddress(
        game: String,
        file: String,
    ): String? = account()?.let { store.picture(it, game, file) }

    /** Unsaved edits and pictures leave the phone together with the account. */
    override fun clearSession() {
        login += 1
        loading?.cancel()
        loading = null
        loadedAt = null
        hasReadEdits = false
        hasReadCache = false
        changes.clear()
        applied.clear()
        current.value = ProjectBoardState()
        scope.launch { store.keepOnly(null) }
    }

    companion object {
        private val FRESH = 15.seconds
    }
}
