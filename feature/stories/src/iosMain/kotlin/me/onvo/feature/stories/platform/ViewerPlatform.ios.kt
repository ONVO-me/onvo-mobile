package me.onvo.feature.stories.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import coil3.Image
import coil3.PlatformContext
import coil3.toBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.koin.core.scope.Scope
import platform.UIKit.UIAccessibilityIsVoiceOverRunning
import platform.UIKit.UIApplication

@Composable
internal actual fun KeepScreenOn(isOn: Boolean) {
    DisposableEffect(isOn) {
        if (isOn) UIApplication.sharedApplication.idleTimerDisabled = true
        onDispose {
            if (isOn) UIApplication.sharedApplication.idleTimerDisabled = false
        }
    }
}

@Composable
internal actual fun isReadAloud(): Boolean = UIAccessibilityIsVoiceOverRunning()

internal actual fun Scope.platformContext(): PlatformContext = PlatformContext.INSTANCE

internal actual fun Image.asBitmap(): ImageBitmap = toBitmap().asComposeImageBitmap()

internal actual fun ImageBitmap.png(): ByteArray = checkNotNull(
    org.jetbrains.skia.Image
        .makeFromBitmap(asSkiaBitmap())
        .encodeToData(EncodedImageFormat.PNG),
).bytes
