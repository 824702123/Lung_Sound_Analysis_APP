package com.lungsound.research.experiment

import java.io.File

data class FoldModelName(
    val baseName: String,
    val fold: Int,
)

data class ExperimentModel(
    val id: String,
    val displayName: String,
    val file: File,
    val baseName: String,
    val fold: Int,
)

data class ExperimentModelGroup(
    val baseName: String,
    val modelsByFold: Map<Int, ExperimentModel>,
    val conflictsByFold: Map<Int, List<ExperimentModel>>,
) {
    val availableFolds: List<Int> = modelsByFold.keys.sorted()
    val complete: Boolean = (1..5).all { it in modelsByFold }
}

/**
 * Parses the user's fold naming convention. "flod" is the documented spelling,
 * "fold" is accepted as a convenience.
 */
object ExperimentModelNaming {
    private val foldPattern = Regex("""(?i)^(.+?)[-_ ]?(?:flod|fold)[-_ ]?([1-5])(?:[-_ ].*)?$""")

    fun parse(displayName: String): FoldModelName? {
        val stem = displayName.trim()
            .removeSuffix(".tflite")
            .removeSuffix(".TFLITE")
            .trim()
        if (stem.isBlank()) return null
        val match = foldPattern.matchEntire(stem) ?: return null
        val base = match.groupValues[1].trim().trim('-', '_', ' ')
        if (base.isBlank()) return null
        return FoldModelName(baseName = base, fold = match.groupValues[2].toInt())
    }

    fun group(models: List<ExperimentModel>): List<ExperimentModelGroup> {
        return models.groupBy { it.baseName.lowercase() }
            .map { (_, group) ->
                val byFold = group.groupBy { it.fold }
                ExperimentModelGroup(
                    baseName = group.first().baseName,
                    modelsByFold = byFold.mapValues { (_, values) -> values.singleOrNull() }
                        .filterValues { it != null }
                        .mapValues { it.value!! },
                    conflictsByFold = byFold.filterValues { it.size > 1 },
                )
            }
            .sortedBy { it.baseName.lowercase() }
    }
}
