#!/usr/bin/env python3
"""Bundle verified official NEXORA Launcher components into per-ABI APK assets.

Generates strictly ABI-isolated offline component bundles inside:
  - android-project/app/src/arm64/assets/components/
  - android-project/app/src/armv7/assets/components/

Guarantees:
  - Zero fake binaries: every artifact is fetched from allowlisted HTTPS upstream hosts
    pinned in arm64-v8a.json / armeabi-v7a.json with exact byte size + SHA-256 checks.
  - Strict ELF ABI isolation: verifies ELF64/EM_AARCH64 for arm64-v8a and ELF32/EM_ARM
    for armeabi-v7a on native .so files, JRE bin/java, libjvm.so, libjnidispatch.so, and libopenal.so.
  - APK size optimization: strips foreign-ABI libraries from AARs (e.g., JNA) and packs
    deterministic flat ZIPs without breaking any runtime files.
  - Generates components_manifest.json with exact SHA-256 digests and sizes verified by
    ComponentInstallerManager at runtime and by verify-full-apk.sh after APK build.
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
from typing import Dict, List, Optional, Set, Tuple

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

ABI_CONFIG = {
    "arm64-v8a": {
        "manifest": "android-project/app/src/main/assets/components/arm64-v8a.json",
        "asset_dir": "android-project/app/src/arm64/assets/components",
    },
    "armeabi-v7a": {
        "manifest": "android-project/app/src/main/assets/components/armeabi-v7a.json",
        "asset_dir": "android-project/app/src/armv7/assets/components",
    },
}

DEFAULT_MANDATORY_IDS = [
    "java_8",
    "java_17",
    "java_21",
    "caciocavallo",
    "lwjgl",
    "jna",
    "native_libs",
    "launcher_components",
]


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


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
        raise ValueError(f"Invalid ELF header for {label}")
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


def download_verified(
    url: str,
    expected_sha256: str,
    expected_size: int,
    label: str,
    cache_dir: pathlib.Path,
) -> pathlib.Path:
    verify_url(url)
    cache_dir.mkdir(parents=True, exist_ok=True)
    cached = cache_dir / f"{expected_sha256.lower()}-{os.path.basename(urllib.parse.urlparse(url).path)}"
    if cached.is_file():
        actual_size = cached.stat().st_size
        actual_sha = sha256_file(cached)
        if (expected_size <= 0 or actual_size == expected_size) and actual_sha.lower() == expected_sha256.lower():
            return cached
        cached.unlink(missing_ok=True)

    print(f"    -> Downloading {label} ...")
    req = urllib.request.Request(url, headers={"User-Agent": "Nexora-Full-Bundler/1.0"})
    tmp = cached.with_suffix(cached.suffix + ".part")
    h = hashlib.sha256()
    total = 0
    with urllib.request.urlopen(req, timeout=180) as resp:
        if resp.status != 200:
            raise RuntimeError(f"HTTP {resp.status} for {label}: {url}")
        with tmp.open("wb") as out:
            while True:
                chunk = resp.read(65536)
                if not chunk:
                    break
                out.write(chunk)
                h.update(chunk)
                total += len(chunk)

    if expected_size > 0 and total != expected_size:
        tmp.unlink(missing_ok=True)
        raise ValueError(f"Size mismatch for {label}: expected {expected_size}, got {total}")
    actual_sha = h.hexdigest()
    if actual_sha.lower() != expected_sha256.lower():
        tmp.unlink(missing_ok=True)
        raise ValueError(f"SHA-256 mismatch for {label}: expected {expected_sha256}, got {actual_sha}")

    tmp.replace(cached)
    return cached


def write_deterministic_zip(out_path: pathlib.Path, files: List[Tuple[str, bytes]]) -> Tuple[str, int]:
    out_path.parent.mkdir(parents=True, exist_ok=True)
    written: Set[str] = set()
    with zipfile.ZipFile(out_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for rel_name, content in sorted(files, key=lambda item: item[0]):
            if not is_safe_rel_path(rel_name):
                raise ValueError(f"Unsafe zip member path: {rel_name}")
            if rel_name in written:
                raise ValueError(f"Duplicate zip member detected for {out_path.name}: {rel_name}")
            written.add(rel_name)
            info = zipfile.ZipInfo(rel_name, date_time=(2026, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = (0o755 if rel_name.endswith(".so") else 0o644) << 16
            zf.writestr(info, content)
    return sha256_file(out_path), out_path.stat().st_size


def verify_tar_xz_runtime(archive_path: pathlib.Path, abi: str, required_files: List[str], label: str) -> None:
    import tarfile

    req_set = set(required_files)
    found: Set[str] = set()
    with tarfile.open(archive_path, mode="r:xz") as tf:
        for member in tf.getmembers():
            clean = member.name[2:] if member.name.startswith("./") else member.name
            if not clean or clean == ".":
                continue
            if not is_safe_rel_path(clean):
                raise ValueError(f"Unsafe tar entry in {label}: {member.name}")
            if clean in req_set and member.isfile():
                fobj = tf.extractfile(member)
                if fobj is None:
                    raise ValueError(f"Cannot read required member {clean} in {label}")
                header = fobj.read(32)
                if clean.endswith(".so") or clean == "bin/java":
                    verify_elf_abi(header, abi, f"{label}:{clean}")
                found.add(clean)
    missing = req_set - found
    if missing:
        raise ValueError(f"Missing required files inside {label}: {sorted(missing)}")


def strip_and_repack_aar(aar_path: pathlib.Path, abi: str, out_zip: pathlib.Path, required_files: List[str]) -> Tuple[str, int]:
    """Keep only classes.jar and matching-ABI jni/<abi>/*.so files from an Android AAR."""
    files: List[Tuple[str, bytes]] = []
    seen: Set[str] = set()
    abi_prefix = f"jni/{abi}/"
    with zipfile.ZipFile(aar_path, "r") as zf:
        for name in zf.namelist():
            if name.endswith("/"):
                continue
            if name == "classes.jar":
                files.append(("classes.jar", zf.read(name)))
                seen.add("classes.jar")
            elif name.startswith(abi_prefix) and name.endswith(".so"):
                so_bytes = zf.read(name)
                verify_elf_abi(so_bytes, abi, f"{aar_path.name}:{name}")
                files.append((name, so_bytes))
                seen.add(name)
    for req in required_files:
        if req not in seen:
            raise ValueError(f"Required file missing from optimized AAR {out_zip.name}: {req}")
    return write_deterministic_zip(out_zip, files)


def bundle_abi(
    repo_root: pathlib.Path,
    abi: str,
    cache_dir: pathlib.Path,
    include_java25: bool,
    dry_run: bool,
) -> None:
    cfg = ABI_CONFIG[abi]
    manifest_path = repo_root / cfg["manifest"]
    asset_dir = repo_root / cfg["asset_dir"]

    if not manifest_path.is_file():
        raise FileNotFoundError(f"Manifest not found: {manifest_path}")

    doc = json.loads(manifest_path.read_text(encoding="utf-8"))
    if doc.get("targetAbi") != abi:
        raise ValueError(f"Manifest ABI mismatch in {manifest_path}: got {doc.get('targetAbi')}, expected {abi}")

    target_ids = list(DEFAULT_MANDATORY_IDS)
    if include_java25:
        target_ids.append("java_25")

    comps_by_id = {c["id"]: c for c in doc.get("components", [])}
    missing_ids = [cid for cid in target_ids if cid not in comps_by_id]
    if missing_ids:
        raise ValueError(f"Missing components in {manifest_path}: {missing_ids}")

    print(f"\n=== NEXORA Full Bundle [{abi}] ===")
    projected_total = 0
    for cid in target_ids:
        comp = comps_by_id[cid]
        if comp.get("status") != "available":
            raise ValueError(f"Component {cid} ({abi}) is not available in manifest")
        if comp.get("artifacts"):
            seen_art_names: Set[str] = set()
            size = 0
            for art in comp["artifacts"]:
                url = str(art.get("downloadUrl", ""))
                sha = str(art.get("sha256", "")).strip()
                fname = str(art.get("fileName", ""))
                if not url.startswith("https://"):
                    raise ValueError(f"Non-HTTPS URL in {cid}/{fname}: {url}")
                if len(sha) != 64 or not all(ch in "0123456789abcdefABCDEF" for ch in sha):
                    raise ValueError(f"Invalid SHA-256 hash in {cid}/{fname}: {sha}")
                if fname in seen_art_names:
                    raise ValueError(f"Duplicate artifact name in {cid}: {fname}")
                seen_art_names.add(fname)
                size += int(art.get("sizeBytes", 0))
        else:
            url = str(comp.get("downloadUrl", ""))
            sha = str(comp.get("sha256", "")).strip()
            if not url.startswith("https://"):
                raise ValueError(f"Non-HTTPS URL in {cid}: {url}")
            if len(sha) != 64 or not all(ch in "0123456789abcdefABCDEF" for ch in sha):
                raise ValueError(f"Invalid SHA-256 hash in {cid}: {sha}")
            size = int(comp.get("sizeBytes", 0))
        projected_total += size
        opt_tag = "" if comp.get("mandatory", True) else " [OPTIONAL]"
        print(f"  - {cid}{opt_tag}: {comp['archiveName']} ({comp['archiveFormat']}, ~{size / (1024*1024):.2f} MB)")

    print(f"  Projected download/bundle payload: {projected_total / (1024*1024):.2f} MB")
    print(f"  Optional Java 25 included: {'yes' if include_java25 else 'no'}")
    print("  NOTE: libpojavexec.so is NOT in upstream prebuilt sets; Launch Blocked remains active until compiled via NDK.")
    if dry_run:
        print(f"  [DRY RUN] Manifest validated for {abi} (HTTPS + SHA-256 format + zero duplicate artifacts).")
        return

    asset_dir.mkdir(parents=True, exist_ok=True)
    # Remove any previously bundled archives (keep README.md and per-ABI JSON intact if present)
    for existing in asset_dir.iterdir():
        if existing.is_file() and existing.suffix.lower() in (".zip", ".xz", ".gz", ".tgz", ".aar"):
            existing.unlink()

    bundled_entries: Dict[str, Dict] = {}
    bundled_sha_lines: List[str] = []

    for cid in target_ids:
        comp = comps_by_id[cid]
        fmt = comp.get("archiveFormat", "").lower()
        arch_name = comp["archiveName"]
        required_files = list(comp.get("requiredFiles", []))
        out_path = asset_dir / arch_name
        print(f"  Bundling {cid} -> {arch_name} ...")

        if fmt == "tar.xz":
            src_path = download_verified(
                comp["downloadUrl"],
                comp["sha256"],
                int(comp.get("sizeBytes", 0)),
                arch_name,
                cache_dir,
            )
            verify_tar_xz_runtime(src_path, abi, required_files, arch_name)
            out_path.write_bytes(src_path.read_bytes())
            final_sha = sha256_file(out_path)
            final_size = out_path.stat().st_size

        elif fmt == "aar":
            src_path = download_verified(
                comp["downloadUrl"],
                comp["sha256"],
                int(comp.get("sizeBytes", 0)),
                arch_name,
                cache_dir,
            )
            out_name = f"{cid}.zip"
            out_path = asset_dir / out_name
            final_sha, final_size = strip_and_repack_aar(src_path, abi, out_path, required_files)
            arch_name = out_name
            fmt = "zip"

        elif fmt in ("multi-jar", "multi-bundle"):
            zip_files: List[Tuple[str, bytes]] = []
            seen: Set[str] = set()
            for art in comp.get("artifacts", []):
                fname = art["fileName"]
                if not is_safe_rel_path(fname):
                    raise ValueError(f"Unsafe artifact filename: {fname}")
                art_path = download_verified(
                    art["downloadUrl"],
                    art["sha256"],
                    int(art.get("sizeBytes", 0)),
                    fname,
                    cache_dir,
                )
                lower = fname.lower()
                if cid == "native_libs" and (lower.endswith(".aar") or lower.endswith(".zip")):
                    prefix = f"jni/{abi}/"
                    extracted_any = False
                    with zipfile.ZipFile(art_path, "r") as aar:
                        for member in aar.namelist():
                            if member.startswith(prefix) and member.endswith(".so"):
                                base = os.path.basename(member)
                                so_bytes = aar.read(member)
                                verify_elf_abi(so_bytes, abi, f"{fname}:{member}")
                                zip_files.append((base, so_bytes))
                                seen.add(base)
                                extracted_any = True
                    if not extracted_any:
                        raise ValueError(f"No {abi} .so binaries found inside {fname}")
                else:
                    data = art_path.read_bytes()
                    if cid == "native_libs" and lower.endswith(".so"):
                        verify_elf_abi(data, abi, fname)
                    zip_files.append((fname, data))
                    seen.add(fname)

            for req in required_files:
                if req not in seen:
                    raise ValueError(f"Required file missing from {arch_name}: {req}")

            final_sha, final_size = write_deterministic_zip(out_path, zip_files)
            fmt = "zip"
        else:
            raise ValueError(f"Unsupported archiveFormat for bundling: {fmt} ({cid})")

        bundled_entries[arch_name] = {
            "componentId": cid,
            "name": comp["name"],
            "version": comp.get("version", ""),
            "abi": abi,
            "archiveFormat": fmt,
            "sha256": final_sha,
            "sizeBytes": final_size,
            "mandatory": bool(comp.get("mandatory", True)),
            "requiredFiles": required_files,
        }
        bundled_sha_lines.append(f"{final_sha}  {arch_name}")
        print(f"    OK {arch_name}: {final_size / (1024*1024):.2f} MB | sha256={final_sha[:16]}...")

    manifest_out = {
        "schemaVersion": 2,
        "bundleMode": "full-offline",
        "targetAbi": abi,
        "updatedAt": doc.get("updatedAt", ""),
        "notes": (
            f"Verified full offline component bundle for {abi}. "
            "Note: libpojavexec.so is NOT included in upstream prebuilt sets and must be built separately via NDK if required."
        ),
        "components": bundled_entries,
    }
    (asset_dir / "components_manifest.json").write_text(
        json.dumps(manifest_out, indent=2) + "\n",
        encoding="utf-8",
    )
    (asset_dir / "SHA256SUMS-BUNDLED.txt").write_text(
        "\n".join(bundled_sha_lines) + "\n",
        encoding="utf-8",
    )
    total_bundled = sum(v["sizeBytes"] for v in bundled_entries.values())
    print(f"  DONE [{abi}]: {len(bundled_entries)} bundled archives ({total_bundled / (1024*1024):.2f} MB) -> {asset_dir}")
    print("  NOTE: libpojavexec.so is not provided by upstream prebuilt artifacts; compile via NDK if full Pojav launch bridge is required.")


def main() -> int:
    parser = argparse.ArgumentParser(description="Bundle verified official NEXORA components into APK assets.")
    parser.add_argument("--abi", choices=["arm64-v8a", "armeabi-v7a", "all"], default="all")
    parser.add_argument("--cache-dir", default=".nexora-component-cache")
    parser.add_argument("--include-java25", action="store_true", help="Also bundle optional Java Runtime 25")
    parser.add_argument("--dry-run", action="store_true", help="Validate manifests and print projected sizes without downloading")
    args = parser.parse_args()

    repo_root = pathlib.Path(__file__).resolve().parents[2]
    cache_dir = pathlib.Path(args.cache_dir)
    abis = ["arm64-v8a", "armeabi-v7a"] if args.abi == "all" else [args.abi]
    for abi in abis:
        bundle_abi(repo_root, abi, cache_dir, args.include_java25, args.dry_run)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
