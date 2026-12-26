package me.onvo.shared.tools.drawing

import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import me.onvo.shared.tools.DraftFiles

/** The steps of one drawing on the phone. Another paper size is another drawing. */
internal class DrawingFile(
    key: String,
    private val width: Int,
    private val height: Int,
) {
    private val name = "drawing-${key.filter { it.isLetterOrDigit() || it == '-' }}-${width}x$height.json"

    @Serializable
    private class Content(
        val steps: List<DrawingStep>,
    )

    fun read(): List<DrawingStep> {
        val text = DraftFiles.read(name) ?: return emptyList()
        return try {
            json.decodeFromString<Content>(text).steps.filter(::isSane)
        } catch (_: SerializationException) {
            // Written by another version of the app. An empty paper is better than a crash.
            emptyList()
        }
    }

    fun write(steps: List<DrawingStep>) {
        if (steps.isEmpty()) DraftFiles.delete(name) else DraftFiles.write(name, json.encodeToString(Content(steps.map(::compact))))
    }

    private fun isSane(step: DrawingStep) = step !is DrawingStep.Ink || step.points.size >= 3 && step.points.size % 3 == 0

    /** Hundredths are finer than anybody can see and make the file less than half as long. */
    private fun compact(step: DrawingStep) =
        if (step is DrawingStep.Ink) step.copy(points = step.points.map { (it * 100).roundToInt() / 100f }) else step

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
