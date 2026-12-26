package me.onvo.feature.chat.messages

import kotlin.test.Test
import kotlin.test.assertEquals

class ReplyPullTest {
    @Test
    fun theMessageFollowsTheFingerAndThenHoldsBack() {
        assertEquals(0f, ReplyPull.offset(-20f))
        assertEquals(30f, ReplyPull.offset(30f))
        assertEquals(68f, ReplyPull.offset(108f))
    }
}
