import { useMemo, useRef, useState } from 'react';
import {
  Ban,
  CheckCircle2,
  Clock,
  Download,
  History,
  Pause,
  Play,
  RotateCcw,
  ShieldCheck,
  Trash2,
  Upload,
} from 'lucide-react';
import type { DownloadQueueItem } from '../types';
import { formatBytes } from '../utils/storage';

interface DownloadsViewProps {
  items: DownloadQueueItem[];
  onUpdateStatus: (id: string, status: DownloadQueueItem['status']) => void;
  onRemove: (id: string) => void;
  onClearHistory: () => void;
  onClearAll: () => void;
  onBrowseVersions: () => void;
  onBrowseMods: () => void;
}

export function DownloadsView({
  items,
  onUpdateStatus,
  onRemove,
  onClearHistory,
  onClearAll,
  onBrowseVersions,
  onBrowseMods,
}: DownloadsViewProps) {
  const [tab, setTab] = useState<'active' | 'history'>('active');
  const [hashAlgo, setHashAlgo] = useState<'SHA-256' | 'SHA-1'>('SHA-256');
  const [expectedHash, setExpectedHash] = useState('');
  const [verifyState, setVerifyState] = useState<{
    filename: string;
    sizeBytes: number;
    actual: string;
    match: boolean | null;
    error?: string;
  } | null>(null);
  const [verifying, setVerifying] = useState(false);
  const verifyInputRef = useRef<HTMLInputElement | null>(null);

  const handleVerifyFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setVerifying(true);
    try {
      const buffer = await file.arrayBuffer();
      const digest = await crypto.subtle.digest(hashAlgo, buffer);
      const actual = Array.from(new Uint8Array(digest))
        .map((b) => b.toString(16).padStart(2, '0'))
        .join('');
      const cleanExpected = expectedHash.trim().toLowerCase();
      setVerifyState({
        filename: file.name,
        sizeBytes: file.size,
        actual,
        match: cleanExpected ? actual === cleanExpected : null,
      });
    } catch (err) {
      setVerifyState({
        filename: file.name,
        sizeBytes: file.size,
        actual: '',
        match: false,
        error: err instanceof Error ? err.message : String(err),
      });
    } finally {
      setVerifying(false);
      e.target.value = '';
    }
  };

  const activeItems = useMemo(
    () => items.filter((i) => i.status === 'queued' || i.status === 'paused' || i.status === 'failed'),
    [items]
  );
  const historyItems = useMemo(
    () =>
      items.filter(
        (i) => i.status === 'ready' || i.status === 'exported' || i.status === 'cancelled'
      ),
    [items]
  );

  const visible = tab === 'active' ? (activeItems.length > 0 ? activeItems : []) : historyItems;

  return (
    <div className="nx-fade-in space-y-4">
      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-end">
        <div>
          <h1 className="font-display text-2xl font-extrabold tracking-tight text-white">
            Download <span className="text-[var(--nx-accent-bright)]">Manager</span>
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Track Mojang install plans, Modrinth files, and component reports queued on this device.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="flex items-center gap-1 rounded-xl border border-white/12 bg-white/[0.04] p-1">
            <button
              type="button"
              onClick={() => setTab('active')}
              className={`inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                tab === 'active' ? 'bg-[var(--nx-accent)] text-white' : 'text-slate-400 hover:text-white'
              }`}
            >
              <Download className="h-3.5 w-3.5" />
              Queue ({activeItems.length})
            </button>
            <button
              type="button"
              onClick={() => setTab('history')}
              className={`inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                tab === 'history' ? 'bg-[var(--nx-accent)] text-white' : 'text-slate-400 hover:text-white'
              }`}
            >
              <History className="h-3.5 w-3.5" />
              History ({historyItems.length})
            </button>
          </div>

          {items.length > 0 && (
            <button
              type="button"
              onClick={tab === 'history' ? onClearHistory : onClearAll}
              className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl border border-white/15 bg-[#111528] px-3.5 py-1.5 text-xs font-semibold text-slate-200 hover:border-rose-400/60 hover:text-rose-200"
            >
              <Trash2 className="h-3.5 w-3.5" />
              {tab === 'history' ? 'Clear History' : 'Clear All'}
            </button>
          )}
        </div>
      </div>

      {/* Summary Strip */}
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
        <div className="nx-panel rounded-2xl p-4">
          <p className="text-[11px] text-slate-400">Active / Paused</p>
          <p className="mt-1 font-mono text-xl font-bold nx-tabular text-white">
            {activeItems.length}
          </p>
        </div>
        <div className="nx-panel rounded-2xl p-4">
          <p className="text-[11px] text-slate-400">Completed / Ready</p>
          <p className="mt-1 font-mono text-xl font-bold nx-tabular text-emerald-400">
            {historyItems.filter((i) => i.status === 'ready' || i.status === 'exported').length}
          </p>
        </div>
        <div className="nx-panel rounded-2xl p-4">
          <p className="text-[11px] text-slate-400">Cancelled</p>
          <p className="mt-1 font-mono text-xl font-bold nx-tabular text-amber-300">
            {historyItems.filter((i) => i.status === 'cancelled').length}
          </p>
        </div>
        <div className="nx-panel rounded-2xl p-4">
          <p className="text-[11px] text-slate-400">Known Total Size</p>
          <p className="mt-1 font-mono text-xl font-bold nx-tabular text-purple-300">
            {formatBytes(items.reduce((acc, i) => acc + (i.sizeBytes || 0), 0))}
          </p>
        </div>
      </div>

      {/* Real SHA-1 / SHA-256 File Integrity Verifier */}
      <section className="nx-panel rounded-2xl p-4">
        <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
          <div>
            <h2 className="inline-flex items-center gap-2 font-display text-sm font-bold text-white">
              <ShieldCheck className="h-4 w-4 text-purple-400" />
              Verify File Integrity ({hashAlgo})
            </h2>
            <p className="mt-0.5 text-[11px] text-slate-400">
              Computes real cryptographic hashes locally via Web Crypto API. Never uploads your file.
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <select
              value={hashAlgo}
              onChange={(e) => setHashAlgo(e.target.value as 'SHA-256' | 'SHA-1')}
              className="nx-input rounded-lg px-2.5 py-1.5 font-mono text-xs"
            >
              <option value="SHA-256">SHA-256</option>
              <option value="SHA-1">SHA-1</option>
            </select>
            <input
              type="text"
              value={expectedHash}
              onChange={(e) => setExpectedHash(e.target.value)}
              placeholder="Expected hash (optional)"
              className="nx-input w-56 rounded-lg px-3 py-1.5 font-mono text-xs"
            />
            <input
              ref={verifyInputRef}
              type="file"
              onChange={handleVerifyFile}
              className="hidden"
            />
            <button
              type="button"
              disabled={verifying}
              onClick={() => verifyInputRef.current?.click()}
              className="inline-flex min-h-[34px] items-center gap-1.5 whitespace-nowrap rounded-lg border border-purple-500/45 bg-purple-500/15 px-3 py-1.5 text-xs font-semibold text-purple-200 hover:bg-purple-500/25 disabled:opacity-50"
            >
              <Upload className="h-3.5 w-3.5" />
              {verifying ? 'Hashing...' : 'Select File'}
            </button>
          </div>
        </div>
        {verifyState && (
          <div
            className={`mt-3 rounded-xl border px-3.5 py-2.5 font-mono text-[11px] ${
              verifyState.match === true
                ? 'border-emerald-500/40 bg-emerald-950/35 text-emerald-200'
                : verifyState.match === false
                  ? 'border-rose-500/40 bg-rose-950/35 text-rose-200'
                  : 'border-white/10 bg-[#0b0e1e] text-slate-300'
            }`}
          >
            <p className="font-semibold">
              {verifyState.filename} ({formatBytes(verifyState.sizeBytes)}) —{' '}
              {verifyState.error
                ? `ERROR: ${verifyState.error}`
                : verifyState.match === true
                  ? 'MATCH'
                  : verifyState.match === false
                    ? 'MISMATCH'
                    : `${hashAlgo} COMPUTED`}
            </p>
            {verifyState.actual && (
              <p className="mt-1 break-all text-slate-300">{verifyState.actual}</p>
            )}
          </div>
        )}
      </section>

      {visible.length === 0 ? (
        <div className="nx-panel flex flex-col items-center justify-center rounded-2xl p-10 text-center">
          <span className="flex h-12 w-12 items-center justify-center rounded-2xl bg-purple-500/15 text-purple-300">
            {tab === 'history' ? <History className="h-5 w-5" /> : <Download className="h-5 w-5" />}
          </span>
          <h2 className="mt-4 font-display text-base font-bold text-white">
            {tab === 'history' ? 'No download history yet' : 'No active items in queue'}
          </h2>
          <p className="mt-1 max-w-md text-xs leading-relaxed text-slate-400">
            {tab === 'active' && historyItems.length > 0
              ? `You have ${historyItems.length} completed/ready item(s) inside the History tab.`
              : 'Select a Minecraft version to export an install plan or choose files from Mods, Resource Packs, and Shaders.'}
          </p>
          <div className="mt-5 flex flex-wrap justify-center gap-2.5">
            {tab === 'active' && historyItems.length > 0 && (
              <button
                type="button"
                onClick={() => setTab('history')}
                className="inline-flex min-h-[40px] items-center gap-2 rounded-xl border border-purple-500/45 bg-purple-500/15 px-4 py-2 text-xs font-semibold text-purple-200 hover:bg-purple-500/25"
              >
                View History ({historyItems.length})
              </button>
            )}
            <button
              type="button"
              onClick={onBrowseVersions}
              className="nx-play-btn inline-flex min-h-[40px] items-center gap-2 rounded-xl px-4 py-2 text-xs font-bold text-white"
            >
              Browse Versions
            </button>
            <button
              type="button"
              onClick={onBrowseMods}
              className="inline-flex min-h-[40px] items-center gap-2 rounded-xl border border-white/15 bg-[#151a31] px-4 py-2 text-xs font-medium text-slate-200 hover:border-purple-400/50"
            >
              Explore Modrinth
            </button>
          </div>
        </div>
      ) : (
        <div className="nx-panel divide-y divide-white/[0.07] overflow-hidden rounded-2xl">
          {visible.map((item) => {
            const pct = typeof item.progress === 'number' ? item.progress : item.status === 'ready' || item.status === 'exported' ? 100 : 0;
            const statusTone =
              item.status === 'ready' || item.status === 'exported'
                ? 'text-emerald-300'
                : item.status === 'paused'
                  ? 'text-amber-300'
                  : item.status === 'cancelled' || item.status === 'failed'
                    ? 'text-rose-300'
                    : 'text-purple-300';

            return (
              <div key={item.id} className="p-4 sm:p-5">
                <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
                  <div className="min-w-0 flex-1">
                    <p className="truncate font-display text-sm font-bold text-white">
                      {item.title}
                    </p>
                    <p className="mt-0.5 text-xs text-slate-300/85">
                      {item.kind} · {item.subtitle} ·{' '}
                      <span className="font-mono nx-tabular">{item.addedAt}</span>
                      {typeof item.speedBps === 'number' && item.speedBps > 0 && (
                        <> · <span className="font-mono nx-tabular text-sky-300">{formatBytes(item.speedBps)}/s</span></>
                      )}
                      {typeof item.etaSeconds === 'number' && item.etaSeconds > 0 && (
                        <> · <span className="font-mono nx-tabular text-slate-300">ETA {item.etaSeconds}s</span></>
                      )}
                      {typeof item.sizeBytes === 'number' && item.sizeBytes > 0 && (
                        <> · <span className="font-mono nx-tabular text-slate-400">
                          {typeof item.downloadedBytes === 'number' ? `${formatBytes(item.downloadedBytes)} / ` : ''}
                          {formatBytes(item.sizeBytes)}
                        </span></>
                      )}
                    </p>
                    {item.errorLog && (
                      <p className="mt-1.5 rounded-lg border border-rose-500/30 bg-rose-500/10 px-2.5 py-1 font-mono text-[11px] text-rose-200">
                        {item.errorLog}
                      </p>
                    )}
                    <div className="mt-2.5 flex items-center gap-3">
                      <div className="h-1.5 flex-1 overflow-hidden rounded-full bg-white/[0.08]">
                        <div
                          className={`h-full rounded-full transition-all duration-200 ${
                            item.status === 'cancelled' || item.status === 'failed'
                              ? 'bg-rose-500'
                              : item.status === 'paused'
                                ? 'bg-amber-400'
                                : 'bg-gradient-to-r from-[var(--nx-accent-deep)] to-[var(--nx-accent-bright)]'
                          }`}
                          style={{ width: `${pct}%` }}
                        />
                      </div>
                      <span className="w-10 shrink-0 text-right font-mono text-[11px] nx-tabular text-slate-300">
                        {pct}%
                      </span>
                    </div>
                  </div>

                  <div className="flex shrink-0 flex-wrap items-center gap-1.5">
                    <span className={`inline-flex items-center gap-1 pr-2 font-mono text-[11px] font-semibold ${statusTone}`}>
                      {item.status === 'ready' || item.status === 'exported' ? (
                        <CheckCircle2 className="h-3.5 w-3.5" />
                      ) : item.status === 'paused' ? (
                        <Pause className="h-3.5 w-3.5" />
                      ) : item.status === 'cancelled' ? (
                        <Ban className="h-3.5 w-3.5" />
                      ) : (
                        <Clock className="h-3.5 w-3.5" />
                      )}
                      {item.status}
                    </span>

                    {item.status === 'queued' && (
                      <button
                        type="button"
                        onClick={() => onUpdateStatus(item.id, 'paused')}
                        title="Pause"
                        className="inline-flex h-8 w-8 items-center justify-center rounded-lg border border-white/10 text-slate-300 hover:border-amber-400/50 hover:text-amber-200"
                      >
                        <Pause className="h-3.5 w-3.5" />
                      </button>
                    )}

                    {item.status === 'paused' && (
                      <button
                        type="button"
                        onClick={() => onUpdateStatus(item.id, 'ready')}
                        title="Resume"
                        className="inline-flex h-8 w-8 items-center justify-center rounded-lg border border-white/10 text-slate-300 hover:border-emerald-400/50 hover:text-emerald-200"
                      >
                        <Play className="h-3.5 w-3.5" />
                      </button>
                    )}

                    {(item.status === 'cancelled' || item.status === 'failed') && (
                      <button
                        type="button"
                        onClick={() => onUpdateStatus(item.id, 'queued')}
                        title="Retry"
                        className="inline-flex h-8 w-8 items-center justify-center rounded-lg border border-white/10 text-slate-300 hover:border-purple-400/50 hover:text-purple-200"
                      >
                        <RotateCcw className="h-3.5 w-3.5" />
                      </button>
                    )}

                    {(item.status === 'queued' || item.status === 'paused') && (
                      <button
                        type="button"
                        onClick={() => onUpdateStatus(item.id, 'cancelled')}
                        title="Cancel"
                        className="inline-flex h-8 w-8 items-center justify-center rounded-lg border border-white/10 text-slate-300 hover:border-rose-400/50 hover:text-rose-300"
                      >
                        <Ban className="h-3.5 w-3.5" />
                      </button>
                    )}

                    {item.url && (
                      <a
                        href={item.url}
                        target="_blank"
                        rel="noreferrer"
                        className="inline-flex min-h-[32px] items-center gap-1.5 rounded-lg border border-purple-500/40 bg-purple-500/15 px-3 py-1 text-xs font-semibold text-purple-200 hover:bg-purple-500/25"
                      >
                        <Download className="h-3.5 w-3.5" />
                        File
                      </a>
                    )}

                    <button
                      type="button"
                      onClick={() => onRemove(item.id)}
                      aria-label="Remove item"
                      className="inline-flex h-8 w-8 items-center justify-center rounded-lg border border-white/10 text-slate-400 hover:border-rose-400/50 hover:text-rose-300"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}
