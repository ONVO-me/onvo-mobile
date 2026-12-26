package me.onvo.data.rooms

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import me.onvo.data.api.ApiJson
import me.onvo.data.api.JsonRow
import me.onvo.data.api.jsonBody
import me.onvo.data.settings.KvStore
import me.onvo.domain.session.SessionState

/**
 * A short list that survives a restart and belongs to one account. Somebody else who signs in
 * finds it empty, and signing out removes it.
 */
internal class AccountList<T : Any>(
    private val store: KvStore,
    private val key: String,
    private val write: (T) -> JsonObject,
    private val read: (JsonRow) -> T?,
) {
    private val list = MutableStateFlow<ImmutableList<T>>(persistentListOf())
    val items: StateFlow<ImmutableList<T>> = list.asStateFlow()

    private var account: String? = null

    /** Keeps the list with whoever is signed in. */
    fun follow(
        session: StateFlow<SessionState>,
        scope: CoroutineScope,
        clean: (List<T>) -> List<T>,
    ) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            session.collect { state ->
                when (state) {
                    is SessionState.Member -> restore(state.id, clean)
                    SessionState.SignedOut, SessionState.Guest -> clear()
                    // Nobody knows yet whose list it is.
                    SessionState.Launching -> Unit
                }
            }
        }
    }

    private fun restore(
        owner: String,
        clean: (List<T>) -> List<T>,
    ) {
        if (account == owner) return
        account = owner
        val saved = store.getString(key)?.let(::parse)
        val rows = if (saved?.string("account") == owner) saved.list("items", read) else emptyList()
        list.value = clean(rows).toImmutableList()
        if (saved != null && saved.string("account") != owner) store.remove(key)
    }

    private fun clear() {
        account = null
        list.value = persistentListOf()
        store.remove(key)
    }

    /** Does nothing while nobody is signed in. */
    fun change(edit: (List<T>) -> List<T>) {
        val owner = account ?: return
        val before = list.value
        list.update { edit(it).toImmutableList() }
        val now = list.value
        if (now == before) return
        if (now.isEmpty()) store.remove(key) else store.putString(key, jsonBody("account" to owner, "items" to now.map(write)).toString())
    }

    private fun parse(text: String): JsonRow? = try {
        (ApiJson.parseToJsonElement(text) as? JsonObject)?.let(::JsonRow)
    } catch (_: IllegalArgumentException) {
        null
    }
}
