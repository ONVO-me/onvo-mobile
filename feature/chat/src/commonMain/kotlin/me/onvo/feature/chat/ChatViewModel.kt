package me.onvo.feature.chat

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.error.isNotFound
import me.onvo.core.result.AppResult
import me.onvo.domain.chats.ChatChange
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatLock
import me.onvo.domain.chats.ChatNotice
import me.onvo.domain.chats.ChatPhotoUpload
import me.onvo.domain.chats.ChatPresence
import me.onvo.domain.chats.ChatThread
import me.onvo.domain.chats.ChatThreadState
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.GroupsRepository
import me.onvo.domain.chats.MessageAction
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.PastedGame
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.Profile
import me.onvo.feature.chat.composer.Composer
import me.onvo.feature.chat.messages.ChatRows
import me.onvo.feature.chat.messages.UnreadMark
import me.onvo.mvi.MviViewModel

/** One open conversation, with a person or in a group. */
class ChatViewModel(
    private val target: ChatTarget,
    private val chats: ChatsRepository,
    private val groups: GroupsRepository,
    private val people: PeopleRepository,
    private val uploads: UploadsRepository,
    private val presence: ChatPresence,
    private val site: String,
    private val card: suspend (PastedGame) -> GameRef?,
) : MviViewModel<ChatState, ChatIntent, ChatEffect>(ChatState()) {
    private val rows = ChatRows(site)
    private val writing = MutableStateFlow<Composer?>(null)

    /** Null until the account behind a name is known. */
    val composer: StateFlow<Composer?> = writing.asStateFlow()

    private var thread: ChatThread? = null
    private var finding: Job? = null
    private var loading: Job? = null
    private var isShowing = false

    /** True until the first fresh answer is on the screen. */
    private var isOpening = true
    private val isReading = MutableStateFlow(false)

    init {
        viewModelScope.launch { chats.themes.collect { list -> update { copy(themes = list) } } }
        when (target) {
            is ChatTarget.Group -> open(ChatID.Group(target.id))
            is ChatTarget.Person -> find(target.handle)
        }
    }

    suspend fun loadLocalPicture(file: String): ByteArray? = chats.pictureBytes(file)

    override fun onIntent(intent: ChatIntent) {
        when (intent) {
            is ChatIntent.Showing -> showing(intent.isShowing)
            is ChatIntent.Reading -> isReading.value = intent.isReading
            ChatIntent.Retry -> retry()
            ChatIntent.LoadOlder -> withThread { loadOlder() }
            is ChatIntent.Appeared -> thread?.appeared(intent.line)
            is ChatIntent.ShowQuoted -> withThread { show(intent.quote.id) }
            ChatIntent.ShowMention ->
                state.value.thread
                    ?.mention
                    ?.let { id -> withThread { show(id) } }
            is ChatIntent.GoTo -> goTo(intent.messageId)
            is ChatIntent.Act -> act(intent.line, intent.action)
            is ChatIntent.React -> withThread { change(intent.line, ChatChange.React(intent.emoji)) }
            ChatIntent.Submit -> submit()
            is ChatIntent.Attach -> writing.value?.attach(intent.game)
            is ChatIntent.SetMuted -> withThread { setMuted(intent.isMuted) }
            is ChatIntent.SetTheme -> applyTheme(intent.themeId)
            is ChatIntent.SetPhotoLook -> applyPhotoLook(intent.bytes, intent.width, intent.height)
            ChatIntent.AcceptRequest -> acceptRequest()
            is ChatIntent.PickPictures -> pickPictures(intent.items)
            is ChatIntent.RemovePicture -> removePicture(intent.file)
            ChatIntent.AskBlock -> update { copy(question = ChatQuestion.Block) }
            ChatIntent.AskLeave -> update { copy(question = ChatQuestion.Leave) }
            ChatIntent.AskDeleteDirect -> update { copy(question = ChatQuestion.DeleteDirect) }
            ChatIntent.Cancel -> update { copy(question = null) }
            is ChatIntent.Confirm -> confirm(intent.question)
        }
    }

    // Finding the chat

    private fun find(handle: String) {
        if (finding?.isActive == true) return
        // Somebody who comes from a list or a profile is known already, so the chat opens at once.
        val known = people.peek(handle)
        val listed = known?.author ?: chats.recentPeople().firstOrNull { it.username.equals(handle, ignoreCase = true) || it.id == handle }
        if (listed != null) {
            open(ChatID.Direct(listed.id), known, listed)
            return
        }
        update { copy(stage = ChatState.Stage.Finding) }
        finding =
            viewModelScope.launch {
                when (val answer = people.load(handle)) {
                    is AppResult.Success -> open(ChatID.Direct(answer.value.id), answer.value, answer.value.author)
                    is AppResult.Failure -> {
                        val stage = if (answer.error.isNotFound) ChatState.Stage.Missing else ChatState.Stage.FindingFailed
                        update { copy(stage = stage) }
                    }
                }
            }
    }

    private fun open(
        chat: ChatID,
        profile: Profile? = null,
        person: Author? = null,
    ) {
        val thread = chats.open(chat, viewModelScope, person)
        val composer = Composer(chat, chats.outbox, viewModelScope, site, card)
        this.thread = thread
        writing.value = composer
        profile?.let { thread.know(it) }
        viewModelScope.launch {
            combine(thread.state, isReading) { state, reading -> state to reading }.collect { (state, reading) -> show(state, reading) }
        }
        viewModelScope.launch { thread.notices.collect { send(ChatEffect.Say(it)) } }
        viewModelScope.launch { composer.restore() }
        viewModelScope.launch { followReceipts(thread) }
        if (chat is ChatID.Direct) followPerson(chat.userId, thread)
        load()
        if (isShowing) presence.entered(chat)
    }

    private fun ChatThread.know(profile: Profile) = know(profile.author, isBlocked = profile.isBlocked, isGone = !profile.isAvailable)

    /** Follows what every other screen does with this person too: blocking, following, a new picture. */
    private fun followPerson(
        userId: String,
        thread: ChatThread,
    ) {
        viewModelScope.launch {
            var follow: FollowState? = null
            people.observe(userId).filterNotNull().distinctUntilChanged().collect { profile ->
                thread.know(profile)
                // Following somebody can open a chat that was closed before.
                if (follow != null && follow != profile.follow) launch { thread.refresh() }
                follow = profile.follow
            }
        }
        viewModelScope.launch {
            val answer = people.load(userId)
            if (answer is AppResult.Failure && answer.error.isNotFound) {
                state.value.person?.let { thread.know(it, isBlocked = false, isGone = true) }
            }
        }
    }

    private fun load() {
        val thread = thread ?: return
        if (loading?.isActive == true) return
        loading =
            viewModelScope.launch {
                thread.load()
                // The fresh answer decides where the unread messages begin.
                show(thread.state.value, isReading.value)
                isOpening = false
                launch { chats.loadThemes(thread.state.value.theme) }
            }
    }

    /** The newest messages come first, because this one is most likely among them. */
    private fun goTo(messageId: String) = withThread {
        loading?.join()
        show(messageId)
    }

    private fun retry() {
        val thread = thread
        if (thread == null) {
            (target as? ChatTarget.Person)?.let { find(it.handle) }
        } else {
            viewModelScope.launch { thread.refresh() }
        }
    }

    // What is on the screen

    private fun show(
        thread: ChatThreadState,
        reading: Boolean,
    ) {
        writing.value?.let { composer ->
            val about = composer.state.value
            for (id in setOfNotNull(about.editing?.message?.id, about.reply?.id)) {
                if (thread.line(id)?.message?.removed == true) composer.removed(id)
            }
        }
        update {
            val mark = UnreadMark.next(unread, thread.lines, reading, isOpening)
            copy(
                stage = thread.stage(),
                thread = thread,
                unread = mark,
                rows = this@ChatViewModel.rows.of(thread, mark),
            )
        }
    }

    private fun ChatThreadState.stage(): ChatState.Stage = when (phase) {
        ChatThreadState.Phase.Loading -> ChatState.Stage.Loading
        ChatThreadState.Phase.Failed -> ChatState.Stage.LoadingFailed
        ChatThreadState.Phase.Gone -> ChatState.Stage.Gone
        ChatThreadState.Phase.Ready -> if (lines.isEmpty() && !hasOlder) ChatState.Stage.Empty else ChatState.Stage.Ready
    }

    private fun showing(now: Boolean) {
        if (isShowing == now) return
        isShowing = now
        val thread = thread ?: return
        if (now) {
            presence.entered(thread.chat)
            // On the way back somebody may be followed now, or a new day may have begun.
            load()
        } else {
            presence.left(thread.chat)
            isReading.value = false
            keepDraft()
        }
    }

    /** After leaving a group or blocking somebody there is nothing to keep. */
    private fun keepDraft() {
        val now = thread?.state?.value ?: state.value.thread ?: return
        if (now.phase != ChatThreadState.Phase.Gone && now.lock != ChatLock.Blocked) writing.value?.flush()
    }

    override fun onCleared() {
        thread?.let { presence.left(it.chat) }
        keepDraft()
    }

    /** The other person sees that a message was read, so it has to be on the screen for sure. */
    private suspend fun followReceipts(thread: ChatThread) {
        combine(thread.state.map { it.unread }, isReading) { unread, reading -> unread.takeIf { reading } }
            .distinctUntilChanged()
            .collectLatest { unread ->
                if (unread == null) return@collectLatest
                // A chat that opens further up stands at its end for a moment.
                delay(SEEN_AFTER)
                viewModelScope.launch { thread.markRead(unread) }
            }
    }

    // What the person does

    private fun submit() {
        val thread = thread ?: return
        val composer = writing.value ?: return
        val now = state.value.thread ?: return
        if (composer.state.value.isEditing) {
            composer.takeEdit()?.let { save(thread, composer, it.line, it.text) }
            return
        }
        // While the chat is still loading nobody knows whether it can take a message.
        if (!now.isOpen) return
        val draft = composer.take() ?: return
        // From here on nothing above is news any more.
        update { copy(unread = null, rows = this@ChatViewModel.rows.of(now, null)) }
        thread.send(draft)
        send(ChatEffect.Sent(hasGame = draft.game != null))
    }

    /** The words come back when they were refused, unless another edit has begun. */
    private fun save(
        thread: ChatThread,
        composer: Composer,
        line: ChatLine,
        text: String,
    ) {
        viewModelScope.launch {
            if (thread.change(line, ChatChange.Edit(text)) || composer.state.value.isEditing) return@launch
            val now = thread.state.value
            if (now.isOpen && now.line(line.message.id)?.message?.removed == false) composer.edit(line, text)
        }
    }

    private fun act(
        line: ChatLine,
        action: MessageAction,
    ) {
        val thread = thread ?: return
        val composer = writing.value ?: return
        val message = line.message
        when (action) {
            MessageAction.View -> Unit
            MessageAction.Reply -> composer.answer(message.quote(thread.state.value.author(message)))
            MessageAction.CreateRoom -> message.game?.let { send(ChatEffect.OpenRoom(thread.chat, thread.state.value.name, it)) }
            MessageAction.Copy -> message.body?.let { send(ChatEffect.Copy(it)) }
            MessageAction.Edit ->
                if (line.isSettled) composer.edit(line) else thread.discard(line)?.let(composer::takeBack)
            MessageAction.Report -> send(ChatEffect.Report(message.senderId))
            MessageAction.Unsend -> update { copy(question = ChatQuestion.Unsend(line)) }
            MessageAction.Retry -> thread.retry(line)
            MessageAction.Discard -> thread.discard(line)
        }
    }

    private fun confirm(question: ChatQuestion) {
        update { copy(question = null) }
        when (question) {
            is ChatQuestion.Unsend -> {
                writing.value?.removed(question.line.message.id)
                withThread { change(question.line, ChatChange.Unsend) }
            }
            ChatQuestion.Block -> state.value.person?.let { send(ChatEffect.Block(it)) }
            ChatQuestion.Leave -> leave()
            ChatQuestion.DeleteDirect -> deleteDirect()
        }
    }

    private fun deleteDirect() {
        val chat = thread?.chat as? ChatID.Direct ?: return
        viewModelScope.launch {
            when (chats.deleteDirect(chat.userId)) {
                is AppResult.Success -> send(ChatEffect.Deleted)
                is AppResult.Failure -> send(ChatEffect.Say(ChatNotice.NetworkError))
            }
        }
    }

    private fun leave() {
        val chat = thread?.chat as? ChatID.Group ?: return
        viewModelScope.launch {
            when (groups.leave(chat.groupId)) {
                is AppResult.Success -> send(ChatEffect.Left(chat.groupId))
                is AppResult.Failure -> send(ChatEffect.Say(ChatNotice.NetworkError))
            }
        }
    }

    private fun applyTheme(themeId: String?) {
        val thread = thread ?: return
        if (state.value.isApplyingLook) return
        update { copy(isApplyingLook = true) }
        viewModelScope.launch {
            val result = thread.setLook(themeId, null)
            update { copy(isApplyingLook = false) }
            when (result) {
                is AppResult.Success -> send(ChatEffect.LookApplied)
                is AppResult.Failure -> send(ChatEffect.Say(ChatNotice.ActionFailed))
            }
        }
    }

    private fun applyPhotoLook(
        bytes: ByteArray,
        width: Int,
        height: Int,
    ) {
        val thread = thread ?: return
        if (state.value.isApplyingLook) return
        update { copy(isApplyingLook = true) }
        viewModelScope.launch {
            val uploaded = uploads.upload(bytes, UploadKind.DmImage) {}
            val result =
                when (uploaded) {
                    is AppResult.Success -> thread.setLook(null, ChatPhotoUpload(uploaded.value.id, width, height))
                    is AppResult.Failure -> AppResult.failure(uploaded.error)
                }
            update { copy(isApplyingLook = false) }
            when (result) {
                is AppResult.Success -> send(ChatEffect.LookApplied)
                is AppResult.Failure -> send(ChatEffect.Say(ChatNotice.ActionFailed))
            }
        }
    }

    private fun acceptRequest() {
        val thread = thread ?: return
        if (state.value.isAcceptingRequest) return
        update { copy(isAcceptingRequest = true) }
        viewModelScope.launch {
            val result = thread.accept()
            update { copy(isAcceptingRequest = false) }
            if (result is AppResult.Failure) send(ChatEffect.Say(ChatNotice.ActionFailed))
        }
    }

    private fun pickPictures(items: List<Triple<ByteArray, Int, Int>>) {
        val composer = writing.value ?: return
        if (items.isEmpty()) return
        composer.setLoadingPictures(true)
        viewModelScope.launch {
            val kept =
                items.mapNotNull { (bytes, w, h) ->
                    chats.keepPicture(bytes, w, h)
                }
            composer.setLoadingPictures(false)
            composer.addPictures(kept)
        }
    }

    private fun removePicture(file: String) {
        writing.value?.removePicture(file)
        viewModelScope.launch { chats.removePicture(file) }
    }

    private fun withThread(run: suspend ChatThread.() -> Unit) {
        val thread = thread ?: return
        viewModelScope.launch { thread.run() }
    }

    private companion object {
        const val SEEN_AFTER = 250L
    }
}
