package com.localrun.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.system.Os
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.localrun.app.ui.ConfigEditorState
import com.localrun.app.ui.LocalRunTab
import com.localrun.app.ui.LocalRunTheme
import com.localrun.app.ui.MainScreen
import com.localrun.app.ui.MainUiCallbacks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Activity utama LocalRun yang menghubungkan UI Jetpack Compose
 * dengan `RunnerForegroundService`, `RustBridge`, SAF file pickers,
 * editor config/.env, backup ZIP, export log, histori hosting,
 * dan persistensi preferensi tema Dark/Light.
 */
class MainActivity : ComponentActivity() {

    private var projects by mutableStateOf<List<LocalProject>>(emptyList())
    private var selectedProjectId by mutableStateOf<String?>(null)
    private var selectedTab by mutableStateOf(LocalRunTab.PROJECTS)
    private var isDarkTheme by mutableStateOf(true)
    private var isImporting by mutableStateOf(false)
    private var isExporting by mutableStateOf(false)
    private var notificationPermissionGranted by mutableStateOf(true)
    private var wakeLockPreference by mutableStateOf(false)
    private var autoRestartPreference by mutableStateOf(false)

    private var configEditorState by mutableStateOf<ConfigEditorState?>(null)
    private var pendingExportProject by mutableStateOf<LocalProject?>(null)
    private var pendingExportLogText by mutableStateOf<String?>(null)

    private val snackbarHostState = SnackbarHostState()
    private var lastSnackbarIsError by mutableStateOf(false)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationPermissionGranted = granted
        if (granted) {
            showToast("Izin notifikasi aktif. Tombol Stop akan muncul saat proses berjalan.", false)
        } else {
            showToast(
                "Izin notifikasi ditolak. Kontrol notifikasi status bar tidak tampil.",
                true
            )
        }
    }

    private val websiteZipPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            importWebsiteZip(uri)
        }
    }

    private val jsFilePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            importSingleJsFile(uri)
        }
    }

    private val waBotZipPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            importWaBotZip(uri)
        }
    }

    private val telegramBotZipPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            importTelegramBotZip(uri)
        }
    }

    private val exportZipLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val project = pendingExportProject
        pendingExportProject = null
        if (uri != null && project != null) {
            exportProjectAsZip(project, uri)
        }
    }

    private val exportLogLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val content = pendingExportLogText
        pendingExportLogText = null
        if (uri != null && content != null) {
            exportLogToUri(content, uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        loadPreferences()
        loadProjectsFromStorage()
        RunnerForegroundService.ensureHistoryLoaded(this)
        notificationPermissionGranted = hasNotificationPermission()
        applySystemBarAppearance(isDarkTheme)
        requestNotificationPermissionIfNeeded()

        lifecycleScope.launch(Dispatchers.IO) {
            ensureNodeAndNpmRuntimeReady()
        }

        val rustVersion = RustBridge.engineVersionSafe()
        val rustLoaded = RustBridge.isLibraryLoaded

        setContent {
            SideEffect {
                applySystemBarAppearance(isDarkTheme)
            }

            LocalRunTheme(darkTheme = isDarkTheme) {
                val runnerState by RunnerForegroundService.state.collectAsState()
                val logs by RunnerForegroundService.logHistory.collectAsState()
                val history by RunnerForegroundService.hostingHistory.collectAsState()
                val currentSelected = projects.firstOrNull { it.id == selectedProjectId }
                val effectiveRunnerState = if (runnerState.webServerRunning || runnerState.botRunning) {
                    runnerState
                } else {
                    runnerState.copy(
                        wakeLockEnabled = wakeLockPreference,
                        autoRestartEnabled = autoRestartPreference
                    )
                }

                MainScreen(
                    projects = projects,
                    selectedProject = currentSelected,
                    hostingHistory = history,
                    runnerState = effectiveRunnerState,
                    logs = logs,
                    isDarkTheme = isDarkTheme,
                    isImporting = isImporting,
                    isExporting = isExporting,
                    configEditorState = configEditorState,
                    snackbarHostState = snackbarHostState,
                    lastSnackbarIsError = lastSnackbarIsError,
                    rustEngineVersion = rustVersion,
                    rustLibraryLoaded = rustLoaded,
                    notificationPermissionGranted = notificationPermissionGranted,
                    onRequestNotificationPermission = ::requestNotificationPermissionManually,
                    selectedTab = selectedTab,
                    onTabChange = { selectedTab = it },
                    callbacks = MainUiCallbacks(
                        onToggleTheme = ::toggleTheme,
                        onImportWebsiteZip = {
                            websiteZipPicker.launch(ZIP_MIME_TYPES)
                        },
                        onImportJsFile = {
                            jsFilePicker.launch(JS_MIME_TYPES)
                        },
                        onImportWaBotZip = {
                            waBotZipPicker.launch(ZIP_MIME_TYPES)
                        },
                        onImportTelegramBotZip = {
                            telegramBotZipPicker.launch(ZIP_MIME_TYPES)
                        },
                        onSelectProject = { project ->
                            selectedProjectId = project.id
                            saveSelectedProjectId(project.id)
                        },
                        onOpenAndRunProject = { project ->
                            selectedProjectId = project.id
                            saveSelectedProjectId(project.id)
                            selectedTab = LocalRunTab.RUNNER
                            startProject(project)
                        },
                        onDeleteProject = ::deleteProject,
                        onOpenConfigEditor = ::openConfigEditor,
                        onSelectConfigFile = ::selectConfigFile,
                        onConfigContentChange = { text ->
                            configEditorState = configEditorState?.copy(content = text)
                        },
                        onSaveConfig = ::saveConfigFile,
                        onDismissConfigEditor = { configEditorState = null },
                        onUpdateProjectPort = ::updateProjectPort,
                        onOpenInBrowser = ::openProjectInBrowser,
                        onCopyProjectUrl = ::copyProjectUrl,
                        onExportProjectZip = { project ->
                            pendingExportProject = project
                            val safeName = sanitizeFileName(project.name).ifBlank { "localrun-project" }
                            exportZipLauncher.launch("$safeName-backup.zip")
                        },
                        onClearHistory = {
                            RunnerForegroundService.clearHostingHistory(this)
                            showToast("Histori hosting dibersihkan.", false)
                        },
                        onStartActive = {
                            val active = projects.firstOrNull { it.id == selectedProjectId }
                            if (active != null) {
                                startProject(active)
                            } else {
                                showToast("Pilih proyek terlebih dahulu.", true)
                            }
                        },
                        onStopActive = {
                            val active = projects.firstOrNull { it.id == selectedProjectId }
                            stopProject(active)
                        },
                        onRestartActive = {
                            val active = projects.firstOrNull { it.id == selectedProjectId }
                            if (active != null) {
                                restartProject(active)
                            } else {
                                showToast("Pilih proyek terlebih dahulu.", true)
                            }
                        },
                        onToggleWakeLock = { enabled ->
                            wakeLockPreference = enabled
                            saveBooleanPref(KEY_WAKELOCK, enabled)
                            val state = RunnerForegroundService.state.value
                            if (state.webServerRunning || state.botRunning) {
                                RunnerForegroundService.setWakeLock(this, enabled)
                            } else {
                                showToast(
                                    if (enabled) "WakeLock aktif saat proses berikutnya berjalan."
                                    else "WakeLock dinonaktifkan.",
                                    false
                                )
                            }
                        },
                        onToggleAutoRestart = { enabled ->
                            autoRestartPreference = enabled
                            saveBooleanPref(KEY_AUTO_RESTART, enabled)
                            val state = RunnerForegroundService.state.value
                            if (state.webServerRunning || state.botRunning || state.autoRestartCountdownSec != null) {
                                RunnerForegroundService.setAutoRestart(this, enabled)
                            }
                            showToast(
                                if (enabled) "Auto-Restart saat crash diaktifkan (jeda 4 detik)."
                                else "Auto-Restart saat crash dinonaktifkan.",
                                false
                            )
                        },
                        onRunNpmInstall = ::runNpmInstall,
                        onSendStdin = { text -> RunnerForegroundService.sendInput(text) },
                        onCopyLogs = { text ->
                            if (text.isNotBlank()) {
                                copyToClipboard("LocalRun Log", text)
                                showToast("Log disalin ke clipboard.", false)
                            }
                        },
                        onExportLogs = { text ->
                            if (text.isBlank()) {
                                showToast("Belum ada log untuk di-export.", true)
                            } else {
                                pendingExportLogText = text
                                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                                exportLogLauncher.launch("localrun-log-$stamp.txt")
                            }
                        },
                        onClearLogs = {
                            RunnerForegroundService.clearLogs()
                            showToast("Live log dibersihkan.", false)
                        }
                    )
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        notificationPermissionGranted = hasNotificationPermission()
    }

    private fun applySystemBarAppearance(dark: Boolean) {
        window.statusBarColor = android.graphics.Color.parseColor(if (dark) "#111210" else "#F4F4F0")
        window.navigationBarColor = android.graphics.Color.parseColor(if (dark) "#1B1C19" else "#FFFFFF")
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    private fun toggleTheme() {
        val next = !isDarkTheme
        isDarkTheme = next
        saveBooleanPref(KEY_DARK_THEME, next)
    }

    private fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission()) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun requestNotificationPermissionManually() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun startProject(project: LocalProject) {
        val enableWakeLock = wakeLockPreference
        val enableAutoRestart = autoRestartPreference
        markProjectLastRun(project.id)

        when (project.kind) {
            ProjectKind.STATIC_WEB -> {
                val canonicalRoot = runCatching { File(project.rootDir).canonicalPath }
                    .getOrDefault(project.rootDir)
                val wasRunning = RunnerForegroundService.state.value.webServerRunning
                if (wasRunning) {
                    RunnerForegroundService.restartWebServer(
                        context = this,
                        rootDir = canonicalRoot,
                        port = project.port,
                        projectId = project.id,
                        projectName = project.name,
                        enableWakeLock = enableWakeLock
                    )
                } else {
                    RunnerForegroundService.startWebServer(
                        context = this,
                        rootDir = canonicalRoot,
                        port = project.port,
                        projectId = project.id,
                        projectName = project.name,
                        enableWakeLock = enableWakeLock
                    )
                }
                RunnerForegroundService.emitLog(
                    RunnerForegroundService.LogSource.SYSTEM,
                    "Memulai web server \"${project.name}\" -> root: $canonicalRoot (port ${project.port})"
                )
            }

            ProjectKind.JS_SCRIPT,
            ProjectKind.WA_BOT,
            ProjectKind.TELEGRAM_BOT -> {
                val binary = when (project.runtime) {
                    RuntimeKind.PYTHON -> locatePythonBinary()
                    RuntimeKind.NODE, RuntimeKind.STATIC -> locateNodeBinary()
                }
                if (binary == null) {
                    val runtimeHint = if (project.runtime == RuntimeKind.PYTHON) {
                        "Binary Python ARM64 belum ditemukan (letakkan libpython.so/python3 di nativeLibraryDir atau files/runtime/bin/python3)."
                    } else {
                        "Binary Node.js ARM64 belum ditemukan (letakkan libnode.so/node di nativeLibraryDir atau files/runtime/bin/node)."
                    }
                    RunnerForegroundService.emitLog(
                        RunnerForegroundService.LogSource.STDERR,
                        runtimeHint
                    )
                    showToast(runtimeHint, true)
                    return
                }

                RunnerForegroundService.startBotProcess(
                    context = this,
                    binaryPath = binary.absolutePath,
                    scriptPath = project.entryFile,
                    workingDir = project.rootDir,
                    projectId = project.id,
                    projectName = project.name,
                    projectKind = project.kind,
                    runtimeKind = project.runtime,
                    port = project.port,
                    enableWakeLock = enableWakeLock,
                    autoRestart = enableAutoRestart,
                    isOneShot = false
                )
            }
        }
    }

    private fun stopProject(project: LocalProject?) {
        if (project == null) {
            RunnerForegroundService.stopAll(this)
            return
        }

        when (project.kind) {
            ProjectKind.STATIC_WEB -> RunnerForegroundService.stopWebServer(this)
            ProjectKind.JS_SCRIPT,
            ProjectKind.WA_BOT,
            ProjectKind.TELEGRAM_BOT -> RunnerForegroundService.stopNodeBot(this)
        }
    }

    private fun restartProject(project: LocalProject) {
        when (project.kind) {
            ProjectKind.STATIC_WEB -> {
                val canonicalRoot = runCatching { File(project.rootDir).canonicalPath }
                    .getOrDefault(project.rootDir)
                markProjectLastRun(project.id)
                RunnerForegroundService.restartWebServer(
                    context = this,
                    rootDir = canonicalRoot,
                    port = project.port,
                    projectId = project.id,
                    projectName = project.name,
                    enableWakeLock = wakeLockPreference
                )
                RunnerForegroundService.emitLog(
                    RunnerForegroundService.LogSource.SYSTEM,
                    "Restart web server \"${project.name}\" -> root: $canonicalRoot (port ${project.port})"
                )
            }

            ProjectKind.JS_SCRIPT,
            ProjectKind.WA_BOT,
            ProjectKind.TELEGRAM_BOT -> {
                lifecycleScope.launch {
                    stopProject(project)
                    delay(500L)
                    startProject(project)
                }
            }
        }
    }

    private fun openProjectInBrowser(project: LocalProject) {
        val url = "http://127.0.0.1:${project.port}"
        val state = RunnerForegroundService.state.value
        val alreadyRunningThis = state.webServerRunning &&
            state.webServerPort == project.port &&
            state.webRootDir != null

        lifecycleScope.launch {
            if (!alreadyRunningThis && project.kind.isWeb) {
                startProject(project)
                delay(400L)
            }
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                showToast("Tidak ada browser tersedia untuk membuka $url", true)
            }
        }
    }

    private fun copyProjectUrl(project: LocalProject) {
        val url = "http://127.0.0.1:${project.port}"
        copyToClipboard("LocalRun URL", url)
        showToast("URL disalin: $url", false)
    }

    private fun copyToClipboard(label: String, text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun updateProjectPort(project: LocalProject, newPort: Int) {
        if (newPort !in 1024..65535) {
            showToast("Port harus antara 1024 dan 65535.", true)
            return
        }
        val updated = projects.map { item ->
            if (item.id == project.id) item.copy(port = newPort) else item
        }
        projects = updated
        saveProjectsToStorage(updated)

        val state = RunnerForegroundService.state.value
        val isRunningWeb = project.kind.isWeb &&
            state.webServerRunning &&
            state.webRootDir != null &&
            runCatching { File(state.webRootDir).canonicalPath == File(project.rootDir).canonicalPath }
                .getOrDefault(false)

        if (isRunningWeb) {
            val updatedProject = project.copy(port = newPort)
            restartProject(updatedProject)
            showToast("Port diubah ke $newPort & server di-restart.", false)
        } else {
            showToast("Port \"${project.name}\" disimpan: $newPort.", false)
        }
    }

    private fun openConfigEditor(project: LocalProject) {
        lifecycleScope.launch {
            val (options, selected, content) = withContext(Dispatchers.IO) {
                val root = File(project.rootDir)
                val candidates = listOf(".env", "config.js", "setting.js", "settings.js", "config.json", "config.py")
                val found = candidates.mapNotNull { name ->
                    val file = File(root, name)
                    if (file.isFile) {
                        ConfigFileOption(fileName = name, absolutePath = file.absolutePath, exists = true)
                    } else {
                        null
                    }
                }.toMutableList()

                if (found.none { it.fileName == ".env" }) {
                    val envFile = File(root, ".env")
                    found.add(
                        0,
                        ConfigFileOption(
                            fileName = ".env",
                            absolutePath = envFile.absolutePath,
                            exists = false
                        )
                    )
                }

                val defaultOption = found.first()
                val text = if (defaultOption.exists) {
                    runCatching { File(defaultOption.absolutePath).readText(Charsets.UTF_8) }.getOrDefault("")
                } else {
                    ""
                }
                Triple(found, defaultOption, text)
            }

            configEditorState = ConfigEditorState(
                project = project,
                options = options,
                selectedOption = selected,
                content = content,
                isLoading = false
            )
        }
    }

    private fun selectConfigFile(option: ConfigFileOption) {
        val current = configEditorState ?: return
        configEditorState = current.copy(selectedOption = option, isLoading = true)

        lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) {
                if (option.exists) {
                    runCatching { File(option.absolutePath).readText(Charsets.UTF_8) }.getOrDefault("")
                } else {
                    ""
                }
            }
            configEditorState = configEditorState?.copy(
                selectedOption = option,
                content = text,
                isLoading = false
            )
        }
    }

    private fun saveConfigFile() {
        val current = configEditorState ?: return
        lifecycleScope.launch {
            val saveResult = withContext(Dispatchers.IO) {
                runCatching {
                    val rootCanonical = File(current.project.rootDir).canonicalFile
                    val targetFile = File(current.selectedOption.absolutePath).canonicalFile
                    val rootPrefix = rootCanonical.path + File.separator
                    if (!targetFile.path.startsWith(rootPrefix) && targetFile != rootCanonical) {
                        throw SecurityException("Path file config berada di luar folder proyek.")
                    }
                    targetFile.parentFile?.mkdirs()
                    targetFile.writeText(current.content, Charsets.UTF_8)
                    targetFile.name
                }
            }
            saveResult.onSuccess { fileName ->
                configEditorState = null
                showToast("$fileName disimpan. Restart proyek untuk menerapkan perubahan.", false)
                RunnerForegroundService.emitLog(
                    RunnerForegroundService.LogSource.SYSTEM,
                    "Config \"$fileName\" pada \"${current.project.name}\" berhasil disimpan."
                )
            }.onFailure { err ->
                showToast("Gagal menyimpan config: ${err.message}", true)
            }
        }
    }

    private fun exportProjectAsZip(project: LocalProject, targetUri: Uri) {
        if (isExporting) return
        isExporting = true

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val sourceDir = File(project.rootDir).canonicalFile
                    if (!sourceDir.isDirectory) {
                        throw IllegalStateException("Folder proyek tidak ditemukan.")
                    }
                    var fileCount = 0
                    contentResolver.openOutputStream(targetUri)?.use { out ->
                        ZipOutputStream(out).use { zos ->
                            sourceDir.walkTopDown()
                                .onEnter { dir -> dir.name != ".git" && dir.name != "__MACOSX" }
                                .filter { it.isFile }
                                .forEach { file ->
                                    val relPath = file.relativeTo(sourceDir).path.replace('\\', '/')
                                    if (relPath.isNotBlank()) {
                                        val entry = ZipEntry(relPath)
                                        zos.putNextEntry(entry)
                                        FileInputStream(file).use { input ->
                                            input.copyTo(zos)
                                        }
                                        zos.closeEntry()
                                        fileCount++
                                    }
                                }
                        }
                    } ?: throw IllegalStateException("Tidak dapat membuka tujuan penyimpanan backup ZIP.")
                    fileCount
                }
            }

            isExporting = false
            result.onSuccess { count ->
                showToast("Backup ZIP selesai ($count file di-export).", false)
            }.onFailure { err ->
                showToast("Gagal export ZIP: ${err.message}", true)
            }
        }
    }

    private fun exportLogToUri(text: String, targetUri: Uri) {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openOutputStream(targetUri)?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: throw IllegalStateException("Tidak dapat menulis file log.")
                }
            }
            result.onSuccess {
                showToast("Log berhasil di-export ke .txt.", false)
            }.onFailure { err ->
                showToast("Gagal export log: ${err.message}", true)
            }
        }
    }

    private fun runNpmInstall(rawCommand: String) {
        val active = projects.firstOrNull { it.id == selectedProjectId }
        if (active == null) {
            showToast("Pilih proyek Node.js terlebih dahulu.", true)
            return
        }

        val parsedArgs = parseNpmInstallArgs(rawCommand.trim())
        if (parsedArgs == null) {
            val msg = "Format perintah: npm install atau npm install <nama-paket>"
            RunnerForegroundService.emitLog(RunnerForegroundService.LogSource.STDERR, msg)
            showToast(msg, true)
            return
        }

        val args = appendSafeNpmInstallFlags(parsedArgs)

        lifecycleScope.launch {
            val (nodeBinary, npmCli) = withContext(Dispatchers.IO) {
                val node = locateNodeBinary()
                var npm = locateNpmCliScript()
                if (npm == null) {
                    ensureNodeAndNpmRuntimeReady()
                    npm = locateNpmCliScript()
                }
                if (node != null && npm != null) {
                    patchPackageJsonForAndroid(active.rootDir, args)
                }
                node to npm
            }

            if (nodeBinary == null || npmCli == null) {
                val msg = if (nodeBinary == null) {
                    "Binary Node.js ARM64 belum ditemukan (letakkan libnode.so/node di nativeLibraryDir atau files/runtime/bin/node)."
                } else {
                    "Runtime npm embedded belum tersedia (butuh npm-cli.js di files/runtime/lib/node_modules/npm/bin/)."
                }
                RunnerForegroundService.emitLog(RunnerForegroundService.LogSource.STDERR, msg)
                showToast(msg, true)
                return@launch
            }

            RunnerForegroundService.emitLog(
                RunnerForegroundService.LogSource.SYSTEM,
                "Menjalankan: npm ${args.joinToString(" ")} di \"${active.name}\" (${nodeBinary.name})"
            )

            RunnerForegroundService.startBotProcess(
                context = this@MainActivity,
                binaryPath = nodeBinary.absolutePath,
                scriptPath = npmCli.absolutePath,
                workingDir = active.rootDir,
                projectId = active.id,
                projectName = "npm install (${active.name})",
                projectKind = active.kind,
                runtimeKind = RuntimeKind.NODE,
                port = active.port,
                args = args,
                enableWakeLock = true,
                autoRestart = false,
                isOneShot = true
            )
        }
    }

    private fun appendSafeNpmInstallFlags(baseArgs: List<String>): List<String> {
        val result = baseArgs.toMutableList()
        if (result.none { it == "--no-audit" || it == "--audit=false" }) {
            result.add("--no-audit")
        }
        if (result.none { it == "--no-fund" || it == "--fund=false" }) {
            result.add("--no-fund")
        }
        if (result.none { it == "--no-update-notifier" || it == "--update-notifier=false" }) {
            result.add("--no-update-notifier")
        }
        return result
    }

    private fun patchPackageJsonForAndroid(projectRootDir: String, npmArgs: List<String>) {
        val rootDir = File(projectRootDir)
        if (!rootDir.isDirectory) return

        val argsMentionBaileys = npmArgs.any { arg ->
            arg.contains("baileys", ignoreCase = true)
        }
        val packageJsonFile = File(rootDir, "package.json")

        if (!packageJsonFile.isFile) {
            if (argsMentionBaileys) {
                runCatching {
                    val minimal = JSONObject().apply {
                        put("name", sanitizeFileName(rootDir.name).lowercase(Locale.US).replace('_', '-'))
                        put("private", true)
                        put(
                            "overrides",
                            JSONObject().apply {
                                put("libsignal", LIBSIGNAL_TARBALL_URL)
                            }
                        )
                    }
                    packageJsonFile.writeText(minimal.toString(2) + "\n", Charsets.UTF_8)
                    RunnerForegroundService.emitLog(
                        RunnerForegroundService.LogSource.SYSTEM,
                        "Auto-patch libsignal ke tarball HTTPS agar tidak butuh git."
                    )
                }.onFailure { err ->
                    RunnerForegroundService.emitLog(
                        RunnerForegroundService.LogSource.STDERR,
                        "Gagal menyiapkan overrides package.json: ${err.message}"
                    )
                }
            }
            return
        }

        val originalText = runCatching { packageJsonFile.readText(Charsets.UTF_8) }.getOrNull() ?: return
        val json = try {
            JSONObject(originalText)
        } catch (err: Exception) {
            RunnerForegroundService.emitLog(
                RunnerForegroundService.LogSource.STDERR,
                "package.json tidak valid sehingga auto-patch dilewati: ${err.message}"
            )
            return
        }

        var modified = false
        var hasBaileysDep = argsMentionBaileys
        val depSections = listOf("dependencies", "devDependencies", "optionalDependencies", "peerDependencies")

        for (sectionName in depSections) {
            val section = json.optJSONObject(sectionName) ?: continue
            val keys = section.keys().asSequence().toList()
            for (depName in keys) {
                if (depName.contains("baileys", ignoreCase = true)) {
                    hasBaileysDep = true
                }
                val spec = section.opt(depName) as? String ?: continue
                if (isGitDependencySpec(spec)) {
                    val tarballUrl = convertGitSpecToGithubTarball(spec)
                    if (tarballUrl != null) {
                        section.put(depName, tarballUrl)
                        modified = true
                        RunnerForegroundService.emitLog(
                            RunnerForegroundService.LogSource.SYSTEM,
                            "Auto-patch '$depName' dari git ke tarball HTTPS: $tarballUrl"
                        )
                    } else {
                        RunnerForegroundService.emitLog(
                            RunnerForegroundService.LogSource.SYSTEM,
                            "Peringatan: dependensi '$depName' memakai URL git ($spec) yang tidak bisa dikonversi otomatis — Android tidak menyediakan binary git."
                        )
                    }
                }
            }
        }

        // Periksa overrides yang sudah ada apakah masih memuat URL git
        val existingOverrides = json.optJSONObject("overrides")
        if (existingOverrides != null) {
            val overrideKeys = existingOverrides.keys().asSequence().toList()
            for (key in overrideKeys) {
                val spec = existingOverrides.opt(key) as? String ?: continue
                if (isGitDependencySpec(spec)) {
                    val tarballUrl = convertGitSpecToGithubTarball(spec)
                    if (tarballUrl != null) {
                        existingOverrides.put(key, tarballUrl)
                        modified = true
                        RunnerForegroundService.emitLog(
                            RunnerForegroundService.LogSource.SYSTEM,
                            "Auto-patch override '$key' ke tarball HTTPS: $tarballUrl"
                        )
                    }
                }
            }
        }

        if (hasBaileysDep) {
            val overridesObj = existingOverrides ?: JSONObject().also { json.put("overrides", it) }
            val currentLibsignal = overridesObj.opt("libsignal") as? String
            val needsLibsignalPatch = currentLibsignal.isNullOrBlank() ||
                isGitDependencySpec(currentLibsignal) ||
                !currentLibsignal.startsWith("https://", ignoreCase = true)

            if (needsLibsignalPatch) {
                overridesObj.put("libsignal", LIBSIGNAL_TARBALL_URL)
                modified = true
                RunnerForegroundService.emitLog(
                    RunnerForegroundService.LogSource.SYSTEM,
                    "Auto-patch libsignal ke tarball HTTPS agar tidak butuh git."
                )
            }
        }

        if (modified) {
            runCatching {
                packageJsonFile.writeText(json.toString(2) + "\n", Charsets.UTF_8)
            }.onFailure { err ->
                RunnerForegroundService.emitLog(
                    RunnerForegroundService.LogSource.STDERR,
                    "Gagal menyimpan auto-patch package.json: ${err.message}"
                )
            }
        }

        // Jika package-lock.json lama masih memuat URL git+ssh / libsignal-node.git,
        // pindahkan ke .bak agar npm resolve ulang memakai overrides tarball HTTPS
        val lockFile = File(rootDir, "package-lock.json")
        if (lockFile.isFile) {
            val hasStaleGitLock = runCatching {
                val lockText = lockFile.readText(Charsets.UTF_8)
                lockText.contains("git+ssh://", ignoreCase = true) ||
                    lockText.contains("ssh://git@", ignoreCase = true) ||
                    lockText.contains("libsignal-node.git", ignoreCase = true) ||
                    lockText.contains("git+https://github.com/", ignoreCase = true) ||
                    lockText.contains("git://github.com/", ignoreCase = true)
            }.getOrDefault(false)

            if (hasStaleGitLock) {
                val backupLock = File(rootDir, "package-lock.json.bak")
                runCatching {
                    if (backupLock.exists()) backupLock.delete()
                    if (lockFile.renameTo(backupLock)) {
                        RunnerForegroundService.emitLog(
                            RunnerForegroundService.LogSource.SYSTEM,
                            "package-lock.json lama mengandung git+ssh — dicadangkan ke package-lock.json.bak agar overrides HTTPS dipakai."
                        )
                    } else {
                        RunnerForegroundService.emitLog(
                            RunnerForegroundService.LogSource.SYSTEM,
                            "Peringatan: package-lock.json mengandung git+ssh; hapus manual jika npm masih memanggil git."
                        )
                    }
                }
            }
        }
    }

    private fun isGitDependencySpec(rawSpec: String): Boolean {
        val lower = rawSpec.trim().lowercase(Locale.US)
        return lower.startsWith("git+ssh://") ||
            lower.startsWith("ssh://git@") ||
            lower.startsWith("git+https://") ||
            lower.startsWith("git+http://") ||
            lower.startsWith("git://") ||
            lower.startsWith("github:")
    }

    private fun convertGitSpecToGithubTarball(rawSpec: String): String? {
        val spec = rawSpec.trim()
        if (spec.contains("semver:", ignoreCase = true)) {
            return null
        }

        val match = GITHUB_GIT_SPEC_REGEX.find(spec)
            ?: GITHUB_SHORTHAND_REGEX.find(spec)
            ?: return null

        val owner = match.groupValues[1]
        val repo = match.groupValues[2].removeSuffix(".git")
        val rawRef = match.groupValues.getOrNull(3)?.trim().orEmpty()

        if (owner.equals("whiskeysockets", ignoreCase = true) &&
            repo.equals("libsignal-node", ignoreCase = true) &&
            rawRef.isEmpty()
        ) {
            return LIBSIGNAL_TARBALL_URL
        }

        val targetRef = if (rawRef.isEmpty()) "HEAD" else rawRef
        return "https://codeload.github.com/$owner/$repo/tar.gz/$targetRef"
    }

    private fun parseNpmInstallArgs(command: String): List<String>? {
        if (command.isBlank()) return null
        val tokens = command.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null

        return when {
            tokens[0].equals("npm", ignoreCase = true) && tokens.size >= 2 -> {
                val sub = tokens[1].lowercase()
                if (sub == "install" || sub == "i") listOf("install") + tokens.drop(2) else null
            }

            tokens[0].equals("install", ignoreCase = true) ||
                tokens[0].equals("i", ignoreCase = true) -> {
                listOf("install") + tokens.drop(1)
            }

            else -> null
        }
    }

    private fun ensureNodeAndNpmRuntimeReady() {
        val runtimeDir = File(filesDir, "runtime").apply { mkdirs() }
        val runtimeBinDir = File(runtimeDir, "bin").apply { mkdirs() }

        // Buat tautan opsional files/runtime/bin/node -> nativeLibraryDir/libnode.so
        // agar child process yang memanggil `node` via PATH tetap menemukan binary APK
        val bundledNode = File(applicationInfo.nativeLibraryDir, "libnode.so")
        val nodeLink = File(runtimeBinDir, "node")
        if (bundledNode.isFile) {
            runCatching {
                if (!nodeLink.exists()) {
                    Os.symlink(bundledNode.absolutePath, nodeLink.absolutePath)
                }
            }
        }

        // Ekstrak assets/runtime/npm.zip ke files/runtime bila npm-cli.js belum ada
        if (locateNpmCliScript() == null) {
            extractBundledNpmAsset(runtimeDir)
        }
    }

    private fun extractBundledNpmAsset(runtimeDir: File) {
        val tempZip = File(cacheDir, "npm_runtime_bundle.zip")
        try {
            assets.open("runtime/npm.zip").use { input ->
                FileOutputStream(tempZip).use { output ->
                    input.copyTo(output)
                }
            }

            val extractedOk = if (RustBridge.isLibraryLoaded) {
                RustBridge.extractZipResult(tempZip.absolutePath, runtimeDir.absolutePath).ok
            } else {
                false
            }

            if (!extractedOk) {
                extractZipFallbackSafe(tempZip, runtimeDir)
            }

            // Pastikan seluruh script CLI di runtime memiliki izin baca/eksekusi bila disalin
            val binDir = File(runtimeDir, "lib/node_modules/npm/bin")
            if (binDir.isDirectory) {
                binDir.listFiles()?.forEach { file ->
                    if (file.isFile) {
                        runCatching { file.setExecutable(true, true) }
                    }
                }
            }
        } catch (_: Exception) {
            // Asset npm.zip opsional jika APK di-build tanpa bundle npm
        } finally {
            tempZip.delete()
        }
    }

    private fun extractZipFallbackSafe(zipFile: File, destDir: File) {
        val canonicalDest = destDir.canonicalFile
        val destPrefix = canonicalDest.path + File.separator
        ZipInputStream(FileInputStream(zipFile)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = File(canonicalDest, entry.name).canonicalFile
                if (outFile.path.startsWith(destPrefix)) {
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { output ->
                            zis.copyTo(output)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun locateNodeBinary(): File? {
        // Prioritaskan libnode.so di nativeLibraryDir (dibundle APK), lalu fallback files/runtime/bin/node
        val candidates = listOf(
            File(applicationInfo.nativeLibraryDir, "libnode.so"),
            File(filesDir, "runtime/bin/node"),
            File(applicationInfo.nativeLibraryDir, "node")
        )
        val found = candidates.firstOrNull { it.isFile } ?: return null
        if (!found.canExecute()) {
            runCatching { found.setExecutable(true, true) }
        }
        return found
    }

    private fun locatePythonBinary(): File? {
        val candidates = listOf(
            File(applicationInfo.nativeLibraryDir, "libpython3.so"),
            File(applicationInfo.nativeLibraryDir, "libpython.so"),
            File(applicationInfo.nativeLibraryDir, "python3"),
            File(filesDir, "runtime/bin/python3"),
            File(filesDir, "runtime/bin/python")
        )
        val found = candidates.firstOrNull { it.isFile } ?: return null
        if (!found.canExecute()) {
            runCatching { found.setExecutable(true, true) }
        }
        return found
    }

    private fun locateNpmCliScript(): File? {
        val candidates = listOf(
            File(filesDir, "runtime/lib/node_modules/npm/bin/npm-cli.js"),
            File(filesDir, "runtime/node_modules/npm/bin/npm-cli.js")
        )
        return candidates.firstOrNull { it.isFile }
    }

    private fun importWebsiteZip(uri: Uri) {
        if (isImporting) return
        isImporting = true

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val displayName = resolveDisplayName(uri) ?: "website.zip"
                    val projectId = UUID.randomUUID().toString()
                    val tempZip = copyUriToTempFile(uri, "web_$projectId.zip")
                    val destDir = File(projectsRootDir(), projectId)

                    try {
                        val extract = RustBridge.extractZipResult(
                            zipPath = tempZip.absolutePath,
                            destDir = destDir.absolutePath
                        )
                        if (!extract.ok) {
                            destDir.deleteRecursively()
                            throw IllegalStateException(extract.message)
                        }

                        val resolvedRoot = (extract.detectedRoot?.let { File(it) } ?: destDir)
                            .canonicalFile
                        val indexFile = findDefaultHtmlFile(resolvedRoot) ?: resolvedRoot
                        val projectName = displayName.removeSuffix(".zip").ifBlank { "Website Baru" }

                        RunnerForegroundService.emitLog(
                            RunnerForegroundService.LogSource.SYSTEM,
                            extract.message
                        )

                        LocalProject(
                            id = projectId,
                            name = projectName,
                            kind = ProjectKind.STATIC_WEB,
                            runtime = RuntimeKind.STATIC,
                            rootDir = resolvedRoot.absolutePath,
                            entryFile = indexFile.absolutePath,
                            port = allocatePortForNewProject(),
                            sourceLabel = displayName
                        )
                    } finally {
                        tempZip.delete()
                    }
                }
            }

            isImporting = false
            result.onSuccess { project ->
                addAndSelectProject(project)
                showToast("Website \"${project.name}\" siap di port ${project.port}.", false)
            }.onFailure { err ->
                showToast(err.message ?: "Gagal mengimpor ZIP website.", true)
            }
        }
    }

    private fun importSingleJsFile(uri: Uri) {
        if (isImporting) return
        isImporting = true

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val displayName = resolveDisplayName(uri) ?: "index.js"
                    val safeFileName = sanitizeFileName(
                        if (displayName.endsWith(".js", ignoreCase = true) ||
                            displayName.endsWith(".mjs", ignoreCase = true) ||
                            displayName.endsWith(".cjs", ignoreCase = true)
                        ) {
                            displayName
                        } else {
                            "$displayName.js"
                        }
                    )

                    val projectId = UUID.randomUUID().toString()
                    val destDir = File(projectsRootDir(), projectId).apply { mkdirs() }
                    val targetFile = File(destDir, safeFileName)

                    contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(targetFile).use { output ->
                            input.copyTo(output)
                        }
                    } ?: throw IllegalStateException("Tidak dapat membaca file yang dipilih.")

                    val projectName = safeFileName
                        .substringBeforeLast('.')
                        .ifBlank { "Script Node.js" }

                    LocalProject(
                        id = projectId,
                        name = projectName,
                        kind = ProjectKind.JS_SCRIPT,
                        runtime = RuntimeKind.NODE,
                        rootDir = destDir.absolutePath,
                        entryFile = targetFile.absolutePath,
                        port = allocatePortForBot(),
                        sourceLabel = displayName
                    )
                }
            }

            isImporting = false
            result.onSuccess { project ->
                addAndSelectProject(project)
                showToast("Script \"${project.name}\" siap dijalankan.", false)
            }.onFailure { err ->
                showToast(err.message ?: "Gagal mengimpor file JavaScript.", true)
            }
        }
    }

    private fun importWaBotZip(uri: Uri) {
        if (isImporting) return
        isImporting = true

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val displayName = resolveDisplayName(uri) ?: "bot-wa.zip"
                    val projectId = UUID.randomUUID().toString()
                    val tempZip = copyUriToTempFile(uri, "wa_$projectId.zip")
                    val destDir = File(projectsRootDir(), projectId)

                    try {
                        val extract = RustBridge.extractZipResult(
                            zipPath = tempZip.absolutePath,
                            destDir = destDir.absolutePath
                        )
                        if (!extract.ok) {
                            destDir.deleteRecursively()
                            throw IllegalStateException(extract.message)
                        }

                        val botRoot = detectProjectRootDir(destDir, preferPython = false)
                        val entryFile = detectNodeEntryFile(botRoot)
                            ?: throw IllegalStateException(
                                "File entry (.js) tidak ditemukan di dalam ZIP bot WhatsApp."
                            )

                        val projectName = displayName.removeSuffix(".zip").ifBlank { "Bot WhatsApp" }

                        LocalProject(
                            id = projectId,
                            name = projectName,
                            kind = ProjectKind.WA_BOT,
                            runtime = RuntimeKind.NODE,
                            rootDir = botRoot.canonicalPath,
                            entryFile = entryFile.canonicalPath,
                            port = allocatePortForBot(),
                            sourceLabel = displayName
                        )
                    } finally {
                        tempZip.delete()
                    }
                }
            }

            isImporting = false
            result.onSuccess { project ->
                addAndSelectProject(project)
                showToast("Bot WA \"${project.name}\" berhasil diekstrak.", false)
            }.onFailure { err ->
                showToast(err.message ?: "Gagal mengimpor ZIP bot WhatsApp.", true)
            }
        }
    }

    private fun importTelegramBotZip(uri: Uri) {
        if (isImporting) return
        isImporting = true

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val displayName = resolveDisplayName(uri) ?: "bot-telegram.zip"
                    val projectId = UUID.randomUUID().toString()
                    val tempZip = copyUriToTempFile(uri, "tg_$projectId.zip")
                    val destDir = File(projectsRootDir(), projectId)

                    try {
                        val extract = RustBridge.extractZipResult(
                            zipPath = tempZip.absolutePath,
                            destDir = destDir.absolutePath
                        )
                        if (!extract.ok) {
                            destDir.deleteRecursively()
                            throw IllegalStateException(extract.message)
                        }

                        val botRoot = detectProjectRootDir(destDir, preferPython = true)
                        val (runtime, entryFile) = detectTelegramEntry(botRoot)
                            ?: throw IllegalStateException(
                                "Entry point bot Telegram (.js / .py) tidak ditemukan di dalam ZIP."
                            )

                        val projectName = displayName.removeSuffix(".zip").ifBlank { "Bot Telegram" }

                        RunnerForegroundService.emitLog(
                            RunnerForegroundService.LogSource.SYSTEM,
                            "Bot Telegram terdeteksi: runtime=${runtime.label}, entry=${entryFile.name}"
                        )

                        LocalProject(
                            id = projectId,
                            name = projectName,
                            kind = ProjectKind.TELEGRAM_BOT,
                            runtime = runtime,
                            rootDir = botRoot.canonicalPath,
                            entryFile = entryFile.canonicalPath,
                            port = allocatePortForBot(),
                            sourceLabel = displayName
                        )
                    } finally {
                        tempZip.delete()
                    }
                }
            }

            isImporting = false
            result.onSuccess { project ->
                addAndSelectProject(project)
                showToast("Bot Telegram \"${project.name}\" (${project.runtime.label}) siap.", false)
            }.onFailure { err ->
                showToast(err.message ?: "Gagal mengimpor ZIP bot Telegram.", true)
            }
        }
    }

    private fun detectTelegramEntry(botRoot: File): Pair<RuntimeKind, File>? {
        val packageJson = File(botRoot, "package.json")
        val requirementsTxt = File(botRoot, "requirements.txt")
        val pyprojectToml = File(botRoot, "pyproject.toml")

        val hasNodeTelegramHints = if (packageJson.isFile) {
            runCatching {
                val lower = packageJson.readText().lowercase()
                lower.contains("telegraf") ||
                    lower.contains("node-telegram-bot-api") ||
                    lower.contains("grammy") ||
                    lower.contains("gramio")
            }.getOrDefault(false)
        } else {
            false
        }

        val hasPythonTelegramHints = listOf(requirementsTxt, pyprojectToml)
            .filter { it.isFile }
            .any { file ->
                runCatching {
                    val lower = file.readText().lowercase()
                    lower.contains("python-telegram-bot") ||
                        lower.contains("aiogram") ||
                        lower.contains("pyrogram") ||
                        lower.contains("telebot") ||
                        lower.contains("pytelegrambotapi") ||
                        lower.contains("telethon")
                }.getOrDefault(false)
            }

        if (hasNodeTelegramHints) {
            detectNodeEntryFile(botRoot)?.let { return RuntimeKind.NODE to it }
        }
        if (hasPythonTelegramHints) {
            detectPythonEntryFile(botRoot)?.let { return RuntimeKind.PYTHON to it }
        }

        // Fallback: cek package.json dulu, lalu Python, lalu Node
        if (packageJson.isFile) {
            detectNodeEntryFile(botRoot)?.let { return RuntimeKind.NODE to it }
        }
        detectPythonEntryFile(botRoot)?.let { return RuntimeKind.PYTHON to it }
        detectNodeEntryFile(botRoot)?.let { return RuntimeKind.NODE to it }
        return null
    }

    private fun detectPythonEntryFile(botRoot: File): File? {
        val commonNames = listOf("bot.py", "main.py", "app.py", "run.py", "index.py")
        for (name in commonNames) {
            val candidate = File(botRoot, name)
            if (candidate.isFile) return candidate
        }
        return botRoot.walkTopDown()
            .maxDepth(2)
            .onEnter { dir -> dir.name != "__pycache__" && dir.name != "venv" && !dir.name.startsWith('.') }
            .firstOrNull { file -> file.isFile && file.extension.equals("py", ignoreCase = true) }
    }

    private fun copyUriToTempFile(uri: Uri, tempName: String): File {
        val importDir = File(cacheDir, "imports").apply { mkdirs() }
        val tempFile = File(importDir, tempName)
        contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(tempFile).use { output ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException("Tidak dapat membuka file dari penyimpanan.")
        return tempFile
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index >= 0) cursor.getString(index) else null
                    } else {
                        null
                    }
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "localrun" }
    }

    private fun findDefaultHtmlFile(dir: File): File? {
        val files = dir.listFiles()?.filter { it.isFile }.orEmpty()
        val indexHtml = files.firstOrNull { it.name.equals("index.html", ignoreCase = true) }
        if (indexHtml != null) return indexHtml
        val indexHtm = files.firstOrNull { it.name.equals("index.htm", ignoreCase = true) }
        if (indexHtm != null) return indexHtm
        return files
            .filter {
                it.extension.equals("html", ignoreCase = true) ||
                    it.extension.equals("htm", ignoreCase = true)
            }
            .minByOrNull { it.name.lowercase() }
    }

    private fun detectProjectRootDir(extractedDir: File, preferPython: Boolean): File {
        fun looksLikeRoot(dir: File): Boolean {
            if (File(dir, "package.json").isFile || File(dir, "index.js").isFile) return true
            if (preferPython && (
                    File(dir, "requirements.txt").isFile ||
                        File(dir, "bot.py").isFile ||
                        File(dir, "main.py").isFile
                    )
            ) {
                return true
            }
            return false
        }

        if (looksLikeRoot(extractedDir)) return extractedDir
        val childDirs = extractedDir.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith('.') && it.name != "__MACOSX" }
            ?: emptyList()
        if (childDirs.size == 1) return childDirs.first()
        return childDirs.firstOrNull { looksLikeRoot(it) } ?: extractedDir
    }

    private fun detectNodeEntryFile(botRoot: File): File? {
        val packageJson = File(botRoot, "package.json")
        if (packageJson.isFile) {
            runCatching {
                val json = JSONObject(packageJson.readText())
                val mainField = json.optString("main", "").trim()
                if (mainField.isNotEmpty()) {
                    val mainFile = File(botRoot, mainField)
                    if (mainFile.isFile) return mainFile
                }
                val startScript = json.optJSONObject("scripts")?.optString("start", "").orEmpty()
                val match = Regex("node\\s+([A-Za-z0-9_./-]+\\.(?:js|mjs|cjs))").find(startScript)
                val scriptName = match?.groupValues?.getOrNull(1)
                if (!scriptName.isNullOrBlank()) {
                    val scriptFile = File(botRoot, scriptName)
                    if (scriptFile.isFile) return scriptFile
                }
            }
        }

        val commonNames = listOf("index.js", "bot.js", "main.js", "app.js", "server.js", "index.mjs")
        for (name in commonNames) {
            val candidate = File(botRoot, name)
            if (candidate.isFile) return candidate
        }

        return botRoot.walkTopDown()
            .maxDepth(2)
            .onEnter { dir -> dir.name != "node_modules" && !dir.name.startsWith('.') }
            .firstOrNull { file ->
                file.isFile && (file.extension == "js" || file.extension == "mjs" || file.extension == "cjs")
            }
    }

    private fun allocatePortForNewProject(): Int {
        val usedPorts = projects
            .filter { it.kind == ProjectKind.STATIC_WEB }
            .map { it.port }
            .toSet()
        var candidate = LocalProject.DEFAULT_WEB_PORT
        while (candidate in usedPorts && candidate < 8999) {
            candidate++
        }
        return candidate
    }

    private fun allocatePortForBot(): Int {
        val usedPorts = projects
            .filter { it.kind.isBotOrScript }
            .map { it.port }
            .toSet()
        var candidate = LocalProject.DEFAULT_BOT_PORT
        while (candidate in usedPorts && candidate < 3999) {
            candidate++
        }
        return candidate
    }

    private fun projectsRootDir(): File {
        return File(filesDir, "projects").apply { mkdirs() }
    }

    private fun addAndSelectProject(project: LocalProject) {
        val updated = listOf(project) + projects
        projects = updated
        selectedProjectId = project.id
        saveProjectsToStorage(updated)
        saveSelectedProjectId(project.id)
    }

    private fun markProjectLastRun(projectId: String) {
        val now = System.currentTimeMillis()
        val updated = projects.map { item ->
            if (item.id == projectId) item.copy(lastRunAtMillis = now) else item
        }
        projects = updated
        saveProjectsToStorage(updated)
    }

    private fun deleteProject(project: LocalProject) {
        val state = RunnerForegroundService.state.value
        if (project.kind == ProjectKind.STATIC_WEB &&
            state.webServerRunning &&
            state.webRootDir != null &&
            runCatching { File(state.webRootDir).canonicalPath == File(project.rootDir).canonicalPath }
                .getOrDefault(false)
        ) {
            RunnerForegroundService.stopWebServer(this)
        } else if (project.kind.isBotOrScript &&
            state.botRunning &&
            state.botScriptPath != null &&
            runCatching { File(state.botScriptPath).canonicalPath == File(project.entryFile).canonicalPath }
                .getOrDefault(false)
        ) {
            RunnerForegroundService.stopNodeBot(this)
        }

        lifecycleScope.launch(Dispatchers.IO) {
            val baseProjectsDir = projectsRootDir().canonicalFile
            val basePrefix = baseProjectsDir.path + File.separator
            val containerDir = File(baseProjectsDir, project.id).canonicalFile
            if (containerDir.path.startsWith(basePrefix) && containerDir.exists()) {
                containerDir.deleteRecursively()
            } else {
                val targetDir = File(project.rootDir).canonicalFile
                if (targetDir.path.startsWith(basePrefix) && targetDir.exists()) {
                    targetDir.deleteRecursively()
                }
            }
        }

        val updated = projects.filterNot { it.id == project.id }
        projects = updated
        if (selectedProjectId == project.id) {
            selectedProjectId = updated.firstOrNull()?.id
            saveSelectedProjectId(selectedProjectId)
        }
        saveProjectsToStorage(updated)
        showToast("Proyek \"${project.name}\" dihapus.", false)
    }

    private fun loadPreferences() {
        val prefs = getSharedPreferences(PREFS_APP, Context.MODE_PRIVATE)
        isDarkTheme = prefs.getBoolean(KEY_DARK_THEME, true)
        wakeLockPreference = prefs.getBoolean(KEY_WAKELOCK, false)
        autoRestartPreference = prefs.getBoolean(KEY_AUTO_RESTART, false)
    }

    private fun saveBooleanPref(key: String, value: Boolean) {
        getSharedPreferences(PREFS_APP, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(key, value)
            .apply()
    }

    private fun loadProjectsFromStorage() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PROJECTS_JSON, null)
        val loaded = mutableListOf<LocalProject>()

        if (!raw.isNullOrBlank()) {
            runCatching {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val sourceLabel = obj.optString("source_label", "")
                    val rawKind = obj.optString("kind", ProjectKind.STATIC_WEB.name)
                    // Migrasi aman data lama bertipe NODE_BOT
                    val kind = when (rawKind) {
                        "NODE_BOT" -> if (
                            sourceLabel.endsWith(".js", ignoreCase = true) ||
                            sourceLabel.endsWith(".mjs", ignoreCase = true) ||
                            sourceLabel.endsWith(".cjs", ignoreCase = true)
                        ) {
                            ProjectKind.JS_SCRIPT
                        } else {
                            ProjectKind.WA_BOT
                        }

                        else -> runCatching { ProjectKind.valueOf(rawKind) }
                            .getOrDefault(ProjectKind.STATIC_WEB)
                    }
                    val runtime = runCatching {
                        RuntimeKind.valueOf(
                            obj.optString(
                                "runtime",
                                if (kind == ProjectKind.STATIC_WEB) RuntimeKind.STATIC.name else RuntimeKind.NODE.name
                            )
                        )
                    }.getOrDefault(
                        if (kind == ProjectKind.STATIC_WEB) RuntimeKind.STATIC else RuntimeKind.NODE
                    )
                    val rootDir = obj.optString("root_dir", "")
                    if (rootDir.isBlank() || !File(rootDir).exists()) {
                        continue
                    }
                    val defaultPort = if (kind == ProjectKind.STATIC_WEB) {
                        LocalProject.DEFAULT_WEB_PORT
                    } else {
                        LocalProject.DEFAULT_BOT_PORT
                    }
                    loaded.add(
                        LocalProject(
                            id = obj.getString("id"),
                            name = obj.optString("name", "Proyek Lokal"),
                            kind = kind,
                            runtime = runtime,
                            rootDir = rootDir,
                            entryFile = obj.optString("entry_file", rootDir),
                            port = obj.optInt("port", defaultPort),
                            createdAtMillis = obj.optLong("created_at", System.currentTimeMillis()),
                            lastRunAtMillis = if (obj.has("last_run_at") && !obj.isNull("last_run_at")) {
                                obj.optLong("last_run_at")
                            } else {
                                null
                            },
                            sourceLabel = sourceLabel
                        )
                    )
                }
            }
        }

        projects = loaded
        val savedSelected = prefs.getString(KEY_SELECTED_PROJECT_ID, null)
        selectedProjectId = if (loaded.any { it.id == savedSelected }) {
            savedSelected
        } else {
            loaded.firstOrNull()?.id
        }
    }

    private fun saveProjectsToStorage(list: List<LocalProject>) {
        val array = JSONArray()
        for (item in list) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("kind", item.kind.name)
                put("runtime", item.runtime.name)
                put("root_dir", item.rootDir)
                put("entry_file", item.entryFile)
                put("port", item.port)
                put("created_at", item.createdAtMillis)
                if (item.lastRunAtMillis != null) {
                    put("last_run_at", item.lastRunAtMillis)
                }
                put("source_label", item.sourceLabel)
            }
            array.put(obj)
        }
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROJECTS_JSON, array.toString())
            .apply()
    }

    private fun saveSelectedProjectId(id: String?) {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SELECTED_PROJECT_ID, id)
            .apply()
    }

    private fun showToast(message: String, isError: Boolean) {
        lastSnackbarIsError = isError
        lifecycleScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = if (isError) SnackbarDuration.Long else SnackbarDuration.Short
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "localrun_projects"
        private const val KEY_PROJECTS_JSON = "projects_json"
        private const val KEY_SELECTED_PROJECT_ID = "selected_project_id"

        private const val PREFS_APP = "localrun_app_prefs"
        private const val KEY_DARK_THEME = "dark_theme_enabled"
        private const val KEY_WAKELOCK = "wakelock_enabled"
        private const val KEY_AUTO_RESTART = "auto_restart_enabled"

        private const val LIBSIGNAL_TARBALL_URL =
            "https://codeload.github.com/whiskeysockets/libsignal-node/tar.gz/refs/heads/master"
        private val GITHUB_GIT_SPEC_REGEX = Regex(
            "^(?:git\\+ssh://(?:git@)?|ssh://(?:git@)?|git\\+https://|git\\+http://|git://)github\\.com[/:]([^/#]+)/([^/#]+?)(?:\\.git)?(?:#(.+))?$",
            RegexOption.IGNORE_CASE
        )
        private val GITHUB_SHORTHAND_REGEX = Regex(
            "^github:([^/#]+)/([^/#]+?)(?:\\.git)?(?:#(.+))?$",
            RegexOption.IGNORE_CASE
        )

        private val ZIP_MIME_TYPES = arrayOf(
            "application/zip",
            "application/x-zip-compressed",
            "application/octet-stream"
        )
        private val JS_MIME_TYPES = arrayOf(
            "application/javascript",
            "text/javascript",
            "text/plain",
            "application/octet-stream"
        )
    }
}
