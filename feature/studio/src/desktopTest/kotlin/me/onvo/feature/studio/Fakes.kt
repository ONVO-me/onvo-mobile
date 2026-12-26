package me.onvo.feature.studio

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentLink
import me.onvo.domain.agents.AgentPermissions
import me.onvo.domain.agents.AgentType
import me.onvo.domain.agents.AgentsRepository
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.build.GamePlan
import me.onvo.domain.build.NewGame
import me.onvo.domain.build.Project
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.people.Author
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.upload.CheckResult
import me.onvo.upload.CheckedGame
import me.onvo.upload.GameSize
import me.onvo.upload.GameSourceKind
import me.onvo.upload.GameUpload
import me.onvo.upload.GameUploads
import me.onvo.upload.PickedFiles
import me.onvo.upload.UploadTarget

/** Answers nothing. A test that gets here asks for something it should not need. */
internal inline fun <reified T : Any> nothing(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { proxy, method, _ ->
        when (method.name) {
            "toString" -> T::class.java.simpleName
            "hashCode" -> System.identityHashCode(proxy)
            else -> throw InvocationTargetException(IllegalStateException("${T::class.java.simpleName}.${method.name}"))
        }
    } as T

internal val offline: AppError = AppError.Network.NoConnection()

internal val now: Instant = Instant.parse("2026-01-01T12:00:00Z")

internal fun member(id: String = "u1") = SessionState.Member(Author(id = id, username = "sample"))

internal class FakeSession(
    start: SessionState = SessionState.Guest,
) : SessionStore by nothing() {
    override val state = MutableStateFlow(start)
}

internal fun game(
    id: String,
    title: String,
) = Game(id = id, version = 1, manifest = GameManifest(title = title), creator = "studio", creatorProfile = GameCreator(id = "c1"))

internal class FakeGames(
    var popular: AppResult<List<Game>, AppError> = AppResult.success(emptyList()),
) : GamesRepository by nothing() {
    var answer: AppResult<Game, AppError> = AppResult.success(game("night_run", "Night Run"))

    override suspend fun load(id: String) = answer

    override fun games(query: GameQuery) = PageSource { _ ->
        when (val found = popular) {
            is AppResult.Success -> AppResult.success(Page(found.value, null))
            is AppResult.Failure -> found
        }
    }
}

internal class FakeBuilds : BuildRepository by nothing() {
    var plan: BuildRepository.SavedPlan? = null
    val saved = mutableListOf<GamePlan>()
    val created = mutableListOf<NewGame>()
    var createAnswer: AppError? = null
    val projects = mutableMapOf<String, Project>()
    var projectAnswer: AppError = offline
    val versions = MutableSharedFlow<Int>(extraBufferCapacity = 4)

    override fun peek(game: String): Project? = null

    override suspend fun project(
        game: String,
        isFresh: Boolean,
    ): AppResult<Project, AppError> = projects[game]?.let { AppResult.success(it) } ?: AppResult.failure(projectAnswer)

    override suspend fun create(game: NewGame): AppResult<Project, AppError> {
        created += game
        return createAnswer?.let { AppResult.failure(it) } ?: AppResult.success(Project(game.id, game.listing))
    }

    override suspend fun loadPlan() = plan

    override suspend fun savePlan(
        plan: GamePlan,
        picture: ByteArray?,
    ) {
        saved += plan
    }

    override fun newVersions(game: String): Flow<Int> = versions
}

internal class FakeAgents : AgentsRepository by nothing() {
    override val connections = MutableStateFlow<LoadState<List<AgentAccess>>>(LoadState.Idle)
    var list: AppResult<List<AgentAccess>, AppError> = AppResult.success(emptyList())
    var link: AppResult<AgentLink, AppError> = AppResult.failure(offline)
    val links = mutableListOf<Pair<AgentConsent, String?>>()
    var linkedType: AgentType? = null
    val revoked = mutableListOf<String>()

    override suspend fun load() = list

    override suspend fun permissions(): AppResult<AgentPermissions, AppError> = AppResult.failure(offline)

    override suspend fun createLink(
        consent: AgentConsent,
        replacing: String?,
        agentType: AgentType?,
    ): AppResult<AgentLink, AppError> {
        links += consent to replacing
        linkedType = agentType
        return link
    }

    override suspend fun revoke(
        id: String,
        onlyPending: Boolean,
    ): EmptyResult<AppError> {
        revoked += id
        return AppResult.success(Unit)
    }
}

internal val size =
    GameSize.of(
        listOf(
            "index.html" to 48_000L,
            "game.js" to 620_000L,
            "assets/hero.png" to 2_400_000L,
            "assets/theme.ogg" to 3_100_000L,
            "assets/car.glb" to 1_700_000L,
            "data.json" to 90_000L,
        ),
    )

internal fun checked(
    name: String = "Night run.zip",
    title: String = "Night Run",
) = CheckedGame("files", name, GameSourceKind.Archive, size, title)

internal class FakeUploads : GameUploads {
    override val current = MutableStateFlow<GameUpload?>(null)
    var result: CheckResult = CheckResult.Ready(checked())
    val asked = mutableListOf<Pair<PickedFiles, String?>>()
    val started = mutableListOf<UploadTarget>()
    val discarded = mutableListOf<CheckedGame>()
    var forgotten = 0

    override suspend fun check(
        files: PickedFiles,
        entry: String?,
    ): CheckResult {
        asked += files to entry
        return result
    }

    override fun discard(game: CheckedGame) {
        discarded += game
    }

    override fun start(
        game: CheckedGame,
        target: UploadTarget,
    ) {
        started += target
    }

    override fun goOn() = Unit

    override fun stop() = Unit

    override fun forget() {
        forgotten += 1
        current.value = null
    }
}
