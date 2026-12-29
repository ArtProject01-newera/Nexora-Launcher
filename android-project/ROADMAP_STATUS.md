# NEXORA Launcher — Development Stage & Verification Status

Current status: **FINAL SOURCE AUDIT COMPLETE — AWAITING NATIVE `.so` BINARIES, CI APK BUILD & REAL ANDROID DEVICE TESTING**

No `.so` binaries are fabricated in this repository, no fake login or dummy Minecraft execution exists, and this project is **not** declared complete until Minecraft: Java Edition runs on physical Android hardware.

## Implemented in Source

- [x] **Stage 1 Foundation:** Gradle 8.7 + AGP 8.5.2 (`com.nexora.launcher`, `minSdk 21`, `targetSdk 34`), ABI splits (`arm64-v8a`, `armeabi-v7a`, optional universal APK), adaptive & legacy PNG icons, Fragment navigation (`Dashboard`, `Versions`, `Account`, `Settings`, `Files`, `Mods`).
- [x] **Stage 2 Engine Layer:** `AbiDetector`, `JavaRuntimeManager`, `OpenJdkRuntimeInstaller` (SHA-256 + zip-slip + HTTPS-only redirect guard), `RendererProfileManager` (GL4ES, ANGLE, Mesa Zink, VirGL), `OpenAlAudioConfigurator`, `NativeLibraryLoader`, `GameEnvironmentBuilder`, `ServiceLoader`-registered `PojavCompatibleEngineProvider`, optional CMake NDK bridge template, `scripts/verify-native-artifacts.sh`.
- [x] **Version Manager:** Official Mojang manifest (`Release` & `Snapshot`), `ResumableDownloader` (SHA-1 cache skip, HTTP `Range` `.part` resume, single-retry HTTP 416 guard), `MinecraftRuleEvaluator`, `MinecraftInstaller` (with canonical path confinement), `InstalledVersionStore`, live progress bar & Pause/Resume UI.
- [x] **Official Auth & Content Management:** `MicrosoftAuthManager` (RFC 8628 Device Code OAuth + `slow_down` backoff, Xbox/XSTS error mapping, `entitlements/mcstore` check, Keystore AES-256-GCM storage API 23+ / memory-only API 21–22, safe 400/401-only signOut on refresh), `ModLoaderInstaller` (Fabric, Quilt, Forge with allowlisted redirects & zip-slip guard), `ContentManager` (Mods/ResourcePacks/ShaderPacks with atomic `.part` download + SHA-512 check).
- [x] **Touch Controls (Schema v2):** `GlfwKeyCodes`, `ControlLayoutManager`, `VirtualInputController`, `VirtualJoystickView`, `GameplayOverlayView`, `GameplayActivity` (sensorLandscape, immersive sticky fullscreen API 21–34+, initial sensitivity/invert-Y sync, IME bridge with clean hide on pause), synced 1:1 with Web Studio `ControlsConfigView`.
- [x] **Final Audit & CI/CD:** All 14 audit categories inspected; bugs fixed; GitHub Actions (`android-release.yml`) builds, verifies (`aapt2`, `apksigner`, `verify-native-artifacts.sh`, `sha256sum`), and publishes ARM64, ARMv7, and Universal Release APKs.

## Remaining External Blockers (Cannot Be Executed in Web Container)

- [ ] Build/vendor audited native `.so` binaries (`libpojavexec.so`, `liblwjgl.so`, `libgl4es_114.so`, `libEGL_angle.so`, `libOSMesa_8.so`, `libopenal.so`, `libc++_shared.so`) into `app/src/main/jniLibs/{arm64-v8a,armeabi-v7a}/`.
- [ ] Package/download OpenJDK 8/17/21 Mobile Runtime archives matching target ABI.
- [ ] Configure GitHub Secrets (`MICROSOFT_CLIENT_ID`, `NEXORA_KEYSTORE_BASE64`, `NEXORA_KEYSTORE_PASSWORD`, `NEXORA_KEY_ALIAS`, `NEXORA_KEY_PASSWORD`) and run `.github/workflows/android-release.yml`.
- [ ] Execute physical Android 10+ device tests and record results in `FINAL_AUDIT_REPORT.md`.
