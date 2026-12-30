import { useState } from 'react';
import {
  Activity,
  Box,
  Coffee,
  HardDrive,
  Info,
  Palette,
  RefreshCw,
  RotateCcw,
  Rocket,
  Settings,
  Trash2,
} from 'lucide-react';
import { ComponentManagerView } from './ComponentManagerView';
import { PerformanceView } from './PerformanceView';
import { AuditView } from './AuditView';
import type {
  AccentPreset,
  ActivityEvent,
  ComponentStatusResponse,
  DownloadQueueItem,
  GlassTheme,
  HomeLayoutStyle,
  LandscapeLayoutMode,
  LaunchConfigModel,
  LayoutPreset,
  MojangManifest,
  NavPosition,
  NavTabId,
  PaddingScale,
  RendererId,
  SavedVersionProfile,
  SpacingScale,
  SystemDeviceInfo,
} from '../types';

type SettingsSectionId =
  | 'general'
  | 'appearance'
  | 'java'
  | 'renderer'
  | 'storage'
  | 'launcher'
  | 'advanced'
  | 'about';

const SECTIONS: Array<{ id: SettingsSectionId; label: string; icon: typeof Settings }> = [
  { id: 'general', label: 'General', icon: Settings },
  { id: 'appearance', label: 'Appearance', icon: Palette },
  { id: 'java', label: 'Java Runtime', icon: Coffee },
  { id: 'renderer', label: 'Renderer', icon: Box },
  { id: 'storage', label: 'Storage', icon: HardDrive },
  { id: 'launcher', label: 'Launcher', icon: Rocket },
  { id: 'advanced', label: 'Advanced', icon: Activity },
  { id: 'about', label: 'About', icon: Info },
];

const RENDERERS: Array<{ id: RendererId; label: string; detail: string }> = [
  { id: 'GL4ES', label: 'GL4ES', detail: 'OpenGL ES 2/3 translator (legacy compatible)' },
  { id: 'ANGLE', label: 'ANGLE', detail: 'OpenGL ES to Vulkan / EGL backend' },
  { id: 'LTW', label: 'LTW', detail: 'Lightweight OpenGL ES 3.x wrapper (libltw.so)' },
  { id: 'MOBILEGLUES', label: 'MobileGlues', detail: 'ARM64 OpenGL 3.x/4.x desktop translator' },
  { id: 'ZINK', label: 'Zink', detail: 'Mesa OpenGL over Vulkan driver' },
  { id: 'VIRGL', label: 'VirGL', detail: 'Virtual OpenGL pipe backend' },
];

interface SettingsHubViewProps {
  config: LaunchConfigModel;
  detectedAbi: 'arm64-v8a' | 'armeabi-v7a';
  systemInfo: SystemDeviceInfo | null;
  manifest: MojangManifest | null;
  manifestLoading: boolean;
  componentStatus: ComponentStatusResponse | null;
  componentLoading: boolean;
  componentError: string | null;
  setupCompleted: boolean;
  savedProfiles: SavedVersionProfile[];
  activity: ActivityEvent[];
  onConfigChange: (updater: (prev: LaunchConfigModel) => LaunchConfigModel) => void;
  onRefreshManifest: () => void;
  onRefreshComponents: () => void;
  onValidateComponents: () => void;
  onExportZip: () => void;
  onQueueDownload: (item: DownloadQueueItem) => void;
  onResetSetup: () => void;
  onResetLayout: () => void;
  onClearCache: () => void;
  onClearActivity: () => void;
  onResetAll: () => void;
}

export function SettingsHubView({
  config,
  detectedAbi,
  systemInfo,
  manifest,
  manifestLoading,
  componentStatus,
  componentLoading,
  componentError,
  setupCompleted,
  savedProfiles,
  activity,
  onConfigChange,
  onRefreshManifest,
  onRefreshComponents,
  onValidateComponents,
  onExportZip,
  onQueueDownload,
  onResetSetup,
  onResetLayout,
  onClearCache,
  onClearActivity,
  onResetAll,
}: SettingsHubViewProps) {
  const [section, setSection] = useState<SettingsSectionId>('general');
  const [confirmResetSetup, setConfirmResetSetup] = useState(false);
  const [confirmResetLayout, setConfirmResetLayout] = useState(false);
  const setField = <K extends keyof LaunchConfigModel>(key: K, value: LaunchConfigModel[K]) =>
    onConfigChange((prev) => ({ ...prev, [key]: value }));

  const applyLayoutPreset = (preset: LayoutPreset) => {
    const presets: Record<LayoutPreset, Partial<LaunchConfigModel>> = {
      default: {
        layoutPreset: 'default',
        landscapeLayout: 'auto',
        navPosition: 'left',
        panelSpacing: 'normal',
        panelPadding: 'normal',
        componentScale: 1,
        iconScale: 1,
        textScale: 1,
        homeLayout: 'zalith',
        uiDensity: 'comfortable',
        sidebarCollapsed: false,
        showHomeHero: true,
        showHomeStatus: true,
        showHomeQuickAccess: true,
        showHomeActivity: true,
        showTopClock: true,
      },
      compact: {
        layoutPreset: 'compact',
        landscapeLayout: 'rail',
        panelSpacing: 'tight',
        panelPadding: 'compact',
        componentScale: 0.92,
        iconScale: 0.95,
        textScale: 0.94,
        homeLayout: 'compact',
        uiDensity: 'compact',
        sidebarCollapsed: true,
      },
      expanded: {
        layoutPreset: 'expanded',
        landscapeLayout: 'sidebar',
        panelSpacing: 'relaxed',
        panelPadding: 'spacious',
        componentScale: 1.06,
        iconScale: 1.08,
        textScale: 1.04,
        homeLayout: 'zalith',
        uiDensity: 'comfortable',
        sidebarCollapsed: false,
      },
      minimal: {
        layoutPreset: 'minimal',
        landscapeLayout: 'rail',
        panelSpacing: 'normal',
        panelPadding: 'normal',
        homeLayout: 'zalith',
        showHomeHero: true,
        showHomeStatus: false,
        showHomeQuickAccess: true,
        showHomeActivity: false,
        showTopClock: false,
      },
    };
    onConfigChange((prev) => ({ ...prev, ...presets[preset] }));
  };

  return (
    <div className="nx-fade-in space-y-4">
      <div>
        <h1 className="font-display text-2xl font-extrabold tracking-tight text-white">
          Launcher <span className="text-[var(--nx-accent-bright)]">Settings</span>
        </h1>
        <p className="mt-1 text-sm text-slate-400">
          Unified configuration for General, Appearance, Java Runtime, Renderer, Storage, Launcher, Advanced Diagnostics, and About.
        </p>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        {/* 8-Section Left Rail */}
        <nav className="nx-panel flex gap-1.5 overflow-x-auto rounded-2xl p-2 lg:col-span-3 lg:flex-col lg:self-start">
          {SECTIONS.map((item) => {
            const Icon = item.icon;
            const active = section === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setSection(item.id)}
                className={`flex min-h-[40px] shrink-0 items-center gap-2.5 whitespace-nowrap rounded-xl px-3 text-left text-xs font-semibold transition-colors lg:w-full ${
                  active ? 'nx-nav-active text-white' : 'text-slate-300 hover:bg-white/[0.06] hover:text-white'
                }`}
              >
                <Icon className="h-4 w-4 shrink-0" />
                <span>{item.label}</span>
              </button>
            );
          })}
        </nav>

        {/* Active Section Panel */}
        <div className="min-w-0 space-y-4 lg:col-span-9">
          {section === 'general' && (
            <section className="nx-panel space-y-3 rounded-2xl p-5">
              <h2 className="font-display text-base font-bold text-white">General</h2>
              <Row label="Language" desc="Interface locale synced with Android resourceConfigurations.">
                <select
                  value={config.language}
                  onChange={(e) => setField('language', e.target.value as 'en' | 'id')}
                  className="nx-input rounded-xl px-3 py-2 text-xs"
                >
                  <option value="en">English (en)</option>
                  <option value="id">Bahasa Indonesia (id)</option>
                </select>
              </Row>
              <Row label="Startup Behavior" desc="Initial destination opened when NEXORA launches.">
                <select
                  value={config.startupTab}
                  onChange={(e) => setField('startupTab', e.target.value as NavTabId)}
                  className="nx-input rounded-xl px-3 py-2 text-xs"
                >
                  <option value="home">Home</option>
                  <option value="versions">Versions</option>
                  <option value="mods">Mods</option>
                  <option value="modpacks">Modpacks</option>
                  <option value="accounts">Accounts</option>
                </select>
              </Row>
              <Row label="Default Instance" desc="Selected Minecraft profile used by quick PLAY.">
                <select
                  value={config.versionId}
                  onChange={(e) => setField('versionId', e.target.value)}
                  className="nx-input rounded-xl px-3 py-2 font-mono text-xs"
                >
                  {savedProfiles.length > 0 ? (
                    savedProfiles.map((p) => (
                      <option key={p.id} value={p.versionId}>
                        {p.name}
                      </option>
                    ))
                  ) : (
                    <option value={config.versionId}>Minecraft {config.versionId}</option>
                  )}
                </select>
              </Row>
              <Toggle
                label="Check Version Manifest on Boot"
                desc="Refresh official Mojang releases automatically on startup."
                checked={config.checkManifestOnBoot}
                onChange={(v) => setField('checkManifestOnBoot', v)}
              />
            </section>
          )}

          {section === 'appearance' && (
            <div className="space-y-4">
              <section className="nx-panel space-y-3 rounded-2xl p-5">
                <h2 className="font-display text-base font-bold text-white">Appearance</h2>
                <Row label="Dark Glass Background" desc="Frosted aurora backdrop palette.">
                  <select
                    value={config.glassTheme}
                    onChange={(e) => setField('glassTheme', e.target.value as GlassTheme)}
                    className="nx-input rounded-xl px-3 py-2 text-xs"
                  >
                    <option value="aurora">Aurora</option>
                    <option value="midnight">Midnight</option>
                    <option value="nebula">Nebula</option>
                  </select>
                </Row>
                <Row label="Accent Color" desc="Primary neon accent across buttons and navigation.">
                  <select
                    value={config.accentPreset}
                    onChange={(e) => setField('accentPreset', e.target.value as AccentPreset)}
                    className="nx-input rounded-xl px-3 py-2 text-xs"
                  >
                    <option value="purple">Neon Purple</option>
                    <option value="violet">Royal Violet</option>
                    <option value="indigo">Cosmic Indigo</option>
                  </select>
                </Row>
                <Row label="UI Scale / Density" desc="Adjust padding and spacing for phone or tablet.">
                  <select
                    value={config.uiDensity}
                    onChange={(e) => setField('uiDensity', e.target.value as 'comfortable' | 'compact')}
                    className="nx-input rounded-xl px-3 py-2 text-xs"
                  >
                    <option value="comfortable">Comfortable</option>
                    <option value="compact">Compact</option>
                  </select>
                </Row>
                <Toggle
                  label="Frosted Glass Blur"
                  desc="Uses real backdrop blur where supported (API 31+ on Android)."
                  checked={config.enableGlassBlur}
                  onChange={(v) => setField('enableGlassBlur', v)}
                />
                <Toggle
                  label="Reduced Motion"
                  desc="Minimize transitions for smoother performance on low-end devices."
                  checked={config.reducedMotion}
                  onChange={(v) => setField('reducedMotion', v)}
                />
              </section>

              {/* Layout Customization (moved here from startup; Zalith-inspired defaults applied automatically) */}
              <section className="nx-panel space-y-3 rounded-2xl p-5">
                <div className="flex flex-col justify-between gap-2 sm:flex-row sm:items-center">
                  <div>
                    <h2 className="font-display text-base font-bold text-white">Layout Customization</h2>
                    <p className="mt-0.5 text-[11px] text-slate-300/80">
                      NEXORA uses a ready-to-use default layout automatically. Adjust manually here
                      only if desired — changes save immediately.
                    </p>
                  </div>
                </div>

                <Row label="Layout Preset" desc="Quickly apply a balanced arrangement across all screens.">
                  <select
                    value={config.layoutPreset ?? 'default'}
                    onChange={(e) => applyLayoutPreset(e.target.value as LayoutPreset)}
                    className="nx-input rounded-xl px-3 py-2 text-xs"
                  >
                    <option value="default">Default (NEXORA Balanced)</option>
                    <option value="compact">Compact</option>
                    <option value="expanded">Expanded</option>
                    <option value="minimal">Minimal</option>
                  </select>
                </Row>

                <Row label="Landscape Layout" desc="Navigation layout used on tablets, landscape phones, and desktop.">
                  <select
                    value={config.landscapeLayout ?? 'auto'}
                    onChange={(e) => setField('landscapeLayout', e.target.value as LandscapeLayoutMode)}
                    className="nx-input rounded-xl px-3 py-2 text-xs"
                  >
                    <option value="auto">Auto (Orientation-Aware)</option>
                    <option value="sidebar">Full Sidebar</option>
                    <option value="rail">Compact Icon Rail</option>
                    <option value="top">Top Navigation Bar</option>
                  </select>
                </Row>

                <Row label="Navigation Panel Side" desc="Place the sidebar or rail on the left or right edge.">
                  <select
                    value={config.navPosition ?? 'left'}
                    onChange={(e) => setField('navPosition', e.target.value as NavPosition)}
                    className="nx-input rounded-xl px-3 py-2 text-xs"
                  >
                    <option value="left">Left Side</option>
                    <option value="right">Right Side</option>
                  </select>
                </Row>

                <Row label="Home View Style" desc="Control how the main Home Dashboard arranges its sections.">
                  <select
                    value={config.homeLayout ?? 'zalith'}
                    onChange={(e) => setField('homeLayout', e.target.value as HomeLayoutStyle)}
                    className="nx-input rounded-xl px-3 py-2 text-xs"
                  >
                    <option value="zalith">Default (Launch Hero First)</option>
                    <option value="classic">Classic (KPI Strip Top)</option>
                    <option value="compact">Compact Grid</option>
                  </select>
                </Row>

                <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                  <Row label="Panel Spacing" desc="Gap between dashboard cards and sections.">
                    <select
                      value={config.panelSpacing ?? 'normal'}
                      onChange={(e) => setField('panelSpacing', e.target.value as SpacingScale)}
                      className="nx-input rounded-xl px-3 py-2 text-xs"
                    >
                      <option value="tight">Tight</option>
                      <option value="normal">Normal</option>
                      <option value="relaxed">Relaxed</option>
                    </select>
                  </Row>
                  <Row label="Panel Padding" desc="Inner breathing room inside glass cards.">
                    <select
                      value={config.panelPadding ?? 'normal'}
                      onChange={(e) => setField('panelPadding', e.target.value as PaddingScale)}
                      className="nx-input rounded-xl px-3 py-2 text-xs"
                    >
                      <option value="compact">Compact</option>
                      <option value="normal">Normal</option>
                      <option value="spacious">Spacious</option>
                    </select>
                  </Row>
                </div>

                <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
                  <ScaleSlider
                    label="Component Size"
                    value={Math.round((config.componentScale ?? 1) * 100)}
                    min={85}
                    max={115}
                    onChange={(v) => setField('componentScale', Number((v / 100).toFixed(2)))}
                  />
                  <ScaleSlider
                    label="Icon Size"
                    value={Math.round((config.iconScale ?? 1) * 100)}
                    min={85}
                    max={125}
                    onChange={(v) => setField('iconScale', Number((v / 100).toFixed(2)))}
                  />
                  <ScaleSlider
                    label="Text Size"
                    value={Math.round((config.textScale ?? 1) * 100)}
                    min={90}
                    max={115}
                    onChange={(v) => setField('textScale', Number((v / 100).toFixed(2)))}
                  />
                </div>

                <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2">
                  <Toggle
                    label="Show Home Hero Stage"
                    desc="Display main featured launch card & PLAY button."
                    checked={config.showHomeHero !== false}
                    onChange={(v) => setField('showHomeHero', v)}
                  />
                  <Toggle
                    label="Show Status Metrics"
                    desc="Version, Java, RAM, and Renderer summary cards."
                    checked={config.showHomeStatus !== false}
                    onChange={(v) => setField('showHomeStatus', v)}
                  />
                  <Toggle
                    label="Show Quick Access"
                    desc="Mods, Controls, Downloads, and File Manager tiles."
                    checked={config.showHomeQuickAccess !== false}
                    onChange={(v) => setField('showHomeQuickAccess', v)}
                  />
                  <Toggle
                    label="Show Recent Activity"
                    desc="Latest launcher events & task summary panel."
                    checked={config.showHomeActivity !== false}
                    onChange={(v) => setField('showHomeActivity', v)}
                  />
                </div>

                <Toggle
                  label="Show Header Clock & Network"
                  desc="Displays online status and clock in the top header bar."
                  checked={config.showTopClock !== false}
                  onChange={(v) => setField('showTopClock', v)}
                />

                <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/10 bg-white/[0.04] p-4">
                  <div>
                    <p className="text-xs font-bold text-white">Reset to Default Layout</p>
                    <p className="mt-0.5 text-[11px] text-slate-300/80">
                      Restores NEXORA&apos;s default layout without touching accounts, instances, or
                      runtime settings.
                    </p>
                  </div>
                  {!confirmResetLayout ? (
                    <button
                      type="button"
                      onClick={() => setConfirmResetLayout(true)}
                      className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl border border-purple-400/45 bg-purple-500/15 px-4 text-xs font-semibold text-purple-100 hover:bg-purple-500/25"
                    >
                      <RotateCcw className="h-3.5 w-3.5" />
                      Reset to Default Layout
                    </button>
                  ) : (
                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() => setConfirmResetLayout(false)}
                        className="inline-flex min-h-[36px] items-center rounded-xl border border-white/15 bg-white/[0.06] px-3 text-xs font-semibold text-slate-200 hover:bg-white/12"
                      >
                        Cancel
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          setConfirmResetLayout(false);
                          onResetLayout();
                        }}
                        className="inline-flex min-h-[36px] items-center gap-1.5 rounded-xl border border-purple-300/60 bg-purple-600/40 px-3 text-xs font-bold text-white hover:bg-purple-600/55"
                      >
                        <RotateCcw className="h-3.5 w-3.5" />
                        Confirm Reset
                      </button>
                    </div>
                  )}
                </div>
              </section>
            </div>
          )}

          {section === 'java' && (
            <div className="space-y-4">
              <section className="nx-panel space-y-3 rounded-2xl p-5">
                <h2 className="font-display text-base font-bold text-white">Java Runtime &amp; Memory</h2>
                <Toggle
                  label="Automatic Java Selection"
                  desc="Selects Java 8/17/21 based on the target Minecraft version manifest."
                  checked={config.autoSelectJava}
                  onChange={(v) => setField('autoSelectJava', v)}
                />
                <Row label="Manual Runtime Major" desc="Used when automatic selection is disabled.">
                  <select
                    disabled={config.autoSelectJava}
                    value={config.javaMajor}
                    onChange={(e) => setField('javaMajor', Number(e.target.value) as 8 | 17 | 21 | 25)}
                    className="nx-input rounded-xl px-3 py-2 font-mono text-xs disabled:opacity-45"
                  >
                    <option value={8}>Java 8</option>
                    <option value={17}>Java 17</option>
                    <option value={21}>Java 21</option>
                    <option value={25}>Java 25</option>
                  </select>
                </Row>
                <div className="rounded-xl border border-white/[0.08] bg-white/[0.04] p-4">
                  <div className="flex items-center justify-between text-xs">
                    <span className="font-bold text-white">Memory Allocation (-Xmx)</span>
                    <span className="font-mono nx-tabular text-purple-200">{config.allocatedRamMb} MB</span>
                  </div>
                  <input
                    type="range"
                    min={512}
                    max={detectedAbi === 'armeabi-v7a' ? 2048 : 8192}
                    step={256}
                    value={config.allocatedRamMb}
                    onChange={(e) => setField('allocatedRamMb', Number(e.target.value))}
                    className="mt-2 w-full accent-purple-500"
                  />
                </div>
                <label className="block space-y-1.5 text-xs text-slate-300">
                  Custom JVM Arguments
                  <input
                    type="text"
                    value={config.customJvmArgs}
                    onChange={(e) => setField('customJvmArgs', e.target.value)}
                    className="nx-input w-full rounded-xl px-3 py-2 font-mono text-xs text-white"
                  />
                </label>
              </section>

              <ComponentManagerView
                abi={detectedAbi}
                data={componentStatus}
                loading={componentLoading}
                error={componentError}
                onRefresh={onRefreshComponents}
                onValidate={onValidateComponents}
                onQueueDownload={onQueueDownload}
              />
            </div>
          )}

          {section === 'renderer' && (
            <section className="nx-panel space-y-3 rounded-2xl p-5">
              <h2 className="font-display text-base font-bold text-white">Renderer &amp; Graphics</h2>
              <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2">
                {RENDERERS.map((r) => {
                  const active = config.renderer === r.id;
                  return (
                    <button
                      key={r.id}
                      type="button"
                      onClick={() => setField('renderer', r.id)}
                      className={`rounded-xl border p-3.5 text-left transition-colors ${
                        active
                          ? 'border-purple-400/70 bg-purple-500/20 text-white'
                          : 'border-white/10 bg-white/[0.04] text-slate-200 hover:border-purple-400/40'
                      }`}
                    >
                      <p className="font-mono text-xs font-bold">{r.label}</p>
                      <p className="mt-0.5 text-[11px] text-slate-300/80">{r.detail}</p>
                    </button>
                  );
                })}
              </div>
              <div className="rounded-xl border border-white/[0.08] bg-white/[0.04] p-4">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-bold text-white">Resolution Scale</span>
                  <span className="font-mono nx-tabular text-purple-200">
                    {Math.round(config.resolutionScale * 100)}%
                  </span>
                </div>
                <input
                  type="range"
                  min={50}
                  max={100}
                  step={5}
                  value={Math.round(config.resolutionScale * 100)}
                  onChange={(e) => setField('resolutionScale', Number(e.target.value) / 100)}
                  className="mt-2 w-full accent-purple-500"
                />
              </div>
              <Toggle
                label="VSync"
                desc="Synchronize frame presentation with display refresh rate."
                checked={config.vsyncEnabled}
                onChange={(v) => setField('vsyncEnabled', v)}
              />
              <Toggle
                label="GL4ES No-Error Mode"
                desc="Reduces GL error checking overhead on GL4ES."
                checked={config.gl4esNoError}
                onChange={(v) => setField('gl4esNoError', v)}
              />
              <Toggle
                label="MobileGlues Multidraw (ARM64)"
                desc="Enables multidraw optimization on supported ARM64 GLES 3.x drivers."
                checked={config.mobileGluesMultidraw}
                onChange={(v) => setField('mobileGluesMultidraw', v)}
              />
            </section>
          )}

          {section === 'storage' && (
            <section className="nx-panel space-y-3 rounded-2xl p-5">
              <h2 className="font-display text-base font-bold text-white">Storage</h2>
              <Row label="Game Directory" desc="Isolated root folder for versions, mods, saves, and packs.">
                <code className="rounded-lg border border-white/10 bg-[#0b0e1e] px-3 py-1.5 font-mono text-xs text-purple-200">
                  {config.gameDirectory}
                </code>
              </Row>
              <Row label="Architecture &amp; OS" desc="Read-only environment snapshot.">
                <span className="font-mono text-xs text-slate-200">
                  {systemInfo?.detectedLabel ?? (detectedAbi === 'arm64-v8a' ? 'ARM64' : 'ARMv7')} ·{' '}
                  {systemInfo?.androidVersion ?? 'Web Preview'}
                </span>
              </Row>
              <div className="flex flex-wrap gap-2 pt-2">
                <button
                  type="button"
                  onClick={onClearCache}
                  className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl border border-amber-500/40 bg-amber-500/12 px-4 text-xs font-semibold text-amber-200 hover:bg-amber-500/20"
                >
                  <Trash2 className="h-3.5 w-3.5" />
                  Clear Local Cache
                </button>
                <button
                  type="button"
                  onClick={onExportZip}
                  className="nx-play-btn inline-flex min-h-[38px] items-center gap-1.5 rounded-xl px-4 text-xs font-bold text-white"
                >
                  Export Android ZIP
                </button>
              </div>
            </section>
          )}

          {section === 'launcher' && (
            <section className="nx-panel space-y-3 rounded-2xl p-5">
              <h2 className="font-display text-base font-bold text-white">Launcher</h2>
              <Toggle
                label="Notifications"
                desc="Show completion and error alerts for downloads and installs."
                checked={config.notificationsEnabled}
                onChange={(v) => setField('notificationsEnabled', v)}
              />
              <Toggle
                label="Confirm Destructive Actions"
                desc="Ask before removing instances, profiles, or cached files."
                checked={config.confirmDestructive}
                onChange={(v) => setField('confirmDestructive', v)}
              />
              <Toggle
                label="Auto-Clean Cache"
                desc="Periodically prune expired manifest and download temp files."
                checked={config.autoCleanCache}
                onChange={(v) => setField('autoCleanCache', v)}
              />
            </section>
          )}

          {section === 'advanced' && (
            <div className="space-y-4">
              <section className="nx-panel space-y-3 rounded-2xl p-5">
                <h2 className="font-display text-base font-bold text-white">Advanced</h2>
                <Toggle
                  label="Debug / Verbose Logging"
                  desc="Emit extended runtime and launch pipeline diagnostics."
                  checked={config.verboseLogging}
                  onChange={(v) => setField('verboseLogging', v)}
                />
                <Toggle
                  label="Capture Crash Details"
                  desc="Save device memory and stacktrace details into crash-reports/."
                  checked={config.crashDetails}
                  onChange={(v) => setField('crashDetails', v)}
                />
                <div className="flex flex-wrap gap-2 pt-1">
                  <button
                    type="button"
                    onClick={onRefreshManifest}
                    className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl border border-white/15 bg-white/[0.05] px-4 text-xs font-semibold text-slate-200 hover:border-purple-400/50"
                  >
                    <RefreshCw className="h-3.5 w-3.5" />
                    Refresh Manifest
                  </button>
                  <button
                    type="button"
                    onClick={onResetAll}
                    className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl border border-rose-500/40 bg-rose-500/12 px-4 text-xs font-semibold text-rose-200 hover:bg-rose-500/20"
                  >
                    <RotateCcw className="h-3.5 w-3.5" />
                    Reset Launcher Settings
                  </button>
                </div>

                {/* Reset First-Time Setup lives ONLY inside Advanced Diagnostics */}
                <div className="mt-2 rounded-xl border border-amber-500/30 bg-amber-500/[0.06] p-4">
                  <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
                    <div className="min-w-0">
                      <p className="text-xs font-bold text-amber-100">
                        Advanced Diagnostics · Reset First-Time Setup
                      </p>
                      <p className="mt-0.5 text-[11px] text-amber-100/75">
                        Status:{' '}
                        <span className="font-mono">
                          {setupCompleted ? 'setupCompleted = true (auto-hidden)' : 'pending'}
                        </span>
                        . Re-enables the initial onboarding wizard without deleting valid files or
                        profiles.
                      </p>
                    </div>
                    {!confirmResetSetup ? (
                      <button
                        type="button"
                        onClick={() => setConfirmResetSetup(true)}
                        className="inline-flex min-h-[38px] shrink-0 items-center gap-1.5 rounded-xl border border-amber-400/45 bg-amber-500/15 px-4 text-xs font-semibold text-amber-100 hover:bg-amber-500/25"
                      >
                        <RotateCcw className="h-3.5 w-3.5" />
                        Reset First-Time Setup
                      </button>
                    ) : (
                      <div className="flex shrink-0 items-center gap-2">
                        <button
                          type="button"
                          onClick={() => setConfirmResetSetup(false)}
                          className="inline-flex min-h-[36px] items-center rounded-xl border border-white/15 bg-white/[0.06] px-3 text-xs font-semibold text-slate-200 hover:bg-white/12"
                        >
                          Cancel
                        </button>
                        <button
                          type="button"
                          onClick={() => {
                            setConfirmResetSetup(false);
                            onResetSetup();
                          }}
                          className="inline-flex min-h-[36px] items-center gap-1.5 rounded-xl border border-rose-400/55 bg-rose-600/30 px-3 text-xs font-bold text-white hover:bg-rose-600/45"
                        >
                          <RotateCcw className="h-3.5 w-3.5" />
                          Confirm Reset
                        </button>
                      </div>
                    )}
                  </div>
                </div>
              </section>

              <PerformanceView
                config={config}
                savedProfiles={savedProfiles}
                activity={activity}
                onClearActivity={onClearActivity}
              />
            </div>
          )}

          {section === 'about' && (
            <AuditView
              manifest={manifest}
              manifestLoading={manifestLoading}
              onRefreshManifest={onRefreshManifest}
              componentStatus={componentStatus}
              onExportZip={onExportZip}
            />
          )}
        </div>
      </div>
    </div>
  );
}

function Row({ label, desc, children }: { label: string; desc: string; children: React.ReactNode }) {
  return (
    <div className="flex flex-col justify-between gap-3 rounded-xl border border-white/[0.08] bg-white/[0.04] p-4 sm:flex-row sm:items-center">
      <div className="min-w-0">
        <p className="text-xs font-bold text-white">{label}</p>
        <p className="mt-0.5 text-[11px] text-slate-300/80">{desc}</p>
      </div>
      <div className="shrink-0">{children}</div>
    </div>
  );
}

function ScaleSlider({
  label,
  value,
  min,
  max,
  onChange,
}: {
  label: string;
  value: number;
  min: number;
  max: number;
  onChange: (next: number) => void;
}) {
  return (
    <div className="rounded-xl border border-white/[0.08] bg-white/[0.04] p-3.5">
      <div className="flex items-center justify-between text-xs">
        <span className="font-bold text-white">{label}</span>
        <span className="font-mono nx-tabular text-purple-200">{value}%</span>
      </div>
      <input
        type="range"
        min={min}
        max={max}
        step={1}
        value={value}
        onChange={(e) => onChange(Number(e.target.value))}
        className="mt-2 w-full accent-purple-500"
      />
    </div>
  );
}

function Toggle({
  label,
  desc,
  checked,
  onChange,
}: {
  label: string;
  desc: string;
  checked: boolean;
  onChange: (next: boolean) => void;
}) {
  return (
    <div className="flex items-center justify-between gap-4 rounded-xl border border-white/[0.08] bg-white/[0.04] p-4">
      <div className="min-w-0">
        <p className="text-xs font-bold text-white">{label}</p>
        <p className="mt-0.5 text-[11px] text-slate-300/80">{desc}</p>
      </div>
      <button
        type="button"
        role="switch"
        aria-checked={checked}
        onClick={() => onChange(!checked)}
        className={`relative h-6 w-11 shrink-0 rounded-full transition-colors ${
          checked ? 'bg-[var(--nx-accent)]' : 'bg-white/15'
        }`}
      >
        <span
          className={`absolute top-0.5 h-5 w-5 rounded-full bg-white shadow transition-transform ${
            checked ? 'left-5' : 'left-0.5'
          }`}
        />
      </button>
    </div>
  );
}
