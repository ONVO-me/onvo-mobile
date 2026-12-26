package me.onvo.feature.projects

import android.content.Context
import java.io.File
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.domain.build.EditStore
import me.onvo.domain.build.FileEditStore
import org.koin.core.scope.Scope

internal actual fun Scope.openEditStore(): EditStore =
    FileEditStore(File(get<Context>().noBackupFilesDir, "project-edits"), get<DispatcherProvider>().io)
