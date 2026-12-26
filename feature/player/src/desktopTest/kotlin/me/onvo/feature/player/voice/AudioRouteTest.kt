package me.onvo.feature.player.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AudioRouteTest {
    @Test
    fun theOutputIsTheOneTheSystemUsesForMusic() {
        val speaker = AudioOutput(AudioRoute.Speaker, null)
        val cable = AudioOutput(AudioRoute.Headphones, null)
        val radio = AudioOutput(AudioRoute.Bluetooth, "Buds")
        assertEquals(radio, listOf(speaker, cable, radio).current())
        assertEquals(cable, listOf(speaker, cable).current())
        assertEquals(speaker, emptyList<AudioOutput>().current())
    }

    @Test
    fun aCallInterruptsOnceAndSaysHowLongItTook() {
        var time = 0L
        val watch = CallWatch { time }
        assertNull(watch.follow(CallWatch.Mode.Free))
        assertEquals(CallWatch.Change.Interrupted, watch.follow(CallWatch.Mode.Call))
        assertNull(watch.follow(CallWatch.Mode.Call))
        assertTrue(watch.isInterrupted)
        time = 5000
        assertEquals(CallWatch.Change.Resumed(5000), watch.follow(CallWatch.Mode.Free))
        assertFalse(watch.isInterrupted)
        watch.follow(CallWatch.Mode.Call)
        watch.reset()
        assertNull(watch.follow(CallWatch.Mode.Free), "Nobody waits for it any more")
    }
}
