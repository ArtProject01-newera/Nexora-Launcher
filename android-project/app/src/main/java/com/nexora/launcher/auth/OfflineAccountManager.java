package com.nexora.launcher.auth;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Local-only offline profile manager for NEXORA Launcher.
 *
 * Security boundaries:
 * - Never stores passwords, Microsoft tokens, or premium entitlements.
 * - Never performs network requests or sends offline profile data externally.
 * - Generates deterministic UUID v3 values using the standard Minecraft
 *   "OfflinePlayer:<username>" convention (never treated as a verified Microsoft UUID).
 * - Launch profiles built from offline entries always set entitlementVerified = false
 *   and an empty access token.
 */
public class OfflineAccountManager {

    private static final String PREFS_NAME = "nexora_offline_profiles";
    private static final String KEY_PROFILES = "profiles_json";
    private static final String KEY_ACTIVE_ID = "active_profile_id";

    public static final Pattern USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9_]{3,16}$");
    private static final Type PROFILE_LIST_TYPE = new TypeToken<List<OfflineProfile>>() {}.getType();

    private final SharedPreferences prefs;
    private final Gson gson = new Gson();

    public static class OfflineProfile {
        public String id;
        public String username;
        public String uuid;
        public long createdAtEpochMs;

        public OfflineProfile() {}

        public OfflineProfile(String id, String username, String uuid, long createdAtEpochMs) {
            this.id = id;
            this.username = username;
            this.uuid = uuid;
            this.createdAtEpochMs = createdAtEpochMs;
        }
    }

    public OfflineAccountManager(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * Validates a Minecraft Java username (3–16 characters: A-Z, a-z, 0-9, _).
     * Returns a user-facing error message if invalid, or null if valid.
     */
    public static String validateUsername(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "Username tidak boleh kosong.";
        }
        String trimmed = raw.trim();
        if (trimmed.length() < 3) {
            return "Username minimal 3 karakter.";
        }
        if (trimmed.length() > 16) {
            return "Username maksimal 16 karakter.";
        }
        if (!USERNAME_PATTERN.matcher(trimmed).matches()) {
            return "Hanya huruf (A-Z, a-z), angka (0-9), dan underscore (_) yang diperbolehkan.";
        }
        return null;
    }

    /**
     * Generates a consistent, deterministic local UUID v3 matching Java Edition's
     * OfflinePlayer:<username> convention.
     */
    public static String generateOfflineUuid(String username) {
        String clean = username == null ? "" : username.trim();
        byte[] nameBytes = ("OfflinePlayer:" + clean).getBytes(StandardCharsets.UTF_8);
        return UUID.nameUUIDFromBytes(nameBytes).toString();
    }

    /**
     * Converts a local offline profile into a non-privileged launch profile for the game engine.
     * Access token is empty and entitlementVerified is strictly false.
     */
    public static MicrosoftAuthManager.MinecraftProfile toLaunchProfile(OfflineProfile offline) {
        if (offline == null) return null;
        MicrosoftAuthManager.MinecraftProfile profile = new MicrosoftAuthManager.MinecraftProfile();
        profile.uuid = offline.uuid;
        profile.username = offline.username;
        profile.accessToken = "";
        profile.entitlementVerified = false;
        profile.expiresAtEpochMs = 0L;
        return profile;
    }

    public synchronized List<OfflineProfile> listProfiles() {
        String raw = prefs.getString(KEY_PROFILES, null);
        if (raw == null || raw.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            List<OfflineProfile> parsed = gson.fromJson(raw, PROFILE_LIST_TYPE);
            return parsed != null ? new ArrayList<>(parsed) : Collections.emptyList();
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    public synchronized String getActiveProfileId() {
        return prefs.getString(KEY_ACTIVE_ID, null);
    }

    public synchronized OfflineProfile getActiveProfile() {
        String activeId = getActiveProfileId();
        if (activeId == null || activeId.isEmpty()) {
            return null;
        }
        for (OfflineProfile profile : listProfiles()) {
            if (activeId.equals(profile.id)) {
                return profile;
            }
        }
        return null;
    }

    public synchronized void setActiveProfileId(String id) {
        if (id == null || id.trim().isEmpty()) {
            clearActiveProfile();
            return;
        }
        for (OfflineProfile profile : listProfiles()) {
            if (id.equals(profile.id)) {
                prefs.edit().putString(KEY_ACTIVE_ID, id).apply();
                return;
            }
        }
    }

    public synchronized void clearActiveProfile() {
        prefs.edit().remove(KEY_ACTIVE_ID).apply();
    }

    public synchronized OfflineProfile createProfile(String rawUsername) {
        String error = validateUsername(rawUsername);
        if (error != null) {
            throw new IllegalArgumentException(error);
        }
        String username = rawUsername.trim();
        List<OfflineProfile> profiles = new ArrayList<>(listProfiles());
        for (OfflineProfile existing : profiles) {
            if (existing.username != null && existing.username.equalsIgnoreCase(username)) {
                throw new IllegalArgumentException("Profil offline \"" + username + "\" sudah ada.");
            }
        }
        OfflineProfile created = new OfflineProfile(
                "offline-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 6),
                username,
                generateOfflineUuid(username),
                System.currentTimeMillis()
        );
        profiles.add(0, created);
        saveProfiles(profiles, created.id);
        return created;
    }

    public synchronized OfflineProfile renameProfile(String id, String rawUsername) {
        String error = validateUsername(rawUsername);
        if (error != null) {
            throw new IllegalArgumentException(error);
        }
        String username = rawUsername.trim();
        List<OfflineProfile> profiles = new ArrayList<>(listProfiles());
        for (OfflineProfile existing : profiles) {
            if (!existing.id.equals(id) && existing.username != null && existing.username.equalsIgnoreCase(username)) {
                throw new IllegalArgumentException("Username \"" + username + "\" sudah digunakan profil lain.");
            }
        }
        OfflineProfile updated = null;
        for (OfflineProfile profile : profiles) {
            if (profile.id.equals(id)) {
                profile.username = username;
                profile.uuid = generateOfflineUuid(username);
                updated = profile;
                break;
            }
        }
        if (updated == null) {
            throw new IllegalArgumentException("Profil offline tidak ditemukan.");
        }
        saveProfiles(profiles, getActiveProfileId());
        return updated;
    }

    public synchronized void deleteProfile(String id) {
        List<OfflineProfile> profiles = new ArrayList<>();
        for (OfflineProfile profile : listProfiles()) {
            if (!profile.id.equals(id)) {
                profiles.add(profile);
            }
        }
        String activeId = getActiveProfileId();
        String nextActiveId = activeId;
        if (id != null && id.equals(activeId)) {
            nextActiveId = profiles.isEmpty() ? null : profiles.get(0).id;
        }
        saveProfiles(profiles, nextActiveId);
    }

    private void saveProfiles(List<OfflineProfile> profiles, String activeId) {
        SharedPreferences.Editor editor = prefs.edit()
                .putString(KEY_PROFILES, gson.toJson(profiles));
        if (activeId == null || activeId.isEmpty()) {
            editor.remove(KEY_ACTIVE_ID);
        } else {
            editor.putString(KEY_ACTIVE_ID, activeId);
        }
        editor.apply();
    }
}
