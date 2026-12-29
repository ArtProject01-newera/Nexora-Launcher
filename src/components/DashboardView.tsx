import { ArrowRight, Download, RefreshCw } from 'lucide-react';
import type { MojangManifest, ProjectFileEntry } from '../types';

interface DashboardViewProps {
  manifest: MojangManifest | null;
  manifestLoading: boolean;
  manifestError: string | null;
  onRefreshManifest: () => void;
  projectFiles: ProjectFileEntry[];
  onNavigate: (tab: 'versions' | 'mods' | 'controls' | 'source' | 'audit') => void;
  onExportZip: () => void;
}

export function DashboardView({
  manifest,
  manifestLoading,
  manifestError,
  onRefreshManifest,
  projectFiles,
  onNavigate,
  onExportZip,
}: DashboardViewProps) {
  const releaseCount = manifest ? manifest.versions.filter((v) => v.type === 'release').length : 0;
  const javaFiles = projectFiles.filter((f) => f.language === 'java').length;
  const xmlFiles = projectFiles.filter((f) => f.language === 'xml').length;

  return (
    <div className="space-y-8">
      {/* Hero Banner */}
      <section className="relative overflow-hidden rounded-xl border border-[#1F2A38] bg-[#111720]">
        <img
          src="/src/assets/images/nexora_hero_banner_1798568818811.jpg"
          alt="NEXORA voxel mountain twilight backdrop"
          referrerPolicy="no-referrer"
          className="h-72 w-full object-cover object-center sm:h-80"
        />
        <div className="absolute inset-0 bg-gradient-to-r from-[#0B0F14]/95 via-[#0B0F14]/75 to-[#0B0F14]/35" />
        <div className="absolute inset-0 flex flex-col justify-end p-6 sm:p-8 lg:p-10">
          <div className="max-w-2xl">
            <p className="text-xs font-medium text-emerald-400">
              com.nexora.launcher · Android Java / XML / Gradle · NEXORA Team
            </p>
            <h1 className="mt-2 text-balance text-3xl font-bold tracking-tight text-slate-100 sm:text-4xl">
              NEXORA Launcher Studio
            </h1>
            <p className="mt-3 max-w-xl text-sm leading-relaxed text-slate-300">
              Manage official Minecraft Java Edition metadata, inspect Fabric, Quilt, and Forge
              compatibility, configure touchscreen controls, and export the native Android Gradle
              source project for ARM64 and ARMv7 builds.
            </p>
            <div className="mt-6 flex flex-wrap items-center gap-3">
              <button
                type="button"
                onClick={onExportZip}
                className="inline-flex min-h-[42px] items-center gap-2 whitespace-nowrap rounded-lg bg-emerald-500 px-5 py-2.5 text-sm font-semibold text-slate-950 transition-colors hover:bg-emerald-400 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-emerald-400"
              >
                <Download className="h-4 w-4 shrink-0" />
                Download Android Source
              </button>
              <button
                type="button"
                onClick={() => onNavigate('versions')}
                className="inline-flex min-h-[42px] items-center gap-2 whitespace-nowrap rounded-lg border border-slate-600/70 bg-[#0B0F14]/75 px-4 py-2.5 text-sm font-medium text-slate-100 backdrop-blur-sm transition-colors hover:border-slate-400 hover:bg-[#161F2B] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-emerald-400"
              >
                Browse Official Versions
                <ArrowRight className="h-4 w-4 shrink-0" />
              </button>
            </div>
          </div>
        </div>
      </section>

      {/* Honest Metrics Row (Real live values only) */}
      <section className="grid grid-cols-1 gap-px overflow-hidden rounded-xl border border-[#1F2A38] bg-[#1F2A38] sm:grid-cols-2 lg:grid-cols-4">
        <div className="bg-[#111720] p-5">
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-slate-400">Latest Official Release</span>
            <button
              type="button"
              onClick={onRefreshManifest}
              disabled={manifestLoading}
              aria-label="Refresh Mojang manifest"
              className="text-slate-400 transition-colors hover:text-emerald-400 disabled:opacity-50"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${manifestLoading ? 'animate-spin' : ''}`} />
            </button>
          </div>
          <p className="mt-2 font-mono text-2xl font-semibold tabular-nums text-slate-100">
            {manifestError ? 'Offline' : manifest ? manifest.latest.release : '—'}
          </p>
          <p className="mt-1 text-xs text-slate-500">
            {manifestError
              ? 'Mojang API unreachable'
              : manifest
                ? `Snapshot ${manifest.latest.snapshot}`
                : 'Fetching from piston-meta.mojang.com'}
          </p>
        </div>

        <div className="bg-[#111720] p-5">
          <span className="text-xs font-medium text-slate-400">Manifest Entries</span>
          <p className="mt-2 font-mono text-2xl font-semibold tabular-nums text-slate-100">
            {manifest ? manifest.versions.length : '—'}
          </p>
          <p className="mt-1 text-xs tabular-nums text-slate-500">
            {manifest ? `${releaseCount} full releases · live feed` : 'Official Mojang v2 JSON'}
          </p>
        </div>

        <div className="bg-[#111720] p-5">
          <span className="text-xs font-medium text-slate-400">Android Project Files</span>
          <p className="mt-2 font-mono text-2xl font-semibold tabular-nums text-slate-100">
            {projectFiles.length || '—'}
          </p>
          <p className="mt-1 text-xs tabular-nums text-slate-500">
            {javaFiles} Java classes · {xmlFiles} XML files
          </p>
        </div>

        <div className="bg-[#111720] p-5">
          <span className="text-xs font-medium text-slate-400">Target Release Status</span>
          <p className="mt-2 font-display text-xl font-semibold text-amber-400">
            Scaffold Ready
          </p>
          <p className="mt-1 text-xs text-slate-500">
            Pending native JRE, APK build &amp; device test
          </p>
        </div>
      </section>

      {/* Split Feature Summary */}
      <section className="grid grid-cols-1 items-stretch gap-6 lg:grid-cols-12">
        <div className="flex flex-col justify-between rounded-xl border border-[#1F2A38] bg-[#111720] p-6 lg:col-span-7">
          <div>
            <h2 className="text-lg font-semibold text-slate-100">
              Honest Verification Checklist
            </h2>
            <p className="mt-1 text-sm text-slate-400">
              This browser preview never simulates Minecraft gameplay, accounts, or APKs. Review
              what is live now versus what requires the Android SDK and physical hardware.
            </p>
            <div className="mt-5 divide-y divide-[#1F2A38] border-t border-[#1F2A38]">
              {[
                {
                  title: 'Official Mojang, Fabric, Quilt, Forge & Modrinth APIs',
                  state: 'Live in Studio',
                  tone: 'text-emerald-400',
                },
                {
                  title: 'Native Android Fragments (Dashboard, Versions, Account, Settings, Files)',
                  state: 'Static Verified',
                  tone: 'text-emerald-400',
                },
                {
                  title: 'Stage 2 Engine Layer (ABI, OpenJDK, LWJGL, OpenGL, OpenAL, Native Loader)',
                  state: 'Source Implemented',
                  tone: 'text-emerald-400',
                },
                {
                  title: 'Installable ARM64 / ARMv7 / Universal APK Build (Gradle 8.7 + CI)',
                  state: 'Run in Android SDK / CI',
                  tone: 'text-amber-400',
                },
                {
                  title: 'Upstream .so Binaries (libpojavexec, liblwjgl, libgl4es, libopenal, libjvm)',
                  state: 'Not Bundled Yet',
                  tone: 'text-amber-400',
                },
                {
                  title: 'Engine Init Test & Minecraft Java Launch on Physical Android 10+',
                  state: 'Not Yet Verified',
                  tone: 'text-rose-400',
                },
              ].map((row) => (
                <div
                  key={row.title}
                  className="flex flex-col justify-between gap-1 py-3 sm:flex-row sm:items-center sm:gap-4"
                >
                  <span className="text-sm text-slate-200">{row.title}</span>
                  <span className={`shrink-0 whitespace-nowrap text-xs font-medium ${row.tone}`}>
                    {row.state}
                  </span>
                </div>
              ))}
            </div>
          </div>

          <div className="mt-5 flex flex-wrap items-center gap-4 border-t border-[#1F2A38] pt-4 text-xs">
            <button
              type="button"
              onClick={() => onNavigate('audit')}
              className="font-medium text-emerald-400 hover:text-emerald-300"
            >
              View License &amp; ABI Audit →
            </button>
            <button
              type="button"
              onClick={() => onNavigate('source')}
              className="font-medium text-slate-300 hover:text-slate-100"
            >
              Inspect Android Java Source →
            </button>
          </div>
        </div>

        <div className="flex flex-col overflow-hidden rounded-xl border border-[#1F2A38] bg-[#111720] lg:col-span-5">
          <div className="relative h-48 overflow-hidden bg-[#0B0F14]">
            <img
              src="/src/assets/images/nexora_shader_preview_1798568819192.jpg"
              alt="Obsidian voxel glass blocks with subtle emerald light refraction"
              referrerPolicy="no-referrer"
              className="h-full w-full object-cover"
            />
            <div className="absolute inset-0 bg-gradient-to-t from-[#111720] via-transparent to-transparent" />
          </div>
          <div className="flex flex-1 flex-col justify-between p-6">
            <div>
              <h2 className="text-lg font-semibold text-slate-100">
                Microsoft Account Security
              </h2>
              <p className="mt-2 text-sm leading-relaxed text-slate-400">
                The Android project uses official Microsoft OAuth 2.0 Device Code flow inside{' '}
                <code className="text-xs text-emerald-400">MicrosoftAuthManager.java</code> —
                never requesting or storing passwords. Tokens stay in Android Keystore encrypted
                storage on API 23+ devices.
              </p>
            </div>
            <div className="mt-5 flex flex-wrap gap-3">
              <button
                type="button"
                onClick={() => onNavigate('mods')}
                className="inline-flex min-h-[40px] items-center gap-2 whitespace-nowrap rounded-lg border border-[#1F2A38] bg-[#161F2B] px-4 py-2 text-sm font-medium text-slate-100 transition-colors hover:border-slate-500"
              >
                Explore Modrinth
              </button>
              <button
                type="button"
                onClick={() => onNavigate('controls')}
                className="inline-flex min-h-[40px] items-center gap-2 whitespace-nowrap rounded-lg border border-[#1F2A38] bg-transparent px-4 py-2 text-sm font-medium text-slate-300 transition-colors hover:border-slate-500 hover:text-slate-100"
              >
                Control Layout Editor
              </button>
            </div>
          </div>
        </div>
      </section>
    </div>
  );
}
