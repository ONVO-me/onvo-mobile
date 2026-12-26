package me.onvo.feature.player.ui

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.onvo.feature.player.session.PlayPreferences
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.session.RoomEnding

/** What the interface around a game remembers and the game itself does not know. */
data class ChromeState(
    /** The controls are one round button. */
    val isCollapsed: Boolean = false,
    val corner: PlayerCorner = PlayerCorner.TopLeft,
    /** The controls went quiet, because nobody touched them for a while. */
    val isFaded: Boolean = false,
    /** Messages of others float over the game for a moment. */
    val showsFloatingChat: Boolean = true,
    /** The microphone is on while the button is held, not until the next tap. */
    val isPushToTalk: Boolean = false,
    val isAskingToClose: Boolean = false,
    /** The offer to go back into a lost room, once it was put away. */
    val dismissedEnding: RoomEnding? = null,
    /** Where a page inside the sheet leads back to. Null when the game itself opened it. */
    val back: PlayerPanel? = null,
    val showsQuickReplies: Boolean = false,
    /** The sheet came up with the back gesture. The next one puts the game away. */
    val isOpenedByBack: Boolean = false,
)

/** Keeps [ChromeState]. It belongs to the main thread. */
class PlayerChrome(
    private val preferences: PlayPreferences,
    private val scope: CoroutineScope,
    startsCollapsed: Boolean = false,
    private val sleep: suspend (Duration) -> Unit = { delay(it) },
) {
    private val current =
        MutableStateFlow(
            ChromeState(
                isCollapsed = startsCollapsed,
                corner = PlayerCorner.named(preferences[CORNER]),
                showsFloatingChat = preferences[FLOATING] != OFF,
                isPushToTalk = preferences[PUSH_TO_TALK] == ON,
            ),
        )
    val state: StateFlow<ChromeState> = current.asStateFlow()

    private var fade: Job? = null

    fun setCollapsed(isCollapsed: Boolean) {
        change { copy(isCollapsed = isCollapsed, showsQuickReplies = false) }
        wake()
    }

    fun move(corner: PlayerCorner) {
        preferences[CORNER] = corner.name
        change { copy(corner = corner) }
    }

    fun setFloatingChat(isOn: Boolean) {
        preferences[FLOATING] = if (isOn) ON else OFF
        change { copy(showsFloatingChat = isOn) }
    }

    fun setPushToTalk(isOn: Boolean) {
        preferences[PUSH_TO_TALK] = if (isOn) ON else OFF
        change { copy(isPushToTalk = isOn) }
    }

    fun setQuickReplies(isShown: Boolean) {
        change { copy(showsQuickReplies = isShown) }
        wake()
    }

    fun openedByBack() = change { copy(isOpenedByBack = true) }

    fun askToClose(isAsking: Boolean) = change { copy(isAskingToClose = isAsking) }

    fun dismiss(ending: RoomEnding?) = change { copy(dismissedEnding = ending) }

    fun panelChanged(
        from: PlayerPanel?,
        to: PlayerPanel?,
    ) {
        change { copy(back = PanelTrail.back(from, to, back), showsQuickReplies = false, isOpenedByBack = isOpenedByBack && from == null) }
        if (to == null) wake()
    }

    /** A touch on the controls brings them back and starts the wait again. */
    fun wake() {
        change { copy(isFaded = false) }
        fade?.cancel()
        fade =
            scope.launch {
                sleep(FADE_DELAY)
                change { copy(isFaded = true, showsQuickReplies = false) }
            }
    }

    /** True once on this device: nobody expects to be heard after leaving the app. */
    fun takeVoiceHint(): Boolean {
        if (preferences[KNOWS_VOICE] == ON) return false
        preferences[KNOWS_VOICE] = ON
        return true
    }

    private fun change(edit: ChromeState.() -> ChromeState) {
        current.value = current.value.edit()
    }

    private companion object {
        val FADE_DELAY = 4.seconds
        const val ON = "1"
        const val OFF = "0"
        const val CORNER = "player.corner"
        const val FLOATING = "player.floatingChat"
        const val PUSH_TO_TALK = "player.pushToTalk"
        const val KNOWS_VOICE = "player.knowsBackgroundVoice"
    }
}
