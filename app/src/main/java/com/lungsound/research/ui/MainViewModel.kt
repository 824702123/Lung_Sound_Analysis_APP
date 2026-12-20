package com.lungsound.research.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lungsound.research.audio.AudioFileDecoder
import com.lungsound.research.audio.TenSecondSegmenter
import com.lungsound.research.audio.WavDecoder
import com.lungsound.research.ble.BleController
import com.lungsound.research.dsp.FeatureImageFactory
import com.lungsound.research.dsp.GpuGammatoneExtractor
import com.lungsound.research.dsp.GammatoneSpec
import com.lungsound.research.experiment.ExperimentDataset
import com.lungsound.research.experiment.ExperimentDatasetScanner
import com.lungsound.research.experiment.ExperimentModel
import com.lungsound.research.experiment.ExperimentModelNaming
import com.lungsound.research.experiment.ExperimentReportBuilder
import com.lungsound.research.experiment.ExperimentRunner
import com.lungsound.research.ml.ClassifierCache
import com.lungsound.research.ml.LiteRtClassifier
import com.lungsound.research.ml.ModelKind
import com.lungsound.research.ml.ModelRepository
import com.lungsound.research.project.ProjectPackageManager
import com.lungsound.research.project.ProjectStore
import com.lungsound.research.project.StoredSegmentRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val repository = ModelRepository(context)
    private val classifierCache = ClassifierCache()
    private val extractor = GpuGammatoneExtractor()
    private val projectStore = ProjectStore(context)
    private val packageManager = ProjectPackageManager(context, projectStore)
    private val navigationHistory = NavigationHistory()
    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    @Volatile
    private var bleAudioChannel: Channel<FloatArray>? = null

    @Volatile
    private var liveSessionActive = false

    private val bleController = BleController(
        context = context,
        onState = { ble ->
            val wasLive = _state.value.liveSession
            _state.update { it.copy(ble = ble) }
            if (wasLive && !ble.connected) {
                liveSessionActive = false
                bleAudioChannel?.close()
            }
            if (returnHomeAfterConnect && ble.connected) {
                returnHomeAfterConnect = false
                goHome()
            }
        },
        onAudioSamples = { samples ->
            if (liveSessionActive) {
                bleAudioChannel?.trySend(samples)
            }
        },
    )

    private var analysisJob: Job? = null
    private var liveJob: Job? = null
    private var experimentJob: Job? = null
    private var experimentScanJob: Job? = null
    private var experimentDataset: ExperimentDataset? = null
    private var experimentModelsById: Map<String, ExperimentModel> = emptyMap()
    private var autoStartExperiment = false
    private var returnHomeAfterConnect = false
    private var historyFeatureJob: Job? = null
    private var projectSamples: FloatArray = FloatArray(0)

    init {
        refreshModels()
        refreshBlePermissions()
        refreshProjects()
    }

    fun refreshBlePermissions() {
        _state.update {
            it.copy(
                ble = it.ble.copy(
                    permissionGranted = bleController.hasPermissions(),
                ),
            )
        }
    }

    fun startBleScan() {
        refreshBlePermissions()
        bleController.startScan()
    }

    fun pauseBleScan() {
        bleController.pauseScan()
    }

    fun resumeBleScan() {
        bleController.resumeScan()
    }

    fun stopBleScan() {
        bleController.stopScan()
    }

    fun connectBleAndReturn(address: String) {
        returnHomeAfterConnect = true
        connectBle(address)
    }

    fun refreshProjects() {
        val projects = projectStore.list()
        val saved = projectStore.selectedName()?.takeIf { name -> projects.any { it.name == name } }
        if (saved == null) projectStore.select(null)
        _state.update {
            it.copy(
                projects = projects,
                projectRootPath = projectStore.rootPath(),
                selectedProjectName = saved,
                selectedProjectPath = saved?.let { projectStore.rootPath() },
            )
        }
    }

    fun refreshMain() {
        refreshProjects()
        refreshModels()
        refreshBlePermissions()
    }

    fun openProjects() {
        refreshProjects()
        navigate(Screen.PROJECTS)
    }

    fun createProject(name: String) {
        try {
            val info = projectStore.create(name)
            projectStore.select(info.name)
            refreshProjects()
        } catch (t: Throwable) {
            _state.update { it.copy(errorMessage = t.message ?: "Could not create project") }
        }
    }

    fun deleteProject(name: String) = deleteProjects(listOf(name))

    fun renameProject(oldName: String, newName: String) {
        if (_state.value.running || _state.value.experiment.running) {
            _state.update { it.copy(errorMessage = "请先停止正在进行的分析或实验") }
            return
        }
        try {
            val renamed = projectStore.rename(oldName, newName)
            if (_state.value.analysisProjectName == oldName) {
                _state.update { it.copy(analysisProjectName = renamed.name) }
            }
            refreshProjects()
        } catch (t: Throwable) {
            _state.update { it.copy(errorMessage = t.message ?: "重命名失败") }
        }
    }

    fun deleteProjects(names: List<String>) {
        if (names.isEmpty()) return
        if (_state.value.running || _state.value.experiment.running) {
            _state.update { it.copy(errorMessage = "请先停止正在进行的分析或实验") }
            return
        }
        try {
            names.forEach { projectStore.delete(it) }
            refreshProjects()
        } catch (t: Throwable) {
            refreshProjects()
            _state.update { it.copy(errorMessage = t.message ?: "删除失败") }
        }
    }

    fun shareProjects(names: List<String>) {
        if (names.isEmpty()) return
        if (_state.value.pendingShare != null) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = packageManager.exportProjects(names)
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file,
                )
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            pendingShare = PendingShare(
                                uri = uri.toString(),
                                mimeType = "application/zip",
                                title = if (names.size == 1) "分享项目" else "分享 ${names.size} 个项目",
                            ),
                            errorMessage = null,
                        )
                    }
                }
            } catch (t: Throwable) {
                _state.update { it.copy(errorMessage = t.message ?: "分享打包失败") }
            }
        }
    }

    fun consumePendingShare() {
        _state.update { it.copy(pendingShare = null) }
    }

    fun reportShareFailure(message: String?) {
        _state.update { it.copy(errorMessage = message ?: "无法打开分享面板") }
    }

    fun consumeUserMessage() {
        _state.update { it.copy(userMessage = null) }
    }

    private fun postUserMessage(message: String) {
        _state.update { it.copy(userMessage = message, errorMessage = null) }
    }

    fun importProject(uri: Uri) {
        if (_state.value.importing) return
        if (_state.value.running || _state.value.experiment.running) {
            _state.update { it.copy(errorMessage = "请先停止正在进行的分析或实验") }
            return
        }
        _state.update { it.copy(importing = true, errorMessage = null, userMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                historyFeatureJob?.cancel()
                val displayName = AudioFileDecoder.displayName(context, uri)
                val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
                val lower = displayName.lowercase()
                val imported = when {
                    lower.endsWith(".zip") || mime.contains("zip") ->
                        packageManager.importArchive(
                            uri = uri,
                            sourceName = displayName.substringBeforeLast('.'),
                        )

                    lower.endsWith(".wav") || WavDecoder.isWav(context, uri) ->
                        listOf(importRawWav(uri, displayName))

                    else -> error("只支持项目 .zip 或 WAV 文件")
                }
                if (imported.isNotEmpty()) projectStore.select(imported.first())
                withContext(Dispatchers.Main) {
                    refreshProjects()
                    val message = if (imported.size == 1) {
                        "已载入项目：${imported.first()}"
                    } else {
                        "已载入 ${imported.size} 个项目"
                    }
                    _state.update { it.copy(importing = false, userMessage = message) }
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    refreshProjects()
                    if (t is CancellationException) throw t
                    _state.update {
                        it.copy(
                            importing = false,
                            errorMessage = t.message ?: "载入项目失败",
                        )
                    }
                }
            }
        }
    }

    private suspend fun importRawWav(uri: Uri, displayName: String): String {
        val decoded = AudioFileDecoder.decodeToModelRate(context, uri, displayName)
        require(decoded.samples.isNotEmpty()) { "音频文件为空" }
        val base = displayName.substringBeforeLast('.').ifBlank { "Imported project" }
        val name = projectStore.uniqueProjectName(base)
        projectStore.create(name)
        projectStore.saveRecording(name, decoded.samples)
        val segmentSize = GammatoneSpec.SEGMENT_SAMPLES
        val completeSegments = decoded.samples.size / segmentSize
        if (completeSegments > 0) {
            try {
                val modelId = _state.value.selectedModelId
                val snapshot = repository.snapshot()
                val model = snapshot.models.firstOrNull {
                    it.stored.id == modelId && it.available
                }
                if (model != null) {
                    val classifier = classifierCache.acquire(model.stored.id, model.file) {
                        LiteRtClassifier.load(context, model.file)
                    }.classifier
                    val records = mutableListOf<StoredSegmentRecord>()
                    for (index in 0 until completeSegments) {
                        coroutineContext.ensureActive()
                        val start = index * segmentSize
                        val segment = decoded.samples.copyOfRange(start, start + segmentSize)
                        val result = analyzeSegment(
                            segment = segment,
                            classifier = classifier,
                            index = index,
                            modelName = model.stored.displayName,
                        )
                        records += StoredSegmentRecord(
                            index = result.index,
                            startSeconds = result.startSeconds,
                            labelName = result.label.name,
                            confidence = result.confidence,
                            probabilities = result.probabilities.toList(),
                            backend = result.backend,
                            inferenceLatencyMs = result.inferenceLatencyMs,
                            modelName = result.modelName,
                        )
                    }
                    projectStore.saveAnalysis(name, records)
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.w("LungImport", "WAV imported but analysis failed", t)
            }
        }
        return name
    }

    fun openProjectForHistory(name: String) {
        val project = _state.value.projects.firstOrNull { it.name == name } ?: run {
            _state.update { it.copy(errorMessage = "Project not found") }
            return
        }
        historyFeatureJob?.cancel()
        projectStore.select(name)
        _state.update {
            it.copy(
                selectedProjectName = name,
                selectedProjectPath = projectStore.rootPath(),
                errorMessage = null,
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val samples = if (projectStore.recordingFile(name).isFile) {
                    projectStore.loadRecording(name)
                } else {
                    FloatArray(0)
                }
                val records = projectStore.loadAnalysis(name)
                val pageCount = maxOf(
                    1,
                    (samples.size + GammatoneSpec.SEGMENT_SAMPLES - 1) / GammatoneSpec.SEGMENT_SAMPLES,
                    records.size,
                )
                projectSamples = samples
                navigate(Screen.ANALYSIS)
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            running = false,
                            liveSession = false,
                            analysisHistory = true,
                            analysisProjectName = name,
                            analysisProjectPath = projectStore.rootPath(),
                            analysisRecordingPath = projectStore.recordingFile(name)
                                .takeIf { file -> file.isFile }?.absolutePath,
                            analysisPaused = false,
                            currentPage = 0,
                            analysisPageCount = pageCount,
                            results = emptyList(),
                            historyRecords = records,
                            historyWaveforms = List(pageCount) { page -> waveformWindow(samples, page) },
                            historyWaveform = waveformWindow(samples, 0),
                            historySpectrogram = null,
                            historyLoading = samples.isNotEmpty(),
                            historyError = null,
                            statusText = if (samples.isNotEmpty()) "History · loading features" else "History · empty project",
                            errorMessage = null,
                        )
                    }
                    if (samples.isNotEmpty()) loadHistoryFeature(name, 0)
                }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(errorMessage = t.message ?: "Could not load project")
                }
            }
        }
    }

    fun onAnalysisPageSelected(page: Int) {
        val state = _state.value
        if (page < 0 || page >= state.analysisPageCount) return
        _state.update {
            if (state.analysisHistory) {
                it.copy(currentPage = page, historySpectrogram = null, historyLoading = true, historyError = null)
            } else {
                it.copy(currentPage = page)
            }
        }
        if (state.analysisHistory) loadHistoryFeature(state.analysisProjectName ?: return, page)
    }

    private fun loadHistoryFeature(projectName: String, page: Int) {
        val samples = projectSamples
        if (samples.isEmpty()) return
        val start = page * GammatoneSpec.SEGMENT_SAMPLES
        val end = minOf(samples.size, start + GammatoneSpec.SEGMENT_SAMPLES)
        if (start >= samples.size) return
        val segment = FloatArray(GammatoneSpec.SEGMENT_SAMPLES)
        System.arraycopy(samples, start, segment, 0, end - start)
        historyFeatureJob?.cancel()
        historyFeatureJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val raw = extractor.extract(segment)
                val feature = FeatureImageFactory.create(
                    rawGammatone = raw.energies,
                    renderer = raw.renderer,
                    gpuMillis = raw.gpuMillis,
                )
                withContext(Dispatchers.Main) {
                    if (_state.value.analysisProjectName == projectName && _state.value.currentPage == page) {
                        _state.update {
                            it.copy(
                                historySpectrogram = feature.bitmap,
                                historyWaveform = waveformWindow(samples, page),
                                historyLoading = false,
                                historyError = null,
                            )
                        }
                    }
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    if (_state.value.analysisProjectName == projectName && _state.value.currentPage == page) {
                        _state.update {
                            it.copy(
                                historyLoading = false,
                                historyError = t.message ?: "Could not compute gammatonegram",
                            )
                        }
                    }
                }
            }
        }
    }

    fun startProjectAnalysis() {
        if (_state.value.running) return
        if (_state.value.selectedProjectName == null) {
            _state.update { it.copy(errorMessage = "Select a save path and project first") }
            return
        }
        if (!_state.value.ble.connected) {
            _state.update { it.copy(errorMessage = "Connect to the device first") }
            return
        }
        if (_state.value.selectedModelId == null) {
            _state.update { it.copy(errorMessage = "Load a model in Settings first") }
            return
        }
        _state.update { it.copy(sourceMode = SourceMode.BLUETOOTH) }
        startBluetoothAnalysis()
    }

    fun toggleAnalysisPause() {
        if (!_state.value.running || !_state.value.liveSession) return
        _state.update { it.copy(analysisPaused = !it.analysisPaused) }
    }

    fun startSimulatedProjectAnalysis(audioPath: String) {
        viewModelScope.launch(Dispatchers.Main) {
            delay(2_000)
            if (_state.value.running) return@launch
            if (_state.value.selectedProjectName == null) return@launch
            if (_state.value.selectedModelId == null) return@launch
            _state.update { it.copy(sourceMode = SourceMode.BLUETOOTH) }
            startBluetoothAnalysis(simulatedAudioPath = audioPath)
        }
    }

    fun stopProjectAnalysis() {
        _state.update { it.copy(analysisPaused = false) }
        stopLiveAnalysis()
    }

    fun connectBle(address: String) {
        refreshBlePermissions()
        bleController.connect(address)
    }

    fun disconnectBle() {
        stopLiveAnalysis()
        bleController.disconnect()
    }

    fun navigate(screen: Screen) {
        if (_state.value.experiment.running) return
        if (_state.value.running && screen != Screen.HOME && screen != Screen.SETTINGS) return
        val current = _state.value.screen
        if (current == screen) return
        if (screen == Screen.HOME) {
            navigationHistory.clear()
        } else {
            navigationHistory.record(current)
        }
        _state.update { it.copy(screen = screen, errorMessage = null) }
    }

    /** Android back / top-left back: return to the previous page, never skip it. */
    fun goBack() {
        if (_state.value.experiment.running) return
        if (_state.value.liveSession) stopProjectAnalysis()
        val target = navigationHistory.popOrHome()
        _state.update { it.copy(screen = target, errorMessage = null) }
    }

    /** House shortcut: clear history and jump straight to the main page. */
    fun goHome() {
        if (_state.value.experiment.running) return
        if (_state.value.liveSession) stopProjectAnalysis()
        navigationHistory.clear()
        _state.update { it.copy(screen = Screen.HOME, errorMessage = null) }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun setSourceMode(mode: SourceMode) {
        if (_state.value.running) return
        _state.update { it.copy(sourceMode = mode, errorMessage = null) }
    }

    fun onLocalFileSelected(uri: Uri) {
        if (_state.value.running) return
        viewModelScope.launch(Dispatchers.IO) {
            val name = AudioFileDecoder.displayName(context, uri)
            withContext(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        localFileUri = uri.toString(),
                        localFileName = name,
                        errorMessage = null,
                        sourceMode = SourceMode.LOCAL,
                    )
                }
            }
        }
    }

    fun clearLocalFile() {
        if (_state.value.running) return
        _state.update { it.copy(localFileUri = null, localFileName = null) }
    }

    fun refreshModels() {
        viewModelScope.launch(Dispatchers.IO) {
            val snapshot = repository.snapshot()
            withContext(Dispatchers.Main) {
                applySnapshot(snapshot)
            }
        }
    }

    private fun applySnapshot(snapshot: com.lungsound.research.ml.RegistrySnapshot) {
        _state.update {
            it.copy(
                availableModels = snapshot.toListItems(),
                selectedModelId = snapshot.selectedModel?.stored?.id,
                selectedModelLabel = snapshot.selectedModel?.stored?.displayName,
                selectedModelIsDemo = snapshot.selectedModel?.stored?.isDemo == true,
                repositoryWarning = snapshot.warning,
            )
        }
    }

    fun selectModel(id: String) {
        if (_state.value.running) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val previous = _state.value.selectedModelId
                repository.select(id)
                if (previous != id) classifierCache.invalidate()
                val snapshot = repository.snapshot()
                withContext(Dispatchers.Main) {
                    applySnapshot(snapshot)
                    _state.update { it.copy(errorMessage = null) }
                }
            } catch (t: Throwable) {
                showError("切换模型失败：${t.message}")
            }
        }
    }

    fun importModel(uri: Uri) {
        if (_state.value.running) return
        _state.update { it.copy(busyAction = "正在校验并导入模型…", errorMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val name = AudioFileDecoder.displayName(context, uri)
                    .substringBeforeLast('.')
                    .ifBlank { "导入模型" }
                repository.importModel(context, uri, name)
                classifierCache.invalidate()
                val snapshot = repository.snapshot()
                withContext(Dispatchers.Main) {
                    applySnapshot(snapshot)
                    _state.update { it.copy(busyAction = null, errorMessage = null) }
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(busyAction = null, errorMessage = "模型导入失败：${t.message}")
                    }
                }
            }
        }
    }

    fun deleteModel(id: String) {
        deleteModels(listOf(id))
    }

    fun renameModel(id: String, displayName: String) {
        if (_state.value.running) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.rename(id, displayName)
                val snapshot = repository.snapshot()
                withContext(Dispatchers.Main) {
                    applySnapshot(snapshot)
                    _state.update { it.copy(errorMessage = null) }
                }
            } catch (t: Throwable) {
                showError("重命名模型失败：${t.message}")
            }
        }
    }

    fun deleteModels(ids: List<String>) {
        if (_state.value.running || ids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ids.forEach { repository.delete(it) }
                classifierCache.invalidate()
                val snapshot = repository.snapshot()
                withContext(Dispatchers.Main) {
                    applySnapshot(snapshot)
                    _state.update { it.copy(errorMessage = null) }
                }
            } catch (t: Throwable) {
                showError("删除模型失败：${t.message}")
            }
        }
    }

    fun restoreBuiltIns() {
        if (_state.value.running) return
        _state.update { it.copy(busyAction = "正在恢复内置演示模型…", errorMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.restoreBuiltIns()
                classifierCache.invalidate()
                val snapshot = repository.snapshot()
                withContext(Dispatchers.Main) {
                    val unavailable = snapshot.models.filter { !it.available }
                    applySnapshot(snapshot)
                    _state.update {
                        it.copy(
                            busyAction = null,
                            errorMessage = if (snapshot.models.none { m -> m.available }) {
                                "恢复失败：APK 中没有找到演示模型文件"
                            } else if (unavailable.isNotEmpty()) {
                                "部分演示模型仍不可用：${unavailable.joinToString { m -> m.stored.displayName }}"
                            } else {
                                null
                            },
                        )
                    }
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(busyAction = null, errorMessage = "恢复演示模型失败：${t.message}")
                    }
                }
            }
        }
    }

    fun start() {
        if (_state.value.running) return
        if (_state.value.experiment.running) {
            _state.update { it.copy(errorMessage = "实验模式正在运行，请先取消实验") }
            return
        }
        when (_state.value.sourceMode) {
            SourceMode.LOCAL -> startLocalAnalysis()
            SourceMode.BLUETOOTH -> startBluetoothAnalysis()
        }
    }

    private fun startLocalAnalysis() {
        val uriString = _state.value.localFileUri ?: run {
            _state.update { it.copy(errorMessage = "请先选择本地音频文件") }
            return
        }
        val modelId = _state.value.selectedModelId ?: run {
            _state.update { it.copy(errorMessage = "请先安装并选择模型") }
            return
        }
        analysisJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            running = true,
                            liveSession = false,
                            screen = Screen.HOME,
                            results = emptyList(),
                            summary = null,
                            totalSegments = 0,
                            completedSegments = 0,
                            errorMessage = null,
                            statusText = "正在加载模型…",
                        )
                    }
                }
                val snapshot = repository.snapshot()
                val model = snapshot.models.firstOrNull {
                    it.stored.id == modelId && it.available
                } ?: error("选中的模型不可用")
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(statusText = modelLoadStatus(model.stored.kind))
                    }
                }
                val cached = classifierCache.acquire(model.stored.id, model.file) {
                    LiteRtClassifier.load(context, model.file)
                }
                val loadedClassifier = cached.classifier
                val backend = loadedClassifier.backend
                coroutineContext.ensureActive()
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(statusText = "正在解码音频并重采样到 8 kHz…") }
                }
                val decoded = AudioFileDecoder.decodeToModelRate(
                    context, Uri.parse(uriString), _state.value.localFileName,
                )
                val totalSegments = decoded.samples.size / GammatoneSpec.SEGMENT_SAMPLES
                if (totalSegments <= 0) {
                    error("音频不足 10 秒，无法形成完整分析窗口")
                }
                val tail = decoded.samples.size % GammatoneSpec.SEGMENT_SAMPLES
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            totalSegments = totalSegments,
                            completedSegments = 0,
                            statusText = "音频 ${decoded.samples.size / 8000.0} 秒，共 $totalSegments 个 10 秒窗口" +
                                if (tail > 0) "（末尾 ${"%.1f".format(tail / 8000.0)} 秒不足 10 秒，未分析）" else "",
                        )
                    }
                }
                val inferenceTimes = mutableListOf<Double>()
                for (index in 0 until totalSegments) {
                    coroutineContext.ensureActive()
                    withContext(Dispatchers.Main) {
                        _state.update {
                            it.copy(statusText = "正在提取第 ${index + 1}/$totalSegments 段特征（GPU）…")
                        }
                    }
                    val startSample = index * GammatoneSpec.SEGMENT_SAMPLES
                    val segment = decoded.samples.copyOfRange(
                        startSample, startSample + GammatoneSpec.SEGMENT_SAMPLES,
                    )
                    val result = analyzeSegment(
                        segment = segment,
                        classifier = loadedClassifier,
                        index = index,
                        modelName = model.stored.displayName,
                    )
                    inferenceTimes.add(result.inferenceLatencyMs)
                    withContext(Dispatchers.Main) {
                        _state.update {
                            it.copy(
                                results = it.results + result,
                                completedSegments = index + 1,
                                statusText = "已完成第 ${index + 1}/$totalSegments 段",
                            )
                        }
                    }
                }
                coroutineContext.ensureActive()
                val summary = SessionSummary(
                    totalSegments = totalSegments,
                    completedSegments = totalSegments,
                    sourceName = decoded.sourceName,
                    modelName = model.stored.displayName,
                    backend = backend,
                    modelIsDemo = model.stored.isDemo,
                    tailSamplesIgnored = tail,
                    inferenceTimesMs = inferenceTimes,
                )
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            running = false,
                            statusText = "分析完成",
                            summary = summary,
                        )
                    }
                }
            } catch (t: CancellationException) {
                withContext(NonCancellable + Dispatchers.Main) {
                    _state.update {
                        it.copy(running = false, statusText = "已取消", summary = null)
                    }
                }
            } catch (t: Throwable) {
                withContext(NonCancellable + Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            running = false,
                            statusText = "",
                            errorMessage = t.message ?: "分析失败",
                        )
                    }
                }
            } finally {
                analysisJob = null
            }
        }
    }

    private fun startBluetoothAnalysis(simulatedAudioPath: String? = null) {
        val modelId = _state.value.selectedModelId ?: run {
            _state.update { it.copy(errorMessage = "请先安装并选择模型") }
            return
        }
        if (simulatedAudioPath == null && !_state.value.ble.connected) {
            _state.update { it.copy(errorMessage = "请先在蓝牙页连接 D2") }
            return
        }
        val projectName = _state.value.selectedProjectName ?: run {
            _state.update { it.copy(errorMessage = "请先选择项目") }
            return
        }
        val channel = Channel<FloatArray>(Channel.UNLIMITED)
        bleAudioChannel = channel
        liveSessionActive = true
        _state.update {
            it.copy(
                running = true,
                liveSession = true,
                analysisHistory = false,
                analysisProjectName = projectName,
                analysisProjectPath = projectStore.rootPath(),
                analysisRecordingPath = null,
                analysisPaused = false,
                currentPage = 0,
                analysisPageCount = 0,
                historyRecords = emptyList(),
                historyWaveforms = emptyList(),
                historyWaveform = FloatArray(0),
                historySpectrogram = null,
                results = emptyList(),
                summary = null,
                totalSegments = 0,
                completedSegments = 0,
                screen = Screen.ANALYSIS,
                errorMessage = null,
                statusText = "正在加载模型…",
            )
        }
        liveJob = viewModelScope.launch(Dispatchers.IO) {
            var modelName = "蓝牙模型"
            var backend = "?"
            var isDemo = false
            var completed = 0
            val inferenceTimes = mutableListOf<Double>()
            val allSamples = mutableListOf<FloatArray>()
            try {
                projectStore.clearAnalysis(projectName)
                projectStore.clearRecording(projectName)
                val snapshot = repository.snapshot()
                val model = snapshot.models.firstOrNull {
                    it.stored.id == modelId && it.available
                } ?: error("选中的模型不可用")
                modelName = model.stored.displayName
                isDemo = model.stored.isDemo
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(statusText = modelLoadStatus(model.stored.kind))
                    }
                }
                val cached = classifierCache.acquire(model.stored.id, model.file) {
                    LiteRtClassifier.load(context, model.file)
                }
                val loaded = cached.classifier
                backend = loaded.backend
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            statusText = "D2 live reception · analyses every 10 seconds",
                        )
                    }
                }
                val segmenter = TenSecondSegmenter(GammatoneSpec.SEGMENT_SAMPLES)
                if (simulatedAudioPath != null) {
                    viewModelScope.launch(Dispatchers.IO) {
                        try {
                            val decoded = WavDecoder.decodeFile(File(simulatedAudioPath), File(simulatedAudioPath).name)
                            var offset = 0
                            while (offset < decoded.samples.size && liveSessionActive) {
                                val end = minOf(offset + 60, decoded.samples.size)
                                channel.send(decoded.samples.copyOfRange(offset, end))
                                offset = end
                                delay(1)
                            }
                            channel.close()
                        } catch (t: Throwable) {
                            channel.close()
                        }
                    }
                }
                while (liveSessionActive) {
                    val chunk = channel.receiveCatching().getOrNull() ?: break
                    if (!liveSessionActive) break
                    if (_state.value.analysisPaused) continue
                    allSamples += chunk
                    val segments = segmenter.feed(chunk)
                    for (segment in segments) {
                        if (!liveSessionActive) break
                        coroutineContext.ensureActive()
                        withContext(Dispatchers.Main) {
                            _state.update {
                                it.copy(statusText = "正在分析实时窗口 ${completed + 1}（GPU 特征提取）…")
                            }
                        }
                        val result = analyzeSegment(
                            segment = segment,
                            classifier = loaded,
                            index = completed,
                            modelName = modelName,
                        )
                        completed++
                        inferenceTimes.add(result.inferenceLatencyMs)
                        projectStore.appendRecord(
                            projectName,
                            StoredSegmentRecord(
                                index = result.index,
                                startSeconds = result.startSeconds,
                                labelName = result.label.name,
                                confidence = result.confidence,
                                probabilities = result.probabilities.toList(),
                                backend = result.backend,
                                inferenceLatencyMs = result.inferenceLatencyMs,
                                modelName = result.modelName,
                            ),
                        )
                        withContext(Dispatchers.Main) {
                            _state.update {
                                it.copy(
                                    results = it.results + result,
                                    completedSegments = completed,
                                    analysisPageCount = it.results.size + 1,
                                    currentPage = it.results.size,
                                    statusText = "实时分析中，已完成 $completed 个 10 秒窗口",
                                )
                            }
                        }
                    }
                }
                val summary = if (completed > 0) {
                    SessionSummary(
                        totalSegments = completed,
                        completedSegments = completed,
                        sourceName = "蓝牙 D2 · 实时",
                        modelName = modelName,
                        backend = backend,
                        modelIsDemo = isDemo,
                        tailSamplesIgnored = 0,
                        inferenceTimesMs = inferenceTimes,
                    )
                } else {
                    null
                }
                withContext(NonCancellable + Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            running = false,
                            liveSession = false,
                            summary = summary,
                            statusText = if (completed > 0) "实时分析已停止" else "实时分析已停止（未形成完整窗口）",
                        )
                    }
                }
            } catch (t: CancellationException) {
                withContext(NonCancellable + Dispatchers.Main) {
                    _state.update {
                        it.copy(running = false, liveSession = false, statusText = "实时分析已停止")
                    }
                }
            } catch (t: Throwable) {
                withContext(NonCancellable + Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            running = false,
                            liveSession = false,
                            statusText = "",
                            errorMessage = t.message ?: "蓝牙实时分析失败",
                        )
                    }
                }
            } finally {
                liveSessionActive = false
                if (bleAudioChannel === channel) {
                    bleAudioChannel = null
                }
                if (allSamples.isNotEmpty()) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        runCatching {
                            val total = allSamples.sumOf { it.size }
                            val flat = FloatArray(total)
                            var offset = 0
                            for (chunk in allSamples) {
                                System.arraycopy(chunk, 0, flat, offset, chunk.size)
                                offset += chunk.size
                            }
                            projectStore.saveRecording(projectName, flat)
                        }
                    }
                    withContext(NonCancellable + Dispatchers.Main) {
                        _state.update {
                            it.copy(
                                analysisRecordingPath = projectStore.recordingFile(projectName).absolutePath,
                            )
                        }
                    }
                }
                withContext(NonCancellable + Dispatchers.Main) {
                    refreshProjects()
                }
                liveJob = null
            }
        }
    }

    private suspend fun analyzeSegment(
        segment: FloatArray,
        classifier: LiteRtClassifier,
        index: Int,
        modelName: String,
    ): SegmentResult {
        val raw = extractor.extract(segment)
        coroutineContext.ensureActive()
        val feature = FeatureImageFactory.create(
            rawGammatone = raw.energies,
            renderer = raw.renderer,
            gpuMillis = raw.gpuMillis,
            postStartNanos = System.nanoTime(),
        )
        val prediction = classifier.predict(feature.rgb)
        return SegmentResult(
            index = index,
            startSeconds = index * 10,
            label = prediction.label,
            confidence = prediction.confidence,
            probabilities = prediction.probabilities,
            spectrogram = feature.bitmap,
            extractionMillis = feature.totalMillis,
            gpuMillis = feature.gpuMillis,
            postMillis = feature.postMillis,
            inferenceLatencyMs = prediction.latencyMillis,
            backend = prediction.backend,
            modelName = modelName,
            waveform = waveformFromSamples(segment),
        )
    }

    private fun waveformFromSamples(samples: FloatArray, points: Int = 1200): FloatArray {
        if (samples.isEmpty()) return FloatArray(0)
        val count = minOf(points, samples.size)
        return FloatArray(count) { i ->
            val start = (i.toLong() * samples.size / count).toInt()
            val end = (((i + 1).toLong() * samples.size / count).toInt()).coerceAtLeast(start + 1)
            var best = 0f
            for (j in start until minOf(end, samples.size)) {
                if (kotlin.math.abs(samples[j]) > kotlin.math.abs(best)) best = samples[j]
            }
            best
        }
    }

    private fun waveformWindow(samples: FloatArray, page: Int): FloatArray {
        val start = page * GammatoneSpec.SEGMENT_SAMPLES
        if (start >= samples.size) return FloatArray(0)
        val end = minOf(samples.size, start + GammatoneSpec.SEGMENT_SAMPLES)
        val segment = FloatArray(GammatoneSpec.SEGMENT_SAMPLES)
        System.arraycopy(samples, start, segment, 0, end - start)
        return waveformFromSamples(segment)
    }

    fun cancel() {
        if (_state.value.liveSession) {
            stopLiveAnalysis()
        } else {
            analysisJob?.cancel()
        }
    }

    private fun stopLiveAnalysis() {
        if (!_state.value.liveSession && liveJob == null) return
        liveSessionActive = false
        bleAudioChannel?.close()
        bleAudioChannel = null
        _state.update {
            if (it.liveSession) it.copy(statusText = "正在停止实时分析…") else it
        }
    }

    fun probeGpu() {
        _state.update { it.copy(gpuError = null) }
        viewModelScope.launch {
            try {
                val info = extractor.probe()
                _state.update { it.copy(gpuInfo = info, gpuError = null) }
            } catch (t: Throwable) {
                _state.update { it.copy(gpuError = t.message ?: "GPU 探测失败") }
            }
        }
    }

    fun openExperiment(autoStart: Boolean = false) {
        if (_state.value.running) {
            _state.update { it.copy(errorMessage = "分析进行中，暂时不能进入实验模式") }
            return
        }
        autoStartExperiment = autoStart
        navigate(Screen.EXPERIMENT)
        refreshExperiment()
    }

    fun refreshExperiment() {
        if (_state.value.experiment.running) return
        experimentScanJob?.cancel()
        _state.update {
            it.copy(experiment = it.experiment.copy(status = "正在扫描数据集…", error = null))
        }
        experimentScanJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val dataset = ExperimentDatasetScanner.scan(context)
                val snapshot = repository.snapshot()
                val parsed = snapshot.models
                    .filter { it.available && it.file.isFile }
                    .mapNotNull { installed ->
                        val name = ExperimentModelNaming.parse(installed.stored.displayName)
                            ?: return@mapNotNull null
                        ExperimentModel(
                            id = installed.stored.id,
                            displayName = installed.stored.displayName,
                            file = installed.file,
                            baseName = name.baseName,
                            fold = name.fold,
                        )
                    }
                val groups = ExperimentModelNaming.group(parsed).map { group ->
                    ExperimentGroupUi(
                        baseName = group.baseName,
                        models = group.modelsByFold.values.map { model ->
                            ExperimentModelUi(
                                id = model.id,
                                displayName = model.displayName,
                                baseName = model.baseName,
                                fold = model.fold,
                                available = true,
                            )
                        }.sortedBy { it.fold },
                        conflictFolds = group.conflictsByFold.keys,
                    )
                }
                experimentDataset = dataset
                experimentModelsById = parsed.associateBy { it.id }
                withContext(Dispatchers.Main) {
                    _state.update { current ->
                        val exp = current.experiment
                        val selected = groups.firstOrNull { it.baseName == exp.selectedBaseName }
                            ?: groups.firstOrNull { it.complete }
                            ?: groups.firstOrNull()
                        val available = selected?.models?.map { it.fold }?.toSet().orEmpty()
                        val selectedFolds = exp.selectedFolds.intersect(available)
                            .ifEmpty { available }
                        val datasetUi = dataset.toUi()
                        current.copy(
                            experiment = exp.copy(
                                dataset = datasetUi,
                                groups = groups,
                                selectedBaseName = selected?.baseName,
                                selectedFolds = selectedFolds,
                                status = if (dataset.totalSamples > 0) {
                                    "已扫描 ${dataset.totalSamples} 个有效样本"
                                } else {
                                    "未找到可用数据集"
                                },
                                error = dataset.warnings.firstOrNull { it.startsWith("数据集目录不存在") },
                            ),
                        )
                    }
                    if (autoStartExperiment) {
                        autoStartExperiment = false
                        startExperiment()
                    }
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            experiment = it.experiment.copy(
                                status = "数据集扫描失败",
                                error = t.message ?: "数据集扫描失败",
                            ),
                        )
                    }
                }
            }
        }
    }

    fun selectExperimentGroup(baseName: String) {
        _state.update { current ->
            val group = current.experiment.groups.firstOrNull { it.baseName == baseName }
                ?: return@update current
            current.copy(
                experiment = current.experiment.copy(
                    selectedBaseName = baseName,
                    selectedFolds = group.models.map { it.fold }.toSet(),
                    error = null,
                ),
            )
        }
    }

    fun toggleExperimentFold(fold: Int) {
        _state.update { current ->
            val exp = current.experiment
            if (exp.running) return@update current
            val selected = if (fold in exp.selectedFolds) {
                exp.selectedFolds - fold
            } else {
                exp.selectedFolds + fold
            }
            current.copy(experiment = exp.copy(selectedFolds = selected))
        }
    }

    fun importExperimentModels(uris: List<Uri>) {
        if (uris.isEmpty() || _state.value.running || _state.value.experiment.running) return
        _state.update {
            it.copy(
                experiment = it.experiment.copy(
                    importStatus = "正在导入 0/${uris.size} 个模型…",
                    error = null,
                ),
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            var imported = 0
            val errors = mutableListOf<String>()
            uris.forEachIndexed { index, uri ->
                try {
                    val name = AudioFileDecoder.displayName(context, uri)
                        .substringBeforeLast('.')
                        .ifBlank { "实验模型_${index + 1}" }
                    repository.importModel(context, uri, name)
                    imported++
                } catch (t: Throwable) {
                    errors += "${AudioFileDecoder.displayName(context, uri)}: ${t.message}"
                }
                _state.update {
                    it.copy(
                        experiment = it.experiment.copy(
                            importStatus = "正在导入 ${index + 1}/${uris.size} 个模型…",
                        ),
                    )
                }
            }
            if (imported > 0) classifierCache.invalidate()
            val snapshot = repository.snapshot()
            withContext(Dispatchers.Main) {
                applySnapshot(snapshot)
                _state.update {
                    it.copy(
                        experiment = it.experiment.copy(
                            importStatus = if (errors.isEmpty()) {
                                "已导入 $imported 个模型"
                            } else {
                                "已导入 $imported 个；失败 ${errors.size} 个：${errors.first()}"
                            },
                            error = if (imported == 0) errors.firstOrNull() else null,
                        ),
                    )
                }
                refreshExperiment()
            }
        }
    }

    fun startExperiment() {
        if (_state.value.running || _state.value.experiment.running) return
        val exp = _state.value.experiment
        val group = exp.groups.firstOrNull { it.baseName == exp.selectedBaseName }
            ?: run {
                _state.update { it.copy(experiment = it.experiment.copy(error = "请先选择模型组")) }
                return
            }
        val conflict = group.conflictFolds.intersect(exp.selectedFolds)
        if (conflict.isNotEmpty()) {
            _state.update {
                it.copy(experiment = it.experiment.copy(error = "第 ${conflict.first()} 折有重复模型，请先处理"))
            }
            return
        }
        val models = group.models
            .filter { it.fold in exp.selectedFolds }
            .mapNotNull { experimentModelsById[it.id] }
        if (models.isEmpty()) {
            _state.update { it.copy(experiment = it.experiment.copy(error = "请至少选择一折")) }
            return
        }
        val dataset = experimentDataset
        if (dataset == null) {
            _state.update { it.copy(experiment = it.experiment.copy(error = "数据集尚未扫描")) }
            return
        }
        val missing = models.map { it.fold }.filter { dataset.foldData(it)?.total?.let { n -> n > 0 } != true }
        if (missing.isNotEmpty()) {
            _state.update {
                it.copy(experiment = it.experiment.copy(error = "第 ${missing.joinToString()} 折没有有效数据"))
            }
            return
        }
        val total = models.sumOf { dataset.foldData(it.fold)?.total ?: 0 }
        _state.update {
            it.copy(
                experiment = it.experiment.copy(
                    running = true,
                    status = "准备实验…",
                    completed = 0,
                    total = total,
                    currentFile = "",
                    folds = emptyList(),
                    overall = null,
                    report = null,
                    error = null,
                ),
            )
        }
        experimentJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val runner = ExperimentRunner(context, extractor)
                var lastUpdate = 0L
                val result = runner.run(dataset, models) { progress ->
                    val now = System.currentTimeMillis()
                    if (now - lastUpdate >= 100 || progress.completed == progress.total) {
                        lastUpdate = now
                        _state.update {
                            it.copy(
                                experiment = it.experiment.copy(
                                    status = "第 ${progress.fold} 折 · ${progress.modelName}",
                                    completed = progress.completed,
                                    total = progress.total,
                                    currentFile = progress.currentFile,
                                ),
                            )
                        }
                    }
                }
                val report = ExperimentReportBuilder.build(result, dataset)
                Log.i("ExperimentRun", report)
                runCatching {
                    File(context.getExternalFilesDir(null), "experiment_last_report.txt")
                        .writeText(report)
                }
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            experiment = it.experiment.copy(
                                running = false,
                                status = "实验完成",
                                folds = result.folds,
                                overall = result,
                                report = report,
                                completed = result.totalSamples,
                                total = result.totalSamples,
                            ),
                        )
                    }
                }
            } catch (t: CancellationException) {
                withContext(NonCancellable) {
                    _state.update {
                        it.copy(
                            experiment = it.experiment.copy(
                                running = false,
                                status = "实验已取消",
                                error = null,
                            ),
                        )
                    }
                }
                throw t
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            experiment = it.experiment.copy(
                                running = false,
                                status = "实验失败",
                                error = t.message ?: "实验失败",
                            ),
                        )
                    }
                }
            }
        }
    }

    fun cancelExperiment() {
        if (!_state.value.experiment.running) return
        experimentJob?.cancel()
        experimentJob = null
        _state.update {
            it.copy(
                experiment = it.experiment.copy(
                    running = false,
                    status = "实验已取消",
                    error = null,
                ),
            )
        }
    }

    private fun ExperimentDataset.toUi(): ExperimentDatasetUi = ExperimentDatasetUi(
        rootPath = root.absolutePath,
        total = totalSamples,
        invalid = totalInvalid,
        folds = folds.values.sortedBy { it.fold }.map { fold ->
            ExperimentFoldSummary(
                fold = fold.fold,
                total = fold.total,
                invalid = fold.invalid.size,
                classCounts = fold.classCounts.toList(),
            )
        },
        warnings = warnings,
    )

    private suspend fun showError(message: String) {
        withContext(Dispatchers.Main) {
            _state.update { it.copy(errorMessage = message) }
        }
    }

    private fun modelLoadStatus(kind: ModelKind): String = when (kind) {
        ModelKind.VIM_T -> "正在加载 Vision Mamba-Ti（首次 GPU 编译约 70 秒）…"
        else -> "正在加载模型…"
    }

    override fun onCleared() {
        super.onCleared()
        analysisJob?.cancel()
        experimentScanJob?.cancel()
        experimentJob?.cancel()
        historyFeatureJob?.cancel()
        liveSessionActive = false
        bleAudioChannel?.close()
        liveJob?.cancel()
        classifierCache.close()
        extractor.close()
        bleController.close()
    }

    companion object {
        fun modelFileForDebug(path: String): File = File(path)
    }
}
