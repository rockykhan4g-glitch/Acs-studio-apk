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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.Button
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.repository.ProjectWorkspaceRepository
import com.example.localization.LocalStrings
import com.example.model.ProjectTemplate

private data class TemplateOption(
    val template: ProjectTemplate,
    val title: String,
    val description: String,
    val icon: ImageVector
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateProjectScreen(
    onBack: () -> Unit,
    onCreateProject: (name: String, pkg: String, template: ProjectTemplate, verName: String, verCode: Int) -> Unit
) {
    val strings = LocalStrings.current
    var selectedTemplate by remember { mutableStateOf(ProjectTemplate.WEBVIEW_APP) }
    var projectName by remember { mutableStateOf("MyMobileApp") }
    var packageName by remember { mutableStateOf("com.acs.mymobileapp") }
    var packageEditedManually by remember { mutableStateOf(false) }
    var versionName by remember { mutableStateOf("1.0") }
    var versionCodeText by remember { mutableStateOf("1") }

    val templates = listOf(
        TemplateOption(ProjectTemplate.EMPTY_ACTIVITY, strings.emptyActivity, strings.emptyActivityDesc, Icons.Rounded.Android),
        TemplateOption(ProjectTemplate.WEBVIEW_APP, strings.webViewApp, strings.webViewAppDesc, Icons.Rounded.Language),
        TemplateOption(ProjectTemplate.JAVA_APP, strings.javaApp, strings.javaAppDesc, Icons.Rounded.Coffee),
        TemplateOption(ProjectTemplate.KOTLIN_APP, strings.kotlinApp, strings.kotlinAppDesc, Icons.Rounded.Code)
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.createProject.substringBefore(" •")) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("create_back_button")) {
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
            Text(
                text = strings.selectTemplate,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )

            templates.forEach { option ->
                val isSelected = selectedTemplate == option.template
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("template_${option.template.id}")
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { selectedTemplate = option.template },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = option.icon,
                            contentDescription = option.title,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(option.title, style = MaterialTheme.typography.titleMedium)
                            Text(option.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            OutlinedTextField(
                value = projectName,
                onValueChange = { value ->
                    projectName = value
                    if (!packageEditedManually) {
                        packageName = "com.acs.${ProjectWorkspaceRepository.sanitizePackageSegment(value)}"
                    }
                },
                label = { Text(strings.projectNameLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("create_project_name_input")
            )

            OutlinedTextField(
                value = packageName,
                onValueChange = {
                    packageName = it
                    packageEditedManually = true
                },
                label = { Text(strings.packageNameLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("create_package_name_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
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

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = {
                    onCreateProject(
                        projectName.ifBlank { "MyMobileApp" },
                        packageName.ifBlank { "com.acs.myapp" },
                        selectedTemplate,
                        versionName.ifBlank { "1.0" },
                        versionCodeText.toIntOrNull() ?: 1
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("create_project_submit")
            ) {
                Text(strings.create)
            }
        }
    }
}
