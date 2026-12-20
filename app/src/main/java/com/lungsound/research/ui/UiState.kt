package com.lungsound.research.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.lungsound.research.dsp.GpuInfo
import com.lungsound.research.experiment.ExperimentBatchResult
import com.lungsound.research.experiment.ExperimentFoldResult
import com.lungsound.research.ml.LungLabel
import com.lungsound.research.ml.ModelKind
import com.lungsound.research.ml.ModelRepository
import com.lungsound.research.ml.RegistrySnapshot
import com.lungsound.research.project.ProjectInfo
import com.lungsound.research.project.StoredSegmentRecord

enum class Screen { HOME, CONNECT, PROJECTS, ANALYSIS, MODELS, BLUETOOTH, AVAILABILITY, SETTINGS, LANGUAGE, DISPLAY_MODE, EXPERIMENT, NOTICE }

enum class SourceMode(val title: String) {
    LOCAL("本地音频"),
    BLUETOOTH("蓝牙听诊器"),
}

data class SegmentResult(
    val index: Int,
    val startSeconds: Int,
    val label: LungLabel,
    val confidence: Float,
    val probabilities: FloatArray,
    val spectrogram: Bitmap,
    val extractionMillis: Long,
    val gpuMillis: Long,
    val postMillis: Long,
    val inferenceLatencyMs: Double,
    val backend: String,
    val modelName: String,
    val waveform: FloatArray = FloatArray(0),
)

data class SessionSummary(
    val totalSegments: Int,
    val completedSegments: Int,
    val sourceName: String,
    val modelName: String,
    val backend: String,
    val modelIsDemo: Boolean,
    val tailSamplesIgnored: Int,
    val inferenceTimesMs: List<Double> = emptyList(),
) {
    val p50: Double?
        get() = percentile(50.0)
    val p95: Double?
        get() = percentile(95.0)

    private fun percentile(p: Double): Double? {
        if (inferenceTimesMs.isEmpty()) return null
        val sorted = inferenceTimesMs.sorted()
        val index = ((p / 100.0) * (sorted.size - 1)).toInt().coerceIn(0, sorted.lastIndex)
        return sorted[index]
    }
}

data class BleDeviceUi(
    val name: String,
    val address: String,
    val rssi: Int,
)

data class PendingShare(
    val uri: String,
    val mimeType: String,
    val title: String,
)

data class BleUiState(
    val supported: Boolean = true,
    val permissionGranted: Boolean = false,
    val scanning: Boolean = false,
    val scanPaused: Boolean = false,
    val devices: List<BleDeviceUi> = emptyList(),
    val connectingAddress: String? = null,
    val connectedName: String? = null,
    val services: List<Pair<String, List<String>>> = emptyList(),
    val mtu: Int? = null,
    val audioPacketCount: Long = 0,
    val decodedSamples: Long = 0,
    val lastPacketLength: Int? = null,
    val status: String = "尚未连接",
    val error: String? = null,
) {
    val connected: Boolean get() = connectedName != null
}

data class AppUiState(
    val screen: Screen = Screen.HOME,
    val sourceMode: SourceMode = SourceMode.LOCAL,
    val localFileUri: String? = null,
    val localFileName: String? = null,
    val selectedModelId: String? = null,
    val availableModels: List<ModelListItem> = emptyList(),
    val selectedModelLabel: String? = null,
    val selectedModelIsDemo: Boolean = false,
    val running: Boolean = false,
    val liveSession: Boolean = false,
    val statusText: String = "",
    val totalSegments: Int = 0,
    val completedSegments: Int = 0,
    val results: List<SegmentResult> = emptyList(),
    val summary: SessionSummary? = null,
    val errorMessage: String? = null,
    val gpuInfo: GpuInfo? = null,
    val gpuError: String? = null,
    val ble: BleUiState = BleUiState(),
    val repositoryWarning: String? = null,
    val busyAction: String? = null,
    val experiment: ExperimentUiState = ExperimentUiState(),
    val projects: List<ProjectInfo> = emptyList(),
    val projectRootPath: String = "",
    val selectedProjectName: String? = null,
    val selectedProjectPath: String? = null,
    val analysisHistory: Boolean = false,
    val analysisProjectName: String? = null,
    val analysisProjectPath: String? = null,
    val analysisPaused: Boolean = false,
    val currentPage: Int = 0,
    val analysisPageCount: Int = 0,
    val historyRecords: List<StoredSegmentRecord> = emptyList(),
    val historyWaveforms: List<FloatArray> = emptyList(),
    val historyWaveform: FloatArray = FloatArray(0),
    val historySpectrogram: Bitmap? = null,
    val historyLoading: Boolean = false,
    val historyError: String? = null,
    val analysisRecordingPath: String? = null,
    val pendingShare: PendingShare? = null,
    val importing: Boolean = false,
    val userMessage: String? = null,
) {
    val canStart: Boolean
        get() = !running &&
            selectedModelId != null &&
            when (sourceMode) {
                SourceMode.LOCAL -> localFileUri != null
                SourceMode.BLUETOOTH -> ble.connected && ble.audioPacketCount > 0
            }

    val progressFraction: Float
        get() = if (totalSegments <= 0) 0f else completedSegments.toFloat() / totalSegments
}

data class ModelListItem(
    val id: String,
    val displayName: String,
    val kind: ModelKind,
    val isDemo: Boolean,
    val available: Boolean,
    val inspectionError: String?,
)

data class ExperimentFoldSummary(
    val fold: Int,
    val total: Int,
    val invalid: Int,
    val classCounts: List<Int>,
)

data class ExperimentDatasetUi(
    val rootPath: String,
    val total: Int,
    val invalid: Int,
    val folds: List<ExperimentFoldSummary>,
    val warnings: List<String>,
) {
    val available: Boolean get() = total > 0
}

data class ExperimentModelUi(
    val id: String,
    val displayName: String,
    val baseName: String,
    val fold: Int,
    val available: Boolean,
)

data class ExperimentGroupUi(
    val baseName: String,
    val models: List<ExperimentModelUi>,
    val conflictFolds: Set<Int>,
) {
    val folds: List<Int> get() = models.map { it.fold }.sorted()
    val complete: Boolean get() = folds.containsAll((1..5).toList())
}

data class ExperimentUiState(
    val dataset: ExperimentDatasetUi? = null,
    val groups: List<ExperimentGroupUi> = emptyList(),
    val selectedBaseName: String? = null,
    val selectedFolds: Set<Int> = emptySet(),
    val running: Boolean = false,
    val status: String = "",
    val completed: Int = 0,
    val total: Int = 0,
    val currentFile: String = "",
    val folds: List<ExperimentFoldResult> = emptyList(),
    val overall: ExperimentBatchResult? = null,
    val report: String? = null,
    val error: String? = null,
    val importStatus: String? = null,
)

fun RegistrySnapshot.toListItems(): List<ModelListItem> = models.map { model ->
    ModelListItem(
        id = model.stored.id,
        displayName = model.stored.displayName,
        kind = model.stored.kind,
        isDemo = model.stored.isDemo,
        available = model.available,
        inspectionError = model.inspectionError,
    )
}

fun ModelRepository.demoDescription(): String =
    "内置演示模型为随机权重，只用于验证推理和延迟，结果没有医学意义。"
