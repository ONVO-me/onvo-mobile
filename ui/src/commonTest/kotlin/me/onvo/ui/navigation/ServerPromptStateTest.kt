package me.onvo.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import me.onvo.domain.repository.AppDialog
import me.onvo.domain.repository.AppStatus
import me.onvo.domain.repository.StatusUser
import me.onvo.domain.repository.WebModal

class ServerPromptStateTest {
    private fun statusWith(
        webModal: WebModal? = null,
        dialog: AppDialog? = null,
    ): AppStatus =
        AppStatus(
            user = StatusUser(id = "42", username = "maya"),
            webModal = webModal,
            dialog = dialog,
        )

    @Test
    fun evaluates_once_per_app_open_and_resets_after_background() {
        val state = ServerPromptState()
        val modal = WebModal(id = "wm-1", url = "https://onvo.me/promo", showCloseAfter = 3)
        val dialog = AppDialog(id = "dlg-1", title = "Update", body = "New version", buttonLabel = "Update", buttonUrl = "https://onvo.me")

        state.evaluate(statusWith(webModal = modal, dialog = dialog))
        assertEquals(modal, state.activeWebModal)
        assertEquals(dialog, state.activeDialog)

        // Dismiss within the same open — re-evaluating must NOT re-open during the same open.
        state.dismissWebModal()
        state.dismissDialog()
        state.evaluate(statusWith(webModal = modal, dialog = dialog))
        assertNull(state.activeWebModal)
        assertNull(state.activeDialog)

        // Backgrounding resets the once-per-open guard for the next foreground.
        state.onAppBackgrounded()
        state.evaluate(statusWith(webModal = modal, dialog = dialog))
        assertEquals(modal, state.activeWebModal)
        assertEquals(dialog, state.activeDialog)
    }

    @Test
    fun rejects_unsafe_web_modal_urls_without_consuming_open_budget() {
        val state = ServerPromptState()
        val unsafe = WebModal(id = "wm-bad", url = "javascript:alert(1)")
        state.evaluate(statusWith(webModal = unsafe))
        assertNull(state.activeWebModal)

        val valid = WebModal(id = "wm-ok", url = "https://onvo.me/ad")
        state.evaluate(statusWith(webModal = valid))
        assertEquals(valid, state.activeWebModal)
    }

    @Test
    fun acks_each_prompt_id_once_per_session_until_session_reset() {
        val state = ServerPromptState()
        assertTrue(state.consumeWebModalAck("wm-1"))
        assertFalse(state.consumeWebModalAck("wm-1"))
        assertTrue(state.consumeDialogAck("dlg-1"))
        assertFalse(state.consumeDialogAck("dlg-1"))

        state.resetForSession()
        assertTrue(state.consumeWebModalAck("wm-1"))
        assertTrue(state.consumeDialogAck("dlg-1"))
    }
}
