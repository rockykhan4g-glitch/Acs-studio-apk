package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.localization.LocalStrings

private data class DocSection(val title: String, val body: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentationScreen(onBack: () -> Unit) {
    val strings = LocalStrings.current
    var query by remember { mutableStateOf("") }

    val sections = remember {
        listOf(
            DocSection(
                "1. Quick Start • দ্রুত শুরু",
                "Create a project from Empty Activity, WebView App, Java App, or Kotlin App templates, or import any existing .zip / GitHub repository. Edit code with syntax highlighting, line numbers, undo/redo, and tap Run (Play) to package & sign an APK.\n\nবাংলা: টেমপ্লেট থেকে নতুন প্রজেক্ট তৈরি করুন বা Git/ZIP ইমপোর্ট করে কোড এডিট করুন এবং Play বাটনে ট্যাপ করে APK তৈরি করুন।"
            ),
            DocSection(
                "2. HTML to APK • HTML থেকে APK",
                "Select a .html file via Android's Storage Access Framework or paste HTML/CSS/JS directly. Pick a custom app icon via the Photo Picker, configure App Name, Package Name, and Version, then tap Build APK to generate a signed WebView APK offline."
            ),
            DocSection(
                "3. ZIP to APK • ZIP থেকে APK",
                "Pick any .zip containing Web assets, Gradle Android source, Node.js, or Java/Kotlin code. ACS automatically extracts the archive safely, detects the project type, displays the entry point, and starts the 5-stage build pipeline."
            ),
            DocSection(
                "4. Build Pipeline & Remote Fallback • বিল্ড পাইপলাইন",
                "Every build runs through 5 stages: Process Resources -> Compile -> DEX -> Package -> Sign (PKCS#12 RSA-2048). HTML/WebView apps compile 100% offline. For full native Gradle/Kotlin/Java compilation, configure a Remote Build API URL in IDE Configurations."
            ),
            DocSection(
                "5. Terminal Commands • টার্মিনাল কমান্ড",
                "Supported commands: ls, cd, pwd, cat, mkdir, touch, rm, echo, git clone <url>, git status, node -e / node <file.js>, npm list / npm run, and acs build."
            ),
            DocSection(
                "6. Android 11+ Scoped Storage & Permissions",
                "ACS Studio never requires broad storage permissions. File picking uses Android's Storage Access Framework (OpenDocument) and Photo Picker (PickVisualMedia). Built APKs are saved directly to Downloads/ACS_APKs via MediaStore.Downloads."
            )
        )
    }

    val filtered = remember(query, sections) {
        if (query.isBlank()) sections
        else sections.filter {
            it.title.contains(query, ignoreCase = true) || it.body.contains(query, ignoreCase = true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.documentation.substringBefore(" •")) },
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
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(strings.searchPlaceholder) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered) { item ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            Text(item.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
