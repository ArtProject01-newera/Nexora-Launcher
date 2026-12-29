package com.nexora.launcher.runtime;

import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;

/**
 * Decouples Android SurfaceView / EGL window lifecycle from the persistent JVM runtime.
 *
 * Guarantees:
 * - On surfaceDestroyed (Home, Discord, Browser, screen-off, rotation), detaches the
 *   window surface safely WITHOUT destroying the active JVM or game world session.
 * - Guards against null or released Surface instances before forwarding to native EGL hooks.
 * - Restores rendering cleanly when the user returns and Android provides a new Surface.
 */
public class GameSurfaceLifecycleController implements SurfaceHolder.Callback {

    public interface RendererBridge {
        void onSurfaceAttach(@NonNull Surface surface, int width, int height);
        void onSurfaceResize(int width, int height);
        void onSurfaceDetachKeepContext();
    }

    private final GameSessionManager sessionManager;
    private final Object lock = new Object();

    private WeakReference<SurfaceView> surfaceViewRef = new WeakReference<>(null);
    private RendererBridge rendererBridge;
    private boolean surfaceValid = false;
    private int surfaceWidth = 0;
    private int surfaceHeight = 0;
    private int detachCount = 0;
    private int reattachCount = 0;

    public GameSurfaceLifecycleController(@Nullable GameSessionManager sessionManager) {
        this.sessionManager = sessionManager;
    }

    public void setRendererBridge(@Nullable RendererBridge bridge) {
        synchronized (lock) {
            this.rendererBridge = bridge;
        }
    }

    public void attachTo(@NonNull SurfaceView surfaceView) {
        detachViewOnly();
        SurfaceHolder holder = surfaceView.getHolder();
        holder.addCallback(this);
        synchronized (lock) {
            surfaceViewRef = new WeakReference<>(surfaceView);
        }
        Surface existing = holder.getSurface();
        if (existing != null && existing.isValid()) {
            android.graphics.Rect frame = holder.getSurfaceFrame();
            int w = frame != null ? frame.width() : surfaceView.getWidth();
            int h = frame != null ? frame.height() : surfaceView.getHeight();
            if (w > 0 && h > 0) {
                notifyAttach(existing, w, h);
            }
        }
    }

    public void detachViewOnly() {
        SurfaceView previous;
        synchronized (lock) {
            previous = surfaceViewRef.get();
            surfaceViewRef = new WeakReference<>(null);
        }
        if (previous != null) {
            try {
                previous.getHolder().removeCallback(this);
            } catch (Exception ignored) {
                // Safe teardown
            }
        }
    }

    @Override
    public void surfaceCreated(@NonNull SurfaceHolder holder) {
        Surface surface = holder.getSurface();
        if (surface == null || !surface.isValid()) {
            return;
        }
        android.graphics.Rect frame = holder.getSurfaceFrame();
        int w = frame != null ? frame.width() : 0;
        int h = frame != null ? frame.height() : 0;
        if (w > 0 && h > 0) {
            notifyAttach(surface, w, h);
        } else if (sessionManager != null) {
            sessionManager.updateRendererState(
                    GameSessionManager.RendererState.RESTORING,
                    "Surface created — awaiting viewport dimensions"
            );
        }
    }

    @Override
    public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width, int height) {
        Surface surface = holder.getSurface();
        if (surface == null || !surface.isValid() || width <= 0 || height <= 0) {
            return;
        }
        RendererBridge bridge;
        boolean wasValid;
        synchronized (lock) {
            wasValid = surfaceValid;
            surfaceValid = true;
            surfaceWidth = width;
            surfaceHeight = height;
            bridge = rendererBridge;
            if (!wasValid) reattachCount++;
        }
        if (!wasValid) {
            if (bridge != null) {
                try {
                    bridge.onSurfaceAttach(surface, width, height);
                } catch (Exception ignored) {
                    // Guard against transient invalid EGL window errors
                }
            }
            if (sessionManager != null) {
                sessionManager.updateRendererState(
                        GameSessionManager.RendererState.ACTIVE_ATTACHED,
                        "Surface attached (" + width + "×" + height + ")"
                );
            }
        } else {
            if (bridge != null) {
                try {
                    bridge.onSurfaceResize(width, height);
                } catch (Exception ignored) {
                    // Guard against transient resize errors
                }
            }
            if (sessionManager != null) {
                sessionManager.updateRendererState(
                        GameSessionManager.RendererState.ACTIVE_ATTACHED,
                        "Surface resized (" + width + "×" + height + ")"
                );
            }
        }
    }

    @Override
    public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
        RendererBridge bridge;
        synchronized (lock) {
            surfaceValid = false;
            surfaceWidth = 0;
            surfaceHeight = 0;
            detachCount++;
            bridge = rendererBridge;
        }
        if (bridge != null) {
            try {
                // Keep EGL context / JVM alive — only release window surface binding
                bridge.onSurfaceDetachKeepContext();
            } catch (Exception ignored) {
                // Guard against race conditions on screen-off / task switch
            }
        }
        if (sessionManager != null && sessionManager.isSessionActive()) {
            sessionManager.updateRendererState(
                    GameSessionManager.RendererState.DETACHED_BACKGROUND,
                    "Surface detached — renderer preserved for fast resume"
            );
        }
    }

    private void notifyAttach(@NonNull Surface surface, int width, int height) {
        RendererBridge bridge;
        synchronized (lock) {
            surfaceValid = true;
            surfaceWidth = width;
            surfaceHeight = height;
            reattachCount++;
            bridge = rendererBridge;
        }
        if (bridge != null) {
            try {
                bridge.onSurfaceAttach(surface, width, height);
            } catch (Exception ignored) {
                // Safe guard
            }
        }
        if (sessionManager != null) {
            sessionManager.updateRendererState(
                    GameSessionManager.RendererState.ACTIVE_ATTACHED,
                    "Surface active (" + width + "×" + height + ")"
            );
        }
    }

    public boolean isSurfaceValid() {
        synchronized (lock) {
            return surfaceValid;
        }
    }

    public int getSurfaceWidth() {
        synchronized (lock) {
            return surfaceWidth;
        }
    }

    public int getSurfaceHeight() {
        synchronized (lock) {
            return surfaceHeight;
        }
    }

    public int getDetachCount() {
        synchronized (lock) {
            return detachCount;
        }
    }

    public int getReattachCount() {
        synchronized (lock) {
            return reattachCount;
        }
    }
}
