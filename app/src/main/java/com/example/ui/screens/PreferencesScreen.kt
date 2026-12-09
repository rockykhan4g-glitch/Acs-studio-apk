package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.localization.LocalStrings
import com.example.model.AppLanguage
import com.example.model.BuildMode
import com.example.model.IdeSettings
import com.example.model.ThemeMode
import com.example.ui.theme.CodeFontFamily
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PreferencesScreen(
    settings: IdeSettings,
    onBack: () -> Unit,
    onSetTheme: (ThemeMode) -> Unit,
    onSetFontSize: (Int) -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetBuildMode: (BuildMode) -> Unit,
    onSetAutoIndent: (Boolean) -> Unit,
    onSetWordWrap: (Boolean) -> Unit
) {
    val strings = LocalStrings.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.preferences.substringBefore(" •")) },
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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.themeLabel, style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onSetTheme(mode) },
                                label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.languageLabel, style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.language == AppLanguage.ENGLISH,
                            onClick = { onSetLanguage(AppLanguage.ENGLISH) },
                            label = { Text("English") }
                        )
                        FilterChip(
                            selected = settings.language == AppLanguage.BANGLA,
                            onClick = { onSetLanguage(AppLanguage.BANGLA) },
                            label = { Text("বাংলা") }
                        )
                        FilterChip(
                            selected = settings.language == AppLanguage.BILINGUAL,
                            onClick = { onSetLanguage(AppLanguage.BILINGUAL) },
                            label = { Text("English + বাংলা") }
                        )
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.buildModeLabel, style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BuildMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.buildMode == mode,
                                onClick = { onSetBuildMode(mode) },
                                label = { Text(mode.name) }
                            )
                        }
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${strings.fontSizeLabel}: ${settings.editorFontSizeSp} sp",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Slider(
                        value = settings.editorFontSizeSp.toFloat(),
                        onValueChange = { onSetFontSize(it.roundToInt()) },
                        valueRange = 10f..22f,
                        steps = 11
                    )
                    Text(
                        text = "fun buildApk() = println(\"ACS Studio\")",
                        fontFamily = CodeFontFamily,
                        fontSize = settings.editorFontSizeSp.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(strings.autoIndentLabel, style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = settings.autoIndent, onCheckedChange = onSetAutoIndent)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(strings.wordWrapLabel, style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = settings.wordWrap, onCheckedChange = onSetWordWrap)
                    }
                }
            }
        }
    }
}
