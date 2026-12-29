package com.nexora.launcher.engine;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Configures OpenAL Soft audio backend using Android OpenSL ES / AAudio.
 * Upstream license: LGPL-2.0-or-later (kcat/openal-soft).
 */
public class OpenAlAudioConfigurator {

    public static final String NATIVE_LIB_NAME = "openal";
    public static final String NATIVE_LIB_FILE = "libopenal.so";
    public static final String LICENSE_SPDX = "LGPL-2.0-or-later";

    private OpenAlAudioConfigurator() {}

    public static Map<String, String> buildEnv(boolean audioEnabled, boolean useAAudioOnApi27Plus) {
        return buildEnv(audioEnabled, "auto", 1024, useAAudioOnApi27Plus);
    }

    public static Map<String, String> buildEnv(
            boolean audioEnabled,
            String backend,
            int periodSize,
            boolean useAAudioOnApi27Plus
    ) {
        Map<String, String> env = new LinkedHashMap<>();
        if (!audioEnabled || "null".equals(backend)) {
            env.put("ALSOFT_DRIVERS", "null");
            env.put("ALSOFT_LOGLEVEL", "0");
            return env;
        }
        String driver;
        if ("opensl".equals(backend)) {
            driver = "opensl";
        } else if ("oboe".equals(backend)) {
            driver = useAAudioOnApi27Plus ? "oboe,opensl" : "opensl";
        } else {
            // OpenSL ES works across Android 5.0+ (API 21); AAudio optionally preferred on newer Android.
            driver = useAAudioOnApi27Plus ? "oboe,opensl" : "opensl";
        }
        int safePeriod = (periodSize == 512 || periodSize == 1024 || periodSize == 2048) ? periodSize : 1024;
        env.put("ALSOFT_DRIVERS", driver);
        env.put("ALSOFT_LOGLEVEL", "1");
        env.put("ALSOFT_PERIOD_SIZE", String.valueOf(safePeriod));
        env.put("ALSOFT_PERIODS", "3");
        return env;
    }
}
