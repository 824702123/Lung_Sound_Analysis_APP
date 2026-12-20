package com.lungsound.research.ml

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

enum class ModelKind(val displayName: String) {
    RESNET18("ResNet-18"),
    VIT_T("ViT-T"),
    VIM_T("Vision Mamba-Ti"),
    CUSTOM("自定义模型"),
}

@Serializable
data class StoredModel(
    val id: String,
    val displayName: String,
    val kindName: String,
    val fileName: String,
    val isDemo: Boolean,
    val createdAtEpochMs: Long,
) {
    val kind: ModelKind
        get() = ModelKind.entries.firstOrNull { it.name == kindName } ?: ModelKind.CUSTOM
}

@Serializable
data class ModelRegistry(
    val models: List<StoredModel> = emptyList(),
    val selectedId: String? = null,
)

data class InstalledModel(
    val stored: StoredModel,
    val file: File,
    val available: Boolean,
    val signature: TfliteSignature? = null,
    val inspectionError: String? = null,
)

data class RegistrySnapshot(
    val models: List<InstalledModel>,
    val selectedId: String?,
    val warning: String? = null,
) {
    val selectedModel: InstalledModel?
        get() = models.firstOrNull { it.stored.id == selectedId && it.available }
            ?: models.firstOrNull { it.available }
}

class ModelRepository(private val context: Context) {
    private val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
    private val registryFile = AtomicFile(File(context.filesDir, "model-registry.json"))
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    @Synchronized
    fun snapshot(): RegistrySnapshot {
        val registry = readRegistry()
        var warning: String? = null
        if (!registryFile.baseFile.exists()) {
            seedBuiltIns(registry)
            return snapshot()
        }
        val models = registry.models.map { model ->
            val file = File(modelsDir, model.fileName)
            if (!file.isFile) {
                InstalledModel(model, file, available = false, inspectionError = "模型文件缺失")
            } else {
                try {
                    val sig = TfliteInspector.inspect(file)
                    if (!sig.meetsContract()) {
                        InstalledModel(
                            model, file, available = false,
                            signature = sig,
                            inspectionError = "形状不符合契约：${sig.describe()}",
                        )
                    } else {
                        InstalledModel(model, file, available = true, signature = sig)
                    }
                } catch (t: Throwable) {
                    InstalledModel(
                        model, file, available = false,
                        inspectionError = t.message ?: "模型检查失败",
                    )
                }
            }
        }
        if (models.isEmpty()) {
            warning = "尚未安装可用模型，请导入 TFLite 模型"
        }
        val selected = registry.selectedId?.takeIf { id ->
            models.any { it.stored.id == id && it.available }
        } ?: models.firstOrNull { it.available }?.stored?.id
        if (selected != registry.selectedId) {
            writeRegistry(registry.copy(selectedId = selected))
        }
        return RegistrySnapshot(models, selected, warning)
    }

    @Synchronized
    fun select(modelId: String) {
        val registry = readRegistry()
        require(registry.models.any { it.id == modelId }) { "模型不存在" }
        writeRegistry(registry.copy(selectedId = modelId))
    }

    @Synchronized
    fun rename(modelId: String, displayName: String): String {
        val registry = readRegistry()
        require(registry.models.any { it.id == modelId }) { "模型不存在" }
        val safeName = displayName.trim().ifBlank { "导入模型" }.take(60)
        val updated = registry.models.map { model ->
            if (model.id == modelId) model.copy(displayName = safeName) else model
        }
        writeRegistry(registry.copy(models = updated))
        return safeName
    }

    @Synchronized
    fun delete(modelId: String) {
        val registry = readRegistry()
        val target = registry.models.firstOrNull { it.id == modelId } ?: return
        val file = File(modelsDir, target.fileName)
        if (file.exists() && !file.delete()) {
            throw IllegalStateException("无法删除模型文件")
        }
        val remaining = registry.models.filterNot { it.id == modelId }
        val nextSelected = if (registry.selectedId == modelId) {
            remaining.firstOrNull { File(modelsDir, it.fileName).isFile }?.id
        } else {
            registry.selectedId
        }
        writeRegistry(registry.copy(models = remaining, selectedId = nextSelected))
    }

    /**
     * Copies a user selected TFLite into private storage and validates it with a real load +
     * warm-up inference. A model is only committed after validation succeeds.
     */
    @Synchronized
    fun importModel(context: Context, uri: Uri, displayName: String): InstalledModel {
        val safeName = displayName.trim().ifBlank { "导入模型" }.take(60)
        val id = "custom_${UUID.randomUUID()}"
        val fileName = "$id.tflite"
        val temp = File(context.cacheDir, "import_$id.tflite")
        val finalFile = File(modelsDir, fileName)
        try {
            copyLimited(context, uri, temp, maxBytes = 300L * 1024 * 1024)
            val signature = LiteRtClassifier.validateFile(temp)
            LiteRtClassifier.load(context, temp).close()
            if (!temp.renameTo(finalFile)) {
                temp.copyTo(finalFile, overwrite = true)
                temp.delete()
            }
            val stored = StoredModel(
                id = id,
                displayName = safeName,
                kindName = ModelKind.CUSTOM.name,
                fileName = fileName,
                isDemo = false,
                createdAtEpochMs = System.currentTimeMillis(),
            )
            val registry = readRegistry()
            writeRegistry(
                registry.copy(
                    models = registry.models + stored,
                    selectedId = stored.id,
                ),
            )
            return InstalledModel(stored, finalFile, available = true, signature = signature)
        } catch (t: Throwable) {
            temp.delete()
            finalFile.delete()
            if (t is ModelContractException) throw t
            throw IllegalStateException("模型导入失败：${t.message}", t)
        }
    }

    @Synchronized
    fun restoreBuiltIns(): Int {
        var copied = 0
        for (spec in BUILT_INS) {
            val destination = File(modelsDir, spec.fileName)
            if (!destination.isFile) {
                try {
                    context.assets.open(spec.assetPath).use { input ->
                        FileOutputStream(destination).use { output -> input.copyTo(output) }
                    }
                    copied++
                } catch (_: Throwable) {
                    destination.delete()
                }
            }
        }
        val registry = readRegistry()
        val existingIds = registry.models.map { it.id }.toMutableSet()
        val addition = BUILT_INS.filter { it.id !in existingIds }.map { spec ->
            StoredModel(
                id = spec.id,
                displayName = spec.displayName,
                kindName = spec.kind.name,
                fileName = spec.fileName,
                isDemo = true,
                createdAtEpochMs = System.currentTimeMillis(),
            )
        }
        val all = registry.models + addition
        val selected = registry.selectedId?.takeIf { id -> all.any { it.id == id } }
            ?: addition.firstOrNull()?.id
            ?: registry.selectedId
        writeRegistry(registry.copy(models = all, selectedId = selected))
        return copied
    }

    fun availableModelFile(snapshot: RegistrySnapshot): File? {
        val selected = snapshot.selectedModel ?: return null
        return selected.file.takeIf { it.isFile && selected.available }
    }

    private fun seedBuiltIns(registry: ModelRegistry) {
        if (registry.models.isNotEmpty()) {
            writeRegistry(registry)
            return
        }
        val seeded = BUILT_INS.map { spec ->
            val file = File(modelsDir, spec.fileName)
            if (!file.isFile) {
                try {
                    context.assets.open(spec.assetPath).use { input ->
                        FileOutputStream(file).use { output -> input.copyTo(output) }
                    }
                } catch (_: Throwable) {
                }
            }
            StoredModel(
                id = spec.id,
                displayName = spec.displayName,
                kindName = spec.kind.name,
                fileName = spec.fileName,
                isDemo = true,
                createdAtEpochMs = System.currentTimeMillis(),
            )
        }
        val selected = seeded.firstOrNull { File(modelsDir, it.fileName).isFile }?.id
        writeRegistry(ModelRegistry(models = seeded, selectedId = selected))
    }

    private fun readRegistry(): ModelRegistry {
        return try {
            if (!registryFile.baseFile.exists()) return ModelRegistry()
            registryFile.openRead().use { stream ->
                val text = stream.readBytes().toString(Charsets.UTF_8)
                if (text.isBlank()) return ModelRegistry()
                json.decodeFromString(ModelRegistry.serializer(), text)
            }
        } catch (_: Exception) {
            ModelRegistry()
        }
    }

    private fun writeRegistry(registry: ModelRegistry) {
        val stream = registryFile.startWrite()
        try {
            stream.write(json.encodeToString(ModelRegistry.serializer(), registry).toByteArray(Charsets.UTF_8))
            registryFile.finishWrite(stream)
        } catch (t: Throwable) {
            registryFile.failWrite(stream)
            throw t
        }
    }

    private fun copyLimited(context: Context, uri: Uri, destination: File, maxBytes: Long) {
        val input = context.contentResolver.openInputStream(uri)
            ?: error("无法打开模型文件")
        input.use { source ->
            FileOutputStream(destination).use { target ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) error("模型文件超过 300 MB 上限")
                    target.write(buffer, 0, read)
                }
            }
        }
    }

    private data class BuiltInSpec(
        val id: String,
        val displayName: String,
        val kind: ModelKind,
        val fileName: String,
        val assetPath: String,
    )

    companion object {
        private val BUILT_INS = listOf(
            BuiltInSpec(
                id = "demo_resnet18",
                displayName = "ResNet-18（FP16 演示·未训练）",
                kind = ModelKind.RESNET18,
                fileName = "demo_resnet18.tflite",
                assetPath = "models/resnet18_demo.tflite",
            ),
            BuiltInSpec(
                id = "demo_vit_t",
                displayName = "ViT-T（FP16 演示·未训练）",
                kind = ModelKind.VIT_T,
                fileName = "demo_vit_t.tflite",
                assetPath = "models/vit_t_demo.tflite",
            ),
            BuiltInSpec(
                id = "demo_vim_ti",
                displayName = "Vision Mamba-Ti 24层（FP16 纯PyTorch·单向演示）",
                kind = ModelKind.VIM_T,
                fileName = "demo_vim_ti.tflite",
                assetPath = "models/vim_ti_demo.tflite",
            ),
        )
    }
}
