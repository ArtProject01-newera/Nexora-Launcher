import { CheckCircle2, Download, RefreshCw, ShieldCheck } from 'lucide-react';
import type { ComponentStatusResponse, MojangManifest } from '../types';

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
    name: 'ZalithLauncher2Plus',
    role: 'UX, instance & renderer feature reference',
    license: 'GPL-3.0-only',
    arm64: 'Reference architecture',
    armv7: 'Reference architecture',
    status: 'Attribution preserved in NOTICE.md',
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
    name: 'LTW (LibGL Thin Wrapper)',
    role: 'Lightweight OpenGL ES 3.x translator',
    license: 'LGPL-2.1-or-later',
    arm64: 'Supported upstream (GLES 3.0+)',
    armv7: 'GLES 3.0+ (driver-dependent)',
    status: 'Requires native .so build',
  },
  {
    name: 'MobileGlues',
    role: 'OpenGL ES 3.x desktop GL translator',
    license: 'LGPL-2.1-or-later',
    arm64: 'Supported upstream (GLES 3.0+)',
    armv7: 'Not supported',
    status: 'Requires native .so build',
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

interface AuditViewProps {
  manifest: MojangManifest | null;
  manifestLoading: boolean;
  onRefreshManifest: () => void;
  componentStatus: ComponentStatusResponse | null;
  onExportZip: () => void;
}

export function AuditView({
  manifest,
  manifestLoading,
  onRefreshManifest,
  componentStatus,
  onExportZip,
}: AuditViewProps) {
  const supported = componentStatus?.components.filter((c) => c.supportedOnAbi) ?? [];
  const availableCount = supported.filter((c) => c.available).length;

  return (
    <div className="nx-fade-in space-y-4">
      {/* Hero Brand Card */}
      <section className="nx-glass flex flex-col justify-between gap-5 rounded-2xl p-6 sm:flex-row sm:items-center">
        <div className="flex flex-wrap items-center gap-5">
          <img
            src="/src/assets/images/nexora_logo_full.png"
            alt="NEXORA Launcher"
            referrerPolicy="no-referrer"
            className="h-auto w-40 shrink-0 object-contain sm:w-48"
          />
          <div>
            <h1 className="font-display text-2xl font-extrabold tracking-tight text-white">
              About NEXORA Launcher
            </h1>
            <p className="mt-1 text-xs text-slate-400">
              com.nexora.launcher · v0.1.0-alpha · Native Android Java, XML, C/CMake &amp; Gradle
            </p>
            <p className="mt-2 inline-flex items-center gap-1.5 font-mono text-xs text-emerald-400">
              <CheckCircle2 className="h-3.5 w-3.5" />
              Separate ARM64, ARMv7 &amp; Universal APK flavors
            </p>
          </div>
        </div>

        <div className="flex shrink-0 flex-wrap gap-2.5">
          <button
            type="button"
            onClick={onRefreshManifest}
            disabled={manifestLoading}
            className="inline-flex min-h-[40px] items-center gap-2 rounded-xl border border-white/15 bg-[#151a31] px-4 text-xs font-semibold text-slate-200 hover:border-purple-400/50 disabled:opacity-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${manifestLoading ? 'animate-spin' : ''}`} />
            Check Updates
          </button>
          <button
            type="button"
            onClick={onExportZip}
            className="nx-play-btn inline-flex min-h-[40px] items-center gap-2 rounded-xl px-4 text-xs font-bold text-white"
          >
            <Download className="h-3.5 w-3.5" />
            Export Source
          </button>
        </div>
      </section>

      {/* Build & Live Component Info */}
      <section className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <div className="nx-panel rounded-2xl p-5">
          <h2 className="font-display text-sm font-bold text-white">Build &amp; Update Status</h2>
          <dl className="mt-3 divide-y divide-white/[0.06] font-mono text-xs">
            <div className="flex justify-between py-2.5">
              <dt className="text-slate-400">NEXORA Version</dt>
              <dd className="text-white">v0.1.0-alpha (code 100)</dd>
            </div>
            <div className="flex justify-between py-2.5">
              <dt className="text-slate-400">Latest Mojang Release</dt>
              <dd className="nx-tabular text-purple-300">{manifest?.latest.release ?? 'Not synced'}</dd>
            </div>
            <div className="flex justify-between py-2.5">
              <dt className="text-slate-400">Latest Snapshot</dt>
              <dd className="nx-tabular text-slate-200">{manifest?.latest.snapshot ?? '—'}</dd>
            </div>
            <div className="flex justify-between py-2.5">
              <dt className="text-slate-400">Local Runtime Scan</dt>
              <dd className="nx-tabular text-white">
                {componentStatus ? `${availableCount}/${supported.length} (${componentStatus.abi})` : 'Pending'}
              </dd>
            </div>
            <div className="flex justify-between py-2.5">
              <dt className="text-slate-400">Platform Environment</dt>
              <dd className="text-slate-300">
                {typeof navigator !== 'undefined' ? navigator.platform || 'Web' : 'Server'}
              </dd>
            </div>
          </dl>
        </div>

        <div className="nx-panel rounded-2xl p-5">
          <h2 className="font-display text-sm font-bold text-white">APK Build Targets</h2>
          <div className="mt-3 space-y-2 font-mono text-xs">
            {[
              ['NEXORA-ARM64-Debug.apk', 'arm64-v8a · debuggable', 'text-sky-300'],
              ['NEXORA-ARM64-Release.apk', 'arm64-v8a · R8 · signed', 'text-purple-300'],
              ['NEXORA-ARMv7-Debug.apk', 'armeabi-v7a · debuggable', 'text-sky-300'],
              ['NEXORA-ARMv7-Release.apk', 'armeabi-v7a · R8 · signed', 'text-amber-300'],
              ['NEXORA-Universal-Release.apk', 'arm64 + armv7 · runtime ABI', 'text-emerald-300'],
            ].map(([name, meta, tone]) => (
              <div
                key={name}
                className="flex items-center justify-between gap-2 rounded-xl border border-white/[0.08] bg-[#0b0e1e] px-3.5 py-2"
              >
                <span className="truncate text-white">{name}</span>
                <span className={`shrink-0 ${tone}`}>{meta}</span>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* Open-Source Licenses & ABI Matrix */}
      <section className="nx-panel overflow-hidden rounded-2xl">
        <div className="flex items-center justify-between border-b border-white/[0.08] px-5 py-4">
          <h2 className="font-display text-sm font-bold text-white">
            Open-Source Licenses &amp; Native ABI Matrix
          </h2>
          <ShieldCheck className="h-4 w-4 text-purple-400" />
        </div>
        <div className="overflow-x-auto">
          <table className="w-full min-w-[700px] border-collapse text-left text-sm">
            <thead>
              <tr className="border-b border-white/10 bg-[#0b0e1e] text-xs font-medium text-slate-400">
                <th className="px-5 py-3">Component</th>
                <th className="px-4 py-3">License (SPDX)</th>
                <th className="px-4 py-3">arm64-v8a</th>
                <th className="px-4 py-3">armeabi-v7a</th>
                <th className="px-5 py-3">Integration Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/[0.06]">
              {DEPENDENCY_ROWS.map((row) => (
                <tr key={row.name} className="hover:bg-white/[0.025]">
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

      {/* Setup Guides */}
      <section className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <div className="nx-panel rounded-2xl p-5">
          <h2 className="font-display text-sm font-bold text-white">
            Microsoft OAuth Device Code Setup
          </h2>
          <ol className="mt-3 space-y-2 text-xs leading-relaxed text-slate-300">
            <li>1. Register a public client app in Microsoft Azure Portal (consumers tenant).</li>
            <li>
              2. Enable <code className="text-purple-300">Allow public client flows</code> for Device
              Code authentication.
            </li>
            <li>
              3. Grant delegated scopes <code className="text-purple-300">XboxLive.signin</code> and{' '}
              <code className="text-purple-300">offline_access</code>.
            </li>
            <li>
              4. Pass <code className="text-purple-300">MICROSOFT_CLIENT_ID</code> via Gradle or
              GitHub Actions secrets — never commit secrets.
            </li>
          </ol>
        </div>

        <div className="nx-panel rounded-2xl p-5">
          <h2 className="font-display text-sm font-bold text-white">
            Android Release APK Checklist
          </h2>
          <ol className="mt-3 space-y-2 text-xs leading-relaxed text-slate-300">
            <li>
              1. Place audited <code className="text-slate-100">.so</code> binaries inside{' '}
              <code className="text-slate-100">src/arm64/jniLibs/arm64-v8a/</code> and{' '}
              <code className="text-slate-100">src/armv7/jniLibs/armeabi-v7a/</code>.
            </li>
            <li>
              2. Configure <code className="text-slate-100">NEXORA_KEYSTORE_BASE64</code>,{' '}
              <code className="text-slate-100">NEXORA_KEYSTORE_PASSWORD</code>,{' '}
              <code className="text-slate-100">NEXORA_KEY_ALIAS</code>, and{' '}
              <code className="text-slate-100">NEXORA_KEY_PASSWORD</code> in GitHub Secrets.
            </li>
            <li>
              3. Run <code className="text-slate-100">android-release.yml</code> to build and verify
              all flavors (rejects debug keystore on Release).
            </li>
            <li>4. Install Debug APKs for testing or signed Release APKs for distribution.</li>
          </ol>
        </div>
      </section>
    </div>
  );
}
