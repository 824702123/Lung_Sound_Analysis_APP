# Lung_Sound_Analysis_APP

离线 Android 肺音研究原型（应用名：**Lung Sound Analysis**）。应用在本机完成音频接收、
10 秒窗口切分、波形与 gammatonegram 显示、LiteRT 模型推理、项目管理和结果查看，
不上传音频或分析结果。

版本：`0.1.0`（研究原型）

> **研究原型，不是医疗器械**
> - 本项目未经临床验证，不能用于诊断、治疗或急救决策。
> - 源码内置的 3 个 TFLite 模型是随机初始化、未训练的演示权重，输出没有医学意义。
> - 请只导入你有权使用的模型和数据；不要向本仓库提交患者录音或可识别健康信息。

English: an offline Android research prototype for lung-sound capture, playback,
10-second windowing, gammatonegram visualization, LiteRT inference and local project
management. It is not a medical device and the bundled demo weights are untrained.

## 功能概要

- 本地音频（WAV / MP3 / M4A / AAC）导入、重采样和 10 秒分段；
- Mintti Smartho-D2 BLE 听诊器扫描、连接和实时音频接收；
- 波形、gammatonegram 图、三类概率结果和推理后端显示；
- 项目保存、历史查看、录音回放、进度拖动、自动翻页和时间输入跳转；
- 项目重命名、单项目/批量 zip 分享、项目 zip/裸 WAV 载入、批量删除；
- 模型选择、导入、重命名、删除、搜索、批量删除和演示模型恢复；
- 浅色/深色显示、中文/英文界面；
- 研究用实验模式（仅使用你自行提供且已获授权、符合应用目录要求的数据）；
- 上下左右四边滚动边界渐变提示。

## 下载与安装

正式的已签名 APK 发布在 [GitHub Releases](https://github.com/824702123/Lung_Sound_Analysis_APP/releases)，
不提交到 Git 仓库。仓库源码和内置演示模型均可从 Release 对应 tag 复现。

用户安装步骤：

1. 打开本仓库的 **Releases**，下载最新签名 APK；
2. 在手机上允许浏览器或文件管理器“安装未知应用”；
3. 安装并打开 **Lung Sound Analysis**；
4. 首次启动后可按内置演示模型熟悉界面，或从设置 → 载入的模型导入自己的 TFLite 模型。

本应用没有上架 Google Play，因此首次安装会出现 Android 的未知来源确认和可能的 Play Protect 提示。
应用不会自动更新，用户需要从 Releases 下载新版本覆盖安装。

本地开发时可以直接安装 debug 构建：

```powershell
.\gradlew.bat :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

要求：

- Android 10（API 29）或更高；
- `arm64-v8a` 设备；
- OpenGL ES 3.1/3.2 compute shader（用于 gammatonegram 特征提取）；
- 测试机型：Xiaomi 15 Pro / Android 15；
- 不需要联网权限；无需麦克风权限（D2 音频来自 BLE GATT，本地音频来自用户选择文件）。

## 从源码构建

需要 JDK 17、Android SDK platform 35、build-tools 35.0.0 和 platform-tools。
Gradle wrapper 和 Kotlin/AGP 版本已固定在仓库中。

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
$env:ANDROID_HOME = "C:\path\to\android-sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:Path"

.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

Linux / macOS：

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_SDK_ROOT="$ANDROID_HOME"
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Release 构建默认未签名，仓库不包含签名密钥：

```powershell
.\gradlew.bat :app:assembleRelease
```

维护者需要使用自己的 release keystore 签名后上传 GitHub Releases，并妥善保管密钥。
不要提交 keystore、密码或 `local.properties`。

具体步骤见 [Release 签名说明](docs/RELEASE_SIGNING.md)。

## 模型与数据策略

- **包含**：3 个随机初始化的演示 TFLite 模型，位于
  `app/src/main/assets/models/`，用于验证导入、GPU/CPU 推理和界面流程。
- **不包含**：任何训练后的分类模型、私有/合作模型、患者录音、数据集、
  实验输出、类别分布和未发表研究材料。
- 用户可以在设置 → `载入的模型` 中导入自行准备且有权使用的 `.tflite` 模型。
  导入前的接口要求见 [模型契约](docs/MODEL_CONTRACT.md)。
- 模型导入会执行契约检查并尝试预热推理；不满足输入/输出要求的文件不会进入模型列表。
- 实验模式需要用户自行准备数据与权重，本仓库不提供数据或研究结果。

## 使用说明

完整操作说明见 [软件说明书](docs/USER_GUIDE.md)，包括：

- 安装、首次启动和模型选择；
- 本地音频和 D2 听诊器的使用；
- 分析暂停/停止、历史回放、分页和时间跳转；
- 项目库的新建、查看、重命名、分享、载入和删除；
- 模型导入、重命名、删除、恢复演示模型；
- 输入法、蓝牙权限和模型校验等常见问题。

## 目录结构

```text
app/                     Android 应用模块
  src/main/              应用代码、资源和 3 个演示模型
  src/test/              JVM 单元测试
docs/
  USER_GUIDE.md          软件说明书
  MODEL_CONTRACT.md      TFLite 模型输入/输出契约
  RELEASE_SIGNING.md     Release 签名和上传步骤
tools/                   演示模型生成和合成测试音频脚本
gradle/                  Gradle wrapper
```

## 测试

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

仓库只保留不依赖患者数据或私有模型的 JVM 单元测试。设备端测试和需要真实模型的验证
应在本地、使用已获授权的数据与权重进行，不提交到本仓库。

## 许可

除另有说明外，本仓库的源代码、文档和 3 个随机演示模型采用
[Apache License 2.0](LICENSE)。

第三方依赖保留各自许可证，见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
患者数据、训练模型和未发表研究材料不包含在本仓库中，也不因本许可证而公开。

## 隐私与免责声明

- [隐私说明](PRIVACY.md)
- [免责声明](DISCLAIMER.md)
- [参与贡献](CONTRIBUTING.md)

本项目与 Mintti、Smartho 或 Smartho-D2 的厂商不存在关联，也未获得其背书。
