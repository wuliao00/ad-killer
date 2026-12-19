package io.github.adkiller.core;

/** Pure display-state helper for the home battery-optimization notice (never gates engine work). */
public final class KeepAliveNotice {
    public enum Battery { UNKNOWN, UNOPTIMIZED, OPTIMIZED }
    private KeepAliveNotice() {}

    public static Battery battery(Boolean ignoringBatteryOptimizations) {
        if (ignoringBatteryOptimizations == null) return Battery.UNKNOWN;
        return ignoringBatteryOptimizations ? Battery.OPTIMIZED : Battery.UNOPTIMIZED;
    }

    public static boolean showCard(boolean accessibilityEnabled) {
        return accessibilityEnabled;
    }

    public static boolean showRequestAction(Battery state) {
        return state == Battery.UNOPTIMIZED;
    }
}
