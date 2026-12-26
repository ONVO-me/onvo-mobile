package me.onvo.data.reports

import me.onvo.core.error.AppError
import me.onvo.core.result.EmptyResult
import me.onvo.core.text.trimmedTo
import me.onvo.data.api.Api
import me.onvo.data.api.jsonBody
import me.onvo.data.session.withNumber
import me.onvo.domain.reports.ReportReason
import me.onvo.domain.reports.ReportTarget
import me.onvo.domain.reports.ReportsRepository

class ReportsRepositoryImpl(
    private val api: Api,
) : ReportsRepository {
    override suspend fun submit(
        target: ReportTarget,
        targetId: String,
        reason: ReportReason,
        note: String?,
    ): EmptyResult<AppError> = withNumber(targetId) { id ->
        val text = note?.trimmedTo(ReportsRepository.MAX_NOTE)?.ifEmpty { null }
        api.post("reports", jsonBody("target_type" to target.wire, "target_id" to id, "reason" to reason.wire, "note" to text))
    }
}
