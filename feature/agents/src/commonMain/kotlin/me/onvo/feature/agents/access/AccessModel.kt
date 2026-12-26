package me.onvo.feature.agents.access

import androidx.compose.runtime.Immutable
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentLife
import me.onvo.domain.agents.AgentPermissions
import me.onvo.feature.agents.state.AgentBoard
import me.onvo.feature.agents.state.AgentChoice
import me.onvo.feature.agents.state.AgentGames
import me.onvo.feature.agents.state.AgentLimits
import me.onvo.feature.agents.state.AgentLimits.Target
import me.onvo.feature.agents.state.GamesState

/** The permissions while somebody puts them together. Nothing counts before [AccessIntent.Apply]. */
@Immutable
data class EditorState(
    /** Null until the list of permissions is there. */
    val limits: AgentLimits? = null,
    val query: String = "",
    val newId: String = "",
    val link: String = "",
    val lookup: LinkLookup = LinkLookup.Nothing,
)

enum class LinkLookup(
    val textKey: String?,
) {
    Nothing(null),
    Looking(null),
    Found(null),
    NoAddress("agents.limits.linkError"),
    Gone("agents.limits.unavailable"),
    Failed("agents.error.network"),
}

@Immutable
data class AccessState(
    val choice: AgentChoice = AgentChoice(),
    val catalog: LoadState<AgentPermissions> = LoadState.Idle,
    val games: GamesState = GamesState(),
    /** Null while the editor is closed. */
    val editor: EditorState? = null,
) {
    val consent: AgentConsent? get() = choice.consent(catalog.value)

    /** Everything but full access needs the list of permissions. */
    val needsCatalog: Boolean
        get() = choice.kind != null && choice.kind != AgentChoice.Kind.Full && catalog.value == null
}

enum class TargetKind { Account, Mine, New, Published }

val Target.kind: TargetKind
    get() =
        when (this) {
            Target.Account -> TargetKind.Account
            is Target.Mine -> TargetKind.Mine
            is Target.New -> TargetKind.New
            is Target.Published -> TargetKind.Published
        }

sealed interface AccessIntent {
    data class Choose(
        val kind: AgentChoice.Kind,
    ) : AccessIntent

    data class ChooseGame(
        val id: String,
    ) : AccessIntent

    data class ChooseLife(
        val life: AgentLife,
    ) : AccessIntent

    data object LoadCatalog : AccessIntent

    data object LoadGames : AccessIntent

    // The editor

    data object Edit : AccessIntent

    data object CloseEditor : AccessIntent

    data object Apply : AccessIntent

    data class Aim(
        val kind: TargetKind,
    ) : AccessIntent

    data class AimAtGame(
        val id: String,
    ) : AccessIntent

    data class TypeId(
        val text: String,
    ) : AccessIntent

    data class TypeLink(
        val text: String,
    ) : AccessIntent

    data class Search(
        val query: String,
    ) : AccessIntent

    data class Preset(
        val preset: AgentLimits.Preset,
    ) : AccessIntent

    data class Toggle(
        val scope: String,
    ) : AccessIntent

    data class Confirm(
        val isConfirmed: Boolean,
    ) : AccessIntent

    data class EditLife(
        val life: AgentLife,
    ) : AccessIntent
}

/** What the next agent may do. A part of the connect panel and of the question of a waiting app. */
class AccessModel(
    private val scope: CoroutineScope,
    private val board: AgentBoard,
    private val games: AgentGames,
    /** Null when the person has to choose first. */
    start: AgentChoice.Kind?,
    private val newId: () -> String = { AgentLimits.newId() },
) {
    private data class Own(
        val choice: AgentChoice,
        val editor: EditorState?,
    )

    private val own = MutableStateFlow(Own(AgentChoice(kind = start), null))
    private var looking: Job? = null

    val state: StateFlow<AccessState> =
        combine(own, board.state, games.state) { own, board, games ->
            AccessState(own.choice, board.catalog, games, own.editor)
        }.stateIn(scope, SharingStarted.Eagerly, AccessState(AgentChoice(kind = start)))

    private val catalog: AgentPermissions? get() = board.state.value.catalog.value

    /** The current answer, without waiting for [state] to follow. */
    val consent: AgentConsent? get() = own.value.choice.consent(catalog)

    init {
        scope.launch { games.state.collect { chooseOnly() } }
        // The editor opens at once and fills when the list arrives.
        scope.launch { board.state.collect { fillEditor() } }
    }

    fun load() {
        scope.launch { board.loadCatalog() }
        if (games.state.value.projects.value == null) scope.launch { games.load() }
    }

    fun onIntent(intent: AccessIntent) {
        when (intent) {
            is AccessIntent.Choose -> choose(intent.kind)
            is AccessIntent.ChooseGame -> change { it.copy(game = intent.id) }
            is AccessIntent.ChooseLife -> change { it.copy(life = intent.life) }
            AccessIntent.LoadCatalog -> scope.launch { board.loadCatalog() }
            AccessIntent.LoadGames -> scope.launch { games.load() }
            AccessIntent.Edit -> openEditor()
            AccessIntent.CloseEditor -> closeEditor()
            AccessIntent.Apply -> apply()
            is AccessIntent.Aim -> aim(intent.kind)
            is AccessIntent.AimAtGame -> limits { it.aim(Target.Mine(intent.id), this) }
            is AccessIntent.TypeId -> typeId(intent.text)
            is AccessIntent.TypeLink -> typeLink(intent.text)
            is AccessIntent.Search -> edit { it.copy(query = intent.query) }
            is AccessIntent.Preset -> limits { it.apply(intent.preset, this) }
            is AccessIntent.Toggle -> limits { it.toggle(intent.scope) }
            is AccessIntent.Confirm -> limits { it.copy(isConfirmed = intent.isConfirmed) }
            is AccessIntent.EditLife -> limits { it.copy(life = intent.life) }
        }
    }

    private fun change(change: (AgentChoice) -> AgentChoice) = own.update { it.copy(choice = change(it.choice)) }

    private fun edit(change: (EditorState) -> EditorState) = own.update { it.copy(editor = it.editor?.let(change)) }

    private fun limits(change: AgentPermissions.(AgentLimits) -> AgentLimits) {
        val catalog = catalog ?: return
        edit { editor -> editor.copy(limits = editor.limits?.let { catalog.change(it) }) }
    }

    private fun choose(kind: AgentChoice.Kind) {
        // Custom access counts once something was put together.
        if (kind == AgentChoice.Kind.Custom && own.value.choice.limits == null) return openEditor()
        change { it.copy(kind = kind) }
        chooseOnly()
    }

    /** With a single project there is nothing to choose. */
    private fun chooseOnly() {
        val choice = own.value.choice
        if (choice.kind != AgentChoice.Kind.Game || choice.game != null) return
        val only =
            games.state.value.projects.value
                ?.singleOrNull() ?: return
        change { it.copy(game = only.id) }
    }

    // The editor

    private fun openEditor() {
        val limits = own.value.choice.limits
        val target = limits?.target
        own.update {
            it.copy(
                editor =
                    EditorState(
                        limits = limits,
                        newId = (target as? Target.New)?.game.orEmpty(),
                        link = (target as? Target.Published)?.game.orEmpty(),
                        lookup = if ((target as? Target.Published)?.game != null) LinkLookup.Found else LinkLookup.Nothing,
                    ),
            )
        }
        fillEditor()
        load()
    }

    private fun fillEditor() {
        val editor = own.value.editor ?: return
        val catalog = catalog ?: return
        if (editor.limits == null) edit { it.copy(limits = AgentLimits.of(Target.Account, catalog)) }
    }

    private fun closeEditor() {
        looking?.cancel()
        own.update { it.copy(editor = null) }
    }

    private fun apply() {
        val limits = own.value.editor?.limits ?: return
        val catalog = catalog ?: return
        if (limits.problem(catalog, games.state.value.ids) != null) return
        looking?.cancel()
        own.update { Own(it.choice.copy(kind = AgentChoice.Kind.Custom, limits = limits), null) }
    }

    private fun aim(kind: TargetKind) {
        val editor = own.value.editor ?: return
        if (editor.limits?.target?.kind == kind) return
        looking?.cancel()
        when (kind) {
            TargetKind.Account -> limits { it.aim(Target.Account, this) }
            TargetKind.Mine ->
                limits {
                    it.aim(
                        Target.Mine(
                            games.state.value.projects.value
                                ?.singleOrNull()
                                ?.id,
                        ),
                        this,
                    )
                }
            TargetKind.New -> {
                val id = editor.newId.ifEmpty(newId)
                edit { it.copy(newId = id) }
                limits { it.aim(Target.New(id), this) }
            }
            TargetKind.Published -> {
                limits { it.aim(Target.Published(), this) }
                typeLink(editor.link)
            }
        }
    }

    private fun typeId(text: String) {
        val id = text.trim().lowercase()
        edit { it.copy(newId = id) }
        limits { it.aim(Target.New(id), this) }
    }

    private fun typeLink(text: String) {
        looking?.cancel()
        // What was found for the old text must not be allowed for the new one.
        limits { it.aim(Target.Published(), this) }
        edit { it.copy(link = text, lookup = LinkLookup.Nothing) }
        if (text.isBlank()) return
        looking =
            scope.launch {
                delay(TYPING)
                val id = AgentLimits.gameIn(text) ?: return@launch edit { it.copy(lookup = LinkLookup.NoAddress) }
                edit { it.copy(lookup = LinkLookup.Looking) }
                when (val answer = games.published(id)) {
                    is AppResult.Failure -> edit { it.copy(lookup = LinkLookup.Failed) }
                    is AppResult.Success -> {
                        val game = answer.value ?: return@launch edit { it.copy(lookup = LinkLookup.Gone) }
                        limits { it.aim(Target.Published(game.id, game.isOnline), this) }
                        edit { it.copy(lookup = LinkLookup.Found) }
                    }
                }
            }
    }

    private companion object {
        val TYPING = 500.milliseconds
    }
}
