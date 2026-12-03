# 第三方组件说明

本项目的业务逻辑、界面与规则为独立实现；开源调研和适配范围见 [docs/OPEN_SOURCE_RESEARCH.md](docs/OPEN_SOURCE_RESEARCH.md)。没有打包李跳跳、GKD 等产品的实现、标识或规则订阅；本项目的导入适配器仅依据公开格式事实独立实现保守子集，用户导入文件的许可由其来源决定。格式调研与不支持范围见 [0.4 功能范围](docs/FEATURES_0_4.md) 与 [0.5 来源/固定版本/许可边界](docs/REFERENCES_0_5.md)。JSON5/选择器/结果确认均独立实现；没有复制净屏、轻跳或 AdSkipper 的实现。

## 运行时依赖

- **Shizuku API / Provider 13.1.5**：MIT，Copyright (c) 2021 RikkaW。
  - 来源：https://github.com/RikkaApps/Shizuku-API
  - 许可全文：[licenses/Shizuku-API-MIT.txt](licenses/Shizuku-API-MIT.txt)
  - 用途：自愿授权的 shell/root UserService、UI Automation 特权引擎与服务生命周期管理。官方 MIT 示例的 Context 构造和保留 AIDL destroy 事务模式有适配使用，保留原许可。
  - 传递依赖以构建时解析结果为准，发布前请生成完整依赖/许可清单。

## 构建与测试工具

- **Gradle Wrapper / Gradle**：Apache License 2.0（[许可全文](licenses/Gradle-Apache-2.0.txt)）；https://github.com/gradle/gradle 。仓库仅包含标准 Wrapper JAR 与启动配置，Gradle 分发包不随源码打包。
- **Android Gradle Plugin / Android SDK**：仅用于构建，适用各自许可。
- **JUnit 4.13.2**：EPL-1.0，测试依赖，不打入 APK；https://github.com/junit-team/junit4 。
- **JSON-java 20240303**：测试依赖，不打入 APK；https://github.com/stleary/JSON-java 。Android 运行时使用系统 `org.json`。

上述说明不代替各依赖的完整许可或发布审核。项目没有包含第三方 APK、反编译产物、付费规则或私有代码。
