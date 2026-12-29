# NEXORA Local Component Packages

Place verified offline component archives in this directory before building the APK,
or copy them to `<app-external-files>/component_packages/` on the Android device.

**NEXORA Component Installer NEVER downloads binaries automatically.**

Expected archive filenames (for detected ABI `arm64-v8a` or `armeabi-v7a`):

- `jre-8-<abi>.zip` — Java Runtime 8 (mandatory)
- `jre-17-<abi>.zip` — Java Runtime 17 (mandatory)
- `jre-21-<abi>.zip` — Java Runtime 21 (mandatory on `arm64-v8a`)
- `jre-25-<abi>.zip` — Java Runtime 25 (optional on `arm64-v8a`)
- `caciocavallo.zip` — CacioCavallo AWT/GUI backend (mandatory)
- `lwjgl.zip` — LWJGL 3 graphics & input jars/natives (mandatory)
- `jna.zip` — JNA Android bridge (mandatory)
- `native-libs-<abi>.zip` — Pojav-compatible native `.so` libraries for device ABI (mandatory)
- `launcher-components.zip` — Core NEXORA launcher runtime helpers (mandatory)

Optional SHA-256 verification manifest (`components_manifest.json`):

```json
{
  "components": {
    "lwjgl.zip": {
      "sha256": "<64-char-lowercase-hex>",
      "requiredFiles": ["lwjgl.jar"]
    }
  }
}
```
