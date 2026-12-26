package me.onvo.feature.studio.importing

import androidx.compose.runtime.Composable
import me.onvo.upload.PickedFiles

/** The desktop build only draws and tests the screens. */
@Composable
internal actual fun rememberFilePicking(onPicked: (PickedFiles) -> Unit): FilePicking = FilePicking()
