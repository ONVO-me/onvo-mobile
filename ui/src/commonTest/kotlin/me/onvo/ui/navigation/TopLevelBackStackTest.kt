package me.onvo.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pure-logic tests for the Nav3 multi-tab [TopLevelBackStack] (no Compose UI). Locks the behaviour the
 * migrated [OnvoNavHost] relies on: a single flattened back stack across visited tabs, independent
 * per-tab history retained across switches, and Nav3-native system back that pops within a tab then
 * falls back through previously-visited tabs.
 */
private sealed interface R {
    data object Home : R

    data object Discovery : R

    data object Messages : R

    data class Detail(
        val id: String,
    ) : R
}

class TopLevelBackStackTest {
    @Test
    fun initial_state_is_just_the_start_root() {
        val s = TopLevelBackStack<R>(R.Home)
        assertEquals(listOf(R.Home), s.backStack.toList())
        assertEquals(R.Home, s.topLevelKey)
    }

    @Test
    fun add_pushes_onto_the_active_tab() {
        val s = TopLevelBackStack<R>(R.Home)
        s.add(R.Detail("1"))
        assertEquals(listOf(R.Home, R.Detail("1")), s.backStack.toList())
    }

    @Test
    fun switching_to_a_new_tab_seeds_it_and_flattens_in_visit_order() {
        val s = TopLevelBackStack<R>(R.Home)
        s.add(R.Detail("h"))
        s.switchTopLevel(R.Discovery)
        assertEquals(listOf(R.Home, R.Detail("h"), R.Discovery), s.backStack.toList())
        assertEquals(R.Discovery, s.topLevelKey)
    }

    @Test
    fun switching_back_retains_each_tabs_history_and_moves_active_to_end() {
        val s = TopLevelBackStack<R>(R.Home)
        s.add(R.Detail("h")) // Home: [Home, Detail h]
        s.switchTopLevel(R.Discovery)
        s.add(R.Detail("d")) // Discovery: [Discovery, Detail d]
        s.switchTopLevel(R.Home) // re-select Home → its stack moves to the end
        assertEquals(listOf(R.Discovery, R.Detail("d"), R.Home, R.Detail("h")), s.backStack.toList())
        assertEquals(R.Detail("h"), s.backStack.last(), "Home's pushed route is retained on top")
    }

    @Test
    fun removeLast_pops_within_the_active_tab() {
        val s = TopLevelBackStack<R>(R.Home)
        s.add(R.Detail("1"))
        s.removeLast()
        assertEquals(listOf(R.Home), s.backStack.toList())
        assertEquals(R.Home, s.topLevelKey)
    }

    @Test
    fun removeLast_at_a_tab_root_falls_back_to_the_previous_tab() {
        val s = TopLevelBackStack<R>(R.Home)
        s.switchTopLevel(R.Discovery) // [Home, Discovery]
        s.removeLast() // pop the Discovery root → back to Home
        assertEquals(listOf(R.Home), s.backStack.toList())
        assertEquals(R.Home, s.topLevelKey)
    }

    @Test
    fun system_back_cycles_through_visited_tabs() {
        val s = TopLevelBackStack<R>(R.Home)
        s.switchTopLevel(R.Discovery)
        s.switchTopLevel(R.Messages) // [Home, Discovery, Messages]
        s.removeLast()
        assertEquals(R.Discovery, s.topLevelKey)
        assertEquals(listOf(R.Home, R.Discovery), s.backStack.toList())
        s.removeLast()
        assertEquals(R.Home, s.topLevelKey)
        assertEquals(listOf(R.Home), s.backStack.toList())
    }

    @Test
    fun removeLast_is_a_noop_at_the_single_start_root() {
        val s = TopLevelBackStack<R>(R.Home)
        s.removeLast()
        s.removeLast()
        assertEquals(listOf(R.Home), s.backStack.toList())
        assertEquals(R.Home, s.topLevelKey)
    }

    // ── activeStackDepth — drives bottom-bar visibility (1 == at a tab root → bar shown). ──

    @Test
    fun activeStackDepth_is_1_at_a_tab_root() {
        val s = TopLevelBackStack<R>(R.Home)
        assertEquals(1, s.activeStackDepth, "fresh start is at the Home root")
    }

    @Test
    fun activeStackDepth_grows_with_pushes_and_shrinks_with_pops() {
        val s = TopLevelBackStack<R>(R.Home)
        s.add(R.Detail("1"))
        assertEquals(2, s.activeStackDepth, "pushing a detail deepens the active tab → bar hidden")
        s.add(R.Detail("2"))
        assertEquals(3, s.activeStackDepth)
        s.removeLast()
        assertEquals(2, s.activeStackDepth)
        s.removeLast()
        assertEquals(1, s.activeStackDepth, "back to the tab root → bar shown again")
    }

    @Test
    fun activeStackDepth_is_per_tab_not_the_flattened_total() {
        val s = TopLevelBackStack<R>(R.Home)
        s.add(R.Detail("h")) // Home: [Home, Detail h] → depth 2
        s.switchTopLevel(R.Discovery) // Discovery freshly seeded at its root
        // Flattened backStack is [Home, Detail h, Discovery] (size 3), but the ACTIVE tab
        // (Discovery) is at its root, so the bar must show: depth is per-tab, not the total.
        assertEquals(3, s.backStack.size)
        assertEquals(1, s.activeStackDepth, "switching to a fresh tab lands on its root regardless of other tabs")
        s.switchTopLevel(R.Home) // re-select Home → its retained [Home, Detail h] is active again
        assertEquals(2, s.activeStackDepth, "returning to a tab restores its own depth → bar stays hidden on its detail")
    }

    @Test
    fun popToTabRoot_pops_pushed_routes_and_returns_false_when_already_at_root() {
        val s = TopLevelBackStack<R>(R.Home)
        assertEquals(false, s.popToTabRoot(R.Home))
        s.add(R.Detail("1"))
        s.add(R.Detail("2"))
        assertEquals(true, s.popToTabRoot(R.Home))
        assertEquals(listOf(R.Home), s.backStack.toList())
        assertEquals(1, s.activeStackDepth)
        assertEquals(false, s.popToTabRoot(R.Home))
    }

    @Test
    fun replaceTabStack_switches_tab_and_replaces_its_sub_stack_deterministically() {
        val s = TopLevelBackStack<R>(R.Home)
        s.add(R.Detail("h"))
        s.switchTopLevel(R.Messages)
        s.add(R.Detail("stale"))
        s.replaceTabStack(R.Messages, listOf(R.Detail("dm-list"), R.Detail("dm-thread")))

        assertEquals(R.Messages, s.topLevelKey)
        assertEquals(3, s.activeStackDepth)
        assertEquals(
            listOf(R.Home, R.Detail("h"), R.Messages, R.Detail("dm-list"), R.Detail("dm-thread")),
            s.backStack.toList(),
        )
    }

    @Test
    fun snapshot_and_restore_preserve_visit_order_and_segments() {
        val s = TopLevelBackStack<R>(R.Home)
        s.add(R.Detail("h"))
        s.switchTopLevel(R.Discovery)
        s.add(R.Detail("d"))
        s.switchTopLevel(R.Home)

        val restored = TopLevelBackStack.restore(s.snapshot(), fallbackStart = R.Home)
        assertEquals(s.topLevelKey, restored.topLevelKey)
        assertEquals(s.activeStackDepth, restored.activeStackDepth)
        assertEquals(s.backStack.toList(), restored.backStack.toList())
    }
}
