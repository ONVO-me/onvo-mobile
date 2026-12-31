package me.onvo.shared.people.report

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.getOrNull
import me.onvo.core.result.isSuccess
import me.onvo.domain.games.GameReportTarget
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.reports.ReportReason
import me.onvo.domain.reports.ReportTarget
import me.onvo.domain.reports.ReportsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.mvi.MviViewModel

/** @param known who wrote it, when the caller knows. A guest or the viewer cannot be blocked. */
class ReportViewModel(
    private val subject: ReportSubject,
    known: Author?,
    private val reports: ReportsRepository,
    /** Games take their reports at an address of their own, see `GamesRepository.report`. */
    private val reportGame: suspend (GameReportTarget, String) -> EmptyResult<AppError>,
    private val people: PeopleRepository,
    private val follows: FollowsRepository,
    private val session: SessionStore,
) : MviViewModel<ReportState, ReportIntent, ReportEffect>(ReportState(subject)) {
    init {
        if (subject is ReportSubject.Person) {
            if (known == null) {
                people.peek(subject.id)?.let { show(it.author) }
                    ?: viewModelScope.launch { people.load(subject.id).getOrNull()?.let { show(it.author) } }
            }
            loadActions(subject.id)
        }
    }

    private fun loadActions(accountId: String) {
        update { copy(isLoadingActions = true, actionsFailed = false) }
        viewModelScope.launch {
            when (val res = reports.actions(accountId)) {
                is AppResult.Success -> update { copy(actions = res.value, isLoadingActions = false, actionsFailed = false) }
                is AppResult.Failure -> update { copy(isLoadingActions = false, actionsFailed = true) }
            }
        }
    }

    private fun show(author: Author) {
        val isBlocked = follows.relationships.value.isBlocked(author.id)
        if (!author.isGuest && author.id != session.me?.id && !isBlocked) update { copy(author = author) }
    }

    override fun onIntent(intent: ReportIntent) {
        val now = state.value
        // What is on its way does not change any more.
        if (now.isSending) return
        when (intent) {
            is ReportIntent.Choose -> update { copy(reason = intent.reason) }
            is ReportIntent.Write -> update { copy(note = intent.note.take(ReportsRepository.MAX_NOTE)) }
            is ReportIntent.Block -> update { copy(blocks = intent.isOn && author != null) }
            ReportIntent.RetryActions -> (subject as? ReportSubject.Person)?.let { loadActions(it.id) }
            ReportIntent.Submit ->
                when {
                    !now.canSend -> Unit
                    subject is ReportSubject.Person -> update { copy(isAsking = true) }
                    else -> submit()
                }
            ReportIntent.Confirm -> if (now.canSend) submit()
            ReportIntent.StopAsking -> update { copy(isAsking = false) }
        }
    }

    private fun submit() {
        val now = state.value
        val reason = now.reason ?: return
        update { copy(isAsking = false, isSending = true) }
        viewModelScope.launch {
            val answer = send(reason, now.note.trim())
            when {
                answer is AppResult.Success -> {
                    val author = now.author?.takeIf { now.blocks }
                    val isBlocked = author != null && follows.setBlocked(author.id, true).isSuccess()
                    send(ReportEffect.Sent(author?.takeIf { isBlocked }))
                }
                answer is AppResult.Failure && answer.error.isNotFound -> send(ReportEffect.Gone)
                answer is AppResult.Failure -> send(ReportEffect.Failed(answer.error))
            }
            update { copy(isSending = false) }
        }
    }

    private suspend fun send(
        reason: ReportReason,
        note: String,
    ): EmptyResult<AppError> {
        fun account(target: ReportTarget) = suspend { reports.submit(target, subject.id, reason, note.ifEmpty { null }) }

        fun game(target: GameReportTarget) = suspend { reportGame(target, forModerators(reason, note)) }
        return when (subject) {
            is ReportSubject.Person -> account(ReportTarget.User)
            is ReportSubject.Post -> account(ReportTarget.Post)
            is ReportSubject.Message -> account(ReportTarget.Message)
            is ReportSubject.Story -> account(ReportTarget.Story)
            is ReportSubject.Game -> game(GameReportTarget.Page(subject.id))
            is ReportSubject.GameReply -> game(GameReportTarget.Comment(subject.game, subject.id))
            is ReportSubject.Room -> game(GameReportTarget.Room(subject.game, subject.id))
        }()
    }

    internal companion object {
        /** The API takes one text of this length for games. */
        const val MAX_GAME_REASON = 500

        fun forModerators(
            reason: ReportReason,
            note: String,
        ): String {
            val words = if (note.isEmpty()) reason.forModerators else "${reason.forModerators}: $note"
            if (words.length <= MAX_GAME_REASON) return words
            val end = if (words[MAX_GAME_REASON - 1].isHighSurrogate()) MAX_GAME_REASON - 1 else MAX_GAME_REASON
            return words.substring(0, end)
        }
    }
}
