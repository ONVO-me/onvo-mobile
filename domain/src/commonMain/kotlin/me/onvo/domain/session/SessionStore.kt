package me.onvo.domain.session

import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.EmptyResult
import me.onvo.domain.people.Author

/** Who uses the app. */
sealed interface SessionState {
    /** The app has just started and reads what it saved. */
    data object Launching : SessionState

    /** Nobody: the welcome screen. */
    data object SignedOut : SessionState

    /** Looks around without an account. */
    data object Guest : SessionState

    /**
     * Signed in. Without a network only the ID of [author] may be known at first, the rest follows
     * with the first answer of the server.
     */
    data class Member(
        val author: Author,
        val permissions: MemberPermissions = MemberPermissions(),
    ) : SessionState {
        val id: String get() = author.id
    }
}

data class MemberPermissions(
    /** Has Plus or Creator now. */
    val isPlus: Boolean = false,
    val isEmailVerified: Boolean = false,
    val profileSetupRequired: Boolean = false,
    /** False for an account opened by a guest purchase that does not have a login of its own yet. */
    val hasLogin: Boolean = true,
)

/** Why a login ended without a sign-out on this device. */
enum class LoginEnding {
    /** Signed out from another device, a new password, or not used for a long time. */
    Expired,

    /** The account may not use ONVO. */
    Blocked,
}

/** How the server wants a campaign/announcement web page presented. */
enum class WebPresentation(
    val wire: String,
) {
    Modal("modal"),
    Sheet("sheet"),
    Card("card"),
    Fullscreen("fullscreen"),
    ;

    companion object {
        fun of(wire: String?): WebPresentation = entries.firstOrNull { it.wire == wire } ?: Modal
    }
}

/** A page or a message that the server wants to show once. The app reports that it was shown and nothing else. */
sealed interface ServerNotice {
    val id: String

    data class WebPage(
        override val id: String,
        val url: String,
        val title: String?,
        val showsHeader: Boolean,
        /** Only the page itself closes the sheet. */
        val closesByPage: Boolean,
        /** Seconds until the close button appears. */
        val closableAfter: Int,
        val presentation: WebPresentation = WebPresentation.Modal,
        /** Percent of screen height (`20..95`) for `Sheet`/`Card`; null auto-fits content height. */
        val heightPercent: Int? = null,
        /** True only when the server verified the page is ONVO's own and allowed to read `window.onvo.user`. */
        val knowsViewer: Boolean = false,
        /** Max times a guest sees this campaign before adding it to `done`. */
        val maxImpressions: Int = 1,
    ) : ServerNotice

    data class Dialog(
        override val id: String,
        val title: String?,
        val body: String?,
        val buttonLabel: String?,
        val buttonUrl: String?,
        val isDismissible: Boolean,
    ) : ServerNotice
}

/** The one place that knows who is signed in. Signing in and out is up to `AuthRepository`. */
interface SessionStore {
    val state: StateFlow<SessionState>

    /** The server ended the last login. Stays until the person has read it. */
    val ended: StateFlow<LoginEnding?>

    /** The server refuses the whole app for the place somebody is in. */
    val isRegionBlocked: StateFlow<Boolean>

    val notice: StateFlow<ServerNotice?>

    /** Latest pending server web campaign, independent of [dialog] so both survive the same status response. */
    val webPage: StateFlow<ServerNotice.WebPage?> get() = kotlinx.coroutines.flow.MutableStateFlow(null)

    /** Latest pending native server dialog, independent of [webPage]. */
    val dialog: StateFlow<ServerNotice.Dialog?> get() = kotlinx.coroutines.flow.MutableStateFlow(null)

    /** The picture of every anonymous sender, declared once by the server. */
    val guestAvatarUrl: StateFlow<String?>

    /** Games, rooms and public profiles are open to everybody. */
    fun lookAround()

    /**
     * Something outside of the app, such as a link, wants to show a page. The next start asks
     * again, because nobody chose to be a guest.
     */
    fun lookAroundOnce() = lookAround()

    fun acknowledgeEnding()

    fun dismissNotice(id: String)

    /** Clears a failed preloaded web page from memory without marking it seen on the server or guest counts. */
    fun skipWebPage(id: String) = Unit

    /** Asks the server for a guest web modal (`GET webviews/next`), skipping already seen IDs. */
    suspend fun checkGuestNotice() = Unit

    /** Asks the server for the account and the numbers of the badges. */
    suspend fun refresh(): EmptyResult<AppError>

    /** Any answer other than the refusal opens the app again. */
    suspend fun checkRegion(): EmptyResult<AppError>
}

val SessionState.member: SessionState.Member? get() = this as? SessionState.Member
val SessionStore.isMember: Boolean get() = state.value is SessionState.Member

/** The person who is signed in. */
val SessionStore.me: Author? get() = state.value.member?.author
