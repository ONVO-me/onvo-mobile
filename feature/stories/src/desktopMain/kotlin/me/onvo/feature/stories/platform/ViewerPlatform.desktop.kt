package me.onvo.feature.stories.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import coil3.Image
import coil3.PlatformContext
import coil3.toBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.koin.core.scope.Scope

@Composable
internal actual fun KeepScreenOn(isOn: Boolean) = Unit

@Composable
internal actual fun isReadAloud(): Boolean = false

internal actual fun Scope.platformContext(): PlatformContext = PlatformContext.INSTANCE

internal actual fun Image.asBitmap(): ImageBitmap = toBitmap().asComposeImageBitmap()

internal actual fun ImageBitmap.png(): ByteArray = checkNotNull(
    org.jetbrains.skia.Image
        .makeFromBitmap(asSkiaBitmap())
        .encodeToData(EncodedImageFormat.PNG),
).bytes
