package me.onvo.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.serialization.json.Json
import me.onvo.domain.settings.LanguagePreference
import me.onvo.ui.resources.Res
import org.jetbrains.compose.resources.ExperimentalResourceApi

/**
 * Supported app locales (`en` and `ar`, mirroring iOS `AppLocale` and web).
 * Defaults to English ([En]) — never auto-switches from OS locale.
 */
enum class AppLocale(
    val code: String,
    val layoutDirection: LayoutDirection,
    val nativeName: String,
) {
    En(code = "en", layoutDirection = LayoutDirection.Ltr, nativeName = "English"),
    Ar(code = "ar", layoutDirection = LayoutDirection.Rtl, nativeName = "العربية"),
    ;

    val isRtl: Boolean get() = this == Ar

    companion object {
        fun fromCode(code: String?): AppLocale =
            when (code?.lowercase()) {
                "ar" -> Ar
                else -> En
            }
    }
}

/**
 * Maps persisted [LanguagePreference] to [AppLocale].
 * Mirrors iOS `AppSettings`: `System` / unset defaults to [AppLocale.En].
 */
fun LanguagePreference.toAppLocale(): AppLocale =
    when (this) {
        LanguagePreference.Arabic -> AppLocale.Ar
        LanguagePreference.English,
        LanguagePreference.System -> AppLocale.En
    }

/**
 * Immutable flat dictionary lookup with `{var}` interpolation.
 * Resolution order: `primary[key] -> fallback[key] -> seed[locale][key] -> seed[En][key] -> key`.
 */
@Immutable
class OnvoStrings(
    val locale: AppLocale,
    private val primary: Map<String, String>,
    private val fallback: Map<String, String>,
) {
    operator fun get(key: String): String =
        primary[key]
            ?: fallback[key]
            ?: seed(locale)[key]
            ?: seed(AppLocale.En)[key]
            ?: key

    fun format(
        key: String,
        vararg args: Pair<String, Any?>,
    ): String {
        val template = get(key)
        if (args.isEmpty() || !template.contains('{')) return template
        var result = template
        for ((name, value) in args) {
            result = result.replace("{$name}", value?.toString().orEmpty())
        }
        return result
    }

    fun format(
        key: String,
        args: Map<String, Any?>,
    ): String {
        val template = get(key)
        if (args.isEmpty() || !template.contains('{')) return template
        var result = template
        for ((name, value) in args) {
            result = result.replace("{$name}", value?.toString().orEmpty())
        }
        return result
    }

    companion object {
        private val jsonParser = Json { ignoreUnknownKeys = true }

        fun fromJson(raw: String): Map<String, String> = jsonParser.decodeFromString<Map<String, String>>(raw)

        /** Built-in fallback table ported 1:1 from iOS `LSeed.swift` (63 EN/AR entries). */
        fun seed(locale: AppLocale): Map<String, String> =
            when (locale) {
                AppLocale.En -> seedEn
                AppLocale.Ar -> seedAr
            }
    }
}

/**
 * Shared in-memory i18n store for non-composable call sites ([trNow]) and table caching.
 * Populated at startup from bundled `files/i18n/{en,ar}.json` by [OnvoLocaleProvider];
 * falls back seamlessly to the built-in seed before resources finish loading or in tests.
 */
object OnvoI18n {
    private var tablesLoaded: Boolean = false
    private var enTable: Map<String, String> = OnvoStrings.seed(AppLocale.En)
    private var arTable: Map<String, String> = OnvoStrings.seed(AppLocale.Ar)
    private var activeLocale: AppLocale = AppLocale.En

    val current: OnvoStrings
        get() = stringsFor(activeLocale)

    val isLoaded: Boolean
        get() = tablesLoaded

    fun setLocale(locale: AppLocale) {
        activeLocale = locale
    }

    fun loadTables(
        en: Map<String, String>,
        ar: Map<String, String>,
    ) {
        enTable = en
        arTable = ar
        tablesLoaded = true
    }

    fun stringsFor(locale: AppLocale): OnvoStrings =
        when (locale) {
            AppLocale.En -> OnvoStrings(AppLocale.En, enTable, enTable)
            AppLocale.Ar -> OnvoStrings(AppLocale.Ar, arTable, enTable)
        }
}

val LocalAppLocale = staticCompositionLocalOf { AppLocale.En }

val LocalOnvoStrings = compositionLocalOf { OnvoI18n.stringsFor(AppLocale.En) }

/**
 * Provides [LocalAppLocale], [LocalOnvoStrings], and [LocalLayoutDirection] without
 * recreating or keying the navigation tree on locale switches (fixing the iOS
 * `RootView.id(settings.locale)` navigation-reset bug).
 *
 * Mount ONCE at the app root above navigation.
 */
@OptIn(ExperimentalResourceApi::class)
@Composable
fun OnvoLocaleProvider(
    locale: AppLocale,
    content: @Composable () -> Unit,
) {
    var tablesVersion by remember { mutableIntStateOf(if (OnvoI18n.isLoaded) 1 else 0) }

    LaunchedEffect(Unit) {
        if (!OnvoI18n.isLoaded) {
            val loaded =
                runCatching {
                    val en = OnvoStrings.fromJson(Res.readBytes("files/i18n/en.json").decodeToString())
                    val ar = OnvoStrings.fromJson(Res.readBytes("files/i18n/ar.json").decodeToString())
                    en to ar
                }.getOrNull()
            if (loaded != null) {
                OnvoI18n.loadTables(loaded.first, loaded.second)
                tablesVersion++
            }
        }
    }

    SideEffect {
        OnvoI18n.setLocale(locale)
    }

    val strings = remember(locale, tablesVersion) { OnvoI18n.stringsFor(locale) }

    CompositionLocalProvider(
        LocalAppLocale provides locale,
        LocalOnvoStrings provides strings,
        LocalLayoutDirection provides locale.layoutDirection,
        content = content,
    )
}

/** Reactive composable lookup: `tr("shell.nav.timeline")` or `tr("profile.joined", "year" to 2024)`. */
@Composable
fun tr(
    key: String,
    vararg args: Pair<String, Any?>,
): String = LocalOnvoStrings.current.format(key, *args)

/** Non-composable lookup for callbacks, toasts, and ViewModel/event handlers. */
fun trNow(
    key: String,
    vararg args: Pair<String, Any?>,
): String = OnvoI18n.current.format(key, *args)

private val seedEn: Map<String, String> =
    mapOf(
        "common.or" to "or",
        "common.loading" to "Loading…",
        "common.cancel" to "Cancel",
        "common.save" to "Save",
        "common.done" to "Done",
        "common.retry" to "Try again",
        "common.error" to "Something went wrong",
        "reply.sending" to "Sending…",
        "reply.failed" to "Failed to send",
        "stories.your" to "Your story",
        "stories.reply" to "Reply",
        "stories.replyingTo" to "Replying to {name}",
        "toast.networkError" to "Network error.",
        "guest.name" to "ONVO Guest",
        "shell.nav.timeline" to "Timeline",
        "shell.nav.discover" to "Discover",
        "shell.nav.inbox" to "Inbox",
        "shell.nav.notifications" to "Notifications",
        "shell.nav.profile" to "Profile",
        "shell.signOut" to "Sign out",
        "shell.compose" to "Compose",
        "auth.login.title" to "Sign in to onvo",
        "auth.login.identifierLabel" to "Username, email, or phone",
        "auth.login.passwordLabel" to "Password",
        "auth.login.forgot" to "Forgot password?",
        "auth.login.submit" to "Sign in",
        "auth.login.submitPending" to "Signing in…",
        "auth.login.footerPrefix" to "New to onvo?",
        "auth.login.footerLink" to "Create an account",
        "auth.login.errorEmpty" to "Enter your username and password.",
        "auth.login.errorFailed" to "Login failed.",
        "auth.login.errorCredentials" to "Wrong email or password.",
        "auth.signup.title" to "Create your account",
        "auth.signup.usernameLabel" to "Username",
        "auth.signup.emailLabel" to "Email",
        "auth.signup.displayNameLabel" to "Display name (optional)",
        "auth.signup.passwordLabel" to "Password",
        "auth.signup.submit" to "Create account",
        "auth.signup.footerPrefix" to "Already have an account?",
        "auth.signup.footerLink" to "Sign in",
        "auth.signup.terms" to
            "By creating an account you agree to our [Terms]({terms}) and [Privacy Policy]({privacy}).",
        "auth.help.menu" to "Help",
        "auth.help.terms" to "Terms of Service",
        "auth.help.privacy" to "Privacy Policy",
        "auth.help.support" to "Help & Support",
        "timeline.title" to "Timeline",
        "timeline.empty" to "Your timeline is quiet",
        "timeline.caughtUp" to "You're all caught up.",
        "post.reply" to "Reply",
        "post.thread" to "Post",
        "post.likes" to "Likes",
        "post.reposts" to "Reposts",
        "post.like" to "Like",
        "post.repost" to "Repost",
        "inbox.title" to "Inbox",
        "inbox.empty" to "You don't have any messages",
        "appearance.theme" to "Theme",
        "appearance.light" to "Light",
        "appearance.dark" to "Dark",
        "appearance.system" to "System",
        "appearance.language" to "Language",
        "appearance.english" to "English",
        "appearance.arabic" to "العربية",
    )

private val seedAr: Map<String, String> =
    mapOf(
        "common.or" to "أو",
        "common.loading" to "جارٍ التحميل…",
        "common.cancel" to "إلغاء",
        "common.save" to "حفظ",
        "common.done" to "تم",
        "common.retry" to "حاول مرة أخرى",
        "common.error" to "حدث خطأ ما",
        "reply.sending" to "جارٍ الإرسال…",
        "reply.failed" to "تعذّر الإرسال",
        "stories.your" to "قصتك",
        "stories.reply" to "رد",
        "stories.replyingTo" to "ردًا على {name}",
        "toast.networkError" to "خطأ في الشبكة.",
        "guest.name" to "ضيف ONVO",
        "shell.nav.timeline" to "الموجز",
        "shell.nav.discover" to "استكشاف",
        "shell.nav.inbox" to "الوارد",
        "shell.nav.notifications" to "الإشعارات",
        "shell.nav.profile" to "الملف الشخصي",
        "shell.signOut" to "تسجيل الخروج",
        "shell.compose" to "إنشاء",
        "auth.login.title" to "تسجيل الدخول إلى onvo",
        "auth.login.identifierLabel" to "اسم المستخدم أو البريد أو الهاتف",
        "auth.login.passwordLabel" to "كلمة المرور",
        "auth.login.forgot" to "هل نسيت كلمة المرور؟",
        "auth.login.submit" to "تسجيل الدخول",
        "auth.login.submitPending" to "جارٍ تسجيل الدخول…",
        "auth.login.footerPrefix" to "جديد على onvo؟",
        "auth.login.footerLink" to "أنشئ حسابًا",
        "auth.login.errorEmpty" to "أدخل اسم المستخدم وكلمة المرور.",
        "auth.login.errorFailed" to "فشل تسجيل الدخول.",
        "auth.login.errorCredentials" to "البريد الإلكتروني أو كلمة المرور غير صحيحة.",
        "auth.signup.title" to "أنشئ حسابك",
        "auth.signup.usernameLabel" to "اسم المستخدم",
        "auth.signup.emailLabel" to "البريد الإلكتروني",
        "auth.signup.displayNameLabel" to "الاسم الظاهر (اختياري)",
        "auth.signup.passwordLabel" to "كلمة المرور",
        "auth.signup.submit" to "إنشاء حساب",
        "auth.signup.footerPrefix" to "لديك حساب بالفعل؟",
        "auth.signup.footerLink" to "تسجيل الدخول",
        "auth.signup.terms" to
            "بإنشاء حساب فإنك توافق على [الشروط]({terms}) و[سياسة الخصوصية]({privacy}).",
        "auth.help.menu" to "مساعدة",
        "auth.help.terms" to "شروط الخدمة",
        "auth.help.privacy" to "سياسة الخصوصية",
        "auth.help.support" to "المساعدة والدعم",
        "timeline.title" to "الموجز",
        "timeline.empty" to "موجزك هادئ",
        "timeline.caughtUp" to "لقد اطّلعت على كل المنشورات.",
        "post.reply" to "رد",
        "post.thread" to "منشور",
        "post.likes" to "إعجابات",
        "post.reposts" to "إعادات نشر",
        "post.like" to "إعجاب",
        "post.repost" to "إعادة نشر",
        "inbox.title" to "الوارد",
        "inbox.empty" to "ليس لديك أي رسائل",
        "appearance.theme" to "السمة",
        "appearance.light" to "فاتح",
        "appearance.dark" to "داكن",
        "appearance.system" to "النظام",
        "appearance.language" to "اللغة",
        "appearance.english" to "English",
        "appearance.arabic" to "العربية",
    )
