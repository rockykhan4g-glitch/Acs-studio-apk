package com.example.zip

import android.content.Context
import android.net.Uri
import com.example.data.repository.ProjectWorkspaceRepository
import com.example.model.DetectedProjectType
import com.example.model.ZipInspectionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ZipHandler(
    private val context: Context,
    private val workspaceRepository: ProjectWorkspaceRepository
) {

    suspend fun extractZipFromUri(
        uri: Uri,
        desiredProjectName: String? = null
    ): Result<ZipInspectionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val rawName = desiredProjectName?.takeIf { it.isNotBlank() }
                ?: workspaceRepository.resolveDisplayName(uri)?.substringBeforeLast('.')
                ?: "ZipProject_${System.currentTimeMillis()}"
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Unable to open selected ZIP archive")
            input.use { stream ->
                extractStreamToWorkspace(stream, rawName)
            }
        }
    }

    suspend fun extractZipFile(
        zipFile: File,
        desiredProjectName: String
    ): Result<ZipInspectionResult> = withContext(Dispatchers.IO) {
        runCatching {
            FileInputStream(zipFile).use { stream ->
                extractStreamToWorkspace(stream, desiredProjectName)
            }
        }
    }

    private suspend fun extractStreamToWorkspace(
        inputStream: InputStream,
        rawName: String
    ): ZipInspectionResult {
        val safeName = rawName.trim()
            .replace(Regex("[^a-zA-Z0-9_\\- ]"), "")
            .ifEmpty { "ImportedProject" }

        var targetDir = File(workspaceRepository.projectsRoot, safeName)
        var suffix = 2
        while (targetDir.exists()) {
            targetDir = File(workspaceRepository.projectsRoot, "${safeName}_$suffix")
            suffix++
        }
        val stagingDir = File(context.cacheDir, "zip_stage_${System.currentTimeMillis()}").apply { mkdirs() }

        return try {
            val buffer = ByteArray(16 * 1024)
            ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
                val stagingCanonical = stagingDir.canonicalPath + File.separator
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    val outFile = File(stagingDir, entry.name)
                    val outCanonical = outFile.canonicalPath
                    // Zip-Slip protection
                    if (!outCanonical.startsWith(stagingCanonical) && outCanonical != stagingDir.canonicalPath) {
                        throw SecurityException("Blocked unsafe ZIP entry path: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            var read = zis.read(buffer)
                            while (read != -1) {
                                fos.write(buffer, 0, read)
                                read = zis.read(buffer)
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            // If ZIP contains a single top-level directory (like GitHub repo-main/), unwrap it cleanly
            val topEntries = stagingDir.listFiles()?.filter { it.name != "__MACOSX" } ?: emptyList()
            val contentRoot = if (topEntries.size == 1 && topEntries.first().isDirectory) {
                topEntries.first()
            } else {
                stagingDir
            }

            targetDir.mkdirs()
            contentRoot.copyRecursively(targetDir, overwrite = true)

            val inspected = workspaceRepository.inspectProjectDirectory(targetDir)
            workspaceRepository.saveProjectMetadata(
                projectDir = targetDir,
                packageName = inspected.packageName,
                versionName = inspected.versionName,
                versionCode = inspected.versionCode,
                templateId = "zip_import"
            )

            val files = targetDir.walkTopDown().filter { it.isFile && !it.name.startsWith(".acs_") }.toList()
            val entryFile = detectEntryFile(files, targetDir, inspected.projectType)
            val totalSize = files.sumOf { it.length() }

            ZipInspectionResult(
                extractedPath = targetDir.absolutePath,
                projectName = targetDir.name,
                detectedType = inspected.projectType,
                entryFile = entryFile,
                packageName = inspected.packageName,
                fileCount = files.size,
                totalSizeBytes = totalSize,
                previewFiles = files.take(15).map { it.relativeTo(targetDir).path }
            )
        } finally {
            stagingDir.deleteRecursively()
        }
    }

    private fun detectEntryFile(
        files: List<File>,
        root: File,
        type: DetectedProjectType
    ): String? {
        val preferred = when (type) {
            DetectedProjectType.WEB -> files.firstOrNull { it.name.equals("index.html", ignoreCase = true) }
                ?: files.firstOrNull { it.extension.equals("html", ignoreCase = true) }
            DetectedProjectType.GRADLE_ANDROID -> files.firstOrNull { it.name == "build.gradle.kts" || it.name == "build.gradle" }
                ?: files.firstOrNull { it.name == "AndroidManifest.xml" }
            DetectedProjectType.NODE_JS -> files.firstOrNull { it.name == "package.json" }
            DetectedProjectType.JAVA_KOTLIN -> files.firstOrNull { it.name.startsWith("MainActivity") }
                ?: files.firstOrNull { it.extension == "kt" || it.extension == "java" }
            DetectedProjectType.UNKNOWN -> files.firstOrNull()
        }
        return preferred?.relativeTo(root)?.path
    }

    suspend fun zipDirectory(sourceDir: File, outputZip: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            outputZip.parentFile?.mkdirs()
            val buffer = ByteArray(16 * 1024)
            ZipOutputStream(FileOutputStream(outputZip)).use { zos ->
                sourceDir.walkTopDown().filter { it.isFile && !it.name.startsWith(".acs_") }.forEach { file ->
                    val relPath = file.relativeTo(sourceDir).path.replace(File.separatorChar, '/')
                    zos.putNextEntry(ZipEntry(relPath))
                    FileInputStream(file).use { fis ->
                        var read = fis.read(buffer)
                        while (read != -1) {
                            zos.write(buffer, 0, read)
                            read = fis.read(buffer)
                        }
                    }
                    zos.closeEntry()
                }
            }
            outputZip
        }
    }
}
