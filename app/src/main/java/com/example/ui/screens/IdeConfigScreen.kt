package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.localization.LocalStrings
import com.example.model.IdeSettings
import com.example.model.KeystoreInfo
import com.example.ui.theme.CodeFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdeConfigScreen(
    settings: IdeSettings,
    keystores: List<KeystoreInfo>,
    onBack: () -> Unit,
    onSavePathsAndUrl: (sdk: String, jdk: String, remoteUrl: String) -> Unit,
    onSelectKeystoreAlias: (String) -> Unit,
    onRegenerateDebugKeystore: () -> Unit,
    onCreateCustomKeystore: (alias: String, cn: String, org: String, pass: String) -> Unit
) {
    val strings = LocalStrings.current
    var sdkPath by remember(settings.sdkPath) { mutableStateOf(settings.sdkPath) }
    var jdkPath by remember(settings.jdkPath) { mutableStateOf(settings.jdkPath) }
    var remoteUrl by remember(settings.remoteBuildUrl) { mutableStateOf(settings.remoteBuildUrl) }

    var showCreateKeystore by remember { mutableStateOf(false) }
    var ksAlias by remember { mutableStateOf("") }
    var ksCn by remember { mutableStateOf("Developer") }
    var ksOrg by remember { mutableStateOf("ACS Studio") }
    var ksPass by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.ideConfigurations.substringBefore(" •")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.back)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Toolchain & Remote Build Fallback", style = MaterialTheme.typography.titleMedium)

                    OutlinedTextField(
                        value = sdkPath,
                        onValueChange = { sdkPath = it },
                        label = { Text(strings.sdkPathLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = jdkPath,
                        onValueChange = { jdkPath = it },
                        label = { Text(strings.jdkPathLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = remoteUrl,
                        onValueChange = { remoteUrl = it },
                        label = { Text(strings.remoteBuildUrlLabel) },
                        placeholder = { Text(strings.remoteBuildUrlHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("remote_build_url_input")
                    )

                    Text(
                        text = "Web / HTML-to-APK builds work 100% offline on-device. When building native Gradle/Java/Kotlin/Node projects, ACS sends the zipped project to this Remote Build API URL if configured.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = { onSavePathsAndUrl(sdkPath, jdkPath, remoteUrl) },
                        modifier = Modifier.fillMaxWidth().testTag("save_ide_config_button")
                    ) {
                        Text(strings.save)
                    }
                }
            }

            // Keystore Manager
            Text(strings.keystoreManagerTitle, style = MaterialTheme.typography.titleMedium)

            keystores.forEach { ks ->
                val active = settings.activeKeystoreAlias == ks.alias
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectKeystoreAlias(ks.alias) },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(
                        width = if (active) 1.5.dp else 1.dp,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(ks.alias, style = MaterialTheme.typography.titleSmall)
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = if (active) "ACTIVE" else if (ks.isDebugKeystore) "DEBUG" else "RELEASE",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(ks.subjectDn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "SHA-256: ${ks.sha256Fingerprint.take(44)}...",
                            fontFamily = CodeFontFamily,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onRegenerateDebugKeystore,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.generateDebugKeystore, maxLines = 1)
                }
                FilledTonalButton(
                    onClick = { showCreateKeystore = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(strings.createCustomKeystore, maxLines = 1)
                }
            }
        }
    }

    if (showCreateKeystore) {
        AlertDialog(
            onDismissRequest = { showCreateKeystore = false },
            title = { Text(strings.createCustomKeystore) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = ksAlias, onValueChange = { ksAlias = it }, label = { Text("Alias (e.g. release_key)") }, singleLine = true)
                    OutlinedTextField(value = ksCn, onValueChange = { ksCn = it }, label = { Text("Common Name (CN)") }, singleLine = true)
                    OutlinedTextField(value = ksOrg, onValueChange = { ksOrg = it }, label = { Text("Organization (O)") }, singleLine = true)
                    OutlinedTextField(
                        value = ksPass,
                        onValueChange = { ksPass = it },
                        label = { Text("Password (min 6 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCreateCustomKeystore(ksAlias, ksCn, ksOrg, ksPass)
                    showCreateKeystore = false
                }) { Text(strings.create) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateKeystore = false }) { Text(strings.cancel) }
            }
        )
    }
}
