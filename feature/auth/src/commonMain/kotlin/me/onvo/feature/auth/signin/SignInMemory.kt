package me.onvo.feature.auth.signin

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import me.onvo.domain.account.SignInProvider
import me.onvo.domain.people.Author
import me.onvo.platform.storage.SecureStorage

/** Somebody whose login the server ended, so that coming back is one tap. */
@Serializable
data class KnownFace(
    val username: String,
    val name: String,
    val avatarUrl: String? = null,
)

/**
 * What helps somebody to find the way back in on this device: the way they used the last time, and
 * their face after the server ended their login. Whoever signs out on purpose leaves no face.
 */
class SignInMemory(private val storage: SecureStorage) {
    /** [EMAIL] or the name of a provider. It says nothing about the account. */
    var lastWay: String?
        get() = storage.getString(WAY)
        set(value) = if (value == null) storage.remove(WAY) else storage.putString(WAY, value)

    val lastProvider: SignInProvider? get() = lastWay?.let(SignInProvider::of)

    val face: KnownFace?
        get() = storage.getString(FACE)?.let {
            try {
                Json.decodeFromString<KnownFace>(it)
            } catch (_: SerializationException) {
                null
            }
        }

    fun remember(person: Author) {
        if (person.username.isBlank()) return
        val face = KnownFace(person.username, person.name, person.avatarUrl)
        storage.putString(FACE, Json.encodeToString(KnownFace.serializer(), face))
    }

    fun forgetFace() = storage.remove(FACE)

    companion object {
        const val EMAIL = "email"
        private const val WAY = "onvo_last_sign_in"
        private const val FACE = "onvo_known_face"
    }
}
