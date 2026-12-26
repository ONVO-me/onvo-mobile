package me.onvo.composeApp.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.LocalSheetDismiss
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetStyle
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.session.ServerNotice

/** The page as the web view shows it. [onAction] is what the page asks through `window.onvo`: close, showClose, hideClose. */
@Composable
internal expect fun NoticeWebView(
    url: String,
    onAction: (String) -> Unit,
    modifier: Modifier = Modifier,
)

/**
 * A web page of ours that the server shows once. The close button is there at once, after some
 * seconds, or when the page says so. Before that nothing closes the sheet.
 */
@Composable
internal fun PageNotice(
    notice: ServerNotice.WebPage,
    onDismiss: () -> Unit,
) {
    var remaining by remember { mutableIntStateOf(if (notice.closesByPage) 0 else notice.closableAfter.coerceAtLeast(0)) }
    var canClose by remember { mutableStateOf(!notice.closesByPage && remaining == 0) }
    LaunchedEffect(notice.id) {
        if (notice.closesByPage) return@LaunchedEffect
        while (remaining > 0) {
            delay(1_000)
            remaining -= 1
        }
        canClose = true
    }
    OnvoSheet(onDismiss = onDismiss, style = SheetStyle.Tall, canDismiss = canClose) {
        val close = LocalSheetDismiss.current ?: onDismiss
        val control: @Composable (Modifier) -> Unit = { modifier ->
            when {
                canClose ->
                    IconButton(OnvoIcon.Close, tr("common.close"), close, modifier, surface = IconButtonSurface.Glass)
                notice.closesByPage -> Unit
                else -> Countdown(remaining, notice.closableAfter, modifier)
            }
        }
        Column(Modifier.fillMaxSize()) {
            if (notice.showsHeader) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = OnvoSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        notice.title.orEmpty(),
                        style = OnvoTheme.type.headline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    control(Modifier)
                }
            }
            Box(Modifier.weight(1f)) {
                NoticeWebView(
                    url = notice.url,
                    onAction = { action ->
                        when (action) {
                            "close" -> onDismiss()
                            "showClose" -> canClose = true
                            "hideClose" -> canClose = false
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (!notice.showsHeader) control(Modifier.align(Alignment.TopEnd).padding(OnvoSpacing.md))
            }
        }
    }
}

/** The ring fills while the seconds pass. */
@Composable
private fun Countdown(
    remaining: Int,
    total: Int,
    modifier: Modifier,
) {
    Box(modifier.size(44.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
        val done = if (total > 0) (total - remaining).toFloat() / total else 1f
        Canvas(Modifier.size(34.dp)) {
            val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Color.White.copy(alpha = 0.3f), style = stroke)
            drawArc(Color.White, startAngle = -90f, sweepAngle = 360f * done, useCenter = false, style = stroke)
        }
        Text(remaining.toString(), style = OnvoTheme.type.meta, color = Color.White)
    }
}
