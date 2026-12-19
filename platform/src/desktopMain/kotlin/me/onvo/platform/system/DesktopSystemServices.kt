package me.onvo.platform.system

import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.net.URI
import java.util.concurrent.atomic.AtomicReference
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DesktopHaptics : Haptics {
    override fun light() = Unit

    override fun medium() = Unit

    override fun heavy() = Unit

    override fun selection() = Unit

    override fun success() = Unit

    override fun warning() = Unit

    override fun error() = Unit
}

class DesktopClipboard : Clipboard {
    override fun copy(text: String) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }

    override fun paste(): String? = try {
        Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
    } catch (t: Throwable) {
        null
    }
}

class DesktopShareSheet : ShareSheet {
    // M45: Desktop has no native share sheet — the only meaningful action is copying to the system
    // clipboard. The returned Boolean therefore reflects whether the COPY succeeded (guarded; the
    // clipboard call can throw e.g. HeadlessException / IllegalStateException), not a fictitious
    // native share. Callers currently treat it as "the content is now shareable from the clipboard".
    override suspend fun shareText(
        text: String,
        subject: String?,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        }.isSuccess
    }

    override suspend fun shareUrl(
        url: String,
        subject: String?,
    ): Boolean = shareText(url, subject)

    override suspend fun shareImage(
        imagePath: String,
        mimeType: String,
    ): Boolean = false
}

class DesktopImagePicker : ImagePicker {
    // M45: JFileChooser is a Swing component and MUST be driven on the Event Dispatch Thread.
    // Run it via SwingUtilities.invokeAndWait on Dispatchers.IO so (a) Swing threading is correct
    // and (b) the modal dialog blocks an IO thread, never the caller's (UI/Main) dispatcher.
    override suspend fun pickFromGallery(): String? = withContext(Dispatchers.IO) {
        val result = AtomicReference<String?>(null)
        SwingUtilities.invokeAndWait {
            val chooser =
                JFileChooser().apply {
                    fileFilter = FileNameExtensionFilter("Images", "png", "jpg", "jpeg", "webp", "gif")
                }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                result.set(chooser.selectedFile.absolutePath)
            }
        }
        result.get()
    }

    override suspend fun pickFromCamera(): String? = null
}

class DesktopBiometricAuth : BiometricAuth {
    override suspend fun canAuthenticate(): Boolean = false

    override suspend fun authenticate(reason: String): BiometricResult = BiometricResult.NotAvailable
}

class DesktopDeepLinkHandler : DeepLinkHandler {
    override fun isEnabled(): Boolean = false
}

class DesktopInAppBrowser : InAppBrowser {
    override fun open(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return false
        return runCatching {
            if (!Desktop.isDesktopSupported()) return@runCatching false
            Desktop.getDesktop().browse(uri)
            true
        }.getOrDefault(false)
    }
}

class DesktopTrackingPermission : TrackingPermission {
    override suspend fun requestIfNeeded(): TrackingStatus = TrackingStatus.NotApplicable
}

actual class HapticsFactory {
    actual fun create(): Haptics = DesktopHaptics()
}

actual class ClipboardFactory {
    actual fun create(): Clipboard = DesktopClipboard()
}

actual class ShareSheetFactory {
    actual fun create(): ShareSheet = DesktopShareSheet()
}

actual class ImagePickerFactory {
    actual fun create(): ImagePicker = DesktopImagePicker()
}

actual class BiometricAuthFactory {
    actual fun create(): BiometricAuth = DesktopBiometricAuth()
}

actual class DeepLinkHandlerFactory {
    actual fun create(): DeepLinkHandler = DesktopDeepLinkHandler()
}

class DesktopGallerySaver : GallerySaver {
    override suspend fun savePng(
        bytes: ByteArray,
        fileName: String,
    ): String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            val home = System.getProperty("user.home").orEmpty()
            val downloads = java.io.File(home, "Downloads")
            val dir = if (downloads.isDirectory) downloads else java.io.File(home)
            val safe = fileName.ifBlank { "onvo-qr" }.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val name = if (safe.endsWith(".png", ignoreCase = true)) safe else "$safe.png"
            val out = java.io.File(dir, name)
            out.writeBytes(bytes)
            out.absolutePath
        } catch (t: Throwable) {
            null
        }
    }
}

actual class GallerySaverFactory {
    actual fun create(): GallerySaver = DesktopGallerySaver()
}

actual class InAppBrowserFactory {
    actual fun create(): InAppBrowser = DesktopInAppBrowser()
}

actual class TrackingPermissionFactory {
    actual fun create(): TrackingPermission = DesktopTrackingPermission()
}
