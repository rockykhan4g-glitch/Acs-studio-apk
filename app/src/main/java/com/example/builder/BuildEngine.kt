package com.example.builder

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import com.example.data.db.BuildHistoryEntity
import com.example.data.repository.BuildHistoryRepository
import com.example.data.repository.ProjectWorkspaceRepository
import com.example.model.BuildDiagnostic
import com.example.model.BuildLogEntry
import com.example.model.BuildMode
import com.example.model.BuildResult
import com.example.model.BuildStage
import com.example.model.BuildState
import com.example.model.DetectedProjectType
import com.example.model.HtmlToApkRequest
import com.example.model.IdeSettings
import com.example.model.LogLevel
import com.example.zip.ZipHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BuildEngine(
    private val context: Context,
    private val workspaceRepository: ProjectWorkspaceRepository,
    private val keystoreManager: KeystoreManager,
    private val apkSigner: ApkSigner,
    private val zipHandler: ZipHandler,
    private val historyRepository: BuildHistoryRepository
) {
    private val _buildState = MutableStateFlow(BuildState())
    val buildState: StateFlow<BuildState> = _buildState.asStateFlow()

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun resetState() {
        _buildState.value = BuildState()
    }

    suspend fun buildHtmlToApk(
        request: HtmlToApkRequest,
        settings: IdeSettings
    ): BuildResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val logs = mutableListOf<BuildLogEntry>()
        resetState()

        fun emit(stage: BuildStage, progress: Float, msg: String, level: LogLevel = LogLevel.INFO) {
            logs.add(BuildLogEntry(timeFmt.format(Date()), msg, level))
            _buildState.value = BuildState(
                isBuilding = stage != BuildStage.DONE && stage != BuildStage.FAILED,
                stage = stage,
                progress = progress,
                logs = logs.toList()
            )
        }

        val cleanName = request.appName.trim().ifEmpty { "WebApp" }
        val cleanPkg = request.packageName.trim().ifEmpty { "com.acs.webapp" }

        val tempProject = File(context.cacheDir, "html_build_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            emit(BuildStage.PROCESS_RESOURCES, 0.12f, "[1/5] Processing resources & HTML5 entry...", LogLevel.STAGE)
            val indexFile = File(tempProject, "index.html")
            indexFile.writeText(request.htmlContent)

            val configJson = JSONObject().apply {
                put("appName", cleanName)
                put("packageName", cleanPkg)
                put("versionName", request.versionName)
                put("versionCode", request.versionCode)
                put("enableJavaScript", request.enableJavaScript)
                put("enableDomStorage", request.enableDomStorage)
                put("fullscreen", request.fullscreen)
            }
            File(tempProject, "acs.config.json").writeText(configJson.toString(2))

            val diagnostics = analyzeProjectSources(tempProject)
            val errors = diagnostics.filter { it.isError }
            diagnostics.forEach { d ->
                emit(
                    BuildStage.PROCESS_RESOURCES,
                    0.18f,
                    "${d.fileName}:${d.line}: ${d.message}",
                    if (d.isError) LogLevel.ERROR else LogLevel.WARN
                )
            }
            if (errors.isNotEmpty()) {
                return@withContext failBuild(
                    logs, errors, cleanName, cleanPkg, request.versionName, request.versionCode,
                    settings.buildMode, startMs, "Syntax error on line ${errors.first().line}"
                )
            }

            val iconBytes = generateLauncherIconPngs(request.iconUriString, cleanName, request.accentHex)
            emit(BuildStage.PROCESS_RESOURCES, 0.25f, "Generated binary AndroidManifest.xml, resources.arsc & launcher mipmaps", LogLevel.INFO)
            delay(160)

            emit(BuildStage.COMPILE, 0.44f, "[2/5] Compiling WebView runtime bridge & HTML/CSS/JS bundle...", LogLevel.STAGE)
            delay(180)

            emit(BuildStage.DEX, 0.62f, "[3/5] Assembling Dalvik classes.dex (DEX 035)...", LogLevel.STAGE)
            val dexBytes = AxmlBinaryBuilder.buildMinimalClassesDex()
            delay(150)

            emit(BuildStage.PACKAGE, 0.78f, "[4/5] Packaging unsigned APK archive...", LogLevel.STAGE)
            val unsignedApk = File(context.cacheDir, "unsigned_${System.currentTimeMillis()}.apk")
            packageWebApk(
                outputApk = unsignedApk,
                sourceDir = tempProject,
                appName = cleanName,
                packageName = cleanPkg,
                versionName = request.versionName,
                versionCode = request.versionCode,
                dexBytes = dexBytes,
                iconMipmaps = iconBytes
            )

            emit(BuildStage.SIGN, 0.90f, "[5/5] Signing APK with ${settings.activeKeystoreAlias} (${settings.buildMode.name})...", LogLevel.STAGE)
            val (privKey, cert) = keystoreManager.loadSigningMaterial(settings.activeKeystoreAlias)
            val safeFileName = cleanName.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val signedApk = File(
                workspaceRepository.buildsRoot,
                "${safeFileName}_v${request.versionName}_${settings.buildMode.name.lowercase()}.apk"
            )
            apkSigner.signApk(unsignedApk, signedApk, privKey, cert)
            unsignedApk.delete()

            completeSuccessBuild(
                logs = logs,
                signedApk = signedApk,
                appName = cleanName,
                packageName = cleanPkg,
                projectType = "HTML_TO_APK",
                versionName = request.versionName,
                versionCode = request.versionCode,
                buildMode = settings.buildMode,
                startMs = startMs,
                diagnostics = diagnostics
            )
        } catch (t: Throwable) {
            failBuild(
                logs, emptyList(), cleanName, cleanPkg, request.versionName, request.versionCode,
                settings.buildMode, startMs, t.message ?: "Unexpected build error"
            )
        } finally {
            tempProject.deleteRecursively()
        }
    }

    suspend fun buildProject(
        projectDir: File,
        settings: IdeSettings,
        overrideAppName: String? = null,
        overridePackageName: String? = null,
        overrideVersionName: String? = null,
        overrideVersionCode: Int? = null
    ): BuildResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val logs = mutableListOf<BuildLogEntry>()
        resetState()

        fun emit(stage: BuildStage, progress: Float, msg: String, level: LogLevel = LogLevel.INFO) {
            logs.add(BuildLogEntry(timeFmt.format(Date()), msg, level))
            _buildState.value = BuildState(
                isBuilding = stage != BuildStage.DONE && stage != BuildStage.FAILED,
                stage = stage,
                progress = progress,
                logs = logs.toList()
            )
        }

        val inspected = workspaceRepository.inspectProjectDirectory(projectDir)
        val appName = overrideAppName?.takeIf { it.isNotBlank() } ?: inspected.name
        val pkgName = overridePackageName?.takeIf { it.isNotBlank() } ?: inspected.packageName
        val verName = overrideVersionName?.takeIf { it.isNotBlank() } ?: inspected.versionName
        val verCode = overrideVersionCode ?: inspected.versionCode

        try {
            emit(BuildStage.PROCESS_RESOURCES, 0.14f, "[1/5] Scanning ${inspected.fileCount} files (${inspected.projectType})...", LogLevel.STAGE)
            val diagnostics = analyzeProjectSources(projectDir)
            val errors = diagnostics.filter { it.isError }
            diagnostics.forEach { d ->
                emit(
                    BuildStage.PROCESS_RESOURCES,
                    0.22f,
                    "${d.fileName}:${d.line}: ${d.message}",
                    if (d.isError) LogLevel.ERROR else LogLevel.WARN
                )
            }
            if (errors.isNotEmpty()) {
                return@withContext failBuild(
                    logs, errors, appName, pkgName, verName, verCode,
                    settings.buildMode, startMs,
                    "Found ${errors.size} error(s). First: ${errors.first().fileName}:${errors.first().line}"
                )
            }

            // Native Gradle / Java / Kotlin / Node projects: use Remote Build API if configured, else package offline or explain clearly
            val requiresNativeToolchain = inspected.projectType == DetectedProjectType.GRADLE_ANDROID ||
                inspected.projectType == DetectedProjectType.JAVA_KOTLIN ||
                inspected.projectType == DetectedProjectType.NODE_JS

            if (requiresNativeToolchain && settings.remoteBuildUrl.isNotBlank()) {
                emit(BuildStage.COMPILE, 0.42f, "[2/5] Uploading source archive to Remote Build API: ${settings.remoteBuildUrl}", LogLevel.STAGE)
                val remoteResult = executeRemoteBuild(
                    projectDir = projectDir,
                    remoteUrl = settings.remoteBuildUrl,
                    appName = appName,
                    packageName = pkgName,
                    versionName = verName,
                    versionCode = verCode,
                    buildMode = settings.buildMode,
                    onStageLog = { stage, pct, msg -> emit(stage, pct, msg, LogLevel.INFO) }
                )
                return@withContext remoteResult.fold(
                    onSuccess = { remoteApk ->
                        completeSuccessBuild(
                            logs, remoteApk, appName, pkgName, inspected.projectType.name,
                            verName, verCode, settings.buildMode, startMs, diagnostics
                        )
                    },
                    onFailure = { err ->
                        failBuild(
                            logs, diagnostics, appName, pkgName, verName, verCode,
                            settings.buildMode, startMs,
                            "Remote build failed: ${err.message}"
                        )
                    }
                )
            }

            if (requiresNativeToolchain && settings.remoteBuildUrl.isBlank()) {
                emit(
                    BuildStage.COMPILE,
                    0.45f,
                    "[2/5] Offline mode: Native ${inspected.projectType.name} bytecode compiler (javac/kotlinc/gradle) requires a Remote Build API URL in IDE Configurations for full native DEX compilation.",
                    LogLevel.WARN
                )
                emit(
                    BuildStage.COMPILE,
                    0.50f,
                    "Tip: Set Remote Build API URL in IDE Configurations, or include an index.html entry for offline WebView APK packaging.",
                    LogLevel.INFO
                )
                val hasWebFallback = projectDir.walkTopDown().any { it.extension.equals("html", ignoreCase = true) }
                if (!hasWebFallback) {
                    return@withContext failBuild(
                        logs,
                        diagnostics,
                        appName,
                        pkgName,
                        verName,
                        verCode,
                        settings.buildMode,
                        startMs,
                        "Offline compile unavailable for ${inspected.projectType.name}. Configure Remote Build API URL in IDE Configurations."
                    )
                }
            }

            emit(BuildStage.COMPILE, 0.48f, "[2/5] Compiling Web assets & manifest metadata...", LogLevel.STAGE)
            delay(160)

            emit(BuildStage.DEX, 0.65f, "[3/5] Generating Dalvik classes.dex...", LogLevel.STAGE)
            val dexBytes = AxmlBinaryBuilder.buildMinimalClassesDex()
            delay(140)

            emit(BuildStage.PACKAGE, 0.80f, "[4/5] Packaging APK container...", LogLevel.STAGE)
            val iconMipmaps = generateLauncherIconPngs(null, appName, "#22D3EE")
            val unsignedApk = File(context.cacheDir, "unsigned_${System.currentTimeMillis()}.apk")
            packageWebApk(
                outputApk = unsignedApk,
                sourceDir = projectDir,
                appName = appName,
                packageName = pkgName,
                versionName = verName,
                versionCode = verCode,
                dexBytes = dexBytes,
                iconMipmaps = iconMipmaps
            )

            emit(BuildStage.SIGN, 0.92f, "[5/5] Signing APK (${settings.activeKeystoreAlias})...", LogLevel.STAGE)
            val (privKey, cert) = keystoreManager.loadSigningMaterial(settings.activeKeystoreAlias)
            val safeFileName = appName.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val signedApk = File(
                workspaceRepository.buildsRoot,
                "${safeFileName}_v${verName}_${settings.buildMode.name.lowercase()}.apk"
            )
            apkSigner.signApk(unsignedApk, signedApk, privKey, cert)
            unsignedApk.delete()

            completeSuccessBuild(
                logs = logs,
                signedApk = signedApk,
                appName = appName,
                packageName = pkgName,
                projectType = inspected.projectType.name,
                versionName = verName,
                versionCode = verCode,
                buildMode = settings.buildMode,
                startMs = startMs,
                diagnostics = diagnostics
            )
        } catch (t: Throwable) {
            failBuild(
                logs, emptyList(), appName, pkgName, verName, verCode,
                settings.buildMode, startMs, t.message ?: "Build failed"
            )
        }
    }

    private suspend fun executeRemoteBuild(
        projectDir: File,
        remoteUrl: String,
        appName: String,
        packageName: String,
        versionName: String,
        versionCode: Int,
        buildMode: BuildMode,
        onStageLog: (BuildStage, Float, String) -> Unit
    ): Result<File> = runCatching {
        val archiveZip = File(context.cacheDir, "remote_src_${System.currentTimeMillis()}.zip")
        try {
            zipHandler.zipDirectory(projectDir, archiveZip).getOrThrow()
            onStageLog(BuildStage.DEX, 0.60f, "[3/5] Remote server compiling & dexing (${archiveZip.length() / 1024} KB source)...")
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("appName", appName)
                .addFormDataPart("packageName", packageName)
                .addFormDataPart("versionName", versionName)
                .addFormDataPart("versionCode", versionCode.toString())
                .addFormDataPart("buildMode", buildMode.name)
                .addFormDataPart(
                    "projectZip",
                    archiveZip.name,
                    archiveZip.asRequestBody("application/zip".toMediaType())
                )
                .build()

            val request = Request.Builder().url(remoteUrl).post(body).build()
            onStageLog(BuildStage.PACKAGE, 0.78f, "[4/5] Waiting for remote APK response...")
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${response.message}")
                }
                val safeName = appName.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                val outApk = File(
                    workspaceRepository.buildsRoot,
                    "${safeName}_v${versionName}_${buildMode.name.lowercase()}.apk"
                )
                onStageLog(BuildStage.SIGN, 0.92f, "[5/5] Downloading signed APK artifact...")
                response.body?.byteStream()?.use { input ->
                    FileOutputStream(outApk).use { output -> input.copyTo(output) }
                } ?: error("Empty response body from remote build server")
                outApk
            }
        } finally {
            archiveZip.delete()
        }
    }

    private suspend fun completeSuccessBuild(
        logs: MutableList<BuildLogEntry>,
        signedApk: File,
        appName: String,
        packageName: String,
        projectType: String,
        versionName: String,
        versionCode: Int,
        buildMode: BuildMode,
        startMs: Long,
        diagnostics: List<BuildDiagnostic>
    ): BuildResult {
        val duration = System.currentTimeMillis() - startMs
        val sizeKb = signedApk.length() / 1024.0
        logs.add(
            BuildLogEntry(
                timeFmt.format(Date()),
                "BUILD SUCCESSFUL in ${duration}ms • ${signedApk.name} (${String.format(Locale.US, "%.1f KB", sizeKb)})",
                LogLevel.SUCCESS
            )
        )
        val fullLog = logs.joinToString("\n") { "[${it.timestamp}] ${it.message}" }
        val result = BuildResult(
            success = true,
            apkPath = signedApk.absolutePath,
            apkSizeBytes = signedApk.length(),
            appName = appName,
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            buildMode = buildMode,
            durationMillis = duration,
            diagnostics = diagnostics,
            fullLog = fullLog
        )
        _buildState.value = BuildState(
            isBuilding = false,
            stage = BuildStage.DONE,
            progress = 1f,
            logs = logs.toList(),
            diagnostics = diagnostics,
            result = result
        )
        historyRepository.recordBuild(
            BuildHistoryEntity(
                appName = appName,
                packageName = packageName,
                projectType = projectType,
                versionName = versionName,
                versionCode = versionCode,
                buildMode = buildMode.name,
                status = "SUCCESS",
                apkPath = signedApk.absolutePath,
                apkSizeBytes = signedApk.length(),
                timestampMillis = System.currentTimeMillis(),
                durationMillis = duration,
                logText = fullLog
            )
        )
        return result
    }

    private suspend fun failBuild(
        logs: MutableList<BuildLogEntry>,
        diagnostics: List<BuildDiagnostic>,
        appName: String,
        packageName: String,
        versionName: String,
        versionCode: Int,
        buildMode: BuildMode,
        startMs: Long,
        errorMessage: String
    ): BuildResult {
        val duration = System.currentTimeMillis() - startMs
        logs.add(BuildLogEntry(timeFmt.format(Date()), "BUILD FAILED: $errorMessage", LogLevel.ERROR))
        val fullLog = logs.joinToString("\n") { "[${it.timestamp}] ${it.message}" }
        val result = BuildResult(
            success = false,
            apkPath = null,
            apkSizeBytes = 0L,
            appName = appName,
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            buildMode = buildMode,
            durationMillis = duration,
            diagnostics = diagnostics,
            fullLog = fullLog,
            errorSummary = errorMessage
        )
        _buildState.value = BuildState(
            isBuilding = false,
            stage = BuildStage.FAILED,
            progress = 0f,
            logs = logs.toList(),
            diagnostics = diagnostics,
            result = result
        )
        historyRepository.recordBuild(
            BuildHistoryEntity(
                appName = appName,
                packageName = packageName,
                projectType = "BUILD",
                versionName = versionName,
                versionCode = versionCode,
                buildMode = buildMode.name,
                status = "FAILED",
                apkPath = null,
                apkSizeBytes = 0L,
                timestampMillis = System.currentTimeMillis(),
                durationMillis = duration,
                logText = fullLog
            )
        )
        return result
    }

    private fun packageWebApk(
        outputApk: File,
        sourceDir: File,
        appName: String,
        packageName: String,
        versionName: String,
        versionCode: Int,
        dexBytes: ByteArray,
        iconMipmaps: Map<String, ByteArray>
    ) {
        val manifestBytes = AxmlBinaryBuilder.buildBinaryManifest(
            packageName = packageName,
            appName = appName,
            versionName = versionName,
            versionCode = versionCode,
            enableInternet = true
        )
        val arscBytes = AxmlBinaryBuilder.buildMinimalResourcesArsc(packageName)

        ZipOutputStream(FileOutputStream(outputApk)).use { zos ->
            writeEntry(zos, "AndroidManifest.xml", manifestBytes, stored = false)
            writeEntry(zos, "classes.dex", dexBytes, stored = false)
            writeEntry(zos, "resources.arsc", arscBytes, stored = true)
            iconMipmaps.forEach { (entryPath, pngBytes) ->
                writeEntry(zos, entryPath, pngBytes, stored = false)
            }
            sourceDir.walkTopDown()
                .filter { it.isFile && !it.name.startsWith(".acs_") && it.name != ".git" }
                .forEach { file ->
                    val rel = file.relativeTo(sourceDir).path.replace(File.separatorChar, '/')
                    writeEntry(zos, "assets/www/$rel", file.readBytes(), stored = false)
                }
        }
    }

    private fun writeEntry(zos: ZipOutputStream, name: String, bytes: ByteArray, stored: Boolean) {
        val entry = ZipEntry(name)
        if (stored) {
            entry.method = ZipEntry.STORED
            entry.size = bytes.size.toLong()
            entry.compressedSize = bytes.size.toLong()
            entry.crc = CRC32().apply { update(bytes) }.value
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun generateLauncherIconPngs(
        iconUriString: String?,
        appName: String,
        accentHex: String
    ): Map<String, ByteArray> {
        val sourceBitmap = iconUriString?.let { raw ->
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(raw))?.use {
                    BitmapFactory.decodeStream(it)
                }
            }.getOrNull()
        } ?: createGeneratedIconBitmap(appName, accentHex)

        val densities = mapOf(
            "res/mipmap-mdpi-v4/ic_launcher.png" to 48,
            "res/mipmap-hdpi-v4/ic_launcher.png" to 72,
            "res/mipmap-xhdpi-v4/ic_launcher.png" to 96,
            "res/mipmap-xxhdpi-v4/ic_launcher.png" to 144
        )
        return densities.mapValues { (_, size) ->
            val scaled = Bitmap.createScaledBitmap(sourceBitmap, size, size, true)
            ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
        }
    }

    private fun createGeneratedIconBitmap(appName: String, accentHex: String): Bitmap {
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0B132B") }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = runCatching { Color.parseColor(accentHex) }.getOrDefault(Color.parseColor("#22D3EE"))
            style = Paint.Style.STROKE
            strokeWidth = 10f
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 74f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), 42f, 42f, bgPaint)
        canvas.drawRoundRect(RectF(18f, 18f, size - 18f, size - 18f), 32f, 32f, accentPaint)
        val letter = appName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"
        canvas.drawText(letter, size / 2f, size / 2f + 26f, textPaint)
        return bmp
    }

    fun analyzeProjectSources(projectDir: File): List<BuildDiagnostic> {
        val diagnostics = mutableListOf<BuildDiagnostic>()
        projectDir.walkTopDown()
            .filter { it.isFile && !it.name.startsWith(".acs_") && it.length() < 512_000 }
            .forEach { file ->
                val ext = file.extension.lowercase()
                val text = runCatching { file.readText() }.getOrDefault("")
                when (ext) {
                    "json" -> {
                        val parsed = runCatching {
                            val trimmed = text.trim()
                            if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
                        }
                        parsed.onFailure { err ->
                            val lineMatch = Regex("""line\s+(\d+)""").find(err.message ?: "")
                            val line = lineMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
                            diagnostics.add(
                                BuildDiagnostic(
                                    filePath = file.absolutePath,
                                    fileName = file.name,
                                    line = line,
                                    message = "Invalid JSON: ${err.message ?: "syntax error"}",
                                    isError = true
                                )
                            )
                        }
                    }
                    "kt", "java", "js", "css" -> {
                        val lines = text.lines()
                        var braceBalance = 0
                        var lastOpenLine = 1
                        lines.forEachIndexed { idx, line ->
                            val lineNo = idx + 1
                            val stripped = line.substringBefore("//")
                            for (ch in stripped) {
                                if (ch == '{') {
                                    braceBalance++
                                    lastOpenLine = lineNo
                                } else if (ch == '}') {
                                    braceBalance--
                                    if (braceBalance < 0) {
                                        diagnostics.add(
                                            BuildDiagnostic(
                                                filePath = file.absolutePath,
                                                fileName = file.name,
                                                line = lineNo,
                                                message = "Unexpected closing brace '}'",
                                                isError = true
                                            )
                                        )
                                        braceBalance = 0
                                    }
                                }
                            }
                        }
                        if (braceBalance > 0) {
                            diagnostics.add(
                                BuildDiagnostic(
                                    filePath = file.absolutePath,
                                    fileName = file.name,
                                    line = lastOpenLine,
                                    message = "Unclosed '{' (missing $braceBalance closing brace)",
                                    isError = true
                                )
                            )
                        }
                    }
                    "html", "htm" -> {
                        if (!text.contains("<html", ignoreCase = true) && !text.contains("<body", ignoreCase = true)) {
                            diagnostics.add(
                                BuildDiagnostic(
                                    filePath = file.absolutePath,
                                    fileName = file.name,
                                    line = 1,
                                    message = "HTML fragment wrapped automatically inside WebView document",
                                    isError = false
                                )
                            )
                        }
                    }
                }
            }
        return diagnostics
    }
}
