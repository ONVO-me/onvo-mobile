package me.onvo.ui.navigation

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import me.onvo.domain.repository.ReportTarget

/**
 * Navigation 3 route keys.
 *
 * Annotated with `@Serializable` so [TopLevelBackStack] can persist per-tab back stacks across
 * process death and configuration changes via `rememberSaveable` (JSON-encoded segments).
 *
 * Canonical routes mirror iOS `apps/ios/Sources/Features/Shell/Route.swift` (5 tabs + 7 core
 * pushed destinations + settings and modal routes). Legacy RN-era routes remain temporarily
 * while the new iOS-parity shell and feature screens land.
 */
@Serializable
sealed interface OnvoRoute

/** Shared JSON codec for persisting [OnvoRoute] back stacks. */
val OnvoRouteJson: Json =
    Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "t"
    }

private object ReportTargetSerializer : KSerializer<ReportTarget> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("me.onvo.ui.navigation.ReportTarget", PrimitiveKind.STRING)

    override fun serialize(
        encoder: Encoder,
        value: ReportTarget,
    ) {
        encoder.encodeString(value.wire)
    }

    override fun deserialize(decoder: Decoder): ReportTarget {
        val raw = decoder.decodeString()
        return ReportTarget.entries.firstOrNull { it.wire == raw } ?: ReportTarget.Message
    }
}

// ─── Signed-out flow ────────────────────────────────────────────────────────────

@Serializable
@SerialName("auth")
data object Auth : OnvoRoute

@Serializable
@SerialName("forgot_password")
data object ForgotPassword : OnvoRoute

// ─── 5 iOS tab roots ────────────────────────────────────────────────────────────

@Serializable
@SerialName("timeline")
data object Timeline : OnvoRoute

@Serializable
@SerialName("discover")
data object Discover : OnvoRoute

@Serializable
@SerialName("inbox")
data object Inbox : OnvoRoute

@Serializable
@SerialName("notifications")
data object Notifications : OnvoRoute

@Serializable
@SerialName("profile_tab")
data object ProfileTab : OnvoRoute

// ─── 7 canonical iOS pushed routes (Features/Shell/Route.swift) ─────────────────

@Serializable
@SerialName("thread")
data class Thread(
    val postId: String,
    val messageId: String? = null,
) : OnvoRoute

@Serializable
@SerialName("profile")
data class Profile(
    val userId: String? = null,
    val username: String? = null,
) : OnvoRoute

@Serializable
@SerialName("category")
data class Category(
    val slug: String,
) : OnvoRoute

@Serializable
@SerialName("question")
data class Question(
    val messageId: String,
) : OnvoRoute

@Serializable
@SerialName("messages")
data object DirectMessages : OnvoRoute

@Serializable
@SerialName("dm")
data class DirectThread(
    val userId: String,
    val username: String? = null,
) : OnvoRoute

@Serializable
@SerialName("bookmarks")
data object Bookmarks : OnvoRoute

@Serializable
@SerialName("my_comments")
data object MyComments : OnvoRoute

@Serializable
@SerialName("trending_drawings")
data object TrendingDrawings : OnvoRoute

// ─── Settings, Plus & Profile sub-routes ────────────────────────────────────────

@Serializable
@SerialName("settings")
data object Settings : OnvoRoute

@Serializable
@SerialName("settings_edit_profile")
data object SettingsEditProfile : OnvoRoute

@Serializable
@SerialName("settings_account")
data object SettingsAccount : OnvoRoute

@Serializable
@SerialName("settings_safety")
data object SettingsSafety : OnvoRoute

@Serializable
@SerialName("settings_blocked_words")
data object SettingsBlockedWords : OnvoRoute

@Serializable
@SerialName("settings_blocked_accounts")
data object SettingsBlockedAccounts : OnvoRoute

@Serializable
@SerialName("settings_inbox")
data object SettingsInbox : OnvoRoute

@Serializable
@SerialName("settings_notifications")
data object SettingsNotifications : OnvoRoute

@Serializable
@SerialName("settings_quiet_hours")
data object SettingsQuietHours : OnvoRoute

@Serializable
@SerialName("settings_auto_archive")
data object SettingsAutoArchive : OnvoRoute

@Serializable
@SerialName("settings_sessions")
data object SettingsSessions : OnvoRoute

@Serializable
@SerialName("settings_og_link_card")
data object SettingsOgLinkCard : OnvoRoute

@Serializable
@SerialName("profile_theme")
data object ProfileTheme : OnvoRoute

@Serializable
@SerialName("profile_charm")
data object ProfileCharm : OnvoRoute

@Serializable
@SerialName("subscription")
data object Subscription : OnvoRoute

@Serializable
@SerialName("settings_change_password")
data object SettingsChangePassword : OnvoRoute

@Serializable
@SerialName("settings_delete_account")
data object SettingsDeleteAccount : OnvoRoute

@Serializable
@SerialName("onvo_link")
data object OnvoLink : OnvoRoute

@Serializable
@SerialName("premium")
data object Premium : OnvoRoute

@Serializable
@SerialName("followers")
data class Followers(
    val userId: String,
    val showFollowing: Boolean = false,
) : OnvoRoute

// ─── Modal & immersive routes ───────────────────────────────────────────────────

@Serializable
@SerialName("compose")
data object Compose : OnvoRoute

@Serializable
@SerialName("answer_question")
data class AnswerQuestion(
    val messageId: String,
) : OnvoRoute

@Serializable
@SerialName("quote_post")
data class QuotePost(
    val postId: String,
) : OnvoRoute

@Serializable
@SerialName("ask_question")
data class AskQuestion(
    val recipientId: String,
    val recipientName: String,
) : OnvoRoute

@Serializable
@SerialName("story_viewer")
data class StoryViewer(
    val authorId: String,
    val startIndex: Int = 0,
) : OnvoRoute

@Serializable
@SerialName("story_deep_link")
data class StoryDeepLink(
    val storyId: String,
) : OnvoRoute

@Serializable
@SerialName("add_story")
data object AddStory : OnvoRoute

@Serializable
@SerialName("report")
data class Report(
    val targetId: String,
    @Serializable(with = ReportTargetSerializer::class)
    val targetType: ReportTarget = ReportTarget.Message,
) : OnvoRoute

@Serializable
@SerialName("browser")
data class Browser(
    val url: String,
) : OnvoRoute

// ─── Legacy RN routes (kept compiling until the 5-tab iOS shell PR lands) ───────

@Serializable
@SerialName("legacy_onboarding")
data object Onboarding : OnvoRoute

@Serializable
@SerialName("legacy_login")
data object Login : OnvoRoute

@Serializable
@SerialName("legacy_login_password")
data class LoginPassword(
    val candidateId: String,
    val username: String? = null,
    val fullname: String? = null,
    val avatarUrl: String? = null,
    val emailOrPhone: String? = null,
) : OnvoRoute

@Serializable
@SerialName("legacy_signup")
data object Signup : OnvoRoute

@Serializable
@SerialName("legacy_home")
data object Home : OnvoRoute

@Serializable
@SerialName("legacy_discovery")
data object Discovery : OnvoRoute

@Serializable
@SerialName("legacy_messages")
data object Messages : OnvoRoute

@Serializable
@SerialName("legacy_search")
data object Search : OnvoRoute

@Serializable
@SerialName("legacy_post_details")
data class PostDetails(
    val postId: String?,
    val threadId: String? = null,
) : OnvoRoute {
    init {
        require(!postId.isNullOrBlank() || !threadId.isNullOrBlank())
    }
}

@Serializable
@SerialName("legacy_settings_your_account")
data object SettingsYourAccount : OnvoRoute

@Serializable
@SerialName("legacy_id_qr")
data object IdQr : OnvoRoute

@Serializable
@SerialName("legacy_qr_card")
data object QrCard : OnvoRoute

@Serializable
@SerialName("legacy_notification_story")
data class NotificationStory(
    val storyId: String,
) : OnvoRoute

@Serializable
@SerialName("legacy_notification_inbox_message")
data class NotificationInboxMessage(
    val messageId: String,
) : OnvoRoute

@Serializable
@SerialName("legacy_send_box")
data class SendBox(
    val toUserId: String? = null,
    val replyToPostId: String? = null,
    val threadId: String? = null,
    val quotePostId: String? = null,
    val inboxMessageId: String? = null,
    val initialTool: String? = null,
) : OnvoRoute

@Serializable
@SerialName("legacy_conversation")
data class Conversation(
    val userId: String,
    val username: String? = null,
) : OnvoRoute

@Serializable
@SerialName("legacy_reply")
data class Reply(
    val targetId: String,
    val threadId: String? = null,
) : OnvoRoute

@Serializable
@SerialName("legacy_music")
data object Music : OnvoRoute

@Serializable
@SerialName("legacy_movies")
data object Movies : OnvoRoute

@Serializable
@SerialName("legacy_board_drawing")
data object BoardDrawing : OnvoRoute

@Serializable
@SerialName("legacy_coder")
data object Coder : OnvoRoute

@Serializable
@SerialName("legacy_player_full_screen")
data object PlayerFullScreen : OnvoRoute

@Serializable
@SerialName("legacy_profile_edit")
data object ProfileEdit : OnvoRoute

@Serializable
@SerialName("legacy_username_edit")
data object UsernameEdit : OnvoRoute

@Serializable
@SerialName("legacy_password_edit")
data object PasswordEdit : OnvoRoute

@Serializable
@SerialName("legacy_email_edit")
data object EmailEdit : OnvoRoute

@Serializable
@SerialName("legacy_phone_edit")
data object PhoneEdit : OnvoRoute
