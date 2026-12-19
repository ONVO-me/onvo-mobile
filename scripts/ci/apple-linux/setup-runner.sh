#!/usr/bin/env bash
# Prepare a GitHub-hosted ubuntu-24.04 runner for ONVO's Apple-on-Linux jobs.
#
#   scripts/ci/apple-linux/setup-runner.sh [swap=GIB] [llvm] [swift] [x86sim-host] [free-disk]
#
# swap=GIB     add a disk-backed swap file (memory hygiene for Kotlin/Native links)
# llvm         clang/lld/llvm 20 from Ubuntu archive plus native-tool prerequisites
# swift        Swift 6.4.3 (SHA-256 + release-key verified) for the actool build
# x86sim-host  /mnt/x86sim, Mesa Vulkan, and unprivileged user namespaces for x86sim
# free-disk    remove large unused runner toolchains (keeps /usr/share/swift for xtool sdk install)
set -euo pipefail

script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
# shellcheck source=scripts/ci/apple-linux/tools.lock
source "$script_dir/tools.lock"

[[ $(uname -sm) == 'Linux x86_64' ]] || { echo "ubuntu-24.04 x86_64 only" >&2; exit 2; }

apt_updated=false
apt_install() {
  if ! $apt_updated; then
    sudo apt-get update -qq
    apt_updated=true
  fi
  sudo DEBIAN_FRONTEND=noninteractive NEEDRESTART_SUSPEND=1 NEEDRESTART_MODE=l \
    apt-get install -y -qq --no-install-recommends "$@" >/dev/null
}

want_free_disk=false
swap_gib=""
want_llvm=false
want_swift=false
want_x86sim_host=false

for step in "$@"; do
  case "$step" in
    free-disk) want_free_disk=true ;;
    swap=*)
      swap_gib=${step#swap=}
      [[ $swap_gib =~ ^[0-9]+$ ]]
      ;;
    llvm) want_llvm=true ;;
    swift) want_swift=true ;;
    x86sim-host) want_x86sim_host=true ;;
    *) echo "Unknown setup step $step" >&2; exit 2 ;;
  esac
done

bg_pids=()
if $want_free_disk; then
  (
    sudo rm -rf /usr/share/dotnet /opt/ghc /usr/local/.ghcup /usr/local/lib/android \
      /opt/hostedtoolcache/CodeQL /usr/local/share/powershell 2>/dev/null || true
  ) &
  bg_pids+=($!)
fi

if [[ -n $swap_gib ]]; then
  (
    file=/mnt/onvo-apple.swap
    if [[ ! -f $file ]]; then
      sudo fallocate -l "${swap_gib}G" "$file"
      sudo chmod 600 "$file"
      sudo mkswap "$file" >/dev/null
      sudo swapon "$file"
    fi
    free -h | sed 's/^/memory: /'
  ) &
  bg_pids+=($!)
fi

if $want_swift; then
  if ! (command -v swift >/dev/null && swift --version 2>/dev/null | grep -q "^Swift version ${SWIFT_VERSION//./\\.} "); then
    (
      work=$(mktemp -d "${RUNNER_TEMP:-/tmp}/swift.XXXXXX")
      release="swift-$SWIFT_VERSION-RELEASE"
      archive="$release-ubuntu24.04.tar.gz"
      url="https://download.swift.org/swift-$SWIFT_VERSION-release/ubuntu2404/$release/$archive"
      curl -fsSL --proto '=https' --retry 3 "$url" -o "$work/$archive"
      curl -fsSL --proto '=https' --retry 3 "$url.sig" -o "$work/$archive.sig"
      printf '%s  %s\n' "$SWIFT_UBUNTU2404_SHA256" "$work/$archive" | sha256sum -c - >/dev/null
      mkdir -m 700 "$work/keyring"
      gpg --batch --quiet --homedir "$work/keyring" --import "$script_dir/swift-6-release-key.asc"
      gpg --batch --homedir "$work/keyring" --status-fd 1 --verify "$work/$archive.sig" "$work/$archive" 2>/dev/null |
        awk -v key="$SWIFT_RELEASE_KEY_FINGERPRINT" '$2 == "VALIDSIG" && ($3 == key || $12 == key) { ok=1 } END { exit !ok }'
      dest="${RUNNER_TEMP:-/tmp}/swift-$SWIFT_VERSION"
      mkdir -p "$dest"
      tar --no-same-owner --strip-components=1 -xzf "$work/$archive" -C "$dest"
      rm -rf "$work"
      "$dest/usr/bin/swift" --version | grep -q "^Swift version ${SWIFT_VERSION//./\\.} "
    ) &
    bg_pids+=($!)
  fi
fi

apt_pkgs=()
if $want_llvm; then
  apt_pkgs+=(clang-20 llvm-20 lld-20 squashfs-tools zstd jq unzip zip python3-yaml python3-pil)
fi
if $want_x86sim_host; then
  sudo install -d -o "$(id -u)" -g "$(id -g)" /mnt/x86sim
  apt_pkgs+=(mesa-vulkan-drivers)
  sudo sysctl -q -w kernel.apparmor_restrict_unprivileged_userns=0
fi
if (( ${#apt_pkgs[@]} > 0 )); then
  apt_install "${apt_pkgs[@]}"
fi
if $want_llvm; then
  for tool in clang clang++ llvm-ar ld64.lld llvm-libtool-darwin llvm-strip dsymutil; do
    test -x "/usr/lib/llvm-20/bin/$tool"
  done
fi

for pid in "${bg_pids[@]}"; do
  wait "$pid"
done

if $want_free_disk; then
  sudo apt-get clean
  df -h / /mnt | sed 's/^/disk: /'
fi

if $want_swift && [[ -x "${RUNNER_TEMP:-/tmp}/swift-$SWIFT_VERSION/usr/bin/swift" ]]; then
  if [[ -n ${GITHUB_PATH:-} ]]; then
    echo "${RUNNER_TEMP:-/tmp}/swift-$SWIFT_VERSION/usr/bin" >> "$GITHUB_PATH"
  fi
fi
