@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.platform.media

import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.AVFAudio.AVAudioRecorder
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVEncoderAudioQualityKey
import platform.AVFAudio.AVFormatIDKey
import platform.AVFAudio.AVNumberOfChannelsKey
import platform.AVFAudio.AVSampleRateKey
import platform.AVFAudio.setActive
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.currentItem
import platform.AVFoundation.duration
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.timeIntervalSince1970

class IosSoundPlayer : SoundPlayer {
    private val player = AVPlayer()
    private val _state = MutableStateFlow(SoundState())
    override val state: StateFlow<SoundState> = _state.asStateFlow()
    private val _position = MutableStateFlow(0L)
    override val position: StateFlow<Long> = _position.asStateFlow()

    override fun toggle(
        id: String,
        source: String,
    ) {
        val current = _state.value
        if (current.id == id && !current.hasFailed) {
            if (current.isPlaying) {
                player.pause()
                _state.value = current.copy(isPlaying = false)
            } else {
                player.play()
                _state.value = current.copy(isPlaying = true)
            }
            return
        }
        val url =
            if (source.startsWith("http://") || source.startsWith("https://")) {
                NSURL.URLWithString(source)
            } else {
                NSURL.fileURLWithPath(source)
            }
        if (url == null) {
            _state.value = SoundState(id = id, hasFailed = true)
            return
        }
        player.replaceCurrentItemWithPlayerItem(AVPlayerItem(uRL = url))
        player.play()
        val dur = player.currentItem?.duration?.let { CMTimeGetSeconds(it) } ?: 0.0
        _position.value = 0L
        _state.value =
            SoundState(
                id = id,
                isPlaying = true,
                durationMs = if (dur.isFinite() && dur > 0) (dur * 1000).toLong() else 0L,
            )
    }

    override fun pause() {
        player.pause()
        _state.value = _state.value.copy(isPlaying = false)
    }

    override fun seekTo(positionMs: Long) {
        player.seekToTime(CMTimeMakeWithSeconds(positionMs / 1000.0, preferredTimescale = 1_000_000))
        _position.value = positionMs
    }

    override fun stop() {
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
        _position.value = 0L
        _state.value = SoundState()
    }
}

class IosMusicSession : MusicSession {
    private val player = AVPlayer()
    private var queue: MutableList<SessionTrack> = mutableListOf()
    private val _state = MutableStateFlow(SessionState())
    override val state: StateFlow<SessionState> = _state.asStateFlow()
    private val _position = MutableStateFlow(0L)
    override val position: StateFlow<Long> = _position.asStateFlow()

    override fun play(
        tracks: List<SessionTrack>,
        startIndex: Int,
    ) {
        queue = tracks.toMutableList()
        if (queue.isEmpty()) {
            stop()
            return
        }
        val idx = startIndex.coerceIn(0, queue.lastIndex)
        loadAndPlay(idx)
    }

    override fun insert(
        track: SessionTrack,
        index: Int,
    ) {
        val pos = index.coerceIn(0, queue.size)
        queue.add(pos, track)
        _state.value = _state.value.copy(ids = queue.map { it.id }.toImmutableList())
    }

    override fun removeAt(index: Int) {
        if (index !in queue.indices) return
        queue.removeAt(index)
        if (queue.isEmpty()) {
            stop()
            return
        }
        val nextIdx = _state.value.index.coerceIn(0, queue.lastIndex)
        _state.value = _state.value.copy(ids = queue.map { it.id }.toImmutableList(), index = nextIdx)
    }

    override fun move(
        from: Int,
        to: Int,
    ) {
        if (from !in queue.indices || to !in queue.indices) return
        val item = queue.removeAt(from)
        queue.add(to, item)
        _state.value = _state.value.copy(ids = queue.map { it.id }.toImmutableList())
    }

    override fun skipTo(index: Int) {
        if (index in queue.indices) loadAndPlay(index)
    }

    override fun toggle() {
        val current = _state.value
        if (current.isPlaying) {
            pause()
        } else if (queue.isNotEmpty()) {
            player.play()
            _state.value = current.copy(isPlaying = true)
        }
    }

    override fun pause() {
        player.pause()
        _state.value = _state.value.copy(isPlaying = false)
    }

    override fun next() {
        val next = _state.value.index + 1
        if (next in queue.indices) loadAndPlay(next)
    }

    override fun previous() {
        val prev = _state.value.index - 1
        if (prev in queue.indices) loadAndPlay(prev)
    }

    override fun seekTo(positionMs: Long) {
        player.seekToTime(CMTimeMakeWithSeconds(positionMs / 1000.0, preferredTimescale = 1_000_000))
        _position.value = positionMs
    }

    override fun stop() {
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
        queue.clear()
        _position.value = 0L
        _state.value = SessionState()
    }

    private fun loadAndPlay(index: Int) {
        val track = queue[index]
        val url = NSURL.URLWithString(track.source)
        if (url == null) {
            _state.value = SessionState(ids = queue.map { it.id }.toImmutableList(), index = index, hasFailed = true)
            return
        }
        player.replaceCurrentItemWithPlayerItem(AVPlayerItem(uRL = url))
        player.play()
        _position.value = 0L
        _state.value = SessionState(ids = queue.map { it.id }.toImmutableList(), index = index, isPlaying = true)
    }
}

class IosVoiceCapture : VoiceCapture {
    private val _level = MutableStateFlow(0f)
    override val level: StateFlow<Float> = _level.asStateFlow()
    private val _elapsedMs = MutableStateFlow(0L)
    override val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    private var recorder: AVAudioRecorder? = null
    private var filePath: String? = null
    private var startedAtMs: Long = 0L

    override suspend fun start(): Boolean {
        if (recorder != null || filePath != null) cancel()
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryPlayAndRecord, error = null)
        session.setActive(true, error = null)
        val path = "${NSTemporaryDirectory().trimEnd('/')}/${NSUUID().UUIDString}.m4a"
        val url = NSURL.fileURLWithPath(path)
        val settings: Map<Any?, Any> =
            mapOf(
                AVFormatIDKey to kAudioFormatMPEG4AAC,
                AVSampleRateKey to 44100.0,
                AVNumberOfChannelsKey to 1,
                AVEncoderAudioQualityKey to 64,
            )
        val rec = AVAudioRecorder(uRL = url, settings = settings, error = null)
        if (!rec.record()) {
            session.setActive(false, error = null)
            return false
        }
        recorder = rec
        filePath = path
        startedAtMs = (NSDate().timeIntervalSince1970 * 1000).toLong()
        _elapsedMs.value = 0L
        return true
    }

    override suspend fun stop(): VoiceFile? {
        val rec = recorder ?: return null
        val path = filePath ?: return null
        rec.stop()
        recorder = null
        filePath = null
        AVAudioSession.sharedInstance().setActive(false, error = null)
        val elapsed = ((NSDate().timeIntervalSince1970 * 1000).toLong() - startedAtMs).coerceAtLeast(1L)
        _elapsedMs.value = elapsed
        return VoiceFile(path = path, mime = "audio/mp4", durationMs = elapsed)
    }

    override fun cancel() {
        recorder?.stop()
        recorder = null
        filePath?.let { NSFileManager.defaultManager.removeItemAtPath(it, error = null) }
        filePath = null
        AVAudioSession.sharedInstance().setActive(false, error = null)
        _elapsedMs.value = 0L
        _level.value = 0f
    }
}

actual class SoundPlayerFactory {
    actual fun create(): SoundPlayer = IosSoundPlayer()
}

actual class MusicSessionFactory {
    actual fun create(): MusicSession = IosMusicSession()
}

actual class VoiceCaptureFactory {
    actual fun create(): VoiceCapture = IosVoiceCapture()
}
