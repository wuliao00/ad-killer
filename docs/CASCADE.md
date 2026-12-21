# 节点级联与低功耗边界

当前落地 L0/L1、有界 L2 单节点与关系选择器；并未实现用户要求的全部 L0–L6。
本页v3–v7段保留各历史版本边界；最新的同组共享链/环增量见末尾v8节，不等于完整GKD调度。

## 执行路径

- 普通 AccessibilityService 与 Shizuku UiAutomation 共享 NodeEngine。
- 只接收 STATE_CHANGED / WINDOWS_CHANGED（例外：显式开启的 biliPause 在普通无障碍模式订阅 B 站视频页的 CONTENT_CHANGED，按 750ms PauseGate 限流）（增删、激活、聚焦、无障碍焦点相关变化），不接收 CONTENT_CHANGED；不监听触摸探索。API26–27 没有 getWindowChanges()，仅按窗口/Activity 去重，不调用 API28 的变化位接口。
- 150ms 系统通知去抖；元数据按前台包名/配置版本/窗口 ID/Activity 去重。前台包名切换需验证实际活动窗口，后台窗口不能重置一会话一次尝试的上限。
- 一个前台包名/配置版本最多接纳 16 个上下文，每个上下文在 L0 窗口/版本核验完成后最多在 150/600/1500ms 各执行一次；阻塞后的后续扫描仍须满足最短 350ms，不做紧邻补帧；新上下文替换旧排程；超过最后时点 350ms 的任务不再扫描。不是周期轮询，也不保证时点的实时性。
- L1 查询提示和规则 ID/文字在系统侧查询（最多 10 次入口查询、16 个返回候选），检查至多 32 层祖先，拒绝可编辑/密码/不可见/跨窗口节点；失败时只缓冲最多 300 个可见非输入节点。
- 先检查本地文字/ID 规则，再检查现有 Bili/视频限定策略，最后使用缓冲节点匹配已支持的 GKD 单节点子集，再按本页后文的独立完整树预算匹配关系选择器。未支持的 GKD 条件仍拒绝，不能称为完整 GKD。
- 命中后剩余扫描停止，即便 ACTION_CLICK 请求未被系统接受。原有动作前二次窗口/规则/授权核验、安全区域、普通规则无祖先/坐标兜底（既有 Bili 极小、语义明确的关闭容器例外保留）、一会话一次尝试和目标两次消失确认仍保留。
- 订阅窗口元数据使用 RETRIEVE_INTERACTIVE_WINDOWS；不启用 INCLUDE_NOT_IMPORTANT_VIEWS。
- API33 的混合预取标志属于 AccessibilityNodeInfo，不是 AccessibilityServiceInfo；普通服务使用对应根查询重载，UiAutomation 沿用系统默认混合预取。

## 提示缓存与隐私

仅已确认原节点消失、安全跳过文案、具有精确资源 ID/Activity/版本的 L1 动作可产生提示。32 条最近确认缓存，仅进程内存；暂停/配置重置清除。
键绑定包名、Activity、版本、窗口宽高、ID/文案；相对边界允许每边 2% 的候选筛选误差。仍须通过当时启用的规则和全部动作校验。
缓存不授予动作权限，不保存页面截图、任意页面文本、节点路径或图标，不执行相对坐标动作。它只是节点查询加速，不是视觉结果记忆。

## 诊断含义

每套引擎最多 256 个 CPU/墙钟样本；计数与分位数仅在内存，不上传。Shizuku 通过类型化只含数值的回调传递计数；不传页面内容。
CPU 仅当前执行线程，不涵盖系统 Binder 服务 CPU；墙钟包含等待。按最后到达的层级分组的整次耗时，不能充当独立模型延迟或电池测量。
事件计数截至最近一次扫描；暂停期间或最后一次扫描后的事件不会立即刷新该值。
节点/查询计数只统计主节点级联，不含关系树读取、祖先核验、动作复核与既有场景匹配器的全部访问；不能当作全部 Binder 调用次数。Bili 既有匹配器另有 240 节点与 40 节点邻域上限，命中时会重新读取复核；整次 CPU/墙钟包含这些路径。
空组返回 null。视觉状态为 not-connected，电池状态为 not-measured，不能把缺失样本报作 0% 或达标。
工具页可查看、清除统计；重新创建服务会清除。
扫描面板现使用不可变类型化快照/三语显示，原机器JSON schema不变：最近256次耗时与清除后累计
节点/查询/记忆计数明确分开，事件值为最近扫描观察到的高水位。空层为未知，统计不代表服务已连接。
普通与Shizuku各自同步快照，不声称两个窗口同一时刻；查看不启动/清除服务。详见[语言与诊断边界](LOCALIZATION.md)。

## 验收与未完成

- CascadeTest：窗口去重/容量/Activity 变化/三次时点，索引不扩权，记忆序列化与上下文约束/缓存容量，256 样本和分位数。
- CascadeProbe：同一正式 NodeEngine 在模拟器真实 fixture 树上接收合成窗口/内容事件风暴；额外注入一次 700ms 的 L0 根查询等待，断言其不消耗 admission 后的调度预算；断言无命中恰好三次、重复事件不重启；显式 ID 规则命中只扫描一次且只点击一次；暂停后不扫描。
- scripts/check_cascade.py 只检查源码订阅与安全边界；不能代替设备测试。
- 截图 API 握手场景关闭 Activity 的窗口/过渡动画，并在准备采集前创建、布局 fixture，再切回已存在的目标任务，以建立稳定的测试窗口；此场景不证明冷启动过渡中一定能采集成功。截图前后各清理无障碍节点缓存并重新读取，几何/候选变化仍拒绝保留。七配置 UI 测试恢复窗口/过渡动画，未通过放宽截图校验来消除失败。
- 模拟器树测试不等于 Shizuku 真机授权链、真实广告、OEM 后台存活或功耗验收。最新 CI 结果见 PR，不能把前一提交结果套用到当前改动。

不完整项：L3 ROI/模板/pHash、L4 连通域/CNN、L5 检测器、L6 recognition-only OCR、共享截图及按需模型生命周期、视觉命中记忆；完整 GKD 上下文/动作执行；全量多语言；网络调试/Cookie；全局触摸轨迹/坐标自动化；Private DNS 功能已接入独立确认/恢复流程（[边界](PRIVATE_DNS.md)），其 Shizuku/OEM 实机验收仍待完成。
未引入新视觉模型或权重，因此本增量不宣称已完成这些组件的许可证/精度核验。未引入 ML Kit、VPN、INTERNET 权限或 SDK 组件禁用。

重要覆盖取舍：一个持续窗口在 1.5 秒后才出现的自绘广告，且没有新 Activity/窗口元数据变化，不再驱动扫描。不能同时声称“不监听内容事件、三帧即停”与“任何时候出现的暂停广告都不漏”。目前优先遵守有界耗电与避免误触。

## 关系选择器执行增量（gkd-reference-v1）

导入 UI 在原单节点解析失败时，调用固定 GPL GKD 编译器与默认 Android 节点类型模型核验。
成功后以显式 `engine: gkd-reference-v1` 保存，仍默认禁用；不认识的属性/函数不按 null 放行。
不依赖 Android 的 SDK-free 转换调用仍保留原保守子集与固定样本结果；两个报告描述的是不同入口，不能混作完整订阅覆盖率。

L2 的原单节点规则没有命中后才运行关系路径，两套引擎共用：
- 完整无障碍树快照最多 300 节点/32 层/65536 字符，单字段最多 1024 字符；读取阶段 120ms 预算。每个节点 refresh；含输入/密码、跨包、缺子节点、重复逻辑节点/环、过大或过深时整棵拒绝，不把裁剪树用于否定谓词。
- 纯 JVM 匹配基于复制后不变的属性、稳定节点身份与完整父子关系。支持类型模型中的属性、关系、目标标记、字符串/数值/上下文内建函数与 RE2/J 正则；不执行 JS、反射、网络或 Android 调用。
- 程序缓存 64 项；每条最多 10000 次适配器/观察操作、10ms 匹配预算，耗尽时丢弃全部结果；每次最多 32 条关系规则、8 个安全候选，外层 250ms 预算。Binder 调用无法硬中断，预算只能在调用之间检查，不能声称严格墙钟上界。
- 仅允许仍有明确安全“跳过”文案、右上小型、可点击的目标节点；`@` 标记指向容器不会自动得到点击许可。不做父级/坐标兜底。
- 真正动作前再次捕获完整树并重新匹配目标身份，再做最新配置 revision、锁屏、时间、白名单及同步授权核验。关系规则不生成 L1 成功提示。

复合条件支持见下文 v2；尚不支持 preKeys/动作链、全局组、位置点击、完整订阅调度与所有上下文条件，未知项整条拒绝。完整 GKD 仍未完成。
此路径需要比单节点规则更多的节点 IPC；当前测量不是耗电或 P50 目标达标证明。

回归额外检查 GKD `<` 默认只匹配第一个子节点的位置语义，任意子节点使用 `<n`，不为追求命中而改写关系；Android fixture 包含错误关系不点击、`@` 标记无安全文案的父容器不点击、正确兄弟上下文触发一次动作、带输入的完整树拒绝。源码约束由 `check_reference_runtime.py` 补充，仍不能代替真机验收。

## 复合选择器（gkd-reference-v2）

已核对固定提交 `301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d` 的
[`RuleSelectorMatcher.kt`](https://github.com/gkd-kit/gkd/blob/301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d/gkd-app/src/commonMain/kotlin/li/gkd/app/matching/query/RuleSelectorMatcher.kt)，按该版本的组合语义实现：

- `anyMatches` 非空时按列表顺序查询，取第一个命中；全部不存在则失败。
- `matches` 全部必须存在，每次替换动作目标，**最后一个 matches 的第一个查询结果**才是目标；不是将它们拼为同一节点的 AND，也不寻找“更安全的另一个匹配”来替换目标。
- 没有 matches 时，目标保留为 anyMatches 第一个命中；没有任何正向条件则拒绝导入。
- `excludeMatches` 任一个存在即排除。固定提交中 `excludeAllMatches` 的实际生产实现也是任一个存在即排除，不根据名称猜成“全部命中才排除”。该结论限上述固定版本，不承诺其他版本语义相同。
- 每条查询从根自身开始，再按原始子节点次序深度优先，带根匹配标记的选择器仅查根。这里没有内容事件源子树，查询作用域始终是已验证的活动窗口完整无障碍树。
- 四组共享一份不可变树和同一个 10000 操作/10ms 预算；最多 16 个表达式、单式 4096 字符、总计 16384 字符。任一组（尤其排除组）耗尽预算属于“不完整”，整条中止，绝不能当作“未找到排除项”继续点击。
- 保存所有分组与顺序，显式 v2 标记；不能以 v1 单式规则读取，不允许删除未知字段后降级。旧 SDK-free 导入入口依旧不接纳复合条件。
- 动作前完整树复核也运行全部分组，而不是只重新检查最后一个正向选择器；目标仍须通过原来的文字、几何与权限安全门。

已增加 JVM 组合/深度优先/目标顺序/否定预算测试，导入 schema/预算/默认禁用往返测试，以及真实 fixture 的排除、目标选择与完整组合动作检查。关联 `preKeys`、跨组计数/冷却共享、全局组、延迟/完整动作调度、视觉和其他功能仍未完成；不会因为本增量通过就发布为“全部完成”。

## 有界时序条件（gkd-reference-v3）

UI 扩展导入遇到 `matchDelay`、`actionDelay`、`actionCd`、`actionMaximum` 或
`matchTime` 时，历史版本使用显式 v3（新导入的 v4 分流见下文），不会把这些元数据删除后当成立即点击的单式规则：

- 保存应用/组/规则三层原始整数约束，各层取交集（延迟与冷却取较大值、次数与结束时间取较小值），不是声称完整复刻上游的 rule-over-group 覆盖机制。默认仍受前台会话最多一次动作、10 秒和窗口最多三次查询的独立更严格限制。
- `matchDelay` 以进入已选前台应用的单调时钟为基准；该层 `matchTime` 的结束点是本层 matchDelay + matchTime，且不能超过既有 10 秒会话上限；0 不会被当作缺省无限时长。显式 `actionMaximum: 0` 可以导入但永不动作。
- `actionDelay` 从首次完整正向/排除组合匹配开始；只在既有 150/600/1500ms 查询时重新判断，不增加轮询或为延迟保存节点/排队点击。已观察的匹配消失、排除出现、不完整读取、新窗口、暂停、换应用、配置修订均使待执行延迟失效。较长延迟可能耗尽三次机会而不动作，不承诺重试到成功。全部引用规则都在等待/过期时，不为这些规则额外读取完整 Binder 树。
- 最终完整树复核与同步授权之后再次做纯时钟检查，才能计数并发出一次动作；平台动作失败/抛错也消耗尝试。每规则计数/冷却只存在引擎私有内存，按对象身份隔离，前台/配置 epoch 更换时清空，不写页面或规则运行轨迹。
- 时序整数预算：两类延迟/匹配时间各 0–10000ms、冷却 0–86400000ms、次数 0–1000；负值/浮点/字符串/未知字段不强制转换。跨规则 `preKeys`、共享次数/冷却 key、activity/match 重置、完整订阅优先/强制时序仍不支持；扩展导入中的非零 `forcedTime/priorityTime/order` 也整条拒绝，不能仅把它们当元数据忽略。原 SDK-free 样本评估入口仍维持历史保守转换模式，不能把其报告混作扩展入口覆盖率。

语义参考固定 GKD 提交 `301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d` 的
`rule/RuleExecutionParameters.kt`、`RuleExecutionState.kt`、`RuleStatus.kt`；本地代码是保守有界适配，不应把三层交集、三次查询或更严格的一次尝试说成上游完整调度。

## 版本化继承与 Activity 时钟（gkd-reference-v4）

扩展导入现在对**应用层没有时序字段**、组/规则含时序字段或 `resetMatch` 的输入保存 v4。
规则字段存在时覆盖组字段（包括显式 0），不存在才继承；不是先取交集再覆盖。
默认 matchDelay/actionDelay 为 0、actionCd 为 1000ms、actionMaximum 受本地 1000 上限约束、
matchTime 缺省仍受本地 10 秒窗口限制。结束点是解析后的 matchDelay + matchTime，截到 10 秒；
显式 matchTime=0 不是无限。未知、错误类型、越界、`resetMatch: match` 等即使被规则覆盖也整条拒绝。

- resetMatch 默认 `activity`，也支持显式 `app`。Activity 时钟仅由已选包的 STATE 事件里包名前缀匹配的 Activity 名变化更新；
  重复 STATE 不重启，同 Activity 的新窗口只清 pending positive，不重置次数/冷却；没有已知 Activity 时 activity 模式拒绝执行。
- 单规则私有计时状态在观察到更新的时钟原点时清除 pending/count/cooldown；单调时钟倒退或旧原点均拒绝。
  `app` 和旧 v3 仍用前台基准。**两种模式都不能重置独立的前台单次尝试/10 秒总预算**；Activity 切换不是获得多次点击的手段。
- 保存的 v1/v2/v3 不迁移、不改义；带非标准应用层时序字段的新导入继续使用显式 v3 三层交集。
  v4 必须恰有三个 timing 对象，首个应用层为空，不能改引擎标记后默默降级。
- 只有参数/时钟语义这一部分更接近固定上游；上下文仍按本地三层交集、仅 click、安全“跳过”目标、
  动作前完整复核、150/600/1500ms 三次扫描和暂停/白名单/授权门均保持。
  参数等待超过现有三次机会不会补轮询；默认无时序的旧单节点转换不在本增量自动改成上游调度。

增加 GkdInheritanceTest 的覆盖/缺省/零值/非法遮蔽值/时钟/备份回归，保留 GkdTimingTest 的旧 v3 测试；
CascadeProbe 用实际独立 fixture 的两个 Activity、真实树和合成事件检查规则覆盖、白名单、app/activity/default 时钟及三次预算。
这些是模拟器验证，不证明 OEM Activity 事件识别、真实广告、Shizuku 授权或功耗；完整关联/共享状态/全局组/动作调度仍未完成。

时钟切换场景在两次启动间先等待不同包的窗口，再使用测试专用 NO_ANIMATION、无障碍 idle 和 refresh 后可见目标作为就绪条件。
API26 曾在包/窗口已出现时首帧仅观察到一个节点、下一次扫描才命中，导致“app 已满足延迟应首轮命中”的断言失败；
保留诊断与严格扫描次数断言，不增加生产扫描/预算。该场景隔离时钟，不证明冷启动动画中首帧一定可读。

## 同组单跳共享计数与冷却（gkd-reference-v5）

扩展导入对含 `actionMaximumKey` / `actionCdKey` 的组，使用显式 v5 保存完整有界成员图。
固定上游参考仍为 `301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d` 的 RuleExecutionParameters、
RuleExecutionState、ResolvedRule；本地实现不是上游完整依赖/调度器：

- 只支持同组最多32条、每条具有唯一非负32位整数 key 的单跳引用。可引用自身；引用目标在该维度必须指向自身或没有链接。
  悬空、重复、链/环、跨组 scopeKeys、preKeys、未知条件/动作、无 key 成员、不同有效 reset 模式或超过 Config.MAX_RULES（2000）条总容量，**整组拒绝**。
  一维上的 count 链接不要求另一维 cd 链接到同一条规则，两维分开解析。
- 参数优先级：本规则显式值 > 被引用规则的显式值 > 组字段 > 本地缺省。
  不递归借用目标从组继承的值；有效 group-level key 可被 rule-level key 覆盖，所有被遮蔽值也必须合法。
  显式0保持有效。v5 的 timing 取自 sharing 图，不能再附加另一套 timing 制造歧义；v1–v4 不迁移或改义。
- 同一组的所有可转换规则与成员定义原子导入、默认禁用。每次导入生成新的随机 UUID 作用域，保存在私有配置/备份；
  不把不同导入、包名或相同数字 key 拼成一个共享组。scope 不是授权，恢复备份仍暂停。
- 引擎按包名/作用域/完整规范化成员图建立私有状态，按 Rule 对象身份绑定；缺失成员、重复 key 或同 scope 定义冲突时该图拒绝执行。
  禁用的成员仍可提供定义但不成为动作候选；删除成员会使其余该组规则停止执行，需完整重新导入修复。
- 次数与最近尝试时刻用独立单元共享，pending positive/actionDelay 始终每规则独立；最终安全门之后、平台 dispatch 之前记录尝试，
  包括失败/抛错。不要把共享冷却误实现成共享次数，也不要只共享元数据而不共享运行状态。
- 组在新的共同 app/activity 时钟原点到来时，先统一清共享单元，再计算任何成员；首次访问某个成员不得清掉兄弟刚记录的尝试。
  同窗口/Activity重复事件、匹配暂失不重置共享次数或CD；换前台/配置revision/暂停重置仍沿用原私有内存生命周期。
- 仍保持独立的前台**10秒、一次动作尝试**与150/600/1500ms三次扫描、文字/几何安全门、白名单、授权和动作前完整树复核。
  因此前台会话内通常不会出现第二次共享动作；此实现不以支持 key 为由偷偷打开动作链或增加轮询。

GkdSharingTest 验证两维参数优先级、实际共享状态/失败尝试计数、延迟隔离、epoch与惰性初始化、回退拒绝、导入原子性/非法图、
作用域与包隔离、禁用定义/缺失与冲突图、备份及版本边界。CascadeProbe 在真实fixture树上验证共享最大次数0阻止动作、
缺失成员图不执行、本规则显式最大值覆盖引用值后仅一次动作，重复事件不重启。单元测试可独立推进状态以检查共享；
模拟器仍受前台单次尝试门限制，不把合成状态测试冒充真实广告多步动作验收。

完整 preKeys/跨组依赖、任意深度共享、不同 reset 模式混合共享、全局组、优先/强制/排序、非click动作及完整订阅上下文仍未完成；
L3–L6、网络/Cookie、坐标/触摸、全量多语言和实机功耗等剩余门禁也未因此解除。

### 视觉内核当前边界

已提供独立、无动作权限的 `RoiTemplate`（有界32×32 ROI模板、63位pHash/灰度/边缘联合比较），
通过用户主动的私有冻结预览与真实窗口截图fixture验证图像通路，详见 [学习与视觉校验](LEARNING.md)。
**NodeEngine 尚不调用此内核或请求截图**；L1/L2失败后的自动L3–L6级联、跨帧模板库/自动ROI、单帧共享和视觉动作仍未完成。
预览只比较当前定格中的已有候选（含参考区本身），不证明真实广告识别/召回率，也不改变各级性能计数或功耗未测状态。

单槽跨帧参考现可由用户在冻结预览中二次确认保留至原采集60秒期限，再通过另一次主动截图比较。
参考只留内存，精确包/窗口尺寸/配置/节点身份隔离，撤销与迟到请求均受generation约束，详见学习文档。
它不增加NodeEngine入口，不证明完整的activity/version/path/icon视觉记忆；自动L3–L6及实机功耗门禁仍未完成。

### L4 连通域结构内核增量

`RoiComponents` 已提供纯 JVM 有界四连通/双极性结构统计，接入显式定格预览的独立
按钮，复用当前私有位图与 worker，而非增加截图。详见 [学习边界](LEARNING.md)。
它不返回动作坐标、不识别广告/图标、不参与 NodeEngine 自动级联，不是 L4 全部完成。
`RoiComponentsTest` 覆盖阈值、极性、对角隔离、噪点/容量、越界/透明性、取消与共享
预算。真实窗口截图另增加严格完整统计检查；模拟器合成双色 ROI 检查三语报告精确
格数和控件恢复/取消，不将合成结构结果描述为真实广告识别或功耗指标。

## L2 静态排序增量（gkd-reference-v6）

核对固定 GPL 上游提交 `301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d`：
`RuleExecutionParameters.kt` 的 `order = rule.order ?: group.order ?: 0`，以及
`matching/ForegroundRuleSnapshot.kt` 的 `currentRules.sortedBy { it.order }`。
这里独立实现静态排序，不复制上游调度器，也不把它称为 priorityTime/forcedTime/完整调度。

- 扩展导入入口（带固定选择器编译器）遇到组/规则的显式 `order`（包括0），创建v6外包装：
  `{engine: "gkd-reference-v6", base: <v1–v5原条件>, order: [<组层>, <规则层>]}`。
  保留原层值，规则覆盖组，缺省0；所有被覆盖值也须是有符号32位整数。字符串/null/
  布尔/分数/越界/未知字段拒绝，不按0降级。不允许v6嵌套或SDK单节点base。
  应用层非零order无上游继承语义，仍拒绝；非零priorityTime/forcedTime/preKeys/scopeKeys/
  非click动作等尚未实现条件仍拒绝。导入默认禁用、不改变已保存v1–v5。
- 每包/配置索引只对启用的订阅规则判定是否存在v6。有时会混合新v6与旧SDK单节点/
  v1–v5：此时**整个该包启用的L2规则**按有效order升序（无order为0）稳定排序，同值
  保持配置列表中的保存次序；导入时就是来源组/规则次序。比较不做整数相减，避免溢出。
  不改变本地L1/内存查询提示/视频及Bili场景既定优先级，也不跨包排序。
- 有序包跳过原L2的“逐节点先查旧规则”路径，防止树里先出现的低顺位节点抢先点击。
  全部L2共享完整安全树的入口和原32规则/8候选/250ms外预算。未命中不追加扫描时点。
  旧SDK规则仍用原NodeSelector谓词与原BFS节点顺序，不经另一种DSL重解释；只在有序包
  的快照中额外复制最多300份单节点属性，使用同一已验证数据，不额外读节点字段。
  该兼容扫描每条最多300节点/10ms，在节点边界检查时钟回退/中断/期限，单谓词仍受
  原40原子/8层约束。普通未排序包不分配这份兼容快照，不改变旧执行路径。
- v1旧find在耗尽时历史上返回空数组；有序混合路径改用独立`findComplete`入口，耗尽
  抛出不完整，中止当前L2遍历，不把未完成的高顺位规则当作未命中而点击低顺位规则。
  v2–v5/v6内层复合查询原有“不完整否定条件拒绝”语义保持。
- 动作前仍重读当前窗口的完整树、核对同一目标及全部该规则条件，再检查最新配置版本/
  授权/锁屏/几何/语义。没有坐标、父级兜底、延后持有节点或新增动作。排序只描述
  本次扫描的查询次序，不是动态抢占/原子全局优先级保证。一会话一次尝试不放宽。
- 更严格完整树意味着有输入/缺失/过大树的混合旧规则也会拒绝，即便旧单节点路径原本
  可查询到某个候选。这是明确的保守覆盖取舍，不宣称覆盖或功耗不变。

8项`GkdOrderTest`、1项选择器严格完整查询测试，以及实际双按钮fixture的正/负排序、
旧SDK混排、同值稳定性、最大次数0、L1先行、重复事件不续扫及带输入整树拒绝验证。
现有时序测试中“拒绝order”的导入期待按显式v6支持修订；旧schema仍不接收未知order字段。
SDK-free兼容性入口保留其历史子集/报告，不将它作为本次v6执行证据。

完整preKeys/跨组依赖、任意共享、动态优先/强制窗口、全局组、动作链/所有动作与全上下文
仍未完成；自动视觉、其余工具/多语言及实机验收门禁也未因此完成。

## v7：保留 `matchRoot` 查询起点（不是 root-only）

核对固定上游 `301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d` 的
`gkd-app/src/commonMain/kotlin/li/gkd/app/matching/query/RuleSelectorMatcher.kt` 和
`rule/RuleExecutionParameters.kt`：`matchRoot = rule.matchRoot ?: group.matchRoot ?: false`，
含义是 `targetRoot = if (matchRoot) root() else node`，随后仍执行同一完整选择器查询。
**不是不搜索后代**；`selector.isMatchRoot` 是另一个、已实现的选择器限定语义。
没有复制上游运行时代码。

本地引擎既有设计始终以当前完整窗口根快照作为查询起点，不使用事件源子树，故显式
`true` 和显式 `false` 在这个起点下结果相同：均允许匹配后代。新增支持是严格接收并保留
原参数，停止因该参数拒绝原本支持的整条规则，不新增根/子树优化、额外动作权限、
坐标或连续动作，不把 false 偷换成事件源匹配。此差异在只读详情以三语说明。

仅引用编译入口接收组/规则上的严格 Boolean，规则覆盖组；包括被覆盖的值也必须合法。
app 层即便 false 仍拒绝，不伪称为上游参数。无参数的规则/旧备份完全保留原 schema。
有参数使用规范不可递归包装：
`{engine:"gkd-reference-v7",base:<known v1–v6 reference>,queryScope:[group,rule]}`；
v6 order 只能位于 v7 内，v6 base 仍只接受 v1–v5。未知版本/额外键/重复或反向包装拒绝。
共享组在任一成员有无效参数时仍整组拒绝；包范围/禁用默认/次数/CD/原选择器/排序不变。

JVM 验证严格类型/继承/有损降级拒绝/备份/不可变副本/共享图/稳定排序，以及 root 与
后代负查询。实际树额外检查 true 可点击后代、规则 false 覆盖组 true 且和 order 共存、
根限定选择器不误命中后代、含输入树拒绝；各自验证三次上限/命中即停/重复事件不重启。
完整窗口敏感字段、完整树、授权和动作前新快照重验证均保留。此增量不等于完整 GKD：
preKeys、globalGroups、scopeKeys、任意共享图、动态优先/强制调度与动作链仍未实现。

## 无消费者遍历消除（NodeScanPlan）

`RuleIndex` 已按当前包名和启用状态筛选；只读的 `NodeScanPlan` 据此决定哪些现有读取路径有消费者，
不授予匹配/动作权限，也不改变 150/600/1500ms 的排程或扫描预算：

- 有内置或启用本地规则的启动窗口仍执行 L1 查询与普通缓冲；本地优先于订阅。
- 无静态 order 的历史单节点订阅仍使用原普通缓冲；与引用规则混合时保留两条路径。
- 仅引用订阅（或带 order 的混合订阅）不先遍历一次无人使用的普通缓冲，仍使用独立完整 `GkdTree`。
  不能把普通裁剪树当成引用树；点击前仍重新采集完整树并校验关系。
- 视频策略仍需普通缓冲；Bili 场景策略仍需根节点及自身匹配器。
- 完全无消费者时仍消耗原来的定时观察并记录整次耗时，但不额外读根/遍历。L0 前台窗口核验不省略。

该改动针对重复 Binder 工作，不证明已查明或修复 API35 首轮拒绝的原因，不保证广告覆盖或延迟达标。
节点计数继续排除引用树/场景辅助/动作复核访问；引用路径的 `nodesObserved=0` 不表示没有读取节点。

手动组件分析的拒绝诊断另增加预算检查点：使用原检查的时钟样本记录“从预算开始的已观测时间”与
“距上一次接受检查的间隔”，不另读时钟、不续期、不改150ms门槛。该间隔可能同时包含计算、读取、GC、
调度等待，不能单凭它认定具体原因。只有枚举/相对数值，不含图像/框/包名，不持久化、不进入自动引擎；
预览取消/选择改变时清除。该诊断不是组件TIME问题已经解决的证据，详见TESTING.md。

## 声明次序共享单元（gkd-reference-v8；不是完整调度器）

核对固定上游 `301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d`：
`RuleSummaryBuilder` 按来源组/规则次序创建已启用规则，再逐条 `bindGroupRules`；
`ResolvedRule` 分别对次数与冷却调用 `RuleExecutionState.shareCount/shareCooldown`，只是把当前
单元引用赋给当前规则，不是递归查找或把依赖连通分量合并。有效数值则由
`RuleExecutionParameters` 使用自己的显式值 > 同组直接引用规则的显式值 > 组 > 默认。
数值继承不沿间接引用递归，也不以最后共享的单元标识代替直接数值提供者。

例：来源顺序 A→B、B→C、C→自己，初始各有独立单元，则绑定后 A 仍引用 B 的原单元，
B/C 引用 C 的单元；把三者 union 为同一个单元是错误的。三节点环同样只逐条复制一次，
不递归、无无限循环；改变声明次序可能改变共享结果。静态 `order` 只改扫描顺序，不改绑定次序。

新导入中非负、一跳图仍生成历史v5；需要有符号32位key/多跳/环时才生成显式v8。
v8在原v5共享JSON上增加必需的 `binding: "source-order-v1"` 标记，成员数组的声明次序也成为语义签名的一部分；每个成员保存相同
定义。内部分别计算 `countCell` 与 `cdCell`，保留原直接key和原数值层。原始v5不迁移，仍拒绝
负key、多跳/环，签名继续与成员数组次序无关。v6/v7包装可容纳v8基础条件，规范包装仍为
可选v7→可选v6→基础条件；不允许递归/反向包装或把v8降成普通选择器。

**本地更严格的限制：仅同组≤32条、共同reset=app/activity，v8所有成员必须显式启用且
完整无冲突；任何成员禁用、缺失、重复或定义/次序冲突时整组不执行。** 这与上游可对启用子集
重新绑定/缺失目标保留自己单元不同，刻意避免禁用提供者后悄悄变成不共享而放开次数/CD。
导入仍全部禁用，不自动启用组成员；规则列表及只读详情有三语提示。旧v5关于禁用定义的行为
保留不变。不同包/来源scope不共享，配置/前台更换/暂停清状态；共同epoch仍先统一清单元，
不让某个成员第一次访问时抹掉兄弟已记录的尝试。缺匹配仅清正向延迟，不清共享次数/CD。

13项新增JVM覆盖前向链/反序/三环、次数与CD独立、直接而非递归数值继承、有符号极值、
禁用/缺失/冲突、历史边界/备份、epoch/包隔离、240组独立对象引用复制oracle及32条上限。
真实NodeEngine额外检查禁用中间成员、缺失成员、全启用一次动作、输入树整棵拒绝；每种仍
严格断言三次/命中一次及重复事件不重启。locale检查v7/v6/v8叠加的只读披露和无偏好/DNS写回。

一会话一次尝试、150/600/1500ms三次观察、完整树120ms/300节点/32层、查询10ms、32规则/
8候选/250ms外预算、动作前关系/窗口/配置/授权/时间复核全部不改。不因支持环就执行动作链。
preKeys、scopeKeys、跨组绑定、混合reset、全局组、动态优先/强制调度、完整上下文和非click动作
仍未完成。这不是任意GKD依赖/完整订阅兼容，也不是真实广告或功耗验收。

## 精确版本名称条件（gkd-reference-v9）

固定上游301e7e0的RawSubscriptionParser.getCompatVersionName、RawSubscription.StringMatcher、
RuleScopePolicy.appVersionMatches证明：规则的整个versionName matcher替换组matcher，不逐字段合并；
exclude命中拒绝，include存在但为空时拒绝全部，缺少include不限已知名称。旧versionNames/excludeVersionNames
被适配为精确列表，不是正则。此增量只支持这些**精确**条件，不是完整上游版本/作用域语义。

- UI扩展导入保存显式v9外层，原样保留组/规则两层versionName:{include,exclude}或旧名称字段；
  文字或文字数组均严格类型，单列表最多100条，每名称最多256 UTF-16单元。{}整体覆盖组限制，
  但仍要求版本已知；不trim、不折叠大小写、不翻译、不把类似`1.*`的文字当正则。
- 同层新旧格式混用、显式null、pattern（即便语法有效）、未知字段、非法被覆盖组条件均拒绝。
  非标准应用层名称条件不接收。SDK-free旧转换入口继续拒绝，不暗改历史v1–v8或旧versionCodes的三层交集。
  原拒绝分类保留，用于仍不支持的名称pattern/层级；不宣称所有名称条件均支持。
- canonical包装顺序为v9→v7→v6→base(v1–v5/v8)，不准嵌套或仅重标engine丢条件；
  输入/输出防御拷贝、备份暂停/禁用导入仍保持。详情用三语解释边界，原名称条件显示原文。
- 两引擎每个获准窗口上下文用**同一次PackageInfo**读取code/name，失败为未知。重复事件不查包。
  v9完整树动作复核后、最终配置/授权/纯时钟门之前，再读一次完整metadata；与admission的code/name
  任一不同或未知即拒绝，不沿用旧版本条件。没有为升级重置会话或增加扫描/动作；包安装与窗口/点击
  不可原子绑定，不能承诺无平台竞态。长Binder查询仍不能硬中断，之后的最终时钟门照常拒绝超时。
- 为避免版本筛掉共享提供者后仍用其状态绑定，**含v9的共享成员必须全员具有语义一致的有效名称条件**，
  不同/缺少则原子拒绝导入；运行时也比较规范化include/exclude集合签名，备份手改不绕过。
  v8完整/全启用门与v5历史定义语义保留。并非实现上游缺失成员回落、任意跨组或混合版本依赖。

GkdVersionNameTest新增13项JVM，含300组独立集合oracle、精确/空/覆盖/排除、旧schema与降级拒绝、
影子无效条件/预算/备份/共享一致性与手改冲突、不可变元数据戳。真实CascadeProbe新增7个fixture用例：
覆盖、空include、排除、未知、已安装名称匹配、动作前模拟code/name改变、输入树；保持1/3次严格样本、
实际点击/回调数、无普通buffer与重复事件不重读metadata断言。变化是模拟注入，不假称安装升级验收。
四语言实际打开v9/v7/v6/v8只读详情，检查提示/原名称与偏好/DNS不变。当前SHA仍须完整CI验证。

完整versionName.pattern、modern versionCode区间、上游所有活动/版本继承、全局组/preKeys/scopeKeys/
动态调度、自动视觉链及真机/功耗/正式签名升级仍未完成。无新增权限、模型、事件、轮询、坐标或重试。

## 现代整数版本代码条件（gkd-reference-v10）

在固定上游301e7e0的RawSubscription.IntegerMatcher与RuleScopePolicy中，include/exclude与
minimum/maximum共同收窄，边界包含，exclude优先；规则整个versionCode matcher覆盖组。
本地新增显式v10外包装，规范顺序只能v10→可选v9→可选v7→可选v6→base(v1–v5/v8)。
各层严格字段/类型/预算检查，即使组被规则覆盖也校验；原条件JSON防御性保存。描述文字不进入
可执行选择器。新导入仍禁用，备份导入仍暂停；旧v1–v9不迁移或重解释。

有意更严格的边界：

- 仅支持组/规则的现代versionCode:{minimum,maximum,include,exclude}，各列表最多100个
  已解析非负signed-Int范围整数（0..2147483647），include/exclude可为单值或数组。
- 空include拒绝所有；缺少include不限制集合；显式{}清除组限制，但仍要求已知、范围内版本代码。
  minimum>maximum合法但无任何版本可命中；不修正/交换端点。
- 不将旧versionCodes/excludeVersionCodes的历史逐层交集改成上游整体覆盖。任何现代代码
  matcher和任意app/组/规则层的旧代码字段混合时整条拒绝（即使旧数组为空）；持久化v10的base
  contexts中也禁止旧代码字段。仅旧格式的规则完全保留原语义，包括旧空数组的解释。
- app层现代代码、负数/分数/字符串/null/未知字段或超预算不接受；设备代码未知或超过Int范围时
  不执行受v10约束的规则，不做截断/溢出转Int。没有名称条件时不要求versionName可用。
- 共享组的有效现代代码条件签名必须全员一致（不只校验名称），导入原子拒绝，运行时编辑/备份
  缺失/冲突也拒绝状态绑定；不实现提供者版本不适用后的动态fallback。
- v10复用同一PackageInfo admission stamp和v9的动作前读取位置；完整树复核后、最终配置/授权/
  时钟门之前再读并比较code/name。未知/改变拒绝，不改变现有150/600/1500ms三轮、重复事件去重、
  一会话一次尝试、120ms完整树、10ms选择器、250ms外预算。不是与安装事务原子化的保证。

14项新增JVM测试含300固定种子oracle，9个实际fixture窗口情景与四locale原始边界详情检查；
源码检查不能代替当前SHA JVM/Android26/34/35矩阵。仍非完整GKD依赖/全局组/调度或自动视觉层。

### 完整树失败诊断边界

完整树原120ms循环/末尾检查使用原来的时钟样本区分TREE_TIME，输入/密码/inputType拒绝标记
TREE_INPUT且时间未知。保持原短路次序和时钟读取位置，不增加refresh/child读取、时间预算或
部分树输出；其他失效继续标为INVALID_OR_STALE，不凭墙钟差猜测。仅现有post-performance
匿名回调接收enum/相对数值，两个正式环境默认不记录/保存/上传。测试ledger另覆盖每个v9/v10
场景并携带metadata读取次数，失败才可用于查明哪轮未授权/哪阶段异常；不是已修复偶发问题。

### 仅检查点的选择器预算观察器

动作前SELECTOR_TIME已取得实际失败检查点后，移除一项无消费者开销：正式完整树求值只需每个
事件处tick，不需要SelectorEvaluation对象和表达式渲染。10个原观察位置保留enabled守卫，改用
inline recordOrCheckpoint；默认观察器行为不变，仅运行时预算观察器选择checkpointOnly。
对比测试核对目标、节点读取/检查点次序和预算中止位置一致。不是删除预算检查，也不提高
10ms/10000ops预算、预热、重试或提优先级；不能保证系统调度停顿不会再次超时。

## 有界版本名称模式（gkd-reference-v11；不是完整GKD）

固定上游301e7e0的RawSubscription.StringMatcher：未知名称拒绝，exclude优先，include收窄，
pattern用整个字符串matches，而非find；RuleScopePolicy选择规则整个matcher覆盖组。
本地新增显式v11，只在任一组/规则现代versionName含pattern时导入；旧v9仍严格只接受精确名称。
规范包装为可选v10 → v9或v11（二者互斥）→可选v7→可选v6→base；禁止重标/递归/倒序丢条件。

- 使用已经随选择器交付的RE2/J1.8（BSD-3-Clause），不使用Java回溯正则。模式/输入各≤256字符，
  include/exclude各≤100项。空模式只匹配空名称，未提供include不同于空include；不trim、大小写
  归一化或翻译实际名称。编译发生在规则解析时，而非每个上下文匹配时。
- 为避免紧凑计数重复导致巨大的自动机，**任何原文花括号都拒绝**，包括字面量/字符类/Unicode
  property语法；这是刻意更窄的子集，而不是完整Java/Kotlin Regex。支持RE2/J其余有界语法，
  回溯引用、环视和无效正则整条拒绝。上游使用Java/Kotlin Regex，两者不冒称所有语法等价。
- 被规则覆盖的组层模式也验证，不忽略无效层。规则整个覆盖包括pattern/include/exclude；规则{}
  可清除组模式，但仍要求已知有界名称。v11必须至少一层显式pattern，不能静默重标精确格式。
- 共享组签名加入**有效模式原文**；默认保守比较，不尝试证明两个不同正则等价。成员有效条件不同
  或运行时编辑冲突整组拒绝。共同启用/完整性、有限调度、单会话一次尝试等原限制保持。
- 使用现有一次PackageInfo code/name观察和动作前完整树后的元数据重读：未知/发生变化拒绝。
  不增加截图、网络、事件源、坐标、权限、预热或重试，原10ms/10000ops等预算不变。
- 只读详情提供中英日独立v11边界，不把v9“精确匹配”错误用于模式规则。原JSON/模式原文保留，
  默认禁用、备份暂停、安全目标和所有动作校验不变。

新增10项JVM（含300固定种子独立literal/wildcard oracle）、8个真实NodeEngine fixture窗口
（包含明确注入的元数据未知/变化及输入拒绝），四locale同时检查旧v9和新v11详情。
CI结果以PR当前SHA为准；本增量不解决历史组件TIME，不证明真机广告精度/长期稳定或功耗达标。

## 成功节点提示的精确上下文（scope v2，非视觉成功记忆）

L1查询提示现在必须绑定已知版本代码**及名称**、包名、Activity、最新活动窗口原点/尺寸、
原生ID、安全跳过文案与来源（节点text或contentDescription）。查询候选时核对文案/来源/ID
和原有每边2%相对边界；节点refresh和最新窗口复核后再核对一次。不同安全文案/来源不能
仅因ID相同而冒记为memoHit；普通实时规则仍可独立匹配并执行，缓存拒绝不是规则拒绝。
不保存任意页面文本/路径/窗口ID/截图/视觉特征，不进行坐标执行。

- 仅当API接受点击且连续两次有效窗口观察确认原目标消失，才考虑保留提示；未确认不写入。
  完成确认后再读取一次PackageInfo，并核对代码/名称、当前窗口原点/尺寸、Activity、配置
  revision、总开关/同意/锁屏/应用白名单。未知/变化不保留。该元数据读取在验证阶段，
  不在扫描计时内；扫描性能不能冒称含这次读取或全部BinderCPU。
- 回调/元数据读取期间发生reset/clear，不得让迟到的确认重新填充缓存：发布带缓存generation。
  reset照常清除，容量仍32，精确context/label/source去重。无预热、重试、持久化、上传或新事件。
- 构造提示与所有新节点读取发生在最后配置/授权/时钟门**之前**。提示仍必须通过最新启用规则、
  安全节点/几何、实时活动窗口、授权、单会话一次尝试及时间门。没有因命中缓存绕过任何门禁。
- RuleMemo的v1 JSON只保留历史读取/SDK-free回归兼容，不进入生产scope查询。新v2明确含scope；
  降级标记/缺字段拒绝。JSON方法无生产持久化接线，不把缓存写入配置、备份、IPC或性能统计。
- 这些字段不等于“完整视觉上下文”：没有布局/任意文本指纹、显示器/旋转身份或L3–L6成功记忆。
  未确认/ID缺失/版本名称未知时仅失去加速，不阻止实时安全规则。完整视觉链仍未接入。

新增10项JVM及独立MemoProbe的13场景真实fixture回归（注入版本元数据）。fixture只有显式测试extra才
隐藏点击目标/改用description或替代跳过文案，原有计数/安全fixture默认行为不改。


## Separate advanced authorization (experimental bounded chain, not full GKD)

The limits above describe the default unless a specifically authorized advanced graph is being
executed. Advanced authorization is initially empty, is selected per already-enabled, non-allowlisted
app in Rules, and requires a separate limits disclosure and second confirmation. Confirmation
pauses the master switch. External backup/subscription import and UI export clear this authorization; app ignore
or allowlisting revokes it. It is not inherited from a subscription or enabled by importing rules.

The shared ordinary/Shizuku NodeEngine can execute one root followed by at most two distinct
**direct** successors in the existing complete, all-enabled, same-group v13 preKeys graph. Every
attempt must remain within the original foreground 10 seconds, at least 1500ms apart. Platform
ACTION_CLICK acceptance alone is insufficient to continue: the original target must be absent in
two consecutive valid reads. Then exactly one continuation lookup gets a fresh complete tree and
revalidates the same rule, geometry, safe skip text, installed version, policy, lock, config,
observed package-qualified Activity and window immediately before dispatch. No original node is
queued for later clicking. An unconfirmed/failing action, context change, reset, pause, lock or
expiry terminates the chain. Normal native/legacy/video/pause actions do not receive this chain
permission. The default SessionGate is unchanged, with one attempt and the original three passes.

This is deliberately **not** full GKD: global groups, cross-group scopeKeys, arbitrary shared
dependencies/actions, long-running scheduling and visual/coordinate execution are not implemented.
The package-qualified Activity is a window-event observation, not an authoritative top-task API.
Tree and selector deadlines remain refusal budgets; they are not made larger or treated as success.

### 0.8 opt-in full-semantics gate (not full GKD)

- `Config.fullSemantics` defaults to false and is reset by every import. Only the user can enable it on the main page. Turning it on also turns off `master`.
- With the flag off, every non-click action is refused and counted under the existing "非控件 click 动作不执行" reason. Click rules are unchanged.
- With the flag on, the actions `clickNode`, `clickCenter`, `longClick`, `longClickNode`, `longClickCenter`, `back`, and `none` import only as reference rules, with a validator and a disabled default. `swipe` is never accepted. Click keeps node-then-center fallback only in this mode.
- Centre gestures call `AdAccessibilityService.tapCenter`, which dispatches only when `fullSemantics && master` and the bounds are non-empty. `canPerformGestures="true"` is declared for this path. `check_manifest.py` and `check_full_semantics.py` enforce the gate.
- Still not implemented: global groups, cross-group `scopeKeys`, priority `Time`/`forcedTime`/`ActionMaximum` (non-zero values are still refused), and app-level `order`. Those rules stay in the skipped report.
- Device behaviour of gesture dispatch has **not** been tested on physical devices. No power measurements have been taken.
