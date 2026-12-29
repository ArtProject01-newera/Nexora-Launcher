package com.nexora.launcher;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.nexora.launcher.ui.AccountFragment;
import com.nexora.launcher.ui.DashboardFragment;
import com.nexora.launcher.ui.FilesFragment;
import com.nexora.launcher.ui.SettingsFragment;
import com.nexora.launcher.ui.VersionsFragment;

/**
 * Native Android entry Activity hosting real Fragment navigation across:
 * Dashboard, Versions, Account, Settings, and Files.
 */
public class MainActivity extends AppCompatActivity {

    private BottomNavigationView bottomNav;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bottomNav = findViewById(R.id.bottom_navigation);
        bottomNav.setOnItemSelectedListener(item -> {
            Fragment target = createFragmentForMenuId(item.getItemId());
            if (target == null) return false;
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.fragment_container, target)
                    .commit();
            return true;
        });

        if (savedInstanceState == null) {
            bottomNav.setSelectedItemId(R.id.nav_dashboard);
        }
    }

    public void navigateToTab(int menuItemId) {
        if (bottomNav != null) {
            bottomNav.setSelectedItemId(menuItemId);
        }
    }

    public void openModsScreen() {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragment_container, new com.nexora.launcher.ui.ModsFragment())
                .addToBackStack("mods")
                .commit();
    }

    private Fragment createFragmentForMenuId(int id) {
        if (id == R.id.nav_dashboard) return new DashboardFragment();
        if (id == R.id.nav_versions) return new VersionsFragment();
        if (id == R.id.nav_account) return new AccountFragment();
        if (id == R.id.nav_settings) return new SettingsFragment();
        if (id == R.id.nav_files) return new FilesFragment();
        return null;
    }
}
