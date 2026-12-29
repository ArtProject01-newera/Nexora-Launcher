package com.nexora.launcher.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.content.ContentManager;
import com.nexora.launcher.minecraft.ModLoaderInstaller;

import java.util.List;

public class ModsFragment extends Fragment {

    private ContentManager contentManager;
    private ModLoaderInstaller loaderInstaller;
    private ContentAdapter adapter;

    private ContentManager.Category activeCategory = ContentManager.Category.MOD;
    private TextView txtMcVersion;
    private TextView txtLoaderStatus;
    private TextView txtEmpty;
    private MaterialButton btnCatMods;
    private MaterialButton btnCatResources;
    private MaterialButton btnCatShaders;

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
        contentManager = new ContentManager(NexoraApplication.getInstance().getFileManager());
        loaderInstaller = new ModLoaderInstaller(NexoraApplication.getInstance().getFileManager());

        txtMcVersion = view.findViewById(R.id.txt_mods_mc_version);
        txtLoaderStatus = view.findViewById(R.id.txt_loader_status);
        txtEmpty = view.findViewById(R.id.txt_content_empty);
        btnCatMods = view.findViewById(R.id.btn_cat_mods);
        btnCatResources = view.findViewById(R.id.btn_cat_resources);
        btnCatShaders = view.findViewById(R.id.btn_cat_shaders);

        RecyclerView recycler = view.findViewById(R.id.recycler_content);
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new ContentAdapter(new ContentAdapter.ActionListener() {
            @Override
            public void onToggle(ContentManager.ContentItem item) {
                try {
                    contentManager.toggleEnabled(activeCategory, item);
                    refreshList();
                } catch (Exception ex) {
                    txtLoaderStatus.setText("Toggle error: " + ex.getMessage());
                }
            }

            @Override
            public void onDelete(ContentManager.ContentItem item) {
                try {
                    contentManager.delete(activeCategory, item);
                    refreshList();
                } catch (Exception ex) {
                    txtLoaderStatus.setText("Delete error: " + ex.getMessage());
                }
            }
        });
        recycler.setAdapter(adapter);

        String targetMc = NexoraSessionState.get().getSelectedVersionId();
        txtMcVersion.setText(targetMc != null
                ? "Target Minecraft version: " + targetMc
                : "Select a Minecraft version in Versions tab before installing loaders");

        view.findViewById(R.id.btn_install_fabric).setOnClickListener(v -> runLoaderInstall(ModLoaderInstaller.LoaderType.FABRIC));
        view.findViewById(R.id.btn_install_quilt).setOnClickListener(v -> runLoaderInstall(ModLoaderInstaller.LoaderType.QUILT));
        view.findViewById(R.id.btn_install_forge).setOnClickListener(v -> runLoaderInstall(ModLoaderInstaller.LoaderType.FORGE));

        btnCatMods.setOnClickListener(v -> selectCategory(ContentManager.Category.MOD));
        btnCatResources.setOnClickListener(v -> selectCategory(ContentManager.Category.RESOURCE_PACK));
        btnCatShaders.setOnClickListener(v -> selectCategory(ContentManager.Category.SHADER_PACK));

        updateCategoryColors();
        refreshList();
    }

    private void selectCategory(ContentManager.Category category) {
        activeCategory = category;
        updateCategoryColors();
        refreshList();
    }

    private void updateCategoryColors() {
        int active = ContextCompat.getColor(requireContext(), R.color.nexora_accent);
        int idle = ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary);
        btnCatMods.setTextColor(activeCategory == ContentManager.Category.MOD ? active : idle);
        btnCatResources.setTextColor(activeCategory == ContentManager.Category.RESOURCE_PACK ? active : idle);
        btnCatShaders.setTextColor(activeCategory == ContentManager.Category.SHADER_PACK ? active : idle);
    }

    private void refreshList() {
        List<ContentManager.ContentItem> list = contentManager.list(activeCategory);
        adapter.submitList(list);
        txtEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void runLoaderInstall(ModLoaderInstaller.LoaderType type) {
        String mcVersion = NexoraSessionState.get().getSelectedVersionId();
        if (mcVersion == null || mcVersion.isEmpty()) {
            txtLoaderStatus.setText("Select a Minecraft version first in the Versions tab.");
            return;
        }
        txtLoaderStatus.setText("Starting official " + type.name() + " installer for " + mcVersion + "...");
        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try {
                ModLoaderInstaller.InstallProgress cb = msg -> {
                    if (isAdded()) requireActivity().runOnUiThread(() -> txtLoaderStatus.setText(msg));
                };
                if (type == ModLoaderInstaller.LoaderType.FABRIC) {
                    loaderInstaller.installFabric(mcVersion, cb);
                } else if (type == ModLoaderInstaller.LoaderType.QUILT) {
                    loaderInstaller.installQuilt(mcVersion, cb);
                } else {
                    loaderInstaller.installForgePackage(mcVersion, cb);
                }
            } catch (Exception ex) {
                if (isAdded()) {
                    requireActivity().runOnUiThread(() ->
                            txtLoaderStatus.setText(type.name() + " install error: " + ex.getMessage())
                    );
                }
            }
        });
    }
}
