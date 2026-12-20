package com.lungsound.research.experiment

import android.content.Context
import com.lungsound.research.audio.WavDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class ExperimentSample(
    val file: File,
    val fold: Int,
    val actualClass: Int,
    val relativePath: String,
)

data class InvalidExperimentSample(
    val file: File,
    val relativePath: String,
    val reason: String,
)

data class ExperimentFoldData(
    val fold: Int,
    val samples: List<ExperimentSample>,
    val invalid: List<InvalidExperimentSample>,
) {
    val classCounts: IntArray = IntArray(EXPERIMENT_CLASS_COUNT).also { counts ->
        samples.forEach { counts[it.actualClass]++ }
    }
    val total: Int get() = samples.size
}

data class ExperimentDataset(
    val root: File,
    val folds: Map<Int, ExperimentFoldData>,
    val invalid: List<InvalidExperimentSample>,
    val warnings: List<String>,
) {
    val totalSamples: Int get() = folds.values.sumOf { it.total }
    val totalInvalid: Int get() = invalid.size
    val availableFolds: List<Int> get() = folds.keys.sorted()
    fun foldData(fold: Int): ExperimentFoldData? = folds[fold]
}

object ExperimentDatasetScanner {
    const val EXPECTED_SAMPLE_RATE = 8_000
    const val EXPECTED_CHANNELS = 1
    const val EXPECTED_BITS = 16
    const val EXPECTED_FRAMES = 80_000

    const val FOLDER_NORMAL = "a-normal"
    const val FOLDER_CRACKLE = "b-luoyin"
    const val FOLDER_TACHYPNEA = "c-guosu"

    fun root(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "shujuji")

    fun labelForClassFolder(name: String): Int? = when {
        name.equals(FOLDER_NORMAL, ignoreCase = true) || name.contains("normal", ignoreCase = true) -> 0
        name.equals(FOLDER_CRACKLE, ignoreCase = true) || name.contains("luoyin", ignoreCase = true) -> 1
        name.equals(FOLDER_TACHYPNEA, ignoreCase = true) || name.contains("guosu", ignoreCase = true) -> 2
        else -> null
    }

    suspend fun scan(context: Context): ExperimentDataset = withContext(Dispatchers.IO) {
        scanRoot(root(context))
    }

    fun scanRoot(root: File): ExperimentDataset {
        val warnings = mutableListOf<String>()
        val allInvalid = mutableListOf<InvalidExperimentSample>()
        val folds = mutableMapOf<Int, ExperimentFoldData>()
        if (!root.isDirectory) {
            return ExperimentDataset(
                root = root,
                folds = emptyMap(),
                invalid = emptyList(),
                warnings = listOf("数据集目录不存在：${root.absolutePath}"),
            )
        }

        for (fold in 1..5) {
            val foldDir = File(root, fold.toString())
            val samples = mutableListOf<ExperimentSample>()
            val invalid = mutableListOf<InvalidExperimentSample>()
            if (!foldDir.isDirectory) {
                warnings += "缺少第 $fold 折目录"
                folds[fold] = ExperimentFoldData(fold, emptyList(), emptyList())
                continue
            }

            val classDirs = foldDir.listFiles()?.filter { it.isDirectory }.orEmpty()
            val knownDirs = mutableSetOf<File>()
            for (classDir in classDirs) {
                val actualClass = labelForClassFolder(classDir.name)
                if (actualClass == null) {
                    warnings += "忽略未知类别目录：${classDir.absolutePath}"
                    continue
                }
                knownDirs += classDir
                val files = classDir.listFiles()
                    ?.filter { it.isFile && it.extension.equals("wav", ignoreCase = true) }
                    ?.sortedBy { it.name.lowercase() }
                    .orEmpty()
                if (files.isEmpty()) {
                    warnings += "${classDir.name} 没有 WAV 文件"
                }
                for (file in files) {
                    val relative = file.relativeTo(root).path
                    try {
                        val info = WavDecoder.readFileInfo(file)
                        val reason = when {
                            info.sampleRate != EXPECTED_SAMPLE_RATE ->
                                "采样率 ${info.sampleRate} Hz，要求 8 kHz"
                            info.channels != EXPECTED_CHANNELS ->
                                "声道数 ${info.channels}，要求单声道"
                            info.bitsPerSample != EXPECTED_BITS ->
                                "位深 ${info.bitsPerSample} bit，要求 16-bit PCM"
                            info.frameCount != EXPECTED_FRAMES ->
                                "长度 ${info.frameCount} 样本，要求 80,000（10 秒）"
                            else -> null
                        }
                        if (reason != null) {
                            invalid += InvalidExperimentSample(file, relative, reason)
                        } else {
                            samples += ExperimentSample(file, fold, actualClass, relative)
                        }
                    } catch (t: Throwable) {
                        invalid += InvalidExperimentSample(
                            file,
                            relative,
                            t.message ?: "WAV 读取失败",
                        )
                    }
                }
            }
            knownDirs.forEach { classDir ->
                if (classDir.listFiles()?.any { it.isFile } != true) {
                    warnings += "${classDir.name} 没有有效音频"
                }
            }
            allInvalid += invalid
            folds[fold] = ExperimentFoldData(fold, samples, invalid)
        }
        return ExperimentDataset(root, folds, allInvalid, warnings)
    }
}
