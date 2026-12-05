# 开源调研与特权引擎设计（2026-12-03）

## 已审阅的上游

### GKD — GPL-3.0

- 仓库：https://github.com/gkd-kit/gkd
- 调研快照：`301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d`
- 阅读：`gkd-app/src/androidMain/kotlin/li/gkd/app/priv/UserService.kt`、`CompatTaskStackListener.kt`、`priv/shizuku/PrivilegeShizukuStartService.kt`。
- 观察：将需要额外权限的系统交互放入独立 UserService，通过 Binder 管理生命周期；采用系统回调而不是不断启动 shell 轮询。
- **当前已按用户接受的 GPL-3.0 集成固定版本 GKD 选择器编译器及测试**，48个固定来源文件及本地适配哈希见 `selector/upstream.json`，改动与许可证见 `selector/NOTICE.md`、`LICENSE`、`licenses/GKD-GPL-3.0.txt`。早期“未复制代码”的调研说明已不适用于当前实现。没有内置无再分发授权的667原始规则；本地有界调度不能冒称完整GKD。

### Shizuku API / Demo — MIT

- 仓库：https://github.com/RikkaApps/Shizuku-API
- 调研快照：`5ab1d6f844ca6d24fff691bdaa3bc44c308ce1ca`
- 阅读：`api/src/main/java/rikka/shizuku/Shizuku.java`、`demo/src/main/java/rikka/shizuku/demo/service/UserService.java`、`demo/src/main/aidl/rikka/shizuku/demo/IUserService.aidl`。
- 采用/适配官方协议：`UserService(Context)` 构造、`bindUserService` / `unbindUserService(remove=true)`、`.daemon(false)`、保留 `destroy = 16777114` 事务号。MIT 许可全文保存在 `licenses/Shizuku-API-MIT.txt`。
- `.daemon(false)` 避免用户关闭应用进程后遗留无限存活的高权限自动操作进程。后台存活交给可见的 Android 前台服务，不绕过用户强行停止。

### AOSP UI Automation — API 行为核对

- https://github.com/aosp-mirror/platform_frameworks_base/blob/master/core/java/android/app/UiAutomation.java
- https://github.com/aosp-mirror/platform_frameworks_base/blob/android-8.0.0_r1/core/java/android/app/UiAutomation.java
- https://github.com/aosp-mirror/platform_frameworks_base/blob/master/core/java/android/app/UiAutomationConnection.java
- 未复制实现。核对隐藏构造器与 `connect(int)` 的行为，尤其是旧版本初始化回调依赖传入 Looper，不能在同一个 Looper 上阻塞连接。
- 因此连接/引擎与 UI Automation 回调使用独立 HandlerThread；使用 `DONT_SUPPRESS_ACCESSIBILITY_SERVICES = 1`，不调用会压制其他无障碍服务的 `connect(0)`。

## 本项目实现

1. **两种互斥引擎**：普通无障碍 UID，或 Shizuku 授权的 shell/root UserService。两者复用 `NodeEngine`，特权模式不会再启动第二套普通扫描。
2. **真实特权操作**：授权进程建立 UI Automation 连接，读取当前可访问控件，并调用节点 `ACTION_CLICK`；不是只有授权按钮，也不依赖用户开启普通无障碍。不给应用常驻 root shell，不执行命令字符串、`input tap`、禁组件。自动点击路径不改系统设置；后续新增独立且另行明确同意的 [Private DNS 工具](PRIVATE_DNS.md)，仅操作两个 DNS 键，不是复用目标 App 组件禁用功能。
3. **安全生命周期**：默认关闭；切换/导入规则后暂停；Binder UID 校验；每次配置有 revision；暂停/客户端死亡立即作废旧 revision；每次点击前同步向主应用复核不可由规则文件导入的配置版本、白名单、总开关和 Shizuku 服务端实时授权（不使用 API 的正向权限缓存）；连接超时或死亡暂停，不自动反复重连；Host 退出销毁用户服务。
4. **有限查询**：只监听窗口状态/窗口变化，不订阅内容变化；150ms 通知去抖，每个窗口/Activity 最多三次检查（约 150/600/1500ms），命中即停；开屏仍受 10 秒、350ms 最短间隔和 20 次会话总预算约束。主节点缓冲 300 个，场景辅助匹配与动作核验另有预算，详见 CASCADE.md；晚出现且没有新窗口事件的广告可能漏过。
5. **后台常驻**：用户在前台手动开启带通知的 `specialUse` 前台服务。无 boot receiver、唤醒锁、闹钟、定时保活或隐藏复活；进程/系统被强停后需手动重开。Android 14+ 已声明对应权限与子类型说明。商店分发仍需平台审批。
6. **最小数据**：IPC 传递本地配置与包名/点击请求结果，不传完整节点树、界面文字、截图。默认不记历史，不联网。

## 不夸大的边界

- 特权模式为 **beta 实验功能**，依赖隐藏 API，厂商 ROM 或未来 Android 版本可能不兼容。
- 同一系统可能只允许一个 UI Automation 客户端。与 adb/uiautomator/Appium 等并用可能连接失败；会给出暂停状态，用户可手动切回无障碍，不静默降级。
- 当前仅支持主用户；Host 拒绝非主用户启动，特权端检查当前系统用户，切换到非主用户后不扫描/点击；工作资料、多用户场景不作为已支持功能。
- shell/root 权限更大不意味着能删除没有可访问跳过控件的广告，更不意味着一定比普通无障碍更省电。需要按 `TESTING.md` 的方案测量后才能给出功耗结论。
- 高权限进程可读屏且可操作界面，请只使用可信构建。防误触限制降低风险但不是零误触保证。

### Source-order sharing review (v8 increment)

Reviewed at the same pinned GPL-3.0 commit, without adding upstream files to the selector inventory:
- [RuleSummaryBuilder.kt](https://github.com/gkd-kit/gkd/blob/301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d/gkd-app/src/commonMain/kotlin/li/gkd/app/rule/RuleSummaryBuilder.kt): enabled same-group rules are created in declaration order, then bound in that order.
- [ResolvedRule.kt](https://github.com/gkd-kit/gkd/blob/301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d/gkd-app/src/commonMain/kotlin/li/gkd/app/rule/ResolvedRule.kt): own group then distinct scope groups, first matching key, separate count/CD sharing. preKeys depends on the last triggering execution; it is NOT implemented by this increment.
- [RuleExecutionState.kt](https://github.com/gkd-kit/gkd/blob/301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d/gkd-app/src/commonMain/kotlin/li/gkd/app/rule/RuleExecutionState.kt): sharing copies the target's current cell reference; later rebinding does not retroactively update aliases.
- [RuleExecutionParameters.kt](https://github.com/gkd-kit/gkd/blob/301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d/gkd-app/src/commonMain/kotlin/li/gkd/app/rule/RuleExecutionParameters.kt): direct raw donor values, not recursively inherited donor parameters.

Local v8 is intentionally narrower: same-group only, ≤32 members, common reset and all members explicitly enabled. Old stored v5 semantics remain unchanged. Full scheduler/cross-group/prerequisite/action behavior is not inferred from this review. See CASCADE.md for executable boundaries and TESTING.md for current-SHA evidence requirements.

### v9 exact version names: pinned source cross-check

Pinned GPL GKD301e7e0 was read (not imported as a dependency) at:
- [RawSubscription.kt StringMatcher](https://github.com/gkd-kit/gkd/blob/301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d/gkd-app/src/commonMain/kotlin/li/gkd/app/subscription/RawSubscription.kt): null is false, exclusion first, present empty inclusion denies all; optional Kotlin Regex is full-string but is NOT added locally.
- [RawSubscriptionParser.kt](https://github.com/gkd-kit/gkd/blob/301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d/gkd-app/src/commonMain/kotlin/li/gkd/app/subscription/RawSubscriptionParser.kt): modern versionName object vs legacy versionNames/excludeVersionNames compatibility.
- [RuleScopePolicy.kt](https://github.com/gkd-kit/gkd/blob/301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d/gkd-app/src/commonMain/kotlin/li/gkd/app/rule/RuleScopePolicy.kt): rule matcher replaces group as a whole, not per-field merge.
- [VersionPatternValidationTest.kt](https://github.com/gkd-kit/gkd/blob/301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d/gkd-app/src/jvmTest/kotlin/li/gkd/app/subscription/VersionPatternValidationTest.kt): {} explicit override and shadowed invalid group patterns remain invalid.

Local v9 uses exact bounded include/exclude ONLY. It deliberately rejects all patterns, mixed old/new fields,
null fields and app-layer name conditions rather than coercing or erasing them; it refuses unknown installed
metadata more strictly than upstream's missing-AppInfo early return. Historical code/activity contexts are
not reinterpreted as upstream. No extra regex library, model or third-party rule distribution was introduced.
See CASCADE.md for same-graph version uniformity and final metadata revalidation limits.

### v10 modern integer version-code matcher

Re-read pinned301e7e0 `subscription/RawSubscription.kt:151–164`, `RawSubscriptionParser.kt:169–182,
200–213,249–264` and `rule/RuleScopePolicy.kt:appVersionMatches`. IntegerMatcher uses Int bounds/list
values, excludes first, then includes and inclusive minimum/maximum; code and name are independent
conjunctions. A rule replaces the whole group matcher. Scalar lists are accepted by getIntIArray.
The parser prefers modern versionCode and otherwise maps the old arrays; local historical rules instead
use intersections, so the new v10 adapter deliberately rejects mixed modern/legacy code fields rather than
silently adopting upstream precedence or changing persisted rules. It only accepts parsed nonnegative
Int-range integer values and refuses unknown/too-large installed codes; upstream missing AppInfo allows
matching, which is deliberately not adopted. This is a bounded safety subset, not complete compatibility.
No new source vendoring, dependency or permission; GPL and fixed source provenance unchanged.
