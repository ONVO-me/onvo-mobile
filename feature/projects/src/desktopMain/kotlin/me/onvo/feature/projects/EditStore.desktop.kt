package me.onvo.feature.projects

import java.io.File
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.domain.build.EditStore
import me.onvo.domain.build.FileEditStore
import org.koin.core.scope.Scope

internal actual fun Scope.openEditStore(): EditStore =
    FileEditStore(File(System.getProperty("user.home"), ".onvo/project-edits"), get<DispatcherProvider>().io)
