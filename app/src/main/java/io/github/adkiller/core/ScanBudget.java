package io.github.adkiller.core;

/** Event-driven upper bound, not a polling timer. Exhaustion waits for the next foreground session. */
public final class ScanBudget {
    public static final long INTERVAL_MS = 350;
    public static final int MAX_SCANS = 20;
    private int scans;
    private long last = -INTERVAL_MS;
    public boolean tryScan(long now) {
        if (scans >= MAX_SCANS || now < last || now - last < INTERVAL_MS) return false;
        scans++;
        last = now;
        return true;
    }
    public void reset() { scans = 0; last = -INTERVAL_MS; }
}
