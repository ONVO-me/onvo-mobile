package me.onvo.feature.inbox.list

import me.onvo.domain.chats.InboxEntry
import me.onvo.domain.questions.Question
import me.onvo.navigation.Route

internal val InboxEntry.question: Question?
    get() =
        when (this) {
            is InboxEntry.Received -> question
            is InboxEntry.Answered -> question
            is InboxEntry.Sent -> question
            is InboxEntry.Direct, is InboxEntry.Group -> null
        }

/** Whether [page] is about this row. A link knows the name of a person, a push only the ID. */
internal fun InboxEntry.isOn(page: Route?): Boolean = when (page) {
    is Route.Direct -> this is InboxEntry.Direct && !isShare && (row.peer.username == page.handle || row.peer.id == page.handle)
    is Route.Group -> this is InboxEntry.Group && !isShare && row.groupId == page.id
    is Route.GroupInfo -> this is InboxEntry.Group && !isShare && row.groupId == page.id
    is Route.Question -> question?.id == page.messageId
    else -> false
}

internal val InboxEntry.isMuted: Boolean
    get() =
        when (this) {
            is InboxEntry.Direct -> row.muted
            is InboxEntry.Group -> row.muted
            is InboxEntry.Received, is InboxEntry.Answered, is InboxEntry.Sent -> false
        }

internal val InboxEntry.unread: Int
    get() =
        when (this) {
            is InboxEntry.Direct -> row.unread
            is InboxEntry.Group -> row.unread
            is InboxEntry.Received, is InboxEntry.Answered, is InboxEntry.Sent -> 0
        }

internal val InboxEntry.mentionsViewer: Boolean
    get() = this is InboxEntry.Group && row.mentionId != null && row.unread > 0

/** Stands for one shared game and not for the whole chat. */
internal val InboxEntry.isShare: Boolean
    get() =
        when (this) {
            is InboxEntry.Direct -> isShare
            is InboxEntry.Group -> isShare
            is InboxEntry.Received, is InboxEntry.Answered, is InboxEntry.Sent -> false
        }
