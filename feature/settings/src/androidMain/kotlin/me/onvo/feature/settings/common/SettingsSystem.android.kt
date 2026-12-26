package me.onvo.feature.settings.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

internal actual val settingsSystemModule: Module =
    module { single<SettingsSystem> { AndroidSettingsSystem(androidContext()) } }

private class AndroidSettingsSystem(
    private val context: Context,
) : SettingsSystem {
    override val app: AppVersion by lazy {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        AppVersion(
            name = info.versionName.orEmpty(),
            build = PackageInfoCompat.getLongVersionCode(info).toString(),
            device = "Android ${Build.VERSION.RELEASE} (${Build.MODEL})",
        )
    }

    override fun writeMail(
        address: String,
        subject: String?,
        body: String?,
    ): Boolean {
        val query = listOfNotNull(subject?.let { "subject=" + Uri.encode(it) }, body?.let { "body=" + Uri.encode(it) }).joinToString("&")
        val letter = "mailto:$address" + if (query.isEmpty()) "" else "?$query"
        return open(Intent(Intent.ACTION_SENDTO, letter.toUri()))
    }

    override fun openTextSize(): Boolean = (Build.VERSION.SDK_INT >= 33 && open(Intent("android.settings.TEXT_READING_SETTINGS"))) ||
        open(Intent(Settings.ACTION_DISPLAY_SETTINGS)) ||
        open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    override fun is24Hour(): Boolean = DateFormat.is24HourFormat(context)

    private fun open(page: Intent): Boolean = try {
        context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
