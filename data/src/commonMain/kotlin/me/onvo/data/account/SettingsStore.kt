package me.onvo.data.account

import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.map
import me.onvo.core.result.mapError
import me.onvo.core.result.onSuccess
import me.onvo.core.state.LoadState
import me.onvo.core.state.begin
import me.onvo.core.state.error
import me.onvo.core.state.finish
import me.onvo.core.state.isLoading
import me.onvo.core.state.value
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.jsonBody
import me.onvo.data.settings.KvStore
import me.onvo.domain.account.AccountClosing
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountLink
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.BlockedAccount
import me.onvo.domain.account.ClockHours
import me.onvo.domain.account.CountryRule
import me.onvo.domain.account.DirectAudience
import me.onvo.domain.account.DailySchedule
import me.onvo.domain.account.LinkCardStyle
import me.onvo.domain.account.NotificationPreference
import me.onvo.domain.account.PreferenceField
import me.onvo.domain.account.PreferenceKey
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.account.PreferencesState
import me.onvo.domain.account.ProfileUpdate
import me.onvo.domain.session.SessionScopedCache
import me.onvo.domain.stories.RingStyle

/**
 * `GET settings` and everything that changes it. One object, because the account and its
 * preferences come in one answer.
 */
class SettingsStore(
    private val api: Api,
    private val values: KvStore,
    private val tokens: LoginTokens,
    scope: CoroutineScope,
    private val now: () -> Instant = { Clock.System.now() },
) : AccountRepository,
    PreferencesRepository,
    SessionScopedCache {
    private data class Memory(
        val info: LoadState<SettingsSnapshot> = LoadState.Idle,
        /** The copy of the last visit, for the moment until the first answer. */
        val remembered: SettingsSnapshot? = null,
        /** Changes that show already, by what they change. */
        val changes: Map<PreferenceField, SettingsChange> = emptyMap(),
        /** Changes that show once the server took them. */
        val waiting: Set<PreferenceField> = emptySet(),
        val failures: Map<PreferenceField, AppError> = emptyMap(),
        /** Why the newest attempt to load failed, also when there is something to show. */
        val problem: AppError? = null,
    ) {
        val shown: SettingsSnapshot? get() = info.value ?: remembered

        fun commit(change: (SettingsSnapshot) -> SettingsSnapshot) = copy(
            info = info.value?.let { LoadState.Loaded(change(it)) } ?: info,
            remembered = remembered?.let(change),
        )
    }

    private val memory = MutableStateFlow(Memory())
    private val startedReads = MutableStateFlow(0L)

    // Only touched in turns.
    private var loadedAt: Instant? = null

    /** When the server itself last said what is saved. A copy from the disk does not count. */
    private var confirmedAt: Instant? = null

    private val hours = ServerList(DailySchedule::id) { api.list("settings/schedules") { it.schedule() } }
    private val blocked = ServerList(BlockedAccount::id) { api.list("settings/blocked") { it.blockedAccount() } }
    private val words = MutableStateFlow<LoadState<List<String>>>(LoadState.Idle)

    private val work =
        LoginWork(scope) {
            memory.value = Memory()
            loadedAt = null
            confirmedAt = null
            hours.clear()
            blocked.clear()
            words.value = LoadState.Idle
        }

    override fun clearSession() = work.end()

    override val account: StateFlow<LoadState<AccountDetails>> =
        memory.view { state ->
            state.shown?.let { LoadState.Loaded(it.account) } ?: when (val info = state.info) {
                is LoadState.Failed -> info
                else -> if (info.isLoading) LoadState.Loading else LoadState.Idle
            }
        }

    override val preferences: StateFlow<PreferencesState> =
        memory.view { state ->
            PreferencesState(
                shown = state.shown?.let { state.changes.values.over(it.preferences) },
                isLoading = state.info.isLoading,
                error = state.problem,
                saving = (state.changes.keys + state.waiting).toImmutableSet(),
                failures = state.failures.toImmutableMap(),
            )
        }

    // Loading

    override suspend fun load(force: Boolean): AppResult<AccountDetails, AppError> {
        val asked = startedReads.value
        return work.turn {
            val known = memory.value.info.value
            // A read that began after this question is as good as a new one.
            val isEnough = known != null && (startedReads.value > asked || !force && loadedAt.isFresh())
            if (known != null && isEnough) {
                AppResult.success(known.account)
            } else {
                read().map { it.account }.also { sendLanguage() }
            }
        }
    }

    override suspend fun loadPreferences(force: Boolean): EmptyResult<AppError> = load(force).done()

    override suspend fun loadPersonalDetails(): AppResult<AccountDetails, AppError> = work.turn {
        api.get("settings", "include_birth_date" to true) { it.settings().account }
    }

    private fun Instant?.isFresh(): Boolean = this != null && now() - this in 0.seconds..FRESH

    private suspend fun read(): AppResult<SettingsSnapshot, AppError> {
        startedReads.update { it + 1 }
        memory.update { it.copy(info = it.info.begin()) }
        if (memory.value.shown == null) {
            val copy = api.cached(request) { it.settings() }
            memory.update { it.copy(remembered = copy) }
        }
        val result = api.load(request) { it.settings() }
        memory.update { it.copy(info = it.info.finish(result), problem = (result as? AppResult.Failure)?.error) }
        if (result is AppResult.Success) loadedAt = now()
        return result
    }

    /** The saved preferences. Fails while they can not be loaded: the server replaces whole groups. */
    private suspend fun saved(): AppResult<AccountPreferences, AppError> {
        val known = memory.value.info.value ?: return read().map { it.preferences }
        return AppResult.success(known.preferences)
    }

    /** Straight from the server, for saving a whole section on top of it. */
    private suspend fun confirmed(): AppResult<AccountPreferences, AppError> {
        val known = memory.value.info.value
        if (known != null && confirmedAt.isFresh()) return AppResult.success(known.preferences)
        return api
            .fresh(request) { it.settings() }
            .onSuccess { info ->
                memory.update { it.copy(info = LoadState.Loaded(info)) }
                loadedAt = now()
                confirmedAt = now()
            }.map { it.preferences }
    }

    // Switches

    override suspend fun set(
        key: PreferenceKey,
        value: Boolean,
    ): EmptyResult<AppError> = change(SettingsChange.Switch(key, value))

    override suspend fun setDirectAudience(audience: DirectAudience) = change(SettingsChange.Audience(audience))

    override suspend fun setCountries(
        channel: CountryRule.Channel,
        rule: CountryRule,
    ): EmptyResult<AppError> = if (rule.isValid) change(SettingsChange.Countries(channel, rule.cleaned)) else AppResult.success(Unit)

    private suspend fun change(change: SettingsChange): EmptyResult<AppError> {
        val field = change.field
        work.check()
        memory.update { it.copy(changes = it.changes + (field to change), failures = it.failures - field) }
        return work.turn {
            // An earlier turn may have taken the newest value along.
            val wanted = memory.value.changes[field] ?: return@turn AppResult.success(Unit)
            val group =
                if (field is NotificationPreference) {
                    memory.value.changes.values
                        .filter { it.field is NotificationPreference }
                } else {
                    listOf(wanted)
                }
            val result = send(group)
            // A newer change of the same switch speaks for itself. Its own turn comes next.
            val settled = group.filter { memory.value.changes[it.field] == it }.map { it.field }
            memory.update { state ->
                state.copy(
                    changes = state.changes.filterNot { (key, value) -> key in settled && value in group },
                    failures = if (result is AppResult.Failure) state.failures + settled.associateWith { result.error } else state.failures,
                )
            }
            if (field in settled) result else AppResult.success(Unit)
        }
    }

    private suspend fun send(changes: List<SettingsChange>): EmptyResult<AppError> {
        val isSection = changes.first().field is NotificationPreference
        val base =
            when (val saved = if (isSection) confirmed() else saved()) {
                is AppResult.Success -> saved.value
                is AppResult.Failure -> return saved
            }
        if (changes.all { it.isIn(base) }) return AppResult.success(Unit)
        return api.post("settings/preferences", preferenceBody(changes, base)).onSuccess {
            commit { info -> info.copy(preferences = changes.over(info.preferences)) }
            if (isSection) confirmedAt = now()
        }
    }

    private fun commit(change: (SettingsSnapshot) -> SettingsSnapshot) = memory.update { it.commit(change) }

    // Preferences that wait for the server

    override suspend fun setPrivate(isPrivate: Boolean): EmptyResult<AppError> = await(PreferenceField.PrivateAccount) {
        when (val saved = saved()) {
            is AppResult.Failure -> saved
            is AppResult.Success ->
                if (saved.value.isPrivate == isPrivate) {
                    AppResult.success(Unit)
                } else {
                    api
                        .post("settings/preferences", preference("privacy_status", if (isPrivate) "private" else "public"))
                        .onSuccess { commit { it.copy(preferences = it.preferences.copy(isPrivate = isPrivate)) } }
                }
        }
    }

    override suspend fun setLinkCard(card: LinkCardStyle?): EmptyResult<AppError> = await(PreferenceField.LinkCard) {
        // The server wants both fields, and null takes one back.
        val body = jsonBody("accent" to (card?.accent ?: JsonNull), "tagline" to (card?.tagline ?: JsonNull))
        api
            .put("settings/og", body) { answer -> SavedCard(answer.row("og")?.linkCard()) }
            .onSuccess { saved -> commit { it.copy(preferences = it.preferences.copy(card = saved.card)) } }
            .done()
    }

    private class SavedCard(
        val card: LinkCardStyle?,
    )

    override suspend fun setCreatorBadge(badge: String): EmptyResult<AppError> = await(PreferenceField.CreatorBadge) {
        api
            .put("settings/creator-badge", jsonBody("badge" to badge))
            .onSuccess { commit { it.copy(preferences = it.preferences.copy(creatorBadge = badge)) } }
    }

    override suspend fun setStoryRing(ring: RingStyle): EmptyResult<AppError> = await(PreferenceField.StoryRing) {
        api
            .put("settings/story-ring", jsonBody("shape" to ring.pattern.wire, "color" to ring.paint.wire))
            .onSuccess {
                commit {
                    it.copy(
                        account = it.account.copy(storyRing = ring.wireText),
                        preferences = it.preferences.copy(ring = ring),
                    )
                }
            }
    }

    private suspend fun await(
        field: PreferenceField,
        send: suspend () -> EmptyResult<AppError>,
    ): EmptyResult<AppError> {
        work.check()
        memory.update { it.copy(waiting = it.waiting + field, failures = it.failures - field) }
        return work.turn {
            send().also { result ->
                memory.update { state ->
                    state.copy(
                        waiting = state.waiting - field,
                        failures = if (result is AppResult.Failure) state.failures + (field to result.error) else state.failures,
                    )
                }
            }
        }
    }

    /** Not worth a message when it fails: it goes again with the next load. */
    override suspend fun setLanguage(language: String) {
        values.putString(UNSENT_LANGUAGE, language)
        work.turn { sendLanguage() }
    }

    private suspend fun sendLanguage(): EmptyResult<AppError> {
        val language = values.getString(UNSENT_LANGUAGE) ?: return AppResult.success(Unit)
        return api.post("settings/preferences", preference("language", language)).onSuccess {
            if (values.getString(UNSENT_LANGUAGE) == language) values.remove(UNSENT_LANGUAGE)
            commit { it.copy(preferences = it.preferences.copy(language = language)) }
        }
    }

    // The account

    override suspend fun checkUsername(username: String): AppResult<Boolean, AppError> =
        api.get("settings/username/check", "username" to username) { it.flag("available") }

    override suspend fun setUsername(username: String): EmptyResult<AppError> =
        save("settings/username", jsonBody("username" to username)) { it.copy(username = username) }
            .mapError { if (it.status == 409) AppError.Auth.UsernameAlreadyTaken(it.cause, it.refusal) else it }

    override suspend fun setEmail(email: String): EmptyResult<AppError> =
        save("settings/email", jsonBody("email" to email)) { it.copy(email = email, emailVerified = false) }
            .mapError { if (it.status == 409) AppError.Auth.EmailAlreadyTaken(it.cause, it.refusal) else it }

    override suspend fun setPhone(phone: String): EmptyResult<AppError> =
        save("settings/phone", jsonBody("phone" to phone)) { it.copy(phone = phone) }

    override suspend fun setGender(gender: String): EmptyResult<AppError> =
        save("settings/gender", jsonBody("gender" to gender)) { it.copy(gender = gender.ifEmpty { null }) }

    override suspend fun setCountry(code: String): EmptyResult<AppError> = updateProfile(ProfileUpdate(country = code))

    override suspend fun updateProfile(changes: ProfileUpdate): EmptyResult<AppError> {
        if (changes.isEmpty) return AppResult.success(Unit)
        val movesPicture = changes.avatarUploadId != null || changes.headerUploadId != null
        return work.turn {
            api.post("settings/profile", changes.body()).onSuccess {
                commit { info -> info.copy(account = info.account.with(changes)) }
                // Only the server knows the addresses of the new pictures.
                if (movesPicture) read()
            }
        }
    }

    override suspend fun setLinks(links: List<AccountLink>): EmptyResult<AppError> = work.turn {
        val body =
            jsonBody(
                "links" to links.take(AccountLink.MAX_COUNT).map { jsonBody("type" to it.type, "url" to it.url, "title" to it.title) },
            )
        // The server skips links that it does not take and still answers with success.
        api.post("settings/links", body).onSuccess { read() }
    }

    private suspend fun save(
        path: String,
        body: JsonElement,
        change: (AccountDetails) -> AccountDetails,
    ): EmptyResult<AppError> = work.turn {
        api.post(path, body).onSuccess { commit { it.copy(account = change(it.account)) } }
    }

    // `settings/password` does the same, but refuses the passwords of the oldest accounts.
    override suspend fun changePassword(
        current: String,
        new: String,
    ): EmptyResult<AppError> = work
        .turn { api.post("auth/password/change", jsonBody("current_password" to current, "new_password" to new)) }
        .mapError { if (it.status == 401 && !isSignedOut(it)) AppError.Auth.InvalidCredentials(it.cause, it.refusal) else it }

    /** A wrong password and a login that is over have the same status. */
    private fun isSignedOut(error: AppError): Boolean = error.refusal == null || error.refusal?.flag("refresh") == true

    override suspend fun close(how: AccountClosing): EmptyResult<AppError> = work
        .turn { api.post("settings/account/delete", jsonBody("action" to how.wire)) }
        .onSuccess {
            if (how == AccountClosing.Delete) {
                values.remove("looksAround")
                values.remove("guestAvatarUrl")
                values.remove("guestSeenWebviews")
            }
            tokens.clear()
        }

    // Lists

    override val schedules: StateFlow<LoadState<List<DailySchedule>>> get() = hours.state

    override suspend fun loadSchedules(): EmptyResult<AppError> = work.run { hours.load() }.done()

    override suspend fun addSchedule(
        kind: DailySchedule.Kind,
        hours: ClockHours,
    ): AppResult<DailySchedule, AppError> = work.run {
        val body = jsonBody("type" to kind.wire, "starts_at" to hours.start.wire, "ends_at" to hours.end.wire)
        api
            .post("settings/schedules", body) { answer -> answer.id("id")?.let { DailySchedule(it, kind, hours.start, hours.end) } }
            // It can be in a list that was read while it was saved.
            .onSuccess { new -> this.hours.edit { rows -> rows.filter { it.id != new.id } + new } }
    }

    override suspend fun removeSchedule(id: String): EmptyResult<AppError> =
        work.run { hours.remove(id) { api.delete("settings/schedules/$id") } }

    override val blockedAccounts: StateFlow<LoadState<List<BlockedAccount>>> get() = blocked.state

    override suspend fun loadBlockedAccounts(): EmptyResult<AppError> = work.run { blocked.load() }.done()

    override suspend fun unblock(id: String): EmptyResult<AppError> = work.run { blocked.remove(id) { api.delete("settings/blocked/$id") } }

    override val blockedWords: StateFlow<LoadState<List<String>>> get() = words

    // In turns: an answer from before a change must not bring the old list back, or the next word
    // would be saved on top of it.
    override suspend fun loadBlockedWords(): EmptyResult<AppError> = work.turn {
        words.update { it.begin() }
        val result = api.get("settings/safety/blocked-words") { it.texts("blocked_words") }
        words.update { it.finish(result) }
        result.done()
    }

    override suspend fun setBlockedWords(words: List<String>): EmptyResult<AppError> = work.turn {
        val old = this.words.value
        this.words.value = LoadState.Loaded(words)
        val result = api.post("settings/safety/blocked-words", jsonBody("words" to words)) { it.texts("blocked_words") }
        this.words.value = if (result is AppResult.Success) LoadState.Loaded(result.value) else old
        result.done()
    }

    private companion object {
        const val UNSENT_LANGUAGE = "settings.unsentLanguage"
        val FRESH = 60.seconds
        val request = ApiRequest.get("settings", cached = true)
    }
}

private fun ProfileUpdate.body() = jsonBody(
    "display_name" to displayName,
    "given_name" to givenName,
    "bio" to bio,
    "avatar_upload_id" to avatarUploadId,
    "clear_avatar" to clearAvatar,
    "preferred_categories" to interests?.take(ProfileUpdate.MAX_INTERESTS),
    "profile_skin" to skin,
    "profile_header" to header,
    "header_upload_id" to headerUploadId,
    "small_avatar" to smallAvatar,
    "show_country" to showCountry,
    "show_gender" to showGender,
    "gender" to gender,
    "birth_date" to birthDate,
    "show_room" to showRoom,
    "country" to country,
    "profile_language" to if (clearProfileLanguage) JsonNull else profileLanguage,
)

private fun AccountDetails.with(changes: ProfileUpdate) = copy(
    displayName = changes.displayName?.ifEmpty { null } ?: displayName.takeIf { changes.displayName == null },
    givenName = changes.givenName?.ifEmpty { null } ?: givenName.takeIf { changes.givenName == null },
    bio = changes.bio?.ifEmpty { null } ?: bio.takeIf { changes.bio == null },
    avatarUrl = avatarUrl.takeIf { changes.clearAvatar != true },
    interests = changes.interests?.toImmutableList() ?: interests,
    skin = changes.skin ?: skin,
    header = changes.header ?: header,
    showCountry = changes.showCountry ?: showCountry,
    showGender = changes.showGender ?: showGender,
    gender = changes.gender ?: gender,
    profileSetupRequired = profileSetupRequired && (changes.gender == null || changes.birthDate == null || changes.country == null),
    showRoom = changes.showRoom ?: showRoom,
    country = changes.country ?: country,
    profileLanguage =
        when {
            changes.clearProfileLanguage -> null
            changes.profileLanguage != null -> changes.profileLanguage
            else -> profileLanguage
        },
)
