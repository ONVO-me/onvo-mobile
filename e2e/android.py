"""Harness-side adb helpers for Android API 35 emulator E2E on ubuntu-24.04."""
import subprocess

from e2e.config import ANDROID_ACTIVITY, device_id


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


def launch(package_name: str) -> None:
    _adb("shell", "am", "start", "-W", "-n", f"{package_name}/{ANDROID_ACTIVITY}", timeout=60)


def foreground(package_name: str) -> bool:
    try:
        output = _adb("shell", "dumpsys", "activity", "activities", timeout=30)
    except (OSError, subprocess.SubprocessError):
        return False
    return any(
        "ResumedActivity" in line and f"{package_name}/" in line
        for line in output.splitlines()
    )
