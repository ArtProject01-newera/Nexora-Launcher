import { useEffect, useState } from 'react';
import { Check, Copy, Download } from 'lucide-react';
import type { ProjectFileEntry } from '../types';

interface SourceBrowserViewProps {
  files: ProjectFileEntry[];
  onExportZip: () => void;
}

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
    <div className="space-y-6">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-100">
            Android Source &amp; GitHub Actions
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Browse every real Java, XML, Gradle, audit, and CI workflow file generated on disk.
          </p>
        </div>
        <button
          type="button"
          onClick={onExportZip}
          className="inline-flex min-h-[40px] items-center gap-2 self-start whitespace-nowrap rounded-lg bg-emerald-500 px-4 py-2 text-sm font-semibold text-slate-950 transition-colors hover:bg-emerald-400"
        >
          <Download className="h-4 w-4" />
          Download Full ZIP
        </button>
      </div>

      <div className="flex flex-wrap items-center gap-1 rounded-lg bg-[#111720] p-1 border border-[#1F2A38]">
        {categories.map((cat) => (
          <button
            key={cat}
            type="button"
            onClick={() => setCategoryFilter(cat)}
            className={`whitespace-nowrap rounded-md px-3 py-1.5 text-xs font-medium transition-colors ${
              categoryFilter === cat
                ? 'bg-[#161F2B] text-slate-100'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            {cat}
          </button>
        ))}
      </div>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        <div className="max-h-[600px] divide-y divide-[#1F2A38] overflow-y-auto rounded-xl border border-[#1F2A38] bg-[#111720] lg:col-span-4">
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
                    ? 'bg-emerald-500/10 text-emerald-300'
                    : 'text-slate-200 hover:bg-[#161F2B]'
                }`}
              >
                <p className="truncate font-mono text-xs font-medium">{shortName}</p>
                <p className="mt-0.5 truncate text-[11px] tabular-nums text-slate-500">
                  {file.category} · {(file.size / 1024).toFixed(1)} KB
                </p>
              </button>
            );
          })}
        </div>

        <div className="flex min-w-0 flex-col overflow-hidden rounded-xl border border-[#1F2A38] bg-[#0B0F14] lg:col-span-8">
          <div className="flex items-center justify-between gap-4 border-b border-[#1F2A38] bg-[#111720] px-4 py-3">
            <code className="min-w-0 truncate font-mono text-xs text-slate-300">
              {selectedPath || 'Select a file'}
            </code>
            <button
              type="button"
              onClick={copyFile}
              disabled={!content}
              className="inline-flex shrink-0 items-center gap-1.5 whitespace-nowrap rounded-md border border-[#1F2A38] bg-[#161F2B] px-2.5 py-1 text-xs font-medium text-slate-200 hover:border-slate-500 disabled:opacity-40"
            >
              {copied ? <Check className="h-3.5 w-3.5 text-emerald-400" /> : <Copy className="h-3.5 w-3.5" />}
              {copied ? 'Copied' : 'Copy'}
            </button>
          </div>
          <pre className="max-h-[550px] overflow-auto p-4 font-mono text-xs leading-relaxed text-slate-200">
            {loading ? 'Loading file...' : content}
          </pre>
        </div>
      </div>
    </div>
  );
}
