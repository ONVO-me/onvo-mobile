#!/usr/bin/env bash
# Reclaim runner disk for Android/Kotlin-Native builds (ubuntu-24.04 hosted images).
# Removes preinstalled toolchains this repo never uses. Safe to re-run.
set -euo pipefail
echo "Disk before:"; df -h / | tail -1
sudo rm -rf \
  /usr/share/dotnet \
  /usr/local/lib/node_modules \
  /opt/ghc /usr/local/.ghcup \
  /usr/share/swift \
  /usr/local/share/powershell \
  /usr/local/share/chromium \
  /opt/hostedtoolcache/CodeQL \
  /opt/hostedtoolcache/go \
  /opt/hostedtoolcache/PyPy \
  /opt/hostedtoolcache/Ruby 2>/dev/null || true
sudo docker image prune --all --force >/dev/null 2>&1 || true
echo "Disk after:"; df -h / | tail -1
