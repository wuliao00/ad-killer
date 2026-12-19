package io.github.adkiller.core;

/** No polling: bounded window-event passes request scans. A persistent match must disappear before rearming. */
public final class PauseGate {
    public static final long INTERVAL_MS = 750;
    private long lastScan = -INTERVAL_MS, lastClick = -3000, absentSince = -1, windowStart = -1;
    private int attempts;
    private String latched;
    public boolean scan(long now) {
        if (now < lastScan || now - lastScan < INTERVAL_MS) return false;
        lastScan = now; return true;
    }
    public boolean mayAttempt(String kind, long now) {
        if (windowStart < 0 || now - windowStart >= 600000) { windowStart = now; attempts = 0; }
        return kind != null && !kind.equals(latched) && now >= lastClick && now - lastClick >= 3000 && attempts < 10;
    }
    public void attempt(String kind, long now) { latched = kind; lastClick = now; absentSince = -1; attempts++; }
    public void observed(boolean present, long now) {
        if (present) absentSince = -1;
        else if (absentSince < 0) absentSince = now;
        else if (now - absentSince >= 1500) latched = null;
    }
    public void leave() { latched = null; absentSince = -1; }
    /** True while a prior attempt is latched and the original matcher must keep observing absence. */
    public boolean needsAbsenceObservation() { return latched != null; }
}
