import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Copy,
  Eye,
  EyeOff,
  Grid3X3,
  LayoutTemplate,
  Play,
  Plus,
  Redo2,
  RotateCcw,
  Save,
  Shield,
  SlidersHorizontal,
  Trash2,
  Undo2,
  X,
} from 'lucide-react';
import type {
  ControlButtonConfig,
  ControlIconId,
  ControlPresetId,
  ControlProfileData,
  JoystickConfig,
} from '../types';
import {
  BUTTON_COLOR_SWATCHES,
  CONTROLLER_BINDINGS,
  ICON_OPTIONS,
  JAVA_KEY_BINDINGS,
  PRESET_META,
  buildPresetLayout,
} from '../utils/controlDefaults';
import { ControlIcon } from './ControlIcon';

interface TouchControlEditorProps {
  profile: ControlProfileData;
  onSave: (updated: ControlProfileData) => void;
  onCancel: () => void;
  onSaveAsNew?: (draft: ControlProfileData, name: string) => void;
}

type InspectorTab = 'button' | 'joystick' | 'preset';

interface DragState {
  kind: 'move_btn' | 'resize_btn' | 'move_joy' | 'resize_joy';
  id?: string;
  startX: number;
  startY: number;
  origX: number;
  origY: number;
  origW: number;
  origH: number;
  origJoySize: number;
  snapshot: ControlProfileData;
}

function clamp(v: number, min: number, max: number): number {
  return Math.max(min, Math.min(max, v));
}

function snapPct(v: number, step: number): number {
  return Math.round(v / step) * step;
}

function cloneProfile(p: ControlProfileData): ControlProfileData {
  return {
    ...p,
    joystick: { ...p.joystick },
    buttons: p.buttons.map((b) => ({ ...b })),
  };
}

function getGlfwCode(binding: string): number {
  return JAVA_KEY_BINDINGS.find((k) => k.value === binding)?.glfwCode ?? -1;
}

export function TouchControlEditor({
  profile,
  onSave,
  onCancel,
  onSaveAsNew,
}: TouchControlEditorProps) {
  const [draft, setDraft] = useState<ControlProfileData>(() => cloneProfile(profile));
  const [undoStack, setUndoStack] = useState<ControlProfileData[]>([]);
  const [redoStack, setRedoStack] = useState<ControlProfileData[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [joySelected, setJoySelected] = useState(false);

  const [showGrid, setShowGrid] = useState(true);
  const [snapEnabled, setSnapEnabled] = useState(true);
  const [showSafeArea, setShowSafeArea] = useState(true);
  const [inspectorOpen, setInspectorOpen] = useState(false);
  const [inspectorTab, setInspectorTab] = useState<InspectorTab>('button');
  const [previewMode, setPreviewMode] = useState(false);
  const [newLayoutName, setNewLayoutName] = useState('');
  const [confirmDiscard, setConfirmDiscard] = useState(false);
  const [dirty, setDirty] = useState(false);

  // Active guide lines while dragging
  const [guides, setGuides] = useState<{ v: number[]; h: number[] }>({ v: [], h: [] });
  const [dragHud, setDragHud] = useState<string | null>(null);

  // Live Preview ref-counted input tracking (zero duplicate events)
  const keySourcesRef = useRef<Map<string, Set<string>>>(new Map());
  const longPressTimersRef = useRef<Map<string, number>>(new Map());
  const [activeBindings, setActiveBindings] = useState<string[]>([]);
  const [toggledIds, setToggledIds] = useState<Set<string>>(() => new Set());
  const [lastEventLog, setLastEventLog] = useState<string>('Ready — tap buttons or drag joystick');
  const [previewJoy, setPreviewJoy] = useState<{
    active: boolean;
    originX: number;
    originY: number;
    nx: number;
    ny: number;
    mag: number;
  }>({ active: false, originX: 0, originY: 0, nx: 0, ny: 0, mag: 0 });

  const stageRef = useRef<HTMLDivElement | null>(null);
  const dragRef = useRef<DragState | null>(null);
  const joyPointerIdRef = useRef<number | null>(null);

  const isPortrait = typeof window !== 'undefined' && window.innerHeight > window.innerWidth;
  const [portraitWarn, setPortraitWarn] = useState(isPortrait);

  useEffect(() => {
    const onResize = () => setPortraitWarn(window.innerHeight > window.innerWidth);
    window.addEventListener('resize', onResize);
    return () => window.removeEventListener('resize', onResize);
  }, []);

  const syncActiveBindings = useCallback(() => {
    const list: string[] = [];
    keySourcesRef.current.forEach((sources, binding) => {
      if (sources.size > 0) list.push(binding);
    });
    setActiveBindings(list);
  }, []);

  const setBindingSource = useCallback(
    (source: string, binding: string, pressed: boolean, label?: string) => {
      if (!binding || binding === 'MOUSE_MOVE') return;
      const map = keySourcesRef.current;
      let sources = map.get(binding);
      if (pressed) {
        const wasHeld = Boolean(sources && sources.size > 0);
        if (!sources) {
          sources = new Set();
          map.set(binding, sources);
        }
        sources.add(source);
        if (!wasHeld) {
          const code = getGlfwCode(binding);
          setLastEventLog(`DOWN ${binding}${code >= 0 ? ` (GLFW ${code})` : ''}${label ? ` · ${label}` : ''}`);
        }
      } else if (sources && sources.delete(source)) {
        if (sources.size === 0) {
          map.delete(binding);
        }
      }
      syncActiveBindings();
    },
    [syncActiveBindings]
  );

  const clearPreviewInputs = useCallback(() => {
    longPressTimersRef.current.forEach((t) => window.clearTimeout(t));
    longPressTimersRef.current.clear();
    keySourcesRef.current.clear();
    setActiveBindings([]);
    setToggledIds(new Set());
    setPreviewJoy({ active: false, originX: 0, originY: 0, nx: 0, ny: 0, mag: 0 });
    joyPointerIdRef.current = null;
  }, []);

  useEffect(() => {
    if (!previewMode) clearPreviewInputs();
  }, [previewMode, clearPreviewInputs]);

  const pushUndo = useCallback((snapshot: ControlProfileData) => {
    setUndoStack((prev) => [cloneProfile(snapshot), ...prev.slice(0, 29)]);
    setRedoStack([]);
  }, []);

  const mutateDraft = useCallback(
    (updater: (prev: ControlProfileData) => ControlProfileData, recordUndo = true) => {
      setDraft((prev) => {
        if (recordUndo) pushUndo(prev);
        const next = updater(prev);
        return { ...next, updatedAt: new Date().toISOString() };
      });
      setDirty(true);
    },
    [pushUndo]
  );

  const handleUndo = () => {
    setUndoStack((prev) => {
      if (prev.length === 0) return prev;
      const [latest, ...rest] = prev;
      setRedoStack((r) => [cloneProfile(draft), ...r.slice(0, 29)]);
      setDraft(latest);
      setDirty(true);
      return rest;
    });
  };

  const handleRedo = () => {
    setRedoStack((prev) => {
      if (prev.length === 0) return prev;
      const [latest, ...rest] = prev;
      setUndoStack((u) => [cloneProfile(draft), ...u.slice(0, 29)]);
      setDraft(latest);
      setDirty(true);
      return rest;
    });
  };

  // Global pointer move/up handlers for silky smooth drag & resize
  useEffect(() => {
    const onMove = (e: PointerEvent) => {
      const ds = dragRef.current;
      const stage = stageRef.current;
      if (!ds || !stage || previewMode) return;
      const rect = stage.getBoundingClientRect();
      const dx = (e.clientX - ds.startX) / Math.max(1, rect.width);
      const dy = (e.clientY - ds.startY) / Math.max(1, rect.height);
      const step = snapEnabled ? 0.01 : 0.002;

      if (ds.kind === 'move_btn' && ds.id) {
        const target = draft.buttons.find((b) => b.id === ds.id);
        if (!target) return;
        let nx = clamp(snapPct(ds.origX + dx, step), 0, 1 - target.width);
        let ny = clamp(snapPct(ds.origY + dy, step), 0, 1 - target.height);

        const vGuides: number[] = [];
        const hGuides: number[] = [];
        const cx = nx + target.width / 2;
        const cy = ny + target.height / 2;
        if (Math.abs(cx - 0.5) < 0.012) {
          nx = clamp(0.5 - target.width / 2, 0, 1 - target.width);
          vGuides.push(0.5);
        }
        if (Math.abs(cy - 0.5) < 0.012) {
          ny = clamp(0.5 - target.height / 2, 0, 1 - target.height);
          hGuides.push(0.5);
        }
        for (const other of draft.buttons) {
          if (other.id === ds.id) continue;
          if (Math.abs(other.x - nx) < 0.008) {
            nx = other.x;
            vGuides.push(other.x);
          }
          if (Math.abs(other.y - ny) < 0.008) {
            ny = other.y;
            hGuides.push(other.y);
          }
        }
        setGuides({ v: Array.from(new Set(vGuides)), h: Array.from(new Set(hGuides)) });
        setDragHud(`X ${Math.round(nx * 100)}% · Y ${Math.round(ny * 100)}%`);
        setDraft((prev) => ({
          ...prev,
          buttons: prev.buttons.map((b) =>
            b.id === ds.id ? { ...b, x: Number(nx.toFixed(4)), y: Number(ny.toFixed(4)) } : b
          ),
        }));
        setDirty(true);
      } else if (ds.kind === 'resize_btn' && ds.id) {
        const nw = clamp(snapPct(ds.origW + dx, step), 0.036, Math.min(0.45, 1 - ds.origX));
        const nh = clamp(snapPct(ds.origH + dy, step), 0.055, Math.min(0.58, 1 - ds.origY));
        setDragHud(`W ${Math.round(nw * 100)}% · H ${Math.round(nh * 100)}%`);
        setDraft((prev) => ({
          ...prev,
          buttons: prev.buttons.map((b) =>
            b.id === ds.id ? { ...b, width: Number(nw.toFixed(4)), height: Number(nh.toFixed(4)) } : b
          ),
        }));
        setDirty(true);
      } else if (ds.kind === 'move_joy') {
        const nx = clamp(snapPct(ds.origX + dx, step), 0, 0.8);
        const ny = clamp(snapPct(ds.origY + dy, step), 0, 0.78);
        setDragHud(`JOY X ${Math.round(nx * 100)}% · Y ${Math.round(ny * 100)}%`);
        setDraft((prev) => ({
          ...prev,
          joystick: { ...prev.joystick, x: Number(nx.toFixed(4)), y: Number(ny.toFixed(4)) },
        }));
        setDirty(true);
      } else if (ds.kind === 'resize_joy') {
        const delta = (dx + dy) * 0.7;
        const nextSize = clamp(snapPct(ds.origJoySize + delta, 0.01), 0.12, 0.36);
        setDragHud(`JOY SIZE ${Math.round(nextSize * 100)}%`);
        setDraft((prev) => ({
          ...prev,
          joystick: { ...prev.joystick, size: Number(nextSize.toFixed(3)) },
        }));
        setDirty(true);
      }
    };

    const onUp = () => {
      const ds = dragRef.current;
      if (!ds) return;
      pushUndo(ds.snapshot);
      dragRef.current = null;
      setGuides({ v: [], h: [] });
      setDragHud(null);
    };

    window.addEventListener('pointermove', onMove);
    window.addEventListener('pointerup', onUp);
    window.addEventListener('pointercancel', onUp);
    return () => {
      window.removeEventListener('pointermove', onMove);
      window.removeEventListener('pointerup', onUp);
      window.removeEventListener('pointercancel', onUp);
    };
  }, [draft.buttons, previewMode, pushUndo, snapEnabled]);

  const selectedBtn = useMemo(
    () => draft.buttons.find((b) => b.id === selectedId) ?? null,
    [draft.buttons, selectedId]
  );

  const updateSelectedButton = (patch: Partial<ControlButtonConfig>) => {
    if (!selectedId) return;
    mutateDraft(
      (prev) => ({
        ...prev,
        buttons: prev.buttons.map((b) => (b.id === selectedId ? { ...b, ...patch } : b)),
      }),
      false
    );
  };

  const updateJoystick = (patch: Partial<JoystickConfig>) => {
    mutateDraft((prev) => ({
      ...prev,
      joystick: { ...prev.joystick, ...patch },
    }), false);
  };

  const handleAddButton = () => {
    const id = `btn_custom_${Date.now().toString(36)}`;
    const newBtn: ControlButtonConfig = {
      id,
      label: 'F',
      binding: 'KEY_F',
      type: 'key',
      x: 0.46,
      y: 0.42,
      width: 0.068,
      height: 0.11,
      scale: 1,
      opacity: 0.65,
      bgColor: '#4c1d95',
      borderRadius: 14,
      icon: 'none',
      visible: true,
      toggleable: false,
      longPressEnabled: false,
      longPressBinding: '',
      controllerBinding: '',
      rotation: 0,
    };
    mutateDraft((prev) => ({ ...prev, buttons: [...prev.buttons, newBtn] }));
    setSelectedId(id);
    setJoySelected(false);
    setInspectorTab('button');
    setInspectorOpen(true);
  };

  const handleDuplicateSelected = () => {
    if (!selectedBtn) return;
    const id = `btn_dup_${Date.now().toString(36)}`;
    const copy: ControlButtonConfig = {
      ...selectedBtn,
      id,
      x: clamp(selectedBtn.x + 0.03, 0, 1 - selectedBtn.width),
      y: clamp(selectedBtn.y + 0.03, 0, 1 - selectedBtn.height),
    };
    mutateDraft((prev) => ({ ...prev, buttons: [...prev.buttons, copy] }));
    setSelectedId(id);
  };

  const handleDeleteSelected = () => {
    if (!selectedId) return;
    mutateDraft((prev) => ({
      ...prev,
      buttons: prev.buttons.filter((b) => b.id !== selectedId),
    }));
    setSelectedId(null);
  };

  const handleResetButtonPos = () => {
    if (!selectedBtn) return;
    const presetDefault = buildPresetLayout(draft.presetId).buttons.find(
      (b) => b.id === selectedBtn.id
    );
    updateSelectedButton(
      presetDefault
        ? { x: presetDefault.x, y: presetDefault.y, width: presetDefault.width, height: presetDefault.height, scale: presetDefault.scale ?? 1 }
        : { x: 0.46, y: 0.42 }
    );
  };

  const handleApplyPreset = (presetId: ControlPresetId) => {
    const preset = buildPresetLayout(presetId);
    mutateDraft((prev) => ({
      ...prev,
      presetId,
      joystick: preset.joystick,
      buttons: preset.buttons,
    }));
    setSelectedId(null);
    setJoySelected(false);
  };

  const handleResetAll = () => {
    const preset = buildPresetLayout('bedrock');
    mutateDraft((prev) => ({
      ...prev,
      presetId: 'bedrock',
      joystick: preset.joystick,
      buttons: preset.buttons,
    }));
    setSelectedId(null);
    setJoySelected(false);
  };

  const handleCancelClick = () => {
    if (!dirty) {
      onCancel();
      return;
    }
    setConfirmDiscard(true);
  };

  // Preview joystick vector processing
  const updatePreviewJoystickFromPoint = useCallback(
    (clientX: number, clientY: number, originX: number, originY: number) => {
      const stage = stageRef.current;
      if (!stage) return;
      const rect = stage.getBoundingClientRect();
      const basePx = Math.min(rect.width, rect.height) * draft.joystick.size * 1.45;
      const maxR = Math.max(24, basePx * 0.42);
      const rawDx = clientX - originX;
      const rawDy = clientY - originY;
      const dist = Math.hypot(rawDx, rawDy);
      const clampedDist = Math.min(dist, maxR);
      const angle = Math.atan2(rawDy, rawDx);
      const nx = Math.cos(angle) * (clampedDist / maxR);
      const ny = Math.sin(angle) * (clampedDist / maxR);
      const mag = clampedDist / maxR;
      const dz = draft.joystick.deadzone;

      setPreviewJoy({ active: true, originX, originY, nx, ny, mag });

      const sensMag = mag * draft.joystick.sensitivity;
      const active = sensMag > dz;
      const forward = active && (draft.joystick.diagonalEnabled ? ny < -dz : ny < -dz && Math.abs(ny) >= Math.abs(nx));
      const backward = active && (draft.joystick.diagonalEnabled ? ny > dz : ny > dz && Math.abs(ny) >= Math.abs(nx));
      const left = active && (draft.joystick.diagonalEnabled ? nx < -dz : nx < -dz && Math.abs(nx) > Math.abs(ny));
      const right = active && (draft.joystick.diagonalEnabled ? nx > dz : nx > dz && Math.abs(nx) > Math.abs(ny));
      const sprint = active && draft.joystick.sprintOnFullPush && forward && mag >= draft.joystick.autoSprintThreshold;

      setBindingSource('joystick', 'KEY_W', forward);
      setBindingSource('joystick', 'KEY_S', backward);
      setBindingSource('joystick', 'KEY_A', left);
      setBindingSource('joystick', 'KEY_D', right);
      setBindingSource('joystick', 'KEY_LEFT_CONTROL', sprint);
    },
    [draft.joystick, setBindingSource]
  );

  const releasePreviewJoystick = useCallback(() => {
    setBindingSource('joystick', 'KEY_W', false);
    setBindingSource('joystick', 'KEY_S', false);
    setBindingSource('joystick', 'KEY_A', false);
    setBindingSource('joystick', 'KEY_D', false);
    setBindingSource('joystick', 'KEY_LEFT_CONTROL', false);
    setPreviewJoy({ active: false, originX: 0, originY: 0, nx: 0, ny: 0, mag: 0 });
    joyPointerIdRef.current = null;
  }, [setBindingSource]);

  const safePad = showSafeArea ? draft.safeAreaPaddingPct : 0;

  return (
    <div className="fixed inset-0 z-[90] flex flex-col overflow-hidden bg-[#04060f] text-white select-none">
      {/* Landscape orientation gentle banner (only on narrow portrait) */}
      {portraitWarn && (
        <div className="z-40 flex items-center justify-center gap-2 border-b border-amber-400/30 bg-amber-500/15 px-3 py-1.5 text-[11px] font-medium text-amber-100">
          Rotate device to Landscape for full gameplay-accurate control spacing.
        </div>
      )}

      {/* Full-Screen Blank Canvas Stage */}
      <div
        ref={stageRef}
        onPointerDown={(e) => {
          if (previewMode) {
            if (draft.joystick.enabled && draft.joystick.floating && e.target === e.currentTarget) {
              const rect = e.currentTarget.getBoundingClientRect();
              if (e.clientX - rect.left < rect.width * 0.48) {
                joyPointerIdRef.current = e.pointerId;
                (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
                updatePreviewJoystickFromPoint(e.clientX, e.clientY, e.clientX, e.clientY);
              }
            }
            return;
          }
          if (e.target === e.currentTarget) {
            setSelectedId(null);
            setJoySelected(false);
          }
        }}
        onPointerMove={(e) => {
          if (previewMode && joyPointerIdRef.current === e.pointerId) {
            updatePreviewJoystickFromPoint(e.clientX, e.clientY, previewJoy.originX, previewJoy.originY);
          }
        }}
        onPointerUp={(e) => {
          if (previewMode && joyPointerIdRef.current === e.pointerId) {
            releasePreviewJoystick();
          }
        }}
        onPointerCancel={(e) => {
          if (previewMode && joyPointerIdRef.current === e.pointerId) {
            releasePreviewJoystick();
          }
        }}
        className="relative flex-1 touch-none overflow-hidden bg-[#050812]"
      >
        {/* Subtle Grid Overlay (hidden in Preview) */}
        {showGrid && !previewMode && (
          <div
            aria-hidden="true"
            className="pointer-events-none absolute inset-0"
            style={{
              backgroundImage:
                'linear-gradient(to right, rgba(182,107,255,0.08) 1px, transparent 1px), linear-gradient(to bottom, rgba(182,107,255,0.08) 1px, transparent 1px), linear-gradient(to right, rgba(255,255,255,0.035) 1px, transparent 1px), linear-gradient(to bottom, rgba(255,255,255,0.035) 1px, transparent 1px)',
              backgroundSize: '10% 10%, 10% 10%, 2.5% 2.5%, 2.5% 2.5%',
            }}
          />
        )}

        {/* Center Crosshair Guides */}
        {showGrid && !previewMode && (
          <div aria-hidden="true" className="pointer-events-none absolute inset-0">
            <div className="absolute left-1/2 top-0 h-full w-px -translate-x-1/2 border-l border-dashed border-purple-400/25" />
            <div className="absolute left-0 top-1/2 h-px w-full -translate-y-1/2 border-t border-dashed border-purple-400/25" />
          </div>
        )}

        {/* Safe Area Inset Guide Frame */}
        {showSafeArea && !previewMode && safePad > 0 && (
          <div
            aria-hidden="true"
            className="pointer-events-none absolute rounded-xl border border-dashed border-sky-400/35"
            style={{ inset: `${safePad}%` }}
          />
        )}

        {/* Live Snap Guide Lines while dragging */}
        {!previewMode &&
          guides.v.map((x) => (
            <div
              key={`gv_${x}`}
              aria-hidden="true"
              className="pointer-events-none absolute top-0 h-full w-px bg-cyan-300/80 shadow-[0_0_8px_rgba(34,211,238,0.8)]"
              style={{ left: `${x * 100}%` }}
            />
          ))}
        {!previewMode &&
          guides.h.map((y) => (
            <div
              key={`gh_${y}`}
              aria-hidden="true"
              className="pointer-events-none absolute left-0 h-px w-full bg-cyan-300/80 shadow-[0_0_8px_rgba(34,211,238,0.8)]"
              style={{ top: `${y * 100}%` }}
            />
          ))}

        {/* Virtual 360° Analog Joystick */}
        {draft.joystick.enabled && (!previewMode || !draft.joystick.floating || previewJoy.active) && (
          <div
            onPointerDown={(e) => {
              e.stopPropagation();
              if (previewMode) {
                const rect = e.currentTarget.getBoundingClientRect();
                joyPointerIdRef.current = e.pointerId;
                (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
                updatePreviewJoystickFromPoint(
                  e.clientX,
                  e.clientY,
                  rect.left + rect.width / 2,
                  rect.top + rect.height / 2
                );
                return;
              }
              setSelectedId(null);
              setJoySelected(true);
              setInspectorTab('joystick');
              dragRef.current = {
                kind: 'move_joy',
                startX: e.clientX,
                startY: e.clientY,
                origX: draft.joystick.x,
                origY: draft.joystick.y,
                origW: 0,
                origH: 0,
                origJoySize: draft.joystick.size,
                snapshot: cloneProfile(draft),
              };
            }}
            onPointerMove={(e) => {
              if (previewMode && joyPointerIdRef.current === e.pointerId) {
                e.stopPropagation();
                updatePreviewJoystickFromPoint(e.clientX, e.clientY, previewJoy.originX, previewJoy.originY);
              }
            }}
            onPointerUp={(e) => {
              if (previewMode && joyPointerIdRef.current === e.pointerId) {
                e.stopPropagation();
                releasePreviewJoystick();
              }
            }}
            onPointerCancel={(e) => {
              if (previewMode && joyPointerIdRef.current === e.pointerId) {
                e.stopPropagation();
                releasePreviewJoystick();
              }
            }}
            style={
              previewMode && draft.joystick.floating && previewJoy.active
                ? {
                    left: `${previewJoy.originX}px`,
                    top: `${previewJoy.originY}px`,
                    transform: 'translate(-50%, -50%)',
                    width: `${draft.joystick.size * 100}vmin`,
                    height: `${draft.joystick.size * 100}vmin`,
                    opacity: draft.joystick.opacity,
                  }
                : {
                    left: `${draft.joystick.x * 100}%`,
                    top: `${draft.joystick.y * 100}%`,
                    width: `${draft.joystick.size * 112}vmin`,
                    height: `${draft.joystick.size * 112}vmin`,
                    opacity: previewMode ? draft.joystick.opacity : Math.max(0.42, draft.joystick.opacity),
                  }
            }
            className={`absolute flex items-center justify-center rounded-full border-2 backdrop-blur-sm transition-shadow ${
              joySelected && !previewMode
                ? 'border-purple-300 bg-purple-500/25 shadow-[0_0_24px_rgba(168,85,247,0.6)]'
                : 'border-white/35 bg-white/[0.08]'
            } ${previewMode ? 'cursor-grab active:cursor-grabbing' : 'cursor-move'}`}
          >
            {/* Deadzone ring */}
            <div
              aria-hidden="true"
              className="pointer-events-none absolute rounded-full border border-dashed border-white/25"
              style={{
                width: `${Math.max(18, draft.joystick.deadzone * 100)}%`,
                height: `${Math.max(18, draft.joystick.deadzone * 100)}%`,
              }}
            />

            {/* Directional Arrows */}
            {draft.joystick.showDirectionalArrows && (
              <>
                <span className="pointer-events-none absolute top-2 text-[10px] font-bold text-white/65">W</span>
                <span className="pointer-events-none absolute bottom-2 text-[10px] font-bold text-white/65">S</span>
                <span className="pointer-events-none absolute left-2.5 text-[10px] font-bold text-white/65">A</span>
                <span className="pointer-events-none absolute right-2.5 text-[10px] font-bold text-white/65">D</span>
              </>
            )}

            {/* Analog Thumb Knob */}
            <div
              className="pointer-events-none h-[36%] w-[36%] rounded-full border border-purple-200/80 bg-gradient-to-br from-[#8B35FF]/90 to-[#38BDF8]/80 shadow-lg"
              style={{
                transform:
                  previewMode && previewJoy.active
                    ? `translate(${previewJoy.nx * 70}%, ${previewJoy.ny * 70}%)`
                    : 'translate(0%, 0%)',
              }}
            />

            {/* Joystick Resize Handle */}
            {joySelected && !previewMode && (
              <div
                onPointerDown={(e) => {
                  e.stopPropagation();
                  dragRef.current = {
                    kind: 'resize_joy',
                    startX: e.clientX,
                    startY: e.clientY,
                    origX: draft.joystick.x,
                    origY: draft.joystick.y,
                    origW: 0,
                    origH: 0,
                    origJoySize: draft.joystick.size,
                    snapshot: cloneProfile(draft),
                  };
                }}
                title="Resize joystick"
                className="absolute -bottom-2 -right-2 h-5 w-5 cursor-nwse-resize rounded-full border-2 border-white bg-purple-500 shadow-md"
              />
            )}
          </div>
        )}

        {/* Touch Control Buttons */}
        {draft.buttons.map((b) => {
          const isVisible = b.visible !== false;
          if (!isVisible && previewMode) return null;
          const isSel = b.id === selectedId && !previewMode;
          const isToggled = toggledIds.has(b.id);
          const isHeld = previewMode && (activeBindings.includes(b.binding) || isToggled);
          const scale = b.scale ?? 1;
          const radius = b.borderRadius ?? 14;
          const bg = b.bgColor ?? '#12162b';

          return (
            <div
              key={b.id}
              onPointerDown={(e) => {
                e.stopPropagation();
                if (previewMode) {
                  const src = `btn:${b.id}`;
                  if (b.toggleable) {
                    setToggledIds((prev) => {
                      const next = new Set(prev);
                      if (next.has(b.id)) {
                        next.delete(b.id);
                        setBindingSource(src, b.binding, false, b.label);
                      } else {
                        next.add(b.id);
                        setBindingSource(src, b.binding, true, b.label);
                      }
                      return next;
                    });
                  } else {
                    setBindingSource(src, b.binding, true, b.label);
                    if (b.longPressEnabled && b.longPressBinding) {
                      const timer = window.setTimeout(() => {
                        setBindingSource(`lp:${b.id}`, b.longPressBinding!, true, `${b.label} (Long)`);
                      }, 420);
                      longPressTimersRef.current.set(b.id, timer);
                    }
                  }
                  return;
                }

                setSelectedId(b.id);
                setJoySelected(false);
                setInspectorTab('button');
                dragRef.current = {
                  kind: 'move_btn',
                  id: b.id,
                  startX: e.clientX,
                  startY: e.clientY,
                  origX: b.x,
                  origY: b.y,
                  origW: b.width,
                  origH: b.height,
                  origJoySize: draft.joystick.size,
                  snapshot: cloneProfile(draft),
                };
              }}
              onPointerUp={(e) => {
                if (!previewMode) return;
                e.stopPropagation();
                const timer = longPressTimersRef.current.get(b.id);
                if (timer) {
                  window.clearTimeout(timer);
                  longPressTimersRef.current.delete(b.id);
                }
                if (!b.toggleable) {
                  setBindingSource(`btn:${b.id}`, b.binding, false);
                }
                if (b.longPressEnabled && b.longPressBinding) {
                  setBindingSource(`lp:${b.id}`, b.longPressBinding, false);
                }
              }}
              onPointerCancel={() => {
                if (!previewMode) return;
                const timer = longPressTimersRef.current.get(b.id);
                if (timer) {
                  window.clearTimeout(timer);
                  longPressTimersRef.current.delete(b.id);
                }
                if (!b.toggleable) {
                  setBindingSource(`btn:${b.id}`, b.binding, false);
                }
                if (b.longPressEnabled && b.longPressBinding) {
                  setBindingSource(`lp:${b.id}`, b.longPressBinding, false);
                }
              }}
              onDoubleClick={(e) => {
                if (previewMode) return;
                e.stopPropagation();
                setSelectedId(b.id);
                setInspectorTab('button');
                setInspectorOpen(true);
              }}
              style={{
                left: `${b.x * 100}%`,
                top: `${b.y * 100}%`,
                width: `${b.width * 100}%`,
                height: `${b.height * 100}%`,
                borderRadius: `${radius}px`,
                backgroundColor: `${bg}${Math.round(clamp(isHeld ? 0.92 : b.opacity, 0.14, 1) * 200)
                  .toString(16)
                  .padStart(2, '0')}`,
                opacity: isVisible ? (previewMode ? b.opacity : Math.max(0.35, b.opacity)) : 0.25,
                transform: `scale(${scale}) rotate(${b.rotation ?? 0}deg)`,
              }}
              className={`absolute flex flex-col items-center justify-center border backdrop-blur-xs transition-colors ${
                isSel
                  ? 'z-20 border-2 border-purple-300 shadow-[0_0_20px_rgba(168,85,247,0.65)]'
                  : isHeld
                    ? 'z-10 border-2 border-emerald-300 text-white shadow-[0_0_18px_rgba(52,211,153,0.55)]'
                    : isVisible
                      ? 'border-white/30 text-slate-100 hover:border-white/55'
                      : 'border-dashed border-slate-500 text-slate-400'
              } ${previewMode ? 'cursor-pointer' : 'cursor-move'}`}
            >
              {b.icon && b.icon !== 'none' && <ControlIcon icon={b.icon} className="h-3.5 w-3.5 sm:h-4 sm:w-4" />}
              <span className="truncate px-1 font-mono text-[9px] font-bold leading-tight sm:text-[10px]">
                {b.label}
              </span>

              {b.toggleable && (
                <span
                  className={`absolute right-1 top-1 h-1.5 w-1.5 rounded-full ${
                    isToggled ? 'bg-emerald-300' : 'bg-purple-300/80'
                  }`}
                />
              )}

              {/* Bottom-Right Resize Handle */}
              {isSel && (
                <div
                  onPointerDown={(e) => {
                    e.stopPropagation();
                    dragRef.current = {
                      kind: 'resize_btn',
                      id: b.id,
                      startX: e.clientX,
                      startY: e.clientY,
                      origX: b.x,
                      origY: b.y,
                      origW: b.width,
                      origH: b.height,
                      origJoySize: draft.joystick.size,
                      snapshot: cloneProfile(draft),
                    };
                  }}
                  title="Resize button"
                  className="absolute -bottom-2 -right-2 h-4 w-4 cursor-nwse-resize rounded-full border-2 border-white bg-purple-500 shadow"
                />
              )}
            </div>
          );
        })}

        {/* Floating Drag Readout */}
        {dragHud && !previewMode && (
          <div className="pointer-events-none fixed bottom-4 left-1/2 z-40 -translate-x-1/2 rounded-full border border-purple-300/40 bg-[#0b0e1e]/90 px-3.5 py-1 font-mono text-[11px] font-semibold text-purple-100 backdrop-blur-md">
            {dragHud}
          </div>
        )}

        {/* Live Preview Minimal Overlay */}
        {previewMode && (
          <>
            <div className="pointer-events-none fixed left-1/2 top-3 z-40 flex -translate-x-1/2 flex-col items-center gap-1">
              <div className="rounded-full border border-white/15 bg-[#080914]/80 px-3.5 py-1 font-mono text-[11px] text-emerald-200 backdrop-blur-md">
                {activeBindings.length > 0 ? activeBindings.join(' + ') : lastEventLog}
              </div>
              {draft.joystick.enabled && previewJoy.active && (
                <span className="font-mono text-[10px] text-sky-200">
                  Stick {Math.round(previewJoy.mag * 100)}% ({previewJoy.nx.toFixed(2)}, {previewJoy.ny.toFixed(2)})
                </span>
              )}
            </div>
            <button
              type="button"
              onClick={() => setPreviewMode(false)}
              className="fixed right-3 top-3 z-40 inline-flex items-center gap-1.5 rounded-full border border-purple-300/50 bg-[#0e1124]/90 px-4 py-1.5 text-xs font-bold text-white backdrop-blur-md hover:bg-purple-500/35"
            >
              <X className="h-3.5 w-3.5" />
              Exit Preview
            </button>
          </>
        )}

        {/* Slim Collapsible Floating Toolbar (top-center, leaves canvas maximally open) */}
        {!previewMode && (
          <div className="fixed left-1/2 top-2.5 z-30 flex max-w-[96vw] -translate-x-1/2 items-center gap-1 overflow-x-auto rounded-2xl border border-white/15 bg-[#0b0e1e]/85 p-1.5 shadow-2xl backdrop-blur-xl">
            <button
              type="button"
              onClick={handleCancelClick}
              title="Cancel"
              className="inline-flex h-8 items-center gap-1 rounded-xl px-2.5 text-xs font-medium text-slate-200 hover:bg-white/10"
            >
              <X className="h-3.5 w-3.5" />
              <span className="hidden sm:inline">Cancel</span>
            </button>

            <span className="hidden h-4 w-px bg-white/15 sm:block" />

            <span className="hidden px-2 font-display text-xs font-bold text-white md:inline">
              {draft.name}
            </span>

            <button
              type="button"
              onClick={handleUndo}
              disabled={undoStack.length === 0}
              title="Undo"
              className="flex h-8 w-8 items-center justify-center rounded-xl text-slate-200 hover:bg-white/10 disabled:opacity-35"
            >
              <Undo2 className="h-3.5 w-3.5" />
            </button>
            <button
              type="button"
              onClick={handleRedo}
              disabled={redoStack.length === 0}
              title="Redo"
              className="flex h-8 w-8 items-center justify-center rounded-xl text-slate-200 hover:bg-white/10 disabled:opacity-35"
            >
              <Redo2 className="h-3.5 w-3.5" />
            </button>

            <button
              type="button"
              onClick={() => {
                setShowGrid((v) => !v);
                setSnapEnabled((v) => !v);
              }}
              title="Toggle grid & snap guides"
              className={`flex h-8 w-8 items-center justify-center rounded-xl transition-colors ${
                showGrid ? 'bg-purple-500/25 text-purple-200' : 'text-slate-400 hover:bg-white/10'
              }`}
            >
              <Grid3X3 className="h-3.5 w-3.5" />
            </button>

            <button
              type="button"
              onClick={() => setShowSafeArea((v) => !v)}
              title="Toggle safe area guide"
              className={`flex h-8 w-8 items-center justify-center rounded-xl transition-colors ${
                showSafeArea ? 'bg-sky-500/20 text-sky-200' : 'text-slate-400 hover:bg-white/10'
              }`}
            >
              <Shield className="h-3.5 w-3.5" />
            </button>

            <button
              type="button"
              onClick={handleAddButton}
              title="Add button"
              className="inline-flex h-8 items-center gap-1 rounded-xl border border-purple-400/35 bg-purple-500/15 px-2.5 text-xs font-semibold text-purple-100 hover:bg-purple-500/25"
            >
              <Plus className="h-3.5 w-3.5" />
              <span className="hidden sm:inline">Add</span>
            </button>

            <button
              type="button"
              onClick={() => setInspectorOpen((v) => !v)}
              title="Toggle settings drawer"
              className={`inline-flex h-8 items-center gap-1 rounded-xl px-2.5 text-xs font-semibold transition-colors ${
                inspectorOpen ? 'bg-purple-500 text-white' : 'bg-white/10 text-slate-100 hover:bg-white/15'
              }`}
            >
              <SlidersHorizontal className="h-3.5 w-3.5" />
              <span className="hidden sm:inline">Settings</span>
            </button>

            <button
              type="button"
              onClick={handleResetAll}
              title="Reset layout"
              className="inline-flex h-8 items-center gap-1 rounded-xl px-2.5 text-xs font-medium text-slate-200 hover:bg-white/10"
            >
              <RotateCcw className="h-3.5 w-3.5" />
              <span className="hidden lg:inline">Reset</span>
            </button>

            <button
              type="button"
              onClick={() => setPreviewMode(true)}
              title="Live Preview"
              className="inline-flex h-8 items-center gap-1 rounded-xl border border-emerald-400/40 bg-emerald-500/15 px-2.5 text-xs font-semibold text-emerald-200 hover:bg-emerald-500/25"
            >
              <Play className="h-3.5 w-3.5" />
              <span className="hidden sm:inline">Preview</span>
            </button>

            <button
              type="button"
              onClick={() => onSave(draft)}
              className="nx-play-btn inline-flex h-8 items-center gap-1.5 rounded-xl px-3.5 text-xs font-bold text-white"
            >
              <Save className="h-3.5 w-3.5" />
              Save
            </button>
          </div>
        )}

        {/* Collapsible Inspector Drawer (hidden by default for maximum blank canvas!) */}
        {!previewMode && inspectorOpen && (
          <aside className="fixed bottom-3 right-3 top-14 z-30 flex w-[280px] max-w-[90vw] flex-col overflow-hidden rounded-2xl border border-white/15 bg-[#0a0d1d]/92 shadow-2xl backdrop-blur-xl">
            <div className="flex items-center justify-between border-b border-white/10 px-3 py-2.5">
              <div className="flex gap-1">
                {(['button', 'joystick', 'preset'] as InspectorTab[]).map((t) => (
                  <button
                    key={t}
                    type="button"
                    onClick={() => setInspectorTab(t)}
                    className={`rounded-lg px-2.5 py-1 text-[11px] font-semibold capitalize ${
                      inspectorTab === t
                        ? 'bg-purple-500/35 text-white'
                        : 'text-slate-300 hover:bg-white/10'
                    }`}
                  >
                    {t}
                  </button>
                ))}
              </div>
              <button
                type="button"
                onClick={() => setInspectorOpen(false)}
                aria-label="Hide settings panel"
                className="rounded-lg p-1 text-slate-400 hover:bg-white/10 hover:text-white"
              >
                <X className="h-3.5 w-3.5" />
              </button>
            </div>

            <div className="flex-1 space-y-3 overflow-y-auto p-3.5 text-xs">
              {inspectorTab === 'button' && (
                <>
                  {selectedBtn ? (
                    <>
                      <div className="flex gap-1.5">
                        <button
                          type="button"
                          onClick={handleDuplicateSelected}
                          className="inline-flex flex-1 items-center justify-center gap-1 rounded-lg border border-white/15 bg-white/[0.06] py-1.5 text-[11px] font-semibold text-slate-100 hover:bg-white/12"
                        >
                          <Copy className="h-3 w-3" />
                          Duplicate
                        </button>
                        <button
                          type="button"
                          onClick={handleResetButtonPos}
                          className="inline-flex flex-1 items-center justify-center gap-1 rounded-lg border border-white/15 bg-white/[0.06] py-1.5 text-[11px] font-semibold text-slate-100 hover:bg-white/12"
                        >
                          <RotateCcw className="h-3 w-3" />
                          Reset Pos
                        </button>
                        <button
                          type="button"
                          onClick={handleDeleteSelected}
                          aria-label="Delete button"
                          className="inline-flex items-center justify-center rounded-lg border border-rose-400/35 bg-rose-500/15 px-2.5 text-rose-200 hover:bg-rose-500/25"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      </div>

                      <label className="block space-y-1 text-slate-300">
                        Label
                        <input
                          type="text"
                          value={selectedBtn.label}
                          maxLength={10}
                          onChange={(e) => updateSelectedButton({ label: e.target.value })}
                          className="nx-input w-full rounded-lg px-2.5 py-1.5 text-xs text-white"
                        />
                      </label>

                      <label className="block space-y-1 text-slate-300">
                        Minecraft Java Key Binding
                        <select
                          value={selectedBtn.binding}
                          onChange={(e) => updateSelectedButton({ binding: e.target.value })}
                          className="nx-input w-full rounded-lg px-2 py-1.5 font-mono text-[11px] text-white"
                        >
                          {JAVA_KEY_BINDINGS.map((k) => (
                            <option key={k.value} value={k.value}>
                              {k.label}
                            </option>
                          ))}
                        </select>
                      </label>

                      <label className="block space-y-1 text-slate-300">
                        Controller Mapping (Optional)
                        <select
                          value={selectedBtn.controllerBinding ?? ''}
                          onChange={(e) => updateSelectedButton({ controllerBinding: e.target.value })}
                          className="nx-input w-full rounded-lg px-2 py-1.5 text-[11px] text-white"
                        >
                          {CONTROLLER_BINDINGS.map((c) => (
                            <option key={c.value} value={c.value}>
                              {c.label}
                            </option>
                          ))}
                        </select>
                      </label>

                      <label className="block space-y-1 text-slate-300">
                        Icon
                        <select
                          value={selectedBtn.icon ?? 'none'}
                          onChange={(e) =>
                            updateSelectedButton({ icon: e.target.value as ControlIconId })
                          }
                          className="nx-input w-full rounded-lg px-2 py-1.5 text-[11px] text-white"
                        >
                          {ICON_OPTIONS.map((ic) => (
                            <option key={ic.id} value={ic.id}>
                              {ic.label}
                            </option>
                          ))}
                        </select>
                      </label>

                      <div>
                        <p className="mb-1.5 text-slate-300">Background Color</p>
                        <div className="flex flex-wrap gap-1.5">
                          {BUTTON_COLOR_SWATCHES.map((sw) => (
                            <button
                              key={sw.value}
                              type="button"
                              title={sw.label}
                              onClick={() => updateSelectedButton({ bgColor: sw.value })}
                              className={`h-6 w-6 rounded-lg border-2 ${
                                (selectedBtn.bgColor ?? '#12162b') === sw.value
                                  ? 'border-white'
                                  : 'border-white/20'
                              }`}
                              style={{ backgroundColor: sw.value }}
                            />
                          ))}
                        </div>
                      </div>

                      <div className="grid grid-cols-2 gap-2">
                        <MiniSlider label="X" value={Math.round(selectedBtn.x * 100)} min={0} max={95} suffix="%" onChange={(v) => updateSelectedButton({ x: clamp(v / 100, 0, 1 - selectedBtn.width) })} />
                        <MiniSlider label="Y" value={Math.round(selectedBtn.y * 100)} min={0} max={92} suffix="%" onChange={(v) => updateSelectedButton({ y: clamp(v / 100, 0, 1 - selectedBtn.height) })} />
                        <MiniSlider label="W" value={Math.round(selectedBtn.width * 100)} min={4} max={35} suffix="%" onChange={(v) => updateSelectedButton({ width: v / 100 })} />
                        <MiniSlider label="H" value={Math.round(selectedBtn.height * 100)} min={6} max={45} suffix="%" onChange={(v) => updateSelectedButton({ height: v / 100 })} />
                      </div>

                      <MiniSlider label="Scale" value={Math.round((selectedBtn.scale ?? 1) * 100)} min={65} max={160} suffix="%" onChange={(v) => updateSelectedButton({ scale: Number((v / 100).toFixed(2)) })} />
                      <MiniSlider label="Opacity" value={Math.round(selectedBtn.opacity * 100)} min={15} max={100} suffix="%" onChange={(v) => updateSelectedButton({ opacity: Number((v / 100).toFixed(2)) })} />
                      <MiniSlider label="Border Radius" value={Math.round(selectedBtn.borderRadius ?? 14)} min={0} max={99} suffix="px" onChange={(v) => updateSelectedButton({ borderRadius: v })} />

                      <div className="grid grid-cols-2 gap-1.5 pt-1">
                        <button
                          type="button"
                          onClick={() => updateSelectedButton({ toggleable: false })}
                          className={`rounded-lg py-1.5 text-[11px] font-semibold ${
                            !selectedBtn.toggleable ? 'bg-purple-500 text-white' : 'border border-white/15 text-slate-300'
                          }`}
                        >
                          Hold Mode
                        </button>
                        <button
                          type="button"
                          onClick={() => updateSelectedButton({ toggleable: true })}
                          className={`rounded-lg py-1.5 text-[11px] font-semibold ${
                            selectedBtn.toggleable ? 'bg-purple-500 text-white' : 'border border-white/15 text-slate-300'
                          }`}
                        >
                          Toggle Mode
                        </button>
                      </div>

                      <label className="flex items-center justify-between rounded-lg border border-white/10 bg-white/[0.04] px-2.5 py-2 text-[11px] text-slate-200">
                        <span className="inline-flex items-center gap-1.5">
                          {selectedBtn.visible === false ? <EyeOff className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
                          Visible in Gameplay
                        </span>
                        <input
                          type="checkbox"
                          checked={selectedBtn.visible !== false}
                          onChange={(e) => updateSelectedButton({ visible: e.target.checked })}
                          className="accent-purple-500"
                        />
                      </label>

                      <label className="flex items-center justify-between rounded-lg border border-white/10 bg-white/[0.04] px-2.5 py-2 text-[11px] text-slate-200">
                        <span>Long Press Action</span>
                        <input
                          type="checkbox"
                          checked={Boolean(selectedBtn.longPressEnabled)}
                          onChange={(e) => updateSelectedButton({ longPressEnabled: e.target.checked })}
                          className="accent-purple-500"
                        />
                      </label>

                      {selectedBtn.longPressEnabled && (
                        <label className="block space-y-1 text-slate-300">
                          Long Press Binding
                          <select
                            value={selectedBtn.longPressBinding ?? 'KEY_F'}
                            onChange={(e) => updateSelectedButton({ longPressBinding: e.target.value })}
                            className="nx-input w-full rounded-lg px-2 py-1.5 font-mono text-[11px] text-white"
                          >
                            {JAVA_KEY_BINDINGS.map((k) => (
                              <option key={k.value} value={k.value}>
                                {k.label}
                              </option>
                            ))}
                          </select>
                        </label>
                      )}
                    </>
                  ) : (
                    <p className="rounded-xl border border-dashed border-white/15 p-4 text-center text-slate-400">
                      Tap any button on the canvas to drag, resize, or customize its Java binding, color, icon, and mode.
                    </p>
                  )}
                </>
              )}

              {inspectorTab === 'joystick' && (
                <div className="space-y-3">
                  <ToggleRow
                    label="Enable 360° Analog Joystick"
                    checked={draft.joystick.enabled}
                    onChange={(v) => updateJoystick({ enabled: v })}
                  />
                  <div className="grid grid-cols-2 gap-1.5">
                    <button
                      type="button"
                      onClick={() => updateJoystick({ floating: false })}
                      className={`rounded-lg py-1.5 text-[11px] font-semibold ${
                        !draft.joystick.floating ? 'bg-purple-500 text-white' : 'border border-white/15 text-slate-300'
                      }`}
                    >
                      Fixed
                    </button>
                    <button
                      type="button"
                      onClick={() => updateJoystick({ floating: true })}
                      className={`rounded-lg py-1.5 text-[11px] font-semibold ${
                        draft.joystick.floating ? 'bg-purple-500 text-white' : 'border border-white/15 text-slate-300'
                      }`}
                    >
                      Floating
                    </button>
                  </div>
                  <MiniSlider label="Joystick Size" value={Math.round(draft.joystick.size * 100)} min={12} max={36} suffix="%" onChange={(v) => updateJoystick({ size: v / 100 })} />
                  <MiniSlider label="Opacity" value={Math.round(draft.joystick.opacity * 100)} min={20} max={100} suffix="%" onChange={(v) => updateJoystick({ opacity: v / 100 })} />
                  <MiniSlider label="Deadzone" value={Math.round(draft.joystick.deadzone * 100)} min={5} max={45} suffix="%" onChange={(v) => updateJoystick({ deadzone: v / 100 })} />
                  <MiniSlider label="Sensitivity" value={Math.round(draft.joystick.sensitivity * 100)} min={50} max={200} suffix="%" onChange={(v) => updateJoystick({ sensitivity: v / 100 })} />
                  <MiniSlider label="Sprint Push Threshold" value={Math.round(draft.joystick.autoSprintThreshold * 100)} min={65} max={100} suffix="%" onChange={(v) => updateJoystick({ autoSprintThreshold: v / 100 })} />
                  <ToggleRow
                    label="Diagonal Movement"
                    checked={draft.joystick.diagonalEnabled}
                    onChange={(v) => updateJoystick({ diagonalEnabled: v })}
                  />
                  <ToggleRow
                    label="Auto Sprint on Full Push"
                    checked={draft.joystick.sprintOnFullPush}
                    onChange={(v) => updateJoystick({ sprintOnFullPush: v })}
                  />
                  <ToggleRow
                    label="Sneak Locks Walk Speed"
                    checked={draft.joystick.sneakLocksWalk}
                    onChange={(v) => updateJoystick({ sneakLocksWalk: v })}
                  />
                  <ToggleRow
                    label="Show W/A/S/D Arrows"
                    checked={draft.joystick.showDirectionalArrows}
                    onChange={(v) => updateJoystick({ showDirectionalArrows: v })}
                  />
                </div>
              )}

              {inspectorTab === 'preset' && (
                <div className="space-y-2.5">
                  <p className="text-[11px] text-slate-400">
                    Load a preset template, customize freely, then Save or store as a new profile.
                  </p>
                  {PRESET_META.map((p) => (
                    <button
                      key={p.id}
                      type="button"
                      onClick={() => handleApplyPreset(p.id)}
                      className={`w-full rounded-xl border p-2.5 text-left transition-colors ${
                        draft.presetId === p.id
                          ? 'border-purple-400 bg-purple-500/20'
                          : 'border-white/12 bg-white/[0.04] hover:border-white/30'
                      }`}
                    >
                      <div className="flex items-center gap-1.5 text-xs font-bold text-white">
                        <LayoutTemplate className="h-3.5 w-3.5 text-purple-300" />
                        {p.label}
                      </div>
                      <p className="mt-1 text-[10px] leading-snug text-slate-300/80">{p.description}</p>
                    </button>
                  ))}

                  <MiniSlider
                    label="Safe Area Padding"
                    value={draft.safeAreaPaddingPct}
                    min={0}
                    max={6}
                    suffix="%"
                    onChange={(v) => mutateDraft((prev) => ({ ...prev, safeAreaPaddingPct: v }), false)}
                  />

                  {onSaveAsNew && (
                    <div className="space-y-1.5 border-t border-white/10 pt-2.5">
                      <p className="text-[11px] font-semibold text-slate-200">Save as New Layout</p>
                      <input
                        type="text"
                        value={newLayoutName}
                        onChange={(e) => setNewLayoutName(e.target.value)}
                        placeholder="e.g. Bedwars 4-Finger"
                        className="nx-input w-full rounded-lg px-2.5 py-1.5 text-xs text-white"
                      />
                      <button
                        type="button"
                        disabled={!newLayoutName.trim()}
                        onClick={() => {
                          onSaveAsNew(draft, newLayoutName.trim());
                          setNewLayoutName('');
                        }}
                        className="nx-play-btn w-full rounded-lg py-1.5 text-xs font-bold text-white disabled:opacity-45"
                      >
                        Save New Profile
                      </button>
                    </div>
                  )}
                </div>
              )}
            </div>
          </aside>
        )}

        {/* Inline Discard Confirmation Modal */}
        {confirmDiscard && (
          <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs">
            <div className="nx-glass w-full max-w-sm space-y-4 rounded-2xl p-5">
              <p className="font-display text-base font-bold text-white">Discard unsaved changes?</p>
              <p className="text-xs text-slate-300">
                You have unsaved edits to <strong className="text-white">{draft.name}</strong>.
              </p>
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setConfirmDiscard(false)}
                  className="rounded-xl border border-white/15 px-3.5 py-2 text-xs text-slate-200"
                >
                  Keep Editing
                </button>
                <button
                  type="button"
                  onClick={onCancel}
                  className="rounded-xl bg-rose-600 px-3.5 py-2 text-xs font-semibold text-white hover:bg-rose-500"
                >
                  Discard
                </button>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}

function MiniSlider({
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
    <label className="block space-y-0.5 text-[11px] text-slate-300">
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

function ToggleRow({
  label,
  checked,
  onChange,
}: {
  label: string;
  checked: boolean;
  onChange: (next: boolean) => void;
}) {
  return (
    <label className="flex items-center justify-between rounded-lg border border-white/10 bg-white/[0.04] px-2.5 py-2 text-[11px] text-slate-200">
      <span>{label}</span>
      <input
        type="checkbox"
        checked={checked}
        onChange={(e) => onChange(e.target.checked)}
        className="accent-purple-500"
      />
    </label>
  );
}
