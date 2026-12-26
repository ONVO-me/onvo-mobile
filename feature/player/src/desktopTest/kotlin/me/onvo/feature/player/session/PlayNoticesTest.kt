package me.onvo.feature.player.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import me.onvo.feature.player.playTest

class PlayNoticesTest {
    private val button = PlayNotice.Action("Join") {}

    @Test
    fun aMessageLeavesByItselfAndANewOneGetsItsWholeTime() = playTest { clock ->
        val notices = PlayNotices(clock.scope, clock.time)
        notices.show(PlayNotice("one"))
        clock.pass(3)
        assertEquals("one", notices.current.value?.text)
        notices.show(PlayNotice("two"))
        clock.pass(3)
        assertEquals("two", notices.current.value?.text)
        clock.pass(1)
        assertNull(notices.current.value)
    }

    @Test
    fun newsWaitBehindAButton() = playTest { clock ->
        val notices = PlayNotices(clock.scope, clock.time)
        notices.show(PlayNotice("The room is open", action = button))
        notices.offer(PlayNotice("A player joined"))
        notices.offer(PlayNotice("Room ends soon"))
        assertEquals("The room is open", notices.current.value?.text)
        notices.dismiss()
        assertEquals("Room ends soon", notices.current.value?.text, "Only the latest is still true")
        notices.dismiss()
        assertNull(notices.current.value)
    }

    @Test
    fun aScreenReaderNeedsMoreTimeToReachTheButton() = playTest { clock ->
        val notices = PlayNotices(clock.scope, clock.time) { true }
        notices.show(PlayNotice("one", action = button))
        clock.pass(29)
        assertEquals("one", notices.current.value?.text)
        clock.pass(2)
        assertNull(notices.current.value)
    }

    @Test
    fun whatWasMissedIsToldOnce() = playTest { clock ->
        val notices = PlayNotices(clock.scope, clock.time)
        notices.keepForReturn(PlayNotice("Room closed"))
        assertEquals("Room closed", notices.takeMissed()?.text)
        assertNull(notices.takeMissed())
        notices.keepForReturn(PlayNotice("Room closed"))
        notices.stop()
        assertNull(notices.takeMissed())
    }
}
