package me.onvo.data.games

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.data.settings.KvStore
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameLinksState
import me.onvo.domain.games.GameLinksStore
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.LinksRepository
import me.onvo.domain.games.PersonalLink
import me.onvo.domain.session.SessionScopedCache

/**
 * Per-account store of the member's personal game links and unread response counts.
 * Seen counts persist per account ID under `links.seen.<account>`.
 */
class GameLinksStoreImpl(
    private val links: LinksRepository,
    private val games: GamesRepository,
    private val store: KvStore,
    private val me: StateFlow<String?>,
) : GameLinksStore,
    SessionScopedCache {
    private var loadedAccount: String? = me.value
    private val current = MutableStateFlow(GameLinksState(seen = readSeen(loadedAccount)))
    override val state: StateFlow<GameLinksState> = current.asStateFlow()

    private fun ensureAccount() {
        val account = me.value
        if (account != loadedAccount) {
            loadedAccount = account
            current.value = GameLinksState(seen = readSeen(account))
        }
    }

    override suspend fun load() {
        ensureAccount()
        val hasExisting = current.value.links is LoadState.Loaded
        if (!hasExisting) current.update { it.copy(links = LoadState.Loading) }
        when (val result = links.mine()) {
            is AppResult.Success -> {
                val items = result.value.items
                val seen = meet(items)
                val samples =
                    if (items.isEmpty() && current.value.samples.isEmpty()) {
                        loadSamples()
                    } else {
                        current.value.samples
                    }
                current.update {
                    it.copy(
                        links = LoadState.Loaded(items),
                        next = result.value.next,
                        samples = samples,
                        seen = seen,
                    )
                }
            }
            is AppResult.Failure -> {
                if (!hasExisting) current.update { it.copy(links = LoadState.Failed(result.error)) }
            }
        }
    }

    override suspend fun refreshQuietly() {
        ensureAccount()
        if (me.value == null) return
        val result = links.mine() as? AppResult.Success ?: return
        val items = result.value.items
        val seen = meet(items)
        current.update {
            it.copy(
                links = LoadState.Loaded(items),
                next = result.value.next,
                seen = seen,
            )
        }
    }

    override suspend fun loadMore() {
        ensureAccount()
        val snap = current.value
        val before = snap.next ?: return
        if (snap.isLoadingMore) return
        val known = snap.links.value ?: return
        current.update { it.copy(isLoadingMore = true) }
        try {
            val result = links.mine(before = before) as? AppResult.Success ?: return
            val seen = meet(result.value.items)
            val existingIds = known.mapTo(HashSet()) { it.id }
            val merged = (known + result.value.items.filter { it.id !in existingIds }).toImmutableList()
            current.update {
                it.copy(
                    links = LoadState.Loaded(merged),
                    next = result.value.next,
                    seen = seen,
                )
            }
        } finally {
            current.update { it.copy(isLoadingMore = false) }
        }
    }

    override fun sawResults(link: PersonalLink) {
        ensureAccount()
        val count = current.value.links.value?.firstOrNull { it.id == link.id }?.count ?: link.count
        val prev = current.value.seen
        if (prev[link.id] == count) return
        val updated = prev + (link.id to count)
        saveSeen(loadedAccount, updated)
        current.update { it.copy(seen = updated) }
    }

    override suspend fun setPaused(
        paused: Boolean,
        link: PersonalLink,
    ): EmptyResult<AppError> {
        ensureAccount()
        replaceRow(link.id) { it.copy(paused = paused) }
        val result = links.setPaused(paused, link)
        if (result is AppResult.Failure) {
            replaceRow(link.id) { it.copy(paused = !paused) }
        }
        return result
    }

    override suspend fun delete(link: PersonalLink): EmptyResult<AppError> {
        ensureAccount()
        val before = current.value.links.value ?: return AppResult.Success(Unit)
        current.update { it.copy(links = LoadState.Loaded(before.filterNot { row -> row.id == link.id }.toImmutableList())) }
        val result = links.delete(link)
        if (result is AppResult.Failure) {
            current.update { it.copy(links = LoadState.Loaded(before)) }
        }
        return result
    }

    override fun clearSession() {
        loadedAccount = me.value
        current.value = GameLinksState(seen = readSeen(loadedAccount))
    }

    private fun replaceRow(
        id: String,
        edit: (PersonalLink) -> PersonalLink,
    ) {
        val rows = current.value.links.value ?: return
        val index = rows.indexOfFirst { it.id == id }
        if (index < 0) return
        val updated = rows.toMutableList().apply { this[index] = edit(this[index]) }.toImmutableList()
        current.update { it.copy(links = LoadState.Loaded(updated)) }
    }

    /** A link met for the first time has nothing new: only responses arriving afterward count. */
    private fun meet(rows: List<PersonalLink>): Map<String, Int> {
        val seen = current.value.seen
        val unknown = rows.filter { it.id !in seen }
        if (unknown.isEmpty()) return seen
        val updated = seen.toMutableMap()
        for (link in unknown) updated[link.id] = link.count
        saveSeen(loadedAccount, updated)
        return updated
    }

    private suspend fun loadSamples(): ImmutableList<Game> {
        val page = games.games(GameQuery(mode = GameQuery.Mode.Interactive)).load(null)
        return (page as? AppResult.Success)?.value?.items?.take(3)?.toImmutableList() ?: persistentListOf()
    }

    private fun seenKey(account: String?): String = "links.seen." + (account ?: "guest")

    private fun readSeen(account: String?): Map<String, Int> = try {
        store.getString(seenKey(account))?.let { Json.decodeFromString(seenFormat, it) } ?: emptyMap()
    } catch (_: SerializationException) {
        emptyMap()
    }

    private fun saveSeen(
        account: String?,
        seen: Map<String, Int>,
    ) {
        store.putString(seenKey(account), Json.encodeToString(seenFormat, seen))
    }

    private companion object {
        val seenFormat = MapSerializer(String.serializer(), Int.serializer())
    }
}
