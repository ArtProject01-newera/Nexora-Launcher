package com.nexora.launcher;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.nexora.launcher.content.ContentManager;
import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.runtime.ComponentInstallerManager;
import com.nexora.launcher.runtime.SetupStateStore;
import com.nexora.launcher.ui.AboutFragment;
import com.nexora.launcher.ui.AccountFragment;
import com.nexora.launcher.ui.ComponentInstallerFragment;
import com.nexora.launcher.ui.DashboardFragment;
import com.nexora.launcher.ui.DownloadsFragment;
import com.nexora.launcher.ui.FilesFragment;
import com.nexora.launcher.ui.ModsFragment;
import com.nexora.launcher.ui.SettingsFragment;
import com.nexora.launcher.ui.TasksFragment;
import com.nexora.launcher.ui.VersionsFragment;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Native Android landscape entry Activity hosting vertical sidebar navigation across:
 * Home, Installer, Versions, Accounts, Mods, Resource Packs, Shaders, Downloads, Tasks, Settings, Files, and About.
 *
 * On startup, ALWAYS validates actual component files, receipts, and ELF ABI headers on disk:
 * - COMPLETED_VALID: unlocks sidebar and opens Home immediately.
 * - NEEDS_SETUP: locks main navigation and routes straight to First-Time Component Setup.
 * - NEEDS_REPAIR: locks main navigation and routes straight to Repair Components (preserving valid items).
 */
public class MainActivity extends AppCompatActivity {

    private static final String STATE_ACTIVE_SIDEBAR = "active_sidebar_id";
    private static final String STATE_SETUP_GATE_LOCKED = "setup_gate_locked";

    private final Map<Integer, TextView> sidebarItems = new LinkedHashMap<>();
    private int activeSidebarId = R.id.side_home;
    private boolean setupGateLocked = false;
    private SetupStateStore setupStateStore;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        applyAppearanceSettings();
        setupStateStore = new SetupStateStore(this);

        TextView txtVersion = findViewById(R.id.txt_sidebar_version);
        if (txtVersion != null) {
            txtVersion.setText("v" + BuildConfig.VERSION_NAME);
        }

        registerSidebarItem(R.id.side_installer, new Runnable() {
            @Override public void run() {
                String mode = setupGateLocked
                        ? ComponentInstallerFragment.MODE_SETUP
                        : ComponentInstallerFragment.MODE_MANAGE;
                switchTo(R.id.side_installer, ComponentInstallerFragment.newInstance(mode));
            }
        });
        registerSidebarItem(R.id.side_home, new Runnable() {
            @Override public void run() { switchToGuarded(R.id.side_home, new DashboardFragment()); }
        });
        registerSidebarItem(R.id.side_versions, new Runnable() {
            @Override public void run() { switchToGuarded(R.id.side_versions, new VersionsFragment()); }
        });
        registerSidebarItem(R.id.side_accounts, new Runnable() {
            @Override public void run() { switchToGuarded(R.id.side_accounts, new AccountFragment()); }
        });
        registerSidebarItem(R.id.side_mods, new Runnable() {
            @Override public void run() { openContentCategory(ContentManager.Category.MOD); }
        });
        registerSidebarItem(R.id.side_resourcepacks, new Runnable() {
            @Override public void run() { openContentCategory(ContentManager.Category.RESOURCE_PACK); }
        });
        registerSidebarItem(R.id.side_shaders, new Runnable() {
            @Override public void run() { openContentCategory(ContentManager.Category.SHADER_PACK); }
        });
        registerSidebarItem(R.id.side_downloads, new Runnable() {
            @Override public void run() { switchToGuarded(R.id.side_downloads, new DownloadsFragment()); }
        });
        registerSidebarItem(R.id.side_tasks, new Runnable() {
            @Override public void run() { switchToGuarded(R.id.side_tasks, new TasksFragment()); }
        });
        registerSidebarItem(R.id.side_settings, new Runnable() {
            @Override public void run() { switchToGuarded(R.id.side_settings, new SettingsFragment()); }
        });
        registerSidebarItem(R.id.side_files, new Runnable() {
            @Override public void run() { switchToGuarded(R.id.side_files, new FilesFragment()); }
        });
        registerSidebarItem(R.id.side_about, new Runnable() {
            @Override public void run() { switchToGuarded(R.id.side_about, new AboutFragment()); }
        });

        View versionCard = findViewById(R.id.sidebar_version_card);
        if (versionCard != null) {
            versionCard.setOnClickListener(v -> {
                if (!setupGateLocked) {
                    switchTo(R.id.side_about, new AboutFragment());
                }
            });
        }

        if (savedInstanceState == null) {
            evaluateStartupGate();
        } else {
            activeSidebarId = savedInstanceState.getInt(STATE_ACTIVE_SIDEBAR, R.id.side_installer);
            setupGateLocked = savedInstanceState.getBoolean(STATE_SETUP_GATE_LOCKED, false);
            applySetupGateUi();
            updateSidebarStyles();
        }
    }

    private void evaluateStartupGate() {
        // Lock navigation briefly until real disk validation finishes
        setupGateLocked = true;
        applySetupGateUi();

        NexoraApplication.getInstance().getIoExecutor().execute(new Runnable() {
            @Override
            public void run() {
                final ComponentInstallerManager manager = new ComponentInstallerManager(MainActivity.this);
                final ComponentInstallerManager.SetupEvaluation eval = manager.evaluateSetupState(setupStateStore);

                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        if (eval.setupStatus == ComponentInstallerManager.SetupStatus.COMPLETED_VALID) {
                            setupGateLocked = false;
                            applySetupGateUi();
                            switchTo(R.id.side_home, new DashboardFragment());
                        } else if (eval.setupStatus == ComponentInstallerManager.SetupStatus.NEEDS_REPAIR) {
                            setupGateLocked = true;
                            applySetupGateUi();
                            switchTo(R.id.side_installer, ComponentInstallerFragment.newInstance(ComponentInstallerFragment.MODE_REPAIR));
                        } else {
                            setupGateLocked = true;
                            applySetupGateUi();
                            switchTo(R.id.side_installer, ComponentInstallerFragment.newInstance(ComponentInstallerFragment.MODE_SETUP));
                        }
                    }
                });
            }
        });
    }

    /**
     * Unlocks the full launcher UI ONLY when all mandatory components are verified valid on disk
     * and the permanent setup receipt has been written.
     */
    public void completeSetupAndOpenHome() {
        NexoraApplication.getInstance().getIoExecutor().execute(new Runnable() {
            @Override
            public void run() {
                final ComponentInstallerManager manager = new ComponentInstallerManager(MainActivity.this);
                final ComponentInstallerManager.SetupEvaluation eval = manager.evaluateSetupState(setupStateStore);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        if (eval.allMandatoryValid && eval.setupStatus == ComponentInstallerManager.SetupStatus.COMPLETED_VALID) {
                            setupGateLocked = false;
                            applySetupGateUi();
                            switchTo(R.id.side_home, new DashboardFragment());
                        } else {
                            setupGateLocked = true;
                            applySetupGateUi();
                            String mode = eval.setupStatus == ComponentInstallerManager.SetupStatus.NEEDS_REPAIR
                                    ? ComponentInstallerFragment.MODE_REPAIR
                                    : ComponentInstallerFragment.MODE_SETUP;
                            switchTo(R.id.side_installer, ComponentInstallerFragment.newInstance(mode));
                        }
                    }
                });
            }
        });
    }

    public boolean isSetupGateLocked() {
        return setupGateLocked;
    }

    private void applySetupGateUi() {
        for (Map.Entry<Integer, TextView> entry : sidebarItems.entrySet()) {
            boolean isInstaller = entry.getKey() == R.id.side_installer;
            TextView tv = entry.getValue();
            boolean enabled = !setupGateLocked || isInstaller;
            tv.setEnabled(enabled);
            tv.setAlpha(enabled ? 1.0f : 0.36f);
        }
        View versionCard = findViewById(R.id.sidebar_version_card);
        if (versionCard != null) {
            versionCard.setEnabled(!setupGateLocked);
            versionCard.setAlpha(setupGateLocked ? 0.45f : 1.0f);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_ACTIVE_SIDEBAR, activeSidebarId);
        outState.putBoolean(STATE_SETUP_GATE_LOCKED, setupGateLocked);
    }

    private void registerSidebarItem(int viewId, Runnable action) {
        TextView tv = findViewById(viewId);
        if (tv != null) {
            sidebarItems.put(viewId, tv);
            tv.setOnClickListener(v -> action.run());
        }
    }

    public void applyAppearanceSettings() {
        LaunchConfig cfg = LaunchConfig.loadOrDefault(this, null);
        View root = findViewById(android.R.id.content);
        boolean amoled = "midnight_amoled".equals(cfg.uiThemeMode);
        if (root != null) {
            root.setBackgroundColor(ContextCompat.getColor(this,
                    amoled ? R.color.nexora_bg_amoled : R.color.nexora_bg_canvas));
        }
        View sidebar = findViewById(R.id.sidebar_container);
        if (sidebar != null) {
            sidebar.setBackgroundColor(ContextCompat.getColor(this,
                    amoled ? R.color.nexora_bg_amoled : R.color.nexora_bg_sidebar));
        }
    }

    private void switchToGuarded(int sidebarId, Fragment fragment) {
        if (setupGateLocked) {
            return;
        }
        switchTo(sidebarId, fragment);
    }

    private void switchTo(int sidebarId, Fragment fragment) {
        activeSidebarId = sidebarId;
        updateSidebarStyles();
        LaunchConfig cfg = LaunchConfig.loadOrDefault(this, null);
        androidx.fragment.app.FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        if (cfg.uiAnimationsEnabled) {
            tx.setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out);
        }
        tx.replace(R.id.fragment_container, fragment).commitAllowingStateLoss();
    }

    private void updateSidebarStyles() {
        int activeText = ContextCompat.getColor(this, android.R.color.white);
        int idleText = ContextCompat.getColor(this, R.color.nexora_text_secondary);
        for (Map.Entry<Integer, TextView> entry : sidebarItems.entrySet()) {
            boolean active = entry.getKey() == activeSidebarId;
            TextView tv = entry.getValue();
            tv.setBackgroundResource(active ? R.drawable.bg_sidebar_item_active : 0);
            tv.setTextColor(active ? activeText : idleText);
        }
    }

    /** Preserves compatibility with existing DashboardFragment navigation calls. */
    public void navigateToTab(int menuItemId) {
        if (setupGateLocked) return;
        if (menuItemId == R.id.nav_dashboard) switchTo(R.id.side_home, new DashboardFragment());
        else if (menuItemId == R.id.nav_versions) switchTo(R.id.side_versions, new VersionsFragment());
        else if (menuItemId == R.id.nav_account) switchTo(R.id.side_accounts, new AccountFragment());
        else if (menuItemId == R.id.nav_settings) switchTo(R.id.side_settings, new SettingsFragment());
        else if (menuItemId == R.id.nav_files) switchTo(R.id.side_files, new FilesFragment());
    }

    public void openModsScreen() {
        openContentCategory(ContentManager.Category.MOD);
    }

    public void openContentCategory(ContentManager.Category category) {
        if (setupGateLocked) return;
        int targetId = R.id.side_mods;
        if (category == ContentManager.Category.RESOURCE_PACK) targetId = R.id.side_resourcepacks;
        else if (category == ContentManager.Category.SHADER_PACK) targetId = R.id.side_shaders;
        switchTo(targetId, ModsFragment.newInstance(category));
    }

    public void openInstallerScreen() {
        String mode = setupGateLocked
                ? ComponentInstallerFragment.MODE_SETUP
                : ComponentInstallerFragment.MODE_MANAGE;
        switchTo(R.id.side_installer, ComponentInstallerFragment.newInstance(mode));
    }

    public void openRepairInstallerScreen() {
        String mode = setupGateLocked
                ? ComponentInstallerFragment.MODE_SETUP
                : ComponentInstallerFragment.MODE_REPAIR;
        switchTo(R.id.side_installer, ComponentInstallerFragment.newInstance(mode));
    }

    public void openTasksScreen() {
        if (setupGateLocked) return;
        switchTo(R.id.side_tasks, new TasksFragment());
    }

    public void openAboutScreen() {
        if (setupGateLocked) return;
        switchTo(R.id.side_about, new AboutFragment());
    }
}
