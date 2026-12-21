# 验证记录与真机验收

## 当前开发版（未正式发布）

- 新增独立 `locales` 模拟器场景：实际应用语言切换、四页/规则编辑/预览资源、拒绝/接受披露门禁及配置隔离。新增每语言下的应用三选项/白名单优先、拒绝敏感规则和跨包 ID、保存原始中文禁用规则测试；并检查工具/视频/导入入口取消无副作用，实际导入确认的取消/追加禁用/原生导入关闭敏感场景及原始规则文字保持。范围与失败记录见 [界面语言](LOCALIZATION.md)，不是全应用翻译完成或真机验收。

- 增加固定 GKD 参考编译器的上游测试套件、JVM 兼容改写和受限 RE2/J 回归测试，不把语法通过当作订阅可执行。
- Android 实际运行关系表达式/RE2/J 编译路径；UI 扩展到 Android 8/14/15 各七配置 ×（四页 + 七对话框）= **每个 API 77 张，共 231 张截图**，包含语法工具、667 下载确认页及单次截图学习披露页。
- 外部接口只允许精确的暂停/管理页 Action；增加未知操作、URI 拒绝单测，以及公开控制/私有 BACK Activity 的 Manifest 和 Android PackageManager 断言。
- CI 增加**缺签名 Secrets 的 Release 构建必须失败**的负向测试，及 48 份固定来源源码/测试文件的本地修改哈希检查。
- Release 签名负向门在 task graph 阶段就会失败，**不代表 Release 专属源码已经编译**。现另增加强制的 `:app:compileReleaseJavaWithJavac :app:testReleaseUnitTest :app:lintRelease`，不读取签名 Secrets、不打包或签名 APK；保留独立 Release Lint 报告和单测报告。新增 `testRelease` 三项测试，核对正式变体诊断探针恒为 UNKNOWN、不会吞掉线程中断、不会把未测 GC/调度报成零。该门的通过仍不能代替签名 APK/真机/升级验收，首次 hosted 结果以对应提交 CI 为准。
- 新增坐标/候选/禁用草稿/授权门禁/超时纯 Java 测试；实际 Android 使用合成图片运行安全预览、候选选择、保存禁用规则和清除流程。另有仅模拟器运行的独立测试 APK/真实无障碍截图 API 握手：普通窗口成功、输入/安全窗口拒绝、点击计数为零；仍不等于物理设备或真实广告实测。见 [学习工具验证边界](LEARNING.md)。
- API 26 模拟器另验证普通无障碍服务能连接，且截图学习明确拒绝，不加载新系统截图类型或做整屏回退。API 26 的平板沿用 Pixel 2 原生竖屏帧缓冲并改为 160dpi，获得真正超过 600dp 的竖屏平板视口；当前旧镜像在运行时改成横屏虚拟帧缓冲出现空截图/设备离线，不将其当作应用测试通过，也不以空图补数。API 34/35 仍用 2560×1600 / 320dpi 横屏平板。均保留真实平板断点与截图数量，不用空图占位。
- 本地没有完整 JDK/SDK，编译、Lint、单元测试与模拟器结果以当前 SHA 的 hosted Actions 为准。实机/功耗仍未执行，正式验收清单不得提前勾选。

### Release 专属验证首次失败与诊断修正

`e2ea00ffeeb818471ea942556774746a1b8d08b4` 的
[47963395374 / attempt 1](https://github.com/wuliao00/ad-killer/actions/runs/47963395374)
在新增 Release 编译/单测/Lint 步骤失败；不能写作 Release 已通过。原 REST build check 被
大量成功 JUnit XML 挤掉构建日志，无法从该 check 确认失败栈；外部日志/产物下载在此沙箱 EOF。
源码检查同时发现旧签名门使用 `packageRelease*` 前缀，错误包含无分发产物的资源处理任务。
`cfe42808092236a5e9f86e4fdec1a5b032f8b11b` 的
[47964072565 / attempt 1](https://github.com/wuliao00/ad-killer/actions/runs/47964072565)
仍在同一步失败；修复后的 REST check `147134390726` 保留了真实异常：
`Formal release signing input missing: ANDROID_KEYSTORE_PATH`，确认是 task-graph 门提前中止，
不是编译/单测通过。该次52个suite/434个用例零失败仅属于之前 Debug/JVM 步骤。
继续检查发现原 `bundleRelease*` 前缀还包含 `bundleReleaseLocalLintAar`（Lint 输入）。
现在仅匹配固定 AGP8.7.3、无flavor的7个实际发布任务名，错误信息附任务路径（不附签名值）；
资源/单测资源/Lint 输入不要求私钥。CI 另对 assembleRelease、bundleRelease、packageRelease
分别要求因缺签名失败，不能靠任务不存在通过。修正后能否完整编译、单测、Lint 仍以新提交
hosted 结果为准，不把源码推断当作前次失败时具体触发任务的实测栈。

构建失败 check 现在为构建日志尾部、SDK-free 尾部与失败 JUnit 分别保留 UTF-8 **字节**空间，
成功套件仅输出合计，不再拼接所有成功 XML。离线执行真实 payload builder，覆盖220个成功套件、
失败/破损 XML、巨量日志、多字节文字、缺日志和成功/失败/取消/未知状态，断言构建失败原因与
失败测试不被成功报告挤掉且小于 GitHub summary 字节上限。这是诊断健壮性测试，不是应用功能验收。

## 0.5 大订阅与执行结果（已发布版本的历史记录）

新增第 10 组 JUnit：JSON5 数据、选择器编译、上下文、结果证据。CI 另用固定 SHA-256 的完整 667/v652 样本验证 1019 个应用条目与 4038 条应用规则的兼容性报告。原始订阅不进入仓库或发布包，只发布分类计数。SDK-free 步骤显式 pipefail，断言失败不能被 tee 掩盖。

Android 模拟器同样运行真实系统 org.json 的 JSON5→规则编译→原生备份回读回归，并保留七配置/56 张 UI 截图。最终通过状态以本次 SHA 的 Actions 为准。控件消失确认逻辑与选择器单元测试不是真实广告 SDK 或奖励流程测试。


## 0.4 外部规则与工具

新增第 9 组 JUnit（外部格式适配）、纯 Java 断言总数扩展到 161：包括 GKD 不剥离活动/版本约束、不扩展 text 到 description、拒绝奖励点击、李跳跳哈希碰撞/未解析拒绝，以及导入关闭持续场景与手动退出。

模拟器扩展到七种配置：默认、深色、深色动态配色、1.6 倍字体、320dp 窄屏大字体、关闭动画、平板。每种四页与四个设置对话框，共 56 张截图；脚本断言截图数。对话框打开/截图/关闭检查不是全部控件交互验收。实际视频广告、手动返回、奖励保留、OEM 常驻、结构采集与功耗仍需实机验证，不能以模拟器布局通过替代。


## 0.3 界面、图标与暂停场景阶段

新增源级图标/对比度检查、B 站暂停语义与防重复动作纯 Java 断言，以及 Android 15 原生 Instrumentation UI 检查。模拟器覆盖默认、1.6 倍字体、320dp 窄屏大字体、关闭动画与平板尺寸，每种四页并截图。检查 Launcher、图标非透明/单色资源、导航触控尺寸、正文宽度与结构不重叠。**尚未完成的检查不能描述为已通过**，以本次 SHA 的 Actions `build` / `ui-smoke` 为准；截图不等于人工视觉复核。

B 站真实版本测试仍待完成，参见 [BILIBILI_EVIDENCE.md](BILIBILI_EVIDENCE.md)。自动化策略合成测试不是实机广告适配结论。

## 0.2 特权引擎阶段

Shizuku 特权引擎、共享节点执行器与事件预算已提交 [PR #1](https://github.com/wuliao00/ad-killer/pull/1)。提交 `33032eb` 的 [完整 CI](https://github.com/wuliao00/ad-killer/actions/runs/47034727071) 已通过单元测试、Lint、Debug APK 打包和源/合并清单检查。之后补强了点击前的实时权限/私有配置版本复核，最终测试版必须再次通过完整 CI 才允许上传 APK；以 Release tag 对应 SHA 的 Actions 结果为准。历史 0.1 桩检查不是 0.2 的真机结论。

新增核心测试覆盖：20 次会话查询上限、350ms 间隔、时钟回退、会话重置、特权选择的本地持久化、导入后强制普通模式、旧文件兼容、私有配置 revision 不导出/不从规则文件恢复。

### 新增特权与生命周期真机检查（尚未执行）

- [ ] 主用户中，Shizuku 授权后仅选择特权引擎，不开启普通无障碍，也能在受控测试应用中点击一次明确跳过按钮。
- [ ] 同时开启普通无障碍时，不会双引擎/重复点击；选择特权后普通服务事件掩码为 0。
- [ ] 不影响 TalkBack 等既有无障碍服务（连接标志必须为 1，不能使用 connect(0)）。
- [ ] Android 8 初始化回调有独立 Looper，不因 connect 阻塞同一 Looper 而死锁；新系统/厂商 ROM 同样验收。
- [ ] adb uiautomator/Appium 已占用时，连接失败可观察、暂停且不反复重连；切回普通模式后能手动开启。
- [ ] 特权进程只接受所属 app UID 的配置与停止请求，未授权 UID 无法操作；App 回调只接受 shell/root UID。
- [ ] 配置旧 revision 在暂停、白名单变化、客户端 Binder 死亡后不再点击；正在连接时暂停也不会稍后悄悄启动。
- [ ] 停止 Shizuku、撤销授权、杀掉客户端/特权进程后，停止自动操作并显示暂停/失效状态；不无限重连。
- [ ] Android 14/15 上前台服务类型与通知正确；点通知暂停或快捷磁贴后断开 UiAutomation、销毁 UserService，无遗留后台操作。
- [ ] 工作资料/非主用户拒绝启动特权模式；切换系统用户时没有越用户匹配。
- [ ] 除显式开启 biliPause 的普通无障碍模式（订阅 B 站视频页 CONTENT_CHANGED）外，两套引擎不订阅内容变化；窗口元数据去重后最多在约 150/600/1500ms 扫描三次，命中/暂停/切走后取消排程，晚到任务放弃；没有持续周期性查屏。参见 CASCADE.md 与新增 CascadeProbe。
- [ ] 强停、划掉任务、熄屏、长时间闲置后的行为符合说明，没有隐藏复活/唤醒锁；厂商杀进程后可手动恢复。

### 功耗验收（尚未测量，不能声称已经更省电）

同一测试机、ROM、亮度、电池条件与版本，分别测量“关闭/普通/特权”三组：30 分钟熄屏闲置、30 分钟非目标应用、重复 50 次目标应用开屏。每组至少重复三次并交错顺序，记录温度与充电状态。使用系统电池统计/Perfetto/Android Studio Profiler 观察 CPU 时间、Binder 事务、进程 RSS、partial wakelock、唤醒次数与点击成功率；先检查测量工具是否占用了 UI Automation。不要只比较状态栏电量百分比。没有这组数据前，只能描述有限预算和事件驱动设计，不能给出省电百分比或优于无障碍的承诺。


## 0.1 源码阶段的既有本地检查（2026-12-03）

- **96 项可执行 Java 安全断言通过**：精确文字/倒计时、敏感动作过滤、白名单优先、包名隔离、文字与 ID 联合匹配、禁用规则、几何边界、前台 10 秒/单次操作/跨应用冷却、配置往返、导入强制暂停、严格字段类型、重复 ID/包名、大小/嵌套深度/规则与应用数量限制。
- **源清单隐私约束检查通过**：没有 INTERNET / QUERY_ALL_PACKAGES / 悬浮窗 / 广泛存储 / 用量读取等权限，没有 VPN 服务，禁用备份，导出的服务有系统权限保护，不允许坐标手势。所有资源 XML 可解析。
- **Java 源码类型检查通过**：使用 Eclipse Java Compiler、Android API 35 桩；Shizuku API 与生成的 `R` 使用临时签名桩，Shizuku 方法签名另与其公开源码核对。存在旧 API 兼容代码的废弃提示。
- Gradle Wrapper JAR 来自 Gradle v8.9.0 仓库，SHA-256：`498495120a03b9a6ab5d155f5de3c8f0d986a449153702fb80fc80e134484f17`。

**未执行**：完整 Gradle/AGP 资源与依赖合并、Android Lint、D8/APK 打包、安装、UI 截图、无障碍真机点击或 Shizuku 真机测试。初始沙箱没有 Android SDK / 完整 JDK，且 Google Maven / Gradle 分发域名不在网络允许范围内。上述 Java 桩检查不是完整 Android 构建，不能证明 APK 已成功生成或服务已在真机正常工作。

JUnit 入口是 `CoreSafetyTest`（现已扩展为 8 组），复用 `SafetyChecks` 中的断言。纯 Java 检查也可在具备编译器与 `org.json` 的环境执行 `SafetyChecks.main()`。不要将临时编译器、Android 桩、运行时或其下载文件提交到仓库。

在已安装 JDK 17+、本地已有 JSON-java JAR 的环境，也可以不依赖 Android SDK 执行相同核心断言：

```bash
JSON_JAR=/absolute/path/json-20240303.jar ./scripts/check_core.sh
```

## 标准开发环境检查

```bash
./gradlew :selector:test testDebugUnitTest lintDebug assembleDebug
python3 scripts/check_manifest.py
python3 scripts/check_selector_inventory.py
python3 scripts/check_manifest.py app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml
```

合并清单检查很重要：仅检查源文件无法发现依赖偷偷增加的权限。CI 已将它作为构建产物上传前的必要步骤。

## 真机发布前必须完成

至少在 Android 8/10/13/15，以及一个严格后台限制的厂商系统上测试。先用可控测试应用或非敏感应用，不要先用银行/支付应用。检查前请记录机型、Android 版本、应用版本、是否开启其他自动点击服务。

### 1. 安装、界面与权限

- [ ] 冷启动没有开启总开关、应用选择或日志，没有自动弹出 Shizuku 授权。
- [ ] Android 15 下状态栏、导航栏不遮挡操作；横竖屏、窄屏、大字体下按钮仍可使用。
- [ ] 阅读无障碍披露，拒绝后不执行操作；同意不代表系统权限自动开启。
- [ ] 仅开启无障碍但总开关关闭时不点击任何控件；返回应用后也不会自动开总开关。
- [ ] 选择应用与设置白名单后退出重进，配置仍正确。
- [ ] 通知权限拒绝后不崩溃，总开关与快捷磁贴仍可暂停。
- [ ] 运行中撤销无障碍权限/中断服务，停止操作，UI 能反映授权状态。
- [ ] 进程重启、系统重启后不会在旧页面无限重复操作；检查厂商对服务生命周期的影响。

### 2. 正向点击与反向防误触

在一个**独立包名、暴露可访问控件**的测试应用中，明确选择该应用后：

- [ ] 前台 10 秒内，右上小型、可见、可用、可点击的“跳过广告”控件收到一次点击请求。
- [ ] “跳过 5”“跳过广告(3秒)”“Skip ad 5s”有限倒计时变体能匹配。
- [ ] 同包窗口变化、内容动画不会重置 10 秒窗口；10 秒后不点击。
- [ ] 每次会话最多尝试一次，即使 `performAction` 返回失败也不重试。
- [ ] 快速切换两个启用应用，1.5 秒内不会连续尝试点击。
- [ ] 目标进入白名单后，即使保留启用配置/命中内置或自定义规则也不点击。
- [ ] 未选择的应用、净启自身、设置、System UI、安装器、权限控制器始终不点击。
- [ ] 左上返回键、底部按钮、超大控件、不可见/禁用/输入/密码/可勾选控件不点击。
- [ ] “跳过并下载”“不可跳过”“确认”“允许”“购买”不触发内置规则。
- [ ] 文字节点不可点击而父容器可点击时，不点击父容器。
- [ ] 自定义规则仅对完整包名生效；指定 ID 时文字不符或 ID 不符均不点击。
- [ ] 扫描中目标窗口关闭、节点失效、切换应用、旋转屏幕时，不改为坐标点击、不崩溃。
- [ ] 锁屏/熄屏时不点击；解锁后仍受窗口与会话限制。
- [ ] 在扫描延迟期间关闭总开关或修改白名单，不继续执行旧任务。

注意：Android 无障碍本身不能做到与窗口切换原子同步，任何自动点击都不能保证零误触。本版通过刷新节点、验证当前窗口和最新配置降低风险，不应将其视作适用于所有敏感业务的保证。

### 3. 文件导入导出与隐私

- [ ] 导出文件只包含配置，不含历史；导出的 `master` / `logging` 均为 `false`，但不改变正在使用的本地配置。
- [ ] 合法文件预览数量正确；取消预览后原配置不变；确认替换后暂停并关闭记录。
- [ ] 语法错误、缺字段、错误布尔/字符串类型、重复规则 ID、错误包名、错误资源 ID、敏感文字均被拒绝。
- [ ] 超过 256 KiB、24 层嵌套、2000 条规则、1000 个应用的文件被拒绝，原配置不变。
- [ ] 云盘/文件提供器失败或权限撤销时给出错误，不把文件内容写入错误日志或 Toast。
- [ ] 记录默认为空；开启后只保存包名、时间和点击请求结果，最多 100 条。
- [ ] 关闭记录不增加新条目，已有记录可清除；清除操作同时清零统计。
- [ ] 系统云备份/设备迁移不包含配置或历史；卸载后私有数据删除；导出文件仍由用户管理。

### 4. 紧急暂停与 Shizuku

- [ ] 通知“立即暂停”按钮关闭总开关并取消待执行任务；从其他应用伪造广播不能开启功能。
- [ ] 添加“净启”快捷设置磁贴后点按只能暂停，不能自动开启权限或总开关。
- [ ] 未安装/未运行/版本过旧的 Shizuku 不导致崩溃，不阻碍基础跳过。
- [ ] 主动申请 Shizuku 授权后，拒绝/允许/撤回/服务死亡均能更新状态。
- [ ] Shizuku 授权后由特权进程执行 UI Automation 控件操作，不执行 shell、不强停应用；自动点击不修改系统设置，另行确认的 DNS 工具见 PRIVATE_DNS.md；撤回时暂停，普通路径可手动选择。
- [ ] “停用并重置”清除配置、历史与同意状态，并明确提示系统无障碍/Shizuku 授权仍需手动撤销。

## 可选 Private DNS 回归

详见 [DNS 事务、持久化、模拟器与待实机验证边界](PRIVATE_DNS.md)。自动化新增 `private-dns` 场景，只允许模拟器临时 shell 身份写 provider，必须 finally 恢复精确原值；与真实 Shizuku daemon 验收区分。该场景不输出图片，现有 UI 七配置截图数量不变。

### GKD v5 bounded sharing regression

`GkdSharingTest` checks atomic group import, explicit schemas, one-hop count/cooldown references, independent mutable cells,
per-rule pending delays, eager epoch reset before lazy member access, malformed/shadowed values, package/import isolation,
incomplete/conflicting graphs and paused backup round trips. `CascadeProbe` additionally exercises zero shared maximum,
incomplete-graph refusal and explicit-value precedence through the production NodeEngine on a real test-only fixture tree.
These tests retain the existing one-attempt foreground policy; they do not demonstrate multi-action/preKeys scheduling,
real ad coverage, Shizuku daemon acceptance or physical battery use. CI results must refer to the actual tested SHA.

### Recognition-only ROI kernel and private preview

`RoiTemplateTest` checks independent-frame identity, scale/aspect, changed content/brightness, low-detail refusal,
ambiguous multiple results, immutable descriptors, invalid/transparent/unreadable ROIs, discarded partial hits,
operation/timeout/rollback/interrupt limits and bounded dimensions. Semantic tests use an injected clock; the
production clock's 1ns refusal path is also checked. `scripts/check_visual.py` adds source guardrails only.
Real private-preview tests exercise the localized async control, stale selection cancellation, no configuration
change and the unchanged disabled-draft save path; actual window capture tests analyze fixture pixels without
another screenshot or source click. None of these tests prove automatic L3 integration or real ad accuracy.

### Explicit cross-frame reference lifecycle

`VisualReferenceTest` adds nine SDK-free/JVM cases for independent frames, identity/scope isolation, original-capture
TTL, no refresh on comparison, stale-worker generations, revocation/rollback and malformed sources. ROI extraction
also has a typed incomplete result test. `VisualReferenceProbe` runs through actual private Activities in the existing
locale and seven-layout scenarios: two-step consent/cancel, reference survival without the original preview, a second
independent frame, explicit clearing, identical paused-policy revision changes and whitelist revocation. It never
saves/enables automation. TIME remains refusal; deterministic synthetic fixtures may isolate later lifecycle assertions
when a real-clock extraction times out, and the instrumentation stream records that distinction. The real window
screenshot scenario separately requires successful production-budget descriptor extraction. No automatic screenshots,
physical/OEM lifecycle coverage, real-ad recognition accuracy or power claim follows from these tests.

### 组件采样等价合并与调度优化（e63f787 → 1d94ffa）

`095698e` 的 API 35 严格组件夹具曾以 `TIME` 失败：线程 CPU 仅数毫秒，但组件工作线程在
`THRESHOLD`/`COMPONENTS` 阶段经历约 140–152 ms 的调度排队等待，墙钟超过 150 ms 后按预算拒绝。
这不是识别成功，也不是预算放宽。

本轮采用两个不放宽预算、不改变结果语义的等价优化：

1. **采样等价合并**（`e63f787`）：`RoiComponents` 的 SAMPLE 循环把每行原来的行首 `tick(width)`
   与行尾 `tick(width)` 合并为行首一次 `tick(2*width)`。总计费操作数、每行边界时钟检查、失败阶段、
   拒绝语义与结果不变，采样时钟读取减半。`BudgetCheckpointTest` 与 `RoiPixelBufferTest` 的固定
   期望同步更新；`scripts/check_visual.py` 守卫改为验证新模式且确认旧行尾 tick 已移除。
2. **组件工作线程调度隔离**（`1d94ffa`）：`LearningVisual.components` 使用专用单线程
   `private-roi-components` 工作池，并设置 `Process.THREAD_PRIORITY_URGENT_DISPLAY`；其他视觉任务
   保持普通双线程池。这样缩短有界组件任务的墙钟调度延迟，同时不改变预算、识别结果、取消或撤销语义。

验证：CI 运行 `48714046959`（`1d94ffa`）**SUCCESS**，build、GKD 兼容证据、构建诊断与
API 26/34/35/36 的 ui-smoke 全部通过。机器可读证据见
`docs/evidence/component-time-1d94ffa-ci.json`。该结果仍仅是模拟器 CI 证据，不构成实机、
OEM/Shizuku、ARM、功耗或真实广告覆盖验收。

### ROI components (recognition-only structural inspection)

- `RoiComponentsTest`: 11 JVM cases, deterministic clock only in kernel tests: dark/light counts,
  inclusive 24-luminance threshold, four-not-eight connectivity, discarded specks, all-components
  capacity including specks, offset/downsample read bounds, invalid/oversized/transparent/read-failed
  images, operation/time/rollback/interruption refusal with zero partial fields, report independence,
  and a single caller-owned budget spanning both polarities.
- `RoiComponentsProbe`: API34+ real private Activity and production worker, synthetic 150×60 ROI
  split into black/white halves. Strictly requires 64×60 sampled grid, one component per polarity,
  3840 qualifying cells, largest 1920. No TIME-success alternative or seeded lifecycle shortcut.
  Also checks selection required, localized control/report, duplicate work disabled, cancellation
  on reselection and unchanged automation config. Runs via existing locale/layout smoke paths.
- `LearningCaptureInstrumentation`: actual window-only screenshot must produce a complete
  structural report under the production budget; revoked requests must not publish callbacks.
- No model/image classification accuracy, real ad coverage, physical battery or tap safety conclusion
  follows from these checks. Source guards are supplementary and not runtime evidence.

The first compiled component increment (`7438c8d`) failed API34's strict synthetic UI check with
`TIME`. This is a real refusal, not a successful result. The following optimization batches sampling
and threshold/outer-scan clock checks by rows (at most 64 reads/cells), and charges each BFS cell plus
all four possible neighbors in one tick. Operation charges are retained/conservative, the production
150ms deadline and assertions are unchanged, and there is no retry. Individual platform row reads
remain non-preemptible. Fake-clock TIME tests account for the smaller number of checks rather than
claiming a nanosecond-per-cell model. Current CI evidence belongs only to its exact SHA.


### Localized status and typed history

`EngineStatusTest` has 3 cases for all exact known diagnostics, uniqueness, unknown/prefix/suffix/
localized-string rejection and unchanged raw values. This is display classification, NOT authority.
`HistoryLogTest` has 8 cases for current/legacy/unknown outcomes, strict field types, order and
immutability, capacity and bounded-parser nesting limits, corrupt/trailing documents with no partial
records, and no mutation. Known verification is exact, not merely field presence.

`StatusHistoryProbe`, called by the independent locale path, exercises actual MainActivity and
history dialogs for Chinese/English/Japanese/system. It temporarily installs paused diagnostic/history
fixtures and restores original raw preferences. It never authorizes Shizuku, starts an engine, clicks
an ad, sends a PendingIntent or changes the DNS record. A stored running string must not make the
master toggle active. Existing notification-builder tests now check localized known status and a
neutral unknown-state message, preserving channel/action identity and immutable intents. These tests
are not live daemon, physical notification delivery, device clock correctness or power evidence.

`Json5BudgetTest` adds 3 cases for the package-only tighter history budgets, preventing larger-than-
default/zero budgets, preserving the public subscription parser, and rejecting deeply nested input
that includes quoted comment text. History reuses the bounded parser rather than trusting an
independent lexical pre-scan in front of Android/JVM JSONTokener variants. Source length is checked
before decoding; known history field types remain strict and no history input becomes an action.


Regression `fb98c1b` again hit strict component `TIME` on API34/35, while build/Lint/JVM/core/API26
passed. This is not a localization-test success claim. BFS clock checks are now batched at most 32
pure-Java expansions with a conservative up-front charge of 160 operations including all possible
neighbors; short batches are charged in full. Row sampling remains bounded, and the 150ms deadline,
no-retry policy, strict exact two-component UI fixture and actual-window complete-report checks stay
unchanged. TIME remains a refusal. A single green CI run is not a success-rate or latency guarantee.

### GKD static L2 order (v6)

- `GkdOrderTest`: 8 JVM cases for rule-over-group/default precedence with preserved layers, signed
  extremes and stable ties, disabled/other-package isolation, invalid shadowed values, unsupported
  priority/forced/prerequisite/action fields, timing/shared-graph preservation, disabled import and
  envelope round trips, nested/downgraded/unknown schema rejection and immutable copies.
- `SnapshotSelectorsTest.orderedFullSearchRefusesIncompleteEarlierRulesInsteadOfReturningAMiss`:
  new strict full-search path distinguishes completed absence from operations/TIME refusal. Existing
  v1 API remains unchanged; ordered evaluation never treats incomplete earlier rules as a miss.
- `CascadeProbe`: CI-only fixture optionally shows TWO independently counted safe skip controls.
  Exercises reverse signed order vs node order, earlier/later mixed historical SDK rules, stable ties
  vs BFS order, a higher rule blocked by maximum zero, local L1 preceding ordered L2, no rearming from
  event storms and complete-tree refusal with editable input. All run through production NodeEngine,
  action revalidation and once-per-session gates. Fixture code is not part of the user APK.
- Only the compiler-enabled import supports the v6 increment. Existing SDK-free compatibility totals
  and old-schema behavior do not constitute ordered-runtime coverage. No dynamic priority window,
  preKeys chain, global group, arbitrary action, Shizuku/OEM or real-ad/power claim follows.
- Latest CI must match the changed SHA. Local source guards and whitespace checks are not a build
  or runtime result. Historical component TIME refusals remain an independent reliability risk.


The first v6 unit run caught a fixture mistake: the round-trip test built an already enabled rule,
then expected native backup import to disable that per-rule flag. Native backup restoration has
always preserved individual rule flags while forcing master/privileged/sensitive modes off; external
GKD append produces disabled rules. The fixture now distinguishes both contracts, tests each, and
does not change production import policy to satisfy the assertion.


The independent locale import probe now imports a real disabled v6 rule (`order: -7`), opens its
read-only detail in Chinese/English/Japanese/system, asserts the exact localized order disclosure
and unchanged original selector text, then closes it without deleting. Reading must not change the
config/revision. This does not press enable, authorize Shizuku, start an engine or send a tap.

The v6 regression also observed existing component TIME at `phase=COMPONENTS` on API34/35.
The component walk now uses bounded horizontal spans, not per-cell queue expansion: claim/clear a
whole run before enqueue, scan only adjacent rows, preserve four-connectivity, counts and thresholds.
The queue remains at most 4096 ints; each run precharges `3*width+1`, adjacent-row scans charge width,
and every phase shares the unchanged 1M-operation/150ms production budget with final deadline check.
`RoiComponentsTest` now has 12 cases, including an independent cell-BFS oracle over 240 seeded small
images, in addition to diagonal/noise/capacity/bounds/read/cancel tests. The real strict 64x60 two-domain
fixture and actual-window assertions are unchanged. No TIME-success branch, dimension reduction,
production clock seam, automatic retry or budget extension was added. Algorithmic equivalence and
a green run do not establish real-device latency/success rate or eliminate preemption risk.

## Query-start metadata and current-attempt diagnostics

`GkdQueryScopeTest` adds nine JVM cases for the v7 matchRoot envelope: strict boolean and rule-over-group
resolution (including shadowed invalid values), app-layer rejection, nested v6 order/v5 timing and shared
cells, atomic group rejection, backup master-off vs individual flags, canonical version boundaries,
legacy/compiler fail-closed behavior, defensive copies, and full-root descendant/negative-query semantics.
`matchRoot` means the query START, not root-only matching; the local engine already starts at a complete
window root. No new selector evaluator/filter or subtree fallback is added. `CascadeProbe` adds four
actual-tree cases (true descendant hit; false override plus order hit; root-only selector miss; input-tree
refusal), checking stop/three-pass limits and no rearm. `LocaleProbe` now imports v7 with nested v6 order
and verifies the localized query-start hint in the existing read-only, unchanged-revision flow.

The previous source SHA `83cb228d3fc3d2d1912c8ee5cbd96023a7dabb25` passed workflow
[47349165502 attempt 3](https://github.com/wuliao00/ad-killer/actions/runs/47349165502/attempts/3):
build/Lint/JVM/189/API26/34/35, each UI diagnostic 22 PASS and zero FAIL. Attempts 1–2 failed before
compilation with Maven Central HTTP429 for jsr305's POM. GitHub retained a supplemental build-failure
check after the successful rerun because the workflow formerly only published that check on failure.
The build reporter now always publishes the *current build job status*, attempt identity and exact
attempt URL, not an aggregate UI result. Failure/cancellation logs remain available, prior checks are
not edited/deleted, and the UI matrix gates remain independent. `check_ci_diagnostics.py` executes the
actual embedded payload builder offline for success/failure/cancelled/unknown states with and without
a build log; it never sends a request. A current successful check must not be treated as success for an
old failing attempt or vice versa. Current-SHA full CI is still required; no old result transfers.

The first v7 run [47356377826](https://github.com/wuliao00/ad-killer/actions/runs/47356377826)
passed build/Lint/JVM/189 and API26/34; API35 failed the unchanged component fixture with
`TIME phase=COMPONENTS`. The new nine v7 JVM cases and actual query-start paths had no observed
failure, but the full run was NOT green. The always-published current-attempt build diagnostic worked
and reported build success independently of the failed UI job.

`WorkTimingTest` adds five pure-JVM cases for relative wall/thread-CPU samples, legitimate negative
nanoTime origin, unavailable/reversed/overflowed counters, and zero/coarse CPU readings. The Android
component worker now attaches only an immutable anonymous relative measurement to its existing
result callback; the unchanged Budget still independently determines success/TIME. `RoiComponentsProbe`
emits phase/outcome/wallNs/threadCpuNs via instrumentation status before its SAME strict success and
exact area assertions, so a failure carries evidence instead of encouraging success-by-rerun. Success
also requires readable Android counters, but does not assert a new latency bound or infer a cause.
Selection/cancellation and a late callback must not retain metrics. The app does not log or persist
these diagnostics; instrumentation emits controlled metadata only. No image/detector/model/power or
real-device percentile acceptance is implied. Current-SHA CI must be evaluated separately.

`2324093` initially missed the direct `LearningCaptureInstrumentation` caller when changing the
component callback to carry timings; hosted compilation rejected `ComponentInspection` assigned to
`Result` (run 47358679973). The capture probe now unwraps the same result explicitly and also emits
anonymous worker timing/phase/outcome before its unchanged strict completeness assertion. Revoked
callbacks must still emit no result. This was a test-caller migration error, not a relaxed kernel check.


## Manual component metric window (not automatic vision acceptance)

`ComponentPerformanceWindowTest` adds ten JVM cases: empty/unknown clocks; complete+TIME+unavailable
retention; independent per-clock nearest-rank; eviction of old outliers AND their counters; immutable
snapshots/maps/JSON; clear; zero vs unavailable clocks; phase/callback eligibility independent of kernel
success; a fixed anonymous JSON schema; concurrent record/snapshot bounded consistency. Only 128
primitive observations are retained, not image/node/ROI/result references. Success, failure and revoked
at-end workers count; invalid/busy/revoked-before-start requests do not. Recording happens after the
unchanged kernel budget and cannot affect its result. Final generation/interruption checks remain.

`ComponentMetricsProbe` is invoked by the independent locale scenario for all four app-language choices.
It seeds synthetic anonymous complete/TIME/unknown samples to verify exact localized numbers and
ALL outcome labels, an unchanged ring after reading/cancelling, explicit clear and empty unknown state,
with no changes to private preferences/DNS/ordinary or Shizuku performance windows. These seeded numbers
are presentation fixtures, NOT measurements. The actual private-preview fixture checks one new worker
observation. The real screenshot test separately checks complete work recorded, before-start revocation
excluded, after-start revocation recorded as incomplete without a callback, invalid requests excluded,
and explicit clear. It still strictly requires actual component success: no TIME-as-success, retries,
size reduction, timeout increase, prewarming or priority change. Current-SHA CI must pass independently.

The first manual metrics commit `d7b4f0dd69e844f8e54f85382db9b1b94c0f71ff` passed
build/Lint/all JVM (including ten new ring tests)/189/source guards and the complete API34 matrix
([47447093794](https://github.com/wuliao00/ad-killer/actions/runs/47447093794), check 145444256001,
22 PASS). The full run FAILED: API26 passed capture-refusal/cascade/DNS/locales and five layouts,
then adb went offline before reduced-motion/tablet finished. API35 retained the strict fixture failure:
`TIME phase=COMPONENTS wallNs=158884558 threadCpuNs=5074261`. Wall/CPU differ significantly,
but this alone does not identify scheduling, GC or platform wait as the specific cause. No unchanged
rerun, budget increase, retry, prewarm, priority change or TIME-success branch was used to hide it.

`LearningStatusTest` adds four JVM cases: 33 exact diagnostics, bounded whole-string dimensions,
unknown/translated/prefix/suffix and malformed inputs, and unchanged raw service timing literals.
The display-only decoder/resource adapter leaves capture status/control APIs unchanged. `LearningStatusProbe`
checks all 35 display categories and text-only ready/Back-result builders in the actual four-language
Activity contexts, then opens/cancels the real learning disclosure dialog and asserts unchanged raw
status/preferences/DNS. No Toast is posted, capture armed or Back requested by this test. Actual service
capture tests still read the original diagnostics and use the original screenshot/TTL/safety behavior.
The generic rule-save exception no longer echoes raw messages; capacity remains separately localized.
A current source guard prevents using the display decoder as capture authority and detects added raw
producer statuses that would need display mapping. Current-SHA build/device regression remains required.

## Scoped node work elision

Localization commit `bc3a1dafbd4948106f23e90460817490de2354e5`, run
[47449287679](https://github.com/wuliao00/ad-killer/actions/runs/47449287679) attempt 1, passed
build/Lint/JVM/189 safety assertions/source guards and all 22 scenarios on each of API26 and API34.
API35 passed the actual screenshot component worker (`COMPLETE wallNs=3458212 threadCpuNs=3423092`)
and capture revocation checks, then failed the existing CascadeProbe reset=app assertion:
expected one scan, observed two, with exactly one expected action. The two whole-pass L2 samples had
wall P95 243.513253ms and current-thread CPU P95 11.693012ms; these are not independent phase timings,
and do not prove the reason the first pass did not act. API35 did not reach locale/layout checks.
This remains a failed matrix, not superseded by earlier green runs, and was not rerun unchanged.

Inspection found that even reference-only subscriptions traversed the permissive main tree first,
although only their later independent complete snapshot could match them. `NodeScanPlanTest` adds ten
JVM cases for empty/disabled/other-package, native/builtin, reference-only, legacy-only, unordered mixed,
ordered mixed with/without native, scene/video without startup, exhausted startup, a 96-combination flag
matrix, and immutable read-only behavior. The ordered-mixed case retains strict complete-tree matching
for historical predicates rather than reinstating a permissive fallback. No deadlines, selector budgets,
complete-tree rejection, action authority, first-hit assertions or scheduling limits are relaxed.

CascadeProbe additionally asserts that empty plans make only the original L0 root read, reference-only
hits and ordered subscription-only hits do not traverse/query the unused main buffer, and a local rule
mixed with ordered subscriptions still performs its L1 query. All existing strict action/scan-count,
input-tree rejection, reset-clock and order-target assertions remain. These counters deliberately
exclude complete reference trees; zero main-buffer nodes is not zero Binder reads. Scene/video buffer
selection is covered by JVM flags/source guards, not a new real video-ad/OEM fixture. Current-SHA hosted
compilation, JVM and API26/34/35 results must be evaluated before calling this optimization a fix.

## Component budget rejection checkpoints (not a latency fix)

The first node-elision commit `5571e42e966b07fb5f960671559f72a262c57bd2`, run
[47456041617](https://github.com/wuliao00/ad-killer/actions/runs/47456041617) attempt 1, passed
build/Lint/all JVM/189 safety assertions/guards and API26 + API34 (22 PASS each, checks
145472649294 and 145474048437). API35 (check 145472757147) passed actual capture, the complete
CascadeProbe including the previous reset=app assertion and new work-elision assertions, and DNS.
It subsequently failed the strict locale component fixture: `TIME phase=COMPONENTS wallNs=159350152
threadCpuNs=7027459`; a preceding worker completed at wallNs=118399367/threadCpuNs=5456095.
The whole matrix FAILED. Passing the cascade once is not proof of its previous failure's cause or
long-term stability. No unchanged rerun or budget/assertion relaxation was used.

`BudgetCheckpointTest` adds ten deterministic JVM tests for read-free immutable snapshots, the exact
timeout boundary, accumulated work vs a single long check gap, no charge/state advancement on operation
refusal, unchanged interruption/clock/time/operations precedence, negative clock origins and clock
reversal/overflow, a failed pixel read, final-check timeout discarding ALL counts, missing-budget/early
validation, and a scalar-only private-constructor schema. Checkpoint diagnostics use the existing
budget clock read and original accepted state: no additional clock reads or bookkeeping on successful
ticks; the existing rejection conditions and their order are unchanged. One extra integer in the budget
remembers its original operation allowance, not image data. The failed tick's requested operations are
not charged. This is diagnostic evidence, not a performance optimization or a fix for TIME.

A component result can carry one immutable checkpoint (five primitive/enum fields):

- START: constructor baseline, no accepted operation check yet.
- LAST_ACCEPTED: elapsed time at the last accepted check. The gap is unknown (-1), NOT zero. A READ or
  CAPACITY failure after that check does not get a fabricated new timestamp.
- REFUSED_CHECK: elapsed time and interval since the preceding accepted check (or baseline), using the
  exact clock sample that rejected interruption/clock/time/operations. Reversed/overflowing clocks
  report unknown (-1) rather than fast work. The interval can include computation, pixel/JNI reads,
  GC and scheduling delays; it cannot distinguish them or identify a phase's exclusive CPU/wall time.

The counts are conservative charged budget operations, not measured machine instructions or pixel
count. No absolute timestamps, images, ROI/box coordinates, package IDs, arbitrary exception messages
or callback/clock references escape. The object is not persisted, sent over IPC, or added to the 128-ring.
The secure preview holds it only in the existing generation-scoped result tag, clears it on selection,
cancellation and discard, and rejects late completions. No new UI text or automatic vision path is added.
The screenshot and locale component probes emit it in controlled instrumentation output BEFORE the
unchanged strict success assertion, and assert its presence/clear-on-selection behavior. Instrumentation
logging is not added to production. Current-SHA hosted compilation/device regression remains required.

## Import report display localization

Checkpoint diagnostic commit `f3c168c638f7fcfd1dfe73744f34d43f3aa6c4d1` passed its current-SHA
[47458237171](https://github.com/wuliao00/ad-killer/actions/runs/47458237171) attempt 1:
build/Lint/all JVM/189 safety assertions/guards and API26/34/35, each 22 PASS/0 FAIL (checks
145480308436/145481993175/145481475231). API35 actual captured components were COMPLETE,
wallNs=3792609/threadCpuNs=3781743, LAST_ACCEPTED observedElapsedNs=3696186. No TIME occurred in
that run; refusal checkpoint semantics were exercised with fake clocks, not an actual reproduced
stall. One green matrix is not evidence that historical intermittent TIME is fixed.

The next display increment adds 11 ImportReportDisplay JVM cases: actual producer metadata with
non-additive global-group totals, all 14 exact diagnostic categories, unknown aggregation/overflow,
absent vs malformed vs empty, strict format/filter enums, missing/mistyped fields without coercion,
package validation/counts/immutable snapshots, bounded/deep/duplicate/trailing input, display-only
control/bidi replacement, and historical LTT/native report shapes. The existing bounded Json5 parser
is reused, not a second pre-scan with different quote/comment semantics. No raw import or selector
producer logic is translated or modified. Unknown diagnostic text is not echoed into the summary.

The four-language LocaleProbe calls ImportReportProbe to open the real latest-report dialog,
check all reason labels and original source/package data, inspect exact raw JSON under an explicit
untranslated notice, reject oversized raw display without partial output, distinguish absent and
unreadable, and open/close the raw helper over an actual external confirmation without appending.
The original confirmation remains visible. This directly tests the nested helper; the neutral-button
listener is checked in source, not claimed as a physical tap test. Every private preference and the
separate DNS recovery record are restored/unchanged. Existing cancel/append-disabled/pause/app-scope
and native-import tests are retained; external confirmation also requires the localized summary.
These are synthetic presentation fixtures, not subscription coverage, translation/OEM sign-off or
proof of import success. The current increment needs its own hosted build/device results.

## Source-order shared count/CD cells (v8)

The preceding report localization commit `3218f0972566f7fb2244b028d1cf2fc0ac1a547b` passed
[47464137448](https://github.com/wuliao00/ad-killer/actions/runs/47464137448) attempt 1:
build/Lint/all JVM/189 safety assertions/source guards and API26/34/35, each 22 PASS (checks
145499293691/145500835472/145500612258). API35 actual components were COMPLETE,
wallNs=4952431/threadCpuNs=4931864, last accepted budget elapsedNs=4855762. This is previous-SHA
evidence, not acceptance of the sharing increment or proof that intermittent TIME is fixed.

GkdSourceSharingTest adds 13 JVM cases. It tests current-cell copies, a forward chain that must NOT
be transitively merged, reverse declarations, static order vs binding order, a three-cycle, independent
count/CD identities, immediate raw donor vs recursive value inheritance, signed extremes/strict invalid
keys, all-enabled/complete v8 vs historical v5, explicit version/downgrade boundaries, declaration-order
signature conflicts and immutable copies, epoch/missing/package isolation, 240 seeded graphs checked
against independent Object identity copies, 32/33 budgets and still-unsupported/mixed-reset rejection,
and disabled backup round trips. Existing v5 cases now distinguish newly importable v8 chains/cycles
from genuine atomic failures; old stored v5 still rejects those graphs and signatures remain unchanged.
The old negative-key-invalid test uses an out-of-signed-range value: valid signed keys are now a v8
feature, not coerced into existing v5.

CascadeProbe uses actual fixture windows + the same production NodeEngine for four new cases:
disabled middle member, missing members, all-enabled v7/v6/v8 once-only hit, and input-tree rejection.
It retains exact three-pass vs one-hit sample counts, actual click counts, zero unused permissive-buffer
queries, and duplicate-storm no-rearm assertions. JVM simulates multiple state attempts to inspect cell
identity; instrumentation does NOT bypass the production one-attempt session cap to manufacture an
action chain. All existing strict tests remain. Four app-locale contexts open/cancel real read-only
v7/v6/v8 details and verify the new all-enabled/limited-sharing notice without preference/DNS changes.
The report display accepts both old and new exact sharing-refusal diagnostics in one generic category;
old stored reports are not rewritten. No new raw subscription is bundled. No deadline/budget/assertion
relaxation, permission, polling, screenshot, coordinate/parent fallback or extra action is introduced.
The increment needs its own current-SHA build/JVM/manifest/source/API26/34/35 results.


## Read-only scan summaries and localized diagnostics

The preceding source-order-sharing commit `b3abd767266fa9526a7c51f1f287063372bbb010` passed
[47478984354](https://github.com/wuliao00/ad-killer/actions/runs/47478984354) attempt 1:
build/Lint/all JVM/189 safety assertions/source and manifest checks; API26/34/35 each 22 PASS,
0 FAIL (checks 145547766104/145548651443/145548488834). API35 components completed at
wallNs=3868590/threadCpuNs=3753357 with LAST_ACCEPTED elapsedNs=3788661. This does not
establish a root-cause fix for intermittent TIME, power consumption or real-ad accuracy.

`PerformanceSnapshotTest` adds ten JVM tests for the new detached typed snapshot: six null empty
groups, independently sorted nearest-rank CPU/wall values (including valid zero and CPU>wall),
256/257 eviction with lifetime-counter retention, all invalid-record fields rejected without partial
mutation, clear with old snapshots intact, unmodifiable paths and fresh JSON, exact historical machine
schema/scope markers, event high-water marks across producer restarts, 1200 deterministic record/clear
steps against an independent rolling-list oracle, and simultaneous record/clear/snapshot consistency.
Only diagnostic snapshot creation/serialization changes; record/clear semantics and ring capacity do not.

`ScanMetricsProbe` runs within each of the four real app-locale requests. Synthetic independent local
windows, not real service observations, verify exact counts/percentiles/empty/unavailable display,
separate engine and last-tier groups, 257 cumulative counts vs 256 retained timings, localized numeric
formatting, and explicit scope/privacy/unmeasured disclosures. It then opens/cancels the real
MainActivity panel and compares its body with both service snapshots. Viewing must leave ordinary,
Shizuku and manual-component windows, private preferences/revision/consent and DNS recovery unchanged.
It does not start services, record into actual engine windows, clear them, grant permissions or send actions.
Source guards retain a separate explicit clear control and diagnostic/action isolation. No permission,
event, deadline, query/attempt cap, model or automatic visual path is introduced.

This increment requires its own current-SHA hosted build/JVM/Lint/manifest and API26/34/35 results;
previous-SHA green evidence above is not acceptance of these changes.


First scan-summary build `d988286` / [47484539672](https://github.com/wuliao00/ad-killer/actions/runs/47484539672)
failed test compilation at three calls: Android JSONObject exposes neither `similar` nor `keySet`,
even though the JVM implementation has them. Tests now use the shared `keys()` iterator and exact
empty-schema serialization equality. No production behavior, expected field/value, deadline or
assertion is removed. Device matrix was skipped for that SHA; corrected SHA needs a new run.


## Signed prerelease installation candidate

Preceding `b75357ce207dd47b358bfc4645e915e454eb93d6` passed
[47484707648](https://github.com/wuliao00/ad-killer/actions/runs/47484707648) attempt 1:
all build/JVM/Lint/safety/source/manifest checks and API26/34/35 each 22 PASS, 0 FAIL
(checks 145565776892/145566861164/145566651138). This is previous-SHA evidence only.

The test-release path requires the unchanged full Debug checks first, an explicit opt-in commit marker
or dispatch input, the existing formal signing environment/secrets, strict release APK metadata and
certificate verification, and the SAME full smoke script on the signed non-debuggable APK at API35.
The temporary instrumentation package must share the signer but is never uploaded/published. APK
SHA256 is checked before/after all probes; no rebuild follows acceptance. A separate publish job verifies
all artifact hashes, source SHA/run/version and incomplete/prerelease evidence, atomically creates a new
exact-SHA tag (existing tags refuse), uploads to a draft, and only then publishes with latest=false.
The stable workflow/checklist is unchanged and blocked. No claim of signed-variant API26/34 testing,
physical/OEM Shizuku/upgrade, rewards, power or full requirements completion is made.

`check_test_release.py` exercises the actual stdlib candidate/signature/evidence policy and shared UI
reporter offline. It rejects stable/malformed versions and codes, extra fields/complete flag, missing
notes/disclosures, source/version mismatch, PR/tag refs, wrong app/SDK/debuggable build, absent/wrong/
multiple/debug signer, invalid fingerprint, mismatched/failed/non-release device evidence and invalid
SHA/run. The shared reporter is tested for success on26/34/35, each missing/refused required probe,
extra/missing layout and wrong API capture marker. These are synthetic negative tests, not device or
signing evidence. Workflow source checks preserve explicit opt-in, environment, prerequisites, exact
binary hash, no-clobber draft publication, cleanup and separate stable gate. All workflow shell blocks
are syntax-checked locally. Current-SHA hosted results are required; no publication is claimed by docs.


Initial candidate run `f5c459b` / 47487172796 was deliberately cancelled before signing/publication
while reviewing future stable-version compatibility: the offline policy checker initially compared
the live app version to the retained beta candidate on EVERY ordinary build. The checker now uses
a temporary candidate fixture for its negative tests, so a future stable version can still run CI;
the real source-version comparison remains mandatory in the explicit publishing job. Production APK,
recorded expectations, all device assertions/deadlines and the stable checklist are unchanged. This
is a changed-source follow-up, not an unchanged retry to hide an intermittent device failure.


Candidate `59b40e8` / [47487526265](https://github.com/wuliao00/ad-killer/actions/runs/47487526265)
passed build/JVM/Lint/189 safety assertions/source+manifest and all Debug device checks:
API26 check145574966056, API34 check145576254006, API35 check145575897731, each 22 PASS/0 FAIL.
The signing preparation job145576263369 failed BEFORE the signed-APK emulator step. No candidate
bundle/tag/Release was created, publish was skipped, and signed-device check145576318349 correctly
reported missing probes, NOT acceptance. Job log download is blocked in this workspace and the
repository Secrets-name API returns403; neither proves which input is absent or that Secrets are empty.
A follow-up adds explicit missing-name annotations plus a strictly opt-in presence-only environment
job. It never prints/decodes/stores keys, signs, builds or publishes; all-normal-CI prerequisites and
no-Debug-fallback remain unchanged. These facts are not a claim that 0.6 was published.


The follow-up presence-only run `ef7aacc` / 47488889754 reports ALL FIVE documented signing names
unavailable in `formal-release` (job145576828893). This is an availability/scope/name result only,
not proof that the owner never stored a key. Do not request values or bypass certificate checking.
Its build passed, but API35 check145578499283 failed the existing strict ordered-case samples==1
assertion (one correct target/action had passed the preceding assertions). The failure had no scenario,
actual sample count or per-pass durations, so it does NOT establish post-hit rearming rather than an
initial refusal followed by a valid later hit. Capture components completed at wall3806394/CPU3674879ns;
this is NOT another reproduced component TIME. DNS/locales/layouts were not reached on that API35 run.

A diagnostic-only follow-up preserves the exact samples==1 condition and every device budget, adds
scenario/stats on failure, and a last-eight fixture-only per-pass ledger: relative completion time,
CPU/wall/tier/root-read count/authorization-check count/outcome-callback count. It records only inside
the TEST Environment after production clock sampling, with no extra tree reads, production API/schema,
model warm-up or action authority. Authorization checks are explicitly not claimed as dispatches;
outcome callbacks can occur later during verification. No sleeps/retries/priority/budgets are changed.
The ledger is disabled outside the existing ordered cases and only emitted on failure. A later green
run is not a root-cause fix. Release remains blocked by configuration AND unresolved acceptance.

## v9 exact version-name execution constraints

Previous diagnostic commit941258b / [47489582893](https://github.com/wuliao00/ad-killer/actions/runs/47489582893)
passed build/JVM/Lint/189 safety/124 release-policy/source+manifest and API26/34/35 each22PASS0FAIL
(checks145581206926/145582327867/145581902210). This did NOT exercise signing or publication and did
not reproduce/fix the preceding ordered-case intermittent failure. The five formal-release input names
remain unavailable per separate job145576828893; no fresh key, Debug fallback, tag or release is authorized
by that green run. This is previous-SHA evidence only, not acceptance of the following increment.

GkdVersionNameTest adds13 JVM cases for legacy/modern exact inclusion/exclusion, case/whitespace/Unicode/
empty literal preservation, whole-rule replacement (including {}), empty vs absent include, strict unknown
metadata, all contexts intersecting, v9 schema/order/downgrade refusal, invalid shadowed/null/mixed/pattern
fields, 100/101 &256/257 budgets, defensive JSON/paused backup, semantically uniform shared-group import
and runtime conflicts/tampering, normalized set signatures, 300 seeded independent set-oracle graphs,
and immutable code/name observation stamps. Existing v1–v8 and SDK-free fixtures retain expectations.

CascadeProbe appends7 actual fixture-window cases using the same production NodeEngine. Positive names
come from the actual installed fixture PackageInfo; unknown and post-admission name/code changes are
injected by its Environment, not claimed as real package upgrades. Strict samples=1 for hits/3 for misses,
one actual action/callback or zero, no unused permissive buffer, duplicate-storm no rearm/no new metadata
reads remain. Successful/update cases must reach the metadata revalidation; rejected name/unknown cases
must use admission metadata only. Existing three-pass/one-attempt/deadline/assertions unchanged. Both
production bridges read one PackageInfo for code and name; final v9 read precedes final config/authorization/
clock-only checks. No AIDL, new permission, extra events, polling, regex/model, coordinates or queued actions.

Four real app locales open/cancel a v9→v7→v6→v8 read-only shared rule detail, verify exact untranslated
version source and localized limitations, and assert private preferences/DNS unchanged. No configuration
write or signing attempt is made by these details. The increment needs current-SHA hosted compilation/
JVM/Lint/safety/source+manifest and API26/34/35 acceptance; old green results do not transfer.


Initial v9 run39e20ed /47491670478 compiled and ran the JVM tests, then failed one of13 new tests:
the reversed-wrapper fixture directly changed `wire.base.base` to `wire`, accidentally constructing
an in-memory JSONObject reference cycle. JSON serialization overflowed before schema validation;
that object cannot be represented by JSON input. The intended finite reversed-envelope case now
uses a detached copy of the inner object before wrapping the original wire. The same rejection
assertion and all production code/budgets remain; no device matrix ran for that SHA.

v9 corrected-fixture run a4d4ab1 /47491850322: build/JVM/Lint/core/source/merged-manifest
passed; API26 completed its full smoke script (22 PASS/0 FAIL). API35 reached v9 but
PackageManager could not see the non-launcher fixture on target35. The fixture now has
a MAIN/LAUNCHER intent matching the shipped app's existing narrow launcher query;
no production query/permission was expanded, and metadata is still read via PackageInfo.
API34 failed earlier in ordered scenario3. Its ledger showed a first pass at223ms
(cpu10.56ms/wall70.66ms) with zero authorization checks, then the only authorization
in pass2 at627ms. This proves there was no authorization in the first pass, not why it
refused. The strict one-sample assertion remains; there is no claimed timing/root-cause fix.

Review also found that appending raw name conditions to `expression()` would corrupt
execution of an explicitly persisted v9/v1 single-selector wrapper (normal v9 import is
compound). A separate read-only `description()` now includes the original name JSON;
`expression()` remains the original executable selector. A 14th JVM regression test
covers this supported wrapper, selector validation and separate version gating.
The next SHA still requires the full matrix; these failures are not erased by a later green.

Run2e4cf4d /47492747832 compiled and ran14 version JVM tests, with the new wrapper
regression fixture rejected before its assertions: simple import deliberately stays in
legacy SDK format when possible. The test now explicitly marks its detached base as
`gkd-reference-v1`, and checks reference=true/compound=false, instead of assuming that
using the compiler callback alone forces migration. Production schema rejection is
unchanged; the13 earlier tests passed, and the device matrix did not run for that SHA.

## Reference refusal checkpoints (next increment after a2e93bb)

The preceding a2e93bb /47493045834 run passed build/JVM/Lint/core and API26/34
(22 PASS/0 FAIL each), but API35 stopped at ordered scenario0: first pass had
zero authorizations, second pass one. This was not a proven post-hit rearm or
root-cause fix. Prior summaries are preserved; no release or merge followed.

Add a bounded phase/reason-only refusal callback to NodeEngine.Environment (default
no-op in both production engines). It is delivered after existing performance clock
samples and recycling, contains no package/rule/selector/node/exception/absolute time,
and is not saved/logged/uploaded. A pass keeps at most one immutable diagnostic,
cleared at reset/start/delivery; callback failure cannot replace safe refusal or
stop the existing schedule. Capture, selection, target checks and revalidation are
separate phases. Non-selector runtime failures remain INVALID_OR_STALE, with unknown
operation/time values; no exception strings or speculative causes are exposed.

Selector budget refusal keeps its original operation-first short circuit, strict
`elapsed > timeout`, original clock reads and budgets. Its exception additionally
carries the exact rejected operation count and, only when the existing time branch
sampled it, elapsed nanoseconds. Diagnostics do not re-read clocks, retain programs,
retry, warm up, change thread priority or recharge time/operations. The legacy find
path still discards incomplete matches; ordered/compound paths still throw and abort.

Five deterministic JVM tests check the original time observation/read count,
operation-first/no-invented-clock branch, exact deadline/zero time, final scalar/enum
payload fields, and legacy-vs-complete failure behavior. Existing real-tree input
rejection now also verifies three CAPTURE/INVALID_OR_STALE callbacks with unknown
timing while deliberately throwing from the observer, still with zero actions and
three original scans. The last-eight fixture ledger includes refusal summaries if
an ordered assertion fails. All previous strict assertions and production budgets
remain. This is diagnosis, not a claimed reliability fix; current-SHA CI required.

## v10 modern integer version-code applicability

Prior SHA5c990b5 /47505768722 passed build/JVM/Lint/core/source/manifest and
API26/34/35, each22 PASS/0 FAIL, including the new refusal observer exception isolation.
That run did not reproduce the historical ordered first-pass failure and is not a root-cause fix.
Its results do not validate the following v10 increment, which still needs current-SHA CI.

GkdVersionCodeTest adds14 JVM cases: inclusive bounds/include/exclude, empty-vs-absent/unknown/Int
limits/reversed intervals, whole matcher override/explicit clearing, shadowed invalid types/fields,
two layers/100-item budgets, explicit disabled v10 and SDK-free refusal, mixed-format rejection at
all layers and unchanged historical intersections/empty lists, code/name/activity/time conjunction,
defensive wire/paused backup, downgrade/nesting/legacy-context tampering, atomic sharing/runtime
signature conflicts and all-disabled v8 groups, signature set normalization,300 seeded independent
set/range oracle iterations and raw reference-v1 executable selector/display separation.

CascadeProbe adds9 actual fixture-window scenarios: whole rule clears an impossible group interval,
empty include, exclusion, unavailable metadata, inclusive single-code interval with name unavailable,
version change before action, input-bearing complete-tree refusal, installed code beyond Int range,
and conjunction with v9 name. Exact clicks, zero ordinary-tree buffer, strict first-hit-one/otherwise
three passes, fresh-metadata read counts and duplicate-event no-rearm/no-reread checks remain.
No fresh package or coordinate mock bypasses the real window/tree and action gates; metadata
loss/change/large-code observations are explicit environment injections, not real package upgrades.

Four actual app locales open/cancel a v10/v9/v7/v6/v8 read-only imported shared detail. They check
localized bounded-code disclosure and untranslated1234567/2345678, original names/selector,
with all private preferences/revision/DNS recovery unchanged. These are not complete human/OEM
translation, real-ad, power, Shizuku daemon or signing-upgrade acceptance.


Version-test source factories now copy the group before attaching the source rules array.
Previously reusing an invalid group as a rule-layer fixture could also copy the helper-added
`rules` key, making rejection pass for an unrelated unknown-field reason. Both name/code
factories are detached, and existing defensive-roundtrip cases assert no input-layer mutation.
No assertion is removed or weakened, and no production code changes in this follow-up.
The first v10 run1bba023 /47571694863 is preserved independently; its result must not
be substituted for the follow-up SHA with these stricter fixtures.

## Complete-tree refusal detail and version-scene ledgers

Prior latest SHA dce305f /47571774458 passed build/JVM/Lint/core/source/manifest and
API26/34/35 (each22 PASS/0 FAIL). Its stricter detached test factories did not change
production code. Preserve the preceding1bba023 /47571694863 failure: API26/34 passed,
API35 stopped in modern-code scene0 after one correct action but two scan samples.
The two scan CPU observations were0.6003/2.199546ms and wall56.563346/162.193691ms.
That scene had no per-pass ledger, so it does not show which pass attempted the action,
which guard refused, or establish that a deadline was exceeded inside the capture.
A later green is not a root-cause fix and does not erase that failure.

This increment keeps the exact complete-tree check order and three source clock-read
sites (origin, loop checkpoint, final checkpoint). Existing `elapsed>120` guards now
attach only that original elapsed-ms observation to a typed TIME refusal; editable/
password/inputType rejects have typed INPUT with unknown time. No successful capture
gets another clock read, no check moves after live-node access, no refresh/child call
is added, and partial nodes are still discarded/recycled. Capture300-node/32-depth/
120ms, selector10ms, outer250ms, scan scheduling and action gates are unchanged.
Other invalid/stale capture failures remain generic, not guessed to be TIME or INPUT.

ReferenceCaptureFailure has only final enum/scalar declared payload fields and a fixed
message; the engine copies those values to its existing anonymous post-performance
callback, not the exception/cause/stack/nodes/rule/package. Conversion to nanoseconds
is overflow-safe, with unknown=-1. Five JVM tests check exact supplied observation,
unknown input timing, conversion boundaries, fixed messages/observation independence
and final enum/scalar field shape. They test payload construction, not Android Binder
failure or the live deadline condition. Actual input-tree rejection checks now require
TREE_INPUT instead of generic INVALID_OR_STALE while retaining three callbacks,
unknown timing, zero actions, three scans and a deliberately throwing observer.

The existing fixture-only last-eight ledger is now reset/enabled separately for each
v9 name/v10 code scene, as well as ordered scenes. It adds metadata-read counts to the
existing post-clock CPU/wall/root/auth/outcome counts and refusal phase/reason. Failed
action-count or sample-count assertions include it. It does not read a tree or change
permissions, budgets, priority, prewarming, retries or strict one/three-pass expectations.
All prior tests remain. This closes an evidence gap, not a claimed reliability fix;
current-SHA full JVM/Android matrix remains required.

### Observed refusal and checkpoint-only observer optimization

Diagnostic run6c99398 /47578499323 compiled, passed JVM/Lint/core and reached a real API35
ordered-scene4 failure (check145858980873). Original first-pass ledger: elapsed413ms,
CPU9.925922ms/wall187.619031ms, zero authorization checks; refusal was specifically
REVALIDATE_SELECT/SELECTOR_TIME at operation20, original elapsed20429020ns. Second pass
elapsed705ms, CPU4.813685ms/wall20.848659ms, one authorization check. This establishes that
THIS first pass aborted the action-precheck selector before authorization; it is not evidence of
a post-hit follow-up, capture timeout, or proof of a particular GC/OS scheduling cause. The run
must remain a failure. Other historical cases without ledgers remain unknown.

Inspection found discarded explanation work: each budget-only observer event was constructing
SelectorEvaluation and rendering expression text just to call tick(). A local GPL adaptation now
routes the same ten guarded event sites through inline recordOrCheckpoint. Default observers
still get the same detailed objects. Only the immutable-tree budget observer opts into checkpoint
mode, with the same tick and original operation/time checks; operands and node reads occur at
the same sites. No event checkpoints are deleted, no tracing is disabled to bypass budgets, and
no tree/query/action budget, timer, retry, priority or warm-up is added. Matching logic, observer
enabled guards and all original upstream tests stay intact. Original/local hashes are recorded.

Seven new local JVM tests cover skipped event factories, unchanged default event identity,
18 selector cases with fast mode on/off, every tested read/event budget cutoff1..80 (1440 pairs),
initially disabled/self-disabling observers,120 seeded trees, and fail-closed missing handlers.
Detailed-vs-checkpoint tests compare target identities, exact adapter-read/checkpoint order,
checkpoint counts and where a charged budget aborts. Existing deterministic original-clock tests
still apply. These are semantic/operation-work checks, not measured speedup or proof that arbitrary
scheduler stalls can no longer exceed10ms. Current-SHA Android26/34/35 CI remains required.


Optimization run8ecd1d4 /47579449995 compiled the selector/app and ran114 selector tests;
one new seeded fixture failed syntax validation because selector-level `||` requires
parenthesized selector operands. It is now `([text='Skip']) || ([clickable=false])`.
The remaining113 selector tests passed, including the other six new observer cases and
all original upstream tests. No matcher logic, budget or assertion changed in this fix;
app unit/remaining build gates and the device matrix were not completed for that SHA.

### v11 version-name pattern increment

Ten new GkdVersionPatternTest JVM cases cover full-string vs substring, include/exclude intersection,
whole matcher override/clear, empty pattern/name, case and Unicode, unknown/oversized input, strict
v11 import and old v9 rejection, invalid/unsupported/shadowed patterns, brace/program expansion
limits, nested quantifier adversarial input (semantic test, not timing claim), v10/v11/v7/v6 roundtrip,
backup pause and defensive copies, malformed/downgrade markers, shared signature conflicts and
300 seeded literal/wildcard cases against an independent prefix/equality oracle. Existing v9 tests
now assert historical-schema pattern rejection directly; extended imports may newly select v11.

CascadeProbe adds8 independent settled fixture windows for group pattern overridden by{}, empty
include, exclusion, injected unknown metadata, installed-name pattern hit, metadata change before
authorization, mixed input tree, and definite pattern miss. Retains hit1/miss3 sample counts, exact
click counts, final metadata reread, zero unused main buffer and duplicate-event no-rearm assertions.
The bounded anonymous ledger is reset for each scene. These are synthetic rules on real window
nodes, not a claim about actual third-party ads or installed package upgrade acceptance.

Four locale runs open both original exact v9 and bounded-pattern v11 sharing details, preserve raw
pattern/name/code metadata and verify all preferences and PrivateDNS journal unchanged. Read-only
schema disclosure is not automation authority. New app core compile dependency is the same pinned
RE2/J1.8 already distributed by selector; scripts/check_core.sh now requires RE2J_JAR alongside
JSON_JAR, with both discovered from the hosted Gradle cache. No download occurs in user APKs.

Previous21ee609 /47579750582 remains FAILURE despite all JVM/build gates and CascadeProbe
passing26/34/35. API26check145864096525 passed; API35check145863845802 component preview
TIME wall165025728ns/threadCPU8216435ns/refused elapsed164928806ns/gap58974962ns/charged50546/
requested64. API34check145864429731 component preview TIME wall154340998ns/threadCPU7795676ns/
refused elapsed154204132ns/gap65788305ns/charged42886/requested64. Original150ms budget and
strict assertions retained; this pattern increment is not a fix for those failures or evidence of
GC/OS scheduling causation. No identical-SHA rerun to hide prior results.


First v11 run28aaf46 /47608857757 failed at app test compilation: the new sharing fixture
incorrectly named the existing GkdSharing.Runtime API as Session. Production app and selector
compiled and selector tests passed; app unit tests and device matrix did not run. The correction
only uses the actual existing Runtime test API, with all assertions and runtime logic unchanged.


Second v11 runc4dd2aa /47609055341 reached app/instrumentation compilation; the v11 fixture
loop accidentally redeclared the existing installed/fixtureVersion locals copied from v9.
Removed only those duplicate declarations: v11 now reuses the original installed PackageInfo
observation as intended. Build annotations identify CascadeProbe348/349. The oversized check
summary omitted the build error; preserved annotations supplied the actual evidence. No budget,
production behavior, assertions or scenario count changed; devices were not run for that SHA.

### Scoped confirmed L1 hints (not visual memory)

ScopedMemoTest adds10 JVM cases for independent code/name/origin/dimensions/package/activity/source
constraints, null vs empty metadata, exact resolved label/source/ID, legacy-v1 isolation, explicit-v2
roundtrip/detachment and 2% geometry, malformed types/bounds/downgrade, origin/source validation,
reset-generation late-publication refusal, bounded32-entry recency/deduplication/list isolation,
and inability to authorize disabled rules or non-skip labels. The historical CascadeTest cases
remain unchanged. New serialization is a test/data shape only; there is no production persistence.

MemoProbe runs after the existing full CascadeProbe with an independent NodeEngine/local Config,
real accessibility fixture windows, explicitly injected package metadata and organically confirmed
hints (no injected cache or synthetic success). Thirteen settled foreground round-trips: first learning,
exact reuse, changed safe label at sameID, same-code changed version name, text→description, exact
description reuse, disabled rules, unknown-name+reset-on-outcome, post-reset lookup, version-name change at confirmation plus next lookup, and reset-on-confirmed-known-name plus next lookup. Hit scenes
retain exactly1 scan/1 action/2 disappearance observations; no-rule scene retains3 scans/0 actions.
Only exact reuse scenes may report memoHits. Confirmed known-name scenes read metadata once at
admission and once after confirmation; unknown-name does not create a pending hint. Repeated
window events do not rearm or reread, except reset-on-outcome deliberately receives no duplicate
admission. No metrics claim about actual battery/ads or upstream Binder CPU is made.

The new confirmation-time metadata lookup is outside existing scan performance samples. This is
explicitly not a claim to have measured total work; caller callbacks and remote Binder CPU remain
outside that metric. Original150/600/1500ms scheduling, selector/tree/component budgets, final
click authorization and all previous strict tests remain. Historical component/selectorTIME
failures remain unresolved; a green scope run cannot retrospectively repair them.


First scoped run7e4101c /47611914083: build/JVM (including10 new cases)/Lint/core/source/
manifest passed. API26check145965512715 and API34check145965690500 completed the original
CascadeProbe and reached newMemoProbe scene2, but the alternate Latin-label scene had3 scans/
0memoHits instead of1. The theme can transform Button text to all caps whereas native rules
intentionally match exact literals; the test fixture now explicitly disables allCaps only for
its memoAlternateLabel mode and verifies the real accessibility literal/source before scanning.
Production case sensitivity, rules, budgets and assertions are unchanged; this is not an inferred
selector deadline. Scene0 natural learning and scene1 exact reuse passed on26/34 before failure.

API35check145964470597 failed earlier in the real screenshot probe: "Actual captured components
did not finish". That assertion conflates null admission with missing callback; no component result/
checkpoint was available. Do NOT relabel it TIME or claim an OS/GC/queue cause. Cascade/Memo/DNS/
locale did not run there. Failure is retained; fixture correction is not a fix for that worker issue.


### Independent once-only emulator probes; any failure still fails the suite

Prior52bf5d8 /47612756831: build/JVM/Lint/core/source/manifest passed; API26check145968814734
and API34check145970157006 each22PASS0FAIL, including all13 new MemoProbe scenes. API35
check145968057327 FAILED in original modern-code scene4 before MemoProbe: samples2 instead
of1, first pass REVALIDATE_SELECT/SELECTOR_TIME operations1/original elapsed24288666ns,
CPU3740407ns/wall63680666ns/auth0; second CPU2299539ns/wall10977612ns/auth1. This did not
validate new hints on35. That failure and the earlier no-component-callback observation remain
unresolved; no unchanged-SHA rerun or budget/assertion relaxation is being used as a fix.

The emulator suite now has12 independently invoked instrumentation processes: capture, original
cascade, scoped memo, PrivateDNS, locales and the same7 layout cases. Original order is retained;
memo has its own invocation AFTER cascade, not a warm-up or a rerun. A failed probe/transport
cannot be misreported as a miss or stop collecting later stage evidence. Each stage is attempted
at most once. APK installation remains fail-fast. Existing20-minute matrix job cap, all production
budgets, assertions,77 layout images and signing/release gates remain. If the device is dead or
the outer job expires, later probes may still be unavailable; incomplete is failure, not a pass.

scripts/emulator_suite.py records transport exit, watchdog flag and marker/FAIL result per stage;
configuration/pull/cleanup failures also fail the suite. Runner watchdogs (180s capture/memo/DNS/
layout,420s cascade,300s locale) are process escape hatches, NOT recognition deadlines or retries.
A watchdog kills only that test app process on the emulator before attempting the next stage.
The same final font/animation/window reset runs even on failure, with an outer shell fallback.
The screenshot artifact directory and old execution manifest are invalidated before they could
stand in for the current run; screenshot count must still be exactly77 and pull must succeed.

The reporter now requires exact12 unique stage statuses, all successful transport/no watchdog,
all original marker/no-FAIL logs plus independent memo log, complete successful manifest, no
setup/cleanup failure and77-image count. Partial or malformed manifests fail closed. Original
failed-stage snippets are retained ahead of later logs so continuing tests cannot hide refusals
behind the check-summary size limit. The same stricter builder applies to debug and signed test
candidates; full CI must still pass before publishing. Historical reports are not rewritten.

check_emulator_suite.py executes the actual runner with an injected fake ADB and actual reporter:
360 offline assertions exercise every stage failure, transport nonzero even with a PASS marker,
watchdog, absent marker, later-stage execution exactly once, cleanup/config/pull failure,76/78
images, stale evidence, missing/malformed/duplicate/incomplete manifests, actual subprocess timeout
and unavailable ADB, unknown API, and standalone memo admission. These tests never touch a
real device, signing material, user config, network or GitHub. check_test_release.py also requires
the independent memo log and execution manifest (130 prerelease-policy assertions).

The original screenshot component completion assertion still waits5s once and stays strict. Its
failure message now distinguishes whether a Future was admitted, is done or cancelled. It does
not sample a new recognition clock, retry, convert failure to success, or infer TIME/GC/queue
causes from an absent result. Production LearningVisual and thread/budget settings are unchanged.


### v12 bounded app-rule Activity prefix scope (pending hosted verification)

Prior independent-suite commit d20e9d35c8defa57de4537dc1c945b89eccda441 passed run47732726705,
attempt1: build146345577172; API26job146346556154/check146349499042;
API34job146346556090/check146352035468; API35job146346556109/check146350627164.
Each actual manifest had12 unique successful stages,77 images,complete/passed true, no setup
failure or watchdog. All13 memo scenes actually ran on all three APIs. This does not resolve
the historical selector/component timing failures above, and is not evidence for this new v12 code.

New imports made WITH the reference validator and Activity fields now use explicit outer
`gkd-reference-v12`, with original `[group, rule]` Activity layers and a canonical reference base.
Pinned upstream301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d `rule/AppRule.kt` and
`rule/RuleScopePolicy.kt` establish literal startsWith after leading-dot package expansion and
independent rule-over-group inclusion and exclusion. Empty arrays override that field to empty;
empty includes are unrestricted, exclusions still win. This is not a regex or exact class lookup.
Both raw layers are validated even if shadowed: maximum100 strings/list,250 characters/prefix,
ASCII Java-style name segments (optional leading/trailing dot); malformed/null/foreign fields
refuse. Unsupported app-layer Activity conditions refuse the reference import rather than vanish.

Intentional limits: unknown Activity REFUSES, unlike upstream allowance. Only fully qualified
names starting with the foreground package plus a dot are usable; app Activities implemented in
external Java namespaces therefore refuse. Activity names come from accepted current-window
STATE events, not authoritative top-task lookup. A same-window WINDOWS event retains a known
name; unknown STATE or another window clears it BEFORE dedup, so a pending pass cannot reuse
an old window/name. Reset clears the observation. Legacy currentActivity-based behavior is not
changed. No event-driven observation can prove the Activity has not changed without an event;
this is explicitly not full upstream Activity context/scheduler support.

All four reference context checks conjunct the new scope, existing versions and10-second window;
full tree recapture/selector, sensitive-node, config/revision, consent/lock and final authorization
checks remain. Shared members must have identical effective raw prefix sets at import AND runtime
(conservative: equivalent relative/full prefixes can still differ). Old stored v1-v11 formats and
SDK-free/no-reference import keep original exact/intersection behavior, with no silent migration.
Unknown/malformed/nested/misordered/mixed legacy wrappers refuse. Backup retains original source
conditions and remains paused. Read-only Chinese/English/Japanese details disclose these limits;
the original Activity source strings are not translated.

GkdActivityScopeTest adds13 JVM cases including400 seeded independent fieldwise oracle scenes,
budgets, shadowed invalids, legacy behavior, wrappers, backup, sharing and observation revocation.
Independent ActivityScopeProbe adds10 real-node scenes: group replacement, inherited exclusion,
empty inclusion, empty exclusion, dedup-time unknown STATE revocation, same-window WINDOWS
retention, WINDOWS-only unknown, nonmatching prefix, final authorization refusal, and sensitive
editable tree refusal. These inject event names: not OEM/top-task validation. Existing CascadeProbe
assertions and all production deadlines remain unchanged. The locale probe also checks source
metadata and localized v12 detail without editing or enabling imported rules.

The once-only runner/reporter now require13 unique stages including `activity-scope` (120-second
process watchdog, NOT recognition budget);77 screenshots remain unchanged. All previous stages
still run once even when another fails. Offline injected-runner/reporter checks now385 assertions;
prerelease policy/negative evidence checks136. All13 source/policy scripts, Java syntax parsing,
shell syntax and diff checks passed locally; no local JDK/SDK exists. JVM/build/lint/device results
for this change remain pending until hosted CI completes. No merge or release is justified yet.


### v13 bounded same-group preKeys (hosted verification pending for this increment)

Previous e2393d7f8fcec6dd65491096b5d8c337380b9b3c passed run47739705321 attempt1:
build146367837100; API26job146368694920/check146371940746,
API34job146368694997/check146374782185, API35job146368694894/check146373696166.
Each actual manifest had13 unique successful stages,77 images,complete/passed true, no setup
failure/watchdog. Those results establish v12 Activity scope only, not this new v13 increment,
and do not prove that any historical selector/component timeout or absent callback was fixed.

Pinned GKD301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d ResolvedRule.bindGroupRules/status,
RuleExecutionParameters and RuleRuntime establish: preKeys belongs to the rule, resolves in its
scope, and ANY resolved prerequisite must be the LAST triggered rule identity. It is not a set
of all historical matches or an all-parents requirement. RuleQuery calls completed only when
result.result is true; AndroidMatchHost commits rule.trigger while holding current-page guards.
The local implementation uses platform ACTION_CLICK acceptance, not selector hit/attempt or
later disappearance confirmation; no upstream source files are copied or license inventory changed.

Explicit outer `gkd-reference-v13` preserves a validated prerequisite table with a fresh UUID,
member key and original scalar/list preKeys. Only reference imports with a rule preKeys field enter
this atomic path:1..32 uniquely keyed rules, <=32 preKeys entries BEFORE deduplication, signed
Int keys, every reference present. [] is a root. Group/app preKeys, scopeKeys/cross-group/global
references, unsupported members/selectors/actions, dangling keys (even if upstream would silently
resolve none), duplicates, unkeyed members or capacity overflow refuse the entire group. Cycles/
self-dependencies are retained but never invent an initial trigger; an all-cyclic graph stays blocked.
The existing diagnostic category for invalid atomic graphs is reused. Old stored formats are not
migrated; no-reference imports keep their old per-rule conservative refusal.

A private serialized Runtime requires complete enabled membership and identical graph signatures,
uses Rule identity rather than a user-editable rule ID, isolates package+UUID groups, and remembers
only the latest accepted rule. Missing/disabled/duplicate/conflicting membership blocks even roots.
Unrelated accepted native/video/pause/Back actions invalidate the trigger. Different context,
unknown Activity, app/reset/config revision clear it; same-window duplicate admission cannot
preserve a revoked trigger. No trigger is saved to config/backup/IPC, no node is retained, and no
new clock, network, permission or persistence is introduced. Event-based Activity observation is
still not authoritative top-task lookup; there is no upstream current-page lock emulation claim.

Prerequisites are checked before snapshot, before rule evaluation, during final full-tree checking
and in the final clock/authorization-ready gate. Existing timing/sharing/version/Activity/order/
query wrappers remain conjuncts; v5/v8 shared-count/CD semantics do not become prerequisite edges.
Prerequisites alone may have different applicability; any shared counters still require existing
uniform Activity/version conditions. No state is advanced on rejected/throwing platform actions.

IMPORTANT: the independent ONE-ATTEMPT PER FOREGROUND SESSION CAP IS UNCHANGED, including failed
actions. This does NOT implement automatic multi-action chains or full upstream preKeys scheduling.
A root can run; a dependent cannot bypass the cap after it. Reset/context change cannot carry a
trigger into a fresh session. The positive graph transition algorithm is JVM-tested, but there is
no production multi-click-chain acceptance claim. Full GKD scheduler/global/cross-group/action
support remains unfinished. Chinese/English/Japanese read-only details explicitly disclose this.

GkdPrerequisitesTest adds13 JVM cases including80 seeded graphs/6400 transition steps against an
independent last-trigger oracle, scalar/list/empty/OR/cycle semantics, budgets, malformed source/
wire, complete enabled identity graph, package/scope/config isolation, backup, all wrapper layers
and shared counters. Existing two shared-graph negative fixtures now use dangling preKeys99 rather
than newly supported valid preKeys0; their atomic rejection/count assertions remain unchanged.
The report-localization fixture uses still-unsupported scopeKeys instead of preKeys to retain its
original unknown-field category. Unkeyed prerequisite/unsupported scheduler tests remain strict.

Independent PrerequisitesProbe adds8 real-node scenes: matching child with absent root is blocked;
higher-priority child cannot preempt root and cannot chain after root acceptance (distinct counters);
disabled root; missing root; explicit [] root; cycles; final authorization refusal; sensitive input
tree refusal. No trigger is injected to fake a real-node chain. Existing locale probe also verifies
localized v13 detail and original preKeys in a combined source-order sharing/Activity/version fixture.

Runner/reporter now require14 unique once-only stages, including prerequisites (120s process
watchdog, NOT a recognition budget).77 layout screenshots, original20-minute matrix limit and
all production/assertion budgets are unchanged.410 injected runner/reporter assertions and142
prerelease policy/negative-evidence assertions pass locally, as do all13 source/policy scripts,
Java syntax-only parsing, shell syntax and diff checks. There is no local JDK/SDK; hosted JVM,
build/lint and API26/34/35 evidence for this new increment is pending. No merge/release yet.


## Advanced-mode regression under development

AdvancedSessionTest adds 8 JVM cases for confirmation/spacing, terminal contexts/time/expiry,
identity scope, three-attempt ceiling, configuration/import safety and continuation work elision.
AdvancedProbe uses an actual fixture whose first button disappears and exposes a distinct second,
then third button. Twelve independent scenes cover the default one-attempt cap, real three-step
chain, unchanged target (no confirmation), authorization refusal, pause, allowlist, installed
version change, unknown Activity, missing graph member, explicit advanced revocation, reset and
native-rule isolation. Each checks actual per-target counters and sends 100 duplicate events to
check that consumed/aborted chains cannot rearm. No synthetic trigger injects a successful chain.

LocaleProbe exercises advanced disclosure, cancel/second confirmation, policy-filtered selection,
master pause and allowlist revocation in all three app languages; external import clears advanced
authorization. Runner/reporter require 15 unique completed stages, adding the 180s advanced process
watchdog (not a recognition budget), with the same 77 screenshots. Added source checks supplement,
never replace, JVM compilation and emulator behavior. At writing this implementation has not yet
passed hosted build or emulator validation; do not use this paragraph as acceptance evidence.


First advanced CI run a71ef73 / 47840894094 failed one new JVM expectation: the fixture queried
1650ms before completing at530ms, correctly triggering the monotonic-clock refusal. The fixture
now checks the waiting state at500ms before530ms completion; production rollback refusal is not
relaxed. Review also bound AdvancedSession to original foregroundSince (metadata IPC cannot extend
the10s deadline). ba51631 / 47841957907 has passed JVM/lint/APK compilation as of the latest observed
step and is still running core/emulator checks; this is not full CI acceptance. Subsequent import
regression explicitly seeds advanced authorization, requires cancellation to preserve it, and
requires successful external subscription append to revoke it as well as pause the master switch.

### Latest actual result: ca71c5f / 47843915474 attempt1 — FAILURE

Do not inherit the two preceding all-green results as current acceptance. Current source
`ca71c5f0d3daa48f12eb2ef4b86cebd29a6d00b0` compiled and passed JVM/lint/core/source checks.
API26 check146723663986 and API34 check146727949138 passed all15 stages/77 screenshots.
API35 check146726256694 completed all15 stages/77 screenshots but **failed locales**. The
advanced-chain stage passed on all3 APIs. Setup/pull/watchdogs were not the failure.

The strict existing component preview refused at THRESHOLD: wall150249187ns, threadCpu4254923ns,
REFUSED_CHECK observedElapsed150124857ns, gapSinceAccepted61660039ns, chargedOps8002/requested64.
CPU vs wall and the last interval do not establish a scheduler, GC or pixel-read root cause.
No budget/priority/prewarming/retry/assertion change is made; TIME stays incomplete and the
matrix failure is retained. Test/release publication was skipped. No merge or stable release.
Machine-readable evidence is in `docs/evidence/advanced-ca71c5f-ci.json`. These result notes are
left as local evidence updates rather than triggering another unchanged-code CI run.

Prior ba51631 / 47841957907 and 1ee6437 / 47842560705 both actually passed all3 APIs, each15
unique stages/77 screenshots. The latter includes the external-subscription import revocation
and canceled-selection tests. This is useful history, not evidence that the intermittent TIME
issue has been fixed or that the latest HEAD is green. Full GKD/automatic L3–L6/physical OEM,
power, reward/Back and formal-signature upgrade acceptance remain unfinished.


### Follow-up implementation: bounded component pixel read batching (validation pending)

Replaced only the component worker pixel adapter with RoiPixelBuffer: whole selected ROI read when
height<=64 and area<=16384, otherwise the old single-row strategy. The strict150x60 fixture must
now prove exactly1 source read and9000 buffered pixels, while retaining exact64x60/1dark/1light/
3840foreground/1920largest and success under the same150ms/1M budget. Budget starts before adapter
construction; no read is pre-paid outside its deadline. Sample-row y division is hoisted out of x
without changing samples or any budget charge/check. Generation/cancel/late callback diagnostics
are still cleared.15 new JVM cases include100 seeded source equivalence scenes and fake-clock
native-read deadline refusal. New source guards are supplemental, not compilation evidence.
The ca71c5f failure above is retained. This is a real read-path change, not an unchanged rerun or
an assertion/timeout relaxation; reduced native crossings are not proof of a scheduling/GC root
cause. Await the new commit's actual full matrix before drawing a regression conclusion.


Budget-accounting follow-up: the adapter now requires the SAME caller-owned RoiTemplate.Budget,
precharges the actual native transferred pixel count and ticks once immediately after the read.
This is stricter than charging only logical sampled pixels: a low remaining allowance cannot copy
a whole small ROI uncharged. Native read time/interruption is checked before returning any cached
pixel, with no new deadline. Unit cases assert exact old kernel charges plus transferred pixels /
post-read checks, no copy when precharge fails, and no partial result when the post-read check fails.
This accounts for the implementation's changed read granularity rather than relaxing any budget.

### Follow-up evidence: read batching is not a complete TIME root-cause fix

9c7f41b /47959336257 attempt1 built successfully (14 new reader JVM cases), but API34/35 still
failed cascade/locales; API26 passed. API35 strict component SAMPLE TIME reported wall211936054ns,
CPU4706298ns, gap145439874ns, sourceReads1/bufferedPixels9000. API34 COMPONENTS TIME reported
wall175994774ns/CPU11022417ns/gap156002835ns, also sourceReads1. This rules out claiming that merely
reducing repeated getPixels calls eliminates all pauses. API35 cascade also refused TREE_TIME;
API34 cascade refused SELECTOR_TIME. No assertions/budgets were changed or these failures rerun away.

c65a01e /47959813379 attempt1 built successfully (15 reader JVM cases); API26/34 passed all stages,
API35 failed cascade: reset fixture observed2 passes instead of the strict expected1, first-pass
wall281058544ns/CPU1135724ns. The exact strict assertion remains. The API35 component/locale stage
passed with the1-read9000-pixel invariant and chargedOps62748 (53747 logical plus9000 transfer+1
post-read check). That particular component success is not a whole-matrix or root-cause pass.

Next diagnostic adds Debug-only bounded reads of /proc/thread-self/schedstat and ART process GC
counters around component work. Seven nonnegative numeric deltas only, no PID/TID/name/content or
absolute clocks. Counter resets/unavailable fields stay unknown(-1);7 JVM cases cover arithmetic,
unknowns, schema and labels. Initial observer overhead is INSIDE the unchanged recognition deadline
and may itself perturb the debug workload; do not use these brackets as exact kernel-phase timing
or proof that all process GC time paused this worker. The release source-set implementation is a
no-op. No new permission, sampler thread, disk output, priority, warmup, retry or result exception.
Generation/cancel/late callback clearing still applies; no new retention in128-ring or engines.

### 36347ca：运行时诊断矩阵失败与任务接纳衔接

[47962750607 / attempt1](https://github.com/wuliao00/ad-killer/actions/runs/47962750607)
的 build/API26/API35通过，API34失败；不是完整矩阵通过。匿名数值证据见
[evidence/component-runtime-36347ca-ci.json](evidence/component-runtime-36347ca-ci.json)。
API34 learning-capture 为 `admitted=false workerDone=false workerCancelled=false`，
尚未进入组件任务，不能解释为组件 TIME；其后的11条独立预览组件日志全部完成。
API35真实截图组件完成，另有11条预览组件完成。其中一条预览墙钟120407350ns、
线程CPU6296295ns、debug scheduler queue-wait109210875ns，过程GC变化为0；这些
非精确对齐括号支持该条存在调度等待，但不证明历史 TIME 的原因，更不表示已修复。
REST summary 中重复打印的 INFO 行仅去重保存一次，不能当作独立重复实验或P95基准。

源码核对发现真实截图 fixture 在 worker 内的 callback 发出 latch 后，立即提交下一项任务。
回调返回、FutureTask完成、worker执行完afterExecute并回到SynchronousQueue等待是不同时间点。
零队列/最多2线程的executor允许在前两项仍返回时拒绝新工作；不能因此改成排队或UI线程执行。
新增纯JVM `DirectHandoffTest` 用两个显式阻塞的afterExecute，确定性验证“两个callback已发出且
future已done，第三项仍应拒绝”的契约；这是独立并发测试，不是预热真实内核。

fixture现额外等待每个已接纳任务future完成，并仅检查该测试自己观察到的worker是否已进入
SynchronousQueue的WAITING/TIMED_WAITING（或已按原空闲策略退出），再提交下一项独立操作。
最多5秒的同步等待失败仍终止测试；不重提图像任务、不增加计算预算、不改变正式线程池/队列/
优先级、不添加预热。线程引用/栈只在测试本地用于同步，不输出或保留线程身份/栈内容。
原实际截图、完整组件报告、150ms/1M预算、取消不回调、精确统计和零点击断言仍保留。
这修正的是fixture对无队列接纳条件的假设；当前SHA仍须完整矩阵验证，历史TIME依旧未关闭。

### 095698e 组件采样时钟等价合并（待当前 SHA 完整矩阵）

[095698e / 48293035017](evidence/component-time-095698e-ci.json) 的 build、JVM/Lint、
清单/源码门及 API26/34/36 模拟器均通过；API35 唯一失败阶段为 `locales`，严格组件探针在
`COMPONENTS` 返回真实 `TIME`：wall170158664ns、线程CPU10890929ns、
debug调度队列等待157538298ns、7个scheduling slices、GC计数变化0。线程CPU远小于wall，
但调度等待不是合法的`TIME`成功，不能杜撰host/kernel/GC根因，也不能用其余API或历史绿结果冲销。

据此只做等价收敛：组件采样阶段原先每行在行首和行尾各调用一次`tick(width)`，两次计费相同。
现在合并为行首一次`tick(2*width)`，逻辑操作总量、行级截止观察、结果和拒绝语义不变，采样阶段
时钟读取减半；阈值阶段仍按行检查，组件连通域仍按run计费。未提高150ms、未增加1M操作量、
未重试、未预热、未改线程池/队列/优先级，也未把`TIME`当作完成。
新增JVM回归断言4×2双极性fixture的时钟读取为23次、计费111，防止等价优化漂移。
此提交尚未完成当前SHA完整矩阵，历史组件/selector TIME根因仍未关闭；矩阵全绿前不合并、不发布稳定版。

### Release 编译门修正后的首次结果

`72d7f4e923c6f3820c121a62601681f2de788f0e` 的
[47964600816](https://github.com/wuliao00/ad-killer/actions/runs/47964600816) build已通过，
包括Debug/Release单测和Lint、Release专属Java编译，以及assembleRelease、bundleRelease、
packageRelease三个缺签名负向检查。其设备矩阵需单独看最终结论；不能把此build结果套用到
后续fixture同步改动，也不等于签名APK或真机验收。

### 1482adb 当前代码首次完整矩阵通过（不是全部功能验收）

已核对 `1482adb285143ec435d378a1ab11a0cb8d65ef71` 的
[47965627416 / attempt1](https://github.com/wuliao00/ad-killer/actions/runs/47965627416)
**SUCCESS**，匿名证据保存于
[evidence/capture-handoff-1482adb-ci.json](evidence/capture-handoff-1482adb-ci.json)。
这些结果对应此代码SHA；本记录及证据在运行结束后补充，不倒称已被同一运行构建。

- build job147138632844成功：Debug/Release JVM（含新增DirectHandoff契约、3项Release no-op）、
  两变体Lint、Release专属Java编译、Debug/test APK、三个发布任务缺签名负例、SDK-free和清单/源码门。
- API26 check147144853017、API34 check147146650694、API35 check147147237087全成功。
  分别解析REST check内实际manifest：15个唯一阶段全passed/exitCode0/timedOut=false，complete/passed=true，
  setupFailures为空，screenshotPullPassed=true，每API77张截图；共231图，无缺失阶段或运输/watchdog失败。
- API34真实截图组件COMPLETE，wall5761813ns/CPU5645390ns；API35COMPLETE，
  wall26562838ns/CPU12425835ns。两者均为高ROI逐行回退（64次读取、289像素缓冲），
  不能冒称该真实截图测试走了150×60的一次bulk路径；另一个合成预览场景独立断言bulk读取1次/9000像素。
- 此前72d7f4e/47964600816也最终全矩阵成功，证明接纳拒绝并非每次必现；不能因后一次绿色
  就断言同步改动已查明所有历史失败或证明长期稳定。原36347ca admission拒绝及更早TIME证据保留。
- 未提高预算、重试图像任务或将TIME当完成；未改正式线程池、事件源、授权、坐标或动作策略。
  签名与发布作业跳过，PR仍OPEN/unmerged；完整GKD、自动L3–L6、真实Shizuku/OEM、广告精度、
  功耗、人工多语言和正式签名升级仍未验收，不能发布为完整稳定版。

### Android 离线单行识别增量与确切SHA回归

新增OcrLineTest的12项JVM：精确BGR/零填充、带偏移像素中心bilinear独立oracle、两行读取上限、
比例/尺寸/边界拒绝、透明/撤销/中断、CTC重复/blank/补充平面字符/空行/无效概率/形状/字典与取消。
IdleModelGateTest的5项覆盖60秒精确边界、忙时拒绝、陈旧timer、closing、回退/负时钟和非法finish。
`check_ocr.py`离线篡改wheel/权重/声明/许可并确认不发布资产，补充无sink/无动作/CPU2/闲置/手动入口source guards。
这些离线通过均不证明Android推理通过。

learning-capture阶段末尾新增OcrProbe（原180s进程watchdog及15阶段/77图要求不变）：
首次显式调用前模型不存在，坏/撤销输入不加载；真实ONNX/系统字体自绘Skip ad、跳过广告、スキップ、
Install、领取奖励逐条严格核对，首轮冷加载和后续复用。API34/35实际打开私有预览，选中/忙时按钮门、
识别文字、切候选清除、原配置/规则不变。最后真实单调时钟等待60秒idle关闭，不注入时钟、不缩短测试过期、
不调用unload测试钩子或预热。报告区分load/inference/recognition wall相对耗时；不记录真实页面。
这是自绘单行执行/预处理/生命周期回归，不是L4/L5模型、真实广告准确率、native可硬中断或手机功耗验证。


idle释放probe会在原75秒观察窗内等待IDLE→CLOSING→ABSENT，不能将一次采样碰到正常的native close中间态
立即误判为释放失败；CLOSE_FAILED/BUSY仍失败，没有延长窗口或再次识别/加载/调用释放钩子。
此同步修正来自源码审查，不伪称先前设备已观察到该失败。

新增运行时第三方声明/权重归属两个菜单项也使用三语资源；locale场景读取实际adapter逐语言检查二者，
不依赖菜单滚动位置。OCR披露明确系统挂起可能延后60秒idle回调；不改变60秒策略或添加唤醒锁。


ORT CPU arena与memory-pattern缓存显式关闭；只保留session/权重/字典/options，而不是为速度缓存图像派生
中间缓冲。该隐私配置改动必须重新跑真实JNI/三API矩阵，不沿用此前addCPU(true)的延迟或释放证据。
不承诺native/JVM/OS已回收内存的字节安全擦除；本地模型不是隔离不可信代码或物理内存取证的安全边界。


#### 已获取的原生结果与保留失败

- [7c970e5 / 47972625040](evidence/ocr-android-7c970e5-ci.json)：历史全矩阵SUCCESS，arena开启。
- [e6f8649 / 47973436239](evidence/ocr-android-e6f8649-ci.json)：FAILURE，API35 locales组件SAMPLE TIME；
  wall156762780ns/CPU4367188ns/queueWait152298110ns，GC计数变化0；独立OCR通过不冲销此失败。
- 90e8990 / 47974740658：历史全矩阵SUCCESS，仍是arena开启配置。
- [447d6b8 / 47975376527](evidence/ocr-android-447d6b8-ci.json)：关闭两种缓存后的build/JVM/Lint通过，
  API26/34全部15阶段通过，API35在locales组件SAMPLE TIME失败，其他阶段包括capture/OCR通过；
  各API都拉取77图，但**77图/complete只说明采集齐全，不说明阶段全通过**。
  失败wall159822270ns/CPU6161128ns/queueWait135417610ns/6个sched slices，过程GC变化0。
  大部分括号时间可见scheduler queue wait，不据此杜撰具体宿主机/GPU根因或保证下一次不会发生。
- 当前缓存配置三API均有5个严格匹配的自绘OCR样例、冷加载与四次复用、真实idle ABSENT；
  API34/35实际预览按钮和清除门通过。load/inference/wall原始纳秒数在JSON，不继承历史配置性能。
  一个冷样例/四个不同复用样例不足以估计P50/P95；x86_64不代表arm64、真机、广告或电量验收。
- 全部证据为各自SHA。后续文档/测试门禁提交不能冒称曾由这些run构建；未经重新完整回归不写当前HEAD全绿。
  失败仍阻止合并/稳定发布，不放宽150ms、不预热、不提高优先级、不重试刷绿。

#### 后续记录与人可读设备诊断回归

- 0b90117 / run47978529983 的完整结果仍为FAILURE：API26/35通过，API34
  check147190394382在locales严格组件COMPONENTS TIME，wall203456411ns/
  CPU9668946ns/queueWait193000418ns/9个sched slices、GC变化0。保留失败，不视为OCR回归
  已稳定、不推断某个host/GPU根因。未改150ms或增加自动重试。
- 本轮新增DeviceDiagnosticsTest的8项纯JVM测试，以及DeviceDiagnosticsProbe（沿用独立locales
  阶段、原watchdog/15阶段/77图门禁不变）。覆盖本地化三态、5类Shizuku观察、8类人工建议、
  API截图能力边界；实际只读系统查询和诊断页取消不改变偏好、DNS、引擎或截图状态与统计。
  未运行的测试不算通过；语法解析、资源/source guards不代替JVM或实际Android回归。


#### 4f4bbda 完整矩阵（单次通过，不抹去历史超时）

[原始数值与阶段账本](evidence/ocr-android-4f4bbda-ci.json)：run47981409420 attempt1 SUCCESS，
build job147191334307/diagnostics147192460772通过Debug/Release单测与Lint、release-source无签名编译、
签名缺失拒绝及SDK-free/source guards；非正式签名APK验收。
API26 check147197747442、API34 check147198906507、API35 check147199284061均为15阶段全部通过、
各77图；locales包含新增DeviceDiagnosticsProbe的三语/跟随系统与实际只读诊断页测试。
三个API的原生OCR5条、冷/复用、真实idle ABSENT通过，34/35实际预览按钮通过。

与上轮0b90117相比没有修改组件内核、预算、优先级或严格断言，也没有重试同一SHA挑绿。
因此这次成功不是对TIME根因的修复证明。仍无ARM、真实广告留出集、功耗、Shizuku/OEM
真机或正式签名升级验收；PR保持OPEN/unmerged，不标记全量完成，不发布稳定版。
后续证据/文档/离线门禁更新必须与此已测试源SHA区分。


### 可选手动fixture入口（待本轮SHA设备回归）

用户确认Android14+与Shizuku已启动授权后，fixture启动器改为独立的无跳过目标菜单。
只有显式选择才进入现有单目标隐藏/保留、三步隐藏/保留、输入框或安全窗口场景；旧
FixtureActivity与AlternateFixtureActivity的直接CI入口/目标行为不变。菜单不接受/转发外部extras，
不连接Shizuku、不读写主应用或保存计数；每次进入/重建清零须人工注明，不能伪造未发生动作。

默认布局阶段新增ManualFixtureProbe：真实启动器解析与注入extras拒绝自动进入、菜单
单目标隐藏/保留、三步后继实际出现、系统返回和应用偏好/DNS不变。这里的点击明确来自
instrumentation，是fixture本身的测试，**不是真机Shizuku/主引擎动作通过**。
原15阶段/77图/严格组件断言/watchdog不变。新增2项JVM解析实际docs/manual-fixture-rules.json，
验证三条禁用/精确测试包/直接依赖/导入不授予高级或恢复总开关。

CI另提供manual-device-fixture artifact：fixture APK、快速指南、只针对fixture的规则包、
两个APK公开签名摘要与source/run/attempt/SHA-256/大小身份JSON。主应用在同run的
jingqi-debug-apk artifact。artifact产生于build后，**不表示随后UI矩阵或真机已通过**。
离线check_manual_fixture.py执行真实身份builder的合成字节输入/改变/缺文件拒绝，
只核对打包和源码边界，不把合成字节当APK、签名或Android执行结果。

前次85254b1/run47984096767 build/check147201457028失败为依赖下载：
jsr305:3.0.2的Maven POM返回HTTP429。没有当前SHA设备结果，不能借用4f4bbda绿灯。
不将依赖失败冒称为本地代码断言失败，也不关闭任何检查或换不可信依赖镜像来掩盖。

首次手动fixture提交470b3ed/run47998541824未通过build（check147248514663）：
新增JVM测试使用了Android编译stub中不存在的Files.readString(Path)，未执行设备矩阵。
改为有16KiB上限的FileInputStream/ByteArrayOutputStream读取实际规则文件；不改导入断言、
规则、运行时、预算或设备测试流程。修正是否通过以其新SHA结果为准，不重跑旧SHA掩盖失败。

### Android 16 / API36 覆盖增量（待对应SHA结果）

Debug模拟器矩阵新增API36，与26/34/35完全相同的15个独立阶段、77图、20分钟job上限、
各进程watchdog和严格TIME断言。不是allow-failure探索lane，不提高生产预算、不预热或重试。
使用相同的x86_64/default系统镜像配置；镜像不可用、启动失败或兼容性断言失败均须保留，
不以API35通过替代。check_emulator_suite.py增加API36完整合成suite/reporter及workflow强制门禁核对。

这次没有升级compileSdk/targetSdk（仍35），只测试现有APK在Android16系统上的运行兼容性；
不是targetSdk36行为迁移验收。未来显式触发的预发布证据debugTestApis与必需矩阵同步为
[26,34,35,36]，仅在四API矩阵成功后才可进入原候选流程。正式签名候选仍独立测试API35，
signedReleaseTestApis保持[35]，不伪造正式签名Android16验收；历史证据不改写。

实际无线调试Shizuku、OEM后台限制、ARM ABI、签名升级与功耗仍需授权真机独立验证。
不将用户提供的设备截图、具体型号/ROM或其他个人设备信息写入公开证据文件。

#### API36 首轮失败与仅模拟器的失败诊断

[dbb3ee6 / run48003500314 / API36 check147270542351](evidence/android16-dbb3ee6-api36-ci.json)
实际15阶段全部执行但7项失败、66图（非77）：capture/cascade/memo/activity-scope/
prerequisites/advanced未观察到fixture前台，default未观察到手动菜单。locales、Private DNS
provider与其他应用内布局独立通过，不能冲销这些失败；capture提前停止，未取得该轮API36
原生OCR验收。尚未证实窗口启动限制或fixture崩溃，不凭包名残留猜根因。
同轮API35 check147272727576的locales仍有COMPONENTS TIME：wall160916160ns/
CPU7487977ns/queueWait151111682ns/3slices，未放宽150ms断言。

后续失败时，suite仅在ro.kernel.qemu明确为1时读取最多120条AndroidRuntime:E与
ActivityTaskManager:W日志，保留末6000字符到独立*-runtime.log。物理设备/读取未知不采集。
REST失败摘要另保留每失败阶段末2400字符，标注累计快照不能证明断言根因。不会重试原测试、
修改生产设置、扩大成功条件或把日志采集失败当作该阶段成功；下轮开始删除旧快照防串证据。
新增离线断言验证模拟器原失败保留、诊断可读、物理设备不读及旧日志删除。

### 全部可见应用的一键批量选择（待本SHACI，不是全包引擎豁免）

新增7项BulkAppSelectionTest：去重／白名单与原系统保护／并集保留／计划不修改原数据／
不可变计划／确认时重验白名单／1000应用容量及失败原子性／禁用规则和独立授权不扩大／
快照不追加未来安装／旧配置兼容及import清除批量确认。参数与容量错整体拒绝。

BulkStartProbe在原locales四语言请求下，读取实际launcher目录核对新增计数和完整披露，
验证取消不写偏好、revision变化后确认拒绝、只选择不启动的真实确认结果与Policy过滤
一致，并核对master暂停、内置开启、白名单不变、导入禁用／高级／视频／BACK／Shizuku
不新增、DNS不变。测试不点击需要真正启动服务的确认按钮，不伪造特权或自动动作通过；
选择并启动最终沿用enableMaster原检查。原四API／15阶段／77图和严格TIME门禁不变。

## 0.8 开发中（2026-12-20）

- 规则上限统一为 `Config.MAX_RULES = 2000`（导入、学习保存、手动新增、合并预览与报告）。字节预算仍为 262144 UTF-16 代码单元，超出时整体拒绝，不会静默截断。
- 参考描述子（`LearningVisual.remember/compare/analyze`）改用 `RoiPixelBuffer` 批量读取，共享预算改为 2000000（上限），每次原生传输计入预算。`ReferenceBatchReadBenchmarkTest` 在 JVM 上比较旧逐行适配器与批量读取的**原生读取次数与传输像素数**，并断言结果一致。这是 JVM 工作量统计，不是设备延迟或功耗数据。
- 最坏情况（1080 宽、32 个全宽候选）仍在预算内完成，见 `fullWidthCandidatesStayWithinSharedBudgetOnTypicalPhone`。

## 0.8 full-semantics gate and performance evidence scope

- Verified in CI: JVM unit tests (`GkdActionTest`, `ReferenceImportTest`, `RoiPixelBufferTest`, `ReferenceBatchReadBenchmarkTest`), structural `check_*.py` scripts, and emulator UI smoke on API 26/34/35/36 for run 50722594502 (API 35 emulator step was rerun once after a first-run failure; the rerun passed).
- Not verified: physical-device behaviour, real power/battery consumption, real-device visual latency, and any measured 10x claim. `ReferenceBatchReadBenchmarkTest` counts JVM native reads and transferred pixels only. Structural work reduction is not a measured power or visual gain.
- Full GKD compatibility is **not** claimed. The stable subset is the scope described in CASCADE.md.
