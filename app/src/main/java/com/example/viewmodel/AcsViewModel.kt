package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.builder.ApkActionsHelper
import com.example.builder.ApkSigner
import com.example.builder.BuildEngine
import com.example.builder.InstallOutcome
import com.example.builder.KeystoreManager
import com.example.data.db.AcsDatabase
import com.example.data.db.BuildHistoryEntity
import com.example.data.prefs.SettingsRepository
import com.example.data.repository.BuildHistoryRepository
import com.example.data.repository.ProjectWorkspaceRepository
import com.example.editor.EditorHelper
import com.example.model.AppLanguage
import com.example.model.BuildDiagnostic
import com.example.model.BuildMode
import com.example.model.BuildState
import com.example.model.EditorTab
import com.example.model.HtmlToApkRequest
import com.example.model.IdeProject
import com.example.model.IdeSettings
import com.example.model.KeystoreInfo
import com.example.model.ProjectFileNode
import com.example.model.ProjectTemplate
import com.example.model.TerminalLine
import com.example.model.ThemeMode
import com.example.model.ZipInspectionResult
import com.example.template.TemplateManager
import com.example.terminal.TerminalEngine
import com.example.zip.GitArchiveCloner
import com.example.zip.ZipHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class AcsViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val database = AcsDatabase.getInstance(context)
    private val settingsRepo = SettingsRepository(context)
    private val historyRepo = BuildHistoryRepository(database.buildHistoryDao())
    val workspaceRepo = ProjectWorkspaceRepository(context)
    private val templateManager = TemplateManager(workspaceRepo)
    private val zipHandler = ZipHandler(context, workspaceRepo)
    private val gitCloner = GitArchiveCloner(context, zipHandler)
    private val keystoreManager = KeystoreManager(context)
    private val apkSigner = ApkSigner()
    private val buildEngine = BuildEngine(
        context = context,
        workspaceRepository = workspaceRepo,
        keystoreManager = keystoreManager,
        apkSigner = apkSigner,
        zipHandler = zipHandler,
        historyRepository = historyRepo
    )
    val apkActions = ApkActionsHelper(context)
    private val terminalEngine = TerminalEngine(context, workspaceRepo.projectsRoot, gitCloner)

    val settings: StateFlow<IdeSettings> = settingsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = IdeSettings()
    )

    val buildHistory: StateFlow<List<BuildHistoryEntity>> = historyRepo.allBuilds.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val buildState: StateFlow<BuildState> = buildEngine.buildState

    private val _projects = MutableStateFlow<List<IdeProject>>(emptyList())
    val projects: StateFlow<List<IdeProject>> = _projects.asStateFlow()

    private val _activeProject = MutableStateFlow<IdeProject?>(null)
    val activeProject: StateFlow<IdeProject?> = _activeProject.asStateFlow()

    private val _fileTree = MutableStateFlow<List<ProjectFileNode>>(emptyList())
    val fileTree: StateFlow<List<ProjectFileNode>> = _fileTree.asStateFlow()

    private val _openTabs = MutableStateFlow<List<EditorTab>>(emptyList())
    val openTabs: StateFlow<List<EditorTab>> = _openTabs.asStateFlow()

    private val _activeTabIndex = MutableStateFlow(0)
    val activeTabIndex: StateFlow<Int> = _activeTabIndex.asStateFlow()

    private val _showBuildSheet = MutableStateFlow(false)
    val showBuildSheet: StateFlow<Boolean> = _showBuildSheet.asStateFlow()

    private val _keystores = MutableStateFlow<List<KeystoreInfo>>(emptyList())
    val keystores: StateFlow<List<KeystoreInfo>> = _keystores.asStateFlow()

    private val _isCloning = MutableStateFlow(false)
    val isCloning: StateFlow<Boolean> = _isCloning.asStateFlow()

    private val _cloneError = MutableStateFlow<String?>(null)
    val cloneError: StateFlow<String?> = _cloneError.asStateFlow()

    private val _zipInspection = MutableStateFlow<ZipInspectionResult?>(null)
    val zipInspection: StateFlow<ZipInspectionResult?> = _zipInspection.asStateFlow()

    private val _zipError = MutableStateFlow<String?>(null)
    val zipError: StateFlow<String?> = _zipError.asStateFlow()

    private val _terminalLines = MutableStateFlow(
        listOf(
            TerminalLine(1L, "ACS Mobile Shell v1.0 • Type 'help' to see commands", isSuccess = true)
        )
    )
    val terminalLines: StateFlow<List<TerminalLine>> = _terminalLines.asStateFlow()

    private val _terminalPromptPath = MutableStateFlow(terminalEngine.displayPromptPath())
    val terminalPromptPath: StateFlow<String> = _terminalPromptPath.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _needsInstallPermissionPrompt = MutableStateFlow(false)
    val needsInstallPermissionPrompt: StateFlow<Boolean> = _needsInstallPermissionPrompt.asStateFlow()

    private var terminalLineSeq = 2L

    init {
        refreshProjects()
        refreshKeystores()
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun clearMessage() {
        _snackbarMessage.value = null
    }

    fun refreshProjects() {
        viewModelScope.launch {
            _projects.value = workspaceRepo.listProjects()
        }
    }

    fun refreshKeystores() {
        viewModelScope.launch {
            _keystores.value = keystoreManager.listKeystores()
        }
    }

    // --- Project Wizard & Workspace ---

    fun createProject(
        name: String,
        packageName: String,
        template: ProjectTemplate,
        versionName: String,
        versionCode: Int,
        onCreated: (IdeProject) -> Unit
    ) {
        viewModelScope.launch {
            val res = templateManager.createProjectFromTemplate(
                projectName = name,
                packageName = packageName,
                template = template,
                versionName = versionName,
                versionCode = versionCode
            )
            res.onSuccess { project ->
                refreshProjects()
                openProject(project)
                onCreated(project)
            }.onFailure { err ->
                showMessage(err.message ?: "Failed to create project")
            }
        }
    }

    fun openProject(project: IdeProject) {
        viewModelScope.launch {
            _activeProject.value = project
            val dir = File(project.folderPath)
            terminalEngine.setWorkingDirectory(dir)
            _terminalPromptPath.value = terminalEngine.displayPromptPath()
            val tree = workspaceRepo.buildFileTree(dir)
            _fileTree.value = tree
            _openTabs.value = emptyList()
            _activeTabIndex.value = 0

            // Auto-open entry file
            val entryNode = tree.firstOrNull { !it.isDirectory && it.name == "index.html" }
                ?: tree.firstOrNull { !it.isDirectory && (it.name == "MainActivity.kt" || it.name == "MainActivity.java") }
                ?: tree.firstOrNull { !it.isDirectory }
            if (entryNode != null) {
                openFileInEditor(entryNode.absolutePath)
            }
        }
    }

    fun renameProject(project: IdeProject, newName: String) {
        viewModelScope.launch {
            workspaceRepo.renameFileOrProject(File(project.folderPath), newName)
                .onSuccess {
                    refreshProjects()
                    showMessage("Renamed to $newName")
                }
                .onFailure { showMessage(it.message ?: "Rename failed") }
        }
    }

    fun deleteProject(project: IdeProject) {
        viewModelScope.launch {
            workspaceRepo.deleteRecursively(File(project.folderPath))
            if (_activeProject.value?.folderPath == project.folderPath) {
                _activeProject.value = null
                _openTabs.value = emptyList()
                _fileTree.value = emptyList()
            }
            refreshProjects()
            showMessage("Deleted ${project.name}")
        }
    }

    // --- Clone Git ---

    fun cloneGitRepository(url: String, branch: String, onSuccess: (IdeProject) -> Unit) {
        viewModelScope.launch {
            _isCloning.value = true
            _cloneError.value = null
            val res = gitCloner.cloneRepository(url, branch, workspaceRepo.projectsRoot)
            _isCloning.value = false
            res.onSuccess { inspection ->
                refreshProjects()
                val proj = workspaceRepo.inspectProjectDirectory(File(inspection.extractedPath))
                openProject(proj)
                onSuccess(proj)
            }.onFailure { err ->
                _cloneError.value = err.message ?: "Clone failed"
            }
        }
    }

    // --- Editor Operations ---

    fun openFileInEditor(filePath: String, jumpToLine: Int? = null) {
        viewModelScope.launch {
            val existingIdx = _openTabs.value.indexOfFirst { it.filePath == filePath }
            if (existingIdx >= 0) {
                _activeTabIndex.value = existingIdx
                if (jumpToLine != null) {
                    val tabs = _openTabs.value.toMutableList()
                    tabs[existingIdx] = tabs[existingIdx].copy(cursorLine = jumpToLine)
                    _openTabs.value = tabs
                }
                return@launch
            }
            val file = File(filePath)
            if (!file.exists() || !file.isFile) return@launch
            val text = runCatching { workspaceRepo.readFileText(filePath) }.getOrElse {
                showMessage("Cannot open binary file: ${file.name}")
                return@launch
            }
            val newTab = EditorTab(
                filePath = filePath,
                fileName = file.name,
                extension = file.extension,
                content = text,
                savedContent = text,
                cursorLine = jumpToLine ?: 1
            )
            val updated = _openTabs.value + newTab
            _openTabs.value = updated
            _activeTabIndex.value = updated.lastIndex
        }
    }

    fun selectTab(index: Int) {
        if (index in _openTabs.value.indices) {
            _activeTabIndex.value = index
        }
    }

    fun closeTab(index: Int) {
        val list = _openTabs.value.toMutableList()
        if (index !in list.indices) return
        list.removeAt(index)
        _openTabs.value = list
        _activeTabIndex.value = (_activeTabIndex.value.coerceAtMost(list.lastIndex)).coerceAtLeast(0)
    }

    fun updateActiveTabContent(rawNewText: String) {
        val idx = _activeTabIndex.value
        val tabs = _openTabs.value.toMutableList()
        if (idx !in tabs.indices) return
        val current = tabs[idx]
        val finalText = if (settings.value.autoIndent) {
            EditorHelper.applyAutoIndent(current.content, rawNewText)
        } else {
            rawNewText
        }
        if (finalText == current.content) return
        val newUndo = (current.undoStack + current.content).takeLast(40)
        tabs[idx] = current.copy(
            content = finalText,
            undoStack = newUndo,
            redoStack = emptyList()
        )
        _openTabs.value = tabs
    }

    fun undoActiveTab() {
        val idx = _activeTabIndex.value
        val tabs = _openTabs.value.toMutableList()
        if (idx !in tabs.indices) return
        val current = tabs[idx]
        if (current.undoStack.isEmpty()) return
        val previous = current.undoStack.last()
        tabs[idx] = current.copy(
            content = previous,
            undoStack = current.undoStack.dropLast(1),
            redoStack = (current.redoStack + current.content).takeLast(40)
        )
        _openTabs.value = tabs
    }

    fun redoActiveTab() {
        val idx = _activeTabIndex.value
        val tabs = _openTabs.value.toMutableList()
        if (idx !in tabs.indices) return
        val current = tabs[idx]
        if (current.redoStack.isEmpty()) return
        val next = current.redoStack.last()
        tabs[idx] = current.copy(
            content = next,
            undoStack = (current.undoStack + current.content).takeLast(40),
            redoStack = current.redoStack.dropLast(1)
        )
        _openTabs.value = tabs
    }

    private suspend fun saveAllOpenTabsInternal(): Boolean {
        var savedAny = false
        val updated = _openTabs.value.map { tab ->
            if (tab.isModified) {
                workspaceRepo.writeFileText(tab.filePath, tab.content)
                savedAny = true
                tab.copy(savedContent = tab.content)
            } else tab
        }
        _openTabs.value = updated
        return savedAny
    }

    fun saveAllOpenTabs() {
        viewModelScope.launch {
            saveAllOpenTabsInternal()
            showMessage("Saved all open files")
        }
    }

    fun replaceInActiveTab(query: String, replacement: String, replaceAll: Boolean) {
        val idx = _activeTabIndex.value
        val tabs = _openTabs.value.toMutableList()
        if (idx !in tabs.indices || query.isEmpty()) return
        val current = tabs[idx]
        val newContent = if (replaceAll) {
            EditorHelper.replaceAll(current.content, query, replacement)
        } else {
            val pos = current.content.indexOf(query, ignoreCase = true)
            if (pos >= 0) {
                current.content.substring(0, pos) + replacement + current.content.substring(pos + query.length)
            } else current.content
        }
        if (newContent != current.content) {
            tabs[idx] = current.copy(
                content = newContent,
                undoStack = (current.undoStack + current.content).takeLast(40)
            )
            _openTabs.value = tabs
        }
    }

    fun createFileInActiveProject(relativeOrName: String, isDirectory: Boolean) {
        val projectDir = _activeProject.value?.folderPath?.let { File(it) } ?: return
        viewModelScope.launch {
            workspaceRepo.createFileOrFolder(projectDir, relativeOrName, isDirectory)
                .onSuccess { created ->
                    _fileTree.value = workspaceRepo.buildFileTree(projectDir)
                    refreshProjects()
                    if (!isDirectory) openFileInEditor(created.absolutePath)
                }
                .onFailure { showMessage(it.message ?: "Create failed") }
        }
    }

    fun renameFileNode(node: ProjectFileNode, newName: String) {
        val projectDir = _activeProject.value?.folderPath?.let { File(it) } ?: return
        viewModelScope.launch {
            workspaceRepo.renameFileOrProject(File(node.absolutePath), newName)
                .onSuccess { renamed ->
                    _fileTree.value = workspaceRepo.buildFileTree(projectDir)
                    _openTabs.value = _openTabs.value.map { tab ->
                        if (tab.filePath == node.absolutePath) {
                            tab.copy(
                                filePath = renamed.absolutePath,
                                fileName = renamed.name,
                                extension = renamed.extension
                            )
                        } else tab
                    }
                }
                .onFailure { showMessage(it.message ?: "Rename failed") }
        }
    }

    fun deleteFileNode(node: ProjectFileNode) {
        val projectDir = _activeProject.value?.folderPath?.let { File(it) } ?: return
        viewModelScope.launch {
            workspaceRepo.deleteRecursively(File(node.absolutePath))
            _openTabs.value = _openTabs.value.filterNot { it.filePath.startsWith(node.absolutePath) }
            _fileTree.value = workspaceRepo.buildFileTree(projectDir)
            refreshProjects()
        }
    }

    fun importFileIntoActiveProject(uri: Uri) {
        val projectDir = _activeProject.value?.folderPath?.let { File(it) } ?: return
        viewModelScope.launch {
            workspaceRepo.importDocumentIntoDir(uri, projectDir)
                .onSuccess { imported ->
                    _fileTree.value = workspaceRepo.buildFileTree(projectDir)
                    openFileInEditor(imported.absolutePath)
                    showMessage("Imported ${imported.name}")
                }
                .onFailure { showMessage(it.message ?: "Import failed") }
        }
    }

    fun exportActiveFileToUri(destUri: Uri) {
        val tab = _openTabs.value.getOrNull(_activeTabIndex.value) ?: return
        viewModelScope.launch {
            workspaceRepo.writeFileText(tab.filePath, tab.content)
            workspaceRepo.exportFileToUri(File(tab.filePath), destUri)
                .onSuccess { showMessage("Exported ${tab.fileName}") }
                .onFailure { showMessage(it.message ?: "Export failed") }
        }
    }

    // --- HTML to APK & ZIP to APK ---

    suspend fun loadHtmlFromUri(uri: Uri): Result<Pair<String, String>> {
        return workspaceRepo.readUriText(uri)
    }

    fun buildHtmlToApk(request: HtmlToApkRequest) {
        viewModelScope.launch {
            _showBuildSheet.value = true
            buildEngine.buildHtmlToApk(request, settings.value)
        }
    }

    fun inspectZipFromUri(uri: Uri) {
        viewModelScope.launch {
            _zipError.value = null
            zipHandler.extractZipFromUri(uri)
                .onSuccess { result ->
                    _zipInspection.value = result
                    refreshProjects()
                }
                .onFailure { err ->
                    _zipError.value = err.message ?: "Failed to extract ZIP"
                }
        }
    }

    fun buildZipProject(
        inspection: ZipInspectionResult,
        appName: String,
        packageName: String,
        versionName: String,
        versionCode: Int
    ) {
        viewModelScope.launch {
            _showBuildSheet.value = true
            val dir = File(inspection.extractedPath)
            workspaceRepo.saveProjectMetadata(dir, packageName, versionName, versionCode, "zip_import")
            buildEngine.buildProject(
                projectDir = dir,
                settings = settings.value,
                overrideAppName = appName,
                overridePackageName = packageName,
                overrideVersionName = versionName,
                overrideVersionCode = versionCode
            )
            refreshProjects()
        }
    }

    fun buildActiveProject() {
        val project = _activeProject.value ?: return
        viewModelScope.launch {
            saveAllOpenTabsInternal()
            _showBuildSheet.value = true
            buildEngine.buildProject(File(project.folderPath), settings.value)
        }
    }

    fun dismissBuildSheet() {
        _showBuildSheet.value = false
    }

    fun openBuildSheet() {
        _showBuildSheet.value = true
    }

    fun jumpToDiagnostic(diagnostic: BuildDiagnostic) {
        _showBuildSheet.value = false
        openFileInEditor(diagnostic.filePath, jumpToLine = diagnostic.line)
    }

    // --- APK Post-Build Actions ---

    fun installApk(apkPath: String) {
        when (val outcome = apkActions.installApk(apkPath)) {
            InstallOutcome.LaunchedInstaller -> Unit
            InstallOutcome.NeedsUnknownSourcesPermission -> {
                _needsInstallPermissionPrompt.value = true
            }
            is InstallOutcome.Error -> showMessage(outcome.message)
        }
    }

    fun dismissInstallPermissionPrompt() {
        _needsInstallPermissionPrompt.value = false
    }

    fun openInstallUnknownAppsSettings() {
        _needsInstallPermissionPrompt.value = false
        apkActions.openInstallUnknownAppsSettings()
    }

    fun shareApk(apkPath: String) {
        apkActions.shareApk(apkPath).onFailure {
            showMessage(it.message ?: "Unable to share APK")
        }
    }

    fun saveApkToDownloads(apkPath: String) {
        viewModelScope.launch {
            apkActions.saveApkToDownloads(apkPath)
                .onSuccess { savedPath -> showMessage("Saved to $savedPath") }
                .onFailure { showMessage(it.message ?: "Failed to save to Downloads") }
        }
    }

    fun deleteBuildHistoryItem(id: Long) {
        viewModelScope.launch {
            historyRepo.deleteBuild(id)
        }
    }

    // --- Terminal ---

    fun runTerminalCommand(command: String) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return
        val prompt = "${terminalEngine.displayPromptPath()} $"
        _terminalLines.value = _terminalLines.value + TerminalLine(terminalLineSeq++, "$prompt $trimmed", isCommand = true)

        viewModelScope.launch {
            val outcome = terminalEngine.execute(trimmed)
            _terminalPromptPath.value = terminalEngine.displayPromptPath()
            if (outcome.clearScreen) {
                _terminalLines.value = emptyList()
                return@launch
            }
            val added = outcome.outputLines.map { line ->
                TerminalLine(
                    id = terminalLineSeq++,
                    text = line,
                    isError = outcome.isError,
                    isSuccess = outcome.isSuccess
                )
            }
            _terminalLines.value = (_terminalLines.value + added).takeLast(400)
            refreshProjects()
            if (outcome.triggerBuildProjectDir != null) {
                _showBuildSheet.value = true
                buildEngine.buildProject(outcome.triggerBuildProjectDir, settings.value)
            }
        }
    }

    // --- Settings & Keystores ---

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsRepo.updateThemeMode(mode) }
    fun setFontSize(sizeSp: Int) = viewModelScope.launch { settingsRepo.updateFontSize(sizeSp) }
    fun setLanguage(lang: AppLanguage) = viewModelScope.launch { settingsRepo.updateLanguage(lang) }
    fun setBuildMode(mode: BuildMode) = viewModelScope.launch { settingsRepo.updateBuildMode(mode) }
    fun setAutoIndent(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateAutoIndent(enabled) }
    fun setWordWrap(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateWordWrap(enabled) }
    fun setSdkPath(path: String) = viewModelScope.launch { settingsRepo.updateSdkPath(path) }
    fun setJdkPath(path: String) = viewModelScope.launch { settingsRepo.updateJdkPath(path) }
    fun setRemoteBuildUrl(url: String) = viewModelScope.launch { settingsRepo.updateRemoteBuildUrl(url) }
    fun setActiveKeystoreAlias(alias: String) = viewModelScope.launch { settingsRepo.updateActiveKeystoreAlias(alias) }

    fun regenerateDebugKeystore() {
        viewModelScope.launch {
            keystoreManager.regenerateDebugKeystore()
            refreshKeystores()
            showMessage("Debug keystore regenerated")
        }
    }

    fun createCustomKeystore(alias: String, cn: String, org: String, password: String) {
        viewModelScope.launch {
            keystoreManager.createCustomKeystore(alias, cn, org, password)
                .onSuccess { info ->
                    settingsRepo.updateActiveKeystoreAlias(info.alias)
                    refreshKeystores()
                    showMessage("Created keystore '${info.alias}'")
                }
                .onFailure { showMessage(it.message ?: "Keystore error") }
        }
    }
}
