package me.onvo.feature.studio.importing

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import me.onvo.design.controls.LocalToasts
import me.onvo.design.text.tr
import me.onvo.upload.PickedFiles

@Composable
internal actual fun rememberFilePicking(onPicked: (PickedFiles) -> Unit): FilePicking {
    val latest by rememberUpdatedState(onPicked)
    val toasts = LocalToasts.current
    val failure by rememberUpdatedState(tr("studio.upload.error.access"))
    val files =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { chosen ->
            if (chosen.isNotEmpty()) latest(PickedFiles(chosen.map { it.toString() }))
        }
    val folder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { chosen ->
            if (chosen != null) latest(PickedFiles(listOf(chosen.toString()), isFolder = true))
        }
    return remember(files, folder) {
        // Some devices of companies and schools have no file picker.
        fun open(start: () -> Unit) = try {
            start()
        } catch (_: ActivityNotFoundException) {
            toasts.error(failure)
            Unit
        }
        FilePicking(
            // Many apps give code and archives the wrong type, so everything can be chosen. The check follows.
            onFiles = { open { files.launch(arrayOf("*/*")) } },
            onFolder = { open { folder.launch(null) } },
        )
    }
}
