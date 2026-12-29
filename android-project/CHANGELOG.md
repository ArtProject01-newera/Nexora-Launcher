# Changelog — NEXORA Launcher

Semua perubahan signifikan pada `com.nexora.launcher` dicatat di file ini.

## [0.1.0-alpha] — Final Audit & CI Release Pipeline

### Ditambahkan
- **Audit & Laporan Final:** `FINAL_AUDIT_REPORT.md` mencakup pemeriksaan seluruh 14 area wajib dan matriks pengujian perangkat nyata (berstatus `PENDING` hingga perangkat fisik diuji).
- **Build & Verify Release CI (`.github/workflows/android-release.yml`):**
  - Pipeline tunggal tanpa build duplikat untuk menghasilkan **ARM64 (`arm64-v8a`)**, **ARMv7 (`armeabi-v7a`)**, dan **Universal APK** (Debug + Release).
  - Verifikasi otomatis `scripts/verify-native-artifacts.sh`, secret scan yang diperluas, `gradle testDebugUnitTest`, `aapt2 dump badging`, `apksigner verify` (saat keystore tersedia), pembuatan `SHA256SUMS.txt`, dan publikasi GitHub Release otomatis pada tag `v*`.
- **Android Manifest:** `<uses-feature android:name="android.hardware.microphone" android:required="false" />` agar perangkat tanpa mikrofon tidak terfilter keluar.
- **Dashboard Pre-Launch Guard:** Pemeriksaan `InstalledVersionStore.isInstalled(versionId)` sebelum memulai engine launcher.

### Diperbaiki (Audit Runtime & Keamanan)
- **`MicrosoftAuthManager.java`:**
  - Menerapkan backoff `+5000ms` saat Microsoft mengembalikan `slow_down` (sesuai RFC 8628).
  - Mencegah penghapusan sesi/refresh token akibat error server sementara (`HTTP 5xx`); sign-out otomatis hanya saat `HTTP 400/401`.
  - Menambahkan validasi null JSON & pemeriksaan field `id`/`name` profil Minecraft (menghindari `NullPointerException` untuk akun Game Pass tanpa profil Java).
- **`RendererProfileManager.java`:**
  - Memperbaiki nilai `POJAV_RENDERER` untuk `ANGLE` dari `vulkan_zink` menjadi `opengles3_desktopgl_angle_vulkan`.
- **`SettingsFragment.java` & Web Studio `ControlsConfigView.tsx`:**
  - Menyelaraskan batas RAM maksimum `armeabi-v7a` menjadi `2048 MB` agar konsisten dengan `GameEnvironmentBuilder.clampRamForAbi`.
- **`ResumableDownloader.java`:**
  - Mencegah rekursi tak terbatas jika server terus mengembalikan `HTTP 416` setelah file `.part` dihapus (dibatasi 1 kali retry bersih).
- **`MinecraftInstaller.java` & `ModLoaderInstaller.java`:**
  - Menambahkan pemeriksaan *canonical path confinement* untuk mencegah *path traversal* dari metadata JSON upstream.
  - Menambahkan OkHttp network interceptor pada `ModLoaderInstaller` agar seluruh redirect tetap di host HTTPS resmi.
  - Menambahkan null check pada `promos` Forge.
- **`ContentManager.java`:**
  - Mengunduh konten Modrinth ke file sementara `.part` terlebih dahulu dan memverifikasi SHA-512 sebelum *atomic rename*.
  - Menambahkan OkHttp network interceptor agar seluruh redirect tetap di host Modrinth resmi.
- **`OpenJdkRuntimeInstaller.java`:**
  - Menambahkan OkHttp network interceptor yang memblokir redirect *downgrade* dari HTTPS ke HTTP.
  - Menangani izin eksekusi untuk entri arsip yang diawali `bin/` (tanpa leading slash).
- **`CrashReportCollector.java`:**
  - Memastikan direktori `crash-reports/` dibuat (`mkdirs()`) sebelum menulis laporan crash.
- **`GameplayActivity.java`:**
  - Menerapkan `mouseSensitivity`, `scrollSensitivity`, dan `invertY` secara eksplisit saat `onCreate()`.
  - Mengganti `toggleSoftInput(SHOW_FORCED)` yang usang dengan `showSoftInput`/`hideSoftInputFromWindow` dan menutup keyboard otomatis pada `onPause()`.
- **`app/build.gradle`:**
  - Meng-escape `MICROSOFT_CLIENT_ID` sebelum disisipkan ke `buildConfigField`.
  - Membatasi `ndk.abiFilters` ke `arm64-v8a` dan `armeabi-v7a` saat `-Pnexora.enableNdk=true`.

### Fitur Sebelumnya dalam Rilis Ini
- Sistem kontrol layar sentuh skema v2 (joystick analog, jump, toggle sneak/sprint, inventory, keyboard virtual IME, mouse & kursor virtual, scroll dua jari & tombol, touch free-look, sensitivitas & invert-Y, mode editor tata letak `nexora_controls.json`, mode landscape fullscreen imersif).
- Version Manager resmi Mojang (Release & Snapshot, download resumable `.part`, verifikasi SHA-1, evaluasi rule Android/Linux, logging config).
- Installer mod loader resmi Fabric, Quilt, dan Forge + manajemen Mods, Resource Packs, dan Shader Packs (Modrinth SHA-512).
- Arsitektur engine Stage 2 (`AbiDetector`, `JavaRuntimeManager`, `OpenJdkRuntimeInstaller`, `NativeLibraryLoader`, `GameEnvironmentBuilder`, `OpenAlAudioConfigurator`, `PojavCompatibleEngineProvider`).
- Struktur project Android Java/XML/Gradle Stage 1 dengan navigasi Fragment native dan adaptive icon.
