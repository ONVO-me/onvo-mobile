package me.onvo.feature.auth.parts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalUriHandler
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.theme.LocalLanguage
import me.onvo.feature.auth.system.MailApp
import me.onvo.platform.system.Clipboard
import org.koin.compose.koinInject

/** What the pages with a code can reach outside of the app. */
@Immutable
class AuthTools(
    /** Null when there is no mail app. */
    val openMail: (() -> Unit)? = null,
    /** Takes the code from the clipboard. */
    val pasteCode: () -> Unit = {},
)

/** @param read takes the code out of a copied text. Null when there is none. */
@Composable
internal fun rememberAuthTools(
    read: (String) -> String?,
    onCode: (String) -> Unit,
): AuthTools {
    val mail = koinInject<MailApp>()
    val clipboard = koinInject<Clipboard>()
    val toasts = LocalToasts.current
    val nothing = Strings.text("auth.code.pasteNothing", LocalLanguage.current)
    val paste by rememberUpdatedState(onCode)
    val find by rememberUpdatedState(read)
    return remember(mail, clipboard, nothing) {
        AuthTools(if (mail.canOpen) mail::open else null) {
            // The system tells the person that the clipboard was read, so it happens only on a tap.
            val code = clipboard.paste()?.let { find(it) }
            if (code == null) toasts.info(nothing) else paste(code)
        }
    }
}

/** A mail to the people who can help with an account. */
@Composable
internal fun rememberSupport(): () -> Unit {
    val clipboard = koinInject<Clipboard>()
    val system = LocalUriHandler.current
    val toasts = LocalToasts.current
    val copied = Strings.text("auth.menu.supportCopied", LocalLanguage.current, mapOf("address" to SUPPORT))
    return remember(clipboard, system, copied) {
        {
            // Without a mail app the address can still be used somewhere else.
            if (runCatching { system.openUri("mailto:$SUPPORT") }.isFailure) {
                clipboard.copy(SUPPORT)
                toasts.info(copied)
            }
        }
    }
}

private const val SUPPORT = "support@onvo.me"
