package me.onvo.shared.tools

/**
 * Small private files for things that are not finished yet. They belong to the person who is
 * signed in, so [deleteAll] runs when the account changes. Not for the main thread.
 */
internal expect object DraftFiles {
    fun read(name: String): String?

    fun write(
        name: String,
        text: String,
    )

    fun delete(name: String)

    fun deleteAll()
}
