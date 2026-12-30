# NEXORA Launcher — Attribution & Third-Party Notices

Developer: NEXORA Team  
Package: `com.nexora.launcher`

This project preserves open-source attributions and license obligations for all referenced and bundled engines, runtimes, and libraries:

- **PojavLauncher / AngelAuraMC Amethyst-Android** — LGPL-3.0-only (reference architecture, native libraries, and runtime bridge specification)
- **ZalithLauncher2Plus** (https://github.com/Star1xr/ZalithLauncher2Plus) — GPL-3.0-only (UX, instance management, account customization, and renderer workflow reference; any redistributed GPL-3.0 derivative code must preserve copyright notices and provide full corresponding source code under GPL-3.0)
- **AngelAuraMC Android OpenJDK Builds (Java 8, 17, 21, 25)** — GPL-2.0 with Classpath Exception
- **Eclipse Temurin / OpenJDK** — GPL-2.0 with Classpath Exception
- **CacioCavallo (1.10-androidnw & 1.18-tta)** — GPL-2.0 with Classpath Exception
- **LWJGL 3 (Lightweight Java Game Library 3.3.3)** — BSD-3-Clause
- **JNA (Java Native Access 5.17.0)** — Apache-2.0 / LGPL-2.1-or-later
- **GL4ES** by ptitSeb — MIT License
- **LTW (LibGL Thin Wrapper)** — LGPL-2.1-or-later (optional OpenGL ES 3.x translator; native `.so` not bundled until built and verified)
- **MobileGlues** — LGPL-2.1-or-later (optional ARM64 OpenGL ES 3.x desktop translator; native `.so` not bundled until built and verified)
- **Mesa / OSMesa / Zink** — MIT License
- **OpenAL Soft** — LGPL-2.0-or-later
- **FreeType** — FTL / GPL-2.0-or-later
- **NanoVG / stb / tinyfd** — zlib / MIT / Public Domain
- **Launcher Support Helpers** (`MioLibPatcher`, `arc_dns_injector`, `forge_installer`, `lwjgl2_methods_injector`, `methods_injector_agent`, Log4j security XMLs) — respective upstream open-source licenses
- **OkHttp & Gson** — Apache-2.0 License
- **Apache Commons Compress** — Apache-2.0 License
- **Tukaani XZ for Java** — Public Domain / 0BSD
- **AndroidX & Material Components** — Apache-2.0 License

Note on native launch bridge: `libpojavexec.so` is NOT redistributed as an unverified binary placeholder. When required, it must be compiled from audited upstream PojavLauncher C/JNI sources via Android NDK under LGPL-3.0-only compliance.

Minecraft is a trademark of Mojang AB / Microsoft Corporation. NEXORA Launcher is an independent launcher project and does not redistribute Minecraft `client.jar`, game assets, or copyrighted Mojang binaries. Users must authenticate with an official Microsoft account that owns Minecraft: Java Edition (or use offline mode strictly for local single-player).

