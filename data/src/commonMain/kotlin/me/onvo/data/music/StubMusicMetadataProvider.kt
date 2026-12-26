package me.onvo.data.music

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.feature.music.MediaTrack
import me.onvo.domain.feature.music.MusicMetadataProvider
import me.onvo.domain.feature.music.RelatedAndLyrics

/**
 * Default offline-safe provider. Real YouTube-API equivalents are pending
 * (DECISIONS.md A.2 + OPEN_DECISIONS.md OD-XX) — this returns empty payloads so
 * the music player UI can drive the queue + AudioPlayer without crashes when the
 * backend metadata source isn't available.
 */
class StubMusicMetadataProvider : MusicMetadataProvider {
    override suspend fun getTrack(videoId: String): MediaTrack? = null

    override suspend fun getRelatedAndLyrics(track: MediaTrack): RelatedAndLyrics? =
        RelatedAndLyrics(related = persistentListOf(), lyrics = null)

    override suspend fun search(
        query: String,
        limit: Int,
    ): ImmutableList<MediaTrack> = persistentListOf()
}
