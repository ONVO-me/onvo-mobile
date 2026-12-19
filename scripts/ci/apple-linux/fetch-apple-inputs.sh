#!/usr/bin/env bash
# Pull, authenticate, decrypt, and unpack licensed Apple inputs on ubuntu-24.04.
#
#   scripts/ci/apple-linux/fetch-apple-inputs.sh DEST [sdk] [toolchain] [simulator-resources]
#
# Supports two secret-backed provisioning modes (see docs/ci-secrets.md):
#   Mode A (recommended, encrypted private GHCR store):
#     APPLE_INPUTS_REF           ghcr.io/<owner>/<pkg>@sha256:<64-hex>
#     APPLE_INPUTS_AGE_IDENTITY  age private identity key
#     GH_TOKEN                   token with packages:read
#     Optional SHA-256 pins:     APPLE_INPUTS_CIPHERTEXT_SHA256, APPLE_INPUTS_SDK_SHA256,
#                                APPLE_INPUTS_PACKAGE_SHA256
#   Mode B (direct private HTTPS URLs from Actions secrets):
#     APPLE_XCODE_SDK_URL        HTTPS URL to xcode-sdk-input.tar.zst
#     APPLE_SYSTEM_RESOURCES_URL HTTPS URL to XcodeSystemResources.pkg
#     Optional SHA-256 pins:     APPLE_INPUTS_SDK_SHA256, APPLE_INPUTS_PACKAGE_SHA256
#
# Exports APPLE_XCODE_SDK_ARCHIVE / APPLE_XCODE_TOOLCHAIN_USR / APPLE_SYSTEM_RESOURCES_PKG
# to $GITHUB_ENV. Never prints secret values or URLs. Runs with umask 077.
set -euo pipefail
umask 077

dest=${1:?usage: fetch-apple-inputs.sh DEST [sdk] [toolchain] [simulator-resources]}
shift

want_sdk=false
want_toolchain=false
want_resources=false
if (( $# == 0 )); then
  want_sdk=true
else
  for part in "$@"; do
    case "$part" in
      sdk) want_sdk=true ;;
      toolchain) want_sdk=true want_toolchain=true ;;
      simulator-resources) want_resources=true ;;
      *) echo "Unknown part $part" >&2; exit 2 ;;
    esac
  done
fi

mkdir -p "$dest"
dest=$(cd "$dest" && pwd)
work=$(mktemp -d "$dest/.receive.XXXXXX")
cleanup() { rm -rf -- "$work"; }
trap cleanup EXIT

start=$(date +%s)

if [[ -n ${APPLE_INPUTS_REF:-} && -n ${APPLE_INPUTS_AGE_IDENTITY:-} ]]; then
  mode="ghcr-age"
  : "${GH_TOKEN:?GH_TOKEN with packages:read is required for Mode A}"
  if [[ ! "$APPLE_INPUTS_REF" =~ ^ghcr\.io/[a-z0-9._/-]+@sha256:[0-9a-f]{64}$ ]]; then
    echo '::error::APPLE_INPUTS_REF must be a digest-pinned ghcr.io/<owner>/<pkg>@sha256:<64-hex> reference.' >&2
    exit 2
  fi
  printf '%s\n' "$APPLE_INPUTS_AGE_IDENTITY" > "$work/identity.txt"
  unset APPLE_INPUTS_AGE_IDENTITY

  printf '%s' "$GH_TOKEN" | oras login --registry-config "$work/registry.json" \
    --username "${GITHUB_ACTOR:-oauth2}" --password-stdin ghcr.io >/dev/null
  unset GH_TOKEN
  oras pull --registry-config "$work/registry.json" --no-tty --output "$work" "$APPLE_INPUTS_REF" >/dev/null
  rm -f "$work/registry.json"
  unset APPLE_INPUTS_REF

  if [[ -n ${APPLE_INPUTS_CIPHERTEXT_SHA256:-} ]]; then
    printf '%s  %s\n' "$APPLE_INPUTS_CIPHERTEXT_SHA256" "$work/apple-inputs.zip.age" | sha256sum -c - >/dev/null
  fi
  if ! age --decrypt --identity "$work/identity.txt" --output "$work/apple-inputs.zip" "$work/apple-inputs.zip.age"; then
    echo '::error::Apple input authentication/decryption failed.' >&2
    exit 74
  fi
  rm -f "$work/identity.txt" "$work/apple-inputs.zip.age"

  members=()
  $want_sdk && members+=(xcode-sdk-input.tar.zst)
  $want_resources && members+=(XcodeSystemResources.pkg)
  # Unpack optional integrity manifests when present in the archive.
  for opt in manifest.json sdk.sha256 package.sha256; do
    if unzip -Z1 "$work/apple-inputs.zip" | grep -Fxq "$opt"; then
      members+=("$opt")
    fi
  done
  (cd "$work" && unzip -q apple-inputs.zip "${members[@]}" && rm -f apple-inputs.zip)

  if $want_sdk && [[ -f "$work/sdk.sha256" ]]; then
    grep -Ex '[0-9a-f]{64}  (\./)?xcode-sdk-input\.tar\.zst' "$work/sdk.sha256" | (cd "$work" && sha256sum -c - >/dev/null)
  fi
  if $want_resources && [[ -f "$work/package.sha256" ]]; then
    grep -Ex '[0-9a-f]{64}  (\./)?XcodeSystemResources\.pkg' "$work/package.sha256" | (cd "$work" && sha256sum -c - >/dev/null)
  fi
elif [[ -n ${APPLE_XCODE_SDK_URL:-} ]]; then
  mode="direct-url"
  if $want_sdk; then
    curl --fail --silent --location --proto '=https' --proto-redir '=https' \
      --retry 4 --retry-all-errors --retry-delay 5 --connect-timeout 20 --max-time 1800 \
      -o "$work/xcode-sdk-input.tar.zst" "$APPLE_XCODE_SDK_URL"
  fi
  unset APPLE_XCODE_SDK_URL
  if $want_resources; then
    if [[ -z ${APPLE_SYSTEM_RESOURCES_URL:-} ]]; then
      echo '::error::APPLE_SYSTEM_RESOURCES_URL is required when simulator-resources are requested in direct-url mode.' >&2
      exit 78
    fi
    curl --fail --silent --location --proto '=https' --proto-redir '=https' \
      --retry 4 --retry-all-errors --retry-delay 5 --connect-timeout 20 --max-time 1800 \
      -o "$work/XcodeSystemResources.pkg" "$APPLE_SYSTEM_RESOURCES_URL"
  fi
  unset APPLE_SYSTEM_RESOURCES_URL
else
  echo '::error::Apple input secrets are unavailable. Configure Mode A (APPLE_INPUTS_REF + APPLE_INPUTS_AGE_IDENTITY) or Mode B (APPLE_XCODE_SDK_URL + APPLE_SYSTEM_RESOURCES_URL). See docs/ci-secrets.md.' >&2
  exit 78
fi

if $want_sdk; then
  if [[ -n ${APPLE_INPUTS_SDK_SHA256:-} ]]; then
    printf '%s  %s\n' "$APPLE_INPUTS_SDK_SHA256" "$work/xcode-sdk-input.tar.zst" | sha256sum -c - >/dev/null
  fi
  mv "$work/xcode-sdk-input.tar.zst" "$dest/xcode-sdk-input.tar.zst"
  archive="$dest/xcode-sdk-input.tar.zst"
  [[ -n ${GITHUB_ENV:-} ]] && echo "APPLE_XCODE_SDK_ARCHIVE=$archive" >> "$GITHUB_ENV"
  if $want_toolchain; then
    toolchain="Contents/Developer/Toolchains/XcodeDefault.xctoolchain/usr"
    rm -rf "$dest/Xcode.app"
    mkdir -p "$dest/Xcode.app"
    tar --warning=no-unknown-keyword --zstd -xf "$archive" -C "$dest/Xcode.app" "$toolchain"
    test -d "$dest/Xcode.app/$toolchain/lib/swift"
    [[ -n ${GITHUB_ENV:-} ]] && echo "APPLE_XCODE_TOOLCHAIN_USR=$dest/Xcode.app/$toolchain" >> "$GITHUB_ENV"
  fi
fi

if $want_resources; then
  if [[ -n ${APPLE_INPUTS_PACKAGE_SHA256:-} ]]; then
    printf '%s  %s\n' "$APPLE_INPUTS_PACKAGE_SHA256" "$work/XcodeSystemResources.pkg" | sha256sum -c - >/dev/null
  fi
  mv "$work/XcodeSystemResources.pkg" "$dest/XcodeSystemResources.pkg"
  [[ -n ${GITHUB_ENV:-} ]] && echo "APPLE_SYSTEM_RESOURCES_PKG=$dest/XcodeSystemResources.pkg" >> "$GITHUB_ENV"
fi

echo "apple_inputs mode=$mode sdk=$want_sdk toolchain=$want_toolchain resources=$want_resources seconds=$(( $(date +%s) - start ))"
