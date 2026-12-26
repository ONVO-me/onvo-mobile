package me.onvo.domain.feature.music

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

data class MediaTrack(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val streamUrl: String,
    val durationMs: Long,
    val source: TrackSource,
)

enum class TrackSource { YouTube, OnvoCdn, Other }

data class Lyrics(
    val trackId: String,
    val lines: ImmutableList<LyricsLine>,
    val isSynced: Boolean,
)

data class LyricsLine(
    val timeMs: Long,
    val text: String,
)

data class MusicQueue(
    val items: ImmutableList<MediaTrack>,
    val currentIndex: Int,
)

/** Strategy interface — Phase 5 impl re-implements `@hydralerne/youtube-api` in Ktor. */
interface MusicMetadataProvider {
    suspend fun getTrack(videoId: String): MediaTrack?

    suspend fun getRelatedAndLyrics(track: MediaTrack): RelatedAndLyrics?

    suspend fun search(
        query: String,
        limit: Int = 20,
    ): ImmutableList<MediaTrack>
}

data class RelatedAndLyrics(
    val related: ImmutableList<MediaTrack> = persistentListOf(),
    val lyrics: Lyrics? = null,
)
