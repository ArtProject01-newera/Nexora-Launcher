import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  Bell,
  Boxes,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Cpu,
  Download,
  FolderOpen,
  Home,
  Info,
  Layers,
  Loader2,
  Menu,
  Package,
  PanelLeftOpen,
  Puzzle,
  Search,
  Settings,
  Sparkles,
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
  ActivityEvent,
  ComponentStatusResponse,
  DownloadQueueItem,
  InstalledContentItem,
  LaunchConfigModel,
  MojangManifest,
  NavTabId,
  OfflineProfile,
  PersistedSetupRecord,
  ProjectFileEntry,
  SavedVersionProfile,
} from './types';
import { generateOfflineUuid, validateMinecraftUsername } from './utils/offlineUuid';
import {
  DEFAULT_CONFIG,
  STORAGE_KEYS,
  nowTimeLabel,
  readStorage,
  recommendedJavaForVersion,
  writeStorage,
} from './utils/storage';

const NAV_ITEMS: Array<{ id: NavTabId; label: string; icon: typeof Home }> = [
  { id: 'home', label: 'Home', icon: Home },
  { id: 'installer', label: 'Installer', icon: Package },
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
  const [config, setConfig] = useState<LaunchConfigModel>(() => ({
    ...DEFAULT_CONFIG,
    ...readStorage<Partial<LaunchConfigModel>>(STORAGE_KEYS.config, {}),
  }));

  const [activeTab, setActiveTab] = useState<NavTabId>('installer');
  const [loaderPreset, setLoaderPreset] = useState<'all' | 'fabric' | 'quilt' | 'forge'>('fabric');
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const [manifest, setManifest] = useState<MojangManifest | null>(null);
  const [manifestLoading, setManifestLoading] = useState(false);
  const [manifestError, setManifestError] = useState<string | null>(null);
  const [selectedVersionId, setSelectedVersionId] = useState<string>(() => config.versionId || '');

  const [componentStatus, setComponentStatus] = useState<ComponentStatusResponse | null>(null);
  const [componentLoading, setComponentLoading] = useState(false);
  const [componentError, setComponentError] = useState<string | null>(null);
  const [setupRecord, setSetupRecord] = useState<PersistedSetupRecord | null>(() =>
    readStorage<PersistedSetupRecord | null>(STORAGE_KEYS.setupState, null)
  );
  const initialRouteDecidedRef = useRef(false);

  const [projectFiles, setProjectFiles] = useState<ProjectFileEntry[]>([]);
  const [downloads, setDownloads] = useState<DownloadQueueItem[]>(() =>
    readStorage<DownloadQueueItem[]>(STORAGE_KEYS.downloads, [])
  );
  const [savedProfiles, setSavedProfiles] = useState<SavedVersionProfile[]>(() =>
    readStorage<SavedVersionProfile[]>(STORAGE_KEYS.savedVersions, [])
  );
  const [installedContent, setInstalledContent] = useState<InstalledContentItem[]>(() =>
    readStorage<InstalledContentItem[]>(STORAGE_KEYS.installedContent, [])
  );
  const [activity, setActivity] = useState<ActivityEvent[]>(() =>
    readStorage<ActivityEvent[]>(STORAGE_KEYS.activity, [])
  );

  const [offlineProfiles, setOfflineProfiles] = useState<OfflineProfile[]>(() =>
    readStorage<OfflineProfile[]>(STORAGE_KEYS.offlineProfiles, [])
  );
  const [activeOfflineId, setActiveOfflineId] = useState<string | null>(() => {
    try {
      return window.localStorage.getItem(STORAGE_KEYS.activeOffline);
    } catch {
      return null;
    }
  });

  const [launchModalOpen, setLaunchModalOpen] = useState(false);
  const [launchStage, setLaunchStage] = useState<number>(0);
  const [searchOpen, setSearchOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [notifOpen, setNotifOpen] = useState(false);
  const [showSplash, setShowSplash] = useState<boolean>(() => config.showSplash);

  const [online, setOnline] = useState<boolean>(
    typeof navigator !== 'undefined' ? navigator.onLine : true
  );
  const [clockText, setClockText] = useState<string>(nowTimeLabel);

  const notifRef = useRef<HTMLDivElement | null>(null);
  const searchInputRef = useRef<HTMLInputElement | null>(null);

  // Sync appearance tokens to :root
  useEffect(() => {
    const root = document.documentElement;
    root.dataset.accent = config.accentPreset;
    root.dataset.density = config.uiDensity;
    root.dataset.motion = config.reducedMotion ? 'reduced' : 'normal';
  }, [config.accentPreset, config.uiDensity, config.reducedMotion]);

  // Persist user state
  useEffect(() => {
    writeStorage(STORAGE_KEYS.config, config);
  }, [config]);

  useEffect(() => {
    writeStorage(STORAGE_KEYS.offlineProfiles, offlineProfiles);
  }, [offlineProfiles]);

  useEffect(() => {
    try {
      if (activeOfflineId) {
        window.localStorage.setItem(STORAGE_KEYS.activeOffline, activeOfflineId);
      } else {
        window.localStorage.removeItem(STORAGE_KEYS.activeOffline);
      }
    } catch {
      // Ignore quota error
    }
  }, [activeOfflineId]);

  useEffect(() => {
    writeStorage(STORAGE_KEYS.downloads, downloads);
  }, [downloads]);

  useEffect(() => {
    writeStorage(STORAGE_KEYS.savedVersions, savedProfiles);
  }, [savedProfiles]);

  useEffect(() => {
    writeStorage(STORAGE_KEYS.installedContent, installedContent);
  }, [installedContent]);

  useEffect(() => {
    writeStorage(STORAGE_KEYS.activity, activity);
  }, [activity]);

  useEffect(() => {
    if (setupRecord) {
      writeStorage(STORAGE_KEYS.setupState, setupRecord);
    }
  }, [setupRecord]);

  const pushActivity = useCallback(
    (
      kind: ActivityEvent['kind'],
      title: string,
      detail: string,
      tone: ActivityEvent['tone'] = 'info'
    ) => {
      const entry: ActivityEvent = {
        id: `act_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 6)}`,
        kind,
        title,
        detail,
        timestamp: nowTimeLabel(),
        tone,
      };
      setActivity((prev) => [entry, ...prev.slice(0, 29)]);
    },
    []
  );

  // Brief splash on load if enabled
  useEffect(() => {
    if (!showSplash) return;
    const t = window.setTimeout(() => setShowSplash(false), 620);
    return () => window.clearTimeout(t);
  }, [showSplash]);

  // Keyboard shortcuts (Cmd/Ctrl+K search, Escape closes modals)
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setSearchOpen((v) => !v);
      } else if (e.key === 'Escape') {
        setSearchOpen(false);
        setNotifOpen(false);
        setLaunchModalOpen(false);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  useEffect(() => {
    if (searchOpen) {
      window.setTimeout(() => searchInputRef.current?.focus(), 40);
    }
  }, [searchOpen]);

  // Click outside notifications popover
  useEffect(() => {
    if (!notifOpen) return;
    const onClick = (e: MouseEvent) => {
      if (notifRef.current && !notifRef.current.contains(e.target as Node)) {
        setNotifOpen(false);
      }
    };
    window.addEventListener('mousedown', onClick);
    return () => window.removeEventListener('mousedown', onClick);
  }, [notifOpen]);

  const loadManifest = useCallback(async () => {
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
        versionId: prev.versionId || data.latest.release,
      }));
      pushActivity(
        'version',
        `Mojang manifest synced`,
        `Latest release ${data.latest.release} · ${data.versions.length} versions indexed`,
        'success'
      );
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err);
      setManifestError(message);
      pushActivity('version', 'Manifest sync failed', message, 'warning');
    } finally {
      setManifestLoading(false);
    }
  }, [pushActivity]);

  const applyComponentInspection = useCallback(
    (payload: ComponentStatusResponse) => {
      setComponentStatus(payload);

      const saved = readStorage<PersistedSetupRecord | null>(STORAGE_KEYS.setupState, null);
      const validAgainstRecord =
        Boolean(payload.allMandatoryInstalled) &&
        Boolean(saved?.setupCompleted) &&
        saved?.targetAbi === payload.abi;

      if (!initialRouteDecidedRef.current) {
        initialRouteDecidedRef.current = true;
        if (validAgainstRecord) {
          setActiveTab(config.startupTab || 'home');
        } else {
          // Do NOT open Home directly when components are incomplete or corrupted
          setActiveTab('installer');
        }
      }

      if (validAgainstRecord && saved) {
        setSetupRecord({
          ...saved,
          lastVerifiedAt: payload.verifiedAt ?? new Date().toISOString(),
        });
      }
    },
    [config.startupTab]
  );

  const inspectComponents = useCallback(
    async (abiOverride?: 'arm64-v8a' | 'armeabi-v7a') => {
      const abi = abiOverride ?? config.targetAbi;
      setComponentLoading(true);
      setComponentError(null);
      try {
        const res = await fetch(`/api/components/status?abi=${encodeURIComponent(abi)}`);
        if (!res.ok) {
          throw new Error(`HTTP ${res.status}`);
        }
        const payload = (await res.json()) as ComponentStatusResponse;
        applyComponentInspection(payload);
      } catch (err) {
        setComponentError(err instanceof Error ? err.message : String(err));
      } finally {
        setComponentLoading(false);
      }
    },
    [config.targetAbi, applyComponentInspection]
  );

  const validateComponents = useCallback(
    async (abiOverride?: 'arm64-v8a' | 'armeabi-v7a') => {
      const abi = abiOverride ?? config.targetAbi;
      setComponentLoading(true);
      setComponentError(null);
      try {
        const res = await fetch('/api/components/validate', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ abi }),
        });
        if (!res.ok) {
          throw new Error(`HTTP ${res.status}`);
        }
        const payload = (await res.json()) as ComponentStatusResponse;
        applyComponentInspection(payload);
        pushActivity(
          'installer',
          `Validated ${abi} manifest & disk state`,
          `${payload.mandatoryValid ?? 0}/${payload.mandatoryTotal ?? 0} mandatory verified on disk`,
          payload.allMandatoryInstalled ? 'success' : 'info'
        );
      } catch (err) {
        setComponentError(err instanceof Error ? err.message : String(err));
      } finally {
        setComponentLoading(false);
      }
    },
    [config.targetAbi, applyComponentInspection, pushActivity]
  );

  const handleStartNexora = useCallback(() => {
    if (!componentStatus?.allMandatoryInstalled) {
      return;
    }
    const nowIso = new Date().toISOString();
    const recordComponents: PersistedSetupRecord['components'] = {};
    for (const c of componentStatus.components) {
      if (c.supportedOnAbi && c.installed) {
        recordComponents[c.id] = {
          version: c.version ?? '',
          abi: componentStatus.abi,
          sha256: c.sha256,
        };
      }
    }
    const record: PersistedSetupRecord = {
      setupCompleted: true,
      manifestSchemaVersion: componentStatus.manifestSchemaVersion ?? 2,
      manifestUpdatedAt: componentStatus.manifestUpdatedAt ?? '',
      targetAbi: componentStatus.abi,
      installDir: componentStatus.installDir ?? `.nexora-runtime/${componentStatus.abi}/`,
      completedAt: nowIso,
      lastVerifiedAt: nowIso,
      components: recordComponents,
    };
    setSetupRecord(record);
    pushActivity(
      'installer',
      'First-Time Setup completed',
      `Verified ${Object.keys(recordComponents).length} components for ${componentStatus.abi}`,
      'success'
    );
    setActiveTab('home');
  }, [componentStatus, pushActivity]);

  useEffect(() => {
    if (config.checkManifestOnBoot) {
      loadManifest();
    }
    fetch('/api/project/files')
      .then((r) => (r.ok ? r.json() : { files: [] }))
      .then((data: { files?: ProjectFileEntry[] }) => {
        if (Array.isArray(data.files)) setProjectFiles(data.files);
      })
      .catch(() => setProjectFiles([]));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    inspectComponents(config.targetAbi);
  }, [config.targetAbi, inspectComponents]);

  // Real online/offline & clock
  useEffect(() => {
    const onOnline = () => setOnline(true);
    const onOffline = () => setOnline(false);
    window.addEventListener('online', onOnline);
    window.addEventListener('offline', onOffline);
    const timer = window.setInterval(() => setClockText(nowTimeLabel()), 30000);
    return () => {
      window.removeEventListener('online', onOnline);
      window.removeEventListener('offline', onOffline);
      window.clearInterval(timer);
    };
  }, []);

  // Launch preflight progressive evaluation (real checks, no fake MC execution)
  useEffect(() => {
    if (!launchModalOpen) {
      setLaunchStage(0);
      return;
    }
    setLaunchStage(1);
    const timers = [
      window.setTimeout(() => setLaunchStage(2), 240),
      window.setTimeout(() => setLaunchStage(3), 480),
      window.setTimeout(() => setLaunchStage(4), 720),
      window.setTimeout(() => setLaunchStage(5), 960),
    ];
    return () => timers.forEach((t) => window.clearTimeout(t));
  }, [launchModalOpen]);

  const exportAndroidZip = useCallback(() => {
    const a = document.createElement('a');
    a.href = '/api/project/export-zip';
    a.download = 'NEXORA-Launcher-Android-Source.zip';
    document.body.appendChild(a);
    a.click();
    a.remove();
    pushActivity('file', 'Exported Android source ZIP', `${projectFiles.length} project files bundled`, 'success');
  }, [projectFiles.length, pushActivity]);

  const navigateTo = useCallback((tab: NavTabId, preset?: 'fabric' | 'forge' | 'quilt') => {
    if (preset) setLoaderPreset(preset);
    setActiveTab(tab);
    setMobileMenuOpen(false);
    setNotifOpen(false);
  }, []);

  const handleSelectVersion = useCallback(
    (id: string) => {
      setSelectedVersionId(id);
      setConfig((prev) => ({
        ...prev,
        versionId: id,
        javaMajor: prev.autoSelectJava ? recommendedJavaForVersion(id) : prev.javaMajor,
      }));
      pushActivity('version', `Selected Minecraft ${id}`, `Recommended Java ${recommendedJavaForVersion(id)}`, 'info');
    },
    [pushActivity]
  );

  const handleQueueDownload = useCallback(
    (item: DownloadQueueItem) => {
      setDownloads((prev) => [item, ...prev.slice(0, 49)]);
      pushActivity(
        item.kind === 'component' ? 'installer' : item.kind === 'loader' ? 'version' : item.kind,
        `Queued ${item.title}`,
        item.subtitle,
        item.status === 'exported' ? 'success' : 'info'
      );
    },
    [pushActivity]
  );

  const handleUpdateDownloadStatus = useCallback((id: string, status: DownloadQueueItem['status']) => {
    setDownloads((prev) =>
      prev.map((d) =>
        d.id === id
          ? {
              ...d,
              status,
              progress: status === 'ready' || status === 'exported' ? 100 : status === 'cancelled' ? 0 : d.progress,
            }
          : d
      )
    );
  }, []);

  const handleSaveVersionProfile = useCallback(
    (profile: SavedVersionProfile) => {
      setSavedProfiles((prev) => {
        const exists = prev.some((p) => p.versionId === profile.versionId && p.loader === profile.loader);
        if (exists) return prev;
        return [profile, ...prev];
      });
      pushActivity('version', `Saved profile ${profile.name}`, `${profile.loader} · Java ${profile.javaMajor}`, 'success');
    },
    [pushActivity]
  );

  const handleDeleteVersionProfile = useCallback(
    (id: string) => {
      setSavedProfiles((prev) => prev.filter((p) => p.id !== id));
      pushActivity('version', 'Removed saved version profile', id, 'info');
    },
    [pushActivity]
  );

  const handleAddInstalledContent = useCallback(
    (item: InstalledContentItem) => {
      setInstalledContent((prev) => {
        const exists = prev.some((e) => e.type === item.type && e.filename === item.filename);
        if (exists) return prev;
        return [item, ...prev];
      });
      pushActivity(item.type, `Added ${item.title}`, `${item.type} · ${item.mcVersion}`, 'success');
    },
    [pushActivity]
  );

  const handleToggleInstalledContent = useCallback((id: string) => {
    setInstalledContent((prev) =>
      prev.map((item) => (item.id === id ? { ...item, enabled: !item.enabled } : item))
    );
  }, []);

  const handleRemoveInstalledContent = useCallback(
    (id: string) => {
      const target = installedContent.find((item) => item.id === id);
      setInstalledContent((prev) => prev.filter((item) => item.id !== id));
      if (target) {
        pushActivity(target.type, `Removed ${target.title}`, target.filename, 'info');
      }
    },
    [installedContent, pushActivity]
  );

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
    pushActivity('account', `Created offline profile ${username}`, 'Local UUID v3 profile active', 'success');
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
    pushActivity('account', `Renamed profile to ${username}`, `UUID updated`, 'info');
    return null;
  };

  const handleDeleteOffline = (id: string) => {
    const target = offlineProfiles.find((p) => p.id === id);
    setOfflineProfiles((prev) => prev.filter((p) => p.id !== id));
    setActiveOfflineId((prev) => (prev === id ? null : prev));
    if (target) {
      pushActivity('account', `Removed profile ${target.username}`, 'Offline profile deleted', 'info');
    }
  };

  const handleResetAllSettings = () => {
    setConfig(DEFAULT_CONFIG);
    pushActivity('settings', 'Reset settings to default', 'All 12 categories restored', 'info');
  };

  const handleClearCache = () => {
    setDownloads([]);
    setActivity([]);
    pushActivity('settings', 'Cleared local queue & activity cache', 'Profiles preserved', 'info');
  };

  const activeOfflineProfile = offlineProfiles.find((p) => p.id === activeOfflineId) ?? null;
  const effectiveVersion = selectedVersionId || manifest?.latest.release || '1.21.4';
  const activeDownloadsCount = downloads.filter((d) => d.status !== 'cancelled').length;

  const searchResults = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    const pages = NAV_ITEMS.filter((n) => !q || n.label.toLowerCase().includes(q)).slice(0, 6);
    const versions =
      manifest?.versions
        .filter((v) => !q || v.id.toLowerCase().includes(q))
        .slice(0, 6) ?? [];
    const files = projectFiles
      .filter((f) => q && f.path.toLowerCase().includes(q))
      .slice(0, 5);
    return { pages, versions, files };
  }, [searchQuery, manifest, projectFiles]);

  const currentNavLabel = NAV_ITEMS.find((n) => n.id === activeTab)?.label ?? 'Home';
  const requiredJava = recommendedJavaForVersion(effectiveVersion);
  const componentsAvailable =
    componentStatus?.components.filter((c) => c.supportedOnAbi && c.available).length ?? 0;
  const componentsTotal =
    componentStatus?.components.filter((c) => c.supportedOnAbi).length ?? 9;

  const effectiveSetupState: 'needs_setup' | 'needs_repair' | 'completed_valid' = (() => {
    if (componentStatus?.allMandatoryInstalled) {
      return setupRecord?.setupCompleted && setupRecord.targetAbi === componentStatus.abi
        ? 'completed_valid'
        : 'needs_setup';
    }
    if (
      componentStatus?.setupState === 'needs_repair' ||
      Boolean(setupRecord?.setupCompleted)
    ) {
      return 'needs_repair';
    }
    return 'needs_setup';
  })();

  return (
    <div className="flex min-h-screen bg-[var(--nx-canvas)] text-[var(--nx-text)]">
      {/* Lightweight Splash Screen */}
      {showSplash && (
        <div
          className="fixed inset-0 z-[100] flex flex-col items-center justify-center bg-[#070914]"
          aria-label="Loading NEXORA Launcher"
        >
          <img
            src="/src/assets/images/nexora_logo_full.png"
            alt="NEXORA Launcher"
            referrerPolicy="no-referrer"
            className="h-auto w-60 max-w-[70vw] object-contain sm:w-72"
          />
          <div className="mt-6 h-1 w-44 overflow-hidden rounded-full bg-white/10">
            <div className="h-full w-3/4 rounded-full bg-[var(--nx-accent)] transition-all duration-500" />
          </div>
          <p className="mt-3 font-mono text-[11px] text-slate-400">Initializing NEXORA Studio...</p>
        </div>
      )}

      {/* Desktop & Landscape Tablet Sidebar */}
      <aside
        className={`hidden shrink-0 flex-col border-r border-white/[0.07] bg-[var(--nx-sidebar)] transition-[width] duration-200 md:flex ${
          config.sidebarCollapsed ? 'w-[74px]' : 'w-[228px] lg:w-[244px]'
        }`}
      >
        {/* Brand Row */}
        <div className="flex h-[70px] items-center justify-between gap-2 px-4">
          <button
            type="button"
            onClick={() => navigateTo('home')}
            className="flex min-w-0 items-center gap-2.5 text-left"
          >
            <img
              src="/src/assets/images/nexora_logo_symbol.png"
              alt="NEXORA"
              referrerPolicy="no-referrer"
              className="h-9 w-9 shrink-0 object-contain"
            />
            {!config.sidebarCollapsed && (
              <div className="min-w-0 leading-tight">
                <p className="font-display text-[17px] font-extrabold tracking-tight whitespace-nowrap text-white">
                  NEX<span className="text-[var(--nx-accent-bright)]">ORA</span>
                </p>
                <p className="text-[11px] font-medium text-slate-400">Launcher</p>
              </div>
            )}
          </button>

          {!config.sidebarCollapsed && (
            <button
              type="button"
              onClick={() => setConfig((prev) => ({ ...prev, sidebarCollapsed: true }))}
              title="Collapse sidebar"
              aria-label="Collapse sidebar"
              className="rounded-lg p-1.5 text-slate-500 transition-colors hover:bg-white/5 hover:text-slate-200"
            >
              <ChevronLeft className="h-4 w-4" />
            </button>
          )}
        </div>

        {config.sidebarCollapsed && (
          <div className="flex justify-center pb-2">
            <button
              type="button"
              onClick={() => setConfig((prev) => ({ ...prev, sidebarCollapsed: false }))}
              title="Expand sidebar"
              aria-label="Expand sidebar"
              className="rounded-lg p-1.5 text-slate-500 transition-colors hover:bg-white/5 hover:text-slate-200"
            >
              <PanelLeftOpen className="h-4 w-4" />
            </button>
          </div>
        )}

        {/* 11-Item Vertical Navigation */}
        <nav className="flex-1 space-y-1 overflow-y-auto px-3 py-2" aria-label="Main navigation">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = activeTab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => navigateTo(item.id)}
                title={config.sidebarCollapsed ? item.label : undefined}
                className={`group flex min-h-[40px] w-full items-center gap-3 rounded-xl px-3 text-[13px] font-medium whitespace-nowrap transition-all focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-purple-400 ${
                  config.sidebarCollapsed ? 'justify-center px-0' : ''
                } ${
                  active
                    ? 'nx-nav-active text-white font-semibold'
                    : 'text-slate-300/80 hover:bg-white/[0.06] hover:text-white'
                }`}
              >
                <Icon
                  className={`h-[17px] w-[17px] shrink-0 transition-transform duration-150 ${
                    active ? 'text-white' : 'text-slate-400 group-hover:text-white'
                  }`}
                />
                {!config.sidebarCollapsed && <span className="truncate">{item.label}</span>}
                {!config.sidebarCollapsed && item.id === 'downloads' && activeDownloadsCount > 0 && (
                  <span className="ml-auto font-mono text-[11px] nx-tabular text-purple-100">
                    {activeDownloadsCount}
                  </span>
                )}
                {!config.sidebarCollapsed &&
                  item.id === 'installer' &&
                  effectiveSetupState !== 'completed_valid' && (
                    <span
                      className={`ml-auto h-2 w-2 rounded-full ${
                        effectiveSetupState === 'needs_repair' ? 'bg-amber-400' : 'bg-purple-300'
                      }`}
                      title={
                        effectiveSetupState === 'needs_repair'
                          ? 'Repair required'
                          : 'First-time setup required'
                      }
                    />
                  )}
              </button>
            );
          })}
        </nav>

        {/* Bottom NEXORA Build Card */}
        <div className="p-3">
          <button
            type="button"
            onClick={() => navigateTo('about')}
            className={`group relative w-full overflow-hidden rounded-2xl border border-purple-500/35 bg-gradient-to-br from-[#1d1242] via-[#2b1464] to-[#4c1d95] text-left transition-colors hover:border-purple-400/70 ${
              config.sidebarCollapsed ? 'flex h-12 items-center justify-center p-2' : 'p-3.5'
            }`}
          >
            {config.sidebarCollapsed ? (
              <Sparkles className="h-5 w-5 text-purple-200" />
            ) : (
              <div className="relative z-10">
                <div className="flex items-center justify-between gap-2">
                  <p className="font-display text-xs font-extrabold tracking-wide text-white">
                    NEXORA
                  </p>
                  <ChevronRight className="h-3.5 w-3.5 text-purple-200 transition-transform group-hover:translate-x-0.5" />
                </div>
                <p className="mt-0.5 font-mono text-[11px] text-purple-200">v0.1.0-alpha</p>
                <p className="mt-2 text-[11px] leading-snug text-purple-100/75">
                  ARM64 &amp; ARMv7 Android Java launcher studio.
                </p>
              </div>
            )}
          </button>
        </div>
      </aside>

      {/* Mobile / Portrait Drawer */}
      {mobileMenuOpen && (
        <div className="fixed inset-0 z-50 flex md:hidden">
          <div
            className="fixed inset-0 bg-black/75 backdrop-blur-xs"
            onClick={() => setMobileMenuOpen(false)}
            aria-hidden="true"
          />
          <aside className="relative z-10 flex w-[264px] max-w-[82vw] flex-col border-r border-white/10 bg-[var(--nx-sidebar)] shadow-2xl">
            <div className="flex h-16 items-center justify-between border-b border-white/[0.08] px-4">
              <div className="flex items-center gap-2.5">
                <img
                  src="/src/assets/images/nexora_logo_symbol.png"
                  alt="NEXORA"
                  referrerPolicy="no-referrer"
                  className="h-8 w-8 object-contain"
                />
                <span className="font-display text-base font-extrabold tracking-tight text-white">
                  NEX<span className="text-[var(--nx-accent-bright)]">ORA</span>
                </span>
              </div>
              <button
                type="button"
                onClick={() => setMobileMenuOpen(false)}
                aria-label="Close navigation"
                className="flex h-9 w-9 items-center justify-center rounded-lg text-slate-400 hover:bg-white/10 hover:text-white"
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
                    className={`flex min-h-[44px] w-full items-center gap-3 rounded-xl px-3.5 text-sm font-medium ${
                      active ? 'nx-nav-active text-white' : 'text-slate-300 hover:bg-white/5'
                    }`}
                  >
                    <Icon className="h-4 w-4 shrink-0" />
                    <span className="truncate">{item.label}</span>
                    {item.id === 'downloads' && activeDownloadsCount > 0 && (
                      <span className="ml-auto font-mono text-xs nx-tabular text-purple-100">
                        {activeDownloadsCount}
                      </span>
                    )}
                  </button>
                );
              })}
            </nav>
          </aside>
        </div>
      )}

      {/* Main Content Shell */}
      <div className="flex min-w-0 flex-1 flex-col">
        {/* Top Launcher Header */}
        <header className="sticky top-0 z-30 flex min-h-[64px] items-center justify-between gap-3 border-b border-white/[0.06] bg-[#070914]/88 px-4 py-2 backdrop-blur-md sm:px-6">
          {/* Left: Mobile Menu + Profile Greeting / Context Title */}
          <div className="flex min-w-0 items-center gap-3">
            <button
              type="button"
              onClick={() => setMobileMenuOpen(true)}
              aria-label="Open navigation"
              className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-[#111528] text-slate-200 hover:border-purple-400/50 md:hidden"
            >
              <Menu className="h-5 w-5" />
            </button>

            <button
              type="button"
              onClick={() => navigateTo('accounts')}
              className="hidden h-10 w-10 shrink-0 overflow-hidden rounded-full border-2 border-purple-500/55 bg-[#151a31] sm:block"
              title="Manage account"
            >
              <img
                src="/src/assets/images/nexora_player_avatar_1798570325425.jpg"
                alt="Player avatar"
                referrerPolicy="no-referrer"
                className="h-full w-full object-cover"
              />
            </button>

            <div className="min-w-0">
              {activeTab === 'home' ? (
                <>
                  <p className="truncate font-display text-sm font-bold text-white sm:text-base">
                    Welcome back, {activeOfflineProfile ? activeOfflineProfile.username : 'Player'}
                  </p>
                  <p className="truncate text-[11px] text-slate-400 sm:text-xs">
                    {activeOfflineProfile
                      ? 'Offline local profile · Ready to inspect & launch'
                      : 'Ready to configure Minecraft Java Edition'}
                  </p>
                </>
              ) : (
                <>
                  <p className="truncate font-display text-sm font-bold text-white sm:text-base">
                    {currentNavLabel}
                  </p>
                  <p className="truncate text-[11px] text-slate-400">
                    NEXORA · Minecraft {effectiveVersion} · Java {config.javaMajor}
                  </p>
                </>
              )}
            </div>
          </div>

          {/* Right: Device ABI Switcher, Online/Clock, Search, Activity Bell, Settings */}
          <div className="flex shrink-0 items-center gap-2 sm:gap-2.5">
            <button
              type="button"
              onClick={() => {
                const nextAbi = config.targetAbi === 'arm64-v8a' ? 'armeabi-v7a' : 'arm64-v8a';
                setConfig((prev) => ({ ...prev, targetAbi: nextAbi }));
                pushActivity('installer', `Switched target ABI to ${nextAbi}`, 'Component scan updated', 'info');
              }}
              title="Switch target Android ABI scan"
              className="hidden h-9 items-center gap-2 whitespace-nowrap rounded-xl border border-white/10 bg-[#111528] px-3 text-xs font-medium text-slate-200 transition-colors hover:border-purple-400/50 lg:inline-flex"
            >
              <Cpu className="h-3.5 w-3.5 text-sky-400" />
              <span className="font-mono">{config.targetAbi === 'arm64-v8a' ? 'ARM64' : 'ARMv7'}</span>
              <span className="text-slate-500">|</span>
              <span className="text-slate-400">{config.renderer}</span>
            </button>

            <span
              className="hidden items-center gap-1.5 px-1 text-xs text-slate-400 xl:inline-flex"
              title={online ? 'Network connected' : 'Offline mode'}
            >
              {online ? (
                <Wifi className="h-3.5 w-3.5 text-emerald-400" />
              ) : (
                <WifiOff className="h-3.5 w-3.5 text-rose-400" />
              )}
              <span className="font-mono nx-tabular">{clockText}</span>
            </span>

            <button
              type="button"
              onClick={() => setSearchOpen(true)}
              aria-label="Quick search"
              title="Quick search (Ctrl+K)"
              className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-[#111528] text-slate-300 transition-colors hover:border-purple-400/50 hover:text-white"
            >
              <Search className="h-4 w-4" />
            </button>

            <div className="relative" ref={notifRef}>
              <button
                type="button"
                onClick={() => setNotifOpen((v) => !v)}
                aria-label="Recent activity"
                title="Launcher activity"
                className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border transition-colors ${
                  notifOpen
                    ? 'border-purple-400/70 bg-purple-600/25 text-purple-200'
                    : 'border-white/10 bg-[#111528] text-slate-300 hover:border-purple-400/50 hover:text-white'
                }`}
              >
                <Bell className="h-4 w-4" />
              </button>

              {notifOpen && (
                <div className="nx-glass absolute right-0 top-12 z-40 w-[320px] max-w-[90vw] overflow-hidden rounded-2xl">
                  <div className="flex items-center justify-between border-b border-white/10 px-4 py-3">
                    <p className="font-display text-xs font-bold text-white">Launcher Activity</p>
                    <button
                      type="button"
                      onClick={() => setActivity([])}
                      disabled={activity.length === 0}
                      className="text-[11px] text-slate-400 hover:text-purple-300 disabled:opacity-40"
                    >
                      Clear
                    </button>
                  </div>
                  <div className="max-h-72 divide-y divide-white/[0.06] overflow-y-auto">
                    {activity.length === 0 ? (
                      <p className="px-4 py-6 text-center text-xs text-slate-400">
                        No session events recorded yet.
                      </p>
                    ) : (
                      activity.slice(0, 8).map((ev) => (
                        <div key={ev.id} className="px-4 py-2.5">
                          <div className="flex items-center justify-between gap-2">
                            <p className="truncate text-xs font-semibold text-white">{ev.title}</p>
                            <span className="shrink-0 font-mono text-[10px] nx-tabular text-slate-500">
                              {ev.timestamp}
                            </span>
                          </div>
                          <p className="mt-0.5 truncate text-[11px] text-slate-400">{ev.detail}</p>
                        </div>
                      ))
                    )}
                  </div>
                  <button
                    type="button"
                    onClick={() => navigateTo('downloads')}
                    className="block w-full border-t border-white/10 bg-white/[0.03] px-4 py-2.5 text-center text-xs font-semibold text-purple-300 hover:bg-purple-500/15"
                  >
                    Open Downloads Queue ({activeDownloadsCount})
                  </button>
                </div>
              )}
            </div>

            <button
              type="button"
              onClick={() => navigateTo('settings')}
              aria-label="Open settings"
              title="Settings"
              className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-[#111528] text-slate-300 transition-colors hover:border-purple-400/50 hover:text-white"
            >
              <Settings className="h-4 w-4" />
            </button>
          </div>
        </header>

        {/* Scrollable Content Area */}
        <main className="mx-auto w-full max-w-[1440px] flex-1 px-4 py-4 sm:px-6 sm:py-5">
          {activeTab === 'home' && (
            <DashboardView
              manifest={manifest}
              manifestLoading={manifestLoading}
              manifestError={manifestError}
              selectedVersionId={effectiveVersion}
              onSelectVersion={handleSelectVersion}
              config={config}
              onUpdateConfig={setConfig}
              activeOfflineProfile={activeOfflineProfile}
              componentStatus={componentStatus}
              componentLoading={componentLoading}
              projectFiles={projectFiles}
              activity={activity}
              downloads={downloads}
              installedContentCount={installedContent.length}
              onNavigate={navigateTo}
              onPlayClick={() => setLaunchModalOpen(true)}
              onExportZip={exportAndroidZip}
            />
          )}
          {activeTab === 'installer' && (
            <InstallerView
              abi={config.targetAbi}
              onAbiChange={(nextAbi) => setConfig((prev) => ({ ...prev, targetAbi: nextAbi }))}
              data={componentStatus}
              setupRecord={setupRecord}
              effectiveSetupState={effectiveSetupState}
              loading={componentLoading}
              error={componentError}
              onRefresh={() => inspectComponents(config.targetAbi)}
              onValidate={() => validateComponents(config.targetAbi)}
              onExportZip={exportAndroidZip}
              onQueueDownload={handleQueueDownload}
              onStartNexora={handleStartNexora}
              onOpenPreviewHome={() => navigateTo('home')}
            />
          )}
          {activeTab === 'versions' && (
            <VersionsView
              manifest={manifest}
              loading={manifestLoading}
              error={manifestError}
              selectedVersionId={effectiveVersion}
              savedProfiles={savedProfiles}
              onSaveProfile={handleSaveVersionProfile}
              onDeleteProfile={handleDeleteVersionProfile}
              onSelectVersion={handleSelectVersion}
              onRefresh={loadManifest}
              onQueueDownload={handleQueueDownload}
              onLaunchSelected={() => setLaunchModalOpen(true)}
              onOpenSettings={() => navigateTo('settings')}
            />
          )}
          {activeTab === 'accounts' && (
            <AccountsView
              offlineProfiles={offlineProfiles}
              activeOfflineId={activeOfflineId}
              onCreateOffline={handleCreateOffline}
              onRenameOffline={handleRenameOffline}
              onSelectOffline={(id) => {
                setActiveOfflineId(id);
                if (id) {
                  const found = offlineProfiles.find((p) => p.id === id);
                  if (found) pushActivity('account', `Switched to ${found.username}`, 'Offline profile active', 'info');
                }
              }}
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
              installedItems={installedContent}
              onAddInstalled={handleAddInstalledContent}
              onToggleInstalled={handleToggleInstalledContent}
              onRemoveInstalled={handleRemoveInstalledContent}
              onQueueDownload={handleQueueDownload}
            />
          )}
          {activeTab === 'resourcepacks' && (
            <ModsView
              defaultMcVersion={effectiveVersion}
              initialType="resourcepack"
              initialLoader="all"
              installedItems={installedContent}
              onAddInstalled={handleAddInstalledContent}
              onToggleInstalled={handleToggleInstalledContent}
              onRemoveInstalled={handleRemoveInstalledContent}
              onQueueDownload={handleQueueDownload}
            />
          )}
          {activeTab === 'shaders' && (
            <ModsView
              defaultMcVersion={effectiveVersion}
              initialType="shader"
              initialLoader="all"
              installedItems={installedContent}
              onAddInstalled={handleAddInstalledContent}
              onToggleInstalled={handleToggleInstalledContent}
              onRemoveInstalled={handleRemoveInstalledContent}
              onQueueDownload={handleQueueDownload}
            />
          )}
          {activeTab === 'downloads' && (
            <DownloadsView
              items={downloads}
              onUpdateStatus={handleUpdateDownloadStatus}
              onRemove={(id) => setDownloads((prev) => prev.filter((d) => d.id !== id))}
              onClearHistory={() =>
                setDownloads((prev) => prev.filter((d) => d.status === 'queued' || d.status === 'paused'))
              }
              onClearAll={() => setDownloads([])}
              onBrowseVersions={() => navigateTo('versions')}
              onBrowseMods={() => navigateTo('mods')}
            />
          )}
          {activeTab === 'settings' && (
            <ControlsConfigView
              config={config}
              onConfigChange={setConfig}
              onResetAll={handleResetAllSettings}
              onClearCache={handleClearCache}
              onRefreshManifest={loadManifest}
              onNavigateAbout={() => navigateTo('about')}
              manifest={manifest}
              componentStatus={componentStatus}
              onNotify={(title, detail) => pushActivity('settings', title, detail, 'info')}
            />
          )}
          {activeTab === 'files' && (
            <SourceBrowserView
              files={projectFiles}
              onExportZip={exportAndroidZip}
              onActivity={(title, detail) => pushActivity('file', title, detail, 'info')}
            />
          )}
          {activeTab === 'about' && (
            <AuditView
              manifest={manifest}
              manifestLoading={manifestLoading}
              onRefreshManifest={loadManifest}
              componentStatus={componentStatus}
              onExportZip={exportAndroidZip}
            />
          )}
        </main>
      </div>

      {/* Quick Search Modal (Ctrl+K) */}
      {searchOpen && (
        <div className="fixed inset-0 z-50 flex items-start justify-center bg-black/75 p-4 pt-16 backdrop-blur-xs sm:pt-24">
          <div className="nx-glass w-full max-w-xl overflow-hidden rounded-2xl">
            <div className="flex items-center gap-3 border-b border-white/10 px-4 py-3">
              <Search className="h-4 w-4 shrink-0 text-purple-400" />
              <input
                ref={searchInputRef}
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Jump to page, Minecraft version, or Android source file..."
                className="w-full bg-transparent text-sm text-white placeholder:text-slate-500 focus:outline-none"
              />
              <button
                type="button"
                onClick={() => setSearchOpen(false)}
                aria-label="Close search"
                className="rounded-lg p-1 text-slate-400 hover:text-white"
              >
                <X className="h-4 w-4" />
              </button>
            </div>
            <div className="max-h-[380px] space-y-3 overflow-y-auto p-3">
              {searchResults.pages.length > 0 && (
                <div>
                  <p className="px-2 pb-1.5 text-[11px] font-semibold text-slate-400">Navigation</p>
                  <div className="grid grid-cols-2 gap-1 sm:grid-cols-3">
                    {searchResults.pages.map((p) => {
                      const Icon = p.icon;
                      return (
                        <button
                          key={p.id}
                          type="button"
                          onClick={() => {
                            navigateTo(p.id);
                            setSearchOpen(false);
                            setSearchQuery('');
                          }}
                          className="flex items-center gap-2 rounded-xl px-3 py-2 text-left text-xs font-medium text-slate-200 hover:bg-purple-500/20 hover:text-white"
                        >
                          <Icon className="h-3.5 w-3.5 shrink-0 text-purple-400" />
                          <span className="truncate">{p.label}</span>
                        </button>
                      );
                    })}
                  </div>
                </div>
              )}

              {searchResults.versions.length > 0 && (
                <div>
                  <p className="px-2 pb-1.5 text-[11px] font-semibold text-slate-400">Minecraft Versions</p>
                  <div className="space-y-1">
                    {searchResults.versions.map((v) => (
                      <button
                        key={v.id}
                        type="button"
                        onClick={() => {
                          handleSelectVersion(v.id);
                          navigateTo('versions');
                          setSearchOpen(false);
                          setSearchQuery('');
                        }}
                        className="flex w-full items-center justify-between rounded-xl px-3 py-2 text-left text-xs hover:bg-purple-500/15"
                      >
                        <span className="font-mono font-semibold text-white">{v.id}</span>
                        <span className="text-slate-400">
                          {v.type.replace('_', ' ')} · {v.releaseTime.slice(0, 10)}
                        </span>
                      </button>
                    ))}
                  </div>
                </div>
              )}

              {searchResults.files.length > 0 && (
                <div>
                  <p className="px-2 pb-1.5 text-[11px] font-semibold text-slate-400">Android Project Files</p>
                  <div className="space-y-1">
                    {searchResults.files.map((f) => (
                      <button
                        key={f.path}
                        type="button"
                        onClick={() => {
                          navigateTo('files');
                          setSearchOpen(false);
                          setSearchQuery('');
                        }}
                        className="flex w-full items-center justify-between gap-3 rounded-xl px-3 py-2 text-left text-xs hover:bg-purple-500/15"
                      >
                        <span className="truncate font-mono text-slate-200">{f.path}</span>
                        <span className="shrink-0 text-slate-500">{f.category}</span>
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      {/* Honest Launch Preflight Modal */}
      {launchModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-xs">
          <div className="nx-glass w-full max-w-lg rounded-2xl p-6">
            <div className="flex items-start justify-between gap-4 border-b border-white/10 pb-4">
              <div>
                <h2 className="font-display text-lg font-bold text-white">
                  Launch Preflight · Minecraft {effectiveVersion}
                </h2>
                <p className="mt-0.5 text-xs text-slate-400">
                  Evaluates the same checks enforced by Android{' '}
                  <code className="text-purple-300">LwjglBridge.java</code> &amp;{' '}
                  <code className="text-purple-300">JavaRuntimeManager.java</code>.
                </p>
              </div>
              <button
                type="button"
                onClick={() => setLaunchModalOpen(false)}
                aria-label="Close preflight"
                className="rounded-lg p-1 text-slate-400 hover:bg-white/10 hover:text-white"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            {/* Progress bar */}
            <div className="mt-4">
              <div className="flex items-center justify-between text-xs">
                <span className="text-slate-300">
                  {launchStage < 5 ? 'Running preflight verification...' : 'Preflight inspection complete'}
                </span>
                <span className="font-mono nx-tabular font-semibold text-purple-300">
                  {Math.min(100, launchStage * 20)}%
                </span>
              </div>
              <div className="mt-2 h-2 w-full overflow-hidden rounded-full bg-white/10">
                <div
                  className="h-full rounded-full bg-gradient-to-r from-[var(--nx-accent-deep)] to-[var(--nx-accent-bright)] transition-all duration-300"
                  style={{ width: `${Math.min(100, launchStage * 20)}%` }}
                />
              </div>
            </div>

            <div className="mt-4 divide-y divide-white/[0.08] text-xs">
              <PreflightRow
                ready={launchStage >= 1}
                ok={Boolean(manifest) || Boolean(selectedVersionId)}
                label="Mojang Version Metadata"
                value={`Minecraft ${effectiveVersion}`}
              />
              <PreflightRow
                ready={launchStage >= 2}
                ok={config.javaMajor >= requiredJava || (config.targetAbi === 'armeabi-v7a' && requiredJava <= 17)}
                label="Java Runtime Compatibility"
                value={`Java ${config.javaMajor} (rec. Java ${requiredJava})`}
              />
              <PreflightRow
                ready={launchStage >= 3}
                ok={!(config.targetAbi === 'armeabi-v7a' && config.renderer === 'ZINK')}
                label="RAM & Renderer Profile"
                value={`${config.allocatedRamMb} MB · ${config.renderer}`}
              />
              <PreflightRow
                ready={launchStage >= 4}
                ok={Boolean(activeOfflineProfile)}
                label="Active Account Profile"
                value={
                  activeOfflineProfile
                    ? `${activeOfflineProfile.username} (Offline)`
                    : 'Sign in on Android / select Offline'
                }
              />
              <PreflightRow
                ready={launchStage >= 5}
                ok={Boolean(componentStatus?.canInstall)}
                label="Native Runtime Archives (.so / JRE)"
                value={`${componentsAvailable}/${componentsTotal} present on disk`}
              />
            </div>

            {offlineProfiles.length > 0 && (
              <div className="mt-4 flex items-center justify-between gap-3 rounded-xl bg-[#090c1a] px-3.5 py-2.5 text-xs">
                <span className="text-slate-300">Switch local offline profile</span>
                <select
                  value={activeOfflineId ?? ''}
                  onChange={(e) => setActiveOfflineId(e.target.value || null)}
                  className="nx-input rounded-lg px-2.5 py-1 font-mono text-xs"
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

            <div className="mt-5 flex flex-wrap justify-end gap-2.5">
              <button
                type="button"
                onClick={() => {
                  setLaunchModalOpen(false);
                  navigateTo('installer');
                }}
                className="inline-flex min-h-[38px] items-center rounded-xl border border-white/15 bg-[#151a31] px-4 py-2 text-xs font-medium text-slate-200 hover:border-purple-400/50"
              >
                Open Installer
              </button>
              <button
                type="button"
                onClick={() => {
                  setLaunchModalOpen(false);
                  navigateTo('settings');
                }}
                className="inline-flex min-h-[38px] items-center rounded-xl border border-white/15 bg-[#151a31] px-4 py-2 text-xs font-medium text-slate-200 hover:border-purple-400/50"
              >
                Settings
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
                Export Android ZIP
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function PreflightRow({
  ready,
  ok,
  label,
  value,
}: {
  ready: boolean;
  ok: boolean;
  label: string;
  value: string;
}) {
  return (
    <div className="flex items-center justify-between gap-3 py-3">
      <span className="text-slate-300">{label}</span>
      {!ready ? (
        <span className="inline-flex items-center gap-1.5 font-mono text-slate-400">
          <Loader2 className="h-3.5 w-3.5 animate-spin text-purple-400" />
          Checking...
        </span>
      ) : ok ? (
        <span className="inline-flex items-center gap-1.5 font-mono text-emerald-400">
          <CheckCircle2 className="h-4 w-4 shrink-0" />
          <span className="truncate">{value}</span>
        </span>
      ) : (
        <span className="inline-flex items-center gap-1.5 font-mono text-amber-300">
          <AlertTriangle className="h-4 w-4 shrink-0" />
          <span className="truncate">{value}</span>
        </span>
      )}
    </div>
  );
}
