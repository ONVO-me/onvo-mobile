package me.onvo.upload.files

import java.io.IOException
import me.onvo.upload.ImportProblem
import me.onvo.upload.ImportRefusal

class ImportException(
    val refusal: ImportRefusal,
    cause: Throwable? = null,
) : IOException(refusal.problem.name, cause) {
    constructor(problem: ImportProblem, cause: Throwable? = null) : this(ImportRefusal(problem), cause)

    val problem: ImportProblem get() = refusal.problem

    companion object {
        /** After a failure while copying, unpacking or packing. */
        fun of(error: Throwable): ImportException =
            error as? ImportException ?: ImportException(if (isFull(error)) ImportProblem.Space else ImportProblem.Access, error)

        /** Java has no type for a full disk. The words come from the system and are not translated. */
        fun isFull(error: Throwable): Boolean = generateSequence(error) { it.cause }.take(6).any { cause ->
            val words = cause.message.orEmpty()
            "ENOSPC" in words || "EDQUOT" in words || "No space left" in words || "Disk quota" in words
        }
    }
}
