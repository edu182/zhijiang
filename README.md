# 纸匠 — 离线扫描精简版（原暂用名 PaperForge Lite）

> 独立编写的精简替代实现，**不包含原项目的任何源码、模型、字体或二进制组件**。原项目 https://github.com/HABAI182/paperforge-android 采用 AGPL-3.0-or-later；本工程仅参考其产品定位（本地文档扫描），代码从零实现。

**设计目标：把攻击面压到最小。** 保留「拍照 → 框选裁边 → 存成图片/PDF」这一条主线，删掉所有会产生网络、导出入口、后台组件和跨应用数据交换的功能。

- **怎么做出 APK？** 见 `BUILD.md`，推荐 GitHub 云端构建，本机不用装 JDK/SDK。
- **想要 OCR 又不想识别太差？** 见 `OCR.md`。默认包不含 OCR；另有与 UMI-OCR Rapid 版同源 PP-OCRv4 的可选构建，全程离线。

---

## 零、自动找纸边与弯曲校正

自动找边已补回，但**没有用任何模型或 native 库**：

- 算法链路：Otsu 阈值分割 → 逐行/逐列边界统计 → 抗离群最小二乘拟合四条边 → 四线求交得到四角 → 采样左右边缘曲线。
- 在约 900px 的缩略图上完成，检测失败自动回退到手动拖拽四角，不阻断拍摄。
- 弯曲校正是几何近似：按行插值左右边缘曲线，对透视展平结果做横向位移补偿。适合书页鼓起、拍照角度造成的边缘弯曲；**不是**基于深度的曲面重建，无法恢复被遮挡内容或校正极端卷曲。
- 实现：`DocumentDetector.kt` 与 `ImageProcessor.warpCurved()`。全程本地运算，无模型文件、无 ONNX/OpenCV、无网络。

---

## 一、权限白名单（全部权限，共 3 条）

| 权限 | 声明条件 | 何时申请 | 用途 |
| --- | --- | --- | --- |
| `android.permission.CAMERA` | 所有版本 | 首次进入拍照页面 | 应用内取景拍照 |
| `android.permission.READ_EXTERNAL_STORAGE` | `maxSdkVersion="32"` | Android 12L 及以下，首次点「从文件导入」 | 旧系统读取本地图片 |
| `android.permission.WRITE_EXTERNAL_STORAGE` | `maxSdkVersion="28"` | Android 9 及以下，首次导出 | 旧系统写公共下载目录 |

**没有声明**：`INTERNET`、`ACCESS_NETWORK_STATE`、`READ_MEDIA_IMAGES`、定位、麦克风、蓝牙、通讯录、短信、电话、前台服务、唤醒锁、振动、NFC、后台位置。

要点说明：

1. **Android 13+ 只申请相机权限。** 图片导入走系统文件选择器（SAF），导出走 `MediaStore.Downloads`，两者在分区存储下都不需要存储权限。刻意不申请 `READ_MEDIA_IMAGES`，避免获得整个相册的读取权。
2. **没有 `INTERNET` 权限**，因此系统层面就阻止了应用联网；即使第三方库被注入也无法建立网络连接。
3. **无被动入口**：`AndroidManifest.xml` 里没有 `service`、`receiver`、自定义 `permission`、`queries`，也没有 `VIEW`/`SEND` 意图过滤器。唯一 `exported="true"` 的组件是主 Activity，且只接收 `MAIN`/`LAUNCHER`。
4. **系统分享是单向、主动、临时的**：唯一的 `provider` 是 `FileProvider`（`exported="false"`、无意图过滤器）。只在用户点「分享」时，把当前文档的临时副本写入 `cacheDir/share`，经 `file_paths.xml` 白名单授予目标应用**一次性读权限**。不暴露私有文档目录、不授予写权限、不接收任何外部 intent。
5. **禁止后台外流**：`allowBackup="false"`、`fullBackupContent="false"`、完整的数据提取规则排除 root/database/sharedpref/external。除用户主动点击分享外，应用不会向外发送任何数据。

---

## 二、与原项目的功能对照

### 保留

- 应用内相机取景、拍照、闪光灯开关、点击对焦
- 从文件导入图片（SAF，可多选）
- 自动找纸边 + 手动拖动四角兜底 + 透视展平（纯 Kotlin 单应性矩阵与双线性采样）
- 轻度弯曲校正（按左右边缘曲线做几何补偿）
- 旋转 90°、黑白、自动对比度增强
- 多页文档管理（应用私有目录，本地 JSON 索引）
- 默认自动保存：处理完一页直接写入当前文档，无「保存/继续」决策弹窗；按钮只显示 `存 N 页`
- 单页管理：删除本页、上移、下移；文档重命名；文档列表缩略图；重拍当前页
- 合并文档：多选文档按扫描时间顺序拼成一个新文档，原文档保留、操作可逆
- 导出 PDF（系统 `PdfDocument`）、导出 JPEG 到下载目录
- 系统分享：文档页「分享」可选 PDF / 图片，交给系统面板；仅临时副本、一次性读授权（见第一节第 4 条）

### 移除（按风险归类）

| 类别 | 移除项 | 原因 |
| --- | --- | --- |
| 网络 | 应用内检查更新、GitHub/镜像下载、SHA-256 与签名校验下载器 | 引入网络出口与下载执行面 |
| 网络 | 局域网浏览器访问服务 | 开放本地监听端口，暴露文档给同网段设备 |
| 网络 | 自定义 AI 接口地址/密钥配置、字体在线下载 | 会把选中文字发送出去；下载器扩大攻击面 |
| 跨应用 | `VIEW`/`SEND` 意图**接收**、内容 URI 文档打开、插件进程（`cn.paperforge.office` 等）与 `queries` | 外部输入入口与跨进程调用面 |
| 系统组件 | 快速设置磁贴 `ScanTileService`、桌面小组件 `ContinueReadingWidget`、导出型 `LibraryTransferProvider` | 不必要的 `exported` 组件与后台入口 |
| 识别 | ML Kit / PaddleOCR / ONNX 模型、OCR 校对、票据字段提取、CSV/XLSX 导出 | 专有组件与大模型资产；超出核心扫描需求 |
| PDF | PDF 阅读/批注/文字编辑/合并拆分/水印/去水印/格式转换 | 大幅增加解析不可信 PDF 的攻击面与依赖体积 |
| 其他 | 备份恢复、文件夹批量命名、压缩包、云同步、字体管理 | 非核心功能 |

---

## 三、数据流

```text
相机(CAMERA) ─┐
              ├─> 缓存原图 ─> 手动四角框选 ─> 透视展平/增强 ─> 应用私有目录
文件(SAF/旧权限)┘                                              │
                                                              ├─> PdfDocument ─> MediaStore.Downloads
                                                              └─> JPEG ────────> MediaStore.Downloads
```

图片只在应用私有目录与系统下载目录之间流动；没有上传、没有后台服务、没有应用间共享接口。

---

## 四、构建

环境：JDK 17、Android SDK Platform 35、Android Gradle Plugin 8.5.2、Kotlin 1.9.24。

```bash
# 方式一：命令行
./gradlew :app:assembleRelease     # Windows: gradlew.bat :app:assembleRelease

# 方式二：Android Studio 打开本目录，等待同步后 Build > Generate Signed Bundle / APK
```

产物：`app/build/outputs/apk/release/app-release-unsigned.apk`。首次安装需自行签名；`debug` 构建可直接用 `./gradlew :app:assembleDebug` 安装验证。

依赖仅在**编译期**从 Google Maven / Maven Central 拉取；运行时无任何网络访问。

> 交付状态：源码已完成 XML 格式与括号配对静态检查；生成环境未预装 JDK/Android SDK，因此未在交付端执行 Gradle 编译。请用 Android Studio（建议 Arctic Fox 及以上 / 支持 AGP 8.5）同步后构建。

---

## 五、权限自查方法

```bash
# 1. 查看最终合并后的权限（应只有 3 条）
adb shell dumpsys package cn.paperforge.lite | grep -A 20 "requested permissions"

# 2. 查看导出 Activity（应只有 MainActivity）；FileProvider 非导出，不会出现在活动表
adb shell dumpsys package cn.paperforge.lite | grep -A 10 "Activity Resolver Table"

# 3. 运行期抓包，正常操作全程应无外联
adb shell "cat /proc/$(pidof cn.paperforge.lite)/net/tcp" 2>/dev/null || true
```

源码级核对：搜索 `INTERNET`、`HttpURLConnection`、`OkHttp`、`Retrofit`、`Socket`、`WebView`、`WorkManager`、`Timer` 等关键词，结果应为空。

---

## 六、已知限制（刻意为之）

- 自动找边依赖画面与背景的亮度反差；玻璃反光、同色纸张、极暗环境下可能失败，此时需手动拖四角。
- 弯曲校正只处理左右边缘的几何弯曲，不是基于深度的曲面重建；无法恢复遮挡内容或极端卷曲。
- 默认无 OCR、无文字搜索、无票据结构化（方案对比见第八节）。
- 无 PDF 阅读与编辑，导出后交给系统或其他应用打开。
- 单张图片上限按 2200px 长边解码，超长图会先降采样；适合 A4 文档，不适合大幅面工程图。
- 导出到下载目录使用 `纸匠` 子目录名。

---

## 七、目录结构

```text
zhijiang/
├── app/src/main/AndroidManifest.xml        # 权限白名单与组件最小化
├── app/src/main/java/cn/paperforge/lite/
│   ├── MainActivity.kt                     # 首页、文档列表
│   ├── CameraActivity.kt                   # CameraX 取景与拍照
│   ├── EditActivity.kt                     # 多页编辑流程
│   ├── DocumentActivity.kt                 # 预览、追加页、导出
│   ├── CropOverlayView.kt                  # 四角框选交互
│   ├── DocumentDetector.kt                 # 纯算法自动找纸边
│   ├── ImageProcessor.kt                   # 本地图像算法（含弯曲校正）
│   ├── PdfExporter.kt                      # 系统 PDF 生成
│   ├── MediaExport.kt                      # MediaStore / SAF
│   ├── DocumentStore.kt                    # 本地文档索引
│   └── FilePermissionRequester.kt          # 旧系统文件权限
└── app/src/main/res/                       # 布局、主题、图标
```

---

## 八、离线 OCR：体积、许可与替代方案

有离线版，而且不止一种。关键取舍是**模型体积**与**是否必须引入 native 库**：

| 方案 | 离线方式 | 增量体积 | 许可 | 评价 |
| --- | --- | --- | --- | --- |
| ML Kit Text Recognition v2，中文 **bundled** | 模型静态链接进 APK | 约 4 MB / 脚本 / ABI | **专有**，受 Google ToS 约束 | 识别质量最好；unbundled 版仅 260 KB，但模型由 Play 服务动态下载，不满足「不联网」 |
| Tesseract + `tessdata_fast/chi_sim` | 语言包放进 assets | 模型 **2.47 MB** + native 库（tess-two 单 ABI 约 8–10 MB） | Apache-2.0 | 完全离线、体积最小；中文准确率一般 |
| PaddleOCR PP-OCRv3 slim（Paddle Lite） | 模型放进 assets | 模型 **5.9 MB** + native 库 | Apache-2.0 | 完全离线、中文较好；需 JNI/native |
| PaddleOCR PP-OCRv4 | 模型放进 assets | det 约 3.5 MB + rec 约 6.5 MB ≈ **10 MB** + native 库 | Apache-2.0 | 准确率更高，体积与攻击面也更大 |
| 纯规则自研 OCR | — | 0 | — | 不现实；汉字识别必须有模型 |

体积数据核实来源：Google ML Kit 官方文档；GitHub `tesseract-ocr/tessdata_fast`（chi_sim.traineddata = 2,469,156 字节）、`tessdata_best`（13,077,423 字节）、`tessdata`（44,366,093 字节）；PaddleOCR 官方移动端模型表。

**本工程的取舍**：默认不集成 OCR，保持「零模型、零 native、零网络」。如果确实需要，建议按优先级选：

1. 追求最小体积和纯开源许可 → `tessdata_fast + tess-two`，接受中文准确率；
2. 追求中文准确率 → PaddleOCR slim，接受 native 库带来的额外攻击面；
3. 不要把 unbundled ML Kit 当作离线方案——它会在首次使用时联网下载模型。

---

## 九、原项目高风险设计的具体规避

依据原项目公开的 `docs/PROVENANCE.md` 与 `docs/ARCHITECTURE.md` 自述，逐条对应本工程的处理：

| 原项目风险点 | 本工程规避方式 |
| --- | --- |
| 曾从商业 App 的 native 库提取 `border.mnn` / `dewarp.mnn` / `detail.mnn`；工作树虽已移除，但仍在公开 git 历史和已发布 APK 中 | 零模型文件、零 native 库；自动找边是本次独立编写的 Kotlin 算法，不存在可追溯的提取来源 |
| `OutlineTracker` 曾改编自 recovered code；部分代码写于阅读竞品静态分析之后，作者自述无法证明 clean-room | 全部代码本次从零编写，未使用反编译产物、竞品分析记录或恢复代码 |
| 曾自动去除特定厂商水印（针对品牌） | 不实现任何水印去除，不针对任何厂商 |
| 使用专有的 Google ML Kit，以及 AGPL-3.0 的 MuPDF | 仅依赖 Apache-2.0 的 AndroidX / CameraX；无 AGPL、无专有运行时组件 |
| 动态下载模型与字体、应用内更新器与镜像下载、局域网浏览器服务 | 无 `INTERNET` 权限，无下载器，无本地监听端口 |
| WorkManager 后台任务、FileProvider 对外暴露文档库、跨进程撤销、含 OCR/批注/签名的备份 ZIP | 无后台任务、无跨进程组件、无备份；FileProvider 仅用于用户主动分享临时副本，路径白名单限定 `share/` |
| 使用 PDFBox 解析不可信 PDF | 不解析 PDF，只生成 PDF |

---

## 十、应用命名

**定名：纸匠**（当前工程已采用）。两字，指向纸质文档处理；「匠」强调裁边、展平等精修动作。

改应用显示名只需修改 `app/src/main/res/values/strings.xml` 里的 `app_name` 一行。下载目录名在 `MediaExport.kt`，剪贴板标签在 `OcrFeature.kt`，包名 `cn.paperforge.lite` 保持不变，以保证升级安装不丢数据。
