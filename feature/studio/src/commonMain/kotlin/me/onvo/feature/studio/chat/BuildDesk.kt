package me.onvo.feature.studio.chat

import androidx.compose.runtime.Immutable
import kotlin.time.Clock
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.text.Strings
import me.onvo.domain.build.BuildSession
import me.onvo.domain.build.BuildSessionsLookup
import me.onvo.domain.build.BuilderRepository
import me.onvo.domain.build.GamePlan
import me.onvo.domain.build.MindwireChatClient
import me.onvo.domain.build.MindwireEvent
import me.onvo.domain.session.SessionScopedCache
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.isMember

@Immutable
data class BuildDeskState(
    val access: Access = Access.Unknown,
    val sessions: ImmutableList<BuildSession> = persistentListOf(),
    val isLoading: Boolean = false,
    val problem: AppError? = null,
) {
    enum class Access { Unknown, Off, On }

    val isOn: Boolean get() = access == Access.On
}

/**
 * Account-scoped manager for all MindWire build chats, matching `BuildDesk.swift`.
 * Keeps live [MindwireChatController] instances alive across navigation so work continues
 * while browsing other tabs, and clears cleanly on logout via [SessionScopedCache].
 */
class BuildDesk(
    private val builder: BuilderRepository,
    private val chatClient: MindwireChatClient,
    private val session: SessionStore,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
) : BuildSessionsLookup,
    SessionScopedCache {
    private val _state = MutableStateFlow(BuildDeskState())
    val state: StateFlow<BuildDeskState> = _state.asStateFlow()

    override val sessions: StateFlow<ImmutableList<BuildSession>> =
        _state.map { it.sessions }.stateIn(scope, SharingStarted.Eagerly, persistentListOf())

    private val _closedShortcut = MutableStateFlow("")
    val closedShortcut: StateFlow<String> = _closedShortcut.asStateFlow()

    fun dismissShortcut(mark: String) {
        _closedShortcut.value = mark
    }

    private val chats = mutableMapOf<String, MindwireChatController>()
    private var visibleId: String? = null
    private var loadJob: Job? = null

    val isOn: Boolean get() = _state.value.isOn

    val badge: Int
        get() = _state.value.sessions.count { it.copy(state = stateOf(it)).needsAttention }

    override fun clearSession() {
        loadJob?.cancel()
        loadJob = null
        chats.values.forEach { it.detach() }
        chats.clear()
        visibleId = null
        _closedShortcut.value = ""
        _state.value = BuildDeskState()
    }

    override suspend fun load(again: Boolean) {
        loadJob?.takeIf { it.isActive }?.join()
        if (!session.isMember) return
        if (!again && _state.value.access == BuildDeskState.Access.Off) return
        val job =
            scope.launch {
                _state.update { it.copy(isLoading = true) }
                when (val result = builder.sessions()) {
                    is AppResult.Success -> {
                        val sorted = result.value.sortedByDescending { it.updatedAtRaw }
                        _state.update {
                            it.copy(
                                access = BuildDeskState.Access.On,
                                sessions = sorted.toImmutableList(),
                                isLoading = false,
                                problem = null,
                            )
                        }
                    }
                    is AppResult.Failure -> {
                        val code = result.error.status
                        if (code == 404 || code == 405) {
                            _state.update {
                                it.copy(
                                    access = BuildDeskState.Access.Off,
                                    isLoading = false,
                                    problem = null,
                                )
                            }
                        } else {
                            _state.update { it.copy(isLoading = false, problem = result.error) }
                        }
                    }
                }
            }
        loadJob = job
        job.join()
    }

    fun session(id: String): BuildSession? = _state.value.sessions.firstOrNull { it.id == id }

    /** Live state from an open controller overrides the cached list state. */
    fun stateOf(session: BuildSession): BuildSession.State {
        val chat = chats[session.id] ?: return session.state
        if (chat.pendingPromptCount > 0) return BuildSession.State.Waiting
        if (chat.isRunning || chat.isSubmitting) return BuildSession.State.Working
        if (chat.isLoading) return session.state
        return if (session.state == BuildSession.State.Working || session.state == BuildSession.State.Waiting) {
            BuildSession.State.Idle
        } else {
            session.state
        }
    }

    fun chat(sessionId: String): MindwireChatController = chats.getOrPut(sessionId) {
        MindwireChatController(
            sessionId = sessionId,
            client = chatClient,
            scope = scope,
            onEvent = { event -> heard(event, sessionId) },
        )
    }

    /** Creates a build session and immediately sends the idea (+ optional photo & remix reference). */
    suspend fun start(
        idea: String,
        photoBytes: ByteArray? = null,
        reference: GamePlan.Reference? = null,
    ): AppResult<BuildSession, AppError> {
        val title = BuildSession.titleFrom(idea)
        val created =
            when (val res = builder.createSession(title = title, reference = reference?.id)) {
                is AppResult.Success -> res.value
                is AppResult.Failure -> return res
            }
        _state.update { current ->
            val rest = current.sessions.filterNot { it.id == created.id }
            current.copy(access = BuildDeskState.Access.On, sessions = (listOf(created) + rest).toImmutableList())
        }
        var text = idea.trim()
        if (reference != null) {
            val label = "${reference.title ?: reference.id} (${reference.id})"
            text += "\n\n" + Strings.text("build.chat.reference", "game" to label)
        }
        val photos = photoBytes?.let { listOf(PendingChatPhoto("idea", "idea.jpg", "image/jpeg", it)) }.orEmpty()
        val controller = chat(created.id)
        controller.connect()
        if (!controller.send(explicitText = text, explicitPhotos = photos)) {
            controller.updateDraft(text)
            photos.forEach { controller.addPhoto(it.bytes, it.name, it.mime) }
        }
        return AppResult.success(created)
    }

    suspend fun rename(
        id: String,
        title: String,
    ): EmptyResult<AppError> {
        val clean = title.trim()
        if (clean.isEmpty()) return AppResult.success(Unit)
        return when (val res = builder.renameSession(id, clean)) {
            is AppResult.Success -> {
                updateSession(id) { it.copy(title = clean) }
                AppResult.success(Unit)
            }
            is AppResult.Failure -> res
        }
    }

    suspend fun delete(id: String): EmptyResult<AppError> = when (val res = builder.deleteSession(id)) {
        is AppResult.Success -> {
            chats.remove(id)?.detach()
            _state.update { s -> s.copy(sessions = s.sessions.filterNot { it.id == id }.toImmutableList()) }
            AppResult.success(Unit)
        }
        is AppResult.Failure -> res
    }

    fun opened(id: String) {
        visibleId = id
        if (session(id)?.state == BuildSession.State.Ready) {
            updateSession(id) { it.copy(state = BuildSession.State.Idle) }
            scope.launch { builder.markSeen(id) }
        }
    }

    fun closed(id: String) {
        if (visibleId == id) visibleId = null
        val controller = chats[id] ?: return
        if (!controller.isRunning && controller.draft.isEmpty()) {
            controller.detach()
            chats.remove(id)
        }
    }

    private fun heard(
        event: MindwireEvent,
        sessionId: String,
    ) {
        val now = clock.now()
        val nowRaw = now.toString()
        when (event.type) {
            MindwireEvent.Type.ToolResult -> {
                val staged = BuildSteps.stagedVersion(event.tool?.output) ?: return
                updateSession(sessionId) { s ->
                    s.copy(
                        game = staged.game,
                        version = staged.version,
                        image = staged.images.firstOrNull() ?: s.image,
                        updatedAt = now,
                        updatedAtRaw = nowRaw,
                        state = if (visibleId != sessionId) BuildSession.State.Ready else s.state,
                    )
                }
            }
            MindwireEvent.Type.Result, MindwireEvent.Type.Error -> {
                updateSession(sessionId) { s -> s.copy(updatedAt = now, updatedAtRaw = nowRaw) }
                if (visibleId != sessionId) {
                    val controller = chats[sessionId]
                    if (controller != null && !controller.isRunning && controller.draft.isEmpty()) {
                        controller.detach()
                        chats.remove(sessionId)
                    }
                }
            }
            else -> Unit
        }
    }

    private fun updateSession(
        id: String,
        edit: (BuildSession) -> BuildSession,
    ) {
        _state.update { s ->
            val updated = s.sessions.map { if (it.id == id) edit(it) else it }
            s.copy(sessions = updated.toImmutableList())
        }
    }
}
