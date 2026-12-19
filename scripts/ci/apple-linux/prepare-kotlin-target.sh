#!/usr/bin/env bash
# Prepare the Linux-hosted Kotlin/Native Apple toolchain for ONE Konan target.
#
#   scripts/ci/apple-linux/prepare-kotlin-target.sh ios_simulator_arm64|ios_arm64|--prefetch-only
#
# Requires: darwin Swift SDK installed by darwinkit actions/setup-apple-sdk under
# XDG_CONFIG_HOME, APPLE_XCODE_TOOLCHAIN_USR, KOTLIN_LINUX_APPLE, LLVM 20 at LLVM_HOME,
# and APPLE_LINUX_ROOT. Writes "$APPLE_LINUX_ROOT/env-<target>.sh".
set -euo pipefail
umask 077

script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo=$(cd "$script_dir/../../.." && pwd)
target=${1:?ios_simulator_arm64|ios_arm64|--prefetch-only}

case "$target" in
  ios_simulator_arm64) triple=arm64-apple-ios-simulator ;;
  ios_arm64) triple=arm64-apple-ios ;;
  --prefetch-only) triple="" ;;
  *) echo "Unsupported target $target (ONVO declares iosArm64 and iosSimulatorArm64)" >&2; exit 2 ;;
esac

: "${APPLE_XCODE_TOOLCHAIN_USR:?}" "${KOTLIN_LINUX_APPLE:?}" "${APPLE_LINUX_ROOT:?}" "${XDG_CONFIG_HOME:?}"
export LLVM_HOME=${LLVM_HOME:-/usr/lib/llvm-20}
mkdir -p "$APPLE_LINUX_ROOT"

bundle="$XDG_CONFIG_HOME/swiftpm/swift-sdks/darwin.artifactbundle"
[[ -f "$bundle/swift-sdk.json" ]] || { echo "No xtool darwin Swift SDK at $bundle (run darwinkit setup-apple-sdk first)" >&2; exit 1; }

export LD64_LLD
LD64_LLD=$(find "$bundle" -path '*/bin/orig/ld64.lld' -type f -perm -u+x -print -quit)
[[ -n $LD64_LLD ]] || { echo "xtool's ld64.lld is missing from $bundle" >&2; exit 1; }

export APPLE_TOOLCHAIN="$APPLE_LINUX_ROOT/toolchain"
if [[ ! -d "$APPLE_TOOLCHAIN" ]]; then
  bash "$KOTLIN_LINUX_APPLE/scripts/toolchain.sh" "$APPLE_TOOLCHAIN" "$LLVM_HOME" "$APPLE_XCODE_TOOLCHAIN_USR"
fi

export KOTLIN_VERSION
KOTLIN_VERSION=$(sed -nE 's/^kotlin = "([^"]+)"$/\1/p' "$repo/gradle/libs.versions.toml")
[[ -n $KOTLIN_VERSION ]] || { echo "Could not read kotlin version from gradle/libs.versions.toml" >&2; exit 1; }
if [[ ! -f "$KOTLIN_LINUX_APPLE/kotlin-$KOTLIN_VERSION.patch" ]]; then
  echo "::error::Kotlin $KOTLIN_VERSION has no darwinkit kotlin-linux-apple patch (supported: 2.4.10, 2.4.20, 2.4.21, 2.5.0)." >&2
  exit 1
fi

export IOS_MIN
IOS_MIN=$(python3 -I "$script_dir/ios_settings.py" --field floor)

public_root="${APPLE_PUBLIC_CACHE:-$APPLE_LINUX_ROOT}"
fetch_manifest_dir() {
  local dest_dir="$1"
  local manifest="$2"
  mkdir -p "$dest_dir"
  local pids=()
  while read -r digest url; do
    [[ -n $digest ]] || continue
    local archive="$dest_dir/${url##*/}"
    (
      if [[ -f "$archive" ]] && printf '%s  %s\n' "$digest" "$archive" | sha256sum -c - >/dev/null 2>&1; then
        exit 0
      fi
      curl -fsSL --proto '=https' --retry 5 --retry-all-errors --retry-delay 5 "$url" -o "$archive.part"
      printf '%s  %s\n' "$digest" "$archive.part" | sha256sum -c - >/dev/null
      mv -f "$archive.part" "$archive"
    ) &
    pids+=($!)
  done < "$manifest"
  for pid in "${pids[@]}"; do
    wait "$pid"
  done
}

export KOTLIN_RELEASE_ARCHIVES="$public_root/kotlin-release-$KOTLIN_VERSION"
export KONAN_HOST_INPUTS="$public_root/konan-host-inputs"
fetch_manifest_dir "$KOTLIN_RELEASE_ARCHIVES" "$KOTLIN_LINUX_APPLE/public-tool-inputs/kotlin-$KOTLIN_VERSION.sha256" &
pid_kotlin=$!
fetch_manifest_dir "$KONAN_HOST_INPUTS" "$KOTLIN_LINUX_APPLE/public-tool-inputs/konan-linux-x64.sha256" &
pid_konan=$!
wait "$pid_kotlin" "$pid_konan"

if [[ $target == --prefetch-only ]]; then
  exit 0
fi

sdk=$(jq -er --arg triple "$triple" '.targetTriples[$triple].sdkRootPath' "$bundle/swift-sdk.json")
export SDKROOT
SDKROOT=$(realpath -e "$bundle/$sdk")
export APP=onvo XTOOL_KONAN_TARGET=$target XTOOL_WORK="$APPLE_LINUX_ROOT/work-$target"
export XTOOL_NATIVE_TOOL="$KOTLIN_LINUX_APPLE/scripts/native-tool"
rm -rf "$XTOOL_WORK"
mkdir -p "$XTOOL_WORK"

started=$(date +%s)
"$KOTLIN_LINUX_APPLE/scripts/build-fast.sh"
"$KOTLIN_LINUX_APPLE/scripts/prepare.sh"
echo "prepared target=$target kotlin=$KOTLIN_VERSION ios_min=$IOS_MIN sdk=$(basename "$SDKROOT") seconds=$(( $(date +%s) - started ))"

env_file="$APPLE_LINUX_ROOT/env-$target.sh"
{
  for name in LLVM_HOME XDG_CONFIG_HOME LD64_LLD APPLE_TOOLCHAIN SDKROOT KOTLIN_VERSION IOS_MIN \
    APP XTOOL_KONAN_TARGET XTOOL_WORK XTOOL_NATIVE_TOOL KOTLIN_LINUX_APPLE KONAN_HOST_INPUTS; do
    printf 'export %s=%q\n' "$name" "${!name}"
  done
} > "$env_file"
