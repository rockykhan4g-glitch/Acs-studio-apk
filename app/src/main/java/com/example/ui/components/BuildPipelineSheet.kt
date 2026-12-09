package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.localization.LocalStrings
import com.example.model.BuildDiagnostic
import com.example.model.BuildStage
import com.example.model.BuildState
import com.example.model.LogLevel
import com.example.ui.theme.CodeFontFamily
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BuildPipelineBottomSheet(
    buildState: BuildState,
    onDismiss: () -> Unit,
    onInstallApk: (String) -> Unit,
    onShareApk: (String) -> Unit,
    onSaveToDownloads: (String) -> Unit,
    onJumpToDiagnostic: (BuildDiagnostic) -> Unit
) {
    val strings = LocalStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showFullLogDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    when (buildState.stage) {
                        BuildStage.DONE -> Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = "Success",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        BuildStage.FAILED -> Icon(
                            Icons.Rounded.Error,
                            contentDescription = "Failed",
                            tint = MaterialTheme.colorScheme.error
                        )
                        else -> Icon(
                            Icons.Rounded.Terminal,
                            contentDescription = "Building",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = when (buildState.stage) {
                            BuildStage.DONE -> strings.buildSuccess
                            BuildStage.FAILED -> strings.buildFailed
                            else -> strings.buildPipeline
                        },
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            // 5-stage pipeline pills
            val stages = listOf(
                BuildStage.PROCESS_RESOURCES to strings.stageResources,
                BuildStage.COMPILE to strings.stageCompile,
                BuildStage.DEX to strings.stageDex,
                BuildStage.PACKAGE to strings.stagePackage,
                BuildStage.SIGN to strings.stageSign
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                stages.forEach { (st, label) ->
                    val completed = buildState.stage == BuildStage.DONE ||
                        (buildState.stage != BuildStage.FAILED && buildState.stage.stepIndex > st.stepIndex)
                    val active = buildState.isBuilding && buildState.stage == st
                    val bg = when {
                        completed -> MaterialTheme.colorScheme.secondaryContainer
                        active -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    val fg = when {
                        completed -> MaterialTheme.colorScheme.onSecondaryContainer
                        active -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(bg)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(fg)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(label, style = MaterialTheme.typography.labelMedium, color = fg)
                    }
                }
            }

            LinearProgressIndicator(
                progress = { buildState.progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (buildState.stage == BuildStage.FAILED) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary
            )

            // Diagnostics with clickable line numbers
            val errors = buildState.diagnostics.filter { it.isError }
            if (errors.isNotEmpty()) {
                Text(
                    text = strings.diagnosticsHeader,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.error
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    errors.take(5).forEach { diag ->
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpToDiagnostic(diag) }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${diag.fileName}:${diag.line}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = diag.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Live Build Console Log
            Surface(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 230.dp)
            ) {
                LazyColumn(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(buildState.logs) { entry ->
                        val color = when (entry.level) {
                            LogLevel.ERROR -> MaterialTheme.colorScheme.error
                            LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
                            LogLevel.SUCCESS -> MaterialTheme.colorScheme.secondary
                            LogLevel.STAGE -> MaterialTheme.colorScheme.primary
                            LogLevel.INFO -> MaterialTheme.colorScheme.onBackground
                        }
                        Text(
                            text = "[${entry.timestamp}] ${entry.message}",
                            fontFamily = CodeFontFamily,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = color
                        )
                    }
                }
            }

            // Post-Build Action Buttons
            val result = buildState.result
            if (result != null) {
                if (result.success && result.apkPath != null) {
                    val sizeKb = String.format(Locale.US, "%.1f KB", result.apkSizeBytes / 1024.0)
                    Text(
                        text = "${result.appName} v${result.versionName} (${result.buildMode.name}) • $sizeKb • ${result.durationMillis}ms",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onInstallApk(result.apkPath) },
                            modifier = Modifier.testTag("build_install_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            )
                        ) {
                            Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.installApk)
                        }
                        FilledTonalButton(
                            onClick = { onShareApk(result.apkPath) },
                            modifier = Modifier.testTag("build_share_button")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.shareApk)
                        }
                        OutlinedButton(
                            onClick = { onSaveToDownloads(result.apkPath) },
                            modifier = Modifier.testTag("build_downloads_button")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.saveToDownloads)
                        }
                        TextButton(
                            onClick = { showFullLogDialog = true },
                            modifier = Modifier.testTag("build_log_button")
                        ) {
                            Text(strings.openBuildLog)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = result.errorSummary ?: "Build failed",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { showFullLogDialog = true }) {
                            Text(strings.openBuildLog)
                        }
                    }
                }
            }
        }
    }

    if (showFullLogDialog && buildState.result != null) {
        AlertDialog(
            onDismissRequest = { showFullLogDialog = false },
            title = { Text(strings.openBuildLog) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    item {
                        Text(
                            text = buildState.result.fullLog,
                            fontFamily = CodeFontFamily,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFullLogDialog = false }) {
                    Text(strings.confirm)
                }
            }
        )
    }
}

@Composable
fun InstallPermissionRationaleDialog(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Allow App Installs") },
        text = {
            Text(
                "Android requires permission to install APKs built by ACS Studio. " +
                    "Tap 'Open Settings' to enable 'Install unknown apps' for ACS Studio, then tap Install again."
            )
        },
        confirmButton = {
            Button(onClick = onOpenSettings) {
                Text("Open Settings")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
