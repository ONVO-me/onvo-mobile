package me.onvo.shared.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import me.onvo.core.state.LoadState
import me.onvo.design.media.CoverImage
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCardState.Place
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.Lookup
import me.onvo.domain.rooms.AnsweredInvite
import me.onvo.domain.rooms.InviteSource
import me.onvo.domain.rooms.OpenedInvite
import me.onvo.domain.rooms.RoomInvite
import me.onvo.shared.cards.invite.ManageInviteContent
import me.onvo.shared.cards.invite.ManageInviteState
import me.onvo.shared.cards.invite.RoomOpenBanner
import me.onvo.shared.cards.invite.ShareCardBody
import me.onvo.shared.cards.invite.ShareCardFacts
import me.onvo.shared.cards.invite.StoryInvitePanel
import me.onvo.shared.cards.share.Recipient
import me.onvo.shared.cards.share.RecipientStripContent
import me.onvo.shared.cards.share.RecipientsState
import me.onvo.shared.cards.share.SendProgress
import me.onvo.testkit.extremeShots
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

class InvitePictures {
    private val all = standardShots + extremeShots.take(2)
    private val game = Sample.games[0]
    private val room = Sample.rooms[0].room
    private val post = Place.Post(Instant.DISTANT_FUTURE)

    private fun facts(
        kind: GameShareKind,
        place: Place = post,
        invite: RoomInvite? = null,
        hasRoom: Boolean = false,
        game: Lookup<Game> = Lookup.Ready(this.game),
        isMember: Boolean = true,
        waits: Boolean = false,
    ) = ShareCardFacts.of(
        ref = GameRef.of(this.game, kind, room.id.takeIf { kind == GameShareKind.Room }),
        place = place,
        isMember = isMember,
        game = game,
        invite = invite?.let { Lookup.Ready(it) } ?: Lookup.Missing,
        room = if (hasRoom) Lookup.Ready(room) else Lookup.Missing,
        waits = waits,
    )

    private fun invite(
        interested: Boolean = false,
        count: Int = 4,
        owner: Boolean = false,
        roomId: String? = null,
    ) = RoomInvite(interested, count, owner, available = true, roomId = roomId)

    @Test
    fun cards() {
        picture("share-cards", all) {
            ShareCardBody(facts(GameShareKind.Game), false, {}, {})
            ShareCardBody(facts(GameShareKind.Invite, invite = invite()), false, {}, {})
            ShareCardBody(facts(GameShareKind.Invite, invite = invite(interested = true), waits = true), false, {}, {})
        }
        picture("share-cards-room", standardShots.take(1)) {
            ShareCardBody(facts(GameShareKind.Room, hasRoom = true, invite = invite(roomId = room.id)), false, {}, {})
            ShareCardBody(facts(GameShareKind.Invite, invite = invite(owner = true)), false, {}, {})
            ShareCardBody(facts(GameShareKind.Room), false, {}, {})
        }
        picture("share-cards-chat", standardShots) {
            ShareCardBody(facts(GameShareKind.Invite, Place.Message), true, {}, {})
            ShareCardBody(facts(GameShareKind.Room, Place.Message, hasRoom = true), true, {}, {})
            ShareCardBody(facts(GameShareKind.Game, Place.Message), true, {}, {})
        }
        picture("share-cards-states", standardShots.take(2)) {
            ShareCardBody(facts(GameShareKind.Invite, game = Lookup.Loading), false, {}, {})
            ShareCardBody(facts(GameShareKind.Game, game = Lookup.Failed), false, {}, {})
            ShareCardBody(facts(GameShareKind.Game, game = Lookup.Missing), false, {}, {})
            ShareCardBody(facts(GameShareKind.Invite, invite = null, isMember = false), false, {}, {})
        }
    }

    @Test
    fun story() {
        picture("story-panel", all) {
            Box {
                CoverImage(Sample.games[1].cover, "", Modifier.background(Color.Black), aspect = 0.6f)
                StoryInvitePanel(
                    facts(GameShareKind.Invite, Place.Story, invite()),
                    {},
                    {},
                    {},
                    Modifier.align(Alignment.BottomCenter).padding(16.dp),
                )
            }
        }
    }

    @Test
    fun manage() {
        val rooms = LoadState.Loaded(Sample.rooms.map { it.room })
        for ((name, state) in listOf(
            "manage-invite" to ManageInviteState(GameRef.of(game), game.title, false, invite(owner = true, count = 12), rooms),
            "manage-invite-rooms" to ManageInviteState(GameRef.of(game), game.title, true, invite(owner = true), rooms, showsRooms = true),
        )) {
            shoot(name, all, theme = { spec, inner -> OnvoTheme(spec.isDark, spec.language) { inner() } }) {
                SheetGround { ManageInviteContent(state, {}, {}, {}, {}, {}) }
            }
        }
    }

    @Test
    fun banner() {
        val host = Sample.people[2]
        val opened =
            AnsweredInvite(
                InviteSource.Message("9"),
                game.id,
                game.title,
                AnsweredInvite.Host(host.name, host.avatarUrl),
                Instant.DISTANT_FUTURE,
            )
        picture("room-banner", all) { RoomOpenBanner(OpenedInvite(opened, room.id), {}, {}) }
    }

    @Test
    fun recipients() {
        val group = GroupChat("g1", "Friday crew", false, 0, 5, persistentListOf(), null, null, null, null)
        val list =
            Sample.people
                .drop(1)
                .map { Recipient(it) }
                .toMutableList()
                .apply { add(1, Recipient(group)) }
        val suggested = LoadState.Loaded(persistentListOf<Recipient>().addAll(list))
        val state =
            RecipientsState(
                suggested = suggested,
                progress =
                    persistentMapOf(
                        list[0].id to SendProgress.Sent,
                        ChatID.Group("g1") to SendProgress.Sending,
                        list[2].id to SendProgress.Failed(OutboxMessage.Failure.Other),
                    ),
                problem = OutboxMessage.Failure.Other,
            )
        picture("recipients", all, page = 0.dp) {
            RecipientStripContent(state, {}, {}, {})
            RecipientStripContent(RecipientsState(suggested = LoadState.Loading), {}, {}, {})
            RecipientStripContent(state.copy(query = "a", found = suggested), {}, {}, {})
            RecipientStripContent(RecipientsState(query = "zz", found = LoadState.Loaded(persistentListOf())), {}, {}, {})
        }
    }
}
