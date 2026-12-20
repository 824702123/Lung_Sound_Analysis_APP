package com.lungsound.research.ml

import android.util.Log
import java.io.File

/**
 * Keeps one compiled classifier alive for the lifetime of the ViewModel.
 *
 * The first load still pays the GPU compilation cost (notably ~74 s for Vim-Ti), but subsequent
 * analyses that use the same model file reuse the CompiledModel without recompiling.
 */
class ClassifierCache {
    data class Result(
        val classifier: LiteRtClassifier,
        val reused: Boolean,
    )

    private data class Entry(
        val modelId: String,
        val path: String,
        val length: Long,
        val lastModified: Long,
        val classifier: LiteRtClassifier,
    )

    private var entry: Entry? = null

    @Synchronized
    fun acquire(
        modelId: String,
        file: File,
        loader: () -> LiteRtClassifier,
    ): Result {
        val current = entry
        if (current != null &&
            current.modelId == modelId &&
            current.path == file.absolutePath &&
            current.length == file.length() &&
            current.lastModified == file.lastModified()
        ) {
            Log.i(TAG, "reuse loaded classifier model=$modelId")
            return Result(current.classifier, reused = true)
        }

        current?.let {
            Log.i(TAG, "close stale classifier model=${it.modelId}")
            runCatching { it.classifier.close() }
        }
        entry = null

        val loaded = loader()
        entry = Entry(
            modelId = modelId,
            path = file.absolutePath,
            length = file.length(),
            lastModified = file.lastModified(),
            classifier = loaded,
        )
        Log.i(TAG, "loaded classifier model=$modelId")
        return Result(loaded, reused = false)
    }

    @Synchronized
    fun invalidate() {
        entry?.let {
            runCatching { it.classifier.close() }
            Log.i(TAG, "invalidated classifier model=${it.modelId}")
        }
        entry = null
    }

    @Synchronized
    fun close() = invalidate()

    private companion object {
        const val TAG = "ClassifierCache"
    }
}
