package me.onvo.data.chats

import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.data.session.AccountFile
import me.onvo.data.session.LoginScope
import me.onvo.domain.chats.ChatBackground
import me.onvo.domain.chats.ChatDress
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatPhotoUpload
import me.onvo.domain.chats.ChatSkinList
import me.onvo.domain.chats.RequestCount
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.media.UploadsRepository

/** Everything about chats that belongs to one login. Lists and open chats tell each other through it. */
internal class ChatLogin(
    val login: LoginScope,
    val api: ChatsApi,
    val live: LiveUpdates,
    file: AccountFile,
    now: () -> Instant = Clock.System::now,
    val pictures: ChatPictures? = null,
    uploads: UploadsRepository? = null,
) {
    val direct = PagedList(login.scope, api.direct()) { it.id }
    val requests = PagedList(login.scope, api.requests()) { it.id }
    val groups = PagedList(login.scope, api.groups()) { it.id }
    val directGames = PagedList(login.scope, api.direct(onlyGames = true)) { it.id }
    val groupGames = PagedList(login.scope, api.groups(onlyGames = true)) { it.id }
    val outbox = ChatOutboxImpl(login, api, file, now, pictures, uploads)

    private val clock = now

    private val _requestCount = MutableStateFlow(RequestCount())
    val requestCount: StateFlow<RequestCount> = _requestCount.asStateFlow()

    private val _themes = MutableStateFlow(ChatSkinList())
    val themes: StateFlow<ChatSkinList> = _themes.asStateFlow()
    private var themesLoadedAt: Instant? = null
    private var missingThemeAskedAt: Instant? = null

    /** Groups as any open screen last read them. */
    private val known = MutableStateFlow<Map<String, ChatGroup>>(emptyMap())
    val knownGroups: StateFlow<Map<String, ChatGroup>> = known.asStateFlow()

    /** Chats that were muted or unmuted, or read again since. */
    private val muted = MutableStateFlow<Map<ChatID, Boolean>>(emptyMap())
    val mutedChats: StateFlow<Map<ChatID, Boolean>> = muted.asStateFlow()

    /** The server theme & photo wallpaper of each open chat, kept in sync across the thread and picker. */
    private val dresses = MutableStateFlow<Map<ChatID, ChatDress>>(emptyMap())
    val chatDresses: StateFlow<Map<ChatID, ChatDress>> = dresses.asStateFlow()

    /** The message a chat should open at. */
    val places = HashMap<ChatID, String>()

    init {
        login.scope.launch { live.isConnected.collect { if (it) outbox.resume() } }
    }

    // Reading

    fun learned(group: ChatGroup) {
        known.update { it + (group.id to group) }
        learnedMuted(ChatID.Group(group.id), group.muted)
        learnedDress(ChatID.Group(group.id), ChatDress(theme = group.theme, background = group.background))
    }

    fun learnedMuted(
        chat: ChatID,
        isMuted: Boolean,
    ) = muted.update { it + (chat to isMuted) }

    fun learnedDress(
        chat: ChatID,
        dress: ChatDress,
    ) = dresses.update { it + (chat to dress) }

    suspend fun loadThemes(forTheme: String? = null) {
        val now = clock()
        val current = _themes.value
        val needsMissing = forTheme != null && current.byId(forTheme) == null
        val loadedAt = themesLoadedAt
        if (!needsMissing && loadedAt != null && now - loadedAt < THEME_TTL) return
        if (needsMissing && missingThemeAskedAt != null && now - missingThemeAskedAt!! < MISSING_THEME_COOLDOWN) return
        if (needsMissing) missingThemeAskedAt = now
        api.chatThemes().onSuccess { list ->
            _themes.value = list
            themesLoadedAt = clock()
        }
    }

    suspend fun loadRequests() {
        api.requestCount().onSuccess { _requestCount.value = it }
    }

    suspend fun acceptDirect(userId: String): EmptyResult<AppError> {
        val chat = ChatID.Direct(userId)
        return api.acceptDirect(userId).onSuccess {
            requests.items.filter { it.chat == chat }.forEach { requests.remove(it.id) }
            direct.refresh()
            loadRequests()
        }
    }

    suspend fun setLook(
        chat: ChatID,
        theme: String?,
        photo: ChatPhotoUpload? = null,
    ): AppResult<ChatDress, AppError> {
        val before = dresses.value[chat]
        if (photo == null) {
            learnedDress(chat, ChatDress(theme = theme, background = null))
        }
        return api
            .setLook(chat, theme, photo)
            .onSuccess { dress ->
                learnedDress(chat, dress)
                if (chat is ChatID.Group) {
                    known.value[chat.groupId]?.let { g ->
                        known.update { it + (g.id to g.copy(theme = dress.theme, background = dress.background)) }
                    }
                }
            }.onFailure {
                if (before != null) learnedDress(chat, before) else dresses.update { it - chat }
            }
    }

    suspend fun deleteDirect(userId: String): EmptyResult<AppError> {
        val chat = ChatID.Direct(userId)
        val row = direct.items.firstOrNull { it.chat == chat }
        val reqRow = requests.items.firstOrNull { it.chat == chat }
        val answer =
            when {
                row != null -> direct.remove(row.id) { api.deleteDirect(userId) }
                reqRow != null -> requests.remove(reqRow.id) { api.deleteDirect(userId) }
                else -> api.deleteDirect(userId)
            }
        return answer.onSuccess {
            outbox.clear(chat)
            directGames.items.filter { it.chat == chat }.forEach { directGames.remove(it.id) }
            requests.items.filter { it.chat == chat }.forEach { requests.remove(it.id) }
            loadRequests()
        }
    }

    /** An open chat told the server what was read. Its row has no dot when the reader comes back. */
    fun wasRead(
        chat: ChatID,
        messageId: String,
    ) {
        direct.items.filter { it.chat == chat && it.lastMessage.id == messageId }.forEach { direct.replace(it.copy(unread = 0)) }
        requests.items.filter { it.chat == chat && it.lastMessage.id == messageId }.forEach { requests.replace(it.copy(unread = 0)) }
        groups.items
            .filter { it.chat == chat && it.lastMessage?.id == messageId }
            .forEach { groups.replace(it.copy(unread = 0, mentionId = null)) }
    }

    // Changes

    suspend fun setMuted(
        chat: ChatID,
        isMuted: Boolean,
    ): EmptyResult<AppError> {
        val before = muted.value[chat]
        showMuted(chat, isMuted)
        return api.setMuted(chat, isMuted).onFailure { showMuted(chat, before ?: !isMuted) }
    }

    private fun showMuted(
        chat: ChatID,
        isMuted: Boolean,
    ) {
        learnedMuted(chat, isMuted)
        for (list in listOf(direct, requests, directGames)) {
            list.items.filter { it.chat == chat }.forEach { list.replace(it.copy(muted = isMuted)) }
        }
        for (list in listOf(groups, groupGames)) {
            list.items.filter { it.chat == chat }.forEach { list.replace(it.copy(muted = isMuted)) }
        }
    }

    suspend fun markRead(chat: ChatID): EmptyResult<AppError> {
        when (chat) {
            is ChatID.Direct -> {
                val row = direct.items.firstOrNull { it.chat == chat } ?: return AppResult.success(Unit)
                return direct.replace(row.copy(unread = 0)) { api.markRead(chat, row.lastMessage.id) }
            }

            is ChatID.Group -> {
                val row = groups.items.firstOrNull { it.chat == chat } ?: return AppResult.success(Unit)
                val message = row.lastMessage ?: return AppResult.success(Unit)
                return groups.replace(row.copy(unread = 0, mentionId = null)) { api.markRead(chat, message.id) }
            }
        }
    }

    /** Leaves the group for good, and takes its rows away at once. */
    suspend fun leave(
        groupId: String,
        account: String,
    ): EmptyResult<AppError> {
        val row = groups.items.firstOrNull { it.groupId == groupId }
        val leave = suspend { api.removeMember(groupId, account) }
        return (if (row == null) leave() else groups.remove(row.id, leave)).onSuccess { isGone(ChatID.Group(groupId)) }
    }

    /** The viewer is not in this group any more. Nothing of it stays. */
    fun isGone(chat: ChatID.Group) {
        outbox.clear(chat)
        known.update { it - chat.groupId }
        for (list in listOf(groups, groupGames)) {
            list.items.filter { it.chat == chat }.forEach { list.remove(it.id) }
        }
    }

    private companion object {
        val THEME_TTL = 600.seconds
        val MISSING_THEME_COOLDOWN = 20.seconds
    }
}
