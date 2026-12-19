"""Read ONVO's iOS build settings from iosApp/Configuration/Config.xcconfig,
iosApp/iosApp.xcodeproj/project.pbxproj, and gradle.properties.

Used by render-xtool-yml.py, prepare-kotlin-target.sh, and verify-ios-bundle.py so
Linux xtool builds stay in lockstep with Xcode settings.
"""
import argparse
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
_VERSION = re.compile(r"^\d+\.\d+(?:\.\d+)?$")
_BUNDLE = re.compile(r"^[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+$")


def _read_kv(path: Path) -> dict[str, str]:
    values: dict[str, str] = {}
    if not path.is_file():
        return values
    for line in path.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith(("//", "#")):
            continue
        if "=" in stripped:
            key, value = stripped.split("=", 1)
            values[key.strip()] = value.strip()
    return values


def _pbxproj_values() -> dict[str, str]:
    pbx = ROOT / "iosApp/iosApp.xcodeproj/project.pbxproj"
    if not pbx.is_file():
        return {}
    text = pbx.read_text(encoding="utf-8", errors="replace")
    result: dict[str, str] = {}
    for key in ("IPHONEOS_DEPLOYMENT_TARGET", "MARKETING_VERSION", "CURRENT_PROJECT_VERSION"):
        found = set(re.findall(rf"{key} = ([0-9.]+);", text))
        if found:
            # Highest declared target if multiple configs differ slightly
            result[key] = sorted(found, key=lambda v: [int(p) for p in v.split(".")])[-1]
    return result


def swift_sources() -> list[str]:
    """Return sorted repo-relative Swift source files under iosApp/iosApp."""
    src_dir = ROOT / "iosApp/iosApp"
    if not src_dir.is_dir():
        return ["iosApp/iosApp/iOSApp.swift"]
    found = sorted(
        p.relative_to(ROOT).as_posix()
        for p in src_dir.rglob("*.swift")
        if p.is_file()
    )
    return found or ["iosApp/iosApp/iOSApp.swift"]


def settings(mode: str = "debug") -> dict[str, object]:
    if mode not in ("debug", "device-debug", "release"):
        raise SystemExit(f"unknown iOS build mode: {mode}")
    xcconfig = _read_kv(ROOT / "iosApp/Configuration/Config.xcconfig")
    gradle_props = _read_kv(ROOT / "gradle.properties")
    pbx = _pbxproj_values()

    floor = (
        os.environ.get("ONVO_IOS_DEPLOYMENT_TARGET")
        or xcconfig.get("IPHONEOS_DEPLOYMENT_TARGET")
        or pbx.get("IPHONEOS_DEPLOYMENT_TARGET")
        or "17.0"
    )
    marketing = (
        os.environ.get("ONVO_IOS_MARKETING_VERSION")
        or xcconfig.get("MARKETING_VERSION")
        or pbx.get("MARKETING_VERSION")
        or gradle_props.get("onvo.versionName")
        or "3.2.0"
    )
    build = (
        os.environ.get("ONVO_IOS_BUILD_VERSION")
        or xcconfig.get("CURRENT_PROJECT_VERSION")
        or pbx.get("CURRENT_PROJECT_VERSION")
        or gradle_props.get("onvo.versionCode")
        or "1"
    )
    bundle_id = (
        os.environ.get("ONVO_IOS_BUNDLE_ID")
        or xcconfig.get("BUNDLE_ID")
        or "me.onvo.ONVO"
    )
    if not _VERSION.fullmatch(marketing):
        raise SystemExit(f"Invalid iOS marketing version: {marketing}")
    if not (build.isdigit() and int(build) >= 1):
        raise SystemExit(f"Invalid iOS build version: {build}")
    if not _BUNDLE.fullmatch(bundle_id):
        raise SystemExit(f"Invalid iOS bundle ID: {bundle_id}")

    entitlements = ROOT / "iosApp/iosApp/iosApp.entitlements"
    return {
        "floor": floor,
        "marketing": marketing,
        "build": build,
        "bundle_id": bundle_id,
        "sources": swift_sources(),
        "entitlements": "iosApp/iosApp/iosApp.entitlements" if entitlements.is_file() else None,
        "has_assets": (ROOT / "iosApp/iosApp/Assets.xcassets").is_dir(),
    }


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--mode", default="debug")
    parser.add_argument("--field", required=True)
    args = parser.parse_args()
    data = settings(args.mode)
    value = data.get(args.field)
    if value is None:
        sys.exit(f"Field not available: {args.field}")
    print(value)


if __name__ == "__main__":
    main()
