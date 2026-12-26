@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.feature.compose

import coil3.PlatformContext
import me.onvo.feature.compose.outbox.OutboxRunner
import me.onvo.feature.compose.story.CoilCovers
import me.onvo.feature.compose.story.CoverLoader
import okio.FileSystem
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

internal actual val composePlatformModule: Module =
    module {
        single {
            val base =
                (NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).firstOrNull() as? String)
                    .orEmpty()
            val dir = "$base/onvo-compose"
            NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
            ComposeFolder(dir, FileSystem.SYSTEM)
        }
        single<OutboxRunner> { OutboxRunner {} }
        single<CoverLoader> { CoilCovers(PlatformContext.INSTANCE) }
    }
