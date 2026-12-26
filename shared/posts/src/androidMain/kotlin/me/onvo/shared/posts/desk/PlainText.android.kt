package me.onvo.shared.posts.desk

import android.content.ClipData
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.toClipEntry

internal actual fun plainTextEntry(text: String): ClipEntry = ClipData.newPlainText(null, text).toClipEntry()
