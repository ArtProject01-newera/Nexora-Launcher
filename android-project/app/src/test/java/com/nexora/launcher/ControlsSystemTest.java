package com.nexora.launcher;

import android.view.KeyEvent;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nexora.launcher.controls.ControlLayoutManager;
import com.nexora.launcher.controls.GlfwKeyCodes;
import com.nexora.launcher.controls.VirtualInputController;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ControlsSystemTest {

    private static class RecordingSink implements VirtualInputController.NativeInputSink {
        final List<String> events = new ArrayList<>();

        @Override
        public void onKeyEvent(int glfwKeyCode, boolean pressed) {
            events.add("KEY:" + glfwKeyCode + ":" + (pressed ? "D" : "U"));
        }

        @Override
        public void onCharEvent(int codepoint) {
            events.add("CHAR:" + codepoint);
        }

        @Override
        public void onMouseButton(int button, boolean pressed) {
            events.add("BTN:" + button + ":" + (pressed ? "D" : "U"));
        }

        @Override
        public void onMouseDelta(float dx, float dy) {
            events.add("LOOK:" + dx + ":" + dy);
        }

        @Override
        public void onMouseScroll(float xOffset, float yOffset) {
            events.add("SCRL:" + yOffset);
        }
    }

    @Test
    public void defaultPcPresetContainsAllRequiredKeysAndDisablesMcpeJoystick() {
        ControlLayoutManager.ControlLayout layout = ControlLayoutManager.createPresetLayout(
                ControlLayoutManager.PRESET_DEFAULT_PC
        );
        ControlLayoutManager.normalizeLayout(layout);

        assertFalse("Default PC layout must not enable MCPE joystick", layout.joystickEnabled);
        assertTrue(layout.controlsVisible);
        assertTrue(layout.mouseCaptureDefault);

        Set<String> bindings = new HashSet<>();
        boolean hasMouseMovePad = false;
        for (ControlLayoutManager.ControlButton b : layout.buttons) {
            bindings.add(b.binding);
            if (ControlLayoutManager.TYPE_MOUSE_MOVE.equals(b.type)) {
                hasMouseMovePad = true;
            }
        }
        assertTrue("Default PC must include a dedicated MOUSE_MOVE trackpad", hasMouseMovePad);

        String[] required = new String[]{
                "KEY_W", "KEY_A", "KEY_S", "KEY_D",
                "KEY_SPACE", "KEY_LEFT_SHIFT", "KEY_LEFT_CONTROL",
                "KEY_E", "KEY_Q", "KEY_ESCAPE", "KEY_F5", "KEY_F",
                "KEY_1", "KEY_2", "KEY_3", "KEY_4", "KEY_5", "KEY_6", "KEY_7", "KEY_8", "KEY_9",
                "MOUSE_LEFT", "MOUSE_RIGHT", "MOUSE_SCROLL_UP", "MOUSE_SCROLL_DOWN", "MOUSE_MOVE"
        };
        for (String req : required) {
            assertTrue("Missing required PC control binding: " + req, bindings.contains(req));
        }
    }

    @Test
    public void multiSourceKeyHoldsPreventDuplicateEventsAndPrematureRelease() {
        VirtualInputController controller = new VirtualInputController();
        RecordingSink sink = new RecordingSink();
        controller.attachSink(sink);

        // Both virtual W button and physical gamepad left stick press W
        controller.pressKey("btn:btn_key_w", GlfwKeyCodes.KEY_W, true);
        controller.pressKey(VirtualInputController.SOURCE_GAMEPAD, GlfwKeyCodes.KEY_W, true);
        assertEquals("Only a single KEY_W DOWN must be emitted", 1, sink.events.size());
        assertEquals("KEY:" + GlfwKeyCodes.KEY_W + ":D", sink.events.get(0));

        // Gamepad stick centers — virtual W button is STILL held, so no UP event
        controller.pressKey(VirtualInputController.SOURCE_GAMEPAD, GlfwKeyCodes.KEY_W, false);
        assertTrue(controller.isKeyHeld(GlfwKeyCodes.KEY_W));
        assertEquals(1, sink.events.size());

        // Release virtual W button — now KEY_W UP is emitted
        controller.pressKey("btn:btn_key_w", GlfwKeyCodes.KEY_W, false);
        assertFalse(controller.isKeyHeld(GlfwKeyCodes.KEY_W));
        assertEquals(2, sink.events.size());
        assertEquals("KEY:" + GlfwKeyCodes.KEY_W + ":U", sink.events.get(1));
    }

    @Test
    public void mouseCaptureToggleAndVirtualCursorClampProperly() {
        VirtualInputController controller = new VirtualInputController();
        RecordingSink sink = new RecordingSink();
        controller.attachSink(sink);

        final boolean[] lastCaptured = new boolean[]{true};
        controller.setCaptureStateListener((captured, cursorVisible) -> {
            lastCaptured[0] = captured;
            assertEquals(!captured, cursorVisible);
        });

        assertTrue(controller.isMouseCaptured());
        controller.toggleMouseCapture();
        assertFalse(controller.isMouseCaptured());
        assertFalse(lastCaptured[0]);
        assertTrue(controller.isVirtualMouseVisible());

        controller.setCursorPosition(0.5f, 0.5f);
        controller.moveVirtualCursor(10000f, -10000f, 1000f, 500f);
        assertEquals(1.0f, controller.getCursorX(), 0.001f);
        assertEquals(0.0f, controller.getCursorY(), 0.001f);

        controller.toggleMouseCapture();
        assertTrue(controller.isMouseCaptured());
        assertFalse(controller.isVirtualMouseVisible());
    }

    @Test
    public void joystickDispatchesStateDiffedWasdAndReleasesCleanly() {
        VirtualInputController controller = new VirtualInputController();
        RecordingSink sink = new RecordingSink();
        controller.attachSink(sink);

        controller.setJoystickVector(0f, -0.8f); // forward
        controller.setJoystickVector(0f, -0.9f); // still forward — no duplicate KEY_W event
        assertEquals(1, sink.events.size());
        assertEquals("KEY:" + GlfwKeyCodes.KEY_W + ":D", sink.events.get(0));

        controller.setJoystickVector(0f, 0f); // center
        assertEquals("KEY:" + GlfwKeyCodes.KEY_W + ":U", sink.events.get(1));
    }

    @Test
    public void toggleableSneakAndSprintRespectStateAndReleaseAll() {
        VirtualInputController controller = new VirtualInputController();
        RecordingSink sink = new RecordingSink();
        controller.attachSink(sink);

        ControlLayoutManager.ControlButton sneak = new ControlLayoutManager.ControlButton(
                "btn_sneak", "SHIFT", "KEY_LEFT_SHIFT", 0.1f, 0.3f, 0.08f, 0.1f, 0.8f, true
        );
        controller.dispatchButtonTouch(sneak, true);
        assertTrue(controller.isToggleActive("btn_sneak"));
        controller.dispatchButtonTouch(sneak, false); // release finger — toggle stays ON
        assertTrue(controller.isToggleActive("btn_sneak"));

        controller.releaseAll();
        assertFalse(controller.isToggleActive("btn_sneak"));
        assertTrue(sink.events.contains("KEY:" + GlfwKeyCodes.KEY_LEFT_SHIFT + ":U"));
    }

    @Test
    public void sensitivityAndInvertYScaleLookAndScrollEvents() {
        VirtualInputController controller = new VirtualInputController();
        RecordingSink sink = new RecordingSink();
        controller.attachSink(sink);
        controller.applySensitivity(2.0f, 1.5f, true);

        controller.movePointer(5f, 4f);
        controller.scrollWheel(0f, 1f);
        assertEquals("LOOK:10.0:-8.0", sink.events.get(0));
        assertEquals("SCRL:1.5", sink.events.get(1));
    }

    @Test
    public void legacySchemaJsonLoadsWithSafeDefaultsAndRoundTripsExtendedFields() {
        String legacyJson = "{\n"
                + "  \"schemaVersion\": 2,\n"
                + "  \"name\": \"Legacy Layout\",\n"
                + "  \"joystickEnabled\": true,\n"
                + "  \"joystickX\": 0.05,\n"
                + "  \"joystickY\": 0.5,\n"
                + "  \"joystickSize\": 0.22,\n"
                + "  \"mouseSensitivity\": 1.2,\n"
                + "  \"scrollSensitivity\": 1.0,\n"
                + "  \"invertY\": false,\n"
                + "  \"buttons\": [\n"
                + "    {\"id\": \"btn_jump\", \"label\": \"JUMP\", \"binding\": \"KEY_SPACE\", \"x\": 0.8, \"y\": 0.7, \"width\": 0.12, \"height\": 0.16, \"opacity\": 0.8, \"toggleable\": false}\n"
                + "  ]\n"
                + "}";

        Gson gson = new Gson();
        ControlLayoutManager.ControlLayout parsed = gson.fromJson(legacyJson, ControlLayoutManager.ControlLayout.class);
        ControlLayoutManager.normalizeLayout(parsed);

        assertEquals(1, parsed.buttons.size());
        assertEquals(1.0f, parsed.overlayOpacity, 0.01f);
        ControlLayoutManager.ControlButton jump = parsed.buttons.get(0);
        assertTrue("Legacy button missing visible field must default to true", jump.visible);
        assertEquals(ControlLayoutManager.TYPE_JUMP, jump.type);
        assertEquals(12f, jump.borderRadius, 0.01f);
        assertEquals(0f, jump.rotation, 0.01f);

        ControlLayoutManager.ControlLayout working = parsed.copy();
        working.buttons.get(0).visible = false;
        working.buttons.get(0).rotation = 45f;
        working.buttons.get(0).borderRadius = 24f;
        working.buttons.get(0).controllerBinding = "BUTTON_A";
        working.overlayOpacity = 0.65f;
        working.controlsVisible = false;

        assertTrue("Original layout must remain untouched until Save", parsed.buttons.get(0).visible);
        assertEquals(1.0f, parsed.overlayOpacity, 0.01f);

        String savedJson = gson.toJson(working);
        ControlLayoutManager.ControlLayout reloaded = gson.fromJson(savedJson, ControlLayoutManager.ControlLayout.class);
        ControlLayoutManager.normalizeLayout(reloaded);
        assertFalse("visible=false must survive JSON save/reload", reloaded.buttons.get(0).visible);
        assertFalse("controlsVisible=false must survive JSON save/reload", reloaded.controlsVisible);
        assertEquals(0.65f, reloaded.overlayOpacity, 0.01f);
        assertEquals(45f, reloaded.buttons.get(0).rotation, 0.01f);
        assertEquals(24f, reloaded.buttons.get(0).borderRadius, 0.01f);
        assertEquals("BUTTON_A", reloaded.buttons.get(0).controllerBinding);
    }

    @Test
    public void allSixPojavPresetsAndLegacyAliasesAreValid() {
        String[] presets = new String[]{
                "default_pc", "survival", "creative", "pvp", "minimal", "custom",
                "default", "builder", "tablet"
        };
        for (String preset : presets) {
            ControlLayoutManager.ControlLayout layout = ControlLayoutManager.createPresetLayout(preset);
            ControlLayoutManager.normalizeLayout(layout);
            assertFalse("PC preset " + preset + " must not enable joystick by default", layout.joystickEnabled);
            assertTrue("Preset " + preset + " must contain controls", layout.buttons.size() >= 8);
            for (ControlLayoutManager.ControlButton b : layout.buttons) {
                assertTrue(b.x >= 0f && b.x <= 1f);
                assertTrue(b.y >= 0f && b.y <= 1f);
                assertTrue(b.width >= 0.04f && b.height >= 0.05f);
            }
        }
        assertEquals(GlfwKeyCodes.KEY_R, GlfwKeyCodes.resolveKeyBinding("KEY_R"));
        assertEquals(GlfwKeyCodes.KEY_1, GlfwKeyCodes.resolveKeyBinding("KEY_1"));
        assertEquals(GlfwKeyCodes.KEY_F5, GlfwKeyCodes.resolveKeyBinding("KEY_F5"));
        assertEquals(GlfwKeyCodes.KEY_W, GlfwKeyCodes.fromAndroidKeyCode(KeyEvent.KEYCODE_W));
        assertEquals("LMB", GlfwKeyCodes.shortDisplayLabel("MOUSE_LEFT"));
        assertEquals("MOUSE PAD", GlfwKeyCodes.shortDisplayLabel("MOUSE_MOVE"));
    }

    @Test
    public void legacyJsonViaControlLayoutManagerPreservesUnknownFieldsAndCustomTypes() {
        String legacyWithExtras = "{\n"
                + "  \"schemaVersion\": 1,\n"
                + "  \"name\": \"Old Export With Extras\",\n"
                + "  \"legacyProfileTag\": \"pojav-v1\",\n"
                + "  \"customMeta\": {\"author\": \"player1\", \"revision\": 7},\n"
                + "  \"buttons\": [\n"
                + "    {\n"
                + "      \"id\": \"btn_jump\",\n"
                + "      \"label\": \"JUMP\",\n"
                + "      \"binding\": \"KEY_SPACE\",\n"
                + "      \"x\": 0.8,\n"
                + "      \"y\": 0.7,\n"
                + "      \"width\": 0.12,\n"
                + "      \"height\": 0.16,\n"
                + "      \"opacity\": 0.85,\n"
                + "      \"toggleable\": false,\n"
                + "      \"hapticStrength\": 3,\n"
                + "      \"tags\": [\"movement\", \"core\"]\n"
                + "    },\n"
                + "    {\n"
                + "      \"id\": \"btn_jump_explicit\",\n"
                + "      \"label\": \"CUSTOM\",\n"
                + "      \"binding\": \"KEY_SPACE\",\n"
                + "      \"type\": \"custom\",\n"
                + "      \"x\": 0.5,\n"
                + "      \"y\": 0.5,\n"
                + "      \"width\": 0.1,\n"
                + "      \"height\": 0.1,\n"
                + "      \"opacity\": 0.9,\n"
                + "      \"toggleable\": false\n"
                + "    }\n"
                + "  ]\n"
                + "}";

        ControlLayoutManager.ControlLayout parsed = ControlLayoutManager.parseJson(legacyWithExtras);
        assertEquals(2, parsed.schemaVersion);
        assertEquals(ControlLayoutManager.PRESET_CUSTOM, parsed.presetId);
        assertEquals(1.0f, parsed.overlayOpacity, 0.001f);
        assertTrue(parsed.controlsVisible);
        assertTrue(parsed.mouseCaptureDefault);
        assertEquals(2, parsed.buttons.size());
        assertEquals(ControlLayoutManager.TYPE_JUMP, parsed.buttons.get(0).type);
        assertEquals(ControlLayoutManager.TYPE_CUSTOM, parsed.buttons.get(1).type);

        // Copy must also preserve extraFields without mutating the original
        ControlLayoutManager.ControlLayout copied = parsed.copy();
        assertNotNull(copied.extraFields);
        assertEquals("pojav-v1", copied.extraFields.get("legacyProfileTag").getAsString());

        String reserialized = ControlLayoutManager.serializeJson(copied);
        JsonObject rootObj = JsonParser.parseString(reserialized).getAsJsonObject();
        assertEquals("pojav-v1", rootObj.get("legacyProfileTag").getAsString());
        assertEquals("player1", rootObj.getAsJsonObject("customMeta").get("author").getAsString());
        assertEquals(7, rootObj.getAsJsonObject("customMeta").get("revision").getAsInt());

        JsonObject firstBtnObj = rootObj.getAsJsonArray("buttons").get(0).getAsJsonObject();
        assertEquals(3, firstBtnObj.get("hapticStrength").getAsInt());
        assertEquals(2, firstBtnObj.getAsJsonArray("tags").size());
        assertEquals("movement", firstBtnObj.getAsJsonArray("tags").get(0).getAsString());

        ControlLayoutManager.ControlLayout reloaded = ControlLayoutManager.parseJson(reserialized);
        assertEquals(ControlLayoutManager.TYPE_JUMP, reloaded.buttons.get(0).type);
        assertEquals(ControlLayoutManager.TYPE_CUSTOM, reloaded.buttons.get(1).type);
    }

    @Test
    public void nullAndInvalidScalarFieldsAreHandledSafelyWithoutCrashing() {
        String messyJson = "{\n"
                + "  \"name\": null,\n"
                + "  \"presetId\": null,\n"
                + "  \"overlayOpacity\": null,\n"
                + "  \"controlsVisible\": \"invalid\",\n"
                + "  \"mouseSensitivity\": \"super-fast\",\n"
                + "  \"buttons\": [\n"
                + "    null,\n"
                + "    {\n"
                + "      \"id\": \"btn_mousepad\",\n"
                + "      \"label\": null,\n"
                + "      \"binding\": null,\n"
                + "      \"type\": null,\n"
                + "      \"controllerBinding\": null,\n"
                + "      \"opacity\": null,\n"
                + "      \"visible\": null,\n"
                + "      \"borderRadius\": null,\n"
                + "      \"rotation\": null,\n"
                + "      \"x\": 0.4,\n"
                + "      \"y\": 0.2,\n"
                + "      \"width\": 0.3,\n"
                + "      \"height\": 0.4\n"
                + "    }\n"
                + "  ]\n"
                + "}";

        ControlLayoutManager.ControlLayout parsed = ControlLayoutManager.parseJson(messyJson);
        assertEquals("NEXORA Default PC", parsed.name);
        assertEquals(ControlLayoutManager.PRESET_CUSTOM, parsed.presetId);
        assertEquals(1.0f, parsed.overlayOpacity, 0.001f);
        assertTrue(parsed.controlsVisible);
        assertEquals(1.0f, parsed.mouseSensitivity, 0.001f);
        assertEquals(1, parsed.buttons.size());

        ControlLayoutManager.ControlButton pad = parsed.buttons.get(0);
        assertEquals(ControlLayoutManager.TYPE_MOUSE_MOVE, pad.type);
        assertEquals("MOUSE_MOVE", pad.binding);
        assertEquals("KEY", pad.label);
        assertEquals("", pad.controllerBinding);
        assertTrue(pad.visible);
        assertEquals(0.78f, pad.opacity, 0.001f);
        assertEquals(12f, pad.borderRadius, 0.001f);
        assertEquals(0f, pad.rotation, 0.001f);

        try {
            ControlLayoutManager.parseJson("{\"buttons\": [null]}");
            fail("Expected IllegalArgumentException when buttons contains only null entries");
        } catch (IllegalArgumentException expected) {
            // Expected
        }
    }

    @Test
    public void customKeyboardMouseAndControllerBindingsRoundTripRegardlessOfFieldOrder() {
        String reorderedJson = "{\n"
                + "  \"buttons\": [\n"
                + "    {\"controllerBinding\": \"BUTTON_Y\", \"binding\": \"KEY_F\", \"height\": 0.1, \"width\": 0.08, \"y\": 0.1, \"x\": 0.2, \"label\": \"OFF\", \"id\": \"btn_offhand\", \"type\": \"key\"},\n"
                + "    {\"binding\": \"MOUSE_LEFT\", \"controllerBinding\": \"BUTTON_R1\", \"id\": \"btn_lmb\", \"label\": \"LMB\", \"x\": 0.7, \"y\": 0.4, \"width\": 0.1, \"height\": 0.15},\n"
                + "    {\"binding\": \"MOUSE_RIGHT\", \"controllerBinding\": \"BUTTON_L1\", \"id\": \"btn_rmb\", \"label\": \"RMB\", \"x\": 0.85, \"y\": 0.4, \"width\": 0.1, \"height\": 0.15},\n"
                + "    {\"binding\": \"MOUSE_MIDDLE\", \"controllerBinding\": \"BUTTON_R3\", \"id\": \"btn_mmb\", \"label\": \"MMB\", \"x\": 0.7, \"y\": 0.2, \"width\": 0.09, \"height\": 0.1},\n"
                + "    {\"binding\": \"MOUSE_SCROLL_UP\", \"controllerBinding\": \"\", \"id\": \"btn_s_up\", \"label\": \"S+\", \"x\": 0.8, \"y\": 0.2, \"width\": 0.07, \"height\": 0.1},\n"
                + "    {\"binding\": \"MOUSE_SCROLL_DOWN\", \"controllerBinding\": \"\", \"id\": \"btn_s_dn\", \"label\": \"S-\", \"x\": 0.9, \"y\": 0.2, \"width\": 0.07, \"height\": 0.1},\n"
                + "    {\"binding\": \"MOUSE_MOVE\", \"controllerBinding\": \"RIGHT_STICK\", \"id\": \"btn_pad\", \"label\": \"MOUSE\", \"x\": 0.4, \"y\": 0.2, \"width\": 0.25, \"height\": 0.45}\n"
                + "  ],\n"
                + "  \"invertY\": true,\n"
                + "  \"name\": \"Reordered Custom PC\",\n"
                + "  \"schemaVersion\": 2\n"
                + "}";

        ControlLayoutManager.ControlLayout parsed = ControlLayoutManager.parseJson(reorderedJson);
        String saved = ControlLayoutManager.serializeJson(parsed);
        ControlLayoutManager.ControlLayout reloaded = ControlLayoutManager.parseJson(saved);

        assertEquals("Reordered Custom PC", reloaded.name);
        assertTrue(reloaded.invertY);
        assertEquals(7, reloaded.buttons.size());

        assertEquals("KEY_F", reloaded.buttons.get(0).binding);
        assertEquals("BUTTON_Y", reloaded.buttons.get(0).controllerBinding);
        assertEquals(ControlLayoutManager.TYPE_FIRE, reloaded.buttons.get(1).type);
        assertEquals("BUTTON_R1", reloaded.buttons.get(1).controllerBinding);
        assertEquals(ControlLayoutManager.TYPE_AIM, reloaded.buttons.get(2).type);
        assertEquals("BUTTON_L1", reloaded.buttons.get(2).controllerBinding);
        assertEquals(ControlLayoutManager.TYPE_MOUSE_BUTTON, reloaded.buttons.get(3).type);
        assertEquals("BUTTON_R3", reloaded.buttons.get(3).controllerBinding);
        assertEquals(ControlLayoutManager.TYPE_SCROLL_UP, reloaded.buttons.get(4).type);
        assertEquals(ControlLayoutManager.TYPE_SCROLL_DOWN, reloaded.buttons.get(5).type);
        assertEquals(ControlLayoutManager.TYPE_MOUSE_MOVE, reloaded.buttons.get(6).type);
        assertEquals("RIGHT_STICK", reloaded.buttons.get(6).controllerBinding);
    }

    @Test
    public void emptyOrMalformedJsonThrowsIllegalArgumentException() {
        String[] invalidInputs = new String[]{null, "", "   ", "[]", "{}", "{not valid json", "{\"buttons\":[]}"};
        for (String input : invalidInputs) {
            try {
                ControlLayoutManager.parseJson(input);
                fail("Expected IllegalArgumentException for input: " + input);
            } catch (IllegalArgumentException expected) {
                // Expected
            }
        }
    }
}
