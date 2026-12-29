import { useEffect, useState } from 'react';
import {
  Code2,
  Download,
  Gamepad2,
  LayoutDashboard,
  Layers,
  Menu,
  Package,
  ShieldCheck,
  X,
} from 'lucide-react';
import { DashboardView } from './components/DashboardView';
import { VersionsView } from './components/VersionsView';
import { ModsView } from './components/ModsView';
import { ControlsConfigView } from './components/ControlsConfigView';
import { SourceBrowserView } from './components/SourceBrowserView';
import { AuditView } from './components/AuditView';
import type { MojangManifest, ProjectFileEntry } from './types';

type TabId = 'dashboard' | 'versions' | 'mods' | 'controls' | 'source' | 'audit';

const NAV_ITEMS: Array<{ id: TabId; label: string; icon: typeof LayoutDashboard }> = [
  { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard },
  { id: 'versions', label: 'Versions', icon: Layers },
  { id: 'mods', label: 'Mods & Packs', icon: Package },
  { id: 'controls', label: 'Controls & Config', icon: Gamepad2 },
  { id: 'source', label: 'Android Source', icon: Code2 },
  { id: 'audit', label: 'Audit & CI', icon: ShieldCheck },
];

export default function App() {
  const [activeTab, setActiveTab] = useState<TabId>('dashboard');
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const [manifest, setManifest] = useState<MojangManifest | null>(null);
  const [manifestLoading, setManifestLoading] = useState(false);
  const [manifestError, setManifestError] = useState<string | null>(null);
  const [projectFiles, setProjectFiles] = useState<ProjectFileEntry[]>([]);

  const loadManifest = async () => {
    setManifestLoading(true);
    setManifestError(null);
    try {
      const res = await fetch('/api/minecraft/manifest');
      if (!res.ok) {
        const body = await res.json().catch(() => ({}));
        throw new Error(body.error || `HTTP ${res.status}`);
      }
      const data = (await res.json()) as MojangManifest;
      setManifest(data);
    } catch (err) {
      setManifestError(err instanceof Error ? err.message : String(err));
    } finally {
      setManifestLoading(false);
    }
  };

  useEffect(() => {
    loadManifest();
    fetch('/api/project/files')
      .then((r) => (r.ok ? r.json() : { files: [] }))
      .then((data: { files?: ProjectFileEntry[] }) => {
        if (Array.isArray(data.files)) setProjectFiles(data.files);
      })
      .catch(() => setProjectFiles([]));
  }, []);

  const exportAndroidZip = () => {
    const a = document.createElement('a');
    a.href = '/api/project/export-zip';
    a.download = 'NEXORA-Launcher-Android-Source.zip';
    document.body.appendChild(a);
    a.click();
    a.remove();
  };

  const activeLabel = NAV_ITEMS.find((n) => n.id === activeTab)?.label ?? 'Dashboard';

  const selectTab = (tab: TabId) => {
    setActiveTab(tab);
    setMobileMenuOpen(false);
  };

  return (
    <div className="flex min-h-screen bg-[#0B0F14] text-slate-100">
      {/* Desktop Sidebar */}
      <aside className="hidden w-64 shrink-0 flex-col border-r border-[#1F2A38] bg-[#0E131B] lg:flex">
        <div className="flex h-16 items-center gap-3 border-b border-[#1F2A38] px-5">
          <img
            src="/src/assets/images/nexora_logo_1798568818849.jpg"
            alt="NEXORA Launcher emblem"
            referrerPolicy="no-referrer"
            className="h-8 w-8 rounded-lg object-cover"
          />
          <span className="font-display text-base font-bold tracking-tight text-slate-100 whitespace-nowrap">
            NEXORA Launcher
          </span>
        </div>

        <nav className="flex-1 space-y-1 p-3">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = activeTab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => selectTab(item.id)}
                className={`flex min-h-[42px] w-full items-center gap-3 rounded-lg px-3.5 text-sm font-medium transition-colors whitespace-nowrap ${
                  active
                    ? 'bg-emerald-500/12 text-emerald-300'
                    : 'text-slate-400 hover:bg-[#161F2B] hover:text-slate-100'
                }`}
              >
                <Icon className="h-4 w-4 shrink-0" />
                <span>{item.label}</span>
              </button>
            );
          })}
        </nav>

        <div className="border-t border-[#1F2A38] p-4 text-xs text-slate-500">
          <p className="font-mono text-slate-400">com.nexora.launcher</p>
          <p className="mt-1">ARM64 · ARMv7 · Gradle</p>
        </div>
      </aside>

      {/* Mobile Drawer */}
      {mobileMenuOpen && (
        <div className="fixed inset-0 z-50 flex lg:hidden">
          <div
            className="fixed inset-0 bg-black/70"
            onClick={() => setMobileMenuOpen(false)}
            aria-hidden="true"
          />
          <aside className="relative z-10 flex w-64 flex-col border-r border-[#1F2A38] bg-[#0E131B]">
            <div className="flex h-16 items-center justify-between border-b border-[#1F2A38] px-5">
              <div className="flex items-center gap-2.5">
                <img
                  src="/src/assets/images/nexora_logo_1798568818849.jpg"
                  alt="NEXORA Launcher emblem"
                  referrerPolicy="no-referrer"
                  className="h-7 w-7 rounded-md object-cover"
                />
                <span className="font-display text-sm font-bold text-slate-100">NEXORA</span>
              </div>
              <button
                type="button"
                onClick={() => setMobileMenuOpen(false)}
                aria-label="Close navigation"
                className="text-slate-400 hover:text-slate-100"
              >
                <X className="h-5 w-5" />
              </button>
            </div>
            <nav className="flex-1 space-y-1 p-3">
              {NAV_ITEMS.map((item) => {
                const Icon = item.icon;
                const active = activeTab === item.id;
                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => selectTab(item.id)}
                    className={`flex min-h-[44px] w-full items-center gap-3 rounded-lg px-3.5 text-sm font-medium transition-colors ${
                      active
                        ? 'bg-emerald-500/12 text-emerald-300'
                        : 'text-slate-400 hover:bg-[#161F2B] hover:text-slate-100'
                    }`}
                  >
                    <Icon className="h-4 w-4 shrink-0" />
                    <span>{item.label}</span>
                  </button>
                );
              })}
            </nav>
          </aside>
        </div>
      )}

      {/* Main Content */}
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-30 flex h-16 items-center justify-between gap-4 border-b border-[#1F2A38] bg-[#0B0F14]/90 px-4 backdrop-blur-md sm:px-8">
          <div className="flex min-w-0 items-center gap-3">
            <button
              type="button"
              onClick={() => setMobileMenuOpen(true)}
              aria-label="Open navigation"
              className="rounded-lg border border-[#1F2A38] p-2 text-slate-300 hover:text-slate-100 lg:hidden"
            >
              <Menu className="h-4 w-4" />
            </button>
            <div className="flex items-center gap-2 text-sm">
              <span className="hidden text-slate-500 sm:inline">NEXORA Launcher</span>
              <span className="hidden text-slate-600 sm:inline">/</span>
              <span className="truncate font-medium text-slate-100">{activeLabel}</span>
            </div>
          </div>

          <button
            type="button"
            onClick={exportAndroidZip}
            className="inline-flex min-h-[38px] shrink-0 items-center gap-2 whitespace-nowrap rounded-lg bg-emerald-500 px-4 py-2 text-xs font-semibold text-slate-950 transition-colors hover:bg-emerald-400 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-emerald-400"
          >
            <Download className="h-3.5 w-3.5 shrink-0" />
            <span>Export ZIP</span>
          </button>
        </header>

        <main className="mx-auto w-full max-w-7xl flex-1 px-4 py-6 sm:px-8 sm:py-8">
          {activeTab === 'dashboard' && (
            <DashboardView
              manifest={manifest}
              manifestLoading={manifestLoading}
              manifestError={manifestError}
              onRefreshManifest={loadManifest}
              projectFiles={projectFiles}
              onNavigate={selectTab}
              onExportZip={exportAndroidZip}
            />
          )}
          {activeTab === 'versions' && (
            <VersionsView
              manifest={manifest}
              loading={manifestLoading}
              error={manifestError}
              onRefresh={loadManifest}
            />
          )}
          {activeTab === 'mods' && (
            <ModsView defaultMcVersion={manifest?.latest.release ?? '1.21.4'} />
          )}
          {activeTab === 'controls' && (
            <ControlsConfigView defaultMcVersion={manifest?.latest.release ?? '1.21.4'} />
          )}
          {activeTab === 'source' && (
            <SourceBrowserView files={projectFiles} onExportZip={exportAndroidZip} />
          )}
          {activeTab === 'audit' && <AuditView />}
        </main>
      </div>
    </div>
  );
}
