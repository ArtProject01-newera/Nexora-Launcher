import { useRef, useState } from 'react';
import { Download, Plus, RotateCcw, Trash2 } from 'lucide-react';
import type { ControlButtonConfig, LaunchConfigModel } from '../types';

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

function downloadJson(filename: string, data: unknown) {
  const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

interface ControlsConfigViewProps {
  config: LaunchConfigModel;
  onConfigChange: (next: LaunchConfigModel) => void;
}

export function ControlsConfigView({ config, onConfigChange }: ControlsConfigViewProps) {
  const [section, setSection] = useState<'runtime' | 'controls'>('runtime');
  const [buttons, setButtons] = useState<ControlButtonConfig[]>(DEFAULT_BUTTONS);
  const [selectedId, setSelectedId] = useState<string>('btn_jump');

  const [joystickEnabled, setJoystickEnabled] = useState(true);
  const [joystickX, setJoystickX] = useState(0.04);
  const [joystickY, setJoystickY] = useState(0.5);
  const [joystickSize, setJoystickSize] = useState(0.22);
  const [mouseSensitivity, setMouseSensitivity] = useState(1.0);
  const [scrollSensitivity, setScrollSensitivity] = useState(1.0);
  const [invertY, setInvertY] = useState(false);

  const stageRef = useRef<HTMLDivElement | null>(null);
  const draggingRef = useRef<{ target: 'joystick' | string; offsetX: number; offsetY: number } | null>(null);

  const selected = buttons.find((b) => b.id === selectedId) ?? buttons[0];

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

  const resetAll = () => {
    setButtons(DEFAULT_BUTTONS);
    setSelectedId('btn_jump');
    setJoystickEnabled(true);
    setJoystickX(0.04);
    setJoystickY(0.5);
    setJoystickSize(0.22);
    setMouseSensitivity(1.0);
    setScrollSensitivity(1.0);
    setInvertY(false);
  };

  const exportControlsJson = () => {
    downloadJson('nexora_controls.json', {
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
  };

  return (
    <div className="nx-fade-in space-y-5">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="font-display text-2xl font-bold tracking-tight text-white">Settings</h1>
          <p className="mt-1 text-sm text-slate-400">
            Configure Java runtime, RAM allocation, renderer, audio, and landscape touch controls.
            Architecture is detected automatically per APK build.
          </p>
        </div>
        <div className="flex items-center gap-1 rounded-xl bg-[#0B0E1A] p-1 border border-white/10">
          <button
            type="button"
            onClick={() => setSection('runtime')}
            className={`whitespace-nowrap rounded-lg px-3.5 py-1.5 text-xs font-semibold transition-colors ${
              section === 'runtime' ? 'bg-purple-600 text-white' : 'text-slate-400 hover:text-white'
            }`}
          >
            Runtime &amp; RAM
          </button>
          <button
            type="button"
            onClick={() => setSection('controls')}
            className={`whitespace-nowrap rounded-lg px-3.5 py-1.5 text-xs font-semibold transition-colors ${
              section === 'controls' ? 'bg-purple-600 text-white' : 'text-slate-400 hover:text-white'
            }`}
          >
            Touch Controls
          </button>
        </div>
      </div>

      {section === 'runtime' && (
        <section className="nx-panel rounded-2xl p-5 sm:p-6">
          <div className="flex flex-wrap items-center justify-between gap-4 border-b border-white/10 pb-4">
            <div>
              <h2 className="font-display text-base font-bold text-white">
                Runtime &amp; Launch Configuration
              </h2>
              <p className="text-xs text-slate-400">
                Changes sync immediately with the Home launcher panel.
              </p>
            </div>
            <button
              type="button"
              onClick={() => downloadJson('nexora_config.json', config)}
              className="nx-play-btn inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl px-4 py-1.5 text-xs font-semibold text-white"
            >
              <Download className="h-3.5 w-3.5" />
              Export nexora_config.json
            </button>
          </div>

          <div className="mt-5 grid grid-cols-1 gap-5 md:grid-cols-2 lg:grid-cols-3">
            <div>
              <label className="block text-xs text-slate-400">Java Runtime</label>
              <select
                value={config.javaMajor}
                onChange={(e) =>
                  onConfigChange({ ...config, javaMajor: Number(e.target.value) as 8 | 17 | 21 })
                }
                className="mt-1.5 w-full rounded-xl border border-white/10 bg-[#0B0E1A] px-3 py-2.5 font-mono text-sm text-white focus:border-purple-500 focus:outline-none"
              >
                <option value={8}>Java 8 (Minecraft ≤ 1.16.5)</option>
                <option value={17}>Java 17 (Minecraft 1.17 – 1.20.4)</option>
                <option value={21}>Java 21 (Minecraft 1.20.5+)</option>
              </select>
            </div>

            <div>
              <label className="block text-xs text-slate-400">OpenGL Renderer</label>
              <select
                value={config.renderer}
                onChange={(e) =>
                  onConfigChange({
                    ...config,
                    renderer: e.target.value as LaunchConfigModel['renderer'],
                  })
                }
                className="mt-1.5 w-full rounded-xl border border-white/10 bg-[#0B0E1A] px-3 py-2.5 font-mono text-sm text-white focus:border-purple-500 focus:outline-none"
              >
                <option value="GL4ES">GL4ES (OpenGL ES 2.0 / 3.0)</option>
                <option value="ANGLE">ANGLE (Vulkan / GLES)</option>
                <option value="ZINK">Zink (Mesa Vulkan — ARM64 only)</option>
                <option value="VIRGL">VirGL (Experimental)</option>
              </select>
            </div>

            <div>
              <label className="block text-xs tabular-nums text-slate-300">
                Allocated RAM ({config.allocatedRamMb} MB)
              </label>
              <input
                type="range"
                min={512}
                max={8192}
                step={256}
                value={Math.min(config.allocatedRamMb, 8192)}
                onChange={(e) =>
                  onConfigChange({ ...config, allocatedRamMb: Number(e.target.value) })
                }
                className="mt-3 w-full accent-purple-500"
              />
            </div>

            <div>
              <label className="block text-xs tabular-nums text-slate-300">
                Resolution Scale ({Math.round(config.resolutionScale * 100)}%)
              </label>
              <input
                type="range"
                min={0.5}
                max={1}
                step={0.05}
                value={config.resolutionScale}
                onChange={(e) =>
                  onConfigChange({ ...config, resolutionScale: Number(e.target.value) })
                }
                className="mt-3 w-full accent-purple-500"
              />
            </div>

            <div className="flex items-end pb-1">
              <label className="inline-flex cursor-pointer items-center gap-3 text-sm text-slate-200">
                <input
                  type="checkbox"
                  checked={config.audioEnabled}
                  onChange={(e) => onConfigChange({ ...config, audioEnabled: e.target.checked })}
                  className="h-4 w-4 rounded border-slate-600 bg-[#0B0E1A] accent-purple-500"
                />
                OpenAL Soft Audio (OpenSL ES)
              </label>
            </div>
          </div>

          <div className="mt-5">
            <label className="block text-xs text-slate-400">Custom JVM Arguments</label>
            <input
              type="text"
              value={config.customJvmArgs}
              onChange={(e) => onConfigChange({ ...config, customJvmArgs: e.target.value })}
              className="mt-1.5 w-full rounded-xl border border-white/10 bg-[#0B0E1A] px-3 py-2.5 font-mono text-xs text-slate-200 focus:border-purple-500 focus:outline-none"
            />
          </div>
        </section>
      )}

      {section === 'controls' && (
        <section className="nx-panel rounded-2xl p-5 sm:p-6">
          <div className="flex flex-wrap items-center justify-between gap-4 border-b border-white/10 pb-4">
            <div>
              <h2 className="font-display text-base font-bold text-white">
                Landscape Control Layout Editor
              </h2>
              <p className="text-xs text-slate-400">
                Drag joystick or buttons to customize schema v2{' '}
                <code className="text-purple-300">nexora_controls.json</code>.
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                onClick={addButton}
                className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl border border-white/15 bg-[#191E36] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-purple-400/50"
              >
                <Plus className="h-3.5 w-3.5" />
                Add Button
              </button>
              <button
                type="button"
                onClick={resetAll}
                className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl border border-white/15 px-3 py-1.5 text-xs font-medium text-slate-300 hover:border-purple-400/50"
              >
                <RotateCcw className="h-3.5 w-3.5" />
                Reset
              </button>
              <button
                type="button"
                onClick={exportControlsJson}
                className="nx-play-btn inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-xl px-3.5 py-1.5 text-xs font-semibold text-white"
              >
                <Download className="h-3.5 w-3.5" />
                Export JSON
              </button>
            </div>
          </div>

          <div className="mt-5 grid grid-cols-1 gap-5 lg:grid-cols-12">
            <div className="space-y-4 lg:col-span-8">
              <div
                ref={stageRef}
                className="relative aspect-video w-full touch-none overflow-hidden rounded-2xl border border-purple-500/25 bg-[#080A14]"
                style={{
                  backgroundImage:
                    'linear-gradient(to right, rgba(139,92,246,0.12) 1px, transparent 1px), linear-gradient(to bottom, rgba(139,92,246,0.12) 1px, transparent 1px)',
                  backgroundSize: '10% 10%',
                }}
              >
                <div className="pointer-events-none absolute inset-x-0 top-3 flex justify-center text-[11px] text-slate-400">
                  16:9 SensorLandscape Immersive Viewport
                </div>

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
                    <div className="flex h-[36%] w-[36%] items-center justify-center rounded-full bg-purple-500 font-mono text-[10px] font-bold text-white">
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
                      className={`absolute flex cursor-grab flex-col items-center justify-center rounded-lg border font-mono text-xs font-semibold select-none active:cursor-grabbing ${
                        isSelected
                          ? 'border-purple-400 bg-purple-500/35 text-white'
                          : 'border-white/25 bg-[#191E36]/80 text-slate-100'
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

              <div className="grid grid-cols-1 gap-4 border-t border-white/10 pt-4 sm:grid-cols-3">
                <div>
                  <label className="block text-xs tabular-nums text-slate-300">
                    Mouse Sensitivity ({mouseSensitivity.toFixed(1)}x)
                  </label>
                  <input
                    type="range"
                    min={0.2}
                    max={3.0}
                    step={0.1}
                    value={mouseSensitivity}
                    onChange={(e) => setMouseSensitivity(Number(e.target.value))}
                    className="mt-2 w-full accent-purple-500"
                  />
                </div>
                <div>
                  <label className="block text-xs tabular-nums text-slate-300">
                    Scroll Sensitivity ({scrollSensitivity.toFixed(1)}x)
                  </label>
                  <input
                    type="range"
                    min={0.2}
                    max={3.0}
                    step={0.1}
                    value={scrollSensitivity}
                    onChange={(e) => setScrollSensitivity(Number(e.target.value))}
                    className="mt-2 w-full accent-purple-500"
                  />
                </div>
                <div className="flex flex-col justify-center gap-2 text-xs text-slate-200">
                  <label className="inline-flex cursor-pointer items-center gap-2">
                    <input
                      type="checkbox"
                      checked={joystickEnabled}
                      onChange={(e) => setJoystickEnabled(e.target.checked)}
                      className="h-3.5 w-3.5 accent-purple-500"
                    />
                    Virtual joystick enabled
                  </label>
                  <label className="inline-flex cursor-pointer items-center gap-2">
                    <input
                      type="checkbox"
                      checked={invertY}
                      onChange={(e) => setInvertY(e.target.checked)}
                      className="h-3.5 w-3.5 accent-purple-500"
                    />
                    Invert Y look axis
                  </label>
                </div>
              </div>
            </div>

            <div className="space-y-4 lg:col-span-4">
              {selected && (
                <>
                  <div>
                    <label className="block text-xs text-slate-400">Button Label</label>
                    <input
                      type="text"
                      value={selected.label}
                      maxLength={8}
                      onChange={(e) => updateSelected({ label: e.target.value })}
                      className="mt-1 w-full rounded-xl border border-white/10 bg-[#0B0E1A] px-3 py-2 font-mono text-sm text-white focus:border-purple-500 focus:outline-none"
                    />
                  </div>
                  <div>
                    <label className="block text-xs text-slate-400">GLFW / Mouse Binding</label>
                    <select
                      value={selected.binding}
                      onChange={(e) => updateSelected({ binding: e.target.value })}
                      className="mt-1 w-full rounded-xl border border-white/10 bg-[#0B0E1A] px-3 py-2 font-mono text-sm text-white focus:border-purple-500 focus:outline-none"
                    >
                      {BINDING_OPTIONS.map((opt) => (
                        <option key={opt} value={opt}>
                          {opt}
                        </option>
                      ))}
                    </select>
                  </div>
                  <label className="inline-flex cursor-pointer items-center gap-2.5 text-xs text-slate-200">
                    <input
                      type="checkbox"
                      checked={Boolean(selected.toggleable)}
                      onChange={(e) => updateSelected({ toggleable: e.target.checked })}
                      className="h-4 w-4 accent-purple-500"
                    />
                    Toggleable (Sneak / Sprint)
                  </label>
                  <div className="grid grid-cols-2 gap-3">
                    <div>
                      <label className="block text-xs tabular-nums text-slate-400">
                        Width ({Math.round(selected.width * 100)}%)
                      </label>
                      <input
                        type="range"
                        min={0.05}
                        max={0.22}
                        step={0.01}
                        value={selected.width}
                        onChange={(e) => updateSelected({ width: Number(e.target.value) })}
                        className="mt-2 w-full accent-purple-500"
                      />
                    </div>
                    <div>
                      <label className="block text-xs tabular-nums text-slate-400">
                        Height ({Math.round(selected.height * 100)}%)
                      </label>
                      <input
                        type="range"
                        min={0.08}
                        max={0.28}
                        step={0.01}
                        value={selected.height}
                        onChange={(e) => updateSelected({ height: Number(e.target.value) })}
                        className="mt-2 w-full accent-purple-500"
                      />
                    </div>
                  </div>
                  <div>
                    <label className="block text-xs tabular-nums text-slate-400">
                      Opacity ({Math.round(selected.opacity * 100)}%)
                    </label>
                    <input
                      type="range"
                      min={0.25}
                      max={1}
                      step={0.05}
                      value={selected.opacity}
                      onChange={(e) => updateSelected({ opacity: Number(e.target.value) })}
                      className="mt-2 w-full accent-purple-500"
                    />
                  </div>
                  <div className="flex items-center justify-between border-t border-white/10 pt-3">
                    <span className="font-mono text-xs tabular-nums text-slate-500">
                      x:{selected.x.toFixed(2)} y:{selected.y.toFixed(2)}
                    </span>
                    <button
                      type="button"
                      onClick={removeSelected}
                      disabled={buttons.length <= 1}
                      className="inline-flex items-center gap-1.5 text-xs font-medium text-rose-400 hover:text-rose-300 disabled:opacity-40"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                      Remove
                    </button>
                  </div>
                </>
              )}
            </div>
          </div>
        </section>
      )}
    </div>
  );
}
