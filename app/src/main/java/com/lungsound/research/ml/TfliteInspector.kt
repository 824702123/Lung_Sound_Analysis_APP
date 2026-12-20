package com.lungsound.research.ml

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

data class TensorSignature(
    val shape: IntArray,
    val elementType: Int,
) {
    val shapeText: String get() = shape.joinToString("×")
}

data class TfliteSignature(
    val inputs: List<TensorSignature>,
    val outputs: List<TensorSignature>,
) {
    fun meetsContract(): Boolean {
        if (inputs.size != 1 || outputs.size != 1) return false
        val input = inputs[0]
        val output = outputs[0]
        return input.elementType == TYPE_FLOAT32 &&
            input.shape.contentEquals(intArrayOf(1, 224, 224, 3)) &&
            output.elementType == TYPE_FLOAT32 &&
            output.shape.contentEquals(intArrayOf(1, 3))
    }

    fun describe(): String =
        "输入 ${inputs.joinToString { "${it.shapeText}(${typeName(it.elementType)})" }} / " +
            "输出 ${outputs.joinToString { "${it.shapeText}(${typeName(it.elementType)})" }}"

    companion object {
        const val TYPE_FLOAT32 = 0
        const val TYPE_UINT8 = 3

        fun typeName(type: Int): String = when (type) {
            TYPE_FLOAT32 -> "float32"
            TYPE_UINT8 -> "uint8"
            else -> "type$type"
        }
    }
}

/**
 * Minimal read-only parser for the TFLite FlatBuffer metadata we care about. It reads the
 * subgraph inputs/outputs and tensor shapes without loading the whole model into heap memory.
 */
object TfliteInspector {
    fun inspect(file: File): TfliteSignature {
        require(file.isFile && file.length() >= 8) { "模型文件不存在或过短" }
        FileChannel.open(file.toPath(), StandardOpenOption.READ).use { channel ->
            val buffer = channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size())
                .order(ByteOrder.LITTLE_ENDIAN)
            return parse(buffer)
        }
    }

    private fun parse(buffer: ByteBuffer): TfliteSignature {
        val identifier = ByteArray(4)
        buffer.position(4)
        buffer.get(identifier)
        require(String(identifier) == "TFL3") { "不是有效的 TFLite 文件（缺少 TFL3 标识）" }
        val root = readPos(buffer, 0)
        require(root in 8 until buffer.limit()) { "TFLite 根节点非法" }

        val subgraphsVector = vector(buffer, root, 2)
        require(subgraphsVector > 0) { "TFLite 不含 subgraph" }
        val subgraphCount = vectorLength(buffer, subgraphsVector)
        require(subgraphCount >= 1) { "TFLite subgraph 数量为 0" }
        val subgraph = indirect(buffer, subgraphsVector + 4)
        val tensorsVector = vector(buffer, subgraph, 0)
        require(tensorsVector > 0) { "TFLite 不含 tensor" }
        val tensorCount = vectorLength(buffer, tensorsVector)
        val inputsVector = vector(buffer, subgraph, 1)
        val outputsVector = vector(buffer, subgraph, 2)
        require(inputsVector > 0 && outputsVector > 0) { "TFLite 缺少输入/输出定义" }

        val inputs = readTensorIndexes(buffer, inputsVector).map { index ->
            require(index in 0 until tensorCount) { "输入 tensor 索引越界" }
            readTensor(buffer, tensorsVector, index)
        }
        val outputs = readTensorIndexes(buffer, outputsVector).map { index ->
            require(index in 0 until tensorCount) { "输出 tensor 索引越界" }
            readTensor(buffer, tensorsVector, index)
        }
        return TfliteSignature(inputs, outputs)
    }

    private fun readTensorIndexes(buffer: ByteBuffer, vector: Int): List<Int> {
        val length = vectorLength(buffer, vector)
        require(length in 1..64) { "输入/输出 tensor 数量异常" }
        return (0 until length).map { i ->
            val pos = vector + 4 + i * 4
            readInt(buffer, pos)
        }
    }

    private fun readTensor(buffer: ByteBuffer, tensorsVector: Int, index: Int): TensorSignature {
        val elementPos = tensorsVector + 4 + index * 4
        val tensor = indirect(buffer, elementPos)
        val shapeVector = vector(buffer, tensor, 0)
        val shape = if (shapeVector <= 0) {
            IntArray(0)
        } else {
            val rank = vectorLength(buffer, shapeVector)
            require(rank in 0..8) { "tensor rank 异常：$rank" }
            IntArray(rank) { dim -> readInt(buffer, shapeVector + 4 + dim * 4) }
        }
        val typeOffset = fieldOffset(buffer, tensor, 1)
        // FlatBuffers omits fields equal to their default. The TFLite schema default for
        // Tensor.type is FLOAT32 (0), so an absent type field means float32.
        val type = if (typeOffset == 0) {
            TfliteSignature.TYPE_FLOAT32
        } else {
            buffer.get(tensor + typeOffset).toInt() and 0xff
        }
        return TensorSignature(shape = shape, elementType = type)
    }

    private fun fieldOffset(buffer: ByteBuffer, table: Int, field: Int): Int {
        val vtable = table - readInt(buffer, table)
        require(vtable >= 0 && vtable + 4 <= buffer.limit()) { "FlatBuffer vtable 非法" }
        val vtableSize = readShort(buffer, vtable).toInt() and 0xffff
        val entry = 4 + field * 2
        if (entry + 2 > vtableSize) return 0
        val offset = readShort(buffer, vtable + entry).toInt() and 0xffff
        return if (offset == 0) 0 else offset
    }

    /** Returns the absolute position of a vector table's first element, or -1. */
    private fun vector(buffer: ByteBuffer, table: Int, field: Int): Int {
        val offset = fieldOffset(buffer, table, field)
        if (offset == 0) return -1
        val fieldPos = table + offset
        return indirect(buffer, fieldPos)
    }

    private fun indirect(buffer: ByteBuffer, pos: Int): Int {
        val position = pos + readInt(buffer, pos)
        require(position in 0 until buffer.limit()) { "FlatBuffer 间接偏移非法" }
        return position
    }

    private fun vectorLength(buffer: ByteBuffer, vector: Int): Int {
        val length = readInt(buffer, vector)
        require(length in 0..1_000_000) { "FlatBuffer 向量长度非法" }
        return length
    }

    private fun readInt(buffer: ByteBuffer, pos: Int): Int {
        require(pos >= 0 && pos + 4 <= buffer.limit()) { "FlatBuffer 读取越界" }
        return buffer.getInt(pos)
    }

    private fun readShort(buffer: ByteBuffer, pos: Int): Short {
        require(pos >= 0 && pos + 2 <= buffer.limit()) { "FlatBuffer 读取越界" }
        return buffer.getShort(pos)
    }

    private fun readPos(buffer: ByteBuffer, pos: Int): Int = readInt(buffer, pos)
}
