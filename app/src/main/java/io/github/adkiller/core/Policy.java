package io.github.adkiller.core;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Pure Java decision layer; Android nodes never leave the service. Fail closed. */
public final class Policy {
    // Bounded explicit grammar, not contains("跳过"). Accept SDK countdown order/spacing variants.
    private static final String COUNT = "[0-9]{1,2}\\s*(?:秒|s)?";
    private static final String TIMER = "(?:" + COUNT + "|（\\s*" + COUNT + "\\s*）|\\(\\s*" + COUNT + "\\s*\\))";
    private static final String LABEL = "(?:跳过(?:广告)?|Skip(?: ad)?)";
    private static final Pattern SKIP = Pattern.compile(
            "^(?:" + LABEL + "(?:\\s*" + TIMER + ")?|" + TIMER + "\\s*" + LABEL + ")$",
            Pattern.CASE_INSENSITIVE);
    private static final String[] SENSITIVE = {"支付", "购买", "付款", "安装", "下载", "授权", "允许", "同意", "确认", "确定", "删除", "领取", "开通", "登录", "注册", "转账", "订阅", "buy", "pay", "install", "allow", "accept", "confirm", "delete", "subscribe", "download", "sign in"};
    private Policy() {}

    public static boolean isSafeLabel(String label) {
        if (label == null || label.trim().isEmpty()) return false;
        String lower = label.toLowerCase(Locale.ROOT);
        for (String word : SENSITIVE) if (lower.contains(word)) return false;
        return true;
    }

    public static boolean builtInMatches(String text) {
        if (text == null || text.length() > 64) return false;
        StringBuilder normalized = new StringBuilder(text.length());
        for (int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            if(c>='０' && c<='９')c=(char)('0'+c-'０');
            if(Character.isSpaceChar(c) || c=='\t' || c=='\n' || c=='\r')c=' ';
            normalized.append(c);
        }
        return SKIP.matcher(normalized.toString().trim()).matches();
    }

    public static boolean allowedPackage(String pkg, String ownPackage, Set<String> enabled, Set<String> whitelist) {
        if (pkg == null || !Rule.validPackage(pkg) || pkg.equals(ownPackage)
                || pkg.equals("com.android.systemui") || pkg.equals("com.android.settings")
                || pkg.equals("com.android.permissioncontroller") || pkg.equals("com.google.android.permissioncontroller")
                || pkg.equals("com.android.packageinstaller") || pkg.equals("com.google.android.packageinstaller")) return false;
        return enabled.contains(pkg) && !whitelist.contains(pkg);
    }

    public static String matchingRule(String pkg, String text, String resourceId, boolean builtin, Collection<Rule> rules) {
        if (!isSafeLabel(text)) return null;
        for (Rule rule : rules) if (rule.matches(pkg, text, resourceId)) return rule.id;
        return builtin && builtInMatches(text) ? "builtin.skip" : null;
    }

    public static String matchingNodeRule(String pkg, String text, String desc, String id, boolean builtin, Collection<Rule> rules) {
        String fallback = text == null || text.trim().isEmpty() ? desc : text;
        for (Rule r : rules) {
            String label = r.textOnly ? text : fallback;
            if (safeChannels(text, desc) && isSafeLabel(label) && r.matches(pkg, label, id)) return r.id;
        }
        if (!builtin || !safeChannels(text, desc)) return null;
        if (builtInMatches(fallback)) return "builtin.skip";
        return AdClosePolicy.label(text, desc) ? "builtin.ad_close" : null;
    }

    /** A misleading description must not smuggle a sensitive action behind visible skip text or a custom rule. */
    private static boolean safeChannels(String text,String desc) {
        return (text==null || text.trim().isEmpty() || isSafeLabel(text))
                && (desc==null || desc.trim().isEmpty() || isSafeLabel(desc));
    }

    /** Both text and click target must be in the upper-right, small and inside the active window. */
    public static boolean safeBounds(int left, int top, int right, int bottom,
                                     int wLeft, int wTop, int wRight, int wBottom) {
        long width = (long) wRight - wLeft;
        long height = (long) wBottom - wTop;
        long area = ((long) right - left) * ((long) bottom - top);
        return width > 0 && height > 0 && width <= 32768 && height <= 32768
                && right > left && bottom > top
                && left >= wLeft && top >= wTop && right <= wRight && bottom <= wBottom
                && left >= wLeft + width * 0.55 && bottom <= wTop + height * 0.40
                && area <= width * height * 0.06
                && right - left <= width * 0.42 && bottom - top <= height * 0.15;
    }

    /**
     * Bilibili 9.6.0 puts its countdown skip control ("跳过 4") in the lower-right corner.
     * A countdown-number skip label is stronger evidence than a bare "跳过", so that narrow
     * class may use a small bottom-right band. Bare skip labels and every custom/GKD/reference
     * rule keep the strict upper-right geometry above.
     */
    public static boolean countdownSkipBounds(int left, int top, int right, int bottom,
                                             int wLeft, int wTop, int wRight, int wBottom) {
        long width = (long) wRight - wLeft;
        long height = (long) wBottom - wTop;
        long area = ((long) right - left) * ((long) bottom - top);
        return width > 0 && height > 0 && width <= 32768 && height <= 32768
                && right > left && bottom > top
                && left >= wLeft && top >= wTop && right <= wRight && bottom <= wBottom
                && left >= wLeft + width * 0.55 && top >= wTop + height * 0.65
                && area <= width * height * 0.03
                && right - left <= width * 0.30 && bottom - top <= height * 0.12;
    }

    /** True only for an explicit skip label that also carries a numeric countdown. */
    public static boolean countdownSkip(String text) {
        if (text == null || !builtInMatches(text)) return false;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) >= '0' && text.charAt(i) <= '9') return true;
        return false;
    }
}
