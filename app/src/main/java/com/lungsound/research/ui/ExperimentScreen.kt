package com.lungsound.research.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.lungsound.research.experiment.ClassificationMetrics
import com.lungsound.research.experiment.ConfusionMatrix
import com.lungsound.research.experiment.ExperimentBatchResult
import com.lungsound.research.experiment.ExperimentFoldResult
import com.lungsound.research.experiment.formatMillis
import com.lungsound.research.experiment.formatPercent

private val ExperimentShape = RoundedCornerShape(12.dp)
private val ClassNames = listOf("正常", "啰音", "过速")

@Composable
internal fun ExperimentScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onSelectGroup: (String) -> Unit,
    onToggleFold: (Int) -> Unit,
    onImportModels: () -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    val exp = state.experiment
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val selectedGroup = exp.groups.firstOrNull { it.baseName == exp.selectedBaseName }
    val canStart = !exp.running &&
        exp.dataset?.available == true &&
        selectedGroup != null &&
        exp.selectedFolds.isNotEmpty()
    val progress = if (exp.total <= 0) 0f else exp.completed.toFloat() / exp.total

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText("真实数据集五折实验", style = MaterialTheme.typography.titleMedium)
                    AppText(
                        "模型文件名必须包含 flod1–flod5；每折只会推理同编号的数据集。" +
                            "指标基于模型输出与文件夹标签比对。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AppText(
                        "Score = (SE + SP) / 2；总体为三类宏平均。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText("数据集", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(shape = ExperimentShape, onClick = onRefresh, enabled = !exp.running) {
                            AppText("重新扫描")
                        }
                    }
                    val dataset = exp.dataset
                    if (dataset == null) {
                        AppText("尚未扫描数据集。", style = MaterialTheme.typography.bodySmall)
                    } else {
                        AppText(
                            "路径：${dataset.rootPath}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        AppText(
                            "有效样本 ${dataset.total} · 跳过 ${dataset.invalid}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        dataset.folds.forEach { fold ->
                            AppText(
                                "第 ${fold.fold} 折：${fold.total} 个" +
                                    "（正常 ${fold.classCounts.getOrElse(0) { 0 }} / " +
                                    "啰音 ${fold.classCounts.getOrElse(1) { 0 }} / " +
                                    "过速 ${fold.classCounts.getOrElse(2) { 0 }}）",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        dataset.warnings.take(4).forEach { warning ->
                            AppText(
                                warning,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText("模型组", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        OutlinedButton(
                            shape = ExperimentShape,
                            onClick = onImportModels,
                            enabled = !exp.running && exp.importStatus == null,
                        ) { AppText("导入权重") }
                    }
                    exp.importStatus?.let {
                        AppText(it, style = MaterialTheme.typography.bodySmall)
                    }
                    if (exp.groups.isEmpty()) {
                        AppText(
                            "没有找到带 flod1–flod5 的模型。请先导入一组权重，例如 resnet-18-flod1 … resnet-18-flod5。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        exp.groups.forEach { group ->
                            val selected = group.baseName == exp.selectedBaseName
                            Card(
                                Modifier.fillMaxWidth(),
                                colors = androidx.compose.material3.CardDefaults.cardColors(
                                    containerColor = if (selected) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                ),
                            ) {
                                Column(
                                    Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(
                                            selected = selected,
                                            onClick = { onSelectGroup(group.baseName) },
                                        )
                                        Column(Modifier.weight(1f)) {
                                            AppText(group.baseName, style = MaterialTheme.typography.titleSmall)
                                            AppText(
                                                if (group.complete) "五折齐全" else "已有折：${group.folds.joinToString()}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    if (selected) {
                                        group.models.chunked(3).forEach { chunk ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                chunk.forEach { model ->
                                                    FilterChip(
                                                        shape = ExperimentShape,
                                                        selected = model.fold in exp.selectedFolds,
                                                        onClick = { onToggleFold(model.fold) },
                                                        enabled = !exp.running,
                                                        label = { AppText("折 ${model.fold}") },
                                                    )
                                                }
                                            }
                                        }
                                        group.models.forEach { model ->
                                            AppText(
                                                "折 ${model.fold} · ${model.displayName}",
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                    }
                                    if (group.conflictFolds.isNotEmpty()) {
                                        AppText(
                                            "冲突折：${group.conflictFolds.joinToString()}（同折有多个模型）",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (exp.error != null) {
            item {
                AppText(
                    exp.error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        item {
            if (exp.running) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            AppText(exp.status, style = MaterialTheme.typography.bodySmall)
                        }
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        AppText(
                            "${exp.completed}/${exp.total} · ${exp.currentFile}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            shape = ExperimentShape,
                            onClick = onCancel,
                            modifier = Modifier.fillMaxWidth(),
                        ) { AppText("取消实验") }
                    }
                }
            } else {
                Button(
                    shape = ExperimentShape,
                    onClick = onStart,
                    enabled = canStart,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    AppText("开始实验")
                }
            }
        }

        item {
            AppText(
                if (exp.running) exp.status else "结果",
                style = MaterialTheme.typography.titleMedium,
            )
        }

        exp.folds.forEach { fold ->
            item {
                FoldResultCard(fold)
            }
        }
        exp.overall?.let { overall ->
            item {
                OverallResultCard(overall)
            }
            item {
                TextButton(
                    shape = ExperimentShape,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        exp.report?.let { report ->
                            clipboard.setText(AnnotatedString(report))
                            Toast.makeText(context, "结果已复制到剪贴板", Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { AppText("复制结果") }
            }
        }
    }
}

@Composable
private fun FoldResultCard(fold: ExperimentFoldResult) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText("第 ${fold.fold} 折", style = MaterialTheme.typography.titleMedium)
            AppText(
                "${fold.modelName} · ${fold.backend} · ${fold.sampleCount} 样本 · 跳过 ${fold.skippedCount}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AppText("模型加载：${fold.modelLoadMs} ms", style = MaterialTheme.typography.labelSmall)
            ConfusionMatrixView(fold.matrix)
            MetricsView(fold.metrics)
            AppText(
                "推理延迟：均 ${fold.inferenceLatency.meanOrNull().formatMillis()} · " +
                    "P50 ${fold.inferenceLatency.p50OrNull().formatMillis()} · " +
                    "P95 ${fold.inferenceLatency.p95OrNull().formatMillis()}",
                style = MaterialTheme.typography.labelSmall,
            )
            AppText(
                "特征提取：均 ${fold.featureLatency.meanOrNull().formatMillis()} · " +
                    "P95 ${fold.featureLatency.p95OrNull().formatMillis()}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (fold.errors.isNotEmpty()) {
                AppText(
                    "跳过示例：${fold.errors.first()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun OverallResultCard(overall: ExperimentBatchResult) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText("总体", style = MaterialTheme.typography.titleMedium)
            AppText(
                "完成折：${overall.folds.joinToString { it.fold.toString() }} · " +
                    "有效样本 ${overall.totalSamples} · 跳过 ${overall.totalSkipped}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ConfusionMatrixView(overall.overallMatrix)
            MetricsView(overall.overallMetrics)
            AppText(
                "推理延迟：均 ${overall.overallInferenceLatency.meanOrNull().formatMillis()} · " +
                    "P50 ${overall.overallInferenceLatency.p50OrNull().formatMillis()} · " +
                    "P95 ${overall.overallInferenceLatency.p95OrNull().formatMillis()}",
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun ConfusionMatrixView(matrix: ConfusionMatrix) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        AppText(
            "混淆矩阵（行=真实，列=预测）",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth()) {
            MatrixCell("真实\\预测", header = true)
            ClassNames.forEach { MatrixCell(it, header = true) }
        }
        matrix.counts.forEachIndexed { row, counts ->
            Row(Modifier.fillMaxWidth()) {
                MatrixCell(ClassNames[row], header = true)
                counts.forEachIndexed { col, count ->
                    MatrixCell(count.toString(), highlight = row == col)
                }
            }
        }
    }
}

@Composable
private fun RowScope.MatrixCell(text: String, header: Boolean = false, highlight: Boolean = false) {
    Box(
        Modifier
            .weight(1f)
            .padding(2.dp)
            .background(
                when {
                    highlight -> MaterialTheme.colorScheme.primaryContainer
                    header -> MaterialTheme.colorScheme.surfaceVariant
                    else -> Color.Transparent
                },
            )
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        AppText(
            text,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun MetricsView(metrics: ClassificationMetrics) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        AppText(
            "Accuracy ${metrics.accuracy.formatPercent()} · " +
                "宏平均 SE ${metrics.macroSensitivity.formatPercent()} · " +
                "SP ${metrics.macroSpecificity.formatPercent()} · " +
                "Score ${metrics.macroScore.formatPercent()}",
            style = MaterialTheme.typography.bodySmall,
        )
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        ClassNames.forEachIndexed { index, name ->
            val m = metrics.perClass[index]
            AppText(
                "$name：support ${m.support} · SE ${m.sensitivity.formatPercent()} · " +
                    "SP ${m.specificity.formatPercent()} · Score ${m.score.formatPercent()}",
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}
