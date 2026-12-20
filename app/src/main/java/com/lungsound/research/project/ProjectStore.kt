package com.lungsound.research.project

import android.content.Context
import com.lungsound.research.audio.WavDecoder
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class ProjectManifest(
    val name: String,
    val createdAtEpochMs: Long,
    val modelName: String? = null,
)

@Serializable
data class StoredSegmentRecord(
    val index: Int,
    val startSeconds: Int,
    val labelName: String,
    val confidence: Float,
    val probabilities: List<Float>,
    val backend: String,
    val inferenceLatencyMs: Double,
    val modelName: String,
)

@Serializable
data class ProjectAnalysis(
    val records: List<StoredSegmentRecord> = emptyList(),
)

data class ProjectInfo(
    val name: String,
    val path: String,
    val createdAtEpochMs: Long,
    val hasRecording: Boolean,
    val recordCount: Int,
)

class ProjectStore(private val context: Context) {
    private val root: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "projects")
    private val prefs = context.getSharedPreferences("lung_projects", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    init {
        root.mkdirs()
    }

    fun rootPath(): String = root.absolutePath

    fun list(): List<ProjectInfo> {
        if (!root.isDirectory) return emptyList()
        return root.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.mapNotNull { dir -> readInfo(dir) }
            ?.sortedByDescending { it.createdAtEpochMs }
            .orEmpty()
    }

    fun selectedName(): String? {
        val saved = prefs.getString("selected", null) ?: return null
        return saved.takeIf { File(root, it).isDirectory }
    }

    fun select(name: String?) {
        if (name == null) {
            prefs.edit().remove("selected").apply()
        } else {
            prefs.edit().putString("selected", name).apply()
        }
    }

    fun create(name: String): ProjectInfo {
        val safe = sanitize(name)
        require(safe.isNotBlank()) { "Project name cannot be empty" }
        val dir = File(root, safe)
        require(!dir.exists()) { "Project already exists" }
        dir.mkdirs()
        val manifest = ProjectManifest(safe, System.currentTimeMillis())
        writeManifest(dir, manifest)
        writeAnalysis(dir, ProjectAnalysis())
        return ProjectInfo(
            name = safe,
            path = dir.absolutePath,
            createdAtEpochMs = manifest.createdAtEpochMs,
            hasRecording = false,
            recordCount = 0,
        )
    }

    fun delete(name: String) {
        val dir = File(root, sanitize(name))
        if (!dir.exists()) return
        require(dir.canonicalPath.startsWith(root.canonicalPath)) { "Invalid project path" }
        if (!dir.deleteRecursively()) error("Could not delete project")
        if (prefs.getString("selected", null) == sanitize(name)) prefs.edit().remove("selected").apply()
    }

    fun rename(name: String, newName: String): ProjectInfo {
        val oldDir = projectDir(name)
        require(oldDir.isDirectory) { "Project not found" }
        val safe = sanitize(newName)
        if (safe == oldDir.name) {
            return readInfo(oldDir) ?: error("Could not read project")
        }
        val newDir = File(root, safe)
        require(!newDir.exists()) { "Project already exists" }
        if (!oldDir.renameTo(newDir)) error("Could not rename project")
        val manifest = readManifest(newDir) ?: ProjectManifest(safe, newDir.lastModified())
        writeManifest(newDir, manifest.copy(name = safe))
        if (prefs.getString("selected", null) == oldDir.name) {
            prefs.edit().putString("selected", safe).apply()
        }
        return readInfo(newDir) ?: error("Could not read project")
    }

    fun uniqueProjectName(base: String): String {
        val safe = sanitize(base)
        if (!File(root, safe).exists()) return safe
        var index = 2
        while (true) {
            val suffix = " ($index)"
            val candidate = safe.take((80 - suffix.length).coerceAtLeast(1)) + suffix
            if (!File(root, candidate).exists()) return candidate
            index++
        }
    }

    /**
     * Imports the supported files of an already validated project directory.
     * Extra files from an archive are intentionally ignored.
     */
    fun importProjectDirectory(sourceDir: File, requestedName: String?): ProjectInfo {
        require(sourceDir.isDirectory) { "Project source is missing" }
        val manifest = readManifest(sourceDir)
        val base = requestedName?.takeIf { it.isNotBlank() }
            ?: manifest?.name?.takeIf { it.isNotBlank() }
            ?: sourceDir.name
        val safe = uniqueProjectName(base)
        val target = File(root, safe)
        target.mkdirs()
        try {
            File(sourceDir, "recording.wav").takeIf { it.isFile }?.copyTo(
                File(target, "recording.wav"),
                overwrite = false,
            )
            File(sourceDir, "analysis.json").takeIf { it.isFile }?.copyTo(
                File(target, "analysis.json"),
                overwrite = false,
            )
            if (!File(target, "analysis.json").isFile) {
                writeAnalysis(target, ProjectAnalysis())
            }
            writeManifest(
                target,
                ProjectManifest(
                    name = safe,
                    createdAtEpochMs = manifest?.createdAtEpochMs ?: System.currentTimeMillis(),
                    modelName = manifest?.modelName,
                ),
            )
        } catch (t: Throwable) {
            target.deleteRecursively()
            throw t
        }
        return readInfo(target) ?: error("Could not import project")
    }

    fun readManifest(dir: File): ProjectManifest? {
        val manifestFile = File(dir, "project.json")
        if (!manifestFile.isFile) return null
        return runCatching {
            json.decodeFromString(ProjectManifest.serializer(), manifestFile.readText())
        }.getOrNull()
    }

    fun projectDir(name: String): File = File(root, sanitize(name))

    fun recordingFile(name: String): File = File(projectDir(name), "recording.wav")

    fun saveRecording(name: String, samples: FloatArray) {
        val dir = projectDir(name)
        if (!dir.isDirectory) error("Project does not exist")
        WavWriter.writePcm16(File(dir, "recording.wav"), samples)
    }

    fun loadRecording(name: String): FloatArray {
        val file = recordingFile(name)
        if (!file.isFile) error("No recording in project")
        val decoded = WavDecoder.decodeFile(file, file.name)
        require(decoded.sampleRate == 8_000) { "Unsupported recording sample rate" }
        return decoded.samples
    }

    fun loadAnalysis(name: String): List<StoredSegmentRecord> {
        val file = File(projectDir(name), "analysis.json")
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(ProjectAnalysis.serializer(), file.readText()).records
        }.getOrDefault(emptyList())
    }

    fun appendRecord(name: String, record: StoredSegmentRecord) {
        val dir = projectDir(name)
        if (!dir.isDirectory) return
        val current = loadAnalysis(name).filterNot { it.index == record.index } + record
        json.encodeToString(
            ProjectAnalysis.serializer(),
            ProjectAnalysis(current.sortedBy { it.index }),
        ).let { File(dir, "analysis.json").writeText(it) }
    }

    fun saveAnalysis(name: String, records: List<StoredSegmentRecord>) {
        val dir = projectDir(name)
        if (!dir.isDirectory) return
        writeAnalysis(dir, ProjectAnalysis(records.sortedBy { it.index }))
    }

    fun clearAnalysis(name: String) {
        val dir = projectDir(name)
        if (dir.isDirectory) writeAnalysis(dir, ProjectAnalysis())
    }

    fun clearRecording(name: String) {
        val file = recordingFile(name)
        if (file.isFile) file.delete()
    }

    private fun readInfo(dir: File): ProjectInfo? {
        val manifest = readManifest(dir) ?: ProjectManifest(dir.name, dir.lastModified())
        val recording = File(dir, "recording.wav")
        return ProjectInfo(
            name = dir.name,
            path = dir.absolutePath,
            createdAtEpochMs = manifest.createdAtEpochMs,
            hasRecording = recording.isFile && recording.length() > 44,
            recordCount = loadAnalysis(dir.name).size,
        )
    }

    private fun writeManifest(dir: File, manifest: ProjectManifest) {
        File(dir, "project.json").writeText(
            json.encodeToString(ProjectManifest.serializer(), manifest),
        )
    }

    private fun writeAnalysis(dir: File, analysis: ProjectAnalysis) {
        File(dir, "analysis.json").writeText(
            json.encodeToString(ProjectAnalysis.serializer(), analysis),
        )
    }

    private fun sanitize(name: String): String {
        val safe = name.trim().replace(Regex("""[\\/:*?"<>|]"""), "_").trim('.', ' ').take(80)
        require(safe.isNotBlank()) { "Project name cannot be empty" }
        return safe
    }
}
