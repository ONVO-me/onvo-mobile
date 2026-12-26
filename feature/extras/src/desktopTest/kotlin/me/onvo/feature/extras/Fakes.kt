package me.onvo.feature.extras

import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.media.CatalogItem
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.CatalogRepository
import me.onvo.domain.media.MusicPlayer
import me.onvo.domain.media.MusicState
import me.onvo.domain.media.Track

internal fun song(
    id: String,
    title: String = "Song $id",
    artist: String = "Artist",
    hasPreview: Boolean = true,
    url: String? = "https://open.spotify.com/track/$id",
) = CatalogItem(
    id,
    title,
    CatalogKind.Song,
    artist = artist,
    previewUrl = if (hasPreview) "https://p.example/$id" else null,
    durationMs = 201_000,
    url = url,
)

internal class FakeCatalog(
    var answer: (kind: CatalogKind, query: String) -> AppResult<List<CatalogItem>, AppError>,
) : CatalogRepository {
    val asked = mutableListOf<String>()

    override suspend fun search(
        kind: CatalogKind,
        query: String,
    ): AppResult<List<CatalogItem>, AppError> {
        asked += query
        return answer(kind, query)
    }

    override suspend fun item(
        kind: CatalogKind,
        id: String,
    ): AppResult<CatalogItem, AppError> = AppResult.failure(AppError.Network.NoConnection())
}

internal class FakePlayer : MusicPlayer {
    override val state = MutableStateFlow(MusicState())
    override val position = MutableStateFlow(0L)

    override fun play(
        tracks: List<Track>,
        startIndex: Int,
    ) {
        state.value = MusicState(tracks.toImmutableList(), startIndex, isPlaying = true, durationMs = 30_000)
    }

    override fun playNext(track: Track) = change { it.add(state.value.index + 1, track) }

    override fun add(track: Track) = change { it.add(track) }

    override fun remove(trackId: String) = change { list -> list.removeAll { it.id == trackId } }

    override fun move(
        from: Int,
        to: Int,
    ) = change { it.add(to, it.removeAt(from)) }

    override fun skipTo(index: Int) = state.update { it.copy(index = index) }

    override fun toggle() = state.update { it.copy(isPlaying = !it.isPlaying) }

    override fun pause() = state.update { it.copy(isPlaying = false) }

    override fun next() = state.update { it.copy(index = it.index + 1) }

    override fun previous() = state.update { it.copy(index = it.index - 1) }

    override fun seekTo(positionMs: Long) {
        position.value = positionMs
    }

    override fun stop() {
        state.value = MusicState()
    }

    private fun change(edit: (MutableList<Track>) -> Unit) = state.update {
        it.copy(
            queue =
                it.queue
                    .toMutableList()
                    .apply(edit)
                    .toImmutableList(),
        )
    }
}
