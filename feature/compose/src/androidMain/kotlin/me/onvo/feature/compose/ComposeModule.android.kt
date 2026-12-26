package me.onvo.feature.compose

import android.content.Context
import me.onvo.feature.compose.outbox.OutboxRunner
import me.onvo.feature.compose.outbox.WorkManagerRunner
import me.onvo.feature.compose.story.CoilCovers
import me.onvo.feature.compose.story.CoverLoader
import me.onvo.platform.AppContextHolder
import okio.FileSystem
import org.koin.core.module.Module
import org.koin.dsl.module

internal actual val composePlatformModule: Module =
    module {
        single { ComposeFolder(context().noBackupFilesDir.absolutePath + "/compose", FileSystem.SYSTEM) }
        single<OutboxRunner> { WorkManagerRunner(context()) }
        single<CoverLoader> { CoilCovers(context()) }
    }

private fun context(): Context = AppContextHolder.require().applicationContext
