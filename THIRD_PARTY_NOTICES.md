# 第三方组件说明

本项目自新增 GKD 参考编译器起以 GPL-3.0 发布（见 [LICENSE](LICENSE)）。业务逻辑、界面与内置安全规则为独立实现；开源调研和适配范围见 [docs/OPEN_SOURCE_RESEARCH.md](docs/OPEN_SOURCE_RESEARCH.md)。没有打包李跳跳实现、GKD 标识或第三方规则订阅；现包含下述明确授权的 GKD 选择器源码；本项目的导入适配器仅依据公开格式事实独立实现保守子集，用户导入文件的许可由其来源决定。格式调研与不支持范围见 [0.4 功能范围](docs/FEATURES_0_4.md) 与 [0.5 来源/固定版本/许可边界](docs/REFERENCES_0_5.md)。JSON5/保守执行选择器/结果确认独立实现；工具页参考编译器使用下列 GPL 源码；没有复制净屏、轻跳或 AdSkipper 的实现。

## GKD 参考编译器与新增运行时

- **GKD gkd-selector**，固定 `v1.13.2` / `301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d`，GPL-3.0。源代码、改动说明与逐文件来源哈希保存在 [selector/NOTICE.md](selector/NOTICE.md)、`selector/upstream.json` 和 `selector/src/main/kotlin/li/gkd/selector`。仅接入诊断功能，不宣称完整订阅执行。许可：[licenses/GKD-GPL-3.0.txt](licenses/GKD-GPL-3.0.txt)。
- **RE2/J 1.8**，BSD-3-Clause，[许可](licenses/RE2J-LICENSE.txt)，https://github.com/google/re2j 。限制回溯攻击；不支持的正则显式拒绝。
- **Kotlin stdlib 2.1.21**，Apache-2.0，[许可](licenses/Kotlin-Apache-2.0.txt)，https://github.com/JetBrains/kotlin 。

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

版本名称模式v11也直接复用同一RE2/J1.8依赖和BSD-3-Clause许可，无新增模型、权重或第三方规则资产。
对比固定GPL GKD301e7e0的StringMatcher/RuleScopePolicy语义后独立编写本地有界适配；不是完整Java正则兼容。

## Optional developer-only OCR candidate verification (not bundled in Android APK)

`models/recognition-candidate.json` and `scripts/verify_recognition_model.py` pin a RapidOCR 3.10.0
wheel and the PaddlePaddle PP-OCRv6_small_rec-derived ONNX artifact. The wheel's separately hashed
MODEL_LICENSES.md explicitly covers that exact weight hash under Apache-2.0, with attribution to
Baidu/PaddleOCR rights holders; RapidOCR code is separately copyrighted by the RapidOCR Authors.
The opt-in script saves that notice and full Apache-2.0 text alongside the ignored local download.
No model/runtime binary or training dataset is redistributed in the repository/APK by this change.

Synthetic verification uses unmodified Noto Sans SC/JP fonts from google/fonts, OFL-1.1, copyright
2014–2021 Adobe (reserved font name “Source”); their fixed Git blobs and SHA-256 hashes are recorded.
The script saves the full OFL notice beside these ignored local downloads. Fonts are not APK assets.
Python ONNX Runtime (MIT) and Pillow (MIT-CMU) are optional developer-installed verification tools,
not new Android dependencies. See docs/MODEL_SELECTION.md for sources, exact hashes and limits.
This candidate review does not authorize other weights, datasets or third-party screenshots, and
is not evidence of a working Android visual cascade or an ad-specific model.

## Offline Android recognition-only path (implementation under device validation)

- **ONNX Runtime Android 1.23.2**, MIT, Microsoft Corporation. Fixed source tag `v1.23.2`,
  commit `a83fc4d58cb48eb68890dd689f94f28288cf2278`, Maven coordinate
  `com.microsoft.onnxruntime:onnxruntime-android:1.23.2`. Unmodified runtime dependency.
  Full upstream MIT and third-party notices: `licenses/ONNX-Runtime-MIT.txt` and
  `licenses/ONNX-Runtime-ThirdPartyNotices.txt` (the latter includes components not enabled
  in the Android CPU build; it is not a claim that GPU/cloud providers are used).
- The Android build now stages the **unchanged** reviewed PP-OCRv6 small recognition ONNX
  from the exact RapidOCR wheel above. `scripts/prepare_ocr_assets.py` verifies wheel,
  model and weight-specific license identities before staging ignored generated assets.
  `OCR-MODEL-LICENSES.md` and the complete `OCR-Apache-2.0.txt` ship with the weight and are
  accessible in the license menu, alongside runtime notices. Weights remain copyright
  Baidu/PaddleOCR rights holders; no training data, font or third-party app image is bundled.
- Independent Java pixel-centre bilinear BGR preprocessing and greedy CTC decoding adapt
  the published input/output contract. No upstream training code or arbitrary custom operators.
  This does not make the network an ad detector or authorize any action.

This section supersedes the earlier historical statement that the desktop-verifier increment
added no Android dependency/assets. Desktop reports remain desktop-only evidence. Actual
Android inference, ABI/size, idle release and physical-device/power acceptance must be read
from the corresponding code-SHA test results, not inferred from artifact licensing.
