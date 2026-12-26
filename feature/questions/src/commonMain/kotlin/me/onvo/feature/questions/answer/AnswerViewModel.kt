package me.onvo.feature.questions.answer

import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.planReason
import me.onvo.core.result.AppResult
import me.onvo.core.state.Debouncer
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameRef
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.posts.PostAttachment
import me.onvo.domain.questions.AnswerOutcome
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.feature.questions.answer.AnswerState.Phase
import me.onvo.mvi.MviViewModel
import me.onvo.shared.tools.compose.AttachmentUpload
import me.onvo.shared.tools.compose.ComposerAttachment
import me.onvo.shared.tools.compose.PastedCard

/** Whatever goes wrong while publishing, the text and the attachment stay. */
class AnswerViewModel(
    private val id: String,
    private val questions: QuestionsRepository,
    uploads: UploadsRepository,
    session: SessionStore,
    private val unsent: UnsentAttachments,
    /** What a pasted address does not say about its game. Null when it can not be found. */
    private val findGame: suspend (id: String) -> Game?,
) : MviViewModel<AnswerState, AnswerIntent, AnswerEffect>(
        AnswerState(question = questions.peek(id), me = session.me, attachment = unsent.get(session.me?.id, id)),
    ) {
    private val account = session.me?.id
    private val upload = AttachmentUpload(uploads, UploadKind.ReplyMedia)
    private val saver = Debouncer(viewModelScope, 400.milliseconds)

    /** Before the last draft was read, nothing may be written over it. */
    private var isReady = false

    init {
        viewModelScope.launch {
            questions.drafts.text(id)?.let { saved -> update { if (text.isEmpty()) copy(text = saved) else this } }
            isReady = true
        }
        viewModelScope.launch {
            // Opened by a link, the question may still be on its way.
            val question = questions.observe(id).filterNotNull().first()
            update { copy(question = this.question ?: question) }
        }
    }

    override fun onIntent(intent: AnswerIntent) {
        when (intent) {
            is AnswerIntent.Edit -> edit(intent.text)
            is AnswerIntent.Attach -> if (!state.value.isBusy) attach(intent.attachment)
            AnswerIntent.RemoveAttachment -> if (!state.value.isBusy) attach(null)
            AnswerIntent.Publish -> publish()
            AnswerIntent.Save -> save()
        }
    }

    private fun edit(text: String) {
        val now = state.value
        if (now.isBusy || text == now.text) return
        // Only behind an answer, because an answer needs words.
        val card =
            PastedCard
                .find(now.text, text)
                ?.takeIf { it.caption.isNotEmpty() && (now.attachment == null || now.attachment is ComposerAttachment.Game) }
        update { copy(text = card?.caption ?: text) }
        saver { store() }
        if (card != null) take(card.ref)
    }

    /** The address holds an ID only. Without the name the card still works. */
    private fun take(ref: GameRef) {
        attach(ComposerAttachment.Game(ref))
        viewModelScope.launch {
            val game = findGame(ref.id) ?: return@launch
            if (state.value.attachment == ComposerAttachment.Game(ref)) {
                attach(ComposerAttachment.Game(GameRef.of(game, ref.kind, ref.room)))
            }
        }
    }

    private fun attach(next: ComposerAttachment?) {
        update { copy(attachment = next) }
        unsent.put(account, id, next)
    }

    private fun save() {
        saver.cancel()
        viewModelScope.launch { store() }
    }

    private suspend fun store() {
        if (isReady) questions.drafts.save(id, state.value.text)
    }

    private fun publish() {
        val answer = state.value
        if (!answer.canPublish) return
        // Before anything waits, or a second tap would get this far too.
        update { copy(phase = Phase.Posting) }
        viewModelScope.launch {
            saver.cancel()
            store()
            val effect = deliver(answer, isSecondUpload = false)
            when (effect) {
                is AnswerEffect.Published, AnswerEffect.Gone -> finish()
                AnswerEffect.AttachmentGone -> attach(null)
                is AnswerEffect.Full, is AnswerEffect.Failed -> Unit
            }
            update { copy(phase = Phase.Editing) }
            send(effect)
        }
    }

    private suspend fun deliver(
        answer: AnswerState,
        isSecondUpload: Boolean,
    ): AnswerEffect {
        val attachment =
            when (val prepared = upload.prepare(answer.attachment, ::showProgress)) {
                is AppResult.Success -> prepared.value
                is AppResult.Failure -> return failure(prepared.error)
            }
        update { copy(phase = Phase.Posting) }
        return when (val outcome = questions.answer(id, answer.text.trim(), attachment)) {
            is AnswerOutcome.Published -> AnswerEffect.Published(outcome.postId)
            AnswerOutcome.Gone -> AnswerEffect.Gone
            is AnswerOutcome.Failed -> failure(outcome.error)
            AnswerOutcome.AttachmentGone ->
                when {
                    attachment !is PostAttachment.Photo -> AnswerEffect.AttachmentGone
                    // Finished uploads do not wait forever, and the picture is still here.
                    isSecondUpload -> AnswerEffect.Failed(AppError.Unknown())
                    else -> {
                        upload.forget()
                        deliver(answer, isSecondUpload = true)
                    }
                }
        }
    }

    private fun failure(error: AppError): AnswerEffect =
        if (error.planReason != null) AnswerEffect.Full(error) else AnswerEffect.Failed(error)

    private fun showProgress(share: Float) = update { if (isBusy) copy(phase = Phase.Uploading(share.coerceIn(0f, 1f))) else this }

    /** The repository deleted the draft with the question. */
    private fun finish() {
        isReady = false
        saver.cancel()
        unsent.put(account, id, null)
    }
}
