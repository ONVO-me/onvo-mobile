"""Verify ONVO.app Mach-O architecture, platform, Info.plist, and static ComposeApp linkage."""
import json
import plistlib
import struct
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from ios_settings import settings  # noqa: E402

CPU_ARM64 = 0x0100000C
LC_LOAD_DYLIB = 0xC
LC_LOAD_WEAK_DYLIB = 0x80000018
LC_VERSION_MIN_IPHONEOS = 0x25
LC_BUILD_VERSION = 0x32
PLATFORMS = {1: "macos", 2: "ios", 7: "iossimulator"}


def need(condition: object, message: str) -> None:
    if not condition:
        raise SystemExit(f"bundle verification failed: {message}")


def version_str(value: int) -> str:
    return f"{(value >> 16) & 0xFFFF}.{(value >> 8) & 0xFF}.{value & 0xFF}"


def macho_info(path: Path) -> dict[str, object]:
    data = path.read_bytes()
    need(len(data) > 32, f"{path.name} is not a Mach-O file")
    magic, cpu, _sub, filetype, ncmds, _size, _flags, _res = struct.unpack_from("<IiiIIIII", data, 0)
    need(magic == 0xFEEDFACF, f"{path.name} is not a thin 64-bit Mach-O")
    need(cpu == CPU_ARM64, f"{path.name} is not arm64")
    offset = 32
    platform = minos = None
    dylibs: list[str] = []
    for _ in range(ncmds):
        cmd, cmdsize = struct.unpack_from("<II", data, offset)
        if cmd == LC_BUILD_VERSION:
            platform, minos, _sdk = struct.unpack_from("<III", data, offset + 8)
        elif cmd == LC_VERSION_MIN_IPHONEOS and platform is None:
            platform, minos = 2, struct.unpack_from("<I", data, offset + 8)[0]
        elif cmd in (LC_LOAD_DYLIB, LC_LOAD_WEAK_DYLIB):
            name_offset = struct.unpack_from("<I", data, offset + 8)[0]
            raw = data[offset + name_offset:offset + cmdsize]
            dylibs.append(raw.split(b"\0", 1)[0].decode(errors="replace"))
        offset += cmdsize
    return {
        "filetype": filetype,
        "platform": PLATFORMS.get(platform, str(platform)),
        "minos": version_str(minos) if minos else None,
        "dylib_count": len(dylibs),
        "has_dynamic_composeapp": any("ComposeApp" in d for d in dylibs),
    }


def main() -> None:
    if len(sys.argv) != 3:
        sys.exit("usage: verify-ios-bundle.py simulator|device|device-debug PATH_TO_APP")
    kind, raw_path = sys.argv[1], sys.argv[2]
    need(kind in ("simulator", "device", "device-debug"), f"unknown kind: {kind}")
    mode = {"simulator": "debug", "device": "release"}.get(kind, kind)
    expected = settings(mode)
    bundle = Path(raw_path)
    need(bundle.is_dir() and bundle.name == "ONVO.app", f"expected ONVO.app, got {bundle}")

    info = plistlib.loads((bundle / "Info.plist").read_bytes())
    need(info.get("CFBundleIdentifier") == expected["bundle_id"], f"CFBundleIdentifier={info.get('CFBundleIdentifier')}")
    need(info.get("CFBundleExecutable") == "ONVO", f"CFBundleExecutable={info.get('CFBundleExecutable')}")
    simulator = kind == "simulator"
    expected_platform = "iPhoneSimulator" if simulator else "iPhoneOS"
    need(expected_platform in info.get("CFBundleSupportedPlatforms", []), "CFBundleSupportedPlatforms mismatch")

    exe = macho_info(bundle / "ONVO")
    need(exe["filetype"] == 2, "main executable is not MH_EXECUTE")
    need(exe["platform"] == ("iossimulator" if simulator else "ios"), f"unexpected Mach-O platform: {exe['platform']}")
    need(not exe["has_dynamic_composeapp"], "ComposeApp must be linked statically")
    need(not (bundle / "Frameworks/ComposeApp.framework").exists(), "unexpected dynamic ComposeApp.framework")

    # Ensure Compose resources were packaged if present.
    compose_resources = list(bundle.rglob("compose-resources")) + list(bundle.rglob("composeResources"))
    print(json.dumps({
        "kind": kind,
        "bundle_id": info["CFBundleIdentifier"],
        "version": info.get("CFBundleShortVersionString"),
        "build": info.get("CFBundleVersion"),
        "executable": exe,
        "has_assets_car": (bundle / "Assets.car").is_file(),
        "compose_resource_dirs": len(compose_resources),
    }, indent=2))


if __name__ == "__main__":
    main()
