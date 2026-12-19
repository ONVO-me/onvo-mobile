package me.onvo.composeApp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import me.onvo.composeApp.resources.Res
import me.onvo.composeApp.resources.arabic
import me.onvo.composeApp.resources.home_action_close
import me.onvo.composeApp.resources.icon_premium_king
import me.onvo.composeApp.resources.icon_search_magnifier
import me.onvo.composeApp.resources.id_check_badge
import me.onvo.composeApp.resources.login_apple
import me.onvo.composeApp.resources.login_arrow
import me.onvo.composeApp.resources.login_backdrop
import me.onvo.composeApp.resources.login_google
import me.onvo.composeApp.resources.login_twitter
import me.onvo.composeApp.resources.login_user
import me.onvo.composeApp.resources.logo
import me.onvo.composeApp.resources.logo_small
import me.onvo.composeApp.resources.logo_word
import me.onvo.composeApp.resources.menu_bookmarks
import me.onvo.composeApp.resources.menu_policy
import me.onvo.composeApp.resources.menu_premium
import me.onvo.composeApp.resources.menu_profile
import me.onvo.composeApp.resources.menu_settings
import me.onvo.composeApp.resources.menu_support
import me.onvo.composeApp.resources.notification_add_user
import me.onvo.composeApp.resources.notification_into_user
import me.onvo.composeApp.resources.post_action_bookmark
import me.onvo.composeApp.resources.post_action_bookmark_filled
import me.onvo.composeApp.resources.post_action_clock
import me.onvo.composeApp.resources.post_action_delete
import me.onvo.composeApp.resources.post_action_eye
import me.onvo.composeApp.resources.post_action_like
import me.onvo.composeApp.resources.post_action_like_filled
import me.onvo.composeApp.resources.post_action_loading_play
import me.onvo.composeApp.resources.post_action_pen_ruler
import me.onvo.composeApp.resources.post_action_reply
import me.onvo.composeApp.resources.post_action_repost
import me.onvo.composeApp.resources.post_action_share
import me.onvo.composeApp.resources.post_action_video_slides
import me.onvo.composeApp.resources.qr_cover_backdrop
import me.onvo.composeApp.resources.settings_chevron_right
import me.onvo.composeApp.resources.settings_email
import me.onvo.composeApp.resources.settings_layout
import me.onvo.composeApp.resources.settings_ringing
import me.onvo.composeApp.resources.settings_shield_done
import me.onvo.composeApp.resources.settings_translate
import me.onvo.composeApp.resources.settings_user_account
import me.onvo.composeApp.resources.settings_user_general
import me.onvo.composeApp.resources.social_anghami
import me.onvo.composeApp.resources.social_behance
import me.onvo.composeApp.resources.social_facebook
import me.onvo.composeApp.resources.social_github
import me.onvo.composeApp.resources.social_gmail
import me.onvo.composeApp.resources.social_instagram
import me.onvo.composeApp.resources.social_linkedin
import me.onvo.composeApp.resources.social_pinterest
import me.onvo.composeApp.resources.social_reddit
import me.onvo.composeApp.resources.social_snapchat
import me.onvo.composeApp.resources.social_soundcloud
import me.onvo.composeApp.resources.social_spotify
import me.onvo.composeApp.resources.social_tiktok
import me.onvo.composeApp.resources.social_whatsapp
import me.onvo.composeApp.resources.social_x
import me.onvo.composeApp.resources.social_youtube
import me.onvo.composeApp.resources.tab_discovery_active
import me.onvo.composeApp.resources.tab_discovery_inactive
import me.onvo.composeApp.resources.tab_home_active
import me.onvo.composeApp.resources.tab_home_inactive
import me.onvo.composeApp.resources.tab_messages_active
import me.onvo.composeApp.resources.tab_messages_inactive
import me.onvo.composeApp.resources.tab_notifications_active
import me.onvo.composeApp.resources.tab_notifications_inactive
import me.onvo.composeApp.resources.tab_search_active
import me.onvo.composeApp.resources.tab_search_inactive
import me.onvo.composeApp.resources.tmdb_logo
import me.onvo.data.push.PushRegistrationCoordinator
import me.onvo.domain.feature.auth.AuthState
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.repository.ThemeRepository
import me.onvo.domain.settings.ThemePreference
import me.onvo.ui.feature.home.HomeHeaderIcons
import me.onvo.ui.feature.home.LocalHomeHeaderIcons
import me.onvo.ui.feature.home.LocalPostFooterIcons
import me.onvo.ui.feature.home.PostFooterIcons
import me.onvo.ui.feature.misc.LocalQrHubIcons
import me.onvo.ui.feature.misc.QrHubIcons
import me.onvo.ui.feature.profile.LocalSocialIcons
import me.onvo.ui.feature.profile.SocialIcons
import me.onvo.ui.image.ConfigureOnvoImageLoader
import me.onvo.ui.navigation.BottomTab
import me.onvo.ui.navigation.DrawerIcons
import me.onvo.ui.navigation.LocalAppLogo
import me.onvo.ui.navigation.LocalDrawerIcons
import me.onvo.ui.navigation.OnvoNavHost
import me.onvo.ui.theme.OnvoTheme
import org.jetbrains.compose.resources.DrawableResource
import org.koin.compose.koinInject

/**
 * Root composable.
 *
 * **Why we hand-wire LocalViewModelStoreOwner + LocalSavedStateRegistryOwner +
 * LocalLifecycleOwner:**
 *
 * Compose Multiplatform's plain `Window { ... }` slot does NOT install defaults
 * for any of these on Desktop. Without them:
 *  - `koinViewModel<…>()` calls (e.g. inside `LoginRoot`) throw silently because
 *    `LocalViewModelStoreOwner.current` returns null;
 *  - if you only provide the ViewModelStoreOwner, Koin's
 *    `KoinViewModelFactory` still fails with
 *    "CreationExtras must have a value by SAVED_STATE_REGISTRY_OWNER_KEY"
 *    because every VM factory built from `viewModel { savedStateHandle = get() }`
 *    looks up `LocalSavedStateRegistryOwner` via `CreationExtras`.
 *
 * Either failure unwinds the composition without committing — Compose then
 * paints only the window's OS-default white background, which is the exact
 * "blank white screen" symptom reported.
 *
 * The fix: provide one [AppOwners] instance that implements all three owners,
 * registered as a single source via [CompositionLocalProvider]. The
 * `LifecycleRegistry` is moved to RESUMED so VMs are eligible for creation.
 * `SavedStateRegistryController.performRestore(null)` initializes with no
 * persisted state (KMP-Desktop has no system-level state restoration).
 *
 * **Error sink** ([StartupErrorScreen]): any throw during initial composition is
 * still captured by [InstallUncaughtSink] so we never regress back to a silent
 * white window.
 */
@Composable
fun App() {
    val bootError = remember { mutableStateOf<String?>(null) }
    InstallUncaughtSink(bootError)

    // Register the app-wide singleton Coil ImageLoader (crossfade + shared cache). Implemented in
    // :ui where Coil is on the classpath; called here at the composition root before any AsyncImage.
    ConfigureOnvoImageLoader()

    bootError.value?.let {
        StartupErrorScreen(it)
        return
    }

    val authRepository = koinInject<AuthRepository>()
    val authState by authRepository.authState.collectAsStateWithLifecycle()
    // Replace the old session's owner rather than clearing the store after the
    // next screen has already obtained its ViewModels. Restoration isn't logout.
    val owners = rememberAppOwners((authState as? AuthState.Authenticated)?.userId)

    // Start the push-token registration loop once. It self-gates on auth state internally, so it can
    // start before sign-in; it registers the device's FCM token with the backend once authenticated.
    val pushRegistration = koinInject<PushRegistrationCoordinator>()
    LaunchedEffect(pushRegistration) { pushRegistration.start() }

    CompositionLocalProvider(
        LocalLifecycleOwner provides owners,
        LocalSavedStateRegistryOwner provides owners,
        LocalViewModelStoreOwner provides owners,
    ) {
        ThemedRoot()
    }
}

/**
 * Tab → (activeIcon, inactiveIcon) wiring.
 *
 * Lives in `:composeApp` because Compose Resources `Res` is generated for the
 * module that owns `composeResources/`. `:ui` must not reference it (downward
 * dependency would invert the module graph). [OnvoNavHost] takes this map as
 * a parameter so the binding happens here at the composition root.
 */
private val bottomTabIcons: Map<BottomTab, Pair<DrawableResource, DrawableResource>> =
    mapOf(
        BottomTab.HomeTab to (Res.drawable.tab_home_active to Res.drawable.tab_home_inactive),
        BottomTab.DiscoveryTab to (Res.drawable.tab_discovery_active to Res.drawable.tab_discovery_inactive),
        BottomTab.MessagesTab to (Res.drawable.tab_messages_active to Res.drawable.tab_messages_inactive),
        BottomTab.NotificationsTab to (Res.drawable.tab_notifications_active to Res.drawable.tab_notifications_inactive),
        BottomTab.SearchTab to (Res.drawable.tab_search_active to Res.drawable.tab_search_inactive),
    )

// Story viewer / add-story icons, mirrored from RN (close, heart, views eye, delete). Reuses the
// existing post-action + home-action PNGs already in composeResources. Published to :ui via
// LocalStoryIcons (same Res-can't-cross-modules reason as postFooterIcons).
private val storyIcons: me.onvo.ui.feature.stories.StoryIcons =
    me.onvo.ui.feature.stories.StoryIcons(
        close = Res.drawable.home_action_close,
        like = Res.drawable.post_action_like,
        likeFilled = Res.drawable.post_action_like_filled,
        views = Res.drawable.post_action_eye,
        delete = Res.drawable.post_action_delete,
    )

/**
 * Bundle of post-footer drawables published as a CompositionLocal so that
 * [me.onvo.ui.feature.home.PostFooter] (which lives in `:ui` and cannot depend
 * on `:composeApp`) can paint them without taking an argument from every call
 * site. See `PostFooterIcons.kt` in `:ui` for the back-compat fallback when
 * this provider is absent.
 */
private val postFooterIcons: PostFooterIcons =
    PostFooterIcons(
        reply = Res.drawable.post_action_reply,
        like = Res.drawable.post_action_like,
        likeFilled = Res.drawable.post_action_like_filled,
        repost = Res.drawable.post_action_repost,
        bookmark = Res.drawable.post_action_bookmark,
        bookmarkFilled = Res.drawable.post_action_bookmark_filled,
        share = Res.drawable.post_action_share,
        movieRuntime = Res.drawable.post_action_clock,
        movieEpisodes = Res.drawable.post_action_video_slides,
        tmdbLogo = Res.drawable.tmdb_logo,
        drawingVerified = Res.drawable.post_action_pen_ruler,
        musicPlay = Res.drawable.post_action_loading_play,
    )

/**
 * Drawer icon bundle published to the `:ui` layer via [LocalDrawerIcons].
 * Same reason as [postFooterIcons]: `:ui` cannot import `Res`, so the binding
 * happens here at the composition root.
 */
private val drawerIcons: DrawerIcons =
    DrawerIcons(
        profile = Res.drawable.menu_profile,
        premium = Res.drawable.menu_premium,
        bookmarks = Res.drawable.menu_bookmarks,
        settings = Res.drawable.menu_settings,
        policy = Res.drawable.menu_policy,
        support = Res.drawable.menu_support,
        // Issue #7: `logo.png` is itself an "ONVO" WORDMARK, so pairing it with `logo_word` rendered
        // "ONVO" twice in the drawer header. RN's `<Logo>` is the abstract icon MARK — which here is
        // `logo_small.png` (the diamond glyph). Bind the mark + the wordmark = one readable "ONVO".
        logo = Res.drawable.logo_small,
        logoWord = Res.drawable.logo_word,
    )

/**
 * Home top header icons (RN `components/home/Header.jsx`): centered
 * `logo_word` SVG + right-side `icon_premium_king` PNG. Published via
 * [LocalHomeHeaderIcons]; same dependency-direction rationale as the other
 * icon bundles in this file.
 */
private val homeHeaderIcons: HomeHeaderIcons =
    HomeHeaderIcons(
        logoWord = Res.drawable.logo_word,
        premiumKing = Res.drawable.icon_premium_king,
    )

/**
 * Account Control hub icons (RN `screens/ID/Main.jsx`). Published to `:ui` via
 * [LocalQrHubIcons] — same dependency-direction reason as [postFooterIcons]:
 * `:ui` cannot import the generated `Res` class so the binding has to happen
 * here at the composition root. RN's PNGs were migrated under their new names
 * (`id_check_badge`, `icon_premium_king`)
 * during the assets sweep; the chevron reuses the existing
 * `settings_chevron_right.png` since RN itself shared the same chevron asset
 * across the settings rows and the ID hub.
 */
private val qrHubIcons: QrHubIcons =
    QrHubIcons(
        getVerified = Res.drawable.id_check_badge,
        premiumKing = Res.drawable.icon_premium_king,
        chevronRight = Res.drawable.settings_chevron_right,
        coverBackdrop = Res.drawable.qr_cover_backdrop,
    )

/**
 * Login screen icons (RN `components/login/MainLogView.jsx`): centered
 * `logo_word` header + three 44dp circular OAuth glyph buttons.
 */
private val loginIcons: me.onvo.ui.feature.auth.LoginIcons =
    me.onvo.ui.feature.auth.LoginIcons(
        logoWord = Res.drawable.logo_word,
        google = Res.drawable.login_google,
        apple = Res.drawable.login_apple,
        twitter = Res.drawable.login_twitter,
        backdrop = Res.drawable.login_backdrop,
        // RN `assets/icons/login/user-222-...png` — leading glyph in the identifier pill
        // (migrated as login_user.png). RN `flow right-143-...png` — the trailing arrow on the
        // "Continue" button (migrated as login_arrow.png).
        userIcon = Res.drawable.login_user,
        continueArrow = Res.drawable.login_arrow,
    )

/**
 * Per-kind notification avatar-badge icons (RN
 * `components/notifications/NotificationItem.jsx:14-28`).
 */
private val notificationIcons: me.onvo.ui.feature.notifications.NotificationIcons =
    me.onvo.ui.feature.notifications.NotificationIcons(
        newFollower = Res.drawable.notification_add_user,
        intoUser = Res.drawable.notification_into_user,
        // RN `NotificationsList.jsx:55-58`: 48dp ringtone glyph centered in the 120dp
        // empty-state circle. RN asset is `menu-bottom/ringtone-57-1660219237.png`; the
        // closest migrated PNG in `composeResources/drawable/` is `settings_ringing.png`.
        emptyStateRingtone = Res.drawable.settings_ringing,
    )

/**
 * Settings root row chrome (RN `screens/Settings/Main.jsx:20-67`): seven rows
 * each rendering a 24dp leading PNG + title + sublabel + the shared 24dp
 * trailing chevron. Published to `:ui` via
 * [me.onvo.ui.feature.settings.LocalSettingsIcons] because the generated `Res`
 * class is owned by `:composeApp`.
 */
private val settingsIcons: me.onvo.ui.feature.settings.SettingsIcons =
    me.onvo.ui.feature.settings.SettingsIcons(
        profile = Res.drawable.settings_user_general,
        account = Res.drawable.settings_user_account,
        safety = Res.drawable.settings_shield_done,
        inbox = Res.drawable.settings_email,
        notifications = Res.drawable.settings_ringing,
        timeline = Res.drawable.settings_layout,
        language = Res.drawable.settings_translate,
        chevronRight = Res.drawable.settings_chevron_right,
    )

/**
 * Brand-tinted social-link PNGs for the profile header row (task #107).
 * `:ui` publishes the [LocalSocialIcons] CompositionLocal; this is where the
 * generated `Res.drawable.social_*` handles bind to it — same module-graph
 * reason as the other icon bundles above.
 */
private val socialIcons: SocialIcons =
    SocialIcons(
        twitter = Res.drawable.social_x,
        instagram = Res.drawable.social_instagram,
        tiktok = Res.drawable.social_tiktok,
        youtube = Res.drawable.social_youtube,
        snapchat = Res.drawable.social_snapchat,
        facebook = Res.drawable.social_facebook,
        linkedIn = Res.drawable.social_linkedin,
        github = Res.drawable.social_github,
        reddit = Res.drawable.social_reddit,
        pinterest = Res.drawable.social_pinterest,
        spotify = Res.drawable.social_spotify,
        soundcloud = Res.drawable.social_soundcloud,
        whatsapp = Res.drawable.social_whatsapp,
        gmail = Res.drawable.social_gmail,
        anghami = Res.drawable.social_anghami,
        behance = Res.drawable.social_behance,
    )

/**
 * Search-screen magnifier icon. RN's pill input renders a 20×20 tinted
 * `search-123-1658435124.png` glyph overlay-left of the centered "Search"
 * placeholder (`screens/tabs/SearchScreen.jsx:40-43`). Migrated as
 * `icon_search_magnifier.png` and published to `:ui` via [LocalSearchIcons]
 * (task #115) — same `:ui` → `:composeApp` direction reason as the other
 * icon bundles in this file.
 */
private val searchIcons: me.onvo.ui.feature.search.SearchIcons =
    me.onvo.ui.feature.search.SearchIcons(
        magnifier = Res.drawable.icon_search_magnifier,
    )

@Composable
private fun ThemedRoot(
    themeRepository: ThemeRepository = koinInject(),
    languageRepository: me.onvo.domain.repository.LanguageRepository = koinInject(),
) {
    // Follow the user's selected theme (Settings → Language and Themes): System tracks the OS
    // light/dark setting, Light/Dark force that palette. OnvoTheme resolves System via
    // isSystemInDarkTheme(). (Previously this coerced System→Dark to keep the app dark-only; the
    // owner asked for the KMP app to honor the user's theme selection instead.)
    val themePref by themeRepository.current.collectAsStateWithLifecycle(initialValue = ThemePreference.System)
    val effective = themePref

    // RN parity (`contexts/Fonts.js`): on Arabic locale the app applies RTL +
    // loads the `arabic.ttf` typeface as a fallback so Arabic glyphs render
    // correctly. We surface both via CompositionLocals: a FontFamily fallback
    // and LayoutDirection. DECISIONS.md B.6 — RTL must be enabled in the port
    // (RN had it disabled).
    val language by languageRepository.current.collectAsStateWithLifecycle(initialValue = me.onvo.domain.settings.LanguagePreference.System)
    val arabicFont =
        androidx.compose.ui.text.font.FontFamily(
            org.jetbrains.compose.resources
                .Font(Res.font.arabic),
        )
    val layoutDirection =
        when (language) {
            me.onvo.domain.settings.LanguagePreference.Arabic -> androidx.compose.ui.unit.LayoutDirection.Rtl
            me.onvo.domain.settings.LanguagePreference.English -> androidx.compose.ui.unit.LayoutDirection.Ltr
            me.onvo.domain.settings.LanguagePreference.System -> androidx.compose.ui.platform.LocalLayoutDirection.current
        }

    OnvoTheme(themePreference = effective) {
        CompositionLocalProvider(
            LocalPostFooterIcons provides postFooterIcons,
            LocalDrawerIcons provides drawerIcons,
            LocalHomeHeaderIcons provides homeHeaderIcons,
            LocalQrHubIcons provides qrHubIcons,
            me.onvo.ui.feature.auth.LocalLoginIcons provides loginIcons,
            me.onvo.ui.feature.notifications.LocalNotificationIcons provides notificationIcons,
            me.onvo.ui.feature.settings.LocalSettingsIcons provides settingsIcons,
            me.onvo.ui.feature.search.LocalSearchIcons provides searchIcons,
            LocalSocialIcons provides socialIcons,
            me.onvo.ui.feature.stories.LocalStoryIcons provides storyIcons,
            LocalAppLogo provides Res.drawable.logo,
            me.onvo.ui.theme.LocalArabicFontFamily provides arabicFont,
            androidx.compose.ui.platform.LocalLayoutDirection provides layoutDirection,
        ) {
            OnvoNavHost(bottomTabIcons = bottomTabIcons)
        }
    }
}

/**
 * Start the saved-state registry before any child ViewModel is requested. A
 * session transition disposes the old owner, never the newly composed screen's.
 */
@Composable
internal fun rememberAppOwners(sessionUserId: String?): AppOwners {
    val owners = remember(sessionUserId) { AppOwners().also { it.start() } }
    DisposableEffect(owners) { onDispose { owners.dispose() } }
    return owners
}

/** Owner shared by app-root ViewModels for one signed-in identity or signed-out flow. */
internal class AppOwners :
    ViewModelStoreOwner,
    LifecycleOwner,
    SavedStateRegistryOwner,
    HasDefaultViewModelProviderFactory {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val viewModelStoreField = ViewModelStore()

    override val viewModelStore: ViewModelStore get() = viewModelStoreField
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    /**
     * Koin's `KoinViewModelFactory` reads `SAVED_STATE_REGISTRY_OWNER_KEY` and
     * `VIEW_MODEL_STORE_OWNER_KEY` from `CreationExtras` to construct a
     * `SavedStateHandle`. On Android these extras are populated by
     * `AbstractSavedStateViewModelFactory`; on Compose Desktop nothing does it
     * for us, so we expose them here as the owner's default extras.
     */
    override val defaultViewModelCreationExtras: CreationExtras get() =
        MutableCreationExtras().apply {
            set(SAVED_STATE_REGISTRY_OWNER_KEY, this@AppOwners)
            set(VIEW_MODEL_STORE_OWNER_KEY, this@AppOwners)
        }

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory
        get() = platformDefaultViewModelFactory()

    fun start() {
        savedStateController.performRestore(null)
        // Registers the SavedStateProvider keyed under SAVED_STATE_KEY in our
        // SavedStateRegistry — this is what Koin's `createSavedStateHandle()`
        // call looks up. Without this every viewModel { savedStateHandle = get() }
        // throws "enableSavedStateHandles() wasn't called prior to …".
        enableSavedStateHandles()
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    fun dispose() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        viewModelStoreField.clear()
    }

}

@Composable
private fun InstallUncaughtSink(bootError: androidx.compose.runtime.MutableState<String?>) {
    DisposableEffect(Unit) {
        val dispose =
            installPlatformUncaughtHandler { message ->
                if (bootError.value == null) bootError.value = message
            }
        onDispose { dispose() }
    }
}

@Composable
private fun StartupErrorScreen(message: String) {
    MaterialTheme {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFF1A0606))
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "ONVO failed to start",
                color = Color(0xFFFF6B6B),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                "An exception was thrown during initial composition. Verbatim stack trace below — paste it for diagnosis.",
                color = Color(0xFFEEEEEE),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                message,
                color = Color(0xFFFFE0E0),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            )
        }
    }
}
