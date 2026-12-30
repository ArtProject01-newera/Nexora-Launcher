import type {
  ControlButtonConfig,
  ControlIconId,
  ControlPresetId,
  ControlProfileData,
  ControlProfileKind,
  ControlsStoreState,
  JoystickConfig,
} from '../types';
import { STORAGE_KEYS, readStorage, writeStorage } from './storage';

export interface KeyBindingOption {
  value: string;
  label: string;
  group: 'Movement' | 'Action & Mouse' | 'Java Function' | 'Hotbar' | 'Utility';
  glfwCode: number;
}

export const JAVA_KEY_BINDINGS: KeyBindingOption[] = [
  // Movement
  { value: 'KEY_W', label: 'W — Forward', group: 'Movement', glfwCode: 87 },
  { value: 'KEY_S', label: 'S — Backward', group: 'Movement', glfwCode: 83 },
  { value: 'KEY_A', label: 'A — Left', group: 'Movement', glfwCode: 65 },
  { value: 'KEY_D', label: 'D — Right', group: 'Movement', glfwCode: 68 },
  { value: 'KEY_SPACE', label: 'Space — Jump', group: 'Movement', glfwCode: 32 },
  { value: 'KEY_LEFT_SHIFT', label: 'Shift — Sneak', group: 'Movement', glfwCode: 340 },
  { value: 'KEY_LEFT_CONTROL', label: 'Ctrl — Sprint', group: 'Movement', glfwCode: 341 },

  // Action & Mouse
  { value: 'MOUSE_LEFT', label: 'LMB — Attack / Break', group: 'Action & Mouse', glfwCode: 0 },
  { value: 'MOUSE_RIGHT', label: 'RMB — Use / Place / Interact', group: 'Action & Mouse', glfwCode: 1 },
  { value: 'MOUSE_MIDDLE', label: 'MMB — Pick Block', group: 'Action & Mouse', glfwCode: 2 },
  { value: 'MOUSE_SCROLL_UP', label: 'Scroll + — Prev Slot', group: 'Action & Mouse', glfwCode: -10 },
  { value: 'MOUSE_SCROLL_DOWN', label: 'Scroll - — Next Slot', group: 'Action & Mouse', glfwCode: -11 },
  { value: 'MOUSE_MOVE', label: 'Camera / Mouse Pad', group: 'Action & Mouse', glfwCode: -12 },

  // Minecraft Java Function Buttons
  { value: 'KEY_F1', label: 'F1 — Hide / Show HUD', group: 'Java Function', glfwCode: 290 },
  { value: 'KEY_F2', label: 'F2 — Screenshot', group: 'Java Function', glfwCode: 291 },
  { value: 'KEY_F3', label: 'F3 — Debug Screen', group: 'Java Function', glfwCode: 292 },
  { value: 'KEY_F5', label: 'F5 — Change Perspective', group: 'Java Function', glfwCode: 294 },
  { value: 'KEY_F11', label: 'F11 — Fullscreen', group: 'Java Function', glfwCode: 300 },

  // Utility
  { value: 'KEY_E', label: 'E — Inventory', group: 'Utility', glfwCode: 69 },
  { value: 'KEY_Q', label: 'Q — Drop Item', group: 'Utility', glfwCode: 81 },
  { value: 'KEY_F', label: 'F — Swap Offhand', group: 'Utility', glfwCode: 70 },
  { value: 'KEY_T', label: 'T — Chat', group: 'Utility', glfwCode: 84 },
  { value: 'KEY_SLASH', label: '/ — Command', group: 'Utility', glfwCode: 47 },
  { value: 'KEY_TAB', label: 'Tab — Player List', group: 'Utility', glfwCode: 258 },
  { value: 'KEY_ESCAPE', label: 'Esc — Game Menu', group: 'Utility', glfwCode: 256 },
  { value: 'KEY_ENTER', label: 'Enter — Confirm', group: 'Utility', glfwCode: 257 },

  // Hotbar 1-9
  { value: 'KEY_1', label: '1 — Hotbar Slot 1', group: 'Hotbar', glfwCode: 49 },
  { value: 'KEY_2', label: '2 — Hotbar Slot 2', group: 'Hotbar', glfwCode: 50 },
  { value: 'KEY_3', label: '3 — Hotbar Slot 3', group: 'Hotbar', glfwCode: 51 },
  { value: 'KEY_4', label: '4 — Hotbar Slot 4', group: 'Hotbar', glfwCode: 52 },
  { value: 'KEY_5', label: '5 — Hotbar Slot 5', group: 'Hotbar', glfwCode: 53 },
  { value: 'KEY_6', label: '6 — Hotbar Slot 6', group: 'Hotbar', glfwCode: 54 },
  { value: 'KEY_7', label: '7 — Hotbar Slot 7', group: 'Hotbar', glfwCode: 55 },
  { value: 'KEY_8', label: '8 — Hotbar Slot 8', group: 'Hotbar', glfwCode: 56 },
  { value: 'KEY_9', label: '9 — Hotbar Slot 9', group: 'Hotbar', glfwCode: 57 },
];

export const CONTROLLER_BINDINGS = [
  { value: '', label: 'None (Touch Only)' },
  { value: 'BUTTON_A', label: 'A / Cross (Jump)' },
  { value: 'BUTTON_B', label: 'B / Circle (Drop)' },
  { value: 'BUTTON_X', label: 'X / Square (Inventory)' },
  { value: 'BUTTON_Y', label: 'Y / Triangle (Chat)' },
  { value: 'BUTTON_L1', label: 'LB / L1 (Use/Place)' },
  { value: 'BUTTON_R1', label: 'RB / R1 (Attack)' },
  { value: 'BUTTON_L2', label: 'LT / L2 (Secondary)' },
  { value: 'BUTTON_R2', label: 'RT / R2 (Primary)' },
  { value: 'BUTTON_THUMBL', label: 'L3 (Sprint)' },
  { value: 'BUTTON_THUMBR', label: 'R3 (Sneak)' },
  { value: 'BUTTON_START', label: 'Start / Options (Esc)' },
  { value: 'BUTTON_SELECT', label: 'Select / Share (Tab)' },
  { value: 'DPAD_UP', label: 'D-Pad Up' },
  { value: 'DPAD_DOWN', label: 'D-Pad Down' },
  { value: 'DPAD_LEFT', label: 'D-Pad Left' },
  { value: 'DPAD_RIGHT', label: 'D-Pad Right' },
];

export const BUTTON_COLOR_SWATCHES = [
  { label: 'Glass Dark', value: '#12162b' },
  { label: 'NEXORA Purple', value: '#4c1d95' },
  { label: 'Violet Glow', value: '#6d28d9' },
  { label: 'Sky Blue', value: '#0c4a6e' },
  { label: 'Emerald', value: '#064e3b' },
  { label: 'Crimson', value: '#881337' },
  { label: 'Amber', value: '#78350f' },
  { label: 'Slate', value: '#1e293b' },
];

export const ICON_OPTIONS: Array<{ id: ControlIconId; label: string }> = [
  { id: 'none', label: 'Text Only' },
  { id: 'jump', label: 'Jump' },
  { id: 'sneak', label: 'Sneak' },
  { id: 'sprint', label: 'Sprint' },
  { id: 'attack', label: 'Attack' },
  { id: 'use', label: 'Use' },
  { id: 'place', label: 'Place Block' },
  { id: 'interact', label: 'Interact' },
  { id: 'inventory', label: 'Inventory' },
  { id: 'drop', label: 'Drop' },
  { id: 'chat', label: 'Chat' },
  { id: 'menu', label: 'Menu' },
  { id: 'hud', label: 'HUD (F1)' },
  { id: 'screenshot', label: 'Camera (F2)' },
  { id: 'debug', label: 'Debug (F3)' },
  { id: 'camera', label: 'Perspective (F5)' },
  { id: 'fullscreen', label: 'Fullscreen (F11)' },
  { id: 'tab', label: 'Players (Tab)' },
  { id: 'dpad_up', label: 'Arrow Up' },
  { id: 'dpad_down', label: 'Arrow Down' },
  { id: 'dpad_left', label: 'Arrow Left' },
  { id: 'dpad_right', label: 'Arrow Right' },
  { id: 'mouse', label: 'Mouse Pad' },
];

export const PRESET_META: Array<{ id: ControlPresetId; label: string; description: string }> = [
  {
    id: 'bedrock',
    label: 'Minecraft Bedrock Style',
    description: '360° analog joystick + left D-pad keys, right Jump/Sneak/Sprint/Attack/Use/Place/Interact + Java F-keys & 1–9.',
  },
  {
    id: 'classic_java',
    label: 'Classic Java Touch',
    description: 'PojavLauncher-inspired WASD cluster, LMB/RMB, Scroll +/-, full hotbar 1–9 & F1/F2/F3/F5/F11.',
  },
  {
    id: 'compact',
    label: 'Compact Controls',
    description: 'Minimal translucent footprint keeping gameplay sightlines wide open in Landscape.',
  },
  {
    id: 'custom',
    label: 'Custom Layout',
    description: 'Editable template starting from Bedrock ergonomics for personal tailoring.',
  },
];

export const PROFILE_KINDS: Array<{ id: ControlProfileKind; label: string }> = [
  { id: 'survival', label: 'Survival' },
  { id: 'pvp', label: 'PvP' },
  { id: 'creative', label: 'Creative' },
  { id: 'parkour', label: 'Parkour' },
  { id: 'custom', label: 'Custom' },
];

export function defaultJoystick(overrides?: Partial<JoystickConfig>): JoystickConfig {
  return {
    enabled: true,
    x: 0.04,
    y: 0.50,
    size: 0.22,
    opacity: 0.62,
    deadzone: 0.18,
    sensitivity: 1.0,
    floating: false,
    diagonalEnabled: true,
    autoSprintThreshold: 0.92,
    sprintOnFullPush: true,
    sneakLocksWalk: true,
    showDirectionalArrows: true,
    ...overrides,
  };
}

function makeBtn(
  id: string,
  label: string,
  binding: string,
  x: number,
  y: number,
  width: number,
  height: number,
  extra?: Partial<ControlButtonConfig>
): ControlButtonConfig {
  return {
    id,
    label,
    binding,
    type: binding.startsWith('MOUSE_') ? (binding === 'MOUSE_MOVE' ? 'mouse_move' : 'mouse_button') : 'key',
    x,
    y,
    width,
    height,
    scale: 1,
    opacity: 0.62,
    bgColor: '#12162b',
    borderRadius: 14,
    icon: 'none',
    visible: true,
    toggleable: false,
    longPressEnabled: false,
    longPressBinding: '',
    controllerBinding: '',
    rotation: 0,
    ...extra,
  };
}

function hotbarButtons(startX: number, y: number, w: number, h: number, gap: number, opacity = 0.54): ControlButtonConfig[] {
  const list: ControlButtonConfig[] = [];
  for (let i = 1; i <= 9; i++) {
    list.push(
      makeBtn(`btn_slot_${i}`, String(i), `KEY_${i}`, Number((startX + (i - 1) * (w + gap)).toFixed(4)), y, w, h, {
        opacity,
        borderRadius: 8,
        icon: 'none',
      })
    );
  }
  return list;
}

function javaFunctionBar(opacity = 0.54): ControlButtonConfig[] {
  return [
    makeBtn('btn_esc', 'ESC', 'KEY_ESCAPE', 0.02, 0.035, 0.052, 0.075, { icon: 'menu', opacity, controllerBinding: 'BUTTON_START', borderRadius: 10 }),
    makeBtn('btn_f1', 'F1', 'KEY_F1', 0.078, 0.035, 0.044, 0.075, { icon: 'hud', opacity, borderRadius: 10 }),
    makeBtn('btn_f2', 'F2', 'KEY_F2', 0.128, 0.035, 0.044, 0.075, { icon: 'screenshot', opacity, borderRadius: 10 }),
    makeBtn('btn_f3', 'F3', 'KEY_F3', 0.178, 0.035, 0.044, 0.075, { icon: 'debug', opacity, borderRadius: 10 }),
    makeBtn('btn_f5', 'F5', 'KEY_F5', 0.228, 0.035, 0.044, 0.075, { icon: 'camera', opacity, borderRadius: 10 }),
    makeBtn('btn_f11', 'F11', 'KEY_F11', 0.278, 0.035, 0.046, 0.075, { icon: 'fullscreen', opacity, borderRadius: 10 }),
    makeBtn('btn_tab', 'TAB', 'KEY_TAB', 0.33, 0.035, 0.05, 0.075, { icon: 'tab', opacity, controllerBinding: 'BUTTON_SELECT', borderRadius: 10 }),
    makeBtn('btn_chat', 'T', 'KEY_T', 0.875, 0.035, 0.048, 0.075, { icon: 'chat', opacity, controllerBinding: 'BUTTON_Y', borderRadius: 10 }),
    makeBtn('btn_drop', 'Q', 'KEY_Q', 0.93, 0.035, 0.048, 0.075, { icon: 'drop', opacity, controllerBinding: 'BUTTON_B', borderRadius: 10 }),
  ];
}

export function buildPresetLayout(presetId: ControlPresetId): {
  joystick: JoystickConfig;
  buttons: ControlButtonConfig[];
} {
  if (presetId === 'classic_java') {
    return {
      joystick: defaultJoystick({ enabled: false }),
      buttons: [
        ...javaFunctionBar(0.58),
        // Left classic WASD cluster
        makeBtn('btn_w', 'W', 'KEY_W', 0.095, 0.49, 0.068, 0.125, { icon: 'dpad_up', opacity: 0.68, borderRadius: 12 }),
        makeBtn('btn_a', 'A', 'KEY_A', 0.02, 0.635, 0.068, 0.125, { icon: 'dpad_left', opacity: 0.68, borderRadius: 12 }),
        makeBtn('btn_s', 'S', 'KEY_S', 0.095, 0.635, 0.068, 0.125, { icon: 'dpad_down', opacity: 0.68, borderRadius: 12 }),
        makeBtn('btn_d', 'D', 'KEY_D', 0.17, 0.635, 0.068, 0.125, { icon: 'dpad_right', opacity: 0.68, borderRadius: 12 }),
        makeBtn('btn_sprint', 'CTRL', 'KEY_LEFT_CONTROL', 0.02, 0.35, 0.072, 0.105, { icon: 'sprint', toggleable: true, opacity: 0.64, controllerBinding: 'BUTTON_THUMBL' }),
        makeBtn('btn_sneak', 'SHIFT', 'KEY_LEFT_SHIFT', 0.102, 0.35, 0.074, 0.105, { icon: 'sneak', toggleable: true, opacity: 0.64, controllerBinding: 'BUTTON_THUMBR' }),
        // Camera trackpad
        makeBtn('btn_mouse_pad', 'LOOK PAD', 'MOUSE_MOVE', 0.38, 0.16, 0.28, 0.56, { icon: 'mouse', opacity: 0.22, borderRadius: 18 }),
        // Right Java Mouse & Jump
        makeBtn('btn_attack', 'LMB', 'MOUSE_LEFT', 0.74, 0.38, 0.105, 0.165, { icon: 'attack', bgColor: '#881337', opacity: 0.68, controllerBinding: 'BUTTON_R1', borderRadius: 18 }),
        makeBtn('btn_use', 'RMB', 'MOUSE_RIGHT', 0.86, 0.38, 0.105, 0.165, { icon: 'use', bgColor: '#0c4a6e', opacity: 0.68, controllerBinding: 'BUTTON_L1', borderRadius: 18 }),
        makeBtn('btn_inv', 'E', 'KEY_E', 0.74, 0.585, 0.085, 0.135, { icon: 'inventory', opacity: 0.66, controllerBinding: 'BUTTON_X', borderRadius: 14 }),
        makeBtn('btn_jump', 'SPACE', 'KEY_SPACE', 0.838, 0.585, 0.128, 0.155, { icon: 'jump', bgColor: '#4c1d95', opacity: 0.72, controllerBinding: 'BUTTON_A', borderRadius: 18 }),
        ...hotbarButtons(0.28, 0.87, 0.044, 0.095, 0.005, 0.58),
      ],
    };
  }

  if (presetId === 'compact') {
    return {
      joystick: defaultJoystick({ enabled: true, x: 0.035, y: 0.53, size: 0.19, opacity: 0.48, floating: true }),
      buttons: [
        makeBtn('btn_esc', 'ESC', 'KEY_ESCAPE', 0.02, 0.035, 0.052, 0.075, { icon: 'menu', opacity: 0.45 }),
        makeBtn('btn_f5', 'F5', 'KEY_F5', 0.08, 0.035, 0.046, 0.075, { icon: 'camera', opacity: 0.45 }),
        makeBtn('btn_chat', 'T', 'KEY_T', 0.88, 0.035, 0.046, 0.075, { icon: 'chat', opacity: 0.45 }),
        makeBtn('btn_inv', 'E', 'KEY_E', 0.932, 0.035, 0.048, 0.075, { icon: 'inventory', opacity: 0.48 }),
        makeBtn('btn_attack', 'ATK', 'MOUSE_LEFT', 0.77, 0.44, 0.088, 0.15, { icon: 'attack', bgColor: '#881337', opacity: 0.52, borderRadius: 99 }),
        makeBtn('btn_use', 'USE', 'MOUSE_RIGHT', 0.875, 0.44, 0.088, 0.15, { icon: 'use', bgColor: '#0c4a6e', opacity: 0.52, borderRadius: 99 }),
        makeBtn('btn_sneak', 'SHFT', 'KEY_LEFT_SHIFT', 0.77, 0.635, 0.08, 0.125, { icon: 'sneak', toggleable: true, opacity: 0.5, borderRadius: 99 }),
        makeBtn('btn_jump', 'JUMP', 'KEY_SPACE', 0.865, 0.615, 0.105, 0.165, { icon: 'jump', bgColor: '#4c1d95', opacity: 0.58, borderRadius: 99 }),
        ...hotbarButtons(0.30, 0.885, 0.040, 0.085, 0.005, 0.44),
      ],
    };
  }

  // Default: Minecraft Bedrock Style + Java Function Buttons
  return {
    joystick: defaultJoystick({ enabled: true, x: 0.035, y: 0.48, size: 0.23, opacity: 0.62, floating: false }),
    buttons: [
      // Top Java Function Bar (F1, F2, F3, F5, F11, Tab, Esc, Chat T, Drop Q)
      ...javaFunctionBar(0.56),

      // Left directional assist buttons alongside Analog Joystick (compact Bedrock fallback/tap)
      makeBtn('btn_fwd', 'W', 'KEY_W', 0.225, 0.445, 0.046, 0.085, { icon: 'dpad_up', opacity: 0.46, borderRadius: 10 }),
      makeBtn('btn_back', 'S', 'KEY_S', 0.225, 0.635, 0.046, 0.085, { icon: 'dpad_down', opacity: 0.46, borderRadius: 10 }),
      makeBtn('btn_left', 'A', 'KEY_A', 0.175, 0.54, 0.046, 0.085, { icon: 'dpad_left', opacity: 0.46, borderRadius: 10 }),
      makeBtn('btn_right', 'D', 'KEY_D', 0.275, 0.54, 0.046, 0.085, { icon: 'dpad_right', opacity: 0.46, borderRadius: 10 }),

      // Right Bedrock Action Cluster: Attack, Use, Place, Interact, Jump, Sneak, Sprint, Inventory
      makeBtn('btn_sprint', 'SPR', 'KEY_LEFT_CONTROL', 0.725, 0.30, 0.068, 0.105, {
        icon: 'sprint',
        bgColor: '#064e3b',
        opacity: 0.62,
        toggleable: true,
        borderRadius: 99,
        controllerBinding: 'BUTTON_THUMBL',
      }),
      makeBtn('btn_interact', 'INT', 'MOUSE_RIGHT', 0.805, 0.285, 0.072, 0.11, {
        icon: 'interact',
        bgColor: '#0c4a6e',
        opacity: 0.6,
        borderRadius: 99,
        longPressEnabled: true,
        longPressBinding: 'KEY_F',
      }),
      makeBtn('btn_inv', 'E', 'KEY_E', 0.892, 0.285, 0.074, 0.11, {
        icon: 'inventory',
        bgColor: '#4c1d95',
        opacity: 0.64,
        borderRadius: 14,
        controllerBinding: 'BUTTON_X',
      }),

      makeBtn('btn_attack', 'ATK', 'MOUSE_LEFT', 0.725, 0.435, 0.095, 0.155, {
        icon: 'attack',
        bgColor: '#881337',
        opacity: 0.68,
        borderRadius: 99,
        controllerBinding: 'BUTTON_R1',
      }),
      makeBtn('btn_place', 'PLC', 'MOUSE_RIGHT', 0.835, 0.425, 0.078, 0.125, {
        icon: 'place',
        bgColor: '#0c4a6e',
        opacity: 0.64,
        borderRadius: 99,
      }),
      makeBtn('btn_use', 'USE', 'MOUSE_RIGHT', 0.922, 0.435, 0.062, 0.125, {
        icon: 'use',
        bgColor: '#1e293b',
        opacity: 0.62,
        borderRadius: 99,
        controllerBinding: 'BUTTON_L1',
      }),

      makeBtn('btn_sneak', 'SNK', 'KEY_LEFT_SHIFT', 0.755, 0.635, 0.088, 0.138, {
        icon: 'sneak',
        bgColor: '#1e293b',
        opacity: 0.64,
        toggleable: true,
        borderRadius: 99,
        controllerBinding: 'BUTTON_THUMBR',
      }),
      makeBtn('btn_jump', 'JUMP', 'KEY_SPACE', 0.86, 0.595, 0.115, 0.185, {
        icon: 'jump',
        bgColor: '#6d28d9',
        opacity: 0.74,
        borderRadius: 99,
        controllerBinding: 'BUTTON_A',
      }),

      // Center Bottom Hotbar 1-9
      ...hotbarButtons(0.28, 0.875, 0.044, 0.092, 0.005, 0.54),
    ],
  };
}

export function createInitialProfiles(): ControlsStoreState {
  const now = new Date().toISOString();
  const bedrock = buildPresetLayout('bedrock');
  const pvpBase = buildPresetLayout('bedrock');
  const creativeBase = buildPresetLayout('classic_java');
  const parkourBase = buildPresetLayout('compact');

  const survival: ControlProfileData = {
    id: 'prof_survival',
    name: 'Survival',
    kind: 'survival',
    presetId: 'bedrock',
    joystick: bedrock.joystick,
    buttons: bedrock.buttons,
    safeAreaPaddingPct: 2,
    updatedAt: now,
  };

  const pvp: ControlProfileData = {
    id: 'prof_pvp',
    name: 'PvP',
    kind: 'pvp',
    presetId: 'bedrock',
    joystick: { ...pvpBase.joystick, deadzone: 0.12, sensitivity: 1.35, sprintOnFullPush: true, autoSprintThreshold: 0.78 },
    buttons: pvpBase.buttons.map((b) =>
      b.id === 'btn_attack' || b.id === 'btn_jump' || b.id === 'btn_use'
        ? { ...b, scale: 1.12, opacity: 0.78 }
        : b
    ),
    safeAreaPaddingPct: 2,
    updatedAt: now,
  };

  const creative: ControlProfileData = {
    id: 'prof_creative',
    name: 'Creative',
    kind: 'creative',
    presetId: 'classic_java',
    joystick: creativeBase.joystick,
    buttons: [
      ...creativeBase.buttons,
      makeBtn('btn_pick_block', 'MMB', 'MOUSE_MIDDLE', 0.665, 0.38, 0.064, 0.115, {
        icon: 'place',
        bgColor: '#78350f',
        opacity: 0.64,
        borderRadius: 12,
      }),
    ],
    safeAreaPaddingPct: 2,
    updatedAt: now,
  };

  const parkour: ControlProfileData = {
    id: 'prof_parkour',
    name: 'Parkour',
    kind: 'parkour',
    presetId: 'compact',
    joystick: { ...parkourBase.joystick, deadzone: 0.10, sensitivity: 1.2, sprintOnFullPush: true, floating: false },
    buttons: [
      ...parkourBase.buttons,
      makeBtn('btn_sprint', 'SPR', 'KEY_LEFT_CONTROL', 0.675, 0.635, 0.082, 0.125, {
        icon: 'sprint',
        bgColor: '#064e3b',
        opacity: 0.68,
        toggleable: true,
        borderRadius: 99,
      }),
    ],
    safeAreaPaddingPct: 2,
    updatedAt: now,
  };

  return {
    schemaVersion: 3,
    activeProfileId: survival.id,
    profiles: [survival, pvp, creative, parkour],
  };
}

export function isValidControlButton(value: unknown): value is ControlButtonConfig {
  if (!value || typeof value !== 'object') return false;
  const item = value as Partial<ControlButtonConfig>;
  return (
    typeof item.id === 'string' &&
    typeof item.label === 'string' &&
    typeof item.binding === 'string' &&
    typeof item.x === 'number' &&
    typeof item.y === 'number' &&
    typeof item.width === 'number' &&
    typeof item.height === 'number' &&
    typeof item.opacity === 'number'
  );
}

export function loadControlsStore(): ControlsStoreState {
  const raw = readStorage<unknown>(STORAGE_KEYS.controls, null);
  if (raw && typeof raw === 'object' && !Array.isArray(raw)) {
    const candidate = raw as Partial<ControlsStoreState> & { buttons?: unknown };
    if (Array.isArray(candidate.profiles) && candidate.profiles.length > 0) {
      const validProfiles = candidate.profiles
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
        const activeId = validProfiles.some((p) => p.id === candidate.activeProfileId)
          ? candidate.activeProfileId!
          : validProfiles[0].id;
        return { schemaVersion: 3, activeProfileId: activeId, profiles: validProfiles };
      }
    }
    // Migrate legacy v2 object { buttons: [...] }
    if (Array.isArray(candidate.buttons)) {
      const legacyButtons = candidate.buttons.filter(isValidControlButton);
      if (legacyButtons.length > 0) {
        const base = createInitialProfiles();
        base.profiles.push({
          id: 'prof_custom_migrated',
          name: 'Custom (Migrated)',
          kind: 'custom',
          presetId: 'custom',
          joystick: defaultJoystick({ enabled: false }),
          buttons: legacyButtons,
          safeAreaPaddingPct: 2,
          updatedAt: new Date().toISOString(),
        });
        base.activeProfileId = 'prof_custom_migrated';
        return base;
      }
    }
  } else if (Array.isArray(raw)) {
    const legacyButtons = raw.filter(isValidControlButton);
    if (legacyButtons.length > 0) {
      const base = createInitialProfiles();
      base.profiles.push({
        id: 'prof_custom_migrated',
        name: 'Custom (Migrated)',
        kind: 'custom',
        presetId: 'custom',
        joystick: defaultJoystick({ enabled: false }),
        buttons: legacyButtons,
        safeAreaPaddingPct: 2,
        updatedAt: new Date().toISOString(),
      });
      base.activeProfileId = 'prof_custom_migrated';
      return base;
    }
  }
  return createInitialProfiles();
}

export function saveControlsStore(store: ControlsStoreState): void {
  writeStorage(STORAGE_KEYS.controls, store);
}
