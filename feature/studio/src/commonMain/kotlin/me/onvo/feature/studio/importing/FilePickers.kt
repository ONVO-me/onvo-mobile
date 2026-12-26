package me.onvo.feature.studio.importing

import androidx.compose.runtime.Composable
import me.onvo.upload.PickedFiles

/**
 * The file pickers of the system. The app sees only what is chosen there and needs no permission.
 *
 * @param onPicked is not called when the person changes their mind.
 */
@Composable
internal expect fun rememberFilePicking(onPicked: (PickedFiles) -> Unit): FilePicking
