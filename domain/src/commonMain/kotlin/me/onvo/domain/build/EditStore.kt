package me.onvo.domain.build

/**
 * Keeps edits and the pictures picked for them on this phone until they are saved, so that nothing
 * typed is lost when the app ends. Every account has its own place.
 */
interface EditStore {
    /** Null when there is nothing worth keeping. */
    suspend fun load(account: String, game: String): ProjectEdits?

    suspend fun save(account: String, edits: ProjectEdits)

    /** The edits are taken back. The pictures stay, because an Undo may still ask for them. */
    suspend fun forget(account: String, game: String)

    /** Returns the name for [Artwork.Source.Picked], or null when the disk is full. */
    suspend fun add(account: String, game: String, picture: ByteArray): String?

    suspend fun read(account: String, game: String, file: String): ByteArray?

    /** The address of a picture for the image loader. */
    fun picture(account: String, game: String, file: String): String

    suspend fun remove(account: String, game: String)

    /**
     * Everything that waits here, for the marks in the list. Removes what nobody can need any
     * more, so call it only before a page is open.
     */
    suspend fun all(account: String): List<ProjectEdits>

    /** The next person on this phone gets nothing of the last one. Null keeps nobody. */
    suspend fun keepOnly(account: String?)
}
