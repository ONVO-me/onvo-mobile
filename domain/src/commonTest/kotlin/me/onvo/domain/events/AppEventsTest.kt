package me.onvo.domain.events

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class AppEventsTest {
    @Test
    fun emit_delivers_events_to_multiple_collectors_without_replaying_to_late_subscribers() = runTest {
        val bus: AppEvents = DefaultAppEvents()
        val first = mutableListOf<AppEvent>()
        val second = mutableListOf<AppEvent>()

        val job1 =
            launch(UnconfinedTestDispatcher(testScheduler)) {
                bus.events.collect { first.add(it) }
            }
        val job2 =
            launch(UnconfinedTestDispatcher(testScheduler)) {
                bus.events.collect { second.add(it) }
            }

        assertTrue(bus.emit(AppEvent.ReplyAdded(postId = "9")))
        assertTrue(bus.emit(AppEvent.RelationshipChanged))
        bus.send(AppEvent.PostDeleted(postId = "42"))
        bus.send(AppEvent.BadgesChanged)
        bus.send(AppEvent.MessageEdited(messageId = "10"))
        bus.send(AppEvent.PlusStatusChanged)
        bus.send(AppEvent.SignedOut)

        val expected =
            listOf(
                AppEvent.ReplyAdded(postId = "9"),
                AppEvent.RelationshipChanged,
                AppEvent.PostDeleted(postId = "42"),
                AppEvent.BadgesChanged,
                AppEvent.MessageEdited(messageId = "10"),
                AppEvent.PlusStatusChanged,
                AppEvent.SignedOut,
            )
        assertEquals(expected, first)
        assertEquals(expected, second)

        val late = mutableListOf<AppEvent>()
        val job3 =
            launch(UnconfinedTestDispatcher(testScheduler)) {
                bus.events.collect { late.add(it) }
            }
        assertEquals(emptyList<AppEvent>(), late)

        bus.emit(AppEvent.BadgesChanged)
        assertEquals(listOf<AppEvent>(AppEvent.BadgesChanged), late)

        job1.cancel()
        job2.cancel()
        job3.cancel()
    }
}
