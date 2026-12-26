"""Harness-side adb helpers for Android API 35 emulator E2E on ubuntu-24.04."""
import subprocess
import time

from e2e.config import ANDROID_ACTIVITY, device_id


def build_launch_cmd(
    package_name: str,
    *,
    device: str | None = None,
    demo: bool = False,
    demo_screen: str | None = None,
) -> list[str]:
    cmd = [
        "adb",
        "-s",
        device or device_id(),
        "shell",
        "am",
        "start",
        "-W",
        "-n",
        f"{package_name}/{ANDROID_ACTIVITY}",
    ]
    if demo:
        cmd.extend(["--ez", "onvo_demo", "true"])
        if demo_screen:
            cmd.extend(["--es", "onvo_demo_screen", demo_screen])
    return cmd


def _adb(*args: str, timeout: int = 120) -> str:
    result = subprocess.run(
        ["adb", "-s", device_id(), *args],
        capture_output=True,
        text=True,
        timeout=timeout,
        check=True,
    )
    return result.stdout


def install(apk_path: str) -> None:
    _adb("install", "-r", "-g", str(apk_path), timeout=300)


def force_stop(package_name: str) -> None:
    _adb("shell", "am", "force-stop", package_name, timeout=30)


def launch(
    package_name: str,
    *,
    demo: bool = False,
    demo_screen: str | None = None,
) -> None:
    cmd = build_launch_cmd(package_name, demo=demo, demo_screen=demo_screen)
    subprocess.run(cmd, capture_output=True, text=True, timeout=60, check=True)


def cold_restart(package_name: str) -> None:
    """Force-stop and relaunch package_name without DemoMode (tests session persistence)."""
    force_stop(package_name)
    time.sleep(1.5)
    launch(package_name, demo=False)


def open_url(url: str, package_name: str | None = None) -> bool:
    """Open a deep link URL via Android VIEW intent."""
    args = ["shell", "am", "start", "-W", "-a", "android.intent.action.VIEW", "-d", url]
    if package_name:
        args.append(package_name)
    try:
        _adb(*args, timeout=30)
        return True
    except (OSError, subprocess.SubprocessError):
        return False


def press_back() -> None:
    try:
        _adb("shell", "input", "keyevent", "4", timeout=15)
    except (OSError, subprocess.SubprocessError):
        pass


def swipe(x1: int, y1: int, x2: int, y2: int, duration_ms: int = 350, vw: int = 320, vh: int = 640) -> None:
    """Scroll via adb input swipe, scaling logical viewport coordinates to physical display pixels."""
    try:
        size_out = _adb("shell", "wm", "size", timeout=15)
        phys_w, phys_h = vw, vh
        for line in size_out.splitlines():
            if "Physical size:" in line or "Override size:" in line:
                dims = line.split(":", 1)[1].strip().split("x")
                if len(dims) == 2 and dims[0].isdigit() and dims[1].isdigit():
                    phys_w, phys_h = int(dims[0]), int(dims[1])
        sx1 = int(x1 * phys_w / max(1, vw))
        sy1 = int(y1 * phys_h / max(1, vh))
        sx2 = int(x2 * phys_w / max(1, vw))
        sy2 = int(y2 * phys_h / max(1, vh))
        _adb("shell", "input", "swipe", str(sx1), str(sy1), str(sx2), str(sy2), str(duration_ms), timeout=20)
    except (OSError, subprocess.SubprocessError):
        pass


def foreground(package_name: str) -> bool:
    try:
        output = _adb("shell", "dumpsys", "activity", "activities", timeout=30)
    except (OSError, subprocess.SubprocessError):
        return False
    return any(
        "ResumedActivity" in line and f"{package_name}/" in line
        for line in output.splitlines()
    )
