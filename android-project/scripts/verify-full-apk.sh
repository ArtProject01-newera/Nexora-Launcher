#!/usr/bin/env bash
set -euo pipefail

# NEXORA Launcher — Full Bundled APK Verification Script
# Audits NEXORA-Full-Debug-ARM64.apk / NEXORA-Full-Debug-ARMv7.apk (or Release Full APKs) for:
#   - Package name stays com.nexora.launcher and minSdkVersion == 21 (Android 5.0+)
#   - Strict ABI isolation (lib/*.so, ELF machine headers, AND assets/components/*)
#   - Zero duplicate ZIP entries inside the APK
#   - Embedded mandatory component completeness, key engine .so libs & SHA-256 verification
#   - Uncompressed archive storage check (no double-compression / openFd() safe)
#   - Optional NDK check (--expect-ndk) verifying lib/<abi>/libnexora_bridge.so
#   - APK signature verification (rejects Android Debug cert on Release APKs)
#   - Honest reporting on optional java_25 and upstream libpojavexec.so status

if [ "$#" -lt 2 ]; then
  echo "Usage: $0 <arm64-apk> <armv7-apk> [release|debug] [--expect-ndk]" >&2
  exit 1
fi

APK64="$1"
APK32="$2"
MODE="${3:-release}"
EXPECT_NDK="false"
if [ "${4:-}" = "--expect-ndk" ]; then
  EXPECT_NDK="true"
fi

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

  echo "=== Auditing $apk (expected ABI: $expected_abi, mode: $MODE, expectNdk: $EXPECT_NDK) ===" | tee -a "$REPORT"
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

  # Deep Python audit: duplicate entries, uncompressed assets, SHA-256, ELF ABI, engine libs
  python3 - "$apk" "$expected_abi" "$EXPECT_NDK" <<'PY' | tee -a "$REPORT"
import hashlib, io, json, struct, sys, zipfile

ELF_MACHINE = {
    "arm64-v8a": 183,     # EM_AARCH64
    "armeabi-v7a": 40,    # EM_ARM
}

def check_elf(data: bytes, expected_abi: str, label: str) -> None:
    if len(data) < 20 or data[:4] != b"\x7fELF":
        raise SystemExit(f"ERROR: Not a valid ELF binary: {label}")
    ei_class = data[4]
    ei_data = data[5]
    if ei_data != 1:
        raise SystemExit(f"ERROR: Non-little-endian ELF binary: {label}")
    e_machine = struct.unpack_from("<H", data, 18)[0]
    if e_machine != ELF_MACHINE[expected_abi]:
        raise SystemExit(
            f"ERROR: ELF e_machine mismatch for {label}: got {e_machine}, expected {ELF_MACHINE[expected_abi]} ({expected_abi})"
        )
    expected_class = 2 if expected_abi == "arm64-v8a" else 1
    if ei_class != expected_class:
        raise SystemExit(f"ERROR: ELF class mismatch for {label}: got {ei_class}, expected {expected_class}")

apk_path, expected_abi, expect_ndk = sys.argv[1], sys.argv[2], sys.argv[3] == "true"
with zipfile.ZipFile(apk_path, "r") as zf:
    names = zf.namelist()
    seen_names = set()
    dups = []
    for n in names:
        if n in seen_names:
            dups.append(n)
        seen_names.add(n)
    if dups:
        raise SystemExit(f"ERROR: Duplicate ZIP entries inside {apk_path}: {dups[:10]}")

    # Check lib/<abi>/*.so ELF headers directly
    so_prefix = f"lib/{expected_abi}/"
    top_so_files = [n for n in names if n.startswith(so_prefix) and n.endswith(".so")]
    for n in sorted(top_so_files):
        if n.endswith("/libjavacore.so"):
            raise SystemExit(f"ERROR: Forbidden Android OS library bundled in APK: {n}")
        check_elf(zf.read(n), expected_abi, f"{apk_path}:{n}")
    if expect_ndk:
        bridge = f"{so_prefix}libnexora_bridge.so"
        if bridge not in seen_names:
            raise SystemExit(f"ERROR: Expected NDK library missing inside APK: {bridge}")
        print(f"  OK [NDK] {bridge} present & ELF-verified for {expected_abi}")
    has_pojavexec_top = f"{so_prefix}libpojavexec.so" in seen_names

    manifest_member = "assets/components/components_manifest.json"
    if manifest_member not in seen_names:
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
    has_pojavexec_bundled = False
    for arch_name, meta in sorted(comps.items()):
        member = f"assets/components/{arch_name}"
        if member not in seen_names:
            raise SystemExit(f"ERROR: Bundled archive missing inside APK: {member}")
        info = zf.getinfo(member)
        if info.compress_type != zipfile.ZIP_STORED:
            raise SystemExit(f"ERROR: {member} must be stored uncompressed (noCompress) for openFd() streaming!")
        raw = zf.read(member)
        total = len(raw)
        actual_sha = hashlib.sha256(raw).hexdigest()
        if total != int(meta.get("sizeBytes", -1)):
            raise SystemExit(f"ERROR: Size mismatch for {member}: {total} != {meta.get('sizeBytes')}")
        if actual_sha.lower() != meta.get("sha256", "").lower():
            raise SystemExit(f"ERROR: SHA-256 mismatch for {member}: {actual_sha} != {meta.get('sha256')}")
        cid = meta.get("componentId", "")
        found_ids.add(cid)

        # Inspect inner native .so ELF headers for native_libs and jna bundles
        if cid in ("native_libs", "jna"):
            with zipfile.ZipFile(io.BytesIO(raw), "r") as inner:
                inner_names = inner.namelist()
                inner_seen = set()
                for iname in inner_names:
                    if iname in inner_seen:
                        raise SystemExit(f"ERROR: Duplicate entry {iname} inside {arch_name}")
                    inner_seen.add(iname)
                    if iname.endswith(".so"):
                        check_elf(inner.read(iname), expected_abi, f"{arch_name}:{iname}")
                if cid == "native_libs":
                    for must_lib in ("libgl4es_114.so", "libopenal.so", "liblwjgl.so", "liblwjgl_opengl.so"):
                        if must_lib not in inner_seen:
                            raise SystemExit(f"ERROR: Missing required engine library {must_lib} in {arch_name}")
                    if "libpojavexec.so" in inner_seen:
                        has_pojavexec_bundled = True
                if cid == "jna":
                    expected_jna = f"jni/{expected_abi}/libjnidispatch.so"
                    if expected_jna not in inner_seen:
                        raise SystemExit(f"ERROR: Missing {expected_jna} inside {arch_name}")

        print(f"  OK [STORED] {arch_name}: {total / (1024*1024):.2f} MB | sha256={actual_sha[:16]}...")

    missing_mandatory = sorted(required_ids - found_ids)
    if missing_mandatory:
        raise SystemExit(f"ERROR: Missing mandatory bundled components in {apk_path}: {missing_mandatory}")
    j25_state = "INCLUDED (optional)" if "java_25" in found_ids else "NOT BUNDLED (optional)"
    pojav_state = "PRESENT" if (has_pojavexec_top or has_pojavexec_bundled) else "ABSENT (Launch Blocked remains active until compiled from upstream PojavLauncher C/JNI)"
    print(f"  Verified all {len(required_ids)} mandatory bundled components for {expected_abi}.")
    print(f"  Optional java_25: {j25_state}")
    print(f"  Upstream libpojavexec.so: {pojav_state}")
PY

  # aapt2 badging check (package name, minSdk 21, debuggable flag)
  if [ -n "$BUILD_TOOLS_DIR" ] && [ -x "$BUILD_TOOLS_DIR/aapt2" ]; then
    local badging
    badging="$("$BUILD_TOOLS_DIR/aapt2" dump badging "$apk")"
    if ! echo "$badging" | grep -q "package: name='com.nexora.launcher'"; then
      echo "ERROR: Unexpected package name in $apk (must stay com.nexora.launcher)!" >&2
      echo "$badging" | head -n 5 >&2
      exit 1
    fi
    if ! echo "$badging" | grep -q "sdkVersion:'21'"; then
      echo "ERROR: Expected minSdkVersion 21 (Android 5.0+) in $apk!" >&2
      echo "$badging" | grep "sdkVersion" >&2 || true
      exit 1
    fi
    if [ "$MODE" = "release" ] && echo "$badging" | grep -q "application-debuggable"; then
      echo "ERROR: Release APK must NOT be debuggable: $apk" >&2
      exit 1
    fi
    if [ "$MODE" = "debug" ] && ! echo "$badging" | grep -q "application-debuggable"; then
      echo "ERROR: Debug APK must be debuggable: $apk" >&2
      exit 1
    fi
    echo "  OK [aapt2] package=com.nexora.launcher, minSdk=21, mode=$MODE" | tee -a "$REPORT"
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
