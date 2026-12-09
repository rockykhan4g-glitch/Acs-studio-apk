package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.DetectedProjectType
import com.example.model.IdeProject
import com.example.model.ProjectFileNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

class ProjectWorkspaceRepository(private val context: Context) {

    val projectsRoot: File
        get() = File(context.filesDir, "projects").apply { mkdirs() }

    val buildsRoot: File
        get() = File(context.filesDir, "builds").apply { mkdirs() }

    suspend fun listProjects(): List<IdeProject> = withContext(Dispatchers.IO) {
        val dirs = projectsRoot.listFiles()?.filter { it.isDirectory } ?: emptyList()
        dirs.map { dir -> inspectProjectDirectory(dir) }
            .sortedByDescending { it.lastModifiedMillis }
    }

    fun inspectProjectDirectory(dir: File): IdeProject {
        val metaFile = File(dir, ".acs_project.json")
        var pkg = "com.acs.${sanitizePackageSegment(dir.name)}"
        var versionName = "1.0"
        var versionCode = 1
        var templateId = "custom"
        if (metaFile.exists()) {
            runCatching {
                val json = JSONObject(metaFile.readText())
                pkg = json.optString("packageName", pkg)
                versionName = json.optString("versionName", versionName)
                versionCode = json.optInt("versionCode", versionCode)
                templateId = json.optString("templateId", templateId)
            }
        } else {
            // Try detecting from AndroidManifest.xml or build.gradle
            val manifest = dir.walkTopDown().firstOrNull { it.name == "AndroidManifest.xml" }
            if (manifest != null) {
                val text = runCatching { manifest.readText() }.getOrDefault("")
                Regex("""package="([^"]+)"""").find(text)?.groupValues?.getOrNull(1)?.let {
                    pkg = it
                }
            }
            val gradle = dir.walkTopDown().firstOrNull {
                it.name == "build.gradle.kts" || it.name == "build.gradle"
            }
            if (gradle != null) {
                val text = runCatching { gradle.readText() }.getOrDefault("")
                Regex("""applicationId\s*=?\s*["']([^"']+)["']""").find(text)?.groupValues?.getOrNull(1)?.let {
                    pkg = it
                }
            }
        }

        val allFiles = dir.walkTopDown().filter { it.isFile && !it.name.startsWith(".acs_") }.toList()
        val detectedType = detectProjectType(dir)
        return IdeProject(
            name = dir.name,
            folderPath = dir.absolutePath,
            packageName = pkg,
            versionName = versionName,
            versionCode = versionCode,
            projectType = detectedType,
            templateId = templateId,
            lastModifiedMillis = dir.lastModified(),
            fileCount = allFiles.size
        )
    }

    fun detectProjectType(dir: File): DetectedProjectType {
        val files = dir.walkTopDown().filter { it.isFile }.toList()
        val names = files.map { it.name.lowercase() }.toSet()
        val hasGradle = names.contains("build.gradle.kts") || names.contains("build.gradle") || names.contains("settings.gradle.kts")
        val hasManifest = names.contains("androidmanifest.xml")
        val hasPackageJson = names.contains("package.json")
        val hasHtml = files.any { it.extension.equals("html", ignoreCase = true) || it.extension.equals("htm", ignoreCase = true) }
        val hasJavaOrKotlin = files.any {
            it.extension.equals("java", ignoreCase = true) || it.extension.equals("kt", ignoreCase = true)
        }

        return when {
            hasGradle || (hasManifest && hasJavaOrKotlin) -> DetectedProjectType.GRADLE_ANDROID
            hasPackageJson -> DetectedProjectType.NODE_JS
            hasHtml -> DetectedProjectType.WEB
            hasJavaOrKotlin -> DetectedProjectType.JAVA_KOTLIN
            else -> DetectedProjectType.UNKNOWN
        }
    }

    suspend fun saveProjectMetadata(
        projectDir: File,
        packageName: String,
        versionName: String = "1.0",
        versionCode: Int = 1,
        templateId: String = "custom"
    ) = withContext(Dispatchers.IO) {
        val json = JSONObject().apply {
            put("packageName", packageName)
            put("versionName", versionName)
            put("versionCode", versionCode)
            put("templateId", templateId)
        }
        File(projectDir, ".acs_project.json").writeText(json.toString(2))
    }

    suspend fun buildFileTree(projectDir: File): List<ProjectFileNode> = withContext(Dispatchers.IO) {
        if (!projectDir.exists()) return@withContext emptyList()
        val nodes = mutableListOf<ProjectFileNode>()
        fun traverse(current: File, depth: Int) {
            val children = current.listFiles()
                ?.filter { !it.name.startsWith(".acs_") && it.name != ".git" }
                ?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
                ?: emptyList()
            for (child in children) {
                val rel = child.relativeTo(projectDir).path
                nodes.add(
                    ProjectFileNode(
                        name = child.name,
                        relativePath = rel,
                        absolutePath = child.absolutePath,
                        isDirectory = child.isDirectory,
                        sizeBytes = if (child.isFile) child.length() else 0L,
                        depth = depth
                    )
                )
                if (child.isDirectory) {
                    traverse(child, depth + 1)
                }
            }
        }
        traverse(projectDir, 0)
        nodes
    }

    suspend fun readFileText(filePath: String): String = withContext(Dispatchers.IO) {
        File(filePath).readText()
    }

    suspend fun writeFileText(filePath: String, content: String) = withContext(Dispatchers.IO) {
        val file = File(filePath)
        file.parentFile?.mkdirs()
        file.writeText(content)
    }

    suspend fun createFileOrFolder(
        parentDir: File,
        name: String,
        isDirectory: Boolean
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = name.trim().replace("..", "")
            require(cleanName.isNotEmpty()) { "Name cannot be empty" }
            val target = File(parentDir, cleanName)
            if (target.exists()) error("Already exists: $cleanName")
            if (isDirectory) {
                target.mkdirs()
            } else {
                target.parentFile?.mkdirs()
                target.createNewFile()
            }
            target
        }
    }

    suspend fun renameFileOrProject(file: File, newName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = newName.trim().replace("/", "").replace("..", "")
            require(clean.isNotEmpty()) { "Invalid name" }
            val target = File(file.parentFile, clean)
            if (target.exists()) error("Target already exists")
            if (!file.renameTo(target)) error("Failed to rename ${file.name}")
            target
        }
    }

    suspend fun deleteRecursively(target: File): Boolean = withContext(Dispatchers.IO) {
        target.deleteRecursively()
    }

    suspend fun importDocumentIntoDir(uri: Uri, targetDir: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = resolveDisplayName(uri) ?: "imported_${System.currentTimeMillis()}.txt"
            val dest = File(targetDir, fileName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Unable to open selected file stream")
            dest
        }
    }

    suspend fun exportFileToUri(sourceFile: File, destUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(destUri)?.use { output ->
                sourceFile.inputStream().use { input -> input.copyTo(output) }
            } ?: error("Unable to open destination file stream")
            Unit
        }
    }

    suspend fun readUriText(uri: Uri): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val name = resolveDisplayName(uri) ?: "index.html"
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Cannot read selected file")
            name to text
        }
    }

    fun resolveDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    companion object {
        fun sanitizePackageSegment(name: String): String {
            val cleaned = name.lowercase().replace(Regex("[^a-z0-9]"), "")
            return if (cleaned.isEmpty() || cleaned.first().isDigit()) "app$cleaned" else cleaned
        }
    }
}
