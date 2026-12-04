# 界面语言：分阶段实施，尚未全覆盖

设置页「界面语言 / Language」支持跟随系统、简体中文、English、日本語。Android 13+ 使用系统 `LocaleManager`，也可在系统应用语言设置切换；Android 8–12 使用仅限 Activity 的配置上下文和独立私有 `ui_language` 偏好。不调用 `Locale.setDefault`，不修改进程全局 Resources，不读写规则配置来切换语言。

当前抽取并提供三语资源的范围：

- 底部导航、概览、图标/开关无障碍描述；应用列表按显示语言排序，不改变包名或标签。
- 开启前的自动操作敏感权限披露、同意/拒绝、无障碍设置引导。
- 安全边界、隐私与能力边界全文；不隐藏失败、奖励损失、截图私密性或 DNS 风险。
- Android 14+ 单次内存定格预览、候选选择、禁用草稿提示。
- Private DNS 独立页面及其风险与恢复流程。

**应用管理/规则编辑/大部分设置与工具页、引擎诊断和通知等仍有中文。不是完整多语言交付。** 平台 Accessibility 服务标签仍使用“净启 · 安全跳过”，授权引导保留该原文以便用户定位。

规则文字、捕获到的目标标签、控件 ID、包名、选择器、导入报告原始数据不作翻译。界面格式化资源不能拿来当匹配条件。预览仅供查看坐标，不执行坐标点击；无论语言为何，保存内容仍是禁用的精确节点草稿。

## 验证与已知边界

- `UiLanguageTest` 检查白名单、无效选择、配置/中文规则原文不变。
- `scripts/check_localization.py` 检查已抽取资源三语键与格式参数一致、Activity 语言上下文隔离、禁止全局 locale mutation。该检查不证明语义翻译正确或全应用已覆盖。
- 独立 `locales` Instrumentation 场景实际切换中/英/日/跟随系统，验证 Activity 导航与概览、坐标格式、配置 revision/同意状态/DNS 恢复记录不因切换改变；每种语言验证披露关闭/拒绝不授予同意、拒绝暂停、明确接受才调用一次后续流程，且不自动开启、不改规则/白名单。API34/35 另测试真实 Activity 上的合成图预览，选择/取消和保存禁用草稿。测试最后恢复测试前偏好和应用语言。
- `locales.txt` 独立于七个原有 UI 截图配置；CI 单独要求其 PASS，不能以七组截图或构建通过代替。
- 初次运行 `aeef484` 的构建/Lint/JVM/API26 通过，API34/35 恢复 SYSTEM 断言失败（Actions 47271061411）。API33+ 应从 `LocaleManager.getSystemLocales()` 读取设备语言，不以可能携带进程覆盖的 `Resources.getSystem()` 作为设备偏好。之后 `f1ca01f` 的 API34/35 报告显示请求为 CHINESE 而 Instrumentation target Context 仍为 en：停止的应用尚未启动 Activity 时，该测试 Context 的配置可陈旧。因此只等待系统保存请求，实际生效语言必须在每次新启动的 Activity 资源上断言（包含跟随系统和最终恢复），不能等待旧测试 Context。另一次 `02663f0`/Actions 47286107244 的 crash buffer 明确证实真实 Activity 为 CHINESE 请求却使用 en，不只是测试 Context 问题。默认中文 `values` 不能取代平台资源协商所需的显式中文候选：新增 `values-b+zh+Hans`，自动检查它与默认中文字符串完全一致。测试主线程断言也转回 Instrumentation 线程报告，确保执行失败时仍可运行 finally 恢复，避免将断言表现为进程崩溃。后续回归结果以当前提交的 Actions 为准，保留失败记录。
- 没有系统语言升级迁移/OEM 真机/全部语种与超大字体人工翻译和排版验收；不将模拟器自动检查描述为这些验收。
