# NEXORA Launcher — FULL EDITION Implementation Status (Phases 1–15)

**Package ID:** `com.nexora.launcher`  
**Last Updated:** 2026-12-29

This document tracks the honest implementation state of every phase requested in the Full Edition roadmap. Nothing is claimed compiled or device-tested unless actually executed.

| Phase | Scope | Status | Real Files / Notes |
|---|---|---|---|
| **Phase 1** | Source & dependency audit | **Done** | `FULL_EDITION_PHASE1_AUDIT.md`, secret scan passed, 0 fake `.so` files |
| **Phase 2** | Kotlin + Compose + Room + KSP + Manifest | **Done (source)** | `libs.versions.toml`, `build.gradle.kts`, `app/build.gradle.kts`, `AndroidManifest.xml` (`NexoraComposeActivity` + `fullSensor` + `FOREGROUND_SERVICE_DATA_SYNC`), `data/{NexoraEntities,NexoraDaos,NexoraDatabase}.kt` |
| **Phase 3** | PojavLauncher C/JNI Core Engine | **Blocked externally** | `nexora_bridge.c` has arch/setenv helpers only; upstream LGPL-3.0 Pojav C sources (`jre_launcher.c`, `egl_bridge.c`, `input_bridge_v3.c`, `awt_bridge.c`) are not vendored yet |
| **Phase 4** | JNI & Prebuilt Native `.so` (ARM64/ARMv7) | **Blocked externally** | 0 `.so` binaries in repo; requires Android NDK build of `libpojavexec.so`, `libgl4es_114.so`, `libEGL_angle.so`, `libltw.so`, `libmobileglues.so`, `Zink/OSMesa`, `libopenal.so` |
| **Phase 5** | Java Runtime Manager (Auto / Rec / Manual) | **Done (policy layer)** | `runtime/RuntimePolicyManager.kt` + legacy `JavaRuntimeManager.java` & `OpenJdkRuntimeInstaller.java`; `.tar.xz` runtimes not bundled in APK yet |
| **Phase 6** | Account & Isolated Instance Manager | **Done (source)** | `instance/InstanceManager.kt`, `data/NexoraEntities.kt` (no plaintext passwords), legacy `MicrosoftAuthManager.java` (needs `MICROSOFT_CLIENT_ID`), Web `VersionsView.tsx` & `AccountsView.tsx` |
| **Phase 7** | Renderer (GL4ES/ANGLE/LTW/MobileGlues/Zink) & Controls | **Done (config/validation)** | `RendererProfileManager.java` + `LaunchConfig.java` include `LTW`; hardware/binary validation never fakes `READY`; touch/gamepad legacy Java activities retained |
| **Phase 8** | Mods, Modpacks, Resource Packs & Shaders | **Done (validation layer)** | `content/ShaderCompatibilityValidator.kt` enforces renderer `READY` + Iris/Oculus/OptiFine check; Web `ModsView.tsx` shows real Modrinth dependency counts & loader/MC compatibility |
| **Phase 9** | Download Center & Safe File Manager | **Done (source)** | `download/ChecksumVerifier.kt` (streaming SHA-1/256/512 + corrupt cleanup), `files/SafInstanceFileHelper.kt` (Zip Slip guard), Web `DownloadsView.tsx` (Web Crypto SHA-1/256) |
| **Phase 10** | Background Tasks & Diagnostics | **Done (source)** | `work/NexoraBackgroundWorker.kt` (foreground `CoroutineWorker`, HTTP Range resume, checksum check), `perf/PerformanceMonitor.kt`, Web `PerformanceView.tsx` |
| **Phase 11** | Premium Glassmorphism UI (18+ destinations) | **Done (routes & Web)** | `navigation/NexoraDestination.kt` expanded to 19 routes (`INSTANCES`, `PERFORMANCE`, `DIAGNOSTICS`, `ABOUT` added) + full Web Glassmorphism Studio |
| **Phase 12** | Offline-First Optimization | **Done (metadata/skip logic)** | `ChecksumVerifier` skips redownload when local hash matches; full offline APK requires bundling real OpenJDK + `.so` archives via `bundle-full-apk-components.py` |
| **Phase 13** | ARMv7 & ARM64 Physical Testing (19 checks) | **Not executed** | Requires physical ARMv7 & ARM64 Android devices and real APK artifacts |
| **Phase 14** | GitHub Actions Full Edition Build | **Done (workflow ready)** | `.github/workflows/android-compose-check.yml` builds `NEXORA-FULL-ARM64-Debug.apk` & `NEXORA-FULL-ARMv7-Debug.apk`, runs unit tests, secret scan, `aapt2` debuggable & ABI isolation checks |
| **Phase 15** | Final Bug Fixing & Legal GPL-3.0 Text | **In progress / External** | Replace summary in `android-project/LICENSE` with verbatim GNU GPL v3.0 text before distributing any GPL-3.0 derivative binary APK |

## Real External Requirements Remaining
1. **Toolchain**: JDK 17, Gradle 8.7, Android SDK 35, Android NDK (missing in this Node 22 container — run via GitHub Actions or local Android Studio).
2. **Native binaries**: Real per-ABI compiled `.so` libraries (`arm64-v8a` and `armeabi-v7a` strictly isolated) from audited LGPL/MIT upstream sources.
3. **OpenJDK Android runtimes**: Official Java 8/17/21 `.tar.xz` archives per ABI (or online installer URLs verified with SHA-256).
4. **OAuth Secret**: `MICROSOFT_CLIENT_ID` configured in GitHub Actions Secrets / local build env.
5. **Licensing**: Full verbatim GNU GPL v3.0 text in `android-project/LICENSE` prior to distributing derivative APKs.
6. **Device QA**: Execute all 19 mandatory runtime/input/gameplay checks on physical ARMv7 and ARM64 devices.
