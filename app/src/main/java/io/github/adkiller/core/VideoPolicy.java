package io.github.adkiller.core;
/** Only explicit ad-skip labels. Never taps play, purchase, rewards, or generic X/close buttons. */
public final class VideoPolicy {
    private VideoPolicy() {}
    public static boolean label(String text) {
        return "跳过广告".equals(text) || "Skip ad".equals(text) || "Skip Ad".equals(text);
    }
}
