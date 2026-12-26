package me.onvo.feature.settings.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import me.onvo.core.format.OnvoFormat
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.ToastCenter
import me.onvo.platform.system.Clipboard
import org.koin.compose.koinInject

/** Letters to the people behind ONVO. Without a mail app the address is copied. */
class ProductMail(
    private val system: SettingsSystem,
    private val clipboard: Clipboard,
    private val toasts: ToastCenter,
) {
    /** With the version and the device at the end, because that is what the answer always asks for. */
    fun askForHelp() = write(SUPPORT, "settings.help.mailSubject", system.app.run { "\n\n\nONVO $name ($build)\n$device" })

    fun askForData() = write(PRIVACY, "settings.about.dataSubject")

    private fun write(
        address: String,
        subject: String,
        body: String? = null,
    ) {
        if (system.writeMail(address, Strings.text(subject), body)) return
        clipboard.copy(address)
        toasts.info(Strings.text("settings.about.emailCopied", "email" to OnvoFormat.leftToRight(address)))
    }

    private companion object {
        const val SUPPORT = "support@onvo.me"
        const val PRIVACY = "privacy@onvo.me"
    }
}

@Composable
fun rememberProductMail(): ProductMail {
    val system = koinInject<SettingsSystem>()
    val clipboard = koinInject<Clipboard>()
    val toasts = LocalToasts.current
    return remember(system, clipboard, toasts) { ProductMail(system, clipboard, toasts) }
}
