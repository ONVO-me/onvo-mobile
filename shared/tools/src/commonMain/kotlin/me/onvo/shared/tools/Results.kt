package me.onvo.shared.tools

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList

/** A finished drawing, ready for an upload as `image/png`. */
@Immutable
class DrawingResult(
    val png: ByteArray,
    val width: Int,
    val height: Int,
)

/** Code for a post. [markdown] is how it travels in the text of the post. */
@Immutable
data class CodeSnippet(
    val code: String,
    val language: CodeLanguage = CodeLanguage.Plain,
) {
    val markdown: String get() = "```${language.tag}\n${code.trimEnd()}\n```"
}

/** A recorded voice note. The receiver owns the file and deletes it after sending. */
@Immutable
data class VoiceNote(
    val path: String,
    val mime: String,
    val durationMs: Long,
    /** Loudness over time, 0 to 1. */
    val waveform: ImmutableList<Float>,
)
