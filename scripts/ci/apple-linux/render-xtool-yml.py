"""Render xtool.yml for ONVO's SwiftUI host + static ComposeApp framework on Linux.

    python3 scripts/ci/apple-linux/render-xtool-yml.py debug|device-debug|release OUTPUT

Automatically discovers Swift sources under iosApp/iosApp/ and optional
iosApp/iosApp/iosApp.entitlements so builds stay in sync with platform-ios changes.
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from ios_settings import settings  # noqa: E402


def main() -> None:
    if len(sys.argv) != 3:
        sys.exit("usage: render-xtool-yml.py debug|device-debug|release OUTPUT")
    mode, output = sys.argv[1], sys.argv[2]
    cfg = settings(mode)
    q = json.dumps

    bundle = str(cfg["bundle_id"])
    floor = str(cfg["floor"])
    marketing = str(cfg["marketing"])
    build = str(cfg["build"])
    sources = list(cfg["sources"])
    entitlements = cfg["entitlements"]

    swift_defines = '  debugSwiftDefines: ["DEBUG"]\n' if mode in ("debug", "device-debug") else ""
    entitlements_line = f'  entitlementsPath: {q(entitlements)}\n' if entitlements else ""
    simulator_block = ""
    if mode == "debug":
        simulator_block = (
            "  simulatorEntitlementsOverrides:\n"
            f"    application-identifier: {q('ONVOTEST00.' + bundle)}\n"
            "    keychain-access-groups:\n"
            f"      - {q('ONVOTEST00.' + bundle)}\n"
        )
    assets_block = '  assetCatalogs: ["iosApp/iosApp/Assets.xcassets"]\n  appIcon: "AppIcon"\n' if cfg["has_assets"] else ""
    sources_yaml = "".join(f"    - {q(src)}\n" for src in sources)

    text = f"""# Rendered by scripts/ci/apple-linux/render-xtool-yml.py ({mode}).
version: 2
product: ONVO
bundleID: {q(bundle)}
host:
  moduleName: "iosApp"
  deploymentTarget: {q(floor)}
  marketingVersion: {q(marketing)}
  buildVersion: {q(build)}
  sources:
{sources_yaml}{swift_defines}  emitDSYM: true
  infoPath: "iosApp/iosApp/Info.plist"
  infoOverrides:
    CFBundleDisplayName: "ONVO"
    UIApplicationSupportsIndirectInputEvents: true
    UISupportedInterfaceOrientations:
      - "UIInterfaceOrientationPortrait"
    UISupportedInterfaceOrientations~ipad:
      - "UIInterfaceOrientationPortrait"
      - "UIInterfaceOrientationPortraitUpsideDown"
      - "UIInterfaceOrientationLandscapeLeft"
      - "UIInterfaceOrientationLandscapeRight"
{assets_block}{entitlements_line}{simulator_block}frameworks:
  - producer: "gradle"
    wrapper: "scripts/ci/apple-linux/xtool-gradle-bridge"
    root: "."
    module: ":composeApp"
    name: "ComposeApp"
    linkage: "static"
    bundleID: "me.onvo.composeApp"
    preLinkTasks:
      - ":composeApp:compileKotlin{{GradleTarget}}"
    preLinkGradleArgs:
      - "--max-workers=2"
      - "--parallel"
    linkGradleArgs:
      - "--max-workers=1"
      - "-Dorg.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8"
      - "-Pkotlin.native.disableCompilerDaemon=true"
      - "-Pkotlin.native.jvmArgs=-Xmx5g"
    retryTransientRepoFailures: true
"""
    Path(output).write_text(text, encoding="utf-8")
    print(f"rendered {output} mode={mode} bundle={bundle} floor={floor} sources={len(sources)}")


if __name__ == "__main__":
    main()
