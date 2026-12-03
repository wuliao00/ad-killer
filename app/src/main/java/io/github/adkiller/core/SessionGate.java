package io.github.adkiller.core;

/** A foreground session gets at most one attempted click, with monotonic time only. */
public final class SessionGate {
    public static final long WINDOW_MS = 10_000;
    private String foreground;
    private long started;
    private boolean attempted;
    private long lastAttempt = -2_000;

    public void foreground(String pkg, long now) {
        if (!pkg.equals(foreground)) {
            foreground = pkg;
            started = now;
            attempted = false;
        }
    }

    public boolean canAttempt(String pkg, long now) {
        return pkg.equals(foreground) && !attempted && now >= started
                && now - started < WINDOW_MS && now - lastAttempt >= 1_500;
    }

    public void recordAttempt(long now) { attempted = true; lastAttempt = now; }

    public void reset() { foreground = null; attempted = true; }
}
