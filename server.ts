import express from 'express';
import crypto from 'node:crypto';
import fs from 'fs';
import path from 'path';
import JSZip from 'jszip';
import { fileURLToPath } from 'url';
import { createServer as createViteServer } from 'vite';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT_DIR = __dirname;
const ANDROID_DIR = path.join(ROOT_DIR, 'android-project');
const WORKFLOW_FILE = path.join(ROOT_DIR, '.github', 'workflows', 'android-release.yml');

const PORT = Number(process.env.PORT || 3000);
const isProd = process.env.NODE_ENV === 'production';

interface CacheEntry {
  expiresAt: number;
  data: unknown;
}

const cache = new Map<string, CacheEntry>();

async function fetchJsonCached(url: string, ttlMs = 10 * 60 * 1000): Promise<unknown> {
  const now = Date.now();
  const hit = cache.get(url);
  if (hit && hit.expiresAt > now) {
    return hit.data;
  }
  const response = await fetch(url, {
    headers: {
      'User-Agent': 'NEXORA-Launcher-Studio/0.1 (com.nexora.launcher)',
      Accept: 'application/json',
    },
    signal: AbortSignal.timeout(12000),
  });
  if (!response.ok) {
    throw new Error(`Upstream returned HTTP ${response.status} for ${url}`);
  }
  const data = await response.json();
  cache.set(url, { data, expiresAt: now + ttlMs });
  return data;
}

function collectFilesRecursively(dir: string, base: string, out: string[] = []): string[] {
  if (!fs.existsSync(dir)) return out;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      collectFilesRecursively(full, base, out);
    } else {
      out.push(path.relative(base, full).replace(/\\/g, '/'));
    }
  }
  return out;
}

function inferLanguage(relPath: string): string {
  if (relPath.endsWith('.kt') || relPath.endsWith('.kts')) return 'kotlin';
  if (relPath.endsWith('.toml')) return 'toml';
  if (relPath.endsWith('.java')) return 'java';
  if (relPath.endsWith('.xml')) return 'xml';
  if (relPath.endsWith('.gradle')) return 'gradle';
  if (relPath.endsWith('.yml') || relPath.endsWith('.yaml')) return 'yaml';
  if (relPath.endsWith('.md')) return 'markdown';
  if (relPath.endsWith('.c') || relPath.endsWith('.h')) return 'c';
  if (relPath.endsWith('.sh')) return 'bash';
  if (relPath.endsWith('.pro') || relPath.endsWith('.properties')) return 'properties';
  return 'text';
}

function inferCategory(relPath: string): string {
  if (relPath.includes('.github/workflows')) return 'CI / GitHub Actions';
  if (relPath.includes('/cpp/') || relPath.includes('/scripts/')) return 'Native & Scripts';
  if (relPath.endsWith('.kt')) return 'Kotlin / Compose';
  if (relPath.endsWith('.java')) return 'Java Source';
  if (relPath.includes('/res/')) return 'Android XML';
  if (
    relPath.endsWith('.gradle') ||
    relPath.endsWith('.kts') ||
    relPath.endsWith('.toml') ||
    relPath.endsWith('.properties') ||
    relPath.endsWith('.pro')
  ) {
    return 'Gradle & Build';
  }
  if (relPath.endsWith('AndroidManifest.xml')) return 'Manifest';
  return 'Audit & Docs';
}

function resolveProjectFile(requestedPath: string): { absPath: string; displayPath: string } | null {
  const normalized = requestedPath.replace(/\\/g, '/').replace(/^\/+/, '');
  if (normalized.includes('..')) return null;

  if (normalized === '.github/workflows/android-release.yml') {
    return fs.existsSync(WORKFLOW_FILE)
      ? { absPath: WORKFLOW_FILE, displayPath: '.github/workflows/android-release.yml' }
      : null;
  }

  if (normalized.startsWith('android-project/')) {
    const rel = normalized.slice('android-project/'.length);
    const candidate = path.resolve(ANDROID_DIR, rel);
    if (!candidate.startsWith(ANDROID_DIR + path.sep) && candidate !== ANDROID_DIR) {
      return null;
    }
    if (!fs.existsSync(candidate) || !fs.statSync(candidate).isFile()) {
      return null;
    }
    return { absPath: candidate, displayPath: normalized };
  }
  return null;
}

async function startServer() {
  const app = express();
  app.use(express.json());

  // 1. Official Mojang Version Manifest
  app.get('/api/minecraft/manifest', async (_req, res) => {
    try {
      const data = await fetchJsonCached(
        'https://piston-meta.mojang.com/mc/game/version_manifest_v2.json',
        10 * 60 * 1000
      );
      res.json(data);
    } catch (err) {
      res.status(502).json({
        error: 'Failed to reach official Mojang version manifest.',
        detail: err instanceof Error ? err.message : String(err),
      });
    }
  });

  // 2. Official Mojang Single Version JSON (SSRF-allowlisted hosts only)
  app.get('/api/minecraft/version', async (req, res) => {
    const rawUrl = typeof req.query.url === 'string' ? req.query.url : '';
    try {
      const parsed = new URL(rawUrl);
      const allowedHosts = new Set(['piston-meta.mojang.com', 'launchermeta.mojang.com']);
      if (parsed.protocol !== 'https:' || !allowedHosts.has(parsed.hostname)) {
        res.status(400).json({ error: 'Only official Mojang HTTPS metadata URLs are allowed.' });
        return;
      }
      const data = (await fetchJsonCached(parsed.toString(), 60 * 60 * 1000)) as {
        id?: string;
        type?: string;
        mainClass?: string;
        releaseTime?: string;
        javaVersion?: { component?: string; majorVersion?: number };
        assetIndex?: { id?: string; totalSize?: number; size?: number; url?: string; sha1?: string };
        downloads?: { client?: { sha1?: string; size?: number; url?: string } };
        logging?: { client?: { argument?: string; file?: { id?: string; sha1?: string; size?: number; url?: string } } };
        libraries?: Array<unknown>;
      };
      res.json({
        id: data.id,
        type: data.type,
        mainClass: data.mainClass,
        releaseTime: data.releaseTime,
        javaVersion: data.javaVersion ?? { component: 'jre-legacy', majorVersion: 8 },
        assetIndex: data.assetIndex ?? null,
        client: data.downloads?.client ?? null,
        loggingFile: data.logging?.client?.file ?? null,
        libraryCount: Array.isArray(data.libraries) ? data.libraries.length : 0,
      });
    } catch (err) {
      res.status(502).json({
        error: 'Failed to fetch official version details.',
        detail: err instanceof Error ? err.message : String(err),
      });
    }
  });

  // 3. Official Fabric Loader Versions
  app.get('/api/loaders/fabric/:mcVersion', async (req, res) => {
    const mcVersion = req.params.mcVersion.replace(/[^a-zA-Z0-9._-]/g, '');
    try {
      const data = await fetchJsonCached(
        `https://meta.fabricmc.net/v2/versions/loader/${encodeURIComponent(mcVersion)}`,
        15 * 60 * 1000
      );
      res.json(Array.isArray(data) ? data.slice(0, 12) : []);
    } catch (err) {
      res.status(502).json({
        error: 'Fabric Meta API unavailable.',
        detail: err instanceof Error ? err.message : String(err),
      });
    }
  });

  // 4. Official Quilt Loader Versions
  app.get('/api/loaders/quilt/:mcVersion', async (req, res) => {
    const mcVersion = req.params.mcVersion.replace(/[^a-zA-Z0-9._-]/g, '');
    try {
      const data = await fetchJsonCached(
        `https://meta.quiltmc.org/v3/versions/loader/${encodeURIComponent(mcVersion)}`,
        15 * 60 * 1000
      );
      res.json(Array.isArray(data) ? data.slice(0, 12) : []);
    } catch (err) {
      res.status(502).json({
        error: 'Quilt Meta API unavailable.',
        detail: err instanceof Error ? err.message : String(err),
      });
    }
  });

  // 5. Official Forge Promotions
  app.get('/api/loaders/forge', async (_req, res) => {
    try {
      const data = await fetchJsonCached(
        'https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json',
        30 * 60 * 1000
      );
      res.json(data);
    } catch (err) {
      res.status(502).json({
        error: 'Forge promotions metadata unavailable.',
        detail: err instanceof Error ? err.message : String(err),
      });
    }
  });

  // 6. Official Modrinth Search (mods, resourcepacks, shaders)
  app.get('/api/modrinth/search', async (req, res) => {
    const q = typeof req.query.q === 'string' ? req.query.q.slice(0, 80) : '';
    const projectType = typeof req.query.type === 'string' ? req.query.type : 'mod';
    const mc = typeof req.query.mc === 'string' ? req.query.mc.replace(/[^a-zA-Z0-9._-]/g, '') : '';
    const loader = typeof req.query.loader === 'string' ? req.query.loader.replace(/[^a-zA-Z0-9_-]/g, '') : '';
    const allowedTypes = new Set(['mod', 'modpack', 'resourcepack', 'shader']);
    const safeType = allowedTypes.has(projectType) ? projectType : 'mod';

    const facets: string[][] = [[`project_type:${safeType}`]];
    if (mc) facets.push([`versions:${mc}`]);
    if ((safeType === 'mod' || safeType === 'modpack') && loader && loader !== 'all') {
      facets.push([`categories:${loader}`]);
    }

    const params = new URLSearchParams({
      query: q,
      limit: '18',
      index: 'downloads',
      facets: JSON.stringify(facets),
    });

    try {
      const data = await fetchJsonCached(
        `https://api.modrinth.com/v2/search?${params.toString()}`,
        5 * 60 * 1000
      );
      res.json(data);
    } catch (err) {
      res.status(502).json({
        error: 'Modrinth API unavailable.',
        detail: err instanceof Error ? err.message : String(err),
      });
    }
  });

  // 7. Real Modrinth Project Versions / Download URLs
  app.get('/api/modrinth/versions/:projectId', async (req, res) => {
    const projectId = req.params.projectId.replace(/[^a-zA-Z0-9_-]/g, '');
    try {
      const data = await fetchJsonCached(
        `https://api.modrinth.com/v2/project/${encodeURIComponent(projectId)}/version`,
        10 * 60 * 1000
      );
      res.json(Array.isArray(data) ? data.slice(0, 8) : []);
    } catch (err) {
      res.status(502).json({
        error: 'Unable to load Modrinth project versions.',
        detail: err instanceof Error ? err.message : String(err),
      });
    }
  });

  // 8. List real Android project source files
  app.get('/api/project/files', (_req, res) => {
    const androidRel = collectFilesRecursively(ANDROID_DIR, ROOT_DIR).sort();
    const allPaths = [...androidRel];
    if (fs.existsSync(WORKFLOW_FILE)) {
      allPaths.push('.github/workflows/android-release.yml');
    }
    const files = allPaths.map((relPath) => {
      const abs = path.join(ROOT_DIR, relPath);
      const stat = fs.statSync(abs);
      return {
        path: relPath,
        size: stat.size,
        language: inferLanguage(relPath),
        category: inferCategory(relPath),
      };
    });
    res.json({ files });
  });

  // 9. Read single Android project source file
  app.get('/api/project/file', (req, res) => {
    const requested = typeof req.query.path === 'string' ? req.query.path : '';
    const resolved = resolveProjectFile(requested);
    if (!resolved) {
      res.status(404).json({ error: 'File not found or path not permitted.' });
      return;
    }
    const content = fs.readFileSync(resolved.absPath, 'utf8');
    res.json({
      path: resolved.displayPath,
      language: inferLanguage(resolved.displayPath),
      content,
    });
  });

  // 10. Real ZIP export of complete Android Java/XML/Gradle + CI project
  app.get('/api/project/export-zip', async (_req, res) => {
    try {
      const zip = new JSZip();
      const androidRel = collectFilesRecursively(ANDROID_DIR, ROOT_DIR);
      for (const relPath of androidRel) {
        zip.file(relPath, fs.readFileSync(path.join(ROOT_DIR, relPath)));
      }
      if (fs.existsSync(WORKFLOW_FILE)) {
        zip.file('.github/workflows/android-release.yml', fs.readFileSync(WORKFLOW_FILE));
      }
      const buffer = await zip.generateAsync({ type: 'nodebuffer', compression: 'DEFLATE' });
      res.setHeader('Content-Type', 'application/zip');
      res.setHeader('Content-Disposition', 'attachment; filename="NEXORA-Launcher-Android-Source.zip"');
      res.setHeader('Content-Length', String(buffer.length));
      res.send(buffer);
    } catch (err) {
      res.status(500).json({
        error: 'Failed to generate ZIP archive.',
        detail: err instanceof Error ? err.message : String(err),
      });
    }
  });

  // 11. Real manifest-driven component inspection & validation (zero mock installs)
  const ALLOWED_MANIFEST_HOSTS = new Set([
    'github.com',
    'release-assets.githubusercontent.com',
    'objects.githubusercontent.com',
    'raw.githubusercontent.com',
    'repo1.maven.org',
  ]);
  const SHA256_RE = /^[0-9a-fA-F]{64}$/;

  const isAllowedHttps = (rawUrl?: string): boolean => {
    if (!rawUrl) return false;
    try {
      const parsed = new URL(rawUrl);
      return parsed.protocol === 'https:' && ALLOWED_MANIFEST_HOSTS.has(parsed.hostname.toLowerCase());
    } catch {
      return false;
    }
  };

  const COMPONENT_DESCRIPTIONS: Record<string, string> = {
    java_8: 'Runtime Java 8 for Minecraft 1.16 and older',
    java_17: 'Runtime Java 17 LTS for Minecraft 1.17 – 1.20.4',
    java_21: 'Runtime Java 21 LTS for Minecraft 1.20.5+',
    java_25: 'Optional Java 25 OpenJDK Mobile runtime',
    caciocavallo: 'AWT GUI rendering backend for Java on Android',
    lwjgl: 'LWJGL 3 graphics, windowing, and input libraries',
    jna: 'Java Native Access bridge for Android system calls',
    native_libs: 'Native GL4ES, OpenAL, and LWJGL .so binaries',
    launcher_components: 'NEXORA patchers, injectors, and Log4j security XMLs',
  };

  interface RawArtifact {
    fileName?: string;
    downloadUrl?: string;
    sha256?: string;
    sizeBytes?: number;
  }

  interface RawManifestComponent {
    id: string;
    name: string;
    version?: string;
    supportedAbi?: string;
    archiveFormat?: string;
    archiveName?: string;
    downloadUrl?: string;
    sha256?: string;
    sizeBytes?: number;
    mandatory?: boolean;
    minAndroidApi?: number;
    requiredFiles?: string[];
    dependencies?: string[];
    artifacts?: RawArtifact[];
    status?: string;
    sourceNote?: string;
  }

  interface RawManifestDoc {
    schemaVersion?: number;
    targetAbi?: string;
    architectureLabel?: string;
    updatedAt?: string;
    notes?: string;
    components?: RawManifestComponent[];
  }

  const inspectComponentsForAbi = (rawAbi: string) => {
    const abi: 'arm64-v8a' | 'armeabi-v7a' = rawAbi === 'armeabi-v7a' ? 'armeabi-v7a' : 'arm64-v8a';
    const isArm64 = abi === 'arm64-v8a';
    const flavor = isArm64 ? 'arm64' : 'armv7';
    const flavorAssetsDir = path.join(ANDROID_DIR, 'app', 'src', flavor, 'assets', 'components');
    const sharedAssetsDir = path.join(ANDROID_DIR, 'app', 'src', 'main', 'assets', 'components');
    const runtimeRootDir = path.join(ROOT_DIR, '.nexora-runtime', abi);

    const resolveAsset = (filename?: string): string | null => {
      if (!filename || filename.includes('..') || filename.includes('/') || filename.includes('\\')) {
        return null;
      }
      const f1 = path.join(flavorAssetsDir, filename);
      if (fs.existsSync(f1) && fs.statSync(f1).isFile()) return f1;
      const f2 = path.join(sharedAssetsDir, filename);
      if (fs.existsSync(f2) && fs.statSync(f2).isFile()) return f2;
      return null;
    };

    const manifestFileName = `${abi}.json`;
    const manifestPath = resolveAsset(manifestFileName) || resolveAsset('component_sources.json');
    let manifestDoc: RawManifestDoc = {};
    if (manifestPath) {
      try {
        manifestDoc = JSON.parse(fs.readFileSync(manifestPath, 'utf8')) as RawManifestDoc;
      } catch {
        manifestDoc = {};
      }
    }

    const rawComponents = Array.isArray(manifestDoc.components) ? manifestDoc.components : [];
    const components = rawComponents.map((mc) => {
      const supportedOnAbi =
        mc.supportedAbi === 'all' || !mc.supportedAbi || mc.supportedAbi === abi;
      const mandatory = Boolean(mc.mandatory) && supportedOnAbi;
      const requiredFiles = Array.isArray(mc.requiredFiles) ? mc.requiredFiles : [];
      const dependencies = Array.isArray(mc.dependencies) ? mc.dependencies : [];
      const artifacts = Array.isArray(mc.artifacts) ? mc.artifacts : [];

      const totalManifestBytes =
        artifacts.length > 0
          ? artifacts.reduce((sum, a) => sum + (Number(a.sizeBytes) || 0), 0)
          : Number(mc.sizeBytes) || 0;

      const allArtifactsVerified =
        artifacts.length > 0
          ? artifacts.every(
              (a) =>
                Boolean(a.fileName) &&
                isAllowedHttps(a.downloadUrl) &&
                Boolean(a.sha256 && SHA256_RE.test(a.sha256))
            )
          : isAllowedHttps(mc.downloadUrl) && Boolean(mc.sha256 && SHA256_RE.test(mc.sha256));

      const primaryUrl = artifacts.length > 0 ? artifacts[0].downloadUrl ?? null : mc.downloadUrl ?? null;
      const primarySha = artifacts.length > 0 ? artifacts[0].sha256 ?? null : mc.sha256 ?? null;
      const primaryHost = (() => {
        if (!primaryUrl) return null;
        try {
          return new URL(primaryUrl).hostname;
        } catch {
          return null;
        }
      })();

      // Check real local archive or extracted runtime receipt on disk (never fake installed)
      const localArchive = resolveAsset(mc.archiveName);
      const localArchiveBytes = localArchive ? fs.statSync(localArchive).size : 0;
      const installedDir = path.join(runtimeRootDir, mc.id);
      const receiptPath = path.join(installedDir, '.nexora_installed.json');
      let isInstalledValid = false;
      let repairNeeded = false;
      let repairReason: string | null = null;

      if (fs.existsSync(installedDir) && fs.statSync(installedDir).isDirectory()) {
        if (!fs.existsSync(receiptPath)) {
          repairNeeded = true;
          repairReason = 'Receipt .nexora_installed.json missing';
        } else {
          try {
            const receipt = JSON.parse(fs.readFileSync(receiptPath, 'utf8')) as {
              componentId?: string;
              abi?: string;
              entryCount?: number;
            };
            if (receipt.componentId !== mc.id || (receipt.entryCount ?? 0) <= 0) {
              repairNeeded = true;
              repairReason = 'Receipt corrupt or incomplete';
            } else if (receipt.abi !== abi) {
              repairNeeded = true;
              repairReason = `ABI mismatch (${receipt.abi} != ${abi})`;
            } else {
              const missingReq = requiredFiles.find((rel) => {
                const candidate = path.resolve(installedDir, rel);
                return (
                  !candidate.startsWith(installedDir + path.sep) ||
                  !fs.existsSync(candidate) ||
                  fs.statSync(candidate).size === 0
                );
              });
              if (missingReq) {
                repairNeeded = true;
                repairReason = `Missing required file: ${missingReq}`;
              } else {
                isInstalledValid = true;
              }
            }
          } catch {
            repairNeeded = true;
            repairReason = 'Unreadable receipt JSON';
          }
        }
      }

      const hasLocalArchive = Boolean(localArchive) && localArchiveBytes > 0;
      const available = isInstalledValid || hasLocalArchive;
      const status = !supportedOnAbi
        ? 'unsupported'
        : isInstalledValid
          ? 'installed'
          : repairNeeded
            ? 'repair_needed'
            : hasLocalArchive
              ? 'waiting'
              : allArtifactsVerified
                ? 'ready_to_download'
                : 'missing';

      const detail = !supportedOnAbi
        ? `Not required / unsupported on ${abi}`
        : isInstalledValid
          ? `Verified on disk (${mc.version ?? 'manifest'})`
          : repairNeeded
            ? `Repair needed: ${repairReason}`
            : hasLocalArchive
              ? `Local archive ready (${Math.max(1, Math.round(localArchiveBytes / 1024))} KB)`
              : allArtifactsVerified
                ? `Official HTTPS manifest verified (${primaryHost ?? 'upstream'}) · SHA-256 pinned`
                : mc.sourceNote || `Pending verified source for ${mc.archiveName ?? mc.id}`;

      return {
        id: mc.id,
        name: mc.name,
        description: COMPONENT_DESCRIPTIONS[mc.id] || mc.sourceNote || 'Android runtime component',
        version: mc.version ?? '',
        archiveName: mc.archiveName ?? `${mc.id}.zip`,
        archiveFormat: mc.archiveFormat ?? 'zip',
        mandatory,
        supportedOnAbi,
        available,
        installed: isInstalledValid,
        repairNeeded,
        repairReason,
        sizeBytes: totalManifestBytes > 0 ? totalManifestBytes : localArchiveBytes,
        localArchiveBytes,
        sha256: primarySha,
        allArtifactsVerified,
        artifactCount: artifacts.length > 0 ? artifacts.length : primaryUrl ? 1 : 0,
        downloadUrl: primaryUrl,
        sourceHost: primaryHost,
        sourceNote: mc.sourceNote ?? '',
        requiredFiles,
        dependencies,
        status,
        detail,
      };
    });

    const mandatoryComponents = components.filter((c) => c.mandatory && c.supportedOnAbi);
    const mandatoryValid = mandatoryComponents.filter((c) => c.installed).length;
    const missingMandatory = mandatoryComponents
      .filter((c) => !c.installed && !c.available)
      .map((c) => c.archiveName);
    const unverifiedMandatory = mandatoryComponents
      .filter((c) => !c.installed)
      .map((c) => c.id);
    const hasRepairNeeded = components.some((c) => c.repairNeeded);
    const allMandatoryInstalled =
      mandatoryComponents.length > 0 && unverifiedMandatory.length === 0;
    const totalDownloadBytes = components
      .filter((c) => c.supportedOnAbi && !c.installed && c.allArtifactsVerified)
      .reduce((sum, c) => sum + c.sizeBytes, 0);

    const setupState: 'needs_setup' | 'needs_repair' | 'completed_valid' = allMandatoryInstalled
      ? 'completed_valid'
      : hasRepairNeeded
        ? 'needs_repair'
        : 'needs_setup';

    return {
      abi,
      architectureLabel: manifestDoc.architectureLabel ?? (isArm64 ? 'ARM64 (64-bit)' : 'ARMv7 (32-bit)'),
      manifestFile: `android-project/app/src/main/assets/components/${manifestFileName}`,
      manifestSchemaVersion: manifestDoc.schemaVersion ?? 0,
      manifestUpdatedAt: manifestDoc.updatedAt ?? '',
      manifestNotes: manifestDoc.notes ?? '',
      assetsDir: `android-project/app/src/${flavor}/assets/components/`,
      installDir: `.nexora-runtime/${abi}/`,
      setupState,
      allMandatoryInstalled,
      canInstall: unverifiedMandatory.length === 0 || components.some((c) => c.supportedOnAbi && c.allArtifactsVerified),
      mandatoryTotal: mandatoryComponents.length,
      mandatoryValid,
      validCount: components.filter((c) => c.installed).length,
      missingMandatory,
      totalDownloadBytes,
      verifiedAt: new Date().toISOString(),
      components,
    };
  };

  const getAutoDetectedSystemInfo = () => {
    const envApkAbi = process.env.NEXORA_APK_ABI;
    const detectedAbi: 'arm64-v8a' | 'armeabi-v7a' =
      process.arch === 'arm' ? 'armeabi-v7a' : 'arm64-v8a';
    const apkBuildAbi: 'arm64-v8a' | 'armeabi-v7a' =
      envApkAbi === 'armeabi-v7a'
        ? 'armeabi-v7a'
        : envApkAbi === 'arm64-v8a'
          ? 'arm64-v8a'
          : detectedAbi;
    const isDetectedArm64 = detectedAbi === 'arm64-v8a';
    const isApkArm64 = apkBuildAbi === 'arm64-v8a';
    return {
      detectedAbi,
      apkBuildAbi,
      detectedLabel: isDetectedArm64 ? 'ARM64' : 'ARMv7',
      apkBuildLabel: isApkArm64 ? 'ARM64' : 'ARMv7',
      architectureLabel: isApkArm64 ? 'ARM64 (64-bit)' : 'ARMv7 (32-bit)',
      androidVersion: `Web Preview (${process.platform}/${process.arch}) — Android uses Build.VERSION.RELEASE`,
      detectionSource:
        envApkAbi === 'armeabi-v7a' || envApkAbi === 'arm64-v8a'
          ? 'NEXORA_APK_ABI build target (Android uses Build.SUPPORTED_ABIS + BuildConfig.TARGET_ABI)'
          : 'Auto-detected host architecture (Android uses Build.SUPPORTED_ABIS + BuildConfig.TARGET_ABI)',
      readOnly: true as const,
    };
  };

  app.get('/api/system/info', (_req, res) => {
    res.json(getAutoDetectedSystemInfo());
  });

  app.get('/api/components/status', (_req, res) => {
    const info = getAutoDetectedSystemInfo();
    res.json(inspectComponentsForAbi(info.apkBuildAbi));
  });

  app.post('/api/components/validate', (_req, res) => {
    const info = getAutoDetectedSystemInfo();
    res.json(inspectComponentsForAbi(info.apkBuildAbi));
  });

  // =========================================================================
  // Official Microsoft OAuth 2.0 Device Code -> Xbox Live -> XSTS -> MC Auth
  // - Never asks for or stores passwords.
  // - Access/refresh tokens stay exclusively in server memory (never sent to
  //   the browser or persisted in localStorage).
  // - Never creates fake accounts or fake Microsoft profiles.
  // =========================================================================
  const MS_DEVICE_CODE_URL = 'https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode';
  const MS_TOKEN_URL = 'https://login.microsoftonline.com/consumers/oauth2/v2.0/token';
  const XBL_AUTH_URL = 'https://user.auth.xboxlive.com/user/authenticate';
  const XSTS_AUTH_URL = 'https://xsts.auth.xboxlive.com/xsts/authorize';
  const MC_LOGIN_URL = 'https://api.minecraftservices.com/authentication/login_with_xbox';
  const MC_ENTITLEMENTS_URL = 'https://api.minecraftservices.com/entitlements/mcstore';
  const MC_PROFILE_URL = 'https://api.minecraftservices.com/minecraft/profile';
  const MS_SCOPE = 'XboxLive.signin offline_access';

  interface ServerMcSession {
    sessionId: string;
    uuid: string;
    username: string;
    skinUrl: string | null;
    ownsGame: boolean;
    refreshToken: string;
    expiresAtMs: number;
  }

  const activeMsSessions = new Map<string, ServerMcSession>();

  const formatUuid = (raw: string): string => {
    const clean = raw.replace(/-/g, '').trim();
    if (clean.length !== 32) return raw;
    return `${clean.slice(0, 8)}-${clean.slice(8, 12)}-${clean.slice(12, 16)}-${clean.slice(16, 20)}-${clean.slice(20)}`;
  };

  const mapXboxError = (xErr?: number): string => {
    switch (xErr) {
      case 2148916233:
        return 'This Microsoft account does not have an Xbox profile yet. Sign in at xbox.com once to create one.';
      case 2148916235:
        return 'Xbox Live is not available in your country or region.';
      case 2148916236:
      case 2148916237:
        return 'Adult verification is required on this Xbox account.';
      case 2148916238:
        return 'This is a child account and must be added to a Microsoft family group by an adult.';
      default:
        return 'Xbox Live authorization failed.';
    }
  };

  const exchangeMsTokensForMcProfile = async (
    msAccessToken: string,
    msRefreshToken: string
  ): Promise<ServerMcSession> => {
    // 1. Xbox Live Authenticate
    const xblRes = await fetch(XBL_AUTH_URL, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({
        Properties: {
          AuthMethod: 'RPS',
          SiteName: 'user.auth.xboxlive.com',
          RpsTicket: `d=${msAccessToken}`,
        },
        RelyingParty: 'http://auth.xboxlive.com',
        TokenType: 'JWT',
      }),
    });
    if (!xblRes.ok) {
      throw new Error(`Xbox Live authentication failed (HTTP ${xblRes.status}).`);
    }
    const xblJson = (await xblRes.json()) as {
      Token?: string;
      DisplayClaims?: { xui?: Array<{ uhs?: string }> };
    };
    const xblToken = xblJson.Token;
    const uhs = xblJson.DisplayClaims?.xui?.[0]?.uhs;
    if (!xblToken || !uhs) {
      throw new Error('Xbox Live response did not include required token claims.');
    }

    // 2. XSTS Authorize
    const xstsRes = await fetch(XSTS_AUTH_URL, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({
        Properties: {
          SandboxId: 'RETAIL',
          UserTokens: [xblToken],
        },
        RelyingParty: 'rp://api.minecraftservices.com/',
        TokenType: 'JWT',
      }),
    });
    const xstsJson = (await xstsRes.json().catch(() => ({}))) as {
      Token?: string;
      XErr?: number;
      DisplayClaims?: { xui?: Array<{ uhs?: string }> };
    };
    if (!xstsRes.ok || !xstsJson.Token) {
      throw new Error(mapXboxError(xstsJson.XErr));
    }
    const xstsUhs = xstsJson.DisplayClaims?.xui?.[0]?.uhs || uhs;

    // 3. Minecraft Services Login with Xbox
    const mcLoginRes = await fetch(MC_LOGIN_URL, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({
        identityToken: `XBL3.0 x=${xstsUhs};${xstsJson.Token}`,
      }),
    });
    if (!mcLoginRes.ok) {
      throw new Error(`Minecraft Services login failed (HTTP ${mcLoginRes.status}).`);
    }
    const mcLoginJson = (await mcLoginRes.json()) as {
      access_token?: string;
      expires_in?: number;
    };
    const mcAccessToken = mcLoginJson.access_token;
    if (!mcAccessToken) {
      throw new Error('Minecraft Services did not issue an access token.');
    }

    // 4. Verify Ownership / Entitlements
    const entRes = await fetch(MC_ENTITLEMENTS_URL, {
      headers: { Authorization: `Bearer ${mcAccessToken}` },
    });
    if (!entRes.ok) {
      throw new Error(`Failed to verify Minecraft ownership (HTTP ${entRes.status}).`);
    }
    const entJson = (await entRes.json()) as {
      items?: Array<{ name?: string }>;
    };
    const items = Array.isArray(entJson.items) ? entJson.items : [];
    const ownsGame = items.some(
      (i) => i.name === 'product_minecraft' || i.name === 'game_minecraft'
    );
    if (!ownsGame) {
      throw new Error('This Microsoft account does not own Minecraft: Java Edition.');
    }

    // 5. Fetch Minecraft Profile & UUID
    const profileRes = await fetch(MC_PROFILE_URL, {
      headers: { Authorization: `Bearer ${mcAccessToken}` },
    });
    if (!profileRes.ok) {
      throw new Error(`Failed to load Minecraft profile (HTTP ${profileRes.status}).`);
    }
    const profileJson = (await profileRes.json()) as {
      id?: string;
      name?: string;
      skins?: Array<{ state?: string; url?: string }>;
    };
    if (!profileJson.id || !profileJson.name) {
      throw new Error('Minecraft profile response is incomplete.');
    }
    const activeSkin = profileJson.skins?.find((s) => s.state === 'ACTIVE')?.url ?? null;
    const safeSkinUrl =
      activeSkin && activeSkin.startsWith('https://') ? activeSkin : null;
    const sessionId = crypto.randomBytes(24).toString('hex');
    const expiresInSec = Math.max(300, Number(mcLoginJson.expires_in) || 86400);

    const session: ServerMcSession = {
      sessionId,
      uuid: formatUuid(profileJson.id),
      username: profileJson.name,
      skinUrl: safeSkinUrl,
      ownsGame: true,
      refreshToken: msRefreshToken,
      expiresAtMs: Date.now() + expiresInSec * 1000,
    };
    activeMsSessions.set(sessionId, session);
    return session;
  };

  app.get('/api/auth/microsoft/status', (_req, res) => {
    const clientId = (process.env.MICROSOFT_CLIENT_ID || '').trim();
    res.json({
      configured: Boolean(clientId),
      mode: 'device_code',
      storage: 'server_memory_only',
      note: clientId
        ? 'Official Microsoft OAuth 2.0 Device Code is configured.'
        : 'MICROSOFT_CLIENT_ID is not set in server environment. Native Android uses BuildConfig.MICROSOFT_CLIENT_ID with Android Keystore.',
    });
  });

  app.post('/api/auth/microsoft/device-code', async (_req, res) => {
    const clientId = (process.env.MICROSOFT_CLIENT_ID || '').trim();
    if (!clientId) {
      return res.status(503).json({
        configured: false,
        error:
          'MICROSOFT_CLIENT_ID is not configured on this server. Add your Azure App Registration Client ID in server secrets to enable official Microsoft sign-in.',
      });
    }
    try {
      const body = new URLSearchParams({
        client_id: clientId,
        scope: MS_SCOPE,
      });
      const msRes = await fetch(MS_DEVICE_CODE_URL, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body,
      });
      const payload = (await msRes.json().catch(() => ({}))) as {
        user_code?: string;
        device_code?: string;
        verification_uri?: string;
        expires_in?: number;
        interval?: number;
        message?: string;
        error_description?: string;
      };
      if (!msRes.ok || !payload.device_code || !payload.user_code || !payload.verification_uri) {
        return res.status(502).json({
          error: payload.error_description || 'Failed to start Microsoft Device Code sign-in.',
        });
      }
      if (!payload.verification_uri.startsWith('https://')) {
        return res.status(502).json({ error: 'Invalid verification URL returned by Microsoft.' });
      }
      res.json({
        userCode: payload.user_code,
        deviceCode: payload.device_code,
        verificationUri: payload.verification_uri,
        expiresIn: Number(payload.expires_in) || 900,
        interval: Math.max(3, Number(payload.interval) || 5),
        message: payload.message || '',
      });
    } catch (err) {
      res.status(502).json({
        error: err instanceof Error ? err.message : 'Network error starting Microsoft sign-in.',
      });
    }
  });

  app.post('/api/auth/microsoft/poll', async (req, res) => {
    const clientId = (process.env.MICROSOFT_CLIENT_ID || '').trim();
    if (!clientId) {
      return res.status(503).json({ error: 'MICROSOFT_CLIENT_ID is not configured.' });
    }
    const rawCode = req.body?.deviceCode;
    if (typeof rawCode !== 'string' || rawCode.trim().length < 8 || rawCode.length > 2048) {
      return res.status(400).json({ error: 'Invalid deviceCode.' });
    }
    try {
      const body = new URLSearchParams({
        grant_type: 'urn:ietf:params:oauth:grant-type:device_code',
        client_id: clientId,
        device_code: rawCode.trim(),
      });
      const tokenRes = await fetch(MS_TOKEN_URL, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body,
      });
      const tokenJson = (await tokenRes.json().catch(() => ({}))) as {
        access_token?: string;
        refresh_token?: string;
        error?: string;
        error_description?: string;
      };
      if (!tokenRes.ok) {
        const errCode = tokenJson.error || 'auth_failed';
        if (errCode === 'authorization_pending') {
          return res.json({ status: 'pending' });
        }
        if (errCode === 'slow_down') {
          return res.json({ status: 'slow_down' });
        }
        if (errCode === 'authorization_declined') {
          return res.status(400).json({ status: 'declined', error: 'Sign-in was canceled or declined.' });
        }
        if (errCode === 'expired_token') {
          return res.status(400).json({ status: 'expired', error: 'Device code expired. Please try again.' });
        }
        return res.status(400).json({
          status: 'error',
          error: tokenJson.error_description || 'Microsoft authentication failed.',
        });
      }
      if (!tokenJson.access_token || !tokenJson.refresh_token) {
        return res.status(502).json({ error: 'Microsoft token response was incomplete.' });
      }
      const session = await exchangeMsTokensForMcProfile(
        tokenJson.access_token,
        tokenJson.refresh_token
      );
      return res.json({
        status: 'authenticated',
        profile: {
          sessionId: session.sessionId,
          uuid: session.uuid,
          username: session.username,
          skinUrl: session.skinUrl,
          ownsGame: session.ownsGame,
          expiresAt: new Date(session.expiresAtMs).toISOString(),
        },
      });
    } catch (err) {
      return res.status(502).json({
        status: 'error',
        error: err instanceof Error ? err.message : 'Failed to complete Microsoft authentication.',
      });
    }
  });

  app.post('/api/auth/microsoft/refresh', async (req, res) => {
    const clientId = (process.env.MICROSOFT_CLIENT_ID || '').trim();
    const sessionId = req.body?.sessionId;
    if (typeof sessionId !== 'string' || !/^[a-f0-9]{48}$/.test(sessionId)) {
      return res.status(400).json({ status: 'reauth_required', error: 'Session expired. Please sign in again.' });
    }
    const existing = activeMsSessions.get(sessionId);
    if (!existing) {
      return res.status(401).json({ status: 'reauth_required', error: 'Session expired. Please sign in again.' });
    }
    if (!clientId) {
      return res.status(503).json({ status: 'reauth_required', error: 'MICROSOFT_CLIENT_ID is not configured.' });
    }
    try {
      const body = new URLSearchParams({
        grant_type: 'refresh_token',
        client_id: clientId,
        refresh_token: existing.refreshToken,
        scope: MS_SCOPE,
      });
      const tokenRes = await fetch(MS_TOKEN_URL, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body,
      });
      const tokenJson = (await tokenRes.json().catch(() => ({}))) as {
        access_token?: string;
        refresh_token?: string;
      };
      if (!tokenRes.ok || !tokenJson.access_token) {
        activeMsSessions.delete(sessionId);
        return res.status(401).json({ status: 'reauth_required', error: 'Microsoft session expired. Re-authenticate to continue.' });
      }
      activeMsSessions.delete(sessionId);
      const refreshed = await exchangeMsTokensForMcProfile(
        tokenJson.access_token,
        tokenJson.refresh_token || existing.refreshToken
      );
      return res.json({
        status: 'authenticated',
        profile: {
          sessionId: refreshed.sessionId,
          uuid: refreshed.uuid,
          username: refreshed.username,
          skinUrl: refreshed.skinUrl,
          ownsGame: refreshed.ownsGame,
          expiresAt: new Date(refreshed.expiresAtMs).toISOString(),
        },
      });
    } catch (err) {
      return res.status(502).json({
        status: 'error',
        error: err instanceof Error ? err.message : 'Network error refreshing Microsoft session.',
      });
    }
  });

  app.post('/api/auth/microsoft/logout', (req, res) => {
    const sessionId = req.body?.sessionId;
    if (typeof sessionId === 'string' && /^[a-f0-9]{48}$/.test(sessionId)) {
      activeMsSessions.delete(sessionId);
    }
    res.json({ ok: true });
  });

  // Mount Vite middleware in dev or static dist in prod
  if (!isProd) {
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.join(ROOT_DIR, 'dist');
    app.use(express.static(distDir));
    app.use((_req, res) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`NEXORA Launcher Studio listening on http://localhost:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Server startup failed:', err);
  process.exit(1);
});
