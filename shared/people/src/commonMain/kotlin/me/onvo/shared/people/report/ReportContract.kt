package me.onvo.shared.people.report

import androidx.compose.runtime.Immutable
import me.onvo.core.error.AppError
import me.onvo.domain.people.Author
import me.onvo.domain.reports.ReportReason
import me.onvo.navigation.ReportKind
import me.onvo.navigation.Sheet

/** What a report is about. Games, their replies and their rooms go to an address of their own. */
@Immutable
sealed interface ReportSubject {
    val id: String

    data class Person(
        override val id: String,
    ) : ReportSubject

    data class Post(
        override val id: String,
    ) : ReportSubject

    data class Message(
        override val id: String,
    ) : ReportSubject

    data class Story(
        override val id: String,
    ) : ReportSubject

    data class Game(
        override val id: String,
    ) : ReportSubject

    data class GameReply(
        override val id: String,
        val game: String,
    ) : ReportSubject

    /** Only public rooms can be reported. */
    data class Room(
        override val id: String,
        val game: String,
    ) : ReportSubject

    val titleKey: String
        get() =
            when (this) {
                is Post -> "postMenu.report"
                is Person, is Message, is Story -> "report.title"
                is Game -> "games.report.game"
                is GameReply -> "games.report.reply"
                is Room -> "games.report.room"
            }

    companion object {
        fun of(sheet: Sheet.Report): ReportSubject = when (sheet.kind) {
            ReportKind.Message -> Message(sheet.id)
            ReportKind.User -> Person(sheet.id)
            ReportKind.Story -> Story(sheet.id)
            ReportKind.Post -> Post(sheet.id)
            ReportKind.Game -> Game(sheet.id)
        }
    }
}

data class ReportState(
    val subject: ReportSubject,
    /** Chosen by the person. A reason that is already there would be sent by accident. */
    val reason: ReportReason? = null,
    val note: String = "",
    /** Whom the report is about, when that is known. Blocking them is offered then. */
    val author: Author? = null,
    val blocks: Boolean = false,
    /** A report about a person can close their account, so it is asked for twice. */
    val isAsking: Boolean = false,
    val isSending: Boolean = false,
    /** Immediate moderation actions per reason wire key for verified team members (`GET reports/options/{id}`). */
    val actions: Map<String, String> = emptyMap(),
    val isLoadingActions: Boolean = false,
    val actionsFailed: Boolean = false,
) {
    val canSend: Boolean get() = reason != null && !isSending && !isLoadingActions
    val selectedAction: String? get() = reason?.wire?.let(actions::get)
}

sealed interface ReportIntent {
    data class Choose(
        val reason: ReportReason,
    ) : ReportIntent

    data class Write(
        val note: String,
    ) : ReportIntent

    data class Block(
        val isOn: Boolean,
    ) : ReportIntent

    data object RetryActions : ReportIntent

    data object Submit : ReportIntent

    /** "Report this person?" was answered with yes. */
    data object Confirm : ReportIntent

    data object StopAsking : ReportIntent
}

sealed interface ReportEffect {
    /** [blocked] is the person who was blocked with it. */
    data class Sent(
        val blocked: Author?,
    ) : ReportEffect

    /** What is reported was deleted meanwhile. */
    data object Gone : ReportEffect

    data class Failed(
        val error: AppError,
    ) : ReportEffect
}
