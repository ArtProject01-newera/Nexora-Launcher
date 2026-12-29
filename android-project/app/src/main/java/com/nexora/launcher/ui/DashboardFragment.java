package com.nexora.launcher.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.MainActivity;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.auth.MicrosoftAuthManager;
import com.nexora.launcher.auth.OfflineAccountManager;
import com.nexora.launcher.engine.MinecraftEngineProvider;
import com.nexora.launcher.launch.LaunchConfig;
import com.nexora.launcher.launch.LwjglBridge;
import com.nexora.launcher.minecraft.VersionManifestService;
import com.nexora.launcher.runtime.GameRuntimeService;
import com.nexora.launcher.runtime.GameSessionManager;
import com.nexora.launcher.runtime.JavaRuntimeManager;

import java.util.List;
import java.util.Map;

public class DashboardFragment extends Fragment implements GameSessionManager.Listener {

    private View cardActiveSession;
    private TextView txtSessionStatus;
    private TextView txtSessionDetail;
    private MaterialButton btnReturnToGame;
    private MaterialButton btnStopGame;
    private GameSessionManager sessionManager;

    private TextView txtAccountLabel;
    private TextView txtAccountSummary;
    private TextView txtSelectedVersion;
    private TextView txtRuntimeSummary;
    private TextView txtLaunchLog;
    private View cardEngineRepair;
    private TextView txtEngineRepairTitle;
    private TextView txtEngineRepairDetail;
    private MaterialButton btnRepairEngine;
    private MaterialButton btnRefresh;

    private MicrosoftAuthManager authManager;
    private OfflineAccountManager offlineManager;
    private VersionManifestService manifestService;
    private JavaRuntimeManager runtimeManager;
    private LwjglBridge lwjglBridge;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_dashboard, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        authManager = new MicrosoftAuthManager(requireContext());
        offlineManager = new OfflineAccountManager(requireContext());
        manifestService = new VersionManifestService();
        runtimeManager = new JavaRuntimeManager(requireContext());
        lwjglBridge = new LwjglBridge(requireContext(), runtimeManager);

        txtAccountLabel = view.findViewById(R.id.txt_account_label);
        txtAccountSummary = view.findViewById(R.id.txt_account_summary);
        txtSelectedVersion = view.findViewById(R.id.txt_selected_version);
        txtRuntimeSummary = view.findViewById(R.id.txt_runtime_summary);
        txtLaunchLog = view.findViewById(R.id.txt_launch_log);
        cardEngineRepair = view.findViewById(R.id.card_engine_repair);
        txtEngineRepairTitle = view.findViewById(R.id.txt_engine_repair_title);
        txtEngineRepairDetail = view.findViewById(R.id.txt_engine_repair_detail);
        btnRepairEngine = view.findViewById(R.id.btn_repair_engine);
        MaterialButton btnRepairTasks = view.findViewById(R.id.btn_repair_tasks);
        btnRefresh = view.findViewById(R.id.btn_refresh_manifest);
        cardActiveSession = view.findViewById(R.id.card_active_session);
        txtSessionStatus = view.findViewById(R.id.txt_session_status);
        txtSessionDetail = view.findViewById(R.id.txt_session_detail);
        btnReturnToGame = view.findViewById(R.id.btn_return_to_game);
        btnStopGame = view.findViewById(R.id.btn_stop_game);
        MaterialButton btnOpenAccount = view.findViewById(R.id.btn_open_account);
        MaterialButton btnOpenMods = view.findViewById(R.id.btn_open_mods);
        MaterialButton btnPlay = view.findViewById(R.id.btn_play);
        MaterialButton btnEngineTest = view.findViewById(R.id.btn_engine_test);

        btnRepairEngine.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openRepairInstallerScreen();
            }
        });
        btnRepairTasks.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openTasksScreen();
            }
        });

        sessionManager = NexoraApplication.getInstance().getGameSessionManager();
        btnReturnToGame.setOnClickListener(v -> openGameplayActivity());
        btnStopGame.setOnClickListener(v -> {
            if (sessionManager != null && sessionManager.isSessionActive()) {
                GameRuntimeService.stopSession(requireContext());
                sessionManager.requestStop("Stopped from Dashboard");
                sessionManager.markStopped("Minecraft session stopped by user");
                appendLog("Minecraft session stopped.");
            } else if (sessionManager != null) {
                sessionManager.resetToIdle();
            }
        });

        btnOpenAccount.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).navigateToTab(R.id.nav_account);
            }
        });
        btnOpenMods.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openModsScreen();
            }
        });
        view.findViewById(R.id.btn_open_controls).setOnClickListener(v -> {
            android.content.Intent intent = new android.content.Intent(
                    requireContext(),
                    com.nexora.launcher.controls.GameplayActivity.class
            );
            startActivity(intent);
        });
        btnRefresh.setOnClickListener(v -> refreshManifest());
        btnPlay.setOnClickListener(v -> attemptLaunch());
        btnEngineTest.setOnClickListener(v -> runEngineInitTest());

        bindState();
        if (NexoraSessionState.get().getCachedManifest() == null) {
            refreshManifest();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isAdded()) {
            if (sessionManager != null) {
                sessionManager.addListener(this);
            }
            bindState();
        }
    }

    @Override
    public void onPause() {
        if (sessionManager != null) {
            sessionManager.removeListener(this);
        }
        super.onPause();
    }

    @Override
    public void onSessionChanged(GameSessionManager.SessionSnapshot snapshot) {
        if (!isAdded()) return;
        requireActivity().runOnUiThread(() -> bindSessionBanner(snapshot));
    }

    @Override
    public void onMemoryPressure(int level, String advisory) {
        if (!isAdded()) return;
        requireActivity().runOnUiThread(() -> appendLog("Memory advisory (" + level + "): " + advisory));
    }

    private void bindSessionBanner(GameSessionManager.SessionSnapshot s) {
        if (cardActiveSession == null || s == null) return;
        if (s.isActive()) {
            cardActiveSession.setVisibility(View.VISIBLE);
            String label = s.isInBackground()
                    ? "MINECRAFT RUNNING (BACKGROUND)"
                    : "MINECRAFT RUNNING";
            txtSessionStatus.setText(label);
            txtSessionStatus.setTextColor(androidx.core.content.ContextCompat.getColor(
                    requireContext(),
                    s.isInBackground() ? R.color.nexora_accent_glow : R.color.nexora_ok
            ));
            String elapsed = GameSessionManager.formatElapsed(s.getElapsedMs(System.currentTimeMillis()));
            txtSessionDetail.setText("MC " + s.versionId
                    + " · Java " + s.javaMajor
                    + " · " + s.maxRamMb + " MB · " + elapsed
                    + "\nSurface: " + s.rendererState.name() + " · " + s.statusDetail);
            btnReturnToGame.setVisibility(View.VISIBLE);
            btnStopGame.setText("Stop");
        } else if (s.state == GameSessionManager.SessionState.KILLED_BY_SYSTEM) {
            cardActiveSession.setVisibility(View.VISIBLE);
            txtSessionStatus.setText("PREVIOUS SESSION STOPPED BY ANDROID");
            txtSessionStatus.setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.nexora_warning));
            txtSessionDetail.setText(s.statusDetail);
            btnReturnToGame.setVisibility(View.GONE);
            btnStopGame.setText("Dismiss");
        } else {
            cardActiveSession.setVisibility(View.GONE);
        }
    }

    private void openGameplayActivity() {
        android.content.Intent intent = new android.content.Intent(
                requireContext(),
                com.nexora.launcher.controls.GameplayActivity.class
        );
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
                | android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        startActivity(intent);
    }

    private void bindState() {
        OfflineAccountManager.OfflineProfile offlineProfile = offlineManager.getActiveProfile();
        MicrosoftAuthManager.MinecraftProfile msProfile = authManager.getCachedProfile();
        if (offlineProfile != null) {
            txtAccountLabel.setText("Offline · Local Only");
            txtAccountSummary.setText(offlineProfile.username + "\n" + offlineProfile.uuid);
        } else if (msProfile != null) {
            txtAccountLabel.setText(authManager.isSessionValid(msProfile)
                    ? "Microsoft · Verified"
                    : "Microsoft · Expired");
            txtAccountSummary.setText(msProfile.username + "\n" + msProfile.uuid);
        } else {
            txtAccountLabel.setText("Active Account");
            txtAccountSummary.setText(R.string.account_not_signed_in);
        }

        VersionManifestService.VersionManifest manifest = NexoraSessionState.get().getCachedManifest();
        String chosen = NexoraSessionState.get().getSelectedVersionId();
        if (chosen != null) {
            int recJava = JavaRuntimeManager.recommendJavaMajor(chosen);
            txtSelectedVersion.setText("Minecraft " + chosen + " · Requires Java " + recJava);
        } else if (manifest != null) {
            txtSelectedVersion.setText("Release " + manifest.latestRelease + " · Snapshot " + manifest.latestSnapshot);
        }

        String abi = runtimeManager.getPrimaryAbi();
        List<Integer> runtimes = runtimeManager.getInstalledJavaMajors();
        LaunchConfig cfg = LaunchConfig.loadOrDefault(requireContext(), chosen);
        int effectiveJava = cfg.resolveEffectiveJavaMajor(chosen, abi);
        String fpsText = cfg.fpsLimit <= 0 ? "Unlimited" : (cfg.fpsLimit + " FPS");
        txtRuntimeSummary.setText(
                "ABI: " + abi + " · Renderer: " + cfg.renderer.name()
                        + " · RAM: " + cfg.minRamMb + "-" + cfg.allocatedRamMb + " MB · " + fpsText
                        + "\nJava " + effectiveJava + (cfg.autoSelectJava ? " (Auto)" : " (Manual)")
                        + " · Installed JRE: " + (runtimes.isEmpty() ? "None yet" : runtimes.toString())
        );
    }

    private void refreshManifest() {
        btnRefresh.setEnabled(false);
        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try {
                VersionManifestService.VersionManifest manifest = manifestService.fetchManifest();
                NexoraSessionState.get().setCachedManifest(manifest);
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    btnRefresh.setEnabled(true);
                    bindState();
                    appendLog("Fetched official Mojang manifest (" + manifest.versions.size() + " entries).");
                });
            } catch (Exception ex) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    btnRefresh.setEnabled(true);
                    txtSelectedVersion.setText(R.string.manifest_fetch_failed);
                    appendLog("Manifest error: " + ex.getMessage());
                });
            }
        });
    }

    private void attemptLaunch() {
        OfflineAccountManager.OfflineProfile offlineProfile = offlineManager.getActiveProfile();
        MicrosoftAuthManager.MinecraftProfile profile;
        if (offlineProfile != null) {
            profile = OfflineAccountManager.toLaunchProfile(offlineProfile);
            appendLog("Using OFFLINE local profile " + offlineProfile.username
                    + " (single-player / offline-mode only; online servers require Microsoft sign-in).");
        } else {
            profile = authManager.getCachedProfile();
            if (profile == null) {
                appendLog("Launch blocked: sign in with a Microsoft account or select an Offline profile in Accounts.");
                return;
            }
            if (!authManager.isSessionValid(profile)) {
                appendLog("Launch blocked: session expired or entitlement unverified. Refresh your Microsoft account session or switch to an Offline profile.");
                return;
            }
        }
        String versionId = NexoraSessionState.get().getSelectedVersionId();
        if (versionId == null) {
            appendLog("Launch blocked: refresh the official Mojang version manifest first.");
            return;
        }
        com.nexora.launcher.minecraft.InstalledVersionStore installedStore =
                new com.nexora.launcher.minecraft.InstalledVersionStore(NexoraApplication.getInstance().getFileManager());
        if (!installedStore.isInstalled(versionId)) {
            appendLog("Launch blocked: Minecraft " + versionId + " is not installed yet. Install it in the Versions tab first.");
            return;
        }
        LaunchConfig config = LaunchConfig.loadOrDefault(requireContext(), versionId);
        if (config.confirmBeforeLaunch) {
            int effectiveJava = config.resolveEffectiveJavaMajor(versionId, runtimeManager.getPrimaryAbi());
            new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                    .setTitle("Jalankan Minecraft " + versionId + "?")
                    .setMessage("Java " + effectiveJava
                            + " · RAM " + config.minRamMb + "–" + config.allocatedRamMb + " MB"
                            + "\nRenderer: " + config.renderer.displayName)
                    .setPositiveButton("Jalankan", (d, w) -> proceedWithLaunch(versionId, config, profile))
                    .setNegativeButton("Batal", null)
                    .show();
            return;
        }
        proceedWithLaunch(versionId, config, profile);
    }

    private void proceedWithLaunch(
            String versionId,
            LaunchConfig config,
            MicrosoftAuthManager.MinecraftProfile profile
    ) {
        // If a persistent session is already alive, return straight to it without restarting the JVM!
        if (sessionManager != null && sessionManager.isSessionActive()) {
            appendLog("Active session detected — returning to Minecraft without restarting JVM.");
            openGameplayActivity();
            return;
        }
        LwjglBridge.PreflightResult check = lwjglBridge.validateBeforeLaunch(config);
        if (!check.ready) {
            appendLog("Launch blocked — " + check.reason);
            showEngineRepairCard(check.reason, check.canRepairViaInstaller());
            return;
        }
        hideEngineRepairCard();
        final android.content.Context appContext = requireContext().getApplicationContext();
        String abi = runtimeManager.getPrimaryAbi();
        int effectiveJava = config.resolveEffectiveJavaMajor(versionId, abi);
        Map<String, String> env = lwjglBridge.prepareEnvironment(config, profile);
        appendLog("Starting " + check.provider.getEngineName() + " for Minecraft " + versionId + "...");
        GameRuntimeService.startSession(
                appContext,
                versionId,
                profile.username != null ? profile.username : "Player",
                effectiveJava,
                abi,
                config.renderer.name(),
                config.minRamMb,
                config.allocatedRamMb,
                true,
                false
        );
        check.provider.launch(appContext, config, profile, env, new MinecraftEngineProvider.LaunchCallback() {
            @Override
            public void onLog(String line) {
                if (isAdded()) requireActivity().runOnUiThread(() -> appendLog(line));
            }

            @Override
            public void onExited(int exitCode) {
                if (sessionManager != null) {
                    sessionManager.markStopped("JVM exited with code " + exitCode);
                }
                GameRuntimeService.stopSession(appContext);
                if (isAdded()) requireActivity().runOnUiThread(() -> appendLog("Process exited with code " + exitCode));
            }

            @Override
            public void onError(String message) {
                if (sessionManager != null) {
                    sessionManager.markError(message);
                }
                GameRuntimeService.stopSession(appContext);
                if (isAdded()) requireActivity().runOnUiThread(() -> appendLog("Engine error: " + message));
            }
        });
    }

    private void runEngineInitTest() {
        String versionId = NexoraSessionState.get().getSelectedVersionId();
        LaunchConfig config = LaunchConfig.loadOrDefault(requireContext(), versionId);
        appendLog("--- Running Engine Readiness & ABI Audit ---");
        com.nexora.launcher.engine.PojavCompatibleEngineProvider.InitCheckReport report =
                lwjglBridge.runInitializationDiagnostics(config);
        for (String line : report.lines) {
            appendLog(line);
        }
        appendLog("Result: " + (report.allReady ? "ENGINE READY" : "NOT READY — see missing items above"));
        if (!report.allReady) {
            LwjglBridge.PreflightResult check = lwjglBridge.validateBeforeLaunch(config);
            showEngineRepairCard(
                    check.ready ? "Required native engine verification failed." : check.reason,
                    check.canRepairViaInstaller()
            );
        } else {
            hideEngineRepairCard();
        }
    }

    private void showEngineRepairCard(String detail, boolean hasDownloadableRepair) {
        if (cardEngineRepair == null) return;
        cardEngineRepair.setVisibility(View.VISIBLE);
        if (txtEngineRepairTitle != null) {
            txtEngineRepairTitle.setText(hasDownloadableRepair
                    ? "Missing Engine Components (Repair Available)"
                    : "Native Engine Build Required (Launch Blocked)");
        }
        if (txtEngineRepairDetail != null) {
            txtEngineRepairDetail.setText(detail != null ? detail : "");
        }
        if (btnRepairEngine != null) {
            btnRepairEngine.setText(hasDownloadableRepair ? "Repair Engine" : "Open Installer");
        }
    }

    private void hideEngineRepairCard() {
        if (cardEngineRepair != null) {
            cardEngineRepair.setVisibility(View.GONE);
        }
    }

    private void appendLog(String line) {
        String existing = txtLaunchLog.getText().toString();
        txtLaunchLog.setText(existing.isEmpty() ? line : existing + "\n" + line);
    }
}
