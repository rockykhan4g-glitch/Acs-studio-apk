package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.localization.LocalStrings
import com.example.localization.stringsFor
import com.example.model.AppLanguage
import com.example.model.ThemeMode
import com.example.ui.components.BuildPipelineBottomSheet
import com.example.ui.components.InstallPermissionRationaleDialog
import com.example.ui.navigation.Routes
import com.example.ui.screens.BuildHistoryScreen
import com.example.ui.screens.CloneGitScreen
import com.example.ui.screens.CreateProjectScreen
import com.example.ui.screens.DocumentationScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.HtmlToApkScreen
import com.example.ui.screens.IdeConfigScreen
import com.example.ui.screens.IdeEditorScreen
import com.example.ui.screens.OpenProjectScreen
import com.example.ui.screens.PreferencesScreen
import com.example.ui.screens.TerminalScreen
import com.example.ui.screens.ZipToApkScreen
import com.example.ui.theme.AcsStudioTheme
import com.example.viewmodel.AcsViewModel
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AcsStudioApp()
        }
    }
}

@Composable
fun AcsStudioApp(vm: AcsViewModel = viewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val buildHistory by vm.buildHistory.collectAsStateWithLifecycle()
    val buildState by vm.buildState.collectAsStateWithLifecycle()
    val activeProject by vm.activeProject.collectAsStateWithLifecycle()
    val fileTree by vm.fileTree.collectAsStateWithLifecycle()
    val openTabs by vm.openTabs.collectAsStateWithLifecycle()
    val activeTabIndex by vm.activeTabIndex.collectAsStateWithLifecycle()
    val showBuildSheet by vm.showBuildSheet.collectAsStateWithLifecycle()
    val keystores by vm.keystores.collectAsStateWithLifecycle()
    val isCloning by vm.isCloning.collectAsStateWithLifecycle()
    val cloneError by vm.cloneError.collectAsStateWithLifecycle()
    val zipInspection by vm.zipInspection.collectAsStateWithLifecycle()
    val zipError by vm.zipError.collectAsStateWithLifecycle()
    val terminalLines by vm.terminalLines.collectAsStateWithLifecycle()
    val terminalPromptPath by vm.terminalPromptPath.collectAsStateWithLifecycle()
    val snackbarMessage by vm.snackbarMessage.collectAsStateWithLifecycle()
    val needsInstallPerm by vm.needsInstallPermissionPrompt.collectAsStateWithLifecycle()

    val isDarkTheme = when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val localizedStrings = remember(settings.language) { stringsFor(settings.language) }
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            vm.clearMessage()
        }
    }

    AcsStudioTheme(themeMode = settings.themeMode) {
        CompositionLocalProvider(LocalStrings provides localizedStrings) {
            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
            ) { outerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = outerPadding.calculateBottomPadding() * 0f)
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.ROUTE_HOME
                    ) {
                        composable(Routes.ROUTE_HOME) {
                            HomeScreen(
                                currentLanguage = settings.language,
                                projectCount = projects.size,
                                buildCount = buildHistory.size,
                                onCycleLanguage = {
                                    val next = when (settings.language) {
                                        AppLanguage.BILINGUAL -> AppLanguage.ENGLISH
                                        AppLanguage.ENGLISH -> AppLanguage.BANGLA
                                        AppLanguage.BANGLA -> AppLanguage.BILINGUAL
                                    }
                                    vm.setLanguage(next)
                                },
                                onNavigate = { route -> navController.navigate(route) }
                            )
                        }

                        composable(Routes.ROUTE_CREATE_PROJECT) {
                            CreateProjectScreen(
                                onBack = { navController.popBackStack() },
                                onCreateProject = { name, pkg, template, verName, verCode ->
                                    vm.createProject(name, pkg, template, verName, verCode) {
                                        navController.navigate(Routes.ROUTE_EDITOR) {
                                            popUpTo(Routes.ROUTE_HOME)
                                        }
                                    }
                                }
                            )
                        }

                        composable(Routes.ROUTE_OPEN_PROJECT) {
                            OpenProjectScreen(
                                projects = projects,
                                onBack = { navController.popBackStack() },
                                onOpenInEditor = { project ->
                                    vm.openProject(project)
                                    navController.navigate(Routes.ROUTE_EDITOR)
                                },
                                onBuildProject = { project ->
                                    vm.openProject(project)
                                    vm.buildActiveProject()
                                },
                                onRenameProject = { project, newName -> vm.renameProject(project, newName) },
                                onDeleteProject = { project -> vm.deleteProject(project) },
                                onNavigateCreate = { navController.navigate(Routes.ROUTE_CREATE_PROJECT) }
                            )
                        }

                        composable(Routes.ROUTE_CLONE_GIT) {
                            CloneGitScreen(
                                isCloning = isCloning,
                                cloneError = cloneError,
                                onBack = { navController.popBackStack() },
                                onClone = { url, branch ->
                                    vm.cloneGitRepository(url, branch) {
                                        navController.navigate(Routes.ROUTE_EDITOR) {
                                            popUpTo(Routes.ROUTE_HOME)
                                        }
                                    }
                                }
                            )
                        }

                        composable(Routes.ROUTE_TERMINAL) {
                            TerminalScreen(
                                lines = terminalLines,
                                promptPath = terminalPromptPath,
                                onBack = { navController.popBackStack() },
                                onRunCommand = { cmd -> vm.runTerminalCommand(cmd) }
                            )
                        }

                        composable(Routes.ROUTE_PREFERENCES) {
                            PreferencesScreen(
                                settings = settings,
                                onBack = { navController.popBackStack() },
                                onSetTheme = vm::setThemeMode,
                                onSetFontSize = vm::setFontSize,
                                onSetLanguage = vm::setLanguage,
                                onSetBuildMode = vm::setBuildMode,
                                onSetAutoIndent = vm::setAutoIndent,
                                onSetWordWrap = vm::setWordWrap
                            )
                        }

                        composable(Routes.ROUTE_IDE_CONFIG) {
                            IdeConfigScreen(
                                settings = settings,
                                keystores = keystores,
                                onBack = { navController.popBackStack() },
                                onSavePathsAndUrl = { sdk, jdk, url ->
                                    vm.setSdkPath(sdk)
                                    vm.setJdkPath(jdk)
                                    vm.setRemoteBuildUrl(url)
                                    vm.showMessage("IDE configuration saved")
                                },
                                onSelectKeystoreAlias = vm::setActiveKeystoreAlias,
                                onRegenerateDebugKeystore = vm::regenerateDebugKeystore,
                                onCreateCustomKeystore = vm::createCustomKeystore
                            )
                        }

                        composable(Routes.ROUTE_DOCUMENTATION) {
                            DocumentationScreen(
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.ROUTE_HTML_TO_APK) {
                            HtmlToApkScreen(
                                isDarkTheme = isDarkTheme,
                                onLoadHtmlUri = { uri -> vm.loadHtmlFromUri(uri) },
                                onShowError = vm::showMessage,
                                onBack = { navController.popBackStack() },
                                onBuildHtmlApk = { req -> vm.buildHtmlToApk(req) }
                            )
                        }

                        composable(Routes.ROUTE_ZIP_TO_APK) {
                            ZipToApkScreen(
                                inspection = zipInspection,
                                zipError = zipError,
                                onBack = { navController.popBackStack() },
                                onPickZipUri = vm::inspectZipFromUri,
                                onOpenInEditor = { inspection ->
                                    val project = vm.workspaceRepo.inspectProjectDirectory(File(inspection.extractedPath))
                                    vm.openProject(project)
                                    navController.navigate(Routes.ROUTE_EDITOR)
                                },
                                onBuildZipApk = { inspection, appName, pkg, verName, verCode ->
                                    vm.buildZipProject(inspection, appName, pkg, verName, verCode)
                                }
                            )
                        }

                        composable(Routes.ROUTE_EDITOR) {
                            IdeEditorScreen(
                                project = activeProject,
                                fileTree = fileTree,
                                openTabs = openTabs,
                                activeTabIndex = activeTabIndex,
                                settings = settings,
                                isDarkTheme = isDarkTheme,
                                onBack = { navController.popBackStack() },
                                onOpenTerminal = { navController.navigate(Routes.ROUTE_TERMINAL) },
                                onSelectFile = { path -> vm.openFileInEditor(path) },
                                onSelectTab = vm::selectTab,
                                onCloseTab = vm::closeTab,
                                onContentChange = vm::updateActiveTabContent,
                                onUndo = vm::undoActiveTab,
                                onRedo = vm::redoActiveTab,
                                onSaveAll = vm::saveAllOpenTabs,
                                onBuildApk = vm::buildActiveProject,
                                onReplaceInTab = vm::replaceInActiveTab,
                                onCreateFileOrFolder = vm::createFileInActiveProject,
                                onRenameNode = vm::renameFileNode,
                                onDeleteNode = vm::deleteFileNode,
                                onImportFileUri = vm::importFileIntoActiveProject,
                                onExportActiveFileUri = vm::exportActiveFileToUri
                            )
                        }

                        composable(Routes.ROUTE_BUILD_HISTORY) {
                            BuildHistoryScreen(
                                builds = buildHistory,
                                onBack = { navController.popBackStack() },
                                onInstallApk = vm::installApk,
                                onShareApk = vm::shareApk,
                                onSaveToDownloads = vm::saveApkToDownloads,
                                onDeleteBuild = vm::deleteBuildHistoryItem
                            )
                        }
                    }

                    if (showBuildSheet) {
                        BuildPipelineBottomSheet(
                            buildState = buildState,
                            onDismiss = vm::dismissBuildSheet,
                            onInstallApk = vm::installApk,
                            onShareApk = vm::shareApk,
                            onSaveToDownloads = vm::saveApkToDownloads,
                            onJumpToDiagnostic = { diag ->
                                vm.jumpToDiagnostic(diag)
                                if (navController.currentDestination?.route != Routes.ROUTE_EDITOR) {
                                    navController.navigate(Routes.ROUTE_EDITOR)
                                }
                            }
                        )
                    }

                    if (needsInstallPerm) {
                        InstallPermissionRationaleDialog(
                            onOpenSettings = vm::openInstallUnknownAppsSettings,
                            onDismiss = vm::dismissInstallPermissionPrompt
                        )
                    }
                }
            }
        }
    }
}
