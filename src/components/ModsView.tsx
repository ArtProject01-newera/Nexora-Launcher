import { useEffect, useMemo, useRef, useState } from 'react';
import JSZip from 'jszip';
import {
  ChevronDown,
  ChevronUp,
  Download,
  FolderPlus,
  Plus,
  Power,
  Search,
  Trash2,
  Upload,
} from 'lucide-react';
import type {
  DownloadQueueItem,
  InstalledContentItem,
  ModrinthHit,
  ModrinthVersion,
} from '../types';
import { formatBytes, nowTimeLabel } from '../utils/storage';

interface ModsViewProps {
  defaultMcVersion: string;
  initialType?: 'mod' | 'modpack' | 'resourcepack' | 'shader';
  initialLoader?: 'all' | 'fabric' | 'quilt' | 'forge' | 'neoforge';
  installedItems: InstalledContentItem[];
  onAddInstalled: (item: InstalledContentItem) => void;
  onToggleInstalled: (id: string) => void;
  onRemoveInstalled: (id: string) => void;
  onQueueDownload: (item: DownloadQueueItem) => void;
}

function formatDownloads(n: number): string {
  if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(1)}M`;
  if (n >= 1_000) return `${(n / 1_000).toFixed(1)}K`;
  return String(n);
}

export function ModsView({
  defaultMcVersion,
  initialType = 'mod',
  initialLoader = 'fabric',
  installedItems,
  onAddInstalled,
  onToggleInstalled,
  onRemoveInstalled,
  onQueueDownload,
}: ModsViewProps) {
  const [projectType, setProjectType] = useState<'mod' | 'modpack' | 'resourcepack' | 'shader'>(initialType);
  const [viewMode, setViewMode] = useState<'browse' | 'installed'>('browse');
  const [loader, setLoader] = useState<'all' | 'fabric' | 'quilt' | 'forge' | 'neoforge'>(initialLoader);
  const [mcVersion, setMcVersion] = useState(defaultMcVersion || '1.21.4');
  const [query, setQuery] = useState('');
  const [localFilter, setLocalFilter] = useState('');

  const [hits, setHits] = useState<ModrinthHit[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [importFeedback, setImportFeedback] = useState<string | null>(null);

  const [expandedId, setExpandedId] = useState<string | null>(null);
  const [versionsMap, setVersionsMap] = useState<Record<string, ModrinthVersion[]>>({});
  const [versionsLoading, setVersionsLoading] = useState<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    setProjectType(initialType);
    setViewMode('browse');
    setImportFeedback(null);
  }, [initialType]);

  useEffect(() => {
    setLoader(initialLoader);
  }, [initialLoader]);

  const runSearch = async (searchText = query) => {
    setLoading(true);
    setError(null);
    const params = new URLSearchParams({
      q: searchText,
      type: projectType,
      mc: mcVersion.trim(),
      loader: projectType === 'mod' ? loader : 'all',
    });
    try {
      const res = await fetch(`/api/modrinth/search?${params.toString()}`);
      if (!res.ok) {
        const body = await res.json().catch(() => ({}));
        throw new Error(body.error || `HTTP ${res.status}`);
      }
      const data = (await res.json()) as { hits?: ModrinthHit[] };
      setHits(Array.isArray(data.hits) ? data.hits : []);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
      setHits([]);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    runSearch(query);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [projectType, loader]);

  const toggleVersions = async (projectId: string) => {
    if (expandedId === projectId) {
      setExpandedId(null);
      return;
    }
    setExpandedId(projectId);
    if (versionsMap[projectId]) return;
    setVersionsLoading(projectId);
    try {
      const res = await fetch(`/api/modrinth/versions/${encodeURIComponent(projectId)}`);
      if (res.ok) {
        const list = (await res.json()) as ModrinthVersion[];
        setVersionsMap((prev) => ({ ...prev, [projectId]: list }));
      }
    } finally {
      setVersionsLoading(null);
    }
  };

  const handleImportZip = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setImportFeedback(null);
    try {
      let entries: string[] = [];
      let source: 'modrinth' | 'curseforge' | 'local-zip' = 'local-zip';
      let title = file.name.replace(/\.(zip|jar|mrpack)$/i, '');
      let version = 'Local Import';
      let parsedMc = mcVersion || defaultMcVersion;
      let parsedLoader: string = projectType === 'mod' ? loader : projectType;
      let depCount = 0;
      let description = 'Imported local file metadata.';

      const lower = file.name.toLowerCase();
      if (lower.endsWith('.json')) {
        const manifest = JSON.parse(await file.text()) as {
          name?: string;
          version?: string;
          minecraft?: { version?: string; modLoaders?: Array<{ id?: string }> };
          files?: Array<unknown>;
        };
        if (manifest.minecraft?.version) {
          source = 'curseforge';
          title = manifest.name || title;
          version = manifest.version || 'CurseForge';
          parsedMc = manifest.minecraft.version;
          parsedLoader = manifest.minecraft.modLoaders?.[0]?.id ?? 'modpack';
          depCount = Array.isArray(manifest.files) ? manifest.files.length : 0;
          description = `CurseForge manifest · ${depCount} mod dependencies resolved`;
        }
      } else if (lower.endsWith('.zip') || lower.endsWith('.jar') || lower.endsWith('.mrpack')) {
        const zip = await JSZip.loadAsync(file);
        entries = Object.keys(zip.files).slice(0, 12);
        const mrIndex = zip.file('modrinth.index.json');
        const cfManifest = zip.file('manifest.json');
        if (mrIndex) {
          const parsed = JSON.parse(await mrIndex.async('text')) as {
            name?: string;
            versionId?: string;
            dependencies?: Record<string, string>;
            files?: Array<unknown>;
          };
          source = 'modrinth';
          title = parsed.name || title;
          version = parsed.versionId || 'Modrinth';
          parsedMc = parsed.dependencies?.minecraft || parsedMc;
          parsedLoader =
            parsed.dependencies?.['fabric-loader']
              ? 'fabric'
              : parsed.dependencies?.neoforge
                ? 'neoforge'
                : parsed.dependencies?.forge
                  ? 'forge'
                  : 'modpack';
          depCount = Array.isArray(parsed.files) ? parsed.files.length : 0;
          description = `Modrinth .mrpack · ${depCount} files indexed for MC ${parsedMc}`;
        } else if (cfManifest) {
          const parsed = JSON.parse(await cfManifest.async('text')) as {
            name?: string;
            version?: string;
            minecraft?: { version?: string; modLoaders?: Array<{ id?: string }> };
            files?: Array<unknown>;
          };
          source = 'curseforge';
          title = parsed.name || title;
          version = parsed.version || 'CurseForge';
          parsedMc = parsed.minecraft?.version || parsedMc;
          parsedLoader = parsed.minecraft?.modLoaders?.[0]?.id ?? 'modpack';
          depCount = Array.isArray(parsed.files) ? parsed.files.length : 0;
          description = `CurseForge pack · ${depCount} mod dependencies indexed`;
        } else if (entries.length > 0) {
          description = `Archive inspected (${entries.length}+ entries: ${entries.slice(0, 3).join(', ')})`;
        }
      }

      onAddInstalled({
        id: `loc_${Date.now().toString(36)}`,
        type: projectType,
        title,
        filename: file.name,
        version,
        author: source === 'curseforge' ? 'CurseForge Import' : source === 'modrinth' ? 'Modrinth Import' : 'Local File',
        mcVersion: parsedMc,
        loader: parsedLoader,
        sizeBytes: file.size,
        enabled: true,
        source,
        addedAt: nowTimeLabel(),
        zipEntries: entries,
        dependencyCount: depCount || undefined,
        instanceDir: projectType === 'modpack' ? `.minecraft/instances/${title.toLowerCase().replace(/[^a-z0-9-_]/g, '-')}` : undefined,
        description,
      });
      setImportFeedback(`Imported ${title} (${formatBytes(file.size)}) into Installed Library.`);
      setViewMode('installed');
    } catch {
      setImportFeedback(`Failed to parse ${file.name}. Use a valid ZIP, JAR, .mrpack, or CurseForge manifest.json.`);
    } finally {
      e.target.value = '';
    }
  };

  const libraryForType = useMemo(() => {
    const q = localFilter.trim().toLowerCase();
    return installedItems
      .filter((item) => item.type === projectType)
      .filter((item) =>
        q
          ? item.title.toLowerCase().includes(q) ||
            item.filename.toLowerCase().includes(q) ||
            item.author.toLowerCase().includes(q)
          : true
      );
  }, [installedItems, projectType, localFilter]);

  const titleLabel =
    projectType === 'modpack'
      ? 'Modpacks'
      : projectType === 'resourcepack'
        ? 'Resource Packs'
        : projectType === 'shader'
          ? 'Shaders'
          : 'Mods';

  const fallbackPreview =
    projectType === 'shader'
      ? '/src/assets/images/nexora_shader_preview_1798568819192.jpg'
      : projectType === 'resourcepack'
        ? '/src/assets/images/nexora_news_thumb_1798570326200.jpg'
        : null;

  return (
    <div className="nx-fade-in space-y-4">
      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-end">
        <div>
          <h1 className="font-display text-2xl font-extrabold tracking-tight text-white">
            {titleLabel} <span className="text-[var(--nx-accent-bright)]">Manager</span>
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Browse verified Modrinth packages, import local ZIP/JAR files, and manage enabled items.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="flex items-center gap-1 rounded-xl border border-white/10 bg-[#0b0e1c] p-1">
            <button
              type="button"
              onClick={() => setViewMode('browse')}
              className={`whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                viewMode === 'browse' ? 'bg-[var(--nx-accent)] text-white' : 'text-slate-400 hover:text-white'
              }`}
            >
              Browse Modrinth
            </button>
            <button
              type="button"
              onClick={() => setViewMode('installed')}
              className={`whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                viewMode === 'installed' ? 'bg-[var(--nx-accent)] text-white' : 'text-slate-400 hover:text-white'
              }`}
            >
              Installed ({installedItems.filter((i) => i.type === projectType).length})
            </button>
          </div>

          <input
            ref={fileInputRef}
            type="file"
            accept=".zip,.jar,.mrpack,.json"
            onChange={handleImportZip}
            className="hidden"
          />
          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl border border-purple-300/40 bg-purple-500/20 px-3.5 text-xs font-semibold text-purple-100 hover:bg-purple-500/30"
          >
            <Upload className="h-3.5 w-3.5" />
            {projectType === 'modpack' ? 'Import .mrpack / CurseForge' : `Import ${projectType === 'mod' ? 'JAR/ZIP' : 'ZIP'}`}
          </button>
        </div>
      </div>

      {importFeedback && (
        <div className="rounded-xl border border-purple-500/35 bg-purple-500/12 px-4 py-2.5 text-xs text-purple-200">
          {importFeedback}
        </div>
      )}

      {/* Filter Bar */}
      {viewMode === 'browse' ? (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            runSearch(query);
          }}
          className="nx-panel flex flex-col gap-3 rounded-2xl p-4 lg:flex-row lg:items-center"
        >
          <div className="flex items-center gap-1 rounded-xl bg-black/30 p-1">
            {(
              [
                ['mod', 'Mods'],
                ['modpack', 'Modpacks'],
                ['resourcepack', 'Packs'],
                ['shader', 'Shaders'],
              ] as const
            ).map(([key, label]) => (
              <button
                key={key}
                type="button"
                onClick={() => setProjectType(key)}
                className={`whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                  projectType === key
                    ? 'bg-[var(--nx-accent)] text-white'
                    : 'text-slate-300 hover:text-white'
                }`}
              >
                {label}
              </button>
            ))}
          </div>

          <div className="relative flex-1">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
            <input
              type="text"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder={`Search ${titleLabel.toLowerCase()} (e.g. sodium, iris, fabulously optimized)...`}
              className="nx-input w-full rounded-xl py-2 pl-9 pr-3 text-sm placeholder:text-slate-400"
            />
          </div>

          <input
            type="text"
            value={mcVersion}
            onChange={(e) => setMcVersion(e.target.value)}
            placeholder="MC Version"
            className="nx-input w-full rounded-xl px-3 py-2 font-mono text-sm placeholder:text-slate-400 lg:w-28"
          />

          {projectType === 'mod' && (
            <select
              value={loader}
              onChange={(e) => setLoader(e.target.value as 'all' | 'fabric' | 'quilt' | 'forge' | 'neoforge')}
              className="nx-input rounded-xl px-3 py-2 text-sm"
            >
              <option value="all">All loaders</option>
              <option value="fabric">Fabric</option>
              <option value="quilt">Quilt</option>
              <option value="forge">Forge</option>
              <option value="neoforge">NeoForge</option>
            </select>
          )}

          <button
            type="submit"
            className="nx-play-btn inline-flex min-h-[40px] items-center justify-center whitespace-nowrap rounded-xl px-5 py-2 text-xs font-bold text-white"
          >
            Search
          </button>
        </form>
      ) : (
        <div className="nx-panel flex flex-col gap-3 rounded-2xl p-4 sm:flex-row sm:items-center">
          <div className="relative flex-1">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-500" />
            <input
              type="text"
              value={localFilter}
              onChange={(e) => setLocalFilter(e.target.value)}
              placeholder={`Filter installed ${titleLabel.toLowerCase()}...`}
              className="nx-input w-full rounded-xl py-2 pl-9 pr-3 text-sm placeholder:text-slate-500"
            />
          </div>
          <span className="font-mono text-xs nx-tabular text-slate-400">
            {libraryForType.filter((i) => i.enabled).length} enabled / {libraryForType.length} total
          </span>
        </div>
      )}

      {/* Content List */}
      {viewMode === 'installed' ? (
        libraryForType.length === 0 ? (
          <div className="nx-panel flex flex-col items-center justify-center rounded-2xl p-10 text-center">
            <span className="flex h-12 w-12 items-center justify-center rounded-2xl bg-purple-500/15 text-purple-300">
              <FolderPlus className="h-5 w-5" />
            </span>
            <h2 className="mt-4 font-display text-base font-bold text-white">
              No installed {titleLabel.toLowerCase()} yet
            </h2>
            <p className="mt-1 max-w-md text-xs text-slate-400">
              Add items from Modrinth or import a local {projectType === 'mod' ? 'JAR/ZIP' : 'ZIP'} archive
              to toggle them enabled/disabled here.
            </p>
            <button
              type="button"
              onClick={() => setViewMode('browse')}
              className="nx-play-btn mt-5 inline-flex min-h-[40px] items-center gap-2 rounded-xl px-4 py-2 text-xs font-bold text-white"
            >
              Browse Modrinth
            </button>
          </div>
        ) : (
          <div className="grid grid-cols-1 gap-3.5 md:grid-cols-2">
            {libraryForType.map((item) => (
              <div
                key={item.id}
                className={`nx-panel flex flex-col justify-between gap-4 rounded-2xl p-4 transition-colors ${
                  item.enabled ? 'border-purple-500/35' : 'opacity-75'
                }`}
              >
                <div className="flex min-w-0 items-start gap-3.5">
                  {item.iconUrl || fallbackPreview ? (
                    <img
                      src={item.iconUrl || fallbackPreview!}
                      alt={item.title}
                      referrerPolicy="no-referrer"
                      className="h-14 w-14 shrink-0 rounded-xl border border-white/10 object-cover"
                    />
                  ) : (
                    <div className="flex h-14 w-14 shrink-0 items-center justify-center rounded-xl bg-[#0b0e1e] font-mono text-sm font-bold text-purple-300">
                      {item.title.slice(0, 2).toUpperCase()}
                    </div>
                  )}
                  <div className="min-w-0 flex-1">
                    <p className="truncate font-display text-sm font-bold text-white">{item.title}</p>
                    <p className="truncate font-mono text-[11px] text-slate-400">
                      {item.version} · {item.loader} · MC {item.mcVersion}
                    </p>
                    <p className="mt-1 line-clamp-2 text-xs text-slate-400">
                      {item.description || item.filename}
                    </p>
                    <p className="mt-1 font-mono text-[10px] nx-tabular text-slate-500">
                      {formatBytes(item.sizeBytes)} · {item.source} · Added {item.addedAt}
                    </p>
                  </div>
                </div>

                <div className="flex items-center justify-between gap-2 border-t border-white/[0.07] pt-3">
                  <button
                    type="button"
                    onClick={() => onToggleInstalled(item.id)}
                    className={`inline-flex min-h-[34px] items-center gap-1.5 rounded-lg px-3 py-1 text-xs font-semibold transition-colors ${
                      item.enabled
                        ? 'bg-emerald-500/20 text-emerald-300 hover:bg-emerald-500/30'
                        : 'border border-white/15 bg-[#0b0e1e] text-slate-400 hover:text-white'
                    }`}
                  >
                    <Power className="h-3.5 w-3.5" />
                    {item.enabled ? 'Enabled' : 'Disabled'}
                  </button>
                  <button
                    type="button"
                    onClick={() => onRemoveInstalled(item.id)}
                    className="inline-flex min-h-[34px] items-center gap-1.5 rounded-lg border border-white/10 px-3 py-1 text-xs font-medium text-rose-300 hover:border-rose-400/50 hover:bg-rose-500/10"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    Remove
                  </button>
                </div>
              </div>
            ))}
          </div>
        )
      ) : (
        <>
          {error && (
            <div className="rounded-xl border border-rose-500/40 bg-rose-950/35 px-4 py-3 text-sm text-rose-200">
              {error}
            </div>
          )}

          {loading ? (
            <div className="nx-panel rounded-2xl p-8 text-sm text-slate-400">
              Searching official Modrinth API...
            </div>
          ) : hits.length === 0 ? (
            <div className="nx-panel rounded-2xl p-8 text-center text-sm text-slate-400">
              No matching packages found. Try clearing the Minecraft version filter.
            </div>
          ) : (
            <div className="nx-panel divide-y divide-white/[0.07] overflow-hidden rounded-2xl">
              {hits.map((hit) => {
                const expanded = expandedId === hit.project_id;
                const vers = versionsMap[hit.project_id] ?? [];
                return (
                  <div key={hit.project_id} className="p-4 sm:p-5">
                    <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-start">
                      <div className="flex min-w-0 items-start gap-4">
                        {hit.icon_url || fallbackPreview ? (
                          <img
                            src={hit.icon_url || fallbackPreview!}
                            alt={hit.title}
                            referrerPolicy="no-referrer"
                            className="h-14 w-14 shrink-0 rounded-xl border border-white/10 bg-[#0b0e1e] object-cover"
                          />
                        ) : (
                          <div className="flex h-14 w-14 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-[#0b0e1e] font-mono text-sm font-bold text-purple-300">
                            {hit.title.slice(0, 2).toUpperCase()}
                          </div>
                        )}
                        <div className="min-w-0">
                          <h2 className="truncate font-display text-base font-bold text-white">
                            {hit.title}
                          </h2>
                          <p className="mt-0.5 text-xs text-slate-400">
                            by {hit.author} · {formatDownloads(hit.downloads)} downloads ·{' '}
                            {hit.license || 'See license'}
                          </p>
                          <p className="mt-1.5 line-clamp-2 text-xs leading-relaxed text-slate-300">
                            {hit.description}
                          </p>
                        </div>
                      </div>

                      <button
                        type="button"
                        onClick={() => toggleVersions(hit.project_id)}
                        className="inline-flex min-h-[38px] shrink-0 items-center gap-1.5 whitespace-nowrap rounded-xl border border-white/15 bg-[#151a31] px-3.5 py-1.5 text-xs font-semibold text-slate-100 hover:border-purple-400/50"
                      >
                        Versions
                        {expanded ? (
                          <ChevronUp className="h-3.5 w-3.5" />
                        ) : (
                          <ChevronDown className="h-3.5 w-3.5" />
                        )}
                      </button>
                    </div>

                    {expanded && (
                      <div className="mt-4 border-t border-white/[0.08] pt-4">
                        {versionsLoading === hit.project_id ? (
                          <p className="text-xs text-slate-400">Loading official versions...</p>
                        ) : vers.length === 0 ? (
                          <p className="text-xs text-slate-400">No files returned from Modrinth.</p>
                        ) : (
                          <div className="space-y-2">
                            {vers.slice(0, 5).map((v) => {
                              const primaryFile = v.files.find((f) => f.primary) ?? v.files[0];
                              if (!primaryFile) return null;
                              const deps = v.dependencies ?? [];
                              const reqCount = deps.filter((d) => d.dependency_type === 'required').length;
                              const optCount = deps.filter((d) => d.dependency_type === 'optional').length;
                              const incCount = deps.filter((d) => d.dependency_type === 'incompatible').length;
                              const loaderMatch =
                                projectType !== 'mod' ||
                                loader === 'all' ||
                                v.loaders.some((l) => l.toLowerCase() === loader.toLowerCase());
                              const mcMatch =
                                !mcVersion.trim() || v.game_versions.includes(mcVersion.trim());
                              const compatible = loaderMatch && mcMatch;
                              return (
                                <div
                                  key={v.id}
                                  className="flex flex-col justify-between gap-2 rounded-xl bg-[#090c1a] px-3.5 py-2.5 sm:flex-row sm:items-center"
                                >
                                  <div className="min-w-0">
                                    <p className="truncate font-mono text-xs font-semibold text-slate-100">
                                      {primaryFile.filename}
                                    </p>
                                    <p className="text-[11px] nx-tabular text-slate-500">
                                      MC {v.game_versions.slice(0, 3).join(', ')} ·{' '}
                                      {v.loaders.join(', ')} · {formatBytes(primaryFile.size)}
                                    </p>
                                    <div className="mt-1 flex flex-wrap items-center gap-x-2.5 gap-y-0.5 font-mono text-[10px]">
                                      <span className={compatible ? 'text-emerald-400' : 'text-amber-300'}>
                                        {compatible
                                          ? 'Compatible'
                                          : !loaderMatch
                                            ? `Loader mismatch (want ${loader})`
                                            : `MC mismatch (want ${mcVersion.trim()})`}
                                      </span>
                                      {reqCount > 0 && (
                                        <span className="text-purple-300">{reqCount} required dep(s)</span>
                                      )}
                                      {optCount > 0 && (
                                        <span className="text-sky-300">{optCount} optional</span>
                                      )}
                                      {incCount > 0 && (
                                        <span className="text-rose-300">{incCount} incompatible</span>
                                      )}
                                    </div>
                                  </div>
                                  <div className="flex shrink-0 items-center gap-2">
                                    <button
                                      type="button"
                                      onClick={() =>
                                        onAddInstalled({
                                          id: `${v.id}`,
                                          type: projectType,
                                          title: hit.title,
                                          filename: primaryFile.filename,
                                          version: v.version_number,
                                          author: hit.author,
                                          mcVersion: v.game_versions[0] ?? mcVersion,
                                          loader: v.loaders[0] ?? projectType,
                                          sizeBytes: primaryFile.size,
                                          enabled: true,
                                          iconUrl: hit.icon_url,
                                          source: 'modrinth',
                                          addedAt: nowTimeLabel(),
                                          downloadUrl: primaryFile.url,
                                          description: hit.description,
                                        })
                                      }
                                      className="inline-flex min-h-[34px] items-center gap-1 whitespace-nowrap rounded-lg border border-white/15 bg-[#151a31] px-3 py-1 text-xs font-medium text-slate-200 hover:border-purple-400/50"
                                    >
                                      <Plus className="h-3.5 w-3.5" />
                                      Save
                                    </button>
                                    <a
                                      href={primaryFile.url}
                                      target="_blank"
                                      rel="noreferrer"
                                      onClick={() =>
                                        onQueueDownload({
                                          id: `${v.id}-${Date.now()}`,
                                          kind: projectType,
                                          title: primaryFile.filename,
                                          subtitle: `${hit.title} · ${formatBytes(primaryFile.size)}`,
                                          url: primaryFile.url,
                                          sizeBytes: primaryFile.size,
                                          progress: 100,
                                          addedAt: nowTimeLabel(),
                                          status: 'ready',
                                        })
                                      }
                                      className="inline-flex min-h-[34px] items-center gap-1.5 whitespace-nowrap rounded-lg border border-purple-500/45 bg-purple-500/15 px-3 py-1 text-xs font-semibold text-purple-200 hover:bg-purple-500/25"
                                    >
                                      <Download className="h-3.5 w-3.5" />
                                      Download
                                    </a>
                                  </div>
                                </div>
                              );
                            })}
                          </div>
                        )}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </>
      )}
    </div>
  );
}
