package me.onvo.upload

import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.domain.build.ProjectFailure

/** What to say when the server refuses files. Everything that is not about files says [ProjectFailure]. */
internal object StudioProblem {
    fun textKey(error: AppError): String {
        fun says(words: String) = error.refusal?.says(words) == true
        return when {
            error is AppError.Local.DiskFull -> ImportProblem.Space.textKey
            error.status == 413 -> "studio.upload.error.request"
            error.status == 422 && says("MiB") -> ImportProblem.TooLarge.textKey
            error.status == 422 && says("index.html first") -> ImportProblem.NoEntry.textKey
            error.status == 422 && says("does not match this project") -> "studio.upload.lost"
            error.status == 422 && says("relative file paths") -> ImportProblem.BadPath.textKey
            error.status == 422 && says("OnvoGame.mount") -> ImportProblem.NotAGameScript.textKey
            error.status == 422 && says("Invalid game JavaScript") -> "studio.upload.error.script"
            error.status == 503 && says("game file storage") -> "studio.upload.error.storage"
            else -> ProjectFailure.of(error).textKey
        }
    }
}
