"""Harness-side adb helpers for Android API 35 emulator E2E on ubuntu-24.04."""
import subprocess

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


def foreground(package_name: str) -> bool:
    try:
        output = _adb("shell", "dumpsys", "activity", "activities", timeout=30)
    except (OSError, subprocess.SubprocessError):
        return False
    return any(
        "ResumedActivity" in line and f"{package_name}/" in line
        for line in output.splitlines()
    )
