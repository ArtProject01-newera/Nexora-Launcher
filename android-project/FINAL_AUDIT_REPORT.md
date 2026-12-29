# NEXORA Launcher — Final Audit Report & Device Test Matrix

- **Application:** NEXORA Launcher (`com.nexora.launcher`)
- **Version:** `0.1.0-alpha` (`versionCode 100`)
- **Developer:** NEXORA Team
- **Audit Scope:** 14 mandatory subsystems + CI/CD release pipeline
- **Environment Limitation (Honest Disclosure):** Audit dan perbaikan dilakukan di lingkungan web Node.js/Python tanpa Android SDK, Java JDK/javac, Gradle, NDK, maupun perangkat Android fisik. Oleh karena itu **APK Release belum dikompilasi di container ini** dan **pengujian perangkat nyata belum dijalankan**. Build APK dilakukan secara reproduksibel melalui `.github/workflows/android-release.yml`.

---

## 1. Hasil Audit 14 Komponen Wajib

| # | Komponen | Status Source Code | Temuan & Tindakan |
|---|---|---|---|
| 1 | **Source code** | Lulus audit statis | Seluruh file Java, XML, Gradle, dan skrip diinspeksi. Error potensial runtime (NPE, rekursi 416, `mkdirs`, IME, `invertY` init) telah diperbaiki. |
| 2 | **Dependency** | Lulus audit | Seluruh dependensi Gradle (termasuk `fragment`, `recyclerview`, dan test libs) didokumentasikan lengkap dengan lisensi SPDX di `DEPENDENCY_AUDIT.md`. |
| 3 | **Native libraries** | **Menunggu biner upstream** | Belum ada `.so` palsu yang dibundel. `NativeLibraryLoader` melaporkan status `MISSING_FILE`/`LINK_ERROR` jujur. `scripts/verify-native-artifacts.sh` memvalidasi arsitektur ELF sebelum rilis. |
| 4 | **Java Runtime** | Lulus di source | `JavaRuntimeManager` mendukung OpenJDK 8/17/21 dengan guard ABI jujur (Java 21 diblokir di ARMv7). `OpenJdkRuntimeInstaller` kini memblokir redirect HTTP downgrade dan menandai `bin/*` sebagai executable. Catatan: Mojang `26.x` meminta Java 25 yang port Android mobile-nya belum tersedia di upstream. |
| 5 | **ARM64 (`arm64-v8a`)** | Konfigurasi lengkap | Split ABI aktif, JVM heap dibatasi aman hingga `8192 MB`, server VM (`lib/server/libjvm.so`), Zink & ANGLE tersedia dengan guard Vulkan 1.1. |
| 6 | **ARMv7 (`armeabi-v7a`)** | Konfigurasi lengkap (terbatas jujur) | Split ABI aktif, JVM heap diselaraskan ke maks `2048 MB` di `SettingsFragment`, `GameEnvironmentBuilder`, dan Web Studio. Java 21 & Zink diblokir jujur; client VM (`lib/client/libjvm.so`). |
| 7 | **AndroidManifest** | Lulus audit | `minSdk 21`, `targetSdk 34`, `usesCleartextTraffic="false"`, `allowBackup="false"`, `MainActivity` (`exported="true"`), `GameplayActivity` (`sensorLandscape`, `exported="false"`), `<uses-feature android.hardware.microphone required="false" />` ditambahkan. |
| 8 | **Storage permission** | Lulus audit | Menggunakan *app-scoped storage* `getExternalFilesDir(null)/.minecraft` (fallback `getFilesDir()/.minecraft`) tanpa izin berbahaya `READ/WRITE/MANAGE_EXTERNAL_STORAGE`. |
| 9 | **Download manager** | Lulus audit | `ResumableDownloader` hanya mengizinkan host HTTPS resmi Mojang, mendukung skip cache SHA-1, HTTP `Range` `.part` resume, dan retry `HTTP 416` dibatasi maksimal 1 kali. |
| 10 | **Microsoft auth** | Lulus audit | OAuth 2.0 Device Code resmi (tanpa password), `slow_down` backoff `+5s`, error mapping XSTS, verifikasi `entitlements/mcstore`, Keystore AES-256-GCM (API 23+) / memory-only (API 21–22), validasi null/field profil, refresh 5xx tidak menghapus token. Membutuhkan `MICROSOFT_CLIENT_ID` saat build. |
| 11 | **Minecraft installation** | Lulus audit | `MinecraftInstaller` mengunduh JSON, logging config, client JAR, libraries (filter rule Android/Linux), asset index, dan asset objects dengan verifikasi SHA-1 serta *canonical path confinement*. `DashboardFragment` memblokir launch jika versi belum terinstal. |
| 12 | **Rendering** | Lulus di source | Profil GL4ES (`opengles2`), ANGLE (diperbaiki ke `opengles3_desktopgl_angle_vulkan`), Mesa Zink (`vulkan_zink`), dan VirGL (`opengles3_virgl`). Memerlukan `.so` renderer upstream. |
| 13 | **Touch controls** | Lulus di source | Skema v2 (`nexora_controls.json`), joystick analog, jump, toggle sneak/sprint, inventory, IME virtual keyboard (hide otomatis di `onPause()`), mouse virtual, scroll dua jari & tombol, free-look, sensitivitas & invert-Y aktif sejak `onCreate()`, landscape fullscreen imersif. Sink input menggunakan diagnostik hingga `libpojavexec.so` ditautkan. |
| 14 | **Mod loader** | Lulus audit | Installer resmi Fabric, Quilt, dan Forge + `ContentManager` (Mods, Resource Packs, Shader Packs). Redirect dibatasi ke host resmi, file Modrinth diunduh via `.part` + cek SHA-512, dan ekstraksi metadata Forge dilindungi *zip-slip*. |

---

## 2. Artifact Output Build & Source Code

- **Source code lengkap:** Tersedia di `/android-project/` dan dapat diekspor sebagai ZIP melalui endpoint `/api/project/export-zip` di NEXORA Launcher Studio.
- **GitHub Actions CI/CD:** `.github/workflows/android-release.yml` menghasilkan:
  1. `nexora-launcher-arm64-v8a-release` (ARM64 Release APK)
  2. `nexora-launcher-armeabi-v7a-release` (ARMv7 Release APK)
  3. `nexora-launcher-universal-release` (Universal Release APK, opsional via input `build_universal`)
  4. `nexora-launcher-debug-apks` (Debug APK siap instalasi pengujian)
  5. `nexora-launcher-sha256sums` (`SHA256SUMS.txt`)
- **APK Release:** Belum dihasilkan di container web ini karena tidak tersedia Android SDK/JDK/Gradle. Jalankan workflow GitHub Actions di repositori Anda dengan secret `MICROSOFT_CLIENT_ID` dan keystore rilis (`NEXORA_KEYSTORE_BASE64`, `NEXORA_KEYSTORE_PASSWORD`, `NEXORA_KEY_ALIAS`, `NEXORA_KEY_PASSWORD`) untuk mendapatkan APK Release bertanda tangan.

---

## 3. Laporan Pengujian Perangkat Sebenarnya (Real Device Test Report)

**Status Keseluruhan:** `NOT YET EXECUTED` — belum ada perangkat Android fisik di lingkungan build ini. **Tidak ada hasil pengujian perangkat yang dikarang atau disimulasikan.**

| Test Case | Target Perangkat | Status | Catatan |
|---|---|---|---|
| Instalasi APK Debug & Release (ARM64) | Android 10+ (`arm64-v8a`) | `PENDING` | Jalankan setelah CI menghasilkan APK |
| Instalasi APK Debug & Release (ARMv7) | Android 5.0–10+ (`armeabi-v7a`) | `PENDING` | Uji batas RAM ≤ 2048 MB & Java 8/17 |
| Startup `MainActivity` & navigasi 5 tab | Android 10+ | `PENDING` | Verifikasi tidak ada crash di `logcat` |
| Login Microsoft OAuth Device Code & entitlement | Android 10+ | `PENDING` | Memerlukan Azure `MICROSOFT_CLIENT_ID` |
| Download & resume Minecraft Release + SHA-1 | Android 10+ | `PENDING` | Uji jeda & lanjutkan `.part` |
| `Test Engine Init` (semua `.so` & OpenJDK `LOADED`) | Android 10+ (`arm64-v8a`) | `PENDING` | Memerlukan paket `.so` + OpenJDK upstream |
| Launch Minecraft Java + rendering GL4ES / Zink | Android 10+ (`arm64-v8a`) | `PENDING` | Kriteria wajib sebelum proyek dinyatakan selesai |
| Audio OpenAL Soft (AAudio / OpenSL ES) | Android 10+ | `PENDING` | Verifikasi suara in-game |
| Kontrol sentuh, IME keyboard, mouse, scroll, edit layout | Android 10+ | `PENDING` | Uji mode landscape & fullscreen imersif |
| Instalasi Fabric / Quilt / Forge & mod Modrinth | Android 10+ | `PENDING` | Uji eksekusi mod & toggle `.disabled` |
| Crash report collector | Android 10+ | `PENDING` | Verifikasi file muncul di `crash-reports/` |
