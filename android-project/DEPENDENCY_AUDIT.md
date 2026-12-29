# NEXORA Launcher Dependency, License & ABI Audit

Last updated: Final Audit Pass (`v0.1.0-alpha`)

## 1. Upstream Launcher Engine Foundation

NEXORA Launcher is architected to integrate with the **PojavLauncher / AngelAuraAmethyst** open-source runtime layer (no prebuilt `.so` binaries are fabricated or bundled in this source tree).

| Component | Upstream Project | License (SPDX) | ARM64 (`arm64-v8a`) | ARMv7 (`armeabi-v7a`) | Integration Status |
|---|---|---|---|---|---|
| Launcher Runtime Bridge | PojavLauncher / AngelAuraAmethyst | LGPL-3.0-only | Supported upstream | Legacy / limited upstream | Hooked via `MinecraftEngineProvider` + `PojavCompatibleEngineProvider`; native `.so` build required |
| Windowing & Input | LWJGL 3 | BSD-3-Clause | Supported | Limited (check MC version) | `GlfwKeyCodes` + `VirtualInputController` wired; requires native `.so` + JAR packaging |
| OpenGL Compatibility | GL4ES | MIT | Supported | Supported (ES 2.0/3.0) | Env profile configured (`LIBGL_ES=2`, `libgl4es_114.so`) |
| Vulkan Translation | ANGLE | BSD-3-Clause | Supported | Limited (driver-dependent) | Env profile fixed (`opengles3_desktopgl_angle_vulkan`, `libEGL_angle.so`) |
| Vulkan-to-GL | Zink (Mesa) | MIT | Supported (Vulkan 1.1+) | Unsupported / guarded off | Guarded by `arm64-v8a && supportsVulkan11` |
| Virtualized GL | VirGL | MIT | Supported | Supported | Env profile configured (`gallium/virpipe`) |
| Audio | OpenAL Soft | LGPL-2.0-or-later | Supported | Supported | Env profile configured (`AAudio`/`OpenSL ES`) |
| Java 8 Runtime | OpenJDK 8 Mobile | GPL-2.0-with-classpath-exception | Supported | Supported (MC ≤ 1.16.5) | Verified by `JavaRuntimeManager` |
| Java 17 Runtime | OpenJDK 17 Mobile | GPL-2.0-with-classpath-exception | Supported | Supported (≤ 2048 MB heap) | Verified by `JavaRuntimeManager` |
| Java 21 Runtime | OpenJDK 21 Mobile | GPL-2.0-with-classpath-exception | Supported | Unsupported — guarded off | Guarded in `JavaRuntimeManager` |

## 2. Android Gradle Dependencies (`app/build.gradle`)

| Artifact | Scope | License (SPDX) | Purpose | Min SDK |
|---|---|---|---|---|
| `com.android.tools:desugar_jdk_libs:2.0.4` | coreLibraryDesugaring | GPL-2.0-with-classpath-exception | Java 8+ APIs on Android 5.0+ | API 21 |
| `androidx.appcompat:appcompat:1.7.0` | implementation | Apache-2.0 | Native Android UI & backwards compat | API 21 |
| `com.google.android.material:material:1.12.0` | implementation | Apache-2.0 | Material 3 components | API 21 |
| `androidx.constraintlayout:constraintlayout:2.1.4` | implementation | Apache-2.0 | Responsive XML layouts | API 21 |
| `androidx.recyclerview:recyclerview:1.3.2` | implementation | Apache-2.0 | Version & content lists | API 21 |
| `androidx.fragment:fragment:1.8.2` | implementation | Apache-2.0 | Fragment navigation host | API 21 |
| `androidx.security:security-crypto:1.1.0-alpha06` | implementation | Apache-2.0 | Android Keystore `EncryptedSharedPreferences` (API 23+; memory-only fallback on API 21–22) | API 21 (guarded) |
| `com.squareup.okhttp3:okhttp:4.12.0` | implementation | Apache-2.0 | HTTPS client with allowlisted redirect interceptors | API 21 |
| `com.google.code.gson:gson:2.11.0` | implementation | Apache-2.0 | JSON parsing & control layout persistence | API 21 |
| `junit:junit:4.13.2` | testImplementation | EPL-1.0 | JVM unit tests | JVM |
| `org.json:json:20240303` | testImplementation | MIT/JSON | Unit test JSON support | JVM |
| `androidx.test.ext:junit:1.2.1` | androidTestImplementation | Apache-2.0 | Instrumentation test runner | API 21 |
| `androidx.test.espresso:espresso-core:3.6.1` | androidTestImplementation | Apache-2.0 | UI testing library | API 21 |

## 3. Security & Policy Compliance

- **Zero passwords stored:** official Microsoft OAuth 2.0 Device Code flow (RFC 8628) with `slow_down` backoff and `entitlements/mcstore` ownership check.
- **Allowlisted HTTPS origins across redirects:** Mojang (`piston-meta.mojang.com`, `piston-data.mojang.com`, `launchermeta.mojang.com`, `launcher.mojang.com`, `libraries.minecraft.net`, `resources.download.minecraft.net`), Mod Loaders (`meta/maven.fabricmc.net`, `meta/maven.quiltmc.org`, `files/maven.minecraftforge.net`), and Modrinth (`api.modrinth.com`, `cdn.modrinth.com`).
- **Path traversal & zip-slip protection:** canonical path confinement enforced across `MinecraftInstaller`, `ModLoaderInstaller`, `ContentManager`, and `OpenJdkRuntimeInstaller`.
- **Scoped storage:** app-internal `getExternalFilesDir(null)/.minecraft` with zero broad external storage permissions.
- **Honest ABI & native guardrails:** no fake `.so` binaries, no fake gameplay, ARMv7 capped at 2048 MB heap and Java 8/17 only.

## 4. Remaining Blockers Before Production Release Sign-Off

1. Supply real Azure App Registration `MICROSOFT_CLIENT_ID` via CI secret / build environment.
2. Compile or vendor audited PojavLauncher / LWJGL 3 / GL4ES / ANGLE / Mesa Zink / OpenAL Soft `.so` binaries into `app/src/main/jniLibs/{arm64-v8a,armeabi-v7a}/` and pass `scripts/verify-native-artifacts.sh`.
3. Provide verified OpenJDK 8 / 17 / 21 Android Mobile Runtime archives for supported ABIs (note: Mojang `26.x` versions request Java 25, requiring future upstream OpenJDK 25 Mobile port).
4. Execute GitHub Actions workflow (`android-release.yml`) with release keystore secrets to produce signed ARM64, ARMv7, and Universal Release APKs.
5. Complete physical Android 10+ device verification (startup, login, download, launch, rendering, audio, touch controls, mod loading).
