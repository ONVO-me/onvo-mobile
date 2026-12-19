package me.onvo.domain.repository

import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.Flow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.feature.profile.User
import me.onvo.domain.feature.profile.UserSettings
import me.onvo.domain.settings.LanguagePreference
import me.onvo.domain.settings.ThemePreference

interface SettingsRepository {
    suspend fun fetch(): AppResult<UserSettings, AppError>

    /**
     * Toggle one settings flag. [value] is a real Boolean — the backend's
     * `/v2/settings/update` rejects a non-boolean `value` with 400 `invalid_value`
     * (it serialized as the JSON string "true" before, which is what broke every
     * Safety/Inbox/Notifications toggle). RN sends a JS boolean here too.
     */
    suspend fun update(
        section: String,
        key: String,
        value: Boolean,
    ): EmptyResult<AppError>

    /** onvo-api requires the current password (verified server-side) to change it. */
    suspend fun changePassword(
        current: String,
        new: String,
    ): EmptyResult<AppError>

    /**
     * Deactivate or permanently delete the account (RN `POST /v2/settings/delete`
     * with `{type:'deactive'|'delete'}`, `components/draggable-menus/Deactive.jsx`).
     */
    suspend fun deleteAccount(type: AccountDeletionType): EmptyResult<AppError>

    /** Fetch the seven RN-canonical safety toggles. Empty defaults if backend omits any. */
    suspend fun fetchSafety(): AppResult<SafetySettings, AppError>

    /** Fetch the five RN-canonical inbox rules. Empty defaults if backend omits any. */
    suspend fun fetchInboxPrefs(): AppResult<InboxPrefs, AppError>

    /** Fetch the seven notification preferences. */
    suspend fun fetchNotificationPrefs(): AppResult<NotificationPrefs, AppError>

    suspend fun fetchSettingsInfo(): AppResult<SettingsInfo, AppError> =
        AppResult.failure(AppError.Network.ClientError(501, "Settings info unavailable"))

    suspend fun setTheme(theme: String): EmptyResult<AppError> = AppResult.success(Unit)

    suspend fun setLanguage(language: String): EmptyResult<AppError> = AppResult.success(Unit)

    suspend fun setSafety(safety: SafetySettings): EmptyResult<AppError> = AppResult.success(Unit)

    suspend fun setInbox(inbox: InboxPrefs): EmptyResult<AppError> = AppResult.success(Unit)

    suspend fun setNotifications(notifications: NotificationPrefs): EmptyResult<AppError> = AppResult.success(Unit)
}

/**
 * RN parity — `screens/settings/Saftey.jsx` (the seven toggles), section `safety`.
 * Field names match the RN payload keys so `update("safety", key, value)` is trivial.
 */
data class SafetySettings(
    val allowOnlyRegistered: Boolean = false,
    val profanityFilter: Boolean = false,
    val allowOnlyVerified: Boolean = false,
    val allowOnlyFromCountry: Boolean = false,
    val hideStoriesView: Boolean = false,
    val hideLikes: Boolean = false,
    val allowAnonStories: Boolean = true,
    val privateAccount: Boolean = false,
)

/**
 * RN parity — `screens/settings/Inbox.jsx` (the five toggles), section `inbox`.
 */
data class InboxPrefs(
    val allowOnlyFollowing: Boolean = false,
    val stopDrawing: Boolean = false,
    val stopMusic: Boolean = false,
    val stopMovie: Boolean = false,
    val stopAll: Boolean = false,
)

/** Notification preferences (`preferences.notifications` section). */
data class NotificationPrefs(
    val notifyNewQuestion: Boolean = true,
    val notifyNewFollower: Boolean = true,
    val notifyNewReply: Boolean = true,
    val notifyRecommendation: Boolean = true,
    val notifyStoryLike: Boolean = true,
    val notifyStoryViews: Boolean = true,
    val notifyNewLike: Boolean = true,
)

/** Editable account profile fields returned inside `GET /v3/settings`. */
data class SettingsAccountInfo(
    val id: String,
    val username: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val displayName: String? = null,
    val givenName: String? = null,
    val gender: String? = null,
    val avatarUrl: String? = null,
    val bio: String? = null,
    val country: String? = null,
)

/** Ordered profile link row from `GET /v3/settings`. */
data class ProfileLinkItem(
    val id: String = "",
    val type: String,
    val url: String,
    val title: String? = null,
)

/** Complete `GET /v3/settings` payload matching iOS `SettingsInfo`. */
data class SettingsInfo(
    val user: SettingsAccountInfo,
    val plusActive: Boolean = false,
    val privacyStatus: String? = null,
    val safety: SafetySettings = SafetySettings(profanityFilter = true),
    val inbox: InboxPrefs = InboxPrefs(),
    val notifications: NotificationPrefs = NotificationPrefs(),
    val links: List<ProfileLinkItem> = emptyList(),
    val og: LinkCard? = null,
)

/**
 * Account-state actions for `SettingsRepository.deleteAccount`. The [wire] value
 * is the exact string onvo-api's `/v2/settings/delete` reads from `req.body.type`.
 */
enum class AccountDeletionType(
    val wire: String,
) {
    Deactivate("deactive"),
    Delete("delete"),
}

/** One mute/block row from `GET /v3/settings/blocked` (covers both real users and guest vuse entries). */
data class BlockedRow(
    val id: String,
    val targetUserId: String? = null,
    val isGuest: Boolean = false,
    val targetLabel: String,
    val targetHandle: String? = null,
    val targetAvatarUrl: String? = null,
)

interface BlockingRepository {
    suspend fun fetchBlocked(): AppResult<ImmutableList<User>, AppError>

    suspend fun fetchBlockedRows(): AppResult<List<BlockedRow>, AppError> = AppResult.success(emptyList())

    suspend fun unblockRow(rowId: String): EmptyResult<AppError> = AppResult.success(Unit)

    /**
     * Block a user account (`POST /v3/mutes` with `{ target_user_id, action: "mute" }`).
     */
    suspend fun block(userId: String): EmptyResult<AppError>

    suspend fun unblock(userId: String): EmptyResult<AppError>
}

/**
 * What a report targets. onvo-new-api `POST /v3/reports` REQUIRES a `target_type`
 * (`message` | `user` | `story` | `post`); the wire value must match the kind of [report]'s
 * `targetId`, or the report is filed against the wrong table row.
 */
enum class ReportTarget(
    val wire: String,
) {
    Message("message"),
    User("user"),
    Story("story"),
    Post("post"),
}

interface ReportingRepository {
    suspend fun report(
        target: ReportTarget,
        targetId: String,
        reason: String,
    ): EmptyResult<AppError>

    suspend fun report(
        target: ReportTarget,
        targetId: String,
        reason: String,
        note: String?,
    ): EmptyResult<AppError> = report(target, targetId, reason)
}

interface LanguageRepository {
    val current: Flow<LanguagePreference>

    suspend fun set(language: LanguagePreference)
}

interface ThemeRepository {
    val current: Flow<ThemePreference>

    suspend fun set(theme: ThemePreference)
}

interface AdsRepository {
    suspend fun showInterstitial(): EmptyResult<AppError>

    suspend fun showAfterReply(): EmptyResult<AppError>
}
