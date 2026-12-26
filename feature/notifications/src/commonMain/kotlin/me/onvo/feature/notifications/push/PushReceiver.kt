package me.onvo.feature.notifications.push

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.domain.live.AccountBadges
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member

/** Turns an arriving push into an alert, or into nothing when it is no news for this person. */
internal class PushReceiver(
    private val session: SessionStore,
    private val badges: AccountBadges,
    private val center: AlertCenter,
    private val lookup: PushLookup,
    private val writer: AlertWriter,
    private val shade: AlertShade,
    /** The first thing in a process that only a push has started. */
    private val awake: () -> Unit = {},
    private val patience: Duration = 5.seconds,
) {
    suspend fun receive(data: Map<String, String>) {
        awake()
        val push = PushMessage.of(data)
        if (!isForThisLogin(push.recipient)) return
        badges.mayHaveChanged()
        if (!center.isNews(push.subject)) return
        val finding = withTimeoutOrNull(patience) { lookup.find(push) } ?: PushFinding.News(PushDetails())
        if (finding !is PushFinding.News) return
        // Asking took a moment. Somebody can have signed out or opened the chat in it.
        if (!isForThisLogin(push.recipient) || !center.isNews(push.subject)) return
        shade.show(writer.write(push, data, finding.details))
    }

    /** The server may still send to an account that left this device while it was offline. */
    private suspend fun isForThisLogin(recipient: String?): Boolean {
        val state = withTimeoutOrNull(patience) { session.state.first { it != SessionState.Launching } } ?: session.state.value
        val own = state.member?.id ?: return false
        return recipient == null || recipient == own
    }
}
