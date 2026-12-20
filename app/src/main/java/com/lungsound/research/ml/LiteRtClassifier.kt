package com.lungsound.research.ml

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import kotlin.math.exp
import kotlin.math.max

enum class LungLabel(val displayName: String) {
    NORMAL("正常"),
    CRACKLE("啰音"),
    TACHYPNEA("过速"),
}

data class Prediction(
    val label: LungLabel,
    val confidence: Float,
    val probabilities: FloatArray,
    val latencyMillis: Double,
    val backend: String,
) {
    companion object {
        val LABELS = listOf(LungLabel.NORMAL.displayName, LungLabel.CRACKLE.displayName, LungLabel.TACHYPNEA.displayName)
    }
}

class ModelContractException(message: String) : Exception(message)

/**
 * Thin synchronous LiteRT wrapper. The inference timer covers:
 * feature tensor ready -> input write -> model run -> output read -> label parse.
 */
class LiteRtClassifier private constructor(
    val file: java.io.File,
    private val model: CompiledModel,
    private val inputBuffer: com.google.ai.edge.litert.TensorBuffer,
    private val outputBuffer: com.google.ai.edge.litert.TensorBuffer,
    val backend: String,
    val signature: TfliteSignature,
) : AutoCloseable {
    private var closed = false

    @Synchronized
    fun predict(rgb: FloatArray): Prediction {
        check(!closed) { "模型已关闭" }
        require(rgb.size == 224 * 224 * 3) {
            "特征张量长度错误：${rgb.size}，期望 ${224 * 224 * 3}"
        }
        val start = System.nanoTime()
        inputBuffer.writeFloat(rgb)
        model.run(listOf(inputBuffer), listOf(outputBuffer))
        val values = outputBuffer.readFloat()
        val elapsedMs = (System.nanoTime() - start) / 1_000_000.0
        if (values.size != 3) {
            throw ModelContractException("模型输出必须是 3 类，实际为 ${values.size}")
        }
        if (values.any { !it.isFinite() }) {
            throw ModelContractException("模型输出了非有限值")
        }
        val probabilities = toProbabilities(values)
        var best = 0
        for (i in 1 until probabilities.size) {
            if (probabilities[i] > probabilities[best]) best = i
        }
        val labels = LungLabel.entries
        return Prediction(
            label = labels[best],
            confidence = probabilities[best],
            probabilities = probabilities,
            latencyMillis = elapsedMs,
            backend = backend,
        )
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        try {
            inputBuffer.close()
        } catch (_: Throwable) {
        }
        try {
            outputBuffer.close()
        } catch (_: Throwable) {
        }
        try {
            model.close()
        } catch (_: Throwable) {
        }
    }

    private fun toProbabilities(values: FloatArray): FloatArray {
        val sum = values.sum()
        val looksLikeProbabilities =
            values.all { it in 0f..1f } && sum > 0.95f && sum < 1.05f
        if (looksLikeProbabilities) {
            return FloatArray(3) { values[it].coerceAtLeast(0f) / values.sum().coerceAtLeast(1e-12f) }
        }
        val maxValue = values.maxOrNull() ?: 0f
        val exponentials = DoubleArray(3) { exp((values[it] - maxValue).toDouble()) }
        val total = exponentials.sum().coerceAtLeast(1e-12)
        return FloatArray(3) { (exponentials[it] / total).toFloat() }
    }

    companion object {
        private const val TAG = "LiteRtClassifier"

        fun validateFile(file: java.io.File): TfliteSignature {
            val signature = TfliteInspector.inspect(file)
            if (!signature.meetsContract()) {
                throw ModelContractException(
                    "模型不符合契约：${signature.describe()}；需要 " +
                        "输入 1×224×224×3 float32、输出 1×3 float32",
                )
            }
            return signature
        }

        fun load(context: Context, file: java.io.File): LiteRtClassifier {
            val signature = validateFile(file)
            var environment: Environment? = null
            var gpuAvailable = false
            try {
                environment = Environment.create(context)
                gpuAvailable = Accelerator.GPU in environment.getAvailableAccelerators()
            } catch (_: Throwable) {
            } finally {
                try {
                    environment?.close()
                } catch (_: Throwable) {
                }
            }

            var lastFailure: Throwable? = null
            if (gpuAvailable) {
                try {
                    return create(context, file, signature, useGpu = true)
                } catch (t: Throwable) {
                    lastFailure = t
                    Log.w(
                        TAG,
                        "GPU accelerator failed for ${file.name}; falling back to CPU: " +
                            (t.message ?: t.javaClass.simpleName),
                        t,
                    )
                }
            }
            try {
                return create(context, file, signature, useGpu = false)
            } catch (t: Throwable) {
                val cause = lastFailure
                val detail = if (cause != null) {
                    "GPU: ${cause.message}; CPU: ${t.message}"
                } else {
                    t.message
                }
                if (t is ModelContractException) throw t
                throw ModelContractException("模型加载或预热失败：$detail", )
            }
        }

        private fun create(
            context: Context,
            file: java.io.File,
            signature: TfliteSignature,
            useGpu: Boolean,
        ): LiteRtClassifier {            val options = if (useGpu) {
                CompiledModel.Options(Accelerator.GPU).apply {
                    gpuOptions = CompiledModel.GpuOptions(
                        precision = CompiledModel.GpuOptions.Precision.FP16_WITH_FP32_ACCUM,
                    )
                }
            } else {
                CompiledModel.Options(Accelerator.CPU).apply {
                    cpuOptions = CompiledModel.CpuOptions(numThreads = 4)
                }
            }
            val model = CompiledModel.create(file.absolutePath, options)
            try {
                val inputs = model.createInputBuffers()
                val outputs = model.createOutputBuffers()
                if (inputs.size != 1 || outputs.size != 1) {
                    inputs.forEach { runCatching { it.close() } }
                    outputs.forEach { runCatching { it.close() } }
                    throw ModelContractException("模型必须恰好有 1 个输入和 1 个输出")
                }
                val input = inputs[0]
                val output = outputs[0]
                try {
                    val zeros = FloatArray(224 * 224 * 3)
                    input.writeFloat(zeros)
                    model.run(listOf(input), listOf(output))
                    val outputValues = output.readFloat()
                    if (outputValues.size != 3) {
                        throw ModelContractException("模型输出必须是 3 类，实际为 ${outputValues.size}")
                    }
                    if (outputValues.any { !it.isFinite() }) {
                        throw ModelContractException("模型预热输出包含非有限值")
                    }
                } catch (t: Throwable) {
                    runCatching { input.close() }
                    runCatching { output.close() }
                    throw t
                }
                return LiteRtClassifier(
                    file = file,
                    model = model,
                    inputBuffer = input,
                    outputBuffer = output,
                    backend = if (useGpu) "GPU" else "CPU",
                    signature = signature,
                )
            } catch (t: Throwable) {
                runCatching { model.close() }
                throw t
            }
        }

        fun makeInputBitmap(rgb: FloatArray): Bitmap? = null // reserved for future debugging export
    }
}
