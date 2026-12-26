package me.onvo.upload

import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.play.bundles.PackedGame
import me.onvo.play.contract.PlayError
import me.onvo.upload.cdn.CdnException
import me.onvo.upload.cdn.CdnPermit
import me.onvo.upload.cdn.GameCdn
import me.onvo.upload.files.GameFile
import me.onvo.upload.files.ImportException

/** The archive was refused twice, although it was made again. */
internal class UnusableArchive : Exception()

/**
 * Makes a build out of a game with an archive on the CDN. The archive and its key are made once
 * and kept until the build exists, so every further try goes on where the last one ended, and
 * none of them can make a second build.
 */
internal class GameShipment(
    private val files: List<GameFile>,
    private val archive: File,
    private val server: UploadServer,
    private val cdn: GameCdn,
    /** From an earlier launch of the app. */
    packed: PackedGame?,
    /** Remembers the archive, or forgets it, before anything is sent. */
    private val keep: (PackedGame?) -> Unit,
    private val sleep: suspend (Duration) -> Unit,
) {
    private var packed = packed?.takeIf { archive.length() == it.size }

    /** The token inside is asked for again rather than kept while nothing is sent. */
    private var permit: CdnPermit? = null

    /** @param report arrives on any thread. */
    suspend fun send(
        project: String,
        report: (GameUpload.Phase) -> Unit,
    ): Int {
        var packages = 1
        var waits = 0
        // One renewal is always fine, because the token of an earlier try may be hours old.
        var renewedAt = -2L
        while (true) {
            val archived = pack(report)
            val sent = AtomicLong(-1)
            try {
                val permit = permit ?: server.permit(project, archived).orThrow().also { permit = it }
                cdn.transfer(archive, archived.size, permit) { bytes ->
                    sent.set(bytes)
                    // The CDN checks the archive as soon as it has everything, and that is part of this call.
                    report(
                        if (bytes <
                            archived.size
                        ) {
                            GameUpload.Phase.Sending((bytes.toDouble() / archived.size).toFloat())
                        } else {
                            GameUpload.Phase.Verifying
                        },
                    )
                }
                return server.commit(project, archived, permit.uploadId).orThrow().also { forget() }
            } catch (error: CdnException) {
                when {
                    // On a slow connection a token can end several times. Each one has to bring something.
                    error.reason == CdnException.Reason.PermitEnded && sent.get() > renewedAt -> {
                        renewedAt = sent.get()
                        permit = null
                    }
                    error.reason == CdnException.Reason.Unusable -> packages = again(packages)
                    else -> throw error
                }
            } catch (error: ServerException) {
                when {
                    error.error.status == 422 && error.error.says("does not match this project") -> packages = again(packages)
                    error.error.status == 409 && error.error.says("wait for a ready") && waits < 5 -> {
                        waits += 1
                        sleep(1.seconds)
                    }
                    else -> throw error
                }
            }
        }
    }

    /**
     * Nothing is sent for now. The archive stays, because a build may be on its way already and
     * only the same archive finds it again.
     */
    fun pause() {
        permit = null
    }

    private fun again(packages: Int): Int {
        forget()
        if (packages == 2) throw UnusableArchive()
        return packages + 1
    }

    private fun forget() {
        packed = null
        permit = null
        keep(null)
        archive.delete()
    }

    private suspend fun pack(report: (GameUpload.Phase) -> Unit): PackedGame {
        packed?.let { return it }
        report(GameUpload.Phase.Preparing(0f))
        try {
            val made =
                PackedGame.pack(
                    files.map { PackedGame.Source(it.path, it.file) },
                    archive,
                ) { report(GameUpload.Phase.Preparing(it.toFloat())) }
            packed = made
            keep(made)
            return made
        } catch (error: PlayError) {
            throw when (error.code) {
                "storage_full" -> ImportException(ImportProblem.Space, error)
                PlayError.validationFailed.code -> ImportException(ImportProblem.BadPath, error)
                else -> ImportException(ImportProblem.Access, error)
            }
        }
    }
}

/** The server's sentence only helps to choose one of our texts. */
internal fun AppError.says(words: String): Boolean = refusal?.says(words) == true
