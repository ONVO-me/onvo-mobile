package me.onvo.data.chats

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.io.files.Path
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.data.api.Api
import me.onvo.data.session.AccountFile
import me.onvo.data.session.PerLogin
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatOutbox
import me.onvo.domain.chats.ChatThread
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.DirectChat
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.session.SessionStore

/**
 * @param token the account that is signed in now, see `accountOf`.
 * @param folder for drafts and messages on their way. Private to the app and outside of backups.
 * @param scope lives as long as the app, on the main thread.
 */
class ChatsRepositoryImpl(
    api: Api,
    session: SessionStore,
    token: () -> String?,
    private val live: LiveUpdates,
    private val people: PeopleRepository,
    private val follows: FollowsRepository,
    folder: Path?,
    io: CoroutineDispatcher,
    scope: CoroutineScope,
    private val now: () -> Instant = Clock.System::now,
) : ChatsRepository {
    private val chats = ChatsApi(api)
    private val file = AccountFile(folder, io)
    private val logins = PerLogin(session, token, scope) { ChatLogin(it, chats, live, file, now) }
    internal val login: ChatLogin get() = logins.current

    override val direct: PagedList<DirectChat> get() = login.direct
    override val groups: PagedList<GroupChat> get() = login.groups
    override val directGames: PagedList<DirectChat> get() = login.directGames
    override val groupGames: PagedList<GroupChat> get() = login.groupGames
    override val outbox: ChatOutbox get() = login.outbox

    override fun open(
        chat: ChatID,
        scope: CoroutineScope,
        person: Author?,
    ): ChatThread = ChatThreadImpl(chat, login, scope, person ?: known(chat), people, follows, now)

    /** The face of the list, for the first frame. */
    private fun known(chat: ChatID): Author? =
        direct.items.firstOrNull { it.chat == chat }?.peer ?: (chat as? ChatID.Direct)?.let { people.peek(it.userId)?.author }

    override fun openAt(
        chat: ChatID,
        messageId: String,
    ) {
        login.places[chat] = messageId
    }

    override suspend fun setMuted(
        chat: ChatID,
        muted: Boolean,
    ): EmptyResult<AppError> = login.setMuted(chat, muted)

    override suspend fun markRead(chat: ChatID): EmptyResult<AppError> = login.markRead(chat)

    override suspend fun directShare(messageId: String): AppResult<DirectChat?, AppError> = chats.directShare(messageId)

    override suspend fun groupShare(messageId: String): AppResult<GroupChat?, AppError> = chats.groupShare(messageId)

    override fun recentPeople(): List<Author> = direct.items
        .map { it.peer }
        .filterNot { it.isGuest }
        .distinctBy { it.id }
}
