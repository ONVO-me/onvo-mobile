package me.onvo.shared.cards.invite

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCardState.Action
import me.onvo.domain.games.GameCardState.Label
import me.onvo.domain.games.GameCardState.Place
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.Lookup
import me.onvo.domain.rooms.InviteSource
import me.onvo.shared.cards.Sample

class ShareCardFactsTest {
    private val now = Instant.parse("2026-12-20T10:00:00Z")
    private val game = Sample.games[0]
    private val source = InviteSource.Message("30")
    private val post = Place.Post(now - 1.hours)
    private val invite = GameRef(game.id, GameShareKind.Invite, version = game.version)

    private fun facts(
        ref: GameRef,
        live: Lookup<Game>,
        place: Place = post,
    ) = ShareCardFacts.of(ref, place, isMember = true, game = live, now = now)

    @Test
    fun `an old copy of the game does not end an invitation of a newer release`() {
        val made = invite.copy(version = game.version + 1)
        assertEquals(Action.Retry, facts(made, Lookup.Ready(game)).state.action)
        val moved = facts(invite, Lookup.Ready(game.copy(version = game.version + 1))).state
        assertEquals(Label.InviteEnded, moved.label)
    }

    @Test
    fun `an old copy is good enough for a plain game`() {
        val made = GameRef(game.id, version = game.version + 1)
        assertEquals(Action.Play, facts(made, Lookup.Ready(game)).state.action)
    }

    @Test
    fun `only members read the invitation of a post or a story`() {
        assertEquals(source, ShareCardFacts.asksFor(invite, post, source, isMember = true))
        assertEquals(source, ShareCardFacts.asksFor(invite, Place.Story, source, isMember = true))
        assertNull(ShareCardFacts.asksFor(invite, post, source, isMember = false))
        assertNull(ShareCardFacts.asksFor(invite, Place.Message, source, isMember = true))
        assertNull(ShareCardFacts.asksFor(invite, Place.Reply, source, isMember = true))
        assertNull(ShareCardFacts.asksFor(invite.copy(version = null), post, source, isMember = true))
        assertNull(ShareCardFacts.asksFor(GameRef(game.id, version = 1), post, source, isMember = true))
    }

    @Test
    fun `the shared picture is taken from the live game`() {
        val live = game.copy(manifest = game.manifest.copy(images = persistentListOf("a", "b")))
        val ref = GameRef(game.id, version = game.version, shot = 1, image = "old")
        assertEquals("old", facts(ref, Lookup.Loading).art)
        assertEquals("b", facts(ref, Lookup.Ready(live)).art)
        assertEquals("a", facts(ref.copy(shot = 9), Lookup.Ready(live)).art)
    }

    @Test
    fun `a card without any name is unknown until the game is there`() {
        assertEquals(true, facts(GameRef(game.id), Lookup.Loading).isUnknown)
        assertEquals(false, facts(GameRef(game.id, title = "Rally"), Lookup.Loading).isUnknown)
        assertEquals(false, facts(GameRef(game.id), Lookup.Ready(game)).isUnknown)
    }
}
