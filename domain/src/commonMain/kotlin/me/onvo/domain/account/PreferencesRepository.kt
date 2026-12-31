package me.onvo.domain.account

import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.domain.stories.RingStyle

data class PreferencesState(
    /** With the changes that are still on their way. Null until something is known. */
    val shown: AccountPreferences? = null,
    val isLoading: Boolean = false,
    val error: AppError? = null,
    /** What the server has not confirmed yet. */
    val saving: ImmutableSet<PreferenceField> = persistentSetOf(),
    /** Why the last change of a field was taken back. It goes with the next change of it. */
    val failures: ImmutableMap<PreferenceField, AppError> = persistentMapOf(),
)

/**
 * The preferences of this login, shared by every screen that shows or changes one.
 *
 * A switch shows its new value at once and is sent in turn: requests never overtake each other,
 * and one that waits goes out with the newest value. A failed change falls back to what the server
 * has, and is returned to the caller as well as kept in [PreferencesState.failures].
 */
interface PreferencesRepository {
    val preferences: StateFlow<PreferencesState>

    suspend fun loadPreferences(force: Boolean = false): EmptyResult<AppError>

    suspend fun set(
        key: PreferenceKey,
        value: Boolean,
    ): EmptyResult<AppError>

    suspend fun setDirectAudience(audience: DirectAudience): EmptyResult<AppError>

    /** A rule with an empty list is not sent, see [CountryRule.isValid]. */
    suspend fun setCountries(
        channel: CountryRule.Channel,
        rule: CountryRule,
    ): EmptyResult<AppError>

    /**
     * Making an account public accepts everybody who asked to follow it, so this one shows only
     * after the server took it.
     */
    suspend fun setPrivate(isPrivate: Boolean): EmptyResult<AppError>

    /** Remembers the language and sends it again later when the server cannot be reached. */
    suspend fun setLanguage(language: String)

    /** With ONVO Plus. Null goes back to the standard look. */
    suspend fun setLinkCard(card: LinkCardStyle?): EmptyResult<AppError>

    /** For Creators. */
    suspend fun setCreatorBadge(badge: String): EmptyResult<AppError>

    /** Custom story ring (`PUT /v3/settings/story-ring`). 403 without ONVO Plus. */
    suspend fun setStoryRing(ring: RingStyle): EmptyResult<AppError> = AppResult.Success(Unit)

    // Lists. A row leaves at once and comes back when the server refuses.

    val schedules: StateFlow<LoadState<List<DailySchedule>>>

    suspend fun loadSchedules(): EmptyResult<AppError>

    /** [hours] in UTC, see [ClockTime.utc]. */
    suspend fun addSchedule(
        kind: DailySchedule.Kind,
        hours: ClockHours,
    ): AppResult<DailySchedule, AppError>

    suspend fun removeSchedule(id: String): EmptyResult<AppError>

    val blockedAccounts: StateFlow<LoadState<List<BlockedAccount>>>

    suspend fun loadBlockedAccounts(): EmptyResult<AppError>

    /** [id] is the one of the row, not of the person. */
    suspend fun unblock(id: String): EmptyResult<AppError>

    val blockedWords: StateFlow<LoadState<List<String>>>

    suspend fun loadBlockedWords(): EmptyResult<AppError>

    /** Replaces the list, see [BlockedWords.reading]. The server may clean it. */
    suspend fun setBlockedWords(words: List<String>): EmptyResult<AppError>
}

/** Somebody, or an anonymous sender, who cannot reach this account. */
data class BlockedAccount(
    val id: String,
    /** Null for anonymous senders. */
    val userId: String?,
    val isGuest: Boolean,
    val label: String,
    /** "@username", or "#a1b2c3" for a guest. */
    val handle: String?,
    val avatarUrl: String?,
) {
    /** Deleting an account renames its handle. The label stays. */
    val isDeleted: Boolean get() = !isGuest && (label == "Deleted account" || handle?.startsWith("@deleted_") == true)
}

/** Words that keep a message away. */
object BlockedWords {
    const val LIMIT = 200
    val length = 2..60

    enum class Problem { Short, Duplicate, Limit }

    sealed interface Reading {
        data class Words(
            val all: List<String>,
        ) : Reading

        data class Refused(
            val problem: Problem,
        ) : Reading
    }

    /** What a typed or pasted text adds. A pasted list may repeat words that are there already. */
    fun reading(
        text: String,
        into: List<String>,
    ): Reading {
        val long =
            text
                .split(',', '،', ';', '\n', '\r', '\t')
                .map { it.trim().take(length.last) }
                .filter { it.length >= length.first }
        if (long.isEmpty()) return Reading.Refused(Problem.Short)
        val known = into.mapTo(HashSet()) { it.lowercase() }
        val new = long.filter { known.add(it.lowercase()) }
        return when {
            new.isEmpty() -> Reading.Refused(Problem.Duplicate)
            into.size + new.size > LIMIT -> Reading.Refused(Problem.Limit)
            else -> Reading.Words(into + new)
        }
    }
}
