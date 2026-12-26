package me.onvo.feature.settings.common

import org.koin.core.module.Module
import org.koin.dsl.module

internal actual val settingsSystemModule: Module =
    module {
        single<SettingsSystem> {
            object : SettingsSystem {
                override val app = AppVersion("1.0", "1", System.getProperty("os.name").orEmpty())

                override fun writeMail(
                    address: String,
                    subject: String?,
                    body: String?,
                ) = false

                override fun openTextSize() = false

                override fun is24Hour() = true
            }
        }
    }
