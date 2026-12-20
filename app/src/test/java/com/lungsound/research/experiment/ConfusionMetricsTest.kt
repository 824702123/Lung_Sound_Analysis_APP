package com.lungsound.research.experiment

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ConfusionMetricsTest {
    @Test
    fun computesAccuracyPerClassSensitivitySpecificityAndScore() {
        val matrix = ConfusionMatrix(
            arrayOf(
                intArrayOf(5, 1, 0),
                intArrayOf(1, 4, 1),
                intArrayOf(0, 1, 4),
            ),
        )
        val metrics = ClassificationMetrics.from(matrix)

        assertThat(metrics.total).isEqualTo(17)
        assertThat(metrics.correct).isEqualTo(13)
        assertThat(metrics.accuracy).isWithin(1e-9).of(13.0 / 17.0)
        assertThat(metrics.perClass[0].sensitivity!!).isWithin(1e-9).of(5.0 / 6.0)
        assertThat(metrics.perClass[0].specificity!!).isWithin(1e-9).of(10.0 / 11.0)
        assertThat(metrics.perClass[0].score!!)
            .isWithin(1e-9).of((5.0 / 6.0 + 10.0 / 11.0) / 2.0)
        assertThat(metrics.macroScore!!).isGreaterThan(0.7)
    }

    @Test
    fun mergesMatricesBeforeRecomputingMetrics() {
        val a = ConfusionMatrix(
            arrayOf(
                intArrayOf(2, 1, 0),
                intArrayOf(0, 2, 1),
                intArrayOf(0, 0, 3),
            ),
        )
        val b = ConfusionMatrix(
            arrayOf(
                intArrayOf(1, 0, 0),
                intArrayOf(1, 1, 0),
                intArrayOf(0, 1, 2),
            ),
        )
        val merged = ConfusionMatrix.add(listOf(a, b))
        assertThat(merged.total).isEqualTo(15)
        assertThat(merged.correct).isEqualTo(11)
        assertThat(ClassificationMetrics.from(merged).accuracy)
            .isWithin(1e-9).of(11.0 / 15.0)
    }

    @Test
    fun formatsPercentage() {
        assertThat(0.805.formatPercent()).isEqualTo("80.50%")
        assertThat((null as Double?).formatPercent()).isEqualTo("—")
    }
}
