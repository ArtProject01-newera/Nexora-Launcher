import { useState } from 'react';
import {
  AlertCircle,
  AlertTriangle,
  ArrowRight,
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
  HardDrive,
  Lock,
  Loader2,
  Monitor,
  Puzzle,
  RefreshCw,
  Rocket,
  ShieldCheck,
  Wrench,
} from 'lucide-react';
import type {
  ComponentStatusItem,
  ComponentStatusResponse,
  DownloadQueueItem,
  PersistedSetupRecord,
} from '../types';
import { downloadJsonFile, formatBytes, nowTimeLabel } from '../utils/storage';

interface InstallerViewProps {
  abi: 'arm64-v8a' | 'armeabi-v7a';
  onAbiChange: (abi: 'arm64-v8a' | 'armeabi-v7a') => void;
  data: ComponentStatusResponse | null;
  setupRecord: PersistedSetupRecord | null;
  effectiveSetupState: 'needs_setup' | 'needs_repair' | 'completed_valid';
  loading: boolean;
  error: string | null;
  onRefresh: () => void;
  onValidate: () => void;
  onExportZip: () => void;
  onQueueDownload: (item: DownloadQueueItem) => void;
  onStartNexora: () => void;
  onOpenPreviewHome?: () => void;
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
    return <Coffee className={`h-5 w-5 shrink-0 ${color}`} />;
  }
  if (id === 'caciocavallo') return <Monitor className="h-5 w-5 shrink-0 text-amber-300" />;
  if (id === 'lwjgl') return <Box className="h-5 w-5 shrink-0 text-purple-400" />;
  if (id === 'jna') return <Puzzle className="h-5 w-5 shrink-0 text-fuchsia-300" />;
  if (id === 'native_libs') return <FolderCog className="h-5 w-5 shrink-0 text-amber-400" />;
  return <Rocket className="h-5 w-5 shrink-0 text-purple-300" />;
}

export function InstallerView({
  abi,
  onAbiChange,
  data,
  setupRecord,
  effectiveSetupState,
  loading,
  error,
  onRefresh,
  onValidate,
  onExportZip,
  onQueueDownload,
  onStartNexora,
  onOpenPreviewHome,
}: InstallerViewProps) {
  const [expandedId, setExpandedId] = useState<string | null>(null);
  const [reviewDetails, setReviewDetails] = useState(false);

  const components: ComponentStatusItem[] = data?.components ?? [];
  const supported = components.filter((c) => c.supportedOnAbi);
  const mandatoryTotal = data?.mandatoryTotal ?? supported.filter((c) => c.mandatory).length;
  const mandatoryValid =
    data?.mandatoryValid ?? supported.filter((c) => c.mandatory && c.installed).length;
  const installedCount = data?.validCount ?? supported.filter((c) => c.installed).length;
  const totalCount = supported.length || 9;
  const verifiedManifestCount = supported.filter((c) => c.allArtifactsVerified).length;
  const totalDownloadBytes =
    data?.totalDownloadBytes ??
    supported
      .filter((c) => !c.installed && c.allArtifactsVerified)
      .reduce((sum, c) => sum + c.sizeBytes, 0);
  const allMandatoryInstalled = Boolean(data?.allMandatoryInstalled);
  const isRepairMode = effectiveSetupState === 'needs_repair';
  const installPercent =
    mandatoryTotal > 0 ? Math.round((mandatoryValid / mandatoryTotal) * 100) : 0;

  const showCompletedPanel = allMandatoryInstalled && !reviewDetails;

  const exportReport = () => {
    if (!data) return;
    downloadJsonFile(`nexora-components-${abi}.json`, data);
    onQueueDownload({
      id: `comp-report-${Date.now()}`,
      kind: 'component',
      title: `Component Manifest Report (${abi})`,
      subtitle: `${installedCount}/${totalCount} verified on disk · ${verifiedManifestCount}/${totalCount} HTTPS pinned`,
      progress: 100,
      addedAt: nowTimeLabel(),
      status: 'exported',
    });
  };

  const queueComponentReference = (comp: ComponentStatusItem) => {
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

  if (showCompletedPanel) {
    return (
      <div className="nx-fade-in mx-auto flex max-w-4xl flex-col gap-5 py-4">
        <div className="nx-panel overflow-hidden rounded-3xl border border-emerald-500/35 p-6 sm:p-8">
          <div className="flex flex-col items-start justify-between gap-4 sm:flex-row sm:items-center">
            <div className="flex items-center gap-4">
              <div className="flex h-14 w-14 shrink-0 items-center justify-center rounded-2xl border border-emerald-500/40 bg-emerald-500/15 text-emerald-300">
                <CheckCircle2 className="h-8 w-8" />
              </div>
              <div>
                <p className="font-mono text-[11px] font-semibold uppercase tracking-widest text-emerald-300">
                  Setup Completed
                </p>
                <h1 className="font-display text-2xl font-extrabold text-white sm:text-3xl">
                  NEXORA Components Verified
                </h1>
                <p className="mt-1 font-mono text-xs text-purple-200">
                  {installedCount} verified · ABI {abi} · Manifest v
                  {data?.manifestSchemaVersion ?? 2}
                </p>
              </div>
            </div>

            <img
              src="/src/assets/images/nexora_logo_symbol.png"
              alt="NEXORA"
              referrerPolicy="no-referrer"
              className="hidden h-12 w-12 object-contain sm:block"
            />
          </div>

          <div className="mt-6 divide-y divide-white/[0.07] rounded-2xl border border-white/[0.08] bg-[#0b0e1c]">
            {supported
              .filter((c) => c.installed)
              .map((comp) => (
                <div
                  key={comp.id}
                  className="flex flex-wrap items-center justify-between gap-3 px-4 py-3"
                >
                  <div className="flex items-center gap-3">
                    <ComponentIcon id={comp.id} />
                    <div>
                      <p className="text-sm font-bold text-white">
                        {comp.name}
                        {!comp.mandatory && (
                          <span className="ml-2 text-[11px] font-normal text-slate-400">
                            Optional
                          </span>
                        )}
                      </p>
                      <p className="font-mono text-[11px] text-slate-400">
                        {comp.version || comp.archiveFormat} · {abi}
                        {comp.sha256 ? ` · SHA-256 ${comp.sha256.slice(0, 12)}` : ''}
                      </p>
                    </div>
                  </div>
                  <span className="inline-flex items-center gap-1.5 font-mono text-[11px] font-semibold text-emerald-300">
                    <CheckCircle2 className="h-3.5 w-3.5" />
                    VERIFIED
                  </span>
                </div>
              ))}
          </div>

          <div className="mt-6 flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
            <button
              type="button"
              onClick={() => setReviewDetails(true)}
              className="inline-flex min-h-[44px] items-center justify-center rounded-xl border border-white/15 bg-[#151a31] px-4 text-xs font-semibold text-slate-200 hover:border-purple-400/50"
            >
              Inspect Component Details
            </button>

            <button
              type="button"
              onClick={onStartNexora}
              className="nx-play-btn inline-flex min-h-[48px] items-center justify-center gap-2.5 rounded-2xl px-8 font-display text-sm font-extrabold tracking-wider text-white"
            >
              START NEXORA
              <ArrowRight className="h-4 w-4" />
            </button>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="nx-fade-in flex flex-col gap-4">
      {/* Onboarding Stepper */}
      <div className="nx-panel flex flex-wrap items-center justify-between gap-3 rounded-2xl px-4 py-3">
        <div className="flex flex-wrap items-center gap-2 text-xs">
          <StepPill
            index={1}
            label="Detect ABI & Manifest"
            state={data ? 'done' : 'active'}
          />
          <span className="text-slate-600">→</span>
          <StepPill
            index={2}
            label={isRepairMode ? 'Repair Missing Files' : 'Verify & Install'}
            state={allMandatoryInstalled ? 'done' : 'active'}
          />
          <span className="text-slate-600">→</span>
          <StepPill
            index={3}
            label="Setup Completed"
            state={allMandatoryInstalled ? 'done' : 'pending'}
          />
        </div>

        <span className="font-mono text-[11px] text-slate-400">
          Manifest v{data?.manifestSchemaVersion ?? '—'}
          {data?.manifestUpdatedAt ? ` · ${data.manifestUpdatedAt}` : ''}
        </span>
      </div>

      {/* Header */}
      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-end">
        <div>
          <div className="flex flex-wrap items-center gap-2.5">
            <h1 className="font-display text-2xl font-extrabold tracking-tight text-white">
              NEXORA{' '}
              <span className="text-[var(--nx-accent-bright)]">
                {isRepairMode ? 'Repair Components' : 'First-Time Setup'}
              </span>
            </h1>
            {isRepairMode ? (
              <span className="inline-flex items-center gap-1 font-mono text-[11px] font-bold text-amber-300">
                <Wrench className="h-3.5 w-3.5" />
                REPAIR REQUIRED
              </span>
            ) : allMandatoryInstalled ? (
              <span className="inline-flex items-center gap-1 font-mono text-[11px] font-bold text-emerald-300">
                <ShieldCheck className="h-3.5 w-3.5" />
                VERIFIED
              </span>
            ) : (
              <span className="inline-flex items-center gap-1 font-mono text-[11px] font-bold text-purple-300">
                <Lock className="h-3.5 w-3.5" />
                SETUP REQUIRED
              </span>
            )}
          </div>
          <p className="mt-1 text-sm text-slate-400">
            {isRepairMode
              ? 'Previously installed components are missing or invalid. Valid components stay untouched and are never re-downloaded.'
              : 'All mandatory runtime components are validated against official SHA-256 manifests before Home unlocks on Android.'}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="flex items-center gap-1 rounded-xl border border-white/10 bg-[#0b0e1c] p-1">
            {(['arm64-v8a', 'armeabi-v7a'] as const).map((target) => (
              <button
                key={target}
                type="button"
                onClick={() => onAbiChange(target)}
                className={`inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-1.5 font-mono text-xs font-semibold transition-colors ${
                  abi === target
                    ? 'bg-[var(--nx-accent)] text-white'
                    : 'text-slate-400 hover:text-white'
                }`}
              >
                <Cpu className="h-3.5 w-3.5" />
                {target === 'arm64-v8a' ? 'ARM64' : 'ARMv7'}
              </button>
            ))}
          </div>

          <button
            type="button"
            onClick={onValidate}
            disabled={loading}
            className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl border border-purple-500/40 bg-purple-600/15 px-3.5 text-xs font-semibold text-purple-200 transition-colors hover:bg-purple-600/25 disabled:opacity-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
            Re-validate
          </button>
        </div>
      </div>

      {isRepairMode && (
        <div className="flex items-start gap-3 rounded-xl border border-amber-500/40 bg-amber-950/30 px-4 py-3 text-xs text-amber-200">
          <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-300" />
          <p className="leading-relaxed">
            Setup receipt detected a mismatch or missing file. NEXORA will keep every valid
            component intact and only repair the damaged entries.
          </p>
        </div>
      )}

      {error && (
        <div className="rounded-xl border border-rose-500/40 bg-rose-950/35 px-4 py-3 text-sm text-rose-200">
          Failed to inspect component manifest: {error}
        </div>
      )}

      {/* Main Layout */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        {/* Component List */}
        <section className="nx-panel overflow-hidden rounded-2xl lg:col-span-8">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/[0.08] px-5 py-3.5">
            <div>
              <h2 className="font-display text-sm font-bold text-white">
                {abi === 'arm64-v8a' ? 'ARM64 (64-bit)' : 'ARMv7 (32-bit)'} Component Manifest
              </h2>
              <p className="font-mono text-[11px] text-slate-400">
                {data?.manifestFile ?? `android-project/app/src/main/assets/components/${abi}.json`}
              </p>
            </div>
            <div className="flex items-center gap-3 font-mono text-[11px] nx-tabular">
              <span className="text-emerald-300">
                {installedCount}/{totalCount} installed
              </span>
              <span className="text-slate-600">|</span>
              <span className="text-purple-300">
                {formatBytes(totalDownloadBytes)} total
              </span>
            </div>
          </div>

          <div className="divide-y divide-white/[0.07]">
            {loading && components.length === 0 ? (
              <div className="flex items-center justify-center gap-2.5 py-16 text-sm text-slate-300">
                <Loader2 className="h-5 w-5 animate-spin text-purple-400" />
                Validating official manifest &amp; disk state...
              </div>
            ) : (
              components.map((comp) => {
                const isExpanded = expandedId === comp.id;
                const rowProgress = comp.installed ? 100 : 0;

                return (
                  <div
                    key={comp.id}
                    className="px-5 py-3.5 transition-colors hover:bg-white/[0.02]"
                  >
                    <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
                      <div className="flex min-w-0 flex-1 items-start gap-3.5">
                        <div className="mt-0.5 flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-[#0b0e1e]">
                          <ComponentIcon id={comp.id} />
                        </div>
                        <div className="min-w-0 flex-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <p className="text-sm font-bold text-white">{comp.name}</p>
                            <span className="text-[11px] text-slate-400">
                              {comp.mandatory ? 'Mandatory' : 'Optional'} · {abi}
                            </span>
                          </div>
                          <p className="mt-0.5 text-xs text-slate-400">{comp.description}</p>
                          <div className="mt-1.5 flex flex-wrap items-center gap-x-3 gap-y-1 font-mono text-[11px] nx-tabular text-purple-300/90">
                            {comp.version && <span>{comp.version}</span>}
                            <span>{formatBytes(comp.sizeBytes)}</span>
                            {comp.archiveFormat && <span>{comp.archiveFormat}</span>}
                            {comp.artifactCount && comp.artifactCount > 1 && (
                              <span>{comp.artifactCount} files</span>
                            )}
                          </div>
                          <p className="mt-1 font-mono text-[10px] text-slate-500">
                            {comp.detail}
                            {comp.sha256 ? ` · ${comp.sha256.slice(0, 12)}…` : ''}
                          </p>
                          <div className="mt-2 h-1.5 w-full max-w-sm overflow-hidden rounded-full bg-white/[0.08]">
                            <div
                              className={`h-full rounded-full transition-all duration-300 ${
                                comp.installed
                                  ? 'bg-emerald-400'
                                  : comp.repairNeeded
                                    ? 'bg-amber-400'
                                    : comp.allArtifactsVerified
                                      ? 'bg-purple-500/35'
                                      : 'bg-white/10'
                              }`}
                              style={{ width: `${rowProgress}%` }}
                            />
                          </div>
                        </div>
                      </div>

                      <div className="flex shrink-0 items-center gap-2 self-end sm:self-center">
                        <StatusBadge comp={comp} />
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
                      <div className="mt-3 rounded-xl border border-white/[0.07] bg-[#090c1a] p-3.5 text-[11px]">
                        <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                          <div>
                            <p className="text-slate-500">Archive</p>
                            <p className="mt-0.5 break-all font-mono text-slate-200">
                              {comp.archiveName}
                            </p>
                          </div>
                          <div>
                            <p className="text-slate-500">Verified Host</p>
                            <p className="mt-0.5 font-mono text-slate-200">
                              {comp.sourceHost || 'None'}
                              {comp.allArtifactsVerified ? ' (allowlisted HTTPS)' : ''}
                            </p>
                          </div>
                        </div>
                        {comp.sha256 && (
                          <div className="mt-2">
                            <p className="text-slate-500">SHA-256 Digest</p>
                            <p className="mt-0.5 break-all font-mono text-purple-200">
                              {comp.sha256}
                            </p>
                          </div>
                        )}
                        {comp.requiredFiles && comp.requiredFiles.length > 0 && (
                          <div className="mt-2">
                            <p className="text-slate-500">
                              Required Files ({comp.requiredFiles.length})
                            </p>
                            <p className="mt-0.5 font-mono text-slate-300">
                              {comp.requiredFiles.join(', ')}
                            </p>
                          </div>
                        )}
                        {comp.dependencies && comp.dependencies.length > 0 && (
                          <div className="mt-2">
                            <p className="text-slate-500">Dependencies</p>
                            <p className="mt-0.5 font-mono text-slate-300">
                              {comp.dependencies.join(', ')}
                            </p>
                          </div>
                        )}
                        <div className="mt-3 flex flex-wrap gap-2">
                          {comp.downloadUrl && (
                            <button
                              type="button"
                              onClick={() => queueComponentReference(comp)}
                              className="inline-flex items-center gap-1.5 rounded-lg border border-purple-500/40 bg-purple-600/15 px-3 py-1.5 font-semibold text-purple-200 hover:bg-purple-600/25"
                            >
                              <Download className="h-3.5 w-3.5" />
                              Track in Downloads
                            </button>
                          )}
                          {comp.sourceNote && (
                            <span className="inline-flex items-center gap-1 text-slate-400">
                              <ExternalLink className="h-3 w-3" />
                              {comp.sourceNote}
                            </span>
                          )}
                        </div>
                      </div>
                    )}
                  </div>
                );
              })
            )}
          </div>
        </section>

        {/* Right Info Panel */}
        <aside className="flex flex-col gap-4 lg:col-span-4">
          <div className="relative min-h-[176px] overflow-hidden rounded-2xl border border-purple-500/30 bg-[#12102a]">
            <img
              src="/src/assets/images/nexora_purple_hero_1798570324601.jpg"
              alt="NEXORA Setup Environment"
              referrerPolicy="no-referrer"
              className="h-full w-full object-cover object-right"
            />
            <div className="absolute inset-0 bg-gradient-to-t from-[#070914] via-[#1c0e3a]/55 to-transparent" />
            <div className="absolute bottom-4 left-4 right-4">
              <p className="font-mono text-xs nx-tabular text-purple-200">
                Mandatory verified: {mandatoryValid}/{mandatoryTotal} ({installPercent}%)
              </p>
              <p className="mt-0.5 font-display text-sm font-bold text-white">
                {abi === 'arm64-v8a' ? '64-bit ELF64 Isolation' : '32-bit ELF32 Isolation'}
              </p>
            </div>
          </div>

          <div className="nx-glass rounded-2xl p-5">
            <div className="flex items-center gap-2">
              <HardDrive className="h-4 w-4 text-purple-400" />
              <h2 className="font-display text-sm font-bold text-white">
                Permanent Setup Receipt
              </h2>
            </div>
            <div className="mt-3 space-y-2 text-xs">
              <MetaRow
                label="Setup State"
                value={
                  effectiveSetupState === 'completed_valid'
                    ? 'Completed & Valid'
                    : effectiveSetupState === 'needs_repair'
                      ? 'Repair Needed'
                      : 'Incomplete (First-Time)'
                }
              />
              <MetaRow label="Target ABI" value={abi} mono />
              <MetaRow
                label="Manifest"
                value={`v${data?.manifestSchemaVersion ?? '—'} (${data?.manifestUpdatedAt ?? '—'})`}
                mono
              />
              <MetaRow
                label="Install Dir"
                value={data?.installDir ?? `.nexora-runtime/${abi}/`}
                mono
              />
              <MetaRow
                label="Last Verified"
                value={
                  setupRecord?.lastVerifiedAt
                    ? setupRecord.lastVerifiedAt.slice(0, 19).replace('T', ' ')
                    : data?.verifiedAt
                      ? data.verifiedAt.slice(0, 19).replace('T', ' ')
                      : 'Never'
                }
                mono
              />
            </div>

            <div className="mt-4 rounded-xl border border-white/[0.08] bg-[#090c1a] p-3 text-[11px] leading-relaxed text-slate-300">
              In the signed Android APK,{' '}
              <code className="text-purple-300">MainActivity.java</code> verifies actual receipts,
              required files, and ELF headers on every launch before unlocking Home. This browser
              preview never fakes <code className="text-emerald-300">INSTALLED</code> status.
            </div>

            <div className="mt-4 flex flex-col gap-2">
              <button
                type="button"
                onClick={exportReport}
                disabled={!data}
                className="inline-flex min-h-[38px] w-full items-center justify-center gap-2 rounded-xl border border-white/15 bg-[#151a31] px-4 py-2 text-xs font-semibold text-slate-200 hover:border-purple-400/50 disabled:opacity-40"
              >
                <FileJson className="h-3.5 w-3.5" />
                Export Manifest Audit (JSON)
              </button>

              <button
                type="button"
                onClick={onRefresh}
                disabled={loading}
                className="inline-flex min-h-[38px] w-full items-center justify-center gap-2 rounded-xl border border-white/10 bg-[#0b0e1c] px-4 py-2 text-xs font-medium text-slate-300 hover:border-purple-400/40 disabled:opacity-40"
              >
                <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
                Reload Manifest
              </button>

              {onOpenPreviewHome && !allMandatoryInstalled && (
                <button
                  type="button"
                  onClick={onOpenPreviewHome}
                  className="inline-flex min-h-[38px] w-full items-center justify-center gap-2 rounded-xl border border-purple-500/30 bg-purple-500/10 px-4 py-2 text-xs font-semibold text-purple-200 hover:bg-purple-500/20"
                >
                  Open Studio Preview (Home)
                  <ArrowRight className="h-3.5 w-3.5" />
                </button>
              )}
            </div>
          </div>
        </aside>
      </div>

      {/* Bottom Status Bar + Primary Action */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-stretch">
        <div className="nx-panel flex flex-1 items-center gap-4 rounded-2xl px-5 py-3.5">
          <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-purple-600/20 text-purple-300">
            <ShieldCheck className="h-5 w-5" />
          </div>
          <div className="min-w-0 flex-1">
            <div className="flex items-center justify-between gap-2">
              <div className="min-w-0">
                <p className="font-display text-sm font-bold text-white">
                  {allMandatoryInstalled
                    ? 'All Mandatory Components Verified'
                    : isRepairMode
                      ? 'Repair Verification Status'
                      : 'Android First-Time Setup Status'}
                </p>
                <p className="truncate text-xs text-slate-400">
                  {loading
                    ? 'Checking manifests, receipts, and required files...'
                    : allMandatoryInstalled
                      ? `All ${mandatoryTotal} mandatory components verified on disk for ${abi}.`
                      : `${mandatoryValid}/${mandatoryTotal} mandatory verified on disk · ${verifiedManifestCount}/${totalCount} pinned HTTPS sources ready (${formatBytes(totalDownloadBytes)}).`}
                </p>
              </div>
              <span className="font-mono text-base font-bold nx-tabular text-white">
                {installPercent}%
              </span>
            </div>
            <div className="mt-2 h-2 w-full overflow-hidden rounded-full bg-white/[0.08]">
              <div
                className="h-full rounded-full bg-gradient-to-r from-[var(--nx-accent-deep)] to-[var(--nx-accent-bright)] transition-all duration-300"
                style={{ width: `${installPercent}%` }}
              />
            </div>
          </div>
        </div>

        {allMandatoryInstalled ? (
          <button
            type="button"
            onClick={onStartNexora}
            className="nx-play-btn flex min-h-[64px] shrink-0 items-center justify-center gap-2.5 rounded-2xl px-7 text-white sm:w-64"
          >
            <span className="font-display text-sm font-extrabold tracking-wider">
              START NEXORA
            </span>
            <ArrowRight className="h-5 w-5 shrink-0" />
          </button>
        ) : (
          <button
            type="button"
            onClick={onExportZip}
            className="nx-play-btn flex min-h-[64px] shrink-0 items-center justify-center gap-3 rounded-2xl px-7 text-left text-white sm:w-64"
          >
            <Download className="h-5 w-5 shrink-0" />
            <div>
              <p className="font-display text-sm font-extrabold leading-tight tracking-wide">
                EXPORT ANDROID APK
              </p>
              <p className="text-[11px] opacity-85">
                Run real setup on {abi === 'arm64-v8a' ? 'ARM64' : 'ARMv7'}
              </p>
            </div>
          </button>
        )}
      </div>
    </div>
  );
}

function StepPill({
  index,
  label,
  state,
}: {
  index: number;
  label: string;
  state: 'done' | 'active' | 'pending';
}) {
  return (
    <span
      className={`inline-flex items-center gap-1.5 font-medium ${
        state === 'done'
          ? 'text-emerald-300'
          : state === 'active'
            ? 'text-purple-200'
            : 'text-slate-500'
      }`}
    >
      <span
        className={`flex h-5 w-5 items-center justify-center rounded-full font-mono text-[10px] font-bold ${
          state === 'done'
            ? 'bg-emerald-500/20 text-emerald-300'
            : state === 'active'
              ? 'bg-purple-500/25 text-purple-200'
              : 'bg-white/5 text-slate-500'
        }`}
      >
        {state === 'done' ? '✓' : index}
      </span>
      {label}
    </span>
  );
}

function StatusBadge({ comp }: { comp: ComponentStatusItem }) {
  if (!comp.supportedOnAbi || comp.status === 'unsupported') {
    return (
      <span className="inline-flex min-w-[128px] items-center justify-center rounded-lg border border-white/10 bg-[#0b0e1e] px-3 py-1.5 font-mono text-[11px] text-slate-400">
        N/A ABI
      </span>
    );
  }
  if (comp.installed || comp.status === 'installed') {
    return (
      <span className="inline-flex min-w-[128px] items-center justify-center gap-1.5 rounded-lg border border-emerald-500/35 bg-emerald-500/12 px-3 py-1.5 font-mono text-[11px] font-semibold text-emerald-300">
        <CheckCircle2 className="h-3.5 w-3.5" />
        INSTALLED
      </span>
    );
  }
  if (comp.repairNeeded || comp.status === 'repair_needed') {
    return (
      <span className="inline-flex min-w-[128px] items-center justify-center gap-1.5 rounded-lg border border-amber-500/40 bg-amber-500/15 px-3 py-1.5 font-mono text-[11px] font-semibold text-amber-300">
        <Wrench className="h-3.5 w-3.5" />
        REPAIR NEEDED
      </span>
    );
  }
  if (comp.allArtifactsVerified || comp.status === 'ready_to_download') {
    return (
      <span className="inline-flex min-w-[128px] items-center justify-center gap-1.5 rounded-lg border border-sky-500/35 bg-sky-500/12 px-3 py-1.5 font-mono text-[11px] font-semibold text-sky-300">
        <Download className="h-3.5 w-3.5" />
        READY HTTPS
      </span>
    );
  }
  return (
    <span className="inline-flex min-w-[128px] items-center justify-center gap-1.5 rounded-lg border border-amber-500/35 bg-amber-500/12 px-3 py-1.5 font-mono text-[11px] font-semibold text-amber-300">
      <AlertCircle className="h-3.5 w-3.5" />
      MISSING
    </span>
  );
}

function MetaRow({
  label,
  value,
  mono,
}: {
  label: string;
  value: string;
  mono?: boolean;
}) {
  return (
    <div className="flex items-center justify-between gap-2 border-b border-white/[0.06] pb-1.5 last:border-b-0 last:pb-0">
      <span className="text-slate-400">{label}</span>
      <span className={`truncate text-right text-slate-200 ${mono ? 'font-mono text-[11px]' : ''}`}>
        {value}
      </span>
    </div>
  );
}
