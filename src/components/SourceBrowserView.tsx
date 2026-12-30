import { useEffect, useMemo, useRef, useState } from 'react';
import JSZip from 'jszip';
import {
  Check,
  ChevronRight,
  Code2,
  Copy,
  Download,
  FileArchive,
  FileText,
  Folder,
  FolderInput,
  FolderPlus,
  Pencil,
  Search,
  Trash2,
  Upload,
} from 'lucide-react';
import type { ProjectFileEntry, VirtualFileEntry } from '../types';
import {
  INITIAL_WORKSPACE_FILES,
  STORAGE_KEYS,
  downloadJsonFile,
  formatBytes,
  readStorage,
  writeStorage,
} from '../utils/storage';

interface SourceBrowserViewProps {
  files: ProjectFileEntry[];
  onExportZip: () => void;
  onActivity: (title: string, detail: string) => void;
}

export function SourceBrowserView({ files, onExportZip, onActivity }: SourceBrowserViewProps) {
  const [mode, setMode] = useState<'project' | 'workspace'>('workspace');

  // Android Project Browser state
  const [selectedPath, setSelectedPath] = useState<string>('');
  const [content, setContent] = useState<string>('');
  const [loading, setLoading] = useState(false);
  const [copied, setCopied] = useState(false);
  const [categoryFilter, setCategoryFilter] = useState<string>('All');
  const [projectQuery, setProjectQuery] = useState('');

  // Virtual Game Directory Workspace state
  const [entries, setEntries] = useState<VirtualFileEntry[]>(() =>
    readStorage<VirtualFileEntry[]>(STORAGE_KEYS.workspaceFiles, INITIAL_WORKSPACE_FILES)
  );
  const [currentFolder, setCurrentFolder] = useState<string>('/');
  const [selectedEntryId, setSelectedEntryId] = useState<string | null>(null);
  const [renamingId, setRenamingId] = useState<string | null>(null);
  const [renameText, setRenameText] = useState('');
  const [newFolderName, setNewFolderName] = useState('');
  const [showNewFolder, setShowNewFolder] = useState(false);
  const [moveTarget, setMoveTarget] = useState<string>('/');
  const [feedback, setFeedback] = useState<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    writeStorage(STORAGE_KEYS.workspaceFiles, entries);
  }, [entries]);

  const categories = useMemo(
    () => ['All', ...Array.from(new Set(files.map((f) => f.category)))],
    [files]
  );

  const visibleFiles = useMemo(() => {
    const q = projectQuery.trim().toLowerCase();
    return files
      .filter((f) => (categoryFilter === 'All' ? true : f.category === categoryFilter))
      .filter((f) => (q ? f.path.toLowerCase().includes(q) : true));
  }, [files, categoryFilter, projectQuery]);

  useEffect(() => {
    if (!selectedPath && files.length > 0) {
      const preferred = files.find((f) => f.path.endsWith('MainActivity.java')) ?? files[0];
      setSelectedPath(preferred.path);
    }
  }, [files, selectedPath]);

  useEffect(() => {
    if (mode !== 'project' || !selectedPath) return;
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
  }, [mode, selectedPath]);

  const copyFile = () => {
    navigator.clipboard.writeText(content);
    setCopied(true);
    setTimeout(() => setCopied(false), 1800);
  };

  const downloadSingleFile = () => {
    if (!selectedPath || !content) return;
    const blob = new Blob([content], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = selectedPath.split('/').pop() ?? 'file.txt';
    a.click();
    URL.revokeObjectURL(url);
  };

  // Workspace helpers
  const allFolders = useMemo(() => {
    const paths = new Set<string>(['/']);
    entries
      .filter((e) => e.kind === 'folder')
      .forEach((f) => {
        paths.add(f.folder === '/' ? `/${f.name}` : `${f.folder}/${f.name}`);
      });
    return Array.from(paths).sort();
  }, [entries]);

  const currentItems = useMemo(
    () =>
      entries
        .filter((e) => e.folder === currentFolder)
        .sort((a, b) => (a.kind === b.kind ? a.name.localeCompare(b.name) : a.kind === 'folder' ? -1 : 1)),
    [entries, currentFolder]
  );

  const selectedEntry = entries.find((e) => e.id === selectedEntryId) ?? null;

  const breadcrumbs = useMemo(() => {
    if (currentFolder === '/') return [{ label: '.minecraft', path: '/' }];
    const parts = currentFolder.split('/').filter(Boolean);
    return [
      { label: '.minecraft', path: '/' },
      ...parts.map((part, idx) => ({
        label: part,
        path: `/${parts.slice(0, idx + 1).join('/')}`,
      })),
    ];
  }, [currentFolder]);

  const handleImportFiles = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const list = e.target.files;
    if (!list || list.length === 0) return;
    const added: VirtualFileEntry[] = [];
    for (const file of Array.from(list)) {
      let zipEntries: string[] | undefined;
      if (file.name.toLowerCase().endsWith('.zip') || file.name.toLowerCase().endsWith('.jar')) {
        try {
          const zip = await JSZip.loadAsync(file);
          zipEntries = Object.keys(zip.files).slice(0, 20);
        } catch {
          zipEntries = undefined;
        }
      }
      added.push({
        id: `vf_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 6)}`,
        folder: currentFolder,
        name: file.name,
        kind: 'file',
        sizeBytes: file.size,
        modifiedAt: new Date().toISOString().slice(0, 10),
        mime: file.type || 'application/octet-stream',
        zipEntries,
        note: zipEntries ? `ZIP/JAR inspected (${zipEntries.length}+ entries)` : 'Imported metadata reference',
      });
    }
    setEntries((prev) => [...added, ...prev]);
    setFeedback(`Imported ${added.length} item(s) into ${currentFolder}.`);
    onActivity(`Imported ${added.length} file(s)`, `Destination ${currentFolder}`);
    e.target.value = '';
  };

  const handleCreateFolder = (e: React.FormEvent) => {
    e.preventDefault();
    const cleaned = newFolderName.trim().replace(/[/\\]/g, '');
    if (!cleaned) return;
    const item: VirtualFileEntry = {
      id: `dir_${Date.now().toString(36)}`,
      folder: currentFolder,
      name: cleaned,
      kind: 'folder',
      sizeBytes: 0,
      modifiedAt: new Date().toISOString().slice(0, 10),
      note: 'User folder',
    };
    setEntries((prev) => [...prev, item]);
    setNewFolderName('');
    setShowNewFolder(false);
    setFeedback(`Created folder "${cleaned}".`);
  };

  const handleRename = (id: string) => {
    const cleaned = renameText.trim().replace(/[/\\]/g, '');
    if (!cleaned) return;
    setEntries((prev) => prev.map((e) => (e.id === id ? { ...e, name: cleaned } : e)));
    setRenamingId(null);
    setFeedback(`Renamed item to "${cleaned}".`);
  };

  const handleCopyEntry = (entry: VirtualFileEntry) => {
    const clone: VirtualFileEntry = {
      ...entry,
      id: `cp_${Date.now().toString(36)}`,
      name: entry.kind === 'file' ? `copy_${entry.name}` : `${entry.name}_copy`,
      modifiedAt: new Date().toISOString().slice(0, 10),
    };
    setEntries((prev) => [clone, ...prev]);
    setFeedback(`Duplicated "${entry.name}".`);
  };

  const handleMoveEntry = (entry: VirtualFileEntry, target: string) => {
    setEntries((prev) => prev.map((e) => (e.id === entry.id ? { ...e, folder: target } : e)));
    setFeedback(`Moved "${entry.name}" to ${target}.`);
  };

  const handleDeleteEntry = (entry: VirtualFileEntry) => {
    const childPrefix = entry.folder === '/' ? `/${entry.name}` : `${entry.folder}/${entry.name}`;
    setEntries((prev) =>
      prev.filter(
        (e) =>
          e.id !== entry.id &&
          !(entry.kind === 'folder' && (e.folder === childPrefix || e.folder.startsWith(`${childPrefix}/`)))
      )
    );
    if (selectedEntryId === entry.id) setSelectedEntryId(null);
    setFeedback(`Deleted "${entry.name}".`);
  };

  const handleExportWorkspaceBackup = () => {
    downloadJsonFile('nexora_workspace_backup.json', {
      schemaVersion: 1,
      exportedAt: new Date().toISOString(),
      directories: allFolders,
      entryCount: entries.length,
      entries,
    });
    setFeedback(`Exported metadata backup for ${entries.length} workspace item(s).`);
    onActivity('Exported workspace backup', `${entries.length} virtual directory entries`);
  };

  return (
    <div className="nx-fade-in space-y-4">
      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-end">
        <div>
          <h1 className="font-display text-2xl font-extrabold tracking-tight text-white">
            File <span className="text-[var(--nx-accent-bright)]">Manager</span>
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Manage Android scoped storage directories, inspect ZIP archives, and browse the native source project.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="flex items-center gap-1 rounded-xl border border-white/10 bg-[#0b0e1c] p-1">
            <button
              type="button"
              onClick={() => setMode('workspace')}
              className={`inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                mode === 'workspace' ? 'bg-[var(--nx-accent)] text-white' : 'text-slate-400 hover:text-white'
              }`}
            >
              <Folder className="h-3.5 w-3.5" />
              Game Directory
            </button>
            <button
              type="button"
              onClick={() => setMode('project')}
              className={`inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                mode === 'project' ? 'bg-[var(--nx-accent)] text-white' : 'text-slate-400 hover:text-white'
              }`}
            >
              <Code2 className="h-3.5 w-3.5" />
              Android Source ({files.length})
            </button>
          </div>

          <button
            type="button"
            onClick={onExportZip}
            className="nx-play-btn inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl px-4 py-2 text-xs font-bold text-white"
          >
            <Download className="h-3.5 w-3.5" />
            Export Android ZIP
          </button>
        </div>
      </div>

      {mode === 'workspace' ? (
        <div className="space-y-4">
          {feedback && (
            <div className="rounded-xl border border-purple-500/35 bg-purple-500/12 px-4 py-2 text-xs text-purple-200">
              {feedback}
            </div>
          )}

          {/* Toolbar & Breadcrumbs */}
          <div className="nx-panel flex flex-col justify-between gap-3 rounded-2xl p-4 sm:flex-row sm:items-center">
            <div className="flex flex-wrap items-center gap-1 text-xs">
              {breadcrumbs.map((crumb, idx) => (
                <span key={crumb.path} className="inline-flex items-center gap-1">
                  {idx > 0 && <ChevronRight className="h-3.5 w-3.5 text-slate-600" />}
                  <button
                    type="button"
                    onClick={() => setCurrentFolder(crumb.path)}
                    className={`rounded-lg px-2 py-1 font-mono transition-colors ${
                      idx === breadcrumbs.length - 1
                        ? 'bg-purple-500/20 font-semibold text-purple-200'
                        : 'text-slate-400 hover:bg-white/5 hover:text-white'
                    }`}
                  >
                    {crumb.label}
                  </button>
                </span>
              ))}
            </div>

            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                onClick={() => setShowNewFolder((v) => !v)}
                className="inline-flex min-h-[36px] items-center gap-1.5 rounded-xl border border-white/15 bg-[#151a31] px-3 text-xs font-semibold text-slate-200 hover:border-purple-400/50"
              >
                <FolderPlus className="h-3.5 w-3.5" />
                New Folder
              </button>
              <input
                ref={fileInputRef}
                type="file"
                multiple
                onChange={handleImportFiles}
                className="hidden"
              />
              <button
                type="button"
                onClick={() => fileInputRef.current?.click()}
                className="inline-flex min-h-[36px] items-center gap-1.5 rounded-xl border border-purple-500/45 bg-purple-500/15 px-3 text-xs font-semibold text-purple-200 hover:bg-purple-500/25"
              >
                <Upload className="h-3.5 w-3.5" />
                Import File / ZIP
              </button>
              <button
                type="button"
                onClick={handleExportWorkspaceBackup}
                className="inline-flex min-h-[36px] items-center gap-1.5 rounded-xl border border-white/15 bg-white/[0.05] px-3 text-xs font-semibold text-slate-200 hover:border-purple-400/50"
              >
                <Download className="h-3.5 w-3.5" />
                Backup Metadata
              </button>
            </div>
          </div>

          {showNewFolder && (
            <form onSubmit={handleCreateFolder} className="nx-panel flex gap-2 rounded-2xl p-3">
              <input
                type="text"
                value={newFolderName}
                onChange={(e) => setNewFolderName(e.target.value)}
                placeholder="Folder name..."
                className="nx-input flex-1 rounded-xl px-3 py-2 font-mono text-xs"
              />
              <button
                type="submit"
                className="nx-play-btn rounded-xl px-4 py-2 text-xs font-bold text-white"
              >
                Create
              </button>
            </form>
          )}

          <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
            {/* Folder / File List */}
            <div className="nx-panel overflow-hidden rounded-2xl lg:col-span-8">
              <div className="divide-y divide-white/[0.06]">
                {currentItems.length === 0 ? (
                  <div className="px-5 py-12 text-center text-xs text-slate-400">
                    Empty folder. Import a file/ZIP or create a subfolder.
                  </div>
                ) : (
                  currentItems.map((entry) => {
                    const isSelected = selectedEntryId === entry.id;
                    const isRenaming = renamingId === entry.id;
                    const isArchive =
                      entry.kind === 'file' &&
                      (entry.name.endsWith('.zip') || entry.name.endsWith('.jar'));
                    return (
                      <div
                        key={entry.id}
                        className={`flex items-center justify-between gap-3 px-4 py-3 transition-colors ${
                          isSelected ? 'bg-purple-500/15' : 'hover:bg-white/[0.03]'
                        }`}
                      >
                        <button
                          type="button"
                          onClick={() => {
                            setSelectedEntryId(entry.id);
                            setMoveTarget(entry.folder);
                          }}
                          onDoubleClick={() => {
                            if (entry.kind === 'folder') {
                              setCurrentFolder(
                                entry.folder === '/' ? `/${entry.name}` : `${entry.folder}/${entry.name}`
                              );
                            }
                          }}
                          className="flex min-w-0 flex-1 items-center gap-3 text-left"
                        >
                          {entry.kind === 'folder' ? (
                            <Folder className="h-5 w-5 shrink-0 text-purple-400" />
                          ) : isArchive ? (
                            <FileArchive className="h-5 w-5 shrink-0 text-amber-300" />
                          ) : (
                            <FileText className="h-5 w-5 shrink-0 text-sky-300" />
                          )}
                          <div className="min-w-0 flex-1">
                            {isRenaming ? (
                              <input
                                type="text"
                                value={renameText}
                                onChange={(e) => setRenameText(e.target.value)}
                                onKeyDown={(e) => {
                                  if (e.key === 'Enter') handleRename(entry.id);
                                }}
                                onClick={(e) => e.stopPropagation()}
                                className="nx-input w-full rounded-lg px-2 py-1 font-mono text-xs"
                              />
                            ) : (
                              <p className="truncate font-mono text-xs font-semibold text-white">
                                {entry.name}
                              </p>
                            )}
                            <p className="truncate text-[11px] nx-tabular text-slate-500">
                              {entry.kind === 'folder' ? 'Folder' : formatBytes(entry.sizeBytes)} ·{' '}
                              {entry.modifiedAt}
                            </p>
                          </div>
                        </button>

                        <div className="flex shrink-0 items-center gap-1">
                          {entry.kind === 'folder' && (
                            <button
                              type="button"
                              onClick={() =>
                                setCurrentFolder(
                                  entry.folder === '/' ? `/${entry.name}` : `${entry.folder}/${entry.name}`
                                )
                              }
                              className="rounded-lg border border-white/10 px-2.5 py-1 text-[11px] text-slate-200 hover:border-purple-400/50"
                            >
                              Open
                            </button>
                          )}
                          {isRenaming ? (
                            <button
                              type="button"
                              onClick={() => handleRename(entry.id)}
                              className="rounded-lg bg-[var(--nx-accent)] px-2.5 py-1 text-[11px] font-semibold text-white"
                            >
                              Save
                            </button>
                          ) : (
                            <button
                              type="button"
                              onClick={() => {
                                setRenamingId(entry.id);
                                setRenameText(entry.name);
                              }}
                              aria-label={`Rename ${entry.name}`}
                              className="rounded-lg p-1.5 text-slate-400 hover:bg-white/10 hover:text-white"
                            >
                              <Pencil className="h-3.5 w-3.5" />
                            </button>
                          )}
                          <button
                            type="button"
                            onClick={() => handleCopyEntry(entry)}
                            aria-label={`Copy ${entry.name}`}
                            className="rounded-lg p-1.5 text-slate-400 hover:bg-white/10 hover:text-white"
                          >
                            <Copy className="h-3.5 w-3.5" />
                          </button>
                          <button
                            type="button"
                            onClick={() => handleDeleteEntry(entry)}
                            aria-label={`Delete ${entry.name}`}
                            className="rounded-lg p-1.5 text-rose-400 hover:bg-rose-500/15"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </button>
                        </div>
                      </div>
                    );
                  })
                )}
              </div>
            </div>

            {/* File Inspector */}
            <aside className="nx-panel rounded-2xl p-5 lg:col-span-4">
              <h2 className="font-display text-sm font-bold text-white">File Inspector</h2>
              {!selectedEntry ? (
                <p className="mt-3 text-xs text-slate-400">
                  Select a folder or imported file to inspect metadata, ZIP entries, or move destination.
                </p>
              ) : (
                <div className="mt-3 space-y-4 text-xs">
                  <div>
                    <p className="break-all font-mono text-sm font-bold text-white">
                      {selectedEntry.name}
                    </p>
                    <p className="mt-1 text-slate-400">
                      {selectedEntry.note || 'Android scoped storage entry'}
                    </p>
                  </div>

                  <dl className="divide-y divide-white/[0.07]">
                    <div className="flex justify-between py-2">
                      <dt className="text-slate-400">Location</dt>
                      <dd className="font-mono text-slate-200">{selectedEntry.folder}</dd>
                    </div>
                    <div className="flex justify-between py-2">
                      <dt className="text-slate-400">Size</dt>
                      <dd className="font-mono nx-tabular text-slate-200">
                        {selectedEntry.kind === 'folder' ? '—' : formatBytes(selectedEntry.sizeBytes)}
                      </dd>
                    </div>
                    <div className="flex justify-between py-2">
                      <dt className="text-slate-400">Modified</dt>
                      <dd className="font-mono nx-tabular text-slate-200">{selectedEntry.modifiedAt}</dd>
                    </div>
                  </dl>

                  {selectedEntry.zipEntries && selectedEntry.zipEntries.length > 0 && (
                    <div>
                      <p className="font-semibold text-white">ZIP / JAR Entries Preview</p>
                      <ul className="mt-1.5 max-h-36 space-y-1 overflow-y-auto rounded-xl bg-[#090c1a] p-2.5 font-mono text-[11px] text-slate-300">
                        {selectedEntry.zipEntries.map((z) => (
                          <li key={z} className="truncate">
                            {z}
                          </li>
                        ))}
                      </ul>
                    </div>
                  )}

                  <div className="space-y-2 border-t border-white/[0.08] pt-3">
                    <label className="flex items-center gap-1.5 text-[11px] text-slate-400">
                      <FolderInput className="h-3.5 w-3.5" />
                      Move to folder
                    </label>
                    <div className="flex gap-2">
                      <select
                        value={moveTarget}
                        onChange={(e) => setMoveTarget(e.target.value)}
                        className="nx-input flex-1 rounded-lg px-2.5 py-1.5 font-mono text-xs"
                      >
                        {allFolders.map((f) => (
                          <option key={f} value={f}>
                            {f}
                          </option>
                        ))}
                      </select>
                      <button
                        type="button"
                        onClick={() => handleMoveEntry(selectedEntry, moveTarget)}
                        className="rounded-lg border border-purple-500/40 bg-purple-500/15 px-3 py-1.5 text-xs font-semibold text-purple-200 hover:bg-purple-500/25"
                      >
                        Move
                      </button>
                    </div>
                  </div>
                </div>
              )}
            </aside>
          </div>
        </div>
      ) : (
        <div className="space-y-4">
          {/* Search & Categories */}
          <div className="nx-panel flex flex-col gap-3 rounded-2xl p-4">
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-500" />
              <input
                type="text"
                value={projectQuery}
                onChange={(e) => setProjectQuery(e.target.value)}
                placeholder="Search Java, XML, Gradle, or C files..."
                className="nx-input w-full rounded-xl py-2 pl-9 pr-3 text-sm placeholder:text-slate-500"
              />
            </div>
            <div className="flex flex-wrap gap-1.5">
              {categories.map((cat) => (
                <button
                  key={cat}
                  type="button"
                  onClick={() => setCategoryFilter(cat)}
                  className={`whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                    categoryFilter === cat
                      ? 'bg-[var(--nx-accent)] text-white'
                      : 'bg-[#0b0e1e] text-slate-400 hover:text-white'
                  }`}
                >
                  {cat}
                </button>
              ))}
            </div>
          </div>

          <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
            <div className="nx-panel max-h-[540px] divide-y divide-white/[0.05] overflow-y-auto rounded-2xl lg:col-span-4">
              {visibleFiles.map((file) => {
                const active = file.path === selectedPath;
                const shortName = file.path.split('/').pop() ?? file.path;
                return (
                  <button
                    key={file.path}
                    type="button"
                    onClick={() => setSelectedPath(file.path)}
                    className={`block w-full px-4 py-3 text-left transition-colors ${
                      active ? 'bg-purple-500/18 text-purple-100' : 'text-slate-200 hover:bg-white/[0.03]'
                    }`}
                  >
                    <p className="truncate font-mono text-xs font-semibold">{shortName}</p>
                    <p className="mt-0.5 truncate text-[11px] nx-tabular text-slate-500">
                      {file.category} · {formatBytes(file.size)}
                    </p>
                  </button>
                );
              })}
            </div>

            <div className="flex min-w-0 flex-col overflow-hidden rounded-2xl border border-white/10 bg-[#090c1a] lg:col-span-8">
              <div className="flex items-center justify-between gap-3 border-b border-white/10 bg-[#111528] px-4 py-3">
                <code className="min-w-0 truncate font-mono text-xs text-slate-300">
                  {selectedPath || 'Select a file'}
                </code>
                <div className="flex shrink-0 items-center gap-1.5">
                  <button
                    type="button"
                    onClick={downloadSingleFile}
                    disabled={!content}
                    className="inline-flex items-center gap-1 rounded-lg border border-white/15 bg-[#191e36] px-2.5 py-1 text-xs font-medium text-slate-200 hover:border-purple-400/50 disabled:opacity-40"
                  >
                    <Download className="h-3.5 w-3.5" />
                    Save
                  </button>
                  <button
                    type="button"
                    onClick={copyFile}
                    disabled={!content}
                    className="inline-flex items-center gap-1 rounded-lg border border-white/15 bg-[#191e36] px-2.5 py-1 text-xs font-medium text-slate-200 hover:border-purple-400/50 disabled:opacity-40"
                  >
                    {copied ? (
                      <Check className="h-3.5 w-3.5 text-emerald-400" />
                    ) : (
                      <Copy className="h-3.5 w-3.5" />
                    )}
                    {copied ? 'Copied' : 'Copy'}
                  </button>
                </div>
              </div>
              <pre className="max-h-[490px] overflow-auto p-4 font-mono text-xs leading-relaxed text-slate-200">
                {loading ? 'Loading file...' : content}
              </pre>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
