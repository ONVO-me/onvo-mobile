package me.onvo.data.stories

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.data.settings.KvStore
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.member
import me.onvo.domain.stories.StoryMutes

/** Kept on this device, for each account by itself: the server has no such list. */
class StoryMutesImpl(
    private val session: StateFlow<SessionState>,
    private val store: KvStore,
    scope: CoroutineScope,
) : StoryMutes {
    private val me: String? get() = session.value.member?.id
    override val people = MutableStateFlow(read(me))

    init {
        scope.launch {
            session.map { it.member?.id }.distinctUntilChanged().collect { people.value = read(it) }
        }
    }

    override fun set(
        userId: String,
        isMuted: Boolean,
    ) {
        val me = me ?: return
        val others = read(me) - userId
        val next = (if (isMuted) others + userId else others).toList().takeLast(MOST)
        if (next.isEmpty()) store.remove(key(me)) else store.putString(key(me), next.joinToString(","))
        people.value = next.toSet()
    }

    private fun read(me: String?): Set<String> {
        val saved = me?.let { store.getString(key(it)) } ?: return emptySet()
        return saved.split(',').filter { it.isNotEmpty() }.toSet()
    }

    private fun key(me: String) = "stories.muted.$me"

    private companion object {
        const val MOST = 500
    }
}
