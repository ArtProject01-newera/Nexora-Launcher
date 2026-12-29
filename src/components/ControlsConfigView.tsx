import { useRef, useState } from 'react';
import { Download, Plus, RotateCcw, Trash2 } from 'lucide-react';
import type { ControlButtonConfig, LaunchConfigModel } from '../types';

const DEFAULT_BUTTONS: ControlButtonConfig[] = [
  { id: 'btn_jump', label: 'JUMP', binding: 'KEY_SPACE', x: 0.84, y: 0.72, width: 0.12, height: 0.16, opacity: 0.78, toggleable: false },
  { id: 'btn_sneak', label: 'SNK', binding: 'KEY_LEFT_SHIFT', x: 0.71, y: 0.74, width: 0.10, height: 0.14, opacity: 0.74, toggleable: true },
  { id: 'btn_sprint', label: 'SPR', binding: 'KEY_LEFT_CONTROL', x: 0.05, y: 0.34, width: 0.09, height: 0.12, opacity: 0.74, toggleable: true },
  { id: 'btn_inv', label: 'INV', binding: 'KEY_E', x: 0.46, y: 0.83, width: 0.09, height: 0.12, opacity: 0.75, toggleable: false },
  { id: 'btn_atk', label: 'ATK', binding: 'MOUSE_LEFT', x: 0.73, y: 0.52, width: 0.10, height: 0.14, opacity: 0.76, toggleable: false },
  { id: 'btn_use', label: 'USE', binding: 'MOUSE_RIGHT', x: 0.86, y: 0.52, width: 0.10, height: 0.14, opacity: 0.76, toggleable: false },
  { id: 'btn_scrl_up', label: 'S+', binding: 'MOUSE_SCROLL_UP', x: 0.88, y: 0.30, width: 0.08, height: 0.11, opacity: 0.68, toggleable: false },
  { id: 'btn_scrl_dn', label: 'S-', binding: 'MOUSE_SCROLL_DOWN', x: 0.78, y: 0.30, width: 0.08, height: 0.11, opacity: 0.68, toggleable: false },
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
  defaultMcVersion: string;
}

export function ControlsConfigView({ defaultMcVersion }: ControlsConfigViewProps) {
  const [buttons, setButtons] = useState<ControlButtonConfig[]>(DEFAULT_BUTTONS);
  const [selectedId, setSelectedId] = useState<string>('btn_jump');

  const [joystickEnabled, setJoystickEnabled] = useState(true);
  const [joystickX, setJoystickX] = useState(0.04);
  const [joystickY, setJoystickY] = useState(0.50);
  const [joystickSize, setJoystickSize] = useState(0.22);
  const [mouseSensitivity, setMouseSensitivity] = useState(1.0);
  const [scrollSensitivity, setScrollSensitivity] = useState(1.0);
  const [invertY, setInvertY] = useState(false);

  const stageRef = useRef<HTMLDivElement | null>(null);
  const draggingRef = useRef<{ target: 'joystick' | string; offsetX: number; offsetY: number } | null>(null);

  const [config, setConfig] = useState<LaunchConfigModel>({
    versionId: defaultMcVersion || '26.4.1',
    allocatedRamMb: 2048,
    resolutionScale: 0.85,
    renderer: 'GL4ES',
    javaMajor: 21,
    customJvmArgs: '-XX:+UseG1GC -XX:+UnlockExperimentalVMOptions',
    audioEnabled: true,
    targetAbi: 'arm64-v8a',
  });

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
        b.id === drag.target
          ? { ...b, x: Number(nx.toFixed(3)), y: Number(ny.toFixed(3)) }
          : b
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
    setJoystickY(0.50);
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

  const armv7Java21Warn = config.targetAbi === 'armeabi-v7a' && config.javaMajor === 21;
  const armv7ZinkWarn = config.targetAbi === 'armeabi-v7a' && config.renderer === 'ZINK';

  return (
    <div className="space-y-8">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-100">
          Touch Controls &amp; Launch Config
        </h1>
        <p className="mt-1 text-sm text-slate-400">
          Exports schema v2 <code className="text-emerald-400">nexora_controls.json</code> (virtual
          joystick, sneak/sprint toggles, scroll, sensitivity, invert-Y) consumed directly by
          Android <code className="text-slate-300">GameplayActivity.java</code>.
        </p>
      </div>

      {/* Interactive Control Layout Editor */}
      <section className="rounded-xl border border-[#1F2A38] bg-[#111720] p-6">
        <div className="flex flex-wrap items-center justify-between gap-4 border-b border-[#1F2A38] pb-4">
          <div>
            <h2 className="text-lg font-semibold text-slate-100">
              Landscape Fullscreen Control Editor
            </h2>
            <p className="text-xs text-slate-400">
              Drag the virtual joystick or any button to reposition it inside the Android viewport.
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={addButton}
              className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-lg border border-[#1F2A38] bg-[#161F2B] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-slate-500"
            >
              <Plus className="h-3.5 w-3.5" />
              Add Button
            </button>
            <button
              type="button"
              onClick={resetAll}
              className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-lg border border-[#1F2A38] px-3 py-1.5 text-xs font-medium text-slate-300 hover:border-slate-500"
            >
              <RotateCcw className="h-3.5 w-3.5" />
              Reset
            </button>
            <button
              type="button"
              onClick={exportControlsJson}
              className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-lg bg-emerald-500 px-3.5 py-1.5 text-xs font-semibold text-slate-950 hover:bg-emerald-400"
            >
              <Download className="h-3.5 w-3.5" />
              Export nexora_controls.json
            </button>
          </div>
        </div>

        <div className="mt-5 grid grid-cols-1 gap-6 lg:grid-cols-12">
          <div className="space-y-4 lg:col-span-8">
            <div
              ref={stageRef}
              className="relative aspect-video w-full touch-none overflow-hidden rounded-xl border border-[#1F2A38] bg-[#0B0F14]"
              style={{
                backgroundImage:
                  'linear-gradient(to right, rgba(31,42,56,0.4) 1px, transparent 1px), linear-gradient(to bottom, rgba(31,42,56,0.4) 1px, transparent 1px)',
                backgroundSize: '10% 10%',
              }}
            >
              <div className="pointer-events-none absolute inset-x-0 top-3 flex justify-center text-[11px] text-slate-500">
                16:9 SensorLandscape Immersive Viewport · Two-Finger Scroll &amp; Free-Look Active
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
                  className="absolute flex cursor-grab items-center justify-center rounded-full border-2 border-emerald-400/70 bg-slate-900/60 select-none active:cursor-grabbing"
                >
                  <div className="flex h-[36%] w-[36%] items-center justify-center rounded-full bg-emerald-500/85 font-mono text-[10px] font-bold text-slate-950">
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
                        ? 'border-emerald-400 bg-emerald-500/25 text-emerald-100'
                        : 'border-slate-500 bg-slate-800/70 text-slate-100'
                    }`}
                  >
                    <span>{btn.label}</span>
                    {btn.toggleable && (
                      <span className="text-[9px] font-normal text-emerald-300">TGL</span>
                    )}
                  </button>
                );
              })}
            </div>

            {/* Joystick & Sensitivity Bar */}
            <div className="grid grid-cols-1 gap-4 border-t border-[#1F2A38] pt-4 sm:grid-cols-3">
              <div>
                <label className="block text-xs tabular-nums text-slate-400">
                  Mouse Sensitivity ({mouseSensitivity.toFixed(1)}x)
                </label>
                <input
                  type="range"
                  min={0.2}
                  max={3.0}
                  step={0.1}
                  value={mouseSensitivity}
                  onChange={(e) => setMouseSensitivity(Number(e.target.value))}
                  className="mt-2 w-full accent-emerald-500"
                />
              </div>
              <div>
                <label className="block text-xs tabular-nums text-slate-400">
                  Scroll Sensitivity ({scrollSensitivity.toFixed(1)}x)
                </label>
                <input
                  type="range"
                  min={0.2}
                  max={3.0}
                  step={0.1}
                  value={scrollSensitivity}
                  onChange={(e) => setScrollSensitivity(Number(e.target.value))}
                  className="mt-2 w-full accent-emerald-500"
                />
              </div>
              <div className="flex flex-col justify-center gap-2 text-xs text-slate-200">
                <label className="inline-flex cursor-pointer items-center gap-2">
                  <input
                    type="checkbox"
                    checked={joystickEnabled}
                    onChange={(e) => setJoystickEnabled(e.target.checked)}
                    className="h-3.5 w-3.5 accent-emerald-500"
                  />
                  Virtual joystick enabled
                </label>
                <label className="inline-flex cursor-pointer items-center gap-2">
                  <input
                    type="checkbox"
                    checked={invertY}
                    onChange={(e) => setInvertY(e.target.checked)}
                    className="h-3.5 w-3.5 accent-emerald-500"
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
                    className="mt-1 w-full rounded-lg border border-[#1F2A38] bg-[#0B0F14] px-3 py-2 font-mono text-sm text-slate-100 focus:border-emerald-500 focus:outline-none"
                  />
                </div>
                <div>
                  <label className="block text-xs text-slate-400">GLFW / Mouse Binding</label>
                  <select
                    value={selected.binding}
                    onChange={(e) => updateSelected({ binding: e.target.value })}
                    className="mt-1 w-full rounded-lg border border-[#1F2A38] bg-[#0B0F14] px-3 py-2 font-mono text-sm text-slate-100 focus:border-emerald-500 focus:outline-none"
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
                    className="h-4 w-4 accent-emerald-500"
                  />
                  Toggleable (recommended for Sneak / Sprint)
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
                      className="mt-2 w-full accent-emerald-500"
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
                      className="mt-2 w-full accent-emerald-500"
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
                    className="mt-2 w-full accent-emerald-500"
                  />
                </div>
                <div className="flex items-center justify-between border-t border-[#1F2A38] pt-3">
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

      {/* Launch Configurator */}
      <section className="rounded-xl border border-[#1F2A38] bg-[#111720] p-6">
        <div className="flex flex-wrap items-center justify-between gap-4 border-b border-[#1F2A38] pb-4">
          <div>
            <h2 className="text-lg font-semibold text-slate-100">Runtime &amp; Launch Configuration</h2>
            <p className="text-xs text-slate-400">
              Configure RAM, resolution scale, renderer, OpenAL audio, and ABI-checked Java runtime.
            </p>
          </div>
          <button
            type="button"
            onClick={() => downloadJson('nexora_config.json', config)}
            className="inline-flex min-h-[38px] items-center gap-1.5 whitespace-nowrap rounded-lg border border-emerald-600/60 bg-emerald-500/10 px-3.5 py-1.5 text-xs font-semibold text-emerald-300 hover:bg-emerald-500/20"
          >
            <Download className="h-3.5 w-3.5" />
            Export nexora_config.json
          </button>
        </div>

        <div className="mt-5 grid grid-cols-1 gap-6 md:grid-cols-2 lg:grid-cols-3">
          <div>
            <label className="block text-xs text-slate-400">Target Architecture (ABI)</label>
            <select
              value={config.targetAbi}
              onChange={(e) =>
                setConfig((c) => ({ ...c, targetAbi: e.target.value as 'arm64-v8a' | 'armeabi-v7a' }))
              }
              className="mt-1.5 w-full rounded-lg border border-[#1F2A38] bg-[#0B0F14] px-3 py-2 font-mono text-sm text-slate-100 focus:border-emerald-500 focus:outline-none"
            >
              <option value="arm64-v8a">arm64-v8a (64-bit, recommended)</option>
              <option value="armeabi-v7a">armeabi-v7a (32-bit, limited)</option>
            </select>
          </div>

          <div>
            <label className="block text-xs text-slate-400">Java Runtime</label>
            <select
              value={config.javaMajor}
              onChange={(e) =>
                setConfig((c) => ({ ...c, javaMajor: Number(e.target.value) as 8 | 17 | 21 }))
              }
              className="mt-1.5 w-full rounded-lg border border-[#1F2A38] bg-[#0B0F14] px-3 py-2 font-mono text-sm text-slate-100 focus:border-emerald-500 focus:outline-none"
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
                setConfig((c) => ({
                  ...c,
                  renderer: e.target.value as LaunchConfigModel['renderer'],
                }))
              }
              className="mt-1.5 w-full rounded-lg border border-[#1F2A38] bg-[#0B0F14] px-3 py-2 font-mono text-sm text-slate-100 focus:border-emerald-500 focus:outline-none"
            >
              <option value="GL4ES">GL4ES (OpenGL ES 2.0 / 3.0)</option>
              <option value="ANGLE">ANGLE (Vulkan / GLES)</option>
              <option value="ZINK">Zink (Mesa Vulkan — ARM64 only)</option>
              <option value="VIRGL">VirGL (Experimental)</option>
            </select>
          </div>

          <div>
            <label className="block text-xs tabular-nums text-slate-400">
              Allocated RAM ({config.allocatedRamMb} MB)
            </label>
            <input
              type="range"
              min={512}
              max={config.targetAbi === 'armeabi-v7a' ? 2048 : 8192}
              step={256}
              value={Math.min(config.allocatedRamMb, config.targetAbi === 'armeabi-v7a' ? 2048 : 8192)}
              onChange={(e) => setConfig((c) => ({ ...c, allocatedRamMb: Number(e.target.value) }))}
              className="mt-3 w-full accent-emerald-500"
            />
          </div>

          <div>
            <label className="block text-xs tabular-nums text-slate-400">
              Resolution Scale ({Math.round(config.resolutionScale * 100)}%)
            </label>
            <input
              type="range"
              min={0.5}
              max={1}
              step={0.05}
              value={config.resolutionScale}
              onChange={(e) => setConfig((c) => ({ ...c, resolutionScale: Number(e.target.value) }))}
              className="mt-3 w-full accent-emerald-500"
            />
          </div>

          <div className="flex items-end pb-1">
            <label className="inline-flex cursor-pointer items-center gap-3 text-sm text-slate-200">
              <input
                type="checkbox"
                checked={config.audioEnabled}
                onChange={(e) => setConfig((c) => ({ ...c, audioEnabled: e.target.checked }))}
                className="h-4 w-4 rounded border-slate-600 bg-[#0B0F14] accent-emerald-500"
              />
              Enable OpenAL Soft audio (OpenSL ES)
            </label>
          </div>
        </div>

        <div className="mt-5">
          <label className="block text-xs text-slate-400">Custom JVM Arguments</label>
          <input
            type="text"
            value={config.customJvmArgs}
            onChange={(e) => setConfig((c) => ({ ...c, customJvmArgs: e.target.value }))}
            className="mt-1.5 w-full rounded-lg border border-[#1F2A38] bg-[#0B0F14] px-3 py-2 font-mono text-xs text-slate-200 focus:border-emerald-500 focus:outline-none"
          />
        </div>

        {(armv7Java21Warn || armv7ZinkWarn) && (
          <div className="mt-5 rounded-lg border border-amber-700/60 bg-amber-950/30 p-3.5 text-xs text-amber-200">
            ABI guardrail warning:{' '}
            {armv7Java21Warn && 'Java 21 is not supported by official armeabi-v7a builds. '}
            {armv7ZinkWarn && 'Zink (Mesa Vulkan) requires an arm64-v8a device. '}
            The Android app blocks incompatible combinations in <code className="font-mono">LwjglBridge.java</code>.
          </div>
        )}
      </section>
    </div>
  );
}
