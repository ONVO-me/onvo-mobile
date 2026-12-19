#!/usr/bin/env bash
# Fetch ios-linux/darwinkit's kotlin-linux-apple overlay at DARWINKIT_COMMIT and verify
# every used file against scripts/ci/apple-linux/kotlin-linux-apple.sha256.
#
#   scripts/ci/apple-linux/fetch-kotlin-linux-apple.sh DEST
set -euo pipefail

script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
# shellcheck source=scripts/ci/apple-linux/tools.lock
source "$script_dir/tools.lock"

dest=${1:?usage: fetch-kotlin-linux-apple.sh DEST}
[[ "$DARWINKIT_COMMIT" =~ ^[0-9a-f]{40}$ ]]
manifest="$script_dir/kotlin-linux-apple.sha256"
overlay="$dest/integrations/kotlin-linux-apple"

if [[ -d "$overlay" ]] && (cd "$overlay" && sha256sum --quiet -c "$manifest" 2>/dev/null); then
  chmod 755 "$overlay/scripts/native-tool" "$overlay/scripts/"*.sh
  echo "kotlin_linux_apple=$DARWINKIT_REPOSITORY@$DARWINKIT_COMMIT verified (cached)"
else
  rm -rf "$dest"
  git init -q "$dest"
  git -C "$dest" sparse-checkout set --no-cone /integrations/kotlin-linux-apple/ \
    /qualification/integrations/option-a/overlay-verification.py
  git -C "$dest" fetch -q --depth=1 --filter=blob:none \
    "https://github.com/$DARWINKIT_REPOSITORY.git" "$DARWINKIT_COMMIT"
  git -C "$dest" checkout -q --detach FETCH_HEAD
  [[ "$(git -C "$dest" rev-parse HEAD)" == "$DARWINKIT_COMMIT" ]]
  (cd "$overlay" && sha256sum --quiet -c "$manifest")
  # Only SHA-256 verified files may execute.
  find "$overlay" -type f | while read -r file; do
    relative=${file#"$overlay/"}
    if ! grep -qF "  $relative" "$manifest"; then
      rm -f -- "$file"
    fi
  done
  chmod 755 "$overlay/scripts/native-tool" "$overlay/scripts/"*.sh
  echo "kotlin_linux_apple=$DARWINKIT_REPOSITORY@$DARWINKIT_COMMIT verified"
fi

if [[ -n ${GITHUB_ENV:-} ]]; then
  echo "KOTLIN_LINUX_APPLE=$overlay" >> "$GITHUB_ENV"
  echo "EXPECTED_SDK_VERSION=${APPLE_SDK_VERSION:-27.2}" >> "$GITHUB_ENV"
fi
