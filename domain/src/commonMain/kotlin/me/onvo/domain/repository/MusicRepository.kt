package me.onvo.domain.repository

import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.Flow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.feature.music.Lyrics
import me.onvo.domain.feature.music.MediaTrack
import me.onvo.domain.feature.music.MusicQueue

interface MusicRepository {
    val nowPlaying: Flow<MediaTrack?>
    val queue: Flow<MusicQueue>
    val isPlaying: Flow<Boolean>
    val positionMs: Flow<Long>
    val lyrics: Flow<Lyrics?>
    val related: Flow<ImmutableList<MediaTrack>>

    suspend fun play(track: MediaTrack)

    fun pause()

    fun resume()

    fun stop()

    suspend fun seekTo(positionMs: Long)

    fun next()

    fun previous()

    fun toggleSaved(track: MediaTrack)

    suspend fun search(query: String): AppResult<ImmutableList<MediaTrack>, AppError>

    suspend fun recentlyPlayed(): AppResult<ImmutableList<MediaTrack>, AppError>

    suspend fun logPlay(track: MediaTrack): EmptyResult<AppError>
}
