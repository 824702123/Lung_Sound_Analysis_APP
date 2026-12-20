package com.lungsound.research.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ZH }

/**
 * Lightweight UI translation layer for the research UI. The app still keeps its existing
 * Chinese source strings, so adding a new text only requires adding an entry here.
 */
private val english: Map<String, String> = mapOf(
    "肺音分析" to "Lung Sound Analysis",
    "肺音分析（科研）" to "Lung Sound Analysis (Research)",
    "连接设备" to "Connect to Device",
    "项目" to "Projects",
    "选择保存路径和项目名称或查看历史" to "Select Save Path and Project Name or Review History",
    "音频接收与分析" to "Audio Reception and Analysis",
    "载入的模型" to "Loaded Model",
    "帮助" to "Help",
    "模型管理" to "Models",
    "蓝牙听诊器" to "Bluetooth Stethoscope",
    "诊断信息" to "Diagnostics",
    "设置" to "Settings",
    "重要提示" to "Important notice",
    "提示" to "Notice",
    "可用性检测" to "Availability check",
    "首页" to "Home",
    "返回" to "Back",
    "返回分析" to "Back to analysis",
    "开始分析" to "Start analysis",
    "取消分析" to "Cancel analysis",
    "停止实时分析" to "Stop live analysis",
    "停止" to "Stop",
    "准备中…" to "Preparing…",
    "分段结果" to "Segment results",
    "本次汇总" to "Session summary",
    "科研原型 · 不构成诊断" to "Research prototype · not for diagnosis",
    "未经临床验证，不能用于诊断、治疗或急救决策。" to
        "Not clinically validated. Do not use for diagnosis, treatment, or emergency decisions.",
    "当前使用随机初始化演示权重，分类结果没有医学意义。" to
        "Randomly initialized demo weights are in use; predictions have no medical meaning.",
    "演示权重结果，无医学意义。" to "Demo-weight result; no medical meaning.",
    "1. 音频来源" to "1. Audio source",
    "2. 分析模型" to "2. Model",
    "本地音频" to "Local audio",
    "选择音频文件" to "Choose audio file",
    "更换文件" to "Change file",
    "移除文件" to "Remove file",
    "支持 WAV / MP3 / M4A / AAC；仅分析完整 10 秒窗口。" to
        "Supports WAV / MP3 / M4A / AAC; only complete 10-second windows are analyzed.",
    "已连接：" to "Connected: ",
    "查看蓝牙连接" to "View Bluetooth",
    "连接蓝牙听诊器" to "Connect D2",
    "D2 音频流已就绪。点击“开始分析”后将按 10 秒窗口实时推理。" to
        "D2 audio is ready. Start analysis to run 10-second windows live.",
    "管理模型" to "Manage models",
    "尚未选择可用模型" to "No model selected",
    "演示权重 · 未训练" to "Demo weights · untrained",
    "完整窗口：" to "Complete windows: ",
    "来源：" to "Source: ",
    "模型：" to "Model: ",
    "特征提取" to "Feature extraction",
    "推理延迟（特征就绪→输出）" to "Inference latency (features ready → output)",
    "置信度" to "Confidence",
    "100 Hz（下）– 2000 Hz（上）· 0–10 s · 224×224 Parula" to
        "100 Hz (low) – 2000 Hz (high) · 0–10 s · 224×224 Parula",
    "第 " to "Window ",
    "段" to "seg",
    "秒" to "s",
    "内置 ResNet-18 / ViT-T / Vision Mamba-Ti 24层均为 FP16 演示权重，" to
        "Bundled ResNet-18 / ViT-T / Vision Mamba-Ti (24 layers) all use FP16 demo weights.",
    "仅用于跑通推理和延迟展示。Vision Mamba-Ti 为纯 PyTorch 单向实现，" to
        "They are only for inference/latency testing. Vision Mamba-Ti is a pure-PyTorch unidirectional demo.",
    "首次 GPU 编译约需 70 秒。" to "The first GPU compile takes about 70 s.",
    "模型契约" to "Model contract",
    "仅接受输入 1×224×224×3 float32、输出 1×3 float32 的 TFLite 模型。" to
        "Only TFLite models with input 1×224×224×3 float32 and output 1×3 float32 are accepted.",
    "三类顺序固定：正常、啰音、过速。导入时会执行一次真实 GPU/CPU 预热校验。" to
        "Class order: normal, crackle, tachypnea. Import performs a real GPU/CPU warm-up check.",
    "导入 TFLite" to "Import TFLite",
    "恢复演示模型" to "Restore demo models",
    "可用" to "Available",
    "不可用" to "Unavailable",
    "可加载" to "Loadable",
    "删除模型？" to "Delete model?",
    "删除" to "Delete",
    "取消" to "Cancel",
    "连接状态" to "Connection",
    "连接" to "Connect",
    "断开" to "Disconnect",
    "发现的设备" to "Discovered devices",
    "未命名设备" to "Unnamed device",
    "扫描蓝牙设备" to "Scan Bluetooth",
    "扫描中…" to "Scanning…",
    "刷新权限" to "Refresh permission",
    "GATT 服务（协议诊断）" to "GATT services (protocol diagnostics)",
    "特征参数" to "Feature parameters",
    "GPU 特征提取" to "GPU feature extraction",
    "检测" to "Probe",
    "设备与构建" to "Device and build",
    "模型状态" to "Model status",
    "未安装" to "Not installed",
    "运行包名：" to "Package: ",
    "网络权限：未申请（完全离线）" to "Network permission: none (fully offline)",
    "点击“检测”初始化 OpenGL ES 3.1 上下文并读取 GPU 信息。" to
        "Tap Probe to initialize the OpenGL ES 3.1 context and read GPU info.",
    "打开系统应用设置" to "Open app settings",
    "中文" to "中文",
    "English" to "English",
    "界面语言" to "Language",
    "显示模式" to "Display mode",
    "实验模式" to "Experiment mode",
    "跟随手机" to "Follow system",
    "浅色模式" to "Light mode",
    "深色模式" to "Dark mode",
    "外观" to "Appearance",
    "明亮模式" to "Light mode",
    "跟随系统" to "System default",
    "设置与偏好" to "Settings & preferences",
    "切换界面的显示语言。" to "Choose the UI language.",
    "切换应用配色；不会影响分析结果。" to "Switch the app color scheme; analysis is unaffected.",
    "当前版本" to "Current version",
    "科研原型，仅用于离线肺音研究。" to
        "Research prototype for offline lung-sound research only.",
    "使用步骤" to "How to use",
    "1. 选择本地音频或连接蓝牙听诊器；2. 选择模型；3. 开始分析。\n" +
        "每 10 秒形成一个窗口；不足 10 秒的尾段不会送入模型。" to
        "1. Choose local audio or connect the Bluetooth stethoscope; 2. Select a model; " +
        "3. Start analysis.\nA window is formed every 10 seconds; a tail shorter than 10 seconds is not analyzed.",
    "科研原型，仅用于离線肺音研究。" to
        "Research prototype for offline lung-sound research only.",
    "正常" to "Normal",
    "啰音" to "Rhonchi",
    "过速" to "Tachypnea",
    "ResNet-18（FP16 演示·未训练）" to "ResNet-18 (FP16 demo · untrained)",
    "ViT-T（FP16 演示·未训练）" to "ViT-T (FP16 demo · untrained)",
    "Vision Mamba-Ti 24层（FP16 纯PyTorch·单向演示）" to
        "Vision Mamba-Ti 24-layer (FP16 pure PyTorch · unidirectional demo)",
    "尚未连接" to "Not connected",
    "分析完成" to "Analysis complete",
    "已取消" to "Cancelled",
    "正在加载模型…" to "Loading model…",
    "正在加载 Vision Mamba-Ti（首次 GPU 编译约 70 秒）…" to
        "Loading Vision Mamba-Ti (first GPU compile ~70 s)…",
    "正在解码音频并重采样到 8 kHz…" to "Decoding audio and resampling to 8 kHz…",
    "正在停止实时分析…" to "Stopping live analysis…",
    "实时分析已停止" to "Live analysis stopped",
    "实时分析已停止（未形成完整窗口）" to "Live analysis stopped (no complete window)",
    "D2 实时采集中，每满 10 秒自动推理；点击“停止”结束。" to
        "Receiving D2 audio; inference runs every 10 s. Tap Stop to finish.",
    "请先安装并选择模型" to "Install and select a model first",
    "请先选择本地音频文件" to "Choose a local audio file first",
    "请先在蓝牙页连接 D2" to "Connect D2 on the Bluetooth page first",
    "尚未收到 D2 音频包，请重新连接或确认设备已开机" to
        "No D2 audio packets yet. Reconnect or check that the device is powered on.",
    "音频不足 10 秒，无法形成完整分析窗口" to
        "Audio is shorter than 10 s; no complete analysis window.",
    "选中的模型不可用" to "The selected model is unavailable",
    "分析失败" to "Analysis failed",
    "蓝牙实时分析失败" to "Bluetooth live analysis failed",
    "GPU 探测失败" to "GPU probe failed",
    "恢复演示模型失败：" to "Failed to restore demo models: ",
    "部分演示模型仍不可用：" to "Some demo models are still unavailable: ",
    "恢复失败：APK 中没有找到演示模型文件" to
        "Restore failed: demo model files were not found in the APK.",
    "模型导入失败：" to "Model import failed: ",
    "切换模型失败：" to "Failed to switch model: ",
    "删除模型失败：" to "Failed to delete model: ",
    "正在校验并导入模型…" to "Validating and importing model…",
    "正在恢复内置演示模型…" to "Restoring bundled demo models…",
    "蓝牙模型" to "Bluetooth model",
    "蓝牙 D2 · 实时" to "Bluetooth D2 · live",
    "智能听诊器" to "Smart stethoscope",
)

private val patterns: List<Pair<Regex, String>> = listOf(
    Regex("^已完成第 (\\d+)/(\\d+) 段$") to "Completed window $1/$2",
    Regex("^实时分析中，已完成 (\\d+) 个 10 秒窗口$") to "Live analysis: $1 windows completed",
    Regex("^正在提取第 (\\d+)/(\\d+) 段特征（GPU）…$") to "Extracting features $1/$2 (GPU)…",
    Regex("^正在分析实时窗口 (\\d+)（GPU 特征提取）…$") to "Analyzing live window $1 (GPU extraction)…",
    Regex("^第 (\\d+) 段 · (\\d+)–(\\d+) 秒$") to "Window $1 · $2–$3 s",
    Regex("^完整窗口：(\\d+)/(\\d+)$") to "Complete windows: $1/$2",
)

fun translate(language: AppLanguage, text: String): String {
    if (language == AppLanguage.ZH) return text
    english[text]?.let { return it }
    for ((pattern, replacement) in patterns) {
        if (pattern.matches(text)) return pattern.replace(text, replacement)
    }
    // Prefix/suffix cases whose payload is dynamic.
    if (text.startsWith("已连接：")) return "Connected: " + text.removePrefix("已连接：")
    if (text.startsWith("来源：")) return "Source: " + text.removePrefix("来源：")
    if (text.startsWith("模型：")) return "Model: " + text.removePrefix("模型：")
    if (text.startsWith("设备：")) return "Device: " + text.removePrefix("设备：")
    if (text.startsWith("置信度 ")) return "Confidence " + text.removePrefix("置信度 ")
    if (text.startsWith("特征提取 ")) {
        return text
            .replace("特征提取 ", "Feature extraction ")
            .replace("（GPU ", " (GPU ")
            .replace(" ms / 后处理 ", " ms / post ")
            .replace("）", ")")
    }
    if (text.startsWith("推理延迟 P50：")) {
        return text.replace("推理延迟 P50：", "Inference latency P50: ")
    }
    if (text.contains(" 秒不足 10 秒，未分析")) {
        return text.replace(" 秒不足 10 秒，未分析", " s at the end was not analyzed")
    }
    return text
}

@Composable
fun AppText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle? = null,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    fontSize: TextUnit? = null,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
) {
    Text(
        text = translate(LocalAppLanguage.current, text),
        modifier = modifier,
        style = style ?: LocalTextStyle.current,
        color = color,
        fontWeight = fontWeight,
        fontSize = fontSize ?: TextUnit.Unspecified,
        textAlign = textAlign,
        maxLines = maxLines,
    )
}
