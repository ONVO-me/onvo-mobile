package me.onvo.feature.chat

import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatMention
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.ChatReaction
import me.onvo.domain.chats.ChatThreadState
import me.onvo.domain.chats.ChatTimeline
import me.onvo.domain.chats.OutboxEntry
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.people.Author
import me.onvo.feature.chat.messages.ChatRows
import me.onvo.testkit.samples.SampleGame
import me.onvo.testkit.samples.SamplePerson
import me.onvo.testkit.samples.Samples

/** Conversations for pictures, in the language of the picture. */
internal class SampleChats(
    private val language: String,
) {
    private val isArabic = language == "ar"
    private val now: Instant = Clock.System.now()

    private fun say(
        en: String,
        ar: String,
    ) = if (isArabic) ar else en

    private fun author(person: SamplePerson) = Author(
        id = person.id,
        username = person.username,
        displayName = person.name(language),
        avatarUrl = person.avatarUrl,
        avatarUrlLarge = person.avatarUrl,
        isVerified = person.isVerified,
    )

    private fun card(
        game: SampleGame,
        kind: GameShareKind,
        room: String? = null,
    ) = GameRef(game.id, kind, version = 3, room = room, title = game.title(language), image = game.coverUrl, creator = "nora")

    private val kaito = author(Samples.person("p-2"))
    private val nora = author(Samples.me)
    private val crew =
        ChatGroup(
            id = "g-1",
            name = say("Friday Rally Crew", "طاقم رالي الجمعة"),
            muted = false,
            ownerId = ME,
            members = listOf("p-1", "p-2", "p-3", "p-4", "p-8").map { author(Samples.person(it)) }.toImmutableList(),
        )

    fun direct(): ChatThreadState {
        val yesterday = now - 26.hours
        val first = text("1", OTHER, yesterday, say("Did you see the new corner in Rally Bay?", "هل رأيت المنعطف الجديد في خليج الرالي؟"))
        val messages =
            listOf(
                first,
                text("2", OTHER, yesterday + 1.minutes, say("I crashed there four times in a row", "اصطدمت هناك أربع مرات متتالية")),
                text("3", ME, yesterday + 9.minutes, say("That one is on purpose", "هذا مقصود")).copy(
                    reactions = persistentListOf(ChatReaction("😂", 1, mine = false)),
                ),
                text(
                    "4",
                    ME,
                    now - 50.minutes,
                    say(
                        "Brake before the bridge, then let it slide. You gain almost a second.",
                        "اضغط الفرامل قبل الجسر ثم اتركها تنزلق. ستكسب ثانية تقريبا.",
                    ),
                ).copy(
                    reply = first.quote(kaito),
                    editedAt = now - 40.minutes,
                ),
                ChatMessage(
                    id = "5",
                    senderId = OTHER,
                    createdAt = now - 30.minutes,
                    game = card(Samples.game("g-1"), GameShareKind.Invite),
                    isSeen = true,
                ),
                text("6", OTHER, now - 29.minutes, say("Tonight at nine?", "الليلة في التاسعة؟")),
                text("7", ME, now - 3.minutes, "🔥🔥"),
                text("8", ME, now - 2.minutes, say("I’ll open the room", "سأفتح الغرفة")).copy(readAt = now),
            )
        return state(ChatID.Direct(OTHER), messages).copy(person = kaito)
    }

    fun group(): ChatThreadState {
        val tag = ChatMention(ME, "nora")
        val messages =
            listOf(
                text("1", "p-3", now - 80.minutes, say("Who’s in for tonight?", "من معنا الليلة؟")),
                text("2", "p-4", now - 78.minutes, say("Me! Coffee first though", "أنا! لكن القهوة أولا")),
                text("3", "p-4", now - 77.minutes, say("Give me ten minutes", "أعطوني عشر دقائق")).copy(
                    reactions = persistentListOf(ChatReaction("👍", 3, mine = true), ChatReaction("❤️", 1, mine = false)),
                ),
                text("4", ME, now - 60.minutes, say("Room is open", "الغرفة مفتوحة")).copy(
                    game = card(Samples.game("g-5"), GameShareKind.Room, room = "r-1"),
                ),
                text("5", "p-8", now - 5.minutes, say("@nora can you turn voice on?", "@nora هل يمكنك تشغيل الصوت؟")).copy(
                    mentions = persistentListOf(tag),
                    isSeen = false,
                ),
                text("6", "p-3", now - 4.minutes, say("Joining now", "أنا قادم")).copy(isSeen = false),
            )
        return state(ChatID.Group("g-1"), messages).copy(group = crew, unread = "6")
    }

    /** Everything that can go wrong with an own message. */
    fun troubled(): ChatThreadState {
        val chat = ChatID.Direct(OTHER)
        val messages =
            listOf(
                text("1", OTHER, now - 40.minutes, say("Send me the clip", "أرسل لي المقطع")),
                ChatMessage(id = "2", senderId = OTHER, createdAt = now - 39.minutes, removed = true, isSeen = true),
                ChatMessage(id = "3", senderId = OTHER, createdAt = now - 38.minutes, hasOtherAttachment = true, isSeen = true),
                text("4", OTHER, now - 37.minutes, say("Loved this!", "أحببت هذا!")).copy(isStoryReply = true, storyLabel = "photo"),
            )
        val entries =
            listOf(
                entry(chat, "a", say("Two seconds", "ثانيتان"), OutboxMessage.State.Failed(OutboxMessage.Failure.Other)),
                entry(chat, "b", say("It is a long one, I will cut it down first", "إنه طويل، سأقصه أولا"), OutboxMessage.State.Waiting),
                entry(chat, "c", say("Almost there", "أوشكت"), OutboxMessage.State.Sending),
            )
        return state(chat, messages, entries).copy(person = kaito)
    }

    fun long(count: Int): ChatThreadState {
        val lines = (1..count).map { text("$it", if (it % 3 == 0) ME else OTHER, now - (count - it).minutes, "Message number $it") }
        return state(ChatID.Direct(OTHER), lines).copy(person = kaito)
    }

    fun empty() = state(ChatID.Direct(OTHER), emptyList()).copy(person = kaito)

    fun emptyGroup() = state(ChatID.Group("g-1"), emptyList()).copy(group = crew)

    private fun text(
        id: String,
        from: String,
        at: Instant,
        body: String,
    ) = ChatMessage(id = id, senderId = from, createdAt = at, body = body, isSeen = true)

    private fun entry(
        chat: ChatID,
        id: String,
        body: String,
        state: OutboxMessage.State,
    ) = OutboxEntry(OutboxMessage.to(chat, body, id = id, createdAt = now - 1.minutes).copy(state = state))

    private fun state(
        chat: ChatID,
        messages: List<ChatMessage>,
        entries: List<OutboxEntry> = emptyList(),
    ) = ChatThreadState(
        chat = chat,
        viewer = nora.id,
        phase = ChatThreadState.Phase.Ready,
        isKnown = true,
        lines = ChatTimeline.lines(messages, chat, nora.id, entries, now = now).toImmutableList(),
    )
}

internal fun ChatThreadState.shown(unread: String? = null) = ChatState(
    stage = if (lines.isEmpty()) ChatState.Stage.Empty else ChatState.Stage.Ready,
    thread = this,
    rows = ChatRows("https://onvo.test").of(this, unread),
    unread = unread,
)
