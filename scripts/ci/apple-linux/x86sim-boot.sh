#!/usr/bin/env bash
# Stage the iOS runtime from private Apple inputs and boot an x86sim device.
#
#   scripts/ci/apple-linux/x86sim-boot.sh [--stage-only] DEVICE EVIDENCE_DIR
#
# Deletes XcodeSystemResources.pkg immediately once extracted into $X86SIM_APPLESIM.
set -euo pipefail

script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
# shellcheck source=scripts/ci/apple-linux/tools.lock
source "$script_dir/tools.lock"

stage_only=false
if [[ ${1:-} == --stage-only ]]; then
  stage_only=true
  shift
fi

device=${1:?usage: x86sim-boot.sh [--stage-only] DEVICE EVIDENCE_DIR}
evidence=${2:?EVIDENCE_DIR}
: "${X86SIM_DATA:?}" "${X86SIM_CACHE:?}" "${X86SIM_APPLESIM:?}"
model=${X86SIM_MODEL:-iPhone 17 Pro}
fidelity=${X86SIM_FIDELITY:-fast}

mkdir -p "$evidence" "$X86SIM_DATA" "$X86SIM_CACHE"
x86sim --version > "$evidence/x86sim-version.txt" 2>&1 || true
started=$(date +%s)
device_dir="$X86SIM_DATA/var/device-a64-$device"

if [[ ! -d $device_dir ]]; then
  if [[ -n ${APPLE_SYSTEM_RESOURCES_PKG:-} && -f $APPLE_SYSTEM_RESOURCES_PKG ]]; then
    x86sim ctl xip applesim "$APPLE_SYSTEM_RESOURCES_PKG" --out "$X86SIM_APPLESIM" > "$evidence/applesim.log" 2>&1
    rm -f -- "$APPLE_SYSTEM_RESOURCES_PKG"
  elif [[ ! -d $X86SIM_APPLESIM ]]; then
    echo "Neither APPLE_SYSTEM_RESOURCES_PKG nor a staged X86SIM_APPLESIM is available." >&2
    exit 1
  fi

  for attempt in 1 2 3; do
    if x86sim runtime fetch "$X86SIM_IOS_RUNTIME" > "$evidence/runtime-fetch-$attempt.log" 2>&1; then
      break
    fi
    if (( attempt == 3 )) || ! grep -Eq 'curl: \((7|18|28|52|55|56|92)\)' "$evidence/runtime-fetch-$attempt.log"; then
      tail -n 40 "$evidence/runtime-fetch-$attempt.log" >&2
      exit 1
    fi
    sleep $(( attempt * 5 ))
  done

  if ! x86sim device create --model "$model" --ios "$X86SIM_IOS_RUNTIME" "$device" > "$evidence/device-create.log" 2>&1; then
    cat "$evidence/device-create.log" >&2
    x86sim device models > "$evidence/device-models.txt" 2>&1 || true
    echo "x86sim could not create \"$model\" on $X86SIM_IOS_RUNTIME." >&2
    exit 1
  fi
fi

if $stage_only; then
  echo "x86sim_stage device=$device model=\"$model\" runtime=$X86SIM_IOS_RUNTIME seconds=$(( $(date +%s) - started ))"
  exit 0
fi

x86sim --phone "$device" fidelity "$fidelity" > /dev/null 2>&1 || true
x86sim start "$device" > "$evidence/sim-boot.log" 2>&1
if ! x86sim --phone "$device" wait home 600 > "$evidence/wait-home.log" 2>&1; then
  tail -n 60 "$evidence/sim-boot.log" "$evidence/wait-home.log" >&2 || true
  exit 1
fi
x86sim --phone "$device" screenshot "$evidence/home.png" > /dev/null 2>&1 || true
echo "x86sim_boot device=$device model=\"$model\" fidelity=$fidelity runtime=$X86SIM_IOS_RUNTIME seconds=$(( $(date +%s) - started ))"
