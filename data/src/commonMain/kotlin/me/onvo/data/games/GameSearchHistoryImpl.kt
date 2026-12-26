package me.onvo.data.games

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import me.onvo.core.text.trimmedTo
import me.onvo.data.settings.KvStore
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameSearchHistory
import me.onvo.domain.session.SessionScopedCache

class GameSearchHistoryImpl(
    private val store: KvStore,
) : GameSearchHistory,
    SessionScopedCache {
    private val current = MutableStateFlow(read())
    override val words: StateFlow<ImmutableList<String>> = current.asStateFlow()

    override fun remember(text: String) {
        val word = text.trimmedTo(GameLimits.search)
        if (word.isEmpty()) return
        save(listOf(word) + current.value.filterNot { it.equals(word, ignoreCase = true) })
    }

    override fun forget(word: String) = save(current.value.filterNot { it == word })

    override fun clear() = save(emptyList())

    override fun clearSession() = clear()

    private fun save(words: List<String>) {
        val kept = words.take(GameSearchHistory.MOST).toImmutableList()
        current.value = kept
        store.putString(KEY, Json.encodeToString(format, kept))
    }

    private fun read(): ImmutableList<String> = try {
        store.getString(KEY)?.let { Json.decodeFromString(format, it).toImmutableList() } ?: persistentListOf()
    } catch (_: SerializationException) {
        persistentListOf()
    }

    private companion object {
        const val KEY = "games.searches"
        val format = ListSerializer(String.serializer())
    }
}
