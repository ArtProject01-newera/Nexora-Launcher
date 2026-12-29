const DEPENDENCY_ROWS = [
  {
    name: 'PojavLauncher / AngelAuraAmethyst',
    role: 'Upstream runtime bridge architecture',
    license: 'LGPL-3.0-only',
    arm64: 'Supported upstream',
    armv7: 'Limited upstream',
    status: 'Requires native .so build',
  },
  {
    name: 'LWJGL 3',
    role: 'Windowing, OpenGL & input bridge',
    license: 'BSD-3-Clause',
    arm64: 'Supported',
    armv7: 'Version-dependent',
    status: 'Requires native .so + JARs',
  },
  {
    name: 'GL4ES',
    role: 'OpenGL to GLES 2.0/3.0 translator',
    license: 'MIT',
    arm64: 'Supported',
    armv7: 'Supported',
    status: 'Profile wired in LwjglBridge',
  },
  {
    name: 'Mesa Zink',
    role: 'OpenGL over Vulkan driver',
    license: 'MIT',
    arm64: 'Supported (Vulkan 1.1+)',
    armv7: 'Not supported',
    status: 'Guarded by ARM64 check',
  },
  {
    name: 'OpenAL Soft',
    role: '3D game audio via OpenSL ES',
    license: 'LGPL-2.0-or-later',
    arm64: 'Supported',
    armv7: 'Supported',
    status: 'ALSOFT_DRIVERS wired',
  },
  {
    name: 'OpenJDK 8 / 17 / 21',
    role: 'Minecraft Java Edition runtimes',
    license: 'GPL-2.0 + Classpath',
    arm64: 'Java 8, 17, 21',
    armv7: 'Java 8 & 17 only',
    status: 'Guarded in JavaRuntimeManager',
  },
  {
    name: 'OkHttp 4.12 / Gson 2.11',
    role: 'HTTPS API & JSON parsing',
    license: 'Apache-2.0',
    arm64: 'Pure JVM / API 21+',
    armv7: 'Pure JVM / API 21+',
    status: 'Configured in Gradle',
  },
  {
    name: 'AndroidX Security Crypto',
    role: 'Encrypted token storage (API 23+)',
    license: 'Apache-2.0',
    arm64: 'API 23+ Keystore',
    armv7: 'API 23+ Keystore',
    status: 'Memory-only on API 21–22',
  },
];

export function AuditView() {
  return (
    <div className="nx-fade-in space-y-5">
      <div className="nx-glass flex flex-col justify-between gap-4 rounded-2xl p-5 sm:flex-row sm:items-center sm:p-6">
        <div className="flex flex-wrap items-center gap-5">
          <img
            src="/src/assets/images/nexora_logo_full.png"
            alt="NEXORA Launcher"
            referrerPolicy="no-referrer"
            className="h-auto w-40 shrink-0 object-contain sm:w-44"
          />
          <div>
            <h1 className="font-display text-2xl font-bold tracking-tight text-white">
              About NEXORA Launcher
            </h1>
            <p className="mt-0.5 text-xs text-slate-400">
              com.nexora.launcher · v0.1.0-alpha · Native Android Java, XML &amp; Gradle
            </p>
          </div>
        </div>
        <span className="font-mono text-xs text-purple-300">ARM64 &amp; ARMv7 Separate APKs</span>
      </div>

      {/* Auto-Detected Architecture & Separate APK Targets */}
      <section className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <div className="nx-panel rounded-2xl p-5">
          <h2 className="font-display text-base font-bold text-white">
            Device Architecture (Auto-Detected)
          </h2>
          <div className="mt-3 space-y-2 font-mono text-xs text-slate-300">
            <div className="flex justify-between border-b border-white/5 pb-1.5">
              <span className="text-slate-400">Runtime Environment</span>
              <span className="text-white">
                {typeof navigator !== 'undefined' ? navigator.platform || 'Unknown' : 'Server'}
              </span>
            </div>
            <div className="flex justify-between border-b border-white/5 pb-1.5">
              <span className="text-slate-400">Android Detection</span>
              <span className="text-purple-300">Build.SUPPORTED_ABIS (automatic)</span>
            </div>
            <div className="flex justify-between">
              <span className="text-slate-400">Manual ABI Selection</span>
              <span className="text-emerald-400">Disabled (locked per APK)</span>
            </div>
          </div>
        </div>

        <div className="nx-panel rounded-2xl p-5">
          <h2 className="font-display text-base font-bold text-white">
            4 Separate Debug &amp; Release APK Builds
          </h2>
          <div className="mt-3 space-y-2 font-mono text-xs">
            <div className="flex items-center justify-between rounded-xl border border-purple-500/20 bg-[#0B0E1A] px-3 py-1.5">
              <span className="text-white">NEXORA-ARM64-Debug.apk</span>
              <span className="text-sky-300">arm64 · debuggable</span>
            </div>
            <div className="flex items-center justify-between rounded-xl border border-purple-500/35 bg-[#0B0E1A] px-3 py-1.5">
              <span className="text-white">NEXORA-ARM64-Release.apk</span>
              <span className="text-purple-300">arm64 · R8 · signed</span>
            </div>
            <div className="flex items-center justify-between rounded-xl border border-purple-500/20 bg-[#0B0E1A] px-3 py-1.5">
              <span className="text-white">NEXORA-ARMv7-Debug.apk</span>
              <span className="text-sky-300">armv7 · debuggable</span>
            </div>
            <div className="flex items-center justify-between rounded-xl border border-purple-500/35 bg-[#0B0E1A] px-3 py-1.5">
              <span className="text-white">NEXORA-ARMv7-Release.apk</span>
              <span className="text-amber-300">armv7 · R8 · signed</span>
            </div>
          </div>
        </div>
      </section>

      {/* ABI Matrix Table */}
      <section className="nx-panel overflow-hidden rounded-2xl">
        <div className="border-b border-white/10 px-5 py-4">
          <h2 className="font-display text-base font-bold text-white">
            Dependency &amp; Native ABI Matrix
          </h2>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full min-w-[700px] border-collapse text-left text-sm">
            <thead>
              <tr className="border-b border-white/10 bg-[#0B0E1A]/80 text-xs font-medium text-slate-400">
                <th className="px-5 py-3">Component</th>
                <th className="px-4 py-3">License (SPDX)</th>
                <th className="px-4 py-3">arm64-v8a</th>
                <th className="px-4 py-3">armeabi-v7a</th>
                <th className="px-5 py-3">Current Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/5">
              {DEPENDENCY_ROWS.map((row) => (
                <tr key={row.name} className="hover:bg-[#191E36]/60">
                  <td className="px-5 py-3.5">
                    <p className="font-semibold text-white">{row.name}</p>
                    <p className="text-xs text-slate-500">{row.role}</p>
                  </td>
                  <td className="px-4 py-3.5 font-mono text-xs text-slate-300">{row.license}</td>
                  <td className="px-4 py-3.5 text-xs text-purple-300">{row.arm64}</td>
                  <td
                    className={`px-4 py-3.5 text-xs ${
                      row.armv7.includes('Not')
                        ? 'text-rose-400'
                        : row.armv7.includes('Limited') ||
                            row.armv7.includes('only') ||
                            row.armv7.includes('dependent')
                          ? 'text-amber-300'
                          : 'text-purple-300'
                    }`}
                  >
                    {row.armv7}
                  </td>
                  <td className="px-5 py-3.5 text-xs text-slate-300">{row.status}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      {/* Release Steps */}
      <section className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <div className="nx-panel rounded-2xl p-5">
          <h2 className="font-display text-base font-bold text-white">
            Microsoft OAuth Device Code Setup
          </h2>
          <ol className="mt-3.5 space-y-2 text-xs leading-relaxed text-slate-300">
            <li>1. Register a public client application in Microsoft Azure Portal (consumers tenant).</li>
            <li>
              2. Enable <code className="text-purple-300">Allow public client flows</code> for Device
              Code authentication.
            </li>
            <li>
              3. Grant delegated permissions <code className="text-purple-300">XboxLive.signin</code>{' '}
              and <code className="text-purple-300">offline_access</code>.
            </li>
            <li>
              4. Export <code className="text-purple-300">MICROSOFT_CLIENT_ID</code> in Gradle or
              GitHub Actions secrets — never hardcode it.
            </li>
          </ol>
        </div>

        <div className="nx-panel rounded-2xl p-5">
          <h2 className="font-display text-base font-bold text-white">
            Android Release APK Checklist
          </h2>
          <ol className="mt-3.5 space-y-2 text-xs leading-relaxed text-slate-300">
            <li>
              1. Place audited native <code className="text-slate-100">.so</code> binaries inside{' '}
              <code className="text-slate-100">src/arm64/jniLibs/arm64-v8a/</code> and{' '}
              <code className="text-slate-100">src/armv7/jniLibs/armeabi-v7a/</code>.
            </li>
            <li>
              2. Add <code className="text-slate-100">NEXORA_KEYSTORE_BASE64</code>,{' '}
              <code className="text-slate-100">NEXORA_KEYSTORE_PASSWORD</code>,{' '}
              <code className="text-slate-100">NEXORA_KEY_ALIAS</code>, and{' '}
              <code className="text-slate-100">NEXORA_KEY_PASSWORD</code> to GitHub Secrets.
            </li>
            <li>
              3. Run <code className="text-slate-100">android-release.yml</code> to build &amp;
              verify all 4 Debug/Release APKs (rejects debug keystore on Release).
            </li>
            <li>4. Install Debug APKs for testing or signed Release APKs for distribution.</li>
          </ol>
        </div>
      </section>
    </div>
  );
}
