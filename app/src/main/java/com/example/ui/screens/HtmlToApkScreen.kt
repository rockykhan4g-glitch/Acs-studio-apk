package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.repository.ProjectWorkspaceRepository
import com.example.editor.SyntaxVisualTransformation
import com.example.localization.LocalStrings
import com.example.model.HtmlToApkRequest
import com.example.ui.theme.CodeFontFamily
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HtmlToApkScreen(
    isDarkTheme: Boolean,
    onLoadHtmlUri: suspend (Uri) -> Result<Pair<String, String>>,
    onShowError: (String) -> Unit,
    onBack: () -> Unit,
    onBuildHtmlApk: (HtmlToApkRequest) -> Unit
) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()

    var appName by remember { mutableStateOf("My Web App") }
    var packageName by remember { mutableStateOf("com.acs.mywebapp") }
    var packageEdited by remember { mutableStateOf(false) }
    var versionName by remember { mutableStateOf("1.0") }
    var versionCodeText by remember { mutableStateOf("1") }
    var pickedFileName by remember { mutableStateOf<String?>(null) }
    var iconUri by remember { mutableStateOf<Uri?>(null) }
    var selectedAccentHex by remember { mutableStateOf("#22D3EE") }
    var enableJs by remember { mutableStateOf(true) }
    var enableDom by remember { mutableStateOf(true) }
    var fullscreen by remember { mutableStateOf(false) }

    var htmlCode by remember {
        mutableStateOf(
            """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>My Web App</title>
              <style>
                body { font-family: sans-serif; background: #0d1117; color: #e6edf3; padding: 24px; text-align: center; }
                button { background: #22d3ee; color: #042630; border: 0; padding: 12px 20px; border-radius: 10px; font-weight: bold; }
              </style>
            </head>
            <body>
              <h1>Hello from HTML to APK</h1>
              <p>Built on phone with ACS Studio.</p>
              <button onclick="alert('Running inside Android WebView!')">Test JS</button>
            </body>
            </html>
            """.trimIndent()
        )
    }

    val htmlFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                onLoadHtmlUri(uri).onSuccess { (name, text) ->
                    pickedFileName = name
                    htmlCode = text
                    val cleanBase = name.substringBeforeLast('.').ifBlank { "WebApp" }
                    appName = cleanBase
                    if (!packageEdited) {
                        packageName = "com.acs.${ProjectWorkspaceRepository.sanitizePackageSegment(cleanBase)}"
                    }
                }.onFailure { err ->
                    onShowError(err.message ?: "Unable to load HTML file")
                }
            }
        }
    }

    val iconPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) iconUri = uri
    }

    val accentSwatches = listOf("#22D3EE", "#10B981", "#A78BFA", "#F59E0B", "#FB7185")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.htmlToApk.substringBefore(" •")) },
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Source HTML Picker + Icon Picker Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = { htmlFilePicker.launch(arrayOf("text/html", "text/plain", "*/*")) },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("html_pick_file_button")
                ) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(pickedFileName ?: strings.pickHtmlFile, maxLines = 1)
                }

                FilledTonalButton(
                    onClick = {
                        iconPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.height(48.dp).testTag("html_pick_icon_button")
                ) {
                    if (iconUri != null) {
                        AsyncImage(
                            model = iconUri,
                            contentDescription = strings.pickAppIcon,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(22.dp).clip(CircleShape)
                        )
                    } else {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(strings.pickAppIcon)
                }
            }

            // Default generated icon accent color swatches when no photo selected
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Icon Accent:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                accentSwatches.forEach { hex ->
                    val swatchColor = Color(android.graphics.Color.parseColor(hex))
                    val selected = selectedAccentHex == hex
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(
                                width = if (selected) 2.5.dp else 0.dp,
                                color = if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { selectedAccentHex = hex }
                    )
                }
            }

            OutlinedTextField(
                value = appName,
                onValueChange = {
                    appName = it
                    if (!packageEdited) {
                        packageName = "com.acs.${ProjectWorkspaceRepository.sanitizePackageSegment(it)}"
                    }
                },
                label = { Text(strings.appNameLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("html_app_name_input")
            )

            OutlinedTextField(
                value = packageName,
                onValueChange = {
                    packageName = it
                    packageEdited = true
                },
                label = { Text(strings.packageNameLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("html_package_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = versionName,
                    onValueChange = { versionName = it },
                    label = { Text(strings.versionNameLabel) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = versionCodeText,
                    onValueChange = { v -> versionCodeText = v.filter { it.isDigit() } },
                    label = { Text(strings.versionCodeLabel) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            // WebView Settings
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("JavaScript Enabled", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = enableJs, onCheckedChange = { enableJs = it })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("DOM Storage / LocalStorage", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = enableDom, onCheckedChange = { enableDom = it })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Fullscreen Mode", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = fullscreen, onCheckedChange = { fullscreen = it })
                    }
                }
            }

            // Inline HTML Editor with syntax highlighting
            OutlinedTextField(
                value = htmlCode,
                onValueChange = { htmlCode = it },
                label = { Text(strings.pasteHtmlCode) },
                visualTransformation = remember(isDarkTheme) {
                    SyntaxVisualTransformation("html", isDarkTheme)
                },
                textStyle = TextStyle(fontFamily = CodeFontFamily, fontSize = 12.sp, lineHeight = 18.sp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .testTag("html_code_input")
            )

            Button(
                onClick = {
                    onBuildHtmlApk(
                        HtmlToApkRequest(
                            appName = appName,
                            packageName = packageName,
                            versionName = versionName.ifBlank { "1.0" },
                            versionCode = versionCodeText.toIntOrNull() ?: 1,
                            htmlContent = htmlCode,
                            iconUriString = iconUri?.toString(),
                            accentHex = selectedAccentHex,
                            enableJavaScript = enableJs,
                            enableDomStorage = enableDom,
                            fullscreen = fullscreen
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("html_build_apk_button")
            ) {
                Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.buildApk)
            }
        }
    }
}
