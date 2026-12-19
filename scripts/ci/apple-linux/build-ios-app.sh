#!/usr/bin/env bash
# Build ONVO's SwiftUI host and static ComposeApp Kotlin framework on Linux with xtool.
#
#   scripts/ci/apple-linux/build-ios-app.sh simulator|device|device-debug OUT_DIR
#
# simulator:    Debug arm64 iOS Simulator .app for x86sim.
# device:       Release arm64 iPhoneOS unsigned .ipa.
# device-debug: Debug arm64 iPhoneOS unsigned .ipa.
set -euo pipefail
umask 022

script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo=$(cd "$script_dir/../../.." && pwd)
kind=${1:?simulator|device|device-debug}
out=${2:?OUT_DIR}

case "$kind" in
  simulator) target=ios_simulator_arm64 mode=debug triple=arm64-apple-ios-simulator configuration=debug is_ipa=false ;;
  device) target=ios_arm64 mode=release triple=arm64-apple-ios configuration=release is_ipa=true ;;
  device-debug) target=ios_arm64 mode=device-debug triple=arm64-apple-ios configuration=debug is_ipa=true ;;
  *) echo "usage: build-ios-app.sh simulator|device|device-debug OUT_DIR" >&2; exit 2 ;;
esac

: "${APPLE_LINUX_ROOT:?}"
# shellcheck disable=SC1090
source "$APPLE_LINUX_ROOT/env-$target.sh"
export PATH="$PATH:$LLVM_HOME/bin"
export KONAN_DATA_DIR=${KONAN_DATA_DIR:-$APPLE_LINUX_ROOT/konan}

if [[ -n ${KONAN_DATA_DIR:-} && -d ${KONAN_HOST_INPUTS:-} ]]; then
  mkdir -p "$KONAN_DATA_DIR/dependencies/cache"
  cp -n -- "$KONAN_HOST_INPUTS/"*.tar.gz "$KONAN_DATA_DIR/dependencies/cache/" 2>/dev/null || true
fi

cd "$repo"
mkdir -p .apple-linux "$out"
out=$(cd "$out" && pwd)

python3 -I "$script_dir/render-xtool-yml.py" "$mode" xtool.yml
rm -rf xtool
unset XTOOL_ACTOOL XTOOL_IBTOOL

args=(dev build --configuration "$configuration" --triple "$triple" --receipt .apple-linux/receipt.json)
$is_ipa && args+=(--ipa)

started=$(date +%s)
xtool "${args[@]}"
echo "xtool_build_seconds=$(( $(date +%s) - started ))"

if ! $is_ipa; then
  test -d xtool/ONVO.app
  rm -rf "$out/ONVO.app"
  cp -a xtool/ONVO.app "$out/ONVO.app"
  bundle="$out/ONVO.app"
else
  test -f xtool/ONVO.ipa
  cp xtool/ONVO.ipa "$out/ONVO-unsigned.ipa"
  if [[ -d xtool/ONVO.app.dSYM ]]; then
    (cd xtool && zip -qry "$out/ONVO.app.dSYM.zip" ONVO.app.dSYM)
  fi
  unpacked=$(mktemp -d "$APPLE_LINUX_ROOT/ipa.XXXXXX")
  (cd "$unpacked" && unzip -q "$out/ONVO-unsigned.ipa")
  bundle="$unpacked/Payload/ONVO.app"
fi

cp .apple-linux/receipt.json "$out/xtool-receipt.json"
python3 -I "$script_dir/verify-ios-bundle.py" "$kind" "$bundle" | tee "$out/bundle-verification.json"
