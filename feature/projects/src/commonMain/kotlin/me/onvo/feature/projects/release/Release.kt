package me.onvo.feature.projects.release

import androidx.compose.runtime.Immutable
import me.onvo.domain.build.GameBuild
import me.onvo.domain.build.GameImpact
import me.onvo.domain.build.ProjectFailure
import me.onvo.feature.projects.project.ProjectModelState

/** A step that players notice, or that makes a version. */
@Immutable
sealed interface Release {
    /** Create or update the link with the listing as it is on the page. */
    data object Link : Release

    /** Put one version on the link, as it is. */
    data class LinkVersion(
        val version: Int,
    ) : Release

    data object RemoveLink : Release

    data class Publish(
        val version: Int,
    ) : Release

    data object Unpublish : Release

    data class Reuse(
        val version: Int,
    ) : Release

    val isDestructive: Boolean get() = this == RemoveLink || this == Unpublish

    /** The version this is about, when it is a certain one. */
    fun number(model: ProjectModelState): Int? = when (this) {
        is LinkVersion -> version
        is Publish -> version
        is Reuse -> version
        Link -> model.project?.latest.takeIf { model.isCurrent }
        RemoveLink -> model.project?.link?.version
        Unpublish -> model.project?.live
    }

    /** People may be playing another version of the Store right now. */
    fun replaces(model: ProjectModelState): Boolean {
        val live = model.project?.live
        return this is Publish && live != null && live != version
    }
}

/** Who plays the version that is replaced. */
@Immutable
sealed interface Audience {
    data object Checking : Audience

    data class Known(
        val impact: GameImpact,
    ) : Audience

    data object Unknown : Audience

    /** Something else was published in the meantime. */
    data object Stale : Audience
}

@Immutable
data class ReleaseState(
    val release: Release,
    /** The version it is about, with its own title and settings. */
    val build: GameBuild? = null,
    val audience: Audience = Audience.Checking,
    /** Restarts the game for everybody instead of asking them. */
    val restarts: Boolean = false,
    val isRunning: Boolean = false,
    val failure: ProjectFailure? = null,
) {
    fun canRun(
        model: ProjectModelState,
        isOnline: Boolean,
    ): Boolean {
        if (!isOnline || isRunning || model.work != null) return false
        return !release.replaces(model) || (audience != Audience.Checking && audience != Audience.Stale)
    }
}
