package me.onvo.feature.auth.system

import org.koin.core.module.Module
import org.koin.dsl.module

internal actual val authSystemModule: Module = module {
    single<SavedPasswords> { SavedPasswords.None }
    single<MailApp> { MailApp.None }
}
