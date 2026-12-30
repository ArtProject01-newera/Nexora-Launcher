package com.nexora.launcher;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.appcompat.app.AppCompatActivity;

/**
 * Lightweight landscape splash / loading screen presenting the official NEXORA Launcher logo.
 */
public class SplashActivity extends AppCompatActivity {

    private static final long SPLASH_DELAY_MS = 900L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable launchMain = () -> {
        if (isFinishing() || isDestroyed()) return;
        Class<?> target = MainActivity.class;
        try {
            target = Class.forName("com.nexora.launcher.compose.NexoraComposeActivity");
        } catch (ClassNotFoundException ignored) {
            // Fallback only if built with legacy Groovy script excluding Kotlin/Compose sources
        }
        startActivity(new Intent(SplashActivity.this, target));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        handler.postDelayed(launchMain, SPLASH_DELAY_MS);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(launchMain);
        super.onDestroy();
    }
}
