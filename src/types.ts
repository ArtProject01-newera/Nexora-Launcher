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

export interface ModrinthVersionDependency {
  version_id?: string | null;
  project_id?: string | null;
  file_name?: string | null;
  dependency_type: 'required' | 'optional' | 'incompatible' | 'embedded' | string;
}

export interface ModrinthVersion {
  id: string;
  name: string;
  version_number: string;
  game_versions: string[];
  loaders: string[];
  files: ModrinthVersionFile[];
  dependencies?: ModrinthVersionDependency[];
}

export interface ProjectFileEntry {
  path: string;
  size: number;
  language: string;
  category: string;
}

export type ControlActionMode = 'hold' | 'toggle';

export type ControlIconId =
  | 'none'
  | 'jump'
  | 'sneak'
  | 'sprint'
  | 'attack'
  | 'use'
  | 'place'
  | 'interact'
  | 'inventory'
  | 'drop'
  | 'chat'
  | 'menu'
  | 'hud'
  | 'screenshot'
  | 'debug'
  | 'camera'
  | 'fullscreen'
  | 'tab'
  | 'move'
  | 'dpad_up'
  | 'dpad_down'
  | 'dpad_left'
  | 'dpad_right'
  | 'hotbar'
  | 'mouse'
  | 'custom';

export type ControlPresetId = 'bedrock' | 'classic_java' | 'compact' | 'custom';

export type ControlProfileKind = 'survival' | 'pvp' | 'creative' | 'parkour' | 'custom';

export interface ControlButtonConfig {
  id: string;
  label: string;
  binding: string;
  type?: string;
  x: number;
  y: number;
  width: number;
  height: number;
  scale?: number;
  opacity: number;
  bgColor?: string;
  borderRadius?: number;
  icon?: ControlIconId;
  visible?: boolean;
  toggleable?: boolean;
  longPressEnabled?: boolean;
  longPressBinding?: string;
  controllerBinding?: string;
  rotation?: number;
}

export interface JoystickConfig {
  enabled: boolean;
  x: number;
  y: number;
  size: number;
  opacity: number;
  deadzone: number;
  sensitivity: number;
  floating: boolean;
  diagonalEnabled: boolean;
  autoSprintThreshold: number;
  sprintOnFullPush: boolean;
  sneakLocksWalk: boolean;
  showDirectionalArrows: boolean;
}

export interface ControlProfileData {
  id: string;
  name: string;
  kind: ControlProfileKind;
  presetId: ControlPresetId;
  joystick: JoystickConfig;
  buttons: ControlButtonConfig[];
  safeAreaPaddingPct: number;
  updatedAt: string;
}

export interface ControlsStoreState {
  schemaVersion: 3;
  activeProfileId: string;
  profiles: ControlProfileData[];
}

export type AccentPreset = 'purple' | 'violet' | 'indigo';
export type UiDensity = 'comfortable' | 'compact';
export type GlassTheme = 'aurora' | 'midnight' | 'nebula';
export type LayoutPreset = 'default' | 'compact' | 'expanded' | 'minimal';
export type LandscapeLayoutMode = 'auto' | 'sidebar' | 'rail' | 'top';
export type NavPosition = 'left' | 'right';
export type SpacingScale = 'tight' | 'normal' | 'relaxed';
export type PaddingScale = 'compact' | 'normal' | 'spacious';
export type HomeLayoutStyle = 'zalith' | 'classic' | 'compact';
export type RendererId = 'GL4ES' | 'ANGLE' | 'LTW' | 'MOBILEGLUES' | 'ZINK' | 'VIRGL';
export type LoaderId = 'vanilla' | 'fabric' | 'quilt' | 'forge' | 'neoforge';
export type CapePresetId = 'none' | 'nexora_prism' | 'violet_crest' | 'aurora_wing' | 'obsidian';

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
  lastPlayedVersionId?: string;
  lastPlayedAt?: string;
  allocatedRamMb: number;
  minRamMb: number;
  resolutionScale: number;
  renderer: RendererId;
  javaMajor: 8 | 17 | 21 | 25;
  autoSelectJava: boolean;
  javaHomeOverride: string;
  customJvmArgs: string;
  lowRamGuard: boolean;
  mobileGluesMultidraw: boolean;
  gl4esNoError: boolean;
  zinkLazyDescriptors: boolean;

  // General
  language: 'en' | 'id';
  startupTab: NavTabId;
  checkManifestOnBoot: boolean;
  confirmDestructive: boolean;
  notificationsEnabled: boolean;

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
  gameDirectory: string;
  autoCleanCache: boolean;
  isolateProfiles: boolean;

  // Advanced
  verboseLogging: boolean;
  crashDetails: boolean;
  legacyTlsFallback: boolean;
  forceMemoryGC: boolean;

  // Appearance (Premium Glassmorphism)
  accentPreset: AccentPreset;
  glassTheme: GlassTheme;
  glassBlurPx: number;
  glassOpacityPct: number;
  enableGlassBlur: boolean;
  uiDensity: UiDensity;
  reducedMotion: boolean;
  showSplash: boolean;
  sidebarCollapsed: boolean;

  // Layout Customization (Zalith-inspired defaults)
  layoutPreset: LayoutPreset;
  landscapeLayout: LandscapeLayoutMode;
  navPosition: NavPosition;
  panelSpacing: SpacingScale;
  panelPadding: PaddingScale;
  componentScale: number;
  iconScale: number;
  textScale: number;
  homeLayout: HomeLayoutStyle;
  showHomeHero: boolean;
  showHomeStatus: boolean;
  showHomeQuickAccess: boolean;
  showHomeActivity: boolean;
  showTopClock: boolean;
}

export type NavTabId =
  | 'home'
  | 'versions'
  | 'accounts'
  | 'mods'
  | 'modpacks'
  | 'resourcepacks'
  | 'shaders'
  | 'controls'
  | 'downloads'
  | 'files'
  | 'settings';

export type DownloadStatus =
  | 'queued'
  | 'paused'
  | 'ready'
  | 'exported'
  | 'cancelled'
  | 'failed';

export interface DownloadQueueItem {
  id: string;
  kind: 'version' | 'mod' | 'modpack' | 'resourcepack' | 'shader' | 'loader' | 'component';
  title: string;
  subtitle: string;
  url?: string;
  versionId?: string;
  sizeBytes?: number;
  downloadedBytes?: number;
  speedBps?: number;
  etaSeconds?: number;
  progress: number;
  addedAt: string;
  status: DownloadStatus;
  errorLog?: string;
  dedupeKey?: string;
}

export type AccountAuthState =
  | 'authenticated'
  | 'expired'
  | 'reauth_required'
  | 'offline';

export interface MicrosoftAccountProfile {
  id: string;
  username: string;
  uuid: string;
  mode: 'microsoft';
  skinUrl?: string | null;
  ownsGame: boolean;
  expiresAt?: string;
  authState: Exclude<AccountAuthState, 'offline'>;
  createdAt: string;
  isDefault?: boolean;
  /** Opaque server-memory session handle held in React state only (never written to localStorage). */
  sessionId?: string;
}

export interface MicrosoftAuthStatusResponse {
  configured: boolean;
  mode: string;
  storage: string;
  note: string;
}

export interface OfflineProfile {
  id: string;
  username: string;
  uuid: string;
  mode: 'offline';
  createdAt: string;
  capePreset?: CapePresetId;
  nameColor?: string;
  skinDataUrl?: string;
  isDefault?: boolean;
}

export interface SavedVersionProfile {
  id: string;
  versionId: string;
  name: string;
  loader: LoaderId;
  loaderVersion?: string;
  javaMajor: number;
  ramMb?: number;
  renderer?: RendererId;
  instanceDir?: string;
  playtimeMinutes?: number;
  notes?: string;
  createdAt: string;
  lastPlayedAt?: string;
  installedStatus?: 'planned' | 'imported' | 'verified';
}

export interface InstalledContentItem {
  id: string;
  type: 'mod' | 'modpack' | 'resourcepack' | 'shader';
  title: string;
  filename: string;
  version: string;
  author: string;
  mcVersion: string;
  loader: string;
  sizeBytes: number;
  enabled: boolean;
  iconUrl?: string;
  source: 'modrinth' | 'curseforge' | 'local-zip';
  addedAt: string;
  downloadUrl?: string;
  description?: string;
  zipEntries?: string[];
  dependencyCount?: number;
  instanceDir?: string;
}

export interface ActivityEvent {
  id: string;
  kind: 'version' | 'mod' | 'modpack' | 'resourcepack' | 'shader' | 'account' | 'installer' | 'settings' | 'file';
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
