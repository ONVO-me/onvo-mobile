package me.onvo.feature.inbox.list

import kotlin.time.Clock
import kotlin.time.Instant
import me.onvo.core.format.OnvoFormat
import me.onvo.core.text.Strings
import me.onvo.domain.chats.InboxEntry
import me.onvo.domain.chats.InboxPreview
import me.onvo.domain.chats.OutboxState
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.people.Author
import me.onvo.domain.posts.PostMedia

/** What only this device knows about a chat. It matters more than the last message. */
sealed interface Unsent {
    data object Failed : Unsent

    data class Draft(
        val text: String,
    ) : Unsent
}

/** A row with everything it needs to draw itself. */
data class InboxRowState(
    val entry: InboxEntry,
    /** The account ID of the viewer. */
    val me: String? = null,
    val unsent: Unsent? = null,
) {
    val isShare: Boolean get() = entry.isShare

    /** A muted chat stays quiet, whatever arrives in it. */
    val isUnread: Boolean get() = entry.isUnread && !entry.isMuted

    /** Whether the other person read the last message. Null when it is not the viewer's. */
    val wasRead: Boolean?
        get() {
            val chat = (entry as? InboxEntry.Direct)?.row ?: return null
            val message = chat.lastMessage
            return if (unsent != null || message.removed || message.senderId == chat.peer.id) null else message.isSeen
        }

    companion object {
        fun of(
            entry: InboxEntry,
            outbox: OutboxState,
            me: String?,
        ): InboxRowState {
            val chat = entry.chat
            val unsent =
                when {
                    chat == null || entry.isShare -> null
                    outbox.hasFailure(chat) -> Unsent.Failed
                    else ->
                        outbox.drafts[chat]?.let {
                            Unsent.Draft(
                                it.text
                                    .lineSequence()
                                    .joinToString(" ")
                                    .trim(),
                            )
                        }
                }
            return InboxRowState(entry, me, unsent)
        }
    }
}

/** What a row says, on screen and aloud. */
data class InboxRowWords(
    val title: String,
    /** Whose seals stand behind the title. */
    val person: Author?,
    val time: String,
    /** "Draft", drawn in the accent color in front of [preview]. */
    val lead: String?,
    val preview: String,
    val spoken: String,
) {
    companion object {
        fun of(
            row: InboxRowState,
            language: String,
            now: Instant = Clock.System.now(),
        ): InboxRowWords {
            val entry = row.entry
            val person = person(entry)
            val title =
                person?.name ?: when (entry) {
                    is InboxEntry.Group -> entry.row.name
                    is InboxEntry.Received ->
                        Strings.text("inbox.row.anonymous", language) +
                            entry.question.inboxLabel?.let { " " + OnvoFormat.leftToRight(it) }.orEmpty()
                    is InboxEntry.Answered ->
                        Strings.text("inbox.row.anonymous", language) +
                            entry.question.inboxLabel?.let { " " + OnvoFormat.leftToRight(it) }.orEmpty()
                    else -> Strings.text("inbox.someone", language)
                }
            val lead = if (row.unsent is Unsent.Draft) Strings.text("inbox.row.draftLabel", language) else null
            val preview =
                when (val unsent = row.unsent) {
                    Unsent.Failed -> Strings.text("inbox.message.notSent", language)
                    is Unsent.Draft -> unsent.text.ifEmpty { Strings.text("dm.attachment", language) }
                    null -> text(entry, row.me, language)
                }
            val hasDate = entry.date != Instant.DISTANT_PAST
            val spoken =
                buildList {
                    add(title)
                    add(listOfNotNull(lead, preview).joinToString(": "))
                    if (row.wasRead == true) add(Strings.text("inbox.message.read", language))
                    if (hasDate) add(OnvoFormat.spoken(entry.date, now, language))
                    when {
                        entry.isMuted -> add(Strings.text("inbox.row.muted", language))
                        entry.unread > 0 -> add(Strings.plural("inbox.row.unreadCount", entry.unread, language))
                        row.isUnread -> add(Strings.text("inbox.row.unread", language))
                    }
                    if (!entry.isMuted && entry.mentionsViewer) add(Strings.text("inbox.row.mentioned", language))
                }
            return InboxRowWords(
                title = title,
                person = person,
                time = if (hasDate) OnvoFormat.relative(entry.date, now, language) else "",
                lead = lead,
                preview = preview,
                spoken = spoken.joinToString(", "),
            )
        }

        private fun person(entry: InboxEntry): Author? = when (entry) {
            is InboxEntry.Direct -> entry.row.peer
            is InboxEntry.Group -> null
            is InboxEntry.Received -> entry.question.author.takeUnless { entry.question.isAnonymous }
            is InboxEntry.Answered -> entry.question.author.takeUnless { entry.question.isAnonymous }
            is InboxEntry.Sent -> entry.question.author
        }

        fun text(
            entry: InboxEntry,
            me: String?,
            language: String,
        ): String {
            val preview = InboxPreview.of(entry, me)

            fun word(key: String) = Strings.text(key, language)

            fun titled(
                kind: String,
                title: String?,
            ) = listOfNotNull(kind, title?.let(::isolated)).joinToString(" · ")
            val text =
                when (val line = preview.line) {
                    is InboxPreview.Line.Text -> line.text
                    is InboxPreview.Line.Game -> titled(word(line.kind.label), line.title)
                    InboxPreview.Line.Photo -> word("inbox.message.photo")
                    InboxPreview.Line.Attachment -> attachment(entry, ::word, ::titled)
                    InboxPreview.Line.Removed -> return word("inbox.row.deleted")
                    InboxPreview.Line.Hidden -> return word("inbox.row.hidden")
                    is InboxPreview.Line.Members -> return Strings.plural("inbox.group.memberCount", line.count, language)
                }
            return when (val voice = preview.voice) {
                InboxPreview.Voice.None -> text
                InboxPreview.Voice.Own -> Strings.text("inbox.row.you", language, mapOf("text" to text))
                is InboxPreview.Voice.Named -> isolated(voice.name) + " · " + text
            }
        }

        /** A Latin name in an Arabic line must not turn the words around it. */
        private fun isolated(text: String) = "\u2068$text\u2069"

        private val GameShareKind.label
            get() =
                when (this) {
                    GameShareKind.Game -> "invite.as.game"
                    GameShareKind.Invite -> "invite.as.play"
                    GameShareKind.Room -> "invite.as.room"
                }

        /** What came without words. */
        private fun attachment(
            entry: InboxEntry,
            word: (String) -> String,
            titled: (String, String?) -> String,
        ): String {
            val message =
                when (entry) {
                    is InboxEntry.Direct -> entry.row.lastMessage
                    is InboxEntry.Group -> entry.row.lastMessage
                    is InboxEntry.Received, is InboxEntry.Answered, is InboxEntry.Sent -> null
                }
            if (message?.isStoryReply == true) return word("inbox.message.story")
            return when (val media = entry.question?.media) {
                is PostMedia.Game -> titled(word(media.ref.kind.label), media.ref.title)
                is PostMedia.Image -> word("inbox.message.photo")
                is PostMedia.Drawing -> word("inbox.media.drawing")
                is PostMedia.Video -> word("inbox.media.video")
                is PostMedia.Movie -> titled(word("inbox.media.movie"), media.title)
                is PostMedia.Song -> titled(word("inbox.media.song"), media.title)
                is PostMedia.Unknown, null -> word("dm.attachment")
            }
        }
    }
}
