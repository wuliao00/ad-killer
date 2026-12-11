# L4–L6 模型选型与证据（已接入手动OCR，自动链未完成）

## 已核验的 L6 候选

选择 **PaddlePaddle PP-OCRv6_small_rec，经 RapidOCR 3.10.0 分发的 ONNX 识别权重**，
仅用于将已经定位、裁剪的单行 ROI 转成文字，不使用它寻找或点击广告。

- 固定来源：[RapidOCR 3.10.0 源码](https://github.com/RapidAI/RapidOCR/tree/bd941dae09da793e76c6ba15c7aaf40f8424232a)。
- 使用固定 PyPI wheel，而不是运行时跟踪 main、下载未固定的模型 URL。
- wheel SHA-256：`2fc34e26cd0f48514804a94f8832283039c7334076bff60768b1fed9ad068050`。
- 权重文件实际 **21,234,383 字节**，SHA-256：
  `6f327246b50388f3c176ae304bd95767ea6dc0c9ae92153ef8cbe210b3c14884`。
- **权重许可单独核验**：wheel 中的 `MODEL_LICENSES.md` 明确列出该文件和相同哈希，声明
  PaddleOCR 权重权利人与 RapidOCR 代码是不同作品，该列出的权重适用 Apache-2.0。
  不是仅根据仓库顶层 LICENSE 猜测模型许可。保存候选文件时也保存该声明与完整许可证。
- Apache-2.0 可与本项目 GPL-3.0 结合，但后续若随 APK 分发，必须附完整许可证、权利归属、
  模型来源与修改说明；下文Android增量已将固定权重与ONNX Runtime放入APK。
- 验证固定 manifest：[models/recognition-candidate.json](../models/recognition-candidate.json)。
  此处的许可核验不授权重新分发训练集、第三方应用截图或未列出的其他权重。

## 实际运行结果及限制

用真实权重在 Linux 沙箱 CPU、ONNX Runtime 1.23.2 上执行；明确设置 intra-op 2 线程、
inter-op 1 线程及 sequential 模式。真实输入为 BGR、float32、NCHW、48 像素高、
`[-1,1]` 归一化；字典直接取权重内嵌 metadata，含 CTC blank/space 共18,710类。

用 OFL-1.1 的 Noto Sans SC/JP 生成自有合成文字行，实际识别 `Skip ad`、`跳过广告`、
`スキップ`、`Install`、`领取奖励` 均与输入一致；错误通道数输入被运行时拒绝。
后两项只证明 OCR 不会自动拒绝危险语义，**绝不能**根据高置信度授予动作权限。
下载/模型内容损坏、许可证哈希不符或模型未在权重声明中列出均失败关闭。

记录：[原始桌面验证报告](evidence/ocr-desktop-candidate.json)。包括 session 创建耗时、
各场景首次推理和随后10次进程 CPU/墙钟 P50/P95；报告不包含用户截图或设备标识。
**这些是合成执行/预处理验证，不是广告识别准确率、Android 延迟或功耗验收。**
21.2 MB 的识别网络也不能冒称 L5 nano 检测器。

复现（开发电脑，应用本身仍没有联网权限）：

```sh
python3 -m pip install --target .cache/model-verification/python onnxruntime==1.23.2 pillow==12.0.0
PYTHONPATH=.cache/model-verification/python python3 scripts/verify_recognition_model.py --smoke
```

需要配置好的 `gh` 读取固定公开 Git blob，以核对并取得两种字体及 OFL 许可。
下载内容与 Python 环境仅在 `.cache/`，已加入 Git ignore，不作为 Android assets 或测试 APK。
不带 `--smoke` 只核验下载、大小、哈希、权重许可及损坏拒绝，不虚构推理通过。

## 未通过的其他验收项

- **L4 广告专用小 CNN、L5 广告专用 nano 检测器：尚无已核验可用的权重/标注集。**
  不能把通用物体 YOLO、随机网络、仅用合成按钮训练的分类器或演示模型当成广告模型。
  没有选用 AGPL Ultralytics，也没有加入 ML Kit。
- 尚未建立包含“跳过/关闭/领奖/安装/支付”等相似控件的、可合法使用且按应用分组留出的
  真实广告数据集；不能发布准确率、召回率或“零误触”结论。
- Android ONNX Runtime 的 ABI/体积、真实图像缩放、延迟、两线程、惰性加载与闲置60秒释放
  仅有下文x86_64模拟器固定fixture验证，尚无真机/ARM/功耗验收。没有完成自动 L3–L6 共帧、只在 L1/L2 失败后截图、完整上下文成功记忆。
- 在上述工作及授权/安全/隐私回归通过前，不将此候选连接到 NodeEngine 点击路径。
  模型选型核验取得进展，不代表用户要求的完整视觉级联已经交付。


### 已排查但未作为 L4/L5 接入的来源

查阅 [UIED 固定源码0a9862a7](https://github.com/MulongXie/UIED/tree/0a9862a7be69c9fd157e19c825a5a9e815f201cd)：
顶层代码 Apache-2.0；`cnn/Config.py` 列出 Text/Non-Text 等通用类别及作者本地模型路径，
`cnn/CNN.py` 的训练路径使用 ResNet50/ImageNet 与通用 GUI 类别，并非广告跳过分类器。
README 的现行文字检测路径要求 Google Cloud OCR key，旧权重链接指向外部 Drive。
不采用云 OCR，也不请求用户提供该 key；未下载或重新分发不明许可的外部数据/权重。
这只能作为 GUI 元素算法参考，不能当成已训练、可核验的“小 CNN 跳过广告模型”。

GitHub 关键词检索未找到经本次核验的广告专用 nano 权重/合法标注集，**不等于证明所有
公开来源都不存在**。选型缺口仍保留，不以通用 COCO 检测器、AGPL 包或合成分类器替代验收。

## Android 手动识别接入增量（模拟器OCR通过，保留历史矩阵失败）

现已编写CPU-only Android运行时和私有预览独立入口。构建按原候选固定身份生成model asset，
并随包带权重专属声明/Apache2全文；无运行时联网。ORT Android1.23.2固定源
`a83fc4d58cb48eb68890dd689f94f28288cf2278`，MIT及完整第三方声明入licenses，身份/输入输出约定见
[models/android-recognition.json](../models/android-recognition.json)。没有新增其他检测/分类权重、训练集或字体资产。

[447d6b8 / run47975376527证据](evidence/ocr-android-447d6b8-ci.json)记录关闭CPU arena与memory-pattern后的
真实JNI：API26/34/35 x86_64模拟器的5条中英日/安装/领奖自绘文字严格匹配、冷加载/复用、真实idle关闭，
API34/35另通过预览按钮/选择清除和配置不变。不是ARM测试或真实广告准确率。
**整轮结论是failure**：API35 locales严格组件SAMPLE TIME（wall159822270ns/CPU6161128ns，
queueWait135417610ns；仅debug括号统计，不证明host/GPU/GC根因）。API26/34整轮通过。
没有改预算、调优线程优先级、重试或删断言。
不将其中可正确读出的Install/领取奖励当作允许操作；应用根本没有将此输出接入动作路径。
历史[7c970e5](evidence/ocr-android-7c970e5-ci.json)全绿但使用arena-enabled配置；
[e6f8649](evidence/ocr-android-e6f8649-ci.json)有独立API35组件TIME失败；90e8990/run47974740658全绿也不是当前配置的稳定证明。
单轮只有一次冷加载/四个不同复用案例，不计算P50/P95或发布性能优越结论；idle观察原点在UI/调用完成后，
约59秒观察值不等于提前于60秒策略关闭。完整矩阵/失败均保留，不能只挑通过轮次。
完整自动视觉链、广告专用L4/L5合法数据/权重、真实广告留出集精度及真机功耗仍受原门禁阻止交付。


最新完整验证是[4f4bbda / run47981409420 attempt1](evidence/ocr-android-4f4bbda-ci.json)：
三API的15阶段/77图和build/JVM/Lint全部成功，包括新只读三语设备排查页。
该SHA原生运行时保持CPU arena/memory-pattern关闭，5条OCR及idle关闭均通过。
更新manifest只引用这个已测试SHA；不把随后的证据/文档提交冒称为该run构建。
单次全绿没有解决先前组件/selector TIME的根因，不撤销上文失败，不增加预算或重跑挑绿，
也不能把x86_64自绘fixture结果升级为ARM、广告准确率、真机Shizuku/OEM或功耗验收。
