import {
  ChevronRight,
  Cpu,
  Gauge,
  LogIn,
  Megaphone,
  Play,
  Plus,
  Puzzle,
  Rocket,
  Settings,
} from 'lucide-react';
import type {
  LaunchConfigModel,
  MojangManifest,
  NavTabId,
  OfflineProfile,
  ProjectFileEntry,
} from '../types';
import {
  CreeperAccentArt,
  FabricLoaderIcon,
  ForgeLoaderIcon,
  GrassBlockIcon,
  QuiltLoaderIcon,
} from './LauncherIcons';

interface DashboardViewProps {
  manifest: MojangManifest | null;
  manifestLoading: boolean;
  manifestError: string | null;
  selectedVersionId: string;
  onSelectVersion: (id: string) => void;
  config: LaunchConfigModel;
  activeOfflineProfile: OfflineProfile | null;
  projectFiles: ProjectFileEntry[];
  queuedCount: number;
  onNavigate: (tab: NavTabId, loaderPreset?: 'fabric' | 'forge' | 'quilt') => void;
  onPlayClick: () => void;
  onExportZip: () => void;
}

function recommendedJavaForVersion(versionId: string): number {
  if (!versionId) return 21;
  const parts = versionId.split('.');
  const major = Number(parts[0]);
  const minor = Number(parts[1] || 0);
  const patch = Number(parts[2] || 0);
  if (major >= 26) return 21;
  if (major === 1 && minor >= 21) return 21;
  if (major === 1 && minor === 20 && patch >= 5) return 21;
  if (major === 1 && minor >= 17) return 17;
  return 8;
}

export function DashboardView({
  manifest,
  manifestLoading,
  manifestError,
  selectedVersionId,
  onSelectVersion,
  config,
  activeOfflineProfile,
  projectFiles,
  queuedCount,
  onNavigate,
  onPlayClick,
}: DashboardViewProps) {
  const featuredVersions = (() => {
    const variants: Array<'grass' | 'oak' | 'moss' | 'dirt'> = ['grass', 'oak', 'moss', 'dirt'];
    if (!manifest) {
      return [
        { id: selectedVersionId || '1.21.4', type: 'Release', variant: 'grass' as const },
        { id: '1.20.4', type: 'Release', variant: 'oak' as const },
        { id: '1.19.4', type: 'Release', variant: 'moss' as const },
        { id: '1.16.5', type: 'Release', variant: 'dirt' as const },
      ];
    }
    const desired = [manifest.latest.release, '1.20.4', '1.19.4', '1.16.5'];
    const picked: Array<{ id: string; type: string; variant: 'grass' | 'oak' | 'moss' | 'dirt' }> = [];
    for (const target of desired) {
      const match = manifest.versions.find((v) => v.id === target);
      if (match && !picked.some((p) => p.id === match.id)) {
        picked.push({
          id: match.id,
          type: match.type === 'release' ? 'Release' : match.type,
          variant: variants[picked.length % variants.length],
        });
      }
    }
    if (picked.length < 4) {
      for (const v of manifest.versions) {
        if (v.type === 'release' && !picked.some((p) => p.id === v.id)) {
          picked.push({ id: v.id, type: 'Release', variant: variants[picked.length % variants.length] });
        }
        if (picked.length >= 4) break;
      }
    }
    return picked;
  })();

  const latestReleaseEntry = manifest?.versions.find((v) => v.id === manifest.latest.release);
  const activeVersion = selectedVersionId || manifest?.latest.release || '1.21.4';
  const requiredJava = recommendedJavaForVersion(activeVersion);
  const maxRamMb = 8192;
  const ramRatio = Math.min(100, Math.round((config.allocatedRamMb / maxRamMb) * 100));
  const ramGbLabel = `${(config.allocatedRamMb / 1024).toFixed(1)} GB / ${(maxRamMb / 1024).toFixed(0)} GB`;

  const readinessTitle = manifestError
    ? 'Manifest offline'
    : manifestLoading
      ? 'Syncing Mojang manifest...'
      : `Ready for preflight check`;

  const readinessSubtitle = manifestError
    ? 'Check network connection and refresh.'
    : `Minecraft ${activeVersion} · Java ${requiredJava} · ${config.renderer}`;

  return (
    <div className="nx-fade-in flex flex-col gap-4">
      {/* Top Hero + Right Floating Profile/Telemetry Column */}
      <section className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        {/* Hero Banner */}
        <div className="relative min-h-[290px] overflow-hidden rounded-2xl border border-purple-500/20 bg-[#0D1020] sm:min-h-[330px] lg:col-span-9 lg:min-h-[350px]">
          <img
            src="/src/assets/images/nexora_purple_hero_1798570324601.jpg"
            alt="NEXORA sunset voxel mountain landscape with adventurer"
            referrerPolicy="no-referrer"
            className="h-full w-full object-cover object-right"
          />
          <div className="absolute inset-0 bg-gradient-to-r from-[#080A14]/95 via-[#0B0E1E]/70 to-transparent" />
          <div className="absolute inset-0 bg-gradient-to-t from-[#080A14]/80 via-transparent to-[#080A14]/25" />

          <div className="absolute inset-0 flex flex-col justify-center p-6 sm:p-9 lg:p-11">
            <p className="text-xs font-semibold tracking-[0.18em] text-slate-200/90 uppercase">
              Welcome to
            </p>
            <img
              src="/src/assets/images/nexora_logo_full.png"
              alt="NEXORA Launcher"
              referrerPolicy="no-referrer"
              className="mt-2 h-auto w-56 max-w-[78%] object-contain object-left sm:w-64 lg:w-72"
            />
            <p className="mt-2.5 max-w-md text-sm leading-relaxed text-slate-200/90 sm:text-base">
              Play Minecraft Java Edition on Android, Anywhere!
            </p>

            <div className="mt-6 flex flex-wrap items-center gap-3">
              <button
                type="button"
                onClick={onPlayClick}
                className="nx-play-btn inline-flex min-h-[50px] items-center gap-3 whitespace-nowrap rounded-xl px-7 py-3 text-base font-bold tracking-wide text-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-purple-400"
              >
                <Play className="h-5 w-5 fill-current" />
                <span>PLAY</span>
                <ChevronRight className="h-5 w-5 opacity-85" />
              </button>
              <button
                type="button"
                onClick={() => onNavigate('settings')}
                className="inline-flex min-h-[44px] items-center gap-2 whitespace-nowrap rounded-xl border border-white/15 bg-[#0C1020]/70 px-4 py-2.5 text-xs font-medium text-slate-200 backdrop-blur-md transition-colors hover:border-purple-400/50 hover:text-white"
              >
                <Settings className="h-4 w-4" />
                <span>{config.renderer} · Java {config.javaMajor}</span>
              </button>
            </div>
          </div>
        </div>

        {/* Right Profile & Real Telemetry Panel */}
        <div className="flex flex-col gap-4 lg:col-span-3">
          {/* Microsoft Account Card (Honest state) */}
          <div className="nx-glass flex flex-col justify-between rounded-2xl p-4">
            <div className="flex items-center gap-3.5">
              <div className="relative h-14 w-14 shrink-0 overflow-hidden rounded-full border-2 border-purple-500/50 bg-[#191E36]">
                <img
                  src="/src/assets/images/nexora_player_avatar_1798570325425.jpg"
                  alt="Player avatar preview"
                  referrerPolicy="no-referrer"
                  className="h-full w-full object-cover"
                />
              </div>
              <div className="min-w-0">
                <p className="truncate font-display text-base font-bold text-white">
                  {activeOfflineProfile ? activeOfflineProfile.username : 'Not Signed In'}
                </p>
                <p className="truncate text-xs text-slate-400">
                  {activeOfflineProfile
                    ? `Offline · Local Only`
                    : 'Microsoft or Offline profile'}
                </p>
                {activeOfflineProfile && (
                  <p className="mt-0.5 truncate font-mono text-[10px] text-purple-300/80">
                    {activeOfflineProfile.uuid.slice(0, 13)}…
                  </p>
                )}
              </div>
            </div>

            <button
              type="button"
              onClick={() => onNavigate('accounts')}
              className="mt-4 inline-flex min-h-[40px] w-full items-center justify-center gap-2 whitespace-nowrap rounded-xl border border-purple-500/30 bg-[#171C33] px-3 py-2 text-xs font-semibold text-slate-100 transition-colors hover:border-purple-400 hover:bg-purple-500/15"
            >
              <LogIn className="h-3.5 w-3.5 text-purple-300" />
              <span>Account Settings</span>
            </button>
          </div>

          {/* Runtime Metrics Card (Honest values only: no fake FPS) */}
          <div className="nx-glass flex flex-1 flex-col justify-center gap-3.5 rounded-2xl p-4">
            {/* RAM */}
            <div>
              <div className="flex items-center justify-between gap-2">
                <span className="inline-flex items-center gap-2 text-xs font-medium text-slate-300">
                  <span className="flex h-6 w-6 items-center justify-center rounded-md bg-lime-500/15 text-lime-400">
                    <Cpu className="h-3.5 w-3.5" />
                  </span>
                  RAM
                </span>
                <span className="font-mono text-[11px] tabular-nums text-slate-300">
                  {ramGbLabel}
                </span>
              </div>
              <div className="mt-1.5 h-1.5 w-full overflow-hidden rounded-full bg-white/10">
                <div
                  className="h-full rounded-full bg-gradient-to-r from-lime-500 to-emerald-400"
                  style={{ width: `${ramRatio}%` }}
                />
              </div>
            </div>

            {/* FPS (Honest idle indicator) */}
            <div>
              <div className="flex items-center justify-between gap-2">
                <span className="inline-flex items-center gap-2 text-xs font-medium text-slate-300">
                  <span className="flex h-6 w-6 items-center justify-center rounded-md bg-purple-500/20 text-purple-300">
                    <Gauge className="h-3.5 w-3.5" />
                  </span>
                  FPS
                </span>
                <span className="font-mono text-[11px] tabular-nums text-slate-400">
                  Idle (in-game)
                </span>
              </div>
              <div className="mt-1.5 h-1.5 w-full overflow-hidden rounded-full bg-white/10">
                <div className="h-full w-0 rounded-full bg-purple-500" />
              </div>
            </div>

            {/* Active Java Runtime */}
            <div>
              <div className="flex items-center justify-between gap-2">
                <span className="inline-flex items-center gap-2 text-xs font-medium text-slate-300">
                  <span className="flex h-6 w-6 items-center justify-center rounded-md bg-sky-500/15 text-sky-400">
                    <Settings className="h-3.5 w-3.5" />
                  </span>
                  Java
                </span>
                <span className="font-mono text-[11px] tabular-nums text-sky-300">
                  Java {requiredJava}
                </span>
              </div>
              <div className="mt-1.5 h-1.5 w-full overflow-hidden rounded-full bg-white/10">
                <div
                  className="h-full rounded-full bg-gradient-to-r from-sky-500 to-indigo-400"
                  style={{ width: requiredJava === 21 ? '100%' : requiredJava === 17 ? '72%' : '42%' }}
                />
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Row 1: Minecraft Versions + Mod & Fabric */}
      <section className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        {/* Versions Strip */}
        <div className="nx-panel rounded-2xl p-4 sm:p-5 lg:col-span-7">
          <div className="flex items-center justify-between gap-3">
            <h2 className="font-display text-sm font-bold text-white sm:text-base">
              Minecraft Versions
            </h2>
            <button
              type="button"
              onClick={() => onNavigate('versions')}
              className="inline-flex items-center gap-1 whitespace-nowrap text-xs font-medium text-purple-300 transition-colors hover:text-purple-200"
            >
              View All
              <ChevronRight className="h-3.5 w-3.5" />
            </button>
          </div>

          <div className="mt-3.5 grid grid-cols-2 gap-2.5 sm:grid-cols-5">
            {featuredVersions.map((ver) => {
              const active = activeVersion === ver.id;
              return (
                <button
                  key={ver.id}
                  type="button"
                  onClick={() => onSelectVersion(ver.id)}
                  className={`flex min-h-[106px] flex-col items-center justify-center rounded-xl border p-2.5 text-center transition-all ${
                    active
                      ? 'border-purple-500 bg-purple-500/12 shadow-[0_0_20px_-6px_rgba(168,85,247,0.55)]'
                      : 'border-white/10 bg-[#0C1020] hover:border-purple-400/40 hover:bg-[#151A30]'
                  }`}
                >
                  <GrassBlockIcon variant={ver.variant} />
                  <span className="mt-2 font-mono text-xs font-bold tabular-nums text-white">
                    {ver.id}
                  </span>
                  <span className="text-[11px] text-slate-400">{ver.type}</span>
                </button>
              );
            })}

            <button
              type="button"
              onClick={() => onNavigate('versions')}
              className="flex min-h-[106px] flex-col items-center justify-center rounded-xl border border-dashed border-white/15 bg-[#0C1020] p-2.5 text-center text-slate-300 transition-colors hover:border-purple-400/60 hover:bg-[#151A30] hover:text-white"
            >
              <Plus className="h-6 w-6 text-slate-300" />
              <span className="mt-2 text-xs font-semibold">More</span>
              <span className="text-[11px] text-slate-500">Add version</span>
            </button>
          </div>
        </div>

        {/* Mod Loaders */}
        <div className="nx-panel rounded-2xl p-4 sm:p-5 lg:col-span-5">
          <div className="flex items-center justify-between gap-3">
            <h2 className="inline-flex items-center gap-2 font-display text-sm font-bold text-white sm:text-base">
              <Puzzle className="h-4 w-4 text-purple-400" />
              <span>Mods &amp; Loaders</span>
            </h2>
            <button
              type="button"
              onClick={() => onNavigate('mods')}
              className="inline-flex items-center gap-1 whitespace-nowrap text-xs font-medium text-purple-300 transition-colors hover:text-purple-200"
            >
              Mod Manager
              <ChevronRight className="h-3.5 w-3.5" />
            </button>
          </div>

          <div className="mt-3.5 grid grid-cols-3 gap-2.5">
            <button
              type="button"
              onClick={() => onNavigate('mods', 'fabric')}
              className="flex min-h-[106px] flex-col items-center justify-center gap-2 rounded-xl border border-white/10 bg-[#0C1020] p-3 text-center transition-colors hover:border-purple-400/50 hover:bg-[#151A30]"
            >
              <FabricLoaderIcon />
              <span className="text-xs font-semibold text-white">Fabric</span>
            </button>

            <button
              type="button"
              onClick={() => onNavigate('mods', 'forge')}
              className="flex min-h-[106px] flex-col items-center justify-center gap-2 rounded-xl border border-white/10 bg-[#0C1020] p-3 text-center transition-colors hover:border-purple-400/50 hover:bg-[#151A30]"
            >
              <ForgeLoaderIcon />
              <span className="text-xs font-semibold text-white">Forge</span>
            </button>

            <button
              type="button"
              onClick={() => onNavigate('mods', 'quilt')}
              className="flex min-h-[106px] flex-col items-center justify-center gap-2 rounded-xl border border-white/10 bg-[#0C1020] p-3 text-center transition-colors hover:border-purple-400/50 hover:bg-[#151A30]"
            >
              <QuiltLoaderIcon />
              <span className="text-xs font-semibold text-white">Quilt</span>
            </button>
          </div>
        </div>
      </section>

      {/* Row 2: Latest Minecraft News + Launcher Readiness Status */}
      <section className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div className="nx-panel rounded-2xl p-4 sm:p-5 lg:col-span-7">
          <div className="flex items-center justify-between gap-3">
            <h2 className="inline-flex items-center gap-2 font-display text-sm font-bold text-white sm:text-base">
              <Megaphone className="h-4 w-4 text-purple-400" />
              <span>Latest Minecraft Updates</span>
            </h2>
            <button
              type="button"
              onClick={() => onNavigate('versions')}
              className="inline-flex items-center gap-1 whitespace-nowrap text-xs font-medium text-purple-300 transition-colors hover:text-purple-200"
            >
              All Releases
              <ChevronRight className="h-3.5 w-3.5" />
            </button>
          </div>

          <div className="mt-3 flex flex-col gap-3 sm:flex-row sm:items-center">
            <div className="h-20 w-full shrink-0 overflow-hidden rounded-xl border border-white/10 bg-[#0C1020] sm:w-36">
              <img
                src="/src/assets/images/nexora_news_thumb_1798570326200.jpg"
                alt="Sunlit Minecraft voxel valley update preview"
                referrerPolicy="no-referrer"
                className="h-full w-full object-cover"
              />
            </div>
            <div className="min-w-0 flex-1">
              <p className="truncate font-display text-sm font-bold text-white">
                {latestReleaseEntry
                  ? `Minecraft ${latestReleaseEntry.id} Official Release`
                  : 'Official Mojang Release Feed'}
              </p>
              <p className="mt-1 text-xs leading-relaxed text-slate-400">
                {manifest
                  ? `Live snapshot ${manifest.latest.snapshot} · ${manifest.versions.length} versions indexed · ${projectFiles.length} Android source files ready.`
                  : 'Syncing live metadata from piston-meta.mojang.com.'}
              </p>
              <p className="mt-1.5 font-mono text-[11px] tabular-nums text-slate-500">
                {latestReleaseEntry
                  ? `Released ${latestReleaseEntry.releaseTime.slice(0, 10)}`
                  : manifestError
                    ? 'Offline'
                    : 'Loading date...'}
                {queuedCount > 0 ? ` · ${queuedCount} item(s) in Downloads` : ''}
              </p>
            </div>
          </div>
        </div>

        {/* Ready to Play Card */}
        <button
          type="button"
          onClick={onPlayClick}
          className="group relative flex min-h-[120px] items-center justify-between overflow-hidden rounded-2xl border border-purple-500/35 bg-gradient-to-r from-[#1A1338] via-[#2D1466] to-[#5B21B6] p-5 text-left transition-all hover:border-purple-400/70 lg:col-span-5"
        >
          <div className="relative z-10 flex items-center gap-3.5">
            <span className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-purple-500/25 text-purple-200">
              <Rocket className="h-5 w-5" />
            </span>
            <div>
              <p className="font-display text-sm font-bold text-white sm:text-base">
                {readinessTitle}
              </p>
              <p className="mt-0.5 text-xs text-purple-100/80">{readinessSubtitle}</p>
            </div>
          </div>
          <div className="pointer-events-none absolute -right-3 -bottom-5 transition-transform duration-200 group-hover:scale-105">
            <CreeperAccentArt />
          </div>
        </button>
      </section>
    </div>
  );
}
