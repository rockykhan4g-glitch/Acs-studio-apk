package com.example.terminal

import android.content.Context
import android.webkit.WebView
import com.example.zip.GitArchiveCloner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.resume

data class TerminalCommandOutcome(
    val outputLines: List<String>,
    val isError: Boolean = false,
    val isSuccess: Boolean = false,
    val clearScreen: Boolean = false,
    val triggerBuildProjectDir: File? = null
)

class TerminalEngine(
    private val context: Context,
    private val projectsRoot: File,
    private val gitCloner: GitArchiveCloner
) {
    var currentDir: File = projectsRoot
        private set

    fun setWorkingDirectory(dir: File) {
        if (dir.exists() && dir.isDirectory) {
            currentDir = dir
        }
    }

    fun displayPromptPath(): String {
        val rootPath = projectsRoot.absolutePath
        val currPath = currentDir.absolutePath
        return when {
            currPath == rootPath -> "~/projects"
            currPath.startsWith(rootPath) -> "~/projects" + currPath.removePrefix(rootPath)
            else -> currPath
        }
    }

    suspend fun execute(rawCommand: String): TerminalCommandOutcome {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return TerminalCommandOutcome(emptyList())

        val tokens = tokenize(trimmed)
        if (tokens.isEmpty()) return TerminalCommandOutcome(emptyList())
        val cmd = tokens.first().lowercase()
        val args = tokens.drop(1)

        return when (cmd) {
            "clear", "cls" -> TerminalCommandOutcome(emptyList(), clearScreen = true)
            "help" -> TerminalCommandOutcome(
                listOf(
                    "ACS Mobile Terminal — Supported Commands:",
                    "  ls [-la]          List files and directories",
                    "  cd <dir>          Change working directory",
                    "  pwd               Print current directory",
                    "  cat <file>        Display file contents",
                    "  mkdir <dir>       Create directory",
                    "  touch <file>      Create empty file",
                    "  rm <path>         Delete file or directory",
                    "  echo <text>       Print text (supports > file)",
                    "  git clone <url>   Clone GitHub/GitLab repo via HTTPS",
                    "  git status|branch Inspect workspace repo state",
                    "  node [-e|file.js] Evaluate JavaScript in V8/WebView",
                    "  npm list|run|init Inspect or run package.json scripts",
                    "  acs build         Build APK for current project",
                    "  clear             Clear terminal output"
                ),
                isSuccess = true
            )
            "pwd" -> TerminalCommandOutcome(listOf(currentDir.absolutePath))
            "ls" -> handleLs(args)
            "cd" -> handleCd(args)
            "cat" -> handleCat(args)
            "mkdir" -> handleMkdir(args)
            "touch" -> handleTouch(args)
            "rm" -> handleRm(args)
            "echo" -> handleEcho(args)
            "git" -> handleGit(args)
            "node" -> handleNode(args)
            "npm" -> handleNpm(args)
            "acs" -> handleAcs(args)
            else -> TerminalCommandOutcome(
                listOf("sh: $cmd: command not found. Type 'help' for available commands."),
                isError = true
            )
        }
    }

    private suspend fun handleLs(args: List<String>): TerminalCommandOutcome = withContext(Dispatchers.IO) {
        val showHidden = args.any { it.contains("a") }
        val longFmt = args.any { it.contains("l") }
        val targetArg = args.firstOrNull { !it.startsWith("-") }
        val dir = if (targetArg == null) currentDir else resolvePath(targetArg)

        if (!dir.exists() || !dir.isDirectory) {
            return@withContext TerminalCommandOutcome(
                listOf("ls: cannot access '${targetArg ?: "."}': No such directory"),
                isError = true
            )
        }

        val children = dir.listFiles()
            ?.filter { showHidden || !it.name.startsWith(".") }
            ?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
            ?: emptyList()

        if (children.isEmpty()) {
            return@withContext TerminalCommandOutcome(listOf("(empty directory)"))
        }

        val lines = children.map { f ->
            if (longFmt) {
                val typeChar = if (f.isDirectory) "d" else "-"
                val size = if (f.isDirectory) "<DIR>" else "${f.length()} B"
                "${typeChar}rw-r--r--  ${size.padStart(8)}  ${f.name}${if (f.isDirectory) "/" else ""}"
            } else {
                if (f.isDirectory) "${f.name}/" else f.name
            }
        }
        TerminalCommandOutcome(lines)
    }

    private fun handleCd(args: List<String>): TerminalCommandOutcome {
        val target = args.firstOrNull()
        if (target == null || target == "~") {
            currentDir = projectsRoot
            return TerminalCommandOutcome(emptyList())
        }
        val resolved = resolvePath(target)
        if (!resolved.exists() || !resolved.isDirectory) {
            return TerminalCommandOutcome(listOf("cd: $target: No such directory"), isError = true)
        }
        // Keep inside app filesDir sandbox safely
        if (!resolved.canonicalPath.startsWith(projectsRoot.parentFile?.canonicalPath ?: projectsRoot.canonicalPath)) {
            currentDir = projectsRoot
            return TerminalCommandOutcome(listOf("cd: sandboxed to workspace root"), isError = true)
        }
        currentDir = resolved.canonicalFile
        return TerminalCommandOutcome(emptyList())
    }

    private suspend fun handleCat(args: List<String>): TerminalCommandOutcome = withContext(Dispatchers.IO) {
        val path = args.firstOrNull()
            ?: return@withContext TerminalCommandOutcome(listOf("usage: cat <filename>"), isError = true)
        val file = resolvePath(path)
        if (!file.exists() || !file.isFile) {
            return@withContext TerminalCommandOutcome(listOf("cat: $path: No such file"), isError = true)
        }
        val lines = runCatching { file.readLines().take(200) }.getOrElse {
            return@withContext TerminalCommandOutcome(listOf("cat: unable to read binary/protected file"), isError = true)
        }
        TerminalCommandOutcome(lines)
    }

    private suspend fun handleMkdir(args: List<String>): TerminalCommandOutcome = withContext(Dispatchers.IO) {
        val name = args.firstOrNull { !it.startsWith("-") }
            ?: return@withContext TerminalCommandOutcome(listOf("usage: mkdir <dir>"), isError = true)
        val dir = resolvePath(name)
        if (dir.exists()) {
            TerminalCommandOutcome(listOf("mkdir: cannot create '$name': File exists"), isError = true)
        } else if (dir.mkdirs()) {
            TerminalCommandOutcome(listOf("Created directory $name"), isSuccess = true)
        } else {
            TerminalCommandOutcome(listOf("mkdir: failed to create $name"), isError = true)
        }
    }

    private suspend fun handleTouch(args: List<String>): TerminalCommandOutcome = withContext(Dispatchers.IO) {
        val name = args.firstOrNull()
            ?: return@withContext TerminalCommandOutcome(listOf("usage: touch <file>"), isError = true)
        val file = resolvePath(name)
        file.parentFile?.mkdirs()
        if (file.exists()) {
            file.setLastModified(System.currentTimeMillis())
            TerminalCommandOutcome(emptyList())
        } else {
            file.createNewFile()
            TerminalCommandOutcome(listOf("Created $name"), isSuccess = true)
        }
    }

    private suspend fun handleRm(args: List<String>): TerminalCommandOutcome = withContext(Dispatchers.IO) {
        val target = args.firstOrNull { !it.startsWith("-") }
            ?: return@withContext TerminalCommandOutcome(listOf("usage: rm [-r] <target>"), isError = true)
        val file = resolvePath(target)
        if (!file.exists()) {
            return@withContext TerminalCommandOutcome(listOf("rm: cannot remove '$target': No such file"), isError = true)
        }
        if (file.canonicalPath == projectsRoot.canonicalPath) {
            return@withContext TerminalCommandOutcome(listOf("rm: cannot remove workspace root"), isError = true)
        }
        val deleted = file.deleteRecursively()
        if (deleted) TerminalCommandOutcome(listOf("Removed $target"), isSuccess = true)
        else TerminalCommandOutcome(listOf("rm: failed to remove $target"), isError = true)
    }

    private suspend fun handleEcho(args: List<String>): TerminalCommandOutcome = withContext(Dispatchers.IO) {
        val redirectIdx = args.indexOf(">")
        if (redirectIdx >= 0 && redirectIdx + 1 < args.size) {
            val content = args.take(redirectIdx).joinToString(" ")
            val file = resolvePath(args[redirectIdx + 1])
            file.parentFile?.mkdirs()
            file.writeText(content + "\n")
            TerminalCommandOutcome(listOf("Wrote ${content.length} chars to ${file.name}"), isSuccess = true)
        } else {
            TerminalCommandOutcome(listOf(args.joinToString(" ")))
        }
    }

    private suspend fun handleGit(args: List<String>): TerminalCommandOutcome {
        val sub = args.firstOrNull()?.lowercase() ?: return TerminalCommandOutcome(
            listOf("usage: git <clone|status|init|branch|log>"),
            isError = true
        )
        return when (sub) {
            "clone" -> {
                val url = args.getOrNull(1)
                    ?: return TerminalCommandOutcome(listOf("usage: git clone <https-url> [branch]"), isError = true)
                val branch = args.getOrNull(2)
                val res = gitCloner.cloneRepository(url, branch, projectsRoot)
                res.fold(
                    onSuccess = { inspection ->
                        currentDir = File(inspection.extractedPath)
                        TerminalCommandOutcome(
                            listOf(
                                "Cloned '${inspection.projectName}' (${inspection.fileCount} files)",
                                "Detected project type: ${inspection.detectedType}",
                                "Working directory switched to ~/projects/${inspection.projectName}"
                            ),
                            isSuccess = true
                        )
                    },
                    onFailure = { err ->
                        TerminalCommandOutcome(
                            listOf("fatal: unable to clone '$url': ${err.message ?: "network error"}"),
                            isError = true
                        )
                    }
                )
            }
            "init" -> withContext(Dispatchers.IO) {
                File(currentDir, ".git").mkdirs()
                TerminalCommandOutcome(listOf("Initialized empty Git repository in ${displayPromptPath()}/.git/"), isSuccess = true)
            }
            "branch" -> TerminalCommandOutcome(listOf("* main"))
            "status" -> withContext(Dispatchers.IO) {
                val count = currentDir.walkTopDown().filter { it.isFile && !it.name.startsWith(".") }.count()
                TerminalCommandOutcome(
                    listOf(
                        "On branch main",
                        "Workspace: ${displayPromptPath()} ($count tracked/workspace files)",
                        "working tree ready for ACS build"
                    )
                )
            }
            "log" -> TerminalCommandOutcome(
                listOf(
                    "commit acs001 (HEAD -> main)",
                    "Author: ACS Mobile Studio <ide@acs.local>",
                    "    Workspace snapshot"
                )
            )
            else -> TerminalCommandOutcome(listOf("git: '$sub' is not supported. Try clone, status, branch, init, log."), isError = true)
        }
    }

    private suspend fun handleNode(args: List<String>): TerminalCommandOutcome {
        val first = args.firstOrNull() ?: return TerminalCommandOutcome(
            listOf("Node.js runtime bridge v20.x (Android WebView V8 Engine)", "Use: node -v | node -e \"1+2\" | node script.js")
        )
        if (first == "-v" || first == "--version") {
            return TerminalCommandOutcome(listOf("v20.11.0-acs-v8"))
        }
        val scriptSource = if (first == "-e" && args.size > 1) {
            args.drop(1).joinToString(" ")
        } else {
            val file = resolvePath(first)
            if (!file.exists() || !file.isFile) {
                return TerminalCommandOutcome(listOf("Error: Cannot find module '$first'"), isError = true)
            }
            withContext(Dispatchers.IO) { file.readText() }
        }

        val evalResult = evaluateJsInWebView(scriptSource)
        return TerminalCommandOutcome(evalResult.lines(), isError = evalResult.startsWith("ReferenceError") || evalResult.startsWith("SyntaxError") || evalResult.startsWith("Error:"))
    }

    private suspend fun handleNpm(args: List<String>): TerminalCommandOutcome = withContext(Dispatchers.IO) {
        val sub = args.firstOrNull()?.lowercase() ?: "help"
        val pkgFile = File(currentDir, "package.json")
        when (sub) {
            "-v", "--version" -> TerminalCommandOutcome(listOf("10.5.0-acs"))
            "init" -> {
                if (pkgFile.exists()) {
                    TerminalCommandOutcome(listOf("package.json already exists in ${currentDir.name}"))
                } else {
                    val json = JSONObject().apply {
                        put("name", currentDir.name.lowercase().replace(" ", "-"))
                        put("version", "1.0.0")
                        put("main", "index.js")
                        put("scripts", JSONObject().put("start", "node index.js"))
                    }
                    pkgFile.writeText(json.toString(2))
                    TerminalCommandOutcome(listOf("Wrote ${pkgFile.absolutePath}"), isSuccess = true)
                }
            }
            "list", "ls" -> {
                if (!pkgFile.exists()) {
                    TerminalCommandOutcome(listOf("npm ERR! package.json not found in ${displayPromptPath()}"), isError = true)
                } else {
                    val json = JSONObject(pkgFile.readText())
                    val deps = json.optJSONObject("dependencies")
                    val out = mutableListOf("${json.optString("name", currentDir.name)}@${json.optString("version", "1.0.0")}")
                    if (deps != null && deps.length() > 0) {
                        deps.keys().forEach { k -> out.add("├── $k@${deps.optString(k)}") }
                    } else {
                        out.add("└── (no dependencies)")
                    }
                    TerminalCommandOutcome(out)
                }
            }
            "run" -> {
                val scriptName = args.getOrNull(1)
                    ?: return@withContext TerminalCommandOutcome(listOf("usage: npm run <script>"), isError = true)
                if (!pkgFile.exists()) {
                    return@withContext TerminalCommandOutcome(listOf("npm ERR! Missing package.json"), isError = true)
                }
                val scripts = JSONObject(pkgFile.readText()).optJSONObject("scripts")
                val cmdLine = scripts?.optString(scriptName, "") ?: ""
                if (cmdLine.isEmpty()) {
                    TerminalCommandOutcome(listOf("npm ERR! Missing script: \"$scriptName\""), isError = true)
                } else if (cmdLine.startsWith("node ")) {
                    val file = cmdLine.removePrefix("node ").trim()
                    val outcome = handleNode(listOf(file))
                    TerminalCommandOutcome(listOf("> $cmdLine") + outcome.outputLines, isError = outcome.isError)
                } else {
                    TerminalCommandOutcome(listOf("> $cmdLine", "Script inspected. Use 'acs build' to package project as APK."), isSuccess = true)
                }
            }
            else -> TerminalCommandOutcome(listOf("npm commands: -v, init, list, run <script>"))
        }
    }

    private fun handleAcs(args: List<String>): TerminalCommandOutcome {
        val sub = args.firstOrNull()?.lowercase()
        return when (sub) {
            "build" -> {
                if (currentDir == projectsRoot) {
                    TerminalCommandOutcome(
                        listOf("acs: cd into a project folder first (e.g. 'cd MyApp') before running 'acs build'."),
                        isError = true
                    )
                } else {
                    TerminalCommandOutcome(
                        listOf("Starting ACS APK build pipeline for ${currentDir.name}..."),
                        isSuccess = true,
                        triggerBuildProjectDir = currentDir
                    )
                }
            }
            "info" -> TerminalCommandOutcome(
                listOf(
                    "ACS – Android Code Studio CLI",
                    "Workspace: ${projectsRoot.absolutePath}",
                    "Current: ${currentDir.absolutePath}"
                )
            )
            else -> TerminalCommandOutcome(listOf("usage: acs <build|info>"))
        }
    }

    private suspend fun evaluateJsInWebView(jsCode: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val webView = try {
                WebView(context)
            } catch (t: Throwable) {
                if (cont.isActive) cont.resume("Error: WebView runtime unavailable (${t.message ?: "unknown"})")
                return@suspendCancellableCoroutine
            }
            cont.invokeOnCancellation {
                runCatching { webView.destroy() }
            }
            try {
                webView.settings.javaScriptEnabled = true
                val wrapped = """
                    (function() {
                        var __logs = [];
                        var __origLog = console.log;
                        console.log = function() {
                            __logs.push(Array.prototype.slice.call(arguments).join(' '));
                        };
                        try {
                            var __res = eval(${JSONObject.quote(jsCode)});
                            if (__res !== undefined && __logs.length === 0) {
                                __logs.push(String(__res));
                            }
                            return __logs.length > 0 ? __logs.join('\n') : '(executed with no output)';
                        } catch (e) {
                            return e.name + ': ' + e.message;
                        }
                    })();
                """.trimIndent()
                webView.evaluateJavascript(wrapped) { raw ->
                    val cleaned = runCatching {
                        if (raw == null || raw == "null") "(no output)"
                        else JSONObject("{\"v\":$raw}").getString("v")
                    }.getOrDefault(raw ?: "(no output)")
                    runCatching { webView.destroy() }
                    if (cont.isActive) cont.resume(cleaned)
                }
            } catch (t: Throwable) {
                runCatching { webView.destroy() }
                if (cont.isActive) cont.resume("Error: ${t.message ?: "JS execution failed"}")
            }
        }
    }

    private fun resolvePath(input: String): File {
        return if (input.startsWith("/")) File(input) else File(currentDir, input).canonicalFile
    }

    private fun tokenize(cmd: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        for (ch in cmd) {
            when {
                quote != null -> {
                    if (ch == quote) quote = null else current.append(ch)
                }
                ch == '"' || ch == '\'' -> quote = ch
                ch.isWhitespace() -> {
                    if (current.isNotEmpty()) {
                        tokens.add(current.toString())
                        current.setLength(0)
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) tokens.add(current.toString())
        return tokens
    }
}
