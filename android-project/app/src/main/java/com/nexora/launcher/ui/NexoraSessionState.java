package com.nexora.launcher.ui;

import com.nexora.launcher.minecraft.VersionManifestService;

/**
 * Shared launcher state across native Android Fragments during an active session.
 */
public class NexoraSessionState {

    private static final NexoraSessionState INSTANCE = new NexoraSessionState();

    private VersionManifestService.VersionManifest cachedManifest;
    private String selectedVersionId;

    private NexoraSessionState() {}

    public static NexoraSessionState get() {
        return INSTANCE;
    }

    public VersionManifestService.VersionManifest getCachedManifest() {
        return cachedManifest;
    }

    public void setCachedManifest(VersionManifestService.VersionManifest manifest) {
        this.cachedManifest = manifest;
        if (selectedVersionId == null && manifest != null) {
            selectedVersionId = manifest.latestRelease;
        }
    }

    public String getSelectedVersionId() {
        return selectedVersionId;
    }

    public void setSelectedVersionId(String versionId) {
        this.selectedVersionId = versionId;
    }
}
