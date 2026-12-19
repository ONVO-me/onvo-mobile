package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.data.auth.StatusV3Dto
import me.onvo.data.auth.toAppStatus
import me.onvo.data.config.ApiV3
import me.onvo.data.http.Envelope
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.domain.repository.AppStatus
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.session.SessionScopedCache

/**
 * `/v3` implementation of [StatusRepository].
 *
 * Keeps [status] synchronized with `GET /v3/auth/status`, decouples inbox-answered badge updates
 * from DM unread counters (fixing iOS bug #9), and clears state on logout via [SessionScopedCache].
 */
class StatusRepositoryImpl(
    private val http: HttpClient,
) : StatusRepository, SessionScopedCache {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    private val _status = MutableStateFlow<AppStatus?>(null)
    override val status: StateFlow<AppStatus?> = _status.asStateFlow()

    override suspend fun refresh(): AppResult<AppStatus, AppError> = try {
        val res = http.get { url(ApiV3.AuthStatus) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val dto =
            json.decodeFromString<Envelope<StatusV3Dto>>(raw).data
                ?: return AppResult.failure(AppError.Network.Serialization())
        val mapped = dto.toAppStatus()
        _status.value = mapped
        AppResult.success(mapped)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override fun markNotificationsSeen() {
        _status.update { current ->
            current?.copy(counts = current.counts.copy(unreadNotifications = 0))
        }
    }

    override fun markInboxAnswered() {
        _status.update { current ->
            val pending = current?.counts?.pendingInbox ?: return@update current
            current.copy(counts = current.counts.copy(pendingInbox = (pending - 1).coerceAtLeast(0)))
        }
    }

    override fun updateRequestCount(n: Int) {
        val safe = n.coerceAtLeast(0)
        _status.update { current ->
            current?.copy(counts = current.counts.copy(pendingFollowRequests = safe))
        }
    }

    override suspend fun markWebviewSeen(id: String): EmptyResult<AppError> {
        val result = http.ack(ApiV3.webviewSeen(id), HttpMethod.Post)
        if (result is AppResult.Success) {
            _status.update { current ->
                if (current?.webModal?.id == id) current.copy(webModal = null) else current
            }
        }
        return result
    }

    override suspend fun markDialogSeen(id: String): EmptyResult<AppError> {
        val result = http.ack(ApiV3.dialogSeen(id), HttpMethod.Post)
        if (result is AppResult.Success) {
            _status.update { current ->
                if (current?.dialog?.id == id) current.copy(dialog = null) else current
            }
        }
        return result
    }

    override suspend fun resendVerificationEmail(): EmptyResult<AppError> =
        http.ack(ApiV3.AuthVerifyRequest, HttpMethod.Post)

    override fun clear() {
        _status.value = null
    }

    override fun clearSession() {
        clear()
    }
}
