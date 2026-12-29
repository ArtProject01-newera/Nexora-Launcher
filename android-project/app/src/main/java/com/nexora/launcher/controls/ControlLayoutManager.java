package com.nexora.launcher.controls;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.nexora.launcher.files.MinecraftFileManager;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads and persists editable touchscreen control layouts (nexora_controls.json).
 * Schema v2 includes virtual joystick, mouse/scroll sensitivity, invert Y, toggleable buttons
 * (e.g., sneak/sprint), and matches the NEXORA web Control Layout Editor export 1:1.
 */
public class ControlLayoutManager {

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
                    return loaded;
                }
            } catch (IOException ignored) {
                // Fall back to default layout
            }
        }
        return createDefaultLayout();
    }

    public void save(ControlLayout layout) throws IOException {
        File parent = layoutFile.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        try (FileWriter writer = new FileWriter(layoutFile)) {
            gson.toJson(layout, writer);
        }
    }

    public File getLayoutFile() {
        return layoutFile;
    }

    public static ControlLayout createDefaultLayout() {
        ControlLayout layout = new ControlLayout();
        layout.schemaVersion = 2;
        layout.name = "NEXORA Default Touch Layout";
        layout.joystickEnabled = true;
        layout.joystickX = 0.04f;
        layout.joystickY = 0.50f;
        layout.joystickSize = 0.22f;
        layout.mouseSensitivity = 1.0f;
        layout.scrollSensitivity = 1.0f;
        layout.invertY = false;

        // Movement & action controls
        layout.buttons.add(new ControlButton("btn_jump", "JUMP", "KEY_SPACE", 0.84f, 0.72f, 0.12f, 0.16f, 0.78f, false));
        layout.buttons.add(new ControlButton("btn_sneak", "SNK", "KEY_LEFT_SHIFT", 0.71f, 0.74f, 0.10f, 0.14f, 0.74f, true));
        layout.buttons.add(new ControlButton("btn_sprint", "SPR", "KEY_LEFT_CONTROL", 0.05f, 0.34f, 0.09f, 0.12f, 0.74f, true));
        layout.buttons.add(new ControlButton("btn_inv", "INV", "KEY_E", 0.46f, 0.83f, 0.09f, 0.12f, 0.75f, false));

        // Combat / interaction / hotbar scroll
        layout.buttons.add(new ControlButton("btn_atk", "ATK", "MOUSE_LEFT", 0.73f, 0.52f, 0.10f, 0.14f, 0.76f, false));
        layout.buttons.add(new ControlButton("btn_use", "USE", "MOUSE_RIGHT", 0.86f, 0.52f, 0.10f, 0.14f, 0.76f, false));
        layout.buttons.add(new ControlButton("btn_scrl_up", "S+", "MOUSE_SCROLL_UP", 0.88f, 0.30f, 0.08f, 0.11f, 0.68f, false));
        layout.buttons.add(new ControlButton("btn_scrl_dn", "S-", "MOUSE_SCROLL_DOWN", 0.78f, 0.30f, 0.08f, 0.11f, 0.68f, false));

        // Utility keys
        layout.buttons.add(new ControlButton("btn_drop", "Q", "KEY_Q", 0.35f, 0.83f, 0.08f, 0.12f, 0.68f, false));
        layout.buttons.add(new ControlButton("btn_chat", "CHAT", "KEY_T", 0.57f, 0.83f, 0.09f, 0.12f, 0.68f, false));
        layout.buttons.add(new ControlButton("btn_esc", "ESC", "KEY_ESCAPE", 0.03f, 0.04f, 0.08f, 0.11f, 0.72f, false));
        return layout;
    }

    public static class ControlLayout {
        public int schemaVersion = 2;
        public String name = "NEXORA Touch Layout";
        public boolean joystickEnabled = true;
        public float joystickX = 0.04f;
        public float joystickY = 0.50f;
        public float joystickSize = 0.22f;
        public float mouseSensitivity = 1.0f;
        public float scrollSensitivity = 1.0f;
        public boolean invertY = false;
        public List<ControlButton> buttons = new ArrayList<>();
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
        }
    }
}
