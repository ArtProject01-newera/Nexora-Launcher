package com.nexora.launcher.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.switchmaterial.SwitchMaterial;
import com.nexora.launcher.BuildConfig;
import com.nexora.launcher.MainActivity;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.content.ContentManager;
import com.nexora.launcher.controls.ControlEditorActivity;
import com.nexora.launcher.controls.ControlLayoutManager;
import com.nexora.launcher.controls.GameplayActivity;
import com.nexora.launcher.engine.EngineRegistry;
import com.nexora.launcher.engine.OpenAlAudioConfigurator;
import com.nexora.launcher.engine.PojavCompatibleEngineProvider;
import com.nexora.launcher.engine.RendererProfileManager;
import com.nexora.launcher.files.MinecraftFileManager;
import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.launch.LwjglBridge;
import com.nexora.launcher.runtime.AbiDetector;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.nexora.launcher.runtime.DeviceHardwareInspector;
import com.nexora.launcher.runtime.JarExecutor;
import com.nexora.launcher.runtime.JavaRuntimeManager;
import com.nexora.launcher.runtime.RuntimeArchiveUtils;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * NEXORA Settings screen inspired by Zalith Launcher 2 with dark navy & purple neon styling.
 * Features 12 dedicated categories, responsive portrait/landscape/tablet layouts, live search,
 * dropdown/slider/checkbox/toggle/dialog controls, strict device compatibility checks,
 * 3 GB RAM tuning, and direct persistence into LaunchConfig (schema v3) & ControlLayoutManager.
 */
public class SettingsFragment extends Fragment {

    private enum Category {
        GENERAL("General", "General", "Configure launcher language, launch behavior, low-RAM profile, and backups.", R.drawable.ic_set_general),
        JAVA("Java & Runtime", "Java & Runtime", "Manage Java runtimes for Minecraft with ABI compatibility checks.", R.drawable.ic_set_java),
        MEMORY("Memory", "Memory", "Tune JVM minimum/maximum heap, GC presets, and 3 GB RAM safety limits.", R.drawable.ic_set_memory),
        RENDERER("Renderer", "Renderer", "Select compatible OpenGL backends and inspect GPU capabilities.", R.drawable.ic_set_renderer),
        VIDEO("Video & Graphics", "Video & Graphics", "Control graphics preset, resolution scale, FPS limit, VSync, and distances.", R.drawable.ic_set_video),
        CONTROLS("Controls", "Controls", "Customize touch layout, joystick, mouse/scroll sensitivity, and keyboard.", R.drawable.ic_set_controls),
        GAMEPAD("Gamepad", "Gamepad", "Configure external controller mapping, deadzone, sensitivity, and vibration.", R.drawable.ic_set_gamepad),
        AUDIO("Audio", "Audio", "Tune OpenAL Soft backend, buffer size, and Minecraft master volume.", R.drawable.ic_set_audio),
        STORAGE("Storage & Files", "Storage & Files", "Inspect Minecraft folders, scan storage usage, clean cache, and manage content.", R.drawable.ic_set_storage),
        ADVANCED("Advanced", "Advanced", "Edit JVM flags, validated env vars, diagnostics, crash logs, and backups.", R.drawable.ic_set_advanced),
        APPEARANCE("Appearance", "Appearance", "Customize theme mode, neon accent style, density, animations, and font scale.", R.drawable.ic_set_appearance),
        ABOUT("About & Updates", "About & Updates", "View app version, build ABI, diagnostics, hardware info, and licenses.", R.drawable.ic_set_about);

        final String shortLabel;
        final String title;
        final String subtitle;
        final int iconRes;

        Category(String shortLabel, String title, String subtitle, int iconRes) {
            this.shortLabel = shortLabel;
            this.title = title;
            this.subtitle = subtitle;
            this.iconRes = iconRes;
        }
    }

    private interface ItemBinder {
        View bind(LayoutInflater inflater, ViewGroup parent, boolean showCategoryTag, String categoryLabel);
    }

    private static class SettingEntry {
        final Category category;
        final String sectionTitle;
        final String searchText;
        final ItemBinder binder;

        SettingEntry(Category category, String sectionTitle, String searchText, ItemBinder binder) {
            this.category = category;
            this.sectionTitle = sectionTitle;
            this.searchText = searchText.toLowerCase(Locale.US);
            this.binder = binder;
        }
    }

    private static class TableRowData {
        final int iconRes;
        final String col1;
        final String col2;
        final String statusText;
        final boolean statusOk;
        final View.OnClickListener actionListener;

        TableRowData(int iconRes, String col1, String col2, String statusText, boolean statusOk, View.OnClickListener actionListener) {
            this.iconRes = iconRes;
            this.col1 = col1;
            this.col2 = col2;
            this.statusText = statusText;
            this.statusOk = statusOk;
            this.actionListener = actionListener;
        }
    }

    private static final String STATE_CATEGORY = "settings_active_cat";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<View> sidebarCatViews = new ArrayList<>();
    private final List<TextView> compactCatViews = new ArrayList<>();

    private LaunchConfig config;
    private JavaRuntimeManager runtimeManager;
    private ControlLayoutManager controlLayoutManager;
    private ControlLayoutManager.ControlLayout controlLayout;
    private MinecraftFileManager fileManager;
    private DeviceHardwareInspector.HardwareSnapshot hw;
    private LaunchConfig.RamRecommendation ramRec;

    private Category activeCategory = Category.JAVA;
    private String searchQuery = "";

    // Async storage cache
    private boolean storageScanning = false;
    private long storageGameBytes = -1L;
    private long storageRuntimesBytes = -1L;
    private long storageCacheBytes = -1L;
    private long storageTempPartBytes = -1L;

    // Async EGL GPU driver probe cache (never runs on UI thread)
    private boolean gpuProbeStarted = false;
    private DeviceHardwareInspector.GpuDriverProbe cachedGpuProbe = null;

    // Shared views across layout/, layout-land/, layout-sw600dp/
    private View settingsRoot;
    private LinearLayout sidebarPane;
    private HorizontalScrollView compactHeader;
    private LinearLayout containerCategories;
    private LinearLayout containerCategoriesCompact;
    private LinearLayout containerItems;
    private LinearLayout containerFooter;
    private ScrollView scrollList;
    private EditText editSearch;
    private TextView btnClearSearch;
    private ImageView imgCatIcon;
    private TextView txtCatTitle;
    private TextView txtCatDesc;
    private TextView txtSavedPill;
    private final Runnable hidePillRunnable = () -> {
        if (txtSavedPill != null) {
            txtSavedPill.setVisibility(View.GONE);
        }
    };
    private TextView txtHeaderHwPill;
    private TextView txtSidebarHwRam;

    // Pending runtime selection for Execute JAR flow
    private String pendingJarRuntimeId;
    private AlertDialog activeProgressDialog;
    private TextView activeProgressText;

    private final ActivityResultLauncher<String[]> pickZipLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    importRuntimeFromUri(uri, "zip");
                }
            });

    private final ActivityResultLauncher<String[]> pickTarXzLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    importRuntimeFromUri(uri, "tar.xz");
                }
            });

    private final ActivityResultLauncher<Uri> pickFolderLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
                if (uri != null) {
                    importRuntimeFromUri(uri, "folder");
                }
            });

    private final ActivityResultLauncher<String[]> pickJarLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    handlePickedJarUri(uri);
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        if (savedInstanceState != null) {
            String savedCat = savedInstanceState.getString(STATE_CATEGORY);
            if (savedCat != null) {
                try {
                    activeCategory = Category.valueOf(savedCat);
                } catch (IllegalArgumentException ignored) {
                    activeCategory = Category.GENERAL;
                }
            }
        } else {
            activeCategory = Category.GENERAL;
        }

        Context ctx = requireContext();
        fileManager = NexoraApplication.getInstance().getFileManager();
        runtimeManager = new JavaRuntimeManager(ctx);
        controlLayoutManager = new ControlLayoutManager(fileManager);
        controlLayout = controlLayoutManager.loadOrDefault();
        hw = DeviceHardwareInspector.inspect(ctx);
        config = LaunchConfig.loadOrDefault(ctx, NexoraSessionState.get().getSelectedVersionId());
        ramRec = LaunchConfig.recommendRamForDevice(hw.totalRamMb, hw.primaryAbi, config.lowRamMode);

        bindViews(view);
        applyThemeToRoot();
        populateHardwareHeader();
        buildCategoryNavigation();
        setupSearch();
        renderActiveView();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_CATEGORY, activeCategory.name());
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isAdded() && controlLayoutManager != null) {
            controlLayout = controlLayoutManager.loadOrDefault();
            if (activeCategory == Category.CONTROLS || activeCategory == Category.GAMEPAD || !searchQuery.isEmpty()) {
                renderActiveView();
            }
        }
    }

    @Override
    public void onDestroyView() {
        mainHandler.removeCallbacks(hidePillRunnable);
        dismissProgressDialog();
        super.onDestroyView();
    }

    private void bindViews(View root) {
        settingsRoot = root.findViewById(R.id.settings_root);
        sidebarPane = root.findViewById(R.id.settings_sidebar_pane);
        compactHeader = root.findViewById(R.id.settings_compact_header);
        containerCategories = root.findViewById(R.id.container_categories);
        containerCategoriesCompact = root.findViewById(R.id.container_categories_compact);
        containerItems = root.findViewById(R.id.container_settings_items);
        containerFooter = root.findViewById(R.id.container_settings_footer);
        scrollList = root.findViewById(R.id.scroll_settings_list);
        editSearch = root.findViewById(R.id.edit_settings_search);
        btnClearSearch = root.findViewById(R.id.btn_clear_search);
        imgCatIcon = root.findViewById(R.id.img_settings_cat_icon);
        txtCatTitle = root.findViewById(R.id.txt_settings_cat_title);
        txtCatDesc = root.findViewById(R.id.txt_settings_cat_desc);
        txtSavedPill = root.findViewById(R.id.txt_settings_saved_pill);
        txtHeaderHwPill = root.findViewById(R.id.txt_header_hw_pill);
        txtSidebarHwRam = root.findViewById(R.id.txt_sidebar_hw_ram);
    }

    private void applyThemeToRoot() {
        if (!isAdded() || settingsRoot == null) return;
        boolean amoled = "midnight_amoled".equals(config.uiThemeMode);
        settingsRoot.setBackgroundColor(ContextCompat.getColor(
                requireContext(),
                amoled ? R.color.nexora_bg_amoled : R.color.nexora_bg_canvas
        ));
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).applyAppearanceSettings();
        }
    }

    private int getAccentColor() {
        Context ctx = requireContext();
        if ("cyan_pulse".equals(config.uiAccentStyle)) {
            return ContextCompat.getColor(ctx, R.color.nexora_cyan_accent);
        }
        if ("violet_soft".equals(config.uiAccentStyle)) {
            return ContextCompat.getColor(ctx, R.color.nexora_accent_glow);
        }
        return ContextCompat.getColor(ctx, R.color.nexora_accent_bright);
    }

    private void populateHardwareHeader() {
        String archLabel = hw.is64Bit ? "ARM64" : "ARMv7";
        if (hw.primaryAbi != null && hw.primaryAbi.contains("x86")) {
            archLabel = hw.primaryAbi;
        }
        if (txtHeaderHwPill != null) {
            txtHeaderHwPill.setText(archLabel + " | Android " + hw.androidRelease);
        }
        if (txtSidebarHwRam != null) {
            String ramText = hw.totalRamMb > 0
                    ? ("RAM " + hw.totalRamMb + " MB" + (hw.isLowRamDevice ? " · 3GB Opt" : ""))
                    : "RAM unknown";
            txtSidebarHwRam.setText(ramText);
        }
    }

    private void buildCategoryNavigation() {
        if (containerCategories != null) containerCategories.removeAllViews();
        if (containerCategoriesCompact != null) containerCategoriesCompact.removeAllViews();
        sidebarCatViews.clear();
        compactCatViews.clear();

        LayoutInflater inflater = LayoutInflater.from(requireContext());
        Category[] cats = Category.values();
        int padH = dp(12);
        int padV = dp(7);

        for (final Category cat : cats) {
            if (containerCategories != null) {
                View row = inflater.inflate(R.layout.item_settings_category, containerCategories, false);
                ImageView icon = row.findViewById(R.id.img_cat_icon);
                TextView label = row.findViewById(R.id.txt_cat_label);
                icon.setImageResource(cat.iconRes);
                label.setText(cat.shortLabel);
                row.setOnClickListener(v -> selectCategory(cat));
                containerCategories.addView(row);
                sidebarCatViews.add(row);
            }

            if (containerCategoriesCompact != null) {
                TextView chip = new TextView(requireContext());
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
                lp.setMarginEnd(dp(6));
                chip.setLayoutParams(lp);
                chip.setPadding(padH, padV, padH, padV);
                chip.setText(cat.shortLabel);
                chip.setTextSize(11.5f);
                chip.setGravity(Gravity.CENTER);
                chip.setOnClickListener(v -> selectCategory(cat));
                containerCategoriesCompact.addView(chip);
                compactCatViews.add(chip);
            }
        }
        updateCategorySelectionStyles();
    }

    private void selectCategory(Category cat) {
        activeCategory = cat;
        if (!searchQuery.isEmpty()) {
            searchQuery = "";
            if (editSearch != null) editSearch.setText("");
            if (btnClearSearch != null) btnClearSearch.setVisibility(View.GONE);
        }
        updateCategorySelectionStyles();
        if (cat == Category.STORAGE && storageGameBytes < 0L && !storageScanning) {
            startAsyncStorageScan();
        }
        renderActiveView();
        if (scrollList != null) {
            scrollList.scrollTo(0, 0);
        }
    }

    private void updateCategorySelectionStyles() {
        if (!isAdded()) return;
        Context ctx = requireContext();
        int activeText = ContextCompat.getColor(ctx, android.R.color.white);
        int idleText = ContextCompat.getColor(ctx, R.color.nexora_text_secondary);
        int accent = getAccentColor();
        Category[] cats = Category.values();

        for (int i = 0; i < cats.length; i++) {
            boolean isActive = searchQuery.isEmpty() && cats[i] == activeCategory;

            if (i < sidebarCatViews.size()) {
                View row = sidebarCatViews.get(i);
                row.setBackgroundResource(isActive ? R.drawable.bg_settings_cat_active : 0);
                ImageView icon = row.findViewById(R.id.img_cat_icon);
                TextView label = row.findViewById(R.id.txt_cat_label);
                ImageView chevron = row.findViewById(R.id.img_cat_chevron);
                label.setTextColor(isActive ? activeText : idleText);
                label.setTypeface(null, isActive ? Typeface.BOLD : Typeface.NORMAL);
                ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(isActive ? activeText : idleText));
                if (chevron != null) {
                    ImageViewCompat.setImageTintList(chevron, ColorStateList.valueOf(isActive ? activeText : idleText));
                    chevron.setAlpha(isActive ? 1.0f : 0.45f);
                }
            }

            if (i < compactCatViews.size()) {
                TextView chip = compactCatViews.get(i);
                chip.setBackgroundResource(isActive ? R.drawable.bg_settings_cat_active : R.drawable.bg_settings_badge);
                chip.setTextColor(isActive ? activeText : idleText);
                chip.setTypeface(null, isActive ? Typeface.BOLD : Typeface.NORMAL);
            }
        }
        if (imgCatIcon != null) {
            ImageViewCompat.setImageTintList(imgCatIcon, ColorStateList.valueOf(accent));
        }
    }

    private void setupSearch() {
        if (editSearch == null) return;
        editSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                String next = s != null ? s.toString().trim() : "";
                if (next.equals(searchQuery)) return;
                searchQuery = next;
                if (btnClearSearch != null) {
                    btnClearSearch.setVisibility(next.isEmpty() ? View.GONE : View.VISIBLE);
                }
                updateCategorySelectionStyles();
                renderActiveView();
            }
        });
        if (btnClearSearch != null) {
            btnClearSearch.setOnClickListener(v -> {
                editSearch.setText("");
                searchQuery = "";
                btnClearSearch.setVisibility(View.GONE);
                updateCategorySelectionStyles();
                renderActiveView();
            });
        }
    }

    private void renderActiveView() {
        if (!isAdded() || containerItems == null) return;
        containerItems.removeAllViews();
        if (containerFooter != null) containerFooter.removeAllViews();

        LayoutInflater inflater = LayoutInflater.from(requireContext());
        List<SettingEntry> all = buildAllEntries();
        boolean searching = !searchQuery.isEmpty();

        if (searching) {
            if (imgCatIcon != null) imgCatIcon.setImageResource(R.drawable.ic_set_search);
            txtCatTitle.setText("Search Results");
            txtCatDesc.setText("Matching settings for \"" + searchQuery + "\"");
            String needle = searchQuery.toLowerCase(Locale.US);
            int matches = 0;
            for (SettingEntry entry : all) {
                if (entry.searchText.contains(needle)
                        || entry.category.title.toLowerCase(Locale.US).contains(needle)
                        || entry.category.shortLabel.toLowerCase(Locale.US).contains(needle)) {
                    containerItems.addView(entry.binder.bind(inflater, containerItems, true, entry.category.shortLabel));
                    matches++;
                }
            }
            if (matches == 0) {
                TextView empty = new TextView(requireContext());
                empty.setPadding(dp(20), dp(36), dp(20), dp(36));
                empty.setText("No settings match \"" + searchQuery + "\".");
                empty.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary));
                empty.setTextSize(13f * config.uiFontScale);
                empty.setGravity(Gravity.CENTER);
                containerItems.addView(empty);
            }
            return;
        }

        if (imgCatIcon != null) {
            imgCatIcon.setImageResource(activeCategory.iconRes);
            ImageViewCompat.setImageTintList(imgCatIcon, ColorStateList.valueOf(getAccentColor()));
        }
        txtCatTitle.setText(activeCategory.title);
        txtCatDesc.setText(activeCategory.subtitle);

        String lastSection = null;
        for (SettingEntry entry : all) {
            if (entry.category != activeCategory) continue;
            if (entry.sectionTitle != null && !entry.sectionTitle.equals(lastSection)) {
                lastSection = entry.sectionTitle;
                View sec = inflater.inflate(R.layout.item_settings_section, containerItems, false);
                TextView secTitle = sec.findViewById(R.id.txt_section_title);
                secTitle.setText(lastSection);
                secTitle.setTextColor(getAccentColor());
                containerItems.addView(sec);
            }
            containerItems.addView(entry.binder.bind(inflater, containerItems, false, entry.category.shortLabel));
        }

        // Render Launch Configuration inline JVM footer card on Java & Runtime and Advanced pages
        if (containerFooter != null && (activeCategory == Category.JAVA || activeCategory == Category.ADVANCED)) {
            bindLaunchConfigFooter(inflater, containerFooter);
        }
    }

    private void bindLaunchConfigFooter(LayoutInflater inflater, ViewGroup parent) {
        View card = inflater.inflate(R.layout.item_settings_jvm_footer, parent, false);
        EditText editJvm = card.findViewById(R.id.edit_inline_jvm_args);
        View btnSave = card.findViewById(R.id.btn_inline_save_jvm);
        View btnReset = card.findViewById(R.id.btn_inline_reset_defaults);

        editJvm.setText(config.customJvmArgs);
        Runnable saveAction = () -> {
            config.customJvmArgs = LaunchConfig.sanitizeJvmArgs(editJvm.getText().toString());
            persistConfig("JVM args saved");
        };
        btnSave.setOnClickListener(v -> saveAction.run());
        editJvm.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                saveAction.run();
                return true;
            }
            return false;
        });
        btnReset.setOnClickListener(v -> confirmResetSettings());
        parent.addView(card);
    }

    private void persistConfig(@Nullable String customPill) {
        if (!isAdded()) return;
        config.save(requireContext());
        NexoraApplication.getInstance().getCrashCollector().setCaptureEnabled(config.captureCrashReports);
        showSavedPill(customPill != null ? customPill : "Saved", R.color.nexora_ok);
    }

    private void persistControlLayout() {
        try {
            controlLayoutManager.save(controlLayout);
            showSavedPill("Controls saved", R.color.nexora_ok);
        } catch (IOException e) {
            showSavedPill("Save failed", R.color.nexora_danger);
        }
    }

    private void showSavedPill(String text, int colorRes) {
        if (txtSavedPill == null || !isAdded()) return;
        mainHandler.removeCallbacks(hidePillRunnable);
        txtSavedPill.setText(text);
        txtSavedPill.setTextColor(ContextCompat.getColor(requireContext(), colorRes));
        txtSavedPill.setVisibility(View.VISIBLE);
        mainHandler.postDelayed(hidePillRunnable, 2200L);
    }

    // ------------------------------------------------------------------
    // All 12 Categories
    // ------------------------------------------------------------------

    private List<SettingEntry> buildAllEntries() {
        List<SettingEntry> list = new ArrayList<>();
        ramRec = LaunchConfig.recommendRamForDevice(hw.totalRamMb, hw.primaryAbi, config.lowRamMode);
        String selectedVersion = NexoraSessionState.get().getSelectedVersionId();
        int effectiveJava = config.resolveEffectiveJavaMajor(selectedVersion, hw.primaryAbi);

        // ============================================================
        // 1. GENERAL
        // ============================================================
        String detectedArchShort = "arm64-v8a".equals(hw.primaryAbi) ? "ARM64"
                : ("armeabi-v7a".equals(hw.primaryAbi) ? "ARMv7" : RuntimeArchiveUtils.toFriendlyAbiLabel(hw.primaryAbi));
        String apkBuildAbi = (BuildConfig.TARGET_ABI != null && !BuildConfig.TARGET_ABI.isEmpty())
                ? BuildConfig.TARGET_ABI : hw.primaryAbi;
        String apkBuildShort = "arm64-v8a".equals(apkBuildAbi) ? "ARM64"
                : ("armeabi-v7a".equals(apkBuildAbi) ? "ARMv7" : BuildConfig.TARGET_ARCH_LABEL);
        String androidVersionText = "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")";

        addInfoRow(list, Category.GENERAL, "Device Architecture",
                "Device Architecture",
                "Detected: " + detectedArchShort + " (" + hw.primaryAbi + ") · Read-only system detection\n"
                        + "APK Build: " + apkBuildShort + " [" + apkBuildAbi + "]\n"
                        + "Android Version: " + androidVersionText,
                detectedArchShort + " · " + apkBuildShort);

        addDropdownRow(list, Category.GENERAL, "Launcher Preferences",
                "Interface Language",
                "Choose preferred launcher language propagated to launch environment.",
                R.drawable.ic_set_general,
                formatLanguage(config.language),
                new String[]{"Follow System", "Bahasa Indonesia", "English"},
                new String[]{"system", "id", "en"},
                config.language,
                val -> {
                    config.language = val;
                    persistConfig(null);
                    renderActiveView();
                });

        addSwitchRow(list, Category.GENERAL, "Launcher Preferences",
                "Low-RAM Device Profile (3 GB)",
                "Apply conservative GC pause targets, lighter cache limits, and safe heap ceilings."
                        + (hw.isLowRamDevice ? " (Recommended for this device)" : ""),
                config.lowRamMode,
                checked -> {
                    config.lowRamMode = checked;
                    if (checked) {
                        LaunchConfig.RamRecommendation r =
                                LaunchConfig.recommendRamForDevice(hw.totalRamMb, hw.primaryAbi, true);
                        config.allocatedRamMb = Math.min(config.allocatedRamMb, r.maxMb);
                        config.minRamMb = Math.min(config.minRamMb, config.allocatedRamMb);
                        config.gcPreset = "low_ram";
                        config.graphicsPreset = "fast";
                    }
                    persistConfig(checked ? "Low-RAM enabled" : null);
                    renderActiveView();
                });

        addSwitchRow(list, Category.GENERAL, "Launch Behavior",
                "Confirm Before Launch",
                "Show Java version, RAM, and renderer summary before starting Minecraft.",
                config.confirmBeforeLaunch,
                checked -> { config.confirmBeforeLaunch = checked; persistConfig(null); });

        addCheckboxRow(list, Category.GENERAL, "Launch Behavior",
                "Keep Launcher Open",
                "Keep launcher Activity alive behind the game session.",
                config.keepLauncherOpen,
                checked -> { config.keepLauncherOpen = checked; persistConfig(null); });

        addCheckboxRow(list, Category.GENERAL, "Launch Behavior",
                "Auto-check Updates",
                "Enable update check preference when an official release feed is configured.",
                config.autoCheckUpdates,
                checked -> { config.autoCheckUpdates = checked; persistConfig(null); });

        addButtonBarRow(list, Category.GENERAL, "Backup & Reset",
                "Backup & Restore",
                "Save settings JSON to .minecraft/backups/ or restore from a saved file.",
                "Backup JSON", this::backupSettingsToFile,
                "Restore JSON", this::showRestoreDialog);

        addActionRow(list, Category.GENERAL, "Backup & Reset",
                "Reset All Settings",
                "Restore safe defaults tuned for " + hw.primaryAbi + " and " + hw.totalRamMb + " MB RAM.",
                "Reset",
                this::confirmResetSettings);

        // ============================================================
        // 2. JAVA & RUNTIME
        // ============================================================
        String abiShort = RuntimeArchiveUtils.toFriendlyAbiLabel(hw.primaryAbi);
        List<JavaRuntimeManager.RuntimeEntry> allRuntimes = runtimeManager.listAllRuntimes();
        JavaRuntimeManager.RuntimeEntry activeRuntime = runtimeManager.resolveRuntimeEntry(config, selectedVersion);

        // 2.1 Auto Select Java
        addSwitchRow(list, Category.JAVA, "Auto Select Java",
                "Automatic Runtime Selection",
                "Select Java automatically by Minecraft version"
                        + (selectedVersion != null ? " (" + selectedVersion + " → Java " + effectiveJava + ")" : " (default → Java " + effectiveJava + ")")
                        + " and verify ABI compatibility (" + abiShort + ").",
                config.autoSelectJava,
                checked -> {
                    config.autoSelectJava = checked;
                    if (checked) {
                        config.selectedRuntimeId = "";
                    }
                    persistConfig(checked ? ("Auto → Java " + effectiveJava) : "Manual Java");
                    renderActiveView();
                });

        // 2.2 Java Version Dropdown (managed + custom compatible runtimes ONLY)
        List<String> javaLabels = new ArrayList<>();
        List<String> javaValues = new ArrayList<>();
        javaLabels.add("Auto Select (Recommended — Java " + effectiveJava + ")");
        javaValues.add("auto");
        for (JavaRuntimeManager.RuntimeEntry rt : allRuntimes) {
            if (!rt.compatibleWithDevice) continue;
            if (!rt.isCustom) {
                String tag = rt.javaMajor == 8 ? "MC ≤ 1.16.5"
                        : rt.javaMajor == 17 ? "MC 1.17–1.20.4"
                        : rt.javaMajor == 21 ? "MC 1.20.5+" : "Optional";
                javaLabels.add("Java " + rt.javaMajor + " (" + tag + ") · " + rt.abiLabel
                        + (rt.complete ? " · Installed" : " · Missing"));
                javaValues.add("major:" + rt.javaMajor);
            } else {
                javaLabels.add(rt.displayName + " (Custom · " + rt.abiLabel + ")"
                        + (rt.complete ? " · Installed" : " · Incomplete"));
                javaValues.add("id:" + rt.id);
            }
        }
        String currentJavaChoice;
        String currentJavaDisplay;
        if (config.autoSelectJava) {
            currentJavaChoice = "auto";
            currentJavaDisplay = "Auto Select (Java " + effectiveJava + ")";
        } else if (config.selectedRuntimeId != null && !config.selectedRuntimeId.isEmpty()
                && activeRuntime != null && activeRuntime.isCustom) {
            currentJavaChoice = "id:" + activeRuntime.id;
            currentJavaDisplay = activeRuntime.displayName + " (" + activeRuntime.abiLabel + ")";
        } else {
            currentJavaChoice = "major:" + config.javaMajor;
            currentJavaDisplay = "Java " + config.javaMajor + " (" + abiShort + ")";
        }

        addDropdownRow(list, Category.JAVA, "Java Version",
                "Java Selection",
                "Only runtimes compatible with " + abiShort + " (" + hw.primaryAbi + ") are selectable.",
                R.drawable.ic_set_java,
                currentJavaDisplay,
                javaLabels.toArray(new String[0]),
                javaValues.toArray(new String[0]),
                currentJavaChoice,
                val -> {
                    if ("auto".equals(val)) {
                        config.autoSelectJava = true;
                        config.selectedRuntimeId = "";
                        persistConfig("Java Auto Select");
                    } else if (val.startsWith("major:")) {
                        config.autoSelectJava = false;
                        config.selectedRuntimeId = "";
                        config.javaMajor = Integer.parseInt(val.substring(6));
                        persistConfig("Java " + config.javaMajor + " selected");
                    } else if (val.startsWith("id:")) {
                        String rtId = val.substring(3);
                        JavaRuntimeManager.RuntimeEntry chosen = runtimeManager.findRuntimeById(rtId);
                        if (chosen != null && chosen.compatibleWithDevice) {
                            config.autoSelectJava = false;
                            config.selectedRuntimeId = chosen.id;
                            if (chosen.javaMajor > 0) config.javaMajor = chosen.javaMajor;
                            persistConfig("Default: " + chosen.displayName);
                        }
                    }
                    renderActiveView();
                });

        // 2.3 Runtime Manager List + 3 Buttons (Import, Download, Manage)
        List<TableRowData> runtimeRows = new ArrayList<>();
        for (final JavaRuntimeManager.RuntimeEntry rt : allRuntimes) {
            boolean isActiveDefault = activeRuntime != null && activeRuntime.id.equals(rt.id);
            String titleLabel = rt.displayName + (isActiveDefault ? " ★" : "");
            String verArch = (rt.versionString != null && !rt.versionString.isEmpty() && !rt.versionString.equals(String.valueOf(rt.javaMajor)))
                    ? (rt.abiLabel + " · v" + rt.versionString)
                    : rt.abiLabel;
            String status;
            boolean ok;
            if (!rt.compatibleWithDevice) {
                status = "Incompatible";
                ok = false;
            } else if (rt.complete) {
                status = isActiveDefault ? "Installed · Default" : "Installed";
                ok = true;
            } else {
                status = "Not installed";
                ok = false;
            }
            runtimeRows.add(new TableRowData(
                    R.drawable.ic_set_java,
                    titleLabel,
                    verArch,
                    status,
                    ok,
                    anchor -> showRuntimeRowMenu(anchor, rt)
            ));
        }
        addTableRow(list, Category.JAVA, "Runtime Manager",
                "Runtime", "Arch / Ver", "Status",
                "runtime manager java 8 17 21 25 custom list import delete default details",
                runtimeRows);

        addTripleButtonBarRow(list, Category.JAVA, null,
                "Runtime Actions Import Download Manage",
                "Import ZIP/TAR.XZ/folder, download official OpenJDK, or manage runtimes.",
                "Import", this::showImportRuntimeDialog,
                "Download", this::openInstallerFromSettings,
                "Manage", this::showRuntimeManagerDialog);

        // 2.4 Automatic ABI Resolution (read-only internal detection; manual ABI table removed)
        addInfoRow(list, Category.JAVA, null,
                "Automatic ABI Resolution",
                "Locked to this APK build (" + apkBuildShort + " / " + apkBuildAbi
                        + "). Device supported ABIs: " + hw.supportedAbisText + ".",
                apkBuildShort + " (Auto)");

        // 2.5 Execute JAR
        addActionRow(list, Category.JAVA, "Execute JAR",
                "Run Executable JAR",
                "Select a .jar file (e.g. installer or utility) and launch it with a compatible installed Java runtime.",
                "Pick JAR",
                () -> startExecuteJarFlow(activeRuntime != null && activeRuntime.complete ? activeRuntime.id : null));

        // 2.6 Runtime Verification
        addSwitchRow(list, Category.JAVA, "Runtime Verification",
                "Verify Runtime on Launch",
                "Check Java executable, ABI, version, native libs, and integrity before Minecraft starts.",
                config.verifyRuntimeOnLaunch,
                checked -> { config.verifyRuntimeOnLaunch = checked; persistConfig(null); });

        addCheckboxRow(list, Category.JAVA, "Runtime Verification",
                "Enforce ABI Compatibility Guard",
                "Block launching or selecting runtimes built for a different CPU architecture.",
                config.enforceJavaCompatCheck,
                checked -> { config.enforceJavaCompatCheck = checked; persistConfig(null); });

        addButtonBarRow(list, Category.JAVA, "Runtime Verification",
                "Verify Runtime Integrity Executable Native Dependencies",
                "Run full 5-point check (executable, version, ABI, native libs, file integrity).",
                "Verify Active", () -> {
                    if (activeRuntime != null) {
                        verifySingleRuntimeDialog(activeRuntime);
                    }
                },
                "Verify All", this::verifyAllRuntimesDialog);

        addWarningBanner(list, Category.JAVA, null,
                "Java runtime must match your device ABI (" + abiShort + " / " + hw.primaryAbi
                        + "). Incompatible runtimes cannot be selected or executed.",
                false);

        // ============================================================
        // 3. MEMORY
        // ============================================================
        if (hw.isLowRamDevice) {
            addWarningBanner(list, Category.MEMORY, null,
                    "3 GB low-RAM device detected (" + hw.totalRamMb + " MB). Recommended heap: "
                            + ramRec.minMb + "–" + ramRec.maxMb + " MB to prevent Android OOM kills.",
                    false);
        }

        int sliderCeiling = Math.max(1024, Math.min(
                hw.is64Bit ? LaunchConfig.ARM64_MAX_HEAP_MB : LaunchConfig.ARMV7_MAX_HEAP_MB,
                ramRec.deviceCeilingMb > 0 ? Math.max(ramRec.deviceCeilingMb, config.allocatedRamMb) : 4096
        ));
        if (hw.totalRamMb > 0 && hw.totalRamMb <= LaunchConfig.LOW_RAM_DEVICE_THRESHOLD_MB) {
            sliderCeiling = Math.min(sliderCeiling, 1792);
        }
        final int finalMaxCeiling = sliderCeiling;

        addSwitchRow(list, Category.MEMORY, "JVM Heap Allocation",
                "Automatic RAM Recommendation",
                "Optimal for " + hw.totalRamMb + " MB device: min " + ramRec.minMb + " MB, max " + ramRec.maxMb + " MB.",
                config.autoRamRecommendation,
                checked -> {
                    config.autoRamRecommendation = checked;
                    if (checked) {
                        config.minRamMb = ramRec.minMb;
                        config.allocatedRamMb = ramRec.maxMb;
                    }
                    persistConfig(checked ? "RAM optimized" : null);
                    renderActiveView();
                });

        addActionRow(list, Category.MEMORY, "JVM Heap Allocation",
                "Apply Safe Preset Now",
                "Immediately set -Xms" + ramRec.minMb + "M / -Xmx" + ramRec.maxMb + "M.",
                ramRec.minMb + "–" + ramRec.maxMb + " MB",
                () -> {
                    config.minRamMb = ramRec.minMb;
                    config.allocatedRamMb = ramRec.maxMb;
                    persistConfig("Safe RAM applied");
                    renderActiveView();
                });

        addSliderRow(list, Category.MEMORY, "JVM Heap Allocation",
                "Maximum RAM (-Xmx)",
                "Upper heap limit. Headroom is reserved automatically for Android & GPU drivers.",
                config.allocatedRamMb, 512, finalMaxCeiling, 128,
                v -> v + " MB",
                v -> {
                    int[] clamped = LaunchConfig.clampRamBounds(config.minRamMb, v, hw.primaryAbi, hw.totalRamMb);
                    config.allocatedRamMb = clamped[1];
                    config.minRamMb = clamped[0];
                    config.autoRamRecommendation = false;
                    persistConfig(null);
                    renderActiveView();
                });

        addSliderRow(list, Category.MEMORY, "JVM Heap Allocation",
                "Minimum RAM (-Xms)",
                "Initial heap at JVM startup. Lower values start faster on 3 GB phones.",
                Math.min(config.minRamMb, config.allocatedRamMb),
                LaunchConfig.MIN_HEAP_FLOOR_MB,
                Math.max(LaunchConfig.MIN_HEAP_FLOOR_MB, config.allocatedRamMb),
                128,
                v -> v + " MB",
                v -> {
                    int[] clamped = LaunchConfig.clampRamBounds(v, config.allocatedRamMb, hw.primaryAbi, hw.totalRamMb);
                    config.minRamMb = clamped[0];
                    config.autoRamRecommendation = false;
                    persistConfig(null);
                });

        addDropdownRow(list, Category.MEMORY, "Garbage Collection",
                "GC Preset",
                "Choose JVM garbage collection tuning profile applied on launch.",
                R.drawable.ic_set_memory,
                formatGcPreset(config.gcPreset),
                new String[]{"Balanced (G1GC 50ms)", "Low-RAM 3 GB (G1GC 100ms)", "Minimal SerialGC (Ultra-light)"},
                new String[]{"balanced", "low_ram", "minimal_serial"},
                config.gcPreset,
                val -> {
                    config.gcPreset = val;
                    persistConfig("GC: " + formatGcPreset(val));
                    renderActiveView();
                });

        addCheckboxRow(list, Category.MEMORY, "Garbage Collection",
                "Inject Recommended GC Flags",
                "Automatically pass G1GC or SerialGC flags unless overridden in custom JVM args.",
                config.useRecommendedGcFlags,
                checked -> { config.useRecommendedGcFlags = checked; persistConfig(null); });

        addSwitchRow(list, Category.MEMORY, "Garbage Collection",
                "Auto-trim Cache on Low RAM",
                "Keep memory pressure lower by targeting smaller cache footprints.",
                config.autoTrimCacheLowRam,
                checked -> { config.autoTrimCacheLowRam = checked; persistConfig(null); });

        // ============================================================
        // 4. RENDERER
        // ============================================================
        ensureGpuProbeStarted();
        EngineRegistry.NativeLibAudit nativeAudit = EngineRegistry.auditNativeLibs(requireContext(), hw.primaryAbi);
        RendererProfileManager.FallbackResolution fallbackRes =
                RendererProfileManager.resolveEffectiveRenderer(
                        requireContext(), config.renderer, hw.primaryAbi, hw.glesMajor, hw.supportsVulkan11);

        List<String> rendererLabels = new ArrayList<>();
        List<String> rendererValues = new ArrayList<>();
        for (LaunchConfig.Renderer r : LaunchConfig.Renderer.values()) {
            RendererProfileManager.RendererReadiness rr = RendererProfileManager.evaluateRenderer(
                    requireContext(), r, hw.primaryAbi, hw.glesMajor, hw.supportsVulkan11, true);
            if (config.disableIncompatibleRenderers && !rr.hardwareCompatible) continue;
            String tag = rr.isReady() ? "" : (" [" + rr.status.displayLabel + "]");
            rendererLabels.add(r.displayName + tag);
            rendererValues.add(r.name());
        }
        if (rendererValues.isEmpty()) {
            rendererLabels.add(LaunchConfig.Renderer.GL4ES.displayName);
            rendererValues.add(LaunchConfig.Renderer.GL4ES.name());
        }

        addDropdownRow(list, Category.RENDERER, "OpenGL Backend",
                "Active Renderer",
                "Select graphics translation backend filtered by ABI, GPU capability, and native library readiness.",
                R.drawable.ic_set_renderer,
                config.renderer.displayName,
                rendererLabels.toArray(new String[0]),
                rendererValues.toArray(new String[0]),
                config.renderer.name(),
                val -> {
                    LaunchConfig.Renderer chosen = LaunchConfig.Renderer.valueOf(val);
                    RendererProfileManager.RendererReadiness rr = RendererProfileManager.evaluateRenderer(
                            requireContext(), chosen, hw.primaryAbi, hw.glesMajor, hw.supportsVulkan11, true);
                    config.renderer = chosen;
                    persistConfig(rr.isReady() ? ("Renderer: " + chosen.name()) : rr.status.displayLabel);
                    if (!rr.isReady()) {
                        Toast.makeText(requireContext(),
                                chosen.name() + ": " + rr.reason,
                                Toast.LENGTH_LONG).show();
                    }
                    renderActiveView();
                });

        if (fallbackRes.fallbackUsed) {
            addWarningBanner(list, Category.RENDERER, null,
                    "Automatic fallback active: " + fallbackRes.reason
                            + ". Runtime will use " + fallbackRes.effective.name()
                            + (fallbackRes.effectiveReadiness != null && fallbackRes.effectiveReadiness.isReady()
                                    ? " (Ready)." : " (still missing required binary)."),
                    false);
        }

        if (nativeAudit.hasFatalIssues()) {
            StringBuilder warn = new StringBuilder();
            warn.append("Missing required native libraries for ").append(hw.primaryAbi)
                    .append(": ").append(nativeAudit.missingRequired.size()).append(" file(s)");
            if (!nativeAudit.abiMismatched.isEmpty()) {
                warn.append(", ABI mismatch: ").append(nativeAudit.abiMismatched.size());
            }
            if (!nativeAudit.missingOptional.isEmpty()) {
                warn.append(" (Optional missing: ").append(nativeAudit.missingOptional.size()).append(" — non-fatal)");
            }
            warn.append(". Open Component Installer to download available libs; libpojavexec.so requires NDK build.");
            addWarningBanner(list, Category.RENDERER, null, warn.toString(), true);
        } else if (!nativeAudit.missingOptional.isEmpty()) {
            addWarningBanner(list, Category.RENDERER, null,
                    "All required native libraries present. Missing optional backends/helpers: "
                            + nativeAudit.missingOptional.size() + " (non-fatal).",
                    false);
        }

        addSwitchRow(list, Category.RENDERER, "OpenGL Backend",
                "Hide Incompatible Renderers",
                "Block Zink on ARMv7 or without Vulkan 1.1, and block ANGLE/VirGL below OpenGL ES 3.0.",
                config.disableIncompatibleRenderers,
                checked -> {
                    config.disableIncompatibleRenderers = checked;
                    if (checked && !RendererProfileManager.isRendererCompatible(
                            config.renderer, hw.primaryAbi, hw.supportsVulkan11, hw.glesMajor)) {
                        config.renderer = LaunchConfig.Renderer.GL4ES;
                    }
                    persistConfig(null);
                    renderActiveView();
                });

        addCheckboxRow(list, Category.RENDERER, "Backend Tuning",
                "GL4ES LIBGL_NOERROR",
                "Skip redundant OpenGL ES error checks for smoother frame pacing.",
                config.gl4esNoError,
                checked -> { config.gl4esNoError = checked; persistConfig(null); });

        if (RendererProfileManager.isRendererCompatible(
                LaunchConfig.Renderer.ZINK, hw.primaryAbi, hw.supportsVulkan11, hw.glesMajor)) {
            addCheckboxRow(list, Category.RENDERER, "Backend Tuning",
                    "Zink Lazy Descriptors",
                    "Pass ZINK_DESCRIPTORS=lazy when running Mesa Zink over Vulkan 1.1.",
                    config.zinkLazyDescriptors,
                    checked -> { config.zinkLazyDescriptors = checked; persistConfig(null); });
        }

        String gpuDriverDisplay = (cachedGpuProbe != null && cachedGpuProbe.ok)
                ? cachedGpuProbe.getSummaryLabel()
                : hw.getGpuDriverLabel();
        List<TableRowData> gpuRows = new ArrayList<>();
        gpuRows.add(new TableRowData(R.drawable.ic_set_renderer, "OpenGL ES", hw.getGlesLabel(),
                hw.glesMajor >= 2 ? "Ready" : "Unknown", hw.glesMajor >= 2,
                v -> showHardwareReportDialog()));
        gpuRows.add(new TableRowData(R.drawable.ic_set_renderer, "Vulkan", hw.getVulkanLabel(),
                hw.supportsVulkan11 ? "Vulkan 1.1+" : (hw.supportsVulkan ? "Vulkan 1.0" : "Unavailable"),
                hw.supportsVulkan11,
                v -> showHardwareReportDialog()));
        gpuRows.add(new TableRowData(R.drawable.ic_set_renderer, "GPU Driver", gpuDriverDisplay,
                hw.primaryAbi, true,
                v -> showHardwareReportDialog()));
        gpuRows.add(new TableRowData(R.drawable.ic_set_renderer, "Required Libs",
                nativeAudit.presentRequired.size() + "/" + nativeAudit.requiredTotal() + " (" + hw.primaryAbi + ")",
                nativeAudit.hasFatalIssues()
                        ? (nativeAudit.missingRequired.size() + " missing"
                                + (!nativeAudit.abiMismatched.isEmpty() ? (" · " + nativeAudit.abiMismatched.size() + " ABI err") : ""))
                        : "Complete",
                !nativeAudit.hasFatalIssues(),
                v -> openInstallerFromSettings()));
        gpuRows.add(new TableRowData(R.drawable.ic_set_renderer, "Optional Libs",
                nativeAudit.presentOptional.size() + "/" + nativeAudit.optionalTotal() + " (non-fatal)",
                nativeAudit.missingOptional.isEmpty()
                        ? "Complete"
                        : (nativeAudit.missingOptional.size() + " not installed"),
                true,
                v -> openInstallerFromSettings()));
        for (LaunchConfig.Renderer r : LaunchConfig.Renderer.values()) {
            RendererProfileManager.RendererReadiness rr = RendererProfileManager.evaluateRenderer(
                    requireContext(), r, hw.primaryAbi, hw.glesMajor, hw.supportsVulkan11, true);
            gpuRows.add(new TableRowData(R.drawable.ic_set_renderer, r.name(),
                    rr.libraryFile,
                    rr.reason, rr.isReady(),
                    v -> {
                        if (rr.status == RendererProfileManager.ReadinessStatus.NOT_COMPATIBLE
                                || rr.status == RendererProfileManager.ReadinessStatus.DRIVER_UNAVAILABLE) {
                            showHardwareReportDialog();
                        } else {
                            openInstallerFromSettings();
                        }
                    }));
        }
        addTableRow(list, Category.RENDERER, "GPU & Renderer Readiness",
                "Backend", "Library", "Status",
                "gpu opengl es vulkan driver native libs required optional abi gl4es angle zink virgl osmesa fallback",
                gpuRows);

        // ============================================================
        // 5. VIDEO & GRAPHICS
        // ============================================================
        addDropdownRow(list, Category.VIDEO, "Quality & Resolution",
                "Graphics Preset",
                "Synced directly to graphicsMode in options.txt.",
                R.drawable.ic_set_video,
                formatGraphicsPreset(config.graphicsPreset),
                new String[]{"Fast (Best FPS / 3 GB RAM)", "Fancy (Balanced)", "Fabulous (High Quality)"},
                new String[]{"fast", "fancy", "fabulous"},
                config.graphicsPreset,
                val -> {
                    config.graphicsPreset = val;
                    persistConfig(null);
                    renderActiveView();
                });

        addSliderRow(list, Category.VIDEO, "Quality & Resolution",
                "Resolution Scale",
                "Internal render scale. 65–80% noticeably improves FPS on mobile GPUs.",
                Math.round(config.resolutionScale * 100f), 50, 100, 5,
                v -> v + "%",
                v -> { config.resolutionScale = v / 100f; persistConfig(null); });

        addDropdownRow(list, Category.VIDEO, "Quality & Resolution",
                "GUI Scale",
                "Interface scale synced to guiScale in options.txt.",
                R.drawable.ic_set_video,
                config.guiScale == 0 ? "Auto" : (config.guiScale + "x"),
                new String[]{"Auto", "1x (Small)", "2x (Normal)", "3x (Large)", "4x (Extra Large)"},
                new String[]{"0", "1", "2", "3", "4"},
                String.valueOf(config.guiScale),
                val -> {
                    config.guiScale = Integer.parseInt(val);
                    persistConfig(null);
                    renderActiveView();
                });

        addDropdownRow(list, Category.VIDEO, "Performance & Distance",
                "FPS Limit",
                "Cap maximum frame rate to reduce heat and battery drain.",
                R.drawable.ic_set_video,
                config.fpsLimit <= 0 ? "Unlimited" : (config.fpsLimit + " FPS"),
                new String[]{"30 FPS (Battery Saver)", "45 FPS (3 GB RAM)", "60 FPS (Standard)", "90 FPS", "120 FPS", "Unlimited"},
                new String[]{"30", "45", "60", "90", "120", "0"},
                String.valueOf(config.fpsLimit),
                val -> {
                    config.fpsLimit = Integer.parseInt(val);
                    persistConfig(null);
                    renderActiveView();
                });

        addSwitchRow(list, Category.VIDEO, "Performance & Distance",
                "VSync",
                "Synchronize frames with display refresh rate to eliminate tearing.",
                config.vsyncEnabled,
                checked -> { config.vsyncEnabled = checked; persistConfig(null); });

        addCheckboxRow(list, Category.VIDEO, "Performance & Distance",
                "Fullscreen Immersive Mode",
                "Hide Android status and navigation bars during gameplay.",
                config.fullscreenEnabled,
                checked -> { config.fullscreenEnabled = checked; persistConfig(null); });

        addSliderRow(list, Category.VIDEO, "Performance & Distance",
                "Render Distance",
                "Chunk view distance. 5–8 chunks recommended on 3 GB RAM devices.",
                config.renderDistance, 2, 24, 1,
                v -> v + " chunks",
                v -> {
                    config.renderDistance = v;
                    if (config.simulationDistance > v) {
                        config.simulationDistance = Math.max(5, v);
                    }
                    persistConfig(null);
                });

        addSliderRow(list, Category.VIDEO, "Performance & Distance",
                "Simulation Distance",
                "Active tick radius for mobs, crops, and redstone.",
                config.simulationDistance, 5, 16, 1,
                v -> v + " chunks",
                v -> { config.simulationDistance = v; persistConfig(null); });

        addSliderRow(list, Category.VIDEO, "Performance & Distance",
                "Mipmap Levels",
                "Texture filtering quality (0 disables mipmaps to save VRAM).",
                config.mipmapLevels, 0, 4, 1,
                v -> v == 0 ? "OFF" : String.valueOf(v),
                v -> { config.mipmapLevels = v; persistConfig(null); });

        addSliderRow(list, Category.VIDEO, "Performance & Distance",
                "Entity Distance",
                "Distance multiplier at which mobs and entities render.",
                config.entityDistancePercent, 50, 200, 25,
                v -> v + "%",
                v -> { config.entityDistancePercent = v; persistConfig(null); });

        // ============================================================
        // 6. CONTROLS
        // ============================================================
        addActionRow(list, Category.CONTROLS, "Touch Controls",
                "Edit Control",
                "Open fullscreen Gamepad Editor to drag, resize, rotate, bind, import/export JSON, and save to nexora_controls.json.",
                controlLayout.buttons.size() + " controls",
                () -> startActivity(new Intent(requireContext(), ControlEditorActivity.class)));

        addSwitchRow(list, Category.CONTROLS, "Touch Controls",
                "Enable Touch Controls",
                "Display on-screen virtual buttons and joystick during gameplay.",
                config.touchControlsEnabled,
                checked -> { config.touchControlsEnabled = checked; persistConfig(null); });

        addCheckboxRow(list, Category.CONTROLS, "Touch Controls",
                "Virtual Joystick (WASD)",
                "Show left analog touch joystick (stored in nexora_controls.json).",
                controlLayout.joystickEnabled,
                checked -> { controlLayout.joystickEnabled = checked; persistControlLayout(); });

        addSwitchRow(list, Category.CONTROLS, "Touch Controls",
                "Haptic Feedback",
                "Light vibration feedback when tapping virtual controls.",
                config.hapticFeedbackEnabled,
                checked -> { config.hapticFeedbackEnabled = checked; persistConfig(null); });

        addSliderRow(list, Category.CONTROLS, "Touch Controls",
                "Joystick Size",
                "Diameter ratio of the virtual joystick relative to screen width.",
                Math.round(controlLayout.joystickSize * 100f), 14, 34, 1,
                v -> v + "%",
                v -> { controlLayout.joystickSize = v / 100f; persistControlLayout(); });

        addSliderRow(list, Category.CONTROLS, "Mouse & Keyboard",
                "Mouse / Camera Sensitivity",
                "Synced immediately to nexora_controls.json.",
                Math.round(controlLayout.mouseSensitivity * 10f), 2, 30, 1,
                v -> String.format(Locale.US, "%.1fx", v / 10f),
                v -> { controlLayout.mouseSensitivity = v / 10f; persistControlLayout(); });

        addSliderRow(list, Category.CONTROLS, "Mouse & Keyboard",
                "Hotbar Scroll Sensitivity",
                "Speed of scrolling through hotbar slots.",
                Math.round(controlLayout.scrollSensitivity * 10f), 2, 30, 1,
                v -> String.format(Locale.US, "%.1fx", v / 10f),
                v -> { controlLayout.scrollSensitivity = v / 10f; persistControlLayout(); });

        addCheckboxRow(list, Category.CONTROLS, "Mouse & Keyboard",
                "Invert Y Axis",
                "Reverse vertical camera look direction for touch and mouse.",
                controlLayout.invertY,
                checked -> { controlLayout.invertY = checked; persistControlLayout(); });

        addCheckboxRow(list, Category.CONTROLS, "Mouse & Keyboard",
                "Physical Keyboard (USB / Bluetooth)",
                "Enable external keyboard input forwarding during gameplay.",
                config.physicalKeyboardEnabled,
                checked -> { config.physicalKeyboardEnabled = checked; persistConfig(null); });

        addCheckboxRow(list, Category.CONTROLS, "Mouse & Keyboard",
                "Physical Mouse (Pointer Capture)",
                "Enable external mouse pointer capture in landscape mode.",
                config.physicalMouseEnabled,
                checked -> { config.physicalMouseEnabled = checked; persistConfig(null); });

        // ============================================================
        // 7. GAMEPAD
        // ============================================================
        addSwitchRow(list, Category.GAMEPAD, "Controller Input",
                "Enable Gamepad Support",
                "Route connected Bluetooth/USB controller sticks and buttons in GameplayActivity.",
                config.gamepadEnabled,
                checked -> { config.gamepadEnabled = checked; persistConfig(null); });

        addDropdownRow(list, Category.GAMEPAD, "Controller Input",
                "Button Layout Preset",
                "Swap face button mapping (e.g. A/B jump vs drop on Nintendo controllers).",
                R.drawable.ic_set_gamepad,
                formatGamepadPreset(config.gamepadButtonPreset),
                new String[]{"Standard (Android)", "Xbox Layout", "PlayStation Layout", "Nintendo (Swap A/B)"},
                new String[]{"standard", "xbox", "playstation", "nintendo"},
                config.gamepadButtonPreset,
                val -> {
                    config.gamepadButtonPreset = val;
                    persistConfig("Preset: " + formatGamepadPreset(val));
                    renderActiveView();
                });

        addSliderRow(list, Category.GAMEPAD, "Sticks & Response",
                "Analog Deadzone",
                "Ignore small stick drift below this threshold.",
                Math.round(config.gamepadDeadzone * 100f), 5, 40, 1,
                v -> v + "%",
                v -> { config.gamepadDeadzone = v / 100f; persistConfig(null); });

        addSliderRow(list, Category.GAMEPAD, "Sticks & Response",
                "Right Stick Sensitivity",
                "Camera look speed multiplier for gamepad right analog stick.",
                Math.round(config.gamepadSensitivity * 10f), 2, 30, 1,
                v -> String.format(Locale.US, "%.1fx", v / 10f),
                v -> { config.gamepadSensitivity = v / 10f; persistConfig(null); });

        addCheckboxRow(list, Category.GAMEPAD, "Sticks & Response",
                "Invert Right Stick Y",
                "Flip vertical camera movement when aiming with a controller.",
                config.gamepadInvertY,
                checked -> { config.gamepadInvertY = checked; persistConfig(null); });

        addSwitchRow(list, Category.GAMEPAD, "Sticks & Response",
                "Controller Vibration",
                "Propagate NEXORA_GAMEPAD_VIBRATION preference to the game session.",
                config.gamepadVibration,
                checked -> { config.gamepadVibration = checked; persistConfig(null); });

        addButtonBarRow(list, Category.GAMEPAD, "Verification",
                "Controller Check",
                "Inspect connected Bluetooth/USB gamepads or test live input in Gameplay mode.",
                "Test Gamepad", this::showGamepadTestDialog,
                "Open Gameplay", () -> startActivity(new Intent(requireContext(), GameplayActivity.class)));

        // ============================================================
        // 8. AUDIO
        // ============================================================
        addSwitchRow(list, Category.AUDIO, "OpenAL Soft",
                "Enable Minecraft Audio",
                "Load libopenal.so for in-game sound output (OpenSL ES / Oboe).",
                config.audioEnabled,
                checked -> { config.audioEnabled = checked; persistConfig(null); renderActiveView(); });

        addDropdownRow(list, Category.AUDIO, "OpenAL Soft",
                "Audio Backend",
                "Auto chooses Oboe/AAudio on Android 8.1+ (API 27+) or OpenSL ES on Android 5.0+.",
                R.drawable.ic_set_audio,
                formatAudioBackend(config.audioBackend),
                new String[]{"Auto (Recommended)", "OpenSL ES (Android 5.0+)", "Oboe / AAudio (API 27+)", "Null (Disable Driver)"},
                new String[]{"auto", "opensl", "oboe", "null"},
                config.audioBackend,
                val -> {
                    config.audioBackend = val;
                    persistConfig(null);
                    renderActiveView();
                });

        addDropdownRow(list, Category.AUDIO, "OpenAL Soft",
                "Audio Buffer Size",
                "2048 prevents crackling on 3 GB RAM devices; 512 gives lower latency.",
                R.drawable.ic_set_audio,
                config.audioBufferSize + " samples",
                new String[]{"512 (Low Latency)", "1024 (Balanced)", "2048 (Stable / 3 GB RAM)"},
                new String[]{"512", "1024", "2048"},
                String.valueOf(config.audioBufferSize),
                val -> {
                    config.audioBufferSize = Integer.parseInt(val);
                    persistConfig(null);
                    renderActiveView();
                });

        addSliderRow(list, Category.AUDIO, "Volume",
                "Master Volume",
                "Synced directly to soundCategory_master in options.txt.",
                config.masterVolumePercent, 0, 100, 5,
                v -> v + "%",
                v -> { config.masterVolumePercent = v; persistConfig(null); });

        // ============================================================
        // 9. STORAGE & FILES
        // ============================================================
        addInfoRow(list, Category.STORAGE, "Directories",
                "Minecraft Root Folder",
                fileManager.getRootDir().getAbsolutePath(),
                "Scoped");

        addActionRow(list, Category.STORAGE, "Disk Usage (Async)",
                "Scan / Refresh Storage Usage",
                storageScanning ? "Calculating sizes in background..."
                        : (storageGameBytes < 0L ? "Tap to inspect Minecraft, runtime, cache, and .part sizes."
                        : "Game: " + DeviceHardwareInspector.formatBytes(storageGameBytes)
                        + " · Runtimes: " + DeviceHardwareInspector.formatBytes(storageRuntimesBytes)),
                storageScanning ? "Scanning..." : "Scan",
                this::startAsyncStorageScan);

        addInfoRow(list, Category.STORAGE, "Disk Usage (Async)",
                "Cache & Partial Downloads (.part)",
                "Temporary cache files and resumable component downloads.",
                storageCacheBytes < 0L ? "Not scanned"
                        : DeviceHardwareInspector.formatBytes(storageCacheBytes + storageTempPartBytes));

        addSliderRow(list, Category.STORAGE, "Disk Usage (Async)",
                "Recommended Cache Limit",
                "Target cache cap for keeping free space available.",
                config.maxCacheMb, 128, 2048, 128,
                v -> v + " MB",
                v -> { config.maxCacheMb = v; persistConfig(null); });

        addSwitchRow(list, Category.STORAGE, "Cleanup & Files",
                "Use External Scoped Storage",
                "Store game data inside Android app-specific scoped storage.",
                config.useExternalScopedStorage,
                checked -> { config.useExternalScopedStorage = checked; persistConfig(null); });

        addButtonBarRow(list, Category.STORAGE, "Cleanup & Files",
                "Quick Cleanup",
                "Free cache or stale .part downloads without touching worlds, mods, or runtimes.",
                "Clean Cache", this::confirmClearCache,
                "Clean Temp .part", this::confirmClearTempParts);

        addActionRow(list, Category.STORAGE, "Content & File Manager",
                "Open File Manager",
                "Browse versions, mods, logs, crash-reports, and backups.",
                "Open",
                () -> navigateToTab(R.id.nav_files));

        addCheckboxRow(list, Category.STORAGE, "Content & File Manager",
                "Verify Mod / Pack SHA-256 Hash",
                "Prefer integrity verification when installing mods or packs.",
                config.autoVerifyModHash,
                checked -> { config.autoVerifyModHash = checked; persistConfig(null); });

        addCheckboxRow(list, Category.STORAGE, "Content & File Manager",
                "Prefer Stable Releases",
                "Filter out alpha/beta mod builds unless selected manually.",
                config.preferReleaseMods,
                checked -> { config.preferReleaseMods = checked; persistConfig(null); });

        addActionRow(list, Category.STORAGE, "Content & File Manager",
                "Mods",
                "Manage installed mods in .minecraft/mods/.",
                "Open",
                () -> openContent(ContentManager.Category.MOD));

        addActionRow(list, Category.STORAGE, "Content & File Manager",
                "Resource Packs",
                "Manage texture packs in .minecraft/resourcepacks/.",
                "Open",
                () -> openContent(ContentManager.Category.RESOURCE_PACK));

        addActionRow(list, Category.STORAGE, "Content & File Manager",
                "Shaders",
                "Manage shader packs in .minecraft/shaderpacks/.",
                "Open",
                () -> openContent(ContentManager.Category.SHADER_PACK));

        // ============================================================
        // 10. ADVANCED
        // ============================================================
        addActionRow(list, Category.ADVANCED, "JVM & Environment",
                "Custom JVM Arguments",
                config.customJvmArgs.isEmpty() ? "No custom arguments set." : config.customJvmArgs,
                "Edit",
                this::showJvmArgsDialog);

        int envCount = LaunchConfig.parseCustomEnvVars(config.customEnvVars).size();
        addActionRow(list, Category.ADVANCED, "JVM & Environment",
                "Custom Environment Variables",
                "KEY=VALUE per line. Protected keys (PATH, LD_PRELOAD, HOME, auth) cannot be overridden.",
                envCount + " var",
                this::showEnvVarsDialog);

        addCheckboxRow(list, Category.ADVANCED, "Security & Integrity",
                "Skip Library Hash Verify",
                "Not recommended — enable only for local developer testing.",
                config.skipLibraryHashVerify,
                checked -> { config.skipLibraryHashVerify = checked; persistConfig(null); });

        addSwitchRow(list, Category.ADVANCED, "Developer & Diagnostics",
                "Debug Logging (Verbose)",
                "Sets org.lwjgl.util.NoChecks=false and enables extra diagnostic output.",
                config.debugLoggingEnabled,
                checked -> { config.debugLoggingEnabled = checked; persistConfig(null); });

        addSwitchRow(list, Category.ADVANCED, "Developer & Diagnostics",
                "Performance Overlay",
                "Send NEXORA_PERF_OVERLAY flag to the engine.",
                config.showPerformanceOverlay,
                checked -> { config.showPerformanceOverlay = checked; persistConfig(null); });

        addSwitchRow(list, Category.ADVANCED, "Developer & Diagnostics",
                "Capture Crash Reports",
                "Automatically save uncaught reports into .minecraft/crash-reports/.",
                config.captureCrashReports,
                checked -> { config.captureCrashReports = checked; persistConfig(null); });

        addActionRow(list, Category.ADVANCED, "Developer & Diagnostics",
                "Run Engine Diagnostics",
                "Inspect ABI, OpenJDK, Renderer, OpenAL, and native .so readiness.",
                "Run",
                this::runEngineDiagnosticsDialog);

        addActionRow(list, Category.ADVANCED, "Developer & Diagnostics",
                "Crash Logs",
                "Read, share, copy, or delete saved crash logs.",
                countCrashReports() + " files",
                this::showCrashLogsDialog);

        addButtonBarRow(list, Category.ADVANCED, "Backup & Reset",
                "Settings Backup",
                "Export or restore full Settings JSON (schema v" + LaunchConfig.SETTINGS_SCHEMA_VERSION + ").",
                "Export JSON", this::backupSettingsToFile,
                "Import JSON", this::showRestoreDialog);

        // ============================================================
        // 11. APPEARANCE
        // ============================================================
        addDropdownRow(list, Category.APPEARANCE, "Theme & Colors",
                "Theme Mode",
                "Applies immediately to the launcher canvas and sidebar.",
                R.drawable.ic_set_appearance,
                formatThemeMode(config.uiThemeMode),
                new String[]{"Dark Navy (NEXORA Default)", "Midnight AMOLED (Deeper Black)"},
                new String[]{"dark_navy", "midnight_amoled"},
                config.uiThemeMode,
                val -> {
                    config.uiThemeMode = val;
                    persistConfig("Theme updated");
                    applyThemeToRoot();
                    renderActiveView();
                });

        addDropdownRow(list, Category.APPEARANCE, "Theme & Colors",
                "Accent Style",
                "Updates active highlights and section headings across Settings.",
                R.drawable.ic_set_appearance,
                formatAccentStyle(config.uiAccentStyle),
                new String[]{"Purple Neon", "Violet Soft", "Cyan Pulse"},
                new String[]{"purple_neon", "violet_soft", "cyan_pulse"},
                config.uiAccentStyle,
                val -> {
                    config.uiAccentStyle = val;
                    persistConfig("Accent updated");
                    updateCategorySelectionStyles();
                    renderActiveView();
                });

        addCheckboxRow(list, Category.APPEARANCE, "Layout & Motion",
                "Compact Density",
                "Reduce row vertical padding so more settings fit on smaller screens.",
                config.uiCompactMode,
                checked -> {
                    config.uiCompactMode = checked;
                    persistConfig(null);
                    renderActiveView();
                });

        addSwitchRow(list, Category.APPEARANCE, "Layout & Motion",
                "UI Transition Animations",
                "Fade transitions between launcher sections (turn off to feel snappier on 3 GB RAM).",
                config.uiAnimationsEnabled,
                checked -> { config.uiAnimationsEnabled = checked; persistConfig(null); });

        addSliderRow(list, Category.APPEARANCE, "Layout & Motion",
                "Settings Font Scale",
                "Adjust text scale inside the Settings panel for readability.",
                Math.round(config.uiFontScale * 100f), 90, 115, 5,
                v -> v + "%",
                v -> {
                    config.uiFontScale = v / 100f;
                    persistConfig(null);
                    renderActiveView();
                });

        // ============================================================
        // 12. ABOUT & UPDATES
        // ============================================================
        addInfoRow(list, Category.ABOUT, "Application",
                "NEXORA Launcher",
                "Package: " + BuildConfig.APPLICATION_ID,
                "v" + BuildConfig.VERSION_NAME);

        addInfoRow(list, Category.ABOUT, "Application",
                "Build Flavor / ABI",
                "Architecture-specific APK build.",
                BuildConfig.TARGET_ARCH_LABEL);

        addInfoRow(list, Category.ABOUT, "Application",
                "Runtime Environment",
                hw.deviceModel + " · " + hw.cpuCores + " cores · " + hw.getGlesLabel(),
                "API " + hw.androidApiLevel);

        addSwitchRow(list, Category.ABOUT, "Updates",
                "Auto-check Updates",
                "Keep update check enabled once an official NEXORA release feed is connected.",
                config.autoCheckUpdates,
                checked -> { config.autoCheckUpdates = checked; persistConfig(null); });

        addActionRow(list, Category.ABOUT, "Updates",
                "Update Status",
                "Manual updates only until an official public release feed URL is configured.",
                "Info",
                () -> new AlertDialog.Builder(requireContext())
                        .setTitle("Update Status")
                        .setMessage("Current version: v" + BuildConfig.VERSION_NAME
                                + "\nNo public auto-update endpoint is configured in this build. "
                                + "Update the APK from the official NEXORA repository releases.")
                        .setPositiveButton("Close", null)
                        .show());

        addActionRow(list, Category.ABOUT, "Diagnostics & Info",
                "Hardware Report",
                hw.deviceModel + " · " + hw.primaryAbi + " · Android " + hw.androidRelease,
                "View",
                this::showHardwareReportDialog);

        addActionRow(list, Category.ABOUT, "Diagnostics & Info",
                "Crash Logs",
                "Inspect crash reports stored in .minecraft/crash-reports/.",
                countCrashReports() + " files",
                this::showCrashLogsDialog);

        addActionRow(list, Category.ABOUT, "Diagnostics & Info",
                "Engine Diagnostics",
                "Verify ABI, OpenJDK, Renderer, OpenAL, and native .so readiness.",
                "Run",
                this::runEngineDiagnosticsDialog);

        addActionRow(list, Category.ABOUT, "Diagnostics & Info",
                "Open Full About & Licenses Page",
                "View open-source attributions and component notices.",
                "Open",
                () -> {
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).openAboutScreen();
                    }
                });

        return list;
    }

    // ------------------------------------------------------------------
    // Row Builders
    // ------------------------------------------------------------------

    private void addDropdownRow(
            List<SettingEntry> list,
            Category cat,
            @Nullable String section,
            String title,
            String desc,
            int iconRes,
            String currentLabel,
            String[] labels,
            String[] values,
            String currentValue,
            ValueCallback<String> onSelected
    ) {
        String search = title + " " + desc + " " + currentLabel + " " + (section != null ? section : "");
        list.add(new SettingEntry(cat, section, search, (inflater, parent, showTag, tagText) -> {
            View row = inflater.inflate(R.layout.item_settings_dropdown, parent, false);
            TextView tvTitle = row.findViewById(R.id.txt_dropdown_title);
            TextView tvTag = row.findViewById(R.id.txt_dropdown_cat_tag);
            TextView tvDesc = row.findViewById(R.id.txt_dropdown_desc);
            ImageView icon = row.findViewById(R.id.img_dropdown_icon);
            TextView tvValue = row.findViewById(R.id.txt_dropdown_value);
            View box = row.findViewById(R.id.btn_dropdown_box);

            tvTitle.setText(title);
            tvTitle.setTextSize(13f * config.uiFontScale);
            tvDesc.setText(desc);
            tvDesc.setTextSize(11f * config.uiFontScale);
            icon.setImageResource(iconRes);
            ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(getAccentColor()));
            tvValue.setText(currentLabel);
            if (showTag) {
                tvTag.setText(tagText);
                tvTag.setVisibility(View.VISIBLE);
            }
            if (config.uiCompactMode) {
                row.setPadding(row.getPaddingStart(), dp(6), row.getPaddingEnd(), dp(6));
            }
            box.setOnClickListener(v -> {
                int checkedIdx = 0;
                for (int i = 0; i < values.length; i++) {
                    if (values[i].equals(currentValue)) {
                        checkedIdx = i;
                        break;
                    }
                }
                new AlertDialog.Builder(requireContext())
                        .setTitle(title)
                        .setSingleChoiceItems(labels, checkedIdx, (dialog, which) -> {
                            dialog.dismiss();
                            onSelected.onValue(values[which]);
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            });
            return row;
        }));
    }

    private void addSwitchRow(
            List<SettingEntry> list,
            Category cat,
            @Nullable String section,
            String title,
            String desc,
            boolean initialValue,
            ToggleCallback callback
    ) {
        String search = title + " " + desc + " " + (section != null ? section : "");
        list.add(new SettingEntry(cat, section, search, (inflater, parent, showTag, tagText) -> {
            View row = inflater.inflate(R.layout.item_settings_switch, parent, false);
            TextView tvTitle = row.findViewById(R.id.txt_switch_title);
            TextView tvTag = row.findViewById(R.id.txt_switch_cat_tag);
            TextView tvDesc = row.findViewById(R.id.txt_switch_desc);
            TextView tvState = row.findViewById(R.id.txt_switch_state);
            SwitchMaterial sw = row.findViewById(R.id.switch_control);

            tvTitle.setText(title);
            tvTitle.setTextSize(13.5f * config.uiFontScale);
            tvDesc.setText(desc);
            tvDesc.setTextSize(11.5f * config.uiFontScale);
            if (showTag) {
                tvTag.setText(tagText);
                tvTag.setVisibility(View.VISIBLE);
            }
            applySwitchTint(sw, initialValue);
            sw.setChecked(initialValue);
            updateSwitchLabel(tvState, initialValue);
            row.setOnClickListener(v -> {
                boolean next = !sw.isChecked();
                sw.setChecked(next);
                applySwitchTint(sw, next);
                updateSwitchLabel(tvState, next);
                callback.onToggle(next);
            });
            return row;
        }));
    }

    private void applySwitchTint(SwitchMaterial sw, boolean checked) {
        if (!isAdded()) return;
        int accent = getAccentColor();
        int trackOff = ContextCompat.getColor(requireContext(), R.color.nexora_border);
        int thumbOff = ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary);
        sw.setThumbTintList(ColorStateList.valueOf(checked ? ContextCompat.getColor(requireContext(), android.R.color.white) : thumbOff));
        sw.setTrackTintList(ColorStateList.valueOf(checked ? accent : trackOff));
    }

    private void updateSwitchLabel(TextView tv, boolean on) {
        tv.setText(on ? "ON" : "OFF");
        tv.setTextColor(on ? getAccentColor() : ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary));
    }

    private void addCheckboxRow(
            List<SettingEntry> list,
            Category cat,
            @Nullable String section,
            String title,
            String desc,
            boolean initialValue,
            ToggleCallback callback
    ) {
        String search = title + " " + desc + " " + (section != null ? section : "");
        list.add(new SettingEntry(cat, section, search, (inflater, parent, showTag, tagText) -> {
            View row = inflater.inflate(R.layout.item_settings_checkbox, parent, false);
            CheckBox cb = row.findViewById(R.id.checkbox_control);
            TextView tvTitle = row.findViewById(R.id.txt_checkbox_title);
            TextView tvTag = row.findViewById(R.id.txt_checkbox_cat_tag);
            TextView tvDesc = row.findViewById(R.id.txt_checkbox_desc);

            tvTitle.setText(title);
            tvTitle.setTextSize(13f * config.uiFontScale);
            tvDesc.setText(desc);
            tvDesc.setTextSize(11f * config.uiFontScale);
            if (showTag) {
                tvTag.setText(tagText);
                tvTag.setVisibility(View.VISIBLE);
            }
            cb.setChecked(initialValue);
            row.setOnClickListener(v -> {
                boolean next = !cb.isChecked();
                cb.setChecked(next);
                callback.onToggle(next);
            });
            return row;
        }));
    }

    private void addSliderRow(
            List<SettingEntry> list,
            Category cat,
            @Nullable String section,
            String title,
            String desc,
            int currentValue,
            int min,
            int max,
            int step,
            ValueFormatter formatter,
            ValueCallback<Integer> onCommit
    ) {
        String search = title + " " + desc + " " + (section != null ? section : "");
        final int safeStep = Math.max(1, step);
        final int safeMax = Math.max(min, max);
        final int steps = Math.max(1, (safeMax - min) / safeStep);
        final int clampedCurrent = Math.max(min, Math.min(safeMax, currentValue));
        final int initProgress = Math.min(steps, Math.max(0, (clampedCurrent - min) / safeStep));

        list.add(new SettingEntry(cat, section, search, (inflater, parent, showTag, tagText) -> {
            View row = inflater.inflate(R.layout.item_settings_slider, parent, false);
            TextView tvTitle = row.findViewById(R.id.txt_slider_title);
            TextView tvTag = row.findViewById(R.id.txt_slider_cat_tag);
            TextView tvDesc = row.findViewById(R.id.txt_slider_desc);
            TextView tvVal = row.findViewById(R.id.txt_slider_value);
            SeekBar seek = row.findViewById(R.id.seek_control);

            tvTitle.setText(title);
            tvTitle.setTextSize(13.5f * config.uiFontScale);
            tvDesc.setText(desc);
            tvDesc.setTextSize(11.5f * config.uiFontScale);
            tvVal.setTextColor(getAccentColor());
            if (showTag) {
                tvTag.setText(tagText);
                tvTag.setVisibility(View.VISIBLE);
            }
            seek.setMax(steps);
            seek.setProgress(initProgress);
            tvVal.setText(formatter.format(clampedCurrent));

            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    tvVal.setText(formatter.format(min + (progress * safeStep)));
                }

                @Override public void onStartTrackingTouch(SeekBar seekBar) {}

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    onCommit.onValue(min + (seekBar.getProgress() * safeStep));
                }
            });
            return row;
        }));
    }

    private void addActionRow(
            List<SettingEntry> list,
            Category cat,
            @Nullable String section,
            String title,
            String desc,
            String valueText,
            Runnable onClick
    ) {
        String search = title + " " + desc + " " + valueText + " " + (section != null ? section : "");
        list.add(new SettingEntry(cat, section, search, (inflater, parent, showTag, tagText) -> {
            View row = inflater.inflate(R.layout.item_settings_row, parent, false);
            bindStandardRow(row, title, desc, valueText, showTag, tagText, true);
            row.setOnClickListener(v -> onClick.run());
            return row;
        }));
    }

    private void addInfoRow(
            List<SettingEntry> list,
            Category cat,
            @Nullable String section,
            String title,
            String desc,
            String valueText
    ) {
        String search = title + " " + desc + " " + valueText + " " + (section != null ? section : "");
        list.add(new SettingEntry(cat, section, search, (inflater, parent, showTag, tagText) -> {
            View row = inflater.inflate(R.layout.item_settings_row, parent, false);
            bindStandardRow(row, title, desc, valueText, showTag, tagText, false);
            row.setClickable(false);
            row.setFocusable(false);
            return row;
        }));
    }

    private void addWarningBanner(
            List<SettingEntry> list,
            Category cat,
            @Nullable String section,
            String message,
            boolean clickableOpenInstaller
    ) {
        String search = message + " warning compatibility abi";
        list.add(new SettingEntry(cat, section, search, (inflater, parent, showTag, tagText) -> {
            View banner = inflater.inflate(R.layout.item_settings_warning_banner, parent, false);
            TextView tvMsg = banner.findViewById(R.id.txt_banner_message);
            tvMsg.setText(message);
            tvMsg.setTextSize(11.5f * config.uiFontScale);
            if (clickableOpenInstaller) {
                banner.setClickable(true);
                banner.setFocusable(true);
                banner.setOnClickListener(v -> openInstallerFromSettings());
            }
            return banner;
        }));
    }

    private void addButtonBarRow(
            List<SettingEntry> list,
            Category cat,
            @Nullable String section,
            String searchTitle,
            String searchDesc,
            String primaryLabel,
            Runnable primaryAction,
            String secondaryLabel,
            Runnable secondaryAction
    ) {
        addTripleButtonBarRow(list, cat, section, searchTitle, searchDesc,
                primaryLabel, primaryAction, secondaryLabel, secondaryAction, null, null);
    }

    private void addTripleButtonBarRow(
            List<SettingEntry> list,
            Category cat,
            @Nullable String section,
            String searchTitle,
            String searchDesc,
            String primaryLabel,
            Runnable primaryAction,
            String secondaryLabel,
            Runnable secondaryAction,
            @Nullable String tertiaryLabel,
            @Nullable Runnable tertiaryAction
    ) {
        String search = searchTitle + " " + searchDesc + " " + primaryLabel + " " + secondaryLabel
                + (tertiaryLabel != null ? " " + tertiaryLabel : "");
        list.add(new SettingEntry(cat, section, search, (inflater, parent, showTag, tagText) -> {
            View bar = inflater.inflate(R.layout.item_settings_button_bar, parent, false);
            View btnPrimary = bar.findViewById(R.id.btn_bar_primary);
            TextView tvPrimary = bar.findViewById(R.id.txt_bar_primary);
            View btnSecondary = bar.findViewById(R.id.btn_bar_secondary);
            TextView tvSecondary = bar.findViewById(R.id.txt_bar_secondary);
            View btnTertiary = bar.findViewById(R.id.btn_bar_tertiary);
            TextView tvTertiary = bar.findViewById(R.id.txt_bar_tertiary);

            tvPrimary.setText(primaryLabel);
            btnPrimary.setOnClickListener(v -> primaryAction.run());
            tvSecondary.setText(secondaryLabel);
            btnSecondary.setOnClickListener(v -> secondaryAction.run());
            if (tertiaryLabel != null && tertiaryAction != null && btnTertiary != null && tvTertiary != null) {
                btnTertiary.setVisibility(View.VISIBLE);
                tvTertiary.setText(tertiaryLabel);
                btnTertiary.setOnClickListener(v -> tertiaryAction.run());
            }
            return bar;
        }));
    }

    private void addTableRow(
            List<SettingEntry> list,
            Category cat,
            @Nullable String section,
            String headerCol1,
            String headerCol2,
            String headerStatus,
            String searchKeywords,
            List<TableRowData> rows
    ) {
        list.add(new SettingEntry(cat, section, searchKeywords, (inflater, parent, showTag, tagText) -> {
            LinearLayout wrapper = new LinearLayout(requireContext());
            wrapper.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams wrapperLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            wrapperLp.setMargins(dp(18), dp(6), dp(18), dp(8));
            wrapper.setLayoutParams(wrapperLp);
            wrapper.setBackgroundResource(R.drawable.bg_settings_table);

            // Header row
            LinearLayout header = new LinearLayout(requireContext());
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(dp(12), dp(8), dp(8), dp(8));

            View spacer = new View(requireContext());
            spacer.setLayoutParams(new LinearLayout.LayoutParams(dp(26), dp(1)));
            header.addView(spacer);
            header.addView(makeTableHeaderCell(headerCol1, 1.15f));
            header.addView(makeTableHeaderCell(headerCol2, 0.95f));
            header.addView(makeTableHeaderCell(headerStatus, 1.35f));

            TextView actionHdr = new TextView(requireContext());
            actionHdr.setLayoutParams(new LinearLayout.LayoutParams(dp(28), ViewGroup.LayoutParams.WRAP_CONTENT));
            actionHdr.setGravity(Gravity.CENTER);
            actionHdr.setText("");
            header.addView(actionHdr);
            wrapper.addView(header);

            View hdrDiv = new View(requireContext());
            hdrDiv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
            hdrDiv.setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.nexora_divider));
            wrapper.addView(hdrDiv);

            for (int i = 0; i < rows.size(); i++) {
                TableRowData item = rows.get(i);
                View r = inflater.inflate(R.layout.item_settings_table_row, wrapper, false);
                ImageView icon = r.findViewById(R.id.img_table_icon);
                TextView col1 = r.findViewById(R.id.txt_table_col1);
                TextView col2 = r.findViewById(R.id.txt_table_col2);
                ImageView statusIcon = r.findViewById(R.id.img_table_status);
                TextView statusTxt = r.findViewById(R.id.txt_table_status);
                ImageView btnAction = r.findViewById(R.id.btn_table_action);
                View div = r.findViewById(R.id.divider_table_row);

                icon.setImageResource(item.iconRes);
                ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(getAccentColor()));
                col1.setText(item.col1);
                col2.setText(item.col2);
                statusIcon.setImageResource(item.statusOk ? R.drawable.ic_set_check_ok : R.drawable.ic_set_warning);
                ImageViewCompat.setImageTintList(statusIcon, ColorStateList.valueOf(
                        ContextCompat.getColor(requireContext(), item.statusOk ? R.color.nexora_ok : R.color.nexora_danger)
                ));
                statusTxt.setText(item.statusText);
                statusTxt.setTextColor(ContextCompat.getColor(requireContext(),
                        item.statusOk ? R.color.nexora_ok : R.color.nexora_danger));
                if (item.actionListener != null) {
                    btnAction.setOnClickListener(item.actionListener);
                    r.setOnClickListener(item.actionListener);
                } else {
                    btnAction.setVisibility(View.INVISIBLE);
                }
                if (i == rows.size() - 1) {
                    div.setVisibility(View.GONE);
                }
                wrapper.addView(r);
            }
            return wrapper;
        }));
    }

    private TextView makeTableHeaderCell(String label, float weight) {
        TextView tv = new TextView(requireContext());
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight));
        tv.setText(label);
        tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary));
        tv.setTextSize(10.5f);
        tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    private void bindStandardRow(
            View row,
            String title,
            String desc,
            String valueText,
            boolean showTag,
            String tagText,
            boolean clickable
    ) {
        TextView tvTitle = row.findViewById(R.id.txt_row_title);
        TextView tvTag = row.findViewById(R.id.txt_row_cat_tag);
        TextView tvDesc = row.findViewById(R.id.txt_row_desc);
        TextView tvValue = row.findViewById(R.id.txt_row_value);
        ImageView chevron = row.findViewById(R.id.img_row_chevron);

        tvTitle.setText(title);
        tvTitle.setTextSize(13.5f * config.uiFontScale);
        tvDesc.setText(desc);
        tvDesc.setTextSize(11.5f * config.uiFontScale);
        tvValue.setText(valueText);
        tvValue.setTextColor(getAccentColor());
        if (showTag) {
            tvTag.setText(tagText);
            tvTag.setVisibility(View.VISIBLE);
        }
        chevron.setVisibility(clickable ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------------
    // Interactive Dialogs & Backend Actions
    // ------------------------------------------------------------------

    private void showRuntimeRowMenu(View anchor, JavaRuntimeManager.RuntimeEntry rt) {
        PopupMenu popup = new PopupMenu(requireContext(), anchor);
        Menu menu = popup.getMenu();
        if (rt.compatibleWithDevice) {
            menu.add(0, 1, 0, "Set as Default");
        }
        menu.add(0, 2, 1, "View Details");
        menu.add(0, 3, 2, "Verify Runtime");
        if (rt.complete && rt.compatibleWithDevice) {
            menu.add(0, 4, 3, "Execute JAR with this Runtime");
        }
        if (!rt.complete && !rt.isCustom && rt.compatibleWithDevice) {
            menu.add(0, 5, 4, "Download / Install");
        }
        if (rt.directory != null && rt.directory.exists()) {
            menu.add(0, 6, 5, "Delete Runtime");
        }
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    setDefaultRuntime(rt);
                    return true;
                case 2:
                    showRuntimeDetailsDialog(rt);
                    return true;
                case 3:
                    verifySingleRuntimeDialog(rt);
                    return true;
                case 4:
                    startExecuteJarFlow(rt.id);
                    return true;
                case 5:
                    openInstallerFromSettings();
                    return true;
                case 6:
                    confirmDeleteRuntime(rt);
                    return true;
                default:
                    return false;
            }
        });
        popup.show();
    }

    private void setDefaultRuntime(JavaRuntimeManager.RuntimeEntry rt) {
        if (!rt.compatibleWithDevice) {
            Toast.makeText(requireContext(), rt.displayName + " is incompatible with " + hw.primaryAbi + ".", Toast.LENGTH_LONG).show();
            return;
        }
        config.autoSelectJava = false;
        if (rt.isCustom) {
            config.selectedRuntimeId = rt.id;
            if (rt.javaMajor > 0) config.javaMajor = rt.javaMajor;
        } else {
            config.selectedRuntimeId = "";
            config.javaMajor = rt.javaMajor;
        }
        persistConfig("Default: " + rt.displayName);
        renderActiveView();
    }

    private void showRuntimeManagerDialog() {
        List<JavaRuntimeManager.RuntimeEntry> runtimes = runtimeManager.listAllRuntimes();
        String activeMc = NexoraSessionState.get().getSelectedVersionId();
        JavaRuntimeManager.RuntimeEntry activeRt = runtimeManager.resolveRuntimeEntry(config, activeMc);
        String[] labels = new String[runtimes.size()];
        for (int i = 0; i < runtimes.size(); i++) {
            JavaRuntimeManager.RuntimeEntry rt = runtimes.get(i);
            boolean isDef = activeRt != null && activeRt.id.equals(rt.id);
            String state = !rt.compatibleWithDevice ? "Incompatible"
                    : (rt.complete ? "Installed" : "Missing");
            labels[i] = rt.displayName + (isDef ? " [Default]" : "")
                    + "\n" + rt.abiLabel + " · v" + rt.versionString + " · " + state;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Runtime Manager (" + runtimes.size() + ")")
                .setItems(labels, (d, which) -> showRuntimeDetailsDialog(runtimes.get(which)))
                .setPositiveButton("Import", (d, w) -> showImportRuntimeDialog())
                .setNeutralButton("Download", (d, w) -> openInstallerFromSettings())
                .setNegativeButton("Close", null)
                .show();
    }

    private void showRuntimeDetailsDialog(JavaRuntimeManager.RuntimeEntry rt) {
        String activeMc = NexoraSessionState.get().getSelectedVersionId();
        boolean inUse = runtimeManager.isRuntimeProtectedInUse(rt, config, activeMc);
        StringBuilder sb = new StringBuilder();
        sb.append("Name: ").append(rt.displayName).append('\n');
        sb.append("ID: ").append(rt.id).append('\n');
        sb.append("Type: ").append(rt.isCustom ? "Imported (Custom)" : "Managed OpenJDK").append('\n');
        sb.append("Version: ").append(rt.versionString).append('\n');
        sb.append("Vendor: ").append(rt.vendor).append('\n');
        sb.append("Runtime ABI: ").append(rt.abiLabel).append(" (").append(rt.abi).append(")\n");
        sb.append("Device ABI: ").append(RuntimeArchiveUtils.toFriendlyAbiLabel(hw.primaryAbi)).append(" (").append(hw.primaryAbi).append(")\n");
        sb.append("Compatible: ").append(rt.compatibleWithDevice ? "Yes" : "No").append('\n');
        sb.append("Status: ").append(rt.complete ? "Complete" : "Incomplete / Missing").append('\n');
        sb.append("Active Default: ").append(inUse ? "Yes (Protected)" : "No").append('\n');
        sb.append("Disk Usage: ").append(DeviceHardwareInspector.formatBytes(rt.totalBytes))
                .append(" (").append(rt.fileCount).append(" files)\n");
        sb.append("Path: ").append(rt.directory.getAbsolutePath());
        if (!rt.missingFiles.isEmpty()) {
            sb.append("\nMissing: ").append(rt.missingFiles);
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext())
                .setTitle(rt.displayName)
                .setMessage(sb.toString())
                .setPositiveButton("Verify", (d, w) -> verifySingleRuntimeDialog(rt));
        if (rt.compatibleWithDevice && !inUse) {
            builder.setNeutralButton("Set Default", (d, w) -> setDefaultRuntime(rt));
        } else if (rt.directory.exists() && !inUse) {
            builder.setNeutralButton("Delete", (d, w) -> confirmDeleteRuntime(rt));
        }
        builder.setNegativeButton("Close", null).show();
    }

    private void showImportRuntimeDialog() {
        String[] options = new String[]{
                "Import ZIP Archive (.zip)",
                "Import TAR.XZ Archive (.tar.xz / .txz)",
                "Import Runtime Folder (Directory)"
        };
        new AlertDialog.Builder(requireContext())
                .setTitle("Import Java Runtime")
                .setItems(options, (d, which) -> {
                    try {
                        if (which == 0) {
                            pickZipLauncher.launch(new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"});
                        } else if (which == 1) {
                            pickTarXzLauncher.launch(new String[]{"application/x-xz", "application/x-tar", "application/octet-stream", "*/*"});
                        } else {
                            pickFolderLauncher.launch(null);
                        }
                    } catch (Exception e) {
                        Toast.makeText(requireContext(), "No file picker available: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void importRuntimeFromUri(Uri uri, String kind) {
        if (!isAdded()) return;
        String displayName = queryDisplayName(uri);
        showProgressDialog("Importing Java Runtime", "Preparing " + displayName + "...");

        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            RuntimeArchiveUtils.ProgressCallback cb = msg -> mainHandler.post(() -> {
                if (activeProgressText != null) activeProgressText.setText(msg);
            });
            try {
                final JavaRuntimeManager.RuntimeEntry imported;
                if ("folder".equals(kind)) {
                    imported = runtimeManager.importRuntimeFromFolder(uri, displayName, cb);
                } else {
                    try (InputStream in = requireContext().getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new IOException("Cannot open selected file.");
                        if ("tar.xz".equals(kind) || displayName.toLowerCase(Locale.US).endsWith(".tar.xz")
                                || displayName.toLowerCase(Locale.US).endsWith(".txz")
                                || displayName.toLowerCase(Locale.US).endsWith(".xz")) {
                            imported = runtimeManager.importRuntimeFromTarXz(in, displayName, cb);
                        } else {
                            imported = runtimeManager.importRuntimeFromZip(in, displayName, cb);
                        }
                    }
                }
                mainHandler.post(() -> {
                    dismissProgressDialog();
                    if (!isAdded()) return;
                    showSavedPill("Runtime imported", R.color.nexora_ok);
                    renderActiveView();
                    new AlertDialog.Builder(requireContext())
                            .setTitle("Runtime Imported & Verified")
                            .setMessage("Added: " + imported.displayName
                                    + "\nVersion: " + imported.versionString
                                    + "\nABI: " + imported.abiLabel + " (" + imported.abi + ")"
                                    + "\nSize: " + DeviceHardwareInspector.formatBytes(imported.totalBytes))
                            .setPositiveButton("Set as Default", (d, w) -> setDefaultRuntime(imported))
                            .setNeutralButton("Verify Details", (d, w) -> verifySingleRuntimeDialog(imported))
                            .setNegativeButton("Close", null)
                            .show();
                });
            } catch (Exception ex) {
                mainHandler.post(() -> {
                    dismissProgressDialog();
                    if (!isAdded()) return;
                    new AlertDialog.Builder(requireContext())
                            .setTitle("Import Failed")
                            .setMessage("The selected runtime was rejected and not installed:\n\n" + ex.getMessage())
                            .setPositiveButton("Close", null)
                            .show();
                });
            }
        });
    }

    private void confirmDeleteRuntime(JavaRuntimeManager.RuntimeEntry rt) {
        String activeMc = NexoraSessionState.get().getSelectedVersionId();
        if (runtimeManager.isRuntimeProtectedInUse(rt, config, activeMc)) {
            new AlertDialog.Builder(requireContext())
                    .setTitle("Runtime Protected")
                    .setMessage(rt.displayName + " is currently active/default. Select a different runtime first before deleting it.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Delete Runtime?")
                .setMessage("Permanently remove:\n" + rt.displayName
                        + "\nABI: " + rt.abiLabel + " · Size: " + DeviceHardwareInspector.formatBytes(rt.totalBytes)
                        + "\n\nWorlds, mods, and settings will not be deleted.")
                .setPositiveButton("Delete", (d, w) -> {
                    try {
                        runtimeManager.deleteRuntime(rt, config, activeMc);
                        showSavedPill("Runtime deleted", R.color.nexora_ok);
                        renderActiveView();
                    } catch (Exception ex) {
                        new AlertDialog.Builder(requireContext())
                                .setTitle("Delete Failed")
                                .setMessage(ex.getMessage())
                                .setPositiveButton("Close", null)
                                .show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void verifySingleRuntimeDialog(JavaRuntimeManager.RuntimeEntry rt) {
        showProgressDialog("Verifying Runtime", "Checking executable, ABI, version, native libs, and integrity...");
        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            JavaRuntimeManager.VerificationReport report = runtimeManager.verifyRuntime(rt, true);
            StringBuilder sb = new StringBuilder();
            sb.append("Runtime: ").append(rt.displayName).append(" (").append(rt.abiLabel).append(")\n\n");
            for (JavaRuntimeManager.VerificationCheck c : report.checks) {
                String badge = c.status == JavaRuntimeManager.CheckStatus.PASS ? "[PASS]"
                        : c.status == JavaRuntimeManager.CheckStatus.WARN ? "[WARN]" : "[FAIL]";
                sb.append(badge).append(" ").append(c.title).append('\n').append(c.detail).append("\n\n");
            }
            if (report.javaBinSha256 != null) {
                sb.append("bin/java SHA-256:\n").append(report.javaBinSha256);
            }
            final String text = sb.toString();
            mainHandler.post(() -> {
                dismissProgressDialog();
                if (!isAdded()) return;
                new AlertDialog.Builder(requireContext())
                        .setTitle(report.passed ? "Verification Passed" : "Verification Issues Found")
                        .setMessage(text)
                        .setPositiveButton("Copy", (d, w) -> copyTextToClipboard("NEXORA Runtime Verification", text))
                        .setNegativeButton("Close", null)
                        .show();
            });
        });
    }

    private void verifyAllRuntimesDialog() {
        showProgressDialog("Verifying All Runtimes", "Inspecting installed runtimes...");
        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            List<JavaRuntimeManager.RuntimeEntry> list = runtimeManager.listAllRuntimes();
            StringBuilder sb = new StringBuilder();
            for (JavaRuntimeManager.RuntimeEntry rt : list) {
                if (!rt.directory.exists()) {
                    sb.append("[MISSING] ").append(rt.displayName).append(" (").append(rt.abiLabel).append(")\n");
                    continue;
                }
                JavaRuntimeManager.VerificationReport r = runtimeManager.verifyRuntime(rt, false);
                sb.append(r.passed ? "[PASS] " : "[FAIL] ").append(rt.displayName)
                        .append(" (").append(rt.abiLabel).append(" · v").append(rt.versionString).append(")\n");
                for (JavaRuntimeManager.VerificationCheck c : r.checks) {
                    if (c.status != JavaRuntimeManager.CheckStatus.PASS) {
                        sb.append("   - ").append(c.title).append(": ").append(c.detail).append('\n');
                    }
                }
            }
            final String text = sb.toString();
            mainHandler.post(() -> {
                dismissProgressDialog();
                if (!isAdded()) return;
                new AlertDialog.Builder(requireContext())
                        .setTitle("All Runtimes Verification")
                        .setMessage(text)
                        .setPositiveButton("Copy", (d, w) -> copyTextToClipboard("NEXORA Runtimes Report", text))
                        .setNegativeButton("Close", null)
                        .show();
            });
        });
    }

    private void startExecuteJarFlow(@Nullable String preselectedRuntimeId) {
        List<JavaRuntimeManager.RuntimeEntry> compatible = runtimeManager.getCompatibleInstalledRuntimes();
        if (compatible.isEmpty()) {
            new AlertDialog.Builder(requireContext())
                    .setTitle("No Compatible Runtime Installed")
                    .setMessage("Install or import a Java runtime matching " + hw.primaryAbi + " before executing a JAR.")
                    .setPositiveButton("Import", (d, w) -> showImportRuntimeDialog())
                    .setNeutralButton("Download", (d, w) -> openInstallerFromSettings())
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        pendingJarRuntimeId = preselectedRuntimeId;
        try {
            pickJarLauncher.launch(new String[]{"application/java-archive", "application/octet-stream", "*/*"});
        } catch (Exception e) {
            Toast.makeText(requireContext(), "No file picker available: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void handlePickedJarUri(Uri uri) {
        String name = queryDisplayName(uri);
        if (!name.toLowerCase(Locale.US).endsWith(".jar")) {
            Toast.makeText(requireContext(), "Please select a .jar file.", Toast.LENGTH_LONG).show();
            return;
        }
        File runnerDir = new File(requireContext().getFilesDir(), "jar_runner");
        if (!runnerDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            runnerDir.mkdirs();
        }
        String safeName = name.replaceAll("[^A-Za-z0-9._-]", "_");
        File jarCopy = new File(runnerDir, safeName);
        showProgressDialog("Inspecting JAR", "Copying " + name + "...");
        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try (InputStream in = requireContext().getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(jarCopy)) {
                if (in == null) throw new IOException("Cannot read selected JAR.");
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
            } catch (Exception ex) {
                mainHandler.post(() -> {
                    dismissProgressDialog();
                    if (!isAdded()) return;
                    new AlertDialog.Builder(requireContext())
                            .setTitle("JAR Import Error")
                            .setMessage(ex.getMessage())
                            .setPositiveButton("Close", null)
                            .show();
                });
                return;
            }
            RuntimeArchiveUtils.JarInfo info = RuntimeArchiveUtils.inspectJarManifest(jarCopy);
            mainHandler.post(() -> {
                dismissProgressDialog();
                if (!isAdded()) return;
                if (!info.validJar) {
                    new AlertDialog.Builder(requireContext())
                            .setTitle("Invalid JAR")
                            .setMessage(info.error != null ? info.error : "Selected file is not a valid JAR archive.")
                            .setPositiveButton("Close", null)
                            .show();
                    return;
                }
                showExecuteJarConfigDialog(jarCopy, info);
            });
        });
    }

    private void showExecuteJarConfigDialog(File jarFile, RuntimeArchiveUtils.JarInfo info) {
        List<JavaRuntimeManager.RuntimeEntry> compatible = runtimeManager.getCompatibleInstalledRuntimes();
        if (compatible.isEmpty()) {
            Toast.makeText(requireContext(), "No compatible installed runtime available.", Toast.LENGTH_LONG).show();
            return;
        }
        final int[] selectedIdx = new int[]{0};
        String[] rtLabels = new String[compatible.size()];
        for (int i = 0; i < compatible.size(); i++) {
            JavaRuntimeManager.RuntimeEntry rt = compatible.get(i);
            rtLabels[i] = rt.displayName + " (" + rt.abiLabel + " · v" + rt.versionString + ")";
            if (pendingJarRuntimeId != null && pendingJarRuntimeId.equals(rt.id)) {
                selectedIdx[0] = i;
            }
        }
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(6));

        TextView tvInfo = new TextView(requireContext());
        tvInfo.setText("File: " + jarFile.getName()
                + "\nMain-Class: " + (info.mainClass != null ? info.mainClass : "(Missing — not executable)")
                + "\nNote: Runs headless via ProcessBuilder. GUI installers need native X11/CacioCavallo.");
        tvInfo.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary));
        tvInfo.setTextSize(11.5f);
        box.addView(tvInfo);

        EditText etArgs = createMonospaceEditor("", "Program arguments (optional)");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        box.addView(etArgs, lp);

        new AlertDialog.Builder(requireContext())
                .setTitle("Execute JAR — Select Runtime")
                .setSingleChoiceItems(rtLabels, selectedIdx[0], (d, which) -> selectedIdx[0] = which)
                .setView(box)
                .setPositiveButton("Run JAR", (d, w) -> runJarWithDialog(
                        compatible.get(selectedIdx[0]),
                        jarFile,
                        config.customJvmArgs,
                        etArgs.getText().toString()
                ))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void runJarWithDialog(
            JavaRuntimeManager.RuntimeEntry runtime,
            File jarFile,
            String jvmArgs,
            String progArgs
    ) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        showProgressDialog("Executing " + jarFile.getName(), "Using " + runtime.displayName + " (" + runtime.abiLabel + ")...");
        if (activeProgressDialog != null) {
            activeProgressDialog.setButton(AlertDialog.BUTTON_NEGATIVE, "Cancel", (d, w) -> cancelled.set(true));
        }
        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            JarExecutor.ExecutionResult res = JarExecutor.executeJar(
                    requireContext(), runtime, jarFile, jvmArgs, progArgs, 60, cancelled,
                    line -> mainHandler.post(() -> {
                        if (activeProgressText != null) activeProgressText.setText(line);
                    })
            );
            mainHandler.post(() -> {
                dismissProgressDialog();
                if (!isAdded()) return;
                StringBuilder msg = new StringBuilder();
                if (res.error != null && !res.error.isEmpty()) {
                    msg.append("Error: ").append(res.error).append("\n\n");
                }
                msg.append("Exit Code: ").append(res.exitCode).append("\n\n");
                if (res.output != null && !res.output.trim().isEmpty()) {
                    msg.append(res.output.length() > 6000 ? res.output.substring(0, 6000) + "\n...[truncated]" : res.output);
                } else {
                    msg.append("(No console output)");
                }
                final String finalMsg = msg.toString();
                new AlertDialog.Builder(requireContext())
                        .setTitle(res.started && res.exitCode == 0 ? "JAR Finished Successfully" : "JAR Execution Failed")
                        .setMessage(finalMsg)
                        .setPositiveButton("Copy Output", (d, w) -> copyTextToClipboard("JAR Output", finalMsg))
                        .setNegativeButton("Close", null)
                        .show();
            });
        });
    }

    private void showProgressDialog(String title, String message) {
        dismissProgressDialog();
        activeProgressText = new TextView(requireContext());
        activeProgressText.setText(message);
        activeProgressText.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_primary));
        activeProgressText.setTextSize(12.5f);
        activeProgressText.setPadding(dp(20), dp(16), dp(20), dp(16));
        activeProgressDialog = new AlertDialog.Builder(requireContext())
                .setTitle(title)
                .setView(activeProgressText)
                .setCancelable(false)
                .create();
        activeProgressDialog.show();
    }

    private void dismissProgressDialog() {
        if (activeProgressDialog != null && activeProgressDialog.isShowing()) {
            try {
                activeProgressDialog.dismiss();
            } catch (Exception ignored) {
                // Ignored if detached
            }
        }
        activeProgressDialog = null;
        activeProgressText = null;
    }

    private String queryDisplayName(Uri uri) {
        String fallback = uri.getLastPathSegment() != null ? uri.getLastPathSegment() : "runtime";
        int slash = fallback.lastIndexOf('/');
        if (slash >= 0 && slash + 1 < fallback.length()) {
            fallback = fallback.substring(slash + 1);
        }
        try (Cursor c = requireContext().getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.trim().isEmpty()) return n.trim();
            }
        } catch (Exception ignored) {
            // Fall back to segment
        }
        return fallback;
    }

    private void showGamepadTestDialog() {
        List<String> controllers = new ArrayList<>();
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice dev = InputDevice.getDevice(id);
            if (dev == null) continue;
            int src = dev.getSources();
            if ((src & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                    || (src & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
                controllers.add(dev.getName());
            }
        }
        StringBuilder sb = new StringBuilder();
        if (controllers.isEmpty()) {
            sb.append("No external gamepads currently detected.\n\n");
            sb.append("Connect a Bluetooth or USB controller and press any button or move a stick.");
        } else {
            sb.append("Detected controller(s):\n");
            for (String name : controllers) {
                sb.append("• ").append(name).append('\n');
            }
            sb.append("\nPress a button or move a stick below to verify live events.");
        }
        final TextView tvStatus = new TextView(requireContext());
        tvStatus.setText(sb.toString());
        tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_primary));
        tvStatus.setTextSize(12.5f);
        tvStatus.setPadding(dp(20), dp(14), dp(20), dp(14));

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle("Gamepad Tester")
                .setView(tvStatus)
                .setPositiveButton("Close", null)
                .create();
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN
                    && ((event.getSource() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                    || (event.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK)) {
                tvStatus.setText("Button detected: " + KeyEvent.keyCodeToString(keyCode)
                        + "\nPreset: " + formatGamepadPreset(config.gamepadButtonPreset));
                return true;
            }
            return false;
        });
        tvStatus.setFocusableInTouchMode(true);
        tvStatus.setOnGenericMotionListener((v, event) -> {
            if ((event.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
                float lx = event.getAxisValue(MotionEvent.AXIS_X);
                float ly = event.getAxisValue(MotionEvent.AXIS_Y);
                float rx = event.getAxisValue(MotionEvent.AXIS_Z);
                float ry = event.getAxisValue(MotionEvent.AXIS_RZ);
                tvStatus.setText(String.format(Locale.US,
                        "Left Stick:  X=%.2f  Y=%.2f\nRight Stick: X=%.2f  Y=%.2f\nDeadzone: %.0f%%",
                        lx, ly, rx, ry, config.gamepadDeadzone * 100f));
                return true;
            }
            return false;
        });
        dialog.show();
    }

    private void showJvmArgsDialog() {
        EditText input = createMonospaceEditor(config.customJvmArgs, "-XX:+UseG1GC -XX:+UnlockExperimentalVMOptions");
        new AlertDialog.Builder(requireContext())
                .setTitle("Custom JVM Arguments")
                .setMessage("Space-separated flags. -Xms and -Xmx are managed automatically by Memory settings.")
                .setView(wrapDialogInput(input))
                .setPositiveButton("Save", (d, w) -> {
                    config.customJvmArgs = LaunchConfig.sanitizeJvmArgs(input.getText().toString());
                    persistConfig("JVM args saved");
                    renderActiveView();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showEnvVarsDialog() {
        EditText input = createMonospaceEditor(config.customEnvVars, "MESA_DEBUG=0\nLIBGL_BATCH=1");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setMinLines(4);
        new AlertDialog.Builder(requireContext())
                .setTitle("Custom Environment Variables")
                .setMessage("One KEY=VALUE per line. Protected keys (PATH, LD_LIBRARY_PATH, LD_PRELOAD, HOME, JAVA_HOME, auth) are blocked automatically.")
                .setView(wrapDialogInput(input))
                .setPositiveButton("Save", (d, w) -> {
                    String raw = input.getText().toString().trim();
                    int validCount = LaunchConfig.parseCustomEnvVars(raw).size();
                    config.customEnvVars = raw;
                    persistConfig(validCount + " env var valid");
                    renderActiveView();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void backupSettingsToFile() {
        try {
            String json = config.toJson();
            File backupsDir = fileManager.getBackupsDir();
            if (!backupsDir.exists() && !backupsDir.mkdirs()) {
                throw new IOException("Cannot create backups directory.");
            }
            String ts = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(new Date());
            File outFile = new File(backupsDir, "nexora-settings-" + ts + ".json");
            try (FileWriter fw = new FileWriter(outFile)) {
                fw.write(json);
            }
            showSavedPill("Backup created", R.color.nexora_ok);

            new AlertDialog.Builder(requireContext())
                    .setTitle("Backup Saved")
                    .setMessage("Saved to:\n" + outFile.getAbsolutePath())
                    .setPositiveButton("Copy JSON", (d, w) -> copyTextToClipboard("NEXORA Settings Backup", json))
                    .setNeutralButton("Share", (d, w) -> sharePlainText("NEXORA Settings Backup", json))
                    .setNegativeButton("Close", null)
                    .show();
        } catch (Exception ex) {
            new AlertDialog.Builder(requireContext())
                    .setTitle("Backup Failed")
                    .setMessage(ex.getMessage())
                    .setPositiveButton("Close", null)
                    .show();
        }
    }

    private void showRestoreDialog() {
        File backupsDir = fileManager.getBackupsDir();
        File[] files = backupsDir.exists() ? backupsDir.listFiles((dir, name) -> name.endsWith(".json")) : null;
        if (files != null && files.length > 0) {
            Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            String[] choices = new String[files.length + 1];
            for (int i = 0; i < files.length; i++) {
                choices[i] = files[i].getName();
            }
            choices[files.length] = "Paste JSON manually...";
            new AlertDialog.Builder(requireContext())
                    .setTitle("Restore Settings")
                    .setItems(choices, (d, which) -> {
                        if (which == files.length) {
                            showPasteRestoreDialog();
                        } else {
                            restoreFromFile(files[which]);
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            showPasteRestoreDialog();
        }
    }

    private void showPasteRestoreDialog() {
        EditText input = createMonospaceEditor("", "{\"schemaVersion\":3,...}");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setMinLines(5);
        new AlertDialog.Builder(requireContext())
                .setTitle("Paste Settings Backup JSON")
                .setView(wrapDialogInput(input))
                .setPositiveButton("Restore", (d, w) -> applyRestoreJson(input.getText().toString()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void restoreFromFile(File file) {
        try {
            applyRestoreJson(readFileText(file));
        } catch (IOException ex) {
            Toast.makeText(requireContext(), "Failed to read backup: " + ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void applyRestoreJson(String json) {
        try {
            LaunchConfig restored = LaunchConfig.fromJson(
                    json,
                    NexoraSessionState.get().getSelectedVersionId(),
                    hw.primaryAbi
            );
            config = restored;
            persistConfig("Settings restored");
            applyThemeToRoot();
            updateCategorySelectionStyles();
            renderActiveView();
            Toast.makeText(requireContext(), "Settings restored and applied.", Toast.LENGTH_SHORT).show();
        } catch (Exception ex) {
            new AlertDialog.Builder(requireContext())
                    .setTitle("Restore Rejected")
                    .setMessage("Invalid JSON backup:\n" + ex.getMessage())
                    .setPositiveButton("Close", null)
                    .show();
        }
    }

    private void confirmResetSettings() {
        new AlertDialog.Builder(requireContext())
                .setTitle("Reset All Settings?")
                .setMessage("All preferences will reset to safe defaults for " + hw.primaryAbi
                        + " (" + hw.totalRamMb + " MB RAM). Accounts, worlds, and mods will NOT be deleted.")
                .setPositiveButton("Reset", (d, w) -> {
                    config.applyResetDefaults(hw.totalRamMb, hw.primaryAbi);
                    persistConfig("Settings reset");
                    applyThemeToRoot();
                    updateCategorySelectionStyles();
                    renderActiveView();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void startAsyncStorageScan() {
        if (storageScanning || !isAdded()) return;
        storageScanning = true;
        renderActiveView();

        final File mcDir = fileManager.getRootDir();
        final File runtimesDir = runtimeManager.getRuntimesRoot();
        final File cacheDir = requireContext().getCacheDir();
        final File downloadsDir = new File(requireContext().getFilesDir(), "component_downloads");

        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            long gameBytes = computeDirSize(mcDir);
            long rtBytes = computeDirSize(runtimesDir);
            long cBytes = computeDirSize(cacheDir);
            long partBytes = computePartFilesSize(downloadsDir);
            mainHandler.post(() -> {
                if (!isAdded()) return;
                storageGameBytes = gameBytes;
                storageRuntimesBytes = rtBytes;
                storageCacheBytes = cBytes;
                storageTempPartBytes = partBytes;
                storageScanning = false;
                if (activeCategory == Category.STORAGE || !searchQuery.isEmpty()) {
                    renderActiveView();
                }
            });
        });
    }

    private void confirmClearCache() {
        new AlertDialog.Builder(requireContext())
                .setTitle("Clean App Cache?")
                .setMessage("Remove temporary cache files? Worlds, mods, accounts, and installed runtimes are safe.")
                .setPositiveButton("Clean", (d, w) -> {
                    final File cacheDir = requireContext().getCacheDir();
                    NexoraApplication.getInstance().getIoExecutor().execute(() -> {
                        deleteChildren(cacheDir);
                        mainHandler.post(() -> {
                            if (!isAdded()) return;
                            storageCacheBytes = 0L;
                            showSavedPill("Cache cleaned", R.color.nexora_ok);
                            renderActiveView();
                        });
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmClearTempParts() {
        new AlertDialog.Builder(requireContext())
                .setTitle("Clean Partial Downloads?")
                .setMessage("Delete unfinished .part files in component_downloads/? Complete installed components are untouched.")
                .setPositiveButton("Clean", (d, w) -> {
                    final File dlDir = new File(requireContext().getFilesDir(), "component_downloads");
                    NexoraApplication.getInstance().getIoExecutor().execute(() -> {
                        deletePartFiles(dlDir);
                        mainHandler.post(() -> {
                            if (!isAdded()) return;
                            storageTempPartBytes = 0L;
                            showSavedPill("Temp .part cleaned", R.color.nexora_ok);
                            renderActiveView();
                        });
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void runEngineDiagnosticsDialog() {
        LwjglBridge bridge = new LwjglBridge(requireContext(), runtimeManager);
        PojavCompatibleEngineProvider.InitCheckReport report = bridge.runInitializationDiagnostics(config);
        StringBuilder sb = new StringBuilder();
        for (String line : report.lines) {
            sb.append("• ").append(line).append('\n');
        }
        sb.append("\nResult: ")
                .append(report.allReady ? "ENGINE READY" : "INCOMPLETE (check missing artifacts above)");
        String text = sb.toString();

        new AlertDialog.Builder(requireContext())
                .setTitle("Engine Initialization Diagnostics")
                .setMessage(text)
                .setPositiveButton("Copy", (d, w) -> copyTextToClipboard("NEXORA Engine Diagnostics", text))
                .setNegativeButton("Close", null)
                .show();
    }

    private void showCrashLogsDialog() {
        File crashDir = fileManager.getCrashReportsDir();
        File[] files = crashDir.exists() ? crashDir.listFiles() : null;
        if (files == null || files.length == 0) {
            new AlertDialog.Builder(requireContext())
                    .setTitle("Crash Logs")
                    .setMessage("No crash reports found in:\n" + crashDir.getAbsolutePath())
                    .setPositiveButton("Close", null)
                    .show();
            return;
        }
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        String[] names = new String[files.length];
        for (int i = 0; i < files.length; i++) {
            names[i] = files[i].getName() + " (" + DeviceHardwareInspector.formatBytes(files[i].length()) + ")";
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Crash Reports (" + files.length + ")")
                .setItems(names, (d, which) -> openSingleCrashLog(files[which]))
                .setNeutralButton("Delete All", (d, w) -> {
                    for (File f : files) {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                    }
                    showSavedPill("Crash logs deleted", R.color.nexora_ok);
                    renderActiveView();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void openSingleCrashLog(File file) {
        String content;
        try {
            content = readFileText(file);
        } catch (IOException e) {
            content = "Failed to read log: " + e.getMessage();
        }
        final String finalContent = content;
        new AlertDialog.Builder(requireContext())
                .setTitle(file.getName())
                .setMessage(finalContent.length() > 8000 ? finalContent.substring(0, 8000) + "\n...[truncated]" : finalContent)
                .setPositiveButton("Copy", (d, w) -> copyTextToClipboard(file.getName(), finalContent))
                .setNeutralButton("Share", (d, w) -> sharePlainText(file.getName(), finalContent))
                .setNegativeButton("Close", null)
                .show();
    }

    private void ensureGpuProbeStarted() {
        if (gpuProbeStarted) return;
        gpuProbeStarted = true;
        new Thread(() -> {
            DeviceHardwareInspector.GpuDriverProbe probe = DeviceHardwareInspector.probeGpuDriverViaEgl();
            mainHandler.post(() -> {
                if (!isAdded()) return;
                cachedGpuProbe = probe;
                if (activeCategory == Category.RENDERER) {
                    renderActiveView();
                }
            });
        }, "nexora-gpu-probe").start();
    }

    private void showHardwareReportDialog() {
        ensureGpuProbeStarted();
        AbiDetector.DeviceCapabilities caps = AbiDetector.detect(requireContext());
        EngineRegistry.NativeLibAudit audit = EngineRegistry.auditNativeLibs(requireContext(), hw.primaryAbi);
        RendererProfileManager.FallbackResolution fallback =
                RendererProfileManager.resolveEffectiveRenderer(
                        requireContext(), config.renderer, hw.primaryAbi, hw.glesMajor, hw.supportsVulkan11);

        StringBuilder sb = new StringBuilder();
        sb.append("Model: ").append(hw.deviceModel)
                .append("\nAndroid: ").append(hw.androidRelease).append(" (API ").append(hw.androidApiLevel).append(")")
                .append("\nCPU Cores: ").append(hw.cpuCores)
                .append("\nPrimary ABI: ").append(caps.primaryAbi).append(caps.is64Bit ? " (64-bit)" : " (32-bit)")
                .append("\nSupported ABIs: ").append(hw.supportedAbisText)
                .append("\nOpenJDK / LWJGL Arch: ").append(caps.openJdkArch).append(" / ").append(caps.lwjglArch)
                .append("\nRAM Total / Available: ").append(hw.totalRamMb).append(" MB / ").append(hw.availableRamMb).append(" MB")
                .append("\nLow-RAM Profile (<=3.5 GB): ").append(hw.isLowRamDevice ? "Yes" : "No")
                .append("\nOpenGL ES: ").append(hw.getGlesLabel())
                .append("\nVulkan: ").append(hw.getVulkanLabel())
                .append("\nGPU Driver Hint: ").append(hw.getGpuDriverLabel());
        if (cachedGpuProbe != null && cachedGpuProbe.ok) {
            sb.append("\nEGL GL_VENDOR: ").append(cachedGpuProbe.vendor)
                    .append("\nEGL GL_RENDERER: ").append(cachedGpuProbe.renderer)
                    .append("\nEGL GL_VERSION: ").append(cachedGpuProbe.glVersion);
        }
        sb.append("\nActive / Effective Renderer: ").append(config.renderer.name())
                .append(" -> ").append(fallback.effective.name())
                .append(fallback.fallbackUsed ? " (fallback)" : "")
                .append("\nNative Libs (Required): ").append(audit.presentRequired.size()).append("/").append(audit.requiredTotal())
                .append(" (Missing: ").append(audit.missingRequired.size())
                .append(", ABI mismatch: ").append(audit.abiMismatched.size()).append(")")
                .append("\nNative Libs (Optional): ").append(audit.presentOptional.size()).append("/").append(audit.optionalTotal())
                .append(" (Missing: ").append(audit.missingOptional.size()).append(", non-fatal)");
        for (LaunchConfig.Renderer r : LaunchConfig.Renderer.values()) {
            RendererProfileManager.RendererReadiness rr = RendererProfileManager.evaluateRenderer(
                    requireContext(), r, hw.primaryAbi, hw.glesMajor, hw.supportsVulkan11, true);
            sb.append("\n  • ").append(r.name()).append(" (").append(rr.libraryFile).append("): ").append(rr.reason);
        }
        sb.append("\nAudio Driver: ").append(OpenAlAudioConfigurator.buildEnv(config.audioEnabled, config.audioBackend, config.audioBufferSize, hw.androidApiLevel >= 27).get("ALSOFT_DRIVERS"))
                .append("\nInstalled JRE: ").append(runtimeManager.getInstalledJavaMajors())
                .append("\nCrash Capture: ").append(NexoraApplication.getInstance().getCrashCollector().isCaptureEnabled() ? "ON" : "OFF");

        final String report = sb.toString();
        new AlertDialog.Builder(requireContext())
                .setTitle("Hardware & Environment Report")
                .setMessage(report)
                .setPositiveButton("Copy", (d, w) -> copyTextToClipboard("NEXORA Hardware Report", report))
                .setNegativeButton("Close", null)
                .show();
    }

    // ------------------------------------------------------------------
    // Formatting & Utility Helpers
    // ------------------------------------------------------------------

    private String formatLanguage(String code) {
        if ("id".equals(code)) return "Bahasa Indonesia";
        if ("en".equals(code)) return "English";
        return "Follow System";
    }

    private String formatGcPreset(String code) {
        if ("low_ram".equals(code)) return "Low-RAM 3 GB (G1GC 100ms)";
        if ("minimal_serial".equals(code)) return "Minimal SerialGC";
        return "Balanced (G1GC 50ms)";
    }

    private String formatGraphicsPreset(String code) {
        if ("fast".equals(code)) return "Fast";
        if ("fabulous".equals(code)) return "Fabulous";
        return "Fancy";
    }

    private String formatGamepadPreset(String code) {
        if ("xbox".equals(code)) return "Xbox";
        if ("playstation".equals(code)) return "PlayStation";
        if ("nintendo".equals(code)) return "Nintendo (Swap A/B)";
        return "Standard";
    }

    private String formatAudioBackend(String code) {
        if ("opensl".equals(code)) return "OpenSL ES";
        if ("oboe".equals(code)) return "Oboe / AAudio";
        if ("null".equals(code)) return "Null (Mute)";
        return "Auto";
    }

    private String formatThemeMode(String code) {
        return "midnight_amoled".equals(code) ? "Midnight AMOLED" : "Dark Navy";
    }

    private String formatAccentStyle(String code) {
        if ("violet_soft".equals(code)) return "Violet Soft";
        if ("cyan_pulse".equals(code)) return "Cyan Pulse";
        return "Purple Neon";
    }

    private int countCrashReports() {
        File dir = fileManager.getCrashReportsDir();
        File[] files = dir.exists() ? dir.listFiles() : null;
        return files == null ? 0 : files.length;
    }

    private void navigateToTab(int navId) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).navigateToTab(navId);
        }
    }

    private void openContent(ContentManager.Category category) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).openContentCategory(category);
        }
    }

    private void openInstallerFromSettings() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).openInstallerScreen();
        }
    }

    private EditText createMonospaceEditor(String text, String hint) {
        EditText et = new EditText(requireContext());
        et.setText(text);
        et.setHint(hint);
        et.setTypeface(Typeface.MONOSPACE);
        et.setTextSize(12f);
        et.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_primary));
        et.setHintTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary));
        et.setBackgroundResource(R.drawable.bg_settings_search);
        int p = dp(10);
        et.setPadding(p, p, p, p);
        return et;
    }

    private View wrapDialogInput(View input) {
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(4));
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        return box;
    }

    private void copyTextToClipboard(String label, String text) {
        ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            Toast.makeText(requireContext(), "Copied to clipboard.", Toast.LENGTH_SHORT).show();
        }
    }

    private void sharePlainText(String subject, String text) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, subject);
        send.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(send, subject));
    }

    private static long computeDirSize(File dir) {
        if (dir == null || !dir.exists()) return 0L;
        if (dir.isFile()) return dir.length();
        File[] children = dir.listFiles();
        if (children == null) return 0L;
        long total = 0L;
        for (File child : children) {
            total += computeDirSize(child);
        }
        return total;
    }

    private static long computePartFilesSize(File dir) {
        if (dir == null || !dir.exists()) return 0L;
        File[] children = dir.listFiles();
        if (children == null) return 0L;
        long total = 0L;
        for (File child : children) {
            if (child.isDirectory()) {
                total += computePartFilesSize(child);
            } else if (child.getName().endsWith(".part")) {
                total += child.length();
            }
        }
        return total;
    }

    private static void deletePartFiles(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                deletePartFiles(child);
            } else if (child.getName().endsWith(".part")) {
                //noinspection ResultOfMethodCallIgnored
                child.delete();
            }
        }
    }

    private static void deleteChildren(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                deleteChildren(child);
            }
            //noinspection ResultOfMethodCallIgnored
            child.delete();
        }
    }

    private static String readFileText(File file) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private interface ToggleCallback {
        void onToggle(boolean checked);
    }

    private interface ValueCallback<T> {
        void onValue(T value);
    }

    private interface ValueFormatter {
        String format(int value);
    }
}
