package me.onvo.upload

/** Why files can not become a build. Each case has a text of its own. */
enum class ImportProblem(
    name: String,
) {
    /** Too many files, or too large after unpacking. */
    TooLarge("tooLarge"),
    BadPath("badPath"),
    NotAGameScript("notAGameScript"),
    BadArchive("badArchive"),
    UnsupportedFile("unsupportedFile"),
    NoEntry("noEntry"),
    EntryIsNotHTML("entryIsNotHTML"),

    /** The file could not be read, for example because it is still in a cloud. */
    Access("access"),

    /** The phone is full. */
    Space("space"),
    ;

    val textKey: String = "studio.upload.error.$name"
}

/** A page the game may start with, for a selection where that is not clear. */
data class EntryChoice(
    /** Relative to the selection, such as `dist/index.html`. */
    val path: String,
    /** The page and everything beside and below it. */
    val files: Int,
    val bytes: Long,
)

/** What the check found, with enough about it to say how to fix it. */
data class ImportRefusal(
    val problem: ImportProblem,
    /** Pages that would work. Choosing one solves the problem. */
    val choices: List<EntryChoice> = emptyList(),
    /** Some of the names that are not allowed. */
    val names: List<String> = emptyList(),
    /** What was selected, when it was too much. */
    val files: Int? = null,
    val bytes: Long? = null,
)
