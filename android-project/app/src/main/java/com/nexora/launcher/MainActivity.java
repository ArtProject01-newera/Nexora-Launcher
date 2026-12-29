package com.nexora.launcher;

import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import android.view.View;

import com.nexora.launcher.content.ContentManager;
import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.ui.AboutFragment;
import com.nexora.launcher.ui.AccountFragment;
import com.nexora.launcher.ui.ComponentInstallerFragment;
import com.nexora.launcher.ui.DashboardFragment;
import com.nexora.launcher.ui.DownloadsFragment;
import com.nexora.launcher.ui.FilesFragment;
import com.nexora.launcher.ui.ModsFragment;
import com.nexora.launcher.ui.SettingsFragment;
import com.nexora.launcher.ui.VersionsFragment;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Native Android landscape entry Activity hosting vertical sidebar navigation across:
 * Home, Versions, Accounts, Mods, Resource Packs, Shaders, Downloads, Settings, Files, and About.
 */
public class MainActivity extends AppCompatActivity {

    private final Map<Integer, TextView> sidebarItems = new LinkedHashMap<>();
    private int activeSidebarId = R.id.side_home;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        applyAppearanceSettings();

        TextView txtVersion = findViewById(R.id.txt_sidebar_version);
        if (txtVersion != null) {
            txtVersion.setText("v" + BuildConfig.VERSION_NAME);
        }

        registerSidebarItem(R.id.side_installer, new Runnable() {
            @Override public void run() { switchTo(R.id.side_installer, new ComponentInstallerFragment()); }
        });
        registerSidebarItem(R.id.side_home, new Runnable() {
            @Override public void run() { switchTo(R.id.side_home, new DashboardFragment()); }
        });
        registerSidebarItem(R.id.side_versions, new Runnable() {
            @Override public void run() { switchTo(R.id.side_versions, new VersionsFragment()); }
        });
        registerSidebarItem(R.id.side_accounts, new Runnable() {
            @Override public void run() { switchTo(R.id.side_accounts, new AccountFragment()); }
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
            @Override public void run() { switchTo(R.id.side_downloads, new DownloadsFragment()); }
        });
        registerSidebarItem(R.id.side_settings, new Runnable() {
            @Override public void run() { switchTo(R.id.side_settings, new SettingsFragment()); }
        });
        registerSidebarItem(R.id.side_files, new Runnable() {
            @Override public void run() { switchTo(R.id.side_files, new FilesFragment()); }
        });
        registerSidebarItem(R.id.side_about, new Runnable() {
            @Override public void run() { switchTo(R.id.side_about, new AboutFragment()); }
        });

        findViewById(R.id.sidebar_version_card).setOnClickListener(v ->
                switchTo(R.id.side_about, new AboutFragment())
        );

        if (savedInstanceState == null) {
            switchTo(R.id.side_home, new DashboardFragment());
        } else {
            activeSidebarId = savedInstanceState.getInt("active_sidebar_id", R.id.side_home);
            updateSidebarStyles();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("active_sidebar_id", activeSidebarId);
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

    private void switchTo(int sidebarId, Fragment fragment) {
        activeSidebarId = sidebarId;
        updateSidebarStyles();
        LaunchConfig cfg = LaunchConfig.loadOrDefault(this, null);
        androidx.fragment.app.FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        if (cfg.uiAnimationsEnabled) {
            tx.setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out);
        }
        tx.replace(R.id.fragment_container, fragment).commit();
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
        int targetId = R.id.side_mods;
        if (category == ContentManager.Category.RESOURCE_PACK) targetId = R.id.side_resourcepacks;
        else if (category == ContentManager.Category.SHADER_PACK) targetId = R.id.side_shaders;
        switchTo(targetId, ModsFragment.newInstance(category));
    }

    public void openInstallerScreen() {
        switchTo(R.id.side_installer, new ComponentInstallerFragment());
    }

    public void openAboutScreen() {
        switchTo(R.id.side_about, new AboutFragment());
    }
}
