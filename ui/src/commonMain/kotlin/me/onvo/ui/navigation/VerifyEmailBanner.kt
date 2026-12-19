package me.onvo.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.theme.GlassVariant
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.onvoGlass

/**
 * Per-user dismissal persistence for [VerifyEmailBanner].
 *
 * Fixes iOS bug where `@AppStorage("onvo_verify_dismissed")` stored a single global boolean so
 * dismissing on one account permanently hid the banner for every subsequent account on the device.
 */
interface VerifyEmailDismissStore {
    fun isDismissed(userId: String): Boolean

    fun dismiss(userId: String)

    fun reset(userId: String)
}

/** Key-value backed [VerifyEmailDismissStore] scoped to `onvo_verify_dismissed_<userId>`. */
class KeyedVerifyEmailDismissStore(
    private val readBool: (key: String) -> Boolean,
    private val writeBool: (key: String, value: Boolean) -> Unit,
) : VerifyEmailDismissStore {
    override fun isDismissed(userId: String): Boolean =
        userId.isNotBlank() && readBool(storageKey(userId))

    override fun dismiss(userId: String) {
        if (userId.isNotBlank()) writeBool(storageKey(userId), true)
    }

    override fun reset(userId: String) {
        if (userId.isNotBlank()) writeBool(storageKey(userId), false)
    }

    companion object {
        fun storageKey(userId: String): String = "onvo_verify_dismissed_$userId"
    }
}

/** Process-local fallback [VerifyEmailDismissStore] for tests and previews. */
class InMemoryVerifyEmailDismissStore : VerifyEmailDismissStore {
    private val dismissedUsers = mutableSetOf<String>()

    override fun isDismissed(userId: String): Boolean = userId in dismissedUsers

    override fun dismiss(userId: String) {
        if (userId.isNotBlank()) dismissedUsers.add(userId)
    }

    override fun reset(userId: String) {
        dismissedUsers.remove(userId)
    }
}

/**
 * Email-verification nudge placed atop the signed-in shell above the tabs (never overlaid as a
 * safe-area inset over the tab navigation bar). Mirrors `apps/ios/Sources/Features/Shell/VerifyEmailBanner.swift`.
 */
@Composable
fun VerifyEmailBanner(
    onResend: suspend () -> EmptyResult<AppError>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }

    val titleKey = if (sent) "verifyBanner.sentTitle" else "verifyBanner.title"
    val bodyKey = if (sent) "verifyBanner.sentBody" else "verifyBanner.text"
    val dismissLabel = tr("verifyBanner.dismiss")
    val resendLabel = tr(if (sending) "verifyBanner.resendPending" else "verifyBanner.resend")

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.md)
                .padding(top = OnvoSpacing.xs),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onvoGlass(
                        variant = GlassVariant.Regular,
                        shape = RoundedCornerShape(OnvoRadius.xxl),
                    )
                    .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.md),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(OnvoRadius.md))
                        .background(OnvoColor.brand.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (sent) Icons.Rounded.Verified else Icons.Rounded.MarkEmailUnread,
                    contentDescription = null,
                    tint = if (sent) OnvoColor.green else OnvoColor.brand,
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                AnimatedContent(targetState = titleKey, label = "verify_title") { key ->
                    Text(
                        text = tr(key),
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.label,
                    )
                }
                Text(
                    text = tr(bodyKey),
                    style = OnvoFont.footnote,
                    color = OnvoColor.secondaryLabel,
                )

                if (!sent) {
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = {
                            if (sending) return@Button
                            sending = true
                            scope.launch {
                                when (val result = onResend()) {
                                    is AppResult.Success -> sent = true
                                    is AppResult.Failure -> {
                                        val msg = result.error.userMessage()
                                        ToastCenter.error(msg ?: trNow("verifyBanner.error"))
                                    }
                                }
                                sending = false
                            }
                        },
                        enabled = !sending,
                        shape = RoundedCornerShape(OnvoRadius.md),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = OnvoColor.brand,
                                contentColor = Color.White,
                            ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(32.dp),
                    ) {
                        Text(
                            text = resendLabel,
                            style = OnvoFont.footnote.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                }
            }

            Box(
                modifier =
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(OnvoColor.label.copy(alpha = 0.08f))
                        .clickable(role = Role.Button, onClickLabel = dismissLabel, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = dismissLabel,
                    tint = OnvoColor.secondaryLabel,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    }
}

private fun AppError.userMessage(): String? =
    when (this) {
        is AppError.Network.Conflict -> message?.takeIf { it.isNotBlank() }
        is AppError.Network.ClientError -> body?.takeIf { it.isNotBlank() && !it.trimStart().startsWith("{") }
        else -> cause?.message?.takeIf { it.isNotBlank() }
    }
