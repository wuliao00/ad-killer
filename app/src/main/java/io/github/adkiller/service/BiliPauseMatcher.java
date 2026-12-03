package io.github.adkiller.service;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.core.PausePolicy;
import java.util.ArrayList;
import java.util.List;

/** Bounded literal queries and semantic guards; no remote DSL, screenshots or coordinate input. */
final class BiliPauseMatcher {
    static final class Candidate implements AutoCloseable {
        final AccessibilityNodeInfo target;
        final String kind;
        Candidate(AccessibilityNodeInfo target, String kind) { this.target = AccessibilityNodeInfo.obtain(target); this.kind = kind; }
        @Override public void close() { target.recycle(); }
    }
    static Candidate find(AccessibilityNodeInfo root, String activity) {
        Candidate result = query(root, activity, "取消", false);
        return result != null ? result : query(root, activity, "关闭暂停页", true);
    }
    private static Candidate query(AccessibilityNodeInfo root, String activity, String value, boolean close) {
        List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByText(value);
        if (matches == null) return null;
        try {
            for (int i = 0; i < Math.min(matches.size(), 24); i++) {
                AccessibilityNodeInfo node = matches.get(i);
                if (!eligible(node)) continue;
                if (!close && node.isClickable() && PausePolicy.countdown(PausePolicy.PACKAGE, activity,
                        label(node), siblings(node), ancestors(node))) return new Candidate(node, PausePolicy.COUNTDOWN);
                if (close && PausePolicy.close(PausePolicy.PACKAGE, activity,
                        node.getContentDescription() == null ? "" : node.getContentDescription().toString(), nearbyAdControl(node))) {
                    if (node.isClickable()) return new Candidate(node, PausePolicy.CLOSE);
                    AccessibilityNodeInfo parent = node.getParent();
                    try {
                        // Narrow exception to the no-parent rule: a tiny, unambiguous close affordance only.
                        if (eligible(parent) && parent.isClickable() && parent.getChildCount() <= 3 && closeOnly(parent))
                            return new Candidate(parent, PausePolicy.CLOSE);
                    } finally { if (parent != null) parent.recycle(); }
                }
            }
            return null;
        } finally { for (AccessibilityNodeInfo node : matches) node.recycle(); }
    }
    private static boolean eligible(AccessibilityNodeInfo node) {
        return node != null && node.isVisibleToUser() && node.isEnabled() && !node.isPassword() && !node.isEditable()
                && !node.isCheckable() && !node.isScrollable() && PausePolicy.PACKAGE.contentEquals(node.getPackageName() == null ? "" : node.getPackageName());
    }
    private static String label(AccessibilityNodeInfo node) {
        CharSequence text = node.getText();
        if (text == null || text.length() == 0) text = node.getContentDescription();
        return text == null ? "" : text.toString().trim();
    }
    private static List<String> siblings(AccessibilityNodeInfo node) {
        List<String> labels = new ArrayList<>(); AccessibilityNodeInfo parent = node.getParent();
        if (parent == null) return labels;
        try {
            for (int i = 0; i < Math.min(parent.getChildCount(), 12); i++) {
                AccessibilityNodeInfo child = parent.getChild(i);
                if (child != null) try { if (eligible(child)) labels.add(label(child)); } finally { child.recycle(); }
            }
        } finally { parent.recycle(); }
        return labels;
    }
    private static List<String> ancestors(AccessibilityNodeInfo node) {
        List<String> ids = new ArrayList<>(); AccessibilityNodeInfo current = node.getParent();
        for (int i = 0; current != null && i < 24; i++) {
            AccessibilityNodeInfo next = null;
            try { ids.add(current.getViewIdResourceName()); next = current.getParent(); }
            finally { current.recycle(); }
            current = next;
        }
        if (current != null) current.recycle();
        return ids;
    }
    private static boolean closeOnly(AccessibilityNodeInfo parent) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            AccessibilityNodeInfo child = parent.getChild(i);
            if (child != null) try {
                String text = label(child);
                if (!text.isEmpty() && !"关闭暂停页".equals(text)) return false;
                if (child.isPassword() || child.isEditable()) return false;
            } finally { child.recycle(); }
        }
        return true;
    }
    private static boolean nearbyAdControl(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo parent = node.getParent();
        if (parent == null) return false;
        AccessibilityNodeInfo grandparent = null;
        try {
            grandparent = parent.getParent();
            AccessibilityNodeInfo scope = grandparent == null ? parent : grandparent;
            List<AccessibilityNodeInfo> controls = scope.findAccessibilityNodeInfosByText("不感兴趣");
            if (controls == null) return false;
            try {
                for (AccessibilityNodeInfo control : controls) if (eligible(control) && "不感兴趣".equals(label(control))) return true;
            } finally { for (AccessibilityNodeInfo control : controls) control.recycle(); }
            return false;
        } finally { parent.recycle(); if (grandparent != null) grandparent.recycle(); }
    }
    static boolean safe(AccessibilityNodeInfo node, Rect window) {
        Rect r = new Rect(); node.getBoundsInScreen(r);
        return eligible(node) && node.isClickable() && node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
                && PausePolicy.safeBounds(r.left, r.top, r.right, r.bottom, window.left, window.top, window.right, window.bottom);
    }
}
