package me.onvo.data.stories

import me.onvo.core.error.AppError
import me.onvo.core.error.PlanReason
import me.onvo.core.error.isOffline
import me.onvo.core.error.planReason
import me.onvo.core.error.status
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.stories.StoryProblem

/** The same status as for too many requests, so the reason decides. */
internal val AppError.isStoryLimit: Boolean
    get() = status == 429 && (refusal?.reason == "story_limit" || refusal?.says("One story per day") == true)

internal fun uploadProblem(error: AppError): StoryProblem = when {
    error.planReason == PlanReason.Storage -> StoryProblem.StorageFull
    error.planReason == PlanReason.MonthlyUploads -> StoryProblem.MonthlyFull
    error.isOffline -> StoryProblem.Offline
    error.status == 429 -> StoryProblem.TooFast
    else -> StoryProblem.UploadFailed
}

/** @param kind what was shared. Null for a picture. */
internal fun publishProblem(
    error: AppError,
    kind: GameShareKind?,
): StoryProblem = when {
    error.isStoryLimit ->
        error.refusal
            ?.number("remaining")
            ?.toInt()
            ?.takeIf { it > 0 }
            ?.let(StoryProblem::TooMany) ?: StoryProblem.Limit

    error.planReason != null -> StoryProblem.NeedsPlan

    error.isOffline -> StoryProblem.Offline

    else -> refusedCard(error, kind)
}

private fun refusedCard(
    error: AppError,
    kind: GameShareKind?,
): StoryProblem = when (error.status) {
    429 -> StoryProblem.TooFast

    404 ->
        when {
            kind == null -> StoryProblem.UploadFailed
            kind == GameShareKind.Room && error.refusal?.says("Game") != true -> StoryProblem.RoomGone
            else -> StoryProblem.GameGone
        }

    409 -> if (kind == GameShareKind.Room) StoryProblem.RoomClosed else StoryProblem.Other

    422 ->
        when (kind) {
            null -> StoryProblem.UploadFailed
            GameShareKind.Game -> StoryProblem.Other
            else -> StoryProblem.SoloOnly
        }

    400 -> if (kind == null) StoryProblem.UploadFailed else StoryProblem.Other

    503 -> if (kind == GameShareKind.Room) StoryProblem.RoomsDown else StoryProblem.Other

    else -> StoryProblem.Other
}
