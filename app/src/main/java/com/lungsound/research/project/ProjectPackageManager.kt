package com.lungsound.research.project

import android.content.Context
import android.net.Uri
import com.lungsound.research.audio.WavDecoder
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * There are two archive layouts:
 *  - single project: project.json / recording.wav / analysis.json at the archive root
 *  - batch: projects/<name>/... for every project
 *
 * Only those three files are exported, so gammatone bitmaps are never shared.
 */
class ProjectPackageManager(
    private val context: Context,
    private val store: ProjectStore,
) {
    private val shareDir: File = File(context.cacheDir, "project_share")
    private val importRoot: File = File(context.cacheDir, "project_import")

    fun exportProjects(names: List<String>): File {
        require(names.isNotEmpty()) { "No project selected" }
        shareDir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val single = names.size == 1
        val base = if (single) safeFileStem(names[0]) else "LungProjects_$stamp"
        var file = File(shareDir, "$base.zip")
        var index = 2
        while (file.exists()) {
            file = File(shareDir, "${base}_$index.zip")
            index++
        }
        val projects = names.map { name ->
            val dir = store.projectDir(name)
            require(dir.isDirectory) { "Project not found: $name" }
            name to dir
        }
        ZipOutputStream(BufferedOutputStream(FileOutputStream(file))).use { zip ->
            projects.forEach { (name, dir) ->
                val prefix = if (single) "" else "projects/$name/"
                listOf("project.json", "recording.wav", "analysis.json").forEach { fileName ->
                    val source = File(dir, fileName)
                    if (source.isFile) {
                        zip.putNextEntry(ZipEntry(prefix + fileName))
                        source.inputStream().use { input -> input.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
        }
        cleanupOldExports()
        return file
    }

    fun importArchive(uri: Uri, sourceName: String): List<String> {
        importRoot.mkdirs()
        val temp = File(importRoot, "import_${UUID.randomUUID()}")
        temp.mkdirs()
        try {
            extractZip(uri, temp)
            val candidates = findProjectDirs(temp)
            require(candidates.isNotEmpty()) { "压缩包内没有可载入的项目" }
            val single = candidates.size == 1 && candidates.first() == temp
            data class Pending(val dir: File, val requestedName: String)
            val pending = candidates.map { dir ->
                val manifest = store.readManifest(dir)
                val requested = manifest?.name?.takeIf { it.isNotBlank() }
                    ?: if (single) sourceName else dir.name
                val recording = File(dir, "recording.wav")
                if (recording.isFile) {
                    val info = WavDecoder.readFileInfo(recording)
                    require(
                        info.sampleRate == 8_000 &&
                            info.channels == 1 &&
                            info.bitsPerSample == 16,
                    ) { "项目录音必须是 8 kHz / 单声道 / 16-bit WAV：$requested" }
                }
                Pending(dir, requested)
            }
            return pending.map { item ->
                store.importProjectDirectory(item.dir, item.requestedName).name
            }
        } finally {
            temp.deleteRecursively()
        }
    }

    private fun findProjectDirs(extracted: File): List<File> {
        fun looksLikeProject(dir: File): Boolean =
            File(dir, "project.json").isFile ||
                File(dir, "recording.wav").isFile ||
                File(dir, "analysis.json").isFile

        if (looksLikeProject(extracted)) return listOf(extracted)
        val projectsDir = File(extracted, "projects")
        val nested = projectsDir.takeIf { it.isDirectory }
            ?.listFiles()
            ?.filter { it.isDirectory && looksLikeProject(it) }
            .orEmpty()
        if (nested.isNotEmpty()) return nested
        return extracted.listFiles()
            ?.filter { it.isDirectory && looksLikeProject(it) }
            .orEmpty()
    }

    private fun extractZip(uri: Uri, destination: File) {
        val input = context.contentResolver.openInputStream(uri)
            ?: error("无法打开压缩包")
        val rootPath = destination.canonicalPath + File.separator
        var totalBytes = 0L
        var entries = 0
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entries > MAX_ENTRIES) error("压缩包内文件过多")
                val entryName = entry.name.replace('\\', '/')
                require(
                    entryName.isNotBlank() &&
                        !entryName.startsWith("/") &&
                        !entryName.split('/').any { it == ".." },
                ) { "压缩包包含非法路径" }
                val target = File(destination, entryName)
                require(target.canonicalPath.startsWith(rootPath)) { "压缩包包含非法路径" }
                if (entry.isDirectory) {
                    target.mkdirs()
                    zip.closeEntry()
                    continue
                }
                target.parentFile?.mkdirs()
                FileOutputStream(target).use { output ->
                    totalBytes += copyCapped(zip, output, MAX_TOTAL_BYTES - totalBytes)
                }
                zip.closeEntry()
            }
        }
    }

    private fun copyCapped(input: InputStream, output: java.io.OutputStream, remaining: Long): Long {
        require(remaining > 0) { "压缩包解压后过大" }
        var copied = 0L
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            copied += read
            require(copied <= remaining) { "压缩包解压后过大" }
            output.write(buffer, 0, read)
        }
        return copied
    }

    private fun safeFileStem(value: String): String =
        value.trim()
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .trim('.', ' ')
            .take(60)
            .ifBlank { "project" }

    private fun cleanupOldExports() {
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        shareDir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) file.delete()
        }
    }

    private companion object {
        const val MAX_ENTRIES = 10_000
        const val MAX_TOTAL_BYTES = 2L * 1024 * 1024 * 1024
    }
}
