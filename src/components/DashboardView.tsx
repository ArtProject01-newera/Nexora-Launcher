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
  PackagePlus,
  Play,
  Rocket,
  SlidersHorizontal,
  Sparkles,
  User,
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
  SavedVersionProfile,
} from '../types';
import { recommendedJavaForVersion } from '../utils/storage';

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
  activeAccountLabel?: string | null;
  componentStatus: ComponentStatusResponse | null;
  componentLoading: boolean;
  projectFiles: ProjectFileEntry[];
  activity: ActivityEvent[];
  downloads: DownloadQueueItem[];
  savedProfiles: SavedVersionProfile[];
  installedContentCount: number;
  onNavigate: (tab: NavTabId, loaderPreset?: 'fabric' | 'forge' | 'quilt' | 'neoforge') => void;
  onPlayClick: () => void;
  onExportZip: () => void;
}

/** Smooth SVG circular donut progress ring inspired by the reference glass dashboard */
function ReadinessRing({ percent, label }: { percent: number; label: string }) {
  const clamped = Math.max(0, Math.min(100, percent));
  const r = 46;
  const c = 2 * Math.PI * r;
  const offset = c - (clamped / 100) * c;

  return (
    <div className="relative flex h-[126px] w-[126px] shrink-0 items-center justify-center">
      <svg viewBox="0 0 116 116" className="h-full w-full -rotate-90" aria-hidden="true">
        <defs>
          <linearGradient id="nxRingGrad" x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stopColor="#B66BFF" />
            <stop offset="55%" stopColor="#8B35FF" />
            <stop offset="100%" stopColor="#38BDF8" />
          </linearGradient>
        </defs>
        <circle
          cx="58"
          cy="58"
          r={r}
          fill="none"
          stroke="rgba(255,255,255,0.14)"
          strokeWidth="10"
        />
        <circle
          cx="58"
          cy="58"
          r={r}
          fill="none"
          stroke="url(#nxRingGrad)"
          strokeWidth="10"
          strokeLinecap="round"
          strokeDasharray={c}
          strokeDashoffset={offset}
          className="transition-[stroke-dashoffset] duration-300"
        />
      </svg>
      <div className="absolute inset-0 flex flex-col items-center justify-center text-center">
        <span className="font-display text-2xl font-extrabold nx-tabular text-white">
          {clamped}%
        </span>
        <span className="text-[11px] text-slate-200/80">{label}</span>
      </div>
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
  activeAccountLabel,
  componentStatus,
  componentLoading,
  projectFiles,
  activity,
  downloads,
  savedProfiles,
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

  const supportedComponents =
    componentStatus?.components.filter((c) => c.supportedOnAbi) ?? [];
  const installedComponents = supportedComponents.filter((c) => c.installed).length;
  const pinnedSources = supportedComponents.filter((c) => c.allArtifactsVerified).length;
  const totalComponents = supportedComponents.length || 9;
  const installedPct =
    totalComponents > 0 ? Math.round((installedComponents / totalComponents) * 100) : 0;

  const latestRelease = manifest?.latest.release ?? activeVersion;
  const lastPlayedLabel = config.lastPlayedVersionId
    ? `${config.lastPlayedVersionId} · ${config.lastPlayedAt ? config.lastPlayedAt.slice(11, 16) : 'saved'}`
    : `Latest ${latestRelease}`;

  const heroSlides = [
    {
      kicker: 'NEXORA Launcher',
      title: `Minecraft ${activeVersion}`,
      subtitle: activeAccountLabel
        ? `Playing as ${activeAccountLabel} · Java ${config.javaMajor} · ${config.renderer}`
        : activeOfflineProfile
          ? `Playing as ${activeOfflineProfile.username} (Offline Mode) · Java ${config.javaMajor} · ${config.renderer}`
          : `Java ${config.javaMajor} · ${config.renderer} · Select an account to launch.`,
      image: '/src/assets/images/nexora_purple_hero_1798570324601.jpg',
      alt: 'Purple-lit voxel castle landscape',
    },
    {
      kicker: 'Official Mojang Feed',
      title: manifest ? `Release ${latestRelease} Indexed` : 'Connect Mojang Manifest',
      subtitle: manifest
        ? `${manifest.versions.length} versions available · Snapshot ${manifest.latest.snapshot} · Direct SHA-1 verification.`
        : 'Pulls official version metadata from piston-meta.mojang.com for ARM64 & ARMv7.',
      image: '/src/assets/images/nexora_hero_banner_1798568818811.jpg',
      alt: 'Minecraft mountain valley landscape',
    },
    {
      kicker: 'Shaders & Modpacks',
      title: 'Expand Your World',
      subtitle: `Browse Fabric, Forge, Quilt, NeoForge mods, Modrinth packs, and shaders for ${activeVersion}.`,
      image: '/src/assets/images/nexora_shader_preview_1798568819192.jpg',
      alt: 'Shader water reflection scene',
    },
  ];
  const slide = heroSlides[heroIndex];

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
      ? activity.slice(0, 4)
      : [
          {
            id: 'feed-manifest',
            kind: 'version' as const,
            title: manifest ? `Mojang ${manifest.latest.release} ready` : 'Mojang Manifest',
            detail: manifestLoading
              ? 'Syncing official metadata...'
              : manifestError
                ? 'Offline · using cached config'
                : manifest
                  ? `${manifest.versions.length} versions indexed`
                  : 'Waiting for sync',
            timestamp: manifest ? 'Live' : 'Offline',
            tone: (manifest ? 'success' : 'warning') as ActivityEvent['tone'],
          },
          {
            id: 'feed-runtime',
            kind: 'installer' as const,
            title: `Runtime (${detectedAbi === 'arm64-v8a' ? 'ARM64' : 'ARMv7'})`,
            detail: componentLoading
              ? 'Inspecting disk manifests...'
              : `${installedComponents}/${totalComponents} verified · ${pinnedSources} HTTPS pinned`,
            timestamp: 'Local',
            tone: (installedComponents === totalComponents ? 'success' : 'info') as ActivityEvent['tone'],
          },
          {
            id: 'feed-library',
            kind: 'mod' as const,
            title: 'Profiles & Content',
            detail: `${savedProfiles.length} profiles · ${installedContentCount} items · ${downloads.length} tasks`,
            timestamp: 'Device',
            tone: 'info' as ActivityEvent['tone'],
          },
        ];

  const breakdownRows = [
    { label: 'Java Runtimes', value: `${supportedComponents.filter((c) => c.id.startsWith('java_') && c.installed).length}/${supportedComponents.filter((c) => c.id.startsWith('java_')).length || 3}`, dot: 'bg-emerald-300' },
    { label: 'LWJGL & Cacio', value: `${supportedComponents.filter((c) => (c.id === 'lwjgl' || c.id === 'caciocavallo') && c.installed).length}/2`, dot: 'bg-sky-300' },
    { label: 'Native Libs', value: `${supportedComponents.filter((c) => c.id === 'native_libs' && c.installed).length}/1`, dot: 'bg-purple-300' },
    { label: 'HTTPS Pinned', value: `${pinnedSources}/${totalComponents}`, dot: 'bg-indigo-300' },
  ];

  const homeStyle = config.homeLayout ?? 'zalith';
  const showHero = config.showHomeHero !== false;
  const showStatus = config.showHomeStatus !== false;
  const showQuick = config.showHomeQuickAccess !== false;
  const showActivity = config.showHomeActivity !== false;
  const isCompactHome = homeStyle === 'compact';

  const heroCard = showHero ? (
    <div
      className={`nx-glass relative flex flex-col justify-between overflow-hidden rounded-[26px] ${
        homeStyle === 'zalith'
          ? 'min-h-[268px] sm:min-h-[304px] lg:col-span-8'
          : homeStyle === 'compact'
            ? 'min-h-[210px] lg:col-span-7'
            : 'min-h-[272px] sm:min-h-[296px] lg:col-span-8'
      }`}
    >
      <img
        key={slide.image}
        src={slide.image}
        alt={slide.alt}
        referrerPolicy="no-referrer"
        className="absolute inset-0 h-full w-full object-cover object-center transition-opacity duration-300"
      />
      <div className="absolute inset-0 bg-gradient-to-r from-[#080914]/92 via-[#0d1026]/72 to-[#191038]/35" />
      <div className="absolute inset-0 bg-gradient-to-t from-[#080914]/88 via-transparent to-transparent" />

      <div className="nx-layout-card relative z-10 flex flex-1 flex-col justify-between">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="max-w-lg">
            <p className="text-xs font-semibold tracking-wide text-purple-200">{slide.kicker}</p>
            <h2
              className={`mt-1.5 font-display font-extrabold leading-tight tracking-tight text-white ${
                isCompactHome ? 'text-2xl sm:text-3xl' : 'text-3xl sm:text-4xl'
              }`}
            >
              {slide.title}
            </h2>
            <p className="mt-2 max-w-md text-sm leading-relaxed text-slate-100/85">
              {slide.subtitle}
            </p>
          </div>

          <button
            type="button"
            onClick={() => onNavigate('accounts')}
            className="flex items-center gap-2 rounded-2xl border border-white/20 bg-white/10 px-3 py-2 text-xs font-semibold text-white backdrop-blur-md transition-colors hover:bg-white/20"
          >
            <User className="nx-layout-icon h-3.5 w-3.5 text-purple-200" />
            <span className="max-w-[120px] truncate">
              {activeOfflineProfile ? activeOfflineProfile.username : 'Select Account'}
            </span>
          </button>
        </div>

        <div className="mt-6 flex flex-wrap items-end justify-between gap-4">
          <div className="flex flex-wrap items-center gap-3">
            <button
              type="button"
              onClick={onPlayClick}
              className="nx-play-btn inline-flex min-h-[48px] items-center gap-2.5 whitespace-nowrap rounded-2xl px-7 py-2.5 text-sm font-extrabold tracking-wide text-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-purple-200"
            >
              <Play className="nx-layout-icon h-4 w-4 fill-current" />
              PLAY
              <ArrowRight className="nx-layout-icon h-4 w-4" />
            </button>

            <div className="hidden items-center gap-1.5 sm:flex">
              {quickVersionPicks.map((verId) => (
                <button
                  key={verId}
                  type="button"
                  onClick={() => onSelectVersion(verId)}
                  className={`rounded-xl px-3 py-2 font-mono text-xs nx-tabular font-semibold backdrop-blur-md transition-colors ${
                    activeVersion === verId
                      ? 'border border-white/40 bg-white/22 text-white'
                      : 'border border-white/15 bg-black/35 text-slate-200 hover:bg-white/15'
                  }`}
                >
                  {verId}
                </button>
              ))}
            </div>
          </div>

          {/* Carousel Indicators */}
          <div className="flex items-center gap-2" role="tablist" aria-label="Featured slides">
            {heroSlides.map((s, idx) => (
              <button
                key={s.kicker}
                type="button"
                role="tab"
                aria-selected={heroIndex === idx}
                aria-label={s.title}
                onClick={() => setHeroIndex(idx)}
                className={`h-2 rounded-full transition-all ${
                  heroIndex === idx ? 'w-6 bg-white' : 'w-2 bg-white/35 hover:bg-white/60'
                }`}
              />
            ))}
          </div>
        </div>
      </div>
    </div>
  ) : null;

  const readinessCard = (
    <section
      className={`nx-glass nx-layout-card flex flex-col justify-between rounded-[26px] ${
        showHero
          ? homeStyle === 'compact'
            ? 'lg:col-span-5'
            : 'lg:col-span-4'
          : 'lg:col-span-12'
      }`}
    >
      <div className="flex items-center justify-between gap-2">
        <h2 className="font-display text-sm font-bold text-white">Runtime Readiness</h2>
        <button
          type="button"
          onClick={() => onNavigate('settings')}
          className="inline-flex items-center gap-1 text-xs font-medium text-purple-200 hover:text-white"
        >
          Manage
          <ArrowRight className="nx-layout-icon h-3 w-3" />
        </button>
      </div>

      <div className="my-4 flex flex-col items-center gap-4 sm:flex-row lg:flex-col xl:flex-row">
        {componentLoading ? (
          <div className="flex h-[126px] w-[126px] shrink-0 items-center justify-center rounded-full border-4 border-white/15">
            <Loader2 className="h-7 w-7 animate-spin text-purple-200" />
          </div>
        ) : (
          <ReadinessRing
            percent={installedPct}
            label={`${installedComponents}/${totalComponents} Disk`}
          />
        )}

        <div className="w-full space-y-2.5 text-xs">
          {breakdownRows.map((row) => (
            <div key={row.label} className="flex items-center justify-between gap-2">
              <span className="flex items-center gap-2 text-slate-200/85">
                <span className={`h-2 w-2 rounded-full ${row.dot}`} aria-hidden="true" />
                {row.label}
              </span>
              <span className="font-mono nx-tabular font-semibold text-white">{row.value}</span>
            </div>
          ))}
        </div>
      </div>

      <p className="text-[11px] leading-relaxed text-slate-200/75">
        Verifies actual SHA-256 receipts &amp; ELF headers on disk. Never fakes{' '}
        <span className="font-mono text-white">Installed</span> state in browser preview.
      </p>
    </section>
  );

  const statusStrip = showStatus ? (
    <section
      className={`nx-layout-grid grid grid-cols-1 sm:grid-cols-2 ${
        isCompactHome ? 'xl:grid-cols-4' : 'xl:grid-cols-4'
      }`}
    >
      <button
        type="button"
        onClick={() => onNavigate('versions')}
        className="nx-glass nx-panel-hover nx-layout-card flex items-center gap-4 rounded-[22px] text-left"
      >
        <span className="nx-orb-purple flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-white">
          <Layers className="nx-layout-icon h-5 w-5" />
        </span>
        <div className="min-w-0">
          <p className="text-xs font-medium text-slate-200/80">Selected Version</p>
          <p className="mt-0.5 truncate font-display text-xl font-extrabold nx-tabular text-white sm:text-2xl">
            {activeVersion}
          </p>
          <p className="mt-0.5 truncate text-[11px] text-emerald-200/90">{lastPlayedLabel}</p>
        </div>
      </button>

      <button
        type="button"
        onClick={() => onNavigate('settings')}
        className="nx-glass nx-panel-hover nx-layout-card flex items-center gap-4 rounded-[22px] text-left"
      >
        <span className="nx-orb-indigo flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-white">
          <Coffee className="nx-layout-icon h-5 w-5" />
        </span>
        <div className="min-w-0">
          <p className="text-xs font-medium text-slate-200/80">Java Runtime</p>
          <p className="mt-0.5 truncate font-display text-xl font-extrabold nx-tabular text-white sm:text-2xl">
            Java {config.javaMajor}
          </p>
          <p className="mt-0.5 truncate text-[11px] text-slate-200/75">
            Rec. Java {requiredJava} · {detectedAbi === 'arm64-v8a' ? 'ARM64' : 'ARMv7'}
          </p>
        </div>
      </button>

      <button
        type="button"
        onClick={() => onNavigate('settings')}
        className="nx-glass nx-panel-hover nx-layout-card flex items-center gap-4 rounded-[22px] text-left"
      >
        <span className="nx-orb-cyan flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-white">
          <Cpu className="nx-layout-icon h-5 w-5" />
        </span>
        <div className="min-w-0">
          <p className="text-xs font-medium text-slate-200/80">RAM Allocated</p>
          <p className="mt-0.5 truncate font-display text-xl font-extrabold nx-tabular text-white sm:text-2xl">
            {(effectiveRamMb / 1024).toFixed(1)} GB
          </p>
          <p className="mt-0.5 truncate text-[11px] text-slate-200/75">
            Max {(maxRamMb / 1024).toFixed(0)} GB · Min {config.minRamMb} MB
          </p>
        </div>
      </button>

      <button
        type="button"
        onClick={() => onNavigate('settings')}
        className="nx-glass nx-panel-hover nx-layout-card flex items-center gap-4 rounded-[22px] text-left"
      >
        <span className="nx-orb-emerald flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-white">
          <Box className="nx-layout-icon h-5 w-5" />
        </span>
        <div className="min-w-0">
          <p className="text-xs font-medium text-slate-200/80">Renderer Engine</p>
          <p className="mt-0.5 truncate font-display text-xl font-extrabold text-white sm:text-2xl">
            {config.renderer === 'MOBILEGLUES' ? 'MobileGlues' : config.renderer}
          </p>
          <p className="mt-0.5 truncate text-[11px] text-amber-200/90">
            {config.renderer === 'ZINK' && detectedAbi === 'armeabi-v7a'
              ? 'Incompatible on ARMv7'
              : 'Binary probed on Android'}
          </p>
        </div>
      </button>
    </section>
  ) : null;

  const quickAccessCard = showQuick ? (
    <section className="nx-glass nx-layout-card rounded-[26px]">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="font-display text-sm font-bold text-white">Quick Access</h2>
        <button
          type="button"
          onClick={onExportZip}
          className="inline-flex items-center gap-1.5 text-xs font-semibold text-purple-200 hover:text-white"
        >
          <Download className="nx-layout-icon h-3.5 w-3.5" />
          Export Android ZIP ({projectFiles.length})
        </button>
      </div>

      <div className="nx-layout-grid mt-4 grid grid-cols-2 sm:grid-cols-4">
        {(
          [
            { label: 'Mods', icon: Rocket, tab: 'mods', orb: 'nx-orb-purple' },
            { label: 'Controls', icon: Gamepad2, tab: 'controls', orb: 'nx-orb-emerald' },
            { label: 'Downloads', icon: PackagePlus, tab: 'downloads', orb: 'nx-orb-indigo' },
            { label: 'File Manager', icon: FolderOpen, tab: 'files', orb: 'nx-orb-cyan' },
          ] as const
        ).map((item) => {
          const Icon = item.icon;
          return (
            <button
              key={item.label}
              type="button"
              onClick={() => onNavigate(item.tab)}
              className="nx-panel-hover flex flex-col items-center justify-center gap-2 rounded-2xl border border-white/14 bg-white/[0.06] px-3 py-4 text-center"
            >
              <span
                className={`${item.orb} flex h-10 w-10 items-center justify-center rounded-full text-white`}
              >
                <Icon className="nx-layout-icon h-4 w-4" />
              </span>
              <span className="text-xs font-semibold text-white">{item.label}</span>
            </button>
          );
        })}
      </div>
    </section>
  ) : null;

  const autoJavaCard = (
    <section className="nx-glass nx-layout-card flex flex-col justify-between gap-4 rounded-[26px] sm:flex-row sm:items-center">
      <div className="grid flex-1 grid-cols-3 gap-3 text-xs">
        <div>
          <p className="text-slate-300/75">Architecture</p>
          <p className="mt-0.5 font-mono font-semibold text-emerald-300">
            {detectedAbi === 'arm64-v8a' ? 'ARM64' : 'ARMv7'}
          </p>
        </div>
        <div>
          <p className="text-slate-300/75">Manifest Feed</p>
          <p
            className={`mt-0.5 font-mono font-semibold ${
              manifestError ? 'text-amber-300' : 'text-emerald-300'
            }`}
          >
            {manifestError ? 'Offline' : manifest ? 'Synced' : 'Pending'}
          </p>
        </div>
        <div>
          <p className="text-slate-300/75">RAM Quick</p>
          <p className="mt-0.5 font-mono nx-tabular font-semibold text-white">
            {effectiveRamMb} MB
          </p>
        </div>
      </div>

      <div className="flex items-center justify-between gap-3 rounded-2xl border border-white/15 bg-white/[0.07] px-3.5 py-2.5 sm:justify-start">
        <div>
          <p className="text-xs font-semibold text-white">Auto-select Java</p>
          <p className="text-[10px] text-slate-300/75">Matches version spec</p>
        </div>
        <button
          type="button"
          role="switch"
          aria-checked={config.autoSelectJava}
          onClick={() =>
            onUpdateConfig((prev) => ({
              ...prev,
              autoSelectJava: !prev.autoSelectJava,
            }))
          }
          className={`relative h-6 w-11 shrink-0 rounded-full border border-white/25 transition-colors ${
            config.autoSelectJava ? 'bg-[#8B35FF]' : 'bg-white/15'
          }`}
        >
          <span
            className={`absolute top-0.5 h-[18px] w-[18px] rounded-full bg-white shadow transition-transform ${
              config.autoSelectJava ? 'left-[22px]' : 'left-0.5'
            }`}
          />
        </button>
      </div>
    </section>
  );

  const activityCard = showActivity ? (
    <section className="nx-glass nx-layout-card flex flex-col justify-between rounded-[26px] lg:col-span-5">
      <div>
        <div className="flex items-center justify-between gap-2">
          <h2 className="font-display text-sm font-bold text-white">Recent Activity</h2>
          <button
            type="button"
            onClick={() => onNavigate('downloads')}
            className="text-xs font-medium text-purple-200 hover:text-white"
          >
            View Tasks ({downloads.length})
          </button>
        </div>

        <div className="mt-3.5 space-y-2.5">
          {recentFeed.map((ev) => (
            <div
              key={ev.id}
              className="flex items-center gap-3 rounded-2xl border border-white/12 bg-white/[0.06] px-3.5 py-2.5"
            >
              <span
                className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl text-white ${
                  ev.tone === 'success'
                    ? 'nx-orb-emerald'
                    : ev.tone === 'warning'
                      ? 'border border-amber-300/30 bg-amber-500/35'
                      : 'nx-orb-cyan'
                }`}
              >
                {ev.tone === 'success' ? (
                  <CheckCircle2 className="nx-layout-icon h-4 w-4" />
                ) : ev.tone === 'warning' ? (
                  <AlertTriangle className="nx-layout-icon h-4 w-4" />
                ) : (
                  <Clock className="nx-layout-icon h-4 w-4" />
                )}
              </span>
              <div className="min-w-0 flex-1">
                <p className="truncate text-xs font-semibold text-white">{ev.title}</p>
                <p className="truncate text-[11px] text-slate-200/75">{ev.detail}</p>
              </div>
              <span className="shrink-0 font-mono text-[10px] nx-tabular text-slate-300">
                {ev.timestamp}
              </span>
            </div>
          ))}
        </div>
      </div>

      <div className="mt-4 flex flex-wrap items-center justify-between gap-2 border-t border-white/12 pt-3 text-xs">
        <span className="flex items-center gap-1.5 text-slate-200/80">
          <Sparkles className="nx-layout-icon h-3.5 w-3.5 text-purple-200" />
          {savedProfiles.length} saved profiles · {installedContentCount} library items
        </span>
        <button
          type="button"
          onClick={() => onNavigate('versions')}
          className="inline-flex items-center gap-1 font-semibold text-purple-200 hover:text-white"
        >
          <SlidersHorizontal className="nx-layout-icon h-3 w-3" />
          Manage
        </button>
      </div>
    </section>
  ) : null;

  // Zalith-inspired Default Layout: Launch Hero & Readiness first, clean Status Strip below, Quick Access & Activity paired cleanly
  if (homeStyle === 'zalith') {
    return (
      <div className="nx-fade-in nx-layout-grid flex flex-col">
        <section className="nx-layout-grid grid grid-cols-1 items-stretch lg:grid-cols-12">
          {heroCard}
          {readinessCard}
        </section>

        {statusStrip}

        {(showQuick || showActivity) && (
          <section className="nx-layout-grid grid grid-cols-1 lg:grid-cols-12">
            <div
              className={`nx-layout-grid flex flex-col ${
                showActivity ? 'lg:col-span-7' : 'lg:col-span-12'
              }`}
            >
              {quickAccessCard}
              {autoJavaCard}
            </div>
            {activityCard}
          </section>
        )}
      </div>
    );
  }

  // Classic or Compact alternative Home layout styles (selected in Settings -> Appearance -> Layout Customization)
  return (
    <div className="nx-fade-in nx-layout-grid flex flex-col">
      {statusStrip}

      <section className="nx-layout-grid grid grid-cols-1 items-stretch lg:grid-cols-12">
        {heroCard}
        {readinessCard}
      </section>

      {(showQuick || showActivity) && (
        <section className="nx-layout-grid grid grid-cols-1 lg:grid-cols-12">
          <div
            className={`nx-layout-grid flex flex-col ${
              showActivity ? 'lg:col-span-7' : 'lg:col-span-12'
            }`}
          >
            {quickAccessCard}
            {autoJavaCard}
          </div>
          {activityCard}
        </section>
      )}
    </div>
  );
}
