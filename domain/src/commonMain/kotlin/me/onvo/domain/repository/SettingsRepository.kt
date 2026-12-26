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

    suspend fun setCountry(code: String): EmptyResult<AppError>

    suspend fun setCountryRule(channel: CountryChannel, rule: CountryRule): EmptyResult<AppError>

    /** Loads the saved account country and messaging rules with the safety settings. */
    suspend fun fetchSafety(): AppResult<SafetySettings, AppError>

    /** Fetch the five RN-canonical inbox rules. Empty defaults if backend omits any. */
    suspend fun fetchInboxPrefs(): AppResult<InboxPrefs, AppError>

    /** Fetch the six RN-canonical notification preferences. */
    suspend fun fetchNotificationPrefs(): AppResult<NotificationPrefs, AppError>
}

/**
 * RN parity — `screens/settings/Saftey.jsx` (the seven toggles), section `safety`.
 * Field names match the RN payload keys so `update("safety", key, value)` is trivial.
 */
enum class CountryChannel(val wire: String) {
    Direct("dm_countries"), Questions("question_countries")
}

data class CountryRule(val mode: String, val countries: List<String> = emptyList())

data class SafetySettings(
    val country: String? = null,
    val dmCountries: CountryRule = CountryRule("all"),
    val questionCountries: CountryRule = CountryRule("all"),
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

/**
 * RN parity — `screens/settings/Notifications.jsx` (the six checkboxes), section `notifications`.
 */
data class NotificationPrefs(
    val notifyNewQuestion: Boolean = true,
    val notifyNewFollower: Boolean = true,
    val notifyNewReply: Boolean = true,
    val notifyRecommendation: Boolean = true,
    val notifyStoryLike: Boolean = true,
    val notifyStoryViews: Boolean = true,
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

interface BlockingRepository {
    suspend fun fetchBlocked(): AppResult<ImmutableList<User>, AppError>

    /**
     * Block a user account (RN `handleBlock({user})` → `POST /v2/mute` with
     * `{user, dir:'user', action:'mute'}`). Mirrors RN's profile/post "block".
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
