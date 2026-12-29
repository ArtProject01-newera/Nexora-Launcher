import { useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  Box,
  Coffee,
  Cpu,
  Download,
  Gamepad2,
  HardDrive,
  Info,
  Monitor,
  Palette,
  Plus,
  RefreshCw,
  RotateCcw,
  Search,
  Settings,
  Sliders,
  Trash2,
  Volume2,
  Wrench,
} from 'lucide-react';
import type {
  AccentPreset,
  ComponentStatusResponse,
  ControlButtonConfig,
  LaunchConfigModel,
  MojangManifest,
  NavTabId,
  SystemDeviceInfo,
} from '../types';
import { STORAGE_KEYS, downloadJsonFile, readStorage, writeStorage } from '../utils/storage';

type SettingsCategoryId =
  | 'general'
  | 'java'
  | 'memory'
  | 'renderer'
  | 'video'
  | 'controls'
  | 'gamepad'
  | 'audio'
  | 'storage'
  | 'advanced'
  | 'appearance'
  | 'about';

const CATEGORIES: Array<{
  id: SettingsCategoryId;
  label: string;
  desc: string;
  icon: typeof Settings;
  keywords: string;
}> = [
  { id: 'general', label: 'General', desc: 'Language, startup & device info', icon: Settings, keywords: 'language startup boot device architecture android version confirm' },
  { id: 'java', label: 'Java & Runtime', desc: 'OpenJDK & JVM arguments', icon: Coffee, keywords: 'java jdk jvm args path' },
  { id: 'memory', label: 'Memory', desc: 'RAM allocation & safety', icon: Cpu, keywords: 'ram memory heap 3gb' },
  { id: 'renderer', label: 'Renderer', desc: 'GL4ES, ANGLE, Zink, VirGL', icon: Box, keywords: 'opengl vulkan gl4es angle zink virgl' },
  { id: 'video', label: 'Video & Graphics', desc: 'Scale, FPS cap & display', icon: Monitor, keywords: 'resolution fps vsync notch fullscreen' },
  { id: 'controls', label: 'Controls', desc: 'Landscape touch editor', icon: Sliders, keywords: 'touch buttons joystick sensitivity layout' },
  { id: 'gamepad', label: 'Gamepad', desc: 'Controller detection & curve', icon: Gamepad2, keywords: 'controller xbox playstation deadzone' },
  { id: 'audio', label: 'Audio', desc: 'OpenAL Soft & buffers', icon: Volume2, keywords: 'sound openal opensl aaudio volume' },
  { id: 'storage', label: 'Storage & Files', desc: 'Scoped storage & cache', icon: HardDrive, keywords: 'saf folder cache backup export' },
  { id: 'advanced', label: 'Advanced', desc: 'Diagnostics & TLS fallback', icon: Wrench, keywords: 'debug crash tls ssl gc reset' },
  { id: 'appearance', label: 'Appearance', desc: 'Accent, density & motion', icon: Palette, keywords: 'theme purple color compact splash sidebar' },
  { id: 'about', label: 'About & Updates', desc: 'Version & manifest check', icon: Info, keywords: 'update version build info' },
];

const DEFAULT_BUTTONS: ControlButtonConfig[] = [
  { id: 'btn_jump', label: 'JUMP', binding: 'KEY_SPACE', x: 0.84, y: 0.72, width: 0.12, height: 0.16, opacity: 0.78, toggleable: false },
  { id: 'btn_sneak', label: 'SNK', binding: 'KEY_LEFT_SHIFT', x: 0.71, y: 0.74, width: 0.1, height: 0.14, opacity: 0.74, toggleable: true },
  { id: 'btn_sprint', label: 'SPR', binding: 'KEY_LEFT_CONTROL', x: 0.05, y: 0.34, width: 0.09, height: 0.12, opacity: 0.74, toggleable: true },
  { id: 'btn_inv', label: 'INV', binding: 'KEY_E', x: 0.46, y: 0.83, width: 0.09, height: 0.12, opacity: 0.75, toggleable: false },
  { id: 'btn_atk', label: 'ATK', binding: 'MOUSE_LEFT', x: 0.73, y: 0.52, width: 0.1, height: 0.14, opacity: 0.76, toggleable: false },
  { id: 'btn_use', label: 'USE', binding: 'MOUSE_RIGHT', x: 0.86, y: 0.52, width: 0.1, height: 0.14, opacity: 0.76, toggleable: false },
  { id: 'btn_scrl_up', label: 'S+', binding: 'MOUSE_SCROLL_UP', x: 0.88, y: 0.3, width: 0.08, height: 0.11, opacity: 0.68, toggleable: false },
  { id: 'btn_scrl_dn', label: 'S-', binding: 'MOUSE_SCROLL_DOWN', x: 0.78, y: 0.3, width: 0.08, height: 0.11, opacity: 0.68, toggleable: false },
  { id: 'btn_drop', label: 'Q', binding: 'KEY_Q', x: 0.35, y: 0.83, width: 0.08, height: 0.12, opacity: 0.68, toggleable: false },
  { id: 'btn_chat', label: 'CHAT', binding: 'KEY_T', x: 0.57, y: 0.83, width: 0.09, height: 0.12, opacity: 0.68, toggleable: false },
  { id: 'btn_esc', label: 'ESC', binding: 'KEY_ESCAPE', x: 0.03, y: 0.04, width: 0.08, height: 0.11, opacity: 0.72, toggleable: false },
];

const BINDING_OPTIONS = [
  'KEY_SPACE',
  'KEY_LEFT_SHIFT',
  'KEY_LEFT_CONTROL',
  'KEY_E',
  'KEY_Q',
  'KEY_F',
  'KEY_T',
  'KEY_ESCAPE',
  'KEY_F3',
  'KEY_F5',
  'KEY_W',
  'KEY_A',
  'KEY_S',
  'KEY_D',
  'MOUSE_LEFT',
  'MOUSE_RIGHT',
  'MOUSE_MIDDLE',
  'MOUSE_SCROLL_UP',
  'MOUSE_SCROLL_DOWN',
];

interface StoredControlsState {
  buttons: ControlButtonConfig[];
  joystickEnabled: boolean;
  joystickX: number;
  joystickY: number;
  joystickSize: number;
  mouseSensitivity: number;
  scrollSensitivity: number;
  invertY: boolean;
}

interface ControlsConfigViewProps {
  config: LaunchConfigModel;
  detectedAbi: 'arm64-v8a' | 'armeabi-v7a';
  systemInfo: SystemDeviceInfo | null;
  onConfigChange: (next: LaunchConfigModel) => void;
  onResetAll: () => void;
  onClearCache: () => void;
  onRefreshManifest: () => void;
  onNavigateAbout: () => void;
  manifest: MojangManifest | null;
  componentStatus: ComponentStatusResponse | null;
  onNotify: (title: string, detail: string) => void;
}

export function ControlsConfigView({
  config,
  detectedAbi,
  systemInfo,
  onConfigChange,
  onResetAll,
  onClearCache,
  onRefreshManifest,
  onNavigateAbout,
  manifest,
  componentStatus,
  onNotify,
}: ControlsConfigViewProps) {
  const [category, setCategory] = useState<SettingsCategoryId>('general');
  const [catQuery, setCatQuery] = useState('');

  // Persisted touch control editor state
  const storedControls = readStorage<Partial<StoredControlsState>>(STORAGE_KEYS.controls, {});
  const [buttons, setButtons] = useState<ControlButtonConfig[]>(
    Array.isArray(storedControls.buttons) && storedControls.buttons.length > 0
      ? storedControls.buttons
      : DEFAULT_BUTTONS
  );
  const [selectedId, setSelectedId] = useState<string>(buttons[0]?.id ?? 'btn_jump');
  const [joystickEnabled, setJoystickEnabled] = useState<boolean>(storedControls.joystickEnabled ?? true);
  const [joystickX, setJoystickX] = useState<number>(storedControls.joystickX ?? 0.04);
  const [joystickY, setJoystickY] = useState<number>(storedControls.joystickY ?? 0.5);
  const [joystickSize, setJoystickSize] = useState<number>(storedControls.joystickSize ?? 0.22);
  const [mouseSensitivity, setMouseSensitivity] = useState<number>(storedControls.mouseSensitivity ?? 1.0);
  const [scrollSensitivity, setScrollSensitivity] = useState<number>(storedControls.scrollSensitivity ?? 1.0);
  const [invertY, setInvertY] = useState<boolean>(storedControls.invertY ?? false);

  // Live Gamepad API detection
  const [connectedPads, setConnectedPads] = useState<string[]>([]);
  useEffect(() => {
    const scanPads = () => {
      if (typeof navigator === 'undefined' || typeof navigator.getGamepads !== 'function') {
        setConnectedPads([]);
        return;
      }
      const list = Array.from(navigator.getGamepads())
        .filter((p): p is Gamepad => Boolean(p))
        .map((p) => `${p.id} (${p.buttons.length} buttons)`);
      setConnectedPads(list);
    };
    scanPads();
    window.addEventListener('gamepadconnected', scanPads);
    window.addEventListener('gamepaddisconnected', scanPads);
    return () => {
      window.removeEventListener('gamepadconnected', scanPads);
      window.removeEventListener('gamepaddisconnected', scanPads);
    };
  }, []);

  useEffect(() => {
    writeStorage(STORAGE_KEYS.controls, {
      buttons,
      joystickEnabled,
      joystickX,
      joystickY,
      joystickSize,
      mouseSensitivity,
      scrollSensitivity,
      invertY,
    });
  }, [buttons, joystickEnabled, joystickX, joystickY, joystickSize, mouseSensitivity, scrollSensitivity, invertY]);

  const stageRef = useRef<HTMLDivElement | null>(null);
  const draggingRef = useRef<{ target: 'joystick' | string; offsetX: number; offsetY: number } | null>(null);
  const selected = buttons.find((b) => b.id === selectedId) ?? buttons[0];

  const updateConfig = <K extends keyof LaunchConfigModel>(key: K, value: LaunchConfigModel[K]) => {
    onConfigChange({ ...config, [key]: value });
  };

  const filteredCategories = CATEGORIES.filter((c) => {
    const q = catQuery.trim().toLowerCase();
    if (!q) return true;
    return (
      c.label.toLowerCase().includes(q) ||
      c.desc.toLowerCase().includes(q) ||
      c.keywords.includes(q)
    );
  });

  // Control Layout drag handlers
  const handlePointerDownButton = (e: React.PointerEvent<HTMLButtonElement>, btn: ControlButtonConfig) => {
    const rect = stageRef.current?.getBoundingClientRect();
    if (!rect) return;
    setSelectedId(btn.id);
    const px = (e.clientX - rect.left) / rect.width;
    const py = (e.clientY - rect.top) / rect.height;
    draggingRef.current = { target: btn.id, offsetX: px - btn.x, offsetY: py - btn.y };
    e.currentTarget.setPointerCapture(e.pointerId);
  };

  const handlePointerDownJoystick = (e: React.PointerEvent<HTMLDivElement>) => {
    const rect = stageRef.current?.getBoundingClientRect();
    if (!rect) return;
    const px = (e.clientX - rect.left) / rect.width;
    const py = (e.clientY - rect.top) / rect.height;
    draggingRef.current = { target: 'joystick', offsetX: px - joystickX, offsetY: py - joystickY };
    e.currentTarget.setPointerCapture(e.pointerId);
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLElement>) => {
    const drag = draggingRef.current;
    const rect = stageRef.current?.getBoundingClientRect();
    if (!drag || !rect) return;
    const px = (e.clientX - rect.left) / rect.width;
    const py = (e.clientY - rect.top) / rect.height;
    if (drag.target === 'joystick') {
      setJoystickX(Number(Math.max(0, Math.min(0.8, px - drag.offsetX)).toFixed(3)));
      setJoystickY(Number(Math.max(0, Math.min(0.7, py - drag.offsetY)).toFixed(3)));
      return;
    }
    const target = buttons.find((b) => b.id === drag.target);
    if (!target) return;
    const nx = Math.max(0, Math.min(1 - target.width, px - drag.offsetX));
    const ny = Math.max(0, Math.min(1 - target.height, py - drag.offsetY));
    setButtons((prev) =>
      prev.map((b) =>
        b.id === drag.target ? { ...b, x: Number(nx.toFixed(3)), y: Number(ny.toFixed(3)) } : b
      )
    );
  };

  const handlePointerUp = () => {
    draggingRef.current = null;
  };

  const updateSelected = (patch: Partial<ControlButtonConfig>) => {
    if (!selected) return;
    setButtons((prev) => prev.map((b) => (b.id === selected.id ? { ...b, ...patch } : b)));
  };

  const addButton = () => {
    const id = `btn_${Date.now().toString(36)}`;
    const next: ControlButtonConfig = {
      id,
      label: 'F3',
      binding: 'KEY_F3',
      x: 0.45,
      y: 0.25,
      width: 0.08,
      height: 0.12,
      opacity: 0.72,
      toggleable: false,
    };
    setButtons((prev) => [...prev, next]);
    setSelectedId(id);
  };

  const removeSelected = () => {
    if (!selected || buttons.length <= 1) return;
    const remaining = buttons.filter((b) => b.id !== selected.id);
    setButtons(remaining);
    setSelectedId(remaining[0].id);
  };

  const resetControls = () => {
    setButtons(DEFAULT_BUTTONS);
    setSelectedId('btn_jump');
    setJoystickEnabled(true);
    setJoystickX(0.04);
    setJoystickY(0.5);
    setJoystickSize(0.22);
    setMouseSensitivity(1.0);
    setScrollSensitivity(1.0);
    setInvertY(false);
    onNotify('Reset touch controls', 'Restored default 16:9 schema v2 layout');
  };

  const exportControlsJson = () => {
    downloadJsonFile('nexora_controls.json', {
      schemaVersion: 2,
      name: 'Custom NEXORA Touch Layout',
      joystickEnabled,
      joystickX,
      joystickY,
      joystickSize,
      mouseSensitivity,
      scrollSensitivity,
      invertY,
      buttons,
    });
    onNotify('Exported nexora_controls.json', `${buttons.length} virtual buttons`);
  };

  const exportConfigJson = () => {
    downloadJsonFile('nexora_config.json', config);
    onNotify('Exported nexora_config.json', `RAM ${config.allocatedRamMb} MB · ${config.renderer}`);
  };

  const maxRamMb = detectedAbi === 'armeabi-v7a' ? 2048 : 8192;
  const activeMeta = CATEGORIES.find((c) => c.id === category) ?? CATEGORIES[0];
  const ActiveIcon = activeMeta.icon;

  return (
    <div className="nx-fade-in space-y-4">
      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-end">
        <div>
          <h1 className="font-display text-2xl font-extrabold tracking-tight text-white">
            Launcher <span className="text-[var(--nx-accent-bright)]">Settings</span>
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            All 12 categories persist locally and export cleanly to Android <code>nexora_config.json</code>.
          </p>
        </div>

        <button
          type="button"
          onClick={exportConfigJson}
          className="nx-play-btn inline-flex min-h-[38px] items-center gap-1.5 self-start whitespace-nowrap rounded-xl px-4 py-2 text-xs font-bold text-white"
        >
          <Download className="h-3.5 w-3.5" />
          Export nexora_config.json
        </button>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        {/* Left Category Sidebar */}
        <aside className="nx-panel flex flex-col gap-3 rounded-2xl p-3 lg:col-span-3">
          <div className="relative">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-500" />
            <input
              type="text"
              value={catQuery}
              onChange={(e) => setCatQuery(e.target.value)}
              placeholder="Search settings..."
              className="nx-input w-full rounded-xl py-2 pl-8 pr-3 text-xs placeholder:text-slate-500"
            />
          </div>

          <nav className="flex gap-1.5 overflow-x-auto pb-1 lg:flex-col lg:overflow-x-visible lg:pb-0">
            {filteredCategories.map((item) => {
              const Icon = item.icon;
              const active = category === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => setCategory(item.id)}
                  className={`flex min-h-[40px] shrink-0 items-center gap-2.5 whitespace-nowrap rounded-xl px-3 py-2 text-left text-xs font-semibold transition-colors lg:w-full ${
                    active
                      ? 'nx-nav-active text-white'
                      : 'text-slate-300/85 hover:bg-white/[0.06] hover:text-white'
                  }`}
                >
                  <Icon className="h-4 w-4 shrink-0" />
                  <span className="truncate">{item.label}</span>
                </button>
              );
            })}
          </nav>
        </aside>

        {/* Right Category Detail Panel */}
        <section className="nx-panel rounded-2xl p-5 sm:p-6 lg:col-span-9">
          <div className="mb-5 flex items-center gap-3 border-b border-white/[0.08] pb-4">
            <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-purple-500/20 text-purple-300">
              <ActiveIcon className="h-5 w-5" />
            </span>
            <div>
              <h2 className="font-display text-base font-bold text-white">{activeMeta.label}</h2>
              <p className="text-xs text-slate-400">{activeMeta.desc}</p>
            </div>
          </div>

          {/* 1. GENERAL */}
          {category === 'general' && (
            <div className="space-y-4">
              <SettingRow label="Launcher Language" desc="Preferred interface language synced with Android resourceConfigurations.">
                <select
                  value={config.language}
                  onChange={(e) => updateConfig('language', e.target.value as 'en' | 'id')}
                  className="nx-input rounded-xl px-3 py-2 text-xs"
                >
                  <option value="en">English (en)</option>
                  <option value="id">Bahasa Indonesia (id)</option>
                </select>
              </SettingRow>
              <SettingRow label="Startup Page" desc="Default view opened when launching NEXORA.">
                <select
                  value={config.startupTab}
                  onChange={(e) => updateConfig('startupTab', e.target.value as NavTabId)}
                  className="nx-input rounded-xl px-3 py-2 text-xs"
                >
                  <option value="home">Home Dashboard</option>
                  <option value="installer">Component Installer</option>
                  <option value="versions">Versions</option>
                  <option value="mods">Mods</option>
                </select>
              </SettingRow>
              <div className="rounded-xl border border-white/[0.08] bg-[#0b0e1e] p-4">
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <p className="text-xs font-semibold text-white">Device Architecture</p>
                    <p className="mt-0.5 text-[11px] text-slate-400">
                      Automatically detected from the device and running APK build. Read-only system information.
                    </p>
                  </div>
                  <Cpu className="h-4 w-4 shrink-0 text-sky-400" />
                </div>
                <div className="mt-3 grid grid-cols-1 gap-2 border-t border-white/[0.06] pt-3 text-xs sm:grid-cols-3">
                  <div>
                    <span className="block text-[10px] uppercase tracking-wider text-slate-500">Detected</span>
                    <span className="mt-0.5 block font-mono font-semibold text-white">
                      {systemInfo?.detectedLabel ?? (detectedAbi === 'arm64-v8a' ? 'ARM64' : 'ARMv7')}
                    </span>
                  </div>
                  <div>
                    <span className="block text-[10px] uppercase tracking-wider text-slate-500">APK Build</span>
                    <span className="mt-0.5 block font-mono font-semibold text-purple-300">
                      {systemInfo?.apkBuildLabel ?? (detectedAbi === 'arm64-v8a' ? 'ARM64' : 'ARMv7')}
                    </span>
                  </div>
                  <div>
                    <span className="block text-[10px] uppercase tracking-wider text-slate-500">Android Version</span>
                    <span className="mt-0.5 block font-mono text-[11px] font-medium text-slate-200">
                      {systemInfo?.androidVersion ?? 'Detecting...'}
                    </span>
                  </div>
                </div>
              </div>
              <ToggleRow
                label="Check Mojang manifest on startup"
                desc="Fetches latest official releases automatically on boot."
                checked={config.checkManifestOnBoot}
                onChange={(v) => updateConfig('checkManifestOnBoot', v)}
              />
              <ToggleRow
                label="Confirm destructive actions"
                desc="Guards clearing caches or deleting profiles."
                checked={config.confirmDestructive}
                onChange={(v) => updateConfig('confirmDestructive', v)}
              />
            </div>
          )}

          {/* 2. JAVA & RUNTIME */}
          {category === 'java' && (
            <div className="space-y-4">
              {detectedAbi === 'armeabi-v7a' && (config.javaMajor === 21 || config.javaMajor === 25) && (
                <WarningBanner text="Java 21/25 are ARM64-only targets in NEXORA. Switch to Java 8 or 17 for ARMv7 devices." />
              )}
              <SettingRow label="Active Java Runtime" desc="Used for launching Minecraft Java Edition.">
                <select
                  value={config.javaMajor}
                  onChange={(e) => updateConfig('javaMajor', Number(e.target.value) as 8 | 17 | 21 | 25)}
                  className="nx-input rounded-xl px-3 py-2 font-mono text-xs"
                >
                  <option value={8}>Java 8 (MC ≤ 1.16.5)</option>
                  <option value={17}>Java 17 (MC 1.17 – 1.20.4)</option>
                  <option value={21}>Java 21 (MC 1.20.5+ · ARM64)</option>
                  <option value={25}>Java 25 EA (Optional · ARM64)</option>
                </select>
              </SettingRow>
              <ToggleRow
                label="Auto-select Java by Minecraft version"
                desc="Automatically chooses Java 8, 17, or 21 when changing version."
                checked={config.autoSelectJava}
                onChange={(v) => updateConfig('autoSelectJava', v)}
              />
              <div>
                <label className="block text-xs font-semibold text-white">Custom JAVA_HOME Override</label>
                <p className="text-[11px] text-slate-400">Optional custom runtime directory on Android storage.</p>
                <input
                  type="text"
                  value={config.javaHomeOverride}
                  onChange={(e) => updateConfig('javaHomeOverride', e.target.value)}
                  placeholder="Default (auto-managed runtime)"
                  className="nx-input mt-2 w-full rounded-xl px-3 py-2.5 font-mono text-xs placeholder:text-slate-500"
                />
              </div>
              <div>
                <label className="block text-xs font-semibold text-white">Custom JVM Arguments</label>
                <p className="text-[11px] text-slate-400">Passed directly to Java launcher invocation.</p>
                <textarea
                  rows={3}
                  value={config.customJvmArgs}
                  onChange={(e) => updateConfig('customJvmArgs', e.target.value)}
                  className="nx-input mt-2 w-full rounded-xl px-3 py-2.5 font-mono text-xs"
                />
              </div>
            </div>
          )}

          {/* 3. MEMORY */}
          {category === 'memory' && (
            <div className="space-y-5">
              {config.allocatedRamMb > maxRamMb && (
                <WarningBanner text={`Selected RAM (${config.allocatedRamMb} MB) exceeds ${detectedAbi} recommendation (${maxRamMb} MB).`} />
              )}
              <div className="rounded-xl bg-[#0b0e1e] p-4">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-semibold text-white">Maximum Heap (-Xmx)</span>
                  <span className="font-mono text-sm font-bold nx-tabular text-purple-300">
                    {config.allocatedRamMb} MB ({(config.allocatedRamMb / 1024).toFixed(2)} GB)
                  </span>
                </div>
                <input
                  type="range"
                  min={512}
                  max={maxRamMb}
                  step={256}
                  value={Math.min(config.allocatedRamMb, maxRamMb)}
                  onChange={(e) => updateConfig('allocatedRamMb', Number(e.target.value))}
                  className="mt-3 w-full accent-purple-500"
                />
                <div className="mt-1 flex justify-between font-mono text-[10px] nx-tabular text-slate-500">
                  <span>512 MB</span>
                  <span>Recommended 3 GB devices: 1024–1536 MB</span>
                  <span>{maxRamMb} MB</span>
                </div>
              </div>

              <div className="rounded-xl bg-[#0b0e1e] p-4">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-semibold text-white">Minimum Heap (-Xms)</span>
                  <span className="font-mono text-sm font-bold nx-tabular text-white">
                    {config.minRamMb} MB
                  </span>
                </div>
                <input
                  type="range"
                  min={256}
                  max={Math.min(config.allocatedRamMb, 2048)}
                  step={128}
                  value={Math.min(config.minRamMb, config.allocatedRamMb)}
                  onChange={(e) => updateConfig('minRamMb', Number(e.target.value))}
                  className="mt-3 w-full accent-purple-500"
                />
              </div>

              <ToggleRow
                label="Low-RAM 3 GB safety guard"
                desc="Caps recommended heap to avoid Android OOM killer on 3 GB devices."
                checked={config.lowRamGuard}
                onChange={(v) => updateConfig('lowRamGuard', v)}
              />
            </div>
          )}

          {/* 4. RENDERER */}
          {category === 'renderer' && (
            <div className="space-y-4">
              {detectedAbi === 'armeabi-v7a' && config.renderer === 'ZINK' && (
                <WarningBanner text="Mesa Zink requires ARM64 with Vulkan 1.1+. Select GL4ES or ANGLE for ARMv7." />
              )}
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                {(
                  [
                    ['GL4ES', 'OpenGL ES 2.0 / 3.0 translator', 'ARM64 & ARMv7'],
                    ['ANGLE', 'Google Vulkan / GLES backend', 'ARM64 & ARMv7'],
                    ['ZINK', 'Mesa OpenGL over Vulkan', 'ARM64 only'],
                    ['VIRGL', 'Experimental virtualized GL', 'Testing only'],
                  ] as const
                ).map(([id, desc, abiSupport]) => (
                  <button
                    key={id}
                    type="button"
                    onClick={() => updateConfig('renderer', id)}
                    className={`rounded-xl border p-4 text-left transition-colors ${
                      config.renderer === id
                        ? 'border-purple-400 bg-purple-500/18'
                        : 'border-white/10 bg-[#0b0e1e] hover:border-purple-400/40'
                    }`}
                  >
                    <div className="flex items-center justify-between">
                      <span className="font-display text-sm font-bold text-white">{id}</span>
                      <span className="font-mono text-[11px] text-purple-300">{abiSupport}</span>
                    </div>
                    <p className="mt-1 text-xs text-slate-400">{desc}</p>
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* 5. VIDEO & GRAPHICS */}
          {category === 'video' && (
            <div className="space-y-4">
              <div className="rounded-xl bg-[#0b0e1e] p-4">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-semibold text-white">Resolution Scale</span>
                  <span className="font-mono text-sm font-bold nx-tabular text-purple-300">
                    {Math.round(config.resolutionScale * 100)}%
                  </span>
                </div>
                <input
                  type="range"
                  min={0.5}
                  max={1.0}
                  step={0.05}
                  value={config.resolutionScale}
                  onChange={(e) => updateConfig('resolutionScale', Number(e.target.value))}
                  className="mt-3 w-full accent-purple-500"
                />
              </div>
              <SettingRow label="Frame Rate Cap" desc="Lower values reduce heat and battery drain.">
                <select
                  value={config.fpsLimit}
                  onChange={(e) => updateConfig('fpsLimit', Number(e.target.value))}
                  className="nx-input rounded-xl px-3 py-2 font-mono text-xs"
                >
                  <option value={30}>30 FPS</option>
                  <option value={60}>60 FPS</option>
                  <option value={90}>90 FPS</option>
                  <option value={120}>120 FPS</option>
                  <option value={0}>Unlimited</option>
                </select>
              </SettingRow>
              <ToggleRow
                label="Immersive fullscreen mode"
                desc="Hides Android navigation and status bars during gameplay."
                checked={config.fullscreenImmersive}
                onChange={(v) => updateConfig('fullscreenImmersive', v)}
              />
              <ToggleRow
                label="Ignore display notch / cutout"
                desc="Extends gameplay viewport across full screen width."
                checked={config.ignoreNotch}
                onChange={(v) => updateConfig('ignoreNotch', v)}
              />
              <ToggleRow
                label="Enable VSync"
                desc="Synchronizes frame swap with display refresh rate."
                checked={config.vsyncEnabled}
                onChange={(v) => updateConfig('vsyncEnabled', v)}
              />
            </div>
          )}

          {/* 6. CONTROLS (Interactive 16:9 Drag-and-Drop Editor) */}
          {category === 'controls' && (
            <div className="space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <p className="text-xs text-slate-400">
                  Drag virtual buttons or joystick on the 16:9 stage. Layout saves automatically.
                </p>
                <div className="flex flex-wrap items-center gap-2">
                  <button
                    type="button"
                    onClick={addButton}
                    className="inline-flex min-h-[34px] items-center gap-1 rounded-lg border border-white/15 bg-[#151a31] px-3 text-xs font-medium text-slate-200 hover:border-purple-400/50"
                  >
                    <Plus className="h-3.5 w-3.5" />
                    Add Button
                  </button>
                  <button
                    type="button"
                    onClick={resetControls}
                    className="inline-flex min-h-[34px] items-center gap-1 rounded-lg border border-white/15 px-3 text-xs font-medium text-slate-300 hover:border-purple-400/50"
                  >
                    <RotateCcw className="h-3.5 w-3.5" />
                    Reset
                  </button>
                  <button
                    type="button"
                    onClick={exportControlsJson}
                    className="nx-play-btn inline-flex min-h-[34px] items-center gap-1 rounded-lg px-3.5 text-xs font-bold text-white"
                  >
                    <Download className="h-3.5 w-3.5" />
                    Export JSON
                  </button>
                </div>
              </div>

              <div className="grid grid-cols-1 gap-4 xl:grid-cols-12">
                <div className="space-y-3 xl:col-span-8">
                  <div
                    ref={stageRef}
                    className="relative aspect-video w-full touch-none overflow-hidden rounded-2xl border border-purple-500/25 bg-[#070914]"
                    style={{
                      backgroundImage:
                        'linear-gradient(to right, rgba(139,92,246,0.12) 1px, transparent 1px), linear-gradient(to bottom, rgba(139,92,246,0.12) 1px, transparent 1px)',
                      backgroundSize: '10% 10%',
                    }}
                  >
                    {joystickEnabled && (
                      <div
                        onPointerDown={handlePointerDownJoystick}
                        onPointerMove={handlePointerMove}
                        onPointerUp={handlePointerUp}
                        onPointerCancel={handlePointerUp}
                        style={{
                          left: `${joystickX * 100}%`,
                          top: `${joystickY * 100}%`,
                          width: `${joystickSize * 100}%`,
                          aspectRatio: '1 / 1',
                        }}
                        className="absolute flex cursor-grab items-center justify-center rounded-full border-2 border-purple-400/80 bg-[#121629]/75 select-none active:cursor-grabbing"
                      >
                        <div className="flex h-[36%] w-[36%] items-center justify-center rounded-full bg-[var(--nx-accent)] font-mono text-[10px] font-bold text-white">
                          MOVE
                        </div>
                      </div>
                    )}
                    {buttons.map((btn) => {
                      const isSelected = btn.id === selected?.id;
                      return (
                        <button
                          key={btn.id}
                          type="button"
                          onPointerDown={(e) => handlePointerDownButton(e, btn)}
                          onPointerMove={handlePointerMove}
                          onPointerUp={handlePointerUp}
                          onPointerCancel={handlePointerUp}
                          style={{
                            left: `${btn.x * 100}%`,
                            top: `${btn.y * 100}%`,
                            width: `${btn.width * 100}%`,
                            height: `${btn.height * 100}%`,
                            opacity: btn.opacity,
                          }}
                          className={`absolute flex cursor-grab flex-col items-center justify-center rounded-lg border font-mono text-[11px] font-semibold select-none active:cursor-grabbing ${
                            isSelected
                              ? 'border-purple-400 bg-purple-500/35 text-white'
                              : 'border-white/25 bg-[#191e36]/80 text-slate-100'
                          }`}
                        >
                          <span>{btn.label}</span>
                          {btn.toggleable && (
                            <span className="text-[9px] font-normal text-purple-200">TGL</span>
                          )}
                        </button>
                      );
                    })}
                  </div>

                  <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
                    <div>
                      <label className="text-[11px] nx-tabular text-slate-300">
                        Mouse Sensitivity ({mouseSensitivity.toFixed(1)}x)
                      </label>
                      <input
                        type="range"
                        min={0.2}
                        max={3.0}
                        step={0.1}
                        value={mouseSensitivity}
                        onChange={(e) => setMouseSensitivity(Number(e.target.value))}
                        className="mt-1.5 w-full accent-purple-500"
                      />
                    </div>
                    <div>
                      <label className="text-[11px] nx-tabular text-slate-300">
                        Scroll Sensitivity ({scrollSensitivity.toFixed(1)}x)
                      </label>
                      <input
                        type="range"
                        min={0.2}
                        max={3.0}
                        step={0.1}
                        value={scrollSensitivity}
                        onChange={(e) => setScrollSensitivity(Number(e.target.value))}
                        className="mt-1.5 w-full accent-purple-500"
                      />
                    </div>
                    <div className="flex flex-col justify-center gap-1.5 text-xs text-slate-200">
                      <label className="inline-flex cursor-pointer items-center gap-2">
                        <input
                          type="checkbox"
                          checked={joystickEnabled}
                          onChange={(e) => setJoystickEnabled(e.target.checked)}
                          className="h-3.5 w-3.5 accent-purple-500"
                        />
                        Show joystick
                      </label>
                      <label className="inline-flex cursor-pointer items-center gap-2">
                        <input
                          type="checkbox"
                          checked={invertY}
                          onChange={(e) => setInvertY(e.target.checked)}
                          className="h-3.5 w-3.5 accent-purple-500"
                        />
                        Invert Y axis
                      </label>
                    </div>
                  </div>
                </div>

                <div className="space-y-3 rounded-xl bg-[#0b0e1e] p-4 xl:col-span-4">
                  {selected && (
                    <>
                      <div>
                        <label className="text-[11px] text-slate-400">Label</label>
                        <input
                          type="text"
                          value={selected.label}
                          maxLength={8}
                          onChange={(e) => updateSelected({ label: e.target.value })}
                          className="nx-input mt-1 w-full rounded-lg px-3 py-1.5 font-mono text-xs"
                        />
                      </div>
                      <div>
                        <label className="text-[11px] text-slate-400">Binding</label>
                        <select
                          value={selected.binding}
                          onChange={(e) => updateSelected({ binding: e.target.value })}
                          className="nx-input mt-1 w-full rounded-lg px-3 py-1.5 font-mono text-xs"
                        >
                          {BINDING_OPTIONS.map((opt) => (
                            <option key={opt} value={opt}>
                              {opt}
                            </option>
                          ))}
                        </select>
                      </div>
                      <label className="inline-flex cursor-pointer items-center gap-2 text-xs text-slate-200">
                        <input
                          type="checkbox"
                          checked={Boolean(selected.toggleable)}
                          onChange={(e) => updateSelected({ toggleable: e.target.checked })}
                          className="h-3.5 w-3.5 accent-purple-500"
                        />
                        Toggleable mode
                      </label>
                      <div className="grid grid-cols-2 gap-2.5">
                        <div>
                          <label className="text-[11px] nx-tabular text-slate-400">
                            Width ({Math.round(selected.width * 100)}%)
                          </label>
                          <input
                            type="range"
                            min={0.05}
                            max={0.22}
                            step={0.01}
                            value={selected.width}
                            onChange={(e) => updateSelected({ width: Number(e.target.value) })}
                            className="mt-1 w-full accent-purple-500"
                          />
                        </div>
                        <div>
                          <label className="text-[11px] nx-tabular text-slate-400">
                            Height ({Math.round(selected.height * 100)}%)
                          </label>
                          <input
                            type="range"
                            min={0.08}
                            max={0.28}
                            step={0.01}
                            value={selected.height}
                            onChange={(e) => updateSelected({ height: Number(e.target.value) })}
                            className="mt-1 w-full accent-purple-500"
                          />
                        </div>
                      </div>
                      <div>
                        <label className="text-[11px] nx-tabular text-slate-400">
                          Opacity ({Math.round(selected.opacity * 100)}%)
                        </label>
                        <input
                          type="range"
                          min={0.25}
                          max={1}
                          step={0.05}
                          value={selected.opacity}
                          onChange={(e) => updateSelected({ opacity: Number(e.target.value) })}
                          className="mt-1 w-full accent-purple-500"
                        />
                      </div>
                      <div className="flex items-center justify-between border-t border-white/10 pt-2.5">
                        <span className="font-mono text-[11px] nx-tabular text-slate-500">
                          x:{selected.x.toFixed(2)} y:{selected.y.toFixed(2)}
                        </span>
                        <button
                          type="button"
                          onClick={removeSelected}
                          disabled={buttons.length <= 1}
                          className="inline-flex items-center gap-1 text-xs font-medium text-rose-400 hover:text-rose-300 disabled:opacity-40"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                          Remove
                        </button>
                      </div>
                    </>
                  )}
                </div>
              </div>
            </div>
          )}

          {/* 7. GAMEPAD */}
          {category === 'gamepad' && (
            <div className="space-y-4">
              <div className="rounded-xl bg-[#0b0e1e] p-4">
                <p className="text-xs font-semibold text-white">Connected Controllers (Live Gamepad API)</p>
                {connectedPads.length === 0 ? (
                  <p className="mt-1.5 text-xs text-slate-400">
                    No gamepad detected. Connect a Bluetooth/USB controller and press any button.
                  </p>
                ) : (
                  <ul className="mt-2 space-y-1 font-mono text-xs text-emerald-300">
                    {connectedPads.map((p) => (
                      <li key={p}>• {p}</li>
                    ))}
                  </ul>
                )}
              </div>
              <SettingRow label="Button Mapping Profile" desc="Face button glyph convention.">
                <select
                  value={config.gamepadProfile}
                  onChange={(e) =>
                    updateConfig('gamepadProfile', e.target.value as 'xbox' | 'playstation' | 'generic')
                  }
                  className="nx-input rounded-xl px-3 py-2 text-xs"
                >
                  <option value="xbox">Xbox Layout (A / B / X / Y)</option>
                  <option value="playstation">PlayStation Layout (Cross / Circle)</option>
                  <option value="generic">Generic HID</option>
                </select>
              </SettingRow>
              <div className="rounded-xl bg-[#0b0e1e] p-4">
                <div className="flex justify-between text-xs">
                  <span className="font-semibold text-white">Analog Deadzone</span>
                  <span className="font-mono nx-tabular text-purple-300">
                    {Math.round(config.gamepadDeadzone * 100)}%
                  </span>
                </div>
                <input
                  type="range"
                  min={0.05}
                  max={0.4}
                  step={0.01}
                  value={config.gamepadDeadzone}
                  onChange={(e) => updateConfig('gamepadDeadzone', Number(e.target.value))}
                  className="mt-2.5 w-full accent-purple-500"
                />
              </div>
              <div className="rounded-xl bg-[#0b0e1e] p-4">
                <div className="flex justify-between text-xs">
                  <span className="font-semibold text-white">Look Stick Sensitivity</span>
                  <span className="font-mono nx-tabular text-purple-300">
                    {config.gamepadSensitivity.toFixed(1)}x
                  </span>
                </div>
                <input
                  type="range"
                  min={0.4}
                  max={3.0}
                  step={0.1}
                  value={config.gamepadSensitivity}
                  onChange={(e) => updateConfig('gamepadSensitivity', Number(e.target.value))}
                  className="mt-2.5 w-full accent-purple-500"
                />
              </div>
            </div>
          )}

          {/* 8. AUDIO */}
          {category === 'audio' && (
            <div className="space-y-4">
              <ToggleRow
                label="Enable OpenAL Soft Audio"
                desc="3D positional game audio wired via OpenAlAudioConfigurator.java."
                checked={config.audioEnabled}
                onChange={(v) => updateConfig('audioEnabled', v)}
              />
              <SettingRow label="Audio Output Driver" desc="Maps to ALSOFT_DRIVERS on Android.">
                <select
                  value={config.audioDriver}
                  onChange={(e) => updateConfig('audioDriver', e.target.value as 'opensl' | 'aaudio' | 'null')}
                  className="nx-input rounded-xl px-3 py-2 font-mono text-xs"
                >
                  <option value="opensl">OpenSL ES (Android 5+)</option>
                  <option value="aaudio">AAudio (Low latency, API 27+)</option>
                  <option value="null">Null (Muted / debug)</option>
                </select>
              </SettingRow>
              <SettingRow label="Buffer Size" desc="Larger buffers reduce audio crackling on low-end CPUs.">
                <select
                  value={config.audioBufferSize}
                  onChange={(e) => updateConfig('audioBufferSize', Number(e.target.value) as 512 | 1024 | 2048)}
                  className="nx-input rounded-xl px-3 py-2 font-mono text-xs"
                >
                  <option value={512}>512 frames</option>
                  <option value={1024}>1024 frames</option>
                  <option value={2048}>2048 frames</option>
                </select>
              </SettingRow>
              <div className="rounded-xl bg-[#0b0e1e] p-4">
                <div className="flex justify-between text-xs">
                  <span className="font-semibold text-white">Master Volume</span>
                  <span className="font-mono nx-tabular text-purple-300">{config.masterVolume}%</span>
                </div>
                <input
                  type="range"
                  min={0}
                  max={100}
                  step={5}
                  value={config.masterVolume}
                  onChange={(e) => updateConfig('masterVolume', Number(e.target.value))}
                  className="mt-2.5 w-full accent-purple-500"
                />
              </div>
            </div>
          )}

          {/* 9. STORAGE & FILES */}
          {category === 'storage' && (
            <div className="space-y-4">
              <SettingRow label="Storage Backend Mode" desc="Android app directory access policy.">
                <select
                  value={config.storageMode}
                  onChange={(e) => updateConfig('storageMode', e.target.value as 'scoped' | 'saf')}
                  className="nx-input rounded-xl px-3 py-2 text-xs"
                >
                  <option value="scoped">App-Specific Scoped Storage</option>
                  <option value="saf">Storage Access Framework (SAF)</option>
                </select>
              </SettingRow>
              <ToggleRow
                label="Isolate version profiles"
                desc="Separate mods and config folders per profile."
                checked={config.isolateProfiles}
                onChange={(v) => updateConfig('isolateProfiles', v)}
              />
              <ToggleRow
                label="Auto-clean temporary cache"
                desc="Removes stale temporary download chunks after install."
                checked={config.autoCleanCache}
                onChange={(v) => updateConfig('autoCleanCache', v)}
              />
              <div className="flex flex-wrap gap-2.5 border-t border-white/[0.08] pt-4">
                <button
                  type="button"
                  onClick={exportConfigJson}
                  className="inline-flex min-h-[38px] items-center gap-2 rounded-xl border border-purple-500/40 bg-purple-500/15 px-4 text-xs font-semibold text-purple-200 hover:bg-purple-500/25"
                >
                  <Download className="h-3.5 w-3.5" />
                  Backup Settings JSON
                </button>
                <button
                  type="button"
                  onClick={onClearCache}
                  className="inline-flex min-h-[38px] items-center gap-2 rounded-xl border border-rose-500/35 bg-rose-500/10 px-4 text-xs font-semibold text-rose-200 hover:bg-rose-500/20"
                >
                  <Trash2 className="h-3.5 w-3.5" />
                  Clear Queue &amp; Activity Cache
                </button>
              </div>
            </div>
          )}

          {/* 10. ADVANCED */}
          {category === 'advanced' && (
            <div className="space-y-4">
              <ToggleRow
                label="Verbose launch logging"
                desc="Captures extra bridge & OpenGL diagnostics in logs/."
                checked={config.verboseLogging}
                onChange={(v) => updateConfig('verboseLogging', v)}
              />
              <ToggleRow
                label="Detailed crash report collector"
                desc="Includes JVM flags & ABI summary in crash-reports/."
                checked={config.crashDetails}
                onChange={(v) => updateConfig('crashDetails', v)}
              />
              <ToggleRow
                label="Legacy SSL/TLS 1.2 compatibility"
                desc="Recommended for Android 5.0–6.0 (API 21–23) devices."
                checked={config.legacyTlsFallback}
                onChange={(v) => updateConfig('legacyTlsFallback', v)}
              />
              <ToggleRow
                label="Force periodic GC hint"
                desc="Helps reduce memory spikes on 3 GB RAM devices."
                checked={config.forceMemoryGC}
                onChange={(v) => updateConfig('forceMemoryGC', v)}
              />
              <div className="border-t border-white/[0.08] pt-4">
                <button
                  type="button"
                  onClick={onResetAll}
                  className="inline-flex min-h-[38px] items-center gap-2 rounded-xl border border-rose-500/40 bg-rose-500/12 px-4 text-xs font-semibold text-rose-200 hover:bg-rose-500/22"
                >
                  <RotateCcw className="h-3.5 w-3.5" />
                  Reset All 12 Categories to Default
                </button>
              </div>
            </div>
          )}

          {/* 11. APPEARANCE */}
          {category === 'appearance' && (
            <div className="space-y-4">
              <div>
                <p className="text-xs font-semibold text-white">Accent Palette</p>
                <p className="text-[11px] text-slate-400">Live updates global NEXORA CSS design tokens.</p>
                <div className="mt-2.5 grid grid-cols-3 gap-2.5">
                  {(
                    [
                      ['purple', 'NEXORA Purple', '#8b5cf6'],
                      ['violet', 'Royal Violet', '#9333ea'],
                      ['indigo', 'Indigo Dusk', '#6366f1'],
                    ] as Array<[AccentPreset, string, string]>
                  ).map(([preset, label, swatch]) => (
                    <button
                      key={preset}
                      type="button"
                      onClick={() => updateConfig('accentPreset', preset)}
                      className={`flex items-center gap-2.5 rounded-xl border p-3 text-left text-xs font-semibold transition-colors ${
                        config.accentPreset === preset
                          ? 'border-purple-400 bg-purple-500/15 text-white'
                          : 'border-white/10 bg-[#0b0e1e] text-slate-300 hover:border-white/25'
                      }`}
                    >
                      <span className="h-4 w-4 shrink-0 rounded-full" style={{ backgroundColor: swatch }} />
                      <span className="truncate">{label}</span>
                    </button>
                  ))}
                </div>
              </div>
              <SettingRow label="Interface Density" desc="Compact reduces outer viewport padding.">
                <select
                  value={config.uiDensity}
                  onChange={(e) => updateConfig('uiDensity', e.target.value as 'comfortable' | 'compact')}
                  className="nx-input rounded-xl px-3 py-2 text-xs"
                >
                  <option value="comfortable">Comfortable</option>
                  <option value="compact">Compact</option>
                </select>
              </SettingRow>
              <ToggleRow
                label="Compact icon-only sidebar"
                desc="Collapses desktop navigation rail to save horizontal space."
                checked={config.sidebarCollapsed}
                onChange={(v) => updateConfig('sidebarCollapsed', v)}
              />
              <ToggleRow
                label="Reduced motion"
                desc="Disables entrance and hover transitions for low-end devices."
                checked={config.reducedMotion}
                onChange={(v) => updateConfig('reducedMotion', v)}
              />
              <ToggleRow
                label="Show startup splash screen"
                desc="Displays official NEXORA logo briefly on boot."
                checked={config.showSplash}
                onChange={(v) => updateConfig('showSplash', v)}
              />
            </div>
          )}

          {/* 12. ABOUT & UPDATES */}
          {category === 'about' && (
            <div className="space-y-4">
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <div className="rounded-xl bg-[#0b0e1e] p-4">
                  <p className="text-[11px] text-slate-400">Launcher Version</p>
                  <p className="mt-1 font-mono text-base font-bold text-white">v0.1.0-alpha</p>
                </div>
                <div className="rounded-xl bg-[#0b0e1e] p-4">
                  <p className="text-[11px] text-slate-400">Latest Mojang Release</p>
                  <p className="mt-1 font-mono text-base font-bold nx-tabular text-purple-300">
                    {manifest?.latest.release ?? 'Not synced'}
                  </p>
                </div>
                <div className="rounded-xl bg-[#0b0e1e] p-4">
                  <p className="text-[11px] text-slate-400">Component Readiness</p>
                  <p className="mt-1 font-mono text-sm font-bold nx-tabular text-white">
                    {componentStatus
                      ? `${componentStatus.components.filter((c) => c.supportedOnAbi && c.available).length}/${componentStatus.components.filter((c) => c.supportedOnAbi).length} (${detectedAbi})`
                      : 'Pending scan'}
                  </p>
                </div>
                <div className="rounded-xl bg-[#0b0e1e] p-4">
                  <p className="text-[11px] text-slate-400">Package ID</p>
                  <p className="mt-1 font-mono text-sm font-bold text-white">com.nexora.launcher</p>
                </div>
              </div>

              <div className="flex flex-wrap gap-2.5">
                <button
                  type="button"
                  onClick={onRefreshManifest}
                  className="nx-play-btn inline-flex min-h-[38px] items-center gap-2 rounded-xl px-4 text-xs font-bold text-white"
                >
                  <RefreshCw className="h-3.5 w-3.5" />
                  Check Mojang Manifest Updates
                </button>
                <button
                  type="button"
                  onClick={onNavigateAbout}
                  className="inline-flex min-h-[38px] items-center gap-2 rounded-xl border border-white/15 bg-[#151a31] px-4 text-xs font-semibold text-slate-200 hover:border-purple-400/50"
                >
                  Open Full About &amp; Licenses
                </button>
              </div>
            </div>
          )}
        </section>
      </div>
    </div>
  );
}

function SettingRow({
  label,
  desc,
  children,
}: {
  label: string;
  desc: string;
  children: React.ReactNode;
}) {
  return (
    <div className="flex flex-col justify-between gap-3 rounded-xl bg-[#0b0e1e] p-4 sm:flex-row sm:items-center">
      <div className="min-w-0">
        <p className="text-xs font-bold text-white">{label}</p>
        <p className="mt-0.5 text-[11px] text-slate-400">{desc}</p>
      </div>
      <div className="shrink-0">{children}</div>
    </div>
  );
}

function ToggleRow({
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
    <div className="flex items-center justify-between gap-4 rounded-xl bg-[#0b0e1e] p-4">
      <div className="min-w-0">
        <p className="text-xs font-bold text-white">{label}</p>
        <p className="mt-0.5 text-[11px] text-slate-400">{desc}</p>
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

function WarningBanner({ text }: { text: string }) {
  return (
    <div className="flex items-start gap-2.5 rounded-xl border border-amber-500/35 bg-amber-500/10 px-4 py-3 text-xs text-amber-200">
      <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-400" />
      <span>{text}</span>
    </div>
  );
}
