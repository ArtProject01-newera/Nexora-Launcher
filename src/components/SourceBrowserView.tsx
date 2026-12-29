import { useEffect, useState } from 'react';
import { Check, Copy, Download, Folder } from 'lucide-react';
import type { ProjectFileEntry } from '../types';

interface SourceBrowserViewProps {
  files: ProjectFileEntry[];
  onExportZip: () => void;
}

const SCOPED_DIRS = [
  'versions',
  'libraries',
  'assets',
  'mods',
  'resourcepacks',
  'shaderpacks',
  'screenshots',
  'logs',
  'crash-reports',
  'nexora_controls',
];

export function SourceBrowserView({ files, onExportZip }: SourceBrowserViewProps) {
  const [selectedPath, setSelectedPath] = useState<string>('');
  const [content, setContent] = useState<string>('');
  const [loading, setLoading] = useState(false);
  const [copied, setCopied] = useState(false);
  const [categoryFilter, setCategoryFilter] = useState<string>('All');

  const categories = ['All', ...Array.from(new Set(files.map((f) => f.category)))];
  const visibleFiles =
    categoryFilter === 'All' ? files : files.filter((f) => f.category === categoryFilter);

  useEffect(() => {
    if (!selectedPath && files.length > 0) {
      const preferred = files.find((f) => f.path.endsWith('MainActivity.java')) ?? files[0];
      setSelectedPath(preferred.path);
    }
  }, [files, selectedPath]);

  useEffect(() => {
    if (!selectedPath) return;
    let cancelled = false;
    setLoading(true);
    fetch(`/api/project/file?path=${encodeURIComponent(selectedPath)}`)
      .then((r) => (r.ok ? r.json() : Promise.reject(new Error(`HTTP ${r.status}`))))
      .then((data: { content: string }) => {
        if (!cancelled) setContent(data.content);
      })
      .catch(() => {
        if (!cancelled) setContent('// Unable to read file content.');
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [selectedPath]);

  const copyFile = () => {
    navigator.clipboard.writeText(content);
    setCopied(true);
    setTimeout(() => setCopied(false), 1800);
  };

  return (
    <div className="nx-fade-in space-y-5">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
        <div>
          <h1 className="font-display text-2xl font-bold tracking-tight text-white">Files</h1>
          <p className="mt-1 text-sm text-slate-400">
            Android scoped storage layout plus complete Java, XML, Gradle, and CI source browser.
          </p>
        </div>
        <button
          type="button"
          onClick={onExportZip}
          className="nx-play-btn inline-flex min-h-[40px] items-center gap-2 self-start whitespace-nowrap rounded-xl px-4 py-2 text-xs font-semibold text-white"
        >
          <Download className="h-4 w-4" />
          Export Android ZIP
        </button>
      </div>

      {/* Android Scoped Storage Directories */}
      <div className="nx-panel grid grid-cols-2 gap-2.5 rounded-2xl p-4 sm:grid-cols-5">
        {SCOPED_DIRS.map((dir) => (
          <div
            key={dir}
            className="flex items-center gap-2.5 rounded-xl border border-white/5 bg-[#0B0E1A] px-3 py-2.5"
          >
            <Folder className="h-4 w-4 shrink-0 text-purple-400" />
            <span className="truncate font-mono text-xs text-slate-200">{dir}</span>
          </div>
        ))}
      </div>

      {/* Category Filter */}
      <div className="nx-panel flex flex-wrap items-center gap-1 rounded-2xl p-1.5">
        {categories.map((cat) => (
          <button
            key={cat}
            type="button"
            onClick={() => setCategoryFilter(cat)}
            className={`whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-medium transition-colors ${
              categoryFilter === cat
                ? 'bg-purple-600 text-white'
                : 'text-slate-400 hover:text-white'
            }`}
          >
            {cat}
          </button>
        ))}
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div className="nx-panel max-h-[520px] divide-y divide-white/5 overflow-y-auto rounded-2xl lg:col-span-4">
          {visibleFiles.map((file) => {
            const active = file.path === selectedPath;
            const shortName = file.path.split('/').pop() ?? file.path;
            return (
              <button
                key={file.path}
                type="button"
                onClick={() => setSelectedPath(file.path)}
                className={`block w-full px-4 py-3 text-left transition-colors ${
                  active
                    ? 'bg-purple-500/15 text-purple-200'
                    : 'text-slate-200 hover:bg-[#191E36]'
                }`}
              >
                <p className="truncate font-mono text-xs font-semibold">{shortName}</p>
                <p className="mt-0.5 truncate text-[11px] tabular-nums text-slate-500">
                  {file.category} · {(file.size / 1024).toFixed(1)} KB
                </p>
              </button>
            );
          })}
        </div>

        <div className="flex min-w-0 flex-col overflow-hidden rounded-2xl border border-white/10 bg-[#0B0E1A] lg:col-span-8">
          <div className="flex items-center justify-between gap-4 border-b border-white/10 bg-[#121629] px-4 py-3">
            <code className="min-w-0 truncate font-mono text-xs text-slate-300">
              {selectedPath || 'Select a file'}
            </code>
            <button
              type="button"
              onClick={copyFile}
              disabled={!content}
              className="inline-flex shrink-0 items-center gap-1.5 whitespace-nowrap rounded-lg border border-white/15 bg-[#191E36] px-2.5 py-1 text-xs font-medium text-slate-200 hover:border-purple-400/50 disabled:opacity-40"
            >
              {copied ? (
                <Check className="h-3.5 w-3.5 text-purple-300" />
              ) : (
                <Copy className="h-3.5 w-3.5" />
              )}
              {copied ? 'Copied' : 'Copy'}
            </button>
          </div>
          <pre className="max-h-[470px] overflow-auto p-4 font-mono text-xs leading-relaxed text-slate-200">
            {loading ? 'Loading file...' : content}
          </pre>
        </div>
      </div>
    </div>
  );
}
