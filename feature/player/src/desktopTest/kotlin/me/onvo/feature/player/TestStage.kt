package me.onvo.feature.player

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableMap
import me.onvo.core.text.Strings
import me.onvo.design.media.RemoteImage
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.feature.player.chat.ChatAvailability
import me.onvo.feature.player.chat.RoomChatModel
import me.onvo.feature.player.chat.RoomChatState
import me.onvo.feature.player.room.RoomDraft
import me.onvo.feature.player.room.RoomFormState
import me.onvo.feature.player.session.PlayPhase
import me.onvo.feature.player.session.PlaySessionState
import me.onvo.feature.player.ui.GameView
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.voice.VoiceState
import me.onvo.play.contract.RoomAudience
import me.onvo.play.contract.RoomChannels
import me.onvo.play.contract.RoomChatMessage
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomGroup
import me.onvo.play.contract.RoomJoinRequest
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomPerson
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomVoiceChannel
import me.onvo.play.voice.VoiceMachine
import me.onvo.testkit.SampleImages
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot

/** A game with a full room for pictures. Nothing here talks to a server. */
class TestStage(
    private val language: String = "en",
) {
    private val sample = Samples.games[1]

    /** What the game draws, in place of its page. */
    val still: GameView = { _, modifier -> Box(modifier) { RemoteImage(sample.coverUrl, null, Modifier) } }

    val game =
        Game(
            id = sample.id,
            version = 3,
            manifest =
                GameManifest(
                    title = sample.title(language),
                    category = GameCategory.Adventure,
                    capacity = 8,
                    images = persistentListOf(sample.coverUrl, sample.coverUrl),
                ),
            creator = "lina.k",
            creatorProfile = GameCreator("p-4", "Lina Karam"),
            publicRooms = 12,
            playersOnline = 48,
        )

    val people =
        Samples.people
            .mapIndexed { index, it ->
                "seat-$index" to RoomPerson(it.id, it.username, it.name(language), it.avatarUrl, it.isVerified)
            }.toMap()

    val members =
        listOf(
            RoomMember("seat-0", country = "SA", ready = true),
            RoomMember("seat-1", country = "JP", moderator = true, ready = true, group = "red"),
            RoomMember("seat-2", country = "NG", group = "blue"),
            RoomMember("seat-6", country = "US", textMuted = true, voiceMuted = true),
            RoomMember("seat-f00d", guest = true, country = "FR"),
            RoomMember("seat-beef", spectator = true, anonymous = true),
        )

    fun room(
        me: String = "seat-0",
        requests: Int = 0,
        channels: RoomChannels = RoomChannels(),
        audience: RoomAudience = RoomAudience(voice = RoomVoiceChannel.Room, canSpeak = true),
        status: RoomSnapshot.Status = RoomSnapshot.Status.Connected,
        members: List<RoomMember> = this.members,
    ) = RoomSnapshot(
        listing = Treehouse.listing(occupied = members.size).copy(name = if (language == "ar") "غرفة المد" else "Tide crew"),
        voiceAvailable = true,
        voice = true,
        requests =
            List(requests) {
                RoomJoinRequest("request-$it", "door-000$it", country = "BR", guest = it % 2 == 1, expiresAt = 4e12)
            },
        channels = channels,
        audience = audience,
        hostID = "seat-0",
        members = members,
        selfID = me,
        status = status,
    )

    val groups = RoomChannels(listOf(RoomGroup("red", "Red"), RoomGroup("blue", "Blue")), RoomChannels.Chat.Both, RoomChannels.Voice.Choice)

    /** The state of a running game. */
    fun state(
        room: RoomSnapshot? = null,
        phase: PlayPhase = PlayPhase.Running,
        hasAccount: Boolean = true,
        chat: RoomChatState = RoomChatState(),
        edit: PlaySessionState.() -> PlaySessionState = { this },
    ) = PlayerState(
        session =
            PlaySessionState(
                game = game,
                phase = phase,
                hasAccount = hasAccount,
                room = room,
                people = people.toImmutableMap(),
                me = people["seat-0"],
            ).edit(),
        chat = chat,
        voice =
            if (room == null) {
                VoiceState()
            } else {
                VoiceState(
                    link = VoiceMachine.Link.Connected,
                    mic = VoiceMachine.Mic.Live,
                    speaking = persistentSetOf("seat-1"),
                    openMics = persistentSetOf("seat-0", "seat-1"),
                    listeners = persistentSetOf("seat-0", "seat-1", "seat-2"),
                    canSpeak = true,
                )
            },
        form =
            RoomFormState(
                draft = RoomDraft(RoomDraft.Limits(game.title, 8, 1, allowsGuests = true)),
                rooms = RoomFormState.Rooms.Loaded(rooms),
            ),
    )

    val rooms =
        persistentListOf(
            Treehouse.listing("a", 3).copy(name = if (language == "ar") "سهرة" else "Late night crew", creatorCountry = "SA"),
            Treehouse.listing("b", 7).copy(name = "Speed run", requiresCode = true, creatorCountry = "JP"),
            Treehouse.listing("c", 8).copy(name = "A room with a really long name that has to end", requiresApproval = true),
        )

    /** A conversation as the room would send it. */
    fun chat(
        room: RoomSnapshot,
        vararg lines: Pair<String, String>,
        edit: RoomChatModel.() -> Unit = {},
    ): RoomChatState {
        var clock = 1_800_000_000_000
        val model = RoomChatModel({ _, _ -> }, { clock }).apply { update(room) }
        lines.forEachIndexed { index, (seat, text) ->
            clock += 20_000
            model.receive(
                RoomChatMessage("m$index", seat, text, RoomChatTarget.Room),
                isMine = seat == room.selfID,
                senderName = people[seat]?.displayName ?: "Guest F00D",
            )
        }
        model.edit()
        check(model.state.value.availability != ChatAvailability.Off || lines.isEmpty())
        return model.state.value
    }
}

val phones = listOf(ShotSpec(), ShotSpec(language = "ar"))
val largeText = ShotSpec(width = 320, height = 640, fontScale = 2f)
val onSide = ShotSpec(width = 915, height = 412)
val tablet = ShotSpec(width = 1280, height = 800, density = 1.5f)

/** Draws one screen of the player in every kind of picture. */
fun picture(
    name: String,
    specs: List<ShotSpec> = phones + largeText + onSide,
    settleMillis: Long = 1_500,
    content: @Composable (TestStage) -> Unit,
) {
    SampleImages.install()
    for (spec in specs) {
        Strings.setLanguage(spec.language)
        val stage = TestStage(spec.language)
        shoot(name, listOf(spec), settleMillis, theme = { s, c -> OnvoTheme(s.isDark, s.language) { c() } }) { content(stage) }
    }
    Strings.setLanguage("en")
}
