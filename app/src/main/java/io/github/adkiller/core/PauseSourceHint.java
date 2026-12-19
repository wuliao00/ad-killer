package io.github.adkiller.core;

import java.util.List;

/**
 * Source-local, read-only prefilter for the Bilibili pause countdown.
 * It never authorizes a click: HIT and UNKNOWN continue the existing full matcher and all
 * gates. Only a complete snapshot of a small leaf group may return MISS (skip full tree scan).
 */
public final class PauseSourceHint {
    public enum Verdict { HIT, MISS, UNKNOWN }
    private PauseSourceHint() {}

    public static Verdict classify(String pkg, String activity, List<String> labels, boolean complete) {
        if (!PausePolicy.activity(pkg, activity)) return Verdict.UNKNOWN;
        boolean cancel = false, notice = false;
        for (String raw : labels) {
            String s = raw == null ? "" : raw.trim();
            if ("取消".equals(s)) cancel = true;
            if (PausePolicy.countdownNotice(s)) notice = true;
        }
        if (cancel && notice) return Verdict.HIT;
        return complete ? Verdict.MISS : Verdict.UNKNOWN;
    }
}
