package com.lungsound.research.experiment

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExperimentReportBuilder {
    private val labels = listOf("正常", "啰音", "过速")
    private val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    fun build(result: ExperimentBatchResult, dataset: ExperimentDataset): String {
        val sb = StringBuilder()
        sb.appendLine("肺音分析（科研）· 实验模式")
        sb.appendLine("模型组：${result.baseName}")
        sb.appendLine("数据集：${dataset.root.absolutePath}")
        sb.appendLine("有效样本：${result.totalSamples} · 跳过：${result.totalSkipped}")
        sb.appendLine("开始：${timestamp.format(Date(result.startedAtEpochMs))}")
        sb.appendLine("结束：${timestamp.format(Date(result.finishedAtEpochMs))}")
        sb.appendLine()
        result.folds.forEach { fold ->
            appendFold(sb, fold)
        }
        sb.appendLine("================ 总体 ================")
        appendMatrix(sb, result.overallMatrix)
        appendMetrics(sb, result.overallMetrics)
        sb.appendLine(
            "总体推理延迟：均 ${result.overallInferenceLatency.meanOrNull().formatMillis()} · " +
                "P50 ${result.overallInferenceLatency.p50OrNull().formatMillis()} · " +
                "P95 ${result.overallInferenceLatency.p95OrNull().formatMillis()}",
        )
        sb.appendLine(
            "总体特征提取：均 ${result.overallFeatureLatency.meanOrNull().formatMillis()} · " +
                "P95 ${result.overallFeatureLatency.p95OrNull().formatMillis()}",
        )
        sb.appendLine("总体完成折：${result.folds.joinToString { it.fold.toString() }}")
        sb.appendLine()
        sb.appendLine("分类类别顺序：正常、啰音、过速")
        sb.appendLine("SE = 敏感度，SP = 特异度，Score = (SE+SP)/2；宏平均为三类算术平均。")
        return sb.toString().trimEnd()
    }

    private fun appendFold(sb: StringBuilder, fold: ExperimentFoldResult) {
        sb.appendLine("---------------- 第 ${fold.fold} 折 ----------------")
        sb.appendLine("模型：${fold.modelName}")
        sb.appendLine("后端：${fold.backend} · 推理样本：${fold.sampleCount} · 跳过：${fold.skippedCount}")
        sb.appendLine("模型加载：${fold.modelLoadMs} ms")
        appendMatrix(sb, fold.matrix)
        appendMetrics(sb, fold.metrics)
        sb.appendLine(
            "推理延迟：均 ${fold.inferenceLatency.meanOrNull().formatMillis()} · " +
                "P50 ${fold.inferenceLatency.p50OrNull().formatMillis()} · " +
                "P95 ${fold.inferenceLatency.p95OrNull().formatMillis()}",
        )
        sb.appendLine(
            "特征提取：均 ${fold.featureLatency.meanOrNull().formatMillis()} · " +
                "P95 ${fold.featureLatency.p95OrNull().formatMillis()}",
        )
        if (fold.errors.isNotEmpty()) {
            sb.appendLine("跳过示例：")
            fold.errors.forEach { sb.appendLine("  $it") }
        }
        sb.appendLine()
    }

    private fun appendMatrix(sb: StringBuilder, matrix: ConfusionMatrix) {
        sb.appendLine("混淆矩阵（行=真实，列=预测）")
        sb.appendLine("真实\\预测\t${labels.joinToString("\t")}")
        labels.forEachIndexed { row, name ->
            sb.append(name)
            matrix.counts[row].forEach { count -> sb.append("\t$count") }
            sb.appendLine()
        }
    }

    private fun appendMetrics(sb: StringBuilder, metrics: ClassificationMetrics) {
        sb.appendLine(
            "Accuracy=${metrics.accuracy.formatPercent()} · " +
                "SE=${metrics.macroSensitivity.formatPercent()} · " +
                "SP=${metrics.macroSpecificity.formatPercent()} · " +
                "Score=${metrics.macroScore.formatPercent()}（宏平均）",
        )
        labels.forEachIndexed { index, name ->
            val m = metrics.perClass[index]
            sb.appendLine(
                "$name：support=${m.support} · SE=${m.sensitivity.formatPercent()} · " +
                    "SP=${m.specificity.formatPercent()} · Score=${m.score.formatPercent()}",
            )
        }
    }
}
