package me.onvo.presentation.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.media.UploadPurpose
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.MediaRepository
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.SocialLinkInput
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.repository.UserRepository

data class EditProfileUiState(
    val displayName: String = "",
    val firstName: String = "",
    val bio: String = "",
    val country: String = "",
    val links: List<EditableProfileLink> = emptyList(),
    val existingAvatarUrl: String? = null,
    val avatarChanged: Boolean = false,
    val saving: Boolean = false,
    val loading: Boolean = false,
    val seeded: Boolean = false,
    val prefilled: Boolean = false,
    val baseName: String = "",
    val baseFirst: String = "",
    val baseBio: String = "",
    val baseCountry: String = "",
    val baseLinks: List<EditableProfileLink> = emptyList(),
) {
    val isDirty: Boolean
        get() = avatarChanged ||
            displayName != baseName ||
            firstName != baseFirst ||
            bio != baseBio ||
            country != baseCountry ||
            ProfileLinkUtils.hasChanged(links, baseLinks)
}

sealed interface EditProfileEffect {
    data object Saved : EditProfileEffect

    data class Error(val error: AppError) : EditProfileEffect
}

/**
 * ViewModel for `ProfileEditRoot` (ports iOS `EditProfileView` in `SettingsDetailViews.swift`).
 *
 * - Prefills immediately from in-memory [User] or `statusRepository.status` while `GET settings` loads.
 * - Caps `bio` at 280 characters (`SettingsLogic.BIO_LIMIT`).
 * - Supports all 16 iOS `ProfileLinkType`s and fixes iOS bug #12 (`linkKeys` includes `title`).
 * - Uploads cropped avatars via core-data's pixel-correct `MediaRepository.uploadImage(bytes, UploadPurpose.Avatar)`.
 */
class EditProfileViewModel(
    private val settingsRepository: SettingsRepository,
    private val userRepository: UserRepository,
    private val mediaRepository: MediaRepository,
    private val statusRepository: StatusRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(EditProfileUiState())
    val state: StateFlow<EditProfileUiState> = _state.asStateFlow()

    private val _effect = Channel<EditProfileEffect>(Channel.BUFFERED)
    val effect: Flow<EditProfileEffect> = _effect.receiveAsFlow()

    private var nextRowId: Long = 1L
    private var pendingAvatarBytes: ByteArray? = null

    fun prefillAndLoad(prefill: User? = null) {
        prefillIfNeeded(prefill)
        loadFromServer()
    }

    private fun prefillIfNeeded(prefill: User?) {
        val current = _state.value
        if (current.seeded || current.prefilled) return
        if (prefill != null) {
            val prefillLinks =
                prefill.socialLinks.map { link ->
                    EditableProfileLink(
                        rowId = allocateRowId(),
                        type = ProfileLinkType.fromKind(link.kind),
                        url = link.handle,
                        title = null,
                    )
                }
            applySnapshot(
                displayName = prefill.fullName,
                firstName = prefill.firstName,
                bio = prefill.bio,
                country = "",
                avatarUrl = prefill.avatarUrl,
                links = prefillLinks,
                markPrefilled = true,
                markSeeded = false,
            )
            return
        }
        val statusUser = statusRepository.status.value?.user ?: return
        applySnapshot(
            displayName = statusUser.displayName.orEmpty(),
            firstName = "",
            bio = "",
            country = "",
            avatarUrl = statusUser.avatarUrl,
            links = emptyList(),
            markPrefilled = true,
            markSeeded = false,
        )
    }

    private fun loadFromServer() {
        val current = _state.value
        if (current.seeded || current.loading) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { settingsRepository.fetchSettingsInfo() }
            when (result) {
                is AppResult.Success -> {
                    val info = result.value
                    val live = _state.value
                    if (live.isDirty) {
                        _state.update { it.copy(loading = false, seeded = true) }
                    } else {
                        val serverLinks =
                            info.links.map { link ->
                                EditableProfileLink(
                                    rowId = allocateRowId(),
                                    type = ProfileLinkType.fromWire(link.type),
                                    url = link.url,
                                    title = link.title,
                                )
                            }
                        applySnapshot(
                            displayName = info.user.displayName.orEmpty(),
                            firstName = info.user.givenName.orEmpty(),
                            bio = info.user.bio.orEmpty(),
                            country = info.user.country.orEmpty(),
                            avatarUrl = info.user.avatarUrl,
                            links = serverLinks,
                            markPrefilled = live.prefilled,
                            markSeeded = true,
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update { it.copy(loading = false) }
                }
            }
        }
    }

    fun onDisplayNameChanged(value: String) {
        _state.update { it.copy(displayName = value) }
    }

    fun onFirstNameChanged(value: String) {
        _state.update { it.copy(firstName = value) }
    }

    fun onBioChanged(value: String) {
        _state.update { it.copy(bio = SettingsLogic.clampBio(value)) }
    }

    fun onCountryChanged(value: String) {
        _state.update { it.copy(country = value) }
    }

    fun onAvatarCropped(jpegBytes: ByteArray) {
        pendingAvatarBytes = jpegBytes
        _state.update { it.copy(avatarChanged = true) }
    }

    fun addLink() {
        val row = EditableProfileLink(rowId = allocateRowId(), type = ProfileLinkType.Instagram, url = "")
        _state.update { it.copy(links = it.links + row) }
    }

    fun removeLink(rowId: Long) {
        _state.update { state -> state.copy(links = state.links.filterNot { it.rowId == rowId }) }
    }

    fun updateLinkType(
        rowId: Long,
        type: ProfileLinkType,
    ) {
        _state.update { state ->
            state.copy(links = state.links.map { if (it.rowId == rowId) it.copy(type = type) else it })
        }
    }

    fun updateLinkUrl(
        rowId: Long,
        url: String,
    ) {
        _state.update { state ->
            state.copy(links = state.links.map { if (it.rowId == rowId) it.copy(url = url) else it })
        }
    }

    fun updateLinkTitle(
        rowId: Long,
        title: String,
    ) {
        val normalized = title.takeIf { it.isNotEmpty() }
        _state.update { state ->
            state.copy(links = state.links.map { if (it.rowId == rowId) it.copy(title = normalized) else it })
        }
    }

    fun save() {
        val current = _state.value
        if (current.saving || !current.isDirty) return
        val sanitizedLinks = ProfileLinkUtils.sanitizeForSave(current.links)
        val avatarBytes = pendingAvatarBytes
        _state.update { it.copy(saving = true, links = sanitizedLinks) }
        viewModelScope.launch {
            var avatarUploadId: String? = null
            var uploadedPreviewUrl: String? = null
            if (avatarBytes != null) {
                val uploadResult =
                    withContext(dispatchers.io) {
                        mediaRepository.uploadImage(bytes = avatarBytes, purpose = UploadPurpose.Avatar)
                    }
                when (uploadResult) {
                    is AppResult.Success -> {
                        avatarUploadId = uploadResult.value.mediaUploadId
                        uploadedPreviewUrl = uploadResult.value.mediaUrl
                    }
                    is AppResult.Failure -> {
                        _state.update { it.copy(saving = false) }
                        _effect.send(EditProfileEffect.Error(uploadResult.error))
                        return@launch
                    }
                }
            }

            val linkInputs =
                sanitizedLinks.map { row ->
                    SocialLinkInput(type = row.type.wire, url = row.url, title = row.title)
                }
            val updateResult =
                withContext(dispatchers.io) {
                    userRepository.updateProfile(
                        fullName = current.displayName,
                        nickname = current.firstName,
                        bio = current.bio,
                        socialLinks = linkInputs,
                        avatarUrl = null,
                        country = current.country,
                        avatarUploadId = avatarUploadId,
                    )
                }
            when (updateResult) {
                is AppResult.Success -> {
                    withContext(dispatchers.io) {
                        statusRepository.refresh()
                        userRepository.fetchCurrentUser()
                    }
                    pendingAvatarBytes = null
                    _state.update { state ->
                        state.copy(
                            saving = false,
                            existingAvatarUrl = uploadedPreviewUrl ?: state.existingAvatarUrl,
                            avatarChanged = false,
                            baseName = state.displayName,
                            baseFirst = state.firstName,
                            baseBio = state.bio,
                            baseCountry = state.country,
                            baseLinks = state.links,
                        )
                    }
                    _effect.send(EditProfileEffect.Saved)
                }
                is AppResult.Failure -> {
                    _state.update { it.copy(saving = false) }
                    _effect.send(EditProfileEffect.Error(updateResult.error))
                }
            }
        }
    }

    private fun applySnapshot(
        displayName: String,
        firstName: String,
        bio: String,
        country: String,
        avatarUrl: String?,
        links: List<EditableProfileLink>,
        markPrefilled: Boolean,
        markSeeded: Boolean,
    ) {
        val clampedBio = SettingsLogic.clampBio(bio)
        _state.update {
            it.copy(
                displayName = displayName,
                firstName = firstName,
                bio = clampedBio,
                country = country,
                links = links,
                existingAvatarUrl = avatarUrl,
                avatarChanged = false,
                loading = false,
                prefilled = markPrefilled,
                seeded = markSeeded,
                baseName = displayName,
                baseFirst = firstName,
                baseBio = clampedBio,
                baseCountry = country,
                baseLinks = links,
            )
        }
    }

    private fun allocateRowId(): Long = nextRowId++
}
