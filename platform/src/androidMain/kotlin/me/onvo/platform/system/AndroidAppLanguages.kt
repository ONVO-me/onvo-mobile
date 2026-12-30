package me.onvo.platform.system

import android.app.LocaleManager
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import me.onvo.platform.AppContextHolder

actual fun createAppLanguages(): AppLanguages = AndroidAppLanguages()

private class AndroidAppLanguages : AppLanguages {
    override val isSupported: Boolean = Build.VERSION.SDK_INT >= 33

    override fun chosen(): String? {
        if (Build.VERSION.SDK_INT < 33) return null
        return manager()?.applicationLocales?.codes()?.firstOrNull()
    }

    override fun choose(code: String?) {
        if (Build.VERSION.SDK_INT < 33 || chosen() == code) return
        manager()?.applicationLocales = if (code == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(code)
    }

    /** The resources of the app already carry its own language, so the system is asked instead. */
    override fun ofDevice(): List<String> {
        val system = if (Build.VERSION.SDK_INT >= 33) manager()?.systemLocales else null
        return (system ?: Resources.getSystem().configuration.locales).codes()
    }

    private fun manager(): LocaleManager? =
        if (Build.VERSION.SDK_INT >= 33) AppContextHolder.applicationContext?.getSystemService(LocaleManager::class.java) else null

    private fun LocaleList.codes(): List<String> = (0 until size()).map { get(it).toLanguageTag() }
}
