package me.onvo.feature.auth.system

import android.content.Context
import android.os.Build
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

internal actual val authSystemModule: Module = module {
    single<SavedPasswords> {
        // Older versions save and fill passwords through the autofill service.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) SystemPasswords(get<Context>()) else SavedPasswords.None
    }
    single<MailApp> { SystemMail(androidContext()) }
}
