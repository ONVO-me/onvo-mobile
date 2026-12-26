package me.onvo.feature.notifications.push

import android.content.Context
import android.graphics.Bitmap
import androidx.core.app.Person
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * Chats as the system knows them. They give an alert its place among the conversations, and stand
 * behind a long press on the app icon and in the share sheet.
 */
internal class ChatShortcuts(
    private val context: Context,
    private val intents: AlertIntents,
) {
    fun remember(
        tag: String,
        title: String,
        talk: Talk,
        payload: Map<String, String>,
        face: Bitmap,
    ): ShortcutInfoCompat? {
        // The shortcut outlives the message, so it opens the chat at its end.
        val intent = intents.open(payload - "target_id" - "message_id") ?: return null
        val icon = IconCompat.createWithAdaptiveBitmap(AlertFaces.padded(face))
        val shortcut =
            ShortcutInfoCompat
                .Builder(context, tag)
                .setShortLabel(title)
                .setLongLabel(title)
                .setIcon(icon)
                .setIntent(intent)
                .setLongLived(true)
                .setIsConversation()
                .setLocusId(LocusIdCompat(tag))
                .setCategories(setOf(SHARE_CATEGORY))
                .apply {
                    if (talk.groupName == null) {
                        setPerson(
                            Person
                                .Builder()
                                .setKey(talk.personId)
                                .setName(title)
                                .setIcon(icon)
                                .build(),
                        )
                    }
                }.build()
        try {
            ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
            // One on the home screen was switched off when somebody signed out.
            ShortcutManagerCompat.enableShortcuts(context, listOf(shortcut))
        } catch (_: IllegalStateException) {
            // The phone was not unlocked since it started. The alert works without it.
        }
        return shortcut
    }

    fun clear() {
        ShortcutManagerCompat.removeAllDynamicShortcuts(context)
        val rest =
            ShortcutManagerCompat
                .getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_CACHED or ShortcutManagerCompat.FLAG_MATCH_PINNED)
                .map { it.id }
                .filter { AlertTags.chat(it) != null }
        if (rest.isEmpty()) return
        ShortcutManagerCompat.removeLongLivedShortcuts(context, rest)
        // The ones on the home screen belong to the person and can only be switched off.
        ShortcutManagerCompat.disableShortcuts(context, rest, null)
    }

    companion object {
        /** An entry with this category in the share targets of the app offers these chats. */
        const val SHARE_CATEGORY = "me.onvo.category.CHAT"
    }
}
