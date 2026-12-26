package me.onvo.feature.projects.project

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedState
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.build.GameBuild
import me.onvo.domain.build.GameImpact
import me.onvo.domain.build.ListingForm
import me.onvo.domain.build.Project
import me.onvo.domain.build.ProjectEdits
import me.onvo.domain.games.Game

/** What one project page knows, and the one thing that is running. */
data class ProjectModelState(
    val phase: Phase = Phase.Loading,
    val project: Project? = null,
    /** Always there once the page is ready, with or without changes. */
    val edits: ProjectEdits? = null,
    /** A newer listing that does not agree with the edits. The person decides. */
    val conflict: Project? = null,
    val work: Work? = null,
    /** Edits of an earlier visit came back. */
    val isRestored: Boolean = false,
    /** Newest first. */
    val builds: PagedState<GameBuild> = PagedState(),
    val agents: ImmutableList<AgentAccess> = persistentListOf(),
    /** The Store card, for its numbers. */
    val card: Game? = null,
    val impact: GameImpact? = null,
    /** The numbers were asked for once. Before that they are on their way, not unavailable. */
    val hasAskedNumbers: Boolean = false,
) {
    sealed interface Phase {
        data object Loading : Phase

        data object Ready : Phase

        /** Somebody else's game, or none. */
        data object Missing : Phase

        data class Failed(
            val error: AppError,
        ) : Phase
    }

    val hasEdits: Boolean get() = edits?.hasChanges == true
    val form: ListingForm? get() = edits?.form
    val newest: GameBuild? get() = project?.let { project -> builds.items.firstOrNull { it.version == project.latest } }

    /** Nothing is ahead of the newest version. */
    val isCurrent: Boolean
        get() {
            val project = project ?: return false
            if (project.latest == 0 || hasEdits) return false
            return newest?.let { it.manifest == project.listing } ?: (project.isListingChanged == false)
        }

    val nextStep: Project.NextStep? get() = project?.nextStep(isCurrent)
    val storeStage: Project.StoreStage? get() = project?.storeStage(isCurrent)

    /** The agent that can send versions of this game. */
    fun deployingAgent(now: Instant): AgentAccess? = agents.firstOrNull { agent ->
        agent.isConnected(now) &&
            (agent.accountWide || (agent.gameId == null || agent.gameId == project?.id) && STAGE in agent.scopes)
    }

    private companion object {
        const val STAGE = "games:stage"
    }
}

/** It sends game files, but may not change the page around them. */
val AgentAccess.isLimitedToFiles: Boolean get() = !accountWide && ("games:edit" !in scopes || "games:images" !in scopes)

/** What is running. Everything else that writes waits for it. */
sealed interface Work {
    data object Saving : Work

    /** From 0 to 1. */
    data class Pictures(
        val share: Float,
    ) : Work

    data object Version : Work

    data object Link : Work

    data object Unlinking : Work

    data object Review : Work

    data object Removing : Work

    data class Publishing(
        val version: Int,
    ) : Work
}

/** Finished work for a short message. */
sealed interface ProjectNotice {
    data object Saved : ProjectNotice

    data class LinkLive(
        val version: Int,
    ) : ProjectNotice

    data object LinkRemoved : ProjectNotice

    data object Approved : ProjectNotice

    data object ChangesRequested : ProjectNotice

    /** [isUnheard]: some rooms may not know about it. */
    data class Published(
        val version: Int,
        val isUnheard: Boolean = false,
    ) : ProjectNotice

    data object Removed : ProjectNotice

    /** Sent by an agent or from another device. */
    data class VersionArrived(
        val version: Int,
    ) : ProjectNotice

    data class VersionMade(
        val version: Int,
    ) : ProjectNotice

    data object UpToDate : ProjectNotice
}
