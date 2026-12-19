package me.onvo.ui.feature.messages

import androidx.compose.runtime.Composable
import me.onvo.ui.feature.dms.DirectMessagesRoot as NewDirectMessagesRoot
import me.onvo.ui.feature.dms.DirectThreadRoot as NewDirectThreadRoot

@Deprecated(
    message = "Moved to me.onvo.ui.feature.dms.DirectMessagesRoot",
    replaceWith = ReplaceWith("DirectMessagesRoot(onBack, onOpen)", "me.onvo.ui.feature.dms.DirectMessagesRoot"),
)
@Composable
fun DirectMessagesRoot(
    onBack: () -> Unit,
    onOpen: (String, String) -> Unit,
) {
    NewDirectMessagesRoot(
        onBack = onBack,
        onOpenThread = onOpen,
    )
}

@Deprecated(
    message = "Moved to me.onvo.ui.feature.dms.DirectThreadRoot",
    replaceWith = ReplaceWith(
        "DirectThreadRoot(userId, username, onBack, { onProfile() })",
        "me.onvo.ui.feature.dms.DirectThreadRoot",
    ),
)
@Composable
fun DirectThreadRoot(
    userId: String,
    username: String?,
    onBack: () -> Unit,
    onProfile: () -> Unit,
) {
    NewDirectThreadRoot(
        userId = userId,
        username = username,
        onBack = onBack,
        onOpenProfile = { onProfile() },
    )
}
