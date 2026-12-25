package com.localrun.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.localrun.app.ui.LocalProject
import com.localrun.app.ui.LocalRunTab
import com.localrun.app.ui.LocalRunTheme
import com.localrun.app.ui.MainScreen
import com.localrun.app.ui.MainUiCallbacks
import com.localrun.app.ui.ProjectKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Activity utama LocalRun yang menghubungkan UI Jetpack Compose
 * dengan `RunnerForegroundService`, `RustBridge`, SAF file picker,
 * serta penyimpanan daftar proyek lokal.
 */
class MainActivity : ComponentActivity() {

    private var projects by mutableStateOf<List<LocalProject>>(emptyList())
    private var selectedProjectId by mutableStateOf<String?>(null)
    private var selectedTab by mutableStateOf(LocalRunTab.PROJECTS)
    private var isImporting by mutableStateOf(false)
    private var bannerMessage by mutableStateOf<String?>(null)
    private var bannerIsError by mutableStateOf(false)
    private var notificationPermissionGranted by mutableStateOf(true)
    private var wakeLockPreference by mutableStateOf(false)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationPermissionGranted = granted
        if (granted) {
            showBanner("Izin notifikasi aktif. Tombol Stop akan muncul saat proses berjalan.", false)
        } else {
            showBanner(
                "Izin notifikasi ditolak. Server tetap bisa berjalan, tetapi kontrol notifikasi tidak tampil.",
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

    private val botZipPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            importBotZip(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Cocokkan warna status bar dan navigation bar dengan palet dark matte
        window.statusBarColor = android.graphics.Color.parseColor("#111210")
        window.navigationBarColor = android.graphics.Color.parseColor("#1B1C19")
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        notificationPermissionGranted = hasNotificationPermission()
        loadProjectsFromStorage()
        requestNotificationPermissionIfNeeded()

        val rustVersion = RustBridge.engineVersionSafe()
        val rustLoaded = RustBridge.isLibraryLoaded

        setContent {
            LocalRunTheme {
                val runnerState by RunnerForegroundService.state.collectAsState()
                val logs by RunnerForegroundService.logHistory.collectAsState()
                val currentSelected = projects.firstOrNull { it.id == selectedProjectId }
                val effectiveRunnerState = if (runnerState.webServerRunning || runnerState.botRunning) {
                    runnerState
                } else {
                    runnerState.copy(wakeLockEnabled = wakeLockPreference)
                }

                MainScreen(
                    projects = projects,
                    selectedProject = currentSelected,
                    runnerState = effectiveRunnerState,
                    logs = logs,
                    isImporting = isImporting,
                    bannerMessage = bannerMessage,
                    bannerIsError = bannerIsError,
                    rustEngineVersion = rustVersion,
                    rustLibraryLoaded = rustLoaded,
                    notificationPermissionGranted = notificationPermissionGranted,
                    onRequestNotificationPermission = ::requestNotificationPermissionManually,
                    selectedTab = selectedTab,
                    onTabChange = { selectedTab = it },
                    callbacks = MainUiCallbacks(
                        onImportWebsiteZip = {
                            websiteZipPicker.launch(
                                arrayOf(
                                    "application/zip",
                                    "application/x-zip-compressed",
                                    "application/octet-stream"
                                )
                            )
                        },
                        onImportJsFile = {
                            jsFilePicker.launch(
                                arrayOf(
                                    "application/javascript",
                                    "text/javascript",
                                    "text/plain",
                                    "application/octet-stream"
                                )
                            )
                        },
                        onImportBotZip = {
                            botZipPicker.launch(
                                arrayOf(
                                    "application/zip",
                                    "application/x-zip-compressed",
                                    "application/octet-stream"
                                )
                            )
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
                        onStartActive = {
                            val active = projects.firstOrNull { it.id == selectedProjectId }
                            if (active != null) {
                                startProject(active)
                            } else {
                                showBanner("Pilih proyek terlebih dahulu.", true)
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
                                showBanner("Pilih proyek terlebih dahulu.", true)
                            }
                        },
                        onToggleWakeLock = { enabled ->
                            wakeLockPreference = enabled
                            val state = RunnerForegroundService.state.value
                            if (state.webServerRunning || state.botRunning) {
                                RunnerForegroundService.setWakeLock(this, enabled)
                            } else {
                                showBanner(
                                    if (enabled) {
                                        "WakeLock akan diaktifkan otomatis saat proses dijalankan."
                                    } else {
                                        "WakeLock dinonaktifkan untuk proses berikutnya."
                                    },
                                    false
                                )
                            }
                        },
                        onRunNpmInstall = ::runNpmInstall,
                        onClearLogs = { RunnerForegroundService.clearLogs() },
                        onDismissBanner = { bannerMessage = null }
                    )
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        notificationPermissionGranted = hasNotificationPermission()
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
                        enableWakeLock = enableWakeLock
                    )
                } else {
                    RunnerForegroundService.startWebServer(
                        context = this,
                        rootDir = canonicalRoot,
                        port = project.port,
                        enableWakeLock = enableWakeLock
                    )
                }
                RunnerForegroundService.emitLog(
                    RunnerForegroundService.LogSource.SYSTEM,
                    "Memulai web server untuk \"${project.name}\" -> root: $canonicalRoot (port ${project.port})"
                )
            }

            ProjectKind.NODE_BOT -> {
                val nodeBinary = locateNodeBinary()
                if (nodeBinary == null) {
                    val message = "Binary Node.js embedded belum ditemukan di perangkat. Letakkan libnode.so/node di nativeLibraryDir atau files/runtime/bin/node."
                    RunnerForegroundService.emitLog(
                        RunnerForegroundService.LogSource.STDERR,
                        message
                    )
                    showBanner(message, true)
                    return
                }

                RunnerForegroundService.startNodeBot(
                    context = this,
                    nodeBinaryPath = nodeBinary.absolutePath,
                    scriptPath = project.entryFile,
                    workingDir = project.rootDir,
                    projectName = project.name,
                    enableWakeLock = enableWakeLock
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
            ProjectKind.NODE_BOT -> RunnerForegroundService.stopNodeBot(this)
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
                    enableWakeLock = wakeLockPreference
                )
                RunnerForegroundService.emitLog(
                    RunnerForegroundService.LogSource.SYSTEM,
                    "Restart web server untuk \"${project.name}\" -> root: $canonicalRoot (port ${project.port})"
                )
            }

            ProjectKind.NODE_BOT -> {
                lifecycleScope.launch {
                    stopProject(project)
                    delay(500L)
                    startProject(project)
                }
            }
        }
    }

    private fun runNpmInstall(rawCommand: String) {
        val active = projects.firstOrNull { it.id == selectedProjectId }
        if (active == null) {
            showBanner("Pilih proyek bot Node.js terlebih dahulu.", true)
            return
        }

        val cleaned = rawCommand.trim()
        val args = parseNpmInstallArgs(cleaned)
        if (args == null) {
            val msg = "Perintah tidak dikenali. Gunakan format seperti: npm install atau npm install @whiskeysockets/baileys"
            RunnerForegroundService.emitLog(RunnerForegroundService.LogSource.STDERR, msg)
            showBanner(msg, true)
            return
        }

        val nodeBinary = locateNodeBinary()
        val npmCli = locateNpmCliScript()
        if (nodeBinary == null || npmCli == null) {
            val msg = "Runtime npm embedded belum tersedia (butuh node & npm-cli.js di files/runtime/lib/node_modules/npm/bin/)."
            RunnerForegroundService.emitLog(RunnerForegroundService.LogSource.STDERR, msg)
            showBanner(msg, true)
            return
        }

        RunnerForegroundService.emitLog(
            RunnerForegroundService.LogSource.SYSTEM,
            "Menjalankan: npm ${args.joinToString(" ")} di \"${active.name}\""
        )

        RunnerForegroundService.startNodeBot(
            context = this,
            nodeBinaryPath = nodeBinary.absolutePath,
            scriptPath = npmCli.absolutePath,
            workingDir = active.rootDir,
            projectName = "npm install (${active.name})",
            args = args,
            enableWakeLock = true
        )
    }

    private fun parseNpmInstallArgs(command: String): List<String>? {
        if (command.isBlank()) {
            return null
        }
        val tokens = command.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) {
            return null
        }

        return when {
            tokens[0].equals("npm", ignoreCase = true) && tokens.size >= 2 -> {
                val sub = tokens[1].lowercase()
                if (sub == "install" || sub == "i") {
                    listOf("install") + tokens.drop(2)
                } else {
                    null
                }
            }

            tokens[0].equals("install", ignoreCase = true) ||
                tokens[0].equals("i", ignoreCase = true) -> {
                listOf("install") + tokens.drop(1)
            }

            else -> null
        }
    }

    private fun locateNodeBinary(): File? {
        val candidates = listOf(
            File(applicationInfo.nativeLibraryDir, "libnode.so"),
            File(applicationInfo.nativeLibraryDir, "node"),
            File(filesDir, "runtime/bin/node")
        )
        return candidates.firstOrNull { it.isFile }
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
                showBanner("Website \"${project.name}\" berhasil diekstrak.", false)
            }.onFailure { err ->
                showBanner(err.message ?: "Gagal mengimpor ZIP website.", true)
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
                        kind = ProjectKind.NODE_BOT,
                        rootDir = destDir.absolutePath,
                        entryFile = targetFile.absolutePath,
                        port = 3000,
                        sourceLabel = displayName
                    )
                }
            }

            isImporting = false
            result.onSuccess { project ->
                addAndSelectProject(project)
                showBanner("Script \"${project.name}\" siap dijalankan.", false)
            }.onFailure { err ->
                showBanner(err.message ?: "Gagal mengimpor file JavaScript.", true)
            }
        }
    }

    private fun importBotZip(uri: Uri) {
        if (isImporting) return
        isImporting = true

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val displayName = resolveDisplayName(uri) ?: "bot-wa.zip"
                    val projectId = UUID.randomUUID().toString()
                    val tempZip = copyUriToTempFile(uri, "bot_$projectId.zip")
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

                        val botRoot = detectBotRootDir(destDir)
                        val entryFile = detectBotEntryFile(botRoot)
                            ?: throw IllegalStateException(
                                "File entry (.js) tidak ditemukan di dalam ZIP bot."
                            )

                        val projectName = displayName.removeSuffix(".zip").ifBlank { "Bot WhatsApp" }

                        LocalProject(
                            id = projectId,
                            name = projectName,
                            kind = ProjectKind.NODE_BOT,
                            rootDir = botRoot.absolutePath,
                            entryFile = entryFile.absolutePath,
                            port = 3000,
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
                showBanner("Bot \"${project.name}\" berhasil diekstrak.", false)
            }.onFailure { err ->
                showBanner(err.message ?: "Gagal mengimpor ZIP bot WhatsApp.", true)
            }
        }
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
        return raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "index.js" }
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

    private fun detectBotRootDir(extractedDir: File): File {
        if (File(extractedDir, "package.json").isFile ||
            File(extractedDir, "index.js").isFile
        ) {
            return extractedDir
        }
        val childDirs = extractedDir.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith('.') && it.name != "__MACOSX" }
            ?: emptyList()
        if (childDirs.size == 1) {
            return childDirs.first()
        }
        return childDirs.firstOrNull { File(it, "package.json").isFile } ?: extractedDir
    }

    private fun detectBotEntryFile(botRoot: File): File? {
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
        var candidate = 8080
        while (candidate in usedPorts && candidate < 8200) {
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
            state.webRootDir == project.rootDir
        ) {
            RunnerForegroundService.stopWebServer(this)
        } else if (project.kind == ProjectKind.NODE_BOT &&
            state.botRunning &&
            state.botScriptPath == project.entryFile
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
        showBanner("Proyek \"${project.name}\" dihapus.", false)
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
                    val kind = runCatching {
                        ProjectKind.valueOf(obj.optString("kind", ProjectKind.STATIC_WEB.name))
                    }.getOrDefault(ProjectKind.STATIC_WEB)
                    val rootDir = obj.optString("root_dir", "")
                    if (rootDir.isBlank() || !File(rootDir).exists()) {
                        continue
                    }
                    loaded.add(
                        LocalProject(
                            id = obj.getString("id"),
                            name = obj.optString("name", "Proyek Lokal"),
                            kind = kind,
                            rootDir = rootDir,
                            entryFile = obj.optString("entry_file", rootDir),
                            port = obj.optInt("port", 8080),
                            createdAtMillis = obj.optLong("created_at", System.currentTimeMillis()),
                            lastRunAtMillis = if (obj.has("last_run_at") && !obj.isNull("last_run_at")) {
                                obj.optLong("last_run_at")
                            } else {
                                null
                            },
                            sourceLabel = obj.optString("source_label", "")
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

    private fun showBanner(message: String, isError: Boolean) {
        bannerMessage = message
        bannerIsError = isError
    }

    companion object {
        private const val PREFS_NAME = "localrun_projects"
        private const val KEY_PROJECTS_JSON = "projects_json"
        private const val KEY_SELECTED_PROJECT_ID = "selected_project_id"
    }
}
