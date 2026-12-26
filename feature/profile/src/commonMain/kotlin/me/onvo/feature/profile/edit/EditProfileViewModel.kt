package me.onvo.feature.profile.edit

import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.planReason
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.state.Debouncer
import me.onvo.core.state.value
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.membership.Membership
import me.onvo.domain.membership.MembershipRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.ProfileHeader
import me.onvo.domain.session.SessionStore
import me.onvo.feature.profile.edit.EditProfileContract.Effect
import me.onvo.feature.profile.edit.EditProfileContract.Games
import me.onvo.feature.profile.edit.EditProfileContract.Intent
import me.onvo.feature.profile.edit.EditProfileContract.Picture
import me.onvo.feature.profile.edit.EditProfileContract.PictureBytes
import me.onvo.feature.profile.edit.EditProfileContract.State
import me.onvo.feature.profile.edit.EditProfileContract.Target
import me.onvo.feature.profile.edit.EditProfileContract.UsernameCheck
import me.onvo.mvi.MviViewModel

/** Loads, uploads and saves the own profile. */
class EditProfileViewModel(
    private val account: AccountRepository,
    private val preferences: PreferencesRepository,
    private val people: PeopleRepository,
    private val games: GamesRepository,
    private val uploads: UploadsRepository,
    membership: MembershipRepository,
    private val session: SessionStore,
) : MviViewModel<State, Intent, Effect>(State()) {
    /** The server allows few of these questions, so only a finished and valid name is asked for. */
    private val typing = Debouncer(viewModelScope, 500.milliseconds)
    private var loading: Job? = null

    init {
        viewModelScope.launch { membership.status.collect { update { copy(isCreator = it.value?.tier == Membership.Creator) } } }
        load()
    }

    override fun onIntent(intent: Intent) {
        when (intent) {
            Intent.Load -> load()
            Intent.LoadGames -> viewModelScope.launch { loadGames() }
            is Intent.Username -> typeUsername(intent.text)
            is Intent.DisplayName -> edit { withDisplayName(intent.text) }
            is Intent.GivenName -> edit { withGivenName(intent.text) }
            is Intent.Bio -> edit { withBio(intent.text) }
            is Intent.Interest -> edit { toggleInterest(intent.topic) }
            is Intent.Skin -> edit { copy(skin = intent.skin) }
            is Intent.Header -> if (intent.header != ProfileHeader.Image || state.value.hasCoverPhoto) edit { copy(header = intent.header) }
            is Intent.Country -> edit { copy(country = intent.code) }
            is Intent.ShowCountry -> edit { copy(showCountry = intent.isOn) }
            is Intent.ShowRoom -> edit { copy(showRoom = intent.isOn) }
            is Intent.SmallPhoto -> edit { copy(smallAvatar = intent.isOn) }
            is Intent.Private -> edit { copy(isPrivate = intent.isOn) }
            is Intent.Badge -> edit { copy(creatorBadge = intent.artwork) }
            is Intent.AddLink -> edit { addLink(intent.type) }
            is Intent.ChangeLink -> edit { changeLink(intent.key, intent.url) }
            is Intent.MoveLink -> edit { moveLink(intent.key, intent.by) }
            is Intent.RemoveLink -> edit { removeLink(intent.key) }
            is Intent.Pin -> pin(intent.gameId)
            is Intent.Use -> use(intent.target, intent.picture)
            Intent.RemovePhoto -> removePhoto()
            Intent.Save -> save()
        }
    }

    private fun edit(change: ProfileDraft.() -> ProfileDraft) = update {
        if (isSaving) this else copy(draft = draft?.change(), saveFailed = false)
    }

    // Loading

    /** Nothing can be saved before this: links and titles that are not known yet would be lost. */
    private fun load() {
        if (loading?.isActive == true || state.value.draft != null) return
        loading =
            viewModelScope.launch {
                update { copy(loadError = null) }
                val (details, _) =
                    coroutineScope {
                        val details = async { account.load(force = true) }
                        val known = async { preferences.loadPreferences() }
                        details.await() to known.await()
                    }
                when (details) {
                    is AppResult.Failure -> update { copy(loadError = details.error) }
                    is AppResult.Success -> {
                        val loaded = ProfileDraft.of(details.value, preferences.preferences.value.shown)
                        update { copy(account = details.value, original = loaded, draft = loaded) }
                        loadGames()
                    }
                }
            }
    }

    private suspend fun loadGames() {
        val name = state.value.account?.username ?: return
        update { copy(games = Games.Loading) }
        val loaded =
            when (val answer = games.games(GameQuery(creator = name)).load(null)) {
                is AppResult.Failure -> Games.Failed
                // A search for a creator also finds games that only mention the name.
                is AppResult.Success ->
                    Games.Loaded(
                        answer.value.items
                            .filter { it.creator.equals(name, ignoreCase = true) }
                            .toImmutableList(),
                    )
            }
        update { copy(games = loaded) }
    }

    // Name

    private fun typeUsername(text: String) {
        if (state.value.isSaving) return
        edit { withUsername(text) }
        typing.cancel()
        val name = state.value.draft?.username ?: return
        val local =
            UsernameCheck.local(
                name,
                state.value.original
                    ?.username
                    .orEmpty(),
            )
        update { copy(username = local ?: UsernameCheck.Checking) }
        if (local != null) return
        typing {
            val found =
                when (val answer = account.checkUsername(name)) {
                    is AppResult.Success -> if (answer.value) UsernameCheck.Free else UsernameCheck.Taken
                    is AppResult.Failure -> if (answer.error.status in REFUSED) UsernameCheck.Invalid else UsernameCheck.Unknown
                }
            update { if (draft?.username == name) copy(username = found) else this }
        }
    }

    // Pictures

    private fun use(
        target: Target,
        picture: ByteArray,
    ) {
        val before = state.value.picture(target)
        if (before.isUploading || state.value.draft == null) return
        setPicture(target) { Picture(PictureBytes(picture), progress = 0f) }
        viewModelScope.launch {
            val kind = if (target == Target.Photo) UploadKind.Avatar else UploadKind.Header
            when (val answer = uploads.upload(picture, kind) { share -> setPicture(target) { copy(progress = progress?.let { share }) } }) {
                is AppResult.Success -> {
                    setPicture(target) { copy(progress = null) }
                    edit {
                        if (target == Target.Photo) {
                            copy(photo = ProfileDraft.Photo.Uploaded(answer.value.id))
                        } else {
                            copy(headerUpload = answer.value.id, header = ProfileHeader.Image)
                        }
                    }
                }
                is AppResult.Failure -> {
                    val reason = answer.error.planReason
                    setPicture(target) { before.copy(failed = reason == null) }
                    reason?.let { send(Effect.LimitReached(it)) }
                }
            }
        }
    }

    private fun setPicture(
        target: Target,
        change: Picture.() -> Picture,
    ) = update { if (target == Target.Photo) copy(photo = photo.change()) else copy(cover = cover.change()) }

    private fun removePhoto() {
        if (state.value.photo.isUploading) return
        setPicture(Target.Photo) { Picture() }
        // Without a stored photo there is nothing to take away on the server.
        val isStored = state.value.account?.avatarUrl != null
        edit { copy(photo = if (isStored) ProfileDraft.Photo.Removed else ProfileDraft.Photo.Kept) }
    }

    private fun pin(gameId: String) {
        val before = (state.value.games as? Games.Loaded)?.all ?: return
        if (before.any { it.id == gameId && it.pinned }) return
        update { copy(games = Games.Loaded(before.map { it.copy(pinned = it.id == gameId) }.toImmutableList())) }
        viewModelScope.launch {
            if (games.setPinned(gameId, true) is AppResult.Failure) {
                update { copy(games = Games.Loaded(before)) }
                send(Effect.PinFailed)
            } else {
                showOwnProfile()
            }
        }
    }

    // Saving

    /** One part after the other. What is saved counts, so a second try sends only the rest. */
    private fun save() {
        val now = state.value
        val draft = now.draft
        val original = now.original
        if (!now.canSave || draft == null || original == null) return
        typing.cancel()
        update { copy(isSaving = true, saveFailed = false) }
        viewModelScope.launch {
            val error = saveParts(draft, original)
            update { copy(isSaving = false, saveFailed = error != null && username != UsernameCheck.Taken) }
            send(if (error == null) Effect.Saved else Effect.SaveFailed)
            // Leaving now must not show the old profile behind the editor, also when only a part was saved.
            if (state.value.original != original) showOwnProfile()
        }
    }

    private suspend fun saveParts(
        draft: ProfileDraft,
        original: ProfileDraft,
    ): AppError? {
        // The name first: it is the only part that somebody else can take away meanwhile.
        if (draft.username != original.username) {
            account.setUsername(draft.username).failure()?.let { error ->
                if (error is AppError.Auth.UsernameAlreadyTaken) update { copy(username = UsernameCheck.Taken) }
                return error
            }
            saved { copy(username = draft.username) }
            update { copy(username = UsernameCheck.None) }
        }
        val changes = draft.update(original)
        if (!changes.isEmpty) {
            account.updateProfile(changes).failure()?.let { return it }
            // Everything of the draft except the parts that have a request of their own.
            saved { draft.copy(username = username, links = links, isPrivate = isPrivate, creatorBadge = creatorBadge) }
        }
        if (draft.changesLinks(original)) {
            account.setLinks(draft.storedLinks).failure()?.let { return it }
            saved { copy(links = draft.links) }
        }
        val isPrivate = draft.isPrivate
        if (isPrivate != null && isPrivate != original.isPrivate) {
            preferences.setPrivate(isPrivate).failure()?.let { return it }
            saved { copy(isPrivate = isPrivate) }
        }
        val badge = draft.creatorBadge
        if (badge != null && badge != original.creatorBadge) {
            preferences.setCreatorBadge(badge).failure()?.let { return it }
            saved { copy(creatorBadge = badge) }
        }
        return null
    }

    private fun saved(change: ProfileDraft.() -> ProfileDraft) = update { copy(original = original?.change()) }

    /** Every page with the own name or face shows the new one. */
    private suspend fun showOwnProfile() {
        val id = state.value.account?.id ?: return
        people.load(id)
        session.refresh()
    }

    private fun AppResult<*, AppError>.failure(): AppError? = (this as? AppResult.Failure)?.error

    private companion object {
        val REFUSED = setOf(400, 422)
    }
}
