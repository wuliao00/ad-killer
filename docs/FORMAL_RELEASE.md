# 正式签名与发布

## 当前状态

`0.5.0-beta.1` 是历史临时 Debug 签名测试版；`0.6.0-beta.1` 与 `0.7.0-beta.1` 使用正式签名密钥发布（Prerelease）。`0.7.0` 由项目所有者在知悉 `docs/releases/STABLE_ACCEPTANCE.md` 中若干真机验收尚未完成的情况下，明确决定作为正式版发布；该决定与逐项状态记录在 `docs/releases/STABLE_ACCEPTANCE.md`，未完成与风险仍完整列于 `docs/releases/0.7.0.md`。正式发布工作流**不会**降级为 Debug 签名，也不会自动把 Beta 改名发布成 Stable。

## 由仓库管理员配置 Secrets

GitHub 仓库 Settings → Secrets and variables → Actions（或 `formal-release` Environment）中添加：

| Secret | 内容 |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | 既有正式 JKS/PKCS12 文件的 Base64 内容 |
| `ANDROID_KEYSTORE_PASSWORD` | keystore 密码 |
| `ANDROID_KEY_ALIAS` | 正式私钥别名 |
| `ANDROID_KEY_PASSWORD` | 该私钥的密码 |
| `ANDROID_SIGNING_CERT_SHA256` | 该正式证书的 SHA-256 指纹，允许冒号；64 位十六进制 |

不要将这些值放入聊天、源码、Issue、日志或 PR。请在自己可信的电脑上用 `keytool -list -v -keystore <自己的文件>` 核对指纹。不要生成一把新钥匙冒充既有密钥。妥善离线备份。

5 个 `ANDROID_*` Actions Secrets 与 `formal-release` Environment 已配置（2026-12-13）。Secrets 只能写、不能读回，唯一可恢复材料是离线备份的 keystore；证书 SHA-256 为 `91040ef1ed610bd6d9c43f5e4a1a2df3b1b7da7c54b175f59648b623e6a1a204`。

`formal-release` Environment 应设置所需人工审核。工作流解码密钥到临时私有文件、以环境变量向 Gradle 传递密码；结束时清除，不上传密钥。缺任何输入、密码错误或签名指纹不符均失败。Gradle 的 Release 打包任务也拒绝缺签名参数的执行；Debug 构建不依赖 Secrets。

## 签名密钥丢失重建（首次正式签名）

本仓库此前从未发布过任何用正式密钥签名的版本（现有公开 `0.5.0-beta.1` 为临时 Debug 签名测试版）。
因此当正式签名材料（keystore 文件、密码、别名、证书指纹）**彻底丢失、无法从任何备份恢复**时，
生成**首把**正式签名密钥是正当的一次性决断，不会破坏任何真实用户的升级连续性——因为不存在被旧正式签名锁住的用户。

**适用前提（须同时满足）**：

1. 已确认无法从任何备份（旧电脑、U 盘、密码管理器、邮箱等）找回原始正式密钥材料；
2. 尚未用正式密钥发布过任何版本（本仓库满足：从未发布过正式签名版）。

**一旦用这把新密钥发布了任何版本，它即成为“既有正式密钥”**：必须立即离线备份 keystore 文件与密码；
日后若再丢失，将导致已安装用户无法覆盖升级，届时**不得**再生成新密钥冒充，只能按签名连续性流程处理。

**操作步骤（在你自己可信的电脑上执行，不要在 CI / 沙箱 / 聊天中生成）**：

1. 确认已安装 JDK（含 `keytool`）。
2. 运行 `scripts/gen_signing_key.sh`（可选传入输出路径，默认 `signing.jks`）。脚本交互式输入
   keystore 密码、私钥密码、别名，生成 PKCS12 keystore，并在**本机终端**打印 5 个 Secret 值。
3. 立即把 keystore 文件离线备份（U 盘 / 加密存储），这是唯一可恢复的密钥材料。
4. 在 GitHub Settings → Secrets and variables → Actions 添加脚本打印的 5 个 Secret；
   创建并批准 `formal-release` Environment（所需人工审核）。
5. 备份后在本机删除临时 keystore 文件。

**安全约束**：脚本与文档不含任何硬编码密钥值；密码 / 别名交互输入，不写命令行参数。
生成的 5 个值只显示在本机终端，**不得**发到聊天、源码、Issue、日志、PR，也不得留在 CI / 沙箱等
可能被持久化的位置。`ANDROID_SIGNING_CERT_SHA256` 取自新证书的实际指纹，工作流会据此核对签名一致性。

## 流程

1. 完成未完成需求及真实设备验收，填写证据，不可为了过门禁勾选未测项。
2. 更新 `versionCode`（严格递增）与稳定 `versionName`，撰写 `docs/releases/<版本>.md`，更新 README 和许可清单。
3. 当前分支 PR 审核通过、全部检查成功后合并。**工作流不会代替人工审核或自动合并。**
4. 在包含该工作流的默认分支手动运行 **Formal signed release**，输入与源码完全一致的稳定版本（无 `v`）。旧 Beta、非默认分支和未完成验收会被拒绝。
5. 工作流在同一个 SHA 上重新运行完整 Android checks、模拟器检查，再经 Environment 审核，正式签名构建，核对 APK 证书/版本，附 APK、签名报告、精确对应源码、GPL/第三方说明及 SHA256SUMS 创建 Release。
6. 下载后独立验证签名和哈希；在真机测试从上一正式版本升级，并核对 GitHub Release 不带 Prerelease 标志。

已有 Debug 测试版与正式证书一般不同，Android 不允许直接覆盖安装。先导出规则备份，再卸载旧测试版、安装正式版并重新授权。不得宣称用户数据能无损覆盖升级。

本地正式构建：在可信环境设置 `ANDROID_KEYSTORE_PATH`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD` 后运行 `./gradlew assembleRelease`。不要将密码写进 shell 历史或命令行参数。


## 显式测试候选与稳定候选元数据

`docs/releases/TEST_CANDIDATE.json` 声明当前候选。`channel=prerelease` + `complete=false` 只接受
与源码完全一致的 `alpha.N/beta.N/rc.N` 版本与 versionCode；`channel=stable` + `complete=true`
只接受与源码完全一致的稳定版本，并要求 `docs/releases/STABLE_ACCEPTANCE.md` 中没有未勾选项。
两种候选都要求包含未完成/风险/安装签名/手动测试步骤的完整说明。

- 普通push不签名/发布。仅当前分支的**明确包含 `[test-release]` 标记的push提交**，或手动Android
  workflow输入精确`test_release_version`才启动。复用稳定工作流时不触发此路径。不得通过反复改标记掩盖失败。
  `test-candidate` 路径仍是 prerelease-only：遇到 stable 候选会直接拒绝，稳定版只走 `Formal signed release`（release.yml）。
- 先完成同SHA编译/JVM/Lint/安全断言/源码与合并manifest/API26/34/35/36全矩阵，再进入同一个
  `formal-release` Environment（所需审核仍有效）。签名Secrets与前文相同；缺失/不符立即失败，无Debug回退。
- 使用正式密钥构建非debuggable release APK，严格核对包名、版本号/code、min26/target35、单一预期
  证书和v2签名；绝不生成新密钥。密钥仅该签名step环境可见，退出trap与always清理双重删除临时文件。
- 在同runner重签**仅用于测试**的instrumentation APK（非debuggable目标需要相同证书），签名后立即删除
  密钥，再在API35重跑同一完整smoke脚本。测试APK仅临时runner使用，不作为Actions产物或Release附件，
  结束/失败均删除；fixture仍单独测试包，不随Release分发。Debug全矩阵不冒充签名APK的API26/34测试。
- 对签名APK在设备测试前后核对同一SHA256，不在测试后重建。成功才打包同SHA源码、GPL/第三方声明、
  兼容性元数据、证书报告、`test-evidence.json`、说明和所有附件SHA256；不分发无授权原始订阅。
- 发布job仅下载该成功产物，重新核对checksums与SHA/run/version/Prerelease证据。原子创建指向被测
  SHA的新tag（已存在即失败），先创建draft+Prerelease并上传所有附件，再公开。禁止clobber/覆盖资产，
  不标Latest，不改旧Release/稳定门禁。失败可能留下tag或draft，不会自动覆盖/删除后重试。

若Secrets缺少/Environment待审核/签名APK回归失败，只有候选源码，**不能称为已经发版**。具体结论以
当前SHA运行及Release证据为准。此路径只是让未完成功能可公开测试，不是“全部完成”或正式版许可；
PR继续保留，真机Shizuku/功耗/奖励返回/签名升级等未测项必须继续列明。


### 配置可用性诊断（仅名称）

若签名准备失败但当前GitHub集成不能列举Secrets，可在同一分支提交显式`[signing-check]`标记，
只运行独立的Environment内可用性诊断。它仅报告上述5个名称哪些为空/不可用，不显示、解码、
保存或校验任何值，不构建、不签名、不发版；通过也不能证明密钥/密码/指纹正确。没有`[test-release]`
标记就不会触发测试发布。不要把密钥/密码发给Agent或聊天；请仅在GitHub设置内修正名称/Environment权限。
