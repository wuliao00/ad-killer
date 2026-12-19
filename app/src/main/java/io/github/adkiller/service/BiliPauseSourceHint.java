package io.github.adkiller.service;

import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.core.PausePolicy;
import io.github.adkiller.core.PauseSourceHint;
import java.util.ArrayList;
import java.util.List;

/**
 * Read-only source-local prefilter. It never clicks and never authorizes a click; every
 * failure or unknown shape returns UNKNOWN so the existing full matcher runs unchanged.
 */
final class BiliPauseSourceHint {
    private static final int MAX_CHILDREN = 5;
    private BiliPauseSourceHint() {}

    static PauseSourceHint.Verdict inspect(AccessibilityEvent event, String activity) {
        if (event == null) return PauseSourceHint.Verdict.UNKNOWN;
        AccessibilityNodeInfo source = null, parent = null;
        try {
            source = event.getSource();
            if (source == null) return PauseSourceHint.Verdict.UNKNOWN;
            if (source.getChildCount() != 0) return PauseSourceHint.Verdict.UNKNOWN;
            String own = label(source);
            if (own.isEmpty()) return PauseSourceHint.Verdict.UNKNOWN;
            parent = source.getParent();
            if (parent == null) return PauseSourceHint.Verdict.UNKNOWN;
            int n = parent.getChildCount();
            if (n < 1 || n > MAX_CHILDREN) return PauseSourceHint.Verdict.UNKNOWN;
            List<String> labels = new ArrayList<>(n + 1);
            labels.add(own);
            for (int i = 0; i < n; i++) {
                AccessibilityNodeInfo child = parent.getChild(i);
                if (child == null) return PauseSourceHint.Verdict.UNKNOWN;
                try { labels.add(label(child)); } finally { child.recycle(); }
            }
            return PauseSourceHint.classify(PausePolicy.PACKAGE, activity, labels, true);
        } catch (RuntimeException stale) {
            return PauseSourceHint.Verdict.UNKNOWN;
        } finally {
            if (parent != null) parent.recycle();
            if (source != null) source.recycle();
        }
    }

    private static String label(AccessibilityNodeInfo node) {
        CharSequence text = node.getText();
        if (text == null || text.length() == 0) text = node.getContentDescription();
        return text == null ? "" : text.toString().trim();
    }
}
