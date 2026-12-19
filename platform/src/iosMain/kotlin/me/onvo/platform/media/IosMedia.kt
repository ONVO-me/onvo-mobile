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
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.darwin.NSObjectProtocol
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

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

/**
 * Real AVPlayer-backed video player with lifecycle management:
 * - Automatically pauses when the app moves to the background (`UIApplicationWillResignActiveNotification`)
 * - Releases observers and current item cleanly in [release]
 * - Exposes the underlying [AVPlayer] via [platformHandle] for `:ui` `UIKitView` surface mounting
 */
class IosVideoPlayer : VideoPlayer {
    private val player = AVPlayer()
    private var backgroundObserver: NSObjectProtocol? = null
    private var released = false

    init {
        backgroundObserver =
            NSNotificationCenter.defaultCenter.addObserverForName(
                name = UIApplicationWillResignActiveNotification,
                `object` = null,
                queue = NSOperationQueue.mainQueue,
            ) { _ ->
                player.pause()
            }
    }

    override suspend fun load(sourceUrl: String) {
        if (released) return
        val url = NSURL.URLWithString(sourceUrl) ?: return
        dispatch_async(dispatch_get_main_queue()) {
            if (!released) {
                player.replaceCurrentItemWithPlayerItem(AVPlayerItem(uRL = url))
            }
        }
    }

    override fun play() {
        if (released) return
        dispatch_async(dispatch_get_main_queue()) {
            if (!released) player.play()
        }
    }

    override fun pause() {
        dispatch_async(dispatch_get_main_queue()) {
            player.pause()
        }
    }

    override fun setMuted(muted: Boolean) {
        dispatch_async(dispatch_get_main_queue()) {
            player.muted = muted
        }
    }

    override fun release() {
        if (released) return
        released = true
        backgroundObserver?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        backgroundObserver = null
        dispatch_async(dispatch_get_main_queue()) {
            player.pause()
            player.replaceCurrentItemWithPlayerItem(null)
        }
    }

    override fun platformHandle(): Any = player
}

actual class AudioPlayerFactory {
    actual fun create(): AudioPlayer = IosAudioPlayer()
}

actual class VideoPlayerFactory {
    actual fun create(): VideoPlayer = IosVideoPlayer()
}
