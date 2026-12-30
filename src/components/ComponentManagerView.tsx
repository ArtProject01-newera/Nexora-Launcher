import { useState } from 'react';
import {
  AlertCircle,
  Box,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Coffee,
  Cpu,
  Download,
  ExternalLink,
  FileJson,
  FolderCog,
  Loader2,
  Monitor,
  Puzzle,
  RefreshCw,
  Rocket,
  Wrench,
} from 'lucide-react';
import type {
  ComponentStatusItem,
  ComponentStatusResponse,
  DownloadQueueItem,
} from '../types';
import { downloadJsonFile, formatBytes, nowTimeLabel } from '../utils/storage';

interface ComponentManagerViewProps {
  abi: 'arm64-v8a' | 'armeabi-v7a';
  data: ComponentStatusResponse | null;
  loading: boolean;
  error: string | null;
  onRefresh: () => void;
  onValidate: () => void;
  onQueueDownload: (item: DownloadQueueItem) => void;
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
    return <Coffee className={`h-4 w-4 shrink-0 ${color}`} />;
  }
  if (id === 'caciocavallo') return <Monitor className="h-4 w-4 shrink-0 text-amber-300" />;
  if (id === 'lwjgl') return <Box className="h-4 w-4 shrink-0 text-purple-400" />;
  if (id === 'jna') return <Puzzle className="h-4 w-4 shrink-0 text-fuchsia-300" />;
  if (id === 'native_libs') return <FolderCog className="h-4 w-4 shrink-0 text-amber-400" />;
  return <Rocket className="h-4 w-4 shrink-0 text-purple-300" />;
}

export function ComponentManagerView({
  abi,
  data,
  loading,
  error,
  onRefresh,
  onValidate,
  onQueueDownload,
}: ComponentManagerViewProps) {
  const [expandedId, setExpandedId] = useState<string | null>(null);

  const components: ComponentStatusItem[] = data?.components ?? [];
  const supported = components.filter((c) => c.supportedOnAbi);
  const installedCount = data?.validCount ?? supported.filter((c) => c.installed).length;
  const totalCount = supported.length || 9;
  const verifiedManifestCount = supported.filter((c) => c.allArtifactsVerified).length;
  const repairCount = supported.filter((c) => c.repairNeeded).length;
  const totalDownloadBytes =
    data?.totalDownloadBytes ??
    supported
      .filter((c) => !c.installed && c.allArtifactsVerified)
      .reduce((sum, c) => sum + c.sizeBytes, 0);

  const exportReport = () => {
    if (!data) return;
    downloadJsonFile(`nexora-components-${abi}.json`, data);
    onQueueDownload({
      id: `comp-report-${Date.now()}`,
      kind: 'component',
      title: `Component Manager Report (${abi})`,
      subtitle: `${installedCount}/${totalCount} on disk · ${verifiedManifestCount}/${totalCount} HTTPS pinned`,
      progress: 100,
      addedAt: nowTimeLabel(),
      status: 'exported',
    });
  };

  const queueComponent = (comp: ComponentStatusItem) => {
    onQueueDownload({
      id: `comp-${comp.id}-${abi}-${Date.now()}`,
      kind: 'component',
      title: `${comp.name} (${abi})`,
      subtitle: `${comp.version || comp.archiveFormat || 'package'} · ${formatBytes(comp.sizeBytes)}`,
      url: comp.downloadUrl ?? undefined,
      sizeBytes: comp.sizeBytes,
      progress: 0,
      addedAt: nowTimeLabel(),
      status: 'queued',
    });
  };

  return (
    <section className="nx-panel overflow-hidden rounded-2xl">
      {/* Header */}
      <div className="flex flex-col justify-between gap-3 border-b border-white/[0.08] p-5 sm:flex-row sm:items-center">
        <div>
          <h3 className="font-display text-base font-bold text-white">Component Manager</h3>
          <p className="mt-0.5 text-xs text-slate-300/80">
            Inspect installed runtimes and libraries, verify ABI compatibility, repair corrupted
            files, or queue extra downloads.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <span className="inline-flex h-9 items-center gap-1.5 rounded-xl border border-white/10 bg-[#0b0e1c] px-3 font-mono text-xs text-slate-200">
            <Cpu className="h-3.5 w-3.5 text-sky-400" />
            {abi === 'arm64-v8a' ? 'ARM64' : 'ARMv7'}
          </span>

          <button
            type="button"
            onClick={onValidate}
            disabled={loading}
            className="inline-flex h-9 items-center gap-1.5 rounded-xl border border-purple-500/40 bg-purple-600/15 px-3 text-xs font-semibold text-purple-200 hover:bg-purple-600/25 disabled:opacity-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
            Repair / Validate
          </button>

          <button
            type="button"
            onClick={exportReport}
            disabled={!data}
            className="inline-flex h-9 items-center gap-1.5 rounded-xl border border-white/15 bg-white/[0.05] px-3 text-xs font-semibold text-slate-200 hover:border-purple-400/40 disabled:opacity-40"
          >
            <FileJson className="h-3.5 w-3.5" />
            Export JSON
          </button>
        </div>
      </div>

      {/* Compact Metrics Strip */}
      <div className="grid grid-cols-2 gap-px border-b border-white/[0.08] bg-white/[0.06] sm:grid-cols-4">
        <MetricCell label="Installed on Disk" value={`${installedCount}/${totalCount}`} />
        <MetricCell label="HTTPS Pinned" value={`${verifiedManifestCount}/${totalCount}`} />
        <MetricCell
          label="Repair Needed"
          value={String(repairCount)}
          accent={repairCount > 0 ? 'text-amber-300' : 'text-emerald-300'}
        />
        <MetricCell label="Remaining Size" value={formatBytes(totalDownloadBytes)} />
      </div>

      {error && (
        <div className="m-4 rounded-xl border border-rose-500/40 bg-rose-950/35 px-4 py-3 text-xs text-rose-200">
          Failed to inspect components: {error}
        </div>
      )}

      {/* Component Rows */}
      <div className="divide-y divide-white/[0.07]">
        {loading && components.length === 0 ? (
          <div className="flex items-center justify-center gap-2 py-12 text-xs text-slate-300">
            <Loader2 className="h-4 w-4 animate-spin text-purple-400" />
            Checking component versions and compatibility...
          </div>
        ) : (
          components.map((comp) => {
            const isExpanded = expandedId === comp.id;
            return (
              <div key={comp.id} className="px-5 py-3.5 transition-colors hover:bg-white/[0.02]">
                <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
                  <div className="flex min-w-0 flex-1 items-start gap-3">
                    <div className="mt-0.5 flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-[#0b0e1e]">
                      <ComponentIcon id={comp.id} />
                    </div>
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <p className="text-xs font-bold text-white">{comp.name}</p>
                        <span className="text-[10px] text-slate-400">
                          {comp.mandatory ? 'Core' : 'Optional'} · {abi}
                        </span>
                      </div>
                      <p className="mt-0.5 truncate text-[11px] text-slate-400">
                        {comp.description}
                      </p>
                      <div className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-0.5 font-mono text-[10px] nx-tabular text-purple-300/90">
                        {comp.version && <span>v{comp.version}</span>}
                        <span>{formatBytes(comp.sizeBytes)}</span>
                        {comp.archiveFormat && <span>{comp.archiveFormat}</span>}
                        {comp.sha256 && (
                          <span className="text-slate-400">SHA-256 {comp.sha256.slice(0, 10)}…</span>
                        )}
                      </div>
                    </div>
                  </div>

                  <div className="flex shrink-0 items-center gap-2 self-end sm:self-center">
                    <StatusPill comp={comp} />
                    {comp.supportedOnAbi && comp.downloadUrl && !comp.installed && (
                      <button
                        type="button"
                        onClick={() => queueComponent(comp)}
                        title="Queue download"
                        className="inline-flex h-8 items-center gap-1 rounded-lg border border-purple-500/35 bg-purple-500/12 px-2.5 text-[11px] font-semibold text-purple-200 hover:bg-purple-500/22"
                      >
                        <Download className="h-3.5 w-3.5" />
                        <span className="hidden sm:inline">Queue</span>
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => setExpandedId(isExpanded ? null : comp.id)}
                      aria-label={`Toggle details for ${comp.name}`}
                      className="flex h-8 w-8 items-center justify-center rounded-lg border border-white/10 bg-[#0b0e1e] text-slate-400 hover:border-purple-400/50 hover:text-white"
                    >
                      {isExpanded ? (
                        <ChevronUp className="h-4 w-4" />
                      ) : (
                        <ChevronDown className="h-4 w-4" />
                      )}
                    </button>
                  </div>
                </div>

                {isExpanded && (
                  <div className="mt-3 space-y-2 rounded-xl border border-white/[0.07] bg-[#090c1a] p-3 text-[11px]">
                    <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                      <div>
                        <p className="text-slate-500">Archive</p>
                        <p className="mt-0.5 break-all font-mono text-slate-200">
                          {comp.archiveName}
                        </p>
                      </div>
                      <div>
                        <p className="text-slate-500">Source Host</p>
                        <p className="mt-0.5 font-mono text-slate-200">
                          {comp.sourceHost || 'None'}
                          {comp.allArtifactsVerified ? ' (allowlisted HTTPS)' : ''}
                        </p>
                      </div>
                    </div>
                    {comp.sha256 && (
                      <div>
                        <p className="text-slate-500">SHA-256 Digest</p>
                        <p className="mt-0.5 break-all font-mono text-purple-200">{comp.sha256}</p>
                      </div>
                    )}
                    {comp.dependencies && comp.dependencies.length > 0 && (
                      <div>
                        <p className="text-slate-500">Dependencies</p>
                        <p className="mt-0.5 font-mono text-slate-300">
                          {comp.dependencies.join(', ')}
                        </p>
                      </div>
                    )}
                    {comp.sourceNote && (
                      <p className="inline-flex items-center gap-1 text-slate-400">
                        <ExternalLink className="h-3 w-3" />
                        {comp.sourceNote}
                      </p>
                    )}
                  </div>
                )}
              </div>
            );
          })
        )}
      </div>

      {/* Footer Manifest Metadata */}
      <div className="flex flex-wrap items-center justify-between gap-2 border-t border-white/[0.08] bg-white/[0.02] px-5 py-3 text-[11px] text-slate-400">
        <span className="font-mono">
          Manifest v{data?.manifestSchemaVersion ?? '—'} · Dir:{' '}
          {data?.installDir ?? `.nexora-runtime/${abi}/`}
        </span>
        <button
          type="button"
          onClick={onRefresh}
          disabled={loading}
          className="inline-flex items-center gap-1 font-semibold text-purple-200 hover:text-white disabled:opacity-40"
        >
          <RefreshCw className={`h-3 w-3 ${loading ? 'animate-spin' : ''}`} />
          Reload Manifest
        </button>
      </div>
    </section>
  );
}

function MetricCell({
  label,
  value,
  accent,
}: {
  label: string;
  value: string;
  accent?: string;
}) {
  return (
    <div className="bg-[#0b0e1e]/80 px-4 py-3">
      <p className="text-[10px] text-slate-400">{label}</p>
      <p className={`mt-0.5 font-mono text-sm font-bold nx-tabular ${accent || 'text-white'}`}>
        {value}
      </p>
    </div>
  );
}

function StatusPill({ comp }: { comp: ComponentStatusItem }) {
  if (!comp.supportedOnAbi || comp.status === 'unsupported') {
    return (
      <span className="inline-flex min-w-[106px] items-center justify-center rounded-lg border border-white/10 bg-[#0b0e1e] px-2.5 py-1 font-mono text-[10px] text-slate-400">
        N/A ABI
      </span>
    );
  }
  if (comp.installed || comp.status === 'installed') {
    return (
      <span className="inline-flex min-w-[106px] items-center justify-center gap-1 rounded-lg border border-emerald-500/35 bg-emerald-500/12 px-2.5 py-1 font-mono text-[10px] font-semibold text-emerald-300">
        <CheckCircle2 className="h-3 w-3" />
        INSTALLED
      </span>
    );
  }
  if (comp.repairNeeded || comp.status === 'repair_needed') {
    return (
      <span className="inline-flex min-w-[106px] items-center justify-center gap-1 rounded-lg border border-amber-500/40 bg-amber-500/15 px-2.5 py-1 font-mono text-[10px] font-semibold text-amber-300">
        <Wrench className="h-3 w-3" />
        REPAIR
      </span>
    );
  }
  if (comp.allArtifactsVerified || comp.status === 'ready_to_download') {
    return (
      <span className="inline-flex min-w-[106px] items-center justify-center gap-1 rounded-lg border border-sky-500/35 bg-sky-500/12 px-2.5 py-1 font-mono text-[10px] font-semibold text-sky-300">
        <Download className="h-3 w-3" />
        READY HTTPS
      </span>
    );
  }
  return (
    <span className="inline-flex min-w-[106px] items-center justify-center gap-1 rounded-lg border border-amber-500/35 bg-amber-500/12 px-2.5 py-1 font-mono text-[10px] font-semibold text-amber-300">
      <AlertCircle className="h-3 w-3" />
      MISSING
    </span>
  );
}
