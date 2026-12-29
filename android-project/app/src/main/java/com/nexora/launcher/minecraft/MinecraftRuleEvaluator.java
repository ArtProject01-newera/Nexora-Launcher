package com.nexora.launcher.minecraft;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Evaluates official Mojang library rules for Android (Linux JVM environment).
 * Skips Windows/macOS-only libraries and respects disallow/allow ordering.
 */
public class MinecraftRuleEvaluator {

    private MinecraftRuleEvaluator() {}

    public static boolean isLibraryAllowedForAndroid(JsonObject libraryObj) {
        if (libraryObj == null || !libraryObj.has("rules")) {
            return true;
        }
        JsonArray rules = libraryObj.getAsJsonArray("rules");
        boolean allowed = false;
        for (JsonElement el : rules) {
            if (!el.isJsonObject()) continue;
            JsonObject rule = el.getAsJsonObject();
            String action = rule.has("action") ? rule.get("action").getAsString() : "allow";
            boolean matches = true;

            if (rule.has("os") && rule.get("os").isJsonObject()) {
                JsonObject os = rule.getAsJsonObject("os");
                if (os.has("name")) {
                    String osName = os.get("name").getAsString();
                    matches = "linux".equalsIgnoreCase(osName);
                }
            }
            if (matches) {
                allowed = "allow".equalsIgnoreCase(action);
            }
        }
        return allowed;
    }
}
