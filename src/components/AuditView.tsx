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
    <div className="space-y-8">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-100">
          License, ABI &amp; Security Audit
        </h1>
        <p className="mt-1 text-sm text-slate-400">
          Transparent status of open-source licenses, ARM64 vs ARMv7 support, and mandatory release
          prerequisites.
        </p>
      </div>

      {/* ABI Matrix Table */}
      <section className="overflow-hidden rounded-xl border border-[#1F2A38] bg-[#111720]">
        <div className="border-b border-[#1F2A38] px-6 py-4">
          <h2 className="text-base font-semibold text-slate-100">
            Dependency &amp; Native ABI Matrix
          </h2>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full min-w-[720px] border-collapse text-left text-sm">
            <thead>
              <tr className="border-b border-[#1F2A38] bg-[#0B0F14]/60 text-xs font-medium text-slate-400">
                <th className="px-6 py-3">Component</th>
                <th className="px-4 py-3">License (SPDX)</th>
                <th className="px-4 py-3">arm64-v8a</th>
                <th className="px-4 py-3">armeabi-v7a</th>
                <th className="px-6 py-3">Current Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#1F2A38]">
              {DEPENDENCY_ROWS.map((row) => (
                <tr key={row.name} className="hover:bg-[#161F2B]/50">
                  <td className="px-6 py-3.5">
                    <p className="font-medium text-slate-100">{row.name}</p>
                    <p className="text-xs text-slate-500">{row.role}</p>
                  </td>
                  <td className="px-4 py-3.5 font-mono text-xs text-slate-300">{row.license}</td>
                  <td className="px-4 py-3.5 text-xs text-emerald-400">{row.arm64}</td>
                  <td
                    className={`px-4 py-3.5 text-xs ${
                      row.armv7.includes('Not')
                        ? 'text-rose-400'
                        : row.armv7.includes('Limited') || row.armv7.includes('only') || row.armv7.includes('dependent')
                          ? 'text-amber-400'
                          : 'text-emerald-400'
                    }`}
                  >
                    {row.armv7}
                  </td>
                  <td className="px-6 py-3.5 text-xs text-slate-300">{row.status}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      {/* Release Steps */}
      <section className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <div className="rounded-xl border border-[#1F2A38] bg-[#111720] p-6">
          <h2 className="text-base font-semibold text-slate-100">
            Microsoft OAuth Device Code Setup
          </h2>
          <ol className="mt-4 space-y-2.5 text-sm text-slate-300">
            <li>1. Register a public client application in Microsoft Azure Portal (consumers tenant).</li>
            <li>2. Enable <code className="text-xs text-emerald-400">Allow public client flows</code> for Device Code authentication.</li>
            <li>3. Grant delegated permission <code className="text-xs text-emerald-400">XboxLive.signin</code> and <code className="text-xs text-emerald-400">offline_access</code>.</li>
            <li>4. Export <code className="text-xs text-emerald-400">MICROSOFT_CLIENT_ID</code> in your Gradle / GitHub Actions secrets — never hardcode it.</li>
          </ol>
        </div>

        <div className="rounded-xl border border-[#1F2A38] bg-[#111720] p-6">
          <h2 className="text-base font-semibold text-slate-100">
            Required Steps Before Claiming Completion
          </h2>
          <ol className="mt-4 space-y-2.5 text-sm text-slate-300">
            <li>1. Place audited <code className="text-xs text-slate-200">libpojavexec.so</code>, LWJGL3, GL4ES, and OpenAL Soft binaries in <code className="text-xs text-slate-200">jniLibs/&lt;abi&gt;/</code>.</li>
            <li>2. Run GitHub Actions (<code className="text-xs text-slate-200">android-release.yml</code>) to build ARM64, ARMv7, and Universal Release APKs and audit ELF ABIs.</li>
            <li>3. Install the signed Release APK onto a real Android 10+ device.</li>
            <li>4. Sign in with an official owning Microsoft account and launch Minecraft Java Edition to the title screen with audio and OpenGL verified.</li>
          </ol>
        </div>
      </section>
    </div>
  );
}
