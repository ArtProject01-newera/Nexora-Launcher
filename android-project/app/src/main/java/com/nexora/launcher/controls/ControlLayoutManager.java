package com.nexora.launcher.controls;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSyntaxException;
import com.nexora.launcher.files.MinecraftFileManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Loads and persists PojavLauncher-style PC keyboard & mouse touchscreen control layouts
 * (nexora_controls.json schema v2).
 *
 * Defaults strictly to PC keyboard & mouse controls (WASD, Space, Shift, Ctrl, E, Q, Esc, F5, F,
 * 1-9 hotbar, LMB, RMB, Scroll, and Mouse Movement trackpad) with joystickEnabled = false.
 * Fully backward-compatible with older nexora_controls.json exports.
 */
public class ControlLayoutManager {

    // PojavLauncher PC control types
    public static final String TYPE_KEY = "key";
    public static final String TYPE_MOUSE_BUTTON = "mouse_button";
    public static final String TYPE_MOUSE_MOVE = "mouse_move";
    public static final String TYPE_SCROLL_UP = "scroll_up";
    public static final String TYPE_SCROLL_DOWN = "scroll_down";

    // Legacy control types preserved for full backward compatibility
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

    // Preset identifiers
    public static final String PRESET_BEDROCK = "bedrock";
    public static final String PRESET_DEFAULT_PC = "default_pc";
    public static final String PRESET_SURVIVAL = "survival";
    public static final String PRESET_CREATIVE = "creative";
    public static final String PRESET_PVP = "pvp";
    public static final String PRESET_MINIMAL = "minimal";
    public static final String PRESET_CUSTOM = "custom";

    public static final String[] PRESET_IDS = new String[]{
            PRESET_BEDROCK,
            PRESET_DEFAULT_PC,
            PRESET_SURVIVAL,
            PRESET_CREATIVE,
            PRESET_PVP,
            PRESET_MINIMAL,
            PRESET_CUSTOM
    };

    public static final String[] PRESET_LABELS = new String[]{
            "Minecraft Bedrock",
            "Default PC",
            "Survival",
            "Creative",
            "PvP",
            "Minimal",
            "Custom"
    };

    private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final Set<String> KNOWN_LAYOUT_FIELDS = new HashSet<>(Arrays.asList(
            "schemaVersion", "name", "presetId", "joystickEnabled",
            "joystickX", "joystickY", "joystickSize", "joystickOpacity",
            "joystickDeadzone", "joystickSensitivity", "joystickFloating",
            "joystickDiagonal", "joystickAutoSprint", "joystickSprintThreshold",
            "overlayOpacity", "controlsVisible", "mouseCaptureDefault",
            "mouseSensitivity", "scrollSensitivity", "invertY",
            "buttonSpacing", "buttons"
    ));

    private static final Set<String> LAYOUT_BOOLEAN_FIELDS = new HashSet<>(Arrays.asList(
            "joystickEnabled", "joystickFloating", "joystickDiagonal", "joystickAutoSprint",
            "controlsVisible", "mouseCaptureDefault", "invertY"
    ));

    private static final Set<String> LAYOUT_NUMBER_FIELDS = new HashSet<>(Arrays.asList(
            "schemaVersion", "joystickX", "joystickY", "joystickSize", "joystickOpacity",
            "joystickDeadzone", "joystickSensitivity", "joystickSprintThreshold",
            "overlayOpacity", "mouseSensitivity", "scrollSensitivity", "buttonSpacing"
    ));

    private static final Set<String> LAYOUT_STRING_FIELDS = new HashSet<>(Arrays.asList(
            "name", "presetId"
    ));

    private static final Set<String> KNOWN_BUTTON_FIELDS = new HashSet<>(Arrays.asList(
            "id", "label", "binding", "x", "y", "width", "height", "scale", "opacity",
            "bgColor", "icon", "toggleable", "longPressEnabled", "longPressBinding",
            "type", "controllerBinding", "rotation", "borderRadius", "visible"
    ));

    private static final Set<String> BUTTON_BOOLEAN_FIELDS = new HashSet<>(Arrays.asList(
            "toggleable", "longPressEnabled", "visible"
    ));

    private static final Set<String> BUTTON_NUMBER_FIELDS = new HashSet<>(Arrays.asList(
            "x", "y", "width", "height", "scale", "opacity", "rotation", "borderRadius"
    ));

    private static final Set<String> BUTTON_STRING_FIELDS = new HashSet<>(Arrays.asList(
            "id", "label", "binding", "bgColor", "icon", "longPressBinding", "type", "controllerBinding"
    ));

    private final File layoutFile;

    public ControlLayoutManager(MinecraftFileManager fileManager) {
        this.layoutFile = new File(fileManager.getControlsDir(), "nexora_controls.json");
    }

    public ControlLayout loadOrDefault() {
        if (layoutFile.exists()) {
            try {
                String raw = readUtf8File(layoutFile);
                return parseJson(raw);
            } catch (IOException | IllegalArgumentException ignored) {
                // Fall back to Default PC layout
            }
        }
        return createDefaultLayout();
    }

    public void save(ControlLayout layout) throws IOException {
        if (layout == null) {
            throw new IOException("Control layout is null");
        }
        String json = serializeJson(layout);
        File parent = layoutFile.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        File tempFile = new File(parent, layoutFile.getName() + ".tmp");
        writeUtf8File(tempFile, json);
        if (tempFile.renameTo(layoutFile)) {
            return;
        }
        try {
            writeUtf8File(layoutFile, json);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tempFile.delete();
        }
    }

    public String toJson(ControlLayout layout) {
        return serializeJson(layout);
    }

    public ControlLayout fromJson(String json) throws IllegalArgumentException {
        return parseJson(json);
    }

    /**
     * Serializes a layout to pretty-printed JSON while preserving any unknown/extended fields
     * captured from legacy or newer configuration files.
     */
    public static String serializeJson(ControlLayout layout) {
        ControlLayout target = layout != null ? layout.copy() : createDefaultLayout();
        normalizeLayout(target);
        JsonObject root = PRETTY_GSON.toJsonTree(target).getAsJsonObject();
        mergeExtras(root, target.extraFields, KNOWN_LAYOUT_FIELDS);
        if (root.has("buttons") && root.get("buttons").isJsonArray() && target.buttons != null) {
            JsonArray buttonsArray = root.getAsJsonArray("buttons");
            int count = Math.min(buttonsArray.size(), target.buttons.size());
            for (int i = 0; i < count; i++) {
                JsonElement el = buttonsArray.get(i);
                ControlButton btn = target.buttons.get(i);
                if (el != null && el.isJsonObject() && btn != null) {
                    mergeExtras(el.getAsJsonObject(), btn.extraFields, KNOWN_BUTTON_FIELDS);
                }
            }
        }
        return PRETTY_GSON.toJson(root);
    }

    /**
     * Parses a controls JSON document with full backward compatibility:
     * - Missing fields receive safe defaults (including inferring button type when omitted).
     * - Null/invalid scalar values are skipped cleanly instead of throwing parse errors.
     * - Null or non-object button entries are removed before validating non-empty buttons.
     * - Unknown/extra fields at both layout and button levels are retained for round-trip save.
     */
    public static ControlLayout parseJson(String json) throws IllegalArgumentException {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("JSON konfigurasi kosong.");
        }
        try {
            JsonElement parsedElement = JsonParser.parseString(json);
            if (parsedElement == null || !parsedElement.isJsonObject()) {
                throw new IllegalArgumentException("Format JSON harus berupa objek konfigurasi.");
            }
            JsonObject rawRoot = parsedElement.getAsJsonObject();
            JsonElement rawButtonsEl = rawRoot.get("buttons");
            if (rawButtonsEl == null || !rawButtonsEl.isJsonArray()) {
                throw new IllegalArgumentException("Format JSON tidak memiliki daftar tombol (buttons).");
            }

            JsonObject layoutExtras = new JsonObject();
            JsonObject cleanRoot = sanitizeObject(
                    rawRoot,
                    KNOWN_LAYOUT_FIELDS,
                    LAYOUT_BOOLEAN_FIELDS,
                    LAYOUT_NUMBER_FIELDS,
                    LAYOUT_STRING_FIELDS,
                    layoutExtras
            );

            JsonArray rawButtons = rawButtonsEl.getAsJsonArray();
            JsonArray cleanButtons = new JsonArray();
            List<JsonObject> buttonExtrasList = new ArrayList<>();
            for (JsonElement btnEl : rawButtons) {
                if (btnEl == null || !btnEl.isJsonObject()) {
                    continue;
                }
                JsonObject btnExtras = new JsonObject();
                JsonObject cleanBtn = sanitizeObject(
                        btnEl.getAsJsonObject(),
                        KNOWN_BUTTON_FIELDS,
                        BUTTON_BOOLEAN_FIELDS,
                        BUTTON_NUMBER_FIELDS,
                        BUTTON_STRING_FIELDS,
                        btnExtras
                );
                cleanButtons.add(cleanBtn);
                buttonExtrasList.add(btnExtras.size() > 0 ? btnExtras : null);
            }

            if (cleanButtons.size() == 0) {
                throw new IllegalArgumentException("Format JSON tidak memiliki daftar tombol (buttons).");
            }
            cleanRoot.add("buttons", cleanButtons);

            ControlLayout parsed = PRETTY_GSON.fromJson(cleanRoot, ControlLayout.class);
            if (parsed == null || parsed.buttons == null || parsed.buttons.isEmpty()) {
                throw new IllegalArgumentException("Format JSON tidak memiliki daftar tombol (buttons).");
            }
            parsed.extraFields = layoutExtras.size() > 0 ? layoutExtras : null;
            int count = Math.min(parsed.buttons.size(), buttonExtrasList.size());
            for (int i = 0; i < count; i++) {
                ControlButton btn = parsed.buttons.get(i);
                if (btn != null) {
                    btn.extraFields = buttonExtrasList.get(i);
                }
            }
            normalizeLayout(parsed);
            if (parsed.buttons.isEmpty()) {
                throw new IllegalArgumentException("Format JSON tidak memiliki daftar tombol (buttons).");
            }
            return parsed;
        } catch (JsonSyntaxException e) {
            throw new IllegalArgumentException("Format JSON tidak valid: " + e.getMessage(), e);
        } catch (IllegalStateException | ClassCastException e) {
            throw new IllegalArgumentException("Struktur JSON tidak valid: " + e.getMessage(), e);
        }
    }

    private static JsonObject sanitizeObject(
            JsonObject raw,
            Set<String> knownFields,
            Set<String> booleanFields,
            Set<String> numberFields,
            Set<String> stringFields,
            JsonObject extrasOut
    ) {
        JsonObject clean = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : raw.entrySet()) {
            String key = entry.getKey();
            JsonElement val = entry.getValue();
            if (!knownFields.contains(key)) {
                extrasOut.add(key, val != null ? val.deepCopy() : null);
                continue;
            }
            if (val == null || val.isJsonNull()) {
                continue;
            }
            if (booleanFields.contains(key)) {
                if (val.isJsonPrimitive() && val.getAsJsonPrimitive().isBoolean()) {
                    clean.add(key, val.deepCopy());
                }
            } else if (numberFields.contains(key)) {
                if (val.isJsonPrimitive() && val.getAsJsonPrimitive().isNumber()) {
                    double num = val.getAsDouble();
                    if (!Double.isNaN(num) && !Double.isInfinite(num)) {
                        clean.add(key, val.deepCopy());
                    }
                }
            } else if (stringFields.contains(key)) {
                if (val.isJsonPrimitive()) {
                    JsonPrimitive p = val.getAsJsonPrimitive();
                    if (p.isString() || p.isNumber() || p.isBoolean()) {
                        clean.addProperty(key, p.getAsString());
                    }
                }
            }
        }
        return clean;
    }

    private static void mergeExtras(JsonObject target, JsonObject extras, Set<String> knownFields) {
        if (target == null || extras == null) return;
        for (Map.Entry<String, JsonElement> entry : extras.entrySet()) {
            String key = entry.getKey();
            if (!knownFields.contains(key) && !target.has(key)) {
                JsonElement val = entry.getValue();
                target.add(key, val != null ? val.deepCopy() : null);
            }
        }
    }

    private static String readUtf8File(File file) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            char[] buf = new char[2048];
            int len;
            while ((len = reader.read(buf)) != -1) {
                sb.append(buf, 0, len);
            }
        }
        return sb.toString();
    }

    private static void writeUtf8File(File file, String content) throws IOException {
        try (OutputStreamWriter writer = new OutputStreamWriter(
                new FileOutputStream(file), StandardCharsets.UTF_8)) {
            writer.write(content);
            writer.flush();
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
            layout.name = "NEXORA Default PC";
        }
        if (layout.presetId == null || layout.presetId.trim().isEmpty()) {
            layout.presetId = PRESET_CUSTOM;
        }
        layout.overlayOpacity = layout.overlayOpacity <= 0f ? 1.0f : clamp(layout.overlayOpacity, 0.15f, 1.0f);
        layout.joystickSize = clamp(layout.joystickSize <= 0f ? 0.22f : layout.joystickSize, 0.12f, 0.42f);
        layout.joystickX = clamp(layout.joystickX, 0f, 0.90f);
        layout.joystickY = clamp(layout.joystickY, 0f, 0.90f);
        layout.joystickOpacity = layout.joystickOpacity <= 0f ? 0.85f : clamp(layout.joystickOpacity, 0.15f, 1.0f);
        layout.joystickDeadzone = clamp(layout.joystickDeadzone <= 0f ? 0.18f : layout.joystickDeadzone, 0.0f, 0.50f);
        layout.joystickSensitivity = clamp(layout.joystickSensitivity <= 0f ? 1.0f : layout.joystickSensitivity, 0.4f, 2.5f);
        layout.joystickSprintThreshold = clamp(layout.joystickSprintThreshold <= 0f ? 0.92f : layout.joystickSprintThreshold, 0.5f, 1.0f);
        layout.mouseSensitivity = clamp(layout.mouseSensitivity <= 0f ? 1.0f : layout.mouseSensitivity, 0.2f, 3.0f);
        layout.scrollSensitivity = clamp(layout.scrollSensitivity <= 0f ? 1.0f : layout.scrollSensitivity, 0.2f, 3.0f);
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
                btn.label = "KEY";
            }
            if (btn.type == null || btn.type.trim().isEmpty()) {
                btn.type = inferTypeFromButton(btn);
            }
            if (btn.binding == null || btn.binding.trim().isEmpty()) {
                btn.binding = TYPE_MOUSE_MOVE.equals(btn.type) ? "MOUSE_MOVE" : "KEY_SPACE";
            }
            if (btn.controllerBinding == null) {
                btn.controllerBinding = "";
            }
            if (btn.bgColor == null || btn.bgColor.trim().isEmpty()) {
                btn.bgColor = "#12162B";
            }
            if (btn.icon == null || btn.icon.trim().isEmpty()) {
                btn.icon = "none";
            }
            if (btn.longPressBinding == null) {
                btn.longPressBinding = "";
            }
            float maxW = TYPE_MOUSE_MOVE.equals(btn.type) ? 0.65f : 0.45f;
            float maxH = TYPE_MOUSE_MOVE.equals(btn.type) ? 0.65f : 0.45f;
            btn.width = clamp(btn.width, 0.04f, maxW);
            btn.height = clamp(btn.height, 0.05f, maxH);
            btn.scale = clamp(btn.scale <= 0f ? 1.0f : btn.scale, 0.5f, 2.0f);
            btn.x = clamp(btn.x, 0f, Math.max(0f, 1f - btn.width));
            btn.y = clamp(btn.y, 0f, Math.max(0f, 1f - btn.height));
            btn.opacity = clamp(btn.opacity <= 0f ? 0.78f : btn.opacity, 0.10f, 1.0f);
            btn.borderRadius = clamp(btn.borderRadius < 0f ? 12f : btn.borderRadius, 0f, 99f);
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
        if ("MOUSE_MOVE".equals(binding) || id.contains("mousepad") || id.contains("mouse_move")) return TYPE_MOUSE_MOVE;
        if ("MOUSE_SCROLL_UP".equals(binding)) return TYPE_SCROLL_UP;
        if ("MOUSE_SCROLL_DOWN".equals(binding)) return TYPE_SCROLL_DOWN;
        if (id.contains("jump") || "KEY_SPACE".equals(binding)) return TYPE_JUMP;
        if (id.contains("sneak") || id.contains("crouch") || "KEY_LEFT_SHIFT".equals(binding)) return TYPE_CROUCH;
        if (id.contains("sprint") || "KEY_LEFT_CONTROL".equals(binding)) return TYPE_SPRINT;
        if (id.contains("atk") || id.contains("fire") || "MOUSE_LEFT".equals(binding)) return TYPE_FIRE;
        if (id.contains("use") || id.contains("aim") || "MOUSE_RIGHT".equals(binding)) return TYPE_AIM;
        if ("MOUSE_MIDDLE".equals(binding) || id.contains("mouse")) return TYPE_MOUSE_BUTTON;
        if (id.contains("dpad")) return TYPE_DPAD;
        if (id.contains("cam")) return TYPE_CAMERA;
        if (id.contains("reload") || "KEY_R".equals(binding)) return TYPE_RELOAD;
        return TYPE_BUTTON;
    }

    public static ControlLayout createDefaultLayout() {
        return createDefaultPcLayout();
    }

    public static String canonicalPresetId(String presetId) {
        if (presetId == null) return PRESET_DEFAULT_PC;
        String key = presetId.trim().toLowerCase(Locale.US);
        switch (key) {
            case "bedrock":
            case "mcpe":
                return PRESET_BEDROCK;
            case "default":
            case "default_pc":
                return PRESET_DEFAULT_PC;
            case "survival":
                return PRESET_SURVIVAL;
            case "builder":
            case "creative":
                return PRESET_CREATIVE;
            case "pvp":
                return PRESET_PVP;
            case "tablet":
            case "minimal":
                return PRESET_MINIMAL;
            case "custom":
                return PRESET_CUSTOM;
            default:
                return PRESET_DEFAULT_PC;
        }
    }

    public static ControlLayout createPresetLayout(String presetId) {
        String id = canonicalPresetId(presetId);
        switch (id) {
            case PRESET_BEDROCK:
                return createBedrockLayout();
            case PRESET_SURVIVAL:
                return createSurvivalLayout();
            case PRESET_CREATIVE:
                return createCreativeLayout();
            case PRESET_PVP:
                return createPvpLayout();
            case PRESET_MINIMAL:
                return createMinimalLayout();
            case PRESET_CUSTOM: {
                ControlLayout custom = createDefaultPcLayout();
                custom.presetId = PRESET_CUSTOM;
                custom.name = "NEXORA Custom PC Layout";
                return custom;
            }
            case PRESET_DEFAULT_PC:
            default:
                return createDefaultPcLayout();
        }
    }

    /**
     * Minecraft Bedrock Style + full Java Edition function buttons (F1, F2, F3, F5, F11, Tab, 1-9).
     * Enables 360-degree analog joystick alongside right-hand Jump/Sneak/Sprint/Attack/Use/Place/Interact.
     */
    private static ControlLayout createBedrockLayout() {
        ControlLayout layout = newPcBaseLayout(PRESET_BEDROCK, "NEXORA Bedrock Style", 1.0f, 1.0f, 0.008f);
        layout.schemaVersion = 3;
        layout.joystickEnabled = true;
        layout.joystickX = 0.035f;
        layout.joystickY = 0.48f;
        layout.joystickSize = 0.23f;
        layout.joystickOpacity = 0.62f;
        layout.joystickDeadzone = 0.18f;
        layout.joystickSensitivity = 1.0f;
        layout.joystickFloating = false;
        layout.joystickDiagonal = true;
        layout.joystickAutoSprint = true;
        layout.joystickSprintThreshold = 0.92f;

        // Top Java function bar
        layout.buttons.add(makeBtn("btn_esc", "ESC", "KEY_ESCAPE", "BUTTON_START", TYPE_KEY, 0.02f, 0.035f, 0.052f, 0.075f, 0.56f, 10f, false));
        layout.buttons.add(makeBtn("btn_f1", "F1", "KEY_F1", "", TYPE_KEY, 0.078f, 0.035f, 0.044f, 0.075f, 0.56f, 10f, false));
        layout.buttons.add(makeBtn("btn_f2", "F2", "KEY_F2", "", TYPE_KEY, 0.128f, 0.035f, 0.044f, 0.075f, 0.56f, 10f, false));
        layout.buttons.add(makeBtn("btn_f3", "F3", "KEY_F3", "", TYPE_KEY, 0.178f, 0.035f, 0.044f, 0.075f, 0.56f, 10f, false));
        layout.buttons.add(makeBtn("btn_f5", "F5", "KEY_F5", "", TYPE_CAMERA, 0.228f, 0.035f, 0.044f, 0.075f, 0.56f, 10f, false));
        layout.buttons.add(makeBtn("btn_f11", "F11", "KEY_F11", "", TYPE_KEY, 0.278f, 0.035f, 0.046f, 0.075f, 0.56f, 10f, false));
        layout.buttons.add(makeBtn("btn_tab", "TAB", "KEY_TAB", "BUTTON_SELECT", TYPE_KEY, 0.330f, 0.035f, 0.050f, 0.075f, 0.56f, 10f, false));
        layout.buttons.add(makeBtn("btn_chat", "T", "KEY_T", "BUTTON_Y", TYPE_KEY, 0.875f, 0.035f, 0.048f, 0.075f, 0.56f, 10f, false));
        layout.buttons.add(makeBtn("btn_drop", "Q", "KEY_Q", "BUTTON_B", TYPE_KEY, 0.930f, 0.035f, 0.048f, 0.075f, 0.56f, 10f, false));

        // Left directional tap assist beside analog joystick
        layout.buttons.add(makeBtn("btn_fwd", "W", "KEY_W", "", TYPE_KEY, 0.225f, 0.445f, 0.046f, 0.085f, 0.46f, 10f, false));
        layout.buttons.add(makeBtn("btn_back", "S", "KEY_S", "", TYPE_KEY, 0.225f, 0.635f, 0.046f, 0.085f, 0.46f, 10f, false));
        layout.buttons.add(makeBtn("btn_left", "A", "KEY_A", "", TYPE_KEY, 0.175f, 0.540f, 0.046f, 0.085f, 0.46f, 10f, false));
        layout.buttons.add(makeBtn("btn_right", "D", "KEY_D", "", TYPE_KEY, 0.275f, 0.540f, 0.046f, 0.085f, 0.46f, 10f, false));

        // Right Bedrock action cluster
        layout.buttons.add(makeBtn("btn_sprint", "SPR", "KEY_LEFT_CONTROL", "BUTTON_THUMBL", TYPE_SPRINT, 0.725f, 0.300f, 0.068f, 0.105f, 0.62f, 99f, true));
        ControlButton interact = makeBtn("btn_interact", "INT", "MOUSE_RIGHT", "", TYPE_AIM, 0.805f, 0.285f, 0.072f, 0.110f, 0.60f, 99f, false);
        interact.longPressEnabled = true;
        interact.longPressBinding = "KEY_F";
        layout.buttons.add(interact);
        layout.buttons.add(makeBtn("btn_inv", "E", "KEY_E", "BUTTON_X", TYPE_KEY, 0.892f, 0.285f, 0.074f, 0.110f, 0.64f, 14f, false));

        layout.buttons.add(makeBtn("btn_attack", "ATK", "MOUSE_LEFT", "BUTTON_R1", TYPE_FIRE, 0.725f, 0.435f, 0.095f, 0.155f, 0.68f, 99f, false));
        layout.buttons.add(makeBtn("btn_place", "PLC", "MOUSE_RIGHT", "", TYPE_AIM, 0.835f, 0.425f, 0.078f, 0.125f, 0.64f, 99f, false));
        layout.buttons.add(makeBtn("btn_use", "USE", "MOUSE_RIGHT", "BUTTON_L1", TYPE_AIM, 0.922f, 0.435f, 0.062f, 0.125f, 0.62f, 99f, false));

        layout.buttons.add(makeBtn("btn_sneak", "SNK", "KEY_LEFT_SHIFT", "BUTTON_THUMBR", TYPE_CROUCH, 0.755f, 0.635f, 0.088f, 0.138f, 0.64f, 99f, true));
        layout.buttons.add(makeBtn("btn_jump", "JUMP", "KEY_SPACE", "BUTTON_A", TYPE_JUMP, 0.860f, 0.595f, 0.115f, 0.185f, 0.74f, 99f, false));

        // Center bottom hotbar 1-9
        addHotbarRow(layout, 0.280f, 0.875f, 0.044f, 0.092f, 0.005f, 0.54f);
        return layout;
    }

    /**
     * Default PC (PojavLauncher style): Full WASD cluster, Space, Shift, Ctrl, E, Q, Esc, F5, F,
     * hotbar 1–9, LMB, RMB, Scroll +/-, and dedicated Mouse Movement trackpad.
     */
    private static ControlLayout createDefaultPcLayout() {
        ControlLayout layout = newPcBaseLayout(PRESET_DEFAULT_PC, "NEXORA Default PC", 1.0f, 1.0f, 0.01f);

        // Top utility bar (Esc, F5, F)
        layout.buttons.add(makeBtn("btn_esc", "ESC", "KEY_ESCAPE", "BUTTON_START", TYPE_KEY, 0.02f, 0.04f, 0.068f, 0.095f, 0.72f, 10f, false));
        layout.buttons.add(makeBtn("btn_f5", "F5", "KEY_F5", "", TYPE_CAMERA, 0.10f, 0.04f, 0.060f, 0.095f, 0.68f, 10f, false));
        layout.buttons.add(makeBtn("btn_offhand", "F", "KEY_F", "", TYPE_KEY, 0.17f, 0.04f, 0.058f, 0.095f, 0.68f, 10f, false));

        // Left WASD keyboard cluster + modifiers
        addWasdCluster(layout, 0.03f, 0.50f, 0.072f, 0.125f, 0.008f, 0.76f);
        layout.buttons.add(makeBtn("btn_ctrl", "CTRL", "KEY_LEFT_CONTROL", "BUTTON_THUMBL", TYPE_SPRINT, 0.03f, 0.34f, 0.075f, 0.105f, 0.74f, 10f, true));
        layout.buttons.add(makeBtn("btn_shift", "SHIFT", "KEY_LEFT_SHIFT", "BUTTON_THUMBR", TYPE_CROUCH, 0.115f, 0.34f, 0.080f, 0.105f, 0.74f, 10f, true));
        layout.buttons.add(makeBtn("btn_drop", "Q", "KEY_Q", "BUTTON_B", TYPE_KEY, 0.205f, 0.34f, 0.060f, 0.105f, 0.70f, 10f, false));

        // Dedicated mouse movement / camera trackpad (right-center transparent zone)
        layout.buttons.add(makeBtn("btn_mouse_move", "MOUSE", "MOUSE_MOVE", "RIGHT_STICK", TYPE_MOUSE_MOVE, 0.44f, 0.18f, 0.26f, 0.48f, 0.42f, 14f, false));

        // Right mouse & jump cluster
        layout.buttons.add(makeBtn("btn_scrl_up", "S+", "MOUSE_SCROLL_UP", "", TYPE_SCROLL_UP, 0.77f, 0.26f, 0.068f, 0.095f, 0.68f, 10f, false));
        layout.buttons.add(makeBtn("btn_scrl_dn", "S-", "MOUSE_SCROLL_DOWN", "", TYPE_SCROLL_DOWN, 0.85f, 0.26f, 0.068f, 0.095f, 0.68f, 10f, false));
        layout.buttons.add(makeBtn("btn_lmb", "LMB", "MOUSE_LEFT", "BUTTON_R1", TYPE_FIRE, 0.74f, 0.42f, 0.105f, 0.155f, 0.78f, 14f, false));
        layout.buttons.add(makeBtn("btn_rmb", "RMB", "MOUSE_RIGHT", "BUTTON_L1", TYPE_AIM, 0.86f, 0.42f, 0.105f, 0.155f, 0.78f, 14f, false));
        layout.buttons.add(makeBtn("btn_inv", "E", "KEY_E", "BUTTON_X", TYPE_KEY, 0.74f, 0.62f, 0.085f, 0.130f, 0.76f, 12f, false));
        layout.buttons.add(makeBtn("btn_space", "SPACE", "KEY_SPACE", "BUTTON_A", TYPE_JUMP, 0.838f, 0.62f, 0.128f, 0.145f, 0.80f, 14f, false));

        // Hotbar 1–9 row along the bottom center
        addHotbarRow(layout, 0.285f, 0.865f, 0.048f, 0.095f, 0.006f, 0.66f);
        return layout;
    }

    /**
     * Survival preset: adds Chat (T) next to utilities while keeping all core PC keys & 1–9.
     */
    private static ControlLayout createSurvivalLayout() {
        ControlLayout layout = createDefaultPcLayout();
        layout.presetId = PRESET_SURVIVAL;
        layout.name = "NEXORA Survival PC";
        layout.buttons.add(makeBtn("btn_chat", "T", "KEY_T", "BUTTON_Y", TYPE_KEY, 0.24f, 0.04f, 0.058f, 0.095f, 0.68f, 10f, false));
        return layout;
    }

    /**
     * Creative preset: adds Middle Click (Pick Block), Chat/Cmd (T), and slightly gentler sensitivity.
     */
    private static ControlLayout createCreativeLayout() {
        ControlLayout layout = newPcBaseLayout(PRESET_CREATIVE, "NEXORA Creative PC", 0.9f, 1.0f, 0.01f);

        layout.buttons.add(makeBtn("btn_esc", "ESC", "KEY_ESCAPE", "BUTTON_START", TYPE_KEY, 0.02f, 0.04f, 0.068f, 0.095f, 0.72f, 10f, false));
        layout.buttons.add(makeBtn("btn_f5", "F5", "KEY_F5", "", TYPE_CAMERA, 0.10f, 0.04f, 0.060f, 0.095f, 0.68f, 10f, false));
        layout.buttons.add(makeBtn("btn_offhand", "F", "KEY_F", "", TYPE_KEY, 0.17f, 0.04f, 0.058f, 0.095f, 0.68f, 10f, false));
        layout.buttons.add(makeBtn("btn_chat", "T", "KEY_T", "BUTTON_Y", TYPE_KEY, 0.24f, 0.04f, 0.058f, 0.095f, 0.68f, 10f, false));

        addWasdCluster(layout, 0.03f, 0.50f, 0.072f, 0.125f, 0.008f, 0.74f);
        layout.buttons.add(makeBtn("btn_ctrl", "CTRL", "KEY_LEFT_CONTROL", "BUTTON_THUMBL", TYPE_SPRINT, 0.03f, 0.34f, 0.075f, 0.105f, 0.72f, 10f, true));
        layout.buttons.add(makeBtn("btn_shift", "SHIFT", "KEY_LEFT_SHIFT", "BUTTON_THUMBR", TYPE_CROUCH, 0.115f, 0.34f, 0.080f, 0.105f, 0.72f, 10f, true));
        layout.buttons.add(makeBtn("btn_drop", "Q", "KEY_Q", "BUTTON_B", TYPE_KEY, 0.205f, 0.34f, 0.060f, 0.105f, 0.68f, 10f, false));

        layout.buttons.add(makeBtn("btn_mouse_move", "MOUSE", "MOUSE_MOVE", "RIGHT_STICK", TYPE_MOUSE_MOVE, 0.44f, 0.18f, 0.26f, 0.48f, 0.40f, 14f, false));

        layout.buttons.add(makeBtn("btn_mmb", "MMB", "MOUSE_MIDDLE", "", TYPE_MOUSE_BUTTON, 0.74f, 0.26f, 0.078f, 0.095f, 0.72f, 10f, false));
        layout.buttons.add(makeBtn("btn_scrl_up", "S+", "MOUSE_SCROLL_UP", "", TYPE_SCROLL_UP, 0.83f, 0.26f, 0.060f, 0.095f, 0.68f, 10f, false));
        layout.buttons.add(makeBtn("btn_scrl_dn", "S-", "MOUSE_SCROLL_DOWN", "", TYPE_SCROLL_DOWN, 0.90f, 0.26f, 0.060f, 0.095f, 0.68f, 10f, false));
        layout.buttons.add(makeBtn("btn_rmb", "RMB", "MOUSE_RIGHT", "BUTTON_L1", TYPE_AIM, 0.74f, 0.42f, 0.105f, 0.155f, 0.78f, 14f, false));
        layout.buttons.add(makeBtn("btn_lmb", "LMB", "MOUSE_LEFT", "BUTTON_R1", TYPE_FIRE, 0.86f, 0.42f, 0.105f, 0.155f, 0.78f, 14f, false));
        layout.buttons.add(makeBtn("btn_inv", "E", "KEY_E", "BUTTON_X", TYPE_KEY, 0.74f, 0.62f, 0.085f, 0.130f, 0.76f, 12f, false));
        layout.buttons.add(makeBtn("btn_space", "SPACE", "KEY_SPACE", "BUTTON_A", TYPE_JUMP, 0.838f, 0.62f, 0.128f, 0.145f, 0.80f, 14f, false));

        addHotbarRow(layout, 0.285f, 0.865f, 0.048f, 0.095f, 0.006f, 0.66f);
        return layout;
    }

    /**
     * PvP preset: higher sensitivity, oversized LMB/RMB/Space, fast sprint/swap/drop reach, 1–9 strip.
     */
    private static ControlLayout createPvpLayout() {
        ControlLayout layout = newPcBaseLayout(PRESET_PVP, "NEXORA PvP PC", 1.35f, 1.2f, 0.008f);

        layout.buttons.add(makeBtn("btn_esc", "ESC", "KEY_ESCAPE", "BUTTON_START", TYPE_KEY, 0.02f, 0.04f, 0.062f, 0.090f, 0.68f, 10f, false));
        layout.buttons.add(makeBtn("btn_f5", "F5", "KEY_F5", "", TYPE_CAMERA, 0.09f, 0.04f, 0.056f, 0.090f, 0.66f, 10f, false));
        layout.buttons.add(makeBtn("btn_offhand", "F", "KEY_F", "", TYPE_KEY, 0.82f, 0.20f, 0.065f, 0.115f, 0.78f, 12f, false));
        layout.buttons.add(makeBtn("btn_drop", "Q", "KEY_Q", "BUTTON_B", TYPE_KEY, 0.90f, 0.20f, 0.065f, 0.115f, 0.74f, 12f, false));

        addWasdCluster(layout, 0.025f, 0.46f, 0.078f, 0.138f, 0.008f, 0.80f);
        layout.buttons.add(makeBtn("btn_ctrl", "CTRL", "KEY_LEFT_CONTROL", "BUTTON_THUMBL", TYPE_SPRINT, 0.025f, 0.29f, 0.088f, 0.120f, 0.82f, 12f, true));
        layout.buttons.add(makeBtn("btn_shift", "SHIFT", "KEY_LEFT_SHIFT", "BUTTON_THUMBR", TYPE_CROUCH, 0.122f, 0.29f, 0.088f, 0.120f, 0.78f, 12f, true));

        layout.buttons.add(makeBtn("btn_mouse_move", "MOUSE", "MOUSE_MOVE", "RIGHT_STICK", TYPE_MOUSE_MOVE, 0.42f, 0.18f, 0.26f, 0.48f, 0.36f, 14f, false));

        layout.buttons.add(makeBtn("btn_lmb", "LMB", "MOUSE_LEFT", "BUTTON_R1", TYPE_FIRE, 0.71f, 0.36f, 0.125f, 0.200f, 0.85f, 18f, false));
        layout.buttons.add(makeBtn("btn_rmb", "RMB", "MOUSE_RIGHT", "BUTTON_L1", TYPE_AIM, 0.848f, 0.36f, 0.120f, 0.185f, 0.82f, 18f, false));
        layout.buttons.add(makeBtn("btn_inv", "E", "KEY_E", "BUTTON_X", TYPE_KEY, 0.71f, 0.60f, 0.095f, 0.145f, 0.76f, 12f, false));
        layout.buttons.add(makeBtn("btn_space", "SPACE", "KEY_SPACE", "BUTTON_A", TYPE_JUMP, 0.818f, 0.60f, 0.150f, 0.165f, 0.84f, 16f, false));

        addHotbarRow(layout, 0.265f, 0.865f, 0.052f, 0.095f, 0.005f, 0.70f);
        return layout;
    }

    /**
     * Minimal preset: clean unobstructed screen with essential PC keyboard & mouse buttons.
     */
    private static ControlLayout createMinimalLayout() {
        ControlLayout layout = newPcBaseLayout(PRESET_MINIMAL, "NEXORA Minimal PC", 1.05f, 1.0f, 0.012f);

        layout.buttons.add(makeBtn("btn_esc", "ESC", "KEY_ESCAPE", "BUTTON_START", TYPE_KEY, 0.02f, 0.04f, 0.068f, 0.095f, 0.62f, 10f, false));
        layout.buttons.add(makeBtn("btn_f5", "F5", "KEY_F5", "", TYPE_CAMERA, 0.10f, 0.04f, 0.060f, 0.095f, 0.58f, 10f, false));

        addWasdCluster(layout, 0.03f, 0.54f, 0.068f, 0.118f, 0.008f, 0.64f);
        layout.buttons.add(makeBtn("btn_shift", "SHIFT", "KEY_LEFT_SHIFT", "BUTTON_THUMBR", TYPE_CROUCH, 0.03f, 0.39f, 0.075f, 0.100f, 0.62f, 10f, true));
        layout.buttons.add(makeBtn("btn_inv", "E", "KEY_E", "BUTTON_X", TYPE_KEY, 0.115f, 0.39f, 0.062f, 0.100f, 0.62f, 10f, false));

        layout.buttons.add(makeBtn("btn_mouse_move", "MOUSE", "MOUSE_MOVE", "RIGHT_STICK", TYPE_MOUSE_MOVE, 0.46f, 0.22f, 0.26f, 0.48f, 0.28f, 14f, false));

        layout.buttons.add(makeBtn("btn_lmb", "LMB", "MOUSE_LEFT", "BUTTON_R1", TYPE_FIRE, 0.77f, 0.48f, 0.092f, 0.140f, 0.68f, 14f, false));
        layout.buttons.add(makeBtn("btn_rmb", "RMB", "MOUSE_RIGHT", "BUTTON_L1", TYPE_AIM, 0.875f, 0.48f, 0.092f, 0.140f, 0.68f, 14f, false));
        layout.buttons.add(makeBtn("btn_space", "SPACE", "KEY_SPACE", "BUTTON_A", TYPE_JUMP, 0.83f, 0.66f, 0.135f, 0.145f, 0.70f, 14f, false));
        return layout;
    }

    private static ControlLayout newPcBaseLayout(
            String presetId,
            String name,
            float mouseSens,
            float scrollSens,
            float spacing
    ) {
        ControlLayout layout = new ControlLayout();
        layout.schemaVersion = 2;
        layout.presetId = presetId;
        layout.name = name;
        layout.joystickEnabled = false; // Strictly PC keyboard & mouse by default (no MCPE stick)
        layout.joystickX = 0.04f;
        layout.joystickY = 0.50f;
        layout.joystickSize = 0.20f;
        layout.joystickOpacity = 0.80f;
        layout.overlayOpacity = 1.0f;
        layout.controlsVisible = true;
        layout.mouseCaptureDefault = true;
        layout.mouseSensitivity = mouseSens;
        layout.scrollSensitivity = scrollSens;
        layout.invertY = false;
        layout.buttonSpacing = spacing;
        return layout;
    }

    private static void addWasdCluster(
            ControlLayout layout,
            float originX,
            float originY,
            float keyW,
            float keyH,
            float gap,
            float opacity
    ) {
        layout.buttons.add(makeBtn("btn_key_w", "W", "KEY_W", "", TYPE_KEY, originX + keyW + gap, originY, keyW, keyH, opacity, 10f, false));
        layout.buttons.add(makeBtn("btn_key_a", "A", "KEY_A", "", TYPE_KEY, originX, originY + keyH + gap, keyW, keyH, opacity, 10f, false));
        layout.buttons.add(makeBtn("btn_key_s", "S", "KEY_S", "", TYPE_KEY, originX + keyW + gap, originY + keyH + gap, keyW, keyH, opacity, 10f, false));
        layout.buttons.add(makeBtn("btn_key_d", "D", "KEY_D", "", TYPE_KEY, originX + (keyW + gap) * 2f, originY + keyH + gap, keyW, keyH, opacity, 10f, false));
    }

    private static void addHotbarRow(
            ControlLayout layout,
            float startX,
            float y,
            float slotW,
            float slotH,
            float gap,
            float opacity
    ) {
        for (int slot = 1; slot <= 9; slot++) {
            float x = startX + (slot - 1) * (slotW + gap);
            layout.buttons.add(makeBtn(
                    "btn_slot_" + slot,
                    String.valueOf(slot),
                    "KEY_" + slot,
                    "",
                    TYPE_KEY,
                    x,
                    y,
                    slotW,
                    slotH,
                    opacity,
                    8f,
                    false
            ));
        }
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
        public String name = "NEXORA Default PC";
        public String presetId = PRESET_CUSTOM;
        public boolean joystickEnabled = false;
        public float joystickX = 0.04f;
        public float joystickY = 0.50f;
        public float joystickSize = 0.22f;
        public float joystickOpacity = 0.85f;
        public float joystickDeadzone = 0.18f;
        public float joystickSensitivity = 1.0f;
        public boolean joystickFloating = false;
        public boolean joystickDiagonal = true;
        public boolean joystickAutoSprint = true;
        public float joystickSprintThreshold = 0.92f;
        public float overlayOpacity = 1.0f;
        public boolean controlsVisible = true;
        public boolean mouseCaptureDefault = true;
        public float mouseSensitivity = 1.0f;
        public float scrollSensitivity = 1.0f;
        public boolean invertY = false;
        public float buttonSpacing = 0.01f;
        public List<ControlButton> buttons = new ArrayList<>();
        public transient JsonObject extraFields;

        public ControlLayout copy() {
            ControlLayout clone = new ControlLayout();
            clone.schemaVersion = this.schemaVersion;
            clone.name = this.name;
            clone.presetId = this.presetId;
            clone.joystickEnabled = this.joystickEnabled;
            clone.joystickX = this.joystickX;
            clone.joystickY = this.joystickY;
            clone.joystickSize = this.joystickSize;
            clone.joystickOpacity = this.joystickOpacity;
            clone.joystickDeadzone = this.joystickDeadzone;
            clone.joystickSensitivity = this.joystickSensitivity;
            clone.joystickFloating = this.joystickFloating;
            clone.joystickDiagonal = this.joystickDiagonal;
            clone.joystickAutoSprint = this.joystickAutoSprint;
            clone.joystickSprintThreshold = this.joystickSprintThreshold;
            clone.overlayOpacity = this.overlayOpacity;
            clone.controlsVisible = this.controlsVisible;
            clone.mouseCaptureDefault = this.mouseCaptureDefault;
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
            clone.extraFields = this.extraFields != null ? this.extraFields.deepCopy() : null;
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
        public float scale = 1.0f;
        public float opacity;
        public String bgColor = "#12162B";
        public String icon = "none";
        public boolean toggleable;
        public boolean longPressEnabled = false;
        public String longPressBinding = "";

        // Extended schema-v2/v3 editor properties (backward-compatible optional fields)
        // Left null by default so legacy JSON omitting "type" triggers inferTypeFromButton().
        public String type;
        public String controllerBinding = "";
        public float rotation = 0f;
        public float borderRadius = 12f;
        public boolean visible = true;
        public transient JsonObject extraFields;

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
            c.scale = this.scale;
            c.bgColor = this.bgColor != null ? this.bgColor : "#12162B";
            c.icon = this.icon != null ? this.icon : "none";
            c.longPressEnabled = this.longPressEnabled;
            c.longPressBinding = this.longPressBinding != null ? this.longPressBinding : "";
            c.type = (this.type != null && !this.type.trim().isEmpty()) ? this.type : inferTypeFromButton(this);
            c.controllerBinding = this.controllerBinding != null ? this.controllerBinding : "";
            c.rotation = this.rotation;
            c.borderRadius = this.borderRadius;
            c.visible = this.visible;
            c.extraFields = this.extraFields != null ? this.extraFields.deepCopy() : null;
            return c;
        }
    }
}
