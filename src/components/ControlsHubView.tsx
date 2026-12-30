import { useEffect, useMemo, useRef, useState } from 'react';
import {
  Check,
  Copy,
  Download,
  Gamepad2,
  Keyboard,
  LayoutTemplate,
  Maximize2,
  MousePointer2,
  Plus,
  RotateCcw,
  Smartphone,
  Trash2,
  Upload,
  X,
} from 'lucide-react';
import type {
  ControlPresetId,
  ControlProfileData,
  ControlProfileKind,
  ControlsStoreState,
  JoystickConfig,
  LaunchConfigModel,
} from '../types';
import {
  PRESET_META,
  PROFILE_KINDS,
  buildPresetLayout,
  createInitialProfiles,
  defaultJoystick,
  isValidControlButton,
  loadControlsStore,
  saveControlsStore,
} from '../utils/controlDefaults';
import { downloadJsonFile } from '../utils/storage';
import { ControlIcon } from './ControlIcon';
import { TouchControlEditor } from './TouchControlEditor';

type ControlTabId = 'touchscreen' | 'gamepad' | 'keyboard' | 'mouse';

interface ControlsHubViewProps {
  config: LaunchConfigModel;
  onConfigChange: (updater: (prev: LaunchConfigModel) => LaunchConfigModel) => void;
  onNotify: (title: string, detail: string) => void;
}

const KEYBOARD_SHORTCUTS = [
  { action: 'Move Forward / Left / Back / Right', key: 'W / A / S / D' },
  { action: 'Jump', key: 'Space' },
  { action: 'Sneak / Sprint', key: 'Left Shift / Left Ctrl' },
  { action: 'Hotbar Slots', key: '1 – 9' },
  { action: 'Inventory', key: 'E' },
  { action: 'Drop Item', key: 'Q' },
  { action: 'Swap Offhand', key: 'F' },
  { action: 'Chat / Command', key: 'T / /' },
  { action: 'Player List', key: 'Tab' },
  { action: 'Hide / Show HUD', key: 'F1' },
  { action: 'Screenshot', key: 'F2' },
  { action: 'Debug Screen', key: 'F3' },
  { action: 'Perspective Toggle', key: 'F5' },
  { action: 'Fullscreen Toggle', key: 'F11' },
  { action: 'Pause / Game Menu', key: 'Escape' },
];

export function ControlsHubView({ config, onConfigChange, onNotify }: ControlsHubViewProps) {
  const [tab, setTab] = useState<ControlTabId>('touchscreen');
  const [store, setStore] = useState<ControlsStoreState>(loadControlsStore);
  const [editorOpen, setEditorOpen] = useState(false);
  const [creatingProfile, setCreatingProfile] = useState(false);
  const [newProfileName, setNewProfileName] = useState('');
  const [newProfileKind, setNewProfileKind] = useState<ControlProfileKind>('custom');
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);
  const [confirmResetPreset, setConfirmResetPreset] = useState<ControlPresetId | null>(null);

  const [lastKeyPressed, setLastKeyPressed] = useState<string | null>(null);
  const [gamepads, setGamepads] = useState<Array<{ id: string; buttons: number; axes: number }>>([]);
  const [mouseSensitivity, setMouseSensitivity] = useState<number>(1.0);
  const [invertY, setInvertY] = useState(false);
  const [invertScroll, setInvertScroll] = useState(false);
  const importRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    saveControlsStore(store);
  }, [store]);

  // Real browser Gamepad API polling when Gamepad tab is open
  useEffect(() => {
    if (tab !== 'gamepad' || typeof navigator.getGamepads !== 'function') return;
    const poll = () => {
      const list = Array.from(navigator.getGamepads())
        .filter((g): g is Gamepad => Boolean(g))
        .map((g) => ({ id: g.id, buttons: g.buttons.length, axes: g.axes.length }));
      setGamepads(list);
    };
    poll();
    const timer = window.setInterval(poll, 700);
    window.addEventListener('gamepadconnected', poll);
    window.addEventListener('gamepaddisconnected', poll);
    return () => {
      window.clearInterval(timer);
      window.removeEventListener('gamepadconnected', poll);
      window.removeEventListener('gamepaddisconnected', poll);
    };
  }, [tab]);

  // Real keyboard key capture listener when Keyboard tab is active
  useEffect(() => {
    if (tab !== 'keyboard') return;
    const handler = (e: KeyboardEvent) => {
      setLastKeyPressed(`${e.key === ' ' ? 'Space' : e.key} (${e.code})`);
    };
    window.addEventListener('keydown', handler);
    return () => window.removeEventListener('keydown', handler);
  }, [tab]);

  const activeProfile = useMemo<ControlProfileData>(
    () => store.profiles.find((p) => p.id === store.activeProfileId) ?? store.profiles[0],
    [store]
  );

  const visibleButtonsCount = useMemo(
    () => activeProfile.buttons.filter((b) => b.visible !== false).length,
    [activeProfile]
  );

  const updateActiveProfile = (updater: (prev: ControlProfileData) => ControlProfileData) => {
    setStore((prev) => ({
      ...prev,
      profiles: prev.profiles.map((p) =>
        p.id === activeProfile.id
          ? { ...updater(p), updatedAt: new Date().toISOString() }
          : p
      ),
    }));
  };

  const updateActiveJoystick = (patch: Partial<JoystickConfig>) => {
    updateActiveProfile((p) => ({
      ...p,
      joystick: { ...p.joystick, ...patch },
    }));
  };

  const handleSaveFromEditor = (updated: ControlProfileData) => {
    setStore((prev) => ({
      ...prev,
      profiles: prev.profiles.map((p) =>
        p.id === updated.id ? { ...updated, updatedAt: new Date().toISOString() } : p
      ),
    }));
    setEditorOpen(false);
    onNotify('Control profile saved', `${updated.name} (${updated.buttons.length} buttons)`);
  };

  const handleSaveAsNewFromEditor = (draft: ControlProfileData, name: string) => {
    const trimmed = name.trim() || `${draft.name} Copy`;
    const nextId = `prof_${Date.now().toString(36)}`;
    const nextProfile: ControlProfileData = {
      ...draft,
      id: nextId,
      name: trimmed,
      kind: 'custom',
      presetId: 'custom',
      updatedAt: new Date().toISOString(),
    };
    setStore((prev) => ({
      ...prev,
      activeProfileId: nextId,
      profiles: [...prev.profiles, nextProfile],
    }));
    setEditorOpen(false);
    onNotify('Created new profile', `${trimmed} saved with ${nextProfile.buttons.length} buttons`);
  };

  const handleCreateProfile = () => {
    const name = newProfileName.trim() || `${PROFILE_KINDS.find((k) => k.id === newProfileKind)?.label ?? 'Custom'} Profile`;
    const presetForKind: ControlPresetId =
      newProfileKind === 'creative' ? 'classic_java' : newProfileKind === 'parkour' ? 'compact' : 'bedrock';
    const layout = buildPresetLayout(presetForKind);
    const id = `prof_${Date.now().toString(36)}`;
    const next: ControlProfileData = {
      id,
      name,
      kind: newProfileKind,
      presetId: presetForKind,
      joystick: layout.joystick,
      buttons: layout.buttons,
      safeAreaPaddingPct: 2,
      updatedAt: new Date().toISOString(),
    };
    setStore((prev) => ({
      ...prev,
      activeProfileId: id,
      profiles: [...prev.profiles, next],
    }));
    setNewProfileName('');
    setNewProfileKind('custom');
    setCreatingProfile(false);
    onNotify('Profile created', `${name} added to Controls`);
  };

  const handleDuplicateProfile = (source: ControlProfileData) => {
    const id = `prof_${Date.now().toString(36)}`;
    const copy: ControlProfileData = {
      ...source,
      id,
      name: `${source.name} Copy`,
      kind: 'custom',
      joystick: { ...source.joystick },
      buttons: source.buttons.map((b) => ({ ...b })),
      updatedAt: new Date().toISOString(),
    };
    setStore((prev) => ({
      ...prev,
      activeProfileId: id,
      profiles: [...prev.profiles, copy],
    }));
    onNotify('Profile duplicated', copy.name);
  };

  const handleDeleteProfile = (id: string) => {
    if (store.profiles.length <= 1) return;
    setStore((prev) => {
      const remaining = prev.profiles.filter((p) => p.id !== id);
      const nextActive = prev.activeProfileId === id ? remaining[0].id : prev.activeProfileId;
      return { ...prev, activeProfileId: nextActive, profiles: remaining };
    });
    setConfirmDeleteId(null);
    onNotify('Profile deleted', 'Active control profile updated');
  };

  const handleApplyPreset = (presetId: ControlPresetId) => {
    const layout = buildPresetLayout(presetId);
    updateActiveProfile((prev) => ({
      ...prev,
      presetId,
      joystick: layout.joystick,
      buttons: layout.buttons,
    }));
    setConfirmResetPreset(null);
    const label = PRESET_META.find((m) => m.id === presetId)?.label ?? presetId;
    onNotify('Preset applied', `${label} loaded into ${activeProfile.name}`);
  };

  const handleRestoreDefaults = () => {
    const fresh = createInitialProfiles();
    setStore(fresh);
    onNotify('Defaults restored', 'Survival, PvP, Creative, and Parkour profiles reset');
  };

  const handleExportProfile = () => {
    const j = activeProfile.joystick;
    downloadJsonFile(`nexora-controls-${activeProfile.name.toLowerCase().replace(/[^a-z0-9]+/g, '-')}.json`, {
      schemaVersion: 3,
      name: activeProfile.name,
      presetId: activeProfile.presetId,
      activeProfileId: store.activeProfileId,
      // Android ControlLayoutManager backward-compatible top-level fields
      joystickEnabled: j.enabled,
      joystickX: j.x,
      joystickY: j.y,
      joystickSize: j.size,
      joystickOpacity: j.opacity,
      joystickDeadzone: j.deadzone,
      joystickSensitivity: j.sensitivity,
      joystickFloating: j.floating,
      joystickDiagonal: j.diagonalEnabled,
      joystickAutoSprint: j.sprintOnFullPush,
      joystickSprintThreshold: j.autoSprintThreshold,
      gamepadProfile: config.gamepadProfile,
      gamepadDeadzone: config.gamepadDeadzone,
      gamepadSensitivity: config.gamepadSensitivity,
      buttons: activeProfile.buttons,
      profiles: store.profiles,
    });
    onNotify('Exported control profile', `${activeProfile.name} (${store.profiles.length} total profiles)`);
  };

  const handleImportProfile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const parsed = JSON.parse(await file.text()) as unknown;
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        const obj = parsed as Partial<ControlsStoreState> & {
          name?: string;
          presetId?: ControlPresetId;
          buttons?: unknown;
          joystickEnabled?: boolean;
          joystickX?: number;
          joystickY?: number;
          joystickSize?: number;
          joystickOpacity?: number;
          joystickDeadzone?: number;
          joystickSensitivity?: number;
          joystickFloating?: boolean;
          joystickDiagonal?: boolean;
          joystickAutoSprint?: boolean;
          joystickSprintThreshold?: number;
        };
        // Full v3 multi-profile import
        if (Array.isArray(obj.profiles) && obj.profiles.length > 0) {
          const validProfiles = obj.profiles
            .filter((p): p is ControlProfileData => Boolean(p && typeof p.id === 'string' && Array.isArray(p.buttons)))
            .map((p) => ({
              ...p,
              presetId: p.presetId ?? 'custom',
              kind: p.kind ?? 'custom',
              safeAreaPaddingPct: typeof p.safeAreaPaddingPct === 'number' ? p.safeAreaPaddingPct : 2,
              joystick: defaultJoystick(p.joystick),
              buttons: p.buttons.filter(isValidControlButton),
            }))
            .filter((p) => p.buttons.length > 0);
          if (validProfiles.length > 0) {
            const nextActive = validProfiles.some((p) => p.id === obj.activeProfileId)
              ? obj.activeProfileId!
              : validProfiles[0].id;
            setStore({ schemaVersion: 3, activeProfileId: nextActive, profiles: validProfiles });
            onNotify('Imported control profiles', `${validProfiles.length} profiles loaded from ${file.name}`);
            return;
          }
        }
        // Single-profile v2 Android JSON import
        if (Array.isArray(obj.buttons)) {
          const validButtons = obj.buttons.filter(isValidControlButton);
          if (validButtons.length > 0) {
            const importedId = `prof_imp_${Date.now().toString(36)}`;
            const importedProfile: ControlProfileData = {
              id: importedId,
              name: typeof obj.name === 'string' && obj.name.trim() ? obj.name.trim() : file.name.replace(/\.json$/i, ''),
              kind: 'custom',
              presetId: obj.presetId ?? 'custom',
              joystick: defaultJoystick({
                enabled: typeof obj.joystickEnabled === 'boolean' ? obj.joystickEnabled : false,
                x: typeof obj.joystickX === 'number' ? obj.joystickX : 0.04,
                y: typeof obj.joystickY === 'number' ? obj.joystickY : 0.5,
                size: typeof obj.joystickSize === 'number' ? obj.joystickSize : 0.22,
                opacity: typeof obj.joystickOpacity === 'number' ? obj.joystickOpacity : 0.62,
                deadzone: typeof obj.joystickDeadzone === 'number' ? obj.joystickDeadzone : 0.18,
                sensitivity: typeof obj.joystickSensitivity === 'number' ? obj.joystickSensitivity : 1.0,
                floating: typeof obj.joystickFloating === 'boolean' ? obj.joystickFloating : false,
                diagonalEnabled: typeof obj.joystickDiagonal === 'boolean' ? obj.joystickDiagonal : true,
                sprintOnFullPush: typeof obj.joystickAutoSprint === 'boolean' ? obj.joystickAutoSprint : true,
                autoSprintThreshold: typeof obj.joystickSprintThreshold === 'number' ? obj.joystickSprintThreshold : 0.92,
              }),
              buttons: validButtons,
              safeAreaPaddingPct: 2,
              updatedAt: new Date().toISOString(),
            };
            setStore((prev) => ({
              ...prev,
              activeProfileId: importedId,
              profiles: [...prev.profiles, importedProfile],
            }));
            onNotify('Imported control profile', `${importedProfile.name} (${validButtons.length} buttons)`);
            return;
          }
        }
      }
      // Bare button array import
      if (Array.isArray(parsed)) {
        const list = parsed.filter(isValidControlButton);
        if (list.length > 0) {
          const importedId = `prof_imp_${Date.now().toString(36)}`;
          const importedProfile: ControlProfileData = {
            id: importedId,
            name: file.name.replace(/\.json$/i, '') || 'Imported',
            kind: 'custom',
            presetId: 'custom',
            joystick: defaultJoystick({ enabled: false }),
            buttons: list,
            safeAreaPaddingPct: 2,
            updatedAt: new Date().toISOString(),
          };
          setStore((prev) => ({
            ...prev,
            activeProfileId: importedId,
            profiles: [...prev.profiles, importedProfile],
          }));
          onNotify('Imported control profile', `${list.length} buttons loaded from ${file.name}`);
          return;
        }
      }
      throw new Error('Invalid layout JSON: no valid control buttons or profiles found.');
    } catch (err) {
      onNotify('Control import failed', err instanceof Error ? err.message : String(err));
    } finally {
      e.target.value = '';
    }
  };

  const tabs: Array<{ id: ControlTabId; label: string; icon: typeof Smartphone }> = [
    { id: 'touchscreen', label: 'Touchscreen', icon: Smartphone },
    { id: 'gamepad', label: 'Gamepad', icon: Gamepad2 },
    { id: 'keyboard', label: 'Keyboard', icon: Keyboard },
    { id: 'mouse', label: 'Mouse', icon: MousePointer2 },
  ];

  return (
    <div className="nx-fade-in space-y-4">
      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-end">
        <div>
          <h1 className="font-display text-2xl font-extrabold tracking-tight text-white">
            Game <span className="text-[var(--nx-accent-bright)]">Controls</span>
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Advanced Landscape touch control editor with Bedrock-style movement, Java function keys, analog joystick, and full gamepad mapping.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <input ref={importRef} type="file" accept=".json" onChange={handleImportProfile} className="hidden" />
          <button
            type="button"
            onClick={() => importRef.current?.click()}
            className="nx-panel inline-flex min-h-[38px] items-center gap-1.5 rounded-xl px-3.5 text-xs font-semibold text-slate-200 hover:border-purple-400/50"
          >
            <Upload className="h-3.5 w-3.5" />
            Import
          </button>
          <button
            type="button"
            onClick={handleExportProfile}
            className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl border border-purple-500/45 bg-purple-500/15 px-3.5 text-xs font-semibold text-purple-200 hover:bg-purple-500/25"
          >
            <Download className="h-3.5 w-3.5" />
            Export
          </button>
        </div>
      </div>

      {/* 4 Input Tabs */}
      <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
        {tabs.map((item) => {
          const Icon = item.icon;
          const active = tab === item.id;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => setTab(item.id)}
              className={`flex min-h-[44px] items-center justify-center gap-2 rounded-2xl border px-4 text-xs font-bold transition-colors ${
                active
                  ? 'nx-nav-active border-purple-400/60 text-white'
                  : 'nx-panel text-slate-300 hover:border-white/25 hover:text-white'
              }`}
            >
              <Icon className="h-4 w-4" />
              {item.label}
            </button>
          );
        })}
      </div>

      {/* TOUCHSCREEN TAB */}
      {tab === 'touchscreen' && (
        <div className="space-y-4">
          {/* Profile Selector Bar */}
          <section className="nx-panel rounded-2xl p-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div>
                <p className="text-xs font-bold uppercase tracking-wider text-purple-300">Control Profiles</p>
                <p className="mt-0.5 text-[11px] text-slate-400">
                  Each profile saves its own button layout, 360° joystick tuning, and key bindings independently.
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-1.5">
                <button
                  type="button"
                  onClick={() => setCreatingProfile((v) => !v)}
                  className="inline-flex items-center gap-1 rounded-xl border border-purple-400/45 bg-purple-500/15 px-3 py-1.5 text-[11px] font-bold text-purple-100 hover:bg-purple-500/25"
                >
                  <Plus className="h-3.5 w-3.5" />
                  New Profile
                </button>
                <button
                  type="button"
                  onClick={() => handleDuplicateProfile(activeProfile)}
                  className="inline-flex items-center gap-1 rounded-xl border border-white/15 bg-white/[0.04] px-2.5 py-1.5 text-[11px] font-semibold text-slate-200 hover:border-white/30"
                >
                  <Copy className="h-3.5 w-3.5" />
                  Duplicate
                </button>
                {store.profiles.length > 1 && (
                  confirmDeleteId === activeProfile.id ? (
                    <span className="inline-flex items-center gap-1 rounded-xl border border-rose-400/50 bg-rose-500/15 px-2 py-1 text-[11px]">
                      <span className="px-1 font-semibold text-rose-200">Delete?</span>
                      <button
                        type="button"
                        onClick={() => handleDeleteProfile(activeProfile.id)}
                        className="rounded-lg bg-rose-500 px-2 py-0.5 font-bold text-white hover:bg-rose-400"
                      >
                        Yes
                      </button>
                      <button
                        type="button"
                        onClick={() => setConfirmDeleteId(null)}
                        className="rounded-lg bg-white/10 px-2 py-0.5 text-slate-200 hover:bg-white/20"
                      >
                        No
                      </button>
                    </span>
                  ) : (
                    <button
                      type="button"
                      onClick={() => setConfirmDeleteId(activeProfile.id)}
                      className="inline-flex items-center gap-1 rounded-xl border border-white/12 px-2.5 py-1.5 text-[11px] font-semibold text-slate-300 hover:border-rose-400/50 hover:text-rose-200"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                      Delete
                    </button>
                  )
                )}
              </div>
            </div>

            <div className="mt-3 flex flex-wrap gap-2">
              {store.profiles.map((p) => {
                const isActive = p.id === activeProfile.id;
                return (
                  <button
                    key={p.id}
                    type="button"
                    onClick={() => {
                      setStore((prev) => ({ ...prev, activeProfileId: p.id }));
                      setConfirmDeleteId(null);
                    }}
                    className={`inline-flex items-center gap-2 rounded-xl border px-3.5 py-2 text-xs font-bold transition-colors ${
                      isActive
                        ? 'border-purple-400 bg-purple-500/25 text-white shadow-[0_0_16px_rgba(139,53,255,0.3)]'
                        : 'border-white/12 bg-white/[0.03] text-slate-300 hover:border-white/30 hover:text-white'
                    }`}
                  >
                    <span>{p.name}</span>
                    <span className="rounded bg-black/35 px-1.5 py-0.5 font-mono text-[10px] text-slate-300">
                      {p.buttons.length}
                    </span>
                  </button>
                );
              })}
            </div>

            {creatingProfile && (
              <div className="mt-3 flex flex-col gap-2 rounded-xl border border-purple-400/35 bg-[#0b0e1f] p-3 sm:flex-row sm:items-center">
                <input
                  type="text"
                  value={newProfileName}
                  onChange={(e) => setNewProfileName(e.target.value)}
                  placeholder="Profile name (e.g. Bedwars, Skyblock)"
                  className="nx-input flex-1 rounded-xl px-3 py-2 text-xs text-white"
                />
                <select
                  value={newProfileKind}
                  onChange={(e) => setNewProfileKind(e.target.value as ControlProfileKind)}
                  className="nx-input rounded-xl px-3 py-2 text-xs text-white"
                >
                  {PROFILE_KINDS.map((k) => (
                    <option key={k.id} value={k.id}>
                      {k.label}
                    </option>
                  ))}
                </select>
                <div className="flex items-center gap-1.5">
                  <button
                    type="button"
                    onClick={handleCreateProfile}
                    className="inline-flex items-center gap-1 rounded-xl bg-purple-600 px-3 py-2 text-xs font-bold text-white hover:bg-purple-500"
                  >
                    <Check className="h-3.5 w-3.5" />
                    Create
                  </button>
                  <button
                    type="button"
                    onClick={() => setCreatingProfile(false)}
                    className="inline-flex items-center rounded-xl border border-white/15 p-2 text-slate-300 hover:bg-white/10"
                    aria-label="Cancel new profile"
                  >
                    <X className="h-3.5 w-3.5" />
                  </button>
                </div>
              </div>
            )}
          </section>

          {/* Landscape Blank Canvas Preview + Launch CTA */}
          <div className="grid grid-cols-1 gap-4 xl:grid-cols-12">
            <section className="nx-panel rounded-2xl p-4 xl:col-span-8">
              <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
                <div>
                  <p className="font-display text-sm font-bold text-white">
                    {activeProfile.name}{' '}
                    <span className="ml-1 font-mono text-[11px] font-medium text-purple-300">
                      {visibleButtonsCount}/{activeProfile.buttons.length} visible
                    </span>
                  </p>
                  <p className="text-[11px] text-slate-400">
                    Click the canvas or open the fullscreen Landscape blank editor to drag, resize, snap, and live-test inputs.
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => setEditorOpen(true)}
                  className="nx-play-btn inline-flex min-h-[40px] items-center gap-2 rounded-xl px-4 text-xs font-extrabold text-white"
                >
                  <Maximize2 className="h-4 w-4" />
                  Open Landscape Editor
                </button>
              </div>

              <button
                type="button"
                onClick={() => setEditorOpen(true)}
                className="group relative block aspect-[16/9] w-full overflow-hidden rounded-2xl border border-white/15 bg-[#060812] text-left transition-colors hover:border-purple-400/60"
              >
                {/* Subtle preview grid */}
                <div
                  className="pointer-events-none absolute inset-0 opacity-20"
                  style={{
                    backgroundImage:
                      'linear-gradient(to right, rgba(168,85,247,0.22) 1px, transparent 1px), linear-gradient(to bottom, rgba(168,85,247,0.22) 1px, transparent 1px)',
                    backgroundSize: '8% 12.5%',
                  }}
                />

                {/* Joystick thumbnail */}
                {activeProfile.joystick.enabled && (
                  <div
                    className="pointer-events-none absolute flex items-center justify-center rounded-full border-2 border-purple-400/60 bg-slate-900/50"
                    style={{
                      left: `${activeProfile.joystick.x * 100}%`,
                      top: `${activeProfile.joystick.y * 100}%`,
                      width: `${activeProfile.joystick.size * 100}%`,
                      aspectRatio: '1 / 1',
                      opacity: activeProfile.joystick.opacity,
                    }}
                  >
                    <div className="h-2/5 w-2/5 rounded-full border border-purple-200/80 bg-purple-500/45" />
                  </div>
                )}

                {/* Buttons thumbnail */}
                {activeProfile.buttons.map((b) => {
                  const scale = b.scale ?? 1;
                  const hidden = b.visible === false;
                  return (
                    <div
                      key={b.id}
                      style={{
                        left: `${b.x * 100}%`,
                        top: `${b.y * 100}%`,
                        width: `${b.width * 100}%`,
                        height: `${b.height * 100}%`,
                        opacity: hidden ? 0.18 : b.opacity,
                        backgroundColor: b.bgColor || '#12162b',
                        borderRadius: `${Math.min(b.borderRadius ?? 12, 99)}px`,
                        transform: `scale(${scale}) rotate(${b.rotation ?? 0}deg)`,
                      }}
                      className={`pointer-events-none absolute flex flex-col items-center justify-center border border-white/30 px-0.5 text-[7px] font-bold text-white sm:text-[9px] ${
                        hidden ? 'border-dashed border-slate-500' : ''
                      }`}
                    >
                      {b.icon && b.icon !== 'none' ? (
                        <ControlIcon icon={b.icon} className="h-2.5 w-2.5 sm:h-3 sm:w-3" />
                      ) : (
                        <span className="truncate font-mono">{b.label}</span>
                      )}
                    </div>
                  );
                })}

                {/* Hover overlay */}
                <div className="absolute inset-0 flex items-center justify-center bg-[#060812]/45 opacity-0 transition-opacity group-hover:opacity-100">
                  <span className="inline-flex items-center gap-2 rounded-2xl border border-purple-400/70 bg-purple-600/85 px-4 py-2 text-xs font-extrabold text-white shadow-xl">
                    <Maximize2 className="h-4 w-4" />
                    Launch Blank Landscape Canvas
                  </span>
                </div>
              </button>
            </section>

            {/* Quick Joystick Settings */}
            <section className="nx-panel space-y-3 rounded-2xl p-4 xl:col-span-4">
              <div className="flex items-center justify-between">
                <div>
                  <p className="font-display text-sm font-bold text-white">360° Analog Joystick</p>
                  <p className="text-[11px] text-slate-400">Bedrock-style left movement stick</p>
                </div>
                <label className="inline-flex cursor-pointer items-center gap-2 text-xs font-semibold text-purple-200">
                  <input
                    type="checkbox"
                    checked={activeProfile.joystick.enabled}
                    onChange={(e) => updateActiveJoystick({ enabled: e.target.checked })}
                    className="h-4 w-4 accent-purple-500"
                  />
                  {activeProfile.joystick.enabled ? 'On' : 'Off'}
                </label>
              </div>

              <div className="grid grid-cols-2 gap-2 text-[11px]">
                <ToggleChip
                  label="Floating Stick"
                  checked={activeProfile.joystick.floating}
                  onChange={(v) => updateActiveJoystick({ floating: v })}
                />
                <ToggleChip
                  label="Diagonal Move"
                  checked={activeProfile.joystick.diagonalEnabled}
                  onChange={(v) => updateActiveJoystick({ diagonalEnabled: v })}
                />
                <ToggleChip
                  label="Auto Sprint"
                  checked={activeProfile.joystick.sprintOnFullPush}
                  onChange={(v) => updateActiveJoystick({ sprintOnFullPush: v })}
                />
                <ToggleChip
                  label="Dir. Arrows"
                  checked={activeProfile.joystick.showDirectionalArrows}
                  onChange={(v) => updateActiveJoystick({ showDirectionalArrows: v })}
                />
                <ToggleChip
                  label="Sneak Locks Walk"
                  checked={activeProfile.joystick.sneakLocksWalk}
                  onChange={(v) => updateActiveJoystick({ sneakLocksWalk: v })}
                />
              </div>

              <div className="space-y-2.5 pt-1">
                <SliderField
                  label="Deadzone"
                  value={Math.round(activeProfile.joystick.deadzone * 100)}
                  min={0}
                  max={45}
                  suffix="%"
                  onChange={(v) => updateActiveJoystick({ deadzone: Number((v / 100).toFixed(2)) })}
                />
                <SliderField
                  label="Sensitivity"
                  value={Math.round(activeProfile.joystick.sensitivity * 100)}
                  min={40}
                  max={220}
                  suffix="%"
                  onChange={(v) => updateActiveJoystick({ sensitivity: Number((v / 100).toFixed(2)) })}
                />
                <SliderField
                  label="Size"
                  value={Math.round(activeProfile.joystick.size * 100)}
                  min={12}
                  max={36}
                  suffix="%"
                  onChange={(v) => updateActiveJoystick({ size: Number((v / 100).toFixed(2)) })}
                />
                <SliderField
                  label="Opacity"
                  value={Math.round(activeProfile.joystick.opacity * 100)}
                  min={20}
                  max={100}
                  suffix="%"
                  onChange={(v) => updateActiveJoystick({ opacity: Number((v / 100).toFixed(2)) })}
                />
              </div>
            </section>
          </div>

          {/* Preset Layouts */}
          <section className="nx-panel space-y-3 rounded-2xl p-4">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <LayoutTemplate className="h-4 w-4 text-purple-300" />
                <h2 className="font-display text-sm font-bold text-white">Preset Layouts</h2>
              </div>
              <button
                type="button"
                onClick={handleRestoreDefaults}
                className="inline-flex items-center gap-1.5 rounded-xl border border-white/15 px-3 py-1.5 text-[11px] font-semibold text-slate-300 hover:border-white/30 hover:text-white"
              >
                <RotateCcw className="h-3.5 w-3.5" />
                Reset All Profiles
              </button>
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
              {PRESET_META.map((preset) => {
                const isCurrent = activeProfile.presetId === preset.id;
                const confirming = confirmResetPreset === preset.id;
                return (
                  <div
                    key={preset.id}
                    className={`flex flex-col justify-between rounded-2xl border p-3.5 transition-colors ${
                      isCurrent
                        ? 'border-purple-400/70 bg-purple-500/15'
                        : 'border-white/10 bg-[#0b0e1e] hover:border-white/25'
                    }`}
                  >
                    <div>
                      <p className="text-xs font-extrabold text-white">{preset.label}</p>
                      <p className="mt-1 text-[11px] leading-relaxed text-slate-400">{preset.description}</p>
                    </div>
                    <div className="mt-3">
                      {confirming ? (
                        <div className="flex items-center gap-1.5">
                          <button
                            type="button"
                            onClick={() => handleApplyPreset(preset.id)}
                            className="flex-1 rounded-lg bg-purple-600 py-1.5 text-[11px] font-bold text-white hover:bg-purple-500"
                          >
                            Confirm Apply
                          </button>
                          <button
                            type="button"
                            onClick={() => setConfirmResetPreset(null)}
                            className="rounded-lg border border-white/15 px-2.5 py-1.5 text-[11px] text-slate-300"
                          >
                            Cancel
                          </button>
                        </div>
                      ) : (
                        <button
                          type="button"
                          onClick={() => setConfirmResetPreset(preset.id)}
                          className={`w-full rounded-lg border py-1.5 text-[11px] font-bold transition-colors ${
                            isCurrent
                              ? 'border-purple-400/50 bg-purple-500/20 text-purple-100 hover:bg-purple-500/30'
                              : 'border-white/15 bg-white/[0.04] text-slate-200 hover:border-purple-400/50 hover:text-white'
                          }`}
                        >
                          {isCurrent ? 'Re-apply Preset' : 'Apply Preset'}
                        </button>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          </section>
        </div>
      )}

      {/* GAMEPAD TAB (preserved intact) */}
      {tab === 'gamepad' && (
        <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
          <section className="nx-panel space-y-4 rounded-2xl p-5">
            <h2 className="font-display text-sm font-bold text-white">Controller Profile &amp; Tuning</h2>
            <label className="block space-y-1.5 text-xs text-slate-300">
              Mapping Preset
              <select
                value={config.gamepadProfile}
                onChange={(e) =>
                  onConfigChange((prev) => ({
                    ...prev,
                    gamepadProfile: e.target.value as LaunchConfigModel['gamepadProfile'],
                  }))
                }
                className="nx-input w-full rounded-xl px-3 py-2 text-xs text-white"
              >
                <option value="xbox">Xbox Controller</option>
                <option value="playstation">PlayStation DualShock / DualSense</option>
                <option value="generic">Generic Bluetooth / USB HID</option>
              </select>
            </label>
            <SliderField
              label="Stick Deadzone"
              value={Math.round(config.gamepadDeadzone * 100)}
              min={0}
              max={40}
              suffix="%"
              onChange={(v) =>
                onConfigChange((prev) => ({ ...prev, gamepadDeadzone: Number((v / 100).toFixed(2)) }))
              }
            />
            <SliderField
              label="Look Sensitivity"
              value={Math.round(config.gamepadSensitivity * 100)}
              min={25}
              max={250}
              suffix="%"
              onChange={(v) =>
                onConfigChange((prev) => ({ ...prev, gamepadSensitivity: Number((v / 100).toFixed(2)) }))
              }
            />
            <label className="flex items-center justify-between rounded-xl border border-white/10 bg-white/[0.04] px-3.5 py-2.5 text-xs text-slate-200">
              <span>Invert Right-Stick Y Axis</span>
              <input
                type="checkbox"
                checked={invertY}
                onChange={(e) => setInvertY(e.target.checked)}
                className="h-4 w-4 accent-purple-500"
              />
            </label>
          </section>

          <section className="nx-panel space-y-3 rounded-2xl p-5">
            <h2 className="font-display text-sm font-bold text-white">Connected Gamepads (Live API)</h2>
            {gamepads.length === 0 ? (
              <p className="rounded-xl border border-white/10 bg-[#0b0e1e] p-4 text-xs text-slate-400">
                No controller detected by the browser Gamepad API. Connect a PlayStation, Xbox, Bluetooth, or USB controller and press any button. Hardware mapping on Android requires physical device QA.
              </p>
            ) : (
              <div className="space-y-2">
                {gamepads.map((gp, idx) => (
                  <div key={idx} className="rounded-xl border border-emerald-500/35 bg-emerald-950/25 p-3.5 text-xs">
                    <p className="font-semibold text-emerald-200">{gp.id}</p>
                    <p className="mt-1 font-mono text-[11px] text-slate-300">
                      {gp.buttons} buttons · {gp.axes} axes
                    </p>
                  </div>
                ))}
              </div>
            )}
          </section>
        </div>
      )}

      {/* KEYBOARD TAB */}
      {tab === 'keyboard' && (
        <section className="nx-panel space-y-4 rounded-2xl p-5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="font-display text-sm font-bold text-white">External Keyboard Shortcuts</h2>
              <p className="mt-0.5 text-xs text-slate-400">Press any physical key to test live key-code capture.</p>
            </div>
            <div className="rounded-xl border border-purple-500/35 bg-purple-500/12 px-3.5 py-2 font-mono text-xs text-purple-200">
              Last key: {lastKeyPressed ?? 'Waiting for input...'}
            </div>
          </div>

          <div className="divide-y divide-white/[0.06] overflow-hidden rounded-xl border border-white/[0.08] bg-[#0b0e1e]">
            {KEYBOARD_SHORTCUTS.map((row) => (
              <div key={row.action} className="flex items-center justify-between gap-3 px-4 py-2.5 text-xs">
                <span className="text-slate-200">{row.action}</span>
                <code className="rounded-lg border border-white/10 bg-white/[0.05] px-2.5 py-1 font-mono text-[11px] text-purple-200">
                  {row.key}
                </code>
              </div>
            ))}
          </div>
        </section>
      )}

      {/* MOUSE TAB */}
      {tab === 'mouse' && (
        <section className="nx-panel max-w-2xl space-y-4 rounded-2xl p-5">
          <h2 className="font-display text-sm font-bold text-white">Mouse &amp; Pointer Configuration</h2>
          <SliderField
            label="Pointer Sensitivity"
            value={Math.round(mouseSensitivity * 100)}
            min={25}
            max={250}
            suffix="%"
            onChange={(v) => setMouseSensitivity(Number((v / 100).toFixed(2)))}
          />
          <label className="flex items-center justify-between rounded-xl border border-white/10 bg-white/[0.04] px-3.5 py-2.5 text-xs text-slate-200">
            <span>Invert Scroll Wheel Direction</span>
            <input
              type="checkbox"
              checked={invertScroll}
              onChange={(e) => setInvertScroll(e.target.checked)}
              className="h-4 w-4 accent-purple-500"
            />
          </label>
          <p className="text-xs leading-relaxed text-slate-400">
            On Android, external mouse movement, scroll, and button grab are routed through PojavLauncher&apos;s native GLFW input bridge once the compiled native libraries are bundled and verified on hardware.
          </p>
        </section>
      )}

      {/* Fullscreen Blank-Canvas Landscape Touch Control Editor */}
      {editorOpen && (
        <TouchControlEditor
          profile={activeProfile}
          onSave={handleSaveFromEditor}
          onCancel={() => setEditorOpen(false)}
          onSaveAsNew={handleSaveAsNewFromEditor}
        />
      )}
    </div>
  );
}

function ToggleChip({
  label,
  checked,
  onChange,
}: {
  label: string;
  checked: boolean;
  onChange: (next: boolean) => void;
}) {
  return (
    <label className="flex cursor-pointer items-center justify-between gap-2 rounded-xl border border-white/10 bg-white/[0.04] px-2.5 py-2 text-slate-200 hover:border-purple-400/40">
      <span className="truncate">{label}</span>
      <input
        type="checkbox"
        checked={checked}
        onChange={(e) => onChange(e.target.checked)}
        className="h-3.5 w-3.5 shrink-0 accent-purple-500"
      />
    </label>
  );
}

function SliderField({
  label,
  value,
  min,
  max,
  suffix,
  onChange,
}: {
  label: string;
  value: number;
  min: number;
  max: number;
  suffix: string;
  onChange: (next: number) => void;
}) {
  return (
    <label className="block space-y-1 text-xs text-slate-300">
      <div className="flex justify-between">
        <span>{label}</span>
        <span className="font-mono nx-tabular text-purple-200">
          {value}
          {suffix}
        </span>
      </div>
      <input
        type="range"
        min={min}
        max={max}
        value={value}
        onChange={(e) => onChange(Number(e.target.value))}
        className="w-full accent-purple-500"
      />
    </label>
  );
}
