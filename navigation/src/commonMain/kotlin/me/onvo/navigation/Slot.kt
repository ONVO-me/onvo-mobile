package me.onvo.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Places where one feature shows a part of another one. The feature that owns the part offers it
 * through [Feature.slots], and the place draws `SlotContent(Slot.HomeStories)`. So features stay
 * strangers to each other.
 */
enum class Slot {
    /** The whole screen of a phone that is signed out. Looking around leaves it. Offered by auth. */
    Welcome,

    /**
     * Above the tabs: the server ended the login, or the mail address waits to be confirmed.
     * It draws nothing most of the time. Offered by auth.
     */
    AccountNotice,

    /**
     * Above the tabs: a post that is on its way, waits for a connection or did not go out. It draws
     * nothing most of the time. Offered by compose.
     */
    Outbox,

    /**
     * Over the pages and the sheets, at the top: somebody opened the room of an invitation this
     * person answered. It takes no touches and draws nothing most of the time. Offered by share.
     */
    InviteNews,

    /** The row of stories above the posts of Home. Offered by stories. */
    HomeStories,

    /**
     * The room directory inside the Games tab. The tab draws the header with the switch of the
     * sections and the button that opens a room. The directory has no bar of its own there: it adds
     * `LocalTopInset` and `LocalBottomInset` to the padding of its list. Offered by rooms.
     */
    GamesRooms,

    /**
     * Rooms that are open right now, side by side, with a header and margins of its own. It draws
     * nothing while there is nothing to show. For Home and the Store. Offered by rooms.
     */
    OpenRooms,

    /**
     * Tells how the way into a room ended when its sheet is gone by then. It draws nothing, and the
     * shell keeps it for as long as the app runs. Offered by rooms.
     */
    RoomNews,

    /** Saved and played games inside the Games tab. */
    GamesLibrary,

    /** The Create studio embedded inside the Games tab. Offered by studio. */
    GamesCreate,

    /** Trailing overflow menu for the embedded Create studio inside the Games tab. Offered by studio. */
    GamesBuildMenu,

    /** Active MindWire build chat shortcut shown above the Store slider. Offered by studio. */
    BuildShortcut,

    /** The whole page behind `Route.Settings(Profile)`, with its own bar. Offered by profile. */
    SettingsProfile,

    /** The running game above everything else. Offered by the player. */
    Player,

    /** The capsule of a minimized game above the bottom bar. Offered by the player. */
    NowPlaying,

    /** The settings page of the AI agents, everything below its title included. Offered by agents. */
    SettingsAgents,

    /** The settings page of the plan. Offered by membership. */
    SettingsMembership,

    /**
     * Says that closing an account does not end a subscription that is paid elsewhere. It draws
     * nothing when there is nothing to say. Offered by membership.
     */
    ClosingPlanNote,

    /** The capsule of the music that plays. It makes room for [NowPlaying]. Offered by extras. */
    MiniMusic,
}

/** All slots that the features of this app offer. The shell provides them. */
val LocalSlots = staticCompositionLocalOf<Map<Slot, @Composable () -> Unit>> { emptyMap() }

/** Draws nothing when no feature offers the slot. */
@Composable
fun SlotContent(slot: Slot) {
    LocalSlots.current[slot]?.invoke()
}

/**
 * How far a slot that scrolls by itself has moved, for the glass of the bar above it. The page that
 * draws the bar provides one, and gives what its bars cover as `LocalTopInset` and `LocalBottomInset`:
 *
 * ```kotlin
 * val scroll = remember { SlotScroll() }
 * OnvoTopBar(title, state = remember(scroll) { TopBarState { scroll.offset } })
 * CompositionLocalProvider(LocalSlotScroll provides scroll, LocalTopInset provides top) { SlotContent(Slot.BuildProjects) }
 * ```
 */
@Stable
class SlotScroll {
    /** Pixels from the start, or a very large number once the first item is gone. */
    var offset by mutableFloatStateOf(0f)
}

val LocalSlotScroll = compositionLocalOf { SlotScroll() }

/** Shared search-bar toggle for the embedded Rooms directory inside the Games tab. */
val LocalRoomsSearch = compositionLocalOf<MutableState<Boolean>?> { null }
