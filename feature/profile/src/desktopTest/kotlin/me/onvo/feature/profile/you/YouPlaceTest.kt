package me.onvo.feature.profile.you

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import me.onvo.core.text.Strings
import me.onvo.navigation.AppTab
import me.onvo.testkit.navigation.FakeNavigator

class YouPlaceTest {
    @Test
    fun everyPlaceLeadsSomewhereAndHasAName() {
        for (place in YouPlace.entries) {
            val navigator = FakeNavigator()
            place.open(navigator)
            val moved = navigator.opened.isNotEmpty() || navigator.presented.isNotEmpty() || navigator.tab.value == AppTab.Build
            assertTrue(moved, "$place opens nothing")
            assertNotEquals(place.title, Strings.text(place.title), "$place has no title")
        }
    }

    @Test
    fun theMenuListsEveryPlaceOnce() {
        val listed = YouPlace.account + YouPlace.collected + YouPlace.about
        assertEquals(YouPlace.entries.toSet(), listed.toSet())
        assertEquals(listed.size, listed.toSet().size)
        assertTrue(listed.containsAll(YouPlace.shortcuts))
        assertTrue(listed.containsAll(YouPlace.guests))
    }
}
