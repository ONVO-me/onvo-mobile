package me.onvo.feature.compose

import coil3.PlatformContext
import me.onvo.feature.compose.outbox.OutboxRunner
import me.onvo.feature.compose.story.CoilCovers
import me.onvo.feature.compose.story.CoverLoader
import okio.FileSystem
import org.koin.core.module.Module
import org.koin.dsl.module

/** The desktop build is for tests and pictures. Nothing sends there after the window closed. */
internal actual val composePlatformModule: Module =
    module {
        single { ComposeFolder(System.getProperty("user.home") + "/.onvo/compose", FileSystem.SYSTEM) }
        single<OutboxRunner> { OutboxRunner {} }
        single<CoverLoader> { CoilCovers(PlatformContext.INSTANCE) }
    }
