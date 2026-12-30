"""Controlled Apples-to-Apples S1-S5 iOS Resource & Frame Telemetry Benchmark Driver.

Executes the EXACT same 5 isolated scenarios (S1-S5) with identical gestures,
wait cadences, and viewport interactions against BOTH Native Swift (`oblien/onvo/apps/ios`)
and KMP iOS (`ONVO-me/onvo-mobile`) inside `x86sim`.

Writes `$ONVO_WORK/perf_windows.json` with exact epoch-ms scenario windows so
`e2e/perf_aggregate.py` joins them with `PerfTelemetryProbe.swift`'s 1s Mach/CADisplayLink
JSONL telemetry stream.
"""
import json
import os
import time
from pathlib import Path

from e2e.config import app_id, row
from e2e.live_suite import (
    _dismiss_ios_alerts,
    _dismiss_overlay_or_back,
    _dump_labels,
    _find_live_thread_card,
    _find_single_input,
    _is_tab_shell_visible,
    _is_welcome_visible,
    _set_appearance_via_settings,
    _swipe,
    _tap_tab,
    _viewport,
)
from e2e.selectors import find_by_candidates, find_label_key, is_visible, node_role, node_texts


def _now_ms() -> int:
    return int(time.time() * 1000)


def _save_windows(windows: dict) -> Path:
    work = Path(os.environ["ONVO_WORK"])
    out = work / "perf_windows.json"
    out.write_text(json.dumps(windows, indent=2), encoding="utf-8")
    return out


def _dismiss_profile_setup(ui) -> bool:
    nodes = ui.nodes()
    if not find_by_candidates(nodes, ("complete your profile", "أكمل ملفك الشخصي")):
        return False
    # Wait for OnvoSheet's slide-up spring (`graphicsLayer { translationY }`) to finish settling on x86sim;
    # Compose semantics report the final untranslated bounds before the visual sheet finishes sliding up.
    time.sleep(1.8)
    vw, vh = _viewport(ui)

    for attempt in range(3):
        nodes = ui.nodes()
        if not find_by_candidates(nodes, ("complete your profile", "أكمل ملفك الشخصي")):
            return True
        # 1. SwiftUI "Not now" / "Skip" button
        btn = find_by_candidates(
            nodes,
            ("not now", "skip", "ليس الآن", "تخطي"),
        )
        if btn:
            ui.diag.append(f"profile_setup_dismiss=not_now attempt={attempt}")
            ui.click_node(btn)
            time.sleep(1.4)
            continue

        # 2. Small top-right X button (skip full-screen modal scrim at 0,0) via direct pointer tap
        x_btn = None
        for n in nodes:
            if not is_visible(n) or n.get("enabled", True) is False:
                continue
            bb = n.get("bounds") or {}
            w, h = bb.get("width", 0), bb.get("height", 0)
            x, y = bb.get("x", 0), bb.get("y", 999)
            if w <= 0 or h <= 0 or w > 120 or h > 120 or y >= vh * 0.28:
                continue
            if any(t.lower().strip() in {"close", "إغلاق", "done", "تم"} for t in node_texts(n)):
                x_btn = n
                break
        if x_btn is not None and attempt == 0:
            bb = x_btn.get("bounds") or {}
            cx = int(bb["x"] + bb.get("width", 36) / 2)
            cy = int(bb["y"] + bb.get("height", 36) / 2)
            ui.diag.append(f"profile_setup_dismiss=pointer_x ({cx},{cy}) bb={bb}")
            ui.cmd("pointer.click", x=cx, y=cy)
            time.sleep(1.6)
            continue

        # 3. Drag the sheet handle down to dismiss (`OnvoSheet` draggable)
        if attempt == 1:
            ui.diag.append("profile_setup_dismiss=swipe_down")
            _fast_fling(ui, vw // 2, int(vh * 0.14), vw // 2, int(vh * 0.88))
            time.sleep(1.6)
            continue

        # 4. Tap the visible dark scrim strip above the sheet rounded corner
        ui.diag.append("profile_setup_dismiss=scrim_top_tap")
        ui.cmd("pointer.click", x=28, y=64)
        time.sleep(1.6)

    return not bool(find_by_candidates(ui.nodes(), ("complete your profile", "أكمل ملفك الشخصي")))


def _ensure_signed_in(ui, screenshots: Path, evidence) -> None:
    identifier = os.environ.get("ONVO_E2E_IDENTIFIER", "").strip()
    password = os.environ.get("ONVO_E2E_PASSWORD", "").strip()
    if not identifier or not password:
        raise RuntimeError("ONVO_E2E_IDENTIFIER and ONVO_E2E_PASSWORD are required")

    def _ready_pred(ns: list[dict]):
        if _dismiss_ios_alerts(ui, max_rounds=1):
            return None
        return (
            find_label_key(ns, "auth_markers", "en")
            or (_is_tab_shell_visible(ns, ui.viewport_height, "en") and {"shell": True})
        )

    if not ui.wait_for_any(_ready_pred, timeout=60.0):
        raise RuntimeError("App did not render Welcome or Tab Shell within 60s")
    _dismiss_ios_alerts(ui, max_rounds=4, initial_wait=1.2)
    _dismiss_profile_setup(ui)

    if _is_tab_shell_visible(ui.nodes(), ui.viewport_height, "en"):
        return

    # Welcome -> Continue with username / email
    email_btn = find_label_key(ui.last_nodes, "email_entry", "en")
    if email_btn:
        ui.click_node(email_btn)
        time.sleep(1.2)

    id_field = ui.wait_for_any(lambda ns: _find_single_input(ns, "identifier_field"), timeout=15.0)
    if not id_field:
        raise RuntimeError("Could not locate identifier field")
    ui.set_text(id_field, identifier)
    time.sleep(0.5)

    next_btn = find_label_key(ui.nodes(), "step_continue", "en")
    if next_btn:
        ui.click_node(next_btn)
        time.sleep(2.0)

    def _is_password_step(ns: list[dict]) -> bool:
        if find_by_candidates(ns, ("your username or email", "what’s your email?", "what's your email?", "ما بريدك الإلكتروني")):
            return False
        return bool(find_by_candidates(ns, ("enter your password", "signing in as", "forgot password?", "أدخل كلمة المرور")))

    if not ui.wait_for_any(_is_password_step, timeout=15.0):
        ui.capture(evidence, screenshots, "00-perf-password-step-missing")
        raise RuntimeError("Did not advance from IdentifierStep to PasswordStep")

    pw_field = _find_single_input(ui.nodes(), "password_field")
    if not pw_field:
        raise RuntimeError("Could not locate password field")
    ui.set_text(pw_field, password, is_password=True)
    time.sleep(0.5)

    sign_in_btn = None
    for n in ui.nodes():
        if not is_visible(n) or n.get("enabled", True) is False:
            continue
        if any(t.lower().strip() in {"sign in", "log in", "تسجيل الدخول"} for t in node_texts(n)):
            sign_in_btn = n
            break
    if not sign_in_btn:
        raise RuntimeError("Could not locate Sign in button")
    ui.click_node(sign_in_btn)

    def _signed_in_pred(ns: list[dict]):
        if _dismiss_ios_alerts(ui, max_rounds=1):
            return None
        if find_by_candidates(ns, ("complete your profile", "أكمل ملفك الشخصي")):
            return {"setup": True}
        return _is_tab_shell_visible(ns, ui.viewport_height, "en") and {"shell": True}

    if not ui.wait_for_any(_signed_in_pred, timeout=45.0):
        _dump_labels(ui, "perf-signin-fail", limit=40)
        ui.capture(evidence, screenshots, "00-perf-signin-failed")
        raise RuntimeError("Sign-in did not reach shell within 45s")
    time.sleep(2.2)
    _dismiss_ios_alerts(ui, max_rounds=3)
    _dismiss_profile_setup(ui)
    later_btn = find_by_candidates(ui.nodes(), ("later", "لاحقًا", "لاحقا"))
    if later_btn and (later_btn.get("bounds") or {}).get("y", 999) < _viewport(ui)[1] * 0.45:
        ui.click_node(later_btn)
        time.sleep(0.8)
    time.sleep(1.5)


def _fast_fling(ui, x1: int, y1: int, x2: int, y2: int) -> None:
    if row() == "ios":
        # On x86sim, `pointer.swipe` invokes native `x86sim swipe` (true inertial fling),
        # whereas `pointer.drag` holds 160ms first for drag-and-drop.
        try:
            ui.cmd("pointer.swipe", x=x1, y=y1, end_x=x2, end_y=y2, duration_ms=220)
            time.sleep(0.65)
            return
        except Exception:
            pass
    _swipe(ui, x1, y1, x2, y2, duration_ms=220)


def exercise_perf_bench(ui, evidence, screenshots: Path) -> None:
    """Run controlled S1-S5 resource & frame telemetry benchmark.

    Executes S1 -> S2 -> S3 -> S5 -> S4 so that S1..S3 and the S5 retained-RAM
    leak check complete uninterrupted before S4 launches 3D WebGL inside WKWebView
    (which can push software-emulated x86sim near its memory ceiling).
    """
    from e2e import x86sim

    windows: dict = {
        "runner_role": os.environ.get("ONVO_RUNNER_ROLE", "unknown"),
        "row": row(),
        "scenarios": {},
    }

    # Pre-bench: authenticate once, then cleanly cold-restart for S1
    evidence.begin("perf-prebench-signin")
    _ensure_signed_in(ui, screenshots, evidence)
    evidence.finish("pass")

    # =========================================================================
    # S1: Cold Start & 10s Idle Settled
    # =========================================================================
    evidence.begin("S1-cold-start-idle")
    x86sim.terminate(app_id())
    time.sleep(2.0)
    ui._ios_scope = None
    launch_start_ms = _now_ms()
    x86sim.launch(app_id(), demo=False)
    time.sleep(2.5)
    _dismiss_ios_alerts(ui, max_rounds=3)

    def _cold_landed(ns: list[dict]):
        if _is_tab_shell_visible(ns, ui.viewport_height, "en"):
            return {"shell": True}
        if find_by_candidates(ns, ("complete your profile", "أكمل ملفك الشخصي")):
            return {"profile_prompt": True}
        return None

    cold_hit = ui.wait_for_any(_cold_landed, timeout=55.0)
    if isinstance(cold_hit, dict) and cold_hit.get("profile_prompt"):
        _dismiss_profile_setup(ui)
        cold_hit = ui.wait_for_any(
            lambda ns: _is_tab_shell_visible(ns, ui.viewport_height, "en") and {"shell": True},
            timeout=20.0,
        )
    if not cold_hit:
        _dump_labels(ui, "s1-cold-restart-fail", limit=40)
        ui.capture(evidence, screenshots, "s1-cold-restart-failed")
        evidence.finish("fail", "Cold restart did not reach Home tab shell")
        raise RuntimeError("S1 cold restart timeout")
    ttid_ms = _now_ms() - launch_start_ms
    time.sleep(2.0)
    _dismiss_profile_setup(ui)
    time.sleep(1.5)  # Allow initial feed network + first frame render to settle

    s1_start = _now_ms()
    time.sleep(10.0)  # Pure zero-touch idle window
    s1_end = _now_ms()
    ui.capture(evidence, screenshots, "s1-home-idle")
    windows["scenarios"]["S1_cold_idle"] = {
        "cold_launch_start_ms": launch_start_ms,
        "ttid_ms": ttid_ms,
        "start_ts_ms": s1_start,
        "end_ts_ms": s1_end,
    }
    _save_windows(windows)
    evidence.finish("pass", f"ttid_ms={ttid_ms}")

    # =========================================================================
    # S2: Heavy Feed & Stories Stress
    # =========================================================================
    evidence.begin("S2-feed-stories-stress")
    _tap_tab(ui, "tab_timeline", "en", settle=0.8)
    vw, vh = _viewport(ui)
    s2_start = _now_ms()
    # 5 consecutive fast flings down + 5 fast flings up
    for _ in range(5):
        _fast_fling(ui, vw // 2, int(vh * 0.78), vw // 2, int(vh * 0.24))
    for _ in range(5):
        _fast_fling(ui, vw // 2, int(vh * 0.26), vw // 2, int(vh * 0.78))
    # Tap Games feed pill if visible + 2 flings + return to For you
    nodes = ui.nodes()
    games_pill = find_by_candidates(nodes, ("games",))
    if games_pill and (games_pill.get("bounds") or {}).get("y", 999) < vh * 0.28:
        ui.click_node(games_pill)
        time.sleep(0.9)
        _fast_fling(ui, vw // 2, int(vh * 0.76), vw // 2, int(vh * 0.28))
        _fast_fling(ui, vw // 2, int(vh * 0.28), vw // 2, int(vh * 0.76))
        fy = find_by_candidates(ui.nodes(), ("for you",))
        if fy and (fy.get("bounds") or {}).get("y", 999) < vh * 0.28:
            ui.click_node(fy)
            time.sleep(0.7)
    # Open a peer Story ring & advance 1 frame & dismiss
    ui.cmd("pointer.click", x=int(vw * 0.34), y=int(vh * 0.22))
    time.sleep(1.5)
    ui.cmd("pointer.click", x=int(vw * 0.78), y=int(vh * 0.50))
    time.sleep(0.8)
    _dismiss_overlay_or_back(ui, "en", max_steps=3)
    # Open a Thread card, scroll, and return
    thread_card = _find_live_thread_card(ui.nodes(), ui.viewport_height)
    if thread_card:
        ui.click_node(thread_card)
        time.sleep(1.2)
        _fast_fling(ui, vw // 2, int(vh * 0.75), vw // 2, int(vh * 0.30))
        _dismiss_overlay_or_back(ui, "en", max_steps=3)
    s2_end = _now_ms()
    ui.capture(evidence, screenshots, "s2-after-feed")
    windows["scenarios"]["S2_feed_stories"] = {"start_ts_ms": s2_start, "end_ts_ms": s2_end}
    _save_windows(windows)
    evidence.finish("pass")

    # =========================================================================
    # S3: Games Store + Melting Art + Liquid Glass + 10 Rapid Tab Hops
    # =========================================================================
    evidence.begin("S3-store-glass-tabs")
    _tap_tab(ui, "tab_games", "en", settle=1.0)
    vw, vh = _viewport(ui)
    s3_start = _now_ms()
    for _ in range(4):
        _fast_fling(ui, vw // 2, int(vh * 0.78), vw // 2, int(vh * 0.26))
    for _ in range(4):
        _fast_fling(ui, vw // 2, int(vh * 0.26), vw // 2, int(vh * 0.78))
    # Open Game Detail sheet & close
    ui.cmd("pointer.click", x=vw // 2, y=int(vh * 0.42))
    time.sleep(1.4)
    _dismiss_overlay_or_back(ui, "en", max_steps=3)
    # 10 rapid 5-tab hops with identical cadence
    hop_order = [
        "tab_timeline", "tab_games", "tab_build", "tab_inbox", "tab_profile",
        "tab_timeline", "tab_games", "tab_build", "tab_inbox", "tab_profile",
        "tab_timeline",
    ]
    for tab_key in hop_order:
        _tap_tab(ui, tab_key, "en", settle=0.65)
    s3_end = _now_ms()
    ui.capture(evidence, screenshots, "s3-after-tabs")
    windows["scenarios"]["S3_store_glass_tabs"] = {"start_ts_ms": s3_start, "end_ts_ms": s3_end}
    _save_windows(windows)
    evidence.finish("pass")

    # =========================================================================
    # S5: Theme + Language + RTL Switch & Memory Leak Check (before WebGL S4)
    # =========================================================================
    evidence.begin("S5-theme-rtl-leak-check")
    s5_active_start = _now_ms()
    _set_appearance_via_settings(ui, theme="light", current_lang="en")
    _set_appearance_via_settings(ui, theme="dark", language="ar", current_lang="en")
    for tab_key in ("tab_timeline", "tab_games", "tab_build", "tab_inbox", "tab_profile"):
        _tap_tab(ui, tab_key, "ar", settle=0.7)
    reverted_en = _set_appearance_via_settings(ui, theme="light", language="en", current_lang="ar")
    if not reverted_en:
        # Retry once after hopping away & back to Profile so the RTL top gear bar is freshly laid out.
        _dismiss_overlay_or_back(ui, "ar", max_steps=4)
        _tap_tab(ui, "tab_timeline", "ar", settle=0.8)
        reverted_en = _set_appearance_via_settings(ui, theme="light", language="en", current_lang="ar")
    final_lang = "en" if reverted_en else "ar"
    for tab_key in ("tab_timeline", "tab_games", "tab_build", "tab_inbox", "tab_profile", "tab_timeline"):
        _tap_tab(ui, tab_key, final_lang, settle=0.7)
    s5_active_end = _now_ms()

    # Settle 10.0s completely untouched on Home for retained RAM leak check & idle CPU%
    s5_settled_start = _now_ms()
    time.sleep(10.0)
    s5_settled_end = _now_ms()
    ui.capture(evidence, screenshots, "s5-settled-home")

    windows["scenarios"]["S5_theme_rtl_active"] = {"start_ts_ms": s5_active_start, "end_ts_ms": s5_active_end}
    windows["scenarios"]["S5_settled_leak_check"] = {"start_ts_ms": s5_settled_start, "end_ts_ms": s5_settled_end}
    _save_windows(windows)
    evidence.finish("pass")

    # =========================================================================
    # S4: Live Gameplay + Room Overlay (PlayStage.FullScreen, 15s active WebGL)
    # =========================================================================
    evidence.begin("S4-gameplay-overlay")
    _tap_tab(ui, "tab_games", final_lang, settle=1.2)
    vw, vh = _viewport(ui)
    nodes = ui.nodes()
    play_labels = ("play now", "play solo", "play", "العب الآن", "العب بمفردك", "العب")
    play_now = find_by_candidates(nodes, play_labels)
    if play_now:
        ui.click_node(play_now)
        time.sleep(4.0)
    else:
        game_hit = find_by_candidates(nodes, ("mosslight", "kaddab", "wave race"))
        if game_hit:
            ui.click_node(game_hit)
        else:
            ui.cmd("pointer.click", x=vw // 2, y=int(vh * 0.42))
        time.sleep(1.8)
        play_btn = find_by_candidates(
            ui.nodes(),
            (*play_labels, "start", "join", "ابدأ", "انضم"),
        )
        if play_btn:
            ui.click_node(play_btn)
            time.sleep(4.0)
        else:
            time.sleep(2.0)

    s4_start = _now_ms()
    windows["scenarios"]["S4_gameplay_overlay"] = {"start_ts_ms": s4_start, "end_ts_ms": s4_start + 19000}
    _save_windows(windows)
    try:
        time.sleep(15.0)  # Active WebGL/Canvas rendering window
        ui.capture(evidence, screenshots, "s4-gameplay")
        # Try opening in-game Room Chat / Voice overlay for 4s
        try:
            room_btn = find_by_candidates(
                ui.nodes(),
                ("chat", "room", "voice", "players", "الدردشة", "الغرفة", "الصوت", "اللاعبون"),
            )
            if room_btn:
                ui.click_node(room_btn)
                time.sleep(4.0)
                ui.capture(evidence, screenshots, "s4-overlay")
            else:
                time.sleep(4.0)
        except Exception as exc:
            ui.diag.append(f"s4_overlay_note={type(exc).__name__}")
            time.sleep(4.0)
    finally:
        s4_end = _now_ms()
        windows["scenarios"]["S4_gameplay_overlay"] = {"start_ts_ms": s4_start, "end_ts_ms": s4_end}
        out = _save_windows(windows)
        ui.diag.append(f"perf_windows_saved={out}")

    evidence.finish("pass")
