package me.onvo.upload

import me.onvo.core.error.AppError
import me.onvo.core.error.Refusal
import me.onvo.core.result.AppResult
import me.onvo.play.bundles.PackedGame
import me.onvo.upload.cdn.CdnPermit

/** The part of the API that an upload talks to, for one project with one version. */
class ScriptedServer(
    private val cdn: ScriptedCdn,
) : UploadServer {
    enum class Call { Create, Cover, Permit, Commit }

    private val troubles = HashMap<Call, ArrayDeque<Pair<AppError, Boolean>>>()
    private val builds = LinkedHashMap<String, Int>()
    val calls = ArrayList<Call>()
    val created = ArrayList<UploadTarget.NewGame>()
    val keys = ArrayList<String>()
    var exists = true
    var latest = 1

    /** @param works the request does its work, and only the answer gets lost. */
    fun next(
        call: Call,
        error: AppError,
        works: Boolean = false,
    ) {
        troubles.getOrPut(call) { ArrayDeque() } += error to works
    }

    private fun <T> answer(
        call: Call,
        work: () -> T,
    ): AppResult<T, AppError> {
        calls += call
        val (error, works) =
            troubles[call]?.removeFirstOrNull()
                ?: return if (exists || call == Call.Create) AppResult.success(work()) else AppResult.failure(refusal(404))
        if (works) work()
        return AppResult.failure(error)
    }

    override suspend fun create(target: UploadTarget.NewGame) = answer(Call.Create) {
        if (target.id !in created.map { it.id }) created += target
        exists = true
    }

    val covers = ArrayList<ByteArray>()

    override suspend fun setCover(
        game: String,
        picture: ByteArray,
    ) = answer(Call.Cover) { covers += picture }

    override suspend fun permit(
        game: String,
        archive: PackedGame,
    ): AppResult<CdnPermit, AppError> = answer(Call.Permit) { cdn.permit(archive.sha256, archive.size) }

    override suspend fun commit(
        game: String,
        archive: PackedGame,
        uploadId: String,
    ): AppResult<Int, AppError> {
        if (!cdn.holds(uploadId, archive.sha256)) return AppResult.failure(refusal(409, "Wait for a ready game upload before staging."))
        return answer(Call.Commit) {
            keys += archive.key
            builds.getOrPut(archive.sha256) { ++latest }
        }
    }

    companion object {
        fun refusal(
            status: Int,
            words: String = "No",
        ): AppError {
            val refusal = Refusal(status, "refused", words)
            return when (status) {
                409 -> AppError.Network.Conflict(words, refusal = refusal)
                429 -> AppError.Network.RateLimited(refusal = refusal)
                in 500..599 -> AppError.Network.ServerError(status, refusal = refusal)
                else -> AppError.Network.ClientError(status, refusal = refusal)
            }
        }
    }
}
