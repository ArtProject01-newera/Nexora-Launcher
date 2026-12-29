import { useEffect, useMemo, useState } from 'react';
import { Check, Copy, Download, ExternalLink, Plus, RefreshCw, Search } from 'lucide-react';
import type {
  DownloadQueueItem,
  ForgePromotions,
  LoaderVersionEntry,
  MojangManifest,
  MojangVersionDetail,
  MojangVersionEntry,
} from '../types';

interface VersionsViewProps {
  manifest: MojangManifest | null;
  loading: boolean;
  error: string | null;
  selectedVersionId: string;
  onSelectVersion: (id: string) => void;
  onRefresh: () => void;
  onQueueDownload: (item: DownloadQueueItem) => void;
}

function formatBytes(bytes?: number): string {
  if (!bytes) return '—';
  const mb = bytes / (1024 * 1024);
  return `${mb.toFixed(1)} MB`;
}

export function VersionsView({
  manifest,
  loading,
  error,
  selectedVersionId,
  onSelectVersion,
  onRefresh,
  onQueueDownload,
}: VersionsViewProps) {
  const [typeFilter, setTypeFilter] = useState<'release' | 'snapshot' | 'old' | 'all'>('release');
  const [query, setQuery] = useState('');
  const [selected, setSelected] = useState<MojangVersionEntry | null>(null);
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
        if (typeFilter === 'old') return v.type === 'old_beta' || v.type === 'old_alpha';
        return v.type === typeFilter;
      })
      .filter((v) => (q ? v.id.toLowerCase().includes(q) : true))
      .slice(0, 80);
  }, [manifest, typeFilter, query]);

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

  const handleSelectEntry = (entry: MojangVersionEntry) => {
    setSelected(entry);
    onSelectVersion(entry.id);
  };

  const forgeRec =
    selected && forgePromos?.promos ? forgePromos.promos[`${selected.id}-recommended`] : undefined;
  const forgeLatest =
    selected && forgePromos?.promos ? forgePromos.promos[`${selected.id}-latest`] : undefined;

  const copySha1 = (sha: string) => {
    navigator.clipboard.writeText(sha);
    setCopiedSha(true);
    setTimeout(() => setCopiedSha(false), 1800);
  };

  const exportInstallPlan = () => {
    if (!detail) return;
    const plan = {
      schemaVersion: 1,
      versionId: detail.id,
      type: detail.type,
      mainClass: detail.mainClass,
      requiredJavaMajor: detail.javaVersion.majorVersion,
      client: detail.client,
      loggingConfig: detail.loggingFile ?? null,
      assetIndex: detail.assetIndex,
      libraryCount: detail.libraryCount,
      installerPipeline: [
        'versions/<id>/<id>.json',
        'assets/log_configs/<file.id>',
        'versions/<id>/<id>.jar (SHA-1 + HTTP Range resume)',
        'libraries/<path> (rules filtered for Android/Linux)',
        'assets/indexes/<id>.json',
        'assets/objects/<hh>/<sha1>',
        'versions/<id>/installed.marker.json',
      ],
    };
    const blob = new Blob([JSON.stringify(plan, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `nexora-install-${detail.id}.json`;
    a.click();
    URL.revokeObjectURL(url);

    onQueueDownload({
      id: `ver-${detail.id}-${Date.now()}`,
      kind: 'version',
      title: `Minecraft ${detail.id} Install Plan`,
      subtitle: `Java ${detail.javaVersion.majorVersion} · ${formatBytes(detail.client?.size)}`,
      versionId: detail.id,
      addedAt: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
      status: 'exported',
    });
    setPlanStatus(`Exported nexora-install-${detail.id}.json and added to Downloads.`);
  };

  return (
    <div className="nx-fade-in space-y-5">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
        <div>
          <h1 className="font-display text-2xl font-bold tracking-tight text-white">
            Minecraft Versions
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Official Mojang releases, snapshots, legacy builds, and compatible mod loaders.
          </p>
        </div>
        <button
          type="button"
          onClick={onRefresh}
          disabled={loading}
          className="inline-flex min-h-[40px] items-center gap-2 self-start whitespace-nowrap rounded-xl border border-white/15 bg-[#121629] px-4 py-2 text-xs font-semibold text-slate-100 transition-colors hover:border-purple-400/60 disabled:opacity-50"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
          Refresh Manifest
        </button>
      </div>

      {error && (
        <div className="rounded-xl border border-rose-500/40 bg-rose-950/35 p-4 text-sm text-rose-200">
          {error}
        </div>
      )}

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        {/* Version List */}
        <div className="nx-panel flex flex-col overflow-hidden rounded-2xl lg:col-span-5">
          <div className="space-y-3 border-b border-white/10 p-4">
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-500" />
              <input
                type="text"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Search version (e.g. 1.21, 1.16.5, b1.7.3)"
                className="w-full rounded-xl border border-white/10 bg-[#0B0E1A] py-2 pl-9 pr-3 text-sm text-white placeholder:text-slate-500 focus:border-purple-500 focus:outline-none"
              />
            </div>
            <div className="grid grid-cols-4 gap-1 rounded-xl bg-[#0B0E1A] p-1">
              {([
                ['release', 'Release'],
                ['snapshot', 'Snapshot'],
                ['old', 'Old'],
                ['all', 'All'],
              ] as const).map(([tab, label]) => (
                <button
                  key={tab}
                  type="button"
                  onClick={() => setTypeFilter(tab)}
                  className={`whitespace-nowrap rounded-lg px-2 py-1.5 text-xs font-medium transition-colors ${
                    typeFilter === tab
                      ? 'bg-purple-600 text-white'
                      : 'text-slate-400 hover:text-slate-100'
                  }`}
                >
                  {label}
                </button>
              ))}
            </div>
          </div>

          <div className="max-h-[480px] divide-y divide-white/5 overflow-y-auto">
            {loading && !manifest ? (
              <div className="p-6 text-sm text-slate-400">Loading official Mojang manifest...</div>
            ) : filtered.length === 0 ? (
              <div className="p-6 text-sm text-slate-400">No versions match your filter.</div>
            ) : (
              filtered.map((entry) => {
                const active = selected?.id === entry.id;
                return (
                  <button
                    key={entry.id}
                    type="button"
                    onClick={() => handleSelectEntry(entry)}
                    className={`flex w-full items-center justify-between px-4 py-3 text-left transition-colors ${
                      active
                        ? 'bg-purple-500/15 text-purple-200'
                        : 'text-slate-200 hover:bg-[#191E36]'
                    }`}
                  >
                    <div>
                      <p className="font-mono text-sm font-semibold tabular-nums">{entry.id}</p>
                      <p className="text-xs text-slate-400">
                        {entry.type.replace('_', ' ')} · {entry.releaseTime.slice(0, 10)}
                      </p>
                    </div>
                    <span className="font-mono text-[11px] text-slate-500">
                      {active ? 'Selected' : entry.sha1.slice(0, 7)}
                    </span>
                  </button>
                );
              })
            )}
          </div>
        </div>

        {/* Version Detail Inspector */}
        <div className="nx-panel rounded-2xl p-5 sm:p-6 lg:col-span-7">
          {!selected ? (
            <p className="text-sm text-slate-400">
              Select a Minecraft version to inspect official metadata.
            </p>
          ) : (
            <>
              <div className="flex flex-wrap items-start justify-between gap-4 border-b border-white/10 pb-4">
                <div>
                  <p className="text-xs text-purple-300">
                    Official Mojang Metadata · {selected.type.replace('_', ' ')}
                  </p>
                  <h2 className="mt-1 font-display text-2xl font-bold text-white">
                    Minecraft {selected.id}
                  </h2>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <button
                    type="button"
                    onClick={exportInstallPlan}
                    disabled={!detail}
                    className="nx-play-btn inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl px-3.5 py-1.5 text-xs font-semibold text-white disabled:opacity-40"
                  >
                    <Plus className="h-3.5 w-3.5" />
                    Export &amp; Queue Plan
                  </button>
                  <a
                    href={selected.url}
                    target="_blank"
                    rel="noreferrer"
                    className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl border border-white/15 bg-[#191E36] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-purple-400/50"
                  >
                    Raw JSON
                    <ExternalLink className="h-3.5 w-3.5" />
                  </a>
                </div>
              </div>

              {planStatus && (
                <div className="mt-4 rounded-xl border border-purple-500/35 bg-purple-500/10 px-3.5 py-2.5 text-xs text-purple-200">
                  {planStatus}
                </div>
              )}

              {detailLoading ? (
                <p className="mt-5 text-sm text-slate-400">Fetching version JSON...</p>
              ) : detailError ? (
                <p className="mt-5 text-sm text-rose-300">Error: {detailError}</p>
              ) : detail ? (
                <div className="mt-5 space-y-5">
                  <dl className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                    <div className="rounded-xl bg-[#0B0E1A] p-4">
                      <dt className="text-xs text-slate-400">Required Java Runtime</dt>
                      <dd className="mt-1 font-mono text-lg font-bold tabular-nums text-purple-300">
                        Java {detail.javaVersion.majorVersion}
                      </dd>
                      <dd className="mt-0.5 text-xs text-slate-500">
                        {detail.javaVersion.majorVersion === 21
                          ? 'ARM64 supported · ARMv7 requires caution'
                          : 'ARM64 & ARMv7 supported with JRE'}
                      </dd>
                    </div>
                    <div className="rounded-xl bg-[#0B0E1A] p-4">
                      <dt className="text-xs text-slate-400">Client JAR Size</dt>
                      <dd className="mt-1 font-mono text-lg font-bold tabular-nums text-white">
                        {formatBytes(detail.client?.size)}
                      </dd>
                      <dd className="mt-0.5 text-xs tabular-nums text-slate-500">
                        {detail.libraryCount} libraries · Assets {formatBytes(detail.assetIndex?.totalSize)}
                      </dd>
                    </div>
                  </dl>

                  {detail.client?.sha1 && (
                    <div>
                      <p className="text-xs text-slate-400">Official Client SHA-1 Checksum</p>
                      <div className="mt-1.5 flex items-center gap-2 rounded-xl border border-white/10 bg-[#0B0E1A] px-3 py-2.5">
                        <code className="min-w-0 flex-1 truncate font-mono text-xs text-slate-300">
                          {detail.client.sha1}
                        </code>
                        <button
                          type="button"
                          onClick={() => copySha1(detail.client!.sha1!)}
                          className="shrink-0 text-slate-400 hover:text-purple-300"
                          aria-label="Copy SHA-1 checksum"
                        >
                          {copiedSha ? (
                            <Check className="h-4 w-4 text-purple-300" />
                          ) : (
                            <Copy className="h-4 w-4" />
                          )}
                        </button>
                      </div>
                    </div>
                  )}

                  {/* Official Mod Loaders */}
                  <div className="divide-y divide-white/10 border-t border-white/10">
                    <div className="flex flex-col justify-between gap-1 py-3 sm:flex-row sm:items-center">
                      <div>
                        <p className="text-sm font-semibold text-white">Fabric Loader</p>
                        <p className="text-xs text-slate-500">meta.fabricmc.net</p>
                      </div>
                      <p className="font-mono text-xs text-slate-200">
                        {fabricVersions[0]?.loader?.version
                          ? `Latest ${fabricVersions[0].loader.version}`
                          : 'No build listed'}
                      </p>
                    </div>
                    <div className="flex flex-col justify-between gap-1 py-3 sm:flex-row sm:items-center">
                      <div>
                        <p className="text-sm font-semibold text-white">Quilt Loader</p>
                        <p className="text-xs text-slate-500">meta.quiltmc.org</p>
                      </div>
                      <p className="font-mono text-xs text-slate-200">
                        {quiltVersions[0]?.loader?.version
                          ? `Latest ${quiltVersions[0].loader.version}`
                          : 'No build listed'}
                      </p>
                    </div>
                    <div className="flex flex-col justify-between gap-1 py-3 sm:flex-row sm:items-center">
                      <div>
                        <p className="text-sm font-semibold text-white">Minecraft Forge</p>
                        <p className="text-xs text-slate-500">files.minecraftforge.net</p>
                      </div>
                      <p className="font-mono text-xs text-slate-200">
                        {forgeRec
                          ? `Recommended ${forgeRec}`
                          : forgeLatest
                            ? `Latest ${forgeLatest}`
                            : 'No promo build listed'}
                      </p>
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center justify-between gap-2 border-t border-white/10 pt-3 text-xs text-slate-400">
                    <span>
                      Main class: <code className="text-slate-200">{detail.mainClass ?? '—'}</code>
                    </span>
                    <span className="inline-flex items-center gap-1 text-purple-300">
                      <Download className="h-3.5 w-3.5" />
                      Install on Android via Versions tab
                    </span>
                  </div>
                </div>
              ) : null}
            </>
          )}
        </div>
      </div>
    </div>
  );
}
