"""Harness-side x86sim helpers for iOS E2E on ubuntu-24.04."""
import json
import os
import subprocess
import time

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
    if os.environ.get("ONVO_PERF_TELEMETRY") == "1":
        cmd.extend(["--env", "ONVO_PERF_TELEMETRY=1"])
    if demo:
        cmd.extend(["--env", "ONVO_DEMO=1"])
        if demo_screen:
            cmd.extend(["--env", f"ONVO_DEMO_SCREEN={demo_screen}"])
    cmd.append(bundle_id)
    extra_args: list[str] = []
    if demo:
        extra_args.append("--demo")
    if os.environ.get("ONVO_PERF_TELEMETRY") == "1":
        extra_args.append("--perf-telemetry")
    if extra_args:
        cmd.extend(["--", *extra_args])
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
    if os.environ.get("ONVO_X86SIM_OSLOG") == "1" and "launch" in cmd:
        idx = cmd.index("launch") + 1
        cmd.insert(idx, "--oslog")
    try:
        subprocess.run(cmd, capture_output=True, text=True, timeout=120, check=True)
    except (OSError, subprocess.SubprocessError):
        raise X86SimError("x86sim launch failed") from None


def cold_restart(bundle_id: str) -> None:
    """Terminate and relaunch bundle_id cleanly without DemoMode (tests Keychain session persistence)."""
    terminate(bundle_id)
    time.sleep(1.5)
    launch(bundle_id, demo=False)


def open_url(url: str) -> bool:
    """Open a deep link URL inside x86sim (returns False if unsupported)."""
    for subcmd in ("openurl", "open"):
        try:
            _cli(subcmd, url, timeout=30)
            return True
        except X86SimError:
            continue
    return False


def _process_running(name: str) -> bool:
    try:
        out = _cli("ps", timeout=30)
    except X86SimError:
        return False
    return any(name in line for line in out.splitlines())


def foreground(bundle_id: str) -> bool:
    """True when bundle_id is foreground (or alive behind its first-launch SpringBoard alert)."""
    try:
        data = json.loads(_cli("snapshot", "--json", timeout=45))
    except (X86SimError, ValueError):
        return False
    front = data.get("front") or []
    elements = [el for el in (data.get("elements") or ()) if isinstance(el, dict)]
    if front and front[0] == bundle_id and any(el.get("app") == bundle_id for el in elements):
        return True
    # First launch on iOS may show a SpringBoard notification/ATT alert over the app;
    # confirm ONVO is actually running so a crashed app never triggers a false positive.
    if front and front[0] == "com.apple.springboard":
        alert_labels = {"allow", "don't allow", "don’t allow", "ask app not to track"}
        has_onvo_alert = any(
            "onvo" in str(el.get("label") or el.get("container") or "").lower()
            for el in elements
        )
        has_alert_btn = any(
            str(el.get("label") or el.get("title") or "").strip().lower() in alert_labels
            for el in elements
        )
        if has_onvo_alert and has_alert_btn and _process_running("ONVO"):
            return True
    return False
