package com.nexora.launcher.auth;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import com.nexora.launcher.BuildConfig;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.FormBody;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Official Microsoft OAuth 2.0 Device Code authentication & session manager:
 *   1. Microsoft Identity Platform (Device Code or Refresh Token)
 *   2. Xbox Live (user.auth.xboxlive.com)
 *   3. XSTS (xsts.auth.xboxlive.com) with explicit Xbox error mapping
 *   4. Minecraft Services login (api.minecraftservices.com/authentication/login_with_xbox)
 *   5. Ownership / Entitlement check (api.minecraftservices.com/entitlements/mcstore)
 *   6. Minecraft Profile validation (api.minecraftservices.com/minecraft/profile)
 *
 * Security guarantees:
 * - Zero password collection or storage.
 * - Zero fake accounts or auth bypass.
 * - Tokens stored exclusively in Android Keystore EncryptedSharedPreferences (API 23+);
 *   API 21-22 devices keep sessions in memory only (never plaintext disk).
 */
public class MicrosoftAuthManager {

    private static final String PREFS_NAME = "nexora_auth_encrypted";
    private static final String KEY_PROFILE_JSON = "mc_profile";
    private static final String KEY_REFRESH_TOKEN = "ms_refresh_token";

    private static final String MS_DEVICE_CODE_URL =
            "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode";
    private static final String MS_TOKEN_URL =
            "https://login.microsoftonline.com/consumers/oauth2/v2.0/token";
    private static final String XBL_AUTH_URL =
            "https://user.auth.xboxlive.com/user/authenticate";
    private static final String XSTS_AUTH_URL =
            "https://xsts.auth.xboxlive.com/xsts/authorize";
    private static final String MC_LOGIN_URL =
            "https://api.minecraftservices.com/authentication/login_with_xbox";
    private static final String MC_ENTITLEMENTS_URL =
            "https://api.minecraftservices.com/entitlements/mcstore";
    private static final String MC_PROFILE_URL =
            "https://api.minecraftservices.com/minecraft/profile";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");

    private final OkHttpClient client;
    private final Gson gson = new Gson();
    private final SharedPreferences encryptedPrefs;
    private MinecraftProfile sessionProfile;
    private String sessionRefreshToken;

    public MicrosoftAuthManager(Context context) {
        this.client = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build();
        this.encryptedPrefs = createEncryptedPrefs(context);
    }

    private SharedPreferences createEncryptedPrefs(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            // Never persist authentication tokens unencrypted on Android 5.0-5.1.
            return null;
        }
        try {
            MasterKey masterKey = new MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();
            return EncryptedSharedPreferences.create(
                    context,
                    PREFS_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );
        } catch (Exception ignored) {
            return null;
        }
    }

    public DeviceCodeResponse requestDeviceCode() throws IOException {
        if (BuildConfig.MICROSOFT_CLIENT_ID.isEmpty()) {
            throw new IllegalStateException("MICROSOFT_CLIENT_ID is not configured at build time.");
        }
        RequestBody body = new FormBody.Builder()
                .add("client_id", BuildConfig.MICROSOFT_CLIENT_ID)
                .add("scope", "XboxLive.signin offline_access")
                .build();
        Request request = new Request.Builder().url(MS_DEVICE_CODE_URL).post(body).build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new IOException("Microsoft device code request failed: HTTP " + response.code());
            }
            return gson.fromJson(response.body().string(), DeviceCodeResponse.class);
        }
    }

    public MinecraftProfile pollAndCompleteSignIn(DeviceCodeResponse code) throws IOException, InterruptedException {
        long deadline = System.currentTimeMillis() + (code.expiresIn * 1000L);
        long intervalMs = Math.max(code.interval, 5) * 1000L;

        while (System.currentTimeMillis() < deadline) {
            RequestBody body = new FormBody.Builder()
                    .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                    .add("client_id", BuildConfig.MICROSOFT_CLIENT_ID)
                    .add("device_code", code.deviceCode)
                    .build();
            Request request = new Request.Builder().url(MS_TOKEN_URL).post(body).build();
            try (Response response = client.newCall(request).execute()) {
                String payload = response.body() != null ? response.body().string() : "{}";
                JsonObject obj = gson.fromJson(payload, JsonObject.class);
                if (obj == null) {
                    throw new IOException("Malformed response from Microsoft token endpoint.");
                }
                if (response.isSuccessful() && obj.has("access_token")) {
                    String msAccessToken = obj.get("access_token").getAsString();
                    String refreshToken = obj.has("refresh_token") ? obj.get("refresh_token").getAsString() : null;
                    MinecraftProfile profile = exchangeForMinecraftProfile(msAccessToken);
                    saveSession(profile, refreshToken);
                    return profile;
                }
                String err = obj.has("error") ? obj.get("error").getAsString() : "unknown_error";
                if ("slow_down".equals(err)) {
                    intervalMs += 5000L;
                } else if (!"authorization_pending".equals(err)) {
                    throw new IOException("Microsoft OAuth failed: " + err);
                }
            }
            Thread.sleep(intervalMs);
        }
        throw new IOException("Microsoft device code expired before approval.");
    }

    public MinecraftProfile refreshSession() throws IOException {
        if (BuildConfig.MICROSOFT_CLIENT_ID.isEmpty()) {
            throw new IllegalStateException("MICROSOFT_CLIENT_ID is not configured at build time.");
        }
        String refreshToken = getStoredRefreshToken();
        if (refreshToken == null || refreshToken.isEmpty()) {
            throw new IOException("No refresh token available. Please sign in again.");
        }
        RequestBody body = new FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("client_id", BuildConfig.MICROSOFT_CLIENT_ID)
                .add("refresh_token", refreshToken)
                .add("scope", "XboxLive.signin offline_access")
                .build();
        Request request = new Request.Builder().url(MS_TOKEN_URL).post(body).build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                int code = response.code();
                if (code == 400 || code == 401) {
                    signOut();
                }
                throw new IOException("Microsoft session refresh failed: HTTP " + code);
            }
            JsonObject obj = gson.fromJson(response.body().string(), JsonObject.class);
            if (obj == null || !obj.has("access_token")) {
                throw new IOException("Microsoft refresh response missing access_token.");
            }
            String msAccessToken = obj.get("access_token").getAsString();
            String newRefresh = obj.has("refresh_token") ? obj.get("refresh_token").getAsString() : refreshToken;
            MinecraftProfile profile = exchangeForMinecraftProfile(msAccessToken);
            saveSession(profile, newRefresh);
            return profile;
        }
    }

    private MinecraftProfile exchangeForMinecraftProfile(String msAccessToken) throws IOException {
        // 1. Xbox Live token
        JsonObject xblProps = new JsonObject();
        xblProps.addProperty("AuthMethod", "RPS");
        xblProps.addProperty("SiteName", "user.auth.xboxlive.com");
        xblProps.addProperty("RpsTicket", "d=" + msAccessToken);

        JsonObject xblReq = new JsonObject();
        xblReq.add("Properties", xblProps);
        xblReq.addProperty("RelyingParty", "http://auth.xboxlive.com");
        xblReq.addProperty("TokenType", "JWT");

        JsonObject xblRes = postJson(XBL_AUTH_URL, xblReq, false);
        String xblToken = xblRes.get("Token").getAsString();
        String userHash = xblRes.getAsJsonObject("DisplayClaims")
                .getAsJsonArray("xui").get(0).getAsJsonObject().get("uhs").getAsString();

        // 2. XSTS token
        JsonArray userTokens = new JsonArray();
        userTokens.add(xblToken);
        JsonObject xstsProps = new JsonObject();
        xstsProps.addProperty("SandboxId", "RETAIL");
        xstsProps.add("UserTokens", userTokens);

        JsonObject xstsReq = new JsonObject();
        xstsReq.add("Properties", xstsProps);
        xstsReq.addProperty("RelyingParty", "rp://api.minecraftservices.com/");
        xstsReq.addProperty("TokenType", "JWT");

        JsonObject xstsRes = postJson(XSTS_AUTH_URL, xstsReq, true);
        String xstsToken = xstsRes.get("Token").getAsString();

        // 3. Minecraft Services login
        JsonObject mcReq = new JsonObject();
        mcReq.addProperty("identityToken", "XBL3.0 x=" + userHash + ";" + xstsToken);
        JsonObject mcRes = postJson(MC_LOGIN_URL, mcReq, false);
        String mcAccessToken = mcRes.get("access_token").getAsString();
        long expiresInSec = mcRes.has("expires_in") ? mcRes.get("expires_in").getAsLong() : 86400L;

        // 4. Ownership / Entitlement check
        boolean ownsGame = verifyMinecraftEntitlement(mcAccessToken);
        if (!ownsGame) {
            throw new IOException("This Microsoft account does not own Minecraft: Java Edition.");
        }

        // 5. Fetch official profile (name + UUID)
        Request profileRequest = new Request.Builder()
                .url(MC_PROFILE_URL)
                .header("Authorization", "Bearer " + mcAccessToken)
                .get()
                .build();
        try (Response response = client.newCall(profileRequest).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new IOException("Minecraft profile unavailable (HTTP " + response.code() + ").");
            }
            JsonObject profileObj = gson.fromJson(response.body().string(), JsonObject.class);
            if (profileObj == null || !profileObj.has("id") || !profileObj.has("name")) {
                throw new IOException("No Minecraft: Java Edition profile found for this account yet.");
            }
            MinecraftProfile profile = new MinecraftProfile();
            profile.uuid = profileObj.get("id").getAsString();
            profile.username = profileObj.get("name").getAsString();
            profile.accessToken = mcAccessToken;
            profile.entitlementVerified = true;
            profile.expiresAtEpochMs = System.currentTimeMillis() + (expiresInSec * 1000L);
            return profile;
        }
    }

    private boolean verifyMinecraftEntitlement(String mcAccessToken) throws IOException {
        Request req = new Request.Builder()
                .url(MC_ENTITLEMENTS_URL)
                .header("Authorization", "Bearer " + mcAccessToken)
                .get()
                .build();
        try (Response response = client.newCall(req).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new IOException("Entitlement verification failed (HTTP " + response.code() + ").");
            }
            JsonObject obj = gson.fromJson(response.body().string(), JsonObject.class);
            return hasMinecraftEntitlement(obj);
        }
    }

    public static boolean hasMinecraftEntitlement(JsonObject entitlementsJson) {
        if (entitlementsJson == null || !entitlementsJson.has("items")) {
            return false;
        }
        JsonArray items = entitlementsJson.getAsJsonArray("items");
        for (JsonElement el : items) {
            if (!el.isJsonObject()) continue;
            JsonObject item = el.getAsJsonObject();
            if (!item.has("name")) continue;
            String name = item.get("name").getAsString();
            if ("product_minecraft".equals(name) || "game_minecraft".equals(name)) {
                return true;
            }
        }
        return false;
    }

    public static String describeXstsError(long xErr) {
        if (xErr == 2148916233L) return "No Xbox profile exists for this Microsoft account.";
        if (xErr == 2148916235L) return "Xbox Live is unavailable in this account's country/region.";
        if (xErr == 2148916236L || xErr == 2148916237L) return "Adult verification is required on Xbox Live.";
        if (xErr == 2148916238L) return "Child account must be added to a Microsoft Family group.";
        return "Xbox XSTS authorization error code: " + xErr;
    }

    private JsonObject postJson(String url, JsonObject bodyObj, boolean inspectXstsError) throws IOException {
        Request request = new Request.Builder()
                .url(url)
                .post(RequestBody.create(gson.toJson(bodyObj), JSON))
                .build();
        try (Response response = client.newCall(request).execute()) {
            String raw = response.body() != null ? response.body().string() : "";
            if (!response.isSuccessful() || raw.isEmpty()) {
                if (inspectXstsError && !raw.isEmpty()) {
                    try {
                        JsonObject errObj = gson.fromJson(raw, JsonObject.class);
                        if (errObj != null && errObj.has("XErr")) {
                            throw new IOException(describeXstsError(errObj.get("XErr").getAsLong()));
                        }
                    } catch (IOException e) {
                        throw e;
                    } catch (Exception ignored) {
                        // Fall through to generic HTTP message
                    }
                }
                throw new IOException("Auth step failed at " + url + " (HTTP " + response.code() + ")");
            }
            return gson.fromJson(raw, JsonObject.class);
        }
    }

    private void saveSession(MinecraftProfile profile, String refreshToken) {
        this.sessionProfile = profile;
        this.sessionRefreshToken = refreshToken;
        if (encryptedPrefs != null) {
            SharedPreferences.Editor editor = encryptedPrefs.edit();
            editor.putString(KEY_PROFILE_JSON, gson.toJson(profile));
            if (refreshToken != null) {
                editor.putString(KEY_REFRESH_TOKEN, refreshToken);
            }
            editor.apply();
        }
    }

    private String getStoredRefreshToken() {
        if (sessionRefreshToken != null) {
            return sessionRefreshToken;
        }
        if (encryptedPrefs == null) return null;
        return encryptedPrefs.getString(KEY_REFRESH_TOKEN, null);
    }

    public MinecraftProfile getCachedProfile() {
        if (sessionProfile != null) {
            return sessionProfile;
        }
        if (encryptedPrefs == null) {
            return null;
        }
        String raw = encryptedPrefs.getString(KEY_PROFILE_JSON, null);
        if (raw == null) {
            return null;
        }
        sessionProfile = gson.fromJson(raw, MinecraftProfile.class);
        return sessionProfile;
    }

    public boolean isSessionValid(MinecraftProfile profile) {
        return profile != null
                && profile.entitlementVerified
                && profile.accessToken != null
                && System.currentTimeMillis() < profile.expiresAtEpochMs;
    }

    public void signOut() {
        sessionProfile = null;
        sessionRefreshToken = null;
        if (encryptedPrefs != null) {
            encryptedPrefs.edit().clear().apply();
        }
    }

    public static class DeviceCodeResponse {
        @SerializedName("device_code")
        public String deviceCode;
        @SerializedName("user_code")
        public String userCode;
        @SerializedName("verification_uri")
        public String verificationUri;
        @SerializedName("expires_in")
        public int expiresIn = 900;
        public int interval = 5;
    }

    public static class MinecraftProfile {
        public String uuid;
        public String username;
        public String accessToken;
        public boolean entitlementVerified;
        public long expiresAtEpochMs;
    }
}
