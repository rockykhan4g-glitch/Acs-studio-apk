package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PostAdd
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.editor.EditorHelper
import com.example.editor.SyntaxVisualTransformation
import com.example.localization.LocalStrings
import com.example.model.EditorTab
import com.example.model.IdeProject
import com.example.model.IdeSettings
import com.example.model.ProjectFileNode
import com.example.ui.theme.CodeFontFamily
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdeEditorScreen(
    project: IdeProject?,
    fileTree: List<ProjectFileNode>,
    openTabs: List<EditorTab>,
    activeTabIndex: Int,
    settings: IdeSettings,
    isDarkTheme: Boolean,
    onBack: () -> Unit,
    onOpenTerminal: () -> Unit,
    onSelectFile: (String) -> Unit,
    onSelectTab: (Int) -> Unit,
    onCloseTab: (Int) -> Unit,
    onContentChange: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSaveAll: () -> Unit,
    onBuildApk: () -> Unit,
    onReplaceInTab: (String, String, Boolean) -> Unit,
    onCreateFileOrFolder: (String, Boolean) -> Unit,
    onRenameNode: (ProjectFileNode, String) -> Unit,
    onDeleteNode: (ProjectFileNode) -> Unit,
    onImportFileUri: (Uri) -> Unit,
    onExportActiveFileUri: (Uri) -> Unit
) {
    val strings = LocalStrings.current
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }

    var createDialogIsDir by remember { mutableStateOf<Boolean?>(null) }
    var newEntryName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<ProjectFileNode?>(null) }
    var renameText by remember { mutableStateOf("") }

    val activeTab = openTabs.getOrNull(activeTabIndex)

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportFileUri(uri)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) onExportActiveFileUri(uri)
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(300.dp),
                drawerContainerColor = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.fillMaxHeight()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.filesTab, style = MaterialTheme.typography.titleMedium)
                            Text(
                                project?.name ?: strings.workspace,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row {
                            IconButton(onClick = {
                                newEntryName = ""
                                createDialogIsDir = false
                            }) {
                                Icon(Icons.Rounded.PostAdd, contentDescription = strings.newFile)
                            }
                            IconButton(onClick = {
                                newEntryName = ""
                                createDialogIsDir = true
                            }) {
                                Icon(Icons.Rounded.CreateNewFolder, contentDescription = strings.newFolder)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            onClick = { importLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.importFile, maxLines = 1)
                        }
                        TextButton(
                            onClick = {
                                val name = activeTab?.fileName ?: "code.txt"
                                exportLauncher.launch(name)
                            },
                            enabled = activeTab != null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.exportFile, maxLines = 1)
                        }
                    }

                    HorizontalDivider()

                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(fileTree, key = { it.absolutePath }) { node ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (!node.isDirectory) {
                                            onSelectFile(node.absolutePath)
                                            scope.launch { drawerState.close() }
                                        }
                                    }
                                    .padding(
                                        start = (14 + node.depth * 14).dp,
                                        end = 6.dp,
                                        top = 8.dp,
                                        bottom = 8.dp
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (node.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = if (node.isDirectory) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = node.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        renameTarget = node
                                        renameText = node.name
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = strings.rename, modifier = Modifier.size(15.dp))
                                }
                                IconButton(
                                    onClick = { onDeleteNode(node) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = project?.name ?: "Editor",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    navigationIcon = {
                        Row {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.back)
                            }
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier.testTag("editor_drawer_button")
                            ) {
                                Icon(Icons.Rounded.Menu, contentDescription = strings.filesTab)
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = onUndo, enabled = activeTab?.undoStack?.isNotEmpty() == true) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                        }
                        IconButton(onClick = onRedo, enabled = activeTab?.redoStack?.isNotEmpty() == true) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                        }
                        IconButton(onClick = { showSearchBar = !showSearchBar }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Find")
                        }
                        IconButton(onClick = onSaveAll) {
                            Icon(Icons.Rounded.Save, contentDescription = strings.save)
                        }
                        IconButton(onClick = onOpenTerminal) {
                            Icon(Icons.Rounded.Terminal, contentDescription = "Terminal")
                        }
                        IconButton(
                            onClick = onBuildApk,
                            modifier = Modifier.testTag("editor_build_button")
                        ) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = strings.buildApk,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .navigationBarsPadding()
            ) {
                // Open File Tabs
                if (openTabs.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(openTabs) { idx, tab ->
                            val selected = idx == activeTabIndex
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.clickable { onSelectTab(idx) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (tab.isModified) "• ${tab.fileName}" else tab.fileName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    IconButton(
                                        onClick = { onCloseTab(idx) },
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Close tab", modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                // Search & Replace Bar
                AnimatedVisibility(visible = showSearchBar && activeTab != null) {
                    val matchCount = remember(activeTab?.content, searchQuery) {
                        EditorHelper.findMatchRanges(activeTab?.content ?: "", searchQuery).size
                    }
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text(strings.searchPlaceholder) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "$matchCount",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = replaceQuery,
                                    onValueChange = { replaceQuery = it },
                                    placeholder = { Text(strings.replacePlaceholder) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { onReplaceInTab(searchQuery, replaceQuery, false) }) {
                                    Text(strings.replaceOne)
                                }
                                TextButton(onClick = { onReplaceInTab(searchQuery, replaceQuery, true) }) {
                                    Text(strings.replaceAll)
                                }
                            }
                        }
                    }
                }

                // Editor Body
                if (activeTab == null) {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(28.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(strings.noOpenFiles, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            strings.noOpenFilesHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val vScroll = rememberScrollState()
                    val hScroll = rememberScrollState()
                    val lineCount = remember(activeTab.content) {
                        activeTab.content.count { it == '\n' } + 1
                    }
                    val fontSp = settings.editorFontSizeSp.sp
                    val lineHeightSp = (settings.editorFontSizeSp + 6).sp

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                            .verticalScroll(vScroll)
                    ) {
                        // Line numbers gutter
                        Column(
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.surface)
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            for (line in 1..lineCount) {
                                val isTargetLine = line == activeTab.cursorLine && activeTab.cursorLine > 1
                                Text(
                                    text = line.toString(),
                                    fontFamily = CodeFontFamily,
                                    fontSize = fontSp,
                                    lineHeight = lineHeightSp,
                                    fontWeight = if (isTargetLine) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isTargetLine) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                )
                            }
                        }

                        // Syntax-highlighted code editor
                        val editorModifier = if (settings.wordWrap) {
                            Modifier.weight(1f).padding(10.dp)
                        } else {
                            Modifier.weight(1f).horizontalScroll(hScroll).padding(10.dp)
                        }

                        BasicTextField(
                            value = activeTab.content,
                            onValueChange = onContentChange,
                            textStyle = TextStyle(
                                fontFamily = CodeFontFamily,
                                fontSize = fontSp,
                                lineHeight = lineHeightSp,
                                color = MaterialTheme.colorScheme.onBackground
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            visualTransformation = remember(activeTab.extension, isDarkTheme) {
                                SyntaxVisualTransformation(activeTab.extension, isDarkTheme)
                            },
                            modifier = editorModifier.testTag("code_editor_input")
                        )
                    }

                    // Quick Symbol Bar for ergonomic mobile coding
                    val symbols = listOf("  " to "Tab", "{" to "{", "}" to "}", "(" to "(", ")" to ")", "<" to "<", ">" to ">", "/" to "/", ";" to ";", "=" to "=", "\"" to "\"")
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(symbols) { (insertStr, label) ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable {
                                        onContentChange(activeTab.content + insertStr)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = CodeFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    createDialogIsDir?.let { isDir ->
        AlertDialog(
            onDismissRequest = { createDialogIsDir = null },
            title = { Text(if (isDir) strings.newFolder else strings.newFile) },
            text = {
                OutlinedTextField(
                    value = newEntryName,
                    onValueChange = { newEntryName = it },
                    placeholder = { Text(if (isDir) "components" else "App.kt or page.html") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    onCreateFileOrFolder(newEntryName, isDir)
                    createDialogIsDir = null
                }) { Text(strings.create) }
            },
            dismissButton = {
                TextButton(onClick = { createDialogIsDir = null }) { Text(strings.cancel) }
            }
        )
    }

    renameTarget?.let { node ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(strings.rename) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameNode(node, renameText)
                    renameTarget = null
                }) { Text(strings.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(strings.cancel) }
            }
        )
    }
}
