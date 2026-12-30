import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  Bell,
  Boxes,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Download,
  FolderOpen,
  Gamepad2,
  Home,
  Layers,
  Loader2,
  Menu,
  PackagePlus,
  PanelLeftOpen,
  Puzzle,
  Search,
  Settings,
  Sun,
  User,
  Wifi,
  WifiOff,
  X,
} from 'lucide-react';
import { DashboardView } from './components/DashboardView';
import { VersionsView } from './components/VersionsView';
import { AccountsView, type ActiveAccountRef } from './components/AccountsView';
import { ModsView } from './components/ModsView';
import { DownloadsView } from './components/DownloadsView';
import { ControlsHubView } from './components/ControlsHubView';
import { SettingsHubView } from './components/SettingsHubView';
import { SourceBrowserView } from './components/SourceBrowserView';
import { FirstTimeSetupWizard } from './components/FirstTimeSetupWizard';
import { WelcomeAccountScreen } from './components/WelcomeAccountScreen';
import type {
  ActivityEvent,
  ComponentStatusResponse,
  DownloadQueueItem,
  InstalledContentItem,
  LaunchConfigModel,
  LoaderId,
  MicrosoftAccountProfile,
  MojangManifest,
  NavTabId,
  OfflineProfile,
  PersistedSetupRecord,
  ProjectFileEntry,
  SavedVersionProfile,
  SystemDeviceInfo,
} from './types';
import { generateOfflineUuid, validateMinecraftUsername } from './utils/offlineUuid';
import {
  DEFAULT_CONFIG,
  DEFAULT_LAYOUT_CONFIG,
  STORAGE_KEYS,
  nowTimeLabel,
  readStorage,
  recommendedJavaForVersion,
  writeStorage,
} from './utils/storage';

const NAV_ITEMS: Array<{ id: NavTabId; label: string; icon: typeof Home; mobilePrimary?: boolean }> = [
  { id: 'home', label: 'Home', icon: Home, mobilePrimary: true },
  { id: 'versions', label: 'Versions', icon: Layers, mobilePrimary: true },
  { id: 'accounts', label: 'Accounts', icon: User },
  { id: 'mods', label: 'Mods', icon: Puzzle, mobilePrimary: true },
  { id: 'modpacks', label: 'Modpacks', icon: PackagePlus },
  { id: 'resourcepacks', label: 'Resource Packs', icon: Boxes },
  { id: 'shaders', label: 'Shaders', icon: Sun },
  { id: 'controls', label: 'Controls', icon: Gamepad2, mobilePrimary: true },
  { id: 'downloads', label: 'Downloads', icon: Download },
  { id: 'files', label: 'File Manager', icon: FolderOpen },
  { id: 'settings', label: 'Settings', icon: Settings, mobilePrimary: true },
];

const VALID_TABS = new Set<NavTabId>(NAV_ITEMS.map((i) => i.id));

export default function App() {
  const [config, setConfig] = useState<LaunchConfigModel>(() => {
    const saved = readStorage<Record<string, unknown>>(STORAGE_KEYS.config, {});
    const { targetAbi: _legacyAbi, ...cleanSaved } = saved;
    void _legacyAbi;
    const rawStartup = (cleanSaved as Partial<LaunchConfigModel>).startupTab;
    const safeStartup: NavTabId = rawStartup && VALID_TABS.has(rawStartup) ? rawStartup : 'home';
    return {
      ...DEFAULT_CONFIG,
      ...(cleanSaved as Partial<LaunchConfigModel>),
      startupTab: safeStartup,
    };
  });

  const [systemInfo, setSystemInfo] = useState<SystemDeviceInfo | null>(null);
  const [activeTab, setActiveTab] = useState<NavTabId>('home');
  const [loaderPreset, setLoaderPreset] = useState<'all' | 'fabric' | 'quilt' | 'forge' | 'neoforge'>('fabric');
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
  const detectedAbi: 'arm64-v8a' | 'armeabi-v7a' =
    systemInfo?.apkBuildAbi ?? componentStatus?.abi ?? 'arm64-v8a';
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

  const [microsoftProfiles, setMicrosoftProfiles] = useState<MicrosoftAccountProfile[]>(() => {
    const saved = readStorage<MicrosoftAccountProfile[]>(STORAGE_KEYS.microsoftProfiles, []);
    if (!Array.isArray(saved)) return [];
    // Never trust or load session tokens from localStorage; require re-auth after reload.
    return saved.map(({ sessionId: _drop, ...pub }) => {
      void _drop;
      return {
        ...pub,
        mode: 'microsoft',
        authState: 'reauth_required',
      };
    });
  });
  const [offlineProfiles, setOfflineProfiles] = useState<OfflineProfile[]>(() =>
    readStorage<OfflineProfile[]>(STORAGE_KEYS.offlineProfiles, [])
  );
  const [activeAccountRef, setActiveAccountRef] = useState<ActiveAccountRef | null>(() => {
    const savedRef = readStorage<ActiveAccountRef | null>(STORAGE_KEYS.activeAccountRef, null);
    if (savedRef && (savedRef.mode === 'microsoft' || savedRef.mode === 'offline') && savedRef.id) {
      return savedRef;
    }
    try {
      const legacyId = window.localStorage.getItem(STORAGE_KEYS.activeOffline);
      if (legacyId) return { mode: 'offline', id: legacyId };
    } catch {
      // Ignore storage read errors
    }
    return null;
  });
  const [launchNotice, setLaunchNotice] = useState<string | null>(null);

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

  // Sync Glassmorphism, appearance, and layout customization tokens to :root
  useEffect(() => {
    const root = document.documentElement;
    root.dataset.accent = config.accentPreset;
    root.dataset.density = config.uiDensity;
    root.dataset.motion = config.reducedMotion ? 'reduced' : 'normal';
    root.dataset.glassTheme = config.glassTheme ?? 'aurora';
    root.dataset.blur = config.enableGlassBlur === false ? 'off' : 'on';
    root.dataset.spacing = config.panelSpacing ?? 'normal';
    root.dataset.padding = config.panelPadding ?? 'normal';
    const blurPx = config.enableGlassBlur === false ? 0 : Math.max(0, Math.min(36, config.glassBlurPx ?? 22));
    const alpha = Math.max(0.04, Math.min(0.24, (config.glassOpacityPct ?? 9) / 100));
    const compScale = Math.max(0.85, Math.min(1.15, config.componentScale ?? 1));
    const icScale = Math.max(0.85, Math.min(1.25, config.iconScale ?? 1));
    const txtScale = Math.max(0.9, Math.min(1.15, config.textScale ?? 1));
    root.style.setProperty('--nx-glass-blur', `${blurPx}px`);
    root.style.setProperty('--nx-glass-alpha', alpha.toFixed(3));
    root.style.setProperty('--nx-glass-alpha-strong', Math.min(0.3, alpha + 0.045).toFixed(3));
    root.style.setProperty('--nx-component-scale', compScale.toFixed(2));
    root.style.setProperty('--nx-icon-scale', icScale.toFixed(2));
    root.style.setProperty('--nx-text-scale', txtScale.toFixed(2));
  }, [
    config.accentPreset,
    config.uiDensity,
    config.reducedMotion,
    config.glassTheme,
    config.glassBlurPx,
    config.glassOpacityPct,
    config.enableGlassBlur,
    config.panelSpacing,
    config.panelPadding,
    config.componentScale,
    config.iconScale,
    config.textScale,
  ]);

  // Persist user state
  useEffect(() => {
    writeStorage(STORAGE_KEYS.config, config);
  }, [config]);

  useEffect(() => {
    // Strip opaque sessionId handles before persisting public profile metadata to localStorage.
    const sanitized = microsoftProfiles.map(({ sessionId: _drop, ...pub }) => {
      void _drop;
      return pub;
    });
    writeStorage(STORAGE_KEYS.microsoftProfiles, sanitized);
  }, [microsoftProfiles]);

  useEffect(() => {
    writeStorage(STORAGE_KEYS.offlineProfiles, offlineProfiles);
  }, [offlineProfiles]);

  useEffect(() => {
    if (activeAccountRef) {
      writeStorage(STORAGE_KEYS.activeAccountRef, activeAccountRef);
    } else {
      try {
        window.localStorage.removeItem(STORAGE_KEYS.activeAccountRef);
      } catch {
        // Ignore storage error
      }
    }
    try {
      if (activeAccountRef?.mode === 'offline') {
        window.localStorage.setItem(STORAGE_KEYS.activeOffline, activeAccountRef.id);
      } else {
        window.localStorage.removeItem(STORAGE_KEYS.activeOffline);
      }
    } catch {
      // Ignore quota error
    }
  }, [activeAccountRef]);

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
      setActivity((prev) => [entry, ...prev.slice(0, 39)]);
    },
    []
  );

  // Brief splash on load if enabled
  useEffect(() => {
    if (!showSplash) return;
    const t = window.setTimeout(() => setShowSplash(false), 540);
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
        setActiveTab(config.startupTab || 'home');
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

  const inspectComponents = useCallback(async () => {
    setComponentLoading(true);
    setComponentError(null);
    try {
      const res = await fetch('/api/components/status');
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
  }, [applyComponentInspection]);

  const validateComponents = useCallback(async (): Promise<ComponentStatusResponse | null> => {
    setComponentLoading(true);
    setComponentError(null);
    try {
      const res = await fetch('/api/components/validate', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
      });
      if (!res.ok) {
        throw new Error(`HTTP ${res.status}`);
      }
      const payload = (await res.json()) as ComponentStatusResponse;
      applyComponentInspection(payload);
      pushActivity(
        'installer',
        `Validated ${payload.abi} manifest & disk state`,
        `${payload.mandatoryValid ?? 0}/${payload.mandatoryTotal ?? 0} mandatory verified on disk`,
        payload.allMandatoryInstalled ? 'success' : 'info'
      );
      return payload;
    } catch (err) {
      setComponentError(err instanceof Error ? err.message : String(err));
      return null;
    } finally {
      setComponentLoading(false);
    }
  }, [applyComponentInspection, pushActivity]);

  const handleCompleteSetup = useCallback(
    (mode: 'verified' | 'preview') => {
      const status = componentStatus;
      const nowIso = new Date().toISOString();
      const recordComponents: PersistedSetupRecord['components'] = {};
      if (status) {
        for (const c of status.components) {
          if (c.supportedOnAbi && c.installed) {
            recordComponents[c.id] = {
              version: c.version ?? '',
              abi: status.abi,
              sha256: c.sha256,
            };
          }
        }
      }
      const targetAbi = status?.abi ?? detectedAbi;
      const record: PersistedSetupRecord = {
        setupCompleted: true,
        manifestSchemaVersion: status?.manifestSchemaVersion ?? 2,
        manifestUpdatedAt: status?.manifestUpdatedAt ?? '',
        targetAbi,
        installDir: status?.installDir ?? `.nexora-runtime/${targetAbi}/`,
        completedAt: nowIso,
        lastVerifiedAt: nowIso,
        components: recordComponents,
      };
      setSetupRecord(record);
      writeStorage(STORAGE_KEYS.setupState, record);
      pushActivity(
        'installer',
        mode === 'verified' ? 'First-Time Setup completed' : 'First-Time Setup completed (Preview)',
        mode === 'verified'
          ? `Verified ${Object.keys(recordComponents).length} components for ${targetAbi}`
          : `Auto-hidden on future launches · ${Object.keys(recordComponents).length} installed on disk`,
        mode === 'verified' ? 'success' : 'info'
      );
      setActiveTab('home');
    },
    [componentStatus, detectedAbi, pushActivity]
  );

  const handleResetSetup = useCallback(() => {
    try {
      window.localStorage.removeItem(STORAGE_KEYS.setupState);
    } catch {
      // Ignore storage removal errors
    }
    setSetupRecord(null);
    setActiveTab('home');
    pushActivity(
      'installer',
      'Reset First-Time Setup',
      'Onboarding wizard re-enabled for next launch',
      'warning'
    );
  }, [pushActivity]);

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
    fetch('/api/system/info')
      .then((r) => (r.ok ? r.json() : null))
      .then((data: SystemDeviceInfo | null) => {
        if (data && (data.apkBuildAbi === 'arm64-v8a' || data.apkBuildAbi === 'armeabi-v7a')) {
          setSystemInfo(data);
        }
      })
      .catch(() => setSystemInfo(null));
    inspectComponents();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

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

  const navigateTo = useCallback(
    (tab: NavTabId, preset?: 'fabric' | 'forge' | 'quilt' | 'neoforge') => {
      if (preset) setLoaderPreset(preset);
      setActiveTab(tab);
      setMobileMenuOpen(false);
      setNotifOpen(false);
    },
    []
  );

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

  const isMsProfileValid = useCallback((p: MicrosoftAccountProfile): boolean => {
    if (p.authState !== 'authenticated' || !p.sessionId || !p.ownsGame) return false;
    if (p.expiresAt && new Date(p.expiresAt).getTime() <= Date.now()) return false;
    return true;
  }, []);

  const handleOpenLaunch = useCallback(() => {
    if (!activeAccountRef) {
      setLaunchNotice('Select or add a Minecraft account before launching.');
      setActiveTab('accounts');
      return;
    }
    if (activeAccountRef.mode === 'microsoft') {
      const ms = microsoftProfiles.find((p) => p.id === activeAccountRef.id);
      if (!ms) {
        setActiveAccountRef(null);
        setLaunchNotice('Selected Microsoft account was not found. Please select or add an account.');
        setActiveTab('accounts');
        return;
      }
      if (!isMsProfileValid(ms)) {
        const expiredByTime = Boolean(ms.expiresAt && new Date(ms.expiresAt).getTime() <= Date.now());
        setMicrosoftProfiles((prev) =>
          prev.map((p) =>
            p.id === ms.id ? { ...p, authState: expiredByTime ? 'expired' : 'reauth_required' } : p
          )
        );
        setLaunchNotice(
          `Microsoft session for ${ms.username} ${expiredByTime ? 'has expired' : 'requires re-authentication'}. Re-authenticate to continue launching.`
        );
        setActiveTab('accounts');
        return;
      }
    } else {
      const off = offlineProfiles.find((p) => p.id === activeAccountRef.id);
      if (!off) {
        setActiveAccountRef(null);
        setLaunchNotice('Selected offline profile was not found. Please select or add an account.');
        setActiveTab('accounts');
        return;
      }
    }

    setLaunchNotice(null);
    const version = selectedVersionId || config.versionId || manifest?.latest.release || '1.21.4';
    const stamp = new Date().toISOString();
    setConfig((prev) => ({
      ...prev,
      lastPlayedVersionId: version,
      lastPlayedAt: stamp,
    }));
    setSavedProfiles((prev) =>
      prev.map((p) => (p.versionId === version ? { ...p, lastPlayedAt: stamp } : p))
    );
    setLaunchModalOpen(true);
  }, [
    activeAccountRef,
    microsoftProfiles,
    offlineProfiles,
    isMsProfileValid,
    selectedVersionId,
    config.versionId,
    manifest,
  ]);

  const handleQueueDownload = useCallback(
    (item: DownloadQueueItem) => {
      const key = item.dedupeKey || `${item.kind}:${item.url || item.title}`;
      setDownloads((prev) => {
        const duplicateActive = prev.some(
          (d) =>
            (d.status === 'queued' || d.status === 'paused') &&
            (d.dedupeKey || `${d.kind}:${d.url || d.title}`) === key
        );
        if (duplicateActive) {
          pushActivity('installer', `Skipped duplicate download`, item.title, 'warning');
          return prev;
        }
        return [{ ...item, dedupeKey: key }, ...prev.slice(0, 59)];
      });
      pushActivity(
        item.kind === 'component' ? 'installer' : item.kind === 'loader' ? 'version' : item.kind === 'modpack' ? 'mod' : item.kind,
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
        if (prev.some((p) => p.id === profile.id)) return prev;
        return [profile, ...prev];
      });
      pushActivity('version', `Created instance ${profile.name}`, `${profile.loader} · Java ${profile.javaMajor}`, 'success');
    },
    [pushActivity]
  );

  const handleUpdateVersionProfile = useCallback(
    (id: string, patch: Partial<SavedVersionProfile>) => {
      setSavedProfiles((prev) => prev.map((p) => (p.id === id ? { ...p, ...patch } : p)));
      pushActivity('version', 'Updated instance configuration', id, 'info');
    },
    [pushActivity]
  );

  const handleDuplicateVersionProfile = useCallback(
    (id: string) => {
      setSavedProfiles((prev) => {
        const source = prev.find((p) => p.id === id);
        if (!source) return prev;
        const copyId = `inst_${source.versionId}_${Date.now().toString(36)}`;
        const copy: SavedVersionProfile = {
          ...source,
          id: copyId,
          name: `${source.name} (Copy)`,
          playtimeMinutes: 0,
          instanceDir: `.minecraft/instances/${source.versionId}-copy-${copyId.slice(-4)}`,
          createdAt: new Date().toISOString().slice(0, 10),
          lastPlayedAt: undefined,
        };
        return [copy, ...prev];
      });
      pushActivity('version', 'Duplicated instance', id, 'success');
    },
    [pushActivity]
  );

  const handleImportVersionProfiles = useCallback(
    (profiles: SavedVersionProfile[]): number => {
      let added = 0;
      setSavedProfiles((prev) => {
        const next = [...prev];
        for (const p of profiles) {
          if (next.some((x) => x.id === p.id)) continue;
          next.unshift(p);
          added += 1;
        }
        return next;
      });
      if (added > 0) {
        pushActivity('version', `Imported ${added} instance(s)`, 'Isolated directories assigned', 'success');
      }
      return added;
    },
    [pushActivity]
  );

  const handleDeleteVersionProfile = useCallback(
    (id: string) => {
      setSavedProfiles((prev) => prev.filter((p) => p.id !== id));
      pushActivity('version', 'Removed instance', id, 'info');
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

  const handleMicrosoftAuthenticated = useCallback(
    (profile: MicrosoftAccountProfile) => {
      setMicrosoftProfiles((prev) => {
        const exists = prev.some((p) => p.id === profile.id);
        if (exists) {
          return prev.map((p) => (p.id === profile.id ? { ...p, ...profile, authState: 'authenticated' } : p));
        }
        return [profile, ...prev];
      });
      setActiveAccountRef({ mode: 'microsoft', id: profile.id });
      setLaunchNotice(null);
      pushActivity('account', `Signed in ${profile.username}`, 'Official Microsoft session verified', 'success');
    },
    [pushActivity]
  );

  const handleRefreshMicrosoftSession = useCallback(
    async (id: string): Promise<string | null> => {
      const target = microsoftProfiles.find((p) => p.id === id);
      if (!target?.sessionId) return 'Session expired. Please re-authenticate with Microsoft.';
      try {
        const res = await fetch('/api/auth/microsoft/refresh', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ sessionId: target.sessionId }),
        });
        const body = (await res.json().catch(() => ({}))) as {
          status?: string;
          error?: string;
          profile?: {
            sessionId: string;
            uuid: string;
            username: string;
            skinUrl?: string | null;
            ownsGame: boolean;
            expiresAt?: string;
          };
        };
        if (!res.ok || body.status !== 'authenticated' || !body.profile) {
          setMicrosoftProfiles((prev) =>
            prev.map((p) => (p.id === id ? { ...p, sessionId: undefined, authState: 'reauth_required' } : p))
          );
          return body.error || 'Session expired. Please re-authenticate with Microsoft.';
        }
        setMicrosoftProfiles((prev) =>
          prev.map((p) =>
            p.id === id
              ? {
                  ...p,
                  username: body.profile!.username,
                  skinUrl: body.profile!.skinUrl ?? p.skinUrl,
                  ownsGame: Boolean(body.profile!.ownsGame),
                  expiresAt: body.profile!.expiresAt,
                  sessionId: body.profile!.sessionId,
                  authState: 'authenticated',
                }
              : p
          )
        );
        setLaunchNotice(null);
        pushActivity('account', `Refreshed ${body.profile.username}`, 'Microsoft session extended', 'success');
        return null;
      } catch {
        return 'Network error refreshing Microsoft session.';
      }
    },
    [microsoftProfiles, pushActivity]
  );

  const handleLogoutMicrosoft = useCallback(
    (id: string) => {
      const target = microsoftProfiles.find((p) => p.id === id);
      if (target?.sessionId) {
        fetch('/api/auth/microsoft/logout', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ sessionId: target.sessionId }),
        }).catch(() => undefined);
      }
      setMicrosoftProfiles((prev) =>
        prev.map((p) => (p.id === id ? { ...p, sessionId: undefined, authState: 'reauth_required' } : p))
      );
      if (target) {
        pushActivity('account', `Logged out ${target.username}`, 'Server session cleared', 'info');
      }
    },
    [microsoftProfiles, pushActivity]
  );

  const handleDeleteMicrosoft = useCallback(
    (id: string) => {
      const target = microsoftProfiles.find((p) => p.id === id);
      if (target?.sessionId) {
        fetch('/api/auth/microsoft/logout', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ sessionId: target.sessionId }),
        }).catch(() => undefined);
      }
      setMicrosoftProfiles((prev) => prev.filter((p) => p.id !== id));
      setActiveAccountRef((prev) =>
        prev?.mode === 'microsoft' && prev.id === id ? null : prev
      );
      if (target) {
        pushActivity('account', `Removed ${target.username}`, 'Microsoft account removed from device', 'info');
      }
    },
    [microsoftProfiles, pushActivity]
  );

  const handleSelectAccount = useCallback(
    (ref: ActiveAccountRef | null) => {
      setActiveAccountRef(ref);
      setLaunchNotice(null);
      if (!ref) return;
      if (ref.mode === 'microsoft') {
        const found = microsoftProfiles.find((p) => p.id === ref.id);
        if (found) pushActivity('account', `Switched to ${found.username}`, 'Microsoft account selected', 'info');
      } else {
        const found = offlineProfiles.find((p) => p.id === ref.id);
        if (found) pushActivity('account', `Switched to ${found.username}`, 'Offline profile selected', 'info');
      }
    },
    [microsoftProfiles, offlineProfiles, pushActivity]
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
    setActiveAccountRef({ mode: 'offline', id: profile.id });
    setLaunchNotice(null);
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

  const handleUpdateOfflineProfile = (id: string, patch: Partial<OfflineProfile>) => {
    setOfflineProfiles((prev) =>
      prev.map((p) => {
        if (patch.isDefault) {
          return p.id === id ? { ...p, ...patch, isDefault: true } : { ...p, isDefault: false };
        }
        return p.id === id ? { ...p, ...patch } : p;
      })
    );
    pushActivity('account', 'Updated profile customization', 'Saved locally on device', 'info');
  };

  const handleImportOfflineProfiles = (imported: OfflineProfile[]): number => {
    let addedCount = 0;
    setOfflineProfiles((prev) => {
      const next = [...prev];
      for (const item of imported) {
        if (!item?.username || validateMinecraftUsername(item.username)) continue;
        if (next.some((p) => p.username.toLowerCase() === item.username.toLowerCase())) continue;
        next.push({
          id: `off_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 6)}`,
          username: item.username.trim(),
          uuid: generateOfflineUuid(item.username.trim()),
          mode: 'offline',
          createdAt: item.createdAt || new Date().toISOString(),
          capePreset: item.capePreset,
          nameColor: item.nameColor,
          skinDataUrl: item.skinDataUrl,
        });
        addedCount += 1;
      }
      return next;
    });
    if (addedCount > 0) {
      pushActivity('account', `Imported ${addedCount} offline profile(s)`, 'No tokens or passwords imported', 'success');
    }
    return addedCount;
  };

  const handleDeleteOffline = (id: string) => {
    const target = offlineProfiles.find((p) => p.id === id);
    setOfflineProfiles((prev) => prev.filter((p) => p.id !== id));
    setActiveAccountRef((prev) =>
      prev?.mode === 'offline' && prev.id === id ? null : prev
    );
    if (target) {
      pushActivity('account', `Removed profile ${target.username}`, 'Offline profile deleted', 'info');
    }
  };

  const handleResetAllSettings = () => {
    setConfig(DEFAULT_CONFIG);
    pushActivity('settings', 'Reset settings to default', 'All categories restored', 'info');
  };

  const handleResetLayout = () => {
    setConfig((prev) => ({
      ...prev,
      ...DEFAULT_LAYOUT_CONFIG,
    }));
    pushActivity('settings', 'Reset to Default Layout', 'NEXORA Zalith-inspired layout restored', 'info');
  };

  const handleClearCache = () => {
    setDownloads([]);
    setActivity([]);
    pushActivity('settings', 'Cleared local queue & activity cache', 'Profiles preserved', 'info');
  };

  const activeMsProfile =
    activeAccountRef?.mode === 'microsoft'
      ? microsoftProfiles.find((p) => p.id === activeAccountRef.id) ?? null
      : null;
  const activeOfflineProfile =
    activeAccountRef?.mode === 'offline'
      ? offlineProfiles.find((p) => p.id === activeAccountRef.id) ?? null
      : null;
  const activeDisplayName = activeMsProfile?.username ?? activeOfflineProfile?.username ?? null;
  const activeAvatarSrc =
    activeMsProfile?.skinUrl ||
    activeOfflineProfile?.skinDataUrl ||
    '/src/assets/images/nexora_player_avatar_1798570325425.jpg';
  const activeAccountSubtitle = activeMsProfile
    ? isMsProfileValid(activeMsProfile)
      ? 'Microsoft · Verified'
      : 'Microsoft · Re-auth'
    : activeOfflineProfile
      ? 'Offline Mode · Local'
      : 'Select account';
  const activeAccountLabel = activeMsProfile
    ? `${activeMsProfile.username} (Microsoft)`
    : activeOfflineProfile
      ? `${activeOfflineProfile.username} (Offline)`
      : null;
  const hasAnyAccount = microsoftProfiles.length > 0 || offlineProfiles.length > 0;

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

  const isSetupCompleted = Boolean(setupRecord?.setupCompleted);

  // Full-screen onboarding gate:
  // Splash -> Welcome / Add Account (only if 0 accounts) -> First-Time Setup -> Home
  if (!hasAnyAccount || !isSetupCompleted) {
    return (
      <div className="relative min-h-screen bg-[var(--nx-canvas)] text-[var(--nx-text)]">
        {showSplash ? (
          <div
            className="fixed inset-0 z-[100] flex flex-col items-center justify-center bg-[#080914]"
            aria-label="Loading NEXORA Launcher"
          >
            <img
              src="/src/assets/images/nexora_logo_full.png"
              alt="NEXORA Launcher"
              referrerPolicy="no-referrer"
              className="h-auto w-60 max-w-[70vw] object-contain sm:w-72"
            />
            <div className="mt-6 h-1 w-44 overflow-hidden rounded-full bg-white/10">
              <div className="h-full w-3/4 rounded-full bg-gradient-to-r from-[#8B35FF] to-[#B66BFF] transition-all duration-500" />
            </div>
            <p className="mt-3 font-mono text-[11px] text-slate-300">Initializing NEXORA Launcher...</p>
          </div>
        ) : !hasAnyAccount ? (
          <WelcomeAccountScreen
            onMicrosoftAuthenticated={handleMicrosoftAuthenticated}
            onCreateOffline={handleCreateOffline}
          />
        ) : (
          <FirstTimeSetupWizard
            abi={detectedAbi}
            systemInfo={systemInfo}
            gameDirectory={config.gameDirectory}
            componentStatus={componentStatus}
            loading={componentLoading}
            error={componentError}
            manifestLoaded={Boolean(manifest)}
            manifestVersion={manifest?.latest.release}
            onValidate={validateComponents}
            onRefreshManifest={loadManifest}
            onQueueDownload={handleQueueDownload}
            onExportZip={exportAndroidZip}
            onComplete={handleCompleteSetup}
          />
        )}
      </div>
    );
  }

  const landscapeMode = config.landscapeLayout ?? 'auto';
  const navSide = config.navPosition ?? 'left';
  const useTopNav = landscapeMode === 'top';
  const isRailCollapsed =
    landscapeMode === 'rail' ? true : landscapeMode === 'sidebar' ? false : config.sidebarCollapsed;

  return (
    <div
      className={`nx-layout-root relative flex min-h-screen bg-[var(--nx-canvas)] text-[var(--nx-text)] ${
        !useTopNav && navSide === 'right' ? 'md:flex-row-reverse' : ''
      }`}
    >
      {/* Luminous Aurora Mesh Backdrop for Real Frosted Glass Depth */}
      <div className="nx-aurora-bg" aria-hidden="true" />

      {/* Lightweight Splash Screen */}
      {showSplash && (
        <div
          className="fixed inset-0 z-[100] flex flex-col items-center justify-center bg-[#080914]"
          aria-label="Loading NEXORA Launcher"
        >
          <img
            src="/src/assets/images/nexora_logo_full.png"
            alt="NEXORA Launcher"
            referrerPolicy="no-referrer"
            className="h-auto w-60 max-w-[70vw] object-contain sm:w-72"
          />
          <div className="mt-6 h-1 w-44 overflow-hidden rounded-full bg-white/10">
            <div className="h-full w-3/4 rounded-full bg-gradient-to-r from-[#8B35FF] to-[#B66BFF] transition-all duration-500" />
          </div>
          <p className="mt-3 font-mono text-[11px] text-slate-300">Initializing NEXORA Studio...</p>
        </div>
      )}

      {/* Floating Frosted Glass Sidebar (Desktop & Landscape Tablet) */}
      {!useTopNav && (
      <aside
        className={`nx-glass-sidebar sticky top-3 z-20 m-3 hidden h-[calc(100vh-1.5rem)] shrink-0 flex-col rounded-[26px] transition-[width] duration-200 md:flex ${
          isRailCollapsed ? 'w-[76px]' : 'w-[228px] lg:w-[244px]'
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
              className="h-9 w-9 shrink-0 object-contain drop-shadow-[0_0_12px_rgba(139,53,255,0.45)]"
            />
            {!isRailCollapsed && (
              <div className="min-w-0 leading-tight">
                <p className="font-display text-[17px] font-extrabold tracking-[0.06em] whitespace-nowrap text-white">
                  NEX<span className="text-[var(--nx-accent-bright)]">ORA</span>
                </p>
                <p className="text-[11px] font-medium text-slate-300/80">Launcher</p>
              </div>
            )}
          </button>

          {!isRailCollapsed && landscapeMode === 'auto' && (
            <button
              type="button"
              onClick={() => setConfig((prev) => ({ ...prev, sidebarCollapsed: true }))}
              title="Collapse sidebar"
              aria-label="Collapse sidebar"
              className="rounded-lg p-1.5 text-slate-300/70 transition-colors hover:bg-white/10 hover:text-white"
            >
              <ChevronLeft className="h-4 w-4" />
            </button>
          )}
        </div>

        {isRailCollapsed && landscapeMode === 'auto' && (
          <div className="flex justify-center pb-2">
            <button
              type="button"
              onClick={() => setConfig((prev) => ({ ...prev, sidebarCollapsed: false }))}
              title="Expand sidebar"
              aria-label="Expand sidebar"
              className="rounded-lg p-1.5 text-slate-300/70 transition-colors hover:bg-white/10 hover:text-white"
            >
              <PanelLeftOpen className="h-4 w-4" />
            </button>
          </div>
        )}

        {/* Vertical Frosted Glass Navigation */}
        <nav className="flex-1 space-y-1 overflow-y-auto px-3 py-1.5" aria-label="Main navigation">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = activeTab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => navigateTo(item.id)}
                title={isRailCollapsed ? item.label : undefined}
                className={`group flex min-h-[40px] w-full items-center gap-3 rounded-xl px-3 text-[13px] font-medium whitespace-nowrap transition-all focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-purple-300 ${
                  isRailCollapsed ? 'justify-center px-0' : ''
                } ${
                  active
                    ? 'nx-nav-active text-white font-semibold'
                    : 'border border-transparent text-slate-200/80 hover:border-white/10 hover:bg-white/[0.08] hover:text-white'
                }`}
              >
                <Icon
                  className={`nx-layout-icon h-[17px] w-[17px] shrink-0 transition-transform duration-150 ${
                    active ? 'text-white' : 'text-slate-300/75 group-hover:text-white'
                  }`}
                />
                {!isRailCollapsed && <span className="truncate">{item.label}</span>}
                {!isRailCollapsed && item.id === 'downloads' && activeDownloadsCount > 0 && (
                  <span className="ml-auto font-mono text-[11px] nx-tabular text-purple-100">
                    {activeDownloadsCount}
                  </span>
                )}
              </button>
            );
          })}
        </nav>

        {/* Bottom Player Account Glass Card (matching reference sidebar footer) */}
        <div className="p-3">
          <button
            type="button"
            onClick={() => navigateTo('accounts')}
            className={`group flex w-full items-center gap-2.5 rounded-2xl border border-white/15 bg-white/[0.07] text-left transition-colors hover:border-white/30 hover:bg-white/[0.12] ${
              isRailCollapsed ? 'justify-center p-2' : 'p-2.5'
            }`}
          >
            <img
              src={activeAvatarSrc}
              alt="Player account"
              referrerPolicy="no-referrer"
              className="h-9 w-9 shrink-0 rounded-full border border-white/30 object-cover"
            />
            {!isRailCollapsed && (
              <>
                <div className="min-w-0 flex-1">
                  <p
                    className="truncate text-xs font-bold text-white"
                    style={
                      activeOfflineProfile?.nameColor
                        ? { color: activeOfflineProfile.nameColor }
                        : undefined
                    }
                  >
                    {activeDisplayName ?? 'No Account'}
                  </p>
                  <p className="truncate text-[10px] text-slate-300/75">
                    {activeAccountSubtitle}
                  </p>
                </div>
                <ChevronRight className="h-3.5 w-3.5 shrink-0 text-slate-300/70 transition-transform group-hover:translate-x-0.5" />
              </>
            )}
          </button>
        </div>
      </aside>
      )}

      {/* Mobile / Portrait Drawer */}
      {mobileMenuOpen && (
        <div className="fixed inset-0 z-50 flex md:hidden">
          <div
            className="fixed inset-0 bg-black/65 backdrop-blur-sm"
            onClick={() => setMobileMenuOpen(false)}
            aria-hidden="true"
          />
          <aside className="nx-glass-sidebar relative z-10 m-2 flex w-[264px] max-w-[84vw] flex-col rounded-3xl">
            <div className="flex h-16 items-center justify-between border-b border-white/10 px-4">
              <div className="flex items-center gap-2.5">
                <img
                  src="/src/assets/images/nexora_logo_symbol.png"
                  alt="NEXORA"
                  referrerPolicy="no-referrer"
                  className="h-8 w-8 object-contain"
                />
                <span className="font-display text-base font-extrabold tracking-[0.05em] text-white">
                  NEX<span className="text-[var(--nx-accent-bright)]">ORA</span>
                </span>
              </div>
              <button
                type="button"
                onClick={() => setMobileMenuOpen(false)}
                aria-label="Close navigation"
                className="flex h-9 w-9 items-center justify-center rounded-lg text-slate-300 hover:bg-white/10 hover:text-white"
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
                      active ? 'nx-nav-active text-white' : 'text-slate-200 hover:bg-white/[0.08]'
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
      <div className="relative z-10 flex min-w-0 flex-1 flex-col">
        {/* Floating Translucent Top Header */}
        <header className="sticky top-0 z-30 flex min-h-[70px] items-center justify-between gap-3 px-4 py-3 sm:px-6 lg:px-7">
          {/* Left: Mobile Menu + Greeting / Context Title */}
          <div className="flex min-w-0 items-center gap-3">
            <button
              type="button"
              onClick={() => setMobileMenuOpen(true)}
              aria-label="Open navigation"
              className="nx-glass flex h-10 w-10 shrink-0 items-center justify-center rounded-xl text-white md:hidden"
            >
              <Menu className="h-5 w-5" />
            </button>

            <div className="min-w-0">
              {activeTab === 'home' ? (
                <>
                  <h1 className="truncate font-display text-lg font-extrabold tracking-tight text-white sm:text-2xl">
                    Welcome back,{' '}
                    <span
                      style={
                        activeOfflineProfile?.nameColor
                          ? { color: activeOfflineProfile.nameColor }
                          : undefined
                      }
                    >
                      {activeDisplayName ?? 'Player'}
                    </span>
                  </h1>
                  <p className="truncate text-xs text-slate-200/80">
                    Minecraft {effectiveVersion} · Java {config.javaMajor} · {config.renderer}
                  </p>
                </>
              ) : (
                <>
                  <p className="truncate font-display text-lg font-extrabold tracking-tight text-white sm:text-xl">
                    {currentNavLabel}
                  </p>
                  <p className="truncate text-xs text-slate-200/75">
                    NEXORA · Minecraft {effectiveVersion} · Java {config.javaMajor}
                  </p>
                </>
              )}
            </div>
          </div>

          {/* Right: Frosted Search Bar + Online Clock + Activity + Files + Settings */}
          <div className="flex shrink-0 items-center gap-2 sm:gap-2.5">
            <button
              type="button"
              onClick={() => setSearchOpen(true)}
              aria-label="Quick search"
              title="Quick search (Ctrl+K)"
              className="nx-panel flex h-10 items-center gap-2.5 rounded-2xl px-3 text-xs text-slate-200/85 transition-colors hover:border-white/30 hover:text-white sm:min-w-[200px] lg:min-w-[240px]"
            >
              <Search className="h-4 w-4 shrink-0 text-white/80" />
              <span className="hidden truncate sm:inline">Search versions, mods, files...</span>
              <kbd className="ml-auto hidden rounded-md border border-white/15 bg-white/10 px-1.5 py-0.5 font-mono text-[10px] text-slate-200 lg:inline">
                Ctrl K
              </kbd>
            </button>

            {config.showTopClock !== false && (
              <span
                className="hidden items-center gap-1.5 rounded-2xl border border-white/15 bg-white/[0.06] px-3 py-2 text-xs text-slate-200 backdrop-blur-md xl:inline-flex"
                title={online ? 'Network connected' : 'Offline mode'}
              >
                {online ? (
                  <Wifi className="h-3.5 w-3.5 text-emerald-300" />
                ) : (
                  <WifiOff className="h-3.5 w-3.5 text-rose-300" />
                )}
                <span className="font-mono nx-tabular">{clockText}</span>
              </span>
            )}

            <button
              type="button"
              onClick={() => navigateTo('files')}
              aria-label="Open file manager"
              title="File Manager"
              className="nx-panel hidden h-10 w-10 shrink-0 items-center justify-center rounded-2xl text-slate-100 transition-colors hover:border-white/30 sm:flex"
            >
              <FolderOpen className="h-4 w-4" />
            </button>

            <div className="relative" ref={notifRef}>
              <button
                type="button"
                onClick={() => setNotifOpen((v) => !v)}
                aria-label="Recent activity"
                title="Launcher activity"
                className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl border transition-colors ${
                  notifOpen
                    ? 'nx-nav-active text-white'
                    : 'nx-panel text-slate-100 hover:border-white/30'
                }`}
              >
                <Bell className="h-4 w-4" />
              </button>

              {notifOpen && (
                <div className="nx-glass absolute right-0 top-12 z-40 w-[320px] max-w-[90vw] overflow-hidden rounded-2xl">
                  <div className="flex items-center justify-between border-b border-white/12 px-4 py-3">
                    <p className="font-display text-xs font-bold text-white">Launcher Activity</p>
                    <button
                      type="button"
                      onClick={() => setActivity([])}
                      disabled={activity.length === 0}
                      className="text-[11px] text-slate-300 hover:text-purple-200 disabled:opacity-40"
                    >
                      Clear
                    </button>
                  </div>
                  <div className="max-h-72 divide-y divide-white/[0.08] overflow-y-auto">
                    {activity.length === 0 ? (
                      <p className="px-4 py-6 text-center text-xs text-slate-300">
                        No session events recorded yet.
                      </p>
                    ) : (
                      activity.slice(0, 8).map((ev) => (
                        <div key={ev.id} className="px-4 py-2.5">
                          <div className="flex items-center justify-between gap-2">
                            <p className="truncate text-xs font-semibold text-white">{ev.title}</p>
                            <span className="shrink-0 font-mono text-[10px] nx-tabular text-slate-300">
                              {ev.timestamp}
                            </span>
                          </div>
                          <p className="mt-0.5 truncate text-[11px] text-slate-300/80">{ev.detail}</p>
                        </div>
                      ))
                    )}
                  </div>
                  <button
                    type="button"
                    onClick={() => navigateTo('downloads')}
                    className="block w-full border-t border-white/12 bg-white/[0.06] px-4 py-2.5 text-center text-xs font-semibold text-purple-200 hover:bg-purple-500/20"
                  >
                    Open Task Manager ({activeDownloadsCount})
                  </button>
                </div>
              )}
            </div>

            <button
              type="button"
              onClick={() => navigateTo('settings')}
              aria-label="Open settings"
              title="Settings"
              className="nx-panel flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl text-slate-100 transition-colors hover:border-white/30"
            >
              <Settings className="h-4 w-4" />
            </button>
          </div>
        </header>

        {/* Optional Top Navigation Strip (when user chooses Landscape Layout: Top Bar) */}
        {useTopNav && (
          <nav
            aria-label="Top navigation"
            className="nx-glass-sidebar mx-4 mb-3 hidden items-center gap-1 overflow-x-auto rounded-2xl p-1.5 md:flex lg:mx-7"
          >
            {NAV_ITEMS.map((item) => {
              const Icon = item.icon;
              const active = activeTab === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => navigateTo(item.id)}
                  className={`flex min-h-[38px] shrink-0 items-center gap-2 whitespace-nowrap rounded-xl px-3 text-xs font-semibold transition-all ${
                    active ? 'nx-nav-active text-white' : 'text-slate-200/80 hover:bg-white/[0.08] hover:text-white'
                  }`}
                >
                  <Icon className="nx-layout-icon h-4 w-4 shrink-0" />
                  <span>{item.label}</span>
                </button>
              );
            })}
          </nav>
        )}

        {/* Scrollable Content Area */}
        <main className="mx-auto w-full max-w-[1440px] flex-1 px-4 pb-6 pt-1 sm:px-6 lg:px-7">
          {activeTab === 'home' && (
            <DashboardView
              manifest={manifest}
              manifestLoading={manifestLoading}
              manifestError={manifestError}
              selectedVersionId={effectiveVersion}
              onSelectVersion={handleSelectVersion}
              config={config}
              detectedAbi={detectedAbi}
              onUpdateConfig={setConfig}
              activeOfflineProfile={activeOfflineProfile}
              activeAccountLabel={activeAccountLabel}
              componentStatus={componentStatus}
              componentLoading={componentLoading}
              projectFiles={projectFiles}
              activity={activity}
              downloads={downloads}
              savedProfiles={savedProfiles}
              installedContentCount={installedContent.length}
              onNavigate={navigateTo}
              onPlayClick={handleOpenLaunch}
              onExportZip={exportAndroidZip}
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
              onUpdateProfile={handleUpdateVersionProfile}
              onDuplicateProfile={handleDuplicateVersionProfile}
              onImportProfiles={handleImportVersionProfiles}
              onDeleteProfile={handleDeleteVersionProfile}
              onSelectVersion={handleSelectVersion}
              onRefresh={loadManifest}
              onQueueDownload={handleQueueDownload}
              onLaunchSelected={handleOpenLaunch}
              onOpenSettings={() => navigateTo('settings')}
            />
          )}
          {activeTab === 'accounts' && (
            <AccountsView
              microsoftProfiles={microsoftProfiles}
              offlineProfiles={offlineProfiles}
              activeAccountRef={activeAccountRef}
              launchNotice={launchNotice}
              onDismissLaunchNotice={() => setLaunchNotice(null)}
              onSelectAccount={handleSelectAccount}
              onMicrosoftAuthenticated={handleMicrosoftAuthenticated}
              onRefreshMicrosoftSession={handleRefreshMicrosoftSession}
              onLogoutMicrosoft={handleLogoutMicrosoft}
              onDeleteMicrosoft={handleDeleteMicrosoft}
              onCreateOffline={handleCreateOffline}
              onRenameOffline={handleRenameOffline}
              onUpdateOffline={handleUpdateOfflineProfile}
              onImportOffline={handleImportOfflineProfiles}
              onDeleteOffline={handleDeleteOffline}
              onNavigateSettings={() => navigateTo('settings')}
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
          {activeTab === 'modpacks' && (
            <ModsView
              defaultMcVersion={effectiveVersion}
              initialType="modpack"
              initialLoader="all"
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
          {activeTab === 'controls' && (
            <ControlsHubView
              config={config}
              onConfigChange={setConfig}
              onNotify={(title, detail) => pushActivity('settings', title, detail, 'info')}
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
            <SettingsHubView
              config={config}
              detectedAbi={detectedAbi}
              systemInfo={systemInfo}
              manifest={manifest}
              manifestLoading={manifestLoading}
              componentStatus={componentStatus}
              componentLoading={componentLoading}
              componentError={componentError}
              setupCompleted={isSetupCompleted}
              savedProfiles={savedProfiles}
              activity={activity}
              onConfigChange={setConfig}
              onRefreshManifest={loadManifest}
              onRefreshComponents={inspectComponents}
              onValidateComponents={validateComponents}
              onExportZip={exportAndroidZip}
              onQueueDownload={handleQueueDownload}
              onResetSetup={handleResetSetup}
              onResetLayout={handleResetLayout}
              onClearCache={handleClearCache}
              onClearActivity={() => setActivity([])}
              onResetAll={handleResetAllSettings}
            />
          )}
          {activeTab === 'files' && (
            <SourceBrowserView
              files={projectFiles}
              onExportZip={exportAndroidZip}
              onActivity={(title, detail) => pushActivity('file', title, detail, 'info')}
            />
          )}
        </main>

        {/* Compact Bottom Navigation (Portrait Phone < md) */}
        <nav
          aria-label="Mobile quick navigation"
          className="nx-glass-sidebar sticky bottom-0 z-30 flex items-center justify-around border-t border-white/12 px-1 py-1.5 md:hidden"
        >
          {NAV_ITEMS.filter((i) => i.mobilePrimary).map((item) => {
            const Icon = item.icon;
            const active = activeTab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => navigateTo(item.id)}
                className={`flex min-h-[44px] flex-1 flex-col items-center justify-center gap-0.5 rounded-xl px-1 text-[10px] font-semibold transition-colors ${
                  active ? 'nx-nav-active text-white' : 'text-slate-300/80 hover:text-white'
                }`}
              >
                <Icon className="h-4 w-4" />
                <span className="truncate">{item.label}</span>
              </button>
            );
          })}
        </nav>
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
                ok={config.javaMajor >= requiredJava || (detectedAbi === 'armeabi-v7a' && requiredJava <= 17)}
                label="Java Runtime Compatibility"
                value={`Java ${config.javaMajor} (rec. Java ${requiredJava})`}
              />
              <PreflightRow
                ready={launchStage >= 3}
                ok={
                  !(detectedAbi === 'armeabi-v7a' && (config.renderer === 'ZINK' || config.renderer === 'MOBILEGLUES'))
                }
                label="RAM & Renderer Profile"
                value={`${config.allocatedRamMb} MB · ${config.renderer}${
                  detectedAbi === 'armeabi-v7a' && (config.renderer === 'ZINK' || config.renderer === 'MOBILEGLUES')
                    ? ' (ARM64 only)'
                    : ' (native .so verified on Android)'
                }`}
              />
              <PreflightRow
                ready={launchStage >= 4}
                ok={Boolean(activeMsProfile ? isMsProfileValid(activeMsProfile) : activeOfflineProfile)}
                label="Active Account Profile"
                value={
                  activeMsProfile
                    ? `${activeMsProfile.username} (Microsoft${isMsProfileValid(activeMsProfile) ? ' · Verified' : ' · Re-auth'})`
                    : activeOfflineProfile
                      ? `${activeOfflineProfile.username} (Offline)`
                      : 'No account selected'
                }
              />
              <PreflightRow
                ready={launchStage >= 5}
                ok={Boolean(componentStatus?.canInstall)}
                label="Native Runtime Archives (.so / JRE)"
                value={`${componentsAvailable}/${componentsTotal} present on disk`}
              />
            </div>

            {hasAnyAccount && (
              <div className="mt-4 flex items-center justify-between gap-3 rounded-xl bg-[#090c1a] px-3.5 py-2.5 text-xs">
                <span className="text-slate-300">Switch active account</span>
                <select
                  value={activeAccountRef ? `${activeAccountRef.mode}:${activeAccountRef.id}` : ''}
                  onChange={(e) => {
                    const raw = e.target.value;
                    if (!raw) {
                      handleSelectAccount(null);
                      return;
                    }
                    const [mode, ...rest] = raw.split(':');
                    const id = rest.join(':');
                    if (mode === 'microsoft' || mode === 'offline') {
                      handleSelectAccount({ mode, id });
                    }
                  }}
                  className="nx-input rounded-lg px-2.5 py-1 font-mono text-xs"
                >
                  <option value="">None</option>
                  {microsoftProfiles.map((p) => (
                    <option key={`ms:${p.id}`} value={`microsoft:${p.id}`}>
                      {p.username} (Microsoft)
                    </option>
                  ))}
                  {offlineProfiles.map((p) => (
                    <option key={`off:${p.id}`} value={`offline:${p.id}`}>
                      {p.username} (Offline)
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
                  navigateTo('controls');
                }}
                className="inline-flex min-h-[38px] items-center rounded-xl border border-white/15 bg-[#151a31] px-4 py-2 text-xs font-medium text-slate-200 hover:border-purple-400/50"
              >
                Controls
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
