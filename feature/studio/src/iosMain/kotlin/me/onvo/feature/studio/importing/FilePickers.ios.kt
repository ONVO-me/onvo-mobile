package me.onvo.feature.studio.importing

import androidx.compose.runtime.Composable
import me.onvo.upload.PickedFiles

@Composable
internal actual fun rememberFilePicking(onPicked: (PickedFiles) -> Unit): FilePicking = FilePicking()
