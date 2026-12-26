package me.onvo.feature.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.domain.play.PlayStage
import me.onvo.feature.player.controls.LocalMicLevel
import me.onvo.feature.player.controls.MicLevel
import me.onvo.feature.player.dock.NowPlayingCapsule
import me.onvo.feature.player.notices.LocalNow
import me.onvo.feature.player.room.RoomDraft
import me.onvo.feature.player.room.RoomFormState
import me.onvo.feature.player.session.GraphicsOption
import me.onvo.feature.player.session.HostReturn
import me.onvo.feature.player.session.PlayFailure
import me.onvo.feature.player.session.PlayNotice
import me.onvo.feature.player.session.PlayPhase
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.session.RoomEntryState
import me.onvo.feature.player.ui.PlayerCorner
import me.onvo.feature.player.ui.PlayerLayer
import me.onvo.feature.player.ui.PlayerState
import me.onvo.play.contract.RoomBenefits
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomRates
import me.onvo.testkit.ShotSpec

/** Pictures of the whole player in `build/shots`, to be looked at. */
class PlayerPictures {
    private fun player(
        name: String,
        specs: List<ShotSpec> = phones + largeText + onSide,
        settleMillis: Long = 1_800,
        scene: TestStage.() -> PlayerState,
    ) = picture(name, specs, settleMillis) { stage ->
        val shown = stage.scene()
        CompositionLocalProvider(LocalMicLevel provides MicLevel(MutableStateFlow(0.6))) {
            PlayerLayer(shown, {}, game = stage.still)
        }
    }

    private val talk =
        arrayOf(
            "seat-1" to "Ready when you are",
            "seat-1" to "The second island has the key",
            "seat-0" to "On my way",
            "seat-2" to "Wait for me, I have to finish this jump first and then I follow you over the bridge",
            "seat-f00d" to "@nora you are fast!",
        )

    @Test
    fun launch() {
        player("launch") { state(phase = PlayPhase.Preparing(0.42)) }
        player("launch-room", phones) {
            state(phase = PlayPhase.Preparing()) { copy(entry = RoomEntryState.Entering(creating = false), invited = rooms[0]) }
        }
        player("failed") { state(phase = PlayPhase.Failed(PlayFailure.Offline)) }
        player("failed-region", phones) { state(phase = PlayPhase.Failed(PlayFailure.Region)) }
    }

    @Test
    fun controls() {
        player("controls-solo", phones + largeText + onSide + tablet) { state() }
        player("controls-room", phones + largeText + onSide + tablet) {
            val room = room(requests = 2)
            state(room, chat = chat(room, *talk))
        }
        player("controls-faded", phones) { state(room()).let { it.copy(chrome = it.chrome.copy(isFaded = true)) } }
        player("controls-orb", phones) {
            val room = room()
            state(
                room,
                chat = chat(room, *talk),
            ).let { it.copy(chrome = it.chrome.copy(isCollapsed = true, corner = PlayerCorner.TopRight)) }
        }
        player("controls-replies", phones + onSide) {
            val room = room()
            state(room, chat = chat(room, *talk)).let { it.copy(chrome = it.chrome.copy(showsQuickReplies = true)) }
        }
    }

    @Test
    fun notices() {
        player("notice", phones + largeText) {
            state(room()) { copy(notice = PlayNotice("Kaito joined the room", action = PlayNotice.Action("Open") {})) }
        }
        picture("notice-host", phones + largeText) { stage ->
            CompositionLocalProvider(LocalNow provides { 1_000L }) {
                PlayerLayer(
                    stage.run {
                        state(room(me = "seat-1")) { copy(hostReturn = HostReturn("room", 43_000, isMine = false)) }
                    },
                    {},
                    game = stage.still,
                )
            }
        }
    }

    private val PlayerState.inRoom get() = copy(session = session.copy(panel = PlayerPanel.Room))

    private val benefits =
        RoomBenefits(
            tier = "plus",
            audioBitrate = 64_000,
            voiceIncluded = true,
            hostedRooms = 3,
            playSessions = 3,
            prioritySeconds = 0.0,
            rates = RoomRates(20.0, 20.0, 10.0, 60.0),
        )

    @Test
    fun entry() {
        player("entry", phones + largeText + onSide + tablet) { state().inRoom.let { it.copy(form = it.form.copy(benefits = benefits)) } }
        player("entry-options", listOf(ShotSpec(height = 1700))) {
            state().inRoom.let {
                val form = it.form
                val draft =
                    form.draft.copy(
                        visibility = RoomDraft.Visibility.Code,
                        code = "moss-24",
                        countries = persistentListOf("SA", "JP"),
                    )
                it.copy(form = form.copy(benefits = benefits, showsOptions = true, isAnonymous = true, draft = draft))
            }
        }
        player(
            "entry-guest",
            phones,
        ) { state(hasAccount = false).inRoom.let { it.copy(form = it.form.copy(rooms = RoomFormState.Rooms.Failed)) } }
        player("entry-empty", phones) {
            state().inRoom.let { it.copy(form = it.form.copy(rooms = RoomFormState.Rooms.Loaded(persistentListOf()))) }
        }
        player("invite-card", phones + largeText) {
            state().inRoom.let { it.copy(form = it.form.copy(invite = RoomFormState.Invite("b", rooms[1]))) }
        }
        player("invite-full", phones) {
            state().inRoom.let { it.copy(form = it.form.copy(invite = RoomFormState.Invite("c", rooms[2]))) }
        }
    }

    @Test
    fun lobby() {
        player("lobby-host", phones + largeText + onSide + tablet) { state(room(requests = 2, channels = groups)).inRoom }
        player("lobby-host-all", listOf(ShotSpec(height = 2400), ShotSpec(height = 2400, language = "ar"))) {
            state(room(requests = 1, channels = groups)).inRoom
        }
        player("lobby-player", phones) { state(room(me = "seat-2")).inRoom }
    }

    @Test
    fun chat() {
        player("chat", phones + largeText + onSide + tablet) {
            val room = room(channels = groups)
            state(room, chat = chat(room, *talk)) { copy(panel = PlayerPanel.Chat) }
        }
        player("chat-direct", phones) {
            val room = room()
            state(room, chat = chat(room, *talk) { setTarget(RoomChatTarget.Direct("seat-1")) }) { copy(panel = PlayerPanel.Chat) }
        }
    }

    @Test
    fun settings() {
        val offered = persistentListOf(GraphicsOption.Resolution, GraphicsOption.Reflections, GraphicsOption.Fps)
        player("settings", phones + largeText + onSide + tablet) {
            state(room()) { copy(panel = PlayerPanel.Settings, hasLook = true, graphicsOptions = offered, hasSoloSave = true) }
        }
        player("plus", phones) { state().let { it.copy(session = it.session.copy(panel = PlayerPanel.Plus)) } }
        player("invite", phones + largeText) { state(room()) { copy(panel = PlayerPanel.Invite) } }
        player("closing", phones + largeText + onSide) { state(room()).let { it.copy(chrome = it.chrome.copy(isAskingToClose = true)) } }
    }

    @Test
    fun dock() = picture(
        "dock",
        listOf(
            ShotSpec(height = 240),
            ShotSpec(height = 240, isDark = false),
            ShotSpec(height = 240, language = "ar"),
            ShotSpec(width = 320, height = 300, fontScale = 2f),
        ),
    ) { stage ->
        CompositionLocalProvider(LocalMicLevel provides MicLevel(MutableStateFlow(0.6))) {
            Box(Modifier.fillMaxSize().padding(12.dp), Alignment.BottomCenter) {
                NowPlayingCapsule(stage.run { state(room(), chat = chat(room(), *talk)) }.copy(stage = PlayStage.Minimized), {})
            }
        }
    }
}
