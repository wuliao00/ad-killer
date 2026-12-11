package io.github.adkiller.core;

/** Read-only interpretation for display. Never use localized text or this decoder as authorization. */
public enum EngineStatus {
    NOT_STARTED("尚未启动"),
    SELECTED("已选择特权引擎 · 尚未开启"),
    MANUAL_START("已暂停 · 请手动开启特权后台服务"),
    CONNECTING("正在连接 Shizuku…"),
    RUNNING("运行中 · Shizuku 特权引擎"),
    INCOMPATIBLE("连接失败 · 系统不兼容或其他 UI 自动化工具占用，请手动切换无障碍引擎"),
    BACK_FAILED("退出请求失败 · 已暂停"),
    TIMEOUT("连接超时 · 已暂停，请检查 Shizuku 或切换无障碍引擎"),
    BINDER_DEAD("Shizuku 已断开 · 已暂停"),
    PERMISSION_LOST("Shizuku 授权已失效 · 已暂停"),
    PROCESS_EXITED("特权进程已退出 · 已暂停"),
    CONNECTION_FAILED("特权进程连接失败 · 已暂停"),
    DISCONNECTED("特权连接已断开 · 已暂停"),
    PRIMARY_USER_ONLY("特权模式暂仅支持主用户，不支持工作资料 · 已暂停"),
    UNAVAILABLE("Shizuku 未授权或未运行 · 已暂停"),
    CONFIGURATION_FAILED("特权引擎配置失败 · 已暂停"),
    BIND_FAILED("无法绑定 Shizuku 特权进程 · 已暂停"),
    RELEASED("已暂停 · 特权连接已释放"),
    UNKNOWN(null);

    /** Existing stored/IPC value. Kept unchanged for diagnostics and compatibility. */
    public final String diagnostic;
    EngineStatus(String diagnostic){this.diagnostic=diagnostic;}
    /** Exact allowlist: prefixes, translated strings and appended data are not known states. */
    public static EngineStatus forDisplay(String diagnostic){
        if(diagnostic!=null)for(EngineStatus state:values())
            if(diagnostic.equals(state.diagnostic))return state;
        return UNKNOWN;
    }
}
