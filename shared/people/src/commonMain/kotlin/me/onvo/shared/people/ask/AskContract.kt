package me.onvo.shared.people.ask

import androidx.compose.runtime.Immutable
import me.onvo.domain.people.Author
import me.onvo.domain.questions.Question
import me.onvo.shared.tools.compose.ComposerAttachment

/** The question somebody writes to one person. The box and the full editor show the same one. */
@Immutable
data class AskState(
    val text: String = "",
    val attachment: ComposerAttachment? = null,
    val phase: AskPhase = AskPhase.Writing,
    /** The person who asks. Null for a guest, who can only write without a name. */
    val me: Author? = null,
    /** The full editor asks with the name of [me]. The box never does. */
    val isNamed: Boolean = false,
) {
    val isMember: Boolean get() = me != null
    val isSending: Boolean get() = phase is AskPhase.Sending
    val canSend: Boolean get() = !isSending && (text.isNotBlank() || attachment != null)
    val refusal: AskRefusal? get() = (phase as? AskPhase.Refused)?.why

    /** How many characters are left, once there are only a few. */
    val left: Int? get() = (LIMIT - text.length).takeIf { it <= WARNS_AT }?.coerceAtLeast(0)

    companion object {
        const val LIMIT = Question.COMPOSER_LENGTH
        const val WARNS_AT = 50
    }
}

sealed interface AskPhase {
    data object Writing : AskPhase

    /** [progress] is there while a picture is on its way. */
    data class Sending(
        val progress: Float? = null,
    ) : AskPhase

    /** Arrived, or dropped in silence because the other side blocked the sender: nobody may see a difference. */
    data class Sent(
        val named: Boolean,
    ) : AskPhase

    data class Refused(
        val why: AskRefusal,
    ) : AskPhase
}

sealed interface AskIntent {
    data class Edit(
        val text: String,
    ) : AskIntent

    data class Attach(
        val attachment: ComposerAttachment,
    ) : AskIntent

    data object RemoveAttachment : AskIntent

    data class SetNamed(
        val named: Boolean,
    ) : AskIntent

    /** The full editor opens. It never remembers that the last question had a name. */
    data object OpenEditor : AskIntent

    /** Leaves the confirmation, or goes back to a question that was refused. */
    data object WriteOn : AskIntent

    /** @property fromEditor only there somebody can choose to ask with a name. */
    data class Send(
        val fromEditor: Boolean,
    ) : AskIntent
}

sealed interface AskEffect {
    data object Sent : AskEffect

    data object Refused : AskEffect
}
