package me.onvo.feature.notifications.push

import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatPresence
import me.onvo.domain.chats.DirectChat
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.notifications.SystemAlerts

/** Decides which alerts are still news. */
internal class AlertCenter(
    private val shade: AlertShade,
    private val presence: ChatPresence,
    /** A game or a sheet hides the chat, so its messages are news again. */
    private val isCovered: () -> Boolean = { false },
) : SystemAlerts {
    /** Takes the alert of every chat away that somebody opens. */
    suspend fun followOpenChat(): Nothing = presence.current.collect { chat -> if (chat != null) shade.cancel(listOf(AlertTags.of(chat))) }

    override fun questionRead(id: String) = shade.cancel(listOf(AlertTags.question(id)))

    override fun activitySeen() = cancelShown { AlertTags.isActivity(it) }

    /** False when the person already looks at what the push is about. */
    fun isNews(subject: PushSubject): Boolean = subject !is PushSubject.Chat || subject.chat != presence.current.value || isCovered()

    // Read on another device

    fun directAre(rows: List<DirectChat>) = chatsAre(rows.associate { it.chat to Reading(it.unread, it.lastMessage.id) })

    fun groupsAre(rows: List<GroupChat>) = chatsAre(rows.associate { it.chat to Reading(it.unread, it.lastMessage?.id) })

    private class Reading(
        val unread: Int,
        val newest: String?,
    )

    /** A row that is older than the alert knows nothing about it yet. */
    private fun chatsAre(chats: Map<ChatID, Reading>) {
        val shown = shade.shown()
        val read =
            shown.keys.filter { tag ->
                val row = AlertTags.chat(tag)?.let(chats::get) ?: return@filter false
                row.unread == 0 && isAtLeast(row.newest, shown[tag])
            }
        if (read.isNotEmpty()) shade.cancel(read)
    }

    fun countsAre(counts: AccountCounts) {
        if (counts.unreadNotifications == 0) activitySeen()
        if (counts.questions == 0) cancelShown { it.startsWith(AlertTags.QUESTION) }
        if (counts.unreadMessages == 0) cancelShown { AlertTags.chat(it) != null }
    }

    private fun cancelShown(which: (String) -> Boolean) {
        val tags = shade.shown().keys.filter(which)
        if (tags.isNotEmpty()) shade.cancel(tags)
    }
}

/** Message IDs count up. Null is older than everything. */
internal fun isAtLeast(
    id: String?,
    other: String?,
): Boolean {
    val wanted = other?.toLongOrNull() ?: return true
    return (id?.toLongOrNull() ?: return false) >= wanted
}
