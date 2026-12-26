package me.onvo.feature.stories.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import coil3.Image
import coil3.PlatformContext
import org.koin.core.scope.Scope

/** The screen does not go dark while stories play by themselves. */
@Composable
internal expect fun KeepScreenOn(isOn: Boolean)

/** True while a screen reader explores by touch, so taps and swipes belong to it. */
@Composable
internal expect fun isReadAloud(): Boolean

internal expect fun Scope.platformContext(): PlatformContext

internal expect fun Image.asBitmap(): ImageBitmap

/** Takes a moment for a large picture. Call it off the main thread. */
internal expect fun ImageBitmap.png(): ByteArray
