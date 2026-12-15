package io.github.adkiller.core;

/** Exact read-only display decoder. Raw service diagnostics remain unchanged for control/tests.
 * Never consult this enum as a capture/authorization/lifetime decision. */
public enum LearningStatus {
    NOT_CAPTURED("尚未采集截图"),
    ARM_TIMEOUT("采集已超时；仍保持暂停"),
    READY("定格已就绪 · 60 秒内打开预览"),
    UNSUPPORTED_ARM("窗口级截图学习需要 Android 14+；不会降级为整屏采集"),
    DISCLOSURE_REQUIRED("仅支持已同意披露的普通无障碍引擎"),
    APP_OR_UNLOCK_REQUIRED("请先选择非白名单应用，并保持屏幕解锁"),
    PREPARING("准备采集"),
    ARMED("已暂停 · 请在 15 秒内切换至已选应用"),
    CONFIG_CHANGED("配置已变化，截图学习已清除"),
    WORKER_STOPPED("采集线程已停止，未采集"),
    WINDOW_UNREADABLE("窗口不可读取，未采集"),
    GUARD_CHANGED("授权、屏幕或配置变化，未采集"),
    CURRENT_WINDOW_UNREADABLE("当前窗口不可读取，未采集"),
    UNSAFE_TREE("窗口含输入/密码、结构不完整或过大，未采集"),
    SYSTEM_DENIED("系统拒绝窗口截图（可能是安全窗口），未采集"),
    SYSTEM_UNSUPPORTED("系统不支持或拒绝截图，未采集"),
    CONTEXT_CHANGED("窗口或授权变化，截图未保留"),
    WINDOW_NO_LONGER_READABLE("当前窗口已不可读取，截图未保留"),
    WINDOW_REPLACED("活动窗口已替换，截图未保留"),
    BOUNDS_CHANGED("截图前后窗口边界变化，截图未保留"),
    CANDIDATE_COUNT_CHANGED("截图前后安全候选数量变化，截图未保留"),
    CANDIDATE_BOUNDS_CHANGED("截图前后候选边界变化，截图未保留"),
    CANDIDATE_IDENTITY_CHANGED("截图前后候选身份变化，截图未保留"),
    CAPTURED("最近一次定格已完成（预览限 60 秒）；未点击任何控件"),
    VALIDATION_FAILED("截图校验未通过，未保留"),
    MEMORY("截图超出可用内存，未保留"),
    SERVICE_STOPPED("服务已停止，截图学习已清除"),
    SCREEN_OFF("屏幕已关闭，截图学习已清除"),
    CLEARED("截图学习已清除"),
    SERVICE_INTERRUPTED("服务已中断，截图学习已清除"),
    SERVICE_UNAVAILABLE("普通无障碍服务未运行"),
    UNSUPPORTED_STATUS("当前系统不支持窗口级截图学习（需 Android 14+）"),
    NOT_INITIALIZED("截图学习尚未初始化"),
    DIMENSION_MISMATCH(null),
    UNKNOWN(null);

    public final String diagnostic;
    LearningStatus(String diagnostic){this.diagnostic=diagnostic;}
    private static final java.util.regex.Pattern DIMENSIONS=java.util.regex.Pattern.compile(
            "截图 [1-9][0-9]{0,4}×[1-9][0-9]{0,4} 与节点窗口 [1-9][0-9]{0,4}×[1-9][0-9]{0,4} 尺寸不一致或超出像素预算，未保留");
    public static LearningStatus forDisplay(String diagnostic){
        if(diagnostic==null || diagnostic.length()>200)return UNKNOWN;
        for(LearningStatus state:values())if(state.diagnostic!=null && state.diagnostic.equals(diagnostic))return state;
        // A bounded full-string owned diagnostic. Never echo arbitrary dimensions or appended text.
        return DIMENSIONS.matcher(diagnostic).matches()?DIMENSION_MISMATCH:UNKNOWN;
    }
}
