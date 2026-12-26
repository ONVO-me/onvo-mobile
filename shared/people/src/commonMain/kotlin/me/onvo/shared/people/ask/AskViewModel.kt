package me.onvo.shared.people.ask

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.text.cutTo
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.questions.QuestionDraft
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.mvi.MviViewModel
import me.onvo.shared.tools.compose.AttachmentUpload

/**
 * Asks [recipient], the ID of an account. It lives as long as the profile is open, so opening the
 * full editor keeps the text.
 *
 * Nothing is ever sent twice by itself, because refused questions add up to a ban.
 */
class AskViewModel(
    private val recipient: String,
    private val questions: QuestionsRepository,
    uploads: UploadsRepository,
    session: SessionStore,
    private val saved: SavedStateHandle,
) : MviViewModel<AskState, AskIntent, AskEffect>(AskState(text = saved[TEXT] ?: "")) {
    private val upload = AttachmentUpload(uploads, UploadKind.MessageMedia)

    init {
        session.state
            .map { it.member?.author }
            .distinctUntilChanged()
            .onEach { me ->
                update {
                    // Signing in was all that this inbox asked for.
                    val isAllowedNow = me != null && refusal == AskRefusal.MembersOnly
                    copy(me = me, isNamed = isNamed && me != null, phase = if (isAllowedNow) AskPhase.Writing else phase)
                }
            }.launchIn(viewModelScope)
    }

    override fun onIntent(intent: AskIntent) {
        // What is on its way can not be changed any more.
        if (state.value.isSending) return
        when (intent) {
            is AskIntent.Edit -> edit(intent.text)
            is AskIntent.Attach -> update { copy(attachment = intent.attachment, phase = AskPhase.Writing) }
            AskIntent.RemoveAttachment -> update { copy(attachment = null, phase = AskPhase.Writing) }
            is AskIntent.SetNamed -> update { copy(isNamed = intent.named && isMember) }
            AskIntent.OpenEditor -> update { copy(isNamed = false) }
            AskIntent.WriteOn -> update { copy(phase = AskPhase.Writing) }
            is AskIntent.Send -> deliver(isNamed = intent.fromEditor && state.value.isNamed)
        }
    }

    private fun edit(text: String) {
        val next = text.cutTo(AskState.LIMIT)
        if (next == state.value.text) return
        saved[TEXT] = next
        update { copy(text = next, phase = AskPhase.Writing) }
    }

    private fun deliver(isNamed: Boolean) {
        val draft = state.value
        if (!draft.canSend) return
        update { copy(phase = AskPhase.Sending()) }
        viewModelScope.launch {
            val attachment =
                when (val answer = upload.prepare(draft.attachment, ::showProgress)) {
                    is AppResult.Success -> answer.value
                    is AppResult.Failure -> return@launch refuse(AskRefusal.ofUpload(answer.error))
                }
            update { copy(phase = AskPhase.Sending()) }
            val question =
                QuestionDraft(
                    recipient = recipient,
                    body = draft.text.trim().ifEmpty { null },
                    isAnonymous = !isNamed,
                    attachment = attachment,
                )
            when (val answer = questions.ask(question)) {
                is AppResult.Success -> sent(isNamed)
                is AppResult.Failure -> {
                    val why = AskRefusal.of(answer.error)
                    // It may have been the picture that the server no longer had.
                    if (why == AskRefusal.Content) upload.forget()
                    refuse(why)
                }
            }
        }
    }

    private fun showProgress(share: Float) = update { if (isSending) copy(phase = AskPhase.Sending(share.coerceIn(0f, 1f))) else this }

    private fun sent(isNamed: Boolean) {
        upload.forget()
        saved[TEXT] = ""
        update { copy(text = "", attachment = null, isNamed = false, phase = AskPhase.Sent(isNamed)) }
        send(AskEffect.Sent)
    }

    private fun refuse(why: AskRefusal) {
        update { copy(phase = AskPhase.Refused(why)) }
        send(AskEffect.Refused)
    }

    private companion object {
        const val TEXT = "ask.text"
    }
}
