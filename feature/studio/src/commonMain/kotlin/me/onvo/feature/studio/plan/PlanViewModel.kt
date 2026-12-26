package me.onvo.feature.studio.plan

import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.onvo.core.error.isNotFound
import me.onvo.core.format.clippedTo
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.domain.build.AgentBriefing
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.build.GamePlan
import me.onvo.domain.build.NewGame
import me.onvo.domain.build.ProjectFailure
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.mvi.MviViewModel

/** The idea and the plan of the Create page. Every change is kept on this phone. */
class PlanViewModel(
    private val builds: BuildRepository,
    private val games: GamesRepository,
    private val session: SessionStore,
    private val dice: IdeaDice = IdeaDice(),
) : MviViewModel<PlanState, PlanIntent, PlanEffect>(PlanState()) {
    /** Empty for a guest. Null until somebody is known. */
    private var account: String? = null
    private var saving: Job? = null
    private var checking: Job? = null

    /** A picture that is not written down yet. */
    private var newPicture: PlanPicture? = null

    /** Writes arrive in the order they were made. */
    private val writing = Mutex()

    init {
        viewModelScope.launch {
            session.state
                .map {
                    when (it) {
                        is SessionState.Member -> it.id
                        SessionState.Guest -> ""
                        SessionState.SignedOut -> SIGNED_OUT
                        SessionState.Launching -> null
                    }
                }.distinctUntilChanged()
                .collect { if (it != null) use(it) }
        }
    }

    // Account

    /** Reads the plan of this account. What a guest has begun goes with them into the account. */
    private suspend fun use(next: String) {
        val before = account
        if (next == before) return
        account = next
        saving?.cancel()
        if (next == SIGNED_OUT) {
            // The repository has thrown the file away with everything else of the account.
            newPicture = null
            return update { PlanState() }
        }
        if (before == "" && !state.value.plan.isEmpty) return write()
        if (before != null && before != "" && before != SIGNED_OUT) {
            newPicture = null
            update { PlanState() }
        }
        val kept = builds.loadPlan()
        if (account != next) return
        update {
            // Somebody may have typed, or come from Remix, while the file was read.
            val isUntouched = plan.idea.isEmpty() && picture == null && !plan.isStarted
            if (kept == null || !isUntouched) {
                copy(isLoaded = true)
            } else {
                copy(
                    plan = kept.plan.copy(reference = plan.reference ?: kept.plan.reference, hasPicture = kept.picture != null),
                    picture = kept.picture?.let(::PlanPicture),
                    isLoaded = true,
                )
            }
        }
        checkReference()
    }

    private fun edit(change: PlanState.() -> PlanState) {
        val before = state.value.plan
        update(change)
        if (state.value.plan != before || newPicture != null) keep()
    }

    /** Shortly after the last change. */
    private fun keep() {
        if (account == null || account == SIGNED_OUT) return
        saving?.cancel()
        saving =
            viewModelScope.launch {
                delay(400.milliseconds)
                write()
            }
    }

    private suspend fun write() = withContext(NonCancellable) {
        writing.withLock {
            // Signed out while this waited: the plan is for nobody.
            if (account == null || account == SIGNED_OUT) return@withLock
            val picture = newPicture
            builds.savePlan(state.value.plan, picture?.bytes)
            if (newPicture === picture) newPicture = null
        }
    }

    // Intents

    override fun onIntent(intent: PlanIntent) {
        when (intent) {
            is PlanIntent.Type -> type(intent.idea)
            PlanIntent.Roll -> choose(dice.roll())
            is PlanIntent.Choose -> choose(intent.idea.also(dice::picked))
            is PlanIntent.Remix -> remix(intent.game)
            PlanIntent.RemoveReference -> {
                checking?.cancel()
                edit { copy(plan = plan.copy(reference = null), reference = ReferenceState.Known) }
            }
            is PlanIntent.AddPicture -> {
                if (intent.picture == null) return update { copy(hasPictureProblem = true) }
                newPicture = intent.picture
                edit { copy(plan = plan.copy(hasPicture = true), picture = intent.picture, hasPictureProblem = false) }
            }
            PlanIntent.RemovePicture -> {
                newPicture = null
                edit { copy(plan = plan.copy(hasPicture = false), picture = null, hasPictureProblem = false) }
            }
            PlanIntent.StartOver -> {
                checking?.cancel()
                newPicture = null
                edit { PlanState(isLoaded = true) }
            }
            PlanIntent.Open -> {
                update { copy(step = PlanStep.next(plan), problem = null) }
                lookForProject()
            }
            PlanIntent.Close -> {
                update { copy(step = null) }
                keepNow()
            }
            is PlanIntent.Go -> update { copy(step = intent.step, problem = null) }
            PlanIntent.Next -> next()
            is PlanIntent.Answer -> edit { copy(plan = plan.with(intent.topic, intent.text.clippedTo(GamePlan.ANSWER_LIMIT))) }
            is PlanIntent.Edit -> edit { copy(plan = intent.change(plan)) }
            PlanIntent.Send -> send()
            PlanIntent.Share -> {
                val shown = state.value
                send(PlanEffect.Share(brief(shown), title(shown.plan), shown.picture))
            }
            PlanIntent.Draft -> draft()
            PlanIntent.KeepNow -> keepNow()
            PlanIntent.LookForProject -> lookForProject()
        }
    }

    private fun keepNow() {
        if (saving?.isActive != true) return
        saving?.cancel()
        viewModelScope.launch { write() }
    }

    // Idea

    private fun type(text: String) {
        val idea = text.clippedTo(GamePlan.IDEA_LIMIT)
        edit { copy(plan = plan.copy(idea = idea), preset = preset?.takeIf { idea == Strings.text(it.textKey) }) }
    }

    private fun choose(idea: IdeaPreset) = edit { copy(plan = plan.using(idea, Strings.text(idea.textKey)), preset = idea) }

    // Reference

    private fun remix(game: GamePlan.Reference) {
        // Nobody else could open a game behind a private link.
        if (!GameID.isValid(game.id) || GameID.isLink(game.id)) return send(PlanEffect.Toast("studio.create.reference.missing"))
        edit { copy(plan = plan.copy(reference = game)) }
        checkReference()
    }

    /** The game may have left the Store since. Without a connection it stays as it is. */
    private fun checkReference() {
        val reference = state.value.plan.reference ?: return
        checking?.cancel()
        update { copy(reference = if (reference.title == null) ReferenceState.Loading else ReferenceState.Known) }
        checking =
            viewModelScope.launch {
                when (val answer = games.load(reference.id)) {
                    is AppResult.Success -> {
                        val game = answer.value
                        edit {
                            if (plan.reference?.id != reference.id) return@edit this
                            val shown = GamePlan.Reference(game.id, game.text(Strings.language.value).title, game.cover, game.creator)
                            copy(plan = plan.copy(reference = shown), reference = ReferenceState.Known)
                        }
                    }
                    is AppResult.Failure ->
                        update {
                            if (plan.reference?.id != reference.id) return@update this
                            copy(reference = if (answer.error.isNotFound) ReferenceState.Missing else ReferenceState.Known)
                        }
                }
            }
    }

    // Sheet

    private fun next() = edit {
        when (val step = step) {
            is PlanStep.Question -> copy(plan = plan.seeing(step.topic), step = PlanStep.all[step.index + 1])
            PlanStep.Details -> copy(step = PlanStep.Brief)
            else -> this
        }
    }

    // Result

    /** Without a game that nobody can open any more. */
    private fun sendable(state: PlanState): GamePlan =
        if (state.reference == ReferenceState.Missing) state.plan.copy(reference = null) else state.plan

    private fun brief(state: PlanState): String = sendable(state).brief(
        GamePlan.Words(
            topics = GamePlan.Topic.entries.associateWith { Strings.text("studio.brief.${it.wire}") },
            fresh = Strings.text("studio.brief.line.fresh"),
            saved = Strings.text("studio.brief.line.saved"),
            capacity = Strings.text("studio.players.capacity"),
            guests = Strings.text("studio.brief.line.guests"),
            account = Strings.text("studio.brief.line.account"),
        ),
    )

    private fun title(plan: GamePlan): String = plan.title.trim().ifEmpty { Strings.text("studio.new.untitled") }

    /** The game gets its ID here, whether or not a draft exists already. */
    private fun send() {
        edit { copy(plan = plan.claimed()) }
        val shown = state.value
        val id = shown.plan.gameId ?: return
        update { copy(step = null) }
        keepNow()
        send(PlanEffect.HandOver(AgentBriefing(id, shown.plan.hasProject, brief(shown), sendable(shown).reference?.id)))
    }

    /** Makes the draft, once. An agent that was sent the plan may have made it already. */
    private fun draft() {
        if (state.value.isCreating) return
        edit { copy(plan = plan.claimed()) }
        val plan = state.value.plan
        val id = plan.gameId ?: return
        if (plan.hasProject) {
            update { copy(step = null) }
            keepNow()
            return send(PlanEffect.OpenProject(id))
        }
        update { copy(isCreating = true, problem = null) }
        viewModelScope.launch {
            val listing = plan.listing(untitled = Strings.text("studio.new.untitled"), language = Strings.language.value)
            val answer = builds.create(NewGame(listing, id))
            update { copy(isCreating = false) }
            if (state.value.plan.gameId != id) return@launch
            when (answer) {
                is AppResult.Success -> {
                    edit { copy(plan = this.plan.copy(hasProject = true), step = null) }
                    send(PlanEffect.OpenProject(id))
                }
                is AppResult.Failure -> {
                    update { copy(problem = ProjectFailure.of(answer.error).textKey) }
                    send(PlanEffect.Failed)
                }
            }
        }
    }

    private fun lookForProject() {
        val plan = state.value.plan
        val id = plan.gameId ?: return
        if (plan.hasProject || session.state.value !is SessionState.Member) return
        viewModelScope.launch {
            if (builds.project(id, isFresh = true) !is AppResult.Success) return@launch
            edit { if (this.plan.gameId == id) copy(plan = this.plan.copy(hasProject = true)) else this }
        }
    }

    private companion object {
        /** No account can be called this. */
        const val SIGNED_OUT = " "
    }
}
