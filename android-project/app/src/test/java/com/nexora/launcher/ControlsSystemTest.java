package com.nexora.launcher;

import com.nexora.launcher.controls.ControlLayoutManager;
import com.nexora.launcher.controls.GlfwKeyCodes;
import com.nexora.launcher.controls.VirtualInputController;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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
                "btn_sneak", "SNK", "KEY_LEFT_SHIFT", 0.7f, 0.7f, 0.1f, 0.1f, 0.8f, true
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

        com.google.gson.Gson gson = new com.google.gson.Gson();
        ControlLayoutManager.ControlLayout parsed = gson.fromJson(legacyJson, ControlLayoutManager.ControlLayout.class);
        ControlLayoutManager.normalizeLayout(parsed);

        assertEquals(1, parsed.buttons.size());
        ControlLayoutManager.ControlButton jump = parsed.buttons.get(0);
        assertTrue("Legacy button missing visible field must default to true", jump.visible);
        assertEquals(ControlLayoutManager.TYPE_JUMP, jump.type);
        assertEquals(12f, jump.borderRadius, 0.01f);
        assertEquals(0f, jump.rotation, 0.01f);

        // Deep copy isolation check (edits do not mutate saved copy)
        ControlLayoutManager.ControlLayout working = parsed.copy();
        working.buttons.get(0).visible = false;
        working.buttons.get(0).rotation = 45f;
        working.buttons.get(0).borderRadius = 24f;
        working.buttons.get(0).controllerBinding = "BUTTON_A";

        assertTrue("Original layout must remain untouched until Save", parsed.buttons.get(0).visible);
        assertEquals(0f, parsed.buttons.get(0).rotation, 0.01f);

        String savedJson = gson.toJson(working);
        ControlLayoutManager.ControlLayout reloaded = gson.fromJson(savedJson, ControlLayoutManager.ControlLayout.class);
        ControlLayoutManager.normalizeLayout(reloaded);
        assertFalse("visible=false must survive JSON save/reload", reloaded.buttons.get(0).visible);
        assertEquals(45f, reloaded.buttons.get(0).rotation, 0.01f);
        assertEquals(24f, reloaded.buttons.get(0).borderRadius, 0.01f);
        assertEquals("BUTTON_A", reloaded.buttons.get(0).controllerBinding);
    }

    @Test
    public void presetLayoutsAndNewGlfwBindingsAreValid() {
        for (String preset : new String[]{"default", "pvp", "builder", "tablet"}) {
            ControlLayoutManager.ControlLayout layout = ControlLayoutManager.createPresetLayout(preset);
            ControlLayoutManager.normalizeLayout(layout);
            assertTrue("Preset " + preset + " must contain controls", layout.buttons.size() >= 8);
            for (ControlLayoutManager.ControlButton b : layout.buttons) {
                assertTrue(b.x >= 0f && b.x <= 1f);
                assertTrue(b.y >= 0f && b.y <= 1f);
                assertTrue(b.width >= 0.04f && b.height >= 0.05f);
            }
        }
        assertEquals(GlfwKeyCodes.KEY_R, GlfwKeyCodes.resolveKeyBinding("KEY_R"));
        assertEquals(GlfwKeyCodes.KEY_1, GlfwKeyCodes.resolveKeyBinding("KEY_1"));
        assertEquals("LMB", GlfwKeyCodes.shortDisplayLabel("MOUSE_LEFT"));
    }
}
