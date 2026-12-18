package io.github.adkiller.core;

import java.util.Collection;

/** Independently written contextual policy using observed UI facts, not copied subscription selectors. */
public final class PausePolicy {
    public static final String PACKAGE = "tv.danmaku.bili";
    public static final String ACTIVITY = "com.bilibili.ship.theseus.detail.UnitedBizDetailsActivity";
    public static final String VIDEO = PACKAGE + ":id/video_container";
    public static final String COUNTDOWN = "bili.pause.countdown";
    public static final String CLOSE = "bili.pause.close";
    private PausePolicy() {}
    public static boolean activity(String pkg, String activity) { return PACKAGE.equals(pkg) && ACTIVITY.equals(activity); }
    /**
     * Bilibili 9.6.0's real accessibility tree does not expose a video_container ancestor for the
     * countdown node (observed siblings: ["2秒", "后将展示广告", "取消"], cancel clickable). The
     * exact Activity + strict same-parent countdown notice + small safe clickable target remain
     * the guard; the undocumented ancestor id is no longer mandatory.
     */
    public static boolean countdown(String pkg, String activity, String label, Collection<String> siblings, Collection<String> ancestors) {
        boolean adNotice = false;
        for (String sibling : siblings) if (adNoticeText(sibling)) { adNotice = true; break; }
        return activity(pkg, activity) && "取消".equals(label) && siblings.contains("取消") && adNotice;
    }
    /** Bilibili 9.6.0 renders the live countdown inside the notice ("1秒后将展示广告"), older builds split it. */
    private static boolean adNoticeText(String text) {
        if ("后将展示广告".equals(text)) return true;
        return text != null && text.matches("[0-9]+秒后将展示广告");
    }
    public static boolean close(String pkg, String activity, String description, boolean nearbyAdControl) {
        return activity(pkg, activity) && "关闭暂停页".equals(description) && nearbyAdControl;
    }
    public static boolean safeBounds(int l, int t, int r, int b, int wl, int wt, int wr, int wb) {
        long w = (long) wr - wl, h = (long) wb - wt;
        return w > 0 && h > 0 && w <= 32768 && h <= 32768 && r > l && b > t
                && l >= wl && t >= wt && r <= wr && b <= wb && r - l <= w * .30 && b - t <= h * .12
                && ((long) r - l) * ((long) b - t) <= w * h * .03;
    }
}
