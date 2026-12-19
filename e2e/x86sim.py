"""Harness-side x86sim helpers for iOS E2E on ubuntu-24.04."""
import json
import subprocess

from e2e.config import device_id


class X86SimError(RuntimeError):
    pass


def _cli(*args: str, timeout: int = 60) -> str:
    command = ["x86sim", "--phone", device_id(), *args]
    try:
        result = subprocess.run(
            command, capture_output=True, text=True, timeout=timeout, check=True
        )
    except (OSError, subprocess.SubprocessError):
        # Never echo arguments (could hold tokens/paths).
        raise X86SimError(f"x86sim {args[0]} failed") from None
    return result.stdout


def install(bundle_path: str) -> None:
    _cli("install", str(bundle_path), timeout=600)


def launch(bundle_id: str) -> None:
    _cli("launch", bundle_id, timeout=120)


def foreground(bundle_id: str) -> bool:
    """True when bundle_id is the frontmost app and exposes at least one accessibility element."""
    try:
        data = json.loads(_cli("snapshot", "--json", timeout=45))
    except (X86SimError, ValueError):
        return False
    front = data.get("front") or []
    return bool(front) and front[0] == bundle_id and any(
        isinstance(el, dict) and el.get("app") == bundle_id
        for el in (data.get("elements") or ())
    )
