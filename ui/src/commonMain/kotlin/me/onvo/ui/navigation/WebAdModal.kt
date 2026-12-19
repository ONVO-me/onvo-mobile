package me.onvo.ui.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nativra.ui.sheet.AdaptiveBottomSheet
import io.github.nativra.ui.sheet.rememberAdaptiveSheetState
import kotlinx.coroutines.delay
import me.onvo.domain.repository.WebModal
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing

/**
 * Server-driven webview modal mirroring `apps/ios/Sources/Features/Common/WebAdModal.swift`.
 *
 * All chrome is server-driven:
 * - Optional 50 dp header bar (`modal.showHeader == true`)
 * - Close button: immediate (default), revealed after circular countdown (`showCloseAfter > 0`),
 *   or controlled by the page via `window.onvo.{close,showClose,hideClose}` (`manualClose == true`)
 * - Interactive swipe / back dismiss stays disabled while `!closeAllowed`
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebAdModal(
    modal: WebModal,
    onPresented: () -> Unit,
    onDismiss: () -> Unit,
) {
    val total = (modal.showCloseAfter ?: 0).coerceAtLeast(0)
    val manual = modal.manualClose == true
    val hasHeader = modal.showHeader == true

    var closeAllowed by remember(modal.id) { mutableStateOf(!manual && total == 0) }
    var remaining by remember(modal.id) { mutableIntStateOf(total) }

    LaunchedEffect(modal.id) {
        onPresented()
        if (!manual && total > 0) {
            while (remaining > 0) {
                delay(1000L)
                remaining -= 1
            }
            closeAllowed = true
        }
    }

    val sheetState =
        rememberAdaptiveSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { target -> closeAllowed || target != SheetValue.Hidden },
        )
    LaunchedEffect(modal.id) { sheetState.show() }

    val handleBridgeAction: (String) -> Unit = { action ->
        when (action) {
            "close" -> onDismiss()
            "showClose" -> closeAllowed = true
            "hideClose" -> closeAllowed = false
        }
    }

    AdaptiveBottomSheet(
        onDismissRequest = {
            if (closeAllowed) onDismiss()
        },
        adaptiveSheetState = sheetState,
        containerColor = OnvoColor.systemBackground,
        dragHandle = null,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = closeAllowed),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.94f),
        ) {
            if (hasHeader) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .background(OnvoColor.secondarySystemBackground)
                                .padding(horizontal = OnvoSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = modal.title.orEmpty(),
                            style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                            color = OnvoColor.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.size(OnvoSpacing.sm))
                        WebAdCloseControl(
                            closeAllowed = closeAllowed,
                            manual = manual,
                            total = total,
                            remaining = remaining,
                            onDismiss = onDismiss,
                        )
                    }
                    PlatformWebAdView(
                        url = modal.url,
                        onBridgeAction = handleBridgeAction,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
            } else {
                PlatformWebAdView(
                    url = modal.url,
                    onBridgeAction = handleBridgeAction,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(OnvoSpacing.md),
                ) {
                    WebAdCloseControl(
                        closeAllowed = closeAllowed,
                        manual = manual,
                        total = total,
                        remaining = remaining,
                        onDismiss = onDismiss,
                    )
                }
            }
        }
    }
}

@Composable
private fun WebAdCloseControl(
    closeAllowed: Boolean,
    manual: Boolean,
    total: Int,
    remaining: Int,
    onDismiss: () -> Unit,
) {
    val closeLabel = tr("stories.close")
    when {
        closeAllowed -> {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .shadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.4f))
                        .clickable(role = Role.Button, onClickLabel = closeLabel, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cancel,
                    contentDescription = closeLabel,
                    tint = Color.White,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        manual -> Unit
        else -> {
            val targetProgress = if (total > 0) (total - remaining).toFloat() / total.toFloat() else 1f
            val animatedProgress by animateFloatAsState(
                targetValue = targetProgress.coerceIn(0f, 1f),
                animationSpec = tween(durationMillis = 250),
                label = "webad_countdown",
            )
            Box(
                modifier =
                    Modifier
                        .size(44.dp)
                        .shadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.4f)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(34.dp)) {
                    val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(color = Color.White.copy(alpha = 0.3f), style = stroke)
                    drawArc(
                        color = Color.White,
                        startAngle = -90f,
                        sweepAngle = animatedProgress * 360f,
                        useCenter = false,
                        style = stroke,
                    )
                }
                Text(
                    text = remaining.toString(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }
    }
}
