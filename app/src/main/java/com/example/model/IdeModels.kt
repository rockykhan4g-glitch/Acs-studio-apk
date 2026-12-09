package com.example.model

enum class ProjectTemplate(val id: String) {
    EMPTY_ACTIVITY("empty_activity"),
    WEBVIEW_APP("webview_app"),
    JAVA_APP("java_app"),
    KOTLIN_APP("kotlin_app")
}

enum class DetectedProjectType {
    WEB,
    GRADLE_ANDROID,
    NODE_JS,
    JAVA_KOTLIN,
    UNKNOWN
}

enum class AppLanguage {
    ENGLISH,
    BANGLA,
    BILINGUAL
}

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

enum class BuildMode {
    DEBUG,
    RELEASE
}

enum class BuildStage(val stepIndex: Int, val totalSteps: Int) {
    IDLE(0, 5),
    PROCESS_RESOURCES(1, 5),
    COMPILE(2, 5),
    DEX(3, 5),
    PACKAGE(4, 5),
    SIGN(5, 5),
    DONE(5, 5),
    FAILED(0, 5)
}

enum class LogLevel {
    INFO,
    STAGE,
    WARN,
    ERROR,
    SUCCESS
}

data class BuildLogEntry(
    val timestamp: String,
    val message: String,
    val level: LogLevel = LogLevel.INFO
)

data class BuildDiagnostic(
    val filePath: String,
    val fileName: String,
    val line: Int,
    val message: String,
    val isError: Boolean = true
)

data class BuildResult(
    val success: Boolean,
    val apkPath: String? = null,
    val apkSizeBytes: Long = 0L,
    val appName: String = "",
    val packageName: String = "",
    val versionName: String = "1.0",
    val versionCode: Int = 1,
    val buildMode: BuildMode = BuildMode.DEBUG,
    val durationMillis: Long = 0L,
    val diagnostics: List<BuildDiagnostic> = emptyList(),
    val fullLog: String = "",
    val errorSummary: String? = null
)

data class BuildState(
    val isBuilding: Boolean = false,
    val stage: BuildStage = BuildStage.IDLE,
    val progress: Float = 0f,
    val logs: List<BuildLogEntry> = emptyList(),
    val diagnostics: List<BuildDiagnostic> = emptyList(),
    val result: BuildResult? = null
)

data class IdeProject(
    val name: String,
    val folderPath: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Int,
    val projectType: DetectedProjectType,
    val templateId: String,
    val lastModifiedMillis: Long,
    val fileCount: Int
)

data class ProjectFileNode(
    val name: String,
    val relativePath: String,
    val absolutePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val depth: Int
)

data class EditorTab(
    val filePath: String,
    val fileName: String,
    val extension: String,
    val content: String,
    val savedContent: String,
    val undoStack: List<String> = emptyList(),
    val redoStack: List<String> = emptyList(),
    val cursorLine: Int = 1
) {
    val isModified: Boolean get() = content != savedContent
}

data class IdeSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val editorFontSizeSp: Int = 14,
    val sdkPath: String = "/data/user/0/acs/android-sdk-36",
    val jdkPath: String = "/data/user/0/acs/jdk-17",
    val buildMode: BuildMode = BuildMode.DEBUG,
    val language: AppLanguage = AppLanguage.BILINGUAL,
    val remoteBuildUrl: String = "",
    val autoIndent: Boolean = true,
    val wordWrap: Boolean = false,
    val activeKeystoreAlias: String = "acs_debug"
)

data class KeystoreInfo(
    val alias: String,
    val filePath: String,
    val subjectDn: String,
    val sha256Fingerprint: String,
    val sha1Fingerprint: String,
    val isDebugKeystore: Boolean,
    val createdAtMillis: Long
)

data class HtmlToApkRequest(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Int,
    val htmlContent: String,
    val iconUriString: String? = null,
    val accentHex: String = "#22D3EE",
    val enableJavaScript: Boolean = true,
    val enableDomStorage: Boolean = true,
    val fullscreen: Boolean = false
)

data class ZipInspectionResult(
    val extractedPath: String,
    val projectName: String,
    val detectedType: DetectedProjectType,
    val entryFile: String?,
    val packageName: String,
    val fileCount: Int,
    val totalSizeBytes: Long,
    val previewFiles: List<String>
)

data class TerminalLine(
    val id: Long,
    val text: String,
    val isCommand: Boolean = false,
    val isError: Boolean = false,
    val isSuccess: Boolean = false
)
