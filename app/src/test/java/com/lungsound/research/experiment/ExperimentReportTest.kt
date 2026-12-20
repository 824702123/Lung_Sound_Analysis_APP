package com.lungsound.research.experiment

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class ExperimentReportTest {
    @Test
    fun reportContainsFoldOverallAndMetrics() {
        val matrix = ConfusionMatrix(
            arrayOf(
                intArrayOf(2, 0, 0),
                intArrayOf(0, 1, 0),
                intArrayOf(0, 0, 1),
            ),
        )
        val metrics = ClassificationMetrics.from(matrix)
        val latency = LatencyStats.from(listOf(1.0, 2.0, 3.0))
        val fold = ExperimentFoldResult(
            fold = 1,
            modelId = "m1",
            modelName = "resnet-18-flod1",
            backend = "GPU",
            modelLoadMs = 10,
            matrix = matrix,
            metrics = metrics,
            sampleCount = 4,
            skippedCount = 0,
            inferenceLatency = latency,
            featureLatency = latency,
            errors = emptyList(),
        )
        val batch = ExperimentBatchResult(
            baseName = "resnet-18",
            folds = listOf(fold),
            overallMatrix = matrix,
            overallMetrics = metrics,
            overallInferenceLatency = latency,
            overallFeatureLatency = latency,
            totalSamples = 4,
            startedAtEpochMs = 0,
            finishedAtEpochMs = 1000,
        )
        val dataset = ExperimentDataset(File("."), emptyMap(), emptyList(), emptyList())
        val report = ExperimentReportBuilder.build(batch, dataset)
        assertThat(report).contains("第 1 折")
        assertThat(report).contains("混淆矩阵")
        assertThat(report).contains("Accuracy")
        assertThat(report).contains("宏平均")
        assertThat(report).contains("总体推理延迟")
    }
}
