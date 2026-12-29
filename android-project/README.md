# NEXORA Launcher (Android — Native Java / XML / Gradle)

Modern Minecraft: Java Edition launcher scaffold for Android (`com.nexora.launcher`) built by NEXORA Team.

## Requirements

- Android Studio Hedgehog+ or JDK 17 + Android SDK 34
- Gradle 8.7+
- Official Microsoft Azure App Registration Client ID (public client / Device Code flow enabled)
- Native runtime artifacts placed under `app/src/main/jniLibs/<abi>/`:
  - `arm64-v8a`: required for modern Minecraft 1.17+ (Java 17 / Java 21)
  - `armeabi-v7a`: supported only when matching 32-bit native `.so` and JRE 8/17 builds are present

## Environment Variables

```bash
export MICROSOFT_CLIENT_ID="your-azure-public-client-id"
export NEXORA_KEYSTORE_PATH="/path/to/release.jks"
export NEXORA_KEYSTORE_PASSWORD="..."
export NEXORA_KEY_ALIAS="..."
export NEXORA_KEY_PASSWORD="..."
```

## Build Commands

Note: This source archive includes `gradle/wrapper/gradle-wrapper.properties` (Gradle 8.7). Run `gradle wrapper` once locally or open directly in Android Studio (which auto-syncs Gradle 8.7 + AGP 8.5.2).

```bash
# Unit tests
gradle testDebugUnitTest

# Build immediately installable Debug APKs (ARM64, ARMv7, Universal)
gradle assembleDebug

# Build Release APKs (signed when NEXORA_KEYSTORE_* env vars are set)
gradle assembleRelease
```

## Important Notice

This project intentionally contains **no simulated accounts, no pirated game downloads, and no fake native binaries**. See `DEPENDENCY_AUDIT.md` and `ROADMAP_STATUS.md` for remaining native packaging and physical Android device testing requirements.
