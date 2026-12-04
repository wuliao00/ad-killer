# 可选的 Shizuku Private DNS

这是独立于自动点击引擎的、默认关闭的系统网络设置工具。不是 VPN，不注入/修改目标应用，不停用广告 SDK 组件，不下载域名列表，也不以此代替 L3–L6 视觉识别。仅 Android 9+、主用户支持；未验证的 ROM/权限/用户状态拒绝修改。

## 使用与撤回

1. 设置 → Private DNS 管理。启动 Shizuku，单独授权（授权不会写 DNS）。
2. 手动读取当前系统 mode/specifier；输入自己信任、确认支持 DNS-over-TLS 的**小写 ASCII 主机名**，不能是 IP、URL、路径、端口或尾点。没有默认或内置提供商，不替用户决定信任谁。
3. 阅读整机影响/断网/查询隐私披露，对话框再次确认后仅执行一次。写入前用同步 `commit()` 将原值和目标值保存到独立私有恢复记录；保存失败绝不写系统设置。
4. 写后只核对设置值，不主动解析域名、不测速或探测过滤能力。**值写成功不等于提供商可达、加密连接已验证或广告已过滤。** 系统自身可能为新配置进行 DNS/TLS 验证；提供商可以看到之后的 DNS 查询。
5. 恢复前重新读取、再次确认。仅在当前值匹配本次目标/已知部分写入或部分恢复状态时恢复原值；其他工具/用户已改动则拒绝覆盖。当前已经是原值时，只核对并清理恢复记录。
6. 如果已在系统中手动处理冲突并决定保留当前 DNS，可在重新读取后选择“保留当前 DNS，放弃恢复记录”，再次确认后只删除本地记录，绝不修改系统设置；这会永久丢失原值备份，不是恢复成功。
7. Shizuku 断开/被撤权不会自动重试、重绑、修改或恢复设置；必要时从本页打开系统网络设置手动恢复。只恢复原 DNS 设置，不替用户启用任意“关闭加密 DNS”按钮。

**自动点击的总开关/暂停与 DNS 相互独立。暂停自动点击不会恢复 DNS。** DNS 不需要开点击引擎，不创建 UI Automation，不占用普通无障碍，不保活。Activity 离开前台后不再发起新的 Binder 操作；已经发出的 Settings provider 请求不能撤销。

## 恢复记录与故障

记录只包含精确的原值/目标值（含 null 与空字符串区别），没有网络流量、Cookie、页面文字、图片或应用列表。保存在单独 `private_dns_recovery` 私有偏好文件，不进入规则 Config/JSON 导出、操作历史、云备份或普通重置；存在记录时 UI 禁止再次应用，普通重置入口先引导处理 DNS。

卸载、系统“清除存储”会删除这份记录，**不会**恢复系统 DNS。必须先恢复，或自行记住原设置并在系统设置中手动恢复。不能保证应用被卸载/强停/系统故障时还能自动撤销系统设置。未承诺“任何情况下可恢复”。记录损坏时禁止写入，保留数据并提示手动检查。

Android Settings 的两个键不是跨应用的原子事务：

- 每次连续读取两份 pair，观察到不一致则拒绝；再比较已显示/确认的 mode+host 与当前值；写 host 后核对中间状态，再写 mode 并读回。
- provider 失败/IPC 抛错可能发生在实际写入之后，因此不能假定“异常=没改动”。仅在当前值仍是本次已知状态时尝试一次回滚；回滚也失败则报告不确定并保留记录。
- 两次检查之间仍可能与系统/其他工具竞争。这个实现只能检测观察到的冲突，**不是真正 CAS，也无法保证原子性或绝不覆盖竞争写入**。对设置有并发管理需求时不要同时使用多个工具。
- Binder 在完成写入后断开时，先前已提交的记录仍保留，下次由用户明确读取/恢复。不会根据恢复记录在启动/重连时自动执行动作。

## 权限与实现边界

独立 AIDL 只提供读取当前 pair / 对比并修改这个 pair / 销毁进程，不接收任意设置名或命令字符串。UserService 校验拥有应用 UID、实际 shell/root UID、当前主用户；仅在清除入站 Binder 身份后使用 shell/root 的 `ContentResolver` 权限调用 `Settings.Global`。销毁入口只允许拥有应用或 Shizuku shell/root。普通 app 没有 WRITE_SECURE_SETTINGS、INTERNET 或 VPN 权限。

应用端每次远程调用重新询问 Shizuku 实际授权，不依赖成功权限缓存。服务 `.daemon(false)`，只在当前私有 Activity 的显式操作中连接，退出释放，不注册开机广播/闹钟/网络任务，不运行 shell。异常和状态显示不输出任意堆栈、网络数据或主机名到日志。

新页面使用 Android 字符串资源提供简中/英语/日语，跟随系统；这**不是整个应用已经完成多语言**。其余旧 UI 仍有未提取的中文文案。

## 验证范围

- JVM：域名/schema/null/empty、逐阶段 provider 故障注入、外部改动拒绝、不确定结果、先持久化后写入、传输中断后恢复、已知中间值、恢复记录损坏/清除失败。
- API34/35 模拟器：通过 Instrumentation 临时 `adoptShellPermissionIdentity(WRITE_SECURE_SETTINGS)` 使用**真实 Settings provider**写入保留域 `dns-test.invalid` 并精确恢复，finally 再次核对；不向 main manifest 加写设置权限。仅在 `ro.kernel.qemu=1`、无既有恢复记录时运行，不允许对真实设备自动运行这种测试。
- API26：不修改系统 DNS，检查私有 UI/禁用门禁。各 API 校验普通 UID 无法调用 privileged service、打开 UI 不自动绑定、不读写 DNS、记录不随普通 reset/规则导出丢失；新页面 FLAG_SECURE、触点尺寸及三语言资源格式。
- **仍待实际 Shizuku daemon、OEM/多用户/撤权、提供商可达性、实际广告/隐私/耗电/卸载恢复演练验收**。provider 测试不能替代 Shizuku 权限链实机验收，也没有过滤成功率结论。

实现使用本项目代码和既有 MIT Shizuku API，不新增网络库、规则/权重资产或再分发外部订阅。可参考 Android [Private DNS API](https://developer.android.com/reference/android/net/LinkProperties#isPrivateDnsActive()) 的状态区别与 [Shizuku UserService 文档](https://github.com/RikkaApps/Shizuku-API)；这里不把“设置已写入”冒充“连接已经验证”。
