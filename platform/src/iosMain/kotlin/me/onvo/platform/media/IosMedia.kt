@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package me.onvo.platform.media

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerTimeControlStatusPlaying
import platform.AVFoundation.AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.muted
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.timeControlStatus
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSURL

class IosAudioPlayer : AudioPlayer {
    private val state = MutableStateFlow(PlaybackState(false, false, 0, 0, null))
    private val pos = MutableStateFlow(0L)
    private val player = AVPlayer()

    override suspend fun load(item: AudioItem) {
        val url =
            NSURL.URLWithString(item.sourceUrl)
                ?: throw IllegalArgumentException("Invalid audio URL: ${item.sourceUrl}")
        val playerItem = AVPlayerItem(uRL = url)
        player.replaceCurrentItemWithPlayerItem(playerItem)
        state.value =
            PlaybackState(
                isPlaying = false,
                isBuffering = true,
                durationMs = item.durationMs ?: 0L,
                positionMs = 0L,
                error = null,
            )
        pos.value = 0L
    }

    override fun play() {
        player.play()
        refreshState()
    }

    override fun pause() {
        player.pause()
        refreshState()
    }

    override fun stop() {
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
        state.value = state.value.copy(isPlaying = false, positionMs = 0L)
        pos.value = 0L
    }

    override suspend fun seekTo(positionMs: Long) {
        val seconds = positionMs / 1000.0
        val cmTime = CMTimeMakeWithSeconds(seconds, preferredTimescale = 1_000_000)
        player.seekToTime(cmTime)
        pos.value = positionMs
        refreshState()
    }

    override fun release() {
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
    }

    override fun state(): Flow<PlaybackState> = state.asStateFlow()

    override fun position(): Flow<Long> = pos.asStateFlow()

    private fun refreshState() {
        val isPlaying = player.timeControlStatus == AVPlayerTimeControlStatusPlaying
        val isBuffering = player.timeControlStatus == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
        val duration = player.currentItem?.duration?.let { CMTimeGetSeconds(it) } ?: 0.0
        val durationMs = if (duration.isFinite() && duration > 0) (duration * 1000).toLong() else 0L
        val currentMs = (CMTimeGetSeconds(player.currentTime()) * 1000).toLong().coerceAtLeast(0L)
        pos.value = currentMs
        state.value =
            state.value.copy(
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                durationMs = durationMs,
                positionMs = currentMs,
            )
    }
}

class IosVideoPlayer : VideoPlayer {
    private val player = AVPlayer()
    private val _state = MutableStateFlow(VideoState())
    override val state: kotlinx.coroutines.flow.StateFlow<VideoState> = _state.asStateFlow()
    private val _position = MutableStateFlow(0L)
    override val position: kotlinx.coroutines.flow.StateFlow<Long> = _position.asStateFlow()

    val avPlayer: AVPlayer get() = player

    override fun load(
        url: String,
        loops: Boolean,
    ) {
        val nsUrl =
            if (url.startsWith("http://") || url.startsWith("https://")) {
                NSURL.URLWithString(url)
            } else {
                NSURL.fileURLWithPath(url.removePrefix("file://"))
            }
        if (nsUrl == null) {
            _state.value = VideoState(hasFailed = true)
            return
        }
        player.replaceCurrentItemWithPlayerItem(AVPlayerItem(uRL = nsUrl))
        _position.value = 0L
        _state.value = VideoState(isLoading = false, hasFrame = true)
    }

    override fun play() {
        player.play()
        _state.value = _state.value.copy(isPlaying = true, hasEnded = false)
    }

    override fun pause() {
        player.pause()
        _state.value = _state.value.copy(isPlaying = false)
    }

    override fun seekTo(positionMs: Long) {
        player.seekToTime(CMTimeMakeWithSeconds(positionMs / 1000.0, preferredTimescale = 1_000_000))
        _position.value = positionMs
    }

    override fun setMuted(isMuted: Boolean) {
        player.muted = isMuted
    }

    override fun attach(surface: Any?) = Unit

    override fun release() {
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
        _position.value = 0L
        _state.value = VideoState()
    }
}

actual class AudioPlayerFactory {
    actual fun create(): AudioPlayer = IosAudioPlayer()
}

actual class VideoPlayerFactory {
    actual fun create(): VideoPlayer = IosVideoPlayer()
}
