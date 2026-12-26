package me.onvo.feature.inbox

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.chats.ChatDraft
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatOutbox
import me.onvo.domain.chats.ChatThread
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.DirectChat
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.chats.GroupLeaving
import me.onvo.domain.chats.GroupsRepository
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.chats.OutboxState
import me.onvo.domain.live.AccountBadges
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowFailure
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.Profile
import me.onvo.domain.people.ProfileLink
import me.onvo.domain.people.ProfileUpdate
import me.onvo.domain.people.Relationships
import me.onvo.domain.posts.PostAttachment
import me.onvo.domain.questions.AnswerDrafts
import me.onvo.domain.questions.AnswerOutcome
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.QuestionDraft
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.questions.SenderLocation
import me.onvo.domain.session.LoginEnding
import me.onvo.domain.session.MemberPermissions
import me.onvo.domain.session.ServerNotice
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore

typealias Answer = EmptyResult<AppError>

val done: Answer = AppResult.success(Unit)
val offline: Answer = AppResult.failure(AppError.Network.NoConnection())

/** Rows a server would have, in pages. [error] fails every request. */
class FakePages<T>(
    var rows: List<T> = emptyList(),
    private val size: Int = 30,
) : PageSource<T> {
    var error: AppError? = null
    var requests = 0

    override suspend fun load(cursor: String?): AppResult<Page<T>, AppError> {
        requests += 1
        error?.let { return AppResult.failure(it) }
        val start = cursor?.toInt() ?: 0
        val end = start + size
        return AppResult.success(Page(rows.drop(start).take(size), if (end < rows.size) "$end" else null))
    }
}

class FakeChats(
    scope: CoroutineScope,
) : ChatsRepository {
    val directPages = FakePages<DirectChat>()
    val groupPages = FakePages<GroupChat>()
    val directGamePages = FakePages<DirectChat>()
    val groupGamePages = FakePages<GroupChat>()

    override val direct = PagedList(scope, directPages) { it.id }
    override val groups = PagedList(scope, groupPages) { it.id }
    override val directGames = PagedList(scope, directGamePages) { it.id }
    override val groupGames = PagedList(scope, groupGamePages) { it.id }
    override val outbox = FakeOutbox()

    var answer: Answer = done
    val opened = mutableListOf<Pair<ChatID, String>>()
    val muted = mutableMapOf<ChatID, Boolean>()
    val read = mutableListOf<ChatID>()

    override fun open(
        chat: ChatID,
        scope: CoroutineScope,
        person: Author?,
    ): ChatThread = error("Not needed here")

    override fun openAt(
        chat: ChatID,
        messageId: String,
    ) {
        opened += chat to messageId
    }

    override suspend fun setMuted(
        chat: ChatID,
        muted: Boolean,
    ) = answer.also { if (it == done) this.muted[chat] = muted }

    override suspend fun markRead(chat: ChatID) = answer.also { read += chat }

    override suspend fun directShare(messageId: String): AppResult<DirectChat?, AppError> = AppResult.success(null)

    override suspend fun groupShare(messageId: String): AppResult<GroupChat?, AppError> = AppResult.success(null)

    override fun recentPeople(): List<Author> = direct.items.map { it.peer }
}

class FakeOutbox : ChatOutbox {
    override val state = MutableStateFlow(OutboxState())

    override suspend fun ready() = Unit

    override fun enqueue(
        message: OutboxMessage,
        after: Instant?,
    ) = Unit

    override fun retry(id: String) = Unit

    override fun discard(id: String) = Unit

    override fun setDraft(
        chat: ChatID,
        draft: ChatDraft,
    ) = state.update { it.copy(drafts = it.drafts.put(chat, draft)) }

    override suspend fun deliver(
        message: OutboxMessage,
        storyId: String?,
    ) = done

    override fun clear(chat: ChatID) = state.update { it.copy(drafts = it.drafts.remove(chat)) }

    override fun resume() = Unit

    override suspend fun idle() = Unit
}

class FakeGroups : GroupsRepository {
    val known = MutableStateFlow<Map<String, ChatGroup>>(emptyMap())
    var problem: AppError? = null
    var createAnswer: AppResult<String, AppError> = AppResult.success("7")
    val calls = mutableListOf<String>()

    private fun answer(): Answer = problem?.let { AppResult.failure(it) } ?: done

    override fun peek(groupId: String) = known.value[groupId]

    override fun observe(groupId: String): Flow<ChatGroup?> = known.map { it[groupId] }

    override suspend fun load(groupId: String): AppResult<ChatGroup, AppError> {
        problem?.let { return AppResult.failure(it) }
        return known.value[groupId]?.let { AppResult.success(it) } ?: AppResult.failure(AppError.Network.ClientError(404))
    }

    override suspend fun create(
        name: String,
        members: List<String>,
    ) = createAnswer.also { calls += "create $name $members" }

    override suspend fun add(
        groupId: String,
        members: List<String>,
    ) = answer().also { calls += "add $members" }

    override suspend fun remove(
        groupId: String,
        userId: String,
    ) = answer().also {
        calls += "remove $userId"
        if (it == done) {
            known.update { all ->
                all + (
                    groupId to
                        all.getValue(groupId).let { group ->
                            group.copy(members = group.members.filterNot { member -> member.id == userId }.toImmutableList())
                        }
                )
            }
        }
    }

    override suspend fun leaving(groupId: String): AppResult<GroupLeaving, AppError> =
        problem?.let { AppResult.failure(it) } ?: AppResult.success(GroupLeaving.Owner)

    override suspend fun leave(groupId: String) = answer().also { calls += "leave" }
}

class FakeQuestions(
    scope: CoroutineScope,
) : QuestionsRepository {
    val receivedPages = FakePages<Question>()
    val archivedPages = FakePages<Question>()
    val sentPages = FakePages<Question>()

    override val received = PagedList(scope, receivedPages) { it.id }
    override val archived = PagedList(scope, archivedPages) { it.id }
    override val sent = PagedList(scope, sentPages) { it.id }
    override val drafts =
        object : AnswerDrafts {
            override suspend fun text(questionId: String): String? = null

            override suspend fun save(
                questionId: String,
                text: String,
            ) = Unit
        }

    var answer: Answer = done
    val calls = mutableListOf<String>()

    override fun peek(id: String): Question? = received.items.firstOrNull { it.id == id }

    override fun observe(id: String): Flow<Question?> = received.state.map { peek(id) }

    override suspend fun load(id: String): AppResult<Question?, AppError> = AppResult.success(peek(id))

    override suspend fun markSeen(id: String) = answer

    override suspend fun setArchived(
        id: String,
        archived: Boolean,
    ): Answer {
        calls += "archive $id $archived"
        return received.remove(id) { answer }
    }

    override suspend fun delete(id: String): Answer {
        calls += "delete $id"
        return received.remove(id) { answer }
    }

    override suspend fun unsend(id: String): Answer {
        calls += "unsend $id"
        return sent.remove(id) { answer }
    }

    override suspend fun setSenderBlocked(
        id: String,
        blocked: Boolean,
    ) = answer.also { calls += "block $id $blocked" }

    override suspend fun senderLocation(id: String): AppResult<SenderLocation, AppError> = error("Not needed here")

    override suspend fun ask(draft: QuestionDraft) = answer

    override suspend fun answer(
        id: String,
        text: String,
        attachment: PostAttachment?,
    ): AnswerOutcome = AnswerOutcome.Gone
}

class FakeFollows : FollowsRepository {
    override val relationships = MutableStateFlow(Relationships(blocks = persistentMapOf()))
    override val failures = MutableSharedFlow<FollowFailure>()
    var answer: Answer = done

    override suspend fun setFollowing(
        person: Author,
        follow: Boolean,
    ): AppResult<FollowState, AppError> = AppResult.success(FollowState.Following)

    override fun toggle(person: Author) = Unit

    override suspend fun setBlocked(
        userId: String,
        block: Boolean,
    ) = answer.also {
        if (it == done) relationships.update { old -> old.copy(blocks = old.blocks.put(userId, block)) }
    }

    override suspend fun loadBlocked() = Unit

    override fun requests(): PageSource<Author> = PageSource.fixed(emptyList())

    override suspend fun accept(userId: String): AppResult<Boolean, AppError> = AppResult.success(true)

    override suspend fun decline(userId: String) = answer

    override suspend fun removeFollower(userId: String) = answer
}

class FakePeople : PeopleRepository {
    var found: List<Author> = emptyList()
    var suggestions: AppResult<ImmutableList<Author>, AppError> = AppResult.success(emptyList<Author>().toImmutableList())
    val searches = mutableListOf<String>()

    override fun peek(user: String): Profile? = null

    override fun observe(user: String): Flow<Profile?> = MutableStateFlow(null)

    override suspend fun load(user: String): AppResult<Profile, AppError> = error("Not needed here")

    override fun followers(userId: String): PageSource<Author> = PageSource.fixed(emptyList())

    override fun following(userId: String): PageSource<Author> = PageSource.fixed(emptyList())

    override suspend fun suggested(
        limit: Int,
        similarTo: String?,
    ) = suggestions

    override suspend fun search(
        query: String,
        limit: Int,
    ): AppResult<ImmutableList<Author>, AppError> {
        searches += query
        return AppResult.success(found.toImmutableList())
    }

    override suspend fun update(
        me: String,
        update: ProfileUpdate,
    ): AppResult<Profile, AppError> = error("Not needed here")

    override suspend fun setLinks(
        me: String,
        links: List<ProfileLink>,
    ): AppResult<Profile, AppError> = error("Not needed here")

    override suspend fun setAvatar(
        me: String,
        picture: ByteArray,
        onProgress: (Float) -> Unit,
    ): AppResult<Profile, AppError> = error("Not needed here")

    override suspend fun removeAvatar(me: String): AppResult<Profile, AppError> = error("Not needed here")

    override suspend fun setCover(
        me: String,
        picture: ByteArray,
        onProgress: (Float) -> Unit,
    ): AppResult<Profile, AppError> = error("Not needed here")
}

class FakeSession(
    isPlus: Boolean = false,
) : SessionStore {
    override val state = MutableStateFlow<SessionState>(SessionState.Member(person(ME), MemberPermissions(isPlus = isPlus)))
    override val ended: StateFlow<LoginEnding?> = MutableStateFlow(null)
    override val isRegionBlocked = MutableStateFlow(false)
    override val notice: StateFlow<ServerNotice?> = MutableStateFlow(null)
    override val guestAvatarUrl: StateFlow<String?> = MutableStateFlow(null)

    override fun lookAround() = Unit

    override fun acknowledgeEnding() = Unit

    override fun dismissNotice(id: String) = Unit

    override suspend fun refresh() = done

    override suspend fun checkRegion() = done
}

class FakeLive : LiveUpdates {
    val news = MutableSharedFlow<AccountTopics>(extraBufferCapacity = 8)
    override val isConnected = MutableStateFlow(true)
    override val counts = MutableStateFlow<AccountCounts?>(null)

    override fun changes(of: AccountTopics): Flow<AccountTopics> = news.map { it and of }.filter { !it.isEmpty }

    override fun start() = Unit

    override fun stop() = Unit

    override fun retryNow() = Unit
}

class FakeBadges : AccountBadges {
    override val counts = MutableStateFlow(AccountCounts())

    override fun notificationsSeen() = Unit

    override fun followRequestsAre(count: Int) = Unit

    override fun mayHaveChanged() = Unit
}
