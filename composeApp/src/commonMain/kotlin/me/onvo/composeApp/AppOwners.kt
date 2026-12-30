package me.onvo.composeApp

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner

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

    fun handleEvent(event: Lifecycle.Event) {
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            lifecycleRegistry.handleLifecycleEvent(event)
        }
    }

    fun dispose() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        viewModelStoreField.clear()
    }
}

/**
 * Provides ViewModelStore / SavedStateRegistry owners for non-Android roots.
 * Pass [preserveLifecycle] = `true` on iOS so Compose Multiplatform's real UIKit
 * `LocalLifecycleOwner` (which dispatches `ON_STOP`/`ON_START` on background/foreground)
 * stays active instead of being shadowed by a static `RESUMED` registry.
 */
@Composable
internal fun WithAppOwners(
    preserveLifecycle: Boolean = false,
    content: @Composable () -> Unit,
) {
    val owners = rememberAppOwners(null)
    if (preserveLifecycle) {
        val parentLifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(parentLifecycle, owners) {
            val observer =
                LifecycleEventObserver { _, event ->
                    if (event != Lifecycle.Event.ON_DESTROY) owners.handleEvent(event)
                }
            parentLifecycle.addObserver(observer)
            onDispose { parentLifecycle.removeObserver(observer) }
        }
        CompositionLocalProvider(
            LocalSavedStateRegistryOwner provides owners,
            LocalViewModelStoreOwner provides owners,
            content = content,
        )
    } else {
        CompositionLocalProvider(
            LocalLifecycleOwner provides owners,
            LocalSavedStateRegistryOwner provides owners,
            LocalViewModelStoreOwner provides owners,
            content = content,
        )
    }
}
