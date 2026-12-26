package me.onvo.design.controls

import kotlin.test.Test
import kotlin.test.assertEquals

class LiftPlacementTest {
    private fun place(
        top: Int,
        item: Int = 100,
        accessory: Int = 50,
        menu: Int = 200,
    ) = LiftPlacement.of(top, item, accessory, menu, gap = 10, from = 40, to = 1000)

    @Test
    fun anItemInTheMiddleStaysWhereItIs() = assertEquals(LiftPlacement(accessory = 340, item = 400, menu = 510), place(400))

    @Test
    fun oneAtAnEdgeMovesJustEnough() {
        assertEquals(LiftPlacement(accessory = 40, item = 100, menu = 210), place(10))
        assertEquals(LiftPlacement(accessory = 630, item = 690, menu = 800), place(950))
    }

    @Test
    fun withoutAnAccessoryNothingIsLeftFree() = assertEquals(40, place(10, accessory = 0).item)

    @Test
    fun aTallOneKeepsItsEndAndItsMenuOnTheScreen() {
        val place = place(-900, item = 1500)
        assertEquals(1000 - 200, place.menu)
        assertEquals(40, place.accessory)
        assertEquals(-710, place.item)
    }
}
