package me.onvo.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.onvo.ui.theme.GlassVariant
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.onvoGlass

enum class ToastStyle {
    Error,
    Success,
    Info,
}

@Immutable
data class ToastMessage(
    val id: Long,
    val message: String,
    val style: ToastStyle,
    val title: String? = null,
)

/**
 * App-wide toast/alert dispatcher mirroring iOS `ToastCenter`.
 *
 * Unlike the iOS `UIAlertController` hack for every toast, [OnvoToastHost] presents:
 * - [ToastStyle.Success] / [ToastStyle.Info] as a non-blocking Liquid Glass snackbar capsule
 * - [ToastStyle.Error] as a native alert dialog (upgraded to Nativra `AdaptiveAlertDialog`
 *   when Nativra lands in `:ui`)
 */
object ToastCenter {
    private var nextId = 0L
    private val _currentBanner = MutableStateFlow<ToastMessage?>(null)
    private val _currentError = MutableStateFlow<ToastMessage?>(null)

    val currentBanner: StateFlow<ToastMessage?> = _currentBanner.asStateFlow()
    val currentError: StateFlow<ToastMessage?> = _currentError.asStateFlow()

    fun error(
        message: String,
        title: String? = null,
    ) = show(message = message, style = ToastStyle.Error, title = title)

    fun success(message: String) = show(message = message, style = ToastStyle.Success)

    fun info(message: String) = show(message = message, style = ToastStyle.Info)

    fun show(
        message: String,
        style: ToastStyle = ToastStyle.Info,
        title: String? = null,
    ) {
        val body = message.trim()
        if (body.isEmpty()) return
        val toast = ToastMessage(id = ++nextId, message = body, style = style, title = title)
        if (style == ToastStyle.Error) {
            _currentError.value = toast
        } else {
            _currentBanner.value = toast
        }
    }

    fun dismissBanner(id: Long? = null) {
        val active = _currentBanner.value ?: return
        if (id == null || active.id == id) {
            _currentBanner.value = null
        }
    }

    fun dismissError(id: Long? = null) {
        val active = _currentError.value ?: return
        if (id == null || active.id == id) {
            _currentError.value = null
        }
    }
}

/**
 * Root overlay host for [ToastCenter]. Mount ONCE at the app shell root above navigation.
 */
@Composable
fun OnvoToastHost(modifier: Modifier = Modifier) {
    val banner by ToastCenter.currentBanner.collectAsState()
    val error by ToastCenter.currentError.collectAsState()

    LaunchedEffect(banner?.id) {
        val active = banner ?: return@LaunchedEffect
        delay(2_800L)
        ToastCenter.dismissBanner(active.id)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = banner != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier =
                Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.xl),
        ) {
            banner?.let { active ->
                val icon =
                    when (active.style) {
                        ToastStyle.Success -> Icons.Rounded.CheckCircle
                        ToastStyle.Info,
                        ToastStyle.Error -> Icons.Rounded.Info
                    }
                val iconTint =
                    when (active.style) {
                        ToastStyle.Success -> OnvoColor.green
                        ToastStyle.Info -> OnvoColor.brand
                        ToastStyle.Error -> OnvoColor.destructive
                    }
                Row(
                    modifier =
                        Modifier
                            .widthIn(max = 420.dp)
                            .onvoGlass(variant = GlassVariant.Regular, shape = CircleShape)
                            .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = active.message,
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.Medium),
                        color = OnvoColor.label,
                    )
                }
            }
        }
    }

    error?.let { active ->
        AlertDialog(
            onDismissRequest = { ToastCenter.dismissError(active.id) },
            title = active.title?.let { title -> { Text(title, style = OnvoFont.headline) } },
            text = { Text(active.message, style = OnvoFont.body) },
            confirmButton = {
                TextButton(onClick = { ToastCenter.dismissError(active.id) }) {
                    Text(tr("common.done"))
                }
            },
        )
    }
}
