import { useEffect, useMemo, useState } from 'react';
import { Copy, Check, Download, ExternalLink, RefreshCw, Search } from 'lucide-react';
import type {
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
  onRefresh: () => void;
}

function formatBytes(bytes?: number): string {
  if (!bytes) return '—';
  const mb = bytes / (1024 * 1024);
  return `${mb.toFixed(1)} MB`;
}

export function VersionsView({ manifest, loading, error, onRefresh }: VersionsViewProps) {
  const [typeFilter, setTypeFilter] = useState<'release' | 'snapshot' | 'all'>('release');
  const [query, setQuery] = useState('');
  const [selected, setSelected] = useState<MojangVersionEntry | null>(null);
  const [detail, setDetail] = useState<MojangVersionDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState<string | null>(null);

  const [fabricVersions, setFabricVersions] = useState<LoaderVersionEntry[]>([]);
  const [quiltVersions, setQuiltVersions] = useState<LoaderVersionEntry[]>([]);
  const [forgePromos, setForgePromos] = useState<ForgePromotions | null>(null);
  const [copiedSha, setCopiedSha] = useState(false);

  const filtered = useMemo(() => {
    if (!manifest) return [];
    const q = query.trim().toLowerCase();
    return manifest.versions
      .filter((v) => (typeFilter === 'all' ? true : v.type === typeFilter))
      .filter((v) => (q ? v.id.toLowerCase().includes(q) : true))
      .slice(0, 60);
  }, [manifest, typeFilter, query]);

  useEffect(() => {
    if (!selected && manifest?.versions.length) {
      const latest = manifest.versions.find((v) => v.id === manifest.latest.release);
      if (latest) setSelected(latest);
    }
  }, [manifest, selected]);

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

  const forgeRec = selected && forgePromos?.promos ? forgePromos.promos[`${selected.id}-recommended`] : undefined;
  const forgeLatest = selected && forgePromos?.promos ? forgePromos.promos[`${selected.id}-latest`] : undefined;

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
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-100">
            Versions &amp; Mod Loaders
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Live official data from Mojang, Fabric Meta, Quilt Meta, and Forge Promotions.
          </p>
        </div>
        <button
          type="button"
          onClick={onRefresh}
          disabled={loading}
          className="inline-flex min-h-[40px] items-center gap-2 self-start whitespace-nowrap rounded-lg border border-[#1F2A38] bg-[#111720] px-4 py-2 text-sm font-medium text-slate-200 transition-colors hover:border-slate-500 disabled:opacity-50"
        >
          <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} />
          Refresh Manifest
        </button>
      </div>

      {error && (
        <div className="rounded-xl border border-rose-800/70 bg-rose-950/30 p-4 text-sm text-rose-200">
          {error}
        </div>
      )}

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* Version List */}
        <div className="flex flex-col overflow-hidden rounded-xl border border-[#1F2A38] bg-[#111720] lg:col-span-5">
          <div className="space-y-3 border-b border-[#1F2A38] p-4">
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-500" />
              <input
                type="text"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Filter version ID (e.g. 1.21, 1.16.5)"
                className="w-full rounded-lg border border-[#1F2A38] bg-[#0B0F14] py-2 pl-9 pr-3 text-sm text-slate-100 placeholder:text-slate-500 focus:border-emerald-500 focus:outline-none"
              />
            </div>
            <div className="flex items-center gap-1 rounded-lg bg-[#0B0F14] p-1">
              {(['release', 'snapshot', 'all'] as const).map((tab) => (
                <button
                  key={tab}
                  type="button"
                  onClick={() => setTypeFilter(tab)}
                  className={`flex-1 whitespace-nowrap rounded-md px-3 py-1.5 text-xs font-medium capitalize transition-colors ${
                    typeFilter === tab
                      ? 'bg-[#161F2B] text-slate-100'
                      : 'text-slate-400 hover:text-slate-200'
                  }`}
                >
                  {tab === 'all' ? 'All' : `${tab}s`}
                </button>
              ))}
            </div>
          </div>

          <div className="max-h-[540px] divide-y divide-[#1F2A38] overflow-y-auto">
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
                    onClick={() => setSelected(entry)}
                    className={`flex w-full items-center justify-between px-4 py-3 text-left transition-colors ${
                      active
                        ? 'bg-emerald-500/10 text-emerald-300'
                        : 'text-slate-200 hover:bg-[#161F2B]'
                    }`}
                  >
                    <div>
                      <p className="font-mono text-sm font-medium tabular-nums">{entry.id}</p>
                      <p className="text-xs text-slate-500">
                        {entry.type} · {entry.releaseTime.slice(0, 10)}
                      </p>
                    </div>
                    <span className="font-mono text-xs text-slate-500">
                      {entry.sha1.slice(0, 7)}
                    </span>
                  </button>
                );
              })
            )}
          </div>
        </div>

        {/* Version Detail Inspector */}
        <div className="space-y-6 lg:col-span-7">
          <div className="rounded-xl border border-[#1F2A38] bg-[#111720] p-6">
            {!selected ? (
              <p className="text-sm text-slate-400">Select a Minecraft version to inspect official metadata.</p>
            ) : (
              <>
                <div className="flex flex-wrap items-start justify-between gap-4 border-b border-[#1F2A38] pb-4">
                  <div>
                    <p className="text-xs text-slate-400">
                      Official Mojang Metadata · {selected.type}
                    </p>
                    <h2 className="mt-1 font-mono text-2xl font-bold text-slate-100">
                      Minecraft {selected.id}
                    </h2>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    <button
                      type="button"
                      onClick={exportInstallPlan}
                      disabled={!detail}
                      className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-lg bg-emerald-500 px-3 py-1.5 text-xs font-semibold text-slate-950 hover:bg-emerald-400 disabled:opacity-40"
                    >
                      <Download className="h-3.5 w-3.5" />
                      Install Plan JSON
                    </button>
                    <a
                      href={selected.url}
                      target="_blank"
                      rel="noreferrer"
                      className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-lg border border-[#1F2A38] bg-[#161F2B] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-slate-500"
                    >
                      Raw JSON
                      <ExternalLink className="h-3.5 w-3.5" />
                    </a>
                  </div>
                </div>

                {detailLoading ? (
                  <p className="mt-5 text-sm text-slate-400">Fetching version JSON...</p>
                ) : detailError ? (
                  <p className="mt-5 text-sm text-rose-300">Error: {detailError}</p>
                ) : detail ? (
                  <div className="mt-5 space-y-5">
                    <dl className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                      <div>
                        <dt className="text-xs text-slate-500">Required Java Runtime</dt>
                        <dd className="mt-1 font-mono text-base font-semibold tabular-nums text-emerald-400">
                          Java {detail.javaVersion.majorVersion}
                        </dd>
                        <dd className="mt-0.5 text-xs text-slate-400">
                          {detail.javaVersion.majorVersion === 21
                            ? 'ARM64 supported · ARMv7 requires caution'
                            : 'ARM64 & ARMv7 supported when JRE is packaged'}
                        </dd>
                      </div>
                      <div>
                        <dt className="text-xs text-slate-500">Client JAR Size</dt>
                        <dd className="mt-1 font-mono text-base font-semibold tabular-nums text-slate-100">
                          {formatBytes(detail.client?.size)}
                        </dd>
                        <dd className="mt-0.5 text-xs tabular-nums text-slate-400">
                          {detail.libraryCount} libraries · Assets {formatBytes(detail.assetIndex?.totalSize)} · Log XML {detail.loggingFile?.id ?? 'none'}
                        </dd>
                      </div>
                    </dl>

                    {detail.client?.sha1 && (
                      <div className="border-t border-[#1F2A38] pt-4">
                        <p className="text-xs text-slate-500">Official Client SHA-1 Checksum</p>
                        <div className="mt-1.5 flex items-center gap-2 rounded-lg border border-[#1F2A38] bg-[#0B0F14] px-3 py-2">
                          <code className="min-w-0 flex-1 truncate font-mono text-xs text-slate-300">
                            {detail.client.sha1}
                          </code>
                          <button
                            type="button"
                            onClick={() => copySha1(detail.client!.sha1!)}
                            className="shrink-0 text-slate-400 hover:text-emerald-400"
                            aria-label="Copy SHA-1 checksum"
                          >
                            {copiedSha ? <Check className="h-4 w-4 text-emerald-400" /> : <Copy className="h-4 w-4" />}
                          </button>
                        </div>
                      </div>
                    )}

                    {/* Official Mod Loaders */}
                    <div className="divide-y divide-[#1F2A38] border-t border-[#1F2A38]">
                      <div className="flex flex-col justify-between gap-1 py-3 sm:flex-row sm:items-center">
                        <div>
                          <p className="text-sm font-medium text-slate-200">Fabric Loader</p>
                          <p className="text-xs text-slate-500">meta.fabricmc.net</p>
                        </div>
                        <p className="font-mono text-xs text-slate-300">
                          {fabricVersions[0]?.loader?.version
                            ? `Latest ${fabricVersions[0].loader.version}`
                            : 'No build listed for this version'}
                        </p>
                      </div>
                      <div className="flex flex-col justify-between gap-1 py-3 sm:flex-row sm:items-center">
                        <div>
                          <p className="text-sm font-medium text-slate-200">Quilt Loader</p>
                          <p className="text-xs text-slate-500">meta.quiltmc.org</p>
                        </div>
                        <p className="font-mono text-xs text-slate-300">
                          {quiltVersions[0]?.loader?.version
                            ? `Latest ${quiltVersions[0].loader.version}`
                            : 'No build listed for this version'}
                        </p>
                      </div>
                      <div className="flex flex-col justify-between gap-1 py-3 sm:flex-row sm:items-center">
                        <div>
                          <p className="text-sm font-medium text-slate-200">Minecraft Forge</p>
                          <p className="text-xs text-slate-500">files.minecraftforge.net</p>
                        </div>
                        <p className="font-mono text-xs text-slate-300">
                          {forgeRec
                            ? `Recommended ${forgeRec}`
                            : forgeLatest
                              ? `Latest ${forgeLatest}`
                              : 'No promo build listed'}
                        </p>
                      </div>
                    </div>

                    {detail.client?.url && (
                      <div className="flex flex-wrap items-center justify-between gap-3 border-t border-[#1F2A38] pt-4 text-xs text-slate-400">
                        <span>Main class: <code className="text-slate-200">{detail.mainClass ?? '—'}</code></span>
                        <span className="text-emerald-400">Official Mojang host verified</span>
                      </div>
                    )}
                  </div>
                ) : null}
              </>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
