package com.lungsound.research.experiment

import android.content.Context
import com.lungsound.research.audio.WavDecoder
import com.lungsound.research.dsp.FeatureImageFactory
import com.lungsound.research.dsp.GammatoneSpec
import com.lungsound.research.dsp.GpuGammatoneExtractor
import com.lungsound.research.ml.LiteRtClassifier
import kotlinx.coroutines.ensureActive
import java.io.File
import kotlin.coroutines.coroutineContext

data class LatencyStats(
    val count: Int,
    val meanMs: Double,
    val p50Ms: Double,
    val p95Ms: Double,
    val minMs: Double,
    val maxMs: Double,
) {
    companion object {
        fun from(values: List<Double>): LatencyStats {
            if (values.isEmpty()) {
                return LatencyStats(0, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN)
            }
            val sorted = values.sorted()
            val mean = sorted.sum() / sorted.size
            return LatencyStats(
                count = sorted.size,
                meanMs = mean,
                p50Ms = percentile(sorted, 50.0),
                p95Ms = percentile(sorted, 95.0),
                minMs = sorted.first(),
                maxMs = sorted.last(),
            )
        }

        private fun percentile(sorted: List<Double>, p: Double): Double {
            if (sorted.isEmpty()) return Double.NaN
            val index = ((p / 100.0) * (sorted.size - 1)).toInt().coerceIn(0, sorted.lastIndex)
            return sorted[index]
        }
    }

    fun meanOrNull(): Double? = meanMs.takeIf { it.isFinite() }
    fun p50OrNull(): Double? = p50Ms.takeIf { it.isFinite() }
    fun p95OrNull(): Double? = p95Ms.takeIf { it.isFinite() }
}

data class ExperimentProgress(
    val fold: Int,
    val modelName: String,
    val completed: Int,
    val total: Int,
    val currentFile: String,
)

data class ExperimentFoldResult(
    val fold: Int,
    val modelId: String,
    val modelName: String,
    val backend: String,
    val modelLoadMs: Long,
    val matrix: ConfusionMatrix,
    val metrics: ClassificationMetrics,
    val sampleCount: Int,
    val skippedCount: Int,
    val inferenceLatency: LatencyStats,
    val featureLatency: LatencyStats,
    val errors: List<String>,
)

data class ExperimentBatchResult(
    val baseName: String,
    val folds: List<ExperimentFoldResult>,
    val overallMatrix: ConfusionMatrix,
    val overallMetrics: ClassificationMetrics,
    val overallInferenceLatency: LatencyStats,
    val overallFeatureLatency: LatencyStats,
    val totalSamples: Int,
    val startedAtEpochMs: Long,
    val finishedAtEpochMs: Long,
) {
    val totalSkipped: Int get() = folds.sumOf { it.skippedCount }
}

class ExperimentRunner(
    private val context: Context,
    private val extractor: GpuGammatoneExtractor,
) {
    suspend fun run(
        dataset: ExperimentDataset,
        models: List<ExperimentModel>,
        onProgress: (ExperimentProgress) -> Unit,
    ): ExperimentBatchResult {
        require(models.isNotEmpty()) { "没有选中模型" }
        require(models.map { it.fold }.distinct().size == models.size) { "同一折只能选择一个模型" }
        val total = models.sumOf { model ->
            dataset.foldData(model.fold)?.total ?: 0
        }
        var completed = 0
        val startedAt = System.currentTimeMillis()
        val results = mutableListOf<ExperimentFoldResult>()
        val allInferenceTimes = mutableListOf<Double>()
        val allFeatureTimes = mutableListOf<Double>()

        for (model in models.sortedBy { it.fold }) {
            coroutineContext.ensureActive()
            val fold = dataset.foldData(model.fold)
                ?: error("缺少第 ${model.fold} 折数据")
            if (fold.total == 0) error("第 ${model.fold} 折没有有效音频")
            val matrix = ConfusionMatrix()
            val inferenceTimes = mutableListOf<Double>()
            val featureTimes = mutableListOf<Double>()
            val errors = mutableListOf<String>()
            var skipped = fold.invalid.size
            val loadStarted = System.nanoTime()
            val classifier = LiteRtClassifier.load(context, model.file)
            val modelLoadMs = (System.nanoTime() - loadStarted) / 1_000_000
            try {
                for (sample in fold.samples) {
                    coroutineContext.ensureActive()
                    val decoded = try {
                        WavDecoder.decodeFile(sample.file, sample.relativePath).also {
                            if (it.sampleRate != GammatoneSpec.SAMPLE_RATE) {
                                error("采样率 ${it.sampleRate} Hz")
                            }
                            if (it.samples.size != GammatoneSpec.SEGMENT_SAMPLES) {
                                error("样本数 ${it.samples.size}，要求 ${GammatoneSpec.SEGMENT_SAMPLES}")
                            }
                        }
                    } catch (t: Throwable) {
                        if (t is kotlinx.coroutines.CancellationException) throw t
                        skipped++
                        if (errors.size < 20) {
                            errors += "${sample.relativePath}: ${t.message ?: t.javaClass.simpleName}"
                        }
                        null
                    }
                    if (decoded != null) {
                        val raw = extractor.extract(decoded.samples)
                        val feature = FeatureImageFactory.create(
                            rawGammatone = raw.energies,
                            renderer = raw.renderer,
                            gpuMillis = raw.gpuMillis,
                            postStartNanos = System.nanoTime(),
                        )
                        featureTimes += feature.totalMillis.toDouble()
                        val prediction = classifier.predict(feature.rgb)
                        matrix.increment(sample.actualClass, prediction.label.ordinal)
                        inferenceTimes += prediction.latencyMillis
                    }
                    completed++
                    onProgress(
                        ExperimentProgress(
                            fold = model.fold,
                            modelName = model.displayName,
                            completed = completed,
                            total = total,
                            currentFile = sample.relativePath,
                        ),
                    )
                }
            } finally {
                classifier.close()
            }
            if (matrix.total == 0) {
                throw IllegalStateException("第 ${model.fold} 折没有成功推理样本")
            }
            allInferenceTimes += inferenceTimes
            allFeatureTimes += featureTimes
            val metrics = ClassificationMetrics.from(matrix)
            results += ExperimentFoldResult(
                fold = model.fold,
                modelId = model.id,
                modelName = model.displayName,
                backend = classifier.backend,
                modelLoadMs = modelLoadMs,
                matrix = matrix,
                metrics = metrics,
                sampleCount = matrix.total,
                skippedCount = skipped,
                inferenceLatency = LatencyStats.from(inferenceTimes),
                featureLatency = LatencyStats.from(featureTimes),
                errors = errors,
            )
        }

        val overallMatrix = ConfusionMatrix.add(results.map { it.matrix })
        return ExperimentBatchResult(
            baseName = models.first().baseName,
            folds = results,
            overallMatrix = overallMatrix,
            overallMetrics = ClassificationMetrics.from(overallMatrix),
            overallInferenceLatency = LatencyStats.from(allInferenceTimes),
            overallFeatureLatency = LatencyStats.from(allFeatureTimes),
            totalSamples = overallMatrix.total,
            startedAtEpochMs = startedAt,
            finishedAtEpochMs = System.currentTimeMillis(),
        )
    }
}
