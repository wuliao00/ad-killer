# 外部调用（无网络）

提供导出的 **Activity** `io.github.adkiller/.ui.ControlActivity`。无导出广播控制服务、无 Web 服务或 URI 协议。不返回应用列表、权限、配置、计数、截图或日志。

| 显式 Intent Action | 结果 |
|---|---|
| `io.github.adkiller.action.PAUSE` | 关闭总开关；不撤销系统权限、不清配置 |
| `io.github.adkiller.action.OPEN` | 打开正常管理页；仍须用户手动启用与授权 |

自动化工具应使用显式包名/组件，避免同名 Action 被其他应用截获。此 Activity 不读取 Extras，不转发调用方参数；带 URI 或未知 Action 直接拒绝。没有静默恢复、坐标点击、退出奖励广告、规则导入或扩大应用授权的接口。公开暂停意味着其他应用也可能使净启暂停，属于故意允许的安全降权，不可据此保证绝不被其他应用干扰。

调试示例（这只是开发者终端调试，不是本应用/Shizuku 执行 shell）：

```sh
adb shell am start -n io.github.adkiller/.ui.ControlActivity -a io.github.adkiller.action.PAUSE
adb shell am start -n io.github.adkiller/.ui.ControlActivity -a io.github.adkiller.action.OPEN
```

Android 的后台 Activity 启动限制仍然适用；本应用不会用悬浮窗或后台服务绕过限制。调用者没有获得代替用户同意的权限。
