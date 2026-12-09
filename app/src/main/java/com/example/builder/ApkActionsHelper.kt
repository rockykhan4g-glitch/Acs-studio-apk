package com.example.builder

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

sealed class InstallOutcome {
    data object LaunchedInstaller : InstallOutcome()
    data object NeedsUnknownSourcesPermission : InstallOutcome()
    data class Error(val message: String) : InstallOutcome()
}

class ApkActionsHelper(private val context: Context) {

    fun installApk(apkPath: String): InstallOutcome {
        val file = File(apkPath)
        if (!file.exists()) {
            return InstallOutcome.Error("APK file not found at $apkPath")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            return InstallOutcome.NeedsUnknownSourcesPermission
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            InstallOutcome.LaunchedInstaller
        }.getOrElse {
            InstallOutcome.Error(it.message ?: "Unable to launch package installer")
        }
    }

    fun openInstallUnknownAppsSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun shareApk(apkPath: String): Result<Unit> = runCatching {
        val file = File(apkPath)
        require(file.exists()) { "APK file no longer exists" }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share ${file.name}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    /**
     * Scoped-storage compliant save to public Downloads using MediaStore.Downloads (API 29+)
     * with zero broad storage permissions required.
     */
    suspend fun saveApkToDownloads(apkPath: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(apkPath)
            require(file.exists()) { "APK file missing" }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ACS_APKs")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("MediaStore could not create Downloads entry")
                resolver.openOutputStream(uri)?.use { output ->
                    FileInputStream(file).use { input -> input.copyTo(output) }
                } ?: error("Failed to open Downloads output stream")

                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Downloads/ACS_APKs/${file.name}"
            } else {
                // On API 24-28, caller can also use CreateDocument SAF picker if needed; copy to app external files dir
                val outDir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                    "ACS_APKs"
                ).apply { mkdirs() }
                val dest = File(outDir, file.name)
                file.copyTo(dest, overwrite = true)
                dest.absolutePath
            }
        }
    }
}
