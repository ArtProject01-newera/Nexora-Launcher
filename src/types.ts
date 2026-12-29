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
  x: number;
  y: number;
  width: number;
  height: number;
  opacity: number;
  toggleable?: boolean;
}

export interface LaunchConfigModel {
  versionId: string;
  allocatedRamMb: number;
  resolutionScale: number;
  renderer: 'GL4ES' | 'ANGLE' | 'ZINK' | 'VIRGL';
  javaMajor: 8 | 17 | 21;
  customJvmArgs: string;
  audioEnabled: boolean;
}

export type NavTabId =
  | 'installer'
  | 'home'
  | 'versions'
  | 'accounts'
  | 'mods'
  | 'resourcepacks'
  | 'shaders'
  | 'downloads'
  | 'settings'
  | 'files'
  | 'about';

export interface DownloadQueueItem {
  id: string;
  kind: 'version' | 'mod' | 'resourcepack' | 'shader' | 'loader';
  title: string;
  subtitle: string;
  url?: string;
  versionId?: string;
  addedAt: string;
  status: 'queued' | 'exported' | 'ready';
}

export interface OfflineProfile {
  id: string;
  username: string;
  uuid: string;
  mode: 'offline';
  createdAt: string;
}

export type ComponentInstallState = 'waiting' | 'installing' | 'installed' | 'failed';

export interface ComponentStatusItem {
  id: string;
  name: string;
  description: string;
  archiveName: string;
  mandatory: boolean;
  supportedOnAbi: boolean;
  available: boolean;
  sizeBytes: number;
  sha256: string | null;
  status: ComponentInstallState;
  detail: string;
}

export interface ComponentStatusResponse {
  abi: 'arm64-v8a' | 'armeabi-v7a';
  assetsDir: string;
  canInstall: boolean;
  missingMandatory: string[];
  components: ComponentStatusItem[];
}
