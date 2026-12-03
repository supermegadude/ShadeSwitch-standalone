package com.samsung.music.qs.lagfix.core;

import java.util.LinkedHashMap;
import java.util.Map;

/** Maps Samsung model numbers (SM-S918B, SM-S918U1, ...) to marketing names for display. */
public final class DeviceNames {
    private DeviceNames() {}

    private static final Map<String, String> PREFIXES = new LinkedHashMap<>();

    static {
        PREFIXES.put("SM-S911", "Galaxy S23");
        PREFIXES.put("SM-S916", "Galaxy S23+");
        PREFIXES.put("SM-S918", "Galaxy S23 Ultra");
        PREFIXES.put("SM-S711", "Galaxy S23 FE");
        PREFIXES.put("SM-S921", "Galaxy S24");
        PREFIXES.put("SM-S926", "Galaxy S24+");
        PREFIXES.put("SM-S928", "Galaxy S24 Ultra");
        PREFIXES.put("SM-S721", "Galaxy S24 FE");
        PREFIXES.put("SM-S931", "Galaxy S25");
        PREFIXES.put("SM-S936", "Galaxy S25+");
        PREFIXES.put("SM-S937", "Galaxy S25 Edge");
        PREFIXES.put("SM-S938", "Galaxy S25 Ultra");
        PREFIXES.put("SM-F946", "Galaxy Z Fold5");
        PREFIXES.put("SM-F731", "Galaxy Z Flip5");
        PREFIXES.put("SM-F956", "Galaxy Z Fold6");
        PREFIXES.put("SM-F741", "Galaxy Z Flip6");
        PREFIXES.put("SM-F966", "Galaxy Z Fold7");
        PREFIXES.put("SM-F766", "Galaxy Z Flip7");
    }

    /** Marketing name, or null if the model is not in the table. */
    public static String marketingName(String model) {
        if (model == null) return null;
        String upper = model.trim().toUpperCase(java.util.Locale.ROOT);
        for (Map.Entry<String, String> entry : PREFIXES.entrySet()) {
            if (upper.startsWith(entry.getKey())) return entry.getValue();
        }
        return null;
    }

    public static boolean isGalaxyS23Ultra(String model) {
        return "Galaxy S23 Ultra".equals(marketingName(model));
    }

    public static boolean isSamsung(String manufacturer) {
        return manufacturer != null && manufacturer.trim().equalsIgnoreCase("samsung");
    }
}
