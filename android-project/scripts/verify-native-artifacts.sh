#!/usr/bin/env bash
set -euo pipefail

# NEXORA Launcher — Upstream Native Artifact & ABI Verification Script
# Audits jniLibs/<abi>/*.so files to guarantee zero wrong-ABI binaries are shipped.
# Upstream open-source references (maintain licenses in NOTICE.md):
#   - PojavLauncher / AngelAuraAmethyst (LGPL-3.0-only)
#   - OpenJDK Mobile Runtime / PojavLauncherTeam/android-openjdk-build-multiarch (GPL-2.0+CE)
#   - LWJGL 3 (BSD-3-Clause)
#   - GL4ES (MIT) & Mesa Zink (MIT)
#   - OpenAL Soft (LGPL-2.0-or-later)

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
JNI_ROOT="$ROOT_DIR/app/src/main/jniLibs"
FAILED=0

check_abi() {
  local abi="$1"
  local expected_pattern="$2"
  local dir="$JNI_ROOT/$abi"

  echo "=== Auditing $abi ($dir) ==="
  if [ ! -d "$dir" ]; then
    echo "MISSING: $dir does not exist yet."
    return
  fi

  local count=0
  while IFS= read -r -d '' so; do
    count=$((count + 1))
    local info
    info="$(file -b "$so")"
    echo "  $(basename "$so"): $info"
    if ! echo "$info" | grep -qE "$expected_pattern"; then
      echo "  ERROR: Wrong ELF architecture for $abi -> $so"
      FAILED=1
    fi
  done < <(find "$dir" -type f -name "*.so" -print0)

  if [ "$count" -eq 0 ]; then
    echo "  WARNING: No .so files found in $dir."
  fi
}

check_abi "arm64-v8a" "ARM aarch64"
check_abi "armeabi-v7a" "ARM, EABI5 version 1.*32-bit"

if [ "$FAILED" -ne 0 ]; then
  echo "ABI audit FAILED."
  exit 1
fi
echo "ABI audit completed (see MISSING/WARNING lines for artifacts pending packaging)."
