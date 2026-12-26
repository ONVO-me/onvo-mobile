package me.onvo.domain.reports

import me.onvo.core.error.AppError
import me.onvo.core.result.EmptyResult

enum class ReportTarget(
    val wire: String,
) {
    Message("message"),
    User("user"),
    Story("story"),
    Post("post"),
}

/** The texts are `report.reason.<wire>`. */
enum class ReportReason(
    val wire: String,
    /** Reports of games are one text for the moderators, who read English. */
    val forModerators: String,
) {
    Spam("spam", "Spam or scam"),
    Harassment("harassment", "Harassment or bullying"),
    Hate("hate", "Hate speech or symbols"),
    Nudity("nudity", "Nudity or sexual content"),
    Violence("violence", "Violence or threats"),
    Other("other", "Something else"),
}

/** Games, their comments and rooms are reported at the games. */
interface ReportsRepository {
    suspend fun submit(
        target: ReportTarget,
        targetId: String,
        reason: ReportReason,
        note: String? = null,
    ): EmptyResult<AppError>

    companion object {
        const val MAX_NOTE = 1000
    }
}
