package me.onvo.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Navigation 3 multi-tab back stack — the official AndroidX `nav3-recipes` "multiple back stacks"
 * (`commonui`) model, ported to `commonMain` with JSON state-restoration support so per-tab back
 * stacks survive process death and configuration changes.
 *
 * It keeps one [SnapshotStateList] per *visited* top-level destination (a bottom tab) and exposes a
 * single **flattened** [backStack] = every visited tab's sub-stack concatenated in visit order.
 * Feeding that one flattened list to a single [androidx.navigation3.ui.NavDisplay] yields:
 *  - **Independent per-tab history** — each tab keeps its own pushes.
 *  - **Tab state + per-entry ViewModelStores preserved across tab switches** — inactive tabs stay in
 *    the flattened back stack, so `rememberViewModelStoreNavEntryDecorator` clears a screen's
 *    ViewModel only on a *real* pop, never on a tab switch.
 *  - **Process-death persistence** — [rememberSavedTopLevelBackStack] serializes the ordered
 *    per-tab segments through `kotlinx.serialization` into `rememberSaveable`.
 *  - **Nav3-native system back** — [removeLast] pops within the active tab, then falls back through
 *    previously-visited tabs, exiting only when a single tab root remains.
 */
class TopLevelBackStack<T : Any>(
    startKey: T,
) {
    // One stack per visited top-level (tab) key, in visit order; lazily created on first selection.
    private val topLevelStacks: LinkedHashMap<T, SnapshotStateList<T>> =
        linkedMapOf(startKey to mutableStateListOf(startKey))

    /** The currently-selected top-level (tab) key. */
    var topLevelKey: T by mutableStateOf(startKey)
        private set

    /** Flattened back stack rendered by NavDisplay: all visited tabs' sub-stacks, concatenated. */
    val backStack: SnapshotStateList<T> = mutableStateListOf(startKey)

    /**
     * Depth of the currently-active tab's sub-stack — `1` means that tab is showing its root
     * destination with nothing pushed on top.
     */
    val activeStackDepth: Int
        get() = topLevelStacks[topLevelKey]?.size ?: 1

    private fun updateBackStack() {
        Snapshot.withMutableSnapshot {
            backStack.clear()
            backStack.addAll(topLevelStacks.flatMap { it.value })
        }
    }

    /**
     * Select a top-level destination (bottom tab). First visit seeds its root; re-selecting an
     * already-visited tab moves it to the end (most-recent-visit order).
     */
    fun switchTopLevel(key: T) {
        if (topLevelStacks[key] == null) {
            topLevelStacks[key] = mutableStateListOf(key)
        } else {
            topLevelStacks.remove(key)?.let { topLevelStacks[key] = it }
        }
        topLevelKey = key
        updateBackStack()
    }

    /** Push a route onto the active tab's stack. */
    fun add(key: T) {
        topLevelStacks[topLevelKey]?.add(key)
        updateBackStack()
    }

    /**
     * Pop the given tab back to its root. Returns `true` if at least one pushed destination was
     * popped, or `false` if the tab was already at its root (useful for iOS tab re-tap: pop to
     * root when deep, scroll to top when already at root).
     */
    fun popToTabRoot(key: T): Boolean {
        val stack = topLevelStacks[key] ?: return false
        if (stack.size <= 1) return false
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        updateBackStack()
        return true
    }

    /**
     * Switch to [tab], clear any prior pushed routes on that tab, and push [pushedRoutes] in order.
     * Used for push-notification and `onvo://` deep-link routing so tapping a deep link lands on
     * a deterministic stack inside the target tab.
     */
    fun replaceTabStack(
        tab: T,
        pushedRoutes: List<T>,
    ) {
        val segment = mutableStateListOf(tab).apply { addAll(pushedRoutes) }
        topLevelStacks.remove(tab)
        topLevelStacks[tab] = segment
        topLevelKey = tab
        updateBackStack()
    }

    /** Publishing closes its completed composer and returns to the chosen tab's root. */
    fun returnToRoot(key: T) {
        topLevelStacks[topLevelKey]?.let { while (it.size > 1) it.removeAt(it.lastIndex) }
        val target = topLevelStacks.remove(key) ?: mutableStateListOf(key)
        while (target.size > 1) target.removeAt(target.lastIndex)
        topLevelStacks[key] = target
        topLevelKey = key
        updateBackStack()
    }

    /**
     * Pop the top of the flattened back stack. Popping a tab's root removes that whole tab segment
     * and selects the previously-visited tab. No-op once a single root remains.
     */
    fun removeLast() {
        if (backStack.size <= 1) return
        val removedKey = topLevelStacks[topLevelKey]?.removeLastOrNull()
        topLevelStacks.remove(removedKey)
        topLevelKey = topLevelStacks.keys.last()
        updateBackStack()
    }

    /** Export ordered per-tab segments (visit order; active tab is last) for state saving. */
    fun snapshot(): List<List<T>> = topLevelStacks.values.map { it.toList() }

    companion object {
        /**
         * Rebuild a [TopLevelBackStack] from [segments] produced by [snapshot]. Empty or malformed
         * segments are ignored; if nothing valid remains, falls back to [fallbackStart].
         */
        fun <T : Any> restore(
            segments: List<List<T>>,
            fallbackStart: T,
        ): TopLevelBackStack<T> {
            val valid = segments.filter { it.isNotEmpty() }
            if (valid.isEmpty()) return TopLevelBackStack(fallbackStart)
            val result = TopLevelBackStack(valid.first().first())
            result.topLevelStacks.clear()
            for (segment in valid) {
                val tabRoot = segment.first()
                result.topLevelStacks.remove(tabRoot)
                result.topLevelStacks[tabRoot] = mutableStateListOf<T>().apply { addAll(segment) }
            }
            result.topLevelKey = result.topLevelStacks.keys.last()
            result.updateBackStack()
            return result
        }
    }
}

private val backStackSegmentsSerializer =
    ListSerializer(ListSerializer(OnvoRoute.serializer()))

/** Encode all per-tab back stacks to compact JSON for process-death state saving. */
fun TopLevelBackStack<OnvoRoute>.encodeToJson(json: Json = OnvoRouteJson): String =
    json.encodeToString(backStackSegmentsSerializer, snapshot())

/**
 * Restore a [TopLevelBackStack] from JSON produced by [encodeToJson]. Any corrupt or incompatible
 * payload (e.g. after an app upgrade drops a route) falls back cleanly to [fallbackStart].
 */
fun decodeTopLevelBackStack(
    encoded: String,
    fallbackStart: OnvoRoute,
    json: Json = OnvoRouteJson,
): TopLevelBackStack<OnvoRoute> =
    try {
        val segments = json.decodeFromString(backStackSegmentsSerializer, encoded)
        TopLevelBackStack.restore(segments, fallbackStart)
    } catch (_: SerializationException) {
        TopLevelBackStack(fallbackStart)
    } catch (_: IllegalArgumentException) {
        TopLevelBackStack(fallbackStart)
    }

/**
 * Remember a [TopLevelBackStack] that survives configuration changes and Android process death via
 * `rememberSaveable` + `kotlinx.serialization`.
 */
@Composable
fun rememberSavedTopLevelBackStack(startKey: OnvoRoute): TopLevelBackStack<OnvoRoute> =
    rememberSaveable(
        startKey,
        saver =
            Saver(
                save = { it.encodeToJson() },
                restore = { decodeTopLevelBackStack(it, startKey) },
            ),
    ) {
        TopLevelBackStack(startKey)
    }
