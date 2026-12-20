package com.lungsound.research.ui

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lungsound.research.project.ProjectInfo
import com.lungsound.research.project.StoredSegmentRecord
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

internal val AppleShape = RoundedCornerShape(18.dp)
private val AppleSmallShape = RoundedCornerShape(12.dp)

@Composable
internal fun LText(
    en: String,
    zh: String,
    modifier: Modifier = Modifier,
    style: TextStyle? = null,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
) {
    val language = LocalAppLanguage.current
    Text(
        text = if (language == AppLanguage.EN) en else zh,
        modifier = modifier,
        style = style ?: MaterialTheme.typography.bodyMedium,
        color = color,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = maxLines,
    )
}

@Composable
internal fun LungMainScreen(
    state: AppUiState,
    onConnect: () -> Unit,
    onProjects: () -> Unit,
    onStart: () -> Unit,
) {
    val connectedName = state.ble.connectedName
    val deviceStatus = if (connectedName == null) {
        if (LocalAppLanguage.current == AppLanguage.EN) "Not Connected" else "未连接"
    } else {
        if (LocalAppLanguage.current == AppLanguage.EN) {
            "Connected to ‘$connectedName’"
        } else {
            "已与‘$connectedName’连接"
        }
    }
    val selectedName = state.selectedProjectName
    val projectStatus = if (selectedName == null) {
        if (LocalAppLanguage.current == AppLanguage.EN) "Not Selected" else "未选取"
    } else {
        val path = state.selectedProjectPath ?: state.projectRootPath
        "$path\n$selectedName"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LText(
            "Device Connection Status",
            "设备连接状态",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        StatusBox(deviceStatus)
        Button(
            onClick = onConnect,
            shape = AppleShape,
            modifier = Modifier.fillMaxWidth().height(58.dp),
        ) {
            LText("Connect to Device", "连接设备", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(10.dp))
        LText(
            "Save Path and Project Name Status",
            "保存路径和项目名称状态",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        StatusBox(projectStatus)
        OutlinedButton(
            onClick = onProjects,
            shape = AppleShape,
            modifier = Modifier.fillMaxWidth().height(64.dp),
        ) {
            LText(
                "Select Save Path and Project Name\nor Review History",
                "选择保存路径和项目名称\n或查看历史",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
        Button(
            onClick = onStart,
            shape = AppleShape,
            enabled = !state.running,
            modifier = Modifier.fillMaxWidth().height(64.dp),
        ) {
            if (state.running) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(10.dp))
            }
            LText(
                "Start Audio Reception\nand Analysis",
                "开始音频接收与分析",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
        if (state.running) {
            LText(
                state.statusText,
                state.statusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun StatusBox(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        LText(
            text,
            text,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun ConnectDeviceScreen(
    state: AppUiState,
    onStartScan: () -> Unit,
    onPauseScan: () -> Unit,
    onResumeScan: () -> Unit,
    onConnect: (String) -> Unit,
    onRequestPermissions: () -> Unit,
) {
    val ble = state.ble
    val language = LocalAppLanguage.current
    LaunchedEffect(Unit) {
        if (!ble.connected && !ble.scanning && !ble.scanPaused) {
            if (ble.permissionGranted) onStartScan() else onRequestPermissions()
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LText(
            "Device Name",
            "设备名称",
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        if (ble.connected) {
            LText(
                "Connected to ‘${ble.connectedName}’",
                "已与‘${ble.connectedName}’连接",
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )
        }
        if (!ble.permissionGranted) {
            Button(
                onClick = onRequestPermissions,
                shape = AppleShape,
                modifier = Modifier.fillMaxWidth(),
            ) { LText("Grant Bluetooth Permission", "授予蓝牙权限") }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            items(ble.devices, key = { it.address }) { device ->
                val displayName = if (language == AppLanguage.EN && device.name == "未命名设备") {
                    "Unnamed device"
                } else {
                    device.name
                }
                Card(Modifier.fillMaxWidth(), shape = AppleShape) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            LText(displayName, device.name, style = MaterialTheme.typography.titleMedium)
                            LText(
                                "${device.address} · RSSI ${device.rssi}",
                                "${device.address} · RSSI ${device.rssi}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (ble.connectingAddress == device.address) {
                                LText(
                                    "Connecting…",
                                    "正在连接…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Button(
                            onClick = { onConnect(device.address) },
                            shape = AppleSmallShape,
                            enabled = ble.connectingAddress == null,
                        ) { LText("Connect", "连接") }
                    }
                }
            }
            if (ble.devices.isEmpty()) {
                item {
                    LText(
                        if (ble.connected) "Device connected."
                        else if (ble.scanning) "Scanning…"
                        else if (ble.scanPaused) "Scan paused."
                        else "No devices found yet.",
                        if (ble.connected) "设备已连接。"
                        else if (ble.scanning) "正在扫描…"
                        else if (ble.scanPaused) "扫描已暂停。"
                        else "尚未发现设备。",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        val statusEn = when {
            ble.error != null -> ble.error
            ble.connected -> "Connected to ‘${ble.connectedName}’"
            ble.scanning -> "Scanning… ${ble.devices.size} device(s) found"
            ble.scanPaused -> "Scan paused · ${ble.devices.size} device(s) found"
            ble.devices.isEmpty() -> "No devices found yet."
            else -> "${ble.devices.size} device(s) found"
        }
        val statusZh = when {
            ble.error != null -> ble.error
            ble.connected -> "已与‘${ble.connectedName}’连接"
            ble.scanning -> "正在扫描… 已发现 ${ble.devices.size} 个设备"
            ble.scanPaused -> "扫描已暂停 · 找到 ${ble.devices.size} 个设备"
            ble.devices.isEmpty() -> "尚未发现设备。"
            else -> "找到 ${ble.devices.size} 个设备"
        }
        LText(
            statusEn,
            statusZh,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall,
            color = if (ble.error != null) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
        ) {
            ScanControl(
                icon = if (ble.scanning) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                labelEn = if (ble.scanning) "Stop Scan" else if (ble.scanPaused) "Resume Scan" else "Start Scan",
                labelZh = if (ble.scanning) "停止扫描" else if (ble.scanPaused) "继续扫描" else "开始扫描",
                onClick = {
                    when {
                        ble.scanning -> onPauseScan()
                        ble.scanPaused -> onResumeScan()
                        else -> onStartScan()
                    }
                },
            )
            ScanControl(
                icon = Icons.Outlined.Refresh,
                labelEn = "Rescan",
                labelZh = "重新扫描",
                onClick = onStartScan,
            )
        }
    }
}

@Composable
internal fun ScanControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    labelEn: String,
    labelZh: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val tint = if (enabled) MaterialTheme.colorScheme.onSurface
    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick).padding(8.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = if (enabled) MaterialTheme.colorScheme.surfaceVariant
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.padding(16.dp).size(30.dp),
                tint = tint,
            )
        }
        Spacer(Modifier.height(4.dp))
        LText(
            labelEn,
            labelZh,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ProjectListScreen(
    state: AppUiState,
    onCreate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (List<String>) -> Unit,
    onShare: (List<String>) -> Unit,
    onImport: (Uri) -> Unit,
    onEnter: (String) -> Unit,
) {
    var showSearch by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProjectInfo?>(null) }
    var deleteTargets by remember { mutableStateOf<List<String>?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedNames by remember { mutableStateOf<Set<String>>(emptySet()) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImport(uri)
    }
    val format = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    val projects = remember(state.projects, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) state.projects else state.projects.filter { project ->
            val date = format.format(Date(project.createdAtEpochMs))
            project.name.lowercase().contains(q) ||
                project.path.lowercase().contains(q) ||
                date.lowercase().contains(q)
        }
    }
    fun toggleSelection(name: String) {
        selectedNames = if (name in selectedNames) selectedNames - name else selectedNames + name
    }
    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedNames = emptySet()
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
                    if (selectedNames.isEmpty()) "Select projects" else "${selectedNames.size} selected"
                } else {
                    "Save Path and Project Name"
                },
                if (selectionMode) {
                    if (selectedNames.isEmpty()) "选择项目" else "已选择 ${selectedNames.size} 项"
                } else {
                    "保存路径和项目名称"
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
            )
            if (selectionMode) {
                TextButton(onClick = {
                    selectionMode = false
                    selectedNames = emptySet()
                }) { LText("Cancel", "取消") }
            } else if (state.projects.isNotEmpty()) {
                TextButton(onClick = {
                    selectionMode = true
                    selectedNames = emptySet()
                }) { LText("Select", "选择") }
            }
        }
        if (state.importing) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                LText(
                    "Importing and analyzing…",
                    "正在载入并分析…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (showSearch && !selectionMode) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = AppleSmallShape,
                label = { LText("Project name or created date", "项目名或创建时间") },
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(projects, key = { it.name }) { project ->
                var menuOpen by remember(project.name) { mutableStateOf(false) }
                val selected = project.name in selectedNames
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = {
                                if (selectionMode) toggleSelection(project.name) else onEnter(project.name)
                            },
                            onLongClick = {
                                if (!selectionMode) {
                                    selectionMode = true
                                    selectedNames = setOf(project.name)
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
                                if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            LText(project.name, project.name, style = MaterialTheme.typography.titleMedium)
                            LText(
                                project.path,
                                project.path,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                            LText(
                                "${format.format(Date(project.createdAtEpochMs))} · ${project.recordCount} windows",
                                "${format.format(Date(project.createdAtEpochMs))} · ${project.recordCount} 个窗口",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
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
                                        text = { LText("View", "查看") },
                                        leadingIcon = { Icon(Icons.Outlined.PlayCircle, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            onEnter(project.name)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { LText("Rename", "重命名") },
                                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            renameTarget = project
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { LText("Share", "分享") },
                                        leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            onShare(listOf(project.name))
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { LText("Delete", "删除") },
                                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            deleteTargets = listOf(project.name)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (projects.isEmpty()) {
                item {
                    LText(
                        if (state.projects.isEmpty()) "No projects yet. Tap New to create one or Load to import."
                        else "No matching projects.",
                        if (state.projects.isEmpty()) "还没有项目，点击“新建”创建或“载入”导入。" else "没有匹配的项目。",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        if (selectionMode) {
            val allSelected = projects.isNotEmpty() && projects.all { it.name in selectedNames }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
            ) {
                ScanControl(
                    icon = Icons.Outlined.SelectAll,
                    labelEn = if (allSelected) "Clear All" else "Select All",
                    labelZh = if (allSelected) "取消全选" else "全选",
                    enabled = projects.isNotEmpty() && !state.importing,
                    onClick = {
                        selectedNames = if (allSelected) {
                            selectedNames.filterNot { name -> projects.any { it.name == name } }.toSet()
                        } else {
                            selectedNames + projects.map { it.name }
                        }
                    },
                )
                ScanControl(
                    icon = Icons.Outlined.Share,
                    labelEn = "Share",
                    labelZh = "分享",
                    enabled = selectedNames.isNotEmpty() && !state.importing,
                    onClick = {
                        onShare(selectedNames.toList())
                        selectionMode = false
                        selectedNames = emptySet()
                    },
                )
                ScanControl(
                    icon = Icons.Outlined.Delete,
                    labelEn = "Delete",
                    labelZh = "删除",
                    enabled = selectedNames.isNotEmpty() && !state.importing,
                    onClick = { deleteTargets = selectedNames.toList() },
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
                    enabled = !state.importing,
                    onClick = { showSearch = !showSearch },
                )
                ScanControl(
                    icon = Icons.Outlined.Add,
                    labelEn = "New",
                    labelZh = "新建",
                    enabled = !state.importing,
                    onClick = { showAdd = true },
                )
                ScanControl(
                    icon = Icons.Outlined.UploadFile,
                    labelEn = "Load",
                    labelZh = "载入",
                    enabled = !state.importing,
                    onClick = {
                        importLauncher.launch(
                            arrayOf(
                                "application/zip",
                                "application/x-zip-compressed",
                                "audio/wav",
                                "audio/x-wav",
                                "audio/wave",
                                "audio/vnd.wave",
                                "application/octet-stream",
                            ),
                        )
                    },
                )
            }
        }
    }
    if (showAdd) {
        NameInputDialog(
            titleEn = "Add Project",
            titleZh = "新增项目",
            initialName = "",
            savePath = state.projectRootPath,
            confirmEn = "Add",
            confirmZh = "新增",
            onDismiss = { showAdd = false },
            onConfirm = { name ->
                onCreate(name)
                showAdd = false
            },
        )
    }
    renameTarget?.let { project ->
        NameInputDialog(
            titleEn = "Rename Project",
            titleZh = "重命名项目",
            initialName = project.name,
            savePath = null,
            confirmEn = "Rename",
            confirmZh = "重命名",
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                onRename(project.name, name)
                renameTarget = null
            },
        )
    }
    deleteTargets?.let { targets ->
        AlertDialog(
            onDismissRequest = { deleteTargets = null },
            title = {
                LText(
                    if (targets.size == 1) "Delete Project?" else "Delete Projects?",
                    if (targets.size == 1) "删除项目？" else "删除项目？",
                )
            },
            text = {
                val names = targets.take(4).joinToString("、") { "“$it”" } +
                    if (targets.size > 4) " 等" else ""
                LText(
                    if (targets.size == 1) {
                        "Delete $names and its recording/analysis records? This cannot be undone."
                    } else {
                        "Delete ${targets.size} projects ($names) and all recordings/analysis records? This cannot be undone."
                    },
                    "将删除 ${targets.size} 个项目（$names）的录音和判别记录，且不可恢复。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(targets)
                    deleteTargets = null
                    selectionMode = false
                    selectedNames = emptySet()
                }) { LText("Delete", "删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargets = null }) { LText("Cancel", "取消") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NameInputDialog(
    titleEn: String,
    titleZh: String,
    initialName: String,
    savePath: String?,
    confirmEn: String,
    confirmZh: String,
    fieldLabelEn: String = "Project Name",
    fieldLabelZh: String = "项目名称",
    keyboardHintEn: String = "No on-screen keyboard detected. The current input method may be in " +
        "hardware-keyboard mode.",
    keyboardHintZh: String = "未检测到屏幕键盘，当前输入法可能处于硬件键盘模式，请切换到普通输入法后输入项目名称。",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    var keyboardChecked by remember { mutableStateOf(false) }
    // Hardware-keyboard services can report a 1 px IME inset even though no keyboard is drawn.
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val keyboardVisible = imeBottom > 100

    LaunchedEffect(Unit) {
        // Give the AlertDialog window a moment to attach before requesting focus.
        delay(300)
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
        delay(700)
        keyboardChecked = true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { LText(titleEn, titleZh) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (savePath != null) {
                    LText(
                        "Save path: $savePath",
                        "保存路径：$savePath",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { LText(fieldLabelEn, fieldLabelZh) },
                    shape = AppleSmallShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged { state ->
                            if (state.isFocused) keyboard?.show()
                        },
                )
                if (keyboardChecked && !keyboardVisible) {
                    LText(
                        keyboardHintEn,
                        keyboardHintZh,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(
                        onClick = {
                            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                            runCatching { imm?.showInputMethodPicker() }
                        },
                    ) {
                        LText("Switch Keyboard", "切换输入法")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val trimmed = name.trim()
                if (trimmed.isNotEmpty()) onConfirm(trimmed)
            }) { LText(confirmEn, confirmZh) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { LText("Cancel", "取消") }
        },
    )
}

@Composable
internal fun AudioAnalysisScreen(
    state: AppUiState,
    onPageSelected: (Int) -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
) {
    val pageCount = maxOf(1, state.analysisPageCount, state.results.size, state.historyRecords.size)
    val pagerState = rememberPagerState(
        initialPage = state.currentPage.coerceIn(0, pageCount - 1),
        pageCount = { pageCount },
    )
    val scope = rememberCoroutineScope()
    val latestState by rememberUpdatedState(state)
    val latestOnPageSelected by rememberUpdatedState(onPageSelected)

    LaunchedEffect(state.currentPage) {
        if (pagerState.currentPage != state.currentPage && state.currentPage in 0 until pageCount) {
            pagerState.animateScrollToPage(state.currentPage)
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page != latestState.currentPage) {
                latestOnPageSelected(page)
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LText(
                        "Project",
                        "项目",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LText(
                        state.analysisProjectName ?: "—",
                        state.analysisProjectName ?: "—",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                    )
                }
                Spacer(Modifier.height(2.dp))
                val savePath = state.analysisProjectPath ?: "—"
                LText(
                    "Save path: $savePath",
                    "保存路径：$savePath",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
            val record: StoredSegmentRecord? = state.historyRecords.firstOrNull { it.index == page }
            val liveResult = state.results.getOrNull(page)
            val probabilities = when {
                state.analysisHistory -> record?.probabilities ?: emptyList()
                else -> liveResult?.probabilities?.toList() ?: emptyList()
            }
            val waveform = when {
                state.analysisHistory -> state.historyWaveforms.getOrNull(page) ?: FloatArray(0)
                else -> liveResult?.waveform ?: FloatArray(0)
            }
            val bitmap = when {
                state.analysisHistory -> if (page == state.currentPage) state.historySpectrogram else null
                else -> liveResult?.spectrogram
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GraphPanel(
                        titleEn = "Waveform",
                        titleZh = "波形",
                        modifier = Modifier.weight(1f),
                    ) {
                        WaveformCanvas(waveform, Modifier.fillMaxSize())
                    }
                    GraphPanel(
                        titleEn = "Gammatonegram",
                        titleZh = "伽马通谱图",
                        modifier = Modifier.weight(1f),
                    ) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        } else if (state.historyLoading && page == state.currentPage) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            }
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                val emptyHistory = state.analysisHistory && waveform.isEmpty()
                                LText(
                                    if (emptyHistory) "No recording yet." else "Waiting for analysis…",
                                    if (emptyHistory) "该窗口没有录音。" else "等待分析…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                TimeAxis(page)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppleShape,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        LText(
                            "Analysis Results",
                            "分析结果",
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        if (probabilities.isEmpty()) {
                            LText(
                                if (state.running) "Waiting for the first 10-second window…"
                                else "No analysis record for this window.",
                                if (state.running) "等待第一个 10 秒窗口…" else "该窗口没有分析记录。",
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            val labels = listOf(
                                "Normal" to "正常",
                                "Rhonchi" to "啰音",
                                "Tachypnea" to "过速",
                            )
                            val colors = listOf(
                                Color(0xFF34C759), // Normal: green
                                Color(0xFFFF3B30), // Rhonchi: red
                                Color(0xFFFFCC00), // Tachypnea: yellow
                            )
                            labels.forEachIndexed { index, (en, zh) ->
                                ResultBar(
                                    labelEn = en,
                                    labelZh = zh,
                                    value = probabilities.getOrElse(index) { 0f },
                                    color = colors[index],
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundControl(
                icon = if (state.analysisPaused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                labelEn = if (state.analysisPaused) "Resume Analysis" else "Pause Analysis",
                labelZh = if (state.analysisPaused) "继续分析" else "暂停分析",
                enabled = state.liveSession && state.running,
                onClick = onPause,
            )
            RoundControl(
                icon = Icons.Outlined.Stop,
                labelEn = "Stop Analysis",
                labelZh = "停止分析",
                enabled = state.liveSession && state.running,
                onClick = onStop,
            )
            RoundControl(
                icon = Icons.AutoMirrored.Outlined.Redo,
                labelEn = "Direct Navigation",
                labelZh = "直接跳转",
                enabled = pageCount > 1,
                onClick = {
                    scope.launch { pagerState.animateScrollToPage(pageCount - 1) }
                },
            )
        }

        state.analysisRecordingPath?.takeIf { java.io.File(it).isFile }?.let { path ->
            ProjectAudioPlayer(
                path = path,
                currentPage = pagerState.currentPage,
                pageCount = pageCount,
                onPageSelected = onPageSelected,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val dots = minOf(pageCount, 12)
            for (index in 0 until dots) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(if (index == pagerState.currentPage) 9.dp else 7.dp)
                        .clip(CircleShape)
                        .background(
                            if (index == pagerState.currentPage) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        ),
                )
            }
        }
        if (state.historyError != null) {
            LText(
                state.historyError,
                state.historyError,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ProjectAudioPlayer(
    path: String,
    currentPage: Int,
    pageCount: Int,
    onPageSelected: (Int) -> Unit,
) {
    val player = remember(path) { MediaPlayer() }
    var prepared by remember(path) { mutableStateOf(false) }
    var playing by remember(path) { mutableStateOf(false) }
    var durationMs by remember(path) { mutableStateOf(0) }
    var positionMs by remember(path) { mutableStateOf(0) }
    var dragging by remember(path) { mutableStateOf(false) }
    var dragFraction by remember(path) { mutableStateOf(0f) }
    var lastPlaybackPage by remember(path) { mutableStateOf(0) }
    var showJumpDialog by remember(path) { mutableStateOf(false) }
    var resumeAfterDialog by remember(path) { mutableStateOf(false) }
    val latestPage by rememberUpdatedState(currentPage)
    val latestPageCount by rememberUpdatedState(pageCount)
    val latestOnPageSelected by rememberUpdatedState(onPageSelected)

    fun pageFor(ms: Int): Int =
        (ms.coerceAtLeast(0) / 10_000).coerceIn(0, (latestPageCount - 1).coerceAtLeast(0))

    fun followPlaybackPage(ms: Int, force: Boolean = false) {
        val page = pageFor(ms)
        if (force || page != lastPlaybackPage) {
            lastPlaybackPage = page
            if (page != latestPage) latestOnPageSelected(page)
        }
    }

    DisposableEffect(path) {
        try {
            player.setDataSource(path)
            player.prepare()
            durationMs = player.duration.coerceAtLeast(0)
            prepared = true
        } catch (_: Throwable) {
            prepared = false
        }
        player.setOnCompletionListener {
            playing = false
            positionMs = durationMs
            followPlaybackPage(durationMs, force = true)
        }
        onDispose {
            runCatching { player.release() }
        }
    }

    LaunchedEffect(playing, prepared) {
        while (playing) {
            if (!dragging) {
                val position = player.currentPosition.coerceAtLeast(0)
                positionMs = position
                followPlaybackPage(position)
            }
            delay(200)
        }
    }

    val fraction = if (durationMs > 0) {
        (if (dragging) dragFraction else positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    val playerEnabled = prepared && durationMs > 0

    fun openJumpDialog() {
        if (!playerEnabled) return
        resumeAfterDialog = playing
        if (playing) {
            runCatching { player.pause() }
            positionMs = player.currentPosition.coerceAtLeast(0)
            playing = false
        }
        showJumpDialog = true
    }

    fun closeJumpDialog() {
        showJumpDialog = false
        if (resumeAfterDialog) {
            resumeAfterDialog = false
            if (playerEnabled) {
                if (positionMs >= durationMs) {
                    player.seekTo(0)
                    positionMs = 0
                }
                runCatching { player.start() }
                playing = true
                followPlaybackPage(positionMs, force = true)
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppleShape,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    if (!prepared || durationMs <= 0) return@IconButton
                    if (playing) {
                        player.pause()
                        playing = false
                    } else {
                        if (positionMs >= durationMs) {
                            player.seekTo(0)
                            positionMs = 0
                        }
                        player.start()
                        playing = true
                        followPlaybackPage(positionMs, force = true)
                    }
                },
                enabled = playerEnabled,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = if (playing) "Pause recording" else "Play recording",
                )
            }
            PlaybackSeekBar(
                fraction = fraction,
                enabled = playerEnabled,
                onValueChange = { value ->
                    if (playerEnabled) {
                        dragging = true
                        dragFraction = value
                    }
                },
                onValueChangeFinished = {
                    if (playerEnabled) {
                        val target = (dragFraction * durationMs).toInt()
                        runCatching { player.seekTo(target) }
                        positionMs = target
                        dragging = false
                        followPlaybackPage(target, force = true)
                    }
                },
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
            Row(
                modifier = Modifier
                    .width(104.dp)
                    .clickable(enabled = playerEnabled) { openJumpDialog() },
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LText(
                    formatPlaybackTime(positionMs),
                    formatPlaybackTime(positionMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (playerEnabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LText(
                    " / ${formatPlaybackTime(durationMs)}",
                    " / ${formatPlaybackTime(durationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showJumpDialog) {
        SeekTimeDialog(
            initialSeconds = (positionMs / 1000).coerceAtLeast(0),
            durationMs = durationMs,
            onDismiss = { closeJumpDialog() },
            onSeek = { targetMs ->
                runCatching { player.seekTo(targetMs) }
                positionMs = targetMs
                dragging = false
                followPlaybackPage(targetMs, force = true)
                showJumpDialog = false
                if (resumeAfterDialog) {
                    resumeAfterDialog = false
                    if (targetMs < durationMs) {
                        runCatching { player.start() }
                        playing = true
                    }
                }
            },
        )
    }
}

@Composable
private fun PlaybackSeekBar(
    fraction: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    var widthPx by remember { mutableStateOf(0) }
    val activeColor = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
    }
    val inactiveColor = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.1f)
    }
    val outlineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val ringColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    }
    val innerColor = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    }
    val thumbRadius = 8.dp
    val trackHeight = 8.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { widthPx = it.width }
            .pointerInput(enabled, widthPx) {
                if (!enabled || widthPx <= 0) return@pointerInput
                val radiusPx = thumbRadius.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun update(positionX: Float) {
                        val usable = (widthPx - radiusPx * 2f).coerceAtLeast(1f)
                        currentOnValueChange(((positionX - radiusPx) / usable).coerceIn(0f, 1f))
                    }
                    update(down.position.x)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        update(change.position.x)
                        change.consume()
                        if (!change.pressed) break
                    }
                    currentOnValueChangeFinished()
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = thumbRadius.toPx()
            val height = trackHeight.toPx()
            val centerY = size.height / 2f
            val top = centerY - height / 2f
            val corner = CornerRadius(height / 2f, height / 2f)
            val trackWidth = size.width.coerceAtLeast(radius * 2f)
            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(0f, top),
                size = Size(trackWidth, height),
                cornerRadius = corner,
            )
            val thumbX = radius + (trackWidth - radius * 2f) * fraction.coerceIn(0f, 1f)
            if (thumbX > 0f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(0f, top),
                    size = Size(thumbX, height),
                    cornerRadius = corner,
                )
            }
            drawRoundRect(
                color = outlineColor,
                topLeft = Offset(0f, top),
                size = Size(trackWidth, height),
                cornerRadius = corner,
                style = Stroke(1.dp.toPx()),
            )
            drawCircle(
                color = ringColor,
                radius = radius,
                center = Offset(thumbX, centerY),
            )
            drawCircle(
                color = innerColor,
                radius = radius * 0.44f,
                center = Offset(thumbX, centerY),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeekTimeDialog(
    initialSeconds: Int,
    durationMs: Int,
    onDismiss: () -> Unit,
    onSeek: (Int) -> Unit,
) {
    var input by remember(initialSeconds) { mutableStateOf(initialSeconds.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    var keyboardChecked by remember { mutableStateOf(false) }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val keyboardVisible = imeBottom > 100
    val maxSeconds = durationMs / 1000
    val totalLabel = formatPlaybackTime(durationMs)
    val english = LocalAppLanguage.current == AppLanguage.EN

    LaunchedEffect(Unit) {
        delay(300)
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
        delay(700)
        keyboardChecked = true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { LText("Jump to Time", "跳转到时间") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LText(
                    "Audio length: $totalLabel. Enter whole seconds (0–$maxSeconds).",
                    "音频总长 $totalLabel，请输入 0–$maxSeconds 的整数秒。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        error = null
                    },
                    singleLine = true,
                    label = { LText("Seconds", "秒") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = error != null,
                    shape = AppleSmallShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged { state ->
                            if (state.isFocused) keyboard?.show()
                        },
                )
                if (error != null) {
                    LText(
                        error!!,
                        error!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (keyboardChecked && !keyboardVisible) {
                    LText(
                        "No on-screen keyboard detected. The current input method may be in " +
                            "hardware-keyboard mode.",
                        "未检测到屏幕键盘，当前输入法可能处于硬件键盘模式，请切换到普通输入法后输入时间。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(
                        onClick = {
                            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                            runCatching { imm?.showInputMethodPicker() }
                        },
                    ) {
                        LText("Switch Keyboard", "切换输入法")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val seconds = input.trim().toIntOrNull()
                if (seconds == null) {
                    error = if (english) "Enter a whole number of seconds." else "请输入整数秒数。"
                    return@TextButton
                }
                if (seconds < 0) {
                    error = if (english) "Time cannot be negative." else "时间不能为负数。"
                    return@TextButton
                }
                val targetMs = seconds.toLong() * 1000L
                if (targetMs > durationMs) {
                    error = if (english) {
                        "Time cannot exceed the audio length ($totalLabel)."
                    } else {
                        "不能超过音频总时长（$totalLabel）。"
                    }
                    return@TextButton
                }
                onSeek(targetMs.toInt())
            }) { LText("Jump", "跳转") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { LText("Cancel", "取消") }
        },
    )
}

private fun formatPlaybackTime(ms: Int): String {
    val totalSeconds = (ms.coerceAtLeast(0) / 1000)
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
}

@Composable
private fun GraphPanel(
    titleEn: String,
    titleZh: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(modifier = modifier, shape = AppleShape, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            LText(
                titleEn,
                titleZh,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Surface(
                modifier = Modifier.fillMaxWidth().height(150.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.background,
            ) {
                content()
            }
        }
    }
}

@Composable
private fun WaveformCanvas(samples: FloatArray, modifier: Modifier = Modifier) {
    val lineColor = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val mid = h / 2f
        drawLine(
            color = Color(0xFF9E9E9E).copy(alpha = 0.35f),
            start = Offset(0f, mid),
            end = Offset(w, mid),
            strokeWidth = 1.dp.toPx(),
        )
        if (samples.isEmpty()) return@Canvas
        val path = Path()
        val maxAbs = maxOf(0.05f, samples.maxOf { kotlin.math.abs(it) })
        samples.forEachIndexed { index, value ->
            val x = if (samples.size == 1) 0f else index.toFloat() / (samples.size - 1) * w
            val y = mid - (value / maxAbs).coerceIn(-1f, 1f) * (h * 0.42f)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun TimeAxis(page: Int) {
    val start = page * 10
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            repeat(11) { index ->
                Box(
                    Modifier
                        .width(1.dp)
                        .height(if (index % 5 == 0) 9.dp else 5.dp)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LText("${start}s", "${start}秒", style = MaterialTheme.typography.labelSmall)
            LText("${start + 10}s", "${start + 10}秒", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun ResultBar(
    labelEn: String,
    labelZh: String,
    value: Float,
    color: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LText(
            labelEn,
            labelZh,
            modifier = Modifier.width(88.dp),
            style = MaterialTheme.typography.bodySmall,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(value.coerceIn(0f, 1f))
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(color),
            )
        }
        LText(
            "${(value.coerceIn(0f, 1f) * 100).roundToInt()}%",
            "${(value.coerceIn(0f, 1f) * 100).roundToInt()}%",
            modifier = Modifier.width(44.dp),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun RoundControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    labelEn: String,
    labelZh: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick).padding(4.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (enabled) MaterialTheme.colorScheme.surfaceVariant
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.padding(14.dp).size(28.dp),
                tint = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            )
        }
        Spacer(Modifier.height(4.dp))
        LText(
            labelEn,
            labelZh,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        )
    }
}

data class HelpLine(val en: String, val zh: String)

@Composable
internal fun HelpDialog(screen: Screen, onDismiss: () -> Unit) {
    val lines: List<HelpLine> = when (screen) {
        Screen.HOME -> listOf(
            HelpLine("House: refresh the main screen.", "房子：刷新主界面。"),
            HelpLine("Gear: open Settings.", "齿轮：进入设置。"),
            HelpLine("Device Connection Status shows the current D2 connection.", "设备连接状态显示当前 D2 连接。"),
            HelpLine("Connect to Device opens Bluetooth discovery.", "连接设备：进入蓝牙搜索页面。"),
            HelpLine("Select Save Path and Project Name or Review History opens projects.", "选择保存路径和项目名称或查看历史：进入项目列表。"),
            HelpLine("Start Audio Reception and Analysis records to the selected project.", "开始音频接收与分析：录到当前项目并分析。"),
        )
        Screen.CONNECT -> listOf(
            HelpLine("House: return to the main screen. Arrow: previous screen.", "房子：回主界面；箭头：上一页。"),
            HelpLine("Tap Connect next to a device; the app returns home when connected.", "点击设备右侧 Connect，连接成功后自动回主界面。"),
            HelpLine("Stop Scan pauses discovery; Resume Scan continues; Rescan starts a fresh scan.", "Stop Scan 暂停搜索；Resume Scan 继续；Rescan 重新搜索。"),
            HelpLine("Scan stops after 30 seconds and keeps at most 50 devices.", "最多搜索 30 秒，最多保留 50 个设备。"),
        )
        Screen.PROJECTS -> listOf(
            HelpLine("Tap a project to view its analysis history and play the recording.", "点击项目：查看分析历史并播放录音。"),
            HelpLine("Use ⋯ for View, Rename, Share and Delete.", "右下角更多菜单：查看、重命名、分享、删除。"),
            HelpLine("Tap Select or long-press a project to enter multi-select. The bottom bar changes to Select All, Share and Delete.", "点击“选择”或长按项目进入多选；底部变为全选、分享、删除。"),
            HelpLine("Batch Share packs all selected projects into one zip; Batch Delete asks for confirmation.", "批量分享把所有选中项目打成一个 zip；批量删除会先确认。"),
            HelpLine("Load imports a project zip (single or batch) or a raw WAV from phone storage. Imported files are copied into the app.", "载入会从手机存储导入项目 zip（单个或批量）或裸 WAV，并复制到 App 内。"),
            HelpLine("Search filters by project name, path or creation time.", "Search 按项目名、路径或创建时间筛选。"),
        )
        Screen.ANALYSIS -> listOf(
            HelpLine("Waveform and Gammatonegram show the current 10-second window.", "波形和伽马通谱图显示当前 10 秒窗口。"),
            HelpLine("Pause Analysis suspends live analysis; Stop Analysis saves the recording and records.", "Pause Analysis 暂停实时分析；Stop Analysis 保存录音与记录。"),
            HelpLine("Direct Navigation jumps to the latest 10-second window.", "Direct Navigation 跳到最新的 10 秒窗口。"),
            HelpLine("Playback follows the audio: crossing a 10-second boundary changes the page, and seeking jumps to the window containing the target time.", "播放时会在跨过 10 秒边界后自动翻页；拖动进度条后会跳到目标时间所在窗口。"),
            HelpLine("Tap the time readout to enter seconds and jump. Negative or out-of-range values are rejected with an error.", "点击时间数字可输入整数秒跳转；负数或超出音频时长的输入会被拒绝并提示。"),
            HelpLine("History recomputes the gammatonegram and crops the waveform on entry; no images are stored.", "历史回看时现场重算伽马通谱图并截取波形，不保存谱图文件。"),
        )
        Screen.SETTINGS -> listOf(
            HelpLine("Language, Display Mode, Loaded Model and Experiment Mode are configured here.", "这里可以设置语言、显示模式、载入的模型和实验模式。"),
        )
        else -> listOf(
            HelpLine("House returns to the main screen; arrow returns to the previous screen.", "房子回主界面；箭头回上一页。"),
            HelpLine("The question mark shows this help; the gear opens Settings.", "问号显示本帮助；齿轮进入设置。"),
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { LText("Help", "帮助", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                lines.forEach { line ->
                    LText(line.en, line.zh, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(6.dp))
                LText(
                    "Research prototype only. Not clinically validated; do not use for diagnosis, treatment or emergency decisions.",
                    "科研原型，未经临床验证，不能用于诊断、治疗或急救决策。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { LText("OK", "确定") }
        },
    )
}
