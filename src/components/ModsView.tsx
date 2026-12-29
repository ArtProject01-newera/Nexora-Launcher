import { useEffect, useState } from 'react';
import { ChevronDown, ChevronUp, Download, Search } from 'lucide-react';
import type { DownloadQueueItem, ModrinthHit, ModrinthVersion } from '../types';

interface ModsViewProps {
  defaultMcVersion: string;
  initialType?: 'mod' | 'resourcepack' | 'shader';
  initialLoader?: 'all' | 'fabric' | 'quilt' | 'forge';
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
  onQueueDownload,
}: ModsViewProps) {
  const [projectType, setProjectType] = useState<'mod' | 'resourcepack' | 'shader'>(initialType);
  const [loader, setLoader] = useState<'all' | 'fabric' | 'quilt' | 'forge'>(initialLoader);
  const [mcVersion, setMcVersion] = useState(defaultMcVersion || '1.21.4');
  const [query, setQuery] = useState('');
  const [hits, setHits] = useState<ModrinthHit[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [expandedId, setExpandedId] = useState<string | null>(null);
  const [versionsMap, setVersionsMap] = useState<Record<string, ModrinthVersion[]>>({});
  const [versionsLoading, setVersionsLoading] = useState<string | null>(null);

  useEffect(() => {
    setProjectType(initialType);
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

  const titleLabel =
    projectType === 'resourcepack'
      ? 'Resource Packs'
      : projectType === 'shader'
        ? 'Shaders'
        : 'Mods & Loaders';

  return (
    <div className="nx-fade-in space-y-5">
      <div>
        <h1 className="font-display text-2xl font-bold tracking-tight text-white">{titleLabel}</h1>
        <p className="mt-1 text-sm text-slate-400">
          Live search against the official Modrinth API with direct verified download links.
        </p>
      </div>

      {/* Filter Toolbar */}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          runSearch(query);
        }}
        className="nx-panel flex flex-col gap-3 rounded-2xl p-4 lg:flex-row lg:items-center"
      >
        <div className="flex items-center gap-1 rounded-xl bg-[#0B0E1A] p-1">
          {([
            ['mod', 'Mods'],
            ['resourcepack', 'Resource Packs'],
            ['shader', 'Shaders'],
          ] as const).map(([key, label]) => (
            <button
              key={key}
              type="button"
              onClick={() => setProjectType(key)}
              className={`whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-medium transition-colors ${
                projectType === key
                  ? 'bg-purple-600 text-white'
                  : 'text-slate-400 hover:text-slate-100'
              }`}
            >
              {label}
            </button>
          ))}
        </div>

        <div className="relative flex-1">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-500" />
          <input
            type="text"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder={`Search ${projectType}s (e.g. sodium, iris, complementary)...`}
            className="w-full rounded-xl border border-white/10 bg-[#0B0E1A] py-2 pl-9 pr-3 text-sm text-white placeholder:text-slate-500 focus:border-purple-500 focus:outline-none"
          />
        </div>

        <input
          type="text"
          value={mcVersion}
          onChange={(e) => setMcVersion(e.target.value)}
          placeholder="MC Version"
          className="w-full rounded-xl border border-white/10 bg-[#0B0E1A] px-3 py-2 font-mono text-sm text-white placeholder:text-slate-500 focus:border-purple-500 focus:outline-none lg:w-28"
        />

        {projectType === 'mod' && (
          <select
            value={loader}
            onChange={(e) => setLoader(e.target.value as 'all' | 'fabric' | 'quilt' | 'forge')}
            className="rounded-xl border border-white/10 bg-[#0B0E1A] px-3 py-2 text-sm text-white focus:border-purple-500 focus:outline-none"
          >
            <option value="all">All loaders</option>
            <option value="fabric">Fabric</option>
            <option value="quilt">Quilt</option>
            <option value="forge">Forge</option>
          </select>
        )}

        <button
          type="submit"
          className="nx-play-btn inline-flex min-h-[40px] items-center justify-center whitespace-nowrap rounded-xl px-5 py-2 text-xs font-semibold text-white"
        >
          Search
        </button>
      </form>

      {error && (
        <div className="rounded-xl border border-rose-500/40 bg-rose-950/35 p-4 text-sm text-rose-200">
          {error}
        </div>
      )}

      {loading ? (
        <div className="nx-panel rounded-2xl p-8 text-sm text-slate-400">Searching Modrinth...</div>
      ) : hits.length === 0 ? (
        <div className="nx-panel rounded-2xl p-8 text-sm text-slate-400">
          No matching entries found for the selected Minecraft version and loader. Try clearing the
          MC version filter.
        </div>
      ) : (
        <div className="nx-panel divide-y divide-white/10 overflow-hidden rounded-2xl">
          {hits.map((hit) => {
            const expanded = expandedId === hit.project_id;
            const vers = versionsMap[hit.project_id] ?? [];
            return (
              <div key={hit.project_id} className="p-4 sm:p-5">
                <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-start">
                  <div className="flex min-w-0 items-start gap-4">
                    {hit.icon_url ? (
                      <img
                        src={hit.icon_url}
                        alt={hit.title}
                        referrerPolicy="no-referrer"
                        className="h-12 w-12 shrink-0 rounded-xl border border-white/10 bg-[#0B0E1A] object-cover"
                      />
                    ) : (
                      <div className="flex h-12 w-12 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-[#0B0E1A] font-mono text-sm font-bold text-purple-300">
                        {hit.title.slice(0, 2).toUpperCase()}
                      </div>
                    )}
                    <div className="min-w-0">
                      <h2 className="truncate font-display text-base font-bold text-white">
                        {hit.title}
                      </h2>
                      <p className="mt-0.5 text-xs text-slate-400">
                        by {hit.author} · {formatDownloads(hit.downloads)} downloads · License{' '}
                        {hit.license || 'See project'}
                      </p>
                      <p className="mt-1.5 line-clamp-2 text-xs leading-relaxed text-slate-300">
                        {hit.description}
                      </p>
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={() => toggleVersions(hit.project_id)}
                    className="inline-flex min-h-[38px] shrink-0 items-center gap-1.5 whitespace-nowrap rounded-xl border border-white/15 bg-[#191E36] px-3.5 py-1.5 text-xs font-medium text-slate-100 transition-colors hover:border-purple-400/50"
                  >
                    Files
                    {expanded ? (
                      <ChevronUp className="h-3.5 w-3.5" />
                    ) : (
                      <ChevronDown className="h-3.5 w-3.5" />
                    )}
                  </button>
                </div>

                {expanded && (
                  <div className="mt-4 border-t border-white/10 pt-4">
                    {versionsLoading === hit.project_id ? (
                      <p className="text-xs text-slate-400">Loading official files...</p>
                    ) : vers.length === 0 ? (
                      <p className="text-xs text-slate-400">No files returned from Modrinth.</p>
                    ) : (
                      <div className="space-y-2">
                        {vers.slice(0, 5).map((v) => {
                          const primaryFile = v.files.find((f) => f.primary) ?? v.files[0];
                          if (!primaryFile) return null;
                          return (
                            <div
                              key={v.id}
                              className="flex flex-col justify-between gap-2 rounded-xl bg-[#0B0E1A] px-3.5 py-2.5 sm:flex-row sm:items-center"
                            >
                              <div className="min-w-0">
                                <p className="truncate font-mono text-xs font-medium text-slate-100">
                                  {primaryFile.filename}
                                </p>
                                <p className="text-xs tabular-nums text-slate-500">
                                  MC {v.game_versions.slice(0, 3).join(', ')} ·{' '}
                                  {v.loaders.join(', ')} · {(primaryFile.size / 1024).toFixed(0)} KB
                                </p>
                              </div>
                              <a
                                href={primaryFile.url}
                                target="_blank"
                                rel="noreferrer"
                                onClick={() =>
                                  onQueueDownload({
                                    id: `${v.id}-${Date.now()}`,
                                    kind: projectType,
                                    title: primaryFile.filename,
                                    subtitle: `${hit.title} · ${(primaryFile.size / 1024).toFixed(0)} KB`,
                                    url: primaryFile.url,
                                    addedAt: new Date().toLocaleTimeString([], {
                                      hour: '2-digit',
                                      minute: '2-digit',
                                    }),
                                    status: 'ready',
                                  })
                                }
                                className="inline-flex shrink-0 items-center gap-1.5 whitespace-nowrap rounded-lg border border-purple-500/50 bg-purple-500/15 px-3 py-1.5 text-xs font-semibold text-purple-200 hover:bg-purple-500/25"
                              >
                                <Download className="h-3.5 w-3.5" />
                                Download
                              </a>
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
    </div>
  );
}
