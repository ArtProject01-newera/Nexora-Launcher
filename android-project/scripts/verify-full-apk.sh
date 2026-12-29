#!/usr/bin/env bash
set -euo pipefail

# NEXORA Launcher — Full Bundled APK Verification Script
# Audits NEXORA-ARM64-Full.apk & NEXORA-ARMv7-Full.apk for:
#   - Strict ABI isolation (lib/*.so AND assets/components/*)
#   - Embedded mandatory component completeness & SHA-256 digest verification
#   - Uncompressed archive storage check (no double-compression / openFd() safe)
#   - APK signature verification (rejects Android Debug cert on Release APKs)
#   - APK Analyzer breakdown (when apkanalyzer is installed in Android SDK)

if [ "$#" -lt 2 ]; then
  echo "Usage: $0 <arm64-apk> <armv7-apk> [release|debug]" >&2
  exit 1
fi

APK64="$1"
APK32="$2"
MODE="${3:-release}"
REPORT_DIR="dist-full-reports"
mkdir -p "$REPORT_DIR"
REPORT="$REPORT_DIR/APK-CONTENTS-REPORT.txt"
SUMS="$REPORT_DIR/SHA256SUMS-FULL.txt"
: > "$REPORT"
: > "$SUMS"

BUILD_TOOLS_DIR=""
if [ -n "${ANDROID_HOME:-}" ] && [ -d "$ANDROID_HOME/build-tools" ]; then
  BUILD_TOOLS_DIR="$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n 1)"
fi

audit_apk() {
  local apk="$1"
  local expected_abi="$2"
  local forbidden_so_regex="$3"
  local forbidden_asset_regex="$4"

  echo "=== Auditing $apk (expected ABI: $expected_abi, mode: $MODE) ===" | tee -a "$REPORT"
  test -s "$apk" || { echo "ERROR: Missing or empty APK: $apk" >&2; exit 1; }

  local size_human
  size_human="$(ls -lh "$apk" | awk '{print $5}')"
  echo "Size: $size_human" | tee -a "$REPORT"

  # Strict native .so ABI isolation inside lib/
  if unzip -l "$apk" | grep -E "$forbidden_so_regex" >/dev/null; then
    echo "ERROR: Foreign-ABI native library found inside $apk!" >&2
    unzip -l "$apk" | grep -E "$forbidden_so_regex" >&2
    exit 1
  fi

  # Strict bundled archive isolation inside assets/components/
  if unzip -l "$apk" | grep -E "$forbidden_asset_regex" >/dev/null; then
    echo "ERROR: Foreign-ABI component archive found inside assets/components/ of $apk!" >&2
    unzip -l "$apk" | grep -E "$forbidden_asset_regex" >&2
    exit 1
  fi

  # Verify embedded components_manifest.json and every bundled archive SHA-256 & size
  python3 - "$apk" "$expected_abi" <<'PY' | tee -a "$REPORT"
import hashlib, json, sys, zipfile

apk_path, expected_abi = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk_path, "r") as zf:
    manifest_member = "assets/components/components_manifest.json"
    if manifest_member not in zf.namelist():
        raise SystemExit(f"ERROR: Missing {manifest_member} inside {apk_path}")
    manifest = json.loads(zf.read(manifest_member).decode("utf-8"))
    if manifest.get("targetAbi") != expected_abi:
        raise SystemExit(f"ERROR: Manifest ABI mismatch: {manifest.get('targetAbi')} != {expected_abi}")
    comps = manifest.get("components", {})
    if not comps:
        raise SystemExit("ERROR: Empty components map in bundled manifest")

    required_ids = {
        "java_8", "java_17", "java_21",
        "caciocavallo", "lwjgl", "jna",
        "native_libs", "launcher_components",
    }
    found_ids = set()
    for arch_name, meta in sorted(comps.items()):
        member = f"assets/components/{arch_name}"
        if member not in zf.namelist():
            raise SystemExit(f"ERROR: Bundled archive missing inside APK: {member}")
        info = zf.getinfo(member)
        if info.compress_type != zipfile.ZIP_STORED:
            raise SystemExit(f"ERROR: {member} must be stored uncompressed (noCompress) for openFd() streaming!")
        h = hashlib.sha256()
        total = 0
        with zf.open(member, "r") as stream:
            for chunk in iter(lambda: stream.read(65536), b""):
                h.update(chunk)
                total += len(chunk)
        actual_sha = h.hexdigest()
        if total != int(meta.get("sizeBytes", -1)):
            raise SystemExit(f"ERROR: Size mismatch for {member}: {total} != {meta.get('sizeBytes')}")
        if actual_sha.lower() != meta.get("sha256", "").lower():
            raise SystemExit(f"ERROR: SHA-256 mismatch for {member}: {actual_sha} != {meta.get('sha256')}")
        found_ids.add(meta.get("componentId", ""))
        print(f"  OK [STORED] {arch_name}: {total / (1024*1024):.2f} MB | sha256={actual_sha[:16]}...")

    missing_mandatory = sorted(required_ids - found_ids)
    if missing_mandatory:
        raise SystemExit(f"ERROR: Missing mandatory bundled components in {apk_path}: {missing_mandatory}")
    print(f"  Verified all {len(required_ids)} mandatory bundled components for {expected_abi}.")
PY

  # aapt2 badging check
  if [ -n "$BUILD_TOOLS_DIR" ] && [ -x "$BUILD_TOOLS_DIR/aapt2" ]; then
    local badging
    badging="$("$BUILD_TOOLS_DIR/aapt2" dump badging "$apk")"
    if [ "$MODE" = "release" ] && echo "$badging" | grep -q "application-debuggable"; then
      echo "ERROR: Release APK must NOT be debuggable: $apk" >&2
      exit 1
    fi
    if [ "$MODE" = "debug" ] && ! echo "$badging" | grep -q "application-debuggable"; then
      echo "ERROR: Debug APK must be debuggable: $apk" >&2
      exit 1
    fi
  fi

  # apksigner verification
  if [ -n "$BUILD_TOOLS_DIR" ] && [ -x "$BUILD_TOOLS_DIR/apksigner" ]; then
    local cert_info
    cert_info="$("$BUILD_TOOLS_DIR/apksigner" verify --verbose --print-certs "$apk")"
    echo "$cert_info" >> "$REPORT"
    if [ "$MODE" = "release" ] && echo "$cert_info" | grep -qi "CN=Android Debug"; then
      echo "ERROR: Release APK $apk is signed with Android Debug keystore!" >&2
      exit 1
    fi
  fi

  # Optional APK Analyzer summary
  if command -v apkanalyzer >/dev/null 2>&1; then
    echo "--- apkanalyzer summary ---" >> "$REPORT"
    apkanalyzer apk summary "$apk" >> "$REPORT" || true
  fi

  sha256sum "$apk" | tee -a "$SUMS"
}

audit_apk "$APK64" "arm64-v8a" "lib/(armeabi-v7a|armeabi|x86|x86_64)/.*\\.so$" "assets/components/.*(armeabi-v7a|android-arm\\.tar|x86|x86_64).*\\.(zip|xz|gz|tgz|aar|so)$"
audit_apk "$APK32" "armeabi-v7a" "lib/(arm64-v8a|x86|x86_64)/.*\\.so$" "assets/components/.*(arm64-v8a|android-arm64|x86|x86_64).*\\.(zip|xz|gz|tgz|aar|so)$"

H64="$(sha256sum "$APK64" | awk '{print $1}')"
H32="$(sha256sum "$APK32" | awk '{print $1}')"
if [ "$H64" = "$H32" ]; then
  echo "ERROR: ARM64 and ARMv7 Full APKs must be distinct!" >&2
  exit 1
fi

echo "Full bundled APK audit PASSED." | tee -a "$REPORT"
