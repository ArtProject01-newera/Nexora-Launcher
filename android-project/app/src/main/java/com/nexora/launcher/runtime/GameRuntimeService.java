package com.nexora.launcher.runtime;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.controls.GameplayActivity;

/**
 * Foreground Service managing persistent background Minecraft Java game sessions.
 *
 * Responsibilities:
 * - Elevates the app process priority with a persistent notification while a game session is active.
 * - Provides direct "Return to Game" and "Stop Game" notification actions.
 * - Decouples JVM/game session survival from launcher Activity onPause/onStop transitions.
 * - Complies with Android 5.0 (API 21) through Android 14+ (API 34 specialUse FGS type).
 * - Reports low-memory trim events safely without restarting the JVM.
 *
 * Note: Android can still reclaim any process under extreme system-wide memory exhaustion;
 * if that happens, GameSessionManager detects the stale PID on next launch.
 */
public class GameRuntimeService extends Service implements GameSessionManager.Listener {

    public static final String ACTION_START_SESSION = "com.nexora.launcher.action.START_GAME_SESSION";
    public static final String ACTION_UPDATE_STATE = "com.nexora.launcher.action.UPDATE_GAME_STATE";
    public static final String ACTION_STOP_GAME = "com.nexora.launcher.action.STOP_GAME_SESSION";

    public static final String EXTRA_VERSION_ID = "extra_version_id";
    public static final String EXTRA_ACCOUNT_NAME = "extra_account_name";
    public static final String EXTRA_JAVA_MAJOR = "extra_java_major";
    public static final String EXTRA_ABI = "extra_abi";
    public static final String EXTRA_RENDERER = "extra_renderer";
    public static final String EXTRA_MIN_RAM_MB = "extra_min_ram_mb";
    public static final String EXTRA_MAX_RAM_MB = "extra_max_ram_mb";
    public static final String EXTRA_KEEP_AWAKE = "extra_keep_awake";
    public static final String EXTRA_NATIVE_ATTACHED = "extra_native_attached";

    private static final String CHANNEL_ID = "nexora_game_runtime_channel";
    private static final String CHANNEL_NAME = "Minecraft Runtime Session";
    private static final int NOTIFICATION_ID = 4102;
    private static final long TICK_INTERVAL_MS = 30_000L;
    private static final long MAX_WAKELOCK_MS = 6L * 60L * 60L * 1000L; // 6h safety ceiling

    private final Handler handler = new Handler(Looper.getMainLooper());
    private GameSessionManager sessionManager;
    private PowerManager.WakeLock wakeLock;
    private boolean foregroundStarted = false;

    private final Runnable notificationTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (sessionManager != null && sessionManager.isSessionActive()) {
                refreshNotification(sessionManager.getSnapshot());
                handler.postDelayed(this, TICK_INTERVAL_MS);
            }
        }
    };

    public static void startSession(
            @NonNull Context context,
            @NonNull String versionId,
            @NonNull String accountName,
            int javaMajor,
            @NonNull String abi,
            @NonNull String rendererName,
            int minRamMb,
            int maxRamMb,
            boolean keepScreenAwake,
            boolean nativeAttached
    ) {
        Intent intent = new Intent(context, GameRuntimeService.class);
        intent.setAction(ACTION_START_SESSION);
        intent.putExtra(EXTRA_VERSION_ID, versionId);
        intent.putExtra(EXTRA_ACCOUNT_NAME, accountName);
        intent.putExtra(EXTRA_JAVA_MAJOR, javaMajor);
        intent.putExtra(EXTRA_ABI, abi);
        intent.putExtra(EXTRA_RENDERER, rendererName);
        intent.putExtra(EXTRA_MIN_RAM_MB, minRamMb);
        intent.putExtra(EXTRA_MAX_RAM_MB, maxRamMb);
        intent.putExtra(EXTRA_KEEP_AWAKE, keepScreenAwake);
        intent.putExtra(EXTRA_NATIVE_ATTACHED, nativeAttached);
        ContextCompat.startForegroundService(context, intent);
    }

    public static void stopSession(@NonNull Context context) {
        Intent intent = new Intent(context, GameRuntimeService.class);
        intent.setAction(ACTION_STOP_GAME);
        try {
            context.startService(intent);
        } catch (IllegalStateException ignored) {
            // App may already be background-restricted when no service is active
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ensureNotificationChannel();
        NexoraApplication app = NexoraApplication.getInstance();
        if (app != null) {
            sessionManager = app.getGameSessionManager();
            sessionManager.addListener(this);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_UPDATE_STATE;

        if (ACTION_STOP_GAME.equals(action)) {
            if (sessionManager != null) {
                sessionManager.requestStop("Stopped from notification");
                sessionManager.markStopped("Minecraft session stopped by user");
            }
            shutdownForegroundAndStop();
            return START_NOT_STICKY;
        }

        if (ACTION_START_SESSION.equals(action) && intent != null && sessionManager != null) {
            String versionId = safeStr(intent.getStringExtra(EXTRA_VERSION_ID), "Unknown");
            String account = safeStr(intent.getStringExtra(EXTRA_ACCOUNT_NAME), "Player");
            int javaMajor = intent.getIntExtra(EXTRA_JAVA_MAJOR, 17);
            String abi = safeStr(intent.getStringExtra(EXTRA_ABI), "arm64-v8a");
            String renderer = safeStr(intent.getStringExtra(EXTRA_RENDERER), "GL4ES");
            int minRam = intent.getIntExtra(EXTRA_MIN_RAM_MB, 512);
            int maxRam = intent.getIntExtra(EXTRA_MAX_RAM_MB, 1024);
            boolean keepAwake = intent.getBooleanExtra(EXTRA_KEEP_AWAKE, true);
            boolean nativeAttached = intent.getBooleanExtra(EXTRA_NATIVE_ATTACHED, false);

            sessionManager.startSession(
                    versionId,
                    account,
                    javaMajor,
                    abi,
                    renderer,
                    minRam,
                    maxRam,
                    nativeAttached,
                    nativeAttached
                            ? "Minecraft Java session active"
                            : "Persistent session slot active — awaiting native libpojavexec.so"
            );
            sessionManager.markRunningForeground(
                    nativeAttached ? "Minecraft running" : "Runtime service active (awaiting native engine)"
            );
            if (keepAwake) {
                acquirePartialWakeLock();
            }
        }

        if (sessionManager != null && sessionManager.isSessionActive()) {
            promoteToForeground(buildNotification(sessionManager.getSnapshot()));
            handler.removeCallbacks(notificationTickRunnable);
            handler.postDelayed(notificationTickRunnable, TICK_INTERVAL_MS);
        } else {
            // Do not linger as an empty foreground service
            shutdownForegroundAndStop();
        }
        return START_NOT_STICKY;
    }

    private void promoteToForeground(Notification notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        foregroundStarted = true;
    }

    private void refreshNotification(GameSessionManager.SessionSnapshot snapshot) {
        if (!foregroundStarted || !snapshot.isActive()) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return;
            }
        }
        try {
            nm.notify(NOTIFICATION_ID, buildNotification(snapshot));
        } catch (Exception ignored) {
            // Guard against OEM notification restrictions
        }
    }

    private Notification buildNotification(GameSessionManager.SessionSnapshot s) {
        int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            pendingFlags |= PendingIntent.FLAG_IMMUTABLE;
        }

        Intent returnIntent = new Intent(this, GameplayActivity.class);
        returnIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        PendingIntent returnPi = PendingIntent.getActivity(this, 101, returnIntent, pendingFlags);

        Intent stopIntent = new Intent(this, GameRuntimeService.class);
        stopIntent.setAction(ACTION_STOP_GAME);
        PendingIntent stopPi = PendingIntent.getService(this, 102, stopIntent, pendingFlags);

        String title = s.isInBackground()
                ? "Minecraft Running (Background)"
                : "Minecraft Running";
        String elapsed = GameSessionManager.formatElapsed(s.getElapsedMs(System.currentTimeMillis()));
        String content = "MC " + safeStr(s.versionId, "?")
                + " · Java " + s.javaMajor
                + " · " + s.maxRamMb + " MB · " + elapsed;
        String bigText = content + "\n" + safeStr(s.statusDetail, "Session preserved in background");

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_comp_cube)
                .setContentTitle(title)
                .setContentText(content)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(bigText))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(returnPi)
                .addAction(0, "Return to Game", returnPi)
                .addAction(0, "Stop Game", stopPi)
                .build();
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Keeps the active Minecraft Java runtime alive while switching apps.");
            channel.setShowBadge(false);
            channel.setSound(null, null);
            channel.enableVibration(false);
            nm.createNotificationChannel(channel);
        }
    }

    private void acquirePartialWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) return;
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm == null) return;
        try {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nexora:game_runtime");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(MAX_WAKELOCK_MS);
        } catch (Exception ignored) {
            wakeLock = null;
        }
    }

    private void releaseWakeLock() {
        if (wakeLock != null) {
            try {
                if (wakeLock.isHeld()) wakeLock.release();
            } catch (Exception ignored) {
                // Safe release
            }
            wakeLock = null;
        }
    }

    private void shutdownForegroundAndStop() {
        handler.removeCallbacks(notificationTickRunnable);
        releaseWakeLock();
        if (foregroundStarted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                //noinspection deprecation
                stopForeground(true);
            }
            foregroundStarted = false;
        }
        stopSelf();
    }

    @Override
    public void onSessionChanged(GameSessionManager.SessionSnapshot snapshot) {
        if (snapshot.isActive()) {
            refreshNotification(snapshot);
        } else if (snapshot.state == GameSessionManager.SessionState.STOPPED
                || snapshot.state == GameSessionManager.SessionState.ERROR) {
            shutdownForegroundAndStop();
        }
    }

    @Override
    public void onMemoryPressure(int level, String advisory) {
        if (sessionManager != null && sessionManager.isSessionActive()) {
            refreshNotification(sessionManager.getSnapshot());
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (sessionManager != null && sessionManager.isSessionActive()) {
            sessionManager.onSystemMemoryTrim(level);
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (sessionManager != null && sessionManager.isSessionActive()) {
            sessionManager.onSystemMemoryTrim(80); // TRIM_MEMORY_COMPLETE
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Keep active game session running when user swipes launcher UI from recents.
        // Only explicit "Stop Game" terminates the session.
        if (sessionManager != null && sessionManager.isSessionActive()) {
            sessionManager.markRunningBackground("Task removed from recents — session preserved");
        }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(notificationTickRunnable);
        releaseWakeLock();
        if (sessionManager != null) {
            sessionManager.removeListener(this);
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private static String safeStr(String value, String fallback) {
        return (value == null || value.trim().isEmpty()) ? fallback : value;
    }
}
