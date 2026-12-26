package me.onvo.data.account

import kotlin.time.Instant
import kotlinx.serialization.Serializable
import me.onvo.data.api.ApiJson
import me.onvo.domain.account.PendingRegistration
import me.onvo.platform.storage.SecureStorage

/**
 * Remembers a sign-up that waits for its code, because people leave the app to read the mail and
 * the system may close it meanwhile.
 */
internal class SavedRegistration(
    private val storage: SecureStorage,
    private val now: () -> Instant,
) {
    @Serializable
    private class Saved(
        val token: String,
        val email: String,
        val expiresAt: Long,
    )

    fun save(registration: PendingRegistration) = storage.putString(
        KEY,
        ApiJson.encodeToString(Saved(registration.token, registration.email, registration.expiresAt.toEpochMilliseconds())),
    )

    fun load(): PendingRegistration? {
        val text = storage.getString(KEY) ?: return null
        val saved =
            try {
                ApiJson.decodeFromString<Saved>(text)
            } catch (_: IllegalArgumentException) {
                null
            }
        val registration = saved?.let { PendingRegistration(it.token, it.email, Instant.fromEpochMilliseconds(it.expiresAt)) }
        if (registration != null && registration.expiresAt > now()) return registration
        forget()
        return null
    }

    fun forget() = storage.remove(KEY)

    private companion object {
        const val KEY = "pendingRegistration"
    }
}
