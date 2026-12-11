package io.github.adkiller.core;

/** Deliberately small public API: no enable, rule mutation, UI-click or reward-BACK operation. */
public final class ExternalControl {
    public static final String PAUSE = "io.github.adkiller.action.PAUSE";
    public static final String OPEN = "io.github.adkiller.action.OPEN";
    public enum Request { PAUSE, OPEN, REJECT }
    private ExternalControl() {}
    public static Request parse(String action, boolean hasUri) {
        if (hasUri) return Request.REJECT;
        if (PAUSE.equals(action)) return Request.PAUSE;
        if (OPEN.equals(action)) return Request.OPEN;
        return Request.REJECT;
    }
}
