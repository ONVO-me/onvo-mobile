package me.onvo.presentation.feature.settings

/**
 * Pure validation and state-tracking rules for Settings screens, fixing iOS parity bugs #11–#13.
 */
object SettingsLogic {
    /** Hard character limit on bio (matches iOS `EditProfileView.bioLimit = 280`). */
    const val BIO_LIMIT: Int = 280

    /** Minimum length for new passwords (matches iOS `ChangePasswordView`). */
    const val MIN_PASSWORD_LENGTH: Int = 8

    /** Debounce delay in milliseconds for username availability checks (matches iOS `EditFieldView`). */
    const val USERNAME_CHECK_DEBOUNCE_MS: Long = 300L

    /** Valid gender wire values supported by `POST settings/gender`. */
    val GENDER_OPTIONS: List<String> = listOf("", "male", "female", "other")

    fun clampBio(text: String): String =
        if (text.length > BIO_LIMIT) text.take(BIO_LIMIT) else text

    enum class PasswordValidationError {
        TooShort,
        Mismatch,
    }

    fun validatePasswordChange(
        newPassword: String,
        confirmPassword: String,
    ): PasswordValidationError? =
        when {
            newPassword.length < MIN_PASSWORD_LENGTH -> PasswordValidationError.TooShort
            newPassword != confirmPassword -> PasswordValidationError.Mismatch
            else -> null
        }

    /**
     * Normalizes a draft blocked word (trim + lowercase) and returns `null` if blank or already
     * present in [existing].
     */
    fun normalizeNewBlockedWord(
        draft: String,
        existing: List<String>,
    ): String? {
        val word = draft.trim().lowercase()
        if (word.isEmpty() || existing.any { it.equals(word, ignoreCase = true) }) return null
        return word
    }
}

/**
 * Tracks the server-persisted gender separately from the current selection.
 *
 * Fixes iOS bug #13: `AccountView` compared `newGender != vm.info?.user.gender`, which stayed stale
 * after saving — so changing `"" → "male" → ""` silently skipped the second save. Updating
 * [persisted] on every successful `POST settings/gender` makes every real change persist.
 */
data class GenderSaveTracker(
    val persisted: String = "",
    val selected: String = "",
    val hydrated: Boolean = false,
) {
    fun hydrate(serverGender: String?): GenderSaveTracker {
        val normalized = serverGender?.trim().orEmpty()
        return if (hydrated) {
            this
        } else {
            copy(persisted = normalized, selected = normalized, hydrated = true)
        }
    }

    fun shouldSave(newGender: String): Boolean = hydrated && newGender != persisted

    fun withSelection(newGender: String): GenderSaveTracker = copy(selected = newGender)

    fun onSaveSucceeded(savedGender: String): GenderSaveTracker =
        copy(persisted = savedGender, selected = savedGender)

    fun onSaveFailed(): GenderSaveTracker = copy(selected = persisted)
}

/**
 * Guards preference toggle lists against firing a POST during initial load/hydration.
 *
 * Fixes iOS bug #11: `PrefToggleList` triggered `.onChange(of: rowsHash)` when `SettingsModel`
 * finished loading after the user had already pushed into `InboxPrefsView` or `NotifPrefsView`,
 * emitting a spurious `POST settings/preferences`.
 */
data class PreferenceHydrationState(
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val failed: Boolean = false,
) {
    /** User toggles are only allowed to trigger persistence once initial hydration has completed. */
    val canPersistUserToggle: Boolean get() = loaded && !loading
}
