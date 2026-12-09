package com.example.template

import com.example.data.repository.ProjectWorkspaceRepository
import com.example.model.IdeProject
import com.example.model.ProjectTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class TemplateManager(private val workspaceRepository: ProjectWorkspaceRepository) {

    suspend fun createProjectFromTemplate(
        projectName: String,
        packageName: String,
        template: ProjectTemplate,
        versionName: String = "1.0",
        versionCode: Int = 1
    ): Result<IdeProject> = withContext(Dispatchers.IO) {
        runCatching {
            val safeDirName = projectName.trim()
                .replace(Regex("[^a-zA-Z0-9_\\- ]"), "")
                .ifEmpty { "MyAndroidApp" }
            var projectDir = File(workspaceRepository.projectsRoot, safeDirName)
            var counter = 2
            while (projectDir.exists()) {
                projectDir = File(workspaceRepository.projectsRoot, "${safeDirName}_$counter")
                counter++
            }
            projectDir.mkdirs()

            val cleanPkg = packageName.trim()
                .lowercase()
                .replace(Regex("[^a-z0-9.]"), "")
                .ifEmpty { "com.acs.myapp" }
            val pkgPath = cleanPkg.replace('.', '/')

            when (template) {
                ProjectTemplate.EMPTY_ACTIVITY -> writeEmptyActivityTemplate(projectDir, safeDirName, cleanPkg, pkgPath, versionName, versionCode)
                ProjectTemplate.WEBVIEW_APP -> writeWebViewTemplate(projectDir, safeDirName, cleanPkg, versionName, versionCode)
                ProjectTemplate.JAVA_APP -> writeJavaAppTemplate(projectDir, safeDirName, cleanPkg, pkgPath, versionName, versionCode)
                ProjectTemplate.KOTLIN_APP -> writeKotlinAppTemplate(projectDir, safeDirName, cleanPkg, pkgPath, versionName, versionCode)
            }

            workspaceRepository.saveProjectMetadata(
                projectDir = projectDir,
                packageName = cleanPkg,
                versionName = versionName,
                versionCode = versionCode,
                templateId = template.id
            )
            workspaceRepository.inspectProjectDirectory(projectDir)
        }
    }

    private fun writeEmptyActivityTemplate(
        root: File,
        appName: String,
        pkg: String,
        pkgPath: String,
        versionName: String,
        versionCode: Int
    ) {
        write(root, "settings.gradle.kts", """
            rootProject.name = "$appName"
            include(":app")
        """.trimIndent())

        write(root, "app/build.gradle.kts", """
            plugins {
                id("com.android.application")
                id("org.jetbrains.kotlin.android")
                id("org.jetbrains.kotlin.plugin.compose")
            }

            android {
                namespace = "$pkg"
                compileSdk = 36

                defaultConfig {
                    applicationId = "$pkg"
                    minSdk = 24
                    targetSdk = 36
                    versionCode = $versionCode
                    versionName = "$versionName"
                }

                buildFeatures {
                    compose = true
                }
            }
        """.trimIndent())

        write(root, "app/src/main/AndroidManifest.xml", """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="$pkg">
                <application
                    android:allowBackup="true"
                    android:label="@string/app_name">
                    <activity
                        android:name=".MainActivity"
                        android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
        """.trimIndent())

        write(root, "app/src/main/res/values/strings.xml", """
            <resources>
                <string name="app_name">$appName</string>
            </resources>
        """.trimIndent())

        write(root, "app/src/main/java/$pkgPath/MainActivity.kt", """
            package $pkg

            import android.os.Bundle
            import androidx.activity.ComponentActivity
            import androidx.activity.compose.setContent
            import androidx.compose.foundation.layout.*
            import androidx.compose.material3.*
            import androidx.compose.runtime.*
            import androidx.compose.ui.Alignment
            import androidx.compose.ui.Modifier
            import androidx.compose.ui.unit.dp

            class MainActivity : ComponentActivity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    setContent {
                        MaterialTheme(colorScheme = darkColorScheme()) {
                            Surface(modifier = Modifier.fillMaxSize()) {
                                MainScreen(appName = "$appName")
                            }
                        }
                    }
                }
            }

            @Composable
            fun MainScreen(appName: String) {
                var taps by remember { mutableIntStateOf(0) }
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = appName, style = MaterialTheme.typography.headlineMedium)
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = { taps++ }) {
                        Text("Tapped ${'$'}taps times")
                    }
                }
            }
        """.trimIndent())
    }

    private fun writeWebViewTemplate(
        root: File,
        appName: String,
        pkg: String,
        versionName: String,
        versionCode: Int
    ) {
        write(root, "acs.config.json", """
            {
              "appName": "$appName",
              "packageName": "$pkg",
              "versionName": "$versionName",
              "versionCode": $versionCode,
              "entryHtml": "index.html",
              "enableJavaScript": true
            }
        """.trimIndent())

        write(root, "index.html", """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>$appName</title>
              <link rel="stylesheet" href="styles.css" />
            </head>
            <body>
              <main class="card">
                <span class="badge">ACS WebView App</span>
                <h1>$appName</h1>
                <p>Built on mobile with Android Code Studio.</p>
                <button id="counterBtn" onclick="increment()">Tap Counter: 0</button>
              </main>
              <script src="app.js"></script>
            </body>
            </html>
        """.trimIndent())

        write(root, "styles.css", """
            * { box-sizing: border-box; }
            body {
              margin: 0;
              min-height: 100vh;
              display: flex;
              align-items: center;
              justify-content: center;
              font-family: system-ui, -apple-system, sans-serif;
              background: linear-gradient(145deg, #0d1117, #132135);
              color: #e6edf3;
              padding: 20px;
            }
            .card {
              width: 100%;
              max-width: 420px;
              background: rgba(255, 255, 255, 0.05);
              border: 1px solid rgba(34, 211, 238, 0.35);
              border-radius: 20px;
              padding: 28px;
              text-align: center;
            }
            .badge {
              display: inline-block;
              padding: 4px 12px;
              border-radius: 999px;
              background: rgba(16, 185, 129, 0.2);
              color: #34d399;
              font-size: 12px;
              font-weight: 600;
            }
            button {
              margin-top: 16px;
              padding: 14px 22px;
              border: none;
              border-radius: 12px;
              background: #22d3ee;
              color: #042630;
              font-weight: 700;
              font-size: 15px;
              cursor: pointer;
            }
        """.trimIndent())

        write(root, "app.js", """
            let count = 0;
            function increment() {
              count += 1;
              const btn = document.getElementById("counterBtn");
              if (btn) {
                btn.textContent = "Tap Counter: " + count;
              }
            }
        """.trimIndent())
    }

    private fun writeJavaAppTemplate(
        root: File,
        appName: String,
        pkg: String,
        pkgPath: String,
        versionName: String,
        versionCode: Int
    ) {
        write(root, "app/build.gradle.kts", """
            plugins {
                id("com.android.application")
            }

            android {
                namespace = "$pkg"
                compileSdk = 36

                defaultConfig {
                    applicationId = "$pkg"
                    minSdk = 24
                    targetSdk = 36
                    versionCode = $versionCode
                    versionName = "$versionName"
                }
            }
        """.trimIndent())

        write(root, "app/src/main/AndroidManifest.xml", """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="$pkg">
                <application android:label="@string/app_name">
                    <activity
                        android:name=".MainActivity"
                        android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
        """.trimIndent())

        write(root, "app/src/main/res/values/strings.xml", """
            <resources>
                <string name="app_name">$appName</string>
            </resources>
        """.trimIndent())

        write(root, "app/src/main/res/layout/activity_main.xml", """
            <?xml version="1.0" encoding="utf-8"?>
            <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
                android:layout_width="match_parent"
                android:layout_height="match_parent"
                android:gravity="center"
                android:orientation="vertical"
                android:padding="24dp">

                <TextView
                    android:id="@+id/titleText"
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:text="$appName"
                    android:textSize="22sp"
                    android:textStyle="bold" />

                <Button
                    android:id="@+id/actionBtn"
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:layout_marginTop="16dp"
                    android:text="Run Action" />
            </LinearLayout>
        """.trimIndent())

        write(root, "app/src/main/java/$pkgPath/MainActivity.java", """
            package $pkg;

            import android.app.Activity;
            import android.os.Bundle;
            import android.widget.Button;
            import android.widget.TextView;

            public class MainActivity extends Activity {
                private int clicks = 0;

                @Override
                protected void onCreate(Bundle savedInstanceState) {
                    super.onCreate(savedInstanceState);
                    setContentView(R.layout.activity_main);

                    TextView title = findViewById(R.id.titleText);
                    Button button = findViewById(R.id.actionBtn);
                    button.setOnClickListener(v -> {
                        clicks++;
                        title.setText("$appName (" + clicks + ")");
                    });
                }
            }
        """.trimIndent())
    }

    private fun writeKotlinAppTemplate(
        root: File,
        appName: String,
        pkg: String,
        pkgPath: String,
        versionName: String,
        versionCode: Int
    ) {
        write(root, "app/build.gradle.kts", """
            plugins {
                id("com.android.application")
                id("org.jetbrains.kotlin.android")
            }

            android {
                namespace = "$pkg"
                compileSdk = 36

                defaultConfig {
                    applicationId = "$pkg"
                    minSdk = 24
                    targetSdk = 36
                    versionCode = $versionCode
                    versionName = "$versionName"
                }
            }
        """.trimIndent())

        write(root, "app/src/main/AndroidManifest.xml", """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="$pkg">
                <application android:label="@string/app_name">
                    <activity
                        android:name=".MainActivity"
                        android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
        """.trimIndent())

        write(root, "app/src/main/res/values/strings.xml", """
            <resources>
                <string name="app_name">$appName</string>
            </resources>
        """.trimIndent())

        write(root, "app/src/main/java/$pkgPath/MainActivity.kt", """
            package $pkg

            import android.app.Activity
            import android.os.Bundle
            import android.widget.LinearLayout
            import android.widget.TextView

            class MainActivity : Activity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    val layout = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(48, 48, 48, 48)
                    }
                    val label = TextView(this).apply {
                        text = "Hello from $appName (Kotlin)"
                        textSize = 20f
                    }
                    layout.addView(label)
                    setContentView(layout)
                }
            }
        """.trimIndent())
    }

    private fun write(root: File, relPath: String, content: String) {
        val file = File(root, relPath)
        file.parentFile?.mkdirs()
        file.writeText(content)
    }
}
