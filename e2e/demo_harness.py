"""Debug-only E2E DemoMode relaunch and fixture verification helpers.

Mirrors iOS `DemoMode.swift` (paired with `:data` `DemoModeEngine` and `composeApp`
launch flags):
  - Android (debug only): `adb shell am start ... --ez onvo_demo true [--es onvo_demo_screen <screen>]`
  - iOS x86sim (debug only): `x86sim launch --env ONVO_DEMO=1 [--env ONVO_DEMO_SCREEN=<screen>] <bundle> -- --demo`

Phase 1 of `e2e/scenarios.py` launches normally (no flag) to verify the signed-out Auth
screen; Phase 2 calls `relaunch_demo()` to boot directly into the canned signed-in
session (`@maya` / Maya Adeyemi) so all 5 tabs, thread detail, and Arabic RTL run
deterministically on CI with zero live credentials.
"""
import os
import time

from e2e.config import app_id, row
from e2e.selectors import find_by_candidates

# Canned markers from apps/ios/Sources/Demo/DemoMode.swift / DemoModeEngine.
DEMO_THREAD_MARKERS = (
    "liquid glass timeline",
    "consistency beats motivation",
    "shipped my side project",
    "morning walk, then back to building",
    "asked you all anything",
    "Noah Carter",
    "Sara Rahman",
    "Dev Patel",
)

DEMO_TAB_MARKERS = {
    "tab_timeline": DEMO_THREAD_MARKERS,
    "tab_discover": ("Imani Cole", "Priya Nair", "Marco Ruiz", "Yuki Tanaka", "Discover", "Search"),
    "tab_inbox": ("Inbox", "الوارد", "Anonymous", "question", "Maya"),
    "tab_notifications": ("Notifications", "الإشعارات", "Noah", "Sara", "liked", "followed"),
    "tab_profile": ("Maya Adeyemi", "maya", "Edit profile", "Threads", "Followers"),
}


def demo_enabled() -> bool:
    """Enabled by default in CI debug E2E runs; set ONVO_E2E_DEMO=0 to opt out."""
    return os.environ.get("ONVO_E2E_DEMO", "1").strip() != "0"


def find_demo_thread_card(nodes: list[dict], viewport_height: int = 844) -> dict | None:
    """Prefer a known DemoMode thread card before falling back to geometry heuristics."""
    return find_by_candidates(nodes, DEMO_THREAD_MARKERS, viewport_height=viewport_height)


def tab_has_demo_content(nodes: list[dict], tab_key: str, viewport_height: int = 844) -> bool:
    markers = DEMO_TAB_MARKERS.get(tab_key, ())
    if not markers:
        return True
    return find_by_candidates(nodes, markers, viewport_height=viewport_height) is not None


def relaunch_demo(ui, *, screen: str = "timeline", ready_timeout: float = 45.0) -> bool:
    """Terminate the current signed-out process and relaunch with the debug demo flag."""
    target = row()
    bundle = app_id()
    ui.diag.append(f"relaunch_demo target={target} screen={screen}")

    # Ask the driver to terminate first when supported; fall back to platform CLI.
    try:
        ui.cmd("app.terminate", id=bundle)
        time.sleep(0.6)
    except Exception:
        pass

    if target == "android":
        from e2e import android
        android.force_stop(bundle)
        time.sleep(0.5)
        android.launch(bundle, demo=True, demo_screen=screen)
        deadline = time.monotonic() + ready_timeout
        while time.monotonic() < deadline:
            if android.foreground(bundle):
                time.sleep(1.0)
                return True
            time.sleep(0.6)
        return False

    if target == "ios":
        from e2e import x86sim
        x86sim.terminate(bundle)
        time.sleep(0.8)
        x86sim.launch(bundle, demo=True, demo_screen=screen)
        deadline = time.monotonic() + ready_timeout
        while time.monotonic() < deadline:
            if x86sim.foreground(bundle):
                time.sleep(1.2)
                return True
            time.sleep(0.8)
        return False

    raise ValueError(f"Unsupported ONVO_ROW for demo relaunch: {target}")
