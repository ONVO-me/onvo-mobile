package me.onvo.platform.media

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import java.io.File
import kotlin.math.log10
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.platform.AppContextHolder

/** Records AAC in an MP4 file, small enough for a phone network and playable everywhere. */
internal class AndroidVoiceCapture : VoiceCapture {
    override val level = MutableStateFlow(0f)
    override val elapsedMs = MutableStateFlow(0L)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L
    private var meter: Job? = null

    override suspend fun start(): Boolean {
        cancel()
        val context = AppContextHolder.require()
        val isAllowed = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!isAllowed) return false
        if (recorder != null || file != null) cancel()
        val target =
            withContext(Dispatchers.IO) {
                val folder = File(context.cacheDir, "voice").apply { mkdirs() }
                File.createTempFile("note", ".m4a", folder)
            }

        @Suppress("DEPRECATION")
        val created = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        val hasStarted =
            runCatching {
                created.apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioChannels(1)
                    setAudioSamplingRate(SAMPLE_RATE)
                    setAudioEncodingBitRate(BIT_RATE)
                    setOutputFile(target.path)
                    prepare()
                    start()
                }
            }.isSuccess
        if (!hasStarted) {
            created.release()
            target.delete()
            return false
        }
        recorder = created
        file = target
        startedAt = SystemClock.elapsedRealtime()
        meter =
            scope.launch {
                while (isActive) {
                    elapsedMs.value = SystemClock.elapsedRealtime() - startedAt
                    level.value = loudness(created.maxAmplitude)
                    delay(METER_MS)
                }
            }
        return true
    }

    override suspend fun stop(): VoiceFile? {
        val target = file ?: return null
        val duration = SystemClock.elapsedRealtime() - startedAt
        // MediaRecorder throws when it is stopped before the first sound arrived.
        val isUsable = runCatching { recorder?.stop() }.isSuccess && duration >= SHORTEST_MS
        file = null
        finish()
        if (!isUsable) {
            target.delete()
            return null
        }
        return VoiceFile(target.path, "audio/mp4", duration)
    }

    override fun cancel() {
        if (recorder == null) return
        runCatching { recorder?.stop() }
        file?.delete()
        file = null
        finish()
    }

    private fun finish() {
        meter?.cancel()
        meter = null
        recorder?.release()
        recorder = null
        level.value = 0f
        elapsedMs.value = 0
    }

    /** Ears hear in decibels: 0 is a quiet room, 1 is a loud voice close to the phone. */
    private fun loudness(amplitude: Int): Float {
        if (amplitude <= 0) return 0f
        val decibels = 20 * log10(amplitude / 32_767f)
        return ((decibels + RANGE_DB) / RANGE_DB).coerceIn(0f, 1f)
    }

    private companion object {
        const val SAMPLE_RATE = 44_100
        const val BIT_RATE = 64_000
        const val METER_MS = 60L
        const val SHORTEST_MS = 700L
        const val RANGE_DB = 48f
    }
}

actual class VoiceCaptureFactory {
    actual fun create(): VoiceCapture = AndroidVoiceCapture()
}
