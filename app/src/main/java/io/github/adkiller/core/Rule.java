package io.github.adkiller.core;

import java.util.Objects;
import java.util.regex.Pattern;

/** Literal, package-scoped rules only: no scripts, coordinates or remote subscriptions. */
public final class Rule {
    private static final Pattern PACKAGE = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");
    public final String id;
    public final String packageName;
    public final String label;
    public final String viewId;
    public final boolean enabled;
    public final boolean textOnly;
    public final GkdSpec gkd;

    public Rule(String id, String packageName, String label, String viewId, boolean enabled) {
        this(id, packageName, label, viewId, enabled, false);
    }
    public Rule(String id, String packageName, String label, String viewId, boolean enabled, boolean textOnly) {
        this(id, packageName, label, viewId, enabled, textOnly, null);
    }
    public Rule(String id, String packageName, String label, String viewId, boolean enabled, boolean textOnly, GkdSpec gkd) {
        this.gkd = gkd;
        this.textOnly = textOnly;
        if (id == null || id.trim().isEmpty() || id.length() > 80) throw new IllegalArgumentException("规则 ID 无效");
        if (!validPackage(packageName)) throw new IllegalArgumentException("请输入完整应用包名");
        if (label == null || label.trim().isEmpty() || label.length() > 32 || !Policy.isSafeLabel(label)) {
            throw new IllegalArgumentException("文字须为 1–32 字，不能包含支付、授权、下载等敏感操作");
        }
        if (viewId == null || viewId.length() > 200 || (!viewId.isEmpty()
                && !viewId.matches(Pattern.quote(packageName) + ":id/[A-Za-z0-9_]+"))) {
            throw new IllegalArgumentException("控件 ID 须为 应用包名:id/控件名，或留空");
        }
        this.id = id;
        this.packageName = packageName;
        this.label = label.trim();
        this.viewId = viewId;
        this.enabled = enabled;
    }

    public static boolean validPackage(String value) {
        return value != null && value.length() <= 200 && PACKAGE.matcher(value).matches();
    }

    public boolean matches(String pkg, String text, String resourceId) {
        return gkd == null && enabled && text != null && packageName.equals(pkg) && label.equals(text.trim())
                && (viewId.isEmpty() || Objects.equals(viewId, resourceId));
    }
}
