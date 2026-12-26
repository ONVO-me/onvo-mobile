package me.onvo.data.build

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import me.onvo.domain.build.Project

/**
 * The one copy of every project that was seen, so that all screens show the same. Reads overtake
 * writes on the network, so an answer only counts when nothing was written since its question.
 */
internal class ProjectShelf {
    /** The moment of a question. */
    data class Mark(
        /** Counts the logins, because an answer for the last account can still arrive. */
        val login: Int = 0,
        val writes: Map<String, Int> = emptyMap(),
    )

    private data class Memory(
        val projects: Map<String, Project> = emptyMap(),
        val mark: Mark = Mark(),
    ) {
        fun writing(project: Project) = copy(
            projects = projects + (project.id to project),
            mark = mark.copy(writes = mark.writes + (project.id to (mark.writes[project.id] ?: 0) + 1)),
        )
    }

    private val memory = MutableStateFlow(Memory())

    fun mark(): Mark = memory.value.mark

    fun peek(game: String): Project? = memory.value.projects[game]

    fun observe(game: String): Flow<Project?> = memory.map { it.projects[game] }.distinctUntilChanged()

    /** Returns what to show, which is the saved copy when that is newer than the answer. */
    fun read(
        answer: Project,
        since: Mark,
    ): Project {
        val now =
            memory.updateAndGet {
                if (it.isOutdated(answer.id, since)) it else it.copy(projects = it.projects + (answer.id to answer))
            }
        return if (now.mark.login == since.login) now.projects[answer.id] ?: answer else answer
    }

    private fun Memory.isOutdated(
        game: String,
        since: Mark,
    ) = mark.login != since.login || mark.writes[game] != since.writes[game]

    /** From the disk, for the moment until the server answers. */
    fun remember(copy: Project): Project =
        memory.updateAndGet { if (copy.id in it.projects) it else it.copy(projects = it.projects + (copy.id to copy)) }.projects[copy.id] ?: copy

    /** Answers to edits say nothing about the link and the check, so those stay as they were. */
    fun write(
        answer: Project,
        change: (Project) -> Project = { it },
    ): Project {
        val now = memory.updateAndGet { it.writing(change(it.projects[answer.id]?.taking(answer) ?: answer)) }
        return now.projects[answer.id] ?: answer
    }

    fun change(
        game: String,
        change: (Project) -> Project,
    ) = memory.update { now -> now.projects[game]?.let { now.writing(change(it)) } ?: now }

    fun forget(
        game: String,
        since: Mark,
    ) = memory.update { if (it.isOutdated(game, since)) it else it.copy(projects = it.projects - game) }

    fun clear() = memory.update { Memory(mark = Mark(login = it.mark.login + 1)) }
}
