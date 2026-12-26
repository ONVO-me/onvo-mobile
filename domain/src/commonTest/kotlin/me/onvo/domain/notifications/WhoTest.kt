package me.onvo.domain.notifications

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.notifications.AppNotification.Kind
import me.onvo.domain.notifications.AppNotification.Who
import me.onvo.domain.people.Author

class WhoTest {
    private fun row(
        kind: Kind,
        count: Int,
        vararg names: String,
    ) = AppNotification("1", kind, actors = names.map { Author(it, it) }.toImmutableList(), actorCount = count)

    @Test
    fun countsPeopleOnlyWhereOneEventIsOnePerson() {
        assertEquals(Who.One("a"), row(Kind.Like, 1, "a").who)
        assertEquals(Who.Two("a", "b"), row(Kind.Follow, 2, "a", "b").who)
        assertEquals(Who.Many("a", 4), row(Kind.Like, 5, "a", "b", "c").who)
        // Three replies of one person are still one person.
        assertEquals(Who.One("a"), row(Kind.Reply, 3, "a").who)
        assertEquals(Who.Several("a", "b"), row(Kind.Reply, 9, "a", "b", "c").who)
        assertEquals(Who.Someone, row(Kind.Like, 2).who)
    }

    @Test
    fun onlyASinglePersonCanBeBlockedFromARow() {
        assertEquals("a", row(Kind.Reply, 3, "a").onlyPerson?.id)
        assertNull(row(Kind.Like, 2, "a").onlyPerson)
        assertNull(row(Kind.Follow, 2, "a", "b").onlyPerson)
    }
}
