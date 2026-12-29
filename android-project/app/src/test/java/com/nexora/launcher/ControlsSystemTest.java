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
}
