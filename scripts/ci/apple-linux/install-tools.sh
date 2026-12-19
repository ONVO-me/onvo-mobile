#!/usr/bin/env bash
# Install SHA-256 pinned public tools from scripts/ci/apple-linux/tools.lock into DEST/bin.
#
#   scripts/ci/apple-linux/install-tools.sh DEST TOOL...
#   TOOL: age | oras | rcodesign
#
# xtool and x86sim come from ios-linux/darwinkit's actions/setup-toolchain (unified AppImage).
# Prints nothing secret. Appends DEST/bin to $GITHUB_PATH when running in Actions.
set -euo pipefail

script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
# shellcheck source=scripts/ci/apple-linux/tools.lock
source "$script_dir/tools.lock"

dest=${1:?usage: install-tools.sh DEST TOOL...}
shift
mkdir -p "$dest/bin" "$dest/downloads"
dest=$(cd "$dest" && pwd)

[[ $(uname -sm) == 'Linux x86_64' ]] || { echo "Linux x86_64 only" >&2; exit 2; }

fetch() { # url sha256 output
  curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
    --retry 4 --retry-all-errors --retry-delay 5 --connect-timeout 20 --max-time 900 -o "$3" "$1"
  printf '%s  %s\n' "$2" "$3" | sha256sum -c - >/dev/null
  echo "verified $(basename "$3") sha256=$2"
}

install_one() {
  local tool="$1"
  local stamp="$dest/.verified-$tool"
  local tmpdir="$dest/downloads/$tool"
  mkdir -p "$tmpdir"
  case "$tool" in
    age)
      local sha="$AGE_LINUX_AMD64_SHA256"
      if [[ -x "$dest/bin/age" && -x "$dest/bin/age-keygen" && "$(cat "$stamp" 2>/dev/null || true)" == "$sha" ]]; then
        echo "cached age sha256=$sha"
        return 0
      fi
      local archive="$tmpdir/age-v$AGE_VERSION-linux-amd64.tar.gz"
      fetch "https://github.com/FiloSottile/age/releases/download/v$AGE_VERSION/age-v$AGE_VERSION-linux-amd64.tar.gz" \
        "$sha" "$archive"
      tar -xzf "$archive" -C "$tmpdir" age/age age/age-keygen
      install -m 755 "$tmpdir/age/age" "$tmpdir/age/age-keygen" "$dest/bin/"
      printf '%s\n' "$sha" > "$stamp"
      ;;
    oras)
      local sha="$ORAS_LINUX_AMD64_SHA256"
      if [[ -x "$dest/bin/oras" && "$(cat "$stamp" 2>/dev/null || true)" == "$sha" ]]; then
        echo "cached oras sha256=$sha"
        return 0
      fi
      local archive="$tmpdir/oras_${ORAS_VERSION}_linux_amd64.tar.gz"
      fetch "https://github.com/oras-project/oras/releases/download/v$ORAS_VERSION/oras_${ORAS_VERSION}_linux_amd64.tar.gz" \
        "$sha" "$archive"
      tar -xzf "$archive" -C "$tmpdir" oras
      install -m 755 "$tmpdir/oras" "$dest/bin/oras"
      printf '%s\n' "$sha" > "$stamp"
      ;;
    rcodesign)
      local sha="$RCODESIGN_LINUX_AMD64_SHA256"
      if [[ -x "$dest/bin/rcodesign" && "$(cat "$stamp" 2>/dev/null || true)" == "$sha" ]]; then
        echo "cached rcodesign sha256=$sha"
        return 0
      fi
      local name="apple-codesign-$RCODESIGN_VERSION-x86_64-unknown-linux-musl"
      local archive="$tmpdir/$name.tar.gz"
      fetch "https://github.com/indygreg/apple-platform-rs/releases/download/apple-codesign%2F$RCODESIGN_VERSION/$name.tar.gz" \
        "$sha" "$archive"
      tar -xzf "$archive" -C "$tmpdir" "$name/rcodesign"
      install -m 755 "$tmpdir/$name/rcodesign" "$dest/bin/rcodesign"
      printf '%s\n' "$sha" > "$stamp"
      ;;
    *)
      echo "Unknown tool: $tool" >&2
      exit 2
      ;;
  esac
}

pids=()
for tool in "$@"; do
  install_one "$tool" &
  pids+=($!)
done
for pid in "${pids[@]}"; do
  wait "$pid"
done
rm -rf "$dest/downloads"
if [[ -n ${GITHUB_PATH:-} ]]; then
  echo "$dest/bin" >> "$GITHUB_PATH"
fi
