#!/usr/bin/env python3
"""Package verified upstream binaries from component_sources.json into consolidated
NEXORA Launcher release ZIPs with SHA-256 verification and strict ELF ABI checks.

Outputs (written to --out-dir, default: dist-components):
  - nexora-launcher-components.zip
  - native-libs-arm64-v8a.zip
  - native-libs-armeabi-v7a.zip
  - component_sources.release.json
  - SHA256SUMS-COMPONENTS.txt
"""

from __future__ import annotations

import argparse
import hashlib
import io
import json
import os
import pathlib
import struct
import sys
import urllib.parse
import urllib.request
import zipfile
from typing import Dict, List, Tuple

ALLOWED_HOSTS = {
    "github.com",
    "release-assets.githubusercontent.com",
    "objects.githubusercontent.com",
    "raw.githubusercontent.com",
    "repo1.maven.org",
}

EXPECTED_ELF = {
    "arm64-v8a": (2, 183),   # ELFCLASS64, EM_AARCH64
    "armeabi-v7a": (1, 40),  # ELFCLASS32, EM_ARM
}


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def verify_url(url: str) -> None:
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme != "https":
        raise ValueError(f"Non-HTTPS URL blocked: {url}")
    if (parsed.hostname or "").lower() not in ALLOWED_HOSTS:
        raise ValueError(f"Host not allowlisted: {url}")


def is_safe_rel_path(rel: str) -> bool:
    if not rel or rel.startswith("/") or rel.startswith("\\") or "\\" in rel:
        return False
    return all(part not in ("", ".", "..") for part in rel.split("/"))


def verify_elf_abi(data: bytes, expected_abi: str, label: str) -> None:
    if len(data) < 20 or data[:4] != b"\x7fELF":
        raise ValueError(f"Invalid ELF magic for {label}")
    elf_class = data[4]
    ei_data = data[5]
    if ei_data == 1:
        machine = struct.unpack_from("<H", data, 18)[0]
    elif ei_data == 2:
        machine = struct.unpack_from(">H", data, 18)[0]
    else:
        raise ValueError(f"Invalid ELF endianness for {label}: {ei_data}")
    exp_class, exp_machine = EXPECTED_ELF[expected_abi]
    if (elf_class, machine) != (exp_class, exp_machine):
        raise ValueError(
            f"ELF ABI mismatch for {label}: expected {expected_abi} "
            f"(class={exp_class}, machine={exp_machine}), got (class={elf_class}, machine={machine})"
        )


def download_verified(url: str, expected_sha256: str, expected_size: int, label: str) -> bytes:
    verify_url(url)
    req = urllib.request.Request(url, headers={"User-Agent": "Nexora-Component-Packager/1.0"})
    with urllib.request.urlopen(req, timeout=120) as resp:
        if resp.status not in (200,):
            raise RuntimeError(f"Unexpected HTTP {resp.status} for {label}: {url}")
        data = resp.read()
    if expected_size > 0 and len(data) != expected_size:
        raise ValueError(f"Size mismatch for {label}: expected {expected_size}, got {len(data)}")
    actual_sha = sha256_bytes(data)
    if actual_sha.lower() != expected_sha256.lower():
        raise ValueError(f"SHA-256 mismatch for {label}: expected {expected_sha256}, got {actual_sha}")
    return data


def write_deterministic_zip(out_path: pathlib.Path, files: List[Tuple[str, bytes]]) -> Tuple[str, int]:
    out_path.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(out_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for rel_name, content in sorted(files, key=lambda item: item[0]):
            if not is_safe_rel_path(rel_name):
                raise ValueError(f"Unsafe zip member path: {rel_name}")
            info = zipfile.ZipInfo(rel_name, date_time=(2026, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = (0o755 if rel_name.endswith(".so") else 0o644) << 16
            zf.writestr(info, content)
    raw = out_path.read_bytes()
    return sha256_bytes(raw), len(raw)


def main() -> int:
    parser = argparse.ArgumentParser(description="Package verified NEXORA component ZIPs.")
    parser.add_argument(
        "--manifest",
        default="android-project/app/src/main/assets/components/component_sources.json",
        help="Path to component_sources.json",
    )
    parser.add_argument(
        "--out-dir",
        default="dist-components",
        help="Output directory for generated ZIPs and manifest",
    )
    parser.add_argument(
        "--release-base-url",
        default="",
        help="Optional GitHub Release download base URL (e.g. https://github.com/<owner>/<repo>/releases/download/<tag>)",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Validate manifest structure without downloading remote binaries",
    )
    args = parser.parse_args()

    manifest_path = pathlib.Path(args.manifest)
    if not manifest_path.is_file():
        print(f"ERROR: Manifest not found: {manifest_path}", file=sys.stderr)
        return 1

    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    components = manifest.get("components", [])
    targets = {
        ("launcher_components", "all"): "nexora-launcher-components.zip",
        ("native_libs", "arm64-v8a"): "native-libs-arm64-v8a.zip",
        ("native_libs", "armeabi-v7a"): "native-libs-armeabi-v7a.zip",
    }

    selected = {}
    for comp in components:
        key = (comp.get("id"), comp.get("supportedAbi"))
        if key in targets:
            if comp.get("status") != "available":
                raise ValueError(f"Component {key} is not marked available")
            artifacts = comp.get("artifacts", [])
            if not artifacts:
                raise ValueError(f"Component {key} has no artifacts")
            for art in artifacts:
                verify_url(art["downloadUrl"])
                if not is_safe_rel_path(art["fileName"]):
                    raise ValueError(f"Unsafe artifact filename: {art['fileName']}")
                if len(art.get("sha256", "")) != 64:
                    raise ValueError(f"Invalid SHA-256 for {art['fileName']}")
            selected[key] = comp

    missing = [k for k in targets if k not in selected]
    if missing:
        raise ValueError(f"Missing required manifest entries: {missing}")

    if args.dry_run:
        print("DRY RUN OK: All 3 target bundles validated against manifest.")
        for key, zip_name in targets.items():
            comp = selected[key]
            total = sum(a.get("sizeBytes", 0) for a in comp["artifacts"])
            print(f"  - {zip_name}: {len(comp['artifacts'])} upstream artifacts ({total} bytes)")
        return 0

    out_dir = pathlib.Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    checksums: List[str] = []
    release_entries: List[Dict] = []

    for (comp_id, abi), zip_name in targets.items():
        comp = selected[(comp_id, abi)]
        print(f"Packaging {zip_name} ({comp_id} / {abi})...")
        zip_files: List[Tuple[str, bytes]] = []
        seen_names = set()

        for art in comp["artifacts"]:
            fname = art["fileName"]
            data = download_verified(art["downloadUrl"], art["sha256"], int(art.get("sizeBytes", 0)), fname)
            lower = fname.lower()
            if comp_id == "native_libs" and (lower.endswith(".aar") or lower.endswith(".zip")):
                prefix = f"jni/{abi}/"
                extracted_any = False
                with zipfile.ZipFile(io.BytesIO(data), "r") as aar:
                    for member in aar.namelist():
                        if member.startswith(prefix) and member.endswith(".so"):
                            base = os.path.basename(member)
                            so_bytes = aar.read(member)
                            verify_elf_abi(so_bytes, abi, f"{fname}:{member}")
                            zip_files.append((base, so_bytes))
                            seen_names.add(base)
                            extracted_any = True
                if not extracted_any:
                    raise ValueError(f"No {abi} .so files found inside {fname}")
            else:
                if comp_id == "native_libs" and lower.endswith(".so"):
                    verify_elf_abi(data, abi, fname)
                zip_files.append((fname, data))
                seen_names.add(fname)

        for req_file in comp.get("requiredFiles", []):
            if req_file not in seen_names:
                raise ValueError(f"Required file missing from {zip_name}: {req_file}")

        out_zip = out_dir / zip_name
        zip_sha, zip_size = write_deterministic_zip(out_zip, zip_files)
        checksums.append(f"{zip_sha}  {zip_name}")

        base_url = args.release_base_url.rstrip("/")
        release_entries.append({
            "id": comp_id,
            "name": comp["name"],
            "version": comp["version"],
            "supportedAbi": abi,
            "archiveFormat": "zip",
            "archiveName": zip_name,
            "downloadUrl": f"{base_url}/{zip_name}" if base_url else "",
            "sha256": zip_sha,
            "sizeBytes": zip_size,
            "mandatory": comp.get("mandatory", True),
            "minAndroidApi": comp.get("minAndroidApi", 21),
            "requiredFiles": comp.get("requiredFiles", []),
            "status": "available",
            "sourceNote": comp.get("sourceNote", ""),
        })
        print(f"  OK {zip_name}: {zip_size} bytes | sha256={zip_sha}")

    release_manifest = {
        "schemaVersion": 1,
        "updatedAt": manifest.get("updatedAt", ""),
        "notes": "Consolidated NEXORA release archives built from verified pinned upstream binaries.",
        "components": release_entries,
    }
    manifest_out = out_dir / "component_sources.release.json"
    manifest_out.write_text(json.dumps(release_manifest, indent=2) + "\n", encoding="utf-8")

    sha_file = out_dir / "SHA256SUMS-COMPONENTS.txt"
    sha_file.write_text("\n".join(checksums) + "\n", encoding="utf-8")
    print(f"Done. Wrote {len(targets)} ZIP archives, manifest, and SHA256SUMS to {out_dir}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
