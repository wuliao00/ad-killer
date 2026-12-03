# 净启 · Ad Killer

原生 Android、本地优先、无需 VPN 的保守型开屏广告跳过工具。Android 8.0+，Java 17 / SDK 35。

**v0.2.0-beta.1：新增真实的 Shizuku 特权执行引擎。** 这是实验性测试版，不代表已通过所有 ROM 的真机验收，也没有“全应用去广告”“零误触”“一定更省电”的保证。

## 两种互斥引擎

| 模式 | 授权 | 如何执行 | 后台方式 |
|---|---|---|---|
| 无障碍（默认） | 手动开启系统无障碍服务 | 应用 UID 读取可访问控件并调用 `ACTION_CLICK` | 系统管理无障碍服务 |
| Shizuku 特权（实验） | 手动启动并授权 Shizuku，选择特权引擎 | shell/root UserService 连接系统 UI Automation，查找并点击真实跳过控件；**不需要开启普通无障碍服务** | 带可见暂停通知的 `specialUse` 前台服务 |

特权模式不再只有状态检测：控件查询和点击实际发生在授权进程中。两种引擎共用同一套 `NodeEngine` 和防误触策略，不会双重扫描；连接失败时暂停，不静默切换权限更广的引擎。

## 功能

- **一键总开关**：默认关闭，应用必须逐个启用；白名单优先于所有规则。
- **本地规则**：包名 + 精确文字 + 可选控件 ID，支持新增、编辑、停用、删除。ID 非空时必须与文字同时匹配。
- **有限内置识别**：“跳过 / 跳过广告 / Skip ad”及有限倒计时变体。
- **JSON 导入导出**：系统文件选择器，最多 256 KiB / 500 条规则 / 每个列表 1000 个应用。完整校验、预览确认后替换；导入后暂停、关闭日志、切回普通无障碍模式，不导入特权授权。
- **紧急暂停**：应用总开关、通知按钮、系统快捷设置“净启”磁贴。磁贴只能暂停，不会自动开启。
- **隐私**：不声明 INTERNET、VPN、悬浮窗或广泛存储权限，无广告或分析 SDK。界面文字、控件 ID 和截图不写历史；可选本地记录默认关闭，最多 100 条包名、时间及点击请求结果。
- **原生 UI**：概览、应用选择、规则、设置与权限披露，无 WebView 或账户。

## 效率、功耗与后台常驻

- 事件驱动，不反复启动 shell，不定时拉取屏幕，不做轮询保活。
- 只监听窗口切换；仅在已选应用的 10 秒窗口内临时监听内容变化，点击、切走、超时或预算耗尽后撤回内容订阅。
- 两次查询间隔至少 350ms，每次前台会话最多 20 次扫描，每次最多访问 300 个节点。
- 配置缓存，避免每个无障碍事件重新解析 JSON。高权限进程不访问应用私有历史，仅通过 Binder 返回最少操作结果。
- Shizuku UserService 使用 `.daemon(false)`，客户端 Binder 死亡即停止操作，暂停时作废旧配置 revision 并销毁连接。
- 特权后台使用用户主动开启、带通知的前台服务；**不持有 WakeLock，不注册开机自启，不用定时闹钟或隐藏复活**。系统/用户强停后需要手动重开，不承诺厂商永不杀进程。

这些是减少无效工作的设计，**不是已测得的省电结论**。特权模式也会增加进程与 Binder 开销，具体是否更省电应按 [测试方案](docs/TESTING.md) 测量。

## 防误触与能力边界

```
明确同意 → 总开关 → 未锁屏/未熄屏 → 明确启用的应用 → 系统敏感包排除
→ 白名单否决 → 进入前台后 10 秒 → 精确文字（+ 可选 ID）
→ 可见/可用/非输入/非密码的小控件 → 右上安全区域
→ 刷新节点 + 当前窗口 + 最新配置复核 → 最多尝试点击一次
```

- 每个前台会话最多尝试一次，失败也不重试；跨应用点击至少间隔 1.5 秒。“前台会话”不保证是冷启动，重新回到应用也可能形成新会话。
- 控件完整位于窗口右侧 45%、顶部 40%，面积不超过 6%，宽不超过 42%，高不超过 15%。
- 只点击文字所在控件本身，不点父容器、不猜坐标、不滑动、不强停应用、不禁用组件、不改 DNS/系统设置、不执行 shell 命令。
- 明显的支付、购买、安装、下载、确认、授权等文字被拒绝，但不能将词表视为万能语义识别。
- **不是网络广告过滤器**：不能消除没有可访问跳过按钮的信息流、视频内嵌、Canvas 等广告，不能破解会员或绕过付费。
- 特权模式依赖隐藏 API，可能不兼容厂商 ROM/未来系统，且可能与 adb uiautomator / Appium 等 UI Automation 客户端冲突。失败会显示暂停状态。
- 当前特权模式仅支持主用户，工作资料/多用户不作为已支持功能。银行、支付及其他敏感应用不建议启用任何自动点击。
- 暂停可以取消待执行任务，但 Android 窗口切换与已发出的点击请求并非原子操作，无法承诺零误触。

## 第一次使用

### 无障碍模式

1. 安装可信构建，进入“应用”选择一个非敏感测试应用 → 启用跳过。
2. 阅读并同意权限披露，在系统中开启“净启 · 安全跳过”。
3. 返回概览，手动打开总开关，离开再进入目标应用测试。

### Shizuku 特权模式

1. 在可信的 Shizuku 应用中手动启动服务。
2. 净启 → 设置 → Shizuku 特权引擎 → 阅读说明 → 授权并选择特权。
3. 确保已有生效应用，在概览阅读/同意界面自动操作披露，手动开启总开关。
4. 可允许通知权限以显示快捷暂停按钮，检查状态变为“运行中 · Shizuku 特权引擎”。普通无障碍无需开启；若已开启，选用特权引擎时其事件订阅会关闭。
5. 连接失败、超时、Shizuku 断开后总开关暂停；可手动重开，或切回无障碍再手动开启。

Android 13+ 可能限制侧载应用的普通无障碍授权；只在确认构建可信时按系统提示操作。净启不会自动绕过受限设置。快捷磁贴需在系统快捷设置编辑页手动添加。

## 构建、PR 与测试版分发

```bash
# JDK 17、Android SDK Platform 35；设置 ANDROID_HOME 或 local.properties
./gradlew testDebugUnitTest lintDebug assembleDebug
python3 scripts/check_manifest.py
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Android Studio 打开仓库即可，Windows 使用 `gradlew.bat`。依赖来自 Google Maven / Maven Central，Gradle Wrapper 8.9。

- [PR #1](https://github.com/wuliao00/ad-killer/pull/1)
- [Actions 构建记录](https://github.com/wuliao00/ad-killer/actions)
- [Release 页面](https://github.com/wuliao00/ad-killer/releases)

Actions 在 push/PR 时执行单元测试、Lint、APK 构建和源/合并清单隐私检查。`workflow_dispatch` 的 `publish_beta=true` 仅在全部检查通过且 Release tag 精确指向当前 SHA 时上传测试 APK 与 SHA-256。

**Beta 分发采用 Debug 签名并明确命名为 `test.apk`，不是正式生产签名。** CI 的调试密钥可能随 runner 改变，后续构建可能不能直接覆盖安装；请先导出本地规则，必要时卸载重装。仓库和 Release 不包含签名私钥。正式稳定发行前应建立长期保管的 Release 签名与真机验证流程。

## 规则文件

[示例](docs/rules.example.json) 使用虚构包名、停用规则，不能直接当作真实广告规则库：

```json
{
  "version": 1,
  "master": false,
  "privileged": false,
  "builtin": true,
  "logging": false,
  "enabledApps": [],
  "whitelist": [],
  "rules": [{
    "id": "example.reader.skip",
    "package": "com.example.reader",
    "label": "跳过广告",
    "viewId": "com.example.reader:id/skip_ad",
    "enabled": false
  }]
}
```

旧格式未含 `privileged` 时按普通模式处理。添加规则不会自动启用应用；关闭自定义规则不会关闭独立内置规则，白名单可全部否决。没有脚本、任意正则、坐标或远程订阅，不兼容 GKD 订阅格式。

导出包含你的应用选择与规则，不含历史。文件提供器可能提供云盘位置，不希望上传时请选择本地可信位置。

## 开源与验证说明

调研 GKD（GPL-3.0），**未复制其代码与规则**；适配使用 Shizuku MIT 官方 UserService 协议模式，并保留许可。详见 [开源调研](docs/OPEN_SOURCE_RESEARCH.md)、[第三方声明](THIRD_PARTY_NOTICES.md)。本项目不是李跳跳或 GKD 的官方/衍生发行版。

实际构建结果应以当前 SHA 的 Actions 与 Release 说明为准；真机兼容性、正确点击与功耗检查清单见 [docs/TESTING.md](docs/TESTING.md)。
