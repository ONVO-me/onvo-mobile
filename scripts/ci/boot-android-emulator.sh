#!/usr/bin/env bash
# Boot an API 35 x86_64 Android emulator with KVM on ubuntu-24.04 for ui-test-actions E2E.
#
#   scripts/ci/boot-android-emulator.sh [PORT]
#
# Defaults to PORT=5554 (device id emulator-5554). Exports ANDROID_AVD_HOME and adds
# $ANDROID_HOME/platform-tools to $GITHUB_PATH.
set -euo pipefail

port="${1:-5554}"
device="emulator-${port}"
image='system-images;android-35;google_apis;x86_64'
: "${ANDROID_HOME:?ANDROID_HOME must be set on the runner}"

if [[ -e /dev/kvm ]]; then
  sudo chmod a+rw /dev/kvm
else
  echo "::error::/dev/kvm is unavailable on this runner; Android API 35 KVM emulator requires hardware acceleration." >&2
  exit 1
fi

tools="$ANDROID_HOME/cmdline-tools/latest/bin"
yes | "$tools/sdkmanager" --licenses >/dev/null 2>&1 || true
"$tools/sdkmanager" emulator "$image" 'platforms;android-35' 'build-tools;35.0.0' >/dev/null

export PATH="$ANDROID_HOME/platform-tools:$PATH"
if [[ -n ${GITHUB_PATH:-} ]]; then
  echo "$ANDROID_HOME/platform-tools" >> "$GITHUB_PATH"
fi

avd_home="${RUNNER_TEMP:-/tmp}/avds"
mkdir -p "$avd_home"
export ANDROID_AVD_HOME="$avd_home"

adb start-server
echo no | "$tools/avdmanager" create avd --force --name onvo-ci --package "$image" --path "$avd_home/onvo-ci.avd" >/dev/null

# Prefer the runner host's upstream DNS resolvers (AWS GitHub runners block or drop direct
# UDP/53 to 8.8.8.8/1.1.1.1 and require the VPC resolver), with 8.8.8.8,1.1.1.1 as fallback.
host_dns="$(
  {
    grep -E '^nameserver[[:space:]]+' /run/systemd/resolve/resolv.conf 2>/dev/null || true
    grep -E '^nameserver[[:space:]]+' /etc/resolv.conf 2>/dev/null || true
  } | awk '{print $2}' | grep -Ev '^(127\.|::1)' | awk '!seen[$0]++' | head -n 2 | paste -sd, -
)"
if [[ -n "$host_dns" ]]; then
  dns_servers="${host_dns},8.8.8.8,1.1.1.1"
else
  dns_servers="8.8.8.8,1.1.1.1"
fi
echo "android_emulator_dns=$dns_servers"

emu_log="${RUNNER_TEMP:-/tmp}/emulator-${port}.log"
"$ANDROID_HOME/emulator/emulator" \
  -avd onvo-ci \
  -port "$port" \
  -memory 4096 \
  -no-window \
  -no-audio \
  -no-snapshot \
  -no-boot-anim \
  -dns-server "$dns_servers" \
  -gpu swangle_indirect \
  -feature -Vulkan \
  </dev/null > "$emu_log" 2>&1 &
emulator_pid=$!

# shellcheck disable=SC2016
if ! timeout 360 bash -c '
  until [[ "$(adb -s "$1" shell getprop sys.boot_completed 2>/dev/null | tr -d "\r")" == "1" ]]; do
    kill -0 "$2" 2>/dev/null || exit 1
    sleep 2
  done
' _ "$device" "$emulator_pid"; then
  echo "::error::Android emulator ($device) failed to boot within 360s." >&2
  tail -n 120 "$emu_log" || true
  exit 1
fi

adb -s "$device" shell input keyevent KEYCODE_WAKEUP || true
adb -s "$device" shell wm dismiss-keyguard || true
adb -s "$device" shell settings put secure autofill_service null || true
adb -s "$device" shell settings put global device_provisioned 1 || true
adb -s "$device" shell settings put secure user_setup_complete 1 || true
adb -s "$device" shell settings put global heads_up_notifications_enabled 0 || true
adb -s "$device" shell cmd notification set_dnd on >/dev/null 2>&1 || true
adb -s "$device" shell settings put global captive_portal_mode 0 >/dev/null 2>&1 || true
adb -s "$device" shell svc wifi enable >/dev/null 2>&1 || true
adb -s "$device" shell svc data enable >/dev/null 2>&1 || true
adb -s "$device" shell pm disable-user --user 0 com.google.android.gms >/dev/null 2>&1 || true
adb -s "$device" shell pm disable-user --user 0 com.google.android.apps.wellbeing >/dev/null 2>&1 || true

# Wait for Android ConnectivityManager to report a validated network so live E2E
# does not hit "You're offline" on its first API call immediately after boot.
net_ok=0
for attempt in $(seq 1 20); do
  if adb -s "$device" shell dumpsys connectivity 2>/dev/null | grep -q "VALIDATED"; then
    net_ok=1
    break
  fi
  # If virtual Wi-Fi stalls in "No internet" mid-boot, drop Wi-Fi so Android routes over 3G/cellular.
  if [[ "$attempt" -eq 10 ]]; then
    echo "android_emulator_net_recovery: cycling wifi/data"
    adb -s "$device" shell svc wifi disable >/dev/null 2>&1 || true
    adb -s "$device" shell svc data disable >/dev/null 2>&1 || true
    sleep 1
    adb -s "$device" shell svc data enable >/dev/null 2>&1 || true
  fi
  sleep 2
done
echo "android_emulator_net_validated=$net_ok"

echo "android_emulator_ready device=$device image=$image"
