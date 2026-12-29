package com.nexora.launcher.ui;

import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class AccountFragment extends Fragment {

    private MicrosoftAuthManager authManager;
    private TextView txtAccountName;
    private TextView txtAccountUuid;
    private TextView txtEntitlementStatus;
    private TextView txtOAuthStatus;
    private MaterialButton btnAccountAction;
    private MaterialButton btnRefreshSession;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_account, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        authManager = new MicrosoftAuthManager(requireContext());

        txtAccountName = view.findViewById(R.id.txt_account_name);
        txtAccountUuid = view.findViewById(R.id.txt_account_uuid);
        txtEntitlementStatus = view.findViewById(R.id.txt_entitlement_status);
        txtOAuthStatus = view.findViewById(R.id.txt_oauth_status);
        TextView txtSecurityNote = view.findViewById(R.id.txt_security_note);
        btnAccountAction = view.findViewById(R.id.btn_account_action);
        btnRefreshSession = view.findViewById(R.id.btn_refresh_session);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            txtSecurityNote.setText("Token storage: Android Keystore AES-256-GCM EncryptedSharedPreferences.");
        } else {
            txtSecurityNote.setText("Token storage: Memory-only session on Android 5.0–5.1 (never plaintext disk).");
        }

        btnAccountAction.setOnClickListener(v -> handleAction());
        btnRefreshSession.setOnClickListener(v -> handleRefresh());
        bindProfile();
    }

    private void bindProfile() {
        MicrosoftAuthManager.MinecraftProfile profile = authManager.getCachedProfile();
        if (profile != null) {
            boolean valid = authManager.isSessionValid(profile);
            String expiry = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                    .format(new Date(profile.expiresAtEpochMs));
            txtAccountName.setText(profile.username);
            txtAccountUuid.setText("UUID: " + profile.uuid);
            txtEntitlementStatus.setText(
                    "Entitlement: " + (profile.entitlementVerified ? "VERIFIED" : "UNVERIFIED")
                            + " · Session: " + (valid ? "ACTIVE until " + expiry : "EXPIRED")
            );
            txtEntitlementStatus.setTextColor(ContextCompat.getColor(
                    requireContext(),
                    valid ? R.color.nexora_accent : R.color.nexora_warning
            ));
            btnAccountAction.setText(R.string.action_sign_out);
            btnRefreshSession.setVisibility(View.VISIBLE);
        } else {
            txtAccountName.setText(R.string.account_not_signed_in);
            txtAccountUuid.setText(BuildConfig.MICROSOFT_CLIENT_ID.isEmpty()
                    ? "MICROSOFT_CLIENT_ID not configured at build time"
                    : "Ready for official Device Code authentication");
            txtEntitlementStatus.setText("Entitlement: awaiting sign-in");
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
                    btnAccountAction.setEnabled(true);
                    bindProfile();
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
                    bindProfile();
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
