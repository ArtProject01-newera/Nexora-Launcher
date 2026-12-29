package com.nexora.launcher.controls;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.nexora.launcher.files.MinecraftFileManager;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Loads and persists editable touchscreen control layouts (nexora_controls.json).
 * Schema v2 includes virtual joystick, mouse/scroll sensitivity, invert Y, toggleable buttons,
 * rotation, border radius, visibility, control type, and optional controller binding.
 * Fully backward-compatible with older nexora_controls.json exports.
 */
public class ControlLayoutManager {

    public static final String TYPE_BUTTON = "button";
    public static final String TYPE_JOYSTICK = "joystick";
    public static final String TYPE_DPAD = "dpad";
    public static final String TYPE_MOUSE = "mouse";
    public static final String TYPE_CAMERA = "camera";
    public static final String TYPE_AIM = "aim";
    public static final String TYPE_FIRE = "fire";
    public static final String TYPE_JUMP = "jump";
    public static final String TYPE_CROUCH = "crouch";
    public static final String TYPE_SPRINT = "sprint";
    public static final String TYPE_RELOAD = "reload";
    public static final String TYPE_CUSTOM = "custom";

    private final File layoutFile;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    public ControlLayoutManager(MinecraftFileManager fileManager) {
        this.layoutFile = new File(fileManager.getControlsDir(), "nexora_controls.json");
    }

    public ControlLayout loadOrDefault() {
        if (layoutFile.exists()) {
            try (FileReader reader = new FileReader(layoutFile)) {
                ControlLayout loaded = gson.fromJson(reader, ControlLayout.class);
                if (loaded != null && loaded.buttons != null && !loaded.buttons.isEmpty()) {
                    normalizeLayout(loaded);
                    return loaded;
                }
            } catch (IOException | JsonSyntaxException ignored) {
                // Fall back to default layout
            }
        }
        return createDefaultLayout();
    }

    public void save(ControlLayout layout) throws IOException {
        if (layout == null) {
            throw new IOException("Control layout is null");
        }
        normalizeLayout(layout);
        File parent = layoutFile.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        File tempFile = new File(parent, layoutFile.getName() + ".tmp");
        try (FileWriter writer = new FileWriter(tempFile)) {
            gson.toJson(layout, writer);
            writer.flush();
        }
        if (tempFile.renameTo(layoutFile)) {
            return;
        }
        // Fallback when rename across existing file fails
        try (FileWriter writer = new FileWriter(layoutFile)) {
            gson.toJson(layout, writer);
            writer.flush();
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tempFile.delete();
        }
    }

    public String toJson(ControlLayout layout) {
        ControlLayout target = layout != null ? layout.copy() : createDefaultLayout();
        normalizeLayout(target);
        return gson.toJson(target);
    }

    public ControlLayout fromJson(String json) throws IllegalArgumentException {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("JSON konfigurasi kosong.");
        }
        try {
            ControlLayout parsed = gson.fromJson(json, ControlLayout.class);
            if (parsed == null || parsed.buttons == null || parsed.buttons.isEmpty()) {
                throw new IllegalArgumentException("Format JSON tidak memiliki daftar tombol (buttons).");
            }
            normalizeLayout(parsed);
            return parsed;
        } catch (JsonSyntaxException e) {
            throw new IllegalArgumentException("Format JSON tidak valid: " + e.getMessage(), e);
        }
    }

    public File getLayoutFile() {
        return layoutFile;
    }

    public static void normalizeLayout(ControlLayout layout) {
        if (layout == null) return;
        if (layout.schemaVersion < 2) {
            layout.schemaVersion = 2;
        }
        if (layout.name == null || layout.name.trim().isEmpty()) {
            layout.name = "NEXORA Touch Layout";
        }
        layout.joystickSize = clamp(layout.joystickSize, 0.12f, 0.42f);
        layout.joystickX = clamp(layout.joystickX, 0f, 0.90f);
        layout.joystickY = clamp(layout.joystickY, 0f, 0.90f);
        layout.joystickOpacity = layout.joystickOpacity <= 0f ? 0.85f : clamp(layout.joystickOpacity, 0.15f, 1.0f);
        layout.mouseSensitivity = clamp(layout.mouseSensitivity, 0.2f, 3.0f);
        layout.scrollSensitivity = clamp(layout.scrollSensitivity, 0.2f, 3.0f);
        layout.buttonSpacing = clamp(layout.buttonSpacing, 0f, 0.08f);
        if (layout.buttons == null) {
            layout.buttons = new ArrayList<>();
        }
        int autoIndex = 1;
        for (ControlButton btn : layout.buttons) {
            if (btn == null) continue;
            if (btn.id == null || btn.id.trim().isEmpty()) {
                btn.id = "btn_custom_" + (autoIndex++);
            }
            if (btn.label == null) {
                btn.label = "BTN";
            }
            if (btn.binding == null || btn.binding.trim().isEmpty()) {
                btn.binding = "KEY_SPACE";
            }
            if (btn.type == null || btn.type.trim().isEmpty()) {
                btn.type = inferTypeFromButton(btn);
            }
            if (btn.controllerBinding == null) {
                btn.controllerBinding = "";
            }
            btn.width = clamp(btn.width, 0.04f, 0.45f);
            btn.height = clamp(btn.height, 0.05f, 0.45f);
            btn.x = clamp(btn.x, 0f, Math.max(0f, 1f - btn.width));
            btn.y = clamp(btn.y, 0f, Math.max(0f, 1f - btn.height));
            btn.opacity = clamp(btn.opacity <= 0f ? 0.78f : btn.opacity, 0.10f, 1.0f);
            btn.borderRadius = clamp(btn.borderRadius < 0f ? 12f : btn.borderRadius, 0f, 48f);
            btn.rotation = clamp(btn.rotation, -180f, 180f);
        }
        for (int i = layout.buttons.size() - 1; i >= 0; i--) {
            if (layout.buttons.get(i) == null) {
                layout.buttons.remove(i);
            }
        }
    }

    public static String inferTypeFromButton(ControlButton btn) {
        if (btn == null) return TYPE_BUTTON;
        String id = btn.id != null ? btn.id.toLowerCase(Locale.US) : "";
        String binding = btn.binding != null ? btn.binding.toUpperCase(Locale.US) : "";
        if (id.contains("jump") || "KEY_SPACE".equals(binding)) return TYPE_JUMP;
        if (id.contains("sneak") || id.contains("crouch") || "KEY_LEFT_SHIFT".equals(binding)) return TYPE_CROUCH;
        if (id.contains("sprint") || "KEY_LEFT_CONTROL".equals(binding)) return TYPE_SPRINT;
        if (id.contains("atk") || id.contains("fire") || "MOUSE_LEFT".equals(binding)) return TYPE_FIRE;
        if (id.contains("use") || id.contains("aim") || "MOUSE_RIGHT".equals(binding)) return TYPE_AIM;
        if (id.contains("dpad")) return TYPE_DPAD;
        if (id.contains("mouse")) return TYPE_MOUSE;
        if (id.contains("cam")) return TYPE_CAMERA;
        if (id.contains("reload") || "KEY_R".equals(binding)) return TYPE_RELOAD;
        return TYPE_BUTTON;
    }

    public static ControlLayout createDefaultLayout() {
        ControlLayout layout = new ControlLayout();
        layout.schemaVersion = 2;
        layout.name = "NEXORA Default Touch Layout";
        layout.joystickEnabled = true;
        layout.joystickX = 0.04f;
        layout.joystickY = 0.50f;
        layout.joystickSize = 0.22f;
        layout.joystickOpacity = 0.85f;
        layout.mouseSensitivity = 1.0f;
        layout.scrollSensitivity = 1.0f;
        layout.invertY = false;
        layout.buttonSpacing = 0.02f;

        // Movement & action controls
        layout.buttons.add(makeBtn("btn_jump", "JUMP", "KEY_SPACE", "BUTTON_A", TYPE_JUMP, 0.84f, 0.72f, 0.12f, 0.16f, 0.82f, 18f, false));
        layout.buttons.add(makeBtn("btn_sneak", "SNK", "KEY_LEFT_SHIFT", "BUTTON_THUMBR", TYPE_CROUCH, 0.71f, 0.74f, 0.10f, 0.14f, 0.78f, 14f, true));
        layout.buttons.add(makeBtn("btn_sprint", "SPR", "KEY_LEFT_CONTROL", "BUTTON_THUMBL", TYPE_SPRINT, 0.05f, 0.34f, 0.09f, 0.12f, 0.78f, 14f, true));
        layout.buttons.add(makeBtn("btn_inv", "INV", "KEY_E", "BUTTON_X", TYPE_BUTTON, 0.46f, 0.83f, 0.09f, 0.12f, 0.76f, 12f, false));

        // Combat / interaction / hotbar scroll
        layout.buttons.add(makeBtn("btn_atk", "ATK", "MOUSE_LEFT", "BUTTON_R1", TYPE_FIRE, 0.73f, 0.52f, 0.10f, 0.14f, 0.82f, 22f, false));
        layout.buttons.add(makeBtn("btn_use", "USE", "MOUSE_RIGHT", "BUTTON_L1", TYPE_AIM, 0.86f, 0.52f, 0.10f, 0.14f, 0.82f, 22f, false));
        layout.buttons.add(makeBtn("btn_scrl_up", "S+", "MOUSE_SCROLL_UP", "", TYPE_BUTTON, 0.88f, 0.30f, 0.08f, 0.11f, 0.72f, 12f, false));
        layout.buttons.add(makeBtn("btn_scrl_dn", "S-", "MOUSE_SCROLL_DOWN", "", TYPE_BUTTON, 0.78f, 0.30f, 0.08f, 0.11f, 0.72f, 12f, false));

        // Utility keys
        layout.buttons.add(makeBtn("btn_drop", "Q", "KEY_Q", "BUTTON_B", TYPE_BUTTON, 0.35f, 0.83f, 0.08f, 0.12f, 0.72f, 12f, false));
        layout.buttons.add(makeBtn("btn_chat", "CHAT", "KEY_T", "BUTTON_Y", TYPE_BUTTON, 0.57f, 0.83f, 0.09f, 0.12f, 0.72f, 12f, false));
        layout.buttons.add(makeBtn("btn_esc", "ESC", "KEY_ESCAPE", "BUTTON_START", TYPE_BUTTON, 0.03f, 0.04f, 0.08f, 0.11f, 0.76f, 12f, false));
        return layout;
    }

    public static ControlLayout createPresetLayout(String presetId) {
        if ("pvp".equals(presetId)) {
            ControlLayout layout = new ControlLayout();
            layout.name = "NEXORA PvP Compact";
            layout.joystickEnabled = true;
            layout.joystickX = 0.03f;
            layout.joystickY = 0.46f;
            layout.joystickSize = 0.24f;
            layout.joystickOpacity = 0.80f;
            layout.mouseSensitivity = 1.4f;
            layout.scrollSensitivity = 1.2f;
            layout.buttonSpacing = 0.015f;

            layout.buttons.add(makeBtn("btn_jump", "JMP", "KEY_SPACE", "BUTTON_A", TYPE_JUMP, 0.85f, 0.68f, 0.12f, 0.18f, 0.85f, 24f, false));
            layout.buttons.add(makeBtn("btn_atk", "ATK", "MOUSE_LEFT", "BUTTON_R1", TYPE_FIRE, 0.70f, 0.46f, 0.13f, 0.19f, 0.88f, 28f, false));
            layout.buttons.add(makeBtn("btn_use", "USE", "MOUSE_RIGHT", "BUTTON_L1", TYPE_AIM, 0.85f, 0.44f, 0.12f, 0.17f, 0.84f, 24f, false));
            layout.buttons.add(makeBtn("btn_sneak", "SNK", "KEY_LEFT_SHIFT", "BUTTON_THUMBR", TYPE_CROUCH, 0.72f, 0.70f, 0.10f, 0.15f, 0.80f, 16f, true));
            layout.buttons.add(makeBtn("btn_sprint", "SPR", "KEY_LEFT_CONTROL", "BUTTON_THUMBL", TYPE_SPRINT, 0.04f, 0.28f, 0.10f, 0.13f, 0.82f, 16f, true));
            layout.buttons.add(makeBtn("btn_reload", "F", "KEY_F", "", TYPE_RELOAD, 0.85f, 0.24f, 0.09f, 0.13f, 0.78f, 14f, false));
            layout.buttons.add(makeBtn("btn_inv", "INV", "KEY_E", "BUTTON_X", TYPE_BUTTON, 0.46f, 0.84f, 0.09f, 0.11f, 0.74f, 12f, false));
            layout.buttons.add(makeBtn("btn_drop", "Q", "KEY_Q", "BUTTON_B", TYPE_BUTTON, 0.35f, 0.84f, 0.08f, 0.11f, 0.72f, 12f, false));
            layout.buttons.add(makeBtn("btn_slot1", "1", "KEY_1", "", TYPE_CUSTOM, 0.26f, 0.04f, 0.06f, 0.10f, 0.68f, 10f, false));
            layout.buttons.add(makeBtn("btn_slot2", "2", "KEY_2", "", TYPE_CUSTOM, 0.33f, 0.04f, 0.06f, 0.10f, 0.68f, 10f, false));
            layout.buttons.add(makeBtn("btn_slot3", "3", "KEY_3", "", TYPE_CUSTOM, 0.40f, 0.04f, 0.06f, 0.10f, 0.68f, 10f, false));
            layout.buttons.add(makeBtn("btn_esc", "ESC", "KEY_ESCAPE", "BUTTON_START", TYPE_BUTTON, 0.03f, 0.04f, 0.08f, 0.10f, 0.74f, 12f, false));
            return layout;
        }
        if ("builder".equals(presetId)) {
            ControlLayout layout = new ControlLayout();
            layout.name = "NEXORA Builder / Creative";
            layout.joystickEnabled = true;
            layout.joystickX = 0.04f;
            layout.joystickY = 0.52f;
            layout.joystickSize = 0.20f;
            layout.joystickOpacity = 0.76f;
            layout.mouseSensitivity = 0.9f;
            layout.scrollSensitivity = 1.0f;
            layout.buttonSpacing = 0.02f;

            layout.buttons.add(makeBtn("btn_jump", "FLY", "KEY_SPACE", "BUTTON_A", TYPE_JUMP, 0.86f, 0.66f, 0.11f, 0.15f, 0.78f, 16f, false));
            layout.buttons.add(makeBtn("btn_sneak", "DOWN", "KEY_LEFT_SHIFT", "BUTTON_THUMBR", TYPE_CROUCH, 0.86f, 0.83f, 0.11f, 0.12f, 0.76f, 14f, true));
            layout.buttons.add(makeBtn("btn_use", "PLACE", "MOUSE_RIGHT", "BUTTON_L1", TYPE_AIM, 0.73f, 0.56f, 0.11f, 0.15f, 0.80f, 18f, false));
            layout.buttons.add(makeBtn("btn_atk", "BREAK", "MOUSE_LEFT", "BUTTON_R1", TYPE_FIRE, 0.73f, 0.74f, 0.11f, 0.14f, 0.80f, 18f, false));
            layout.buttons.add(makeBtn("btn_pick", "PICK", "MOUSE_MIDDLE", "", TYPE_CUSTOM, 0.73f, 0.39f, 0.09f, 0.12f, 0.74f, 12f, false));
            layout.buttons.add(makeBtn("btn_inv", "INV", "KEY_E", "BUTTON_X", TYPE_BUTTON, 0.45f, 0.84f, 0.10f, 0.12f, 0.76f, 12f, false));
            layout.buttons.add(makeBtn("btn_chat", "CMD", "KEY_T", "BUTTON_Y", TYPE_BUTTON, 0.57f, 0.84f, 0.09f, 0.12f, 0.72f, 12f, false));
            layout.buttons.add(makeBtn("btn_f5", "CAM", "KEY_F5", "", TYPE_CAMERA, 0.86f, 0.04f, 0.09f, 0.11f, 0.70f, 12f, false));
            layout.buttons.add(makeBtn("btn_scrl_up", "S+", "MOUSE_SCROLL_UP", "", TYPE_BUTTON, 0.88f, 0.39f, 0.08f, 0.11f, 0.72f, 12f, false));
            layout.buttons.add(makeBtn("btn_scrl_dn", "S-", "MOUSE_SCROLL_DOWN", "", TYPE_BUTTON, 0.88f, 0.24f, 0.08f, 0.11f, 0.72f, 12f, false));
            layout.buttons.add(makeBtn("btn_esc", "ESC", "KEY_ESCAPE", "BUTTON_START", TYPE_BUTTON, 0.03f, 0.04f, 0.08f, 0.11f, 0.74f, 12f, false));
            return layout;
        }
        if ("tablet".equals(presetId)) {
            ControlLayout layout = new ControlLayout();
            layout.name = "NEXORA Tablet Wide";
            layout.joystickEnabled = true;
            layout.joystickX = 0.05f;
            layout.joystickY = 0.56f;
            layout.joystickSize = 0.18f;
            layout.joystickOpacity = 0.82f;
            layout.mouseSensitivity = 1.1f;
            layout.scrollSensitivity = 1.0f;
            layout.buttonSpacing = 0.025f;

            layout.buttons.add(makeBtn("btn_jump", "JUMP", "KEY_SPACE", "BUTTON_A", TYPE_JUMP, 0.88f, 0.74f, 0.09f, 0.14f, 0.80f, 18f, false));
            layout.buttons.add(makeBtn("btn_sneak", "SNK", "KEY_LEFT_SHIFT", "BUTTON_THUMBR", TYPE_CROUCH, 0.77f, 0.76f, 0.08f, 0.12f, 0.76f, 14f, true));
            layout.buttons.add(makeBtn("btn_sprint", "SPR", "KEY_LEFT_CONTROL", "BUTTON_THUMBL", TYPE_SPRINT, 0.06f, 0.40f, 0.07f, 0.11f, 0.76f, 14f, true));
            layout.buttons.add(makeBtn("btn_atk", "ATK", "MOUSE_LEFT", "BUTTON_R1", TYPE_FIRE, 0.78f, 0.56f, 0.08f, 0.13f, 0.82f, 20f, false));
            layout.buttons.add(makeBtn("btn_use", "USE", "MOUSE_RIGHT", "BUTTON_L1", TYPE_AIM, 0.88f, 0.56f, 0.08f, 0.13f, 0.82f, 20f, false));
            layout.buttons.add(makeBtn("btn_inv", "INV", "KEY_E", "BUTTON_X", TYPE_BUTTON, 0.46f, 0.86f, 0.08f, 0.10f, 0.74f, 12f, false));
            layout.buttons.add(makeBtn("btn_drop", "Q", "KEY_Q", "BUTTON_B", TYPE_BUTTON, 0.36f, 0.86f, 0.07f, 0.10f, 0.70f, 12f, false));
            layout.buttons.add(makeBtn("btn_chat", "CHAT", "KEY_T", "BUTTON_Y", TYPE_BUTTON, 0.56f, 0.86f, 0.08f, 0.10f, 0.70f, 12f, false));
            layout.buttons.add(makeBtn("btn_f3", "F3", "KEY_F3", "", TYPE_CUSTOM, 0.13f, 0.04f, 0.06f, 0.09f, 0.68f, 10f, false));
            layout.buttons.add(makeBtn("btn_f5", "F5", "KEY_F5", "", TYPE_CAMERA, 0.20f, 0.04f, 0.06f, 0.09f, 0.68f, 10f, false));
            layout.buttons.add(makeBtn("btn_esc", "ESC", "KEY_ESCAPE", "BUTTON_START", TYPE_BUTTON, 0.04f, 0.04f, 0.07f, 0.09f, 0.74f, 12f, false));
            return layout;
        }
        return createDefaultLayout();
    }

    public static ControlButton makeBtn(
            String id,
            String label,
            String binding,
            String controllerBinding,
            String type,
            float x,
            float y,
            float width,
            float height,
            float opacity,
            float borderRadius,
            boolean toggleable
    ) {
        ControlButton b = new ControlButton(id, label, binding, x, y, width, height, opacity, toggleable);
        b.controllerBinding = controllerBinding != null ? controllerBinding : "";
        b.type = type != null ? type : TYPE_BUTTON;
        b.borderRadius = borderRadius;
        b.rotation = 0f;
        b.visible = true;
        return b;
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }

    public static class ControlLayout {
        public int schemaVersion = 2;
        public String name = "NEXORA Touch Layout";
        public boolean joystickEnabled = true;
        public float joystickX = 0.04f;
        public float joystickY = 0.50f;
        public float joystickSize = 0.22f;
        public float joystickOpacity = 0.85f;
        public float mouseSensitivity = 1.0f;
        public float scrollSensitivity = 1.0f;
        public boolean invertY = false;
        public float buttonSpacing = 0.02f;
        public List<ControlButton> buttons = new ArrayList<>();

        public ControlLayout copy() {
            ControlLayout clone = new ControlLayout();
            clone.schemaVersion = this.schemaVersion;
            clone.name = this.name;
            clone.joystickEnabled = this.joystickEnabled;
            clone.joystickX = this.joystickX;
            clone.joystickY = this.joystickY;
            clone.joystickSize = this.joystickSize;
            clone.joystickOpacity = this.joystickOpacity;
            clone.mouseSensitivity = this.mouseSensitivity;
            clone.scrollSensitivity = this.scrollSensitivity;
            clone.invertY = this.invertY;
            clone.buttonSpacing = this.buttonSpacing;
            clone.buttons = new ArrayList<>();
            if (this.buttons != null) {
                for (ControlButton btn : this.buttons) {
                    if (btn != null) {
                        clone.buttons.add(btn.copy());
                    }
                }
            }
            return clone;
        }
    }

    public static class ControlButton {
        public String id;
        public String label;
        public String binding;
        public float x;
        public float y;
        public float width;
        public float height;
        public float opacity;
        public boolean toggleable;

        // Extended schema-v2 editor properties (backward-compatible optional fields)
        public String type = TYPE_BUTTON;
        public String controllerBinding = "";
        public float rotation = 0f;
        public float borderRadius = 12f;
        public boolean visible = true;

        public ControlButton() {}

        public ControlButton(
                String id,
                String label,
                String binding,
                float x,
                float y,
                float width,
                float height,
                float opacity,
                boolean toggleable
        ) {
            this.id = id;
            this.label = label;
            this.binding = binding;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.opacity = opacity;
            this.toggleable = toggleable;
            this.type = inferTypeFromButton(this);
            this.visible = true;
        }

        public ControlButton copy() {
            ControlButton c = new ControlButton(
                    this.id,
                    this.label,
                    this.binding,
                    this.x,
                    this.y,
                    this.width,
                    this.height,
                    this.opacity,
                    this.toggleable
            );
            c.type = this.type != null ? this.type : TYPE_BUTTON;
            c.controllerBinding = this.controllerBinding != null ? this.controllerBinding : "";
            c.rotation = this.rotation;
            c.borderRadius = this.borderRadius;
            c.visible = this.visible;
            return c;
        }
    }
}
