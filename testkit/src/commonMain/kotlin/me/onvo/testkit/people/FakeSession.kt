package me.onvo.testkit.people

import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.people.Author
import me.onvo.domain.session.LoginEnding
import me.onvo.domain.session.MemberPermissions
import me.onvo.domain.session.ServerNotice
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore

/** Somebody who is signed in, or a guest without [me]. */
class FakeSession(
    me: Author? = null,
    isPlus: Boolean = false,
) : SessionStore {
    override val state =
        MutableStateFlow(if (me == null) SessionState.Guest else SessionState.Member(me, MemberPermissions(isPlus = isPlus)))
    override val ended = MutableStateFlow<LoginEnding?>(null)
    override val isRegionBlocked = MutableStateFlow(false)
    override val notice = MutableStateFlow<ServerNotice?>(null)
    override val guestAvatarUrl = MutableStateFlow<String?>(null)

    fun signIn(
        me: Author,
        isPlus: Boolean = false,
    ) {
        state.value = SessionState.Member(me, MemberPermissions(isPlus = isPlus))
    }

    override fun lookAround() {
        state.value = SessionState.Guest
    }

    override fun acknowledgeEnding() {
        ended.value = null
    }

    override fun dismissNotice(id: String) {
        notice.value = null
    }

    override suspend fun refresh(): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun checkRegion(): EmptyResult<AppError> = AppResult.success(Unit)
}
