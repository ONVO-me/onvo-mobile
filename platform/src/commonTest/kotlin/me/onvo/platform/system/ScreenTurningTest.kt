package me.onvo.platform.system

import kotlin.test.Test
import kotlin.test.assertEquals

class ScreenTurningTest {
    @Test
    fun theNewestRequestCountsInWhateverOrderTheyEnd() {
        val game = ScreenTurning.request(Turning.Landscape)
        val picture = ScreenTurning.request(Turning.Free)
        assertEquals(Turning.Free, ScreenTurning.current.value)
        game.close()
        assertEquals(Turning.Free, ScreenTurning.current.value)
        picture.close()
        picture.close()
        assertEquals(Turning.Upright, ScreenTurning.current.value)
    }
}
