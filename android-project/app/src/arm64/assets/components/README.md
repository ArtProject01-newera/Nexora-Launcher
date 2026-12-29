# NEXORA ARM64 (arm64-v8a) Full Bundled Components

This directory holds **ONLY `arm64-v8a` (64-bit)** offline component archives bundled into `NEXORA-ARM64-Full.apk`.

Populate automatically from verified official pinned upstream manifests (with SHA-256 + ELF64 AArch64 checks):
```bash
python3 android-project/scripts/bundle-full-apk-components.py --abi arm64-v8a
```

Bundled mandatory archives:
- `jre8-android-arm64.tar.xz` (`java_8`)
- `jre17-android-arm64.tar.xz` (`java_17`)
- `jre21-android-arm64.tar.xz` (`java_21`)
- `caciocavallo.zip` (`caciocavallo`)
- `lwjgl.zip` (`lwjgl`)
- `jna.zip` (`jna`, stripped to `classes.jar` + `jni/arm64-v8a/libjnidispatch.so`)
- `native-libs-arm64-v8a.zip` (`native_libs`, including `libgl4es_114.so`, `libopenal.so`, LWJGL `.so`, `libfreetype.so`, `libOSMesa.so`, `libunpack200.so`)
- `nexora-launcher-components.zip` (`launcher_components`)
- `components_manifest.json` + `SHA256SUMS-BUNDLED.txt`

Optional: add `--include-java25` to bundle `jre25-android-arm64.tar.xz`.

> **Important**: Never place `armeabi-v7a`, `x86`, or `x86_64` binaries here. `libpojavexec.so` is not distributed in upstream prebuilt sets and must be built via NDK separately if required.
