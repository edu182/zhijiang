# 纸匠 — APK 构建指南

这份文档解决一个问题：把工程变成能装到手机上的 APK。

本机（编写时的环境）没有 JDK 和 Android SDK，所以这里给出三条路。**推荐第一条**：不装任何开发环境，在 GitHub 云端出包。

---

## 路线 A：GitHub 云端构建（推荐，本机零环境）

适合：电脑不想装 Android Studio，只要一个 APK。

1. 打开 https://github.com/new ，新建一个**公开或私有**仓库，名字随意，例如 `zhijiang`。
2. 把解压后的 `zhijiang` 文件夹里的**全部内容**（包括开头的点文件 `.github`）上传到这个仓库。网页上传可以直接把文件夹拖进去。
3. 打开仓库页面 → 顶部 `Actions` 标签 → 如果提示启用工作流，点 `I understand my workflows, go ahead and enable them`。
4. 点左侧 `构建纸匠 APK` → 右侧 `Run workflow` → 选 `main` 分支 → 点绿色按钮。
   - 如果是第 2 步直接拖文件夹上传，默认分支通常是 `main`；如果是 `master`，工作流也支持。
5. 等 3–8 分钟。构建完成后页面会出现一个 `zhijiang-apk` 的下载项，点开下载 ZIP。
6. ZIP 里有两个文件：
   - `app-debug.apk`：**先用这个**，签名是调试签名，可以直接装。
   - `app-release-unsigned.apk`：未签名，手机默认装不上，需要自己签名后才可分发。

> 没有 GitHub 账号也可以用 Gitee 的 CI，但配置不同；最省事的是注册一个 GitHub 账号。

---

## 路线 B：Android Studio 本地构建（想要改代码时用）

1. 安装 Android Studio（官网下载，安装时勾选 Android SDK）。
2. 打开 Android Studio → `File` → `Open` → 选择 `zhijiang` 文件夹。
3. 首次打开右下角会提示 `Gradle JDK`，选 JDK 17；提示安装 SDK Platform 34 / Build Tools 34.0.0 时点确认。
4. 等底部 `Build` 进度条走完（第一次会下载 Gradle 8.7 和依赖，需要几分钟）。
5. 顶部菜单 `Build` → `Build Bundle(s) / APK(s)` → `Build APK(s)`。
6. 右上/右下会弹出提示，点 `locate` 直接跳到：

   ```
   app/build/outputs/apk/debug/app-debug.apk
   ```

7. 把这个文件传到手机，点击安装；首次需要允许「安装未知来源应用」。

如果想直接连着手机装：手机开「开发者选项 → USB 调试」，数据线连电脑，点 Android Studio 右上角的运行三角形（▶），会自动编译并安装。

---

## 路线 C：命令行构建（已有 JDK/SDK，或想自己配环境）

需要：JDK 17、Android SDK Platform 34、Build Tools 34.0.0。

Windows PowerShell 示例（路径按你自己的安装位置改）：

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat assembleDebug --no-daemon
```

macOS / Linux：

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=$HOME/Android/Sdk
./gradlew assembleDebug --no-daemon
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

用数据线安装：

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## 常见问题

**`SDK location not found`**：在工程根目录新建 `local.properties`，写一行：

```properties
sdk.dir=C\:\\Users\\你的用户名\\AppData\\Local\\Android\\Sdk
```

（macOS/Linux 写 `sdk.dir=/Users/xxx/Library/Android/sdk`）

**Gradle 下载很慢**：用 Android Studio 打开会自动走国内镜像；命令行用户可以把 `gradle/wrapper/gradle-wrapper.properties` 里的 `distributionUrl` 换成腾讯云镜像 `https://mirrors.cloud.tencent.com/gradle/gradle-8.7-bin.zip`。

**装不上，提示「应用未安装」**：先卸载手机上的旧版（可能显示为「净扫」或「纸匠」，包名相同则可直接覆盖安装）；确认手机系统 ≥ Android 8.0（minSdk 26）。开启 OCR 的版本要求 ≥ Android 10（minSdk 29）。

**安装后只有相机权限**：这是设计如此。导入图片和保存文件走系统文件选择器 / MediaStore，不需要存储权限；应用没有 `INTERNET` 权限。

---

## 验证 APK 没有联网能力

```bash
# 查看权限，正常应只有 CAMERA（以及旧系统的读写存储，带 maxSdkVersion 限制）
adb shell dumpsys package cn.paperforge.lite | grep -A20 "requested permissions"

# 反编译后检查 Manifest，不应出现 android.permission.INTERNET
```

工程内自查：

```bash
grep -R "android.permission.INTERNET" .   # 应无输出
```
