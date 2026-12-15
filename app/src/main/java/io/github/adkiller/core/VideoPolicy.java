package io.github.adkiller.core;
/** Only explicit ad-skip labels. Never taps play, purchase, rewards, or generic X/close buttons. */
public final class VideoPolicy {
    public static final String YOUTUBE="com.google.android.youtube";
    public static boolean explicitPlayerSkip(String pkg,String id,String text) {
        return YOUTUBE.equals(pkg) && (YOUTUBE+":id/skip_ad_button").equals(id) && label(text);
    }
    private VideoPolicy() {}
    public static boolean label(String text) {
        return "跳过广告".equals(text) || "Skip ad".equals(text) || "Skip Ad".equals(text);
    }
}
