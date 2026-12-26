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
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import android.system.Os
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.localrun.app.ui.ConfigEditorState
import com.localrun.app.ui.FileManagerState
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
 * editor config/.env, file manager, template proyek, LAN share,
 * backup ZIP, export log, histori hosting, dan optimasi 24 jam.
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
    private var lanSharePreference by mutableStateOf(false)
    private var autoStartOnBootPreference by mutableStateOf(false)
    private var isIgnoringBatteryOptimizations by mutableStateOf(true)

    private var configEditorState by mutableStateOf<ConfigEditorState?>(null)
    private var fileManagerState by mutableStateOf<FileManagerState?>(null)
    private var npmProjectSummary by mutableStateOf(NpmProjectSummary())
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
        isIgnoringBatteryOptimizations = checkIgnoringBatteryOptimizations()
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
                        autoRestartEnabled = autoRestartPreference,
                        webBindLan = lanSharePreference
                    )
                }

                LaunchedEffect(currentSelected?.id, currentSelected?.rootDir, runnerState.botRunning) {
                    npmProjectSummary = withContext(Dispatchers.IO) {
                        inspectNpmProject(currentSelected)
                    }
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
                    fileManagerState = fileManagerState,
                    npmProjectSummary = npmProjectSummary,
                    isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                    autoStartOnBoot = autoStartOnBootPreference,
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
                        onCreateFromTemplate = ::createProjectFromTemplate,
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
                        onOpenFileManager = ::openFileManager,
                        onNavigateFileManagerDir = ::navigateFileManagerDir,
                        onOpenFileInManager = ::openFileInManager,
                        onFileManagerContentChange = { text ->
                            fileManagerState = fileManagerState?.copy(editingContent = text)
                        },
                        onSaveFileInManager = ::saveFileInManager,
                        onCloseFileInManager = {
                            fileManagerState = fileManagerState?.copy(editingFile = null, editingContent = "")
                        },
                        onDeleteFileInManager = ::deleteFileInManager,
                        onResetWaSession = ::resetWaSession,
                        onSetEntryPoint = ::setProjectEntryPoint,
                        onDismissFileManager = { fileManagerState = null },
                        onUpdateProjectPort = ::updateProjectPort,
                        onOpenInBrowser = ::openProjectInBrowser,
                        onCopyProjectUrl = ::copyProjectUrl,
                        onCopyLanUrl = ::copyLanUrl,
                        onCopyPairingCode = { code ->
                            copyToClipboard("WhatsApp Pairing Code", code)
                            showToast("Pairing code disalin: $code", false)
                        },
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
                        onToggleLanShare = ::toggleLanShare,
                        onRunNpmInstall = ::runNpmInstall,
                        onClearNodeModules = ::clearNodeModules,
                        onSendStdin = { text -> RunnerForegroundService.sendInput(text) },
                        onRequestBatteryOptimizationExemption = ::requestBatteryOptimizationExemption,
                        onToggleAutoStartOnBoot = { enabled ->
                            autoStartOnBootPreference = enabled
                            saveBooleanPref(KEY_AUTO_START_BOOT, enabled)
                            showToast(
                                if (enabled) "Auto-Start saat HP menyala diaktifkan."
                                else "Auto-Start saat HP menyala dinonaktifkan.",
                                false
                            )
                        },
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
        isIgnoringBatteryOptimizations = checkIgnoringBatteryOptimizations()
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
        val bindLan = lanSharePreference
        markProjectLastRun(project.id)
        saveStringPref(KEY_LAST_BOOT_PROJECT_ID, project.id)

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
                        enableWakeLock = enableWakeLock,
                        bindLan = bindLan
                    )
                } else {
                    RunnerForegroundService.startWebServer(
                        context = this,
                        rootDir = canonicalRoot,
                        port = project.port,
                        projectId = project.id,
                        projectName = project.name,
                        enableWakeLock = enableWakeLock,
                        bindLan = bindLan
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
                saveStringPref(KEY_LAST_BOOT_PROJECT_ID, project.id)
                RunnerForegroundService.restartWebServer(
                    context = this,
                    rootDir = canonicalRoot,
                    port = project.port,
                    projectId = project.id,
                    projectName = project.name,
                    enableWakeLock = wakeLockPreference,
                    bindLan = lanSharePreference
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
            val msg = "Format perintah: npm install, npm ls --depth=0, npm update, atau npm uninstall <paket>"
            RunnerForegroundService.emitLog(RunnerForegroundService.LogSource.STDERR, msg)
            showToast(msg, true)
            return
        }

        val isInstallOrUpdate = parsedArgs.firstOrNull() in setOf("install", "update")
        val args = if (isInstallOrUpdate) appendSafeNpmInstallFlags(parsedArgs) else parsedArgs

        lifecycleScope.launch {
            val (nodeBinary, npmCli) = withContext(Dispatchers.IO) {
                val node = locateNodeBinary()
                var npm = locateNpmCliScript()
                if (npm == null) {
                    ensureNodeAndNpmRuntimeReady()
                    npm = locateNpmCliScript()
                }
                if (node != null && npm != null && isInstallOrUpdate) {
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
                val sub = tokens[1].lowercase(Locale.US)
                when (sub) {
                    "install", "i" -> listOf("install") + tokens.drop(2)
                    "ls", "list" -> listOf("ls") + tokens.drop(2)
                    "update", "up" -> listOf("update") + tokens.drop(2)
                    "uninstall", "rm", "remove" -> listOf("uninstall") + tokens.drop(2)
                    else -> null
                }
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
        lanSharePreference = prefs.getBoolean(KEY_LAN_SHARE, false)
        autoStartOnBootPreference = prefs.getBoolean(KEY_AUTO_START_BOOT, false)
    }

    private fun saveBooleanPref(key: String, value: Boolean) {
        getSharedPreferences(PREFS_APP, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(key, value)
            .apply()
    }

    private fun saveStringPref(key: String, value: String) {
        getSharedPreferences(PREFS_APP, Context.MODE_PRIVATE)
            .edit()
            .putString(key, value)
            .apply()
    }

    private fun toggleLanShare(enabled: Boolean) {
        lanSharePreference = enabled
        saveBooleanPref(KEY_LAN_SHARE, enabled)
        val state = RunnerForegroundService.state.value
        val activeWeb = projects.firstOrNull { it.id == state.webProjectId }
            ?: projects.firstOrNull { it.id == selectedProjectId && it.kind.isWeb }
        if (state.webServerRunning && activeWeb != null) {
            restartProject(activeWeb)
            showToast(
                if (enabled) "Mode LAN (0.0.0.0) diaktifkan & server di-restart."
                else "Mode Lokal (127.0.0.1) diaktifkan & server di-restart.",
                false
            )
        } else {
            showToast(
                if (enabled) "Mode LAN (0.0.0.0) aktif saat web dijalankan."
                else "Mode Lokal (127.0.0.1) dipilih.",
                false
            )
        }
    }

    private fun copyLanUrl(port: Int) {
        val ip = RunnerForegroundService.state.value.lanIpAddress
            ?: RunnerForegroundService.resolveLocalLanIp()
        if (ip.isNullOrBlank()) {
            showToast("IP Wi-Fi/LAN belum terdeteksi. Pastikan terhubung ke Wi-Fi atau Hotspot.", true)
            return
        }
        val url = "http://$ip:$port"
        copyToClipboard("LocalRun LAN URL", url)
        showToast("URL LAN disalin: $url", false)
    }

    private fun checkIgnoringBatteryOptimizations(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun requestBatteryOptimizationExemption() {
        try {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } catch (_: Throwable) {
            runCatching {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }.onFailure {
                showToast("Buka Pengaturan > Baterai untuk menonaktifkan pembatasan aplikasi.", true)
            }
        }
    }

    private fun inspectNpmProject(project: LocalProject?): NpmProjectSummary {
        if (project == null || project.kind.isWeb) return NpmProjectSummary()
        val root = File(project.rootDir)
        if (!root.isDirectory) return NpmProjectSummary()
        val pkgFile = File(root, "package.json")
        val hasPkg = pkgFile.isFile
        var depCount = 0
        if (hasPkg) {
            runCatching {
                val json = JSONObject(pkgFile.readText(Charsets.UTF_8))
                depCount += json.optJSONObject("dependencies")?.length() ?: 0
                depCount += json.optJSONObject("devDependencies")?.length() ?: 0
            }
        }
        val nodeModules = File(root, "node_modules")
        return NpmProjectSummary(
            hasPackageJson = hasPkg,
            dependencyCount = depCount,
            hasNodeModules = nodeModules.isDirectory
        )
    }

    private fun clearNodeModules(project: LocalProject) {
        lifecycleScope.launch {
            val removed = withContext(Dispatchers.IO) {
                val target = File(project.rootDir, "node_modules")
                if (target.exists()) target.deleteRecursively() else false
            }
            npmProjectSummary = withContext(Dispatchers.IO) { inspectNpmProject(project) }
            if (removed) {
                RunnerForegroundService.emitLog(
                    RunnerForegroundService.LogSource.SYSTEM,
                    "Folder node_modules pada \"${project.name}\" berhasil dihapus."
                )
                showToast("node_modules dihapus. Jalankan npm install untuk memasang ulang.", false)
            } else {
                showToast("Folder node_modules tidak ditemukan.", false)
            }
        }
    }

    private fun openFileManager(project: LocalProject) {
        loadFileManagerDir(project, project.rootDir)
    }

    private fun navigateFileManagerDir(dirPath: String) {
        val current = fileManagerState ?: return
        loadFileManagerDir(current.project, dirPath)
    }

    private fun loadFileManagerDir(project: LocalProject, targetDirPath: String) {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val rootCanonical = File(project.rootDir).canonicalFile
                val dir = File(targetDirPath).canonicalFile
                val rootPrefix = rootCanonical.path + File.separator
                val safeDir = if (dir == rootCanonical || dir.path.startsWith(rootPrefix)) dir else rootCanonical
                val children = safeDir.listFiles().orEmpty()
                    .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase(Locale.US) }))
                    .map { child ->
                        val rel = if (child == rootCanonical) "." else {
                            child.path.removePrefix(rootPrefix)
                        }
                        ProjectFileItem(
                            name = child.name,
                            relativePath = rel,
                            absolutePath = child.absolutePath,
                            isDirectory = child.isDirectory,
                            sizeBytes = if (child.isDirectory) 0L else child.length()
                        )
                    }
                val hasSession = WA_SESSION_DIR_NAMES.any { File(rootCanonical, it).exists() }
                Triple(safeDir.absolutePath, children, hasSession)
            }
            fileManagerState = FileManagerState(
                project = project,
                currentDir = result.first,
                items = result.second,
                editingFile = null,
                editingContent = "",
                isLoading = false,
                hasWaSessionDir = result.third
            )
        }
    }

    private fun openFileInManager(item: ProjectFileItem) {
        val current = fileManagerState ?: return
        if (item.isDirectory) {
            navigateFileManagerDir(item.absolutePath)
            return
        }
        val ext = File(item.name).extension.lowercase(Locale.US)
        if (ext !in EDITABLE_TEXT_EXTENSIONS && !item.name.startsWith(".env", ignoreCase = true)) {
            showToast("Format file .$ext tidak didukung untuk edit teks langsung.", true)
            return
        }
        if (item.sizeBytes > 512L * 1024L) {
            showToast("File terlalu besar (>512 KB) untuk editor internal.", true)
            return
        }
        fileManagerState = current.copy(isLoading = true)
        lifecycleScope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching { File(item.absolutePath).readText(Charsets.UTF_8) }.getOrNull()
            }
            if (content == null) {
                fileManagerState = fileManagerState?.copy(isLoading = false)
                showToast("Gagal membaca file ${item.name}.", true)
            } else {
                fileManagerState = fileManagerState?.copy(
                    editingFile = item,
                    editingContent = content,
                    isLoading = false
                )
            }
        }
    }

    private fun saveFileInManager() {
        val current = fileManagerState ?: return
        val editing = current.editingFile ?: return
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val rootCanonical = File(current.project.rootDir).canonicalFile
                    val target = File(editing.absolutePath).canonicalFile
                    val rootPrefix = rootCanonical.path + File.separator
                    if (!target.path.startsWith(rootPrefix) && target != rootCanonical) {
                        throw SecurityException("Path berada di luar folder proyek.")
                    }
                    target.writeText(current.editingContent, Charsets.UTF_8)
                    target.name
                }
            }
            result.onSuccess { name ->
                showToast("$name disimpan.", false)
                loadFileManagerDir(current.project, current.currentDir)
                if (current.project.id == selectedProjectId) {
                    npmProjectSummary = withContext(Dispatchers.IO) { inspectNpmProject(current.project) }
                }
            }.onFailure { err ->
                showToast("Gagal menyimpan: ${err.message}", true)
            }
        }
    }

    private fun deleteFileInManager(item: ProjectFileItem) {
        val current = fileManagerState ?: return
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val rootCanonical = File(current.project.rootDir).canonicalFile
                    val target = File(item.absolutePath).canonicalFile
                    val rootPrefix = rootCanonical.path + File.separator
                    if (!target.path.startsWith(rootPrefix) || target == rootCanonical) {
                        throw SecurityException("Tidak bisa menghapus folder root proyek.")
                    }
                    target.deleteRecursively()
                }.getOrDefault(false)
            }
            if (ok) {
                showToast("${item.name} dihapus.", false)
                loadFileManagerDir(current.project, current.currentDir)
                if (current.project.id == selectedProjectId) {
                    npmProjectSummary = withContext(Dispatchers.IO) { inspectNpmProject(current.project) }
                }
            } else {
                showToast("Gagal menghapus ${item.name}.", true)
            }
        }
    }

    private fun resetWaSession(project: LocalProject) {
        lifecycleScope.launch {
            val deletedNames = withContext(Dispatchers.IO) {
                val root = File(project.rootDir)
                val removed = mutableListOf<String>()
                for (name in WA_SESSION_DIR_NAMES) {
                    val candidate = File(root, name)
                    if (candidate.exists() && candidate.deleteRecursively()) {
                        removed.add(name)
                    }
                }
                removed
            }
            if (deletedNames.isNotEmpty()) {
                val joined = deletedNames.joinToString(", ")
                RunnerForegroundService.emitLog(
                    RunnerForegroundService.LogSource.SYSTEM,
                    "Sesi WA pada \"${project.name}\" di-reset ($joined dihapus)."
                )
                showToast("Sesi WA di-reset ($joined dihapus).", false)
                fileManagerState?.let { if (it.project.id == project.id) loadFileManagerDir(project, it.currentDir) }
            } else {
                showToast("Folder sesi WA tidak ditemukan di proyek ini.", false)
            }
        }
    }

    private fun setProjectEntryPoint(project: LocalProject, item: ProjectFileItem) {
        if (item.isDirectory) return
        val updated = projects.map { p ->
            if (p.id == project.id) p.copy(entryFile = item.absolutePath) else p
        }
        projects = updated
        saveProjectsToStorage(updated)
        fileManagerState = fileManagerState?.let { state ->
            if (state.project.id == project.id) {
                state.copy(project = state.project.copy(entryFile = item.absolutePath))
            } else {
                state
            }
        }
        RunnerForegroundService.emitLog(
            RunnerForegroundService.LogSource.SYSTEM,
            "Entry point \"${project.name}\" diubah ke ${item.relativePath}"
        )
        showToast("Entry point diubah ke ${item.name}.", false)
    }

    private fun createProjectFromTemplate(template: StarterTemplate) {
        lifecycleScope.launch {
            val created = withContext(Dispatchers.IO) {
                runCatching {
                    val projectId = UUID.randomUUID().toString()
                    val slug = template.id.replace('_', '-')
                    val destDir = File(filesDir, "projects/${slug}-${System.currentTimeMillis().toString().takeLast(6)}")
                    destDir.mkdirs()

                    val entryPath: String
                    val port: Int
                    val runtime: RuntimeKind

                    when (template) {
                        StarterTemplate.STATIC_WEB -> {
                            port = LocalProject.DEFAULT_WEB_PORT
                            runtime = RuntimeKind.STATIC
                            val htmlFile = File(destDir, "index.html")
                            htmlFile.writeText(
                                """
                                <!DOCTYPE html>
                                <html lang="id">
                                <head>
                                  <meta charset="UTF-8" />
                                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                                  <title>LocalRun Starter Web</title>
                                  <link rel="stylesheet" href="style.css" />
                                </head>
                                <body>
                                  <main class="card">
                                    <span class="badge">LOCALRUN</span>
                                    <h1>Website Statis Siap!</h1>
                                    <p>Edit file <code>index.html</code> dan <code>style.css</code> langsung lewat menu Kelola File.</p>
                                    <button id="pingBtn">Tes Interaksi JS</button>
                                    <p id="status"></p>
                                  </main>
                                  <script src="app.js"></script>
                                </body>
                                </html>
                                """.trimIndent() + "\n",
                                Charsets.UTF_8
                            )
                            File(destDir, "style.css").writeText(
                                """
                                body { font-family: system-ui, sans-serif; background: #111210; color: #f2f2ef; display: flex; min-height: 100vh; align-items: center; justify-content: center; margin: 0; padding: 16px; }
                                .card { max-width: 420px; background: #1b1c19; border: 1px solid #2a2b27; border-radius: 12px; padding: 24px; }
                                .badge { font-family: monospace; font-size: 11px; letter-spacing: 0.08em; padding: 4px 8px; border: 1px solid #3a3c36; border-radius: 6px; color: #9a9b95; }
                                button { margin-top: 12px; padding: 10px 14px; border-radius: 8px; border: 1px solid #3a3c36; background: #232420; color: #f2f2ef; font-weight: 600; cursor: pointer; }
                                """.trimIndent() + "\n",
                                Charsets.UTF_8
                            )
                            File(destDir, "app.js").writeText(
                                """
                                document.getElementById("pingBtn").addEventListener("click", () => {
                                  document.getElementById("status").textContent = "JS aktif pada " + new Date().toLocaleTimeString();
                                });
                                """.trimIndent() + "\n",
                                Charsets.UTF_8
                            )
                            entryPath = htmlFile.absolutePath
                        }

                        StarterTemplate.NODE_API -> {
                            port = LocalProject.DEFAULT_BOT_PORT
                            runtime = RuntimeKind.NODE
                            val serverFile = File(destDir, "server.js")
                            serverFile.writeText(
                                """
                                const http = require("node:http");
                                const port = Number(process.env.PORT || 3000);
                                const server = http.createServer((req, res) => {
                                  res.writeHead(200, { "Content-Type": "application/json; charset=utf-8" });
                                  res.end(JSON.stringify({
                                    ok: true,
                                    app: "LocalRun Node API",
                                    path: req.url,
                                    time: new Date().toISOString()
                                  }, null, 2));
                                });
                                server.listen(port, "0.0.0.0", () => {
                                  console.log("HTTP API aktif di http://127.0.0.1:" + port);
                                });
                                """.trimIndent() + "\n",
                                Charsets.UTF_8
                            )
                            File(destDir, "package.json").writeText(
                                """
                                {
                                  "name": "localrun-node-api",
                                  "version": "1.0.0",
                                  "private": true,
                                  "main": "server.js"
                                }
                                """.trimIndent() + "\n",
                                Charsets.UTF_8
                            )
                            entryPath = serverFile.absolutePath
                        }

                        StarterTemplate.WA_BOT -> {
                            port = LocalProject.DEFAULT_BOT_PORT
                            runtime = RuntimeKind.NODE
                            val indexFile = File(destDir, "index.js")
                            indexFile.writeText(
                                """
                                const readline = require("node:readline");
                                const { default: makeWASocket, useMultiFileAuthState, DisconnectReason } = require("@whiskeysockets/baileys");

                                const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
                                const ask = (q) => new Promise((resolve) => rl.question(q, resolve));

                                async function startBot() {
                                  const { state, saveCreds } = await useMultiFileAuthState("auth_info_baileys");
                                  const sock = makeWASocket({ auth: state, printQRInTerminal: false });

                                  if (!sock.authState.creds.registered) {
                                    const phone = (await ask("Masukkan nomor WA (contoh 628123456789): ")).replace(/[^0-9]/g, "");
                                    const code = await sock.requestPairingCode(phone);
                                    console.log("Pairing Code:", code);
                                  }

                                  sock.ev.on("creds.update", saveCreds);
                                  sock.ev.on("connection.update", ({ connection, lastDisconnect }) => {
                                    if (connection === "open") console.log("Bot WA terhubung!");
                                    if (connection === "close") {
                                      const shouldReconnect = lastDisconnect?.error?.output?.statusCode !== DisconnectReason.loggedOut;
                                      if (shouldReconnect) startBot();
                                    }
                                  });
                                  sock.ev.on("messages.upsert", async ({ messages }) => {
                                    const msg = messages[0];
                                    if (!msg?.message || msg.key.fromMe) return;
                                    const text = msg.message.conversation || msg.message.extendedTextMessage?.text || "";
                                    if (text.trim().toLowerCase() === "!ping") {
                                      await sock.sendMessage(msg.key.remoteJid, { text: "Pong dari LocalRun!" });
                                    }
                                  });
                                }

                                startBot().catch((err) => { console.error(err); process.exit(1); });
                                """.trimIndent() + "\n",
                                Charsets.UTF_8
                            )
                            File(destDir, "package.json").writeText(
                                """
                                {
                                  "name": "localrun-wa-bot",
                                  "version": "1.0.0",
                                  "private": true,
                                  "main": "index.js",
                                  "dependencies": {
                                    "@whiskeysockets/baileys": "^6.7.9"
                                  },
                                  "overrides": {
                                    "libsignal": "$LIBSIGNAL_TARBALL_URL"
                                  }
                                }
                                """.trimIndent() + "\n",
                                Charsets.UTF_8
                            )
                            entryPath = indexFile.absolutePath
                        }

                        StarterTemplate.TELEGRAM_BOT -> {
                            port = LocalProject.DEFAULT_BOT_PORT
                            runtime = RuntimeKind.NODE
                            val indexFile = File(destDir, "index.js")
                            indexFile.writeText(
                                """
                                const { Telegraf } = require("telegraf");
                                const token = process.env.BOT_TOKEN;
                                if (!token) {
                                  console.error("BOT_TOKEN belum diisi di file .env");
                                  process.exit(1);
                                }
                                const bot = new Telegraf(token);
                                bot.start((ctx) => ctx.reply("Halo! Bot Telegram aktif di LocalRun."));
                                bot.command("ping", (ctx) => ctx.reply("Pong!"));
                                bot.launch().then(() => console.log("Bot Telegram berjalan..."));
                                process.once("SIGINT", () => bot.stop("SIGINT"));
                                process.once("SIGTERM", () => bot.stop("SIGTERM"));
                                """.trimIndent() + "\n",
                                Charsets.UTF_8
                            )
                            File(destDir, ".env").writeText("BOT_TOKEN=ISI_TOKEN_BOT_TELEGRAM_DISINI\n", Charsets.UTF_8)
                            File(destDir, "package.json").writeText(
                                """
                                {
                                  "name": "localrun-telegram-bot",
                                  "version": "1.0.0",
                                  "private": true,
                                  "main": "index.js",
                                  "dependencies": {
                                    "telegraf": "^4.16.3"
                                  }
                                }
                                """.trimIndent() + "\n",
                                Charsets.UTF_8
                            )
                            entryPath = indexFile.absolutePath
                        }
                    }

                    LocalProject(
                        id = projectId,
                        name = template.title,
                        kind = template.projectKind,
                        runtime = runtime,
                        rootDir = destDir.absolutePath,
                        entryFile = entryPath,
                        port = port,
                        sourceLabel = "Template: ${template.title}"
                    )
                }
            }

            created.onSuccess { project ->
                val updated = listOf(project) + projects
                projects = updated
                selectedProjectId = project.id
                saveProjectsToStorage(updated)
                saveSelectedProjectId(project.id)
                selectedTab = LocalRunTab.RUNNER
                showToast("Proyek template \"${project.name}\" siap!", false)
            }.onFailure { err ->
                showToast("Gagal membuat template: ${err.message}", true)
            }
        }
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
        private const val KEY_LAN_SHARE = "lan_share_enabled"
        private const val KEY_AUTO_START_BOOT = "auto_start_boot_enabled"
        private const val KEY_LAST_BOOT_PROJECT_ID = "last_boot_project_id"

        private val WA_SESSION_DIR_NAMES = listOf(
            "session",
            "sessions",
            "auth_info_baileys",
            "baileys_auth_info",
            "auth_info"
        )

        private val EDITABLE_TEXT_EXTENSIONS = setOf(
            "js", "mjs", "cjs", "ts", "json", "env",
            "html", "htm", "css", "txt", "md", "yml", "yaml", "py", "sh", "xml", "svg"
        )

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
