"""Accessibility tree selectors and RTL layout verification helpers for ONVO E2E."""
import re
from typing import Iterable

from e2e.config import LABELS

ARABIC_RE = re.compile(r"[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF]")


def node_texts(node: dict) -> list[str]:
    values: list[str] = []
    for key in ("name", "label", "text", "value", "hint", "description"):
        raw = node.get(key)
        if isinstance(raw, str) and raw.strip():
            values.append(raw.strip())
    return values


def node_tags(node: dict) -> set[str]:
    tags: set[str] = set()
    rid = node.get("resource_id") or ""
    if rid:
        tags.add(rid)
        if ":id/" in rid:
            tags.add(rid.split(":id/", 1)[1])
    aid = node.get("accessibility_id") or ""
    if aid:
        tags.add(aid)
    return tags


def node_role(node: dict) -> str:
    return str(node.get("canonical_role") or node.get("role") or "").strip().lower()


def is_visible(node: dict) -> bool:
    if node.get("visible") is False:
        return False
    bounds = node.get("bounds")
    if isinstance(bounds, dict):
        if bounds.get("width", 1) <= 0 or bounds.get("height", 1) <= 0:
            return False
    return True


def find_by_candidates(
    nodes: list[dict],
    candidates: Iterable[str],
    *,
    roles: set[str] | None = None,
    tags: set[str] | None = None,
    prefer_bottom: bool = False,
    viewport_height: int = 844,
) -> dict | None:
    """Find the best visible node matching any testTag or candidate text (case-insensitive)."""
    cand_lower = [c.lower() for c in candidates if c]
    visible = [n for n in nodes if is_visible(n) and n.get("enabled", True) is not False]

    if tags:
        for node in visible:
            if node_tags(node) & tags:
                return node

    matches: list[tuple[int, dict]] = []
    for node in visible:
        if roles and node_role(node) not in roles:
            continue
        texts = [t.lower() for t in node_texts(node)]
        if not texts:
            continue
        score = 0
        for cand in cand_lower:
            if any(t == cand for t in texts):
                score = max(score, 100)
            elif any(cand in t for t in texts):
                score = max(score, 50)
        if score == 0:
            continue
        bounds = node.get("bounds") or {}
        if prefer_bottom and bounds.get("y", 0) >= viewport_height * 0.72:
            score += 40
        matches.append((score, node))

    if not matches:
        return None
    matches.sort(key=lambda pair: (-pair[0], (pair[1].get("bounds") or {}).get("y", 10**9)))
    return matches[0][1]


def find_label_key(
    nodes: list[dict],
    key: str,
    language: str = "en",
    *,
    roles: set[str] | None = None,
    tags: set[str] | None = None,
    prefer_bottom: bool = False,
    viewport_height: int = 844,
) -> dict | None:
    primary = LABELS.get(language, {}).get(key, ())
    fallback = LABELS.get("en", {}).get(key, ()) if language != "en" else LABELS.get("ar", {}).get(key, ())
    combined = list(primary) + [c for c in fallback if c not in primary]
    return find_by_candidates(
        nodes,
        combined,
        roles=roles,
        tags=tags,
        prefer_bottom=prefer_bottom,
        viewport_height=viewport_height,
    )


def has_arabic_text(nodes: list[dict]) -> bool:
    for node in nodes:
        if not is_visible(node):
            continue
        for text in node_texts(node):
            if ARABIC_RE.search(text):
                return True
    return False


def check_rtl_tab_order(nodes: list[dict], viewport_height: int = 844) -> bool | None:
    """Return True if Timeline tab is placed to the RIGHT of Profile tab (RTL),
    False if left-to-right, or None if the bottom tab bar is not currently visible."""
    timeline = find_label_key(nodes, "tab_timeline", "ar", prefer_bottom=True, viewport_height=viewport_height)
    profile = find_label_key(nodes, "tab_profile", "ar", prefer_bottom=True, viewport_height=viewport_height)
    if not timeline or not profile:
        return None
    tb = timeline.get("bounds") or {}
    pb = profile.get("bounds") or {}
    if "x" not in tb or "x" not in pb:
        return None
    return (tb["x"] + tb.get("width", 0) / 2) > (pb["x"] + pb.get("width", 0) / 2)
