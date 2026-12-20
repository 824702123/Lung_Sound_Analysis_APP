package com.lungsound.research.ui

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SettingsInputAntenna
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lungsound.research.BuildConfig
import com.lungsound.research.dsp.GammatoneSpec
import com.lungsound.research.dsp.GpuInfo
import com.lungsound.research.ml.LungLabel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val AppButtonShape = RoundedCornerShape(12.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LungApp(
    viewModel: MainViewModel,
    settings: AppSettings,
    darkTheme: Boolean,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val language = LocalAppLanguage.current

    val localAudioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: Exception) {
            }
            viewModel.onLocalFileSelected(uri)
        }
    }
    val modelPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: Exception) {
            }
            viewModel.importModel(uri)
        }
    }
    val experimentModelPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        uris.forEach { uri ->
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: Exception) {
            }
        }
        viewModel.importExperimentModels(uris)
    }
    val blePermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    val blePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.refreshBlePermissions()
        viewModel.startBleScan()
    }

    DisposableEffect(state.running, state.experiment.running) {
        val keepAwake = state.running || state.experiment.running
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(state.errorMessage) {
        val message = state.errorMessage
        if (message != null) {
            scope.launch { snackbarHostState.showSnackbar(message) }
            viewModel.dismissError()
        }
    }
    LaunchedEffect(state.userMessage) {
        val message = state.userMessage
        if (message != null) {
            scope.launch { snackbarHostState.showSnackbar(message) }
            viewModel.consumeUserMessage()
        }
    }
    LaunchedEffect(state.pendingShare) {
        val share = state.pendingShare ?: return@LaunchedEffect
        val uri = Uri.parse(share.uri)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = share.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, share.title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(send, share.title)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
        }.onFailure { viewModel.reportShareFailure(it.message) }
        viewModel.consumePendingShare()
    }
    var confirmExperimentLeave by remember { mutableStateOf(false) }
    var leaveExperimentToHome by remember { mutableStateOf(false) }
    var helpScreen by remember { mutableStateOf<Screen?>(null) }
    fun requestBack(toHome: Boolean) {
        if (state.experiment.running) {
            leaveExperimentToHome = toHome
            confirmExperimentLeave = true
        } else if (toHome) {
            viewModel.goHome()
        } else {
            viewModel.goBack()
        }
    }
    fun requestHome() {
        if (state.screen == Screen.HOME) {
            viewModel.refreshMain()
        } else {
            requestBack(toHome = true)
        }
    }
    BackHandler(enabled = state.screen != Screen.HOME) {
        requestBack(toHome = false)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    val titleStyle = when (state.screen) {
                        Screen.CONNECT, Screen.ANALYSIS -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleLarge
                    }
                    AppText(
                        when (state.screen) {
                            Screen.HOME -> "肺音分析"
                            Screen.CONNECT -> "连接设备"
                            Screen.PROJECTS -> "项目"
                            Screen.ANALYSIS -> "音频接收与分析"
                            Screen.MODELS -> "载入的模型"
                            Screen.BLUETOOTH -> "蓝牙听诊器"
                            Screen.AVAILABILITY -> "可用性检测"
                            Screen.SETTINGS -> "设置"
                            Screen.LANGUAGE -> "界面语言"
                            Screen.DISPLAY_MODE -> "显示模式"
                            Screen.EXPERIMENT -> "实验模式"
                            Screen.NOTICE -> "重要提示"
                        },
                        style = titleStyle,
                        maxLines = 2,
                    )
                },
                navigationIcon = {
                    Row {
                        IconButton(
                            onClick = { requestHome() },
                            modifier = Modifier.testTag("homeButton"),
                        ) {
                            Icon(
                                Icons.Outlined.Home,
                                contentDescription = translate(language, "首页"),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        if (state.screen != Screen.HOME) {
                            IconButton(onClick = { requestBack(toHome = false) }) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = translate(language, "返回"),
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { helpScreen = state.screen }) {
                        Icon(
                            Icons.Outlined.HelpOutline,
                            contentDescription = translate(language, "帮助"),
                        )
                    }
                    if (state.screen !in setOf(
                            Screen.SETTINGS,
                            Screen.LANGUAGE,
                            Screen.DISPLAY_MODE,
                            Screen.EXPERIMENT,
                            Screen.NOTICE,
                        )
                    ) {
                        IconButton(
                            onClick = { viewModel.navigate(Screen.SETTINGS) },
                            modifier = Modifier.testTag("settingsButton"),
                        ) {
                            Icon(
                                Icons.Outlined.Settings,
                                contentDescription = translate(language, "设置"),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        EdgeGlowBox(
            dark = darkTheme,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when (state.screen) {
                Screen.HOME -> LungMainScreen(
                    state = state,
                    onConnect = { viewModel.navigate(Screen.CONNECT) },
                    onProjects = viewModel::openProjects,
                    onStart = viewModel::startProjectAnalysis,
                )

                Screen.CONNECT -> ConnectDeviceScreen(
                    state = state,
                    onStartScan = viewModel::startBleScan,
                    onPauseScan = viewModel::pauseBleScan,
                    onResumeScan = viewModel::resumeBleScan,
                    onConnect = viewModel::connectBleAndReturn,
                    onRequestPermissions = { blePermissionLauncher.launch(blePermissions) },
                )

                Screen.PROJECTS -> ProjectListScreen(
                    state = state,
                    onCreate = viewModel::createProject,
                    onRename = viewModel::renameProject,
                    onDelete = viewModel::deleteProjects,
                    onShare = viewModel::shareProjects,
                    onImport = viewModel::importProject,
                    onEnter = viewModel::openProjectForHistory,
                )

                Screen.ANALYSIS -> AudioAnalysisScreen(
                    state = state,
                    onPageSelected = viewModel::onAnalysisPageSelected,
                    onPause = viewModel::toggleAnalysisPause,
                    onStop = viewModel::stopProjectAnalysis,
                )

                Screen.MODELS -> ModelsScreen(
                    state = state,
                    onSelect = viewModel::selectModel,
                    onRename = viewModel::renameModel,
                    onDelete = viewModel::deleteModels,
                    onRestoreBuiltIns = viewModel::restoreBuiltIns,
                    onImport = { modelPicker.launch(arrayOf("*/*")) },
                )

                Screen.BLUETOOTH -> BluetoothScreen(
                    state = state,
                    onBack = viewModel::goHome,
                    onRequestPermissions = { blePermissionLauncher.launch(blePermissions) },
                    onRefreshPermissions = viewModel::refreshBlePermissions,
                    onStartScan = viewModel::startBleScan,
                    onStopScan = viewModel::stopBleScan,
                    onConnect = viewModel::connectBle,
                    onDisconnect = viewModel::disconnectBle,
                )

                Screen.AVAILABILITY -> AvailabilityScreen(
                    state = state,
                    onProbeGpu = viewModel::probeGpu,
                )

                Screen.SETTINGS -> SettingsScreen(
                    onOpenLanguage = { viewModel.navigate(Screen.LANGUAGE) },
                    onOpenDisplayMode = { viewModel.navigate(Screen.DISPLAY_MODE) },
                    onOpenModels = { viewModel.navigate(Screen.MODELS) },
                    onOpenExperiment = viewModel::openExperiment,
                )

                Screen.LANGUAGE -> LanguageScreen(
                    settings = settings,
                    onLanguageChange = onLanguageChange,
                )

                Screen.DISPLAY_MODE -> DisplayModeScreen(
                    settings = settings,
                    onThemeModeChange = onThemeModeChange,
                )

                Screen.EXPERIMENT -> ExperimentScreen(
                    state = state,
                    onRefresh = viewModel::refreshExperiment,
                    onSelectGroup = viewModel::selectExperimentGroup,
                    onToggleFold = viewModel::toggleExperimentFold,
                    onImportModels = { experimentModelPicker.launch(arrayOf("*/*")) },
                    onStart = viewModel::startExperiment,
                    onCancel = viewModel::cancelExperiment,
                )

                Screen.NOTICE -> NoticeScreen(state = state)
            }
        }
    }
    if (confirmExperimentLeave) {
        AlertDialog(
            onDismissRequest = { confirmExperimentLeave = false },
            title = { AppText("实验正在运行") },
            text = { AppText("中止实验并离开？当前结果将不会保留。") },
            confirmButton = {
                TextButton(
                    shape = AppButtonShape,
                    onClick = {
                        confirmExperimentLeave = false
                        viewModel.cancelExperiment()
                        if (leaveExperimentToHome) viewModel.goHome() else viewModel.goBack()
                    },
                ) { AppText("中止并离开") }
            },
            dismissButton = {
                TextButton(
                    shape = AppButtonShape,
                    onClick = { confirmExperimentLeave = false },
                ) { AppText("继续实验") }
            },
        )
    }
    helpScreen?.let { screen ->
        HelpDialog(screen = screen, onDismiss = { helpScreen = null })
    }
}

@Composable
private fun EdgeGlowBox(
    dark: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val top = remember { Animatable(0f) }
    val bottom = remember { Animatable(0f) }
    val left = remember { Animatable(0f) }
    val right = remember { Animatable(0f) }
    var topJob by remember { mutableStateOf<Job?>(null) }
    var bottomJob by remember { mutableStateOf<Job?>(null) }
    var leftJob by remember { mutableStateOf<Job?>(null) }
    var rightJob by remember { mutableStateOf<Job?>(null) }

    fun pulse(animation: Animatable<Float, AnimationVector1D>, edge: GlowEdge) {
        when (edge) {
            GlowEdge.Top -> topJob?.cancel()
            GlowEdge.Bottom -> bottomJob?.cancel()
            GlowEdge.Left -> leftJob?.cancel()
            GlowEdge.Right -> rightJob?.cancel()
        }
        val job = scope.launch {
            animation.snapTo(1f)
            delay(140)
            animation.animateTo(0f, animationSpec = tween(durationMillis = 480))
        }
        when (edge) {
            GlowEdge.Top -> topJob = job
            GlowEdge.Bottom -> bottomJob = job
            GlowEdge.Left -> leftJob = job
            GlowEdge.Right -> rightJob = job
        }
    }

    val connection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput) {
                    if (available.y > 0.5f) pulse(top, GlowEdge.Top)
                    if (available.y < -0.5f) pulse(bottom, GlowEdge.Bottom)
                    if (available.x > 0.5f) pulse(left, GlowEdge.Left)
                    if (available.x < -0.5f) pulse(right, GlowEdge.Right)
                }
                return Offset.Zero
            }
        }
    }

    val glow = if (dark) {
        Color.White.copy(alpha = 0.22f)
    } else {
        Color(0xFF9E9E9E).copy(alpha = 0.30f)
    }

    Box(modifier.nestedScroll(connection)) {
        content()
        if (top.value > 0.01f) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(52.dp)
                    .graphicsLayer { alpha = top.value }
                    .background(
                        Brush.verticalGradient(
                            listOf(glow, Color.Transparent),
                        ),
                    ),
            )
        }
        if (bottom.value > 0.01f) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(52.dp)
                    .graphicsLayer { alpha = bottom.value }
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, glow),
                        ),
                ),
            )
        }
        if (left.value > 0.01f) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(52.dp)
                    .graphicsLayer { alpha = left.value }
                    .background(
                        Brush.horizontalGradient(
                            listOf(glow, Color.Transparent),
                        ),
                    ),
            )
        }
        if (right.value > 0.01f) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(52.dp)
                    .graphicsLayer { alpha = right.value }
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, glow),
                        ),
                    ),
            )
        }
    }
}

private enum class GlowEdge {
    Top,
    Bottom,
    Left,
    Right,
}

@Composable
private fun HomeScreen(
    state: AppUiState,
    onSourceChange: (SourceMode) -> Unit,
    onPickAudio: () -> Unit,
    onClearAudio: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenBluetooth: () -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SourceCard(
                state = state,
                onSourceChange = onSourceChange,
                onPickAudio = onPickAudio,
                onClearAudio = onClearAudio,
                onOpenBluetooth = onOpenBluetooth,
            )
        }
        item {
            ModelCard(state = state, onOpenModels = onOpenModels)
        }
        item {
            Button(
                shape = AppButtonShape,
                onClick = if (state.running) onCancel else onStart,
                enabled = state.running || state.canStart,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (state.running) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(10.dp))
                    AppText("取消分析")
                } else {
                    AppText(
                        if (state.liveSession) "停止实时分析" else "开始分析",
                    )
                }
            }
        }
        if (state.running || state.statusText.isNotBlank()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppText(state.statusText.ifBlank { "准备中…" }, style = MaterialTheme.typography.bodyMedium)
                        if (state.running && state.liveSession) {
                            AppText(
                                "实时模式：每累积满 10 秒触发一次推理；已完成 ${state.completedSegments} 个窗口。",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (state.running && state.totalSegments > 0) {
                            LinearProgressIndicator(
                                progress = { state.progressFraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            AppText(
                                "${state.completedSegments} / ${state.totalSegments} 段",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        state.summary?.let { summary ->
            item { SummaryCard(summary, state) }
        }
        if (!state.running && state.results.isNotEmpty()) {
            item {
                AppText(
                    "分段结果",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(state.results.size, key = { state.results[it].index }) { index ->
                SegmentCard(state.results[index], demo = state.selectedModelIsDemo)
            }
        }
    }
}

@Composable
private fun DisclaimerCard(demo: Boolean) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        ),
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.Science, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Column {
                AppText(
                    "科研原型 · 不构成诊断",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                AppText(
                    "未经临床验证，不能用于诊断、治疗或急救决策。",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (demo) {
                    AppText(
                        "当前使用随机初始化演示权重，分类结果没有医学意义。",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceCard(
    state: AppUiState,
    onSourceChange: (SourceMode) -> Unit,
    onPickAudio: () -> Unit,
    onClearAudio: () -> Unit,
    onOpenBluetooth: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppText("1. 音频来源", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(shape = AppButtonShape, 
                    selected = state.sourceMode == SourceMode.LOCAL,
                    onClick = { onSourceChange(SourceMode.LOCAL) },
                    label = { AppText("本地音频") },
                    enabled = !state.running,
                    leadingIcon = { Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
                FilterChip(shape = AppButtonShape, 
                    selected = state.sourceMode == SourceMode.BLUETOOTH,
                    onClick = { onSourceChange(SourceMode.BLUETOOTH) },
                    label = { AppText("蓝牙听诊器") },
                    enabled = !state.running,
                    leadingIcon = { Icon(Icons.Outlined.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
            }
            when (state.sourceMode) {
                SourceMode.LOCAL -> {
                    if (state.localFileName == null) {
                        OutlinedButton(shape = AppButtonShape, onClick = onPickAudio, enabled = !state.running) {
                            AppText("选择音频文件")
                        }
                        AppText(
                            "支持 WAV / MP3 / M4A / AAC；仅分析完整 10 秒窗口。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(8.dp))
                            AppText(
                                state.localFileName,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onPickAudio, enabled = !state.running) {
                                Icon(Icons.Outlined.RestartAlt, contentDescription = "更换文件")
                            }
                            IconButton(onClick = onClearAudio, enabled = !state.running) {
                                Icon(Icons.Outlined.Close, contentDescription = "移除文件")
                            }
                        }
                    }
                }
                SourceMode.BLUETOOTH -> {
                    AppText(
                        if (state.ble.connected) "已连接：${state.ble.connectedName}" else state.ble.status,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (state.ble.connected) {
                        AppText(
                            "MTU ${state.ble.mtu ?: "—"} · 音频包 ${state.ble.audioPacketCount} · " +
                                "已解码 ${state.ble.decodedSamples} 采样",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(shape = AppButtonShape, onClick = onOpenBluetooth, enabled = !state.running) {
                        Icon(Icons.Outlined.SettingsInputAntenna, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        AppText(if (state.ble.connected) "查看蓝牙连接" else "连接蓝牙听诊器")
                    }
                    AppText(
                        if (state.ble.connected && state.ble.audioPacketCount > 0) {
                            "D2 音频流已就绪。点击“开始分析”后将按 10 秒窗口实时推理。"
                        } else {
                            "需要先连接 D2 并等到音频通知。D2 使用 8 kHz 私有 BLE 协议。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelCard(state: AppUiState, onOpenModels: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText("2. 分析模型", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(shape = AppButtonShape, onClick = onOpenModels, enabled = !state.running) { AppText("管理模型") }
            }
            AppText(
                state.selectedModelLabel ?: "尚未选择可用模型",
                style = MaterialTheme.typography.bodyLarge,
                color = if (state.selectedModelLabel == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (state.selectedModelIsDemo) {
                AssistChip(shape = AppButtonShape, 
                    onClick = {},
                    label = { AppText("演示权重 · 未训练") },
                    leadingIcon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
            }
            if (state.repositoryWarning != null) {
                AppText(state.repositoryWarning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun SummaryCard(summary: SessionSummary, state: AppUiState) {
    val counts = state.results.groupingBy { it.label }.eachCount()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText("本次汇总", style = MaterialTheme.typography.titleMedium)
            if (summary.modelIsDemo) {
                AppText(
                    "演示权重结果，无医学意义。",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LungLabel.entries.forEach { label ->
                    AppText(
                        "${label.displayName} ${counts[label] ?: 0}",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if ((counts[label] ?: 0) > 0) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
            HorizontalDivider()
            AppText("来源：${summary.sourceName}", style = MaterialTheme.typography.bodySmall)
            AppText("模型：${summary.modelName}（${summary.backend}）", style = MaterialTheme.typography.bodySmall)
            AppText(
                "完整窗口：${summary.completedSegments}/${summary.totalSegments}" +
                    if (summary.tailSamplesIgnored > 0) {
                        "；末尾 ${String.format(Locale.US, "%.1f", summary.tailSamplesIgnored / 8000.0)} 秒未分析"
                    } else {
                        ""
                    },
                style = MaterialTheme.typography.bodySmall,
            )
            AppText(
                "推理延迟 P50：${summary.p50?.let { String.format(Locale.US, "%.2f ms", it) } ?: "—"}   " +
                    "P95：${summary.p95?.let { String.format(Locale.US, "%.2f ms", it) } ?: "—"}",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun SegmentCard(result: SegmentResult, demo: Boolean) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText(
                    "第 ${result.index + 1} 段 · ${result.startSeconds}–${result.startSeconds + 10} 秒",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                AssistChip(shape = AppButtonShape, 
                    onClick = {},
                    label = { AppText(result.label.displayName) },
                    leadingIcon = {
                        Box(
                            Modifier
                                .size(9.dp)
                                .background(colorForLabel(result.label), RoundedCornerShape(50)),
                        )
                    },
                )
            }
            Image(
                bitmap = remember(result.spectrogram) { result.spectrogram.asImageBitmap() },
                contentDescription = "224×224 Parula gammatonegram",
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(Color.Black, RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Fit,
            )
            AppText(
                "100 Hz（下）– 2000 Hz（上）· 0–10 s · 224×224 Parula",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                AppText(
                    "推理延迟（特征就绪→输出）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AppText(
                    String.format(Locale.US, "%.2f ms · %s", result.inferenceLatencyMs, result.backend),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            AppText(
                "特征提取 ${result.extractionMillis} ms（GPU ${result.gpuMillis} ms / 后处理 ${result.postMillis} ms）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AppText(
                "置信度 ${String.format(Locale.US, "%.1f%%", result.confidence * 100)}" +
                    if (demo) " · 演示权重，无医学意义" else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (demo) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LungLabel.entries.forEachIndexed { index, label ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppText(
                        label.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(40.dp),
                    )
                    LinearProgressIndicator(
                        progress = { result.probabilities.getOrElse(index) { 0f } },
                        modifier = Modifier.weight(1f).height(6.dp),
                        color = colorForLabel(label),
                    )
                    AppText(
                        String.format(Locale.US, "%4.1f%%", result.probabilities.getOrElse(index) { 0f } * 100),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(54.dp).padding(start = 6.dp),
                    )
                }
            }
        }
    }
}

private fun colorForLabel(label: LungLabel): Color = when (label) {
    LungLabel.NORMAL -> Color(0xFF2E7D32)
    LungLabel.CRACKLE -> Color(0xFFEF6C00)
    LungLabel.TACHYPNEA -> Color(0xFFC62828)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ModelsScreen(
    state: AppUiState,
    onSelect: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (List<String>) -> Unit,
    onRestoreBuiltIns: () -> Unit,
    onImport: () -> Unit,
) {
    var showSearch by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingDeletion by remember { mutableStateOf<List<String>?>(null) }
    var renameTarget by remember { mutableStateOf<ModelListItem?>(null) }
    val canEdit = !state.running && state.busyAction == null
    val models = remember(state.availableModels, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            state.availableModels
        } else {
            state.availableModels.filter { model ->
                model.displayName.lowercase().contains(q) ||
                    model.kind.displayName.lowercase().contains(q)
            }
        }
    }

    fun isDemoMarked(name: String): Boolean {
        val lower = name.lowercase()
        return name.contains("演示") || name.contains("未训练") ||
            lower.contains("demo") || lower.contains("untrained")
    }

    fun toggleSelection(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedIds = emptySet()
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LText(
                if (selectionMode) {
                    if (selectedIds.isEmpty()) "Select models" else "${selectedIds.size} selected"
                } else {
                    "Available Models"
                },
                if (selectionMode) {
                    if (selectedIds.isEmpty()) "选择模型" else "已选择 ${selectedIds.size} 项"
                } else {
                    "可用模型"
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
            )
            if (selectionMode) {
                TextButton(onClick = {
                    selectionMode = false
                    selectedIds = emptySet()
                }) { LText("Cancel", "取消") }
            } else if (state.availableModels.isNotEmpty()) {
                TextButton(
                    enabled = canEdit,
                    onClick = {
                        selectionMode = true
                        selectedIds = emptySet()
                    },
                ) { LText("Select", "选择") }
            }
        }
        if (state.busyAction != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                AppText(state.busyAction, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (showSearch && !selectionMode) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = AppButtonShape,
                label = { LText("Search model name or type", "搜索模型名称或类型") },
            )
        }
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(models, key = { it.id }) { model ->
                var menuOpen by remember(model.id) { mutableStateOf(false) }
                val checked = model.id in selectedIds
                val active = state.selectedModelId == model.id
                val canSelect = model.available && canEdit
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = {
                                if (selectionMode) {
                                    toggleSelection(model.id)
                                } else if (canSelect) {
                                    onSelect(model.id)
                                }
                            },
                            onLongClick = {
                                if (!selectionMode && canEdit) {
                                    selectionMode = true
                                    selectedIds = setOf(model.id)
                                }
                            },
                        ),
                    shape = AppleShape,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (selectionMode) {
                            Icon(
                                if (checked) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (checked) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp),
                            )
                        } else {
                            Icon(
                                if (active) Icons.Outlined.RadioButtonChecked
                                else Icons.Outlined.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (!canSelect) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                else if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            AppText(model.displayName, style = MaterialTheme.typography.bodyLarge)
                            LText(
                                if (model.available) "Available" else "Unavailable",
                                if (model.available) "可用" else "不可用",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (model.available) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.error,
                            )
                            if (model.isDemo && !isDemoMarked(model.displayName)) {
                                LText(
                                    "Demo weights · untrained",
                                    "演示权重 · 未训练",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            model.inspectionError?.let {
                                LText(
                                    it,
                                    it,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        if (!selectionMode) {
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(Icons.Outlined.MoreVert, contentDescription = "More")
                                }
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { LText("Set current", "设为当前") },
                                        leadingIcon = { Icon(Icons.Outlined.CheckCircle, contentDescription = null) },
                                        enabled = canSelect && !active,
                                        onClick = {
                                            menuOpen = false
                                            onSelect(model.id)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { LText("Rename", "重命名") },
                                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                        enabled = canEdit,
                                        onClick = {
                                            menuOpen = false
                                            renameTarget = model
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { LText("Delete", "删除") },
                                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                                        enabled = canEdit,
                                        onClick = {
                                            menuOpen = false
                                            pendingDeletion = listOf(model.id)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (models.isEmpty()) {
                item {
                    LText(
                        if (state.availableModels.isEmpty()) {
                            "No models yet. Use Import or Restore demo to add one."
                        } else {
                            "No matching models."
                        },
                        if (state.availableModels.isEmpty()) {
                            "还没有模型，点击“导入”或“恢复演示”添加。"
                        } else {
                            "没有匹配的模型。"
                        },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        if (selectionMode) {
            val allSelected = models.isNotEmpty() && models.all { it.id in selectedIds }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
            ) {
                ScanControl(
                    icon = Icons.Outlined.SelectAll,
                    labelEn = if (allSelected) "Clear All" else "Select All",
                    labelZh = if (allSelected) "取消全选" else "全选",
                    enabled = models.isNotEmpty() && canEdit,
                    onClick = {
                        selectedIds = if (allSelected) {
                            selectedIds.filterNot { id -> models.any { it.id == id } }.toSet()
                        } else {
                            selectedIds + models.map { it.id }
                        }
                    },
                )
                ScanControl(
                    icon = Icons.Outlined.Delete,
                    labelEn = "Delete",
                    labelZh = "删除",
                    enabled = selectedIds.isNotEmpty() && canEdit,
                    onClick = { pendingDeletion = selectedIds.toList() },
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
            ) {
                ScanControl(
                    icon = Icons.Outlined.Search,
                    labelEn = "Search",
                    labelZh = "搜索",
                    enabled = canEdit,
                    onClick = { showSearch = !showSearch },
                )
                ScanControl(
                    icon = Icons.Outlined.Add,
                    labelEn = "Import",
                    labelZh = "导入",
                    enabled = canEdit,
                    onClick = onImport,
                )
                ScanControl(
                    icon = Icons.Outlined.RestartAlt,
                    labelEn = "Restore",
                    labelZh = "恢复演示",
                    enabled = canEdit,
                    onClick = onRestoreBuiltIns,
                )
            }
        }
    }
    pendingDeletion?.let { ids ->
        val separator = if (LocalAppLanguage.current == AppLanguage.EN) ", " else "、"
        val names = ids.map { id ->
            state.availableModels.firstOrNull { it.id == id }?.displayName ?: id
        }
        val nameList = names.take(4).joinToString(separator) { "“$it”" } +
            if (names.size > 4) " 等" else ""
        AlertDialog(
            onDismissRequest = { pendingDeletion = null },
            title = {
                LText(
                    if (ids.size == 1) "Delete model?" else "Delete models?",
                    "删除模型？",
                )
            },
            text = {
                LText(
                    if (ids.size == 1) {
                        "Delete $nameList from this device. Built-in demo models can be restored with Restore."
                    } else {
                        "Delete ${ids.size} models ($nameList) from this device. " +
                            "Built-in demo models can be restored with Restore."
                    },
                    if (ids.size == 1) {
                        "将从本机删除$nameList。内置演示模型可通过“恢复演示”重新安装。"
                    } else {
                        "将从本机删除 ${ids.size} 个模型（$nameList）。内置演示模型可通过“恢复演示”重新安装。"
                    },
                )
            },
            confirmButton = {
                TextButton(shape = AppButtonShape, onClick = {
                    pendingDeletion = null
                    selectionMode = false
                    selectedIds = emptySet()
                    onDelete(ids)
                }) { LText("Delete", "删除") }
            },
            dismissButton = {
                TextButton(shape = AppButtonShape, onClick = { pendingDeletion = null }) {
                    LText("Cancel", "取消")
                }
            },
        )
    }
    renameTarget?.let { model ->
        NameInputDialog(
            titleEn = "Rename Model",
            titleZh = "重命名模型",
            initialName = model.displayName,
            savePath = null,
            confirmEn = "Rename",
            confirmZh = "重命名",
            fieldLabelEn = "Model Name",
            fieldLabelZh = "模型名称",
            keyboardHintEn = "No on-screen keyboard detected. The current input method may be in " +
                "hardware-keyboard mode. Switch to a normal input method to enter the model name.",
            keyboardHintZh = "未检测到屏幕键盘，当前输入法可能处于硬件键盘模式，请切换到普通输入法后输入模型名称。",
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                onRename(model.id, name)
                renameTarget = null
            },
        )
    }
}

@Composable
private fun BluetoothScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onRequestPermissions: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnect: (String) -> Unit,
    onDisconnect: () -> Unit,
) {
    DisposableEffect(Unit) {
        onDispose { onStopScan() }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InfoCard(
            icon = Icons.Outlined.Bluetooth,
            title = "Mintti Smartho-D2",
            body = "已从官方 Android SDK 恢复音频协议：服务 00000001…、音频特征 00000003… 的 notify 流。" +
                "当前支持 158-byte 包中偏移 38 起的 120-byte 麦克风 PCM16，对应 8 kHz、每包 60 采样。" +
                "连接后会请求大 MTU、订阅音频特征并实时解码。",
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppText("连接状态", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    if (state.ble.connected) {
                        TextButton(shape = AppButtonShape, onClick = onDisconnect) { AppText("断开") }
                    }
                }
                AppText(state.ble.status, style = MaterialTheme.typography.bodyMedium)
                state.ble.connectedName?.let {
                    AppText("设备：$it", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                }
                if (state.ble.connected) {
                    AppText(
                        "MTU：${state.ble.mtu ?: "—"} · 音频包：${state.ble.audioPacketCount} · " +
                            "已解码采样：${state.ble.decodedSamples} · 最近包长：${state.ble.lastPacketLength ?: "—"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.ble.error?.let {
                    AppText(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(shape = AppButtonShape, 
                        onClick = {
                            if (state.ble.permissionGranted) onStartScan() else onRequestPermissions()
                        },
                        enabled = !state.ble.scanning,
                    ) {
                        if (state.ble.scanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        AppText(if (state.ble.scanning) "扫描中…" else "扫描蓝牙设备")
                    }
                    if (state.ble.scanning) {
                        OutlinedButton(shape = AppButtonShape, onClick = onStopScan) { AppText("停止") }
                    }
                    OutlinedButton(shape = AppButtonShape, 
                        onClick = onRefreshPermissions,
                        enabled = !state.ble.scanning,
                    ) { AppText("刷新权限") }
                }
            }
        }
        if (state.ble.devices.isNotEmpty()) {
            AppText("发现的设备", style = MaterialTheme.typography.titleMedium)
            state.ble.devices.take(20).forEach { device ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            AppText(device.name.ifBlank { "未命名设备" }, style = MaterialTheme.typography.bodyLarge)
                            AppText(
                                "${device.address} · RSSI ${device.rssi} dBm",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(shape = AppButtonShape, 
                            onClick = { onConnect(device.address) },
                            enabled = !state.ble.scanning && state.ble.connectingAddress == null,
                        ) { AppText("连接") }
                    }
                }
            }
        }
        if (state.ble.services.isNotEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppText("GATT 服务（协议诊断）", style = MaterialTheme.typography.titleSmall)
                    state.ble.services.forEach { (service, characteristics) ->
                        AppText(service, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        characteristics.forEach { characteristic ->
                            AppText("  $characteristic", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    AppText(
                        "提示：这里显示的是原始 GATT 结构；需要进一步抓包确认 D2 的音频包格式和控制命令。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
        InfoCard(
            icon = Icons.Outlined.Info,
            title = "使用提示",
            body = "D2 保持开机并开启肺音模式。连接成功后等待状态出现“音频包 > 0”，" +
                "再返回分析页选择“蓝牙听诊器”并点击开始。若没有音频包，断开后重新连接；" +
                "官方 App 不要同时占用设备。",
        )
        OutlinedButton(shape = AppButtonShape, onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            AppText("返回分析")
        }
    }
}

@Composable
private fun AvailabilityScreen(state: AppUiState, onProbeGpu: () -> Unit) {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(
            shape = AppButtonShape,
            onClick = onProbeGpu,
            enabled = !state.running,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            AppText("检测")
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppText("GPU 特征提取", style = MaterialTheme.typography.titleMedium)
                GpuInfoView(state.gpuInfo, state.gpuError)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AppText("设备与构建", style = MaterialTheme.typography.titleMedium)
                AppText("${Build.MANUFACTURER} ${Build.MODEL}", style = MaterialTheme.typography.bodySmall)
                AppText("Android API ${Build.VERSION.SDK_INT} / ${Build.VERSION.RELEASE}", style = MaterialTheme.typography.bodySmall)
                AppText("App ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodySmall)
                AppText("运行包名：${context.packageName}", style = MaterialTheme.typography.bodySmall)
                AppText("网络权限：未申请（完全离线）", style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AppText("模型状态", style = MaterialTheme.typography.titleMedium)
                if (state.availableModels.isEmpty()) {
                    AppText("未安装", style = MaterialTheme.typography.bodySmall)
                }
                state.availableModels.forEach { model ->
                    AppText(
                        "${model.displayName} · ${if (model.available) "可加载" else model.inspectionError ?: "不可用"}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun GpuInfoView(info: GpuInfo?, error: String?) {
    if (error != null) {
        AppText(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        return
    }
    if (info == null) {
        AppText("点击“检测”初始化 OpenGL ES 3.1 上下文并读取 GPU 信息。", style = MaterialTheme.typography.bodySmall)
        return
    }
    AppText("Renderer: ${info.renderer}", style = MaterialTheme.typography.bodySmall)
    AppText("GL: ${info.version}", style = MaterialTheme.typography.bodySmall)
    AppText("最大 compute 线程/工作组: ${info.maxWorkGroupInvocations}", style = MaterialTheme.typography.bodySmall)
    AppText("共享内存: ${info.maxSharedMemoryBytes} bytes", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun NoticeScreen(state: AppUiState) {
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            DisclaimerCard(demo = state.selectedModelIsDemo)
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText("特征参数", style = MaterialTheme.typography.titleMedium)
                    AppText(GammatoneSpec.describe(), style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                    AppText(
                        "推理延迟口径：224×224 特征就绪 → 输入写入 → 模型运行完成 → 输出读取/分类解析。" +
                            "预热和特征提取时间不计入该指标。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            InfoCard(
                icon = Icons.Outlined.Info,
                title = "使用步骤",
                body = "1. 选择本地音频或连接蓝牙听诊器；2. 选择模型；3. 开始分析。\n" +
                    "每 10 秒形成一个窗口；不足 10 秒的尾段不会送入模型。",
            )
        }
    }
}

@Composable
private fun SettingsScreen(
    onOpenLanguage: () -> Unit,
    onOpenDisplayMode: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenExperiment: () -> Unit,
) {
    val context = LocalContext.current
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SettingsEntryRow(title = "界面语言", onClick = onOpenLanguage)
        }
        item {
            SettingsEntryRow(title = "显示模式", onClick = onOpenDisplayMode)
        }
        item {
            SettingsEntryRow(title = "载入的模型", onClick = onOpenModels)
        }
        item {
            SettingsEntryRow(title = "实验模式", onClick = onOpenExperiment)
        }
    }
}

@Composable
private fun SettingsEntryRow(title: String, onClick: () -> Unit) {
    Card(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppText(
                title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LanguageScreen(
    settings: AppSettings,
    onLanguageChange: (AppLanguage) -> Unit,
) {
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SettingsChoiceRow(
                title = "中文",
                selected = settings.language == AppLanguage.ZH,
                onClick = { onLanguageChange(AppLanguage.ZH) },
            )
        }
        item {
            SettingsChoiceRow(
                title = "English",
                selected = settings.language == AppLanguage.EN,
                onClick = { onLanguageChange(AppLanguage.EN) },
            )
        }
    }
}

@Composable
private fun DisplayModeScreen(
    settings: AppSettings,
    onThemeModeChange: (ThemeMode) -> Unit,
) {
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SettingsChoiceRow(
                title = "跟随手机",
                selected = settings.themeMode == ThemeMode.SYSTEM,
                onClick = { onThemeModeChange(ThemeMode.SYSTEM) },
            )
        }
        item {
            SettingsChoiceRow(
                title = "浅色模式",
                selected = settings.themeMode == ThemeMode.LIGHT,
                onClick = { onThemeModeChange(ThemeMode.LIGHT) },
            )
        }
        item {
            SettingsChoiceRow(
                title = "深色模式",
                selected = settings.themeMode == ThemeMode.DARK,
                onClick = { onThemeModeChange(ThemeMode.DARK) },
            )
        }
    }
}

@Composable
private fun SettingsChoiceRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Card(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppText(
                title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            RadioButton(selected = selected, onClick = onClick)
        }
    }
}

@Composable
private fun InfoCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column {
                AppText(title, style = MaterialTheme.typography.titleSmall)
                AppText(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
