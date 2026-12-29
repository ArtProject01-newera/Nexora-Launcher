import { useCallback, useEffect, useState } from 'react';
import {
  AlertCircle,
  Box,
  CheckCircle2,
  Coffee,
  Download,
  FolderCog,
  Info,
  Loader2,
  Monitor,
  Puzzle,
  RefreshCw,
  Rocket,
} from 'lucide-react';
import type { ComponentStatusItem, ComponentStatusResponse } from '../types';

interface InstallerViewProps {
  onExportZip: () => void;
}

function ComponentIcon({ id }: { id: string }) {
  if (id === 'java_8' || id === 'java_17' || id === 'java_21' || id === 'java_25') {
    const color =
      id === 'java_8'
        ? 'text-sky-400'
        : id === 'java_17'
          ? 'text-cyan-300'
          : id === 'java_21'
            ? 'text-amber-300'
            : 'text-orange-400';
    return <Coffee className={`h-6 w-6 shrink-0 ${color}`} />;
  }
  if (id === 'caciocavallo') {
    return <Monitor className="h-6 w-6 shrink-0 text-amber-300" />;
  }
  if (id === 'lwjgl') {
    return <Box className="h-6 w-6 shrink-0 text-purple-400" />;
  }
  if (id === 'jna') {
    return <Puzzle className="h-6 w-6 shrink-0 text-fuchsia-300" />;
  }
  if (id === 'native_libs') {
    return <FolderCog className="h-6 w-6 shrink-0 text-amber-400" />;
  }
  return <Rocket className="h-6 w-6 shrink-0 text-purple-300" />;
}

export function InstallerView({ onExportZip }: InstallerViewProps) {
  const [data, setData] = useState<ComponentStatusResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const inspectComponents = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch('/api/components/status');
      if (!res.ok) {
        throw new Error(`HTTP ${res.status}`);
      }
      const payload = (await res.json()) as ComponentStatusResponse;
      setData(payload);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    inspectComponents();
  }, [inspectComponents]);

  const detectedAbi = data?.abi ?? 'arm64-v8a';

  const components: ComponentStatusItem[] = data?.components ?? [];
  const missingCount = data?.missingMandatory.length ?? 0;
  const availableCount = components.filter((c) => c.supportedOnAbi && c.available).length;
  const totalCount = components.filter((c) => c.supportedOnAbi).length || 9;
  const overallPercent =
    components.length === 0
      ? 0
      : Math.round(
          (components.filter((c) => c.status === 'installed').length / totalCount) * 100
        );

  // Strictly honest: PASANG stays disabled unless ALL mandatory local packages actually exist
  const canInstall = Boolean(data?.canInstall);

  const statusSubtitle = loading
    ? 'Memeriksa paket komponen lokal di assets/components/...'
    : error
      ? `Gagal memeriksa paket lokal: ${error}`
      : missingCount > 0
        ? `File wajib belum lengkap (${missingCount} arsip belum tersedia). Ekstraksi berjalan di APK Android.`
        : canInstall
          ? 'Semua paket lokal tersedia. Ekstraksi dan verifikasi SHA-256 dijalankan di perangkat Android.'
          : 'Tidak ada paket lokal yang siap dipasang.';

  return (
    <div className="nx-fade-in flex flex-col gap-3.5">
      {/* Header matching reference image */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-purple-500/40 bg-purple-600/20 text-purple-400">
            <Box className="h-6 w-6" />
          </div>
          <div>
            <h1 className="font-display text-xl font-extrabold tracking-tight sm:text-2xl">
              <span className="text-purple-400">NEXORA</span>{' '}
              <span className="text-white">Component Installer</span>
            </h1>
            <p className="text-xs text-slate-400 sm:text-[13px]">
              Pasang komponen penting agar Minecraft Java dapat berjalan dengan optimal.
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => inspectComponents()}
            disabled={loading}
            className="inline-flex h-9 items-center gap-1.5 rounded-xl border border-purple-500/35 bg-[#12162B] px-3.5 text-xs font-medium text-slate-200 transition-colors hover:border-purple-400/70 hover:text-white disabled:opacity-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
            Periksa Ulang
          </button>
        </div>
      </div>

      {/* Main Landscape Split: Left Component List + Right Artwork & Informasi */}
      <div className="grid grid-cols-1 gap-3.5 lg:grid-cols-12">
        {/* Left: 9 Components List */}
        <section className="overflow-hidden rounded-2xl border border-purple-500/35 bg-[#101426]/85 backdrop-blur-md lg:col-span-8">
          <div className="divide-y divide-white/[0.08]">
            {loading && components.length === 0 ? (
              <div className="flex items-center justify-center gap-2.5 py-16 text-sm text-slate-300">
                <Loader2 className="h-5 w-5 animate-spin text-purple-400" />
                Memindai direktori assets/components/...
              </div>
            ) : (
              components.map((comp) => {
                const isInstalled = comp.status === 'installed';
                const isInstalling = comp.status === 'installing';
                const isFailed = comp.status === 'failed';

                return (
                  <div
                    key={comp.id}
                    className="flex items-center justify-between gap-3 px-4 py-2.5 transition-colors hover:bg-white/[0.025]"
                  >
                    <div className="flex min-w-0 items-center gap-3.5">
                      <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-white/[0.04]">
                        <ComponentIcon id={comp.id} />
                      </div>
                      <div className="min-w-0">
                        <div className="flex items-center gap-2">
                          <p className="truncate text-sm font-bold text-white">{comp.name}</p>
                          {!comp.mandatory && comp.supportedOnAbi && (
                            <span className="font-mono text-[10px] text-slate-400">Opsional</span>
                          )}
                        </div>
                        <p className="truncate text-xs text-slate-400">{comp.description}</p>
                        <p className="truncate font-mono text-[10px] text-slate-400/90">
                          {comp.detail}
                        </p>
                      </div>
                    </div>

                    <div className="flex shrink-0 items-center gap-2">
                      {isFailed && (
                        <button
                          type="button"
                          onClick={() => inspectComponents()}
                          className="inline-flex h-7 items-center rounded-lg border border-rose-500/50 bg-rose-500/15 px-2.5 text-[11px] font-semibold text-rose-300 hover:bg-rose-500/25"
                        >
                          Retry
                        </button>
                      )}

                      <div className="inline-flex min-w-[126px] items-center gap-2 rounded-lg border border-white/10 bg-[#181C33] px-3 py-1.5">
                        {isInstalled ? (
                          <>
                            <CheckCircle2 className="h-3.5 w-3.5 shrink-0 text-emerald-400" />
                            <span className="font-mono text-[11px] font-semibold text-emerald-300">
                              Installed
                            </span>
                          </>
                        ) : isInstalling ? (
                          <>
                            <Loader2 className="h-3.5 w-3.5 shrink-0 animate-spin text-purple-400" />
                            <span className="font-mono text-[11px] font-semibold text-purple-300">
                              Installing
                            </span>
                          </>
                        ) : isFailed ? (
                          <>
                            <AlertCircle className="h-3.5 w-3.5 shrink-0 text-rose-400" />
                            <span className="font-mono text-[11px] font-semibold text-rose-300">
                              Failed
                            </span>
                          </>
                        ) : (
                          <>
                            <span
                              className={`h-3 w-3 shrink-0 rounded-full border ${
                                comp.available
                                  ? 'border-purple-400 bg-purple-500/40'
                                  : 'border-slate-400/70 bg-transparent'
                              }`}
                            />
                            <span className="font-mono text-[11px] font-medium text-slate-200">
                              Waiting
                            </span>
                          </>
                        )}
                      </div>
                    </div>
                  </div>
                );
              })
            )}
          </div>
        </section>

        {/* Right: Artwork + Informasi Card */}
        <aside className="flex flex-col gap-3.5 lg:col-span-4">
          <div className="relative min-h-[200px] flex-1 overflow-hidden rounded-2xl border border-purple-500/35 bg-[#12102A]">
            <img
              src="/src/assets/images/nexora_purple_hero_1798570324601.jpg"
              alt="NEXORA Minecraft Landscape"
              referrerPolicy="no-referrer"
              className="h-full w-full object-cover object-right"
            />
            <div className="absolute inset-0 bg-gradient-to-t from-[#0D0F1F] via-[#1C0E3A]/35 to-transparent" />
            <img
              src="/src/assets/images/nexora_logo_symbol.png"
              alt="NEXORA"
              referrerPolicy="no-referrer"
              className="absolute right-3 top-3 h-12 w-12 object-contain"
            />
            <div className="absolute bottom-3 left-3.5 right-3.5">
              <p className="font-mono text-[11px] text-purple-200">
                Paket tersedia: {availableCount} / {totalCount}
              </p>
              <p className="text-xs font-semibold text-white">
                Instalasi offline — tanpa download otomatis
              </p>
            </div>
          </div>

          <div className="rounded-2xl border border-purple-500/55 bg-gradient-to-br from-[#171632]/95 to-[#0E1122]/95 p-4">
            <div className="flex items-center gap-2">
              <Info className="h-4 w-4 text-purple-400" />
              <h2 className="font-display text-sm font-bold text-white">Informasi</h2>
            </div>
            <p className="mt-2 text-xs leading-relaxed text-slate-300">
              Semua komponen di atas diperlukan untuk menjalankan Minecraft Java dari paket lokal
              di NEXORA Launcher. Tidak ada file yang diunduh otomatis.
            </p>
            <ul className="mt-3 space-y-2 text-xs text-slate-100">
              <li className="flex items-center gap-2">
                <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-400" />
                <span>
                  Arsitektur:{' '}
                  {detectedAbi === 'arm64-v8a' ? 'ARM64 (arm64-v8a)' : 'ARMv7 (armeabi-v7a)'}{' '}
                  (otomatis)
                </span>
              </li>
              <li className="flex items-center gap-2">
                <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-400" />
                <span>Mode: Offline &amp; Online</span>
              </li>
              <li className="flex items-center gap-2">
                <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-400" />
                <span>Support Semua Versi</span>
              </li>
            </ul>
            <p className="mt-3 break-all font-mono text-[10px] text-slate-400">
              Sumber lokal: {data?.assetsDir ?? 'android-project/app/src/main/assets/components/'}
            </p>
          </div>
        </aside>
      </div>

      {/* Bottom Status Bar + Large PASANG Button */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-stretch">
        <div className="flex flex-1 items-center gap-3.5 rounded-2xl border border-purple-500/35 bg-[#101426]/90 px-4 py-3">
          <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-purple-500/40 bg-purple-600/20 text-purple-400">
            <Box className="h-6 w-6" />
          </div>
          <div className="min-w-0 flex-1">
            <div className="flex items-center justify-between gap-2">
              <div className="min-w-0">
                <p className="font-display text-sm font-bold text-white">Status Instalasi</p>
                <p className="truncate text-xs text-slate-400">{statusSubtitle}</p>
              </div>
              <span className="font-mono text-base font-bold tabular-nums text-white">
                {overallPercent}%
              </span>
            </div>
            <div className="mt-2 h-2 w-full overflow-hidden rounded-full bg-[#1E223D]">
              <div
                className="h-full rounded-full bg-gradient-to-r from-violet-600 to-purple-400 transition-all duration-300"
                style={{ width: `${overallPercent}%` }}
              />
            </div>
          </div>
        </div>

        <button
          type="button"
          disabled={!canInstall}
          onClick={onExportZip}
          title={
            canInstall
              ? 'Ekstraksi paket lokal dijalankan di aplikasi Android NEXORA.'
              : 'File komponen wajib belum tersedia di assets/components/.'
          }
          className={`flex h-16 shrink-0 items-center justify-center gap-3 rounded-2xl px-8 text-left transition-all sm:w-56 ${
            canInstall
              ? 'nx-play-btn cursor-pointer text-white'
              : 'cursor-not-allowed border border-purple-500/25 bg-[#23213A] text-slate-400'
          }`}
        >
          <Download className="h-6 w-6 shrink-0" />
          <div>
            <p className="font-display text-base font-extrabold tracking-wide leading-tight">
              PASANG
            </p>
            <p className="text-[11px] opacity-85">
              {canInstall ? 'Export APK Source' : 'File belum lengkap'}
            </p>
          </div>
        </button>
      </div>
    </div>
  );
}
