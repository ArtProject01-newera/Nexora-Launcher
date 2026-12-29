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

check_abi_dir() {
  local abi="$1"
  local expected_pattern="$2"
  local dir="$3"

  echo "=== Auditing $abi ($dir) ==="
  if [ ! -d "$dir" ]; then
    echo "MISSING: $dir does not exist yet."
    return
  fi

  local count=0
  while IFS= read -r -d '' so; do
    count=$((count + 1))
    local bname
    bname="$(basename "$so")"
    if [ "$bname" = "libjavacore.so" ]; then
      echo "  ERROR: libjavacore.so is an Android OS ART library and must NEVER be bundled in jniLibs: $so"
      FAILED=1
    fi
    local info
    info="$(file -b "$so")"
    echo "  $bname: $info"
    if ! echo "$info" | grep -qE "$expected_pattern"; then
      echo "  ERROR: Wrong ELF architecture for $abi -> $so"
      FAILED=1
    fi
  done < <(find "$dir" -type f -name "*.so" -print0)

  if [ "$count" -eq 0 ]; then
    echo "  WARNING: No .so files found in $dir."
  fi
}

check_abi_dir "arm64-v8a" "ARM aarch64" "$ROOT_DIR/app/src/arm64/jniLibs/arm64-v8a"
check_abi_dir "armeabi-v7a" "ARM, EABI5 version 1.*32-bit" "$ROOT_DIR/app/src/armv7/jniLibs/armeabi-v7a"
check_abi_dir "arm64-v8a" "ARM aarch64" "$JNI_ROOT/arm64-v8a"
check_abi_dir "armeabi-v7a" "ARM, EABI5 version 1.*32-bit" "$JNI_ROOT/armeabi-v7a"

echo "=== Auditing actual runtime native library packaging ==="
if [ -f "$ROOT_DIR/app/src/main/cpp/CMakeLists.txt" ] && [ -f "$ROOT_DIR/app/src/main/cpp/nexora_bridge.c" ]; then
  echo "  NDK bridge source present: app/src/main/cpp/nexora_bridge.c (compiled when -Pnexora.enableNdk=true)"
else
  echo "  WARNING: app/src/main/cpp/nexora_bridge.c not found."
fi

for manifest in "$ROOT_DIR/app/src/main/assets/components/arm64-v8a.json" "$ROOT_DIR/app/src/main/assets/components/armeabi-v7a.json"; do
  if [ -f "$manifest" ]; then
    python3 -c '
import json, sys
p = sys.argv[1]
doc = json.load(open(p, "r", encoding="utf-8"))
abi = doc.get("targetAbi", "unknown")
native = next((c for c in doc.get("components", []) if c.get("id") == "native_libs"), None)
if native:
    arts = native.get("artifacts", [])
    reqs = native.get("requiredFiles", [])
    print(f"  Manifest {abi}: native_libs ({len(arts)} pinned artifacts, {len(reqs)} required .so files verified at runtime via ComponentInstallerManager)")
else:
    print(f"  WARNING: {p} missing native_libs entry")
' "$manifest" || FAILED=1
  else
    echo "  ERROR: Missing per-ABI component manifest: $manifest"
    FAILED=1
  fi
done

if [ "$FAILED" -ne 0 ]; then
  echo "ABI audit FAILED."
  exit 1
fi
echo "ABI audit completed (runtime native .so binaries are fetched & ELF-verified from per-ABI manifests; libpojavexec.so/libEGL_angle.so remain external prerequisites)."
