import { CheckCircle2, Download, Trash2 } from 'lucide-react';
import type { DownloadQueueItem } from '../types';

interface DownloadsViewProps {
  items: DownloadQueueItem[];
  onRemove: (id: string) => void;
  onClearAll: () => void;
  onBrowseVersions: () => void;
  onBrowseMods: () => void;
}

export function DownloadsView({
  items,
  onRemove,
  onClearAll,
  onBrowseVersions,
  onBrowseMods,
}: DownloadsViewProps) {
  return (
    <div className="nx-fade-in space-y-5">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="font-display text-2xl font-bold tracking-tight text-white">Downloads</h1>
          <p className="mt-1 text-sm text-slate-400">
            Track official Mojang install plans and Modrinth files queued during this session.
          </p>
        </div>
        {items.length > 0 && (
          <button
            type="button"
            onClick={onClearAll}
            className="inline-flex min-h-[38px] items-center gap-2 whitespace-nowrap rounded-xl border border-white/15 bg-[#15192E] px-3.5 py-1.5 text-xs font-medium text-slate-200 hover:border-rose-400/60 hover:text-rose-200"
          >
            <Trash2 className="h-3.5 w-3.5" />
            Clear Queue
          </button>
        )}
      </div>

      {items.length === 0 ? (
        <div className="nx-panel flex flex-col items-center justify-center rounded-2xl p-10 text-center">
          <span className="flex h-12 w-12 items-center justify-center rounded-2xl bg-purple-500/15 text-purple-300">
            <Download className="h-5 w-5" />
          </span>
          <h2 className="mt-4 font-display text-base font-bold text-white">No active downloads</h2>
          <p className="mt-1 max-w-md text-xs leading-relaxed text-slate-400">
            Select a Minecraft version to export its official Mojang install plan or pick files from
            Mods, Resource Packs, and Shaders to add them here.
          </p>
          <div className="mt-5 flex flex-wrap justify-center gap-2.5">
            <button
              type="button"
              onClick={onBrowseVersions}
              className="nx-play-btn inline-flex min-h-[40px] items-center gap-2 rounded-xl px-4 py-2 text-xs font-semibold text-white"
            >
              Browse Versions
            </button>
            <button
              type="button"
              onClick={onBrowseMods}
              className="inline-flex min-h-[40px] items-center gap-2 rounded-xl border border-white/15 bg-[#15192E] px-4 py-2 text-xs font-medium text-slate-200 hover:border-purple-400/50"
            >
              Explore Modrinth
            </button>
          </div>
        </div>
      ) : (
        <div className="nx-panel divide-y divide-white/10 overflow-hidden rounded-2xl">
          {items.map((item) => (
            <div
              key={item.id}
              className="flex flex-col justify-between gap-3 p-4 sm:flex-row sm:items-center"
            >
              <div className="min-w-0">
                <p className="truncate font-display text-sm font-semibold text-white">
                  {item.title}
                </p>
                <p className="mt-0.5 text-xs text-slate-400">
                  {item.kind} · {item.subtitle} · {item.addedAt}
                </p>
              </div>
              <div className="flex shrink-0 items-center gap-2">
                <span className="inline-flex items-center gap-1.5 text-xs font-medium text-purple-300">
                  <CheckCircle2 className="h-3.5 w-3.5" />
                  {item.status === 'exported' ? 'Exported' : 'Ready'}
                </span>
                {item.url && (
                  <a
                    href={item.url}
                    target="_blank"
                    rel="noreferrer"
                    className="inline-flex min-h-[34px] items-center gap-1.5 rounded-lg border border-purple-500/40 bg-purple-500/15 px-3 py-1 text-xs font-semibold text-purple-200 hover:bg-purple-500/25"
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
          ))}
        </div>
      )}
    </div>
  );
}
