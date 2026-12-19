package me.onvo.ui.navigation

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VerifyEmailDismissStoreTest {
    @Test
    fun dismissal_is_scoped_per_user_id_and_never_bleeds_across_accounts() {
        val backing = mutableMapOf<String, Boolean>()
        val store =
            KeyedVerifyEmailDismissStore(
                readBool = { backing[it] == true },
                writeBool = { k, v -> backing[k] = v },
            )

        assertFalse(store.isDismissed("user-a"))
        assertFalse(store.isDismissed("user-b"))

        store.dismiss("user-a")

        assertTrue(store.isDismissed("user-a"), "User A dismissed the banner for their own account")
        assertFalse(store.isDismissed("user-b"), "User B must still see the banner (fixes iOS global AppStorage bug)")

        store.reset("user-a")
        assertFalse(store.isDismissed("user-a"))
    }

    @Test
    fun blank_user_id_is_never_persisted_or_dismissed() {
        val backing = mutableMapOf<String, Boolean>()
        val store =
            KeyedVerifyEmailDismissStore(
                readBool = { backing[it] == true },
                writeBool = { k, v -> backing[k] = v },
            )
        store.dismiss("")
        store.dismiss("   ")
        assertFalse(store.isDismissed(""))
        assertTrue(backing.isEmpty())
    }
}
