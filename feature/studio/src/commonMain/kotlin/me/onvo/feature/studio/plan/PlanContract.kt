package me.onvo.feature.studio.plan

import androidx.compose.runtime.Immutable
import me.onvo.domain.build.AgentBriefing
import me.onvo.domain.build.GamePlan

/** The bytes of a JPEG. They compare by identity, because a new picture is always a new array. */
@Immutable
class PlanPicture(
    val bytes: ByteArray,
)

enum class ReferenceState { Known, Loading, Missing }

@Immutable
data class PlanState(
    val plan: GamePlan = GamePlan(),
    val picture: PlanPicture? = null,
    val reference: ReferenceState = ReferenceState.Known,
    val preset: IdeaPreset? = null,
    /** The page stays quiet until it knows whether there is a plan to go on with. */
    val isLoaded: Boolean = false,
    val hasPictureProblem: Boolean = false,
    val isCreating: Boolean = false,
    /** The key of a text. */
    val problem: String? = null,
    /** Null while the sheet is closed. */
    val step: PlanStep? = null,
) {
    /** The dice and the ideas only write into an empty field, or over another idea of theirs. */
    val canRoll: Boolean get() = plan.idea.isBlank() || preset != null
    val canPlan: Boolean get() = plan.hasIdea || plan.isStarted
}

/** The pages of the plan, in their order. */
sealed interface PlanStep {
    data class Question(
        val topic: GamePlan.Topic,
    ) : PlanStep

    data object Details : PlanStep

    data object Brief : PlanStep

    val index: Int get() = all.indexOf(this)

    companion object {
        val all: List<PlanStep> = GamePlan.Topic.entries.map(::Question) + Details + Brief

        /** Goes on where somebody stopped. */
        fun next(plan: GamePlan): PlanStep = GamePlan.Topic.entries
            .firstOrNull { it !in plan.seen }
            ?.let(::Question) ?: Brief
    }
}

sealed interface PlanIntent {
    data class Type(
        val idea: String,
    ) : PlanIntent

    data object Roll : PlanIntent

    data class Choose(
        val idea: IdeaPreset,
    ) : PlanIntent

    data class Remix(
        val game: GamePlan.Reference,
    ) : PlanIntent

    data object RemoveReference : PlanIntent

    /** Null when the picture could not be read. */
    data class AddPicture(
        val picture: PlanPicture?,
    ) : PlanIntent

    data object RemovePicture : PlanIntent

    data object StartOver : PlanIntent

    // The sheet

    data object Open : PlanIntent

    data object Close : PlanIntent

    data class Go(
        val step: PlanStep,
    ) : PlanIntent

    /** Leaves the question with its answer, or without one. */
    data object Next : PlanIntent

    data class Answer(
        val topic: GamePlan.Topic,
        val text: String,
    ) : PlanIntent

    data class Edit(
        val change: (GamePlan) -> GamePlan,
    ) : PlanIntent

    data object Send : PlanIntent

    data object Share : PlanIntent

    /** Makes the draft, or opens it when there is one. */
    data object Draft : PlanIntent

    /** The app goes away, so nothing may wait any more. */
    data object KeepNow : PlanIntent

    /** An agent may have made the game in the meantime. */
    data object LookForProject : PlanIntent
}

sealed interface PlanEffect {
    data class Toast(
        val textKey: String,
    ) : PlanEffect

    data class Share(
        val text: String,
        val title: String,
        val picture: PlanPicture?,
    ) : PlanEffect

    data class HandOver(
        val briefing: AgentBriefing,
    ) : PlanEffect

    data class OpenProject(
        val game: String,
    ) : PlanEffect

    data object Failed : PlanEffect
}
