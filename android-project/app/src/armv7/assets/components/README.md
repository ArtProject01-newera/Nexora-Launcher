# NEXORA ARMv7 (armeabi-v7a) Full Bundled Components

This directory holds **ONLY `armeabi-v7a` (32-bit)** offline component archives bundled into `NEXORA-ARMv7-Full.apk`.

Populate automatically from verified official pinned upstream manifests (with SHA-256 + ELF32 ARM checks):
```bash
python3 android-project/scripts/bundle-full-apk-components.py --abi armeabi-v7a
```

Bundled mandatory archives:
- `jre8-android-arm.tar.xz` (`java_8`)
- `jre17-android-arm.tar.xz` (`java_17`)
- `jre21-android-arm.tar.xz` (`java_21`)
- `caciocavallo.zip` (`caciocavallo`)
- `lwjgl.zip` (`lwjgl`)
- `jna.zip` (`jna`, stripped to `classes.jar` + `jni/armeabi-v7a/libjnidispatch.so`)
- `native-libs-armeabi-v7a.zip` (`native_libs`, including `libgl4es_114.so`, `libopenal.so`, LWJGL `.so`, `libfreetype.so`, `libOSMesa.so`, `libunpack200.so`)
- `nexora-launcher-components.zip` (`launcher_components`)
- `components_manifest.json` + `SHA256SUMS-BUNDLED.txt`

Optional: add `--include-java25` to bundle `jre25-android-arm.tar.xz`.

> **Important**: Never place `arm64-v8a`, `x86`, or `x86_64` binaries here. `libpojavexec.so` is not distributed in upstream prebuilt sets and must be built via NDK separately if required.
