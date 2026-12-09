package com.example.zip

import android.content.Context
import com.example.model.ZipInspectionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class GitArchiveCloner(
    private val context: Context,
    private val zipHandler: ZipHandler
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun cloneRepository(
        rawUrl: String,
        branch: String?,
        projectsRoot: File
    ): Result<ZipInspectionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = rawUrl.trim().removeSuffix("/").removeSuffix(".git")
            require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
                "Enter a valid HTTPS repository URL (e.g. https://github.com/user/repo)"
            }

            val repoName = cleanUrl.substringAfterLast('/').ifEmpty { "ClonedRepo" }
            val candidates = buildCandidateZipUrls(cleanUrl, branch?.trim()?.takeIf { it.isNotEmpty() })

            val tempZip = File(context.cacheDir, "clone_${System.currentTimeMillis()}.zip")
            var downloaded = false
            var lastError: String? = null

            try {
                for (zipUrl in candidates) {
                    val request = Request.Builder()
                        .url(zipUrl)
                        .header("User-Agent", "ACS-AndroidCodeStudio/1.0")
                        .build()
                    client.newCall(request).execute().use { response ->
                        if (response.isSuccessful && response.body != null) {
                            FileOutputStream(tempZip).use { fos ->
                                response.body!!.byteStream().copyTo(fos)
                            }
                            downloaded = true
                        } else {
                            lastError = "HTTP ${response.code} for $zipUrl"
                        }
                    }
                    if (downloaded) break
                }

                if (!downloaded) {
                    error(lastError ?: "Repository archive could not be downloaded. Check URL and branch.")
                }

                zipHandler.extractZipFile(tempZip, repoName).getOrThrow()
            } finally {
                tempZip.delete()
            }
        }
    }

    private fun buildCandidateZipUrls(cleanUrl: String, branch: String?): List<String> {
        if (cleanUrl.endsWith(".zip", ignoreCase = true)) {
            return listOf(cleanUrl)
        }
        val branches = if (branch != null) listOf(branch) else listOf("main", "master")
        return when {
            cleanUrl.contains("github.com") -> branches.map { b -> "$cleanUrl/archive/refs/heads/$b.zip" }
            cleanUrl.contains("gitlab.com") -> {
                val repo = cleanUrl.substringAfterLast('/')
                branches.map { b -> "$cleanUrl/-/archive/$b/$repo-$b.zip" }
            }
            else -> branches.map { b -> "$cleanUrl/archive/$b.zip" }
        }
    }
}
