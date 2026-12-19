package me.onvo.ui.common

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import me.onvo.ui.resources.Res
import me.onvo.ui.resources.app_icon
import me.onvo.ui.resources.google_logo
import me.onvo.ui.resources.onvo_wordmark
import me.onvo.ui.resources.x_logo
import me.onvo.ui.theme.OnvoColor
import org.jetbrains.compose.resources.painterResource

/** Template-tinted ONVO wordmark vector (from iOS `OnvoWordmark.imageset`). */
@Composable
fun OnvoWordmark(
    modifier: Modifier = Modifier,
    tint: Color = OnvoColor.primary,
    contentDescription: String? = "onvo",
) {
    Image(
        painter = painterResource(Res.drawable.onvo_wordmark),
        contentDescription = contentDescription,
        colorFilter = ColorFilter.tint(tint),
        contentScale = ContentScale.Fit,
        modifier = modifier,
    )
}

/** Multi-color Google G logo vector (from iOS `GoogleLogo.imageset`). */
@Composable
fun GoogleLogo(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    Image(
        painter = painterResource(Res.drawable.google_logo),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier,
    )
}

/** Template-tinted X logo vector (from iOS `XLogo.imageset`). */
@Composable
fun XLogo(
    modifier: Modifier = Modifier,
    tint: Color = OnvoColor.primary,
    contentDescription: String? = null,
) {
    Image(
        painter = painterResource(Res.drawable.x_logo),
        contentDescription = contentDescription,
        colorFilter = ColorFilter.tint(tint),
        contentScale = ContentScale.Fit,
        modifier = modifier,
    )
}

/** App icon painter resource (from iOS `AppIcon.appiconset`). */
@Composable
fun onvoAppIconPainter(): Painter = painterResource(Res.drawable.app_icon)
