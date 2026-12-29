import { useState } from 'react';
import {
  AlertTriangle,
  ArrowRight,
  Box,
  CheckCircle2,
  Clock,
  Coffee,
  Cpu,
  Download,
  FolderOpen,
  Gamepad2,
  Layers,
  Loader2,
  Play,
  Rocket,
  SlidersHorizontal,
  Sparkles,
  Zap,
} from 'lucide-react';
import type {
  ActivityEvent,
  ComponentStatusResponse,
  DownloadQueueItem,
  LaunchConfigModel,
  MojangManifest,
  NavTabId,
  OfflineProfile,
  ProjectFileEntry,
} from '../types';
import { recommendedJavaForVersion } from '../utils/storage';
import { GrassBlockIcon } from './LauncherIcons';

interface DashboardViewProps {
  manifest: MojangManifest | null;
  manifestLoading: boolean;
  manifestError: string | null;
  selectedVersionId: string;
  onSelectVersion: (id: string) => void;
  config: LaunchConfigModel;
  detectedAbi: 'arm64-v8a' | 'armeabi-v7a';
  onUpdateConfig: React.Dispatch<React.SetStateAction<LaunchConfigModel>>;
  activeOfflineProfile: OfflineProfile | null;
  componentStatus: ComponentStatusResponse | null;
  componentLoading: boolean;
  projectFiles: ProjectFileEntry[];
  activity: ActivityEvent[];
  downloads: DownloadQueueItem[];
  installedContentCount: number;
  onNavigate: (tab: NavTabId, loaderPreset?: 'fabric' | 'forge' | 'quilt') => void;
  onPlayClick: () => void;
  onExportZip: () => void;
}

function ArcGauge({
  percent,
  label,
  valueText,
  subText,
  icon,
}: {
  percent: number;
  label: string;
  valueText: string;
  subText: string;
  icon: React.ReactNode;
}) {
  const clamped = Math.max(0, Math.min(100, percent));
  const radius = 38;
  const circumference = Math.PI * radius; // semicircle
  const dashOffset = circumference - (clamped / 100) * circumference;

  return (
    <div className="flex flex-col items-center rounded-xl bg-[#0b0e1e]/75 px-3 py-3.5 text-center">
      <div className="relative h-[58px] w-[100px]">
        <svg viewBox="0 0 100 60" className="h-full w-full overflow-visible" aria-hidden="true">
          <path
            d="M 12 52 A 38 38 0 0 1 88 52"
            fill="none"
            stroke="rgba(255,255,255,0.1)"
            strokeWidth="7"
            strokeLinecap="round"
          />
          <path
            d="M 12 52 A 38 38 0 0 1 88 52"
            fill="none"
            stroke="url(#nxArcGrad)"
            strokeWidth="7"
            strokeLinecap="round"
            strokeDasharray={circumference}
            strokeDashoffset={dashOffset}
            className="transition-[stroke-dashoffset] duration-300"
          />
          <defs>
            <linearGradient id="nxArcGrad" x1="0%" y1="0%" x2="100%" y2="0%">
              <stop offset="0%" stopColor="var(--nx-accent-deep)" />
              <stop offset="100%" stopColor="var(--nx-accent-bright)" />
            </linearGradient>
          </defs>
        </svg>
        <div className="absolute inset-x-0 bottom-1 flex items-center justify-center text-slate-300">
          {icon}
        </div>
      </div>
      <p className="mt-1 text-[11px] font-medium text-slate-400">{label}</p>
      <p className="mt-0.5 font-mono text-base font-bold nx-tabular text-white">{valueText}</p>
      <p className="text-[10px] nx-tabular text-slate-500">{subText}</p>
    </div>
  );
}

export function DashboardView({
  manifest,
  manifestLoading,
  manifestError,
  selectedVersionId,
  onSelectVersion,
  config,
  detectedAbi,
  onUpdateConfig,
  activeOfflineProfile,
  componentStatus,
  componentLoading,
  projectFiles,
  activity,
  downloads,
  installedContentCount,
  onNavigate,
  onPlayClick,
  onExportZip,
}: DashboardViewProps) {
  const [heroIndex, setHeroIndex] = useState(0);

  const activeVersion = selectedVersionId || manifest?.latest.release || '1.21.4';
  const requiredJava = recommendedJavaForVersion(activeVersion);
  const maxRamMb = detectedAbi === 'armeabi-v7a' ? 2048 : 8192;
  const effectiveRamMb = Math.min(config.allocatedRamMb, maxRamMb);
  const ramRatio = Math.round((effectiveRamMb / maxRamMb) * 100);

  const supportedComponents =
    componentStatus?.components.filter((c) => c.supportedOnAbi) ?? [];
  const availableComponents = supportedComponents.filter((c) => c.available).length;
  const totalComponents = supportedComponents.length || 9;
  const componentsPct = totalComponents > 0 ? Math.round((availableComponents / totalComponents) * 100) : 0;

  const isFullyReady = Boolean(componentStatus?.canInstall) && !manifestError;
  const latestRelease = manifest?.latest.release ?? activeVersion;
  const latestSnapshot = manifest?.latest.snapshot ?? '—';

  const heroSlides = [
    {
      kicker: 'NEXORA LAUNCHER',
      title: 'Play Minecraft with More Freedom',
      subtitle:
        'A focused, modern launcher studio for Minecraft Java Edition on Android ARM64 & ARMv7.',
      image: '/src/assets/images/nexora_purple_hero_1798570324601.jpg',
      alt: 'Purple-lit voxel castle landscape with adventurer',
      ctaLabel: 'Play Now',
      ctaIcon: Play,
      onCta: onPlayClick,
    },
    {
      kicker: 'OFFICIAL MOJANG FEED',
      title: `Minecraft ${latestRelease} Ready to Configure`,
      subtitle: manifest
        ? `${manifest.versions.length} versions indexed · Latest snapshot ${latestSnapshot} · Direct official metadata.`
        : 'Connects directly to piston-meta.mojang.com for verified checksums and Java requirements.',
      image: '/src/assets/images/nexora_hero_banner_1798568818811.jpg',
      alt: 'Minecraft mountain valley landscape banner',
      ctaLabel: 'Manage Versions',
      ctaIcon: Layers,
      onCta: () => onNavigate('versions'),
    },
    {
      kicker: 'MODRINTH EXPLORER',
      title: 'Mods, Resource Packs & Shaders',
      subtitle: `Browse verified packages for ${activeVersion}, queue downloads, and manage your local library.`,
      image: '/src/assets/images/nexora_shader_preview_1798568819192.jpg',
      alt: 'Minecraft shader water reflection preview',
      ctaLabel: 'Browse Shaders',
      ctaIcon: Sparkles,
      onCta: () => onNavigate('shaders'),
    },
  ];

  const activeSlide = heroSlides[heroIndex];
  const SlideIcon = activeSlide.ctaIcon;

  const quickVersionPicks = (() => {
    const fallback = [latestRelease, '1.20.4', '1.16.5'];
    if (!manifest) return fallback;
    const picks: string[] = [];
    for (const id of fallback) {
      if (manifest.versions.some((v) => v.id === id) && !picks.includes(id)) picks.push(id);
    }
    return picks;
  })();

  const recentFeed =
    activity.length > 0
      ? activity.slice(0, 3)
      : [
          {
            id: 'live-manifest',
            kind: 'version' as const,
            title: manifest ? `Minecraft ${manifest.latest.release}` : 'Mojang Manifest',
            detail: manifestLoading
              ? 'Syncing official index...'
              : manifestError
                ? 'Offline · check connection'
                : manifest
                  ? `${manifest.versions.length} versions indexed`
                  : 'Ready to sync',
            timestamp: manifest ? 'Live' : '—',
            tone: (manifest ? 'success' : 'warning') as ActivityEvent['tone'],
          },
          {
            id: 'live-components',
            kind: 'installer' as const,
            title: `Runtime Components (${detectedAbi === 'arm64-v8a' ? 'ARM64' : 'ARMv7'})`,
            detail: componentLoading
              ? 'Scanning assets/components/...'
              : `${availableComponents}/${totalComponents} local archives available`,
            timestamp: 'Disk',
            tone: (isFullyReady ? 'success' : 'info') as ActivityEvent['tone'],
          },
          {
            id: 'live-library',
            kind: 'mod' as const,
            title: 'Local Content & Queue',
            detail: `${installedContentCount} saved items · ${downloads.length} queued downloads`,
            timestamp: 'Local',
            tone: 'info' as ActivityEvent['tone'],
          },
        ];

  return (
    <div className="nx-fade-in flex flex-col gap-4">
      {/* Row 1: Hero Banner + Game Info Card */}
      <section className="grid grid-cols-1 items-stretch gap-4 lg:grid-cols-12">
        {/* Hero Carousel Card */}
        <div className="relative min-h-[260px] overflow-hidden rounded-2xl border border-purple-500/25 bg-[#0c0f20] sm:min-h-[296px] lg:col-span-8">
          <img
            key={activeSlide.image}
            src={activeSlide.image}
            alt={activeSlide.alt}
            referrerPolicy="no-referrer"
            className="h-full w-full object-cover object-center transition-opacity duration-300"
          />
          <div className="absolute inset-0 bg-gradient-to-r from-[#070914]/95 via-[#0b0e20]/75 to-transparent" />
          <div className="absolute inset-0 bg-gradient-to-t from-[#070914]/85 via-transparent to-[#070914]/20" />

          <div className="absolute inset-0 flex flex-col justify-between p-5 sm:p-8">
            <div className="max-w-lg">
              <span className="inline-block rounded-md bg-[var(--nx-accent)] px-2.5 py-1 font-display text-[11px] font-bold tracking-wide text-white">
                {activeSlide.kicker}
              </span>
              <h1 className="mt-3.5 font-display text-2xl font-extrabold leading-tight tracking-tight text-white sm:text-4xl">
                {activeSlide.title}
              </h1>
              <p className="mt-2.5 max-w-md text-sm leading-relaxed text-slate-200/90">
                {activeSlide.subtitle}
              </p>
            </div>

            <div className="mt-5 flex flex-wrap items-center justify-between gap-4">
              <div className="flex flex-wrap items-center gap-3">
                <button
                  type="button"
                  onClick={activeSlide.onCta}
                  className="nx-play-btn inline-flex min-h-[46px] items-center gap-2.5 whitespace-nowrap rounded-xl px-6 py-2.5 text-sm font-bold text-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-purple-300"
                >
                  <SlideIcon className="h-4 w-4 fill-current" />
                  <span>{activeSlide.ctaLabel}</span>
                  <ArrowRight className="h-4 w-4" />
                </button>
                <div className="hidden items-center gap-1.5 sm:flex">
                  {quickVersionPicks.map((verId) => (
                    <button
                      key={verId}
                      type="button"
                      onClick={() => onSelectVersion(verId)}
                      className={`rounded-lg px-2.5 py-1.5 font-mono text-[11px] nx-tabular font-medium transition-colors ${
                        activeVersion === verId
                          ? 'bg-purple-600/40 text-white border border-purple-400/60'
                          : 'bg-[#090c1a]/75 text-slate-300 border border-white/10 hover:border-purple-400/40'
                      }`}
                    >
                      {verId}
                    </button>
                  ))}
                </div>
              </div>

              {/* Slide Dots */}
              <div className="flex items-center gap-2" role="tablist" aria-label="Featured slides">
                {heroSlides.map((s, idx) => (
                  <button
                    key={s.kicker}
                    type="button"
                    role="tab"
                    aria-selected={heroIndex === idx}
                    aria-label={`Slide ${idx + 1}: ${s.title}`}
                    onClick={() => setHeroIndex(idx)}
                    className={`h-2 rounded-full transition-all ${
                      heroIndex === idx
                        ? 'w-6 bg-[var(--nx-accent-bright)]'
                        : 'w-2 bg-white/30 hover:bg-white/55'
                    }`}
                  />
                ))}
              </div>
            </div>
          </div>
        </div>

        {/* Game Info Panel */}
        <aside className="nx-glass flex flex-col justify-between rounded-2xl p-5 lg:col-span-4">
          <div className="flex items-center justify-between gap-2">
            <h2 className="font-display text-sm font-bold text-white">Game Info</h2>
            <button
              type="button"
              onClick={() => onNavigate('settings')}
              className="inline-flex items-center gap-1 text-xs font-medium text-purple-300 hover:text-purple-200"
            >
              Quick Edit
              <ArrowRight className="h-3 w-3" />
            </button>
          </div>

          <div className="mt-4 divide-y divide-white/[0.06]">
            <button
              type="button"
              onClick={() => onNavigate('versions')}
              className="flex w-full items-center gap-3.5 py-2.5 text-left transition-colors hover:text-purple-200"
            >
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-[#0b0e1e]">
                <GrassBlockIcon variant="grass" />
              </div>
              <div className="min-w-0 flex-1">
                <p className="text-[11px] text-slate-400">Minecraft Version</p>
                <p className="truncate font-mono text-sm font-bold nx-tabular text-white">
                  {activeVersion}
                </p>
              </div>
            </button>

            <button
              type="button"
              onClick={() => onNavigate('settings')}
              className="flex w-full items-center gap-3.5 py-2.5 text-left transition-colors hover:text-purple-200"
            >
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-amber-500/15 text-amber-300">
                <Coffee className="h-5 w-5" />
              </div>
              <div className="min-w-0 flex-1">
                <p className="text-[11px] text-slate-400">Java Runtime</p>
                <p className="truncate font-mono text-sm font-bold nx-tabular text-white">
                  Java {config.javaMajor}{' '}
                  <span className="text-xs font-normal text-slate-400">
                    ({detectedAbi === 'arm64-v8a' ? 'ARM64' : 'ARMv7'})
                  </span>
                </p>
              </div>
            </button>

            <div className="flex items-center gap-3.5 py-2.5">
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-sky-500/15 text-sky-400">
                <Cpu className="h-5 w-5" />
              </div>
              <div className="min-w-0 flex-1">
                <div className="flex items-center justify-between gap-2">
                  <p className="text-[11px] text-slate-400">RAM Allocation</p>
                  <span className="font-mono text-xs nx-tabular font-semibold text-white">
                    {(effectiveRamMb / 1024).toFixed(1)} GB / {(maxRamMb / 1024).toFixed(0)} GB
                  </span>
                </div>
                <input
                  type="range"
                  min={512}
                  max={maxRamMb}
                  step={256}
                  value={effectiveRamMb}
                  onChange={(e) =>
                    onUpdateConfig((prev) => ({ ...prev, allocatedRamMb: Number(e.target.value) }))
                  }
                  aria-label="Quick RAM allocation"
                  className="mt-1.5 w-full accent-purple-500"
                />
              </div>
            </div>

            <button
              type="button"
              onClick={() => onNavigate('settings')}
              className="flex w-full items-center gap-3.5 py-2.5 text-left transition-colors hover:text-purple-200"
            >
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-purple-500/20 text-purple-300">
                <Box className="h-5 w-5" />
              </div>
              <div className="min-w-0 flex-1">
                <p className="text-[11px] text-slate-400">Renderer &amp; Profile</p>
                <p className="truncate font-mono text-sm font-bold text-white">
                  {config.renderer}{' '}
                  <span className="text-xs font-normal text-slate-400">
                    · {activeOfflineProfile ? activeOfflineProfile.username : 'Not signed in'}
                  </span>
                </p>
              </div>
            </button>
          </div>
        </aside>
      </section>

      {/* Row 2: Quick Actions + Recent Activity + Status Launcher */}
      <section className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        {/* Quick Actions */}
        <div className="nx-panel flex flex-col justify-between rounded-2xl p-5 lg:col-span-4">
          <div className="flex items-center justify-between gap-2">
            <h2 className="inline-flex items-center gap-2 font-display text-sm font-bold text-white">
              <Zap className="h-4 w-4 text-purple-400" />
              <span>Quick Actions</span>
            </h2>
            <button
              type="button"
              onClick={() => onNavigate('settings')}
              className="inline-flex items-center gap-1 text-xs font-medium text-purple-300 hover:text-purple-200"
            >
              Settings
              <ArrowRight className="h-3 w-3" />
            </button>
          </div>

          <div className="mt-4 grid grid-cols-2 gap-2.5 sm:grid-cols-4 lg:grid-cols-2 xl:grid-cols-4">
            <button
              type="button"
              onClick={() => onNavigate('installer')}
              className="nx-panel-hover flex min-h-[96px] flex-col items-center justify-center gap-2 rounded-xl border border-white/[0.08] bg-[#161233] p-2.5 text-center"
            >
              <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-purple-500/20 text-purple-300">
                <Rocket className="h-5 w-5" />
              </span>
              <span className="text-[11px] font-semibold leading-tight text-slate-100">
                Install Components
              </span>
            </button>

            <button
              type="button"
              onClick={() => onNavigate('versions')}
              className="nx-panel-hover flex min-h-[96px] flex-col items-center justify-center gap-2 rounded-xl border border-white/[0.08] bg-[#101c33] p-2.5 text-center"
            >
              <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-sky-500/20 text-sky-300">
                <Layers className="h-5 w-5" />
              </span>
              <span className="text-[11px] font-semibold leading-tight text-slate-100">
                Manage Versions
              </span>
            </button>

            <button
              type="button"
              onClick={() => onNavigate('files')}
              className="nx-panel-hover flex min-h-[96px] flex-col items-center justify-center gap-2 rounded-xl border border-white/[0.08] bg-[#0f2429] p-2.5 text-center"
            >
              <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-emerald-500/20 text-emerald-300">
                <FolderOpen className="h-5 w-5" />
              </span>
              <span className="text-[11px] font-semibold leading-tight text-slate-100">
                Open Files
              </span>
            </button>

            <button
              type="button"
              onClick={() => onNavigate('settings')}
              className="nx-panel-hover flex min-h-[96px] flex-col items-center justify-center gap-2 rounded-xl border border-white/[0.08] bg-[#241a2b] p-2.5 text-center"
            >
              <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-amber-500/20 text-amber-300">
                <Gamepad2 className="h-5 w-5" />
              </span>
              <span className="text-[11px] font-semibold leading-tight text-slate-100">
                Custom Controls
              </span>
            </button>
          </div>
        </div>

        {/* Recent Activity */}
        <div className="nx-panel flex flex-col justify-between rounded-2xl p-5 lg:col-span-5">
          <div className="flex items-center justify-between gap-2">
            <h2 className="inline-flex items-center gap-2 font-display text-sm font-bold text-white">
              <Clock className="h-4 w-4 text-purple-400" />
              <span>Recent Activity</span>
            </h2>
            <button
              type="button"
              onClick={() => onNavigate('downloads')}
              className="inline-flex items-center gap-1 text-xs font-medium text-purple-300 hover:text-purple-200"
            >
              Queue ({downloads.length})
              <ArrowRight className="h-3 w-3" />
            </button>
          </div>

          <div className="mt-3 divide-y divide-white/[0.06]">
            {recentFeed.map((item) => (
              <div key={item.id} className="flex items-center justify-between gap-3 py-2.5">
                <div className="min-w-0 flex-1">
                  <p className="truncate text-xs font-semibold text-white">{item.title}</p>
                  <p className="truncate text-[11px] text-slate-400">
                    {item.detail} · <span className="font-mono nx-tabular">{item.timestamp}</span>
                  </p>
                </div>
                {item.tone === 'success' ? (
                  <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-400" />
                ) : item.tone === 'warning' ? (
                  <AlertTriangle className="h-4 w-4 shrink-0 text-amber-400" />
                ) : (
                  <Clock className="h-4 w-4 shrink-0 text-purple-300" />
                )}
              </div>
            ))}
          </div>
        </div>

        {/* Status Launcher (Honest Real Status) */}
        <div className="nx-panel flex flex-col items-center justify-center rounded-2xl p-5 text-center lg:col-span-3">
          <div
            className={`flex h-16 w-16 items-center justify-center rounded-full border-[3px] ${
              componentLoading
                ? 'border-purple-400/50 bg-purple-500/10 text-purple-300'
                : isFullyReady
                  ? 'border-emerald-400/80 bg-emerald-500/10 text-emerald-400'
                  : 'border-purple-500/80 bg-purple-500/12 text-purple-300'
            }`}
          >
            {componentLoading ? (
              <Loader2 className="h-7 w-7 animate-spin" />
            ) : isFullyReady ? (
              <CheckCircle2 className="h-8 w-8" />
            ) : (
              <AlertTriangle className="h-7 w-7" />
            )}
          </div>
          <p className="mt-3 font-display text-sm font-bold text-white">
            {componentLoading
              ? 'Checking packages...'
              : isFullyReady
                ? 'Everything is ready!'
                : 'Components incomplete'}
          </p>
          <p className="mt-1 text-xs leading-relaxed text-slate-400">
            {manifestError
              ? 'Mojang manifest offline.'
              : isFullyReady
                ? `All ${availableComponents} archives verified for ${detectedAbi}.`
                : `${availableComponents}/${totalComponents} local archives found. Open Installer to inspect.`}
          </p>
          <button
            type="button"
            onClick={() => onNavigate(isFullyReady ? 'versions' : 'installer')}
            className="mt-3 text-xs font-semibold text-purple-300 hover:text-purple-200"
          >
            {isFullyReady ? 'Launch configuration →' : 'Inspect Installer →'}
          </button>
        </div>
      </section>

      {/* Row 3: Real Allocation & Readiness Gauges + Android Project Card */}
      <section className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div className="nx-panel rounded-2xl p-5 lg:col-span-7">
          <div className="flex items-center justify-between gap-2">
            <h2 className="inline-flex items-center gap-2 font-display text-sm font-bold text-white">
              <SlidersHorizontal className="h-4 w-4 text-purple-400" />
              <span>Launcher Allocation &amp; Readiness</span>
            </h2>
            <button
              type="button"
              onClick={() => onNavigate('settings')}
              className="inline-flex items-center gap-1 text-xs font-medium text-purple-300 hover:text-purple-200"
            >
              Configure
              <ArrowRight className="h-3 w-3" />
            </button>
          </div>

          <div className="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-3">
            <ArcGauge
              percent={ramRatio}
              label="RAM Allocated"
              valueText={`${ramRatio}%`}
              subText={`${effectiveRamMb} / ${maxRamMb} MB`}
              icon={<Cpu className="h-4 w-4 text-purple-300" />}
            />
            <ArcGauge
              percent={componentsPct}
              label="Local Components"
              valueText={`${availableComponents}/${totalComponents}`}
              subText={detectedAbi}
              icon={<Box className="h-4 w-4 text-sky-300" />}
            />
            <ArcGauge
              percent={Math.round(config.resolutionScale * 100)}
              label="Resolution Scale"
              valueText={`${Math.round(config.resolutionScale * 100)}%`}
              subText={`FPS cap ${config.fpsLimit === 0 ? 'Unlimited' : config.fpsLimit}`}
              icon={<Sparkles className="h-4 w-4 text-emerald-300" />}
            />
          </div>
        </div>

        {/* Real Android Source & Build Export Card */}
        <div className="relative flex flex-col justify-between overflow-hidden rounded-2xl border border-purple-500/35 bg-gradient-to-br from-[#1b1140] via-[#2b1363] to-[#4c1d95] p-5 lg:col-span-5">
          <div>
            <div className="flex items-center gap-2 text-purple-200">
              <Sparkles className="h-4 w-4" />
              <span className="font-display text-sm font-bold text-white">
                Android Source &amp; Build Package
              </span>
            </div>
            <p className="mt-2 text-xs leading-relaxed text-purple-100/85">
              Export the complete native Java, XML, Gradle, and GitHub Actions source project
              for separate ARM64 &amp; ARMv7 Debug and Release APKs.
            </p>
            <p className="mt-3 font-mono text-[11px] nx-tabular text-purple-200/90">
              {projectFiles.length} source files indexed · Java {requiredJava} recommended for {activeVersion}
            </p>
          </div>

          <div className="mt-5 flex flex-wrap items-center gap-2.5">
            <button
              type="button"
              onClick={onExportZip}
              className="inline-flex min-h-[40px] items-center gap-2 whitespace-nowrap rounded-xl border border-white/25 bg-white/10 px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-white/20"
            >
              <Download className="h-3.5 w-3.5" />
              Export Android ZIP
            </button>
            <button
              type="button"
              onClick={() => onNavigate('files')}
              className="inline-flex min-h-[40px] items-center gap-1.5 whitespace-nowrap rounded-xl px-3.5 py-2 text-xs font-semibold text-purple-100 hover:bg-white/10"
            >
              Browse Files
              <ArrowRight className="h-3.5 w-3.5" />
            </button>
          </div>
        </div>
      </section>
    </div>
  );
}
