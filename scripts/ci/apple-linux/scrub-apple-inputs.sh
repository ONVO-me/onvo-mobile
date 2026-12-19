#!/usr/bin/env bash
# Scrub all licensed Apple inputs, simulator data, Swift SDKs, Firebase config files,
# and session tokens in `if: always()`. Safe to run even when setup was skipped or failed.
set -euo pipefail

device="${ONVO_DEVICE:-onvo-sim}"
if command -v x86sim >/dev/null 2>&1; then
  x86sim stop "$device" >/dev/null 2>&1 || true
fi

rm -rf \
  "${RUNNER_TEMP:-/tmp}/apple-inputs" \
  "${APPLE_LINUX_ROOT:-/nonexistent}" \
  "${X86SIM_APPLESIM:-/mnt/x86sim/data/applesim}" \
  "${X86SIM_DATA:-/mnt/x86sim/data}" \
  "${X86SIM_CACHE:-/mnt/x86sim/cache}" \
  "${XDG_CONFIG_HOME:-$HOME/.config}/swiftpm/swift-sdks" \
  "$HOME/.swiftpm/swift-sdks" \
  iosApp/iosApp/GoogleService-Info.plist \
  composeApp/src/androidMain/google-services.json \
  .apple-linux 2>/dev/null || true

if [[ -n ${ONVO_WORK:-} && -f "$ONVO_WORK/token" ]]; then
  rm -f "$ONVO_WORK/token"
fi

if [[ -f /mnt/onvo-apple.swap ]]; then
  sudo swapoff /mnt/onvo-apple.swap >/dev/null 2>&1 || true
  sudo rm -f /mnt/onvo-apple.swap >/dev/null 2>&1 || true
fi

sudo sysctl -q -w kernel.apparmor_restrict_unprivileged_userns=1 >/dev/null 2>&1 || true
echo "scrubbed licensed Apple inputs, simulator state, and session secrets."
