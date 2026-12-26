package me.onvo.feature.questions.answer

import me.onvo.domain.session.SessionScopedCache
import me.onvo.shared.tools.compose.ComposerAttachment

/**
 * What is attached to answers that are not published. The texts are on the disk. This lives as
 * long as the app does, because a link or a push can take the sheet away without asking.
 */
class UnsentAttachments : SessionScopedCache {
    private var owner: String? = null
    private val byQuestion = mutableMapOf<String, ComposerAttachment>()

    fun get(
        account: String?,
        question: String,
    ): ComposerAttachment? {
        settle(account)
        return byQuestion[question]
    }

    fun put(
        account: String?,
        question: String,
        attachment: ComposerAttachment?,
    ) {
        settle(account)
        if (attachment == null) byQuestion.remove(question) else byQuestion[question] = attachment
    }

    /** What somebody else began on this device is not for this account. */
    private fun settle(account: String?) {
        if (owner == account) return
        owner = account
        byQuestion.clear()
    }

    override fun clearSession() {
        owner = null
        byQuestion.clear()
    }
}
