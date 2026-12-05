package io.github.adkiller.core;

import java.util.Objects;
import java.util.regex.Pattern;

/** Literal, package-scoped rules only: no scripts, coordinates or remote subscriptions. */
public final class Rule {
    /** Stable validation categories for UI localization; matching text is never translated. */
    public enum InvalidField { ID, PACKAGE, TEXT, VIEW_ID }
    public static final class ValidationException extends IllegalArgumentException {
        public final InvalidField field;
        private ValidationException(InvalidField field,String diagnostic){super(diagnostic);this.field=field;}
    }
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
        if (id == null || id.trim().isEmpty() || id.length() > 80) throw new ValidationException(InvalidField.ID,"规则 ID 无效");
        if (!validPackage(packageName)) throw new ValidationException(InvalidField.PACKAGE,"请输入完整应用包名");
        if (label == null || label.trim().isEmpty() || label.length() > 32 || !Policy.isSafeLabel(label)) {
            throw new ValidationException(InvalidField.TEXT,"文字须为 1–32 字，不能包含支付、授权、下载等敏感操作");
        }
        if (viewId == null || viewId.length() > 200 || (!viewId.isEmpty()
                && !viewId.matches(Pattern.quote(packageName) + ":id/[A-Za-z0-9_]+"))) {
            throw new ValidationException(InvalidField.VIEW_ID,"控件 ID 须为 应用包名:id/控件名，或留空");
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
