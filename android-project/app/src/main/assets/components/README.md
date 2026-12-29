# NEXORA Hybrid Component Packages

NEXORA Launcher now uses a **Hybrid Component Installer** (Online + Offline):

1. Restores already-installed components verified by `.nexora_installed.json` receipts and required files under `context.getFilesDir()`.
2. Checks local archives inside `assets/components/` or `<app-external-files>/component_packages/`.
3. For missing archives, reads verified official HTTPS sources from `component_sources.json` and downloads them via `ComponentDownloadManager` with:
   - HTTPS-only allowlisted upstream hosts
   - HTTP Range resume via `.part` temporary files
   - Bounded retries with exponential backoff
   - Mandatory SHA-256 verification before atomic rename
   - Safe `.tar.xz`, `.zip`, `.aar`, and multi-JAR extraction with Zip-Slip / Tar-Slip protection

## Current Upstream Source Status (15 / 15 Verified, 0 Blocked)

- **Automatic Download Ready (Verified HTTPS + SHA-256 + ELF ABI Check)**:
  - `java_8` (`arm64-v8a`, `armeabi-v7a`) — AngelAuraMC/angelauramc-openjdk-build (`download_jre8`)
  - `java_17` (`arm64-v8a`, `armeabi-v7a`) — AngelAuraMC/angelauramc-openjdk-build (`download_jre17`)
  - `java_21` (`arm64-v8a`, `armeabi-v7a`) — AngelAuraMC/angelauramc-openjdk-build (`download_jre21`)
  - `java_25` (`arm64-v8a`, `armeabi-v7a`, optional) — AngelAuraMC/angelauramc-openjdk-build (`download_jre25`, ARMv7 uses `lib/server/libjvm.so`)
  - `caciocavallo` (`1.10-androidnw` / `1.18-tta`) — AngelAuraMC/Amethyst-Android (pinned commit `b0c24f8b`)
  - `lwjgl` (`3.3.3` Android-patched JAR bundle) — AngelAuraMC/Amethyst-Android (pinned commit `b0c24f8b`)
  - `jna` (`5.17.0` Android AAR) — Maven Central
  - `native_libs` (`arm64-v8a`, `armeabi-v7a`) — PojavLauncher (`gladiolus` tag, 9 `.so` files) + `openal-soft-release.aar` (`b0c24f8b`, extracts ABI-matched `libopenal.so`)
  - `launcher_components` (`all`) — AngelAuraMC/Amethyst-Android (pinned commit `b0c24f8b`, 8 JAR/XML files)

## Release Packaging (GitHub Releases)

Run `python3 android-project/scripts/package-nexora-components.py` (or trigger `.github/workflows/package-components.yml`) to generate:
- `dist-components/nexora-launcher-components.zip`
- `dist-components/native-libs-arm64-v8a.zip`
- `dist-components/native-libs-armeabi-v7a.zip`
- `dist-components/component_sources.release.json`
- `dist-components/SHA256SUMS-COMPONENTS.txt`

> Note: `libpojavexec.so` is NOT distributed in the upstream `.so` sets above and must still be compiled via NDK before full in-process Minecraft launch.
