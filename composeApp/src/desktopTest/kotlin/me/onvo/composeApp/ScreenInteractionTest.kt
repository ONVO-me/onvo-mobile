package me.onvo.composeApp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue
import me.onvo.composeApp.di.appModules
import me.onvo.domain.settings.ThemePreference
import me.onvo.ui.common.AppLocale
import me.onvo.ui.common.OnvoLocaleProvider
import me.onvo.ui.feature.auth.AuthRoot
import me.onvo.ui.feature.settings.SettingsRoot
import me.onvo.ui.navigation.TopLevelBackStack
import me.onvo.ui.theme.OnvoTheme
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

/**
 * Terminal-driven interaction verification using `runDesktopComposeUiTest` against the production
 * Koin graph (DemoMode offline transport).
 */
@OptIn(ExperimentalTestApi::class)
class ScreenInteractionTest {
    @BeforeTest
    fun startDi() {
        if (GlobalContext.getOrNull() == null) {
            startKoin { modules(appModules(demoMode = true) + module { single { SavedStateHandle() } }) }
        }
    }

    /** Form fill: typing into the Auth identifier field reflects the entered text. */
    @Test
    fun `auth form accepts typed identifier`() = runDesktopComposeUiTest(width = 390, height = 844) {
        setContent {
            Harnessed {
                AuthRoot(onOpenUrl = {})
            }
        }
        waitForIdle()
        onAllNodes(hasSetTextAction())[0].performTextInput("alice")
        waitForIdle()
        onNodeWithText("alice").assertIsDisplayed()
    }

    /** Action trigger: clicking the Account settings row fires its navigation callback. */
    @Test
    fun `settings row click triggers navigation`() = runDesktopComposeUiTest(width = 390, height = 844) {
        var accountClicked = false
        setContent {
            Harnessed {
                SettingsRoot(
                    onNavigateProfile = {},
                    onNavigateAccount = { accountClicked = true },
                    onNavigateSafety = {},
                    onNavigateInbox = {},
                    onNavigateNotifications = {},
                )
            }
        }
        waitForIdle()
        onNodeWithText("Account", substring = true).performClick()
        waitForIdle()
        assertTrue(accountClicked, "clicking the 'Account' row should invoke onNavigateAccount")
    }

    @Test
    fun `TopLevelBackStack + NavDisplay push, tab-switch retain, pop`() = runDesktopComposeUiTest(width = 390, height = 844) {
        setContent {
            Harnessed {
                val nav = remember { TopLevelBackStack<Any>(NavTestHome) }
                Column {
                    TextButton(onClick = { nav.add(NavTestDetail) }) { Text("pushDetail") }
                    TextButton(onClick = { nav.switchTopLevel(NavTestDiscovery) }) { Text("toDiscovery") }
                    TextButton(onClick = { nav.switchTopLevel(NavTestHome) }) { Text("toHome") }
                    TextButton(onClick = { nav.removeLast() }) { Text("back") }
                    NavDisplay(
                        backStack = nav.backStack,
                        onBack = { nav.removeLast() },
                        entryDecorators =
                            listOf(
                                rememberSaveableStateHolderNavEntryDecorator(),
                                rememberViewModelStoreNavEntryDecorator(),
                            ),
                        entryProvider =
                            entryProvider {
                                entry<NavTestHome> { Text("HOME_screen") }
                                entry<NavTestDetail> { Text("DETAIL_screen") }
                                entry<NavTestDiscovery> { Text("DISCOVERY_screen") }
                            },
                    )
                }
            }
        }
        waitForIdle()
        onNodeWithText("HOME_screen").assertIsDisplayed()
        onNodeWithText("pushDetail").performClick()
        waitForIdle()
        onNodeWithText("DETAIL_screen").assertIsDisplayed()
        onNodeWithText("toDiscovery").performClick()
        waitForIdle()
        onNodeWithText("DISCOVERY_screen").assertIsDisplayed()
        onNodeWithText("toHome").performClick()
        waitForIdle()
        onNodeWithText("DETAIL_screen").assertIsDisplayed()
        onNodeWithText("back").performClick()
        waitForIdle()
        onNodeWithText("HOME_screen").assertIsDisplayed()
    }

    @Composable
    private fun Harnessed(content: @Composable () -> Unit) {
        val owners = remember { InteractionOwners().also { it.start() } }
        CompositionLocalProvider(
            LocalLifecycleOwner provides owners,
            LocalSavedStateRegistryOwner provides owners,
            LocalViewModelStoreOwner provides owners,
        ) {
            OnvoTheme(themePreference = ThemePreference.Dark) {
                OnvoLocaleProvider(locale = AppLocale.En) {
                    Box(Modifier.size(390.dp, 844.dp)) { content() }
                }
            }
        }
    }

    private class InteractionOwners :
        ViewModelStoreOwner,
        LifecycleOwner,
        SavedStateRegistryOwner,
        HasDefaultViewModelProviderFactory {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)
        private val store = ViewModelStore()

        override val viewModelStore: ViewModelStore get() = store
        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

        override val defaultViewModelCreationExtras: CreationExtras
            get() =
                MutableCreationExtras().apply {
                    set(SAVED_STATE_REGISTRY_OWNER_KEY, this@InteractionOwners)
                    set(VIEW_MODEL_STORE_OWNER_KEY, this@InteractionOwners)
                }

        override val defaultViewModelProviderFactory: ViewModelProvider.Factory
            get() = platformDefaultViewModelFactory()

        fun start() {
            savedStateController.performRestore(null)
            enableSavedStateHandles()
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        }
    }
}

private data object NavTestHome

private data object NavTestDetail

private data object NavTestDiscovery
