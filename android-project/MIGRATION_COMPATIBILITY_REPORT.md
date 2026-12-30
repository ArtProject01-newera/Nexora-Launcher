# NEXORA — Technology & Engine Migration Compatibility Report

Last updated: `0.2.0-compose-alpha` (incremental side-by-side migration)  
Package ID: `com.nexora.launcher` (unchanged)  
Upstream reference: `https://github.com/Star1xr/ZalithLauncher2Plus` (GPL-3.0-only)

---

## 1. Environment & Build Verification Reality Check

This workspace runs inside a **Node.js 22 web preview container** with **zero Android build tooling installed**:
- `java` / `javac` / JDK: **Not installed**
- `kotlinc`: **Not installed**
- `gradle`: **Not installed**
- `ANDROID_HOME` / `ANDROID_SDK_ROOT`: **Unset**
- Android NDK / `cmake` / `ndk-build`: **Not installed**
- Prebuilt `.so` libraries under `app/src/**/jniLibs/`: **None present** (`jniLibs/README.md` only)

Therefore:
- **Debug APKs (`NEXORA-ARMv7-Debug.apk`, `NEXORA-ARM64-Debug.apk`) cannot be compiled or signed inside this web container.**
- Real APK compilation, JUnit execution, `aapt2` ABI verification, and physical device testing for Minecraft Java, OpenJDK, renderers, gamepads, and native `.so` libraries **must run via GitHub Actions (`.github/workflows/android-release.yml`) or a local Android Studio + SDK/NDK workstation.**

---

## 2. Android SDK Compatibility Conflict (`minSdk 21` vs `minSdk 26`)

`Star1xr/ZalithLauncher2Plus` targets **`minSdk 26` (Android 8.0 Oreo)** and **`targetSdk 35`**.  
NEXORA currently retains **`minSdk 21` (Android 5.0 Lollipop)** so older ARMv7 and Android 5–7 devices stay supported where dependencies allow.

| Capability / Dependency | ZalithLauncher2Plus Requirement | NEXORA API 21 Alternative / Strategy | Status |
|---|---|---|---|
| Jetpack Compose BOM `2024.10.01` + Material 3 | API 21+ (uses minSdk 26 in upstream fork) | Official AndroidX Compose supports **API 21+** directly | Compatible |
| Kotlin `2.0.21` + Coroutines `1.9.0` | API 21+ | Supported with `jvmTarget = "17"` + AGP `8.7.2` | Compatible |
| Java 8+/11 stdlib APIs (`java.time`, streams) | Built-in on API 26+ | `com.android.tools:desugar_jdk_libs:2.1.2` (`isCoreLibraryDesugaringEnabled = true`) | Compatible |
| Real frosted blur (`RenderEffect` / `Modifier.blur`) | API 31+ native | API 31+ uses native `Modifier.blur()`; API 21–30 uses lightweight translucent layered glass fallback | Compatible |
| `androidx.security:security-crypto:1.1.0-alpha06` | API 23+ Keystore | Guarded at runtime (API 23+ Keystore; memory-only fallback on API 21–22) | Compatible (guarded) |
| Notification Channels (`NotificationManager`) | API 26+ | Guarded by `Build.VERSION.SDK_INT >= 26` | Compatible (guarded) |
| Adaptive Icons (`res/mipmap-anydpi-v26`) | API 26+ | Keep legacy PNG/WebP mipmaps in `mipmap-*dpi` for API 21–25 | Compatible |
| Foreground Service `specialUse` type | API 34+ | Guarded via manifest property & runtime version check | Compatible (guarded) |
| Direct `java.nio.file` APIs without desugaring | API 26+ | Use `java.io.File` / `desugar_jdk_libs` | Avoid bare API-26 calls |
| PojavLauncher / Zalith native core (`.so`) | Built via NDK | Must be compiled per ABI (`arm64-v8a` & `armeabi-v7a`) from audited upstream LGPL/GPL source | **Blocker (needs NDK)** |

**Recommendation:** Keep `minSdk = 21` for the NEXORA Kotlin/Compose shell with `desugar_jdk_libs:2.1.2`. If upstream ZalithLauncher2Plus native/Kotlin code is later vendored directly and relies on hard API 26+ runtime libraries, raise `minSdk` to `26` **only** after verifying device demand and updating this report.

---

## 3. Architecture Support Matrix (`ARMv7` vs `ARM64`)

ARMv7 (`armeabi-v7a`) support is **preserved** — never removed.

| Subsystem | `arm64-v8a` (64-bit) | `armeabi-v7a` (32-bit) |
|---|---|---|
| OpenJDK 8 Mobile (MC ≤ 1.16.5) | Supported | Supported |
| OpenJDK 17 Mobile (MC 1.17 – 1.20.4) | Supported | Supported (≤ 2048 MB heap) |
| OpenJDK 21 Mobile (MC 1.20.5+) | Supported | **Unsupported** (guarded off) |
| GL4ES (`libgl4es_114.so`) | Supported | Supported |
| ANGLE (`libEGL_angle.so`) | Supported | Supported (GLES 3.0+) |
| Mesa Zink (`libOSMesa.so`) | Supported (Vulkan 1.1+) | **Unsupported** (guarded off) |
| MobileGlues (`libmobileglues.so`) | Supported (GLES 3.0+, NDK build required) | **Unsupported** (guarded off) |
| VirGL (`libOSMesa.so`) | Experimental (server required) | Experimental (GLES 3.0+ & server required) |
| Max Heap Recommendation | Up to 8192 MB (device-guarded) | Capped at 2048 MB |

---

## 4. Incremental Side-by-Side Migration State (Zero Regressions)

Per the requirement **"do not remove legacy features before replacements are tested"**, all **68 legacy Java classes**, **10 JUnit test suites**, **31 XML layouts**, and **Groovy Gradle scripts** remain untouched and buildable.

Added side-by-side:
- **Gradle Kotlin DSL & Version Catalog**:
  - `gradle/libs.versions.toml`
  - `settings.gradle.kts`
  - `build.gradle.kts`
  - `app/build.gradle.kts` (Kotlin `2.0.21`, Compose BOM `2024.10.01`, Material 3, `compileSdk = 35`, `targetSdk = 35`, `minSdk = 21`, strict `arm64`/`armv7`/`universal` ABI flavors, full-bundle verifier, release keystore gate)
- **Kotlin + Jetpack Compose Material 3 Architecture (`app/src/main/kotlin/com/nexora/launcher/compose/`)**:
  - `theme/NexoraGlassTheme.kt` — Material 3 dark palette (`#080914`, `#111426`, `#8B35FF`, `#B66BFF`), `AuroraBackdrop`, API 31+ `Modifier.blur()` + API 21–30 translucent fallback
  - `navigation/NexoraDestination.kt` — Typed routes covering Home, Versions, Runtime, Renderer, Accounts, Controls, Mods, Modpacks, Resource Packs, Shaders, Downloads, Tasks, File Manager, Import/Export, and Settings
  - `model/NexoraUiState.kt` — Immutable Compose state snapshots
  - `engine/NexoraEngineCoordinator.kt` — Kotlin Coroutines bridge delegating directly to existing real Java engine subsystems (`DeviceHardwareInspector`, `JavaRuntimeManager`, `RendererProfileManager`, `PojavCompatibleEngineProvider`, `InstalledVersionStore`, `OfflineAccountManager`)
  - `ui/NexoraLauncherViewModel.kt` — `AndroidViewModel` + `StateFlow`, guarded `launchMinecraft()` (refuses launch when runtimes/native `.so` are missing)
  - `ui/components/GlassComponents.kt`, `ui/screens/HomeDashboardScreen.kt`, `ui/screens/FeatureHubScreens.kt`, `ui/NexoraComposeApp.kt`, `NexoraComposeActivity.kt`

---

## 5. Cutover Steps on an Android SDK / CI Machine

1. **Test Kotlin DSL + Compose compilation**:
   - Rename `settings.gradle`, `build.gradle`, and `app/build.gradle` to `.groovy.bak` locally (Gradle gives `.gradle` precedence over `.gradle.kts`).
   - Run `./gradlew testArm64DebugUnitTest testArmv7DebugUnitTest assembleArm64Debug assembleArmv7Debug`.
2. **Register Compose entry activity** in `AndroidManifest.xml` once verified (or add an opt-in launcher switch from `MainActivity`).
3. **Compile & bundle real native libraries** (`.so` for `arm64-v8a` and `armeabi-v7a`) from audited PojavLauncher / LWJGL 3 / GL4ES / ANGLE / Mesa Zink / MobileGlues / OpenAL Soft sources under LGPL-3.0 / LGPL-2.1 / MIT compliance; verify with `scripts/verify-native-artifacts.sh`.
4. **Bundle verified OpenJDK Mobile Runtimes** (Java 8, 17, 21) via `scripts/bundle-full-apk-components.py` and verify checksums.
5. **Migrate remaining screens feature-by-feature** (Modrinth browser, `.mrpack`/CurseForge importer, SAF File Manager, full Download Task queue, Gamepad mapping editor) onto Kotlin Coroutines + Compose before retiring legacy XML layouts.
6. **Run real Android device tests** covering startup, account login (with `MICROSOFT_CLIENT_ID`), version download/verification, Java launch, renderer initialization, audio, touch controls, and Bluetooth/USB gamepad input.

---

## 6. GPL-3.0 & Open-Source Attribution Compliance

- `ZalithLauncher2Plus` is licensed under **GPL-3.0-only**.
- `PojavLauncher` / `Amethyst-Android` core bridge is licensed under **LGPL-3.0-only**.
- `MobileGlues` is licensed under **LGPL-2.1-or-later**.
- Before distributing any APK that incorporates modified or vendored GPL-3.0 source code, include the **verbatim GNU General Public License v3.0 text** in `android-project/LICENSE`, retain all original copyright headers, document all modifications in `CHANGELOG.md`, and provide full corresponding source code access per GPL-3.0 §6.
