package com.lungsound.research.experiment

import java.util.Locale

const val EXPERIMENT_CLASS_COUNT = 3

data class ConfusionMatrix(
    val counts: Array<IntArray> = Array(EXPERIMENT_CLASS_COUNT) { IntArray(EXPERIMENT_CLASS_COUNT) },
) {
    init {
        require(counts.size == EXPERIMENT_CLASS_COUNT)
        require(counts.all { it.size == EXPERIMENT_CLASS_COUNT })
    }

    val total: Int get() = counts.sumOf { it.sum() }
    val correct: Int get() = (0 until EXPERIMENT_CLASS_COUNT).sumOf { counts[it][it] }
    val accuracy: Double get() = if (total == 0) 0.0 else correct.toDouble() / total

    fun increment(actual: Int, predicted: Int) {
        require(actual in 0 until EXPERIMENT_CLASS_COUNT)
        require(predicted in 0 until EXPERIMENT_CLASS_COUNT)
        counts[actual][predicted]++
    }

    fun copy(): ConfusionMatrix = ConfusionMatrix(Array(counts.size) { counts[it].copyOf() })

    companion object {
        fun add(matrices: List<ConfusionMatrix>): ConfusionMatrix {
            val out = ConfusionMatrix()
            for (matrix in matrices) {
                for (row in 0 until EXPERIMENT_CLASS_COUNT) {
                    for (col in 0 until EXPERIMENT_CLASS_COUNT) {
                        out.counts[row][col] += matrix.counts[row][col]
                    }
                }
            }
            return out
        }
    }
}

data class ClassMetrics(
    val support: Int,
    val tp: Int,
    val fn: Int,
    val fp: Int,
    val tn: Int,
    val sensitivity: Double?,
    val specificity: Double?,
    val score: Double?,
)

data class ClassificationMetrics(
    val total: Int,
    val correct: Int,
    val accuracy: Double,
    val perClass: List<ClassMetrics>,
    val macroSensitivity: Double?,
    val macroSpecificity: Double?,
    val macroScore: Double?,
) {
    companion object {
        fun from(matrix: ConfusionMatrix): ClassificationMetrics {
            val total = matrix.total
            val perClass = (0 until EXPERIMENT_CLASS_COUNT).map { classIndex ->
                val tp = matrix.counts[classIndex][classIndex]
                val support = matrix.counts[classIndex].sum()
                val predicted = (0 until EXPERIMENT_CLASS_COUNT).sumOf { row ->
                    matrix.counts[row][classIndex]
                }
                val fn = support - tp
                val fp = predicted - tp
                val tn = total - tp - fn - fp
                val se = if (support > 0) tp.toDouble() / support else null
                val sp = if (tn + fp > 0) tn.toDouble() / (tn + fp) else null
                val score = if (se != null && sp != null) (se + sp) / 2.0 else null
                ClassMetrics(support, tp, fn, fp, tn, se, sp, score)
            }
            return ClassificationMetrics(
                total = total,
                correct = matrix.correct,
                accuracy = matrix.accuracy,
                perClass = perClass,
                macroSensitivity = perClass.mapNotNull { it.sensitivity }.averageOrNull(),
                macroSpecificity = perClass.mapNotNull { it.specificity }.averageOrNull(),
                macroScore = perClass.mapNotNull { it.score }.averageOrNull(),
            )
        }
    }
}

private fun List<Double>.averageOrNull(): Double? =
    if (isEmpty()) null else sum() / size

fun Double?.formatPercent(digits: Int = 2): String {
    if (this == null || !isFinite()) return "—"
    return String.format(Locale.US, "%.${digits}f%%", this * 100.0)
}

fun Double?.formatMillis(): String =
    if (this == null || !isFinite()) "—" else String.format(java.util.Locale.US, "%.2f ms", this)
