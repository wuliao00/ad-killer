# 0.5 来源、实现与未完成范围

## 本次用户给定来源

2026-12-03 调查。网页、说明和源码只能证明“来源这样写/这样实现”，不是本项目的真机有效性、耗电或奖励流程证据。没有安装或执行第三方 APK。

| 来源 | 固定版本 / 证据 | 采用的设计事实与处理 |
|---|---|---|
| [GKD 667 JSON5](https://gkd-subscription-667.pages.dev/gkd.json5) | 获取页面首块观察到 id 667 / version 652、JSON5 语法、全局组与排除应用；页面共 163 分块，**未把首块冒充完整下载** | 改为 4 MiB 有界数据解析器。完整回归样本通过其 supportUri 所指上游 GitHub 的同 id/version 产物取得，见下文；未证明两个托管地址逐字节相等 |
| [轻跳 Releases](https://github.com/songxialixue/qingtiao/releases) | 仓库 `1681bff93c5919019e9907d5c6999b9e499842b5`；Release「轻跳v1.2.1」及 README；GitHub license 字段为空 | 阅读了发布说明与功能/验证设计描述：逐应用持续识别、结果复查、学习/定格。没有把 README 当作自己的实测；当前可见仓库顶层无 app 源码，没有解包发布源码附件、没有复制许可不明实现。独立实现有界的点击后确认，不采用坐标后备 |
| [净屏 android-ad-cleaner-mobile](https://github.com/jeagsdg/android-ad-cleaner-mobile) | MIT，`7b9adbaf6ca6ba13ec01bd1688f5a0d964d6c91c`；README、NOTICE、SubscriptionJson / LegacySkipImport / RuleSelector 源码 | 对照 JSON5、格式兼容报告、上下文保留、许可分层。净屏包含其他来源资产，不能因为仓库 MIT 就忽略各资产许可；本项目没有复制其实现、规则包、品牌或赞赏图片。没有采用它的 VPN/DNS 或系统推广设置修改 |
| [alfeugds/adskipper](https://github.com/alfeugds/adskipper) | MIT，`919667fa2bd7bfb4d8473e6a369083cf2a060424`；README、AdSkipperAccessibilityService.kt | 名称候选之一，专注 YouTube；观察到 `skip_ad_button` 与广告进度等 UI ID，独立增加更严格的包名 + 明确跳过文字 + 目标 ID + 广告进度语义门控。没有采用自动静音，避免改变用户媒体音量 |
| [donething/ADSkipper](https://github.com/donething/ADSkipper) | license 字段为空，`8e5294e7461fd0882f60809d10eca1a75848403a`；README、源码目录 | 另一个同名 Android 开屏项目。仅确认其范围与结构，未确认用户具体指哪款，不把两个产品混为一谈，也不复制未知许可代码 |

## 完整大订阅回归样本

- GitHub 上游：[Lin-arm/GKD_subscription/dist/gkd.json5](https://github.com/Lin-arm/GKD_subscription/blob/main/dist/gkd.json5)
- 固定 Git blob：`0ae7acf66f56a05b35c372fd338c10b603a32375`
- 原始 UTF-8 长度：**1,413,452 bytes**；SHA-256：`4b4b507ab9c8bbbb0dd6f9852a48b0df22cbe9859001be26fa829a5105ee5cca`
- 独立 Python 数据解析核对：id **667**、version **652**、**1019** 个 apps 条目（包括只声明排除的条目）、**2558** 个应用组、**4038** 条应用规则。全局组另计。
- CI 仅下载这个固定公共 blob 到临时目录、校验 SHA-256，再用实际 Java 导入器解析；不将许可未明确的原始订阅写进 Git / APK / Release。发布的兼容性报告只包含元数据、数量、拒绝原因和包名计数，无原始规则文本。
- 解析数 / 静态转换数 / 运行时满足条件数 / 真机广告关闭率是不同指标。**转换成功不能证明运行时可点击或广告确实关闭。**

## JSON5 与选择器支持

独立数据解析器支持对象/数组、注释、单双引号、无引号标识符键、尾逗号、常用字符串/Unicode/十六进制转义、有限数字及十六进制整数。拒绝重复键、非有限数字、稀疏数组、尾随载荷、超过 48 层 / 20 万值 / 4 MiB 输入、过长字符串。不是 JavaScript 执行器，不运行函数或下载 include/updateUrl。

有界单节点选择器支持类名、可选同节点 `@`、多个 `[...]` 的 AND、括号/AND/OR、text/desc/id/vid/name、clickable/visibleToUser、文字长度、childCount、width/height、等于/不等于/前缀/后缀/包含/整数比较。显式保留应用/组/规则三层活动与版本条件（取交集，只会更保守），未知活动或版本拒绝，短于 10 秒的 matchTime 会保留。条件整体序列化保存，启停/备份不丢失，不允许文字编辑器把结构化规则删成宽泛文字规则。

默认只在开屏窗口执行这些导入规则；另外施加**当前目标必须显示明确跳过文字、右上小控件、白名单与私有版本/授权复查**等限制。ID-only 规则静态可转换，但没有明确跳过文字时仍不会点击。

全局组、多节点 matches / anyMatches、关系选择器、正则、函数、版本名称匹配、preKeys/动作链/位置点击/延迟等未实现条件会**整条拒绝**，不能剥离。导入最多追加 500 条禁用规则，达到容量也会报告；不擅自选择应用、不启动持续模式。私有配置/备份最多 262144 个 UTF-16 代码单元（为 Binder 的约 512 KiB 字符载荷预留余量），以免超出跨进程配置事务预算。

## 结果确认与视频边界

点击 API 返回 true 后，最多作三次短期状态复查；仅在目标应用仍是当前应用、授权/配置未变时，连续两次确认目标节点失效或不可见才计入“确认”数。目标仍在、窗口未知、配置变更、锁屏、切到其他应用或服务结束均不确认。只有动作后的有限验证，不进行空闲后台轮询。

这是“控件消失”证据，不是广告 SDK/奖励服务验证；不会伪造广告观看或点击。旧版累计 API 请求与新版确认计数分开，旧日志明确标为未验证的历史请求，避免升级后把旧统计伪装成验证结果。

YouTube 额外播放器路径必须逐应用开启视频识别。只有精确包名、`skip_ad_button`、明确跳过文字、可见 `ad_progress_text`，且小型右侧控件位于活动窗口内才允许超出原有开屏上部区域；执行前重查。UI ID 来源是旧项目的源码事实，**未在当前 YouTube 真机验证**。不依赖大面积广告卡片或通用 X，不自动静音。

## 不能写成“全部完成”的事项

完整 GKD DSL/全部第三方规则、定格截图点选/坐标、自动生成复杂规则、完整多语言、网络调试、Cookie 上传、触摸轨迹和公开外部调用尚未完成；本版没有这些能力的占位开关，也不新增联网/VPN/坐标手势权限。不同项目功能与隐私/安全约束不兼容的部分不能机械照搬。

没有真实广告/奖励流程、OEM/Shizuku/耗电实机验收；不保证零漏杀、零误触、奖励发放、精确回原位置或永久驻留。未来扩展需单独设计、许可审核和设备验证，不应通过“全部借鉴”的措辞跳过这些步骤。
