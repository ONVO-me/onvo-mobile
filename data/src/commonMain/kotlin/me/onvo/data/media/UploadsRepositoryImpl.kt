package me.onvo.data.media

import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.api.Api
import me.onvo.data.session.ensureSameAccount
import me.onvo.domain.media.Upload
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadState
import me.onvo.domain.media.UploadedFile
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.media.VideoFile
import me.onvo.domain.media.VideoPermit
import me.onvo.domain.session.SessionGeneration
import me.onvo.platform.picture.PictureEncoder

class UploadsRepositoryImpl(
    api: Api,
    http: HttpClient,
    private val appScope: AppCoroutineScope,
    private val encoder: PictureEncoder,
    allowsLocal: Boolean = false,
) : UploadsRepository {
    private val transfer = UploadTransfer(api, http, allowsLocal)

    override suspend fun upload(
        picture: ByteArray,
        kind: UploadKind,
        onProgress: (Float) -> Unit,
    ): AppResult<UploadedFile, AppError> {
        val login = SessionGeneration.current
        val file =
            PictureFile.asItIs(picture, kind.maxPixels, kind.maxBytes)
                ?: encoder.jpeg(picture, kind.maxPixels, kind.maxBytes)?.let { PictureFile(it, "image/jpeg") }
                ?: return AppResult.failure(AppError.Validation.Format("picture", "image"))
        ensureSameAccount(login)
        // The CDN knows no account. Whoever asked would go on with the file as somebody else.
        return transfer.send(file, kind, onProgress).also { ensureSameAccount(login) }
    }

    override fun start(
        picture: ByteArray,
        kind: UploadKind,
    ): Upload = RunningUpload(appScope.scope) { onProgress -> upload(picture, kind, onProgress) }.also { it.retry() }

    override suspend fun uploadRaw(
        bytes: ByteArray,
        mime: String,
        kind: UploadKind,
        onProgress: (Float) -> Unit,
    ): AppResult<UploadedFile, AppError> {
        val login = SessionGeneration.current
        val file = PictureFile(bytes, mime)
        ensureSameAccount(login)
        return transfer.send(file, kind, onProgress).also { ensureSameAccount(login) }
    }

    override suspend fun permitVideo(
        file: VideoFile,
        kind: UploadKind,
    ): AppResult<VideoPermit, AppError> {
        val login = SessionGeneration.current
        return transfer.permitVideo(file, kind).also { ensureSameAccount(login) }
    }

    override suspend fun uploadFile(
        path: String,
        name: String,
        mime: String,
        permit: VideoPermit,
        tries: Int,
        onProgress: (Float) -> Unit,
    ): AppResult<UploadedFile, AppError> {
        val login = SessionGeneration.current
        ensureSameAccount(login)
        return transfer.sendFile(path, name, mime, permit, tries, onProgress).also { ensureSameAccount(login) }
    }
}

/** An upload that can be stopped and started again. The newest attempt alone may say how it goes. */
internal class RunningUpload(
    private val scope: CoroutineScope,
    private val send: suspend (onProgress: (Float) -> Unit) -> AppResult<UploadedFile, AppError>,
) : Upload {
    private data class Attempt(
        val number: Int = 0,
        val state: UploadState = UploadState.Cancelled,
        val job: Job? = null,
    )

    private val attempt = MutableStateFlow(Attempt())
    private val shown = MutableStateFlow<UploadState>(UploadState.Preparing)
    override val state: StateFlow<UploadState> = shown.asStateFlow()

    override suspend fun await(): AppResult<UploadedFile, AppError> {
        val end = state.first { it is UploadState.Done || it is UploadState.Failed || it is UploadState.Cancelled }
        return when (end) {
            is UploadState.Done -> AppResult.success(end.file)
            is UploadState.Failed -> AppResult.failure(end.error)
            else -> AppResult.failure(AppError.Unknown(null))
        }
    }

    override fun retry() {
        val number = attempt.value.number + 1
        val job = scope.launch(start = CoroutineStart.LAZY) { run(number) }
        var isStarted = false
        attempt.update { now ->
            isStarted = now.number == number - 1 && (now.state is UploadState.Failed || now.state is UploadState.Cancelled)
            if (isStarted) Attempt(number, UploadState.Preparing, job) else now
        }
        show()
        if (isStarted) job.start() else job.cancel()
    }

    override fun cancel() {
        val job = attempt.value.job
        attempt.update {
            if (it.state is UploadState.Done) {
                it
            } else {
                it.copy(
                    number = it.number + 1,
                    state = UploadState.Cancelled,
                    job = null,
                )
            }
        }
        show()
        if (shown.value is UploadState.Cancelled) job?.cancel()
    }

    private suspend fun run(number: Int) {
        val result =
            try {
                send { share -> report(number, UploadState.Sending(share)) }
            } catch (cancelled: CancellationException) {
                // Also when the account changed on the way.
                report(number, UploadState.Cancelled)
                throw cancelled
            }
        report(
            number,
            when (result) {
                is AppResult.Success -> UploadState.Done(result.value)
                is AppResult.Failure -> UploadState.Failed(result.error)
            },
        )
    }

    private fun report(
        number: Int,
        state: UploadState,
    ) {
        attempt.update { if (it.number == number) it.copy(state = state) else it }
        show()
    }

    private fun show() = shown.update { attempt.value.state }
}
