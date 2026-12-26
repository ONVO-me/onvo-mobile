package me.onvo.feature.settings.common

import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSBundle
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSURL
import platform.Foundation.currentLocale
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIDevice

internal actual val settingsSystemModule: Module =
    module {
        single<SettingsSystem> {
            val bundle = NSBundle.mainBundle
            val name = (bundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String) ?: "4.0.0"
            val code = (bundle.objectForInfoDictionaryKey("CFBundleVersion") as? String) ?: "1"
            val os = "iOS ${UIDevice.currentDevice.systemVersion}"
            object : SettingsSystem {
                override val app = AppVersion(name = name, build = code, device = os)

                override fun writeMail(
                    address: String,
                    subject: String?,
                    body: String?,
                ): Boolean {
                    val params =
                        buildList {
                            if (!subject.isNullOrBlank()) add("subject=${encodeMailParam(subject)}")
                            if (!body.isNullOrBlank()) add("body=${encodeMailParam(body)}")
                        }
                    val query = if (params.isEmpty()) "" else "?" + params.joinToString("&")
                    val url = NSURL.URLWithString("mailto:$address$query") ?: return false
                    if (!UIApplication.sharedApplication.canOpenURL(url)) return false
                    UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
                    return true
                }

                override fun openTextSize(): Boolean {
                    val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return false
                    UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
                    return true
                }

                override fun is24Hour(): Boolean {
                    val fmt = NSDateFormatter.dateFormatFromTemplate("j", options = 0u, locale = NSLocale.currentLocale)
                    return fmt != null && !fmt.contains('a')
                }
            }
        }
    }

private fun encodeMailParam(raw: String): String = buildString(raw.length) {
    for (ch in raw) {
        when {
            ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.' -> append(ch)
            ch == ' ' -> append("%20")
            ch == '\n' -> append("%0A")
            else -> {
                for (b in ch.toString().encodeToByteArray()) {
                    val v = b.toInt() and 0xFF
                    append('%')
                    append("0123456789ABCDEF"[v ushr 4])
                    append("0123456789ABCDEF"[v and 0x0F])
                }
            }
        }
    }
}
