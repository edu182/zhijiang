# 纸匠 — OCR 方案说明

将军问「不想 OCR 识别太差，电脑上在用 UMI-OCR」。这里把事实、取舍和可执行路径一次说清。

---

## 1. UMI-OCR 用的是什么

UMI-OCR 官方发行版分两个引擎插件：

| 版本 | 引擎 | 简中默认模型 |
| --- | --- | --- |
| Rapid 版（兼容性好、内存低） | RapidOCR-json | **PP-OCRv4**（v2.0.1 起移除旧的 v3 简中库） |
| Paddle 版（快、占用高） | PaddleOCR-json | PP-OCR 系列 |

RapidOCR 本身是「把 PaddleOCR 模型转成 ONNX，用 ONNX Runtime 推理」的 Apache-2.0 工程，模型版权归百度 PaddleOCR。所以**手机端想尽量接近 UMI-OCR Rapid 版的识别质量，就用 RapidOCR + PP-OCRv4**。

---

## 2. 三条路线，按安全/精度取舍

### 路线一：手机只扫描，电脑用 UMI-OCR 识别（最推荐）

纸匠负责自动找纸边、弯曲校正、导出 PDF/JPEG；把文件传到电脑，用已有的 UMI-OCR 批量识别或生成双层可搜索 PDF。

- 识别质量：**与电脑上完全一样**，没有折损。
- 手机端代价：**零**。不增加权限、不增加体积、不引入 native 代码。
- 适合：对文字准确率要求高、又不希望手机装更多东西的场景。

> 这条路线最符合「安全基线不破、识别质量不降」两个目标。默认构建就是这个模式。

### 路线二：手机端集成 RapidOCR（可选，默认关闭）

工程内已预留开关。开启后使用与 UMI-OCR Rapid 版同源的 PP-OCRv4 模型：

| 模型文件 | 大小 |
| --- | --- |
| `ch_PP-OCRv4_det_infer.onnx` | 4,745,517 字节（约 4.5 MB） |
| `ch_PP-OCRv4_rec_infer.onnx` | 10,857,958 字节（约 10.4 MB） |
| `ch_ppocr_mobile_v2.0_cls_infer.onnx` | 585,532 字节（约 0.6 MB） |
| **合计** | **约 15.8 MB** |

再加两个 native 依赖：OpenCV 4.9.0、ONNX Runtime Android 1.18.0。APK 体积预计增加数十 MB（具体看 ABI 打包结果）。

代价要说清楚：

- `minSdk` 从 26 升到 **29**（Android 10+）。
- 引入 native 库，攻击面比默认版大；好处是版本固定、来源为 Maven Central 官方构件、模型随包内置、**运行时不下载任何东西**。
- 识别质量与 UMI-OCR Rapid 版同源模型，但两者的前后处理和排版合并逻辑不同，**不保证逐字一致**。

### 路线三：ML Kit / 其他专有方案（不建议）

Google ML Kit 中文 bundled 模型体积约 4 MB/脚本/ABI，精度不错，但属于**专有组件、受 Google 条款约束**，且 unbundled 版要联网下载模型。这与「避免高风险设计」的目标冲突，因此没有采用。

---

## 3. 怎么构建 OCR 版

**云端（不用装环境）**：打开仓库 `Actions` → 左侧 `构建纸匠 OCR 版 APK` → `Run workflow`。脚本会从 Apache-2.0 上游拉取源码与模型，编译后上传 APK。

**本地**：

```bash
# 1. 准备上游源码与模型（需要 git）
bash scripts/prepare-ocr.sh          # Windows 用 scripts\prepare-ocr.bat

# 2. 构建
./gradlew -PwithOcr=true assembleDebug --no-daemon
# Windows: gradlew.bat -PwithOcr=true assembleDebug --no-daemon
```

产物：`app/build/outputs/apk/debug/app-debug.apk`，文档页会多出一个「识别文字」按钮。

不带 `-PwithOcr=true` 就是默认精简版，和以前完全一样。

---

## 4. 透明说明

- 上游实现来自 `hzkitty/RapidOCR4j-Android`（Apache-2.0），许可证由 `scripts/prepare-ocr.*` 一并复制为 `ocrlib/UPSTREAM-LICENSE`。
- 该仓库 README 写的 Maven 坐标 `io.github.hzkitty:rapidocr4j-android:1.0.0` 在 Maven Central 与 JitPack **均查不到**，所以工程采用「上游源码作为本地 module」的方式，而不是引用那个坐标。
- 本机网络无法稳定下载上游大文件，OCR 源码与模型由云端脚本拉取；**OCR 版未在本机编译验证**，云端 Actions 是实际构建与验证途径。默认精简版不受影响。
- 两个版本都不申请 `INTERNET` 权限，不会上传图片或文本。
