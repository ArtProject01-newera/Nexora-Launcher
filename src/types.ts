export interface MojangVersionEntry {
  id: string;
  type: 'release' | 'snapshot' | 'old_beta' | 'old_alpha' | string;
  url: string;
  time: string;
  releaseTime: string;
  sha1: string;
}

export interface MojangManifest {
  latest: {
    release: string;
    snapshot: string;
  };
  versions: MojangVersionEntry[];
}

export interface MojangVersionDetail {
  id: string;
  type: string;
  mainClass?: string;
  releaseTime?: string;
  javaVersion: {
    component?: string;
    majorVersion: number;
  };
  assetIndex: {
    id?: string;
    totalSize?: number;
    size?: number;
    url?: string;
    sha1?: string;
  } | null;
  client: {
    sha1?: string;
    size?: number;
    url?: string;
  } | null;
  loggingFile?: {
    id?: string;
    sha1?: string;
    size?: number;
    url?: string;
  } | null;
  libraryCount: number;
}

export interface LoaderVersionEntry {
  loader?: {
    version: string;
    stable?: boolean;
  };
}

export interface ForgePromotions {
  homepage?: string;
  promos?: Record<string, string>;
}

export interface ModrinthHit {
  project_id: string;
  slug: string;
  title: string;
  description: string;
  author: string;
  project_type: string;
  downloads: number;
  follows: number;
  license: string;
  icon_url?: string;
  categories?: string[];
  latest_version?: string;
  date_modified?: string;
}

export interface ModrinthVersionFile {
  url: string;
  filename: string;
  primary: boolean;
  size: number;
  hashes?: {
    sha1?: string;
    sha512?: string;
  };
}

export interface ModrinthVersion {
  id: string;
  name: string;
  version_number: string;
  game_versions: string[];
  loaders: string[];
  files: ModrinthVersionFile[];
}

export interface ProjectFileEntry {
  path: string;
  size: number;
  language: string;
  category: string;
}

export interface ControlButtonConfig {
  id: string;
  label: string;
  binding: string;
  type?: string;
  x: number;
  y: number;
  width: number;
  height: number;
  opacity: number;
  toggleable?: boolean;
}

export type AccentPreset = 'purple' | 'violet' | 'indigo';
export type UiDensity = 'comfortable' | 'compact';

export interface SystemDeviceInfo {
  detectedAbi: 'arm64-v8a' | 'armeabi-v7a';
  apkBuildAbi: 'arm64-v8a' | 'armeabi-v7a';
  detectedLabel: 'ARM64' | 'ARMv7';
  apkBuildLabel: 'ARM64' | 'ARMv7';
  architectureLabel: string;
  androidVersion: string;
  detectionSource: string;
  readOnly: true;
}

export interface LaunchConfigModel {
  // Core Launch & Runtime
  versionId: string;
  allocatedRamMb: number;
  minRamMb: number;
  resolutionScale: number;
  renderer: 'GL4ES' | 'ANGLE' | 'ZINK' | 'VIRGL';
  javaMajor: 8 | 17 | 21 | 25;
  autoSelectJava: boolean;
  javaHomeOverride: string;
  customJvmArgs: string;
  lowRamGuard: boolean;

  // General
  language: 'en' | 'id';
  startupTab: NavTabId;
  checkManifestOnBoot: boolean;
  confirmDestructive: boolean;

  // Video & Graphics
  fpsLimit: number;
  fullscreenImmersive: boolean;
  ignoreNotch: boolean;
  vsyncEnabled: boolean;

  // Gamepad
  gamepadDeadzone: number;
  gamepadSensitivity: number;
  gamepadProfile: 'xbox' | 'playstation' | 'generic';

  // Audio
  audioEnabled: boolean;
  audioDriver: 'opensl' | 'aaudio' | 'null';
  audioBufferSize: 512 | 1024 | 2048;
  masterVolume: number;

  // Storage & Files
  storageMode: 'scoped' | 'saf';
  autoCleanCache: boolean;
  isolateProfiles: boolean;

  // Advanced
  verboseLogging: boolean;
  crashDetails: boolean;
  legacyTlsFallback: boolean;
  forceMemoryGC: boolean;

  // Appearance
  accentPreset: AccentPreset;
  uiDensity: UiDensity;
  reducedMotion: boolean;
  showSplash: boolean;
  sidebarCollapsed: boolean;
}

export type NavTabId =
  | 'home'
  | 'installer'
  | 'versions'
  | 'accounts'
  | 'mods'
  | 'resourcepacks'
  | 'shaders'
  | 'downloads'
  | 'settings'
  | 'files'
  | 'about';

export type DownloadStatus =
  | 'queued'
  | 'paused'
  | 'ready'
  | 'exported'
  | 'cancelled'
  | 'failed';

export interface DownloadQueueItem {
  id: string;
  kind: 'version' | 'mod' | 'resourcepack' | 'shader' | 'loader' | 'component';
  title: string;
  subtitle: string;
  url?: string;
  versionId?: string;
  sizeBytes?: number;
  progress: number;
  addedAt: string;
  status: DownloadStatus;
}

export interface OfflineProfile {
  id: string;
  username: string;
  uuid: string;
  mode: 'offline';
  createdAt: string;
}

export interface SavedVersionProfile {
  id: string;
  versionId: string;
  name: string;
  loader: 'vanilla' | 'fabric' | 'quilt' | 'forge';
  loaderVersion?: string;
  javaMajor: number;
  ramMb?: number;
  createdAt: string;
}

export interface InstalledContentItem {
  id: string;
  type: 'mod' | 'resourcepack' | 'shader';
  title: string;
  filename: string;
  version: string;
  author: string;
  mcVersion: string;
  loader: string;
  sizeBytes: number;
  enabled: boolean;
  iconUrl?: string;
  source: 'modrinth' | 'local-zip';
  addedAt: string;
  downloadUrl?: string;
  description?: string;
  zipEntries?: string[];
}

export interface ActivityEvent {
  id: string;
  kind: 'version' | 'mod' | 'resourcepack' | 'shader' | 'account' | 'installer' | 'settings' | 'file';
  title: string;
  detail: string;
  timestamp: string;
  tone: 'success' | 'info' | 'warning';
}

export interface VirtualFileEntry {
  id: string;
  folder: string;
  name: string;
  kind: 'file' | 'folder';
  sizeBytes: number;
  modifiedAt: string;
  mime?: string;
  zipEntries?: string[];
  note?: string;
}

export type ComponentInstallState =
  | 'waiting'
  | 'ready_to_download'
  | 'installing'
  | 'installed'
  | 'repair_needed'
  | 'missing'
  | 'unsupported'
  | 'failed';

export type SetupState = 'needs_setup' | 'needs_repair' | 'completed_valid';

export interface PersistedSetupRecord {
  setupCompleted: boolean;
  manifestSchemaVersion: number;
  manifestUpdatedAt: string;
  targetAbi: 'arm64-v8a' | 'armeabi-v7a';
  installDir: string;
  completedAt: string;
  lastVerifiedAt: string;
  components: Record<
    string,
    {
      version: string;
      abi: string;
      sha256: string | null;
    }
  >;
}

export interface ComponentStatusItem {
  id: string;
  name: string;
  description: string;
  version?: string;
  archiveName: string;
  archiveFormat?: string;
  mandatory: boolean;
  supportedOnAbi: boolean;
  available: boolean;
  installed?: boolean;
  repairNeeded?: boolean;
  repairReason?: string | null;
  sizeBytes: number;
  localArchiveBytes?: number;
  sha256: string | null;
  allArtifactsVerified?: boolean;
  artifactCount?: number;
  downloadUrl?: string | null;
  sourceHost?: string | null;
  sourceNote?: string;
  requiredFiles?: string[];
  dependencies?: string[];
  status: ComponentInstallState;
  detail: string;
}

export interface ComponentStatusResponse {
  abi: 'arm64-v8a' | 'armeabi-v7a';
  architectureLabel?: string;
  manifestFile?: string;
  manifestSchemaVersion?: number;
  manifestUpdatedAt?: string;
  manifestNotes?: string;
  assetsDir: string;
  installDir?: string;
  setupState?: SetupState;
  allMandatoryInstalled?: boolean;
  canInstall: boolean;
  mandatoryTotal?: number;
  mandatoryValid?: number;
  validCount?: number;
  missingMandatory: string[];
  totalDownloadBytes?: number;
  verifiedAt?: string;
  components: ComponentStatusItem[];
}
