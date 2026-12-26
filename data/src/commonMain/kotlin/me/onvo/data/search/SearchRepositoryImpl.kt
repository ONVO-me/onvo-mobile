package me.onvo.data.search

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.people.Author
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.search.SearchRepository
import me.onvo.domain.session.SessionScopedCache

class SearchRepositoryImpl(
    private val people: PeopleRepository,
) : SearchRepository,
    SessionScopedCache {
    private val recent = MutableStateFlow<ImmutableList<Author>>(persistentListOf())
    override val recentPeople: StateFlow<ImmutableList<Author>> = recent.asStateFlow()

    override suspend fun people(query: String): AppResult<ImmutableList<Author>, AppError> = people.search(query)

    override fun opened(person: Author) {
        if (person.isGuest) return
        recent.update { all ->
            (listOf(person) + all.filter { it.id != person.id }).take(SearchRepository.MAX_RECENT).toImmutableList()
        }
    }

    override fun forget(personId: String) = recent.update { all -> all.filter { it.id != personId }.toImmutableList() }

    override fun clearRecent() {
        recent.value = persistentListOf()
    }

    override fun clearSession() = clearRecent()
}
