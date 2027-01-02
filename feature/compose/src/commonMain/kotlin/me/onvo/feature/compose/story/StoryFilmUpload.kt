package me.onvo.feature.compose.story

import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.result.AppResult
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.media.VideoFile
import me.onvo.domain.stories.StoryClipUploadResult
import me.onvo.domain.stories.StoryProblem
import me.onvo.domain.stories.VideoShare
import me.onvo.platform.media.PlatformMedia
import me.onvo.platform.media.VideoFailure
import me.onvo.platform.media.VideoProblem
import me.onvo.platform.media.VideoShrinkRules
import me.onvo.platform.media.VideoTools

/**
 * Brings a story video, its still poster JPEG, and its optional transparent PNG overlay to the CDN.
 * Server directives from `/v3/uploads/permit` decide whether the phone compresses or losslessly trims.
 */
internal object StoryFilmUpload {
    suspend fun send(
        clip: SavedVideoParcel,
        posterBytes: suspend () -> ByteArray?,
        overlayBytes: suspend () -> ByteArray?,
        uploads: UploadsRepository,
        videoTools: VideoTools = PlatformMedia.video,
        onProgress: (Float) -> Unit = {},
    ): StoryClipUploadResult {
        val made = mutableListOf<String>()
        try {
            var file = clip.file
            var facts = videoTools.inspect(file) ?: return StoryClipUploadResult.Failed(StoryProblem.VideoUnreadable)
            val clipLength = (clip.end - clip.start).coerceIn(0.1, facts.durationSec)
            val initialPart = min(1.0, clipLength / max(facts.durationSec, 0.1))
            val initialFile =
                VideoFile(
                    name = facts.fileName,
                    size = max(1L, (facts.bytes * initialPart).toLong()),
                    mime = facts.mime,
                    duration = clipLength,
                    width = facts.width,
                    height = facts.height,
                )
            var permit =
                when (val answer = uploads.permitVideo(initialFile, UploadKind.StoryVideo)) {
                    is AppResult.Success -> answer.value
                    is AppResult.Failure -> return StoryClipUploadResult.Failed(mapError(answer.error))
                }
            val rules = permit.video ?: return StoryClipUploadResult.Failed(StoryProblem.VideoUploadFailed)
            val isCut = clip.start > 0.05 || clip.end < facts.durationSec - 0.05
            val estimate = (facts.bytes * initialPart).toLong()
            val shrinks = rules.compress || estimate > rules.maxBytes
            val firstWeight = if (shrinks) 0.35f else 0f

            if (shrinks) {
                val small =
                    videoTools.shrink(
                        path = file,
                        rules = VideoShrinkRules(rules.maxBytes, rules.height, rules.bitrateKbps, rules.fps),
                        facts = facts,
                        startSec = if (isCut) clip.start else null,
                        endSec = if (isCut) clip.end else null,
                        onProgress = { onProgress(it * firstWeight) },
                    )
                made += small
                file = small
            } else if (isCut) {
                val cut = videoTools.trim(file, clip.start, clip.end)
                made += cut
                file = cut
            }

            if (file != clip.file) {
                facts = videoTools.inspect(file) ?: return StoryClipUploadResult.Failed(StoryProblem.VideoUnreadable)
                val updatedFile =
                    VideoFile(
                        name = facts.fileName,
                        size = max(1L, facts.bytes),
                        mime = facts.mime,
                        duration = facts.durationSec,
                        width = facts.width,
                        height = facts.height,
                    )
                permit =
                    when (val answer = uploads.permitVideo(updatedFile, UploadKind.StoryVideo)) {
                        is AppResult.Success -> answer.value
                        is AppResult.Failure -> return StoryClipUploadResult.Failed(mapError(answer.error))
                    }
            }
            if (facts.bytes > rules.maxBytes) return StoryClipUploadResult.Failed(StoryProblem.VideoTooLarge)

            return coroutineScope {
                val posterTask =
                    async {
                        val jpeg = posterBytes() ?: videoTools.frame(file, atSeconds = 0.1, maxPixels = 1920) ?: return@async null
                        (uploads.upload(jpeg, UploadKind.Story) as? AppResult.Success)?.value?.id
                    }
                val overlayTask =
                    async {
                        val png = overlayBytes() ?: return@async null
                        (uploads.uploadRaw(png, "image/png", UploadKind.Story) as? AppResult.Success)?.value?.id
                    }
                val uploadedVideo =
                    uploads.uploadFile(
                        path = file,
                        name = facts.fileName,
                        mime = facts.mime,
                        permit = permit,
                        tries = 80,
                        onProgress = { p -> onProgress(firstWeight + p * (0.97f - firstWeight)) },
                    )
                val videoFile =
                    when (uploadedVideo) {
                        is AppResult.Success -> uploadedVideo.value
                        is AppResult.Failure -> {
                            posterTask.cancel()
                            overlayTask.cancel()
                            return@coroutineScope StoryClipUploadResult.Failed(mapError(uploadedVideo.error))
                        }
                    }
                val posterId = posterTask.await() ?: return@coroutineScope StoryClipUploadResult.Failed(StoryProblem.VideoUploadFailed)
                val overlayId = overlayTask.await()
                StoryClipUploadResult.Success(
                    VideoShare(
                        uploadId = videoFile.id,
                        posterUploadId = posterId,
                        width = facts.width,
                        height = facts.height,
                        duration = facts.durationSec,
                        overlayUploadId = overlayId,
                        place = clip.place?.toDomain(),
                    ),
                )
            }
        } catch (failure: VideoFailure) {
            val problem =
                when (failure.problem) {
                    VideoProblem.TooLarge -> StoryProblem.VideoTooLarge
                    VideoProblem.Unreadable -> StoryProblem.VideoUnreadable
                }
            return StoryClipUploadResult.Failed(problem)
        } catch (_: Throwable) {
            return StoryClipUploadResult.Failed(StoryProblem.VideoUploadFailed)
        } finally {
            for (path in made) PlatformMedia.files.deleteFile(path)
        }
    }

    private fun mapError(error: AppError): StoryProblem = when {
        error.isOffline -> StoryProblem.Offline
        else -> StoryProblem.VideoUploadFailed
    }
}
