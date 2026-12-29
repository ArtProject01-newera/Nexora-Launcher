import { useEffect, useState } from 'react';
import {
  AlertTriangle,
  Boxes,
  CheckCircle2,
  Crown,
  Download,
  FolderOpen,
  Home,
  Info,
  Layers,
  Menu,
  Package,
  Puzzle,
  Settings,
  Sun,
  User,
  Wifi,
  WifiOff,
  X,
} from 'lucide-react';
import { DashboardView } from './components/DashboardView';
import { InstallerView } from './components/InstallerView';
import { VersionsView } from './components/VersionsView';
import { AccountsView } from './components/AccountsView';
import { ModsView } from './components/ModsView';
import { DownloadsView } from './components/DownloadsView';
import { ControlsConfigView } from './components/ControlsConfigView';
import { SourceBrowserView } from './components/SourceBrowserView';
import { AuditView } from './components/AuditView';
import type {
  DownloadQueueItem,
  LaunchConfigModel,
  MojangManifest,
  NavTabId,
  OfflineProfile,
  ProjectFileEntry,
} from './types';
import { generateOfflineUuid, validateMinecraftUsername } from './utils/offlineUuid';

const OFFLINE_PROFILES_KEY = 'nexora_offline_profiles_v1';
const ACTIVE_OFFLINE_KEY = 'nexora_active_offline_id_v1';

const NAV_ITEMS: Array<{ id: NavTabId; label: string; icon: typeof Home }> = [
  { id: 'installer', label: 'Installer', icon: Package },
  { id: 'home', label: 'Home', icon: Home },
  { id: 'versions', label: 'Versions', icon: Layers },
  { id: 'accounts', label: 'Accounts', icon: User },
  { id: 'mods', label: 'Mods', icon: Puzzle },
  { id: 'resourcepacks', label: 'Resource Packs', icon: Boxes },
  { id: 'shaders', label: 'Shaders', icon: Sun },
  { id: 'downloads', label: 'Downloads', icon: Download },
  { id: 'settings', label: 'Settings', icon: Settings },
  { id: 'files', label: 'Files', icon: FolderOpen },
  { id: 'about', label: 'About', icon: Info },
];

export default function App() {
  const [activeTab, setActiveTab] = useState<NavTabId>('home');
  const [loaderPreset, setLoaderPreset] = useState<'all' | 'fabric' | 'quilt' | 'forge'>('fabric');
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const [manifest, setManifest] = useState<MojangManifest | null>(null);
  const [manifestLoading, setManifestLoading] = useState(false);
  const [manifestError, setManifestError] = useState<string | null>(null);
  const [selectedVersionId, setSelectedVersionId] = useState<string>('');
  const [projectFiles, setProjectFiles] = useState<ProjectFileEntry[]>([]);
  const [downloads, setDownloads] = useState<DownloadQueueItem[]>([]);
  const [launchModalOpen, setLaunchModalOpen] = useState(false);
  const [showSplash, setShowSplash] = useState(true);

  const [offlineProfiles, setOfflineProfiles] = useState<OfflineProfile[]>(() => {
    try {
      const raw = window.localStorage.getItem(OFFLINE_PROFILES_KEY);
      if (!raw) return [];
      const parsed = JSON.parse(raw);
      return Array.isArray(parsed) ? parsed : [];
    } catch {
      return [];
    }
  });
  const [activeOfflineId, setActiveOfflineId] = useState<string | null>(() => {
    try {
      return window.localStorage.getItem(ACTIVE_OFFLINE_KEY);
    } catch {
      return null;
    }
  });

  const [online, setOnline] = useState<boolean>(
    typeof navigator !== 'undefined' ? navigator.onLine : true
  );
  const [clockText, setClockText] = useState<string>(() =>
    new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false })
  );

  const [config, setConfig] = useState<LaunchConfigModel>({
    versionId: '1.21.4',
    allocatedRamMb: 2048,
    resolutionScale: 0.85,
    renderer: 'GL4ES',
    javaMajor: 21,
    customJvmArgs: '-XX:+UseG1GC -XX:+UnlockExperimentalVMOptions',
    audioEnabled: true,
  });

  useEffect(() => {
    const t = window.setTimeout(() => setShowSplash(false), 750);
    return () => window.clearTimeout(t);
  }, []);

  useEffect(() => {
    try {
      window.localStorage.setItem(OFFLINE_PROFILES_KEY, JSON.stringify(offlineProfiles));
    } catch {
      // Ignore storage quota errors
    }
  }, [offlineProfiles]);

  useEffect(() => {
    try {
      if (activeOfflineId) {
        window.localStorage.setItem(ACTIVE_OFFLINE_KEY, activeOfflineId);
      } else {
        window.localStorage.removeItem(ACTIVE_OFFLINE_KEY);
      }
    } catch {
      // Ignore storage quota errors
    }
  }, [activeOfflineId]);

  const loadManifest = async () => {
    setManifestLoading(true);
    setManifestError(null);
    try {
      const res = await fetch('/api/minecraft/manifest');
      if (!res.ok) {
        const body = await res.json().catch(() => ({}));
        throw new Error(body.error || `HTTP ${res.status}`);
      }
      const data = (await res.json()) as MojangManifest;
      setManifest(data);
      setSelectedVersionId((prev) => prev || data.latest.release);
      setConfig((prev) => ({
        ...prev,
        versionId: prev.versionId === '1.21.4' ? data.latest.release : prev.versionId,
      }));
    } catch (err) {
      setManifestError(err instanceof Error ? err.message : String(err));
    } finally {
      setManifestLoading(false);
    }
  };

  useEffect(() => {
    loadManifest();
    fetch('/api/project/files')
      .then((r) => (r.ok ? r.json() : { files: [] }))
      .then((data: { files?: ProjectFileEntry[] }) => {
        if (Array.isArray(data.files)) setProjectFiles(data.files);
      })
      .catch(() => setProjectFiles([]));
  }, []);

  useEffect(() => {
    const onOnline = () => setOnline(true);
    const onOffline = () => setOnline(false);
    window.addEventListener('online', onOnline);
    window.addEventListener('offline', onOffline);
    const timer = window.setInterval(() => {
      setClockText(
        new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false })
      );
    }, 30000);
    return () => {
      window.removeEventListener('online', onOnline);
      window.removeEventListener('offline', onOffline);
      window.clearInterval(timer);
    };
  }, []);

  const exportAndroidZip = () => {
    const a = document.createElement('a');
    a.href = '/api/project/export-zip';
    a.download = 'NEXORA-Launcher-Android-Source.zip';
    document.body.appendChild(a);
    a.click();
    a.remove();
  };

  const navigateTo = (tab: NavTabId, preset?: 'fabric' | 'forge' | 'quilt') => {
    if (preset) setLoaderPreset(preset);
    setActiveTab(tab);
    setMobileMenuOpen(false);
  };

  const handleQueueDownload = (item: DownloadQueueItem) => {
    setDownloads((prev) => [item, ...prev.slice(0, 29)]);
  };

  const handleSelectVersion = (id: string) => {
    setSelectedVersionId(id);
    setConfig((prev) => ({ ...prev, versionId: id }));
  };

  const handleCreateOffline = (rawName: string): string | null => {
    const err = validateMinecraftUsername(rawName);
    if (err) return err;
    const username = rawName.trim();
    if (offlineProfiles.some((p) => p.username.toLowerCase() === username.toLowerCase())) {
      return 'A local profile with that username already exists.';
    }
    const profile: OfflineProfile = {
      id: `off_${Date.now().toString(36)}`,
      username,
      uuid: generateOfflineUuid(username),
      mode: 'offline',
      createdAt: new Date().toISOString(),
    };
    setOfflineProfiles((prev) => [...prev, profile]);
    setActiveOfflineId(profile.id);
    return null;
  };

  const handleRenameOffline = (id: string, rawName: string): string | null => {
    const err = validateMinecraftUsername(rawName);
    if (err) return err;
    const username = rawName.trim();
    if (
      offlineProfiles.some(
        (p) => p.id !== id && p.username.toLowerCase() === username.toLowerCase()
      )
    ) {
      return 'Another local profile already uses that username.';
    }
    const uuid = generateOfflineUuid(username);
    setOfflineProfiles((prev) =>
      prev.map((p) => (p.id === id ? { ...p, username, uuid } : p))
    );
    return null;
  };

  const handleDeleteOffline = (id: string) => {
    setOfflineProfiles((prev) => prev.filter((p) => p.id !== id));
    setActiveOfflineId((prev) => (prev === id ? null : prev));
  };

  const activeOfflineProfile =
    offlineProfiles.find((p) => p.id === activeOfflineId) ?? null;

  const effectiveVersion = selectedVersionId || manifest?.latest.release || '1.21.4';

  return (
    <div className="flex min-h-screen bg-[#080A14] text-slate-100">
      {/* Lightweight Splash / Loading Screen using Official Full Logo */}
      {showSplash && (
        <div
          className="fixed inset-0 z-[100] flex flex-col items-center justify-center bg-[#080A14]"
          aria-label="Loading NEXORA Launcher"
        >
          <img
            src="/src/assets/images/nexora_logo_full.png"
            alt="NEXORA Launcher"
            referrerPolicy="no-referrer"
            className="h-auto w-64 max-w-[70vw] object-contain sm:w-80"
          />
          <div className="mt-6 h-1 w-44 overflow-hidden rounded-full bg-white/10">
            <div className="h-full w-2/3 animate-pulse rounded-full bg-purple-500" />
          </div>
          <p className="mt-3 font-mono text-[11px] text-slate-400">Loading launcher...</p>
        </div>
      )}

      {/* Desktop / Landscape Sidebar */}
      <aside className="hidden w-56 shrink-0 flex-col border-r border-white/10 bg-[#0C0F1D] md:flex lg:w-60">
        {/* Brand Header */}
        <div className="flex h-16 items-center gap-2.5 px-4 pt-2">
          <img
            src="/src/assets/images/nexora_logo_symbol.png"
            alt="NEXORA symbol"
            referrerPolicy="no-referrer"
            className="h-10 w-10 shrink-0 object-contain"
          />
          <div className="min-w-0 leading-tight">
            <p className="font-display text-base font-extrabold tracking-tight whitespace-nowrap">
              <span className="text-white">NEX</span>
              <span className="text-purple-400">ORA</span>
            </p>
            <p className="text-[11px] font-medium text-slate-400">Launcher</p>
          </div>
        </div>

        {/* 10-Item Vertical Navigation */}
        <nav className="flex-1 space-y-1 overflow-y-auto px-3 py-3">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = activeTab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => navigateTo(item.id)}
                className={`flex min-h-[38px] w-full items-center gap-3 rounded-xl px-3.5 text-sm font-medium whitespace-nowrap transition-all ${
                  active
                    ? 'nx-nav-active text-white'
                    : 'text-slate-300/80 hover:bg-white/5 hover:text-white'
                }`}
              >
                <Icon className="h-4 w-4 shrink-0" />
                <span className="truncate">{item.label}</span>
                {item.id === 'downloads' && downloads.length > 0 && (
                  <span className="ml-auto font-mono text-[11px] tabular-nums text-purple-200">
                    {downloads.length}
                  </span>
                )}
              </button>
            );
          })}
        </nav>

        {/* Bottom Version Card */}
        <div className="p-3">
          <button
            type="button"
            onClick={() => navigateTo('about')}
            className="flex w-full items-center gap-3 rounded-xl border border-purple-500/35 bg-gradient-to-r from-[#2D1466] to-[#4C1D95] px-3.5 py-2.5 text-left transition-colors hover:border-purple-400/70"
          >
            <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-white/10 text-purple-100">
              <Crown className="h-4 w-4" />
            </span>
            <div className="min-w-0 leading-tight">
              <p className="truncate font-display text-xs font-bold tracking-wide text-white">
                NEXORA
              </p>
              <p className="truncate font-mono text-[11px] text-purple-200/85">v0.1.0-alpha</p>
            </div>
          </button>
        </div>
      </aside>

      {/* Mobile Drawer */}
      {mobileMenuOpen && (
        <div className="fixed inset-0 z-50 flex md:hidden">
          <div
            className="fixed inset-0 bg-black/75"
            onClick={() => setMobileMenuOpen(false)}
            aria-hidden="true"
          />
          <aside className="relative z-10 flex w-60 flex-col border-r border-white/10 bg-[#0C0F1D]">
            <div className="flex h-16 items-center justify-between border-b border-white/10 px-4">
              <div className="flex items-center gap-2.5">
                <img
                  src="/src/assets/images/nexora_logo_symbol.png"
                  alt="NEXORA symbol"
                  referrerPolicy="no-referrer"
                  className="h-9 w-9 object-contain"
                />
                <span className="font-display text-sm font-extrabold italic">
                  <span className="text-white">NEX</span>
                  <span className="text-purple-400">ORA</span>
                </span>
              </div>
              <button
                type="button"
                onClick={() => setMobileMenuOpen(false)}
                aria-label="Close navigation"
                className="text-slate-400 hover:text-white"
              >
                <X className="h-5 w-5" />
              </button>
            </div>
            <nav className="flex-1 space-y-1 overflow-y-auto p-3">
              {NAV_ITEMS.map((item) => {
                const Icon = item.icon;
                const active = activeTab === item.id;
                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => navigateTo(item.id)}
                    className={`flex min-h-[42px] w-full items-center gap-3 rounded-xl px-3.5 text-sm font-medium ${
                      active ? 'nx-nav-active text-white' : 'text-slate-300 hover:bg-white/5'
                    }`}
                  >
                    <Icon className="h-4 w-4 shrink-0" />
                    <span>{item.label}</span>
                  </button>
                );
              })}
            </nav>
          </aside>
        </div>
      )}

      {/* Main Content Area */}
      <div className="flex min-w-0 flex-1 flex-col">
        {/* Minimal Top Gaming Status Bar */}
        <header className="sticky top-0 z-30 flex h-12 items-center justify-between gap-4 border-b border-white/5 bg-[#080A14]/85 px-4 backdrop-blur-md sm:px-6">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setMobileMenuOpen(true)}
              aria-label="Open navigation"
              className="rounded-lg border border-white/10 p-1.5 text-slate-300 hover:text-white md:hidden"
            >
              <Menu className="h-4 w-4" />
            </button>
            <span className="font-display text-xs font-semibold text-slate-300">
              {NAV_ITEMS.find((n) => n.id === activeTab)?.label ?? 'Home'}
            </span>
          </div>

          <div className="flex items-center gap-3 sm:gap-4">
            <span
              className="inline-flex items-center gap-1.5 text-xs text-slate-300"
              title={online ? 'Connected' : 'Offline'}
            >
              {online ? (
                <Wifi className="h-3.5 w-3.5 text-slate-200" />
              ) : (
                <WifiOff className="h-3.5 w-3.5 text-rose-400" />
              )}
            </span>
            <span className="h-3.5 w-px bg-white/15" aria-hidden="true" />
            <span className="font-mono text-xs font-semibold tabular-nums text-slate-200">
              {clockText}
            </span>
            <button
              type="button"
              onClick={() => navigateTo('settings')}
              aria-label="Open settings"
              className="rounded-lg p-1.5 text-slate-300 transition-colors hover:bg-white/10 hover:text-white"
            >
              <Settings className="h-4 w-4" />
            </button>
            <button
              type="button"
              onClick={exportAndroidZip}
              className="inline-flex min-h-[30px] items-center gap-1.5 whitespace-nowrap rounded-lg border border-purple-500/40 bg-purple-600/20 px-3 py-1 text-xs font-semibold text-purple-200 transition-colors hover:bg-purple-600/35"
            >
              <Download className="h-3.5 w-3.5" />
              <span className="hidden sm:inline">Android ZIP</span>
            </button>
          </div>
        </header>

        {/* Scrollable Content Viewport */}
        <main className="mx-auto w-full max-w-[1440px] flex-1 px-4 py-4 sm:px-6 sm:py-5">
          {activeTab === 'installer' && <InstallerView onExportZip={exportAndroidZip} />}
          {activeTab === 'home' && (
            <DashboardView
              manifest={manifest}
              manifestLoading={manifestLoading}
              manifestError={manifestError}
              selectedVersionId={effectiveVersion}
              onSelectVersion={handleSelectVersion}
              config={config}
              activeOfflineProfile={activeOfflineProfile}
              projectFiles={projectFiles}
              queuedCount={downloads.length}
              onNavigate={navigateTo}
              onPlayClick={() => setLaunchModalOpen(true)}
              onExportZip={exportAndroidZip}
            />
          )}
          {activeTab === 'versions' && (
            <VersionsView
              manifest={manifest}
              loading={manifestLoading}
              error={manifestError}
              selectedVersionId={effectiveVersion}
              onSelectVersion={handleSelectVersion}
              onRefresh={loadManifest}
              onQueueDownload={handleQueueDownload}
            />
          )}
          {activeTab === 'accounts' && (
            <AccountsView
              offlineProfiles={offlineProfiles}
              activeOfflineId={activeOfflineId}
              onCreateOffline={handleCreateOffline}
              onRenameOffline={handleRenameOffline}
              onSelectOffline={setActiveOfflineId}
              onDeleteOffline={handleDeleteOffline}
              onNavigateSettings={() => navigateTo('settings')}
              onNavigateAbout={() => navigateTo('about')}
            />
          )}
          {activeTab === 'mods' && (
            <ModsView
              defaultMcVersion={effectiveVersion}
              initialType="mod"
              initialLoader={loaderPreset}
              onQueueDownload={handleQueueDownload}
            />
          )}
          {activeTab === 'resourcepacks' && (
            <ModsView
              defaultMcVersion={effectiveVersion}
              initialType="resourcepack"
              initialLoader="all"
              onQueueDownload={handleQueueDownload}
            />
          )}
          {activeTab === 'shaders' && (
            <ModsView
              defaultMcVersion={effectiveVersion}
              initialType="shader"
              initialLoader="all"
              onQueueDownload={handleQueueDownload}
            />
          )}
          {activeTab === 'downloads' && (
            <DownloadsView
              items={downloads}
              onRemove={(id) => setDownloads((prev) => prev.filter((d) => d.id !== id))}
              onClearAll={() => setDownloads([])}
              onBrowseVersions={() => navigateTo('versions')}
              onBrowseMods={() => navigateTo('mods')}
            />
          )}
          {activeTab === 'settings' && (
            <ControlsConfigView config={config} onConfigChange={setConfig} />
          )}
          {activeTab === 'files' && (
            <SourceBrowserView files={projectFiles} onExportZip={exportAndroidZip} />
          )}
          {activeTab === 'about' && <AuditView />}
        </main>
      </div>

      {/* Real Launch Preflight Modal (Honest — never fakes running MC in browser) */}
      {launchModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
          <div className="nx-glass w-full max-w-lg rounded-2xl p-6 shadow-2xl">
            <div className="flex items-start justify-between gap-4 border-b border-white/10 pb-4">
              <div>
                <h2 className="font-display text-lg font-bold text-white">
                  Launch Preflight — Minecraft {effectiveVersion}
                </h2>
                <p className="mt-0.5 text-xs text-slate-400">
                  Evaluates the same rules enforced by Android{' '}
                  <code className="text-purple-300">DashboardFragment.java</code> &amp;{' '}
                  <code className="text-purple-300">LwjglBridge.java</code>.
                </p>
              </div>
              <button
                type="button"
                onClick={() => setLaunchModalOpen(false)}
                aria-label="Close preflight"
                className="text-slate-400 hover:text-white"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <div className="mt-4 divide-y divide-white/10 text-xs">
              <div className="flex items-center justify-between gap-3 py-3">
                <span className="text-slate-300">Mojang Version Selected</span>
                <span className="inline-flex items-center gap-1.5 font-mono text-emerald-400">
                  <CheckCircle2 className="h-4 w-4" />
                  {effectiveVersion}
                </span>
              </div>
              <div className="flex items-center justify-between gap-3 py-3">
                <span className="text-slate-300">RAM &amp; Renderer Config</span>
                <span className="inline-flex items-center gap-1.5 font-mono text-emerald-400">
                  <CheckCircle2 className="h-4 w-4" />
                  {config.allocatedRamMb} MB · {config.renderer} · Java {config.javaMajor}
                </span>
              </div>
              <div className="flex items-center justify-between gap-3 py-3">
                <span className="text-slate-300">Active Profile</span>
                {activeOfflineProfile ? (
                  <span className="inline-flex items-center gap-1.5 font-mono text-purple-300">
                    <CheckCircle2 className="h-4 w-4" />
                    {activeOfflineProfile.username} (Offline Local)
                  </span>
                ) : (
                  <span className="inline-flex items-center gap-1.5 font-mono text-amber-300">
                    <AlertTriangle className="h-4 w-4" />
                    Select Microsoft or Offline
                  </span>
                )}
              </div>
              {offlineProfiles.length > 0 && (
                <div className="flex items-center justify-between gap-3 py-3">
                  <span className="text-slate-300">Switch Offline Profile</span>
                  <select
                    value={activeOfflineId ?? ''}
                    onChange={(e) => setActiveOfflineId(e.target.value || null)}
                    className="rounded-lg border border-white/15 bg-[#0B0E1A] px-2.5 py-1 font-mono text-xs text-white focus:border-purple-500 focus:outline-none"
                  >
                    <option value="">None (Microsoft mode)</option>
                    {offlineProfiles.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.username}
                      </option>
                    ))}
                  </select>
                </div>
              )}
              <div className="flex items-center justify-between gap-3 py-3">
                <span className="text-slate-300">Online Server Entitlement</span>
                <span className="inline-flex items-center gap-1.5 font-mono text-amber-300">
                  <AlertTriangle className="h-4 w-4" />
                  {activeOfflineProfile ? 'Single-player only' : 'Sign in on Android'}
                </span>
              </div>
              <div className="flex items-center justify-between gap-3 py-3">
                <span className="text-slate-300">Native Android Runtime (.so / JRE)</span>
                <span className="inline-flex items-center gap-1.5 font-mono text-amber-300">
                  <AlertTriangle className="h-4 w-4" />
                  Run via signed APK
                </span>
              </div>
            </div>

            <div className="mt-5 flex flex-wrap justify-end gap-2.5">
              <button
                type="button"
                onClick={() => {
                  setLaunchModalOpen(false);
                  navigateTo('settings');
                }}
                className="inline-flex min-h-[38px] items-center rounded-xl border border-white/15 bg-[#15192E] px-4 py-2 text-xs font-medium text-slate-200 hover:border-purple-400/50"
              >
                Open Settings
              </button>
              <button
                type="button"
                onClick={() => {
                  setLaunchModalOpen(false);
                  exportAndroidZip();
                }}
                className="nx-play-btn inline-flex min-h-[38px] items-center gap-1.5 rounded-xl px-4 py-2 text-xs font-semibold text-white"
              >
                <Download className="h-3.5 w-3.5" />
                Export Android Project
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
