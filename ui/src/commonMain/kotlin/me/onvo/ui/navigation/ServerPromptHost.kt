package me.onvo.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nativra.ui.dialog.AdaptiveAlertDialog
import io.github.nativra.ui.dialog.uikit.AlertDialogIosActionStyle
import kotlinx.coroutines.launch
import me.onvo.domain.repository.AppDialog
import me.onvo.domain.repository.AppStatus
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.repository.WebModal
import me.onvo.platform.system.InAppBrowser
import me.onvo.ui.common.tr
import org.koin.compose.koinInject

/**
 * Pure state machine for server-driven prompts (`webModal` + `dialog`) delivered via
 * `GET /v3/auth/status`.
 *
 * Mirrors iOS `AppShell.swift` + `mainsa` `ServerPromptController` hardening:
 * - Each prompt type is considered at most ONCE per app open (launch or return from background).
 * - Only valid `http://` / `https://` URLs are accepted for [WebModal.url] and [AppDialog.buttonUrl].
 * - Seen acknowledgements (`POST webviews/{id}/seen`, `POST dialogs/{id}/seen`) fire only once a
 *   prompt actually mounts for presentation (never prematurely when skipped/blocked).
 */
@Stable
class ServerPromptState {
    var activeWebModal: WebModal? by mutableStateOf(null)
        private set

    var activeDialog: AppDialog? by mutableStateOf(null)
        private set

    private var consideredWebModalThisOpen = false
    private var consideredDialogThisOpen = false
    private val acknowledgedWebModals = mutableSetOf<String>()
    private val acknowledgedDialogs = mutableSetOf<String>()

    fun evaluate(status: AppStatus?) {
        val modal = status?.webModal
        if (!consideredWebModalThisOpen && activeWebModal == null && modal != null && isSafeHttpUrl(modal.url)) {
            consideredWebModalThisOpen = true
            activeWebModal = modal
        }

        val dialog = status?.dialog
        if (!consideredDialogThisOpen && activeDialog == null && dialog != null) {
            consideredDialogThisOpen = true
            activeDialog = dialog
        }
    }

    /** Returns `true` on the first presentation of [id] in this session so caller acks `seen`. */
    fun consumeWebModalAck(id: String): Boolean = acknowledgedWebModals.add(id)

    /** Returns `true` on the first presentation of [id] in this session so caller acks `seen`. */
    fun consumeDialogAck(id: String): Boolean = acknowledgedDialogs.add(id)

    fun dismissWebModal() {
        activeWebModal = null
    }

    fun dismissDialog() {
        activeDialog = null
    }

    /** Called on app background (`ON_STOP`) so the next foreground counts as a fresh open. */
    fun onAppBackgrounded() {
        consideredWebModalThisOpen = false
        consideredDialogThisOpen = false
    }

    /** Reset everything when the signed-in session ends or switches accounts. */
    fun resetForSession() {
        activeWebModal = null
        activeDialog = null
        consideredWebModalThisOpen = false
        consideredDialogThisOpen = false
        acknowledgedWebModals.clear()
        acknowledgedDialogs.clear()
    }

    companion object {
        fun isSafeHttpUrl(raw: String?): Boolean {
            if (raw.isNullOrBlank()) return false
            val trimmed = raw.trim()
            return (trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true)) &&
                trimmed.length > 8 &&
                !trimmed.any { it.isWhitespace() }
        }
    }
}

/**
 * Mounts the server-driven [WebAdModal] and native [AdaptiveAlertDialog] driven by
 * [StatusRepository.status], resetting the per-open guard on background/foreground transitions.
 */
@Composable
fun ServerPromptHost(
    status: AppStatus?,
    statusRepository: StatusRepository = koinInject(),
    inAppBrowser: InAppBrowser = koinInject(),
) {
    val state = remember { ServerPromptState() }
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(status?.webModal, status?.dialog) {
        state.evaluate(status)
    }

    DisposableEffect(lifecycleOwner, status) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> state.evaluate(status)
                    Lifecycle.Event.ON_STOP -> state.onAppBackgrounded()
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    state.activeWebModal?.let { modal ->
        WebAdModal(
            modal = modal,
            onPresented = {
                if (state.consumeWebModalAck(modal.id)) {
                    scope.launch { statusRepository.markWebviewSeen(modal.id) }
                }
            },
            onDismiss = { state.dismissWebModal() },
        )
    }

    state.activeDialog?.let { dialog ->
        LaunchedEffect(dialog.id) {
            if (state.consumeDialogAck(dialog.id)) {
                statusRepository.markDialogSeen(dialog.id)
            }
        }
        val safeUrl = dialog.buttonUrl?.trim()?.takeIf { ServerPromptState.isSafeHttpUrl(it) }
        val isDismissible = dialog.dismissible != false
        val confirmLabel =
            dialog.buttonLabel?.takeIf { it.isNotBlank() }
                ?: tr(if (safeUrl != null) "serverPrompts.open" else "serverPrompts.ok")
        val dismissLabel = if (isDismissible) tr("confirm.cancel") else null

        AdaptiveAlertDialog(
            onConfirm = {
                if (safeUrl != null) {
                    inAppBrowser.open(safeUrl)
                }
                if (isDismissible) {
                    state.dismissDialog()
                }
            },
            onDismiss = {
                if (isDismissible) {
                    state.dismissDialog()
                }
            },
            confirmText = confirmLabel,
            dismissText = dismissLabel,
            title = dialog.title.orEmpty(),
            text = dialog.body.orEmpty(),
            iosConfirmButtonStyle = AlertDialogIosActionStyle.Default,
            iosDismissButtonStyle = AlertDialogIosActionStyle.Cancel,
            iosConfirmButtonIsPreferred = true,
            properties =
                DialogProperties(
                    dismissOnBackPress = isDismissible,
                    dismissOnClickOutside = isDismissible,
                ),
        )
    }
}
