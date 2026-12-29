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

## Current Upstream Source Status

- **Automatic Download Ready (Verified HTTPS + SHA-256)**:
  - `java_8` (`arm64-v8a`, `armeabi-v7a`) — AngelAuraMC/angelauramc-openjdk-build
  - `java_17` (`arm64-v8a`, `armeabi-v7a`) — AngelAuraMC/angelauramc-openjdk-build
  - `java_21` (`arm64-v8a` only) — AngelAuraMC/angelauramc-openjdk-build
  - `java_25` (`arm64-v8a` optional) — AngelAuraMC/angelauramc-openjdk-build
  - `caciocavallo` (`1.10-androidnw` / `1.18-tta`) — AngelAuraMC/Amethyst-Android (pinned commit)
  - `lwjgl` (`3.3.3` Android-patched JAR bundle) — AngelAuraMC/Amethyst-Android (pinned commit)
  - `jna` (`5.17.0` Android AAR) — Maven Central
- **Blocked (Require Local Archive or Official NEXORA Release ZIP)**:
  - `native-libs-arm64-v8a.zip` / `native-libs-armeabi-v7a.zip`
  - `launcher-components.zip`
