package me.onvo.data.account

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import me.onvo.data.api.JsonRow
import me.onvo.data.http.StorageKeys
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.session.SessionScopedCache
import me.onvo.platform.storage.SecureStorage

/** A login as the server hands it out. It never describes itself, because each part opens the account. */
internal class TokenPair(
    val access: String,
    val refresh: String,
    val vuse: String?,
) {
    override fun toString(): String = "TokenPair"
}

internal fun JsonRow.tokens() = TokenPair(
    access = text("access_token") ?: missing("access_token"),
    refresh = text("refresh_token") ?: missing("refresh_token"),
    vuse = text("vuse"),
)

/**
 * The login of this device. Changing it moves [SessionGeneration] on, which is how everybody else
 * learns that the account changed.
 *
 * @param caches everything that remembers something of an account, emptied before anybody can look.
 */
class LoginTokens(
    private val storage: SecureStorage,
    private val caches: () -> List<SessionScopedCache> = { emptyList() },
) {
    /** The login whose predecessor is out of all caches. */
    private val emptiedFor = MutableStateFlow(SessionGeneration.current)

    /** The server can end a login too, and then nobody calls this class. */
    fun watch(scope: CoroutineScope) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            SessionGeneration.state.collect(::empty)
        }
    }

    internal val access: String? get() = read(StorageKeys.ACCESS_TOKEN)
    internal val refresh: String? get() = read(StorageKeys.REFRESH_TOKEN)

    private fun read(key: String): String? = storage.getString(key)?.takeIf { it.isNotEmpty() }

    internal fun install(pair: TokenPair) {
        storage.putString(StorageKeys.ACCESS_TOKEN, pair.access)
        storage.putString(StorageKeys.REFRESH_TOKEN, pair.refresh)
        if (pair.vuse != null) storage.putString(StorageKeys.VUSE, pair.vuse) else storage.remove(StorageKeys.VUSE)
        changed()
    }

    internal fun clear() {
        storage.remove(StorageKeys.ACCESS_TOKEN)
        storage.remove(StorageKeys.REFRESH_TOKEN)
        storage.remove(StorageKeys.VUSE)
        changed()
    }

    private fun changed() {
        SessionGeneration.advance()
        empty(SessionGeneration.current)
    }

    private fun empty(login: Long) {
        if (emptiedFor.getAndUpdate { maxOf(it, login) } < login) caches().forEach { it.clearSession() }
    }
}
