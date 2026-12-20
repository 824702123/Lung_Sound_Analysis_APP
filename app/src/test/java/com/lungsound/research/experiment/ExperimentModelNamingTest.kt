package com.lungsound.research.experiment

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class ExperimentModelNamingTest {
    @Test
    fun parsesDocumentedFoldNames() {
        assertThat(ExperimentModelNaming.parse("resnet-18-flod3"))
            .isEqualTo(FoldModelName("resnet-18", 3))
        assertThat(ExperimentModelNaming.parse("vit-flod5"))
            .isEqualTo(FoldModelName("vit", 5))
        assertThat(ExperimentModelNaming.parse("convnext-fold1"))
            .isEqualTo(FoldModelName("convnext", 1))
        assertThat(ExperimentModelNaming.parse("custom-net_fold1_ema_fp32"))
            .isEqualTo(FoldModelName("custom-net", 1))
        assertThat(ExperimentModelNaming.parse("model.tflite"))
            .isNull()
        assertThat(ExperimentModelNaming.parse("resnet-18-flod6"))
            .isNull()
    }

    @Test
    fun groupsModelsAndFindsDuplicateFold() {
        val first = model("resnet-18-flod1", 1)
        val second = model("resnet-18-flod2", 2)
        val duplicate = model("resnet-18-flod2", 2)
        val groups = ExperimentModelNaming.group(listOf(first, second, duplicate))
        assertThat(groups).hasSize(1)
        assertThat(groups[0].modelsByFold.keys).containsExactly(1)
        assertThat(groups[0].conflictsByFold.keys).containsExactly(2)
        assertThat(groups[0].complete).isFalse()
    }

    @Test
    fun mapsDatasetClassFolders() {
        assertThat(ExperimentDatasetScanner.labelForClassFolder("a-normal")).isEqualTo(0)
        assertThat(ExperimentDatasetScanner.labelForClassFolder("b-luoyin")).isEqualTo(1)
        assertThat(ExperimentDatasetScanner.labelForClassFolder("c-guosu")).isEqualTo(2)
        assertThat(ExperimentDatasetScanner.labelForClassFolder("unknown")).isNull()
    }

    private fun model(displayName: String, fold: Int): ExperimentModel {
        val parsed = ExperimentModelNaming.parse(displayName) ?: error("parse failed: $displayName")
        return ExperimentModel(
            id = displayName,
            displayName = displayName,
            file = File(displayName),
            baseName = parsed.baseName,
            fold = fold,
        )
    }
}
