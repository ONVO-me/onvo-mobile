package me.onvo.ui.feature.qr

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.navigation.AdaptiveTopBar
import io.github.nativra.ui.navigation.UIKitUIBarButtonItem
import io.github.nativra.ui.uikit.UIKitImage
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.repository.MessagingRepository
import me.onvo.domain.repository.UserRepository
import me.onvo.platform.system.Clipboard
import me.onvo.platform.system.ShareSheet
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoGlassButton
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.koinInject

/**
 * "Your onvo link" screen (iOS `OnvoLinkView.swift` parity).
 *
 * Fixes iOS bugs #24 & #25:
 * - QR code is generated ONCE per `link` via `rememberQrCodePainter(link)` instead of rebuilding a
 *   `CIContext` on every render.
 * - Self-test question uses localized `id.testBody`, and on network/API failure re-enables the
 *   button and toasts the error instead of locking disabled permanently.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalNativraUiApi::class)
@Composable
fun OnvoLinkRoot(
    onBack: () -> Unit,
    userRepository: UserRepository = koinInject(),
    messagingRepository: MessagingRepository = koinInject(),
    dispatchers: DispatcherProvider = koinInject(),
    shareSheet: ShareSheet = koinInject(),
    clipboard: Clipboard = koinInject(),
) {
    val currentUser by userRepository.currentUser.collectAsStateWithLifecycle(initialValue = null)
    val username = currentUser?.user?.username.orEmpty()
    val link = remember(username) { if (username.isNotBlank()) "https://onvo.me/$username" else "" }
    val displayLink = remember(link) { link.removePrefix("https://") }
    // Generated ONCE for a given link (rememberQrCodePainter keys its QR matrix on `data`).
    val qrPainter = if (link.isNotBlank()) rememberQrCodePainter(link) else null

    var copied by remember(link) { mutableStateOf(false) }
    var testSending by remember(link) { mutableStateOf(false) }
    var testSent by remember(link) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val title = tr("id.title")
    val backLabel = tr("common.back")

    Scaffold(
        containerColor = OnvoColor.systemGroupedBackground,
        topBar = {
            AdaptiveTopBar(
                title = {
                    Text(
                        text = title,
                        style = OnvoFont.headline,
                        color = OnvoColor.label,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = backLabel,
                            tint = OnvoColor.label,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = OnvoColor.systemGroupedBackground),
                iosTitle = title,
                iosLeadingItems =
                    listOf(
                        UIKitUIBarButtonItem.image(
                            image = UIKitImage.SystemName("chevron.backward"),
                            onClick = onBack,
                        ),
                    ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(OnvoSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
        ) {
            Text(
                text = tr("id.description"),
                style = OnvoFont.subheadline,
                color = OnvoColor.secondaryLabel,
                textAlign = TextAlign.Center,
            )

            if (qrPainter != null) {
                Box(
                    modifier =
                        Modifier
                            .background(Color.White, RoundedCornerShape(OnvoRadius.xl))
                            .padding(OnvoSpacing.md),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = qrPainter,
                        contentDescription = title,
                        modifier = Modifier.size(220.dp),
                    )
                }
            }

            if (displayLink.isNotBlank()) {
                Text(
                    text = displayLink,
                    style = OnvoFont.callout.copy(fontWeight = FontWeight.SemiBold),
                    color = OnvoColor.brand,
                    textAlign = TextAlign.Center,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                OnvoGlassButton(
                    onClick = {
                        if (link.isNotBlank()) {
                            clipboard.copy(link)
                            copied = true
                        }
                    },
                    enabled = link.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = tr(if (copied) "id.copied" else "id.copy"),
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.Medium),
                    )
                }

                OnvoGlassButton(
                    onClick = {
                        if (link.isNotBlank()) {
                            scope.launch { shareSheet.shareUrl(link) }
                        }
                    },
                    enabled = link.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.IosShare,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = tr("id.share"),
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.Medium),
                    )
                }
            }

            TextButton(
                onClick = {
                    if (testSending || testSent || username.isBlank()) return@TextButton
                    testSending = true
                    scope.launch {
                        val body = trNow("id.testBody")
                        val result =
                            withContext(dispatchers.io) {
                                messagingRepository.sendQuestion(
                                    recipient = username,
                                    content = PostContent.Text(body),
                                    anonymous = true,
                                )
                            }
                        testSending = false
                        result
                            .onSuccess {
                                testSent = true
                            }.onFailure { err ->
                                // Re-enable button on failure (fixes iOS bug #24) and surface toast.
                                testSent = false
                                ToastCenter.error(err.toToastMessage())
                            }
                    }
                },
                enabled = !testSending && !testSent && username.isNotBlank(),
                modifier = Modifier.padding(top = OnvoSpacing.sm),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = tr(if (testSent) "id.testSent" else "id.testSend"),
                    style = OnvoFont.subheadline.copy(fontWeight = FontWeight.Medium),
                )
            }

            Spacer(Modifier.height(OnvoSpacing.lg))
        }
    }
}

private fun AppError.toToastMessage(): String =
    when (this) {
        is AppError.Network.ClientError -> body?.takeIf { it.isNotBlank() } ?: trNow("toast.networkError")
        is AppError.Network.Conflict -> message?.takeIf { it.isNotBlank() } ?: trNow("toast.networkError")
        else -> trNow("toast.networkError")
    }
