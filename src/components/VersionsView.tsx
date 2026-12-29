import { useEffect, useMemo, useState } from 'react';
import {
  Bookmark,
  Check,
  Copy,
  Download,
  ExternalLink,
  Layers,
  Play,
  RefreshCw,
  Search,
  Settings2,
  Trash2,
} from 'lucide-react';
import type {
  DownloadQueueItem,
  ForgePromotions,
  LoaderVersionEntry,
  MojangManifest,
  MojangVersionDetail,
  MojangVersionEntry,
  SavedVersionProfile,
} from '../types';
import { downloadJsonFile, formatBytes, nowTimeLabel, recommendedJavaForVersion } from '../utils/storage';

interface VersionsViewProps {
  manifest: MojangManifest | null;
  loading: boolean;
  error: string | null;
  selectedVersionId: string;
  savedProfiles: SavedVersionProfile[];
  onSaveProfile: (profile: SavedVersionProfile) => void;
  onDeleteProfile: (id: string) => void;
  onSelectVersion: (id: string) => void;
  onRefresh: () => void;
  onQueueDownload: (item: DownloadQueueItem) => void;
  onLaunchSelected: () => void;
  onOpenSettings: () => void;
}

export function VersionsView({
  manifest,
  loading,
  error,
  selectedVersionId,
  savedProfiles,
  onSaveProfile,
  onDeleteProfile,
  onSelectVersion,
  onRefresh,
  onQueueDownload,
  onLaunchSelected,
  onOpenSettings,
}: VersionsViewProps) {
  const [typeFilter, setTypeFilter] = useState<'release' | 'snapshot' | 'modded' | 'old' | 'all'>('release');
  const [query, setQuery] = useState('');
  const [selected, setSelected] = useState<MojangVersionEntry | null>(null);
  const [selectedLoader, setSelectedLoader] = useState<'vanilla' | 'fabric' | 'quilt' | 'forge'>('vanilla');
  const [detail, setDetail] = useState<MojangVersionDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState<string | null>(null);

  const [fabricVersions, setFabricVersions] = useState<LoaderVersionEntry[]>([]);
  const [quiltVersions, setQuiltVersions] = useState<LoaderVersionEntry[]>([]);
  const [forgePromos, setForgePromos] = useState<ForgePromotions | null>(null);
  const [copiedSha, setCopiedSha] = useState(false);
  const [planStatus, setPlanStatus] = useState<string | null>(null);

  const filtered = useMemo(() => {
    if (!manifest) return [];
    const q = query.trim().toLowerCase();
    return manifest.versions
      .filter((v) => {
        if (typeFilter === 'all') return true;
        if (typeFilter === 'modded') return savedProfiles.some((p) => p.versionId === v.id);
        if (typeFilter === 'old') return v.type === 'old_beta' || v.type === 'old_alpha';
        return v.type === typeFilter;
      })
      .filter((v) => (q ? v.id.toLowerCase().includes(q) : true))
      .slice(0, 90);
  }, [manifest, typeFilter, query, savedProfiles]);

  useEffect(() => {
    if (!manifest?.versions.length) return;
    const match = manifest.versions.find((v) => v.id === selectedVersionId);
    if (match && selected?.id !== match.id) {
      setSelected(match);
    } else if (!selected) {
      const latest = manifest.versions.find((v) => v.id === manifest.latest.release);
      if (latest) setSelected(latest);
    }
  }, [manifest, selectedVersionId, selected]);

  useEffect(() => {
    fetch('/api/loaders/forge')
      .then((r) => (r.ok ? r.json() : null))
      .then((d) => setForgePromos(d))
      .catch(() => setForgePromos(null));
  }, []);

  useEffect(() => {
    if (!selected) return;
    let cancelled = false;
    setDetailLoading(true);
    setDetailError(null);
    setPlanStatus(null);
    setFabricVersions([]);
    setQuiltVersions([]);

    fetch(`/api/minecraft/version?url=${encodeURIComponent(selected.url)}`)
      .then(async (r) => {
        if (!r.ok) {
          const payload = await r.json().catch(() => ({}));
          throw new Error(payload.error || `HTTP ${r.status}`);
        }
        return r.json();
      })
      .then((data: MojangVersionDetail) => {
        if (!cancelled) setDetail(data);
      })
      .catch((err) => {
        if (!cancelled) setDetailError(err instanceof Error ? err.message : String(err));
      })
      .finally(() => {
        if (!cancelled) setDetailLoading(false);
      });

    fetch(`/api/loaders/fabric/${encodeURIComponent(selected.id)}`)
      .then((r) => (r.ok ? r.json() : []))
      .then((data) => {
        if (!cancelled && Array.isArray(data)) setFabricVersions(data);
      })
      .catch(() => {});

    fetch(`/api/loaders/quilt/${encodeURIComponent(selected.id)}`)
      .then((r) => (r.ok ? r.json() : []))
      .then((data) => {
        if (!cancelled && Array.isArray(data)) setQuiltVersions(data);
      })
      .catch(() => {});

    return () => {
      cancelled = true;
    };
  }, [selected]);

  const forgeRec =
    selected && forgePromos?.promos ? forgePromos.promos[`${selected.id}-recommended`] : undefined;
  const forgeLatest =
    selected && forgePromos?.promos ? forgePromos.promos[`${selected.id}-latest`] : undefined;

  const activeLoaderVersion =
    selectedLoader === 'fabric'
      ? fabricVersions[0]?.loader?.version
      : selectedLoader === 'quilt'
        ? quiltVersions[0]?.loader?.version
        : selectedLoader === 'forge'
          ? forgeRec ?? forgeLatest
          : undefined;

  const handleSelectEntry = (entry: MojangVersionEntry) => {
    setSelected(entry);
    onSelectVersion(entry.id);
  };

  const copySha1 = (sha: string) => {
    navigator.clipboard.writeText(sha);
    setCopiedSha(true);
    setTimeout(() => setCopiedSha(false), 1800);
  };

  const handleSaveCurrentProfile = () => {
    if (!selected) return;
    const label =
      selectedLoader === 'vanilla'
        ? `Minecraft ${selected.id}`
        : `Minecraft ${selected.id} (${selectedLoader[0].toUpperCase()}${selectedLoader.slice(1)})`;
    onSaveProfile({
      id: `prof_${selected.id}_${selectedLoader}_${Date.now().toString(36)}`,
      versionId: selected.id,
      name: label,
      loader: selectedLoader,
      loaderVersion: activeLoaderVersion,
      javaMajor: detail?.javaVersion.majorVersion ?? recommendedJavaForVersion(selected.id),
      createdAt: new Date().toISOString().slice(0, 10),
    });
    setPlanStatus(`Saved profile "${label}" locally.`);
  };

  const exportInstallPlan = () => {
    if (!detail) return;
    const plan = {
      schemaVersion: 1,
      versionId: detail.id,
      type: detail.type,
      loader: selectedLoader,
      loaderVersion: activeLoaderVersion ?? null,
      mainClass: detail.mainClass,
      requiredJavaMajor: detail.javaVersion.majorVersion,
      client: detail.client,
      loggingConfig: detail.loggingFile ?? null,
      assetIndex: detail.assetIndex,
      libraryCount: detail.libraryCount,
    };
    downloadJsonFile(`nexora-install-${detail.id}-${selectedLoader}.json`, plan);
    onQueueDownload({
      id: `ver-${detail.id}-${Date.now()}`,
      kind: 'version',
      title: `Minecraft ${detail.id} (${selectedLoader})`,
      subtitle: `Java ${detail.javaVersion.majorVersion} · ${formatBytes(detail.client?.size)}`,
      versionId: detail.id,
      sizeBytes: detail.client?.size,
      progress: 100,
      addedAt: nowTimeLabel(),
      status: 'exported',
    });
    setPlanStatus(`Exported nexora-install-${detail.id}-${selectedLoader}.json and queued in Downloads.`);
  };

  return (
    <div className="nx-fade-in space-y-4">
      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-end">
        <div>
          <h1 className="font-display text-2xl font-extrabold tracking-tight text-white">
            Minecraft <span className="text-[var(--nx-accent-bright)]">Versions</span>
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Browse official Mojang releases, snapshots, saved modded profiles, and compatible loaders.
          </p>
        </div>
        <button
          type="button"
          onClick={onRefresh}
          disabled={loading}
          className="inline-flex min-h-[38px] items-center gap-2 self-start whitespace-nowrap rounded-xl border border-white/15 bg-[#111528] px-4 py-2 text-xs font-semibold text-slate-100 transition-colors hover:border-purple-400/60 disabled:opacity-50"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
          Refresh Manifest
        </button>
      </div>

      {/* Saved Profiles Strip */}
      {savedProfiles.length > 0 && (
        <section className="nx-panel rounded-2xl p-4">
          <div className="mb-3 flex items-center justify-between gap-2">
            <h2 className="inline-flex items-center gap-2 font-display text-sm font-bold text-white">
              <Bookmark className="h-4 w-4 text-purple-400" />
              Saved Profiles ({savedProfiles.length})
            </h2>
          </div>
          <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-4">
            {savedProfiles.map((prof) => {
              const active = selectedVersionId === prof.versionId;
              return (
                <div
                  key={prof.id}
                  className={`flex items-center justify-between gap-2 rounded-xl border p-3 transition-colors ${
                    active
                      ? 'border-purple-500/70 bg-purple-500/12'
                      : 'border-white/[0.08] bg-[#0b0e1e]'
                  }`}
                >
                  <button
                    type="button"
                    onClick={() => onSelectVersion(prof.versionId)}
                    className="min-w-0 flex-1 text-left"
                  >
                    <p className="truncate font-display text-xs font-bold text-white">{prof.name}</p>
                    <p className="truncate font-mono text-[11px] text-slate-400">
                      {prof.loader} · Java {prof.javaMajor}
                    </p>
                  </button>
                  <button
                    type="button"
                    onClick={() => onDeleteProfile(prof.id)}
                    aria-label={`Delete ${prof.name}`}
                    className="rounded-lg p-1.5 text-slate-400 hover:bg-rose-500/15 hover:text-rose-300"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                  </button>
                </div>
              );
            })}
          </div>
        </section>
      )}

      {error && (
        <div className="rounded-xl border border-rose-500/40 bg-rose-950/35 px-4 py-3 text-sm text-rose-200">
          {error}
        </div>
      )}

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        {/* Left List */}
        <section className="nx-panel flex flex-col overflow-hidden rounded-2xl lg:col-span-5">
          <div className="space-y-3 border-b border-white/[0.08] p-4">
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-500" />
              <input
                type="text"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Search version (e.g. 1.21, 1.20.4, 1.16.5)"
                className="nx-input w-full rounded-xl py-2 pl-9 pr-3 text-sm placeholder:text-slate-500"
              />
            </div>
            <div className="grid grid-cols-5 gap-1 rounded-xl bg-[#090c1a] p-1">
              {(
                [
                  ['release', 'Release'],
                  ['snapshot', 'Snapshot'],
                  ['modded', 'Saved'],
                  ['old', 'Old'],
                  ['all', 'All'],
                ] as const
              ).map(([tab, label]) => (
                <button
                  key={tab}
                  type="button"
                  onClick={() => setTypeFilter(tab)}
                  className={`whitespace-nowrap rounded-lg px-2 py-1.5 text-[11px] font-semibold transition-colors ${
                    typeFilter === tab
                      ? 'bg-[var(--nx-accent)] text-white'
                      : 'text-slate-400 hover:text-white'
                  }`}
                >
                  {label}
                </button>
              ))}
            </div>
          </div>

          <div className="max-h-[500px] divide-y divide-white/[0.05] overflow-y-auto">
            {loading && !manifest ? (
              <div className="p-6 text-sm text-slate-400">Loading Mojang manifest...</div>
            ) : filtered.length === 0 ? (
              <div className="p-6 text-center text-xs text-slate-400">
                {typeFilter === 'modded'
                  ? 'No saved profiles yet. Select any version and click Save Profile.'
                  : 'No versions match your filter.'}
              </div>
            ) : (
              filtered.map((entry) => {
                const active = selected?.id === entry.id;
                const isSaved = savedProfiles.some((p) => p.versionId === entry.id);
                return (
                  <button
                    key={entry.id}
                    type="button"
                    onClick={() => handleSelectEntry(entry)}
                    className={`flex w-full items-center justify-between gap-2 px-4 py-3 text-left transition-colors ${
                      active
                        ? 'bg-purple-500/18 text-purple-100'
                        : 'text-slate-200 hover:bg-white/[0.03]'
                    }`}
                  >
                    <div className="min-w-0">
                      <p className="flex items-center gap-2 font-mono text-sm font-bold nx-tabular">
                        <span className="truncate">{entry.id}</span>
                        {isSaved && <Bookmark className="h-3 w-3 shrink-0 text-purple-400" />}
                      </p>
                      <p className="text-[11px] text-slate-400">
                        {entry.type.replace('_', ' ')} · {entry.releaseTime.slice(0, 10)}
                      </p>
                    </div>
                    <span className="shrink-0 font-mono text-[11px] text-slate-500">
                      {active ? 'Selected' : entry.sha1.slice(0, 7)}
                    </span>
                  </button>
                );
              })
            )}
          </div>
        </section>

        {/* Right Detail Inspector */}
        <section className="nx-panel rounded-2xl p-5 sm:p-6 lg:col-span-7">
          {!selected ? (
            <p className="text-sm text-slate-400">
              Select a Minecraft version to inspect metadata and loader compatibility.
            </p>
          ) : (
            <>
              <div className="flex flex-wrap items-start justify-between gap-4 border-b border-white/[0.08] pb-4">
                <div>
                  <p className="text-xs text-purple-300">
                    Official Mojang Metadata · {selected.type.replace('_', ' ')}
                  </p>
                  <h2 className="mt-1 font-display text-2xl font-extrabold text-white">
                    Minecraft {selected.id}
                  </h2>
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  <button
                    type="button"
                    onClick={onLaunchSelected}
                    className="nx-play-btn inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl px-4 py-1.5 text-xs font-bold text-white"
                  >
                    <Play className="h-3.5 w-3.5 fill-current" />
                    Launch
                  </button>
                  <button
                    type="button"
                    onClick={handleSaveCurrentProfile}
                    className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl border border-purple-500/40 bg-purple-500/15 px-3.5 py-1.5 text-xs font-semibold text-purple-200 hover:bg-purple-500/25"
                  >
                    <Bookmark className="h-3.5 w-3.5" />
                    Save Profile
                  </button>
                  <button
                    type="button"
                    onClick={onOpenSettings}
                    aria-label="Version runtime settings"
                    className="inline-flex h-[38px] w-[38px] items-center justify-center rounded-xl border border-white/15 bg-[#151a31] text-slate-200 hover:border-purple-400/50"
                  >
                    <Settings2 className="h-4 w-4" />
                  </button>
                </div>
              </div>

              {/* Loader Selection */}
              <div className="mt-4">
                <p className="text-xs font-semibold text-slate-300">Mod Loader Selection</p>
                <div className="mt-2 grid grid-cols-2 gap-2 sm:grid-cols-4">
                  {(
                    [
                      ['vanilla', 'Vanilla', 'Official'],
                      ['fabric', 'Fabric', fabricVersions[0]?.loader?.version ?? 'None'],
                      ['quilt', 'Quilt', quiltVersions[0]?.loader?.version ?? 'None'],
                      ['forge', 'Forge', forgeRec ?? forgeLatest ?? 'None'],
                    ] as const
                  ).map(([key, label, ver]) => (
                    <button
                      key={key}
                      type="button"
                      onClick={() => setSelectedLoader(key)}
                      className={`rounded-xl border px-3 py-2.5 text-left transition-colors ${
                        selectedLoader === key
                          ? 'border-purple-400 bg-purple-500/18 text-white'
                          : 'border-white/10 bg-[#0b0e1e] text-slate-300 hover:border-purple-400/40'
                      }`}
                    >
                      <p className="flex items-center gap-1.5 text-xs font-bold">
                        <Layers className="h-3.5 w-3.5 text-purple-400" />
                        {label}
                      </p>
                      <p className="mt-0.5 truncate font-mono text-[11px] text-slate-400">{ver}</p>
                    </button>
                  ))}
                </div>
              </div>

              {planStatus && (
                <div className="mt-4 rounded-xl border border-purple-500/35 bg-purple-500/12 px-3.5 py-2.5 text-xs text-purple-200">
                  {planStatus}
                </div>
              )}

              {detailLoading ? (
                <p className="mt-5 text-sm text-slate-400">Fetching version JSON...</p>
              ) : detailError ? (
                <p className="mt-5 text-sm text-rose-300">Error: {detailError}</p>
              ) : detail ? (
                <div className="mt-5 space-y-4">
                  <dl className="grid grid-cols-1 gap-3 sm:grid-cols-3">
                    <div className="rounded-xl bg-[#0b0e1e] p-3.5">
                      <dt className="text-[11px] text-slate-400">Required Java</dt>
                      <dd className="mt-1 font-mono text-lg font-bold nx-tabular text-purple-300">
                        Java {detail.javaVersion.majorVersion}
                      </dd>
                    </div>
                    <div className="rounded-xl bg-[#0b0e1e] p-3.5">
                      <dt className="text-[11px] text-slate-400">Client JAR</dt>
                      <dd className="mt-1 font-mono text-lg font-bold nx-tabular text-white">
                        {formatBytes(detail.client?.size)}
                      </dd>
                    </div>
                    <div className="rounded-xl bg-[#0b0e1e] p-3.5">
                      <dt className="text-[11px] text-slate-400">Assets &amp; Libs</dt>
                      <dd className="mt-1 font-mono text-sm font-bold nx-tabular text-white">
                        {detail.libraryCount} libs
                      </dd>
                      <dd className="font-mono text-[11px] nx-tabular text-slate-500">
                        {formatBytes(detail.assetIndex?.totalSize)} assets
                      </dd>
                    </div>
                  </dl>

                  {detail.client?.sha1 && (
                    <div>
                      <p className="text-[11px] text-slate-400">Official Client SHA-1 Checksum</p>
                      <div className="mt-1.5 flex items-center gap-2 rounded-xl border border-white/10 bg-[#0b0e1e] px-3 py-2">
                        <code className="min-w-0 flex-1 truncate font-mono text-xs text-slate-300">
                          {detail.client.sha1}
                        </code>
                        <button
                          type="button"
                          onClick={() => copySha1(detail.client!.sha1!)}
                          aria-label="Copy SHA-1"
                          className="shrink-0 text-slate-400 hover:text-purple-300"
                        >
                          {copiedSha ? (
                            <Check className="h-4 w-4 text-emerald-400" />
                          ) : (
                            <Copy className="h-4 w-4" />
                          )}
                        </button>
                      </div>
                    </div>
                  )}

                  <div className="flex flex-wrap items-center justify-between gap-3 border-t border-white/[0.08] pt-4">
                    <div className="flex flex-wrap items-center gap-2">
                      <button
                        type="button"
                        onClick={exportInstallPlan}
                        className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl border border-purple-500/45 bg-purple-500/15 px-3.5 py-1.5 text-xs font-semibold text-purple-200 hover:bg-purple-500/25"
                      >
                        <Download className="h-3.5 w-3.5" />
                        Download Install Plan
                      </button>
                      <a
                        href={selected.url}
                        target="_blank"
                        rel="noreferrer"
                        className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl border border-white/15 bg-[#151a31] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-purple-400/50"
                      >
                        Raw JSON
                        <ExternalLink className="h-3.5 w-3.5" />
                      </a>
                    </div>
                    <code className="truncate font-mono text-[11px] text-slate-500">
                      {detail.mainClass ?? '—'}
                    </code>
                  </div>
                </div>
              ) : null}
            </>
          )}
        </section>
      </div>
    </div>
  );
}
