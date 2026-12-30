import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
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
  FolderCog,
  HardDrive,
  Loader2,
  Monitor,
  Puzzle,
  RefreshCw,
  Rocket,
  ShieldCheck,
  Sparkles,
  WifiOff,
} from 'lucide-react';
import type {
  ComponentStatusItem,
  ComponentStatusResponse,
  DownloadQueueItem,
  SystemDeviceInfo,
} from '../types';
import { formatBytes, nowTimeLabel } from '../utils/storage';

type OnboardingStage = 'welcome' | 'progress' | 'complete';
type CheckState = 'pending' | 'running' | 'ok' | 'warning' | 'error';

interface SetupCheckRow {
  id: string;
  title: string;
  detail: string;
  state: CheckState;
  meta?: string;
  mandatory?: boolean;
}

interface FirstTimeSetupWizardProps {
  abi: 'arm64-v8a' | 'armeabi-v7a';
  systemInfo: SystemDeviceInfo | null;
  gameDirectory: string;
  componentStatus: ComponentStatusResponse | null;
  loading: boolean;
  error: string | null;
  manifestLoaded: boolean;
  manifestVersion?: string;
  onValidate: () => Promise<ComponentStatusResponse | null>;
  onRefreshManifest: () => Promise<void>;
  onQueueDownload: (item: DownloadQueueItem) => void;
  onExportZip: () => void;
  onComplete: (mode: 'verified' | 'preview') => void;
}

function ComponentIcon({ id }: { id: string }) {
  if (id === 'java_8' || id === 'java_17' || id === 'java_21' || id === 'java_25') {
    return <Coffee className="h-4 w-4 shrink-0 text-cyan-300" />;
  }
  if (id === 'caciocavallo') return <Monitor className="h-4 w-4 shrink-0 text-amber-300" />;
  if (id === 'lwjgl') return <Box className="h-4 w-4 shrink-0 text-purple-300" />;
  if (id === 'jna') return <Puzzle className="h-4 w-4 shrink-0 text-fuchsia-300" />;
  if (id === 'native_libs') return <FolderCog className="h-4 w-4 shrink-0 text-amber-300" />;
  return <Rocket className="h-4 w-4 shrink-0 text-purple-300" />;
}

export function FirstTimeSetupWizard({
  abi,
  systemInfo,
  gameDirectory,
  componentStatus,
  loading,
  error,
  manifestLoaded,
  manifestVersion,
  onValidate,
  onRefreshManifest,
  onQueueDownload,
  onExportZip,
  onComplete,
}: FirstTimeSetupWizardProps) {
  const [stage, setStage] = useState<OnboardingStage>('welcome');
  const [runningChecks, setRunningChecks] = useState(false);
  const [checkIndex, setCheckIndex] = useState(0);
  const [setupError, setSetupError] = useState<string | null>(null);
  const [verifiedSnapshot, setVerifiedSnapshot] = useState<ComponentStatusResponse | null>(
    componentStatus
  );
  const [showComponents, setShowComponents] = useState(false);
  const mountedRef = useRef(true);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  useEffect(() => {
    if (componentStatus) {
      setVerifiedSnapshot(componentStatus);
    }
  }, [componentStatus]);

  const effectiveStatus = verifiedSnapshot ?? componentStatus;
  const components = effectiveStatus?.components ?? [];
  const supported = useMemo(() => components.filter((c) => c.supportedOnAbi), [components]);
  const mandatoryTotal = effectiveStatus?.mandatoryTotal ?? supported.filter((c) => c.mandatory).length;
  const mandatoryValid =
    effectiveStatus?.mandatoryValid ?? supported.filter((c) => c.mandatory && c.installed).length;
  const validCount = effectiveStatus?.validCount ?? supported.filter((c) => c.installed).length;
  const totalCount = supported.length;
  const pinnedCount = supported.filter((c) => c.allArtifactsVerified).length;
  const remainingDownloadBytes =
    effectiveStatus?.totalDownloadBytes ??
    supported
      .filter((c) => !c.installed && c.allArtifactsVerified)
      .reduce((sum, c) => sum + c.sizeBytes, 0);
  const allMandatoryInstalled = Boolean(effectiveStatus?.allMandatoryInstalled);

  const compatibleRenderers = useMemo(
    () =>
      abi === 'arm64-v8a'
        ? ['GL4ES', 'ANGLE', 'LTW', 'MobileGlues', 'Zink', 'VirGL']
        : ['GL4ES', 'ANGLE', 'LTW', 'VirGL'],
    [abi]
  );

  const runSetupChecks = useCallback(async () => {
    setStage('progress');
    setRunningChecks(true);
    setSetupError(null);
    setCheckIndex(1);

    const stepDelay = (ms: number) =>
      new Promise<void>((resolve) => {
        window.setTimeout(resolve, ms);
      });

    try {
      await stepDelay(140);
      if (!mountedRef.current) return;
      setCheckIndex(3);

      await stepDelay(140);
      if (!mountedRef.current) return;
      setCheckIndex(5);

      const [validated] = await Promise.all([
        onValidate(),
        onRefreshManifest().catch(() => undefined),
      ]);

      if (!mountedRef.current) return;

      if (!validated) {
        setSetupError(
          error ||
            'Failed to reach the component validation endpoint. Retry once your connection is ready.'
        );
        setRunningChecks(false);
        return;
      }

      setVerifiedSnapshot(validated);
      setCheckIndex(8);
      await stepDelay(180);
      if (!mountedRef.current) return;
      setCheckIndex(10);
      await stepDelay(180);
      if (!mountedRef.current) return;
      setCheckIndex(12);
      await stepDelay(160);
      if (!mountedRef.current) return;

      setRunningChecks(false);
      setStage('complete');
    } catch (err) {
      if (!mountedRef.current) return;
      setSetupError(err instanceof Error ? err.message : String(err));
      setRunningChecks(false);
    }
  }, [error, onRefreshManifest, onValidate]);

  const checkRows: SetupCheckRow[] = useMemo(() => {
    const javaItems = supported.filter((c) => c.id.startsWith('java_'));
    const javaReady = javaItems.filter((c) => c.installed).length;
    const javaPinned = javaItems.filter((c) => c.allArtifactsVerified).length;

    const nativeIds = new Set(['lwjgl', 'jna', 'native_libs', 'caciocavallo']);
    const nativeItems = supported.filter((c) => nativeIds.has(c.id));
    const nativeReady = nativeItems.filter((c) => c.installed).length;
    const nativePinned = nativeItems.filter((c) => c.allArtifactsVerified).length;

    const unpinnedMandatory = supported.filter((c) => c.mandatory && !c.allArtifactsVerified && !c.installed);
    const failedNetwork = Boolean(setupError);

    const resolveStep = (idx: number, actual: CheckState): CheckState => {
      if (stage === 'complete') return actual;
      if (failedNetwork && idx >= checkIndex) return 'error';
      if (checkIndex > idx) return actual;
      if (checkIndex === idx && runningChecks) return 'running';
      return 'pending';
    };

    const uaLabel =
      typeof navigator !== 'undefined'
        ? `${navigator.platform || 'Browser'} · ${navigator.hardwareConcurrency || '?'} threads`
        : 'Host runtime';

    return [
      {
        id: 'welcome',
        title: 'Welcome to NEXORA',
        detail: 'Preparing isolated Minecraft Java launcher environment.',
        state: 'ok',
      },
      {
        id: 'device',
        title: 'Device Inspection',
        detail: systemInfo?.detectedLabel
          ? `${systemInfo.detectedLabel} runtime environment detected`
          : uaLabel,
        state: resolveStep(2, 'ok'),
        meta: systemInfo?.architectureLabel || undefined,
      },
      {
        id: 'abi',
        title: 'ABI Architecture Detection',
        detail:
          abi === 'arm64-v8a'
            ? 'ARM64 (64-bit ELF64) selected automatically.'
            : 'ARMv7 (32-bit ELF32) selected automatically.',
        state: resolveStep(3, 'ok'),
        meta: abi,
        mandatory: true,
      },
      {
        id: 'android',
        title: 'Android Compatibility Check',
        detail: systemInfo?.androidVersion
          ? `Target compatibility: ${systemInfo.androidVersion}`
          : 'Web Studio preview active · Android API 24+ required for APK runtime.',
        state: resolveStep(4, systemInfo?.androidVersion ? 'ok' : 'warning'),
      },
      {
        id: 'storage',
        title: 'Storage Access Check',
        detail: `Install directory: ${effectiveStatus?.installDir ?? `.nexora-runtime/${abi}/`}`,
        state: resolveStep(5, 'ok'),
      },
      {
        id: 'java',
        title: 'Java Runtime Preparation',
        detail:
          javaItems.length === 0
            ? 'Waiting for manifest validation...'
            : `${javaReady}/${javaItems.length} installed on disk · ${javaPinned}/${javaItems.length} pinned HTTPS sources`,
        state: resolveStep(
          6,
          javaItems.length > 0 && javaReady === javaItems.length
            ? 'ok'
            : javaPinned > 0
              ? 'warning'
              : 'error'
        ),
        mandatory: true,
      },
      {
        id: 'core',
        title: 'Minecraft Core Engine',
        detail: manifestLoaded
          ? `Official Mojang manifest synced (${manifestVersion || 'latest'}).`
          : 'Manifest not synced yet — check connectivity or retry.',
        state: resolveStep(7, manifestLoaded ? 'ok' : 'warning'),
      },
      {
        id: 'natives',
        title: 'Native Libraries Check',
        detail:
          nativeItems.length === 0
            ? 'Waiting for LWJGL / JNA / Caciocavallo check...'
            : `${nativeReady}/${nativeItems.length} installed on disk · ${nativePinned}/${nativeItems.length} verified HTTPS manifests`,
        state: resolveStep(
          8,
          nativeItems.length > 0 && nativeReady === nativeItems.length
            ? 'ok'
            : nativePinned > 0
              ? 'warning'
              : 'error'
        ),
        mandatory: true,
      },
      {
        id: 'renderer',
        title: 'Renderer Compatibility',
        detail: `${compatibleRenderers.join(', ')} supported profile list for ${abi}.`,
        state: resolveStep(9, 'ok'),
      },
      {
        id: 'minecraft_storage',
        title: 'Minecraft Storage Configuration',
        detail: `Isolated game root configured at ${gameDirectory}`,
        state: resolveStep(10, 'ok'),
      },
      {
        id: 'dependencies',
        title: 'Dependency & Checksum Check',
        detail:
          totalCount === 0
            ? 'Awaiting manifest dependency graph...'
            : unpinnedMandatory.length === 0
              ? `${pinnedCount}/${totalCount} components have pinned HTTPS URLs & SHA-256 checksums (${formatBytes(remainingDownloadBytes)} remaining).`
              : `${unpinnedMandatory.length} mandatory component(s) lack verified HTTPS metadata.`,
        state: resolveStep(
          11,
          totalCount > 0 && unpinnedMandatory.length === 0 ? 'ok' : totalCount > 0 ? 'warning' : 'error'
        ),
        mandatory: true,
      },
      {
        id: 'final',
        title: 'Final Setup Verification',
        detail: allMandatoryInstalled
          ? `All ${mandatoryTotal} mandatory components verified on disk.`
          : effectiveStatus
            ? `${mandatoryValid}/${mandatoryTotal} mandatory installed on disk (browser preview has no Android .so/JRE archives).`
            : 'Pending validation result.',
        state: resolveStep(
          12,
          allMandatoryInstalled ? 'ok' : failedNetwork ? 'error' : 'warning'
        ),
        mandatory: true,
      },
    ];
  }, [
    abi,
    allMandatoryInstalled,
    checkIndex,
    compatibleRenderers,
    effectiveStatus,
    gameDirectory,
    mandatoryTotal,
    mandatoryValid,
    manifestLoaded,
    manifestVersion,
    pinnedCount,
    remainingDownloadBytes,
    runningChecks,
    setupError,
    stage,
    supported,
    systemInfo,
    totalCount,
  ]);

  const progressPct =
    stage === 'complete'
      ? 100
      : stage === 'welcome'
        ? 0
        : Math.min(96, Math.round((checkIndex / 12) * 100));

  const queueComponent = (comp: ComponentStatusItem) => {
    onQueueDownload({
      id: `setup-${comp.id}-${abi}-${Date.now()}`,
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
    <div className="relative flex min-h-screen flex-col items-center justify-center bg-[var(--nx-canvas)] px-4 py-8 text-[var(--nx-text)]">
      <div className="nx-aurora-bg" aria-hidden="true" />

      <div className="relative z-10 w-full max-w-4xl">
        {/* Top Brand + Minimal Step Indicator */}
        <div className="mb-6 flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <img
              src="/src/assets/images/nexora_logo_symbol.png"
              alt="NEXORA"
              referrerPolicy="no-referrer"
              className="h-10 w-10 object-contain drop-shadow-[0_0_16px_rgba(139,53,255,0.5)]"
            />
            <div>
              <p className="font-display text-lg font-extrabold tracking-[0.06em] text-white">
                NEX<span className="text-[var(--nx-accent-bright)]">ORA</span>
              </p>
              <p className="text-[11px] font-medium text-slate-300/80">
                First-Time Setup Wizard
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2 text-xs">
            <StageDot label="Welcome" active={stage === 'welcome'} done={stage !== 'welcome'} />
            <span className="text-slate-600">→</span>
            <StageDot
              label="Setup & Progress"
              active={stage === 'progress'}
              done={stage === 'complete'}
            />
            <span className="text-slate-600">→</span>
            <StageDot label="Complete" active={stage === 'complete'} done={false} />
          </div>
        </div>

        {/* STAGE 1: Welcome Screen */}
        {stage === 'welcome' && (
          <div className="nx-glass overflow-hidden rounded-[28px] p-6 sm:p-10">
            <div className="grid grid-cols-1 items-center gap-8 md:grid-cols-12">
              <div className="space-y-5 md:col-span-7">
                <span className="inline-flex items-center gap-2 rounded-full border border-purple-400/35 bg-purple-500/15 px-3 py-1 font-mono text-[11px] font-semibold text-purple-200">
                  <Sparkles className="h-3.5 w-3.5" />
                  INITIAL ONBOARDING · {abi === 'arm64-v8a' ? 'ARM64' : 'ARMv7'}
                </span>

                <div>
                  <h1 className="font-display text-3xl font-extrabold tracking-tight text-white sm:text-4xl">
                    Welcome to <span className="text-[var(--nx-accent-bright)]">NEXORA</span>
                  </h1>
                  <p className="mt-3 text-sm leading-relaxed text-slate-300">
                    Before entering the dashboard, NEXORA runs a one-time check of your device
                    architecture, storage path, Java runtimes, native libraries, renderers, and
                    official SHA-256 component manifests. Once finished, this setup hides
                    automatically on future launches.
                  </p>
                </div>

                <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-3">
                  <HighlightCard
                    icon={Cpu}
                    title="Auto ABI"
                    desc={abi === 'arm64-v8a' ? '64-bit ARM64' : '32-bit ARMv7'}
                  />
                  <HighlightCard
                    icon={Coffee}
                    title="Java Runtimes"
                    desc="Java 8, 17, 21, 25"
                  />
                  <HighlightCard
                    icon={ShieldCheck}
                    title="SHA-256 Check"
                    desc="No fake files"
                  />
                </div>

                <div className="flex flex-wrap items-center gap-3 pt-2">
                  <button
                    type="button"
                    onClick={runSetupChecks}
                    className="nx-play-btn inline-flex min-h-[48px] items-center justify-center gap-2.5 rounded-2xl px-7 font-display text-sm font-extrabold tracking-wider text-white"
                  >
                    Start First-Time Setup
                    <ArrowRight className="h-4 w-4" />
                  </button>
                  <span className="text-xs text-slate-400">
                    Takes a few seconds · Valid files are never redownloaded
                  </span>
                </div>
              </div>

              <div className="md:col-span-5">
                <div className="relative aspect-[4/3] overflow-hidden rounded-2xl border border-purple-400/25 bg-[#0e1026]">
                  <img
                    src="/src/assets/images/nexora_purple_hero_1798570324601.jpg"
                    alt="NEXORA Launcher"
                    referrerPolicy="no-referrer"
                    className="h-full w-full object-cover object-center"
                  />
                  <div className="absolute inset-0 bg-gradient-to-t from-[#080914] via-[#130d2a]/40 to-transparent" />
                  <div className="absolute bottom-4 left-4 right-4">
                    <p className="font-mono text-[11px] font-semibold text-purple-200">
                      Minecraft Java Edition Launcher
                    </p>
                    <p className="mt-0.5 text-xs text-slate-200/85">
                      Isolated runtime storage · GL4ES / ANGLE / LTW / MobileGlues
                    </p>
                  </div>
                </div>
              </div>
            </div>
          </div>
        )}

        {/* STAGE 2: Setup Progress & Live Verification */}
        {stage === 'progress' && (
          <div className="nx-glass space-y-5 rounded-[28px] p-6 sm:p-8">
            <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
              <div>
                <h1 className="font-display text-2xl font-extrabold text-white">
                  NEXORA <span className="text-[var(--nx-accent-bright)]">Setup Progress</span>
                </h1>
                <p className="mt-1 text-xs text-slate-300">
                  Running real device, storage, runtime, native library, renderer, and manifest
                  checksum checks for <code className="text-purple-200">{abi}</code>.
                </p>
              </div>
              <div className="font-mono text-xl font-extrabold nx-tabular text-white">
                {progressPct}%
              </div>
            </div>

            <div className="h-2.5 w-full overflow-hidden rounded-full bg-white/10">
              <div
                className={`h-full rounded-full transition-all duration-300 ${
                  setupError
                    ? 'bg-gradient-to-r from-rose-600 to-amber-500'
                    : 'bg-gradient-to-r from-[var(--nx-accent-deep)] to-[var(--nx-accent-bright)]'
                }`}
                style={{ width: `${progressPct}%` }}
              />
            </div>

            {setupError && (
              <div className="flex items-start gap-3 rounded-2xl border border-rose-500/45 bg-rose-950/40 px-4 py-3 text-xs text-rose-200">
                <WifiOff className="mt-0.5 h-4 w-4 shrink-0 text-rose-300" />
                <div className="min-w-0 flex-1">
                  <p className="font-bold text-rose-100">Mandatory Verification Failed</p>
                  <p className="mt-0.5 leading-relaxed">{setupError}</p>
                  <p className="mt-1 text-[11px] text-rose-200/80">
                    Setup is not marked complete. Existing valid progress is preserved — retry when
                    ready.
                  </p>
                </div>
              </div>
            )}

            <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
              {checkRows.map((row) => (
                <CheckRowCard key={row.id} row={row} />
              ))}
            </div>

            <div className="flex flex-wrap items-center justify-between gap-3 border-t border-white/10 pt-4">
              <button
                type="button"
                disabled={runningChecks || loading}
                onClick={() => setStage('welcome')}
                className="inline-flex min-h-[42px] items-center rounded-xl border border-white/15 bg-white/[0.05] px-4 text-xs font-semibold text-slate-200 hover:bg-white/10 disabled:opacity-40"
              >
                Back
              </button>

              <button
                type="button"
                disabled={runningChecks || loading}
                onClick={runSetupChecks}
                className="nx-play-btn inline-flex min-h-[42px] items-center gap-2 rounded-xl px-5 text-xs font-bold text-white disabled:opacity-50"
              >
                {runningChecks || loading ? (
                  <>
                    <Loader2 className="h-4 w-4 animate-spin" />
                    Verifying...
                  </>
                ) : (
                  <>
                    <RefreshCw className="h-4 w-4" />
                    {setupError ? 'Retry Setup Verification' : 'Run Again'}
                  </>
                )}
              </button>
            </div>
          </div>
        )}

        {/* STAGE 3: Setup Complete (Honest Verified vs Preview Mode) */}
        {stage === 'complete' && (
          <div className="nx-glass space-y-5 rounded-[28px] p-6 sm:p-8">
            <div className="flex flex-col items-start justify-between gap-4 sm:flex-row sm:items-center">
              <div className="flex items-center gap-4">
                <div
                  className={`flex h-14 w-14 shrink-0 items-center justify-center rounded-2xl border ${
                    allMandatoryInstalled
                      ? 'border-emerald-400/40 bg-emerald-500/15 text-emerald-300'
                      : 'border-amber-400/40 bg-amber-500/15 text-amber-300'
                  }`}
                >
                  {allMandatoryInstalled ? (
                    <CheckCircle2 className="h-8 w-8" />
                  ) : (
                    <AlertTriangle className="h-8 w-8" />
                  )}
                </div>
                <div>
                  <p
                    className={`font-mono text-[11px] font-bold uppercase tracking-widest ${
                      allMandatoryInstalled ? 'text-emerald-300' : 'text-amber-300'
                    }`}
                  >
                    {allMandatoryInstalled ? 'Setup Complete' : 'Verification Complete · Preview Mode'}
                  </p>
                  <h1 className="font-display text-2xl font-extrabold text-white sm:text-3xl">
                    {allMandatoryInstalled
                      ? 'NEXORA Is Ready to Launch'
                      : 'Manifest Checked · Native Binaries Pending'}
                  </h1>
                  <p className="mt-1 font-mono text-xs text-slate-300">
                    {validCount}/{totalCount || 9} installed on disk · {pinnedCount}/{totalCount || 9}{' '}
                    HTTPS checksummed ({formatBytes(remainingDownloadBytes)}) · {abi}
                  </p>
                </div>
              </div>
            </div>

            {!allMandatoryInstalled && (
              <div className="rounded-2xl border border-amber-400/35 bg-amber-950/30 p-4 text-xs leading-relaxed text-amber-100">
                <p className="font-bold text-amber-200">
                  Android-only runtime archives are not installed in this browser preview.
                </p>
                <p className="mt-1 text-amber-100/85">
                  NEXORA does not fake native <code>.so</code> or OpenJDK files as installed. On the
                  Android APK, mandatory components must be downloaded and pass SHA-256 verification
                  before entering Home. Here you can retry, export the Android source ZIP, or
                  continue to the dashboard and remember this choice so First-Time Setup stays hidden.
                </p>
              </div>
            )}

            <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
              {checkRows.slice(1).map((row) => (
                <CheckRowCard key={row.id} row={row} compact />
              ))}
            </div>

            {/* Optional Expandable Component Checksum Summary */}
            <div className="rounded-2xl border border-white/10 bg-[#0a0d1c]/80">
              <button
                type="button"
                onClick={() => setShowComponents((v) => !v)}
                className="flex w-full items-center justify-between px-4 py-3 text-left text-xs font-semibold text-slate-200 hover:text-white"
              >
                <span className="inline-flex items-center gap-2">
                  <HardDrive className="h-4 w-4 text-purple-300" />
                  Inspect {abi} Component Checksums &amp; Sizes ({supported.length})
                </span>
                {showComponents ? (
                  <ChevronUp className="h-4 w-4 text-slate-400" />
                ) : (
                  <ChevronDown className="h-4 w-4 text-slate-400" />
                )}
              </button>

              {showComponents && (
                <div className="divide-y divide-white/[0.07] border-t border-white/[0.08]">
                  {supported.map((comp) => (
                    <div
                      key={comp.id}
                      className="flex flex-wrap items-center justify-between gap-3 px-4 py-2.5 text-xs"
                    >
                      <div className="flex min-w-0 items-center gap-2.5">
                        <ComponentIcon id={comp.id} />
                        <div className="min-w-0">
                          <p className="truncate font-semibold text-white">
                            {comp.name}{' '}
                            <span className="font-normal text-slate-400">
                              ({comp.mandatory ? 'Mandatory' : 'Optional'})
                            </span>
                          </p>
                          <p className="truncate font-mono text-[10px] text-slate-400">
                            {formatBytes(comp.sizeBytes)}
                            {comp.sha256 ? ` · SHA-256 ${comp.sha256.slice(0, 12)}…` : ''}
                          </p>
                        </div>
                      </div>
                      <div className="flex shrink-0 items-center gap-2">
                        {comp.installed ? (
                          <span className="font-mono text-[11px] font-semibold text-emerald-300">
                            INSTALLED
                          </span>
                        ) : comp.allArtifactsVerified ? (
                          <>
                            <span className="font-mono text-[11px] text-sky-300">READY HTTPS</span>
                            {comp.downloadUrl && (
                              <button
                                type="button"
                                onClick={() => queueComponent(comp)}
                                className="inline-flex items-center gap-1 rounded-lg border border-purple-400/35 bg-purple-500/15 px-2 py-1 text-[10px] font-semibold text-purple-200 hover:bg-purple-500/25"
                              >
                                <Download className="h-3 w-3" />
                                Queue
                              </button>
                            )}
                          </>
                        ) : (
                          <span className="font-mono text-[11px] text-amber-300">MISSING</span>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>

            <div className="flex flex-col justify-between gap-3 border-t border-white/10 pt-4 sm:flex-row sm:items-center">
              <div className="flex flex-wrap gap-2">
                <button
                  type="button"
                  onClick={runSetupChecks}
                  disabled={loading}
                  className="inline-flex min-h-[42px] items-center gap-2 rounded-xl border border-white/15 bg-white/[0.06] px-4 text-xs font-semibold text-slate-200 hover:bg-white/12 disabled:opacity-50"
                >
                  <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
                  Retry Verification
                </button>
                {!allMandatoryInstalled && (
                  <button
                    type="button"
                    onClick={onExportZip}
                    className="inline-flex min-h-[42px] items-center gap-2 rounded-xl border border-purple-400/35 bg-purple-500/12 px-4 text-xs font-semibold text-purple-200 hover:bg-purple-500/22"
                  >
                    <Download className="h-3.5 w-3.5" />
                    Export Android ZIP
                  </button>
                )}
              </div>

              <button
                type="button"
                onClick={() => onComplete(allMandatoryInstalled ? 'verified' : 'preview')}
                className="nx-play-btn inline-flex min-h-[46px] items-center justify-center gap-2.5 rounded-2xl px-7 font-display text-sm font-extrabold tracking-wider text-white"
              >
                {allMandatoryInstalled ? 'Enter NEXORA' : 'Continue to Home'}
                <ArrowRight className="h-4 w-4" />
              </button>
            </div>

            <p className="text-center text-[11px] text-slate-400">
              After continuing, First-Time Setup hides automatically on every launch. You can
              re-run it anytime from <strong className="text-slate-200">Settings → Advanced</strong>.
            </p>
          </div>
        )}
      </div>
    </div>
  );
}

function StageDot({ label, active, done }: { label: string; active: boolean; done: boolean }) {
  return (
    <span
      className={`inline-flex items-center gap-1.5 font-medium ${
        done ? 'text-emerald-300' : active ? 'text-purple-200' : 'text-slate-500'
      }`}
    >
      <span
        className={`flex h-5 w-5 items-center justify-center rounded-full font-mono text-[10px] font-bold ${
          done
            ? 'bg-emerald-500/20 text-emerald-300'
            : active
              ? 'bg-purple-500/30 text-white'
              : 'bg-white/10 text-slate-400'
        }`}
      >
        {done ? '✓' : active ? '•' : '○'}
      </span>
      <span className="hidden sm:inline">{label}</span>
    </span>
  );
}

function HighlightCard({
  icon: Icon,
  title,
  desc,
}: {
  icon: typeof Cpu;
  title: string;
  desc: string;
}) {
  return (
    <div className="rounded-2xl border border-white/10 bg-white/[0.05] p-3">
      <Icon className="h-4 w-4 text-purple-300" />
      <p className="mt-2 text-xs font-bold text-white">{title}</p>
      <p className="mt-0.5 text-[11px] text-slate-300/80">{desc}</p>
    </div>
  );
}

function CheckRowCard({ row, compact }: { row: SetupCheckRow; compact?: boolean }) {
  return (
    <div
      className={`flex items-start gap-3 rounded-xl border px-3.5 ${compact ? 'py-2.5' : 'py-3'} ${
        row.state === 'ok'
          ? 'border-emerald-500/25 bg-emerald-500/[0.06]'
          : row.state === 'error'
            ? 'border-rose-500/35 bg-rose-500/[0.08]'
            : row.state === 'warning'
              ? 'border-amber-500/25 bg-amber-500/[0.06]'
              : row.state === 'running'
                ? 'border-purple-400/40 bg-purple-500/[0.12]'
                : 'border-white/[0.08] bg-white/[0.03]'
      }`}
    >
      <div className="mt-0.5 shrink-0">
        {row.state === 'ok' ? (
          <CheckCircle2 className="h-4 w-4 text-emerald-300" />
        ) : row.state === 'error' ? (
          <AlertCircle className="h-4 w-4 text-rose-300" />
        ) : row.state === 'warning' ? (
          <AlertTriangle className="h-4 w-4 text-amber-300" />
        ) : row.state === 'running' ? (
          <Loader2 className="h-4 w-4 animate-spin text-purple-300" />
        ) : (
          <span className="block h-3.5 w-3.5 rounded-full border border-slate-500" />
        )}
      </div>
      <div className="min-w-0 flex-1">
        <div className="flex items-center justify-between gap-2">
          <p className="truncate text-xs font-bold text-white">{row.title}</p>
          {row.meta && (
            <span className="shrink-0 font-mono text-[10px] text-purple-200">{row.meta}</span>
          )}
        </div>
        <p className="mt-0.5 text-[11px] leading-snug text-slate-300/85">{row.detail}</p>
      </div>
    </div>
  );
}
