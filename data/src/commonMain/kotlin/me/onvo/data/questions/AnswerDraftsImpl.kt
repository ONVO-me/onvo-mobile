package me.onvo.data.questions

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import me.onvo.data.api.ApiJson
import me.onvo.data.session.AccountFile
import me.onvo.data.session.LoginScope
import me.onvo.domain.questions.AnswerDrafts

internal class AnswerDraftsImpl(
    private val login: LoginScope,
    private val file: AccountFile,
) : AnswerDrafts {
    private val lock = Mutex()
    private var texts: Map<String, String>? = null

    override suspend fun text(questionId: String): String? = lock.withLock { all()[questionId] }

    override suspend fun save(
        questionId: String,
        text: String,
    ) = lock.withLock {
        val old = all()
        val all = if (text.isBlank()) old - questionId else old + (questionId to text)
        if (all == old) return
        // The oldest questions go first. This is more than anybody has open.
        val next = if (all.size > LIMIT) all - all.keys.minBy { it.toLongOrNull() ?: 0 } else all
        texts = next
        val account = login.account ?: return
        file.write(account, if (next.isEmpty()) null else ApiJson.encodeToString(next))
    }

    /** What another account left on this device goes, also when nobody opens the inbox. */
    suspend fun open() = lock.withLock {
        if (login.hasSignedOut) file.clear() else all()
        Unit
    }

    private suspend fun all(): Map<String, String> = texts ?: read().also { texts = it }

    private suspend fun read(): Map<String, String> {
        val text = login.account?.let { file.open(it) } ?: return emptyMap()
        return try {
            ApiJson.decodeFromString<Map<String, String>>(text)
        } catch (_: IllegalArgumentException) {
            emptyMap()
        }
    }

    private companion object {
        const val LIMIT = 60
    }
}
