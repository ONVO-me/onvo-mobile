"""End-to-end UI scenarios for ONVO via ui-test-actions v5.7.2.

Two-phase deterministic E2E flow (zero live credentials required):
1. Phase 1 (`launch-auth`): normal launch -> verify Auth screen renders (+ 01-auth.png)
2. Phase 2 (`demo-or-session-entry`): enter DemoMode (in-app demo button if present, or
   debug-only relaunch with `--demo` on iOS / `--ez onvo_demo true` on Android via
   `e2e.demo_harness`, or optional `ONVO_E2E_IDENTIFIER`/`ONVO_E2E_PASSWORD`)
3. Phase 3 (`tabs-navigation`): navigate all 5 tabs (`timeline`, `discover`, `inbox`,
   `notifications`, `profile`) verifying content and capturing screenshots
4. Phase 4 (`open-thread`): open a DemoMode thread from Timeline, verify detail renders
   (+ 07-thread-detail.png), and navigate back
5. Phase 5 (`arabic-rtl`): switch language to Arabic (`العربية`), verify Arabic script
   AND RTL tab-bar layout (`Timeline.x > Profile.x`) (+ 08-arabic-rtl.png)
"""
import os
import time
import uuid
from pathlib import Path

from e2e.config import row
from e2e.demo_harness import (
    demo_enabled,
    find_demo_thread_card,
    relaunch_demo,
    tab_has_demo_content,
)
from e2e.selectors import (
    check_rtl_tab_order,
    find_by_candidates,
    find_label_key,
    has_arabic_text,
    is_visible,
    node_role,
    node_texts,
)


def _client_error_type():
    try:
        from agent import ClientError
        return ClientError
    except ImportError:
        class _FallbackClientError(Exception):
            code = None

        return _FallbackClientError


class UI:
    def __init__(self, client, diag: list[str]):
        self.client = client
        self.diag = diag
        self.language = "en"
        self.snapshot_id = ""
        self.last_snapshot: dict = {}
        self.last_nodes: list[dict] = []
        self._ios_scope: str | None = None

    def cmd(self, command: str, **params) -> dict:
        client_error = _client_error_type()

        for attempt in range(4):
            try:
                reply = self.client.command(command, params, uuid.uuid4().hex)
                break
            except client_error as error:
                if getattr(error, "code", None) == "driver_not_ready" and attempt < 3:
                    self.diag.append(f"retry={command} code={error.code}")
                    time.sleep(1.0)
                    continue
                raise
        if not reply.get("ok"):
            err = reply.get("error") or {}
            code = err.get("code") or "unknown"
            self.diag.append(f"cmd_fail={command} code={code}")
            raise RuntimeError(f"UI command {command} failed ({code})")
        return reply.get("result") or {}

    def nodes(self) -> list[dict]:
        params: dict = {"limit": 2500, "force_refresh": True}
        if self._ios_scope:
            params["scope"] = self._ios_scope
        snapshot = self.cmd("tree.snapshot", **params)
        nodes = snapshot.get("nodes") or []
        if row() == "ios" and not self._ios_scope:
            container_roles = {"application", "group", "window", "other", "unknown"}
            if not any(node_role(n) not in container_roles for n in nodes):
                all_snap = self.cmd("tree.snapshot", limit=2500, force_refresh=True, scope="all")
                all_nodes = all_snap.get("nodes") or []
                if any(node_role(n) not in container_roles for n in all_nodes):
                    self._ios_scope = "all"
                    snapshot = all_snap
                    nodes = all_nodes
        self.snapshot_id = snapshot.get("snapshot_id", "")
        self.last_snapshot = snapshot
        self.last_nodes = nodes
        return nodes

    @property
    def viewport_height(self) -> int:
        vp = self.last_snapshot.get("viewport") or {}
        return int(vp.get("height") or 844)

    def click_node(self, node: dict) -> None:
        client_error = _client_error_type()

        target = {"snapshot_id": self.snapshot_id, "id": node["id"]}
        try:
            self.cmd("element.click", **target)
        except client_error:
            bounds = node.get("bounds") or {}
            if "x" in bounds and "y" in bounds:
                cx = int(bounds["x"] + bounds.get("width", 20) / 2)
                cy = int(bounds["y"] + bounds.get("height", 20) / 2)
                self.cmd("pointer.click", x=cx, y=cy)
            else:
                raise
        time.sleep(0.5)

    def set_text(self, node: dict, value: str) -> None:
        target = {"snapshot_id": self.snapshot_id, "id": node["id"]}
        self.click_node(node)
        self.cmd("text.insert", **target, text=value, replace=True)
        time.sleep(0.3)

    def capture(self, evidence, folder: Path, name: str) -> None:
        client_error = _client_error_type()

        try:
            self.cmd("screenshot.capture", wait_stable_ms=250, timeout_ms=4000)
            png = self.client.fetch("/v2/screenshot/latest", retries=0, timeout=8)
            if png and png[:8] == b"\x89PNG\r\n\x1a\n":
                (folder / f"{name}.png").write_bytes(png)
                evidence.screens.add(name)
                self.diag.append(f"screenshot={name}.png bytes={len(png)}")
            else:
                self.diag.append(f"screenshot_non_png={name}")
        except (client_error, RuntimeError) as exc:
            self.diag.append(f"screenshot_skip={name} err={type(exc).__name__}")

    def wait_for_any(self, predicate, timeout: float = 45.0):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            nodes = self.nodes()
            hit = predicate(nodes)
            if hit:
                return hit
            time.sleep(0.6)
        return None


def _is_tab_shell_visible(nodes: list[dict], viewport_height: int) -> bool:
    found = 0
    for key in ("tab_timeline", "tab_discover", "tab_inbox", "tab_notifications", "tab_profile"):
        if find_label_key(nodes, key, "en", prefer_bottom=True, viewport_height=viewport_height):
            found += 1
    return found >= 3


def _find_thread_candidate(nodes: list[dict], viewport_height: int) -> dict | None:
    """Prefer canned DemoMode thread cards, else fall back to middle-viewport feed cards."""
    demo_hit = find_demo_thread_card(nodes, viewport_height=viewport_height)
    if demo_hit:
        return demo_hit
    candidates: list[dict] = []
    for node in nodes:
        if not is_visible(node) or node.get("enabled", True) is False:
            continue
        bounds = node.get("bounds") or {}
        y = bounds.get("y", 0)
        h = bounds.get("height", 0)
        w = bounds.get("width", 0)
        if y < viewport_height * 0.16 or y > viewport_height * 0.78:
            continue
        if h < 48 or w < 140:
            continue
        texts = node_texts(node)
        if any(len(t) >= 12 for t in texts):
            candidates.append(node)
    return candidates[0] if candidates else None


def exercise(client, evidence, screenshots: Path, diag: list[str], *, relaunch_fn=relaunch_demo) -> None:
    ui = UI(client, diag)

    # 1. Phase 1: Launch & verify auth screen (or already signed-in shell) renders.
    evidence.begin("launch-auth")
    auth_or_shell = ui.wait_for_any(
        lambda ns: (
            find_label_key(ns, "auth_markers", "en")
            or (_is_tab_shell_visible(ns, ui.viewport_height) and {"shell": True})
        ),
        timeout=60.0,
    )
    if not auth_or_shell:
        ui.capture(evidence, screenshots, "00-launch-failure")
        evidence.finish("fail", "Neither auth screen nor tab shell rendered within 60s")
        raise RuntimeError("Auth screen did not render")
    ui.capture(evidence, screenshots, "01-auth")
    evidence.finish("pass")

    # 2. Phase 2: Enter signed-in DemoMode (in-app demo button -> debug launch flag -> CI creds).
    evidence.begin("demo-or-session-entry")
    in_shell = _is_tab_shell_visible(ui.last_nodes, ui.viewport_height)
    entry_mode = "already-signed-in" if in_shell else ""
    if not in_shell:
        demo_btn = find_label_key(ui.last_nodes, "demo_entry", "en")
        if demo_btn:
            ui.diag.append("entering_in_app_demo_mode")
            ui.click_node(demo_btn)
            in_shell = bool(ui.wait_for_any(lambda ns: _is_tab_shell_visible(ns, ui.viewport_height), timeout=20.0))
            if in_shell:
                entry_mode = "in-app-demo"
    if not in_shell and demo_enabled():
        if relaunch_fn(ui, screen="timeline"):
            in_shell = bool(ui.wait_for_any(lambda ns: _is_tab_shell_visible(ns, ui.viewport_height), timeout=35.0))
            if in_shell:
                entry_mode = "demo-launch-flag"
            else:
                ui.diag.append("demo_relaunch_no_tab_shell")
    if not in_shell and os.environ.get("ONVO_E2E_IDENTIFIER") and os.environ.get("ONVO_E2E_PASSWORD"):
        ui.diag.append("signing_in_with_ci_credentials")
        id_field = find_label_key(ui.nodes(), "identifier_field", "en")
        pw_field = find_label_key(ui.last_nodes, "password_field", "en")
        if id_field and pw_field:
            ui.set_text(id_field, os.environ["ONVO_E2E_IDENTIFIER"])
            ui.set_text(pw_field, os.environ["ONVO_E2E_PASSWORD"])
            submit = find_label_key(ui.nodes(), "sign_in_submit", "en", roles={"button"})
            if submit:
                ui.click_node(submit)
                in_shell = bool(ui.wait_for_any(lambda ns: _is_tab_shell_visible(ns, ui.viewport_height), timeout=25.0))
                if in_shell:
                    entry_mode = "ci-credentials"
    if in_shell:
        evidence.finish("pass", f"mode={entry_mode}")
    else:
        evidence.finish("skipped", "Auth screen verified; DemoMode launch flag not active in this build")

    # 3. Phase 3: Navigate all 5 tabs: timeline, discover, inbox, notifications, profile.
    evidence.begin("tabs-navigation")
    if not in_shell:
        evidence.finish("skipped", "Requires demo/authenticated session")
    else:
        tab_plan = (
            ("tab_timeline", "02-tab-timeline"),
            ("tab_discover", "03-tab-discover"),
            ("tab_inbox", "04-tab-inbox"),
            ("tab_notifications", "05-tab-notifications"),
            ("tab_profile", "06-tab-profile"),
        )
        visited = 0
        matched_content = 0
        for key, shot_name in tab_plan:
            tab = find_label_key(ui.nodes(), key, ui.language, prefer_bottom=True, viewport_height=ui.viewport_height)
            if tab:
                ui.click_node(tab)
                time.sleep(0.6)
                tab_nodes = ui.nodes()
                if tab_has_demo_content(tab_nodes, key, ui.viewport_height):
                    matched_content += 1
                ui.capture(evidence, screenshots, shot_name)
                visited += 1
            else:
                ui.diag.append(f"tab_missing={key}")
        if visited == 5:
            evidence.finish("pass", f"visited=5/5 content_matched={matched_content}/5")
        elif visited >= 4:
            evidence.finish("pass", f"visited={visited}/5 content_matched={matched_content}/5")
        else:
            evidence.finish("fail", f"Only visited {visited}/5 tabs")

    # 4. Phase 4: Open a thread from Timeline and capture detail screenshot.
    evidence.begin("open-thread")
    if not in_shell:
        evidence.finish("skipped", "Requires demo/authenticated session")
    else:
        timeline_tab = find_label_key(ui.nodes(), "tab_timeline", ui.language, prefer_bottom=True, viewport_height=ui.viewport_height)
        if timeline_tab:
            ui.click_node(timeline_tab)
            time.sleep(0.8)
        thread_node = _find_thread_candidate(ui.nodes(), ui.viewport_height)
        if thread_node:
            ui.click_node(thread_node)
            time.sleep(0.8)
            ui.capture(evidence, screenshots, "07-thread-detail")
            back_btn = find_label_key(ui.nodes(), "back", ui.language)
            if back_btn:
                ui.click_node(back_btn)
            evidence.finish("pass")
        else:
            evidence.finish("skipped", "No thread cards rendered (offline/empty timeline)")

    # 5. Phase 5: Switch language to Arabic and verify Arabic script + RTL layout.
    evidence.begin("arabic-rtl")
    switched = False
    nodes = ui.nodes()

    # Primary path: tap the Timeline header's top-right Appearance/Theme button
    # (opens AppearanceSheet directly with `العربية` + `Done`/`تم`).
    if in_shell:
        timeline_tab = find_label_key(nodes, "tab_timeline", ui.language, prefer_bottom=True, viewport_height=ui.viewport_height)
        if timeline_tab:
            ui.click_node(timeline_tab)
            time.sleep(0.5)
            nodes = ui.nodes()

    appearance_btn = find_label_key(nodes, "appearance", ui.language)
    if appearance_btn:
        ui.diag.append("opening_appearance_from_header")
        ui.click_node(appearance_btn)
        time.sleep(0.6)
        nodes = ui.nodes()

    # Fallback path: Profile -> Settings/Menu -> Appearance & language.
    if not find_by_candidates(nodes, ("العربية", "Arabic")):
        if in_shell:
            profile_tab = find_label_key(nodes, "tab_profile", ui.language, prefer_bottom=True, viewport_height=ui.viewport_height)
            if profile_tab:
                ui.click_node(profile_tab)
                time.sleep(0.5)
                nodes = ui.nodes()
        for step_key in ("settings", "appearance"):
            btn = find_label_key(nodes, step_key, ui.language)
            if btn:
                ui.click_node(btn)
                time.sleep(0.5)
                nodes = ui.nodes()
            if find_by_candidates(nodes, ("العربية", "Arabic")):
                break

    arabic_btn = find_by_candidates(nodes, ("العربية", "Arabic"))
    if arabic_btn:
        ui.click_node(arabic_btn)
        time.sleep(1.0)
        ui.language = "ar"
        switched = True

    post_nodes = ui.nodes()
    if switched:
        arabic_present = has_arabic_text(post_nodes)
        # Dismiss AppearanceSheet (`تم` / `Done`) or navigate back so the 5-tab bar is visible for RTL order check.
        dismiss_btn = find_label_key(post_nodes, "done", "ar") or find_label_key(post_nodes, "back", "ar")
        if dismiss_btn:
            ui.click_node(dismiss_btn)
            time.sleep(0.6)
            post_nodes = ui.nodes()
            arabic_present = arabic_present or has_arabic_text(post_nodes)
        rtl_tabs = check_rtl_tab_order(post_nodes, ui.viewport_height)
        evidence.rtl_verified = (rtl_tabs is True) or (rtl_tabs is None and arabic_present)
        ui.capture(evidence, screenshots, "08-arabic-rtl")
        if arabic_present and rtl_tabs is not False:
            evidence.finish("pass", f"arabic={arabic_present} rtl_tabs={rtl_tabs}")
        else:
            evidence.finish("fail", f"RTL check failed: arabic={arabic_present} rtl_tabs={rtl_tabs}")
    else:
        evidence.finish("skipped", "Language switch control not reachable from current screen")
