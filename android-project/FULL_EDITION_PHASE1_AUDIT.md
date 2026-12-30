# NEXORA Launcher — FULL EDITION: Phase 1 Source Code & Dependency Audit

**Package ID:** `com.nexora.launcher`  
**Audit Date:** 2026-12-29  
**Scope:** Complete repository audit prior to Phase 2–15 migration (no legacy files deleted or overwritten).

---

## 1. Repository & Codebase Inventory (Verified from Disk)

| Layer | Count | Location | Status |
|---|---|---|---|
| Legacy Android Java (`main`) | **68 files** | `android-project/app/src/main/java/com/nexora/launcher/**` | Intact |
| Kotlin / Jetpack Compose (`main`) | **12 files** | `android-project/app/src/main/kotlin/com/nexora/launcher/compose/**` | Coexists side-by-side |
| JUnit Unit Tests | **10 files** | `android-project/app/src/test/java/com/nexora/launcher/**` | Intact (not runnable in this Node 22 container) |
| Legacy XML Layouts | **31 files** | `android-project/app/src/main/res/layout/**` | Intact |
| C/C++ Native Sources | **2 files** | `android-project/app/src/main/cpp/{CMakeLists.txt, nexora_bridge.c}` | Minimal JNI helper only (49 lines C) |
| Prebuilt Native `.so` Binaries | **0 files** | `android-project/app/src/{main,arm64,armv7}/jniLibs/` | **NOT BUNDLED** (README only) |
| Component Manifests | **3 JSONs** | `arm64-v8a.json` (9), `armeabi-v7a.json` (9), `component_sources.json` (15) | Present |
| Web Studio TS/TSX | **16 files** | `src/**` + `server.ts` | Verified build + lint + HTTP 200 |
| GitHub Actions Workflows | **4 files** | `android-release.yml`, `android-compose-check.yml`, `android-full-bundled.yml`, `package-components.yml` | Present |

### Legacy Java Package Breakdown (68 files)
- root (`MainActivity`, `NexoraApplication`, `SplashActivity`): 3
- `auth/` (`MicrosoftAuthManager`, `OfflineAccountManager`): 2
- `content/` (`ContentManager`, `ModrinthClient`): 2
- `controls/` (`ControlEditorActivity`, `ControlEditorCanvasView`, `ControlLayoutManager`, `GameplayActivity`, `GameplayOverlayView`, `GlfwKeyCodes`, `VirtualInputController`, `VirtualJoystickView`): 8
- `diagnostics/` (`CrashReportCollector`): 1
- `engine/` (`EngineRegistry`, `GameEnvironmentBuilder`, `MinecraftEngineProvider`, `NativeBridgeInfo`, `NativeLibraryLoader`, `OpenAlAudioConfigurator`, `PojavCompatibleEngineProvider`, `RendererProfileManager`): 8
- `files/` (`MinecraftFileManager`): 1
- `launch/` (`LaunchConfig`, `LwjglBridge`): 2
- `minecraft/` (`InstalledVersionStore`, `MinecraftInstaller`, `MinecraftRuleEvaluator`, `ModLoaderInstaller`, `ResumableDownloader`, `VersionManifestService`): 6
- `runtime/` (`AbiDetector`, `ComponentDownloadManager`, `ComponentDownloadManifest`, `ComponentInstallCoordinator`, `ComponentInstallerManager`, `ComponentInstallWorker`, `DeviceHardwareInspector`, `GameRuntimeService`, `GameSessionManager`, `GameSurfaceLifecycleController`, `JarExecutor`, `JavaRuntimeManager`, `OpenJdkRuntimeInstaller`, `RuntimeArchiveUtils`, `SetupStateStore`): 15
- `tasks/` (`MinecraftInstallWorker`, `TaskItem`, `TaskManager`, `TaskStore`): 4
- `ui/` (16 Fragments/Adapters/State): 16

### Existing Kotlin / Compose Layer (12 files)
- `NexoraComposeActivity.kt`
- `engine/NexoraEngineCoordinator.kt`
- `instance/InstanceManager.kt` *(isolated folder manager with path-traversal guard, JSON import/export, duplicate/rename/playtime)*
- `model/NexoraUiState.kt`
- `navigation/NexoraDestination.kt`
- `perf/PerformanceMonitor.kt` *(live memory snapshot, crash/log tail reader, timed CPU prime benchmark)*
- `theme/NexoraGlassTheme.kt`
- `ui/NexoraComposeApp.kt`
- `ui/NexoraLauncherViewModel.kt`
- `ui/components/GlassComponents.kt`
- `ui/screens/FeatureHubScreens.kt`
- `ui/screens/HomeDashboardScreen.kt`

---

## 2. Dependency & Build Configuration Audit

### Groovy vs Kotlin DSL Coexistence
- **Legacy Groovy (`settings.gradle`, `build.gradle`, `app/build.gradle`)**: Active by default in Gradle. Targets `compileSdk 34`, `minSdk 21`, `targetSdk 34`, Java 8 source/target, `desugar_jdk_libs:2.0.4`, no Kotlin/Compose plugins.
- **Kotlin DSL (`settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, `gradle/libs.versions.toml`)**: Verified in CI via `android-compose-check.yml` (ephemeral promotion in runner workspace). Targets `compileSdk 35`, `minSdk 21`, `targetSdk 35`, Java 17 source/target, Kotlin `2.0.21`, Compose BOM `2024.10.01`, `desugar_jdk_libs:2.1.2`, `kotlinx-coroutines-android:1.9.0`, `work-runtime-ktx:2.9.1`, `security-crypto:1.1.0-alpha06`, `okhttp:4.12.0`, `gson:2.11.0`, `commons-compress:1.27.1`, `xz:1.10`.

### Missing Dependencies Required for Full Edition
1. **Room Database + KSP**: `androidx.room:room-runtime`, `androidx.room:room-ktx`, `androidx.room:room-compiler` + `com.google.devtools.ksp` plugin are **NOT** yet added to `libs.versions.toml`.
2. **Gradle multi-module layout** (`:launcher-core`, `:auth`, `:java-runtime`, etc.): Currently single `:app` module. Per prompt rule B, modularization should happen gradually so existing dependencies are not broken.
3. **Pure Kotlin JSON in `app/build.gradle.kts`**: Line 1 currently imports `groovy.json.JsonSlurper`; recommend migrating to `org.json` / `kotlinx.serialization` in Phase 2.
4. **PojavLauncher C/C++ Core Sources**: `nexora_bridge.c` only exposes `nativeDetectedArch` and `nativeSetEnv` (with 16 KB page-size alignment on ARM64). Real PojavLauncher runtime sources (`jre_launcher.c`, `egl_bridge.c`, `input_bridge_v3.c`, `awt_bridge.c`, `stdio_is.c`) are **NOT** yet vendored.
5. **Prebuilt Native `.so` Binaries**: Zero `.so` files exist for `libpojavexec.so`, `libgl4es_114.so`, `libEGL_angle.so`, `libltw.so`, `libmobileglues.so`, `libzink`/OSMesa, `libopenal.so`, `libawt_xawt.so`.
6. **Java Runtime Bundles**: No pre-packaged OpenJDK 8/17/21/25 `.tar.xz` archives bundled in `src/{arm64,armv7}/assets/components/`.
7. **Microsoft OAuth Client ID**: `BuildConfig.MICROSOFT_CLIENT_ID` defaults to `""` until injected via `MICROSOFT_CLIENT_ID` env/GitHub Secret.

---

## 3. Real Defects / Risks Found in Audit

1. **`AndroidManifest.xml` does not register `NexoraComposeActivity`**: The Compose UI exists in Kotlin sources but cannot be launched via Intent until declared in `AndroidManifest.xml`.
2. **Orientation lock in `AndroidManifest.xml`**: `SplashActivity` and `MainActivity` are locked to `sensorLandscape`, blocking portrait usage on the launcher shell until relaxed after responsive layout testing.
3. **`LICENSE` file is a reference notice, not verbatim GPL-3.0 text**: `android-project/LICENSE` states that the full canonical GNU GPL v3.0 text must be placed before distributing any binary APK containing GPL-3.0 derivative code.
4. **Git backup / branch unavailable in container**: No `.git` directory is present in this sandbox; create a backup branch in GitHub (`git checkout -b backup/pre-full-edition`) before destructive cutovers.
5. **Secret scan**: **PASS** — zero hardcoded passwords, `client_secret`, private keys, or AWS keys found in `android-project/app/src/main/`, `src/`, or `server.ts`.
6. **Container toolchain gap**: `java`, `javac`, `kotlinc`, `gradle`, `cmake`, `clang`, `ndk-build`, `ANDROID_HOME`, and `ANDROID_SDK_ROOT` are all **MISSING** in this Node 22 environment (`node`, `npm`, `gcc` present). No Android APK can be compiled or executed locally here.

---

## 4. Compatibility & Architecture Decision (API 21 vs API 26)

- Upstream **ZalithLauncher2Plus** targets `minSdk 26` (Android 8.0+).
- NEXORA currently declares `minSdk 21` (Android 5.0+) with `coreLibraryDesugaring`, runtime API 31+ blur fallback, and guarded API 23+ `security-crypto`.
- **Recommendation**: Audit each native library (`libpojavexec.so`, `libmobileglues.so`, `libltw.so`, Vulkan/Zink) once built in Phase 3–4. If any mandatory native binary or OpenJDK build requires Android 8.0+ (`__ANDROID_API__ >= 26`), bump `minSdk` to `26` transparently and document it in `MIGRATION_COMPATIBILITY_REPORT.md`.

---

## 5. Recommended Phase Execution Order (Starting from Current State)

1. **Phase 2 (Next)**: Add Room + KSP to `libs.versions.toml`, create `NexoraDatabase` (instances, accounts metadata without plaintext passwords, downloads, tasks, playtime), register `NexoraComposeActivity` in `AndroidManifest.xml`, relax orientation lock to responsive portrait/landscape after testing, and replace `JsonSlurper` in `app/build.gradle.kts`.
2. **Phase 3–4 (Requires NDK & Audited Pojav Sources)**: Vendor LGPL-3.0 PojavLauncher C/JNI sources under `app/src/main/cpp/` with license headers and compile strictly separated `arm64-v8a` and `armeabi-v7a` `.so` libraries via GitHub Actions.
3. **Phase 5–10**: Complete Kotlin/Compose UI & ViewModel wiring for Java Runtime Manager, Microsoft OAuth + entitlement checks, Modrinth dependency installer, `.mrpack` instance creator, Shader Iris/OptiFine preflight validator, SAF File Manager, Foreground WorkManager tasks, and Diagnostics exporter.
4. **Phase 11–15**: Full 18-screen Glassmorphism Compose UI polish, offline verification, ARMv7/ARM64 GitHub Actions builds (`NEXORA-FULL-ARMv7-Debug.apk`, `NEXORA-FULL-ARM64-Debug.apk`), and physical device testing against all 19 mandatory checks.

---

## 6. Artifact & Build Status (Honest)

- **APK Artifacts Produced**: **None** in this container (no Android SDK/NDK/Gradle/JDK installed).
- **Web Companion Build**: `compile_applet` and `lint_applet` (`tsc --noEmit`) pass; HTTP `200` verified on live endpoints.
- **Native `.so` Count**: `0` (strictly no fake or placeholder binaries).
