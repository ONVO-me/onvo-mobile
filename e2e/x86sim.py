"""Harness-side x86sim helpers for iOS E2E on ubuntu-24.04."""
import json
import subprocess

from e2e.config import device_id


class X86SimError(RuntimeError):
    pass


def build_launch_cmd(
    bundle_id: str,
    *,
    device: str | None = None,
    demo: bool = False,
    demo_screen: str | None = None,
) -> list[str]:
    """Build `x86sim launch` command; passes both `--env ONVO_DEMO=1` and `-- --demo` in demo mode."""
    cmd = ["x86sim", "--phone", device or device_id(), "launch"]
    if demo:
        cmd.extend(["--env", "ONVO_DEMO=1"])
        if demo_screen:
            cmd.extend(["--env", f"ONVO_DEMO_SCREEN={demo_screen}"])
    cmd.append(bundle_id)
    if demo:
        cmd.extend(["--", "--demo"])
    return cmd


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


def terminate(bundle_id: str) -> None:
    try:
        _cli("terminate", bundle_id, timeout=30)
    except X86SimError:
        pass


def launch(
    bundle_id: str,
    *,
    demo: bool = False,
    demo_screen: str | None = None,
) -> None:
    cmd = build_launch_cmd(bundle_id, demo=demo, demo_screen=demo_screen)
    try:
        subprocess.run(cmd, capture_output=True, text=True, timeout=120, check=True)
    except (OSError, subprocess.SubprocessError):
        raise X86SimError("x86sim launch failed") from None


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
