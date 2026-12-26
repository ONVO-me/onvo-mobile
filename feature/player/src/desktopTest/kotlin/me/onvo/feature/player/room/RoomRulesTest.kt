package me.onvo.feature.player.room

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import me.onvo.feature.player.Treehouse
import me.onvo.play.contract.RoomAudience
import me.onvo.play.contract.RoomChannels
import me.onvo.play.contract.RoomGroup
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomPermission
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomVoiceChannel

class RoomRulesTest {
    private fun actions(
        seat: String,
        me: String,
        permissions: List<RoomPermission> = emptyList(),
        edit: RoomSnapshot.() -> RoomSnapshot = { this },
    ): SeatActions {
        val room =
            Treehouse
                .snapshot(
                    me = me,
                    audience = RoomAudience(permissions = permissions),
                    channels = RoomChannels(groups = listOf(RoomGroup("red", "Red"))),
                ).edit()
        return SeatActions.of(requireNotNull(room.member(seat)), room, hasProfile = true)
    }

    private fun RoomSnapshot.cleo(edit: RoomMember.() -> RoomMember) =
        copy(members = members.map { if (it.id == "cleo") it.edit() else it })

    @Test
    fun `there is nothing to say to somebody who is blocked`() {
        val room = Treehouse.snapshot(voiceAvailable = true, voice = true)
        val result = SeatActions.of(requireNotNull(room.member("cleo")), room, hasProfile = true, isBlocked = true)
        assertEquals(listOf(false, false, false), listOf(result.message, result.silence, result.hideMessages))
        assertTrue(result.profile && result.kick, "The room can still be kept in order")
    }

    @Test
    fun `the host can do everything to others`() {
        val result = actions("cleo", "ana") { copy(voiceAvailable = true) }
        assertTrue(result.mute && result.muteText && result.muteVoice && result.kick && result.ban)
        assertTrue(result.moderator && result.makeHost)
        assertFalse(result.permissions, "only a moderator has permissions to change")
        assertTrue(actions("ben", "ana").permissions)
        assertEquals(listOf("red"), result.groups.map { it.id })
    }

    @Test
    fun `the host only picks a group for themselves`() {
        val result = actions("ana", "ana")
        assertEquals(1, result.groups.size)
        assertFalse(result.mute || result.kick || result.ban || result.makeHost || result.moderator || result.message)
    }

    @Test
    fun `a moderator acts on players with the granted powers only`() {
        val result = actions("cleo", "ben", listOf(RoomPermission.Kick))
        assertTrue(result.kick)
        assertFalse(result.ban || result.mute || result.moderator || result.makeHost)
        assertTrue(result.groups.isEmpty())
        assertFalse(actions("ana", "ben", RoomPermission.entries).kick, "never the host")
        val other = actions("cleo", "ben", RoomPermission.entries) { cleo { copy(moderator = true) } }
        assertFalse(other.kick || other.ban || other.mute || other.groups.isNotEmpty(), "never another moderator")
    }

    @Test
    fun `a player can only look, write and silence`() {
        val result = actions("ben", "cleo") { copy(voice = true, audience = audience.copy(voice = RoomVoiceChannel.Room)) }
        assertTrue(result.profile && result.message && result.silence && result.hideMessages)
        assertFalse(result.mute || result.kick || result.ban || result.moderator || result.groups.isNotEmpty())
    }

    @Test
    fun `guests can not become host`() {
        assertFalse(actions("cleo", "ana") { cleo { copy(guest = true) } }.makeHost)
        assertFalse(actions("cleo", "ana") { cleo { copy(connected = false) } }.makeHost)
    }

    @Test
    fun `groups are the game's business when it manages them`() {
        assertTrue(actions("cleo", "ana") { copy(audience = audience.copy(managed = true)) }.groups.isEmpty())
    }

    private fun gate(
        hasAccount: Boolean = true,
        edit: RoomListing.() -> RoomListing = { this },
    ) = InviteGate.of(Treehouse.listing().edit(), hasAccount, nowMillis = 1_000_000)

    @Test
    fun `the main button of an invitation`() {
        assertEquals(InviteGate.Checking, InviteGate.of(null, hasAccount = true, nowMillis = 0))
        assertEquals(InviteGate.Join, gate())
        assertEquals(InviteGate.Request, gate { copy(requiresApproval = true) })
        assertEquals(InviteGate.Full, gate { copy(occupied = 8) })
        assertEquals(InviteGate.Locked, gate { copy(locked = true, occupied = 8) })
        assertEquals(InviteGate.HostAway(1_030_000), gate { copy(hostReturnAt = 1_030_000.0) })
        assertEquals(InviteGate.SignIn, gate(hasAccount = false) { copy(allowGuests = false) })
        assertEquals(InviteGate.Join, gate(hasAccount = false) { copy(allowGuests = true) })
        assertEquals(InviteGate.StartHosting, gate { copy(claimOwner = true, locked = true, occupied = 8) })
        assertEquals(InviteGate.ReturnToRoom, gate { copy(claimOwner = true, hostReturnAt = 1_030_000.0) })
        assertFalse(InviteGate.Full.isEnabled)
        assertTrue(InviteGate.Request.isEnabled)
    }

    @Test
    fun `limits keep their order`() {
        val room =
            Treehouse.listing(occupied = 8).copy(
                allowedCountries = listOf("SA"),
                locked = true,
                requiresCode = true,
                requiresApproval = true,
            )
        assertEquals(
            listOf(RoomLimit.Countries(listOf("SA")), RoomLimit.Locked, RoomLimit.Full, RoomLimit.Code, RoomLimit.Approval),
            RoomLimit.all(room),
        )
        assertTrue(RoomLimit.all(Treehouse.listing()).isEmpty())
    }

    @Test
    fun `room codes`() {
        for (good in listOf("abcd", "Moss_Light-24", "a".repeat(32))) assertTrue(RoomCode.isValid(good), good)
        for (bad in listOf("", "abc", "ab cd", "رمزسري", "abc!", "a".repeat(33))) assertFalse(RoomCode.isValid(bad), bad)
    }

    private val limits = RoomDraft.Limits("Mosslight", capacity = 8, minPlayers = 3, allowsGuests = true)

    @Test
    fun `an untouched form makes a private room for everyone`() {
        val options = RoomDraft(limits).options(voiceIncluded = false, suffix = "7F2A")
        assertEquals("Mosslight · 7F2A", options.name)
        assertEquals(8, options.capacity)
        assertEquals(false, options.listed)
        assertNull(options.voice, "the plan has no voice, so it is not asked for")
        assertNull(options.anonymous)
        assertNull(options.code)
        assertNull(options.allowedCountries)
        assertEquals(true, options.channels?.direct)
    }

    @Test
    fun `choices reach the request`() {
        val draft =
            RoomDraft(
                limits,
                isAnonymous = true,
                visibility = RoomDraft.Visibility.Code,
                code = " Moss-24 ",
                name = "x".repeat(60),
                countries = persistentListOf("SA"),
                voice = false,
                direct = false,
            )
        val options = draft.options(voiceIncluded = true, suffix = "0000")
        assertTrue(draft.isCodeValid)
        assertEquals("Moss-24", options.code)
        assertEquals(true, options.anonymous)
        assertEquals(48, options.name?.length)
        assertEquals(false, options.voice)
        assertEquals(false, options.channels?.direct)
        assertEquals(listOf("SA"), options.allowedCountries)
        assertFalse(draft.copy(code = "abc").isCodeValid)
        val listed = draft.copy(code = "abc", visibility = RoomDraft.Visibility.Listed)
        assertTrue(listed.isCodeValid, "an unused code does not matter")
        assertNull(listed.options(voiceIncluded = null, suffix = "0000").code)
    }

    @Test
    fun `seats stay inside the game's limits`() {
        assertEquals(3..8, limits.seats)
        assertEquals(2..2, RoomDraft.Limits("", capacity = 2, minPlayers = 1, allowsGuests = false).seats)
        assertEquals(2..2, RoomDraft.Limits("", capacity = 2, minPlayers = 9, allowsGuests = false).seats)
    }

    @Test
    fun `every channel change keeps the rest`() {
        val start =
            RoomChannels(listOf(RoomGroup("red", "Red")), RoomChannels.Chat.Both, RoomChannels.Voice.Choice, direct = true, range = 40.0)
        assertTrue(
            ChannelEdit
                .Remove("red")
                .applied(start)
                .groups
                .isEmpty(),
        )
        assertEquals(40.0, ChannelEdit.Voice(RoomChannels.Voice.Group).applied(start).range)
        assertNull(ChannelEdit.Range(null).applied(start).range)
        assertEquals(1.0, ChannelEdit.Range(0.0).applied(start).range)
        assertEquals(
            "Blue",
            ChannelEdit
                .Add("b", "  Blue ")
                .applied(start)
                .groups
                .last()
                .label,
        )
        assertEquals(start, ChannelEdit.Add("b", "   ").applied(start))
        val full = start.copy(groups = List(16) { RoomGroup("g$it", "$it") })
        assertEquals(full, ChannelEdit.Add("b", "Blue").applied(full))
    }

    @Test
    fun `group chat has no private messages but remembers the choice`() {
        val grouped = ChannelEdit.Chat(RoomChannels.Chat.Group).applied(RoomChannels(direct = true))
        assertFalse(ChannelEdit.allowsDirect(grouped))
        assertTrue(ChannelEdit.allowsDirect(ChannelEdit.Chat(RoomChannels.Chat.Room).applied(grouped)))
    }

    @Test
    fun `the number pad of any language`() {
        assertEquals(40.0, ChannelEdit.range("40"))
        assertEquals(40.0, ChannelEdit.range("\u0664\u0660"))
        assertNull(ChannelEdit.range(""))
    }

    @Test
    fun `a question ends with the right to ask it`() {
        val kick = SeatConfirmation(SeatConfirmation.Kind.Kick, "cleo", "Cleo")
        val transfer = SeatConfirmation(SeatConfirmation.Kind.MakeHost, "cleo", "Cleo")
        assertTrue(kick.isAllowed(Treehouse.snapshot()))
        assertTrue(transfer.isAllowed(Treehouse.snapshot()))
        val demoted = Treehouse.snapshot(me = "ben", audience = RoomAudience(permissions = listOf(RoomPermission.Kick)))
        assertTrue(kick.isAllowed(demoted), "a moderator may still do this")
        assertFalse(transfer.isAllowed(demoted))
        assertFalse(kick.isAllowed(Treehouse.snapshot(members = Treehouse.people.dropLast(1))))
        assertFalse(kick.isAllowed(null))
    }

    @Test
    fun `activity prefers the loaded list`() {
        val list = listOf(Treehouse.listing("a", occupied = 3), Treehouse.listing("b", occupied = 2))
        assertEquals(RoomActivity(5, 2), RoomActivity.of(list, 90, 40))
        assertEquals(RoomActivity(0, 0), RoomActivity.of(emptyList(), 90, 40))
        assertEquals(RoomActivity(90, 40), RoomActivity.of(null, 90, 40))
        assertNull(RoomActivity.of(null, null, 40))
        assertEquals(400, RoomActivity.of(List(100) { Treehouse.listing("$it") }, 900, 400)?.rooms, "a cut list is not everything")
    }

    @Test
    fun `photos come only from ONVO`() {
        for (good in listOf("https://cdn.onvo.me/a.webp", "https://img.cdn.oblien.com/a.webp", "HTTPS://A.B.CDN.ONVO.ME/x")) {
            assertTrue(RoomPhoto.isTrusted(good), good)
        }
        val bad =
            listOf(
                "http://cdn.onvo.me/a",
                "https://evil.example/cdn.onvo.me/a",
                "https://cdn.onvo.me.evil.example/a",
                "https://notcdn.onvo.me/a",
                "https://cdn.onvo.me@evil.example/a",
                "https://evil.example\\@cdn.onvo.me/a",
                "",
            )
        for (address in bad) assertFalse(RoomPhoto.isTrusted(address), address)
    }
}
