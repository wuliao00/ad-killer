package io.github.adkiller.service;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.core.PausePolicy;
import java.util.ArrayList;
import java.util.ArrayDeque;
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
        if (result != null) { AdAccessibilityService.diagLine("find cancel candidate"); return result; }
        result = query(root, activity, "关闭暂停页", true);
        if (result != null) { AdAccessibilityService.diagLine("find close candidate"); return result; }
        // Compose AccessibilityNodeProvider implementations may not implement text search.
        // A failed fast query is not evidence of absence: use a bounded semantic-tree fallback.
        result = boundedTree(root, activity);
        AdAccessibilityService.diagLine("find fallback=" + (result == null ? "null" : result.kind));
        return result;
    }
    private static Candidate query(AccessibilityNodeInfo root, String activity, String value, boolean close) {
        List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByText(value);
        AdAccessibilityService.diagLine("query " + value + " matches=" + (matches == null ? -1 : matches.size()));
        if (matches == null) return null;
        try {
            for (int i = 0; i < Math.min(matches.size(), 24); i++) {
                AccessibilityNodeInfo node = matches.get(i);
                Candidate result = inspect(node, activity, close);
                if (result != null) return result;
            }
            return null;
        } finally { for (AccessibilityNodeInfo node : matches) node.recycle(); }
    }
    private static Candidate inspect(AccessibilityNodeInfo node, String activity, boolean close) {
        if (!eligible(node)) return null;
        if (!close && "取消".equals(label(node))) {
            AdAccessibilityService.diagLine("cancel node clickable=" + node.isClickable()
                    + " cls=" + node.getClassName() + " vid=" + node.getViewIdResourceName()
                    + " sibs=" + siblings(node) + " anc=" + ancestors(node));
        }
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
        return null;
    }
    private static Candidate boundedTree(AccessibilityNodeInfo root, String activity) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(AccessibilityNodeInfo.obtain(root));
        int visited = 0;
        try {
            while (!queue.isEmpty() && visited++ < 240) {
                AccessibilityNodeInfo node = queue.removeFirst();
                try {
                    if (node.isPassword() || node.isEditable() || !node.isVisibleToUser()) continue;
                    String text = label(node);
                    if ("取消".equals(text) || "关闭暂停页".equals(text)) {
                        Candidate found = inspect(node, activity, "关闭暂停页".equals(text));
                        if (found != null) return found;
                    }
                    for (int i = 0; i < node.getChildCount() && queue.size() < 240; i++) {
                        AccessibilityNodeInfo child = node.getChild(i);
                        if (child != null) queue.addLast(child);
                    }
                } finally { node.recycle(); }
            }
            return null;
        } finally { while (!queue.isEmpty()) queue.removeFirst().recycle(); }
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
            ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
            queue.add(AccessibilityNodeInfo.obtain(scope));
            int visited = 0;
            try {
                while (!queue.isEmpty() && visited++ < 40) {
                    AccessibilityNodeInfo control = queue.removeFirst();
                    try {
                        if (control.isPassword() || control.isEditable() || !control.isVisibleToUser()) continue;
                        if (eligible(control) && "不感兴趣".equals(label(control))) return true;
                        for (int i = 0; i < control.getChildCount() && queue.size() < 40; i++) {
                            AccessibilityNodeInfo child = control.getChild(i);
                            if (child != null) queue.addLast(child);
                        }
                    } finally { control.recycle(); }
                }
                return false;
            } finally { while (!queue.isEmpty()) queue.removeFirst().recycle(); }
        } finally { parent.recycle(); if (grandparent != null) grandparent.recycle(); }
    }
    static boolean safe(AccessibilityNodeInfo node, Rect window) {
        Rect r = new Rect(); node.getBoundsInScreen(r);
        return eligible(node) && node.isClickable() && node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
                && PausePolicy.safeBounds(r.left, r.top, r.right, r.bottom, window.left, window.top, window.right, window.bottom);
    }
}
