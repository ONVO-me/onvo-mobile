package me.onvo.play.bundles

import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.fail
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import me.onvo.play.contract.PlayError

/** Runs a test with a folder that is gone afterwards. */
inline fun withFolder(test: (File) -> Unit) {
    val folder = Files.createTempDirectory("onvo-play").toFile()
    try {
        test(folder)
    } finally {
        folder.deleteRecursively()
    }
}

fun File.with(
    name: String,
    content: ByteArray = ByteArray(0),
): File = File(this, name).apply { writeBytes(content) }

fun vector(name: String): ByteArray =
    requireNotNull(PlayErrorAnchor::class.java.getResourceAsStream("/vectors/$name")) { "No vector $name" }.use { it.readBytes() }

private object PlayErrorAnchor

inline fun assertPlayError(
    code: String,
    message: String = "",
    work: () -> Unit,
): PlayError {
    try {
        work()
    } catch (error: PlayError) {
        assertEquals(code, error.code, message)
        return error
    }
    fail("Expected $code. $message")
}

/** Waits for work on other threads. The time limit only matters when a test fails. */
suspend fun eventually(
    message: String = "condition",
    condition: suspend () -> Boolean,
) {
    try {
        withTimeout(8.seconds) { while (!condition()) delay(2.milliseconds) }
    } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
        throw AssertionError("Timed out waiting for $message", error)
    }
}
