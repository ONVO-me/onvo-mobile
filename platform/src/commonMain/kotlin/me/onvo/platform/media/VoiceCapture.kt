package me.onvo.platform.media

import kotlinx.coroutines.flow.StateFlow

/** A finished recording. The receiver owns the file and deletes it after the upload. */
data class VoiceFile(
    val path: String,
    val mime: String,
    val durationMs: Long,
)

/** The microphone for one voice note at a time. Ask for the permission first. */
interface VoiceCapture {
    /** How loud it is now, 0 to 1. */
    val level: StateFlow<Float>

    val elapsedMs: StateFlow<Long>

    /** False when there is no microphone, no permission, or somebody else holds it. */
    suspend fun start(): Boolean

    /** Null when nothing usable was recorded. */
    suspend fun stop(): VoiceFile?

    /** Ends the recording and deletes the file. */
    fun cancel()
}

expect class VoiceCaptureFactory() {
    fun create(): VoiceCapture
}
