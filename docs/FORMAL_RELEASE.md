# 正式签名与发布

## 当前状态

现有公开 `0.5.0-beta.1` 是临时 Debug 签名测试版，不是正式版。新增的正式发布工作流**不会**降级为 Debug 签名，也不会自动把 Beta 改名发布成 Stable。项目仍有未完成需求，详见 [验收清单](releases/STABLE_ACCEPTANCE.md)。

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

本会话 GitHub 授权查询 Secrets 返回 403，无法确认是否已经设置；不应据此认定 Secrets 为空。若需要由 Agent 管理，请修复 GitHub 授权，而不是发送凭据。

`formal-release` Environment 应设置所需人工审核。工作流解码密钥到临时私有文件、以环境变量向 Gradle 传递密码；结束时清除，不上传密钥。缺任何输入、密码错误或签名指纹不符均失败。Gradle 的 Release 打包任务也拒绝缺签名参数的执行；Debug 构建不依赖 Secrets。

## 流程

1. 完成未完成需求及真实设备验收，填写证据，不可为了过门禁勾选未测项。
2. 更新 `versionCode`（严格递增）与稳定 `versionName`，撰写 `docs/releases/<版本>.md`，更新 README 和许可清单。
3. 当前分支 PR 审核通过、全部检查成功后合并。**工作流不会代替人工审核或自动合并。**
4. 在包含该工作流的默认分支手动运行 **Formal signed release**，输入与源码完全一致的稳定版本（无 `v`）。旧 Beta、非默认分支和未完成验收会被拒绝。
5. 工作流在同一个 SHA 上重新运行完整 Android checks、模拟器检查，再经 Environment 审核，正式签名构建，核对 APK 证书/版本，附 APK、签名报告、精确对应源码、GPL/第三方说明及 SHA256SUMS 创建 Release。
6. 下载后独立验证签名和哈希；在真机测试从上一正式版本升级，并核对 GitHub Release 不带 Prerelease 标志。

已有 Debug 测试版与正式证书一般不同，Android 不允许直接覆盖安装。先导出规则备份，再卸载旧测试版、安装正式版并重新授权。不得宣称用户数据能无损覆盖升级。

本地正式构建：在可信环境设置 `ANDROID_KEYSTORE_PATH`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD` 后运行 `./gradlew assembleRelease`。不要将密码写进 shell 历史或命令行参数。
