import type { LaunchConfigModel, VirtualFileEntry } from '../types';

export const DEFAULT_CONFIG: LaunchConfigModel = {
  versionId: '1.21.4',
  allocatedRamMb: 2048,
  minRamMb: 512,
  resolutionScale: 0.85,
  renderer: 'GL4ES',
  javaMajor: 21,
  autoSelectJava: true,
  javaHomeOverride: '',
  customJvmArgs: '-XX:+UseG1GC -XX:+UnlockExperimentalVMOptions',
  lowRamGuard: true,

  language: 'en',
  startupTab: 'home',
  checkManifestOnBoot: true,
  confirmDestructive: true,
  targetAbi: 'arm64-v8a',

  fpsLimit: 60,
  fullscreenImmersive: true,
  ignoreNotch: true,
  vsyncEnabled: false,

  gamepadDeadzone: 0.15,
  gamepadSensitivity: 1.0,
  gamepadProfile: 'xbox',

  audioEnabled: true,
  audioDriver: 'opensl',
  audioBufferSize: 1024,
  masterVolume: 100,

  storageMode: 'scoped',
  autoCleanCache: false,
  isolateProfiles: true,

  verboseLogging: false,
  crashDetails: true,
  legacyTlsFallback: false,
  forceMemoryGC: true,

  accentPreset: 'purple',
  uiDensity: 'comfortable',
  reducedMotion: false,
  showSplash: true,
  sidebarCollapsed: false,
};

export const SCOPED_STORAGE_DIRS = [
  'versions',
  'libraries',
  'assets',
  'mods',
  'resourcepacks',
  'shaderpacks',
  'screenshots',
  'logs',
  'crash-reports',
  'nexora_controls',
] as const;

export const STORAGE_KEYS = {
  config: 'nexora_launch_config_v2',
  offlineProfiles: 'nexora_offline_profiles_v1',
  activeOffline: 'nexora_active_offline_id_v1',
  savedVersions: 'nexora_saved_versions_v1',
  installedContent: 'nexora_installed_content_v1',
  downloads: 'nexora_downloads_v2',
  activity: 'nexora_activity_v1',
  controls: 'nexora_controls_v2',
  workspaceFiles: 'nexora_workspace_files_v1',
  setupState: 'nexora_setup_state_v1',
} as const;

export function readStorage<T>(key: string, fallback: T): T {
  if (typeof window === 'undefined') return fallback;
  try {
    const raw = window.localStorage.getItem(key);
    if (!raw) return fallback;
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

export function writeStorage<T>(key: string, value: T): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(key, JSON.stringify(value));
  } catch {
    // Ignore storage quota errors
  }
}

export function formatBytes(bytes?: number): string {
  if (!bytes || bytes <= 0) return '0 B';
  if (bytes >= 1024 * 1024 * 1024) return `${(bytes / (1024 * 1024 * 1024)).toFixed(2)} GB`;
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  if (bytes >= 1024) return `${Math.max(1, Math.round(bytes / 1024))} KB`;
  return `${bytes} B`;
}

export function recommendedJavaForVersion(versionId: string): 8 | 17 | 21 {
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

export function nowTimeLabel(): string {
  return new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false });
}

export function downloadJsonFile(filename: string, data: unknown): void {
  const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

export const INITIAL_WORKSPACE_FILES: VirtualFileEntry[] = SCOPED_STORAGE_DIRS.map((dir) => ({
  id: `dir_${dir}`,
  folder: '/',
  name: dir,
  kind: 'folder',
  sizeBytes: 0,
  modifiedAt: new Date().toISOString().slice(0, 10),
  note: `Android scoped storage directory (.minecraft/${dir})`,
}));
