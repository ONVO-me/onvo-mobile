package me.onvo.feature.projects.project

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.build.ProjectFailure

/** How one step of a longer piece of work ended. */
internal sealed interface Step<out T> {
    data class Done<out T>(
        val value: T,
    ) : Step<T>

    data class Failed(
        val reason: ProjectFailure,
    ) : Step<Nothing>
}

/** The value, or a way out: `val build = currentVersion().or { return it }`. */
internal inline fun <T> Step<T>.or(leave: (Step.Failed) -> Nothing): T = when (this) {
    is Step.Done -> value
    is Step.Failed -> leave(this)
}

internal fun <T> AppResult<T, AppError>.step(): Step<T> = when (this) {
    is AppResult.Success -> Step.Done(value)
    is AppResult.Failure -> Step.Failed(ProjectFailure.of(error))
}
