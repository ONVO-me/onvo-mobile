package me.onvo.data.repository

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.feature.music.Lyrics
import me.onvo.domain.feature.music.MediaTrack
import me.onvo.domain.feature.music.MusicMetadataProvider
import me.onvo.domain.feature.music.MusicQueue
import me.onvo.domain.repository.MusicRepository
import me.onvo.platform.media.AudioItem
import me.onvo.platform.media.AudioPlayer

/**
 * Bridges [AudioPlayer] (platform) and [MusicMetadataProvider] to satisfy the
 * domain [MusicRepository] contract. The platform player drives `nowPlaying`,
 * `isPlaying`, `positionMs`; this class manages `queue`, fetches `lyrics`/`related`
 * via the metadata provider on each track switch, and forwards skip/seek
 * commands.
 */
class LocalAudioMusicRepository(
    private val audio: AudioPlayer,
    private val metadata: MusicMetadataProvider,
    dispatchers: DispatcherProvider,
) : MusicRepository {
    // App-singleton scope (Koin `single`): owns queue/lyrics/related mirroring for the app's
    // lifetime. Injected dispatcher per SPEC §4/§19 (no direct `Dispatchers` in production code).
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)

    private val _queue = MutableStateFlow(MusicQueue(persistentListOf(), 0))
    private val _nowPlaying = MutableStateFlow<MediaTrack?>(null)
    private val _lyrics = MutableStateFlow<Lyrics?>(null)
    private val _related = MutableStateFlow<ImmutableList<MediaTrack>>(persistentListOf())

    override val nowPlaying: Flow<MediaTrack?> = _nowPlaying.asStateFlow()
    override val queue: Flow<MusicQueue> = _queue.asStateFlow()
    override val isPlaying: Flow<Boolean> = audio.state().map { it.isPlaying }.distinctUntilChanged()
    override val positionMs: Flow<Long> = audio.position().distinctUntilChanged()
    override val lyrics: Flow<Lyrics?> = _lyrics.asStateFlow()
    override val related: Flow<ImmutableList<MediaTrack>> = _related.asStateFlow()

    private var metadataJob: Job? = null

    /**
     * Tracks the last id we auto-advanced past so that flow-edge re-emissions
     * (e.g. `isPlaying=false` lingering after `STATE_ENDED`) don't trigger a
     * second `next()` call. Mirrors RN `lastEndedTrackRef` in
     * `PlayerContext.js`.
     */
    private var lastAdvancedTrackId: String? = null

    init {
        // RN parity: PlayerContext.js polls position vs duration on every
        // playback-status update; when current >= 99% AND `isPlaying === false`,
        // it calls `playNext()`. We replicate by combining the player's state +
        // position flows and acting whenever the same condition holds.
        scope.launch {
            combine(
                audio.state(),
                audio.position(),
            ) { state, posMs ->
                AdvanceTick(
                    trackId = _nowPlaying.value?.id,
                    positionMs = posMs,
                    durationMs = state.durationMs,
                    isPlaying = state.isPlaying,
                )
            }.distinctUntilChanged().collect { tick ->
                val id = tick.trackId ?: return@collect
                if (tick.durationMs <= 0L || tick.positionMs <= 0L) return@collect
                val complete = tick.positionMs.toDouble() / tick.durationMs.toDouble()
                if (complete >= 0.99 && !tick.isPlaying && lastAdvancedTrackId != id) {
                    lastAdvancedTrackId = id
                    next()
                }
            }
        }
    }

    private data class AdvanceTick(
        val trackId: String?,
        val positionMs: Long,
        val durationMs: Long,
        val isPlaying: Boolean,
    )

    override suspend fun play(track: MediaTrack) {
        if (lastAdvancedTrackId != track.id) lastAdvancedTrackId = null
        _nowPlaying.value = track
        val existingQueue = _queue.value
        val existingIndex = existingQueue.items.indexOfFirst { it.id == track.id }
        _queue.value =
            if (existingIndex >= 0) {
                existingQueue.copy(currentIndex = existingIndex)
            } else {
                MusicQueue(
                    items = (existingQueue.items + track).toPersistentList(),
                    currentIndex = existingQueue.items.size,
                )
            }
        audio.load(track.toAudioItem())
        audio.play()
        refreshMetadata(track)
    }

    override fun pause() = audio.pause()

    override fun resume() = audio.play()

    override fun stop() = audio.stop()

    override suspend fun seekTo(positionMs: Long) = audio.seekTo(positionMs)

    override fun next() {
        val current = _queue.value
        val items = current.items
        if (items.isEmpty()) return
        val nextIndex = (current.currentIndex + 1).coerceAtMost(items.lastIndex)
        if (nextIndex == current.currentIndex) return
        val next = items[nextIndex]
        scope.launch {
            if (lastAdvancedTrackId != next.id) lastAdvancedTrackId = null
            _queue.value = current.copy(currentIndex = nextIndex)
            _nowPlaying.value = next
            audio.load(next.toAudioItem())
            audio.play()
            refreshMetadata(next)
        }
    }

    override fun previous() {
        val current = _queue.value
        val items = current.items
        if (items.isEmpty()) return
        val prevIndex = (current.currentIndex - 1).coerceAtLeast(0)
        if (prevIndex == current.currentIndex) return
        val prev = items[prevIndex]
        scope.launch {
            if (lastAdvancedTrackId != prev.id) lastAdvancedTrackId = null
            _queue.value = current.copy(currentIndex = prevIndex)
            _nowPlaying.value = prev
            audio.load(prev.toAudioItem())
            audio.play()
            refreshMetadata(prev)
        }
    }

    override fun toggleSaved(track: MediaTrack) {
        // Persistence of "saved" tracks is a separate repository concern. Stub here.
    }

    override suspend fun search(query: String): AppResult<ImmutableList<MediaTrack>, AppError> = AppResult.success(metadata.search(query))

    override suspend fun recentlyPlayed(): AppResult<ImmutableList<MediaTrack>, AppError> = AppResult.success(persistentListOf())

    override suspend fun logPlay(track: MediaTrack): EmptyResult<AppError> = AppResult.success(Unit)

    private fun refreshMetadata(track: MediaTrack) {
        metadataJob?.cancel()
        metadataJob =
            scope.launch {
                val payload = metadata.getRelatedAndLyrics(track)
                // Dedupe by id: the related-tracks LazyColumn keys by track id; a provider returning a
                // duplicate would crash the list ("Key … was already used"). Keeps the first occurrence.
                _related.value = (payload?.related ?: persistentListOf()).distinctBy { it.id }.toPersistentList()
                _lyrics.value = payload?.lyrics
            }
    }

    private fun MediaTrack.toAudioItem() = AudioItem(
        id = id,
        sourceUrl = streamUrl,
        title = title,
        artist = artist,
        artworkUrl = artworkUrl,
        durationMs = durationMs,
    )

    fun shutdown() {
        scope.cancel()
        audio.release()
    }
}
