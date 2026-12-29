package com.nexora.launcher.ui;

import android.content.ContentResolver;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.gson.JsonObject;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.content.ContentManager;
import com.nexora.launcher.content.ModrinthClient;
import com.nexora.launcher.minecraft.InstalledVersionStore;
import com.nexora.launcher.minecraft.ModLoaderInstaller;
import com.nexora.launcher.tasks.TaskItem;
import com.nexora.launcher.tasks.TaskManager;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Native Android manager for Mods (.jar), Resource Packs (.zip), Shader Packs (.zip),
 * Modrinth API browser/downloader, SAF file importer, and Fabric/Quilt/Forge installers.
 */
public class ModsFragment extends Fragment {

    private static final String[] LOADER_FILTERS = new String[]{"all", "fabric", "quilt", "forge"};
    private static final String[] LOADER_FILTER_LABELS = new String[]{"All", "Fabric", "Quilt", "Forge"};

    private ContentManager contentManager;
    private ModrinthClient modrinthClient;
    private ModLoaderInstaller loaderInstaller;
    private InstalledVersionStore versionStore;

    private ContentAdapter installedAdapter;
    private ModrinthAdapter browseAdapter;

    private ContentManager.Category activeCategory = ContentManager.Category.MOD;
    private boolean browseMode = false;
    private boolean filterBySelectedMc = true;
    private int loaderFilterIndex = 0;
    private final Map<ContentManager.Category, Boolean> browseLoadedOnce =
            new EnumMap<>(ContentManager.Category.class);

    private TextView txtMcVersion;
    private TextView txtLoaderStatus;
    private TextView txtFolderInfo;
    private TextView txtEmpty;
    private ProgressBar progressBar;
    private View layoutInstalledToolbar;
    private View layoutBrowseToolbar;
    private EditText editSearch;
    private RecyclerView recyclerInstalled;
    private RecyclerView recyclerBrowse;

    private MaterialButton btnInstallFabric;
    private MaterialButton btnInstallQuilt;
    private MaterialButton btnInstallForge;
    private MaterialButton btnModeInstalled;
    private MaterialButton btnModeBrowse;
    private MaterialButton btnCatMods;
    private MaterialButton btnCatResources;
    private MaterialButton btnCatShaders;
    private MaterialButton btnFilterMcVer;
    private MaterialButton btnFilterLoader;

    private final ActivityResultLauncher<String[]> safImportLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenMultipleDocuments(), this::handleSafImportResult);

    public static ModsFragment newInstance(ContentManager.Category initialCategory) {
        ModsFragment fragment = new ModsFragment();
        Bundle args = new Bundle();
        args.putString("initial_category", initialCategory.name());
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_mods, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (getArguments() != null) {
            String catName = getArguments().getString("initial_category");
            if (catName != null) {
                try {
                    activeCategory = ContentManager.Category.valueOf(catName);
                } catch (IllegalArgumentException ignored) {
                    activeCategory = ContentManager.Category.MOD;
                }
            }
        }
        NexoraApplication app = NexoraApplication.getInstance();
        contentManager = new ContentManager(app.getFileManager());
        modrinthClient = new ModrinthClient();
        loaderInstaller = new ModLoaderInstaller(app.getFileManager());
        versionStore = new InstalledVersionStore(app.getFileManager());

        txtMcVersion = view.findViewById(R.id.txt_mods_mc_version);
        txtLoaderStatus = view.findViewById(R.id.txt_loader_status);
        txtFolderInfo = view.findViewById(R.id.txt_folder_info);
        txtEmpty = view.findViewById(R.id.txt_content_empty);
        progressBar = view.findViewById(R.id.progress_content);
        layoutInstalledToolbar = view.findViewById(R.id.layout_installed_toolbar);
        layoutBrowseToolbar = view.findViewById(R.id.layout_browse_toolbar);
        editSearch = view.findViewById(R.id.edit_modrinth_search);

        btnInstallFabric = view.findViewById(R.id.btn_install_fabric);
        btnInstallQuilt = view.findViewById(R.id.btn_install_quilt);
        btnInstallForge = view.findViewById(R.id.btn_install_forge);
        btnModeInstalled = view.findViewById(R.id.btn_mode_installed);
        btnModeBrowse = view.findViewById(R.id.btn_mode_browse);
        btnCatMods = view.findViewById(R.id.btn_cat_mods);
        btnCatResources = view.findViewById(R.id.btn_cat_resources);
        btnCatShaders = view.findViewById(R.id.btn_cat_shaders);
        btnFilterMcVer = view.findViewById(R.id.btn_filter_mc_ver);
        btnFilterLoader = view.findViewById(R.id.btn_filter_loader);

        recyclerInstalled = view.findViewById(R.id.recycler_content);
        recyclerInstalled.setLayoutManager(new LinearLayoutManager(requireContext()));
        installedAdapter = new ContentAdapter(new ContentAdapter.ActionListener() {
            @Override
            public void onToggle(ContentManager.ContentItem item) {
                toggleItem(item);
            }

            @Override
            public void onDelete(ContentManager.ContentItem item) {
                confirmDeleteItem(item);
            }
        });
        recyclerInstalled.setAdapter(installedAdapter);

        recyclerBrowse = view.findViewById(R.id.recycler_modrinth);
        recyclerBrowse.setLayoutManager(new LinearLayoutManager(requireContext()));
        browseAdapter = new ModrinthAdapter(modrinthClient, this::handleModrinthDownloadClick);
        recyclerBrowse.setAdapter(browseAdapter);

        btnInstallFabric.setOnClickListener(v -> runLoaderInstall(ModLoaderInstaller.LoaderType.FABRIC));
        btnInstallQuilt.setOnClickListener(v -> runLoaderInstall(ModLoaderInstaller.LoaderType.QUILT));
        btnInstallForge.setOnClickListener(v -> runLoaderInstall(ModLoaderInstaller.LoaderType.FORGE));

        btnModeInstalled.setOnClickListener(v -> setBrowseMode(false));
        btnModeBrowse.setOnClickListener(v -> setBrowseMode(true));

        btnCatMods.setOnClickListener(v -> selectCategory(ContentManager.Category.MOD));
        btnCatResources.setOnClickListener(v -> selectCategory(ContentManager.Category.RESOURCE_PACK));
        btnCatShaders.setOnClickListener(v -> selectCategory(ContentManager.Category.SHADER_PACK));

        view.findViewById(R.id.btn_import_file).setOnClickListener(v -> launchSafImporter());
        view.findViewById(R.id.btn_refresh_content).setOnClickListener(v -> {
            updateVersionAndLoaderStatus();
            refreshInstalledList();
            setStatus("Refreshed .minecraft/" + activeCategory.folderName + " folder.");
        });

        view.findViewById(R.id.btn_modrinth_search).setOnClickListener(v -> executeModrinthSearch());
        editSearch.setOnEditorActionListener((tv, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                executeModrinthSearch();
                return true;
            }
            return false;
        });

        btnFilterMcVer.setOnClickListener(v -> {
            filterBySelectedMc = !filterBySelectedMc;
            updateFilterButtons();
            executeModrinthSearch();
        });
        btnFilterLoader.setOnClickListener(v -> {
            loaderFilterIndex = (loaderFilterIndex + 1) % LOADER_FILTERS.length;
            updateFilterButtons();
            executeModrinthSearch();
        });

        updateVersionAndLoaderStatus();
        updateModeButtons();
        updateCategoryButtons();
        updateFilterButtons();
        refreshInstalledList();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isAdded() && contentManager != null) {
            updateVersionAndLoaderStatus();
            refreshInstalledList();
        }
    }

    private String getSelectedBaseMcVersion() {
        return ContentManager.extractBaseMcVersion(NexoraSessionState.get().getSelectedVersionId());
    }

    private void updateVersionAndLoaderStatus() {
        String selectedId = NexoraSessionState.get().getSelectedVersionId();
        String baseMc = ContentManager.extractBaseMcVersion(selectedId);
        if (selectedId == null || selectedId.isEmpty()) {
            txtMcVersion.setText("No MC version selected");
            btnInstallFabric.setText("Fabric");
            btnInstallQuilt.setText("Quilt");
            btnInstallForge.setText("Forge");
            return;
        }
        String display = selectedId.equals(baseMc) ? ("MC " + selectedId) : (selectedId + " (" + baseMc + ")");
        txtMcVersion.setText(display);

        List<InstalledVersionStore.LoaderProfileInfo> profiles =
                versionStore.getInstalledLoaderProfilesForVersion(baseMc);
        boolean hasFabric = false;
        boolean hasQuilt = false;
        boolean hasForge = false;
        for (InstalledVersionStore.LoaderProfileInfo p : profiles) {
            if ("FABRIC".equals(p.loaderType)) hasFabric = true;
            else if ("QUILT".equals(p.loaderType)) hasQuilt = true;
            else if ("FORGE".equals(p.loaderType)) hasForge = true;
        }
        btnInstallFabric.setText(hasFabric ? "Fabric ✓" : "Fabric");
        btnInstallQuilt.setText(hasQuilt ? "Quilt ✓" : "Quilt");
        btnInstallForge.setText(hasForge ? "Forge ✓" : "Forge");
    }

    private void setBrowseMode(boolean browse) {
        browseMode = browse;
        updateModeButtons();
        updateFilterButtons();
        if (browseMode) {
            layoutInstalledToolbar.setVisibility(View.GONE);
            recyclerInstalled.setVisibility(View.GONE);
            layoutBrowseToolbar.setVisibility(View.VISIBLE);
            recyclerBrowse.setVisibility(View.VISIBLE);
            if (!Boolean.TRUE.equals(browseLoadedOnce.get(activeCategory))) {
                executeModrinthSearch();
            } else {
                txtEmpty.setVisibility(browseAdapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
            }
        } else {
            layoutBrowseToolbar.setVisibility(View.GONE);
            recyclerBrowse.setVisibility(View.GONE);
            layoutInstalledToolbar.setVisibility(View.VISIBLE);
            recyclerInstalled.setVisibility(View.VISIBLE);
            refreshInstalledList();
        }
    }

    private void selectCategory(ContentManager.Category category) {
        activeCategory = category;
        updateCategoryButtons();
        updateFilterButtons();
        if (browseMode) {
            executeModrinthSearch();
        } else {
            refreshInstalledList();
        }
    }

    private void updateModeButtons() {
        int activeBg = ContextCompat.getColor(requireContext(), R.color.nexora_accent_soft);
        int idleBg = ContextCompat.getColor(requireContext(), android.R.color.transparent);
        int activeStroke = ContextCompat.getColor(requireContext(), R.color.nexora_accent);
        int idleStroke = ContextCompat.getColor(requireContext(), R.color.nexora_border);
        int activeText = ContextCompat.getColor(requireContext(), R.color.nexora_text_primary);
        int idleText = ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary);

        btnModeInstalled.setBackgroundTintList(ColorStateList.valueOf(!browseMode ? activeBg : idleBg));
        btnModeInstalled.setStrokeColor(ColorStateList.valueOf(!browseMode ? activeStroke : idleStroke));
        btnModeInstalled.setTextColor(!browseMode ? activeText : idleText);

        btnModeBrowse.setBackgroundTintList(ColorStateList.valueOf(browseMode ? activeBg : idleBg));
        btnModeBrowse.setStrokeColor(ColorStateList.valueOf(browseMode ? activeStroke : idleStroke));
        btnModeBrowse.setTextColor(browseMode ? activeText : idleText);
    }

    private void updateCategoryButtons() {
        styleCategoryButton(btnCatMods, activeCategory == ContentManager.Category.MOD);
        styleCategoryButton(btnCatResources, activeCategory == ContentManager.Category.RESOURCE_PACK);
        styleCategoryButton(btnCatShaders, activeCategory == ContentManager.Category.SHADER_PACK);
    }

    private void styleCategoryButton(MaterialButton button, boolean active) {
        int textColor = ContextCompat.getColor(
                requireContext(),
                active ? R.color.nexora_accent_glow : R.color.nexora_text_secondary
        );
        int strokeColor = ContextCompat.getColor(
                requireContext(),
                active ? R.color.nexora_accent : R.color.nexora_border
        );
        int bgColor = ContextCompat.getColor(
                requireContext(),
                active ? R.color.nexora_accent_soft : android.R.color.transparent
        );
        button.setTextColor(textColor);
        button.setStrokeColor(ColorStateList.valueOf(strokeColor));
        button.setBackgroundTintList(ColorStateList.valueOf(bgColor));
    }

    private void updateFilterButtons() {
        String baseMc = getSelectedBaseMcVersion();
        boolean mcActive = filterBySelectedMc && !baseMc.isEmpty();
        btnFilterMcVer.setText(mcActive ? ("MC " + baseMc) : "Any MC");
        btnFilterMcVer.setTextColor(ContextCompat.getColor(
                requireContext(),
                mcActive ? R.color.nexora_accent_glow : R.color.nexora_text_secondary
        ));
        btnFilterMcVer.setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(
                requireContext(),
                mcActive ? R.color.nexora_accent : R.color.nexora_border
        )));

        boolean isMods = activeCategory == ContentManager.Category.MOD;
        btnFilterLoader.setVisibility(isMods ? View.VISIBLE : View.GONE);
        btnFilterLoader.setText(LOADER_FILTER_LABELS[loaderFilterIndex]);
        boolean loaderActive = loaderFilterIndex > 0;
        btnFilterLoader.setTextColor(ContextCompat.getColor(
                requireContext(),
                loaderActive ? R.color.nexora_accent_glow : R.color.nexora_text_secondary
        ));
        btnFilterLoader.setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(
                requireContext(),
                loaderActive ? R.color.nexora_accent : R.color.nexora_border
        )));
    }

    private void refreshInstalledList() {
        final ContentManager.Category cat = activeCategory;
        final String targetMc = getSelectedBaseMcVersion();
        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            List<ContentManager.ContentItem> list = contentManager.list(cat, targetMc);
            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
                if (cat != activeCategory) return;
                installedAdapter.submitList(list, targetMc);
                int count = list.size();
                txtFolderInfo.setText(count + (count == 1 ? " file" : " files")
                        + " · .minecraft/" + cat.folderName + " (" + cat.extension + ")");
                if (!browseMode) {
                    if (list.isEmpty()) {
                        txtEmpty.setText("No files installed in .minecraft/" + cat.folderName
                                + " yet. Tap Import File or Browse.");
                        txtEmpty.setVisibility(View.VISIBLE);
                    } else {
                        txtEmpty.setVisibility(View.GONE);
                    }
                }
            });
        });
    }

    private void toggleItem(ContentManager.ContentItem item) {
        try {
            boolean ok = contentManager.toggleEnabled(activeCategory, item);
            if (ok) {
                setStatus((item.enabled ? "Disabled " : "Enabled ") + item.displayName);
            }
            refreshInstalledList();
        } catch (Exception ex) {
            setStatus("Toggle error: " + ex.getMessage());
        }
    }

    private void confirmDeleteItem(ContentManager.ContentItem item) {
        new AlertDialog.Builder(requireContext())
                .setTitle("Delete " + item.displayName + "?")
                .setMessage("This will permanently remove the file from .minecraft/"
                        + activeCategory.folderName + ".")
                .setPositiveButton("Delete", (dialog, which) -> {
                    try {
                        contentManager.delete(activeCategory, item);
                        setStatus("Deleted " + item.displayName);
                        refreshInstalledList();
                    } catch (Exception ex) {
                        setStatus("Delete error: " + ex.getMessage());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void launchSafImporter() {
        String[] mimeTypes;
        if (activeCategory == ContentManager.Category.MOD) {
            mimeTypes = new String[]{
                    "application/java-archive",
                    "application/x-java-archive",
                    "application/zip",
                    "application/octet-stream",
                    "*/*"
            };
        } else {
            mimeTypes = new String[]{
                    "application/zip",
                    "application/x-zip-compressed",
                    "application/octet-stream",
                    "*/*"
            };
        }
        try {
            safImportLauncher.launch(mimeTypes);
        } catch (Exception ex) {
            setStatus("Could not open file picker: " + ex.getMessage());
        }
    }

    private void handleSafImportResult(@Nullable List<Uri> uris) {
        if (uris == null || uris.isEmpty() || !isAdded()) return;
        final ContentManager.Category targetCategory = activeCategory;
        final String targetMc = getSelectedBaseMcVersion();
        final ContentResolver resolver = requireContext().getContentResolver();
        final TaskManager taskManager = TaskManager.getInstance(requireContext());
        final TaskItem importTask = taskManager.createTask(
                TaskItem.TaskType.FILE_IMPORT,
                "Import " + targetCategory.label + " (" + uris.size() + ")",
                uris.size() == 1 ? queryDisplayName(resolver, uris.get(0)) : (uris.size() + " files"),
                false,
                null
        );

        setProgressVisible(true, 0);
        setStatus("Validating and importing " + uris.size() + " file(s) into .minecraft/"
                + targetCategory.folderName + "...");

        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            List<String> importedNames = new ArrayList<>();
            List<String> errors = new ArrayList<>();
            int done = 0;

            for (Uri uri : uris) {
                String displayName = queryDisplayName(resolver, uri);
                taskManager.updateProgress(
                        importTask.id,
                        TaskItem.TaskStatus.INSTALLING,
                        displayName,
                        Math.round((done * 100f) / Math.max(1, uris.size())),
                        done,
                        uris.size(),
                        0L,
                        "Validating archive..."
                );
                try (InputStream in = resolver.openInputStream(uri)) {
                    if (in == null) {
                        throw new IllegalStateException("File stream unavailable.");
                    }
                    ContentManager.ContentItem imported =
                            contentManager.importFromStream(targetCategory, displayName, in, targetMc);
                    importedNames.add(imported.displayName + " (" + ContentManager.formatFileSize(imported.sizeBytes) + ")");
                } catch (Exception ex) {
                    errors.add(displayName + ": " + ex.getMessage());
                }
                done++;
                final int pct = Math.round((done * 100f) / Math.max(1, uris.size()));
                if (isAdded()) {
                    requireActivity().runOnUiThread(() -> progressBar.setProgress(pct));
                }
            }

            if (errors.isEmpty()) {
                taskManager.completeTask(
                        importTask.id,
                        importedNames.size() == 1 ? importedNames.get(0) : (importedNames.size() + " imported"),
                        -1L,
                        "Archive Verified"
                );
            } else if (importedNames.isEmpty()) {
                taskManager.failTask(
                        importTask.id,
                        importTask.fileName,
                        joinLimited(errors, 2),
                        "",
                        "",
                        android.text.TextUtils.join("\n", errors)
                );
            } else {
                taskManager.failTask(
                        importTask.id,
                        importTask.fileName,
                        importedNames.size() + " imported, " + errors.size() + " rejected",
                        "",
                        "",
                        android.text.TextUtils.join("\n", errors)
                );
            }

            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
                setProgressVisible(false, 0);
                // Always switch back to Installed view and refresh so newly imported files show immediately
                browseMode = false;
                updateModeButtons();
                layoutBrowseToolbar.setVisibility(View.GONE);
                recyclerBrowse.setVisibility(View.GONE);
                layoutInstalledToolbar.setVisibility(View.VISIBLE);
                recyclerInstalled.setVisibility(View.VISIBLE);
                refreshInstalledList();

                StringBuilder msg = new StringBuilder();
                if (!importedNames.isEmpty()) {
                    msg.append("Imported ").append(importedNames.size()).append(" into .minecraft/")
                            .append(targetCategory.folderName).append(": ")
                            .append(joinLimited(importedNames, 2));
                }
                if (!errors.isEmpty()) {
                    if (msg.length() > 0) msg.append("\n");
                    msg.append("Rejected: ").append(joinLimited(errors, 2));
                }
                setStatus(msg.toString());
                if (!errors.isEmpty()) {
                    new AlertDialog.Builder(requireContext())
                            .setTitle("Import Validation Error")
                            .setMessage(android.text.TextUtils.join("\n\n", errors))
                            .setPositiveButton("OK", null)
                            .show();
                }
            });
        });
    }

    private void executeModrinthSearch() {
        final ContentManager.Category cat = activeCategory;
        final String query = editSearch.getText() != null ? editSearch.getText().toString().trim() : "";
        final String mcFilter = filterBySelectedMc ? getSelectedBaseMcVersion() : null;
        final String loaderFilter = (cat == ContentManager.Category.MOD && loaderFilterIndex > 0)
                ? LOADER_FILTERS[loaderFilterIndex]
                : null;

        setProgressVisible(true, -1);
        txtEmpty.setVisibility(View.GONE);
        setStatus("Searching Modrinth " + cat.label
                + (mcFilter != null && !mcFilter.isEmpty() ? " for MC " + mcFilter : "")
                + (loaderFilter != null ? " (" + loaderFilter + ")" : "") + "...");

        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try {
                List<ModrinthClient.ProjectSummary> results =
                        modrinthClient.search(cat, query, mcFilter, loaderFilter, 25, 0);
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    setProgressVisible(false, 0);
                    if (cat != activeCategory) return;
                    browseLoadedOnce.put(cat, true);
                    browseAdapter.submitList(results);
                    if (browseMode) {
                        if (results.isEmpty()) {
                            txtEmpty.setText("No Modrinth results found. Try clearing search or changing MC/loader filters.");
                            txtEmpty.setVisibility(View.VISIBLE);
                        } else {
                            txtEmpty.setVisibility(View.GONE);
                        }
                    }
                    setStatus("Found " + results.size() + " " + cat.label.toLowerCase(Locale.US)
                            + " on Modrinth.");
                });
            } catch (Exception ex) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    setProgressVisible(false, 0);
                    if (browseMode) {
                        txtEmpty.setText("Modrinth error: " + ex.getMessage());
                        txtEmpty.setVisibility(View.VISIBLE);
                    }
                    setStatus("Modrinth search failed: " + ex.getMessage());
                });
            }
        });
    }

    private void handleModrinthDownloadClick(ModrinthClient.ProjectSummary project) {
        final ContentManager.Category cat = activeCategory;
        final String mcFilter = filterBySelectedMc ? getSelectedBaseMcVersion() : null;
        final String loaderFilter = (cat == ContentManager.Category.MOD && loaderFilterIndex > 0)
                ? LOADER_FILTERS[loaderFilterIndex]
                : null;

        browseAdapter.setDownloading(project.projectId, true);
        setStatus("Fetching versions for " + project.title + "...");

        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try {
                List<ModrinthClient.ProjectVersionFile> versions =
                        modrinthClient.fetchVersions(project.projectId, cat, mcFilter, loaderFilter);
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    browseAdapter.setDownloading(project.projectId, false);
                    if (versions.isEmpty()) {
                        setStatus("No compatible " + cat.extension + " files found for " + project.title);
                        return;
                    }
                    showVersionPickerAndDownload(cat, project, versions);
                });
            } catch (Exception ex) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    browseAdapter.setDownloading(project.projectId, false);
                    setStatus("Version lookup failed: " + ex.getMessage());
                });
            }
        });
    }

    private void showVersionPickerAndDownload(
            ContentManager.Category cat,
            ModrinthClient.ProjectSummary project,
            List<ModrinthClient.ProjectVersionFile> versions
    ) {
        int limit = Math.min(versions.size(), 15);
        String[] labels = new String[limit];
        for (int i = 0; i < limit; i++) {
            ModrinthClient.ProjectVersionFile vf = versions.get(i);
            boolean installed = contentManager.hasInstalledFile(cat, vf.filename);
            labels[i] = vf.getDisplayLabel() + (installed ? " [Installed]" : "");
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Download " + project.title)
                .setItems(labels, (dialog, which) -> startModrinthDownload(cat, project, versions.get(which)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void startModrinthDownload(
            ContentManager.Category cat,
            ModrinthClient.ProjectSummary project,
            ModrinthClient.ProjectVersionFile fileSpec
    ) {
        browseAdapter.setDownloading(project.projectId, true);
        setProgressVisible(true, 0);
        setStatus("Downloading " + fileSpec.filename + "...");

        TaskItem.TaskType taskType = TaskItem.TaskType.MOD_DOWNLOAD;
        if (cat == ContentManager.Category.RESOURCE_PACK) {
            taskType = TaskItem.TaskType.RESOURCE_PACK;
        } else if (cat == ContentManager.Category.SHADER_PACK) {
            taskType = TaskItem.TaskType.SHADER_DOWNLOAD;
        }
        JsonObject retryPayload = new JsonObject();
        retryPayload.addProperty("category", cat.name());
        retryPayload.addProperty("filename", fileSpec.filename);
        retryPayload.addProperty("downloadUrl", fileSpec.downloadUrl);
        retryPayload.addProperty("sha512", fileSpec.sha512 != null ? fileSpec.sha512 : "");
        retryPayload.addProperty("sizeBytes", fileSpec.sizeBytes);

        final TaskManager taskManager = TaskManager.getInstance(requireContext());
        final TaskItem task = taskManager.createTask(
                taskType,
                project.title,
                fileSpec.filename,
                false,
                retryPayload
        );

        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            final long startMs = System.currentTimeMillis();
            final long[] lastSampleMs = new long[]{startMs};
            final long[] lastBytes = new long[]{0L};
            final long[] lastEmitMs = new long[]{0L};
            try {
                taskManager.updateProgress(
                        task.id,
                        TaskItem.TaskStatus.DOWNLOADING,
                        fileSpec.filename,
                        0,
                        0L,
                        fileSpec.sizeBytes,
                        0L,
                        "Downloading from Modrinth..."
                );
                File installed = contentManager.installFromModrinth(
                        cat,
                        fileSpec.filename,
                        fileSpec.downloadUrl,
                        fileSpec.sha512,
                        (bytesRead, totalBytes) -> {
                            long denom = totalBytes > 0 ? totalBytes : fileSpec.sizeBytes;
                            int pct = denom > 0 ? (int) Math.min(100, Math.round((bytesRead * 100f) / denom)) : 0;
                            long now = System.currentTimeMillis();
                            if (now - lastEmitMs[0] >= 180L || (denom > 0 && bytesRead >= denom)) {
                                long dt = Math.max(1L, now - lastSampleMs[0]);
                                long db = Math.max(0L, bytesRead - lastBytes[0]);
                                long speed = (db * 1000L) / dt;
                                lastSampleMs[0] = now;
                                lastBytes[0] = bytesRead;
                                lastEmitMs[0] = now;
                                taskManager.updateProgress(
                                        task.id,
                                        TaskItem.TaskStatus.DOWNLOADING,
                                        fileSpec.filename,
                                        Math.min(99, pct),
                                        bytesRead,
                                        denom,
                                        speed,
                                        "Pending SHA-512 check"
                                );
                            }
                            if (denom > 0 && isAdded()) {
                                requireActivity().runOnUiThread(() -> progressBar.setProgress(pct));
                            }
                        }
                );
                String verifyLabel = (fileSpec.sha512 != null && !fileSpec.sha512.isEmpty())
                        ? "SHA-512 Verified"
                        : "Archive Verified";
                taskManager.completeTask(task.id, installed.getName(), installed.length(), verifyLabel);

                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    browseAdapter.setDownloading(project.projectId, false);
                    setProgressVisible(false, 0);
                    setStatus("Installed " + installed.getName()
                            + " (" + ContentManager.formatFileSize(installed.length())
                            + ") to .minecraft/" + cat.folderName);
                    refreshInstalledList();
                });
            } catch (Exception ex) {
                String msg = ex.getMessage() != null ? ex.getMessage() : "Download failed";
                taskManager.failTask(
                        task.id,
                        fileSpec.filename,
                        msg,
                        fileSpec.sha512 != null ? fileSpec.sha512 : "",
                        "",
                        "File: " + fileSpec.filename + "\nURL: " + fileSpec.downloadUrl + "\nError: " + msg
                );
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    browseAdapter.setDownloading(project.projectId, false);
                    setProgressVisible(false, 0);
                    setStatus("Download error: " + msg);
                    new AlertDialog.Builder(requireContext())
                            .setTitle("Download Failed")
                            .setMessage(fileSpec.filename + "\n\n" + msg)
                            .setPositiveButton("OK", null)
                            .show();
                });
            }
        });
    }

    private void runLoaderInstall(ModLoaderInstaller.LoaderType type) {
        String mcVersion = NexoraSessionState.get().getSelectedVersionId();
        if (mcVersion == null || mcVersion.isEmpty()) {
            setStatus("Select a Minecraft version first in the Versions tab.");
            return;
        }
        String baseMc = ContentManager.extractBaseMcVersion(mcVersion);
        setStatus("Starting official " + type.name() + " installer for MC " + baseMc + "...");
        setProgressVisible(true, -1);
        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try {
                ModLoaderInstaller.InstallProgress cb = msg -> {
                    if (isAdded()) requireActivity().runOnUiThread(() -> setStatus(msg));
                };
                if (type == ModLoaderInstaller.LoaderType.FABRIC) {
                    loaderInstaller.installFabric(baseMc, cb);
                } else if (type == ModLoaderInstaller.LoaderType.QUILT) {
                    loaderInstaller.installQuilt(baseMc, cb);
                } else {
                    loaderInstaller.installForgePackage(baseMc, cb);
                }
                if (isAdded()) {
                    requireActivity().runOnUiThread(() -> {
                        setProgressVisible(false, 0);
                        updateVersionAndLoaderStatus();
                        refreshInstalledList();
                    });
                }
            } catch (Exception ex) {
                if (isAdded()) {
                    requireActivity().runOnUiThread(() -> {
                        setProgressVisible(false, 0);
                        setStatus(type.name() + " install error: " + ex.getMessage());
                    });
                }
            }
        });
    }

    private void setProgressVisible(boolean visible, int progress) {
        if (!visible) {
            progressBar.setVisibility(View.GONE);
            progressBar.setIndeterminate(false);
            progressBar.setProgress(0);
            return;
        }
        progressBar.setVisibility(View.VISIBLE);
        if (progress < 0) {
            progressBar.setIndeterminate(true);
        } else {
            progressBar.setIndeterminate(false);
            progressBar.setProgress(progress);
        }
    }

    private void setStatus(String message) {
        if (txtLoaderStatus != null) {
            txtLoaderStatus.setText(message);
        }
    }

    private static String queryDisplayName(ContentResolver resolver, Uri uri) {
        if (uri == null) return "imported_file";
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String name = cursor.getString(idx);
                    if (name != null && !name.trim().isEmpty()) {
                        return name.trim();
                    }
                }
            }
        } catch (Exception ignored) {
            // Fall through to lastPathSegment
        }
        String last = uri.getLastPathSegment();
        return (last != null && !last.trim().isEmpty()) ? last.trim() : "imported_file";
    }

    private static String joinLimited(List<String> items, int maxShown) {
        StringBuilder sb = new StringBuilder();
        int count = Math.min(items.size(), maxShown);
        for (int i = 0; i < count; i++) {
            if (i > 0) sb.append(", ");
            sb.append(items.get(i));
        }
        if (items.size() > maxShown) {
            sb.append(" (+").append(items.size() - maxShown).append(" more)");
        }
        return sb.toString();
    }
}
