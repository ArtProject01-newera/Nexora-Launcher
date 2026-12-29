package com.nexora.launcher;

import com.nexora.launcher.runtime.GameSessionManager;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Offline unit tests verifying persistent game session lifecycle semantics:
 * - Backgrounding (Home, Discord, Browser, screen-off) never stops the active session.
 * - Low memory advisories preserve the active session instead of restarting the JVM.
 * - Explicit stop invokes the stop delegate and clears persisted state.
 * - Process restart after OS kill detects stale PID and reports KILLED_BY_SYSTEM.
 * - Elapsed uptime formatting works reliably.
 */
public class PersistentRuntimeTest {

    private static final class InMemorySessionStore implements GameSessionManager.SessionStore {
        GameSessionManager.SessionSnapshot saved;
        int clearCount = 0;

        @Override
        public void save(GameSessionManager.SessionSnapshot snapshot) {
            this.saved = snapshot;
        }

        @Override
        public GameSessionManager.SessionSnapshot load() {
            return saved;
        }

        @Override
        public void clear() {
            saved = null;
            clearCount++;
        }
    }

    @Test
    public void backgroundingAndReturningNeverStopsActiveSession() {
        InMemorySessionStore store = new InMemorySessionStore();
        AtomicInteger stopCalls = new AtomicInteger(0);
        GameSessionManager mgr = new GameSessionManager(store, 1234);
        mgr.setStopDelegate(reason -> stopCalls.incrementAndGet());

        mgr.startSession("1.21.4", "PlayerOne", 21, "arm64-v8a", "GL4ES", 512, 2048, false, "Starting");
        mgr.markRunningForeground("Running");
        mgr.updateRendererState(GameSessionManager.RendererState.ACTIVE_ATTACHED, "Surface attached");

        assertTrue(mgr.isSessionActive());
        assertEquals(GameSessionManager.SessionState.RUNNING_FOREGROUND, mgr.getSnapshot().state);
        assertEquals(GameSessionManager.RendererState.ACTIVE_ATTACHED, mgr.getSnapshot().rendererState);

        // Simulate user pressing Home / switching to Discord / opening Browser
        mgr.markRunningBackground("Home pressed");
        assertTrue(mgr.isSessionActive());
        assertTrue(mgr.getSnapshot().isInBackground());
        assertEquals(GameSessionManager.RendererState.DETACHED_BACKGROUND, mgr.getSnapshot().rendererState);
        assertEquals("Stop delegate must never fire on backgrounding", 0, stopCalls.get());

        // Simulate returning to GameplayActivity
        mgr.markRunningForeground("Returned");
        assertEquals(GameSessionManager.SessionState.RUNNING_FOREGROUND, mgr.getSnapshot().state);
        assertEquals(GameSessionManager.RendererState.RESTORING, mgr.getSnapshot().rendererState);
        mgr.updateRendererState(GameSessionManager.RendererState.ACTIVE_ATTACHED, "Surface restored");
        assertEquals(GameSessionManager.RendererState.ACTIVE_ATTACHED, mgr.getSnapshot().rendererState);
        assertEquals(0, stopCalls.get());
    }

    @Test
    public void memoryPressureDoesNotStopOrRestartSession() {
        InMemorySessionStore store = new InMemorySessionStore();
        GameSessionManager mgr = new GameSessionManager(store, 2000);
        AtomicReference<Integer> observedLevel = new AtomicReference<>();
        mgr.addListener(new GameSessionManager.Listener() {
            @Override
            public void onSessionChanged(GameSessionManager.SessionSnapshot snapshot) {}

            @Override
            public void onMemoryPressure(int level, String advisory) {
                observedLevel.set(level);
            }
        });

        mgr.startSession("1.20.6", "Tester", 21, "arm64-v8a", "ZINK", 512, 1536, true, "Active");
        mgr.markRunningBackground("Browser opened");
        mgr.onSystemMemoryTrim(60); // TRIM_MEMORY_MODERATE
        mgr.onSystemMemoryTrim(80); // TRIM_MEMORY_COMPLETE

        assertTrue("Session must remain active on trim signals", mgr.isSessionActive());
        assertEquals(Integer.valueOf(80), observedLevel.get());
        assertEquals(80, mgr.getSnapshot().lastTrimLevel);
    }

    @Test
    public void explicitStopInvokesDelegateAndClearsStore() {
        InMemorySessionStore store = new InMemorySessionStore();
        GameSessionManager mgr = new GameSessionManager(store, 3000);
        List<String> stopReasons = new ArrayList<>();
        mgr.setStopDelegate(stopReasons::add);

        mgr.startSession("1.21.1", "Alex", 21, "armeabi-v7a", "GL4ES", 384, 1024, false, "Init");
        mgr.markRunningForeground("Running");
        assertNotNull(store.saved);

        mgr.requestStop("User clicked Stop Game");
        assertEquals(1, stopReasons.size());
        assertEquals(GameSessionManager.SessionState.STOPPING, mgr.getSnapshot().state);

        mgr.markStopped("Stopped cleanly");
        assertFalse(mgr.isSessionActive());
        assertEquals(GameSessionManager.SessionState.STOPPED, mgr.getSnapshot().state);
        assertEquals(1, store.clearCount);
    }

    @Test
    public void detectsPreviousSessionKilledBySystemViaStalePid() {
        InMemorySessionStore store = new InMemorySessionStore();
        store.save(new GameSessionManager.SessionSnapshot(
                GameSessionManager.SessionState.RUNNING_BACKGROUND,
                GameSessionManager.RendererState.DETACHED_BACKGROUND,
                "1.21.4",
                "Steve",
                21,
                "arm64-v8a",
                "GL4ES",
                512,
                2048,
                1000L,
                2000L,
                4444, // old PID before OS reclaimed process
                80,
                true,
                "Background"
        ));

        GameSessionManager recovered = new GameSessionManager(store, 9999);
        assertFalse(recovered.isSessionActive());
        assertEquals(GameSessionManager.SessionState.KILLED_BY_SYSTEM, recovered.getSnapshot().state);
        assertTrue(recovered.getSnapshot().statusDetail.contains("4444"));
        assertEquals(1, store.clearCount);
    }

    @Test
    public void formatsElapsedDurationAccurately() {
        assertEquals("00:00", GameSessionManager.formatElapsed(0L));
        assertEquals("01:05", GameSessionManager.formatElapsed(65_000L));
        assertEquals("2h 03m 04s", GameSessionManager.formatElapsed((2 * 3600 + 3 * 60 + 4) * 1000L));
    }
}
