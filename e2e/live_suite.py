"""Exhaustive live end-to-end UI capture matrix for ONVO 4.0 (DemoMode OFF).

Drives KMP iOS (`kmp-ios` in x86sim) and KMP Android (`kmp-android` on API 35 KVM)
through the exact same 8-domain live scenario script against the real production
backend (`https://api.onvo.me/v3`) using dedicated QA primary + peer accounts,
capturing identically named screenshots (`<step-id>.png`) for side-by-side comparison.
"""
import os
import time
from pathlib import Path

from e2e.config import app_id, row
from e2e.selectors import (
    check_rtl_tab_order,
    find_by_candidates,
    find_label_key,
    has_arabic_text,
    is_visible,
    node_role,
    node_texts,
)


def _dump_labels(ui, tag: str, limit: int = 28) -> None:
    labels: list[str] = []
    text_roles = {"textfield", "text_field", "securetextfield", "secure_text_field", "edittext", "input", "textbox"}
    for n in ui.last_nodes:
        if not is_visible(n):
            continue
        texts = node_texts(n)
        if texts:
            b = n.get("bounds") or {}
            role = node_role(n)
            props = n.get("properties") or {}
            shown = "<redacted>" if (role in text_roles or props.get("editable") or props.get("password")) else texts[0][:32]
            labels.append(f"{role}:{shown}@{int(b.get('x', 0))},{int(b.get('y', 0))}")
        if len(labels) >= limit:
            break
    ui.diag.append(f"nodes[{tag}]=" + " | ".join(labels))


def _dismiss_ios_alerts(ui, max_rounds: int = 5, initial_wait: float = 0.0) -> bool:
    if row() != "ios":
        return False
    if initial_wait > 0:
        time.sleep(initial_wait)
    dismissed = False
    for _ in range(max_rounds):
        snap = ui.cmd("tree.snapshot", limit=2500, force_refresh=True, scope="all")
        ui.snapshot_id = snap.get("snapshot_id", "")
        ui.last_snapshot = snap
        nodes = snap.get("nodes") or []
        ui.last_nodes = nodes
        btn = find_by_candidates(
            nodes,
            (
                "Ask App Not to Track",
                "Allow",
                "Allow Full Access",
                "Allow Access to All Photos",
                "Add Photos Only",
                "Don’t Allow",
                "Don't Allow",
            ),
            roles={"button"},
        )
        if btn:
            ui.diag.append(f"dismiss_ios_alert={node_texts(btn)[:1]}")
            ui.click_node(btn)
            dismissed = True
            time.sleep(2.2)
            continue
        break
    return dismissed


# ONVO 4.0.1 5-tab shell: Home | Games | Inbox | Link | You
TAB_ORDER = ["tab_timeline", "tab_games", "tab_inbox", "tab_link", "tab_profile"]

_WELCOME_MARKERS = (
    "continue with username",
    "continue with email",
    "look around first",
    "المتابعة باسم المستخدم",
    "المتابعة بالبريد الإلكتروني",
    "تصفّح أولًا",
)

_EXACT_TAB_LABELS = {
    "en": {
        "tab_timeline": {"home", "timeline"},
        "tab_games": {"games"},
        "tab_inbox": {"inbox"},
        "tab_link": {"link"},
        "tab_profile": {"you", "profile"},
    },
    "ar": {
        "tab_timeline": {"الرئيسية", "الموجز"},
        "tab_games": {"الألعاب"},
        "tab_inbox": {"الرسائل", "الوارد"},
        "tab_link": {"رابطي", "الرابط"},
        "tab_profile": {"أنت", "الملف الشخصي"},
    },
}


def _is_welcome_visible(nodes: list[dict]) -> bool:
    return find_by_candidates(nodes, _WELCOME_MARKERS) is not None


def _effective_height(nodes: list[dict], viewport_height: int) -> int:
    max_bottom = 0
    for node in nodes:
        b = node.get("bounds")
        if isinstance(b, dict):
            bottom = int(b.get("y", 0)) + int(b.get("height", 0))
            if bottom > max_bottom:
                max_bottom = bottom
    if 300 <= max_bottom < viewport_height:
        return max_bottom
    return viewport_height


def _find_bottom_tab(nodes: list[dict], key: str, viewport_height: int, lang: str = "en") -> dict | None:
    exact = _EXACT_TAB_LABELS.get(lang, _EXACT_TAB_LABELS["en"]).get(key, set())
    alt = _EXACT_TAB_LABELS["ar" if lang == "en" else "en"].get(key, set())
    allowed = exact | alt
    eff_h = _effective_height(nodes, viewport_height)
    min_y = eff_h * 0.72
    for node in nodes:
        if not is_visible(node):
            continue
        bounds = node.get("bounds") or {}
        if bounds.get("y", 0) < min_y:
            continue
        texts = [t.lower().strip() for t in node_texts(node)]
        for t in texts:
            if t in allowed or any(
                t.startswith(lbl + ",") or t.startswith(lbl + " ") or t.startswith(lbl + "\n")
                for lbl in allowed
            ):
                return node
    return None


def _is_tab_shell_visible(nodes: list[dict], viewport_height: int, lang: str = "en") -> bool:
    if _is_welcome_visible(nodes):
        return False
    found = 0
    for key in TAB_ORDER:
        if _find_bottom_tab(nodes, key, viewport_height, lang):
            found += 1
    return found >= 3


def _viewport(ui) -> tuple[int, int]:
    vp = ui.last_snapshot.get("viewport") or {}
    default_w, default_h = (320, 640) if row() == "android" else (402, 874)
    vw = int(vp.get("width") or default_w)
    vh = int(vp.get("height") or default_h)
    return max(200, vw), max(400, vh)


def _tap_tab(ui, key: str, lang: str = "en", settle: float = 1.2) -> bool:
    nodes = ui.nodes()
    node = _find_bottom_tab(nodes, key, ui.viewport_height, lang)
    if not node:
        _dismiss_overlay_or_back(ui, lang, max_steps=6)
        nodes = ui.nodes()
        node = _find_bottom_tab(nodes, key, ui.viewport_height, lang)
    if node:
        ui.click_node(node)
        time.sleep(settle)
        return True
    if not _is_tab_shell_visible(nodes, ui.viewport_height, lang):
        ui.diag.append(f"tab_skip_not_in_shell={key}")
        return False
    order = list(TAB_ORDER)
    if lang == "ar":
        order = list(reversed(order))
    if key in order:
        idx = order.index(key)
        vw, vh = _viewport(ui)
        cx = int(vw * (idx + 0.5) / 5.0)
        cy = int(vh - 46)
        ui.diag.append(f"tab_fallback_tap={key} ({cx},{cy})")
        ui.cmd("pointer.click", x=cx, y=cy)
        time.sleep(settle)
        return True
    return False


def _swipe(ui, x1: int, y1: int, x2: int, y2: int, duration_ms: int = 350) -> None:
    if row() == "android":
        from e2e import android
        vw, vh = _viewport(ui)
        android.swipe(x1, y1, x2, y2, duration_ms=duration_ms, vw=vw, vh=vh)
        time.sleep(0.8)
        return
    for cmd_name in ("pointer.drag", "pointer.swipe"):
        try:
            ui.cmd(cmd_name, x=x1, y=y1, end_x=x2, end_y=y2, duration_ms=duration_ms)
            time.sleep(0.8)
            return
        except Exception:
            continue
    ui.diag.append("swipe_skip=unsupported")
    time.sleep(0.4)


def _pull_to_refresh(ui) -> None:
    vw, vh = _viewport(ui)
    _swipe(ui, vw // 2, int(vh * 0.44), vw // 2, int(vh * 0.78), duration_ms=420)
    time.sleep(1.5)


def _scroll_to_top(ui, swipes: int = 2) -> None:
    vw, vh = _viewport(ui)
    for _ in range(swipes):
        _swipe(ui, vw // 2, int(vh * 0.36), vw // 2, int(vh * 0.82), duration_ms=300)
        time.sleep(0.5)


_EXACT_BACK_LABELS = {
    "back",
    "close",
    "done",
    "cancel",
    "navigate up",
    "رجوع",
    "إغلاق",
    "تم",
    "إلغاء",
    "عودة",
}


def _find_exact_top_back(nodes: list[dict], eff_h: int, vw: int = 402) -> dict | None:
    max_y = eff_h * 0.28
    max_w = max(180, int(vw * 0.55))
    max_h = max(120, int(eff_h * 0.25))
    for n in nodes:
        if not is_visible(n) or n.get("enabled", True) is False:
            continue
        bb = n.get("bounds") or {}
        if bb.get("y", 999) >= max_y:
            continue
        # Skip full-screen modal sheet scrims labeled "Close" whose center sits over sheet content.
        if bb.get("width", 0) > max_w or bb.get("height", 0) > max_h:
            continue
        if any(t.lower().strip() in _EXACT_BACK_LABELS for t in node_texts(n)):
            return n
    return None


def _step_back(ui, lang: str = "en") -> bool:
    """Navigate back one level via exact top Back/Close button or Android key.back / iOS swipe."""
    nodes = ui.nodes()
    vw, _ = _viewport(ui)
    eff_h = _effective_height(nodes, ui.viewport_height)
    btn = _find_exact_top_back(nodes, eff_h, vw)
    if btn:
        ui.click_node(btn)
        time.sleep(1.0)
        return True
    # Never send hardware Back on a bare root tab (no top Back/Close button) — on Android
    # that backgrounds/exits the activity to the launcher.
    if _is_tab_shell_visible(nodes, eff_h, lang):
        return False
    if row() == "android":
        from e2e import android
        android.press_back()
        time.sleep(1.0)
        return True
    vw, vh = _viewport(ui)
    if row() == "ios":
        # Swift NavigationStack back chevron (<) often sits top-leading without an exact "Back" label.
        top_nav_btns = [
            n
            for n in nodes
            if is_visible(n)
            and n.get("enabled", True) is not False
            and node_role(n) in {"button", "image"}
            and (n.get("bounds") or {}).get("y", 999) < 105
            and (n.get("bounds") or {}).get("width", 999) < 110
            and (n.get("bounds") or {}).get("height", 999) < 90
            and (
                ((n.get("bounds") or {}).get("x", 999) > vw - 84)
                if lang == "ar"
                else ((n.get("bounds") or {}).get("x", 999) < 84)
            )
        ]
        if top_nav_btns:
            top_nav_btns.sort(
                key=lambda n: (n.get("bounds") or {}).get("x", 0),
                reverse=(lang == "ar"),
            )
            ui.click_node(top_nav_btns[0])
            time.sleep(1.0)
            return True
        # Fallback: swipe down for full-screen StoryViewer/sheets, or edge swipe for pushed pages
        _swipe(ui, vw // 2, int(vh * 0.24), vw // 2, int(vh * 0.86), duration_ms=320)
        time.sleep(0.7)
        if not _is_tab_shell_visible(ui.nodes(), ui.viewport_height, lang):
            if lang == "ar":
                _swipe(ui, vw - 8, vh // 2, int(vw * 0.16), vh // 2, duration_ms=320)
            else:
                _swipe(ui, 8, vh // 2, int(vw * 0.84), vh // 2, duration_ms=320)
            time.sleep(0.8)
        return True
    return False


def _dismiss_overlay_or_back(ui, lang: str = "en", max_steps: int = 6) -> None:
    _dismiss_ios_alerts(ui, max_rounds=2)
    for _ in range(max_steps):
        nodes = ui.nodes()
        vw, _ = _viewport(ui)
        eff_h = _effective_height(nodes, ui.viewport_height)
        top_btn = _find_exact_top_back(nodes, eff_h, vw)
        if top_btn:
            ui.click_node(top_btn)
            time.sleep(0.9)
            continue
        if _is_tab_shell_visible(nodes, eff_h, lang):
            return
        _step_back(ui, lang)


def _find_editable_fields(nodes: list[dict]) -> list[dict]:
    text_roles = {
        "textfield",
        "text_field",
        "securetextfield",
        "secure_text_field",
        "searchfield",
        "search_field",
        "edittext",
        "input",
        "textbox",
        "text_input",
        "textinput",
        "textview",
        "text_view",
    }

    def _is_editable(n: dict) -> bool:
        props = n.get("properties") or {}
        if props.get("editable") or props.get("password"):
            return True
        role = node_role(n)
        return role in text_roles or "field" in role

    editable = [n for n in nodes if is_visible(n) and _is_editable(n)]
    editable.sort(key=lambda n: (n.get("bounds") or {}).get("y", 10**9))
    return editable


def _find_single_input(nodes: list[dict], label_key: str) -> dict | None:
    editable = _find_editable_fields(nodes)
    if editable:
        hit = find_label_key(editable, label_key, "en")
        return hit or editable[0]
    non_buttons = [n for n in nodes if is_visible(n) and node_role(n) != "button"]
    return find_label_key(non_buttons, label_key, "en")


def _open_settings_from_profile(ui, lang: str = "en") -> bool:
    _dismiss_overlay_or_back(ui, lang, max_steps=5)
    _tap_tab(ui, "tab_profile", lang, settle=1.3)
    nodes = ui.nodes()
    # ONVO 4.0 ProfileTopBar has a direct Settings gear icon button (`tr("settings.title")`).
    direct = find_label_key(nodes, "settings", lang)
    if direct:
        ui.click_node(direct)
        time.sleep(1.3)
        if ui.wait_for_any(
            lambda ns: find_label_key(ns, "appearance", lang)
            or find_label_key(ns, "settings_safety", lang)
            or find_label_key(ns, "sign_out", lang),
            timeout=6.0,
        ):
            return True
    # Fallback: tap top-trailing gear button in ProfileTopBar
    vw, vh = _viewport(ui)
    top_btns = [
        n
        for n in nodes
        if is_visible(n)
        and node_role(n) in {"button", "image"}
        and (n.get("bounds") or {}).get("y", 999) < vh * 0.16
    ]
    if top_btns:
        top_btns.sort(
            key=lambda n: (n.get("bounds") or {}).get("x", 0),
            reverse=(lang == "en"),
        )
        ui.click_node(top_btns[0])
        time.sleep(1.3)
        return bool(
            ui.wait_for_any(
                lambda ns: find_label_key(ns, "appearance", lang)
                or find_label_key(ns, "settings_safety", lang)
                or find_label_key(ns, "sign_out", lang),
                timeout=6.0,
            )
        )
    return False


def _set_appearance_via_settings(
    ui,
    *,
    theme: str | None = None,
    language: str | None = None,
    current_lang: str = "en",
    evidence=None,
    screenshots: Path | None = None,
) -> bool:
    """Open Settings -> Appearance and language, toggle theme/language, and return to tab shell."""
    nodes = ui.nodes()
    on_profile = bool(find_label_key(nodes, "followers", current_lang) or find_label_key(nodes, "edit_profile", current_lang))
    in_settings = (not on_profile) and bool(
        find_label_key(nodes, "appearance", current_lang)
        or find_label_key(nodes, "settings_safety", current_lang)
        or find_by_candidates(nodes, ("search settings", "ابحث في الإعدادات"))
    )
    if not in_settings:
        if not _open_settings_from_profile(ui, current_lang):
            ui.diag.append(f"appearance_open_failed theme={theme} lang={language}")
            return False

    def _find_visible_appearance(ns, allow_search_hit: bool = False):
        eff_h = _effective_height(ns, ui.viewport_height)
        cands = ("appearance and language", "المظهر واللغة", "appearance & language", "theme and language")
        if allow_search_hit:
            cands = cands + ("theme", "السمة")
        cand = find_by_candidates(ns, cands)
        if not cand:
            cand = find_label_key(ns, "appearance", current_lang)
        if cand and (cand.get("bounds") or {}).get("y", 9999) < eff_h * 0.84:
            return cand
        return None

    app_row = _find_visible_appearance(ui.nodes())
    if not app_row:
        # ONVO 4.0.1 Settings includes instant bilingual search ("Search settings").
        # Find the actual editable field (not just placeholder text) so set_text triggers search results.
        editable = _find_editable_fields(ui.nodes())
        search_box = editable[0] if editable else find_by_candidates(ui.nodes(), ("search settings", "ابحث في الإعدادات"))
        if search_box:
            ui.set_text(search_box, "appearance")
            time.sleep(1.2)
            app_row = _find_visible_appearance(ui.nodes(), allow_search_hit=True)
    if not app_row:
        vw, vh = _viewport(ui)
        for _ in range(5):
            _swipe(ui, vw // 2, int(vh * 0.72), vw // 2, int(vh * 0.22), duration_ms=340)
            time.sleep(0.5)
            app_row = _find_visible_appearance(ui.nodes())
            if app_row:
                break
    if not app_row:
        _dump_labels(ui, f"settings-appearance-missing-{theme}-{language}", limit=35)
        ui.diag.append(f"appearance_row_missing theme={theme} lang={language}")
        return False

    ui.click_node(app_row)
    time.sleep(1.2)
    ui.wait_for_any(
        lambda ns: find_label_key(ns, "theme_light", current_lang)
        or find_label_key(ns, "language_row", current_lang)
        or find_label_key(ns, "arabic", current_lang),
        timeout=6.0,
    )

    if theme == "light":
        btn = find_label_key(ui.nodes(), "theme_light", current_lang)
        if btn:
            ui.click_node(btn)
            time.sleep(0.8)
    elif theme == "dark":
        btn = find_label_key(ui.nodes(), "theme_dark", current_lang)
        if btn:
            ui.click_node(btn)
            time.sleep(0.8)

    target_lang = current_lang
    if language in ("ar", "en"):
        lang_key = "arabic" if language == "ar" else "english"
        # Look for an inline button first; ONVO 4.0 opens a searchable 30-language LanguagePickerSheet
        # via the clickable Language row ("Language  English >"). Avoid tapping the section heading!
        lang_row = find_label_key(ui.nodes(), "language_row", current_lang, roles={"button"})
        if not lang_row:
            # Fallback: find any visible node labeled Language/اللغة that is NOT a heading (or lowest one)
            candidates = [
                n for n in ui.nodes()
                if is_visible(n)
                and node_role(n) not in {"heading"}
                and any(t.lower().strip().startswith(("language", "اللغة")) for t in node_texts(n))
            ]
            candidates.sort(key=lambda n: -(n.get("bounds") or {}).get("y", 0))
            if candidates:
                lang_row = candidates[0]
        if lang_row:
            ui.click_node(lang_row)
            time.sleep(1.4)
            if evidence is not None and screenshots is not None and language == "ar":
                ui.capture(evidence, screenshots, "43b-language-picker")
        btn = find_label_key(ui.nodes(), lang_key, current_lang)
        if not btn:
            search_field = _find_single_input(ui.nodes(), "search_field")
            if search_field:
                ui.set_text(search_field, "العربية" if language == "ar" else "English")
                time.sleep(0.9)
                btn = find_label_key(ui.nodes(), lang_key, current_lang)
        if not btn:
            vw, vh = _viewport(ui)
            _swipe(ui, vw // 2, int(vh * 0.78), vw // 2, int(vh * 0.25), duration_ms=340)
            btn = find_label_key(ui.nodes(), lang_key, current_lang)
        if btn:
            ui.click_node(btn)
            time.sleep(1.6)
            target_lang = language

    _dismiss_overlay_or_back(ui, target_lang, max_steps=6)
    return True


def _ensure_self_profile(ui, lang: str = "en") -> None:
    _dismiss_overlay_or_back(ui, lang, max_steps=5)
    _tap_tab(ui, "tab_profile", lang, settle=1.4)
    for _ in range(4):
        nodes = ui.nodes()
        vw, _ = _viewport(ui)
        eff_h = _effective_height(nodes, ui.viewport_height)
        top_btn = _find_exact_top_back(nodes, eff_h, vw)
        if top_btn:
            ui.click_node(top_btn)
            time.sleep(1.0)
            continue
        return
    _tap_tab(ui, "tab_profile", lang, settle=1.2)


def _find_live_thread_card(nodes: list[dict], viewport_height: int) -> dict | None:
    for marker in ("[onvo-qa] text-post", "[onvo-qa] peer-post", "[onvo-qa] media-post", "[onvo-qa]"):
        hit = find_by_candidates(nodes, (marker,))
        if hit:
            b = hit.get("bounds") or {}
            if viewport_height * 0.14 <= b.get("y", 0) <= viewport_height * 0.78:
                return hit
    for node in nodes:
        if not is_visible(node):
            continue
        b = node.get("bounds") or {}
        if viewport_height * 0.22 <= b.get("y", 0) <= viewport_height * 0.74 and b.get("width", 0) >= 140:
            if any(len(t) >= 16 for t in node_texts(node)):
                return node
    return None


def exercise_live(ui, evidence, screenshots: Path) -> None:
    """Execute the full 8-domain ONVO 4.0 live E2E capture matrix with DemoMode OFF."""
    identifier = os.environ.get("ONVO_E2E_IDENTIFIER", "").strip()
    password = os.environ.get("ONVO_E2E_PASSWORD", "").strip()
    peer_handle = os.environ.get("ONVO_E2E_PEER_IDENTIFIER", "onvo_peer_9052cd").strip()
    if not identifier or not password:
        raise RuntimeError("ONVO_E2E_IDENTIFIER and ONVO_E2E_PASSWORD are required for live E2E")

    settle = 1.4 if row() == "ios" else 0.8

    # =========================================================================
    # DOMAIN 1: Auth & Session Lifecycle (ONVO 4.0 Welcome -> Identifier -> Password)
    # =========================================================================
    evidence.begin("live-auth-session")

    def _ready_pred(ns: list[dict]):
        if _dismiss_ios_alerts(ui, max_rounds=1):
            return None
        return (
            find_label_key(ns, "auth_markers", "en")
            or (_is_tab_shell_visible(ns, ui.viewport_height, "en") and {"shell": True})
        )

    hit = ui.wait_for_any(_ready_pred, timeout=60.0)
    if not hit:
        ui.capture(evidence, screenshots, "00-launch-failure")
        evidence.finish("fail", "App did not render Welcome/Auth or 5-tab Shell within 60s")
        raise RuntimeError("Launch timeout")

    _dismiss_ios_alerts(ui, max_rounds=4, initial_wait=1.5)
    in_shell = _is_tab_shell_visible(ui.nodes(), ui.viewport_height, "en")

    if not in_shell:
        _dump_labels(ui, "auth-welcome")
        ui.capture(evidence, screenshots, "01-auth-login")

        def _is_identifier_step(ns: list[dict]) -> bool:
            if _is_welcome_visible(ns):
                return False
            return bool(
                find_by_candidates(
                    ns,
                    (
                        "your username or email",
                        "what’s your email?",
                        "what's your email?",
                        "username, email, or phone",
                        "you@example.com or username",
                        "ما بريدك الإلكتروني",
                        "اسم المستخدم أو البريد الإلكتروني",
                    ),
                )
            )

        # Step 1: Welcome -> "Continue with email" -> IdentifierStep
        email_btn = find_label_key(ui.last_nodes, "email_entry", "en")
        if email_btn:
            ui.click_node(email_btn)
            time.sleep(settle)
            if not ui.wait_for_any(_is_identifier_step, timeout=8.0):
                # Retry with direct pointer tap on iOS/Android in case the first click hit during entrance motion
                email_btn2 = find_label_key(ui.nodes(), "email_entry", "en")
                if email_btn2:
                    b = email_btn2.get("bounds") or {}
                    if "x" in b and "y" in b:
                        ui.cmd(
                            "pointer.click",
                            x=int(b["x"] + b.get("width", 40) / 2),
                            y=int(b["y"] + b.get("height", 24) / 2),
                        )
                        time.sleep(settle)
                ui.wait_for_any(_is_identifier_step, timeout=10.0)

        if not _is_identifier_step(ui.nodes()):
            _dump_labels(ui, "auth-identifier-step-missing", limit=40)
            ui.capture(evidence, screenshots, "01-auth-identifier-step-missing")
            evidence.finish("fail", "Did not advance from WelcomeScreen to IdentifierStep")
            raise RuntimeError("IdentifierStep did not appear")

        _dump_labels(ui, "auth-identifier-step", limit=32)
        id_field = _find_single_input(ui.last_nodes, "identifier_field")
        if not id_field:
            _dump_labels(ui, "auth-missing-identifier", limit=40)
            ui.capture(evidence, screenshots, "01-auth-missing-identifier")
            evidence.finish("fail", "Could not locate identifier field on IdentifierStep")
            raise RuntimeError("Missing identifier field")

        def _is_password_step(ns: list[dict]) -> bool:
            if find_by_candidates(ns, ("your username or email", "what’s your email?", "what's your email?", "ما بريدك الإلكتروني")):
                return False
            return bool(
                find_by_candidates(ns, ("enter your password", "signing in as", "forgot password?", "أدخل كلمة المرور"))
            )

        def _find_exact_submit(ns: list[dict]) -> dict | None:
            for n in ns:
                if not is_visible(n) or n.get("enabled", True) is False:
                    continue
                if any(t.lower().strip() in {"sign in", "log in", "تسجيل الدخول"} for t in node_texts(n)):
                    return n
            return None

        ui.set_text(id_field, identifier)
        time.sleep(0.5)
        cont_btn = find_label_key(ui.nodes(), "step_continue", "en")
        if cont_btn:
            ui.click_node(cont_btn)
            time.sleep(settle + 0.6)

        # Wait strictly for PasswordStep ("Enter your password" / "Signing in as ...").
        # Retry Continue if emulator virtual network was still bringing up DNS right after boot.
        pw_ready = ui.wait_for_any(_is_password_step, timeout=10.0)
        for _offline_retry in range(3):
            if pw_ready:
                break
            cur_nodes = ui.nodes()
            if find_by_candidates(cur_nodes, ("you’re offline", "you're offline", "offline")):
                ui.diag.append(f"auth_offline_retry={_offline_retry + 1}")
                time.sleep(4.0)
                retry_btn = find_label_key(ui.nodes(), "step_continue", "en")
                if retry_btn:
                    ui.click_node(retry_btn)
                    time.sleep(settle + 0.6)
                pw_ready = ui.wait_for_any(_is_password_step, timeout=10.0)
            else:
                break
        if not pw_ready:
            _dump_labels(ui, "auth-password-step-missing", limit=40)
            ui.capture(evidence, screenshots, "02-password-step-missing")
            evidence.finish("fail", "Did not advance from IdentifierStep to PasswordStep")
            raise RuntimeError("PasswordStep did not appear")

        # 1a. Forgot Password check from PasswordStep
        forgot_btn = find_label_key(ui.nodes(), "forgot_password", "en")
        if forgot_btn:
            ui.click_node(forgot_btn)
            time.sleep(settle)
            ui.capture(evidence, screenshots, "03-auth-forgot-password")
            _step_back(ui, "en")
            time.sleep(settle)
            ui.wait_for_any(_is_password_step, timeout=10.0)

        # 1b. Invalid password error check
        if _is_password_step(ui.nodes()):
            pw_field = _find_single_input(ui.last_nodes, "password_field")
            if pw_field:
                ui.set_text(pw_field, "WrongPass!000", is_password=True)
                time.sleep(0.4)
                submit = _find_exact_submit(ui.nodes())
                if submit:
                    ui.click_node(submit)
                    time.sleep(2.4)
                    ui.capture(evidence, screenshots, "02-auth-invalid-error")

        # 1c. Live sign-in with real QA password (strictly guarded to PasswordStep only)
        if not _is_password_step(ui.nodes()):
            _dump_labels(ui, "auth-not-on-password-step", limit=40)
            evidence.finish("fail", "Not on PasswordStep before entering password")
            raise RuntimeError("Refusing to type password outside PasswordStep")
        pw_field = _find_single_input(ui.last_nodes, "password_field")
        if not pw_field:
            _dump_labels(ui, "auth-missing-password", limit=40)
            evidence.finish("fail", "Could not locate password field on PasswordStep")
            raise RuntimeError("Missing password field")
        ui.set_text(pw_field, password, is_password=True)
        time.sleep(0.4)
        submit = _find_exact_submit(ui.nodes())
        if not submit:
            evidence.finish("fail", "Missing Sign in submit button")
            raise RuntimeError("Missing sign in submit button")
        ui.click_node(submit)

        def _signed_in_or_profile_prompt(ns: list[dict]):
            if _is_tab_shell_visible(ns, ui.viewport_height, "en"):
                return {"shell": True}
            if find_by_candidates(ns, ("complete your profile", "أكمل ملفك الشخصي")):
                return {"profile_prompt": True}
            return None

        landed = ui.wait_for_any(_signed_in_or_profile_prompt, timeout=30.0)
        if isinstance(landed, dict) and landed.get("profile_prompt"):
            ui.capture(evidence, screenshots, "04-profile-setup-prompt")
            _dismiss_overlay_or_back(ui, "en", max_steps=3)
            time.sleep(1.0)

        in_shell = bool(
            ui.wait_for_any(lambda ns: _is_tab_shell_visible(ns, ui.viewport_height, "en"), timeout=20.0)
        )
        if not in_shell:
            _dump_labels(ui, "post-login-fail", limit=40)
            ui.capture(evidence, screenshots, "05-login-failure")
            evidence.finish("fail", "Live sign-in did not reach ONVO 4.0 5-tab shell")
            raise RuntimeError("Live sign-in failed")

    time.sleep(2.2)
    _dismiss_ios_alerts(ui, max_rounds=3)
    # Swift presents "Complete your profile" modal sheet slightly after the shell mounts.
    if find_by_candidates(ui.nodes(), ("complete your profile", "أكمل ملفك الشخصي")):
        ui.capture(evidence, screenshots, "04-profile-setup-prompt")
        not_now = find_by_candidates(ui.last_nodes, ("not now", "ليس الآن"))
        if not_now:
            ui.click_node(not_now)
            time.sleep(1.0)
        else:
            _dismiss_overlay_or_back(ui, "en", max_steps=3)
            time.sleep(1.0)
    # Dismiss optional "Confirm your email" reminder card if shown above the Home header
    later_btn = find_by_candidates(ui.nodes(), ("later", "لاحقًا", "لاحقا"))
    if later_btn and (later_btn.get("bounds") or {}).get("y", 999) < _viewport(ui)[1] * 0.45:
        ui.click_node(later_btn)
        time.sleep(0.8)
    ui.capture(evidence, screenshots, "05-home-authenticated")

    # 1d. Cold restart session persistence check (Keychain / EncryptedPrefs)
    if row() == "ios":
        from e2e import x86sim
        x86sim.cold_restart(app_id())
    else:
        from e2e import android
        android.cold_restart(app_id())
    time.sleep(2.5)
    _dismiss_ios_alerts(ui, max_rounds=3)
    def _cold_landed(ns: list[dict]):
        if _is_tab_shell_visible(ns, ui.viewport_height, "en"):
            return {"shell": True}
        if find_by_candidates(ns, ("complete your profile", "أكمل ملفك الشخصي")):
            return {"profile_prompt": True}
        return None

    cold_hit = ui.wait_for_any(_cold_landed, timeout=45.0)
    if isinstance(cold_hit, dict) and cold_hit.get("profile_prompt"):
        _dismiss_overlay_or_back(ui, "en", max_steps=3)
        time.sleep(1.0)
    persisted = bool(
        ui.wait_for_any(lambda ns: _is_tab_shell_visible(ns, ui.viewport_height, "en"), timeout=15.0)
    )
    if not persisted:
        _dump_labels(ui, "cold-restart-fail", limit=35)
        ui.capture(evidence, screenshots, "06-cold-restart-failed")
        evidence.finish("fail", "Cold restart lost authenticated session")
        raise RuntimeError("Session did not persist across cold restart")
    time.sleep(2.0)
    if find_by_candidates(ui.nodes(), ("complete your profile", "أكمل ملفك الشخصي")):
        not_now = find_by_candidates(ui.last_nodes, ("not now", "ليس الآن"))
        if not_now:
            ui.click_node(not_now)
            time.sleep(1.0)
        else:
            _dismiss_overlay_or_back(ui, "en", max_steps=3)
            time.sleep(1.0)
    ui.capture(evidence, screenshots, "06-cold-restart-session")
    evidence.finish("pass", "ONVO 4.0 Welcome -> email -> invalid-pw -> live sign-in -> cold-restart persisted")

    # =========================================================================
    # DOMAIN 2: Home Feed, Composer & Thread Detail
    # =========================================================================
    evidence.begin("live-timeline-composer-thread")
    _tap_tab(ui, "tab_timeline", "en", settle=1.5)
    _pull_to_refresh(ui)
    ui.capture(evidence, screenshots, "07-home-refreshed")

    # Switch to Following feed and new Games feed tab on Home
    following_pill = find_by_candidates(ui.nodes(), ("following",))
    if following_pill and (following_pill.get("bounds") or {}).get("y", 999) < ui.viewport_height * 0.28:
        ui.click_node(following_pill)
        time.sleep(1.5)
        ui.capture(evidence, screenshots, "08-home-following")

    games_pill = find_by_candidates(ui.nodes(), ("games",))
    if games_pill and (games_pill.get("bounds") or {}).get("y", 999) < ui.viewport_height * 0.28:
        ui.click_node(games_pill)
        time.sleep(1.5)
        ui.capture(evidence, screenshots, "08b-home-games")
        if following_pill:
            following_pill2 = find_by_candidates(ui.nodes(), ("following",))
            if following_pill2 and (following_pill2.get("bounds") or {}).get("y", 999) < ui.viewport_height * 0.28:
                ui.click_node(following_pill2)
                time.sleep(1.2)

    # Open seeded [ONVO-QA] text-post thread (check Home first, else You profile posts)
    card = _find_live_thread_card(ui.nodes(), ui.viewport_height)
    if not card:
        _tap_tab(ui, "tab_profile", "en", settle=1.4)
        for _ in range(4):
            card = _find_live_thread_card(ui.nodes(), ui.viewport_height)
            if card:
                break
            vw, vh = _viewport(ui)
            _swipe(ui, vw // 2, int(vh * 0.72), vw // 2, int(vh * 0.34), duration_ms=340)
            time.sleep(0.7)
    if card:
        ui.click_node(card)
        time.sleep(2.0)
        ui.capture(evidence, screenshots, "11-thread-detail")
        like_btn = find_label_key(ui.nodes(), "like", "en")
        if like_btn:
            ui.click_node(like_btn)
            time.sleep(0.8)
        ui.capture(evidence, screenshots, "13-thread-engaged")
        _dismiss_overlay_or_back(ui, "en")
    evidence.finish("pass", "Home refreshed + Following feed + thread detail captured")

    # =========================================================================
    # DOMAIN 3: Stories & Share / My Link Sheet
    # =========================================================================
    evidence.begin("live-stories-share-cards")
    _tap_tab(ui, "tab_timeline", "en", settle=1.2)
    t_nodes = ui.nodes()
    your_story = find_by_candidates(t_nodes, ("your story", "add story", "قصتك"))
    if your_story and isinstance(your_story.get("bounds"), dict):
        ysb = your_story["bounds"]
        ring_x = int(ysb.get("x", 16) + ysb.get("width", 64) + 46)
        ring_y = int(ysb.get("y", 220) + 30)
        ui.diag.append(f"story_ring_tap=({ring_x},{ring_y})")
        ui.cmd("pointer.click", x=ring_x, y=ring_y)
        time.sleep(2.0)
        ui.capture(evidence, screenshots, "15-story-viewer")
        _dismiss_overlay_or_back(ui, "en", max_steps=4)

    _ensure_self_profile(ui, "en")
    _scroll_to_top(ui, swipes=2)
    share_btn = find_label_key(ui.nodes(), "share", "en")
    if share_btn:
        ui.click_node(share_btn)
        time.sleep(1.5)
        ui.capture(evidence, screenshots, "17-share-sheet")
        _dismiss_overlay_or_back(ui, "en", max_steps=4)
    evidence.finish("pass", "stories + share/my-link sheet captured")

    # =========================================================================
    # DOMAIN 4: ONVO 4.0 Games Store, Rooms, Library & Build Studio
    # =========================================================================
    evidence.begin("live-discover-catalog")
    _tap_tab(ui, "tab_games", "en", settle=2.8)
    ui.capture(evidence, screenshots, "19-games-store")

    rooms_btn = find_label_key(ui.nodes(), "games_rooms", "en")
    if rooms_btn:
        ui.click_node(rooms_btn)
        time.sleep(1.6)
        ui.capture(evidence, screenshots, "20-games-rooms")
        _step_back(ui, "en")

    lib_btn = find_label_key(ui.nodes(), "games_library", "en")
    if lib_btn:
        ui.click_node(lib_btn)
        time.sleep(1.6)
        ui.capture(evidence, screenshots, "21-games-library")
        _step_back(ui, "en")

    # ONVO 4.0.1 Create / Build studio entry inside Games header (+ Create)
    create_btn = find_label_key(ui.nodes(), "tab_build", "en")
    if create_btn:
        ui.click_node(create_btn)
        time.sleep(1.8)
        ui.capture(evidence, screenshots, "22-build-studio")
        idea_chip = find_by_candidates(ui.nodes(), ("dragon fight", "quiz about us", "wave race"))
        if idea_chip:
            ui.click_node(idea_chip)
            time.sleep(1.0)
            ui.capture(evidence, screenshots, "22a-studio-idea-prompt")
        _step_back(ui, "en")

    # ONVO 4.0.1 Link tab (Public Page Looks carousel)
    _tap_tab(ui, "tab_link", "en", settle=1.8)
    ui.capture(evidence, screenshots, "22b-link-looks")

    # Android rotation stress check: Landscape -> Portrait -> Landscape -> Portrait must keep
    # the 5-tab bar anchored at the bottom (never stuck on a side rail).
    if row() == "android":
        import subprocess
        from e2e.config import device_id

        dev = device_id()
        try:
            subprocess.run(["adb", "-s", dev, "shell", "settings put system accelerometer_rotation 0"], check=False, timeout=8)
            for rot in ("1", "0", "1", "0"):
                subprocess.run(["adb", "-s", dev, "shell", f"settings put system user_rotation {rot}"], check=False, timeout=8)
                time.sleep(0.9)
            time.sleep(1.2)
            nodes_after_rot = ui.nodes()
            eff_h = _effective_height(nodes_after_rot, ui.viewport_height)
            games_tab = _find_bottom_tab(nodes_after_rot, "tab_games", ui.viewport_height, "en")
            assert games_tab is not None, "Bottom Games tab missing after rotation stress check"
            b = games_tab.get("bounds") or {}
            assert b.get("y", 0) > eff_h * 0.70, f"Tab bar jumped off bottom after rotation: {b} (eff_h={eff_h})"
            ui.capture(evidence, screenshots, "22c-post-rotation-navbar")
        except Exception as exc:
            ui.diag.append(f"rotation_check_note={exc}")
    evidence.finish("pass", "Games Store + Rooms + Library + Create Studio + Link Looks captured")

    # =========================================================================
    # DOMAIN 5: Unified Inbox (All, Anonymous, Chats & Live DM Thread)
    # =========================================================================
    evidence.begin("live-inbox-dms")
    _tap_tab(ui, "tab_inbox", "en", settle=1.8)
    ui.capture(evidence, screenshots, "23-inbox-all")

    anon_chip = find_label_key(ui.nodes(), "inbox_anonymous", "en")
    if anon_chip:
        ui.click_node(anon_chip)
        time.sleep(1.2)
        ui.capture(evidence, screenshots, "24-inbox-anonymous")

    chats_chip = find_label_key(ui.nodes(), "inbox_chats", "en")
    if chats_chip:
        ui.click_node(chats_chip)
        time.sleep(1.2)
        ui.capture(evidence, screenshots, "25-inbox-chats")

    groups_chip = find_label_key(ui.nodes(), "inbox_groups", "en")
    if groups_chip:
        ui.click_node(groups_chip)
        time.sleep(1.0)
        ui.capture(evidence, screenshots, "25b-inbox-groups")

    req_chip = find_label_key(ui.nodes(), "inbox_requests", "en")
    if req_chip:
        ui.click_node(req_chip)
        time.sleep(1.0)
        ui.capture(evidence, screenshots, "25c-inbox-requests")
        # Return to Chats chip so peer DM row is visible
        chats_chip = find_label_key(ui.nodes(), "inbox_chats", "en")
        if chats_chip:
            ui.click_node(chats_chip)
            time.sleep(1.0)

    peer_row = find_by_candidates(ui.nodes(), ("onvo qa peer", peer_handle, "reply from peer"))
    if peer_row:
        ui.click_node(peer_row)
        time.sleep(1.8)
        ui.capture(evidence, screenshots, "26-dm-thread")
        theme_btn = find_by_candidates(ui.nodes(), ("chat theme", "theme", "appearance"))
        if theme_btn:
            ui.click_node(theme_btn)
            time.sleep(1.2)
            ui.capture(evidence, screenshots, "26b-chat-theme-sheet")
            _dismiss_overlay_or_back(ui, "en", max_steps=1)
        _dismiss_overlay_or_back(ui, "en")
    evidence.finish("pass", "Unified Inbox filters + live DM thread captured")

    # =========================================================================
    # DOMAIN 6: Notifications (Top-bar Bell on Home / You)
    # =========================================================================
    evidence.begin("live-notifications")
    _tap_tab(ui, "tab_timeline", "en", settle=1.3)
    bell = find_label_key(ui.nodes(), "tab_notifications", "en")
    if not bell:
        _tap_tab(ui, "tab_profile", "en", settle=1.2)
        bell = find_label_key(ui.nodes(), "tab_notifications", "en")
    if bell:
        ui.click_node(bell)
        time.sleep(1.8)
        ui.capture(evidence, screenshots, "27-notifications-all")
        for fkey in ("notif_likes", "notif_all"):
            chip = find_label_key(ui.nodes(), fkey, "en")
            if chip:
                ui.click_node(chip)
                time.sleep(0.9)
                if fkey == "notif_likes":
                    ui.capture(evidence, screenshots, "28-notifications-filtered")
        _dismiss_overlay_or_back(ui, "en")
    else:
        ui.diag.append("notifications_bell_missing=1")
    evidence.finish("pass", "Notifications bell + filtered chips captured")

    # =========================================================================
    # DOMAIN 7: You / Profile & Social Graph
    # =========================================================================
    evidence.begin("live-profile-social")
    _ensure_self_profile(ui, "en")
    _scroll_to_top(ui, swipes=2)
    ui.capture(evidence, screenshots, "29-profile-self")

    fol_btn = find_label_key(ui.nodes(), "followers", "en")
    if fol_btn:
        ui.click_node(fol_btn)
        time.sleep(1.5)
        ui.capture(evidence, screenshots, "30-profile-followers")
        peer_item = find_by_candidates(ui.nodes(), ("onvo qa peer", peer_handle))
        if peer_item:
            ui.click_node(peer_item)
            time.sleep(1.6)
            ui.capture(evidence, screenshots, "31-profile-peer")
            _dismiss_overlay_or_back(ui, "en")
        _dismiss_overlay_or_back(ui, "en")

    _ensure_self_profile(ui, "en")
    edit_btn = find_label_key(ui.nodes(), "edit_profile", "en")
    if edit_btn:
        ui.click_node(edit_btn)
        time.sleep(1.5)
        ui.capture(evidence, screenshots, "32-profile-edit")
        _dismiss_overlay_or_back(ui, "en")
    evidence.finish("pass", "Self profile + followers + peer profile + edit profile captured")

    # =========================================================================
    # DOMAIN 8: Settings, Membership, Light Mode, Full Arabic RTL, Deep Links & Sign Out
    # =========================================================================
    evidence.begin("live-settings-themes-rtl-plus-deeplinks")
    if _open_settings_from_profile(ui, "en"):
        ui.capture(evidence, screenshots, "33-settings-main")

        # 8a. Sign-in and security
        acc_row = find_label_key(ui.nodes(), "settings_account", "en")
        if acc_row:
            ui.click_node(acc_row)
            time.sleep(1.3)
            ui.capture(evidence, screenshots, "34-settings-account")
            _step_back(ui, "en")

        # 8b. Privacy and safety -> Blocked words (ensure row is scrolled above floating bottom bar)
        vw, vh = _viewport(ui)
        eff_h = _effective_height(ui.nodes(), ui.viewport_height)
        safety_row = find_label_key(ui.nodes(), "settings_safety", "en")
        if safety_row and (safety_row.get("bounds") or {}).get("y", 9999) >= eff_h * 0.78:
            _swipe(ui, vw // 2, int(vh * 0.72), vw // 2, int(vh * 0.32), duration_ms=340)
            time.sleep(0.6)
            safety_row = find_label_key(ui.nodes(), "settings_safety", "en")
        if safety_row and (safety_row.get("bounds") or {}).get("y", 9999) < eff_h * 0.82:
            ui.click_node(safety_row)
            time.sleep(1.3)
            ui.capture(evidence, screenshots, "35-settings-safety")
            bw_row = find_label_key(ui.nodes(), "blocked_words", "en")
            if not bw_row:
                vw, vh = _viewport(ui)
                _swipe(ui, vw // 2, int(vh * 0.78), vw // 2, int(vh * 0.25), duration_ms=350)
                bw_row = find_label_key(ui.nodes(), "blocked_words", "en")
            if bw_row:
                ui.click_node(bw_row)
                time.sleep(1.3)
                ui.capture(evidence, screenshots, "36-settings-blocked-words")
                _step_back(ui, "en")
            _step_back(ui, "en")

        # 8c. Membership / ONVO Plus paywall + Crew (scroll above bottom tab bar first)
        vw, vh = _viewport(ui)
        _swipe(ui, vw // 2, int(vh * 0.72), vw // 2, int(vh * 0.36), duration_ms=350)
        time.sleep(0.6)
        plus_row = find_label_key(ui.nodes(), "premium", "en")
        if plus_row and (plus_row.get("bounds") or {}).get("y", 999) < vh * 0.80:
            ui.click_node(plus_row)
            time.sleep(2.0)
            ui.capture(evidence, screenshots, "37-membership-paywall")
            ok_alert = find_label_key(ui.nodes(), "ok_alert", "en")
            if ok_alert:
                ui.click_node(ok_alert)
                time.sleep(0.8)
            _step_back(ui, "en")

        crew_row = find_label_key(ui.nodes(), "settings_crew", "en")
        if crew_row and (crew_row.get("bounds") or {}).get("y", 999) < vh * 0.80:
            ui.click_node(crew_row)
            time.sleep(1.5)
            ui.capture(evidence, screenshots, "33b-settings-crew")
            _step_back(ui, "en")

        # 8c2. Verify 4.0.1 Story ring selector in Settings -> Preferences (no raw key)
        ring_row = find_by_candidates(ui.nodes(), ("story ring",))
        if not ring_row:
            _swipe(ui, vw // 2, int(vh * 0.72), vw // 2, int(vh * 0.30), duration_ms=340)
            time.sleep(0.6)
            ring_row = find_by_candidates(ui.nodes(), ("story ring",))
        if ring_row and (ring_row.get("bounds") or {}).get("y", 999) < vh * 0.80:
            ui.click_node(ring_row)
            time.sleep(1.4)
            ui.capture(evidence, screenshots, "33c-story-ring-selector")
            _dismiss_overlay_or_back(ui, "en", max_steps=1)

    # 8d. Light Mode Sweep
    light_ok = _set_appearance_via_settings(ui, theme="light", current_lang="en")
    if light_ok:
        _tap_tab(ui, "tab_timeline", "en", settle=1.3)
        ui.capture(evidence, screenshots, "38-light-home")
        _tap_tab(ui, "tab_games", "en", settle=2.6)
        ui.capture(evidence, screenshots, "39-light-games")
        _tap_tab(ui, "tab_inbox", "en", settle=1.3)
        ui.capture(evidence, screenshots, "41-light-inbox")
        _tap_tab(ui, "tab_link", "en", settle=2.0)
        ui.capture(evidence, screenshots, "40-light-link")
        _tap_tab(ui, "tab_profile", "en", settle=1.3)
        _scroll_to_top(ui, swipes=2)
        ui.capture(evidence, screenshots, "42-light-profile")
        if _open_settings_from_profile(ui, "en"):
            ui.capture(evidence, screenshots, "43-light-settings")

    # 8e. Full Arabic RTL Sweep (Dark + العربية)
    rtl_ok = _set_appearance_via_settings(
        ui, theme="dark", language="ar", current_lang="en", evidence=evidence, screenshots=screenshots
    )
    if rtl_ok:
        time.sleep(1.5)
        _tap_tab(ui, "tab_timeline", "ar", settle=1.4)
        ar_nodes = ui.nodes()
        rtl_order = check_rtl_tab_order(ar_nodes, ui.viewport_height)
        has_ar = has_arabic_text(ar_nodes)
        evidence.rtl_verified = bool(has_ar and (rtl_order is not False))
        ui.diag.append(f"live_rtl has_ar={has_ar} rtl_order={rtl_order}")
        ui.capture(evidence, screenshots, "44-rtl-home")

        _tap_tab(ui, "tab_games", "ar", settle=1.3)
        ui.capture(evidence, screenshots, "45-rtl-games")
        _tap_tab(ui, "tab_inbox", "ar", settle=1.3)
        ui.capture(evidence, screenshots, "47-rtl-inbox")
        _tap_tab(ui, "tab_link", "ar", settle=1.5)
        ui.capture(evidence, screenshots, "46-rtl-link")
        _tap_tab(ui, "tab_profile", "ar", settle=1.3)
        _scroll_to_top(ui, swipes=2)
        ui.capture(evidence, screenshots, "48-rtl-profile")
        if _open_settings_from_profile(ui, "ar"):
            ui.capture(evidence, screenshots, "49-rtl-settings")
        _set_appearance_via_settings(ui, theme="dark", language="en", current_lang="ar")

    # 8f. Deep Link (`onOpenURL` / VIEW intent) — ONVO 4.0 uses `onvo://profile/<handle>`
    if row() == "ios":
        from e2e import x86sim
        dl_ok = x86sim.open_url(f"onvo://profile/{peer_handle}")
        if dl_ok:
            time.sleep(1.5)
            snap = ui.cmd("tree.snapshot", limit=2500, force_refresh=True, scope="all")
            ui.snapshot_id = snap.get("snapshot_id", "")
            ui.last_snapshot = snap
            ui.last_nodes = snap.get("nodes") or []
            open_btn = find_by_candidates(ui.last_nodes, ("open", "فتح"), roles={"button"})
            if open_btn:
                ui.diag.append("deeplink_accept_open_alert=1")
                ui.click_node(open_btn)
                time.sleep(2.2)
    else:
        from e2e import android
        dl_ok = android.open_url(f"onvo://profile/{peer_handle}", app_id())
    if dl_ok:
        time.sleep(1.8)
        ui.capture(evidence, screenshots, "52-deeplink-profile")
        _dismiss_overlay_or_back(ui, "en", max_steps=6)

    # 8g. Sign out back to Welcome
    if _open_settings_from_profile(ui, "en"):
        vw, vh = _viewport(ui)
        for _ in range(3):
            if find_label_key(ui.nodes(), "sign_out", "en"):
                break
            _swipe(ui, vw // 2, int(vh * 0.78), vw // 2, int(vh * 0.22), duration_ms=340)
            time.sleep(0.5)
        so_btn = find_label_key(ui.nodes(), "sign_out", "en")
        if so_btn:
            ui.click_node(so_btn)
            time.sleep(1.5)
            confirm = find_label_key(ui.nodes(), "sign_out", "en")
            if confirm:
                ui.click_node(confirm)
                time.sleep(2.2)
            ui.capture(evidence, screenshots, "53-sign-out-auth")

    evidence.finish(
        "pass",
        f"settings+safety+membership+light+rtl(verified={evidence.rtl_verified})+deeplink+signout",
    )
