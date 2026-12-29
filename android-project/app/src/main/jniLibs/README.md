# Native Libraries Packaging Layout (`jniLibs`)

Place **real, ABI-verified, ELF-checked** native `.so` binaries inside strictly isolated ABI directories:

- `app/src/main/jniLibs/armeabi-v7a/` — **ELF32 ARM (`EM_ARM = 40`) only**
- `app/src/main/jniLibs/arm64-v8a/` — **ELF64 AArch64 (`EM_AARCH64 = 183`) only**

*(Or in the flavor-specific directories `app/src/armv7/jniLibs/armeabi-v7a/` and `app/src/arm64/jniLibs/arm64-v8a/`.)*

## Important Technical Clarifications

### 1. Why `libjavacore.so` does NOT belong here
`libjavacore.so` is an **Android OS system library** (`/system/lib/libjavacore.so`, part of AOSP `libcore`/ART), **NOT** an OpenJDK or PojavLauncher library.
- Never copy `/system/lib/libjavacore.so` into `jniLibs/` and never rename another `.so` file to `libjavacore.so`.
- Real OpenJDK mobile runtimes ship `libjli.so`, `libjvm.so`, `libjava.so`, `libverify.so`, `libzip.so`, `libnet.so`, and `libnio.so`, which `JavaRuntimeManager` checks directly.

### 2. Why `libpojavexec.so` is NOT bundled as a placeholder
Upstream `AngelAuraMC/Amethyst-Android` (commit `b0c24f8b`, LGPL-3.0-only) builds `libpojavexec.so` via `app_pojavlauncher/src/main/jni/Android.mk` with:
- Shared dependency: `androidnsbypass` (and `bytehook` for `libexithook.so`)
- Sources: `bigcoreaffinity.c`, `egl_bridge.c`, `ctxbridges/*`, `environ/environ.c`, `jvm_hooks/*`, `input_bridge_v3.c`, `jre_launcher.c`, `utils.c`, `stdio_is.c`
- Companion modules: `libexithook.so`, `liblinkerhook.so`, `libglxshim.so`, `libpojavexec_awt.so`, `libawt_xawt.so`
- Required Java JNI bridge classes: `net.kdt.pojavlaunch.utils.JREUtils` and `org.lwjgl.glfw.CallbackBridge` (which are NOT yet implemented inside `com.nexora.launcher`).

Copying a prebuilt `libpojavexec.so` out of an unrelated APK without matching Java JNI bridge classes and companion modules will fail with `UnsatisfiedLinkError` / `ClassNotFoundException` at runtime. Therefore `Launch Blocked` stays enforced until the real C/JNI bridge is compiled and wired via Android NDK.

### 3. Already-manifested real libraries (downloaded & ELF-verified per ABI)
`arm64-v8a.json` and `armeabi-v7a.json` pin verified HTTPS SHA-256 artifacts for:
- `libgl4es_114.so`
- `libopenal.so` (from `openal-soft-release.aar`)
- `liblwjgl.so`, `liblwjgl_opengl.so`, `liblwjgl_stb.so`, `liblwjgl_nanovg.so`, `liblwjgl_tinyfd.so`
- `libfreetype.so`, `libOSMesa.so`, `libunpack200.so`
- `libjnidispatch.so` (from JNA 5.17.0 AAR)
- Real OpenJDK 8, 17, 21, and optional 25 (`bin/java`, `libjli.so`, `libjvm.so`, etc.)
