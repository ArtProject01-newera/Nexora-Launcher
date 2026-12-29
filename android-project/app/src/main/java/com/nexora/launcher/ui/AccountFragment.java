package com.nexora.launcher.ui;

import android.app.AlertDialog;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.nexora.launcher.BuildConfig;
import com.nexora.launcher.NexoraApplication;
import com.nexora.launcher.R;
import com.nexora.launcher.auth.MicrosoftAuthManager;
import com.nexora.launcher.auth.OfflineAccountManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class AccountFragment extends Fragment {

    private MicrosoftAuthManager authManager;
    private OfflineAccountManager offlineManager;

    private TextView txtAccountName;
    private TextView txtAccountUuid;
    private TextView txtEntitlementStatus;
    private TextView txtOAuthStatus;
    private MaterialButton btnAccountAction;
    private MaterialButton btnRefreshSession;

    private EditText editOfflineUsername;
    private TextView txtOfflinePreview;
    private TextView txtOfflineFeedback;
    private LinearLayout containerOfflineProfiles;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_account, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        authManager = new MicrosoftAuthManager(requireContext());
        offlineManager = new OfflineAccountManager(requireContext());

        txtAccountName = view.findViewById(R.id.txt_account_name);
        txtAccountUuid = view.findViewById(R.id.txt_account_uuid);
        txtEntitlementStatus = view.findViewById(R.id.txt_entitlement_status);
        txtOAuthStatus = view.findViewById(R.id.txt_oauth_status);
        TextView txtSecurityNote = view.findViewById(R.id.txt_security_note);
        btnAccountAction = view.findViewById(R.id.btn_account_action);
        btnRefreshSession = view.findViewById(R.id.btn_refresh_session);

        editOfflineUsername = view.findViewById(R.id.edit_offline_username);
        txtOfflinePreview = view.findViewById(R.id.txt_offline_preview);
        txtOfflineFeedback = view.findViewById(R.id.txt_offline_feedback);
        MaterialButton btnCreateOffline = view.findViewById(R.id.btn_create_offline);
        containerOfflineProfiles = view.findViewById(R.id.container_offline_profiles);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            txtSecurityNote.setText("Token storage: Android Keystore AES-256-GCM EncryptedSharedPreferences.");
        } else {
            txtSecurityNote.setText("Token storage: Memory-only session on Android 5.0–5.1 (never plaintext disk).");
        }

        btnAccountAction.setOnClickListener(v -> handleAction());
        btnRefreshSession.setOnClickListener(v -> handleRefresh());
        btnCreateOffline.setOnClickListener(v -> handleCreateOffline());

        editOfflineUsername.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateOfflinePreview(s == null ? "" : s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        bindProfile();
        bindOfflineProfiles();
    }

    private void updateOfflinePreview(String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            txtOfflinePreview.setText("Preview: enter a valid Minecraft username");
            txtOfflinePreview.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary));
            return;
        }
        String error = OfflineAccountManager.validateUsername(trimmed);
        if (error != null) {
            txtOfflinePreview.setText("Invalid: " + error);
            txtOfflinePreview.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_warning));
        } else {
            String uuid = OfflineAccountManager.generateOfflineUuid(trimmed);
            txtOfflinePreview.setText("Preview: " + trimmed + "\nLocal UUID: " + uuid);
            txtOfflinePreview.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_ok));
        }
    }

    private void showOfflineFeedback(String message, boolean isError) {
        txtOfflineFeedback.setVisibility(View.VISIBLE);
        txtOfflineFeedback.setText(message);
        txtOfflineFeedback.setTextColor(ContextCompat.getColor(
                requireContext(),
                isError ? R.color.nexora_danger : R.color.nexora_ok
        ));
    }

    private void handleCreateOffline() {
        String raw = editOfflineUsername.getText() == null ? "" : editOfflineUsername.getText().toString();
        try {
            OfflineAccountManager.OfflineProfile created = offlineManager.createProfile(raw);
            editOfflineUsername.setText("");
            showOfflineFeedback("Created & selected offline profile: " + created.username, false);
            bindProfile();
            bindOfflineProfiles();
        } catch (IllegalArgumentException ex) {
            showOfflineFeedback(ex.getMessage(), true);
        }
    }

    private void bindOfflineProfiles() {
        containerOfflineProfiles.removeAllViews();
        List<OfflineAccountManager.OfflineProfile> profiles = offlineManager.listProfiles();
        String activeId = offlineManager.getActiveProfileId();

        if (profiles.isEmpty()) {
            TextView empty = new TextView(requireContext());
            empty.setText("No offline profiles saved yet.");
            empty.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary));
            empty.setTextSize(11f);
            empty.setPadding(8, 12, 8, 12);
            containerOfflineProfiles.addView(empty);
            return;
        }

        float density = getResources().getDisplayMetrics().density;
        int pad = Math.round(10 * density);
        int gap = Math.round(8 * density);

        for (OfflineAccountManager.OfflineProfile profile : profiles) {
            boolean isActive = profile.id != null && profile.id.equals(activeId);

            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackgroundResource(R.drawable.bg_log_surface);
            row.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            rowParams.bottomMargin = gap;
            row.setLayoutParams(rowParams);

            LinearLayout header = new LinearLayout(requireContext());
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);

            TextView nameView = new TextView(requireContext());
            nameView.setText(profile.username);
            nameView.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_primary));
            nameView.setTextSize(13f);
            nameView.setTypeface(nameView.getTypeface(), android.graphics.Typeface.BOLD);
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            );
            header.addView(nameView, nameParams);

            TextView badge = new TextView(requireContext());
            badge.setText(isActive ? "ACTIVE · OFFLINE" : "OFFLINE");
            badge.setTextSize(10f);
            badge.setTextColor(ContextCompat.getColor(
                    requireContext(),
                    isActive ? R.color.nexora_accent_bright : R.color.nexora_text_secondary
            ));
            header.addView(badge);
            row.addView(header);

            TextView uuidView = new TextView(requireContext());
            uuidView.setText(profile.uuid);
            uuidView.setTextSize(10f);
            uuidView.setTypeface(android.graphics.Typeface.MONOSPACE);
            uuidView.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary));
            row.addView(uuidView);

            LinearLayout actions = new LinearLayout(requireContext());
            actions.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams actParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            actParams.topMargin = Math.round(6 * density);
            actions.setLayoutParams(actParams);

            MaterialButton btnSelect = makeCompactButton(isActive ? "Selected" : "Select Profile", !isActive);
            btnSelect.setEnabled(!isActive);
            btnSelect.setOnClickListener(v -> {
                offlineManager.setActiveProfileId(profile.id);
                showOfflineFeedback("Active profile set to offline: " + profile.username, false);
                bindProfile();
                bindOfflineProfiles();
            });
            LinearLayout.LayoutParams selParams = new LinearLayout.LayoutParams(
                    0, Math.round(34 * density), 1f
            );
            selParams.setMarginEnd(Math.round(6 * density));
            actions.addView(btnSelect, selParams);

            MaterialButton btnRename = makeCompactButton("Rename", false);
            btnRename.setOnClickListener(v -> promptRenameOffline(profile));
            LinearLayout.LayoutParams renParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(34 * density)
            );
            renParams.setMarginEnd(Math.round(6 * density));
            actions.addView(btnRename, renParams);

            MaterialButton btnDelete = makeCompactButton("Delete", false);
            btnDelete.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_danger));
            btnDelete.setOnClickListener(v -> confirmDeleteOffline(profile));
            LinearLayout.LayoutParams delParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(34 * density)
            );
            actions.addView(btnDelete, delParams);

            row.addView(actions);
            containerOfflineProfiles.addView(row);
        }
    }

    private MaterialButton makeCompactButton(String label, boolean primary) {
        MaterialButton btn = new MaterialButton(
                requireContext(),
                null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle
        );
        btn.setText(label);
        btn.setTextSize(10.5f);
        btn.setAllCaps(false);
        btn.setInsetTop(0);
        btn.setInsetBottom(0);
        btn.setMinimumHeight(0);
        btn.setCornerRadius(Math.round(8 * getResources().getDisplayMetrics().density));
        if (primary) {
            btn.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), R.color.nexora_accent));
            btn.setTextColor(0xFFFFFFFF);
            btn.setStrokeWidth(0);
        } else {
            btn.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_primary));
            btn.setStrokeColor(ContextCompat.getColorStateList(requireContext(), R.color.nexora_border));
        }
        return btn;
    }

    private void promptRenameOffline(OfflineAccountManager.OfflineProfile profile) {
        EditText input = new EditText(requireContext());
        input.setSingleLine(true);
        input.setText(profile.username);
        input.setSelection(profile.username.length());
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(requireContext())
                .setTitle("Rename Offline Profile")
                .setMessage("Enter a valid Minecraft username (3-16: A-Z, 0-9, _). Local UUID updates consistently.")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    String nextName = input.getText() == null ? "" : input.getText().toString();
                    try {
                        OfflineAccountManager.OfflineProfile updated =
                                offlineManager.renameProfile(profile.id, nextName);
                        showOfflineFeedback("Renamed to " + updated.username, false);
                        bindOfflineProfiles();
                    } catch (IllegalArgumentException ex) {
                        showOfflineFeedback(ex.getMessage(), true);
                    }
                })
                .show();
    }

    private void confirmDeleteOffline(OfflineAccountManager.OfflineProfile profile) {
        new AlertDialog.Builder(requireContext())
                .setTitle("Delete Offline Profile")
                .setMessage("Remove local profile \"" + profile.username + "\"?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    offlineManager.deleteProfile(profile.id);
                    showOfflineFeedback("Deleted offline profile: " + profile.username, false);
                    bindProfile();
                    bindOfflineProfiles();
                })
                .show();
    }

    private void bindProfile() {
        MicrosoftAuthManager.MinecraftProfile profile = authManager.getCachedProfile();
        boolean offlineActive = offlineManager.getActiveProfile() != null;
        if (profile != null) {
            boolean valid = authManager.isSessionValid(profile);
            String expiry = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                    .format(new Date(profile.expiresAtEpochMs));
            txtAccountName.setText(profile.username);
            txtAccountUuid.setText("UUID: " + profile.uuid);
            String modeNote = offlineActive ? " · Overridden by Offline" : "";
            txtEntitlementStatus.setText(
                    "Microsoft · " + (profile.entitlementVerified ? "VERIFIED" : "UNVERIFIED")
                            + " · Session: " + (valid ? "ACTIVE until " + expiry : "EXPIRED")
                            + modeNote
            );
            txtEntitlementStatus.setTextColor(ContextCompat.getColor(
                    requireContext(),
                    valid ? R.color.nexora_ok : R.color.nexora_warning
            ));
            btnAccountAction.setText(R.string.action_sign_out);
            btnRefreshSession.setVisibility(View.VISIBLE);
        } else {
            txtAccountName.setText(R.string.account_not_signed_in);
            txtAccountUuid.setText(BuildConfig.MICROSOFT_CLIENT_ID.isEmpty()
                    ? "MICROSOFT_CLIENT_ID not configured at build time"
                    : "Ready for official Device Code authentication");
            txtEntitlementStatus.setText(offlineActive
                    ? "Using Offline · Local Only profile for PLAY"
                    : "Entitlement: awaiting Microsoft sign-in");
            txtEntitlementStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.nexora_text_secondary));
            btnAccountAction.setText(R.string.action_sign_in_microsoft);
            btnRefreshSession.setVisibility(View.GONE);
        }
    }

    private void handleAction() {
        if (authManager.getCachedProfile() != null) {
            authManager.signOut();
            bindProfile();
            txtOAuthStatus.setText("Signed out. Cleared encrypted token storage.");
            return;
        }
        if (BuildConfig.MICROSOFT_CLIENT_ID.isEmpty()) {
            txtOAuthStatus.setText(R.string.oauth_setup_hint);
            return;
        }
        btnAccountAction.setEnabled(false);
        txtOAuthStatus.setText("Requesting official Microsoft device code...");
        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try {
                MicrosoftAuthManager.DeviceCodeResponse code = authManager.requestDeviceCode();
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> txtOAuthStatus.setText(
                        "Open in browser:\n" + code.verificationUri
                                + "\n\nEnter code: " + code.userCode
                                + "\nWaiting for Microsoft approval..."
                ));
                MicrosoftAuthManager.MinecraftProfile profile = authManager.pollAndCompleteSignIn(code);
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    offlineManager.clearActiveProfile();
                    btnAccountAction.setEnabled(true);
                    bindProfile();
                    bindOfflineProfiles();
                    txtOAuthStatus.setText(
                            "Verified ownership & profile: " + profile.username + " (" + profile.uuid + ")"
                    );
                });
            } catch (Exception ex) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    btnAccountAction.setEnabled(true);
                    txtOAuthStatus.setText("Sign-in error: " + ex.getMessage());
                });
            }
        });
    }

    private void handleRefresh() {
        btnRefreshSession.setEnabled(false);
        txtOAuthStatus.setText("Refreshing Microsoft & Minecraft Services session...");
        NexoraApplication.getInstance().getIoExecutor().execute(() -> {
            try {
                MicrosoftAuthManager.MinecraftProfile profile = authManager.refreshSession();
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    btnRefreshSession.setEnabled(true);
                    offlineManager.clearActiveProfile();
                    bindProfile();
                    bindOfflineProfiles();
                    txtOAuthStatus.setText("Session refreshed for " + profile.username + ".");
                });
            } catch (Exception ex) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    btnRefreshSession.setEnabled(true);
                    bindProfile();
                    txtOAuthStatus.setText("Refresh failed: " + ex.getMessage());
                });
            }
        });
    }
}
