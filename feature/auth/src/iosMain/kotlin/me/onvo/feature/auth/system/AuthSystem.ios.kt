package me.onvo.feature.auth.system

import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSURL
import platform.UIKit.UIApplication

internal actual val authSystemModule: Module =
    module {
        single<SavedPasswords> { SavedPasswords.None }
        single<MailApp> {
            object : MailApp {
                private val mailUrl get() = NSURL.URLWithString("message://")

                override val canOpen: Boolean
                    get() = mailUrl?.let { UIApplication.sharedApplication.canOpenURL(it) } == true

                override fun open() {
                    val url = mailUrl ?: return
                    UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
                }
            }
        }
    }
