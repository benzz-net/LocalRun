package com.localrun.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Foreground Service utama LocalRun untuk menjalankan:
 * 1. Local HTTP static web server (via RustBridge).
 * 2. Runtime Node.js / Python embedded untuk script JS, Bot WhatsApp, dan Bot Telegram.
 *
 * Fitur tambahan:
 * - Notifikasi persisten dengan ringkasan resource (uptime & RAM) dan tombol aksi "Stop".
 * - Opsi WakeLock agar proses tidak mati saat layar HP dikunci.
 * - Pencatatan Histori Hosting persisten (SharedPreferences + JSON).
 * - Auto-Restart saat bot crash (non-zero exit code) dengan hitung mundur di Live Log.
 * - Auto-load variabel environment dari file `.env` proyek.
 */
class RunnerForegroundService : Service() {

    enum class RunnerMode {
        IDLE,
        WEB_SERVER,
        NODE_BOT,
        BOTH
    }

    enum class LogSource {
        STDOUT,
        STDERR,
        SYSTEM,
        STDIN
    }

    data class LogEntry(
        val id: Long,
        val timestampMillis: Long,
        val source: LogSource,
        val rawText: String,
        val parsedError: RustBridge.ParsedNodeError? = null
    )

    data class RunnerState(
        val mode: RunnerMode = RunnerMode.IDLE,
        val webServerRunning: Boolean = false,
        val webServerUrl: String? = null,
        val webServerPort: Int = 0,
        val webRootDir: String? = null,
        val webProjectId: String? = null,
        val webProjectName: String? = null,
        val webStartedAtMillis: Long? = null,
        val webBindLan: Boolean = false,
        val lanIpAddress: String? = null,
        val botRunning: Boolean = false,
        val botScriptPath: String? = null,
        val botProjectId: String? = null,
        val botProjectName: String? = null,
        val botProjectKind: ProjectKind? = null,
        val botPort: Int = 0,
        val botRuntimeLabel: String? = null,
        val botStartedAtMillis: Long? = null,
        val latestPairingCode: String? = null,
        val wakeLockEnabled: Boolean = false,
        val wakeLockHeld: Boolean = false,
        val autoRestartEnabled: Boolean = false,
        val autoRestartCountdownSec: Int? = null,
        val autoRestartAttempt: Int = 0,
        val uptimeSeconds: Long = 0L,
        val appRamMb: Int = 0,
        val childRamMb: Int = 0,
        val lastError: RustBridge.ParsedNodeError? = null,
        val statusMessage: String = "Siap dijalankan."
    )

    data class BotProcessConfig(
        val binaryPath: String,
        val scriptPath: String,
        val workingDir: String,
        val projectId: String = "",
        val projectName: String = "Bot",
        val projectKind: ProjectKind = ProjectKind.WA_BOT,
        val runtimeKind: RuntimeKind = RuntimeKind.NODE,
        val port: Int = LocalProject.DEFAULT_BOT_PORT,
        val args: List<String> = emptyList(),
        val envVars: Map<String, String> = emptyMap(),
        val nativeLibraryDir: String? = null,
        val homeDir: String? = null,
        val runtimeBinDir: String? = null,
        val tempDir: String? = null,
        val isOneShot: Boolean = false
    )

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stdinExecutor = Executors.newSingleThreadExecutor()
    private val webServerMutex = Mutex()
    private val pendingWebStartCount = AtomicInteger(0)
    private val isStoppingAll = AtomicBoolean(false)

    private var wakeLock: PowerManager.WakeLock? = null
    private var processRunner: ManagedProcessRunner? = null
    private var monitorJob: Job? = null
    private var autoRestartJob: Job? = null

    private var activeWebHistoryId: String? = null
    private var activeBotHistoryId: String? = null
    private var lastBotConfig: BotProcessConfig? = null
    private var lastBotStartedAtMillis: Long = 0L
    private var rapidCrashCount: Int = 0

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        createNotificationChannel()
        ensureHistoryLoaded(applicationContext)
        closeDanglingRunningHistory(applicationContext)

        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            WAKELOCK_TAG
        ).apply {
            setReferenceCounted(false)
        }

        val prefs = getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
        val savedAutoRestart = prefs.getBoolean(KEY_AUTO_RESTART, false)
        _state.update { current -> current.copy(autoRestartEnabled = savedAutoRestart) }

        processRunner = ManagedProcessRunner(
            scope = serviceScope,
            onLog = { source, line -> handleIncomingLog(source, line) },
            onExit = { exitCode, requestedStop -> handleBotExited(exitCode, requestedStop) }
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: return START_NOT_STICKY

        when (action) {
            ACTION_START_WEB, ACTION_RESTART_WEB -> {
                val rootDir = intent.getStringExtra(EXTRA_WEB_ROOT_DIR)
                val port = intent.getIntExtra(EXTRA_WEB_PORT, LocalProject.DEFAULT_WEB_PORT)
                val projectId = intent.getStringExtra(EXTRA_PROJECT_ID).orEmpty()
                val projectName = intent.getStringExtra(EXTRA_PROJECT_NAME) ?: "Website Statis"
                val enableWakeLock = intent.getBooleanExtra(EXTRA_ENABLE_WAKELOCK, false)

                if (rootDir.isNullOrBlank()) {
                    emitLog(LogSource.SYSTEM, "Folder website tidak boleh kosong.")
                    stopIfIdle()
                    return START_NOT_STICKY
                }

                isStoppingAll.set(false)
                pendingWebStartCount.incrementAndGet()
                promoteToForeground(buildNotification("Menyiapkan web server lokal..."))
                updateWakeLock(enableWakeLock)

                serviceScope.launch {
                    try {
                        webServerMutex.withLock {
                            if (_state.value.webServerRunning || action == ACTION_RESTART_WEB) {
                                finishActiveWebHistory(HostingStatus.STOPPED)
                                val stopped = RustBridge.stopWebServerResult()
                                if (stopped.message.isNotBlank()) {
                                    emitLog(LogSource.SYSTEM, stopped.message)
                                }
                            }

                            emitLog(
                                LogSource.SYSTEM,
                                "Membuka web server \"$projectName\" -> root: $rootDir (port $port)"
                            )

                            val result = RustBridge.startWebServerResult(rootDir, port)
                            if (result.ok && result.running) {
                                val effectiveRoot = result.rootDir ?: rootDir
                                val startedAt = System.currentTimeMillis()
                                activeWebHistoryId = startHistoryRecord(
                                    projectId = projectId,
                                    projectName = projectName,
                                    projectKind = ProjectKind.STATIC_WEB,
                                    port = result.port,
                                    startedAtMillis = startedAt
                                )

                                _state.update { current ->
                                    val newMode = resolveMode(webRunning = true, botRunning = current.botRunning)
                                    current.copy(
                                        mode = newMode,
                                        webServerRunning = true,
                                        webServerUrl = result.url,
                                        webServerPort = result.port,
                                        webRootDir = effectiveRoot,
                                        webProjectId = projectId.ifBlank { null },
                                        webProjectName = projectName,
                                        webStartedAtMillis = startedAt,
                                        statusMessage = result.message
                                    )
                                }
                                emitLog(LogSource.SYSTEM, result.message)
                                startResourceMonitor()
                                refreshNotification()
                            } else {
                                startHistoryRecord(
                                    projectId = projectId,
                                    projectName = projectName,
                                    projectKind = ProjectKind.STATIC_WEB,
                                    port = port,
                                    startedAtMillis = System.currentTimeMillis(),
                                    immediateStatus = HostingStatus.ERROR
                                )
                                _state.update { current ->
                                    current.copy(
                                        webServerRunning = false,
                                        webServerUrl = null,
                                        webServerPort = 0,
                                        webRootDir = null,
                                        webProjectId = null,
                                        webProjectName = null,
                                        webStartedAtMillis = null,
                                        statusMessage = result.message
                                    )
                                }
                                emitLog(LogSource.STDERR, result.message)
                            }
                        }
                    } finally {
                        pendingWebStartCount.decrementAndGet()
                        stopIfIdle()
                    }
                }
            }

            ACTION_STOP_WEB -> {
                serviceScope.launch {
                    webServerMutex.withLock {
                        finishActiveWebHistory(HostingStatus.STOPPED)
                        val result = RustBridge.stopWebServerResult()
                        _state.update { current ->
                            val newMode = resolveMode(webRunning = false, botRunning = current.botRunning)
                            current.copy(
                                mode = newMode,
                                webServerRunning = false,
                                webServerUrl = null,
                                webServerPort = 0,
                                webRootDir = null,
                                webProjectId = null,
                                webProjectName = null,
                                webStartedAtMillis = null,
                                statusMessage = result.message
                            )
                        }
                        emitLog(LogSource.SYSTEM, result.message)
                    }
                    stopIfIdle()
                }
            }

            ACTION_START_BOT -> {
                val binaryPath = intent.getStringExtra(EXTRA_NODE_BINARY_PATH)
                val scriptPath = intent.getStringExtra(EXTRA_BOT_SCRIPT_PATH)
                val workingDir = intent.getStringExtra(EXTRA_BOT_WORKING_DIR)
                val projectId = intent.getStringExtra(EXTRA_PROJECT_ID).orEmpty()
                val projectName = intent.getStringExtra(EXTRA_BOT_PROJECT_NAME) ?: "Bot"
                val projectKindName = intent.getStringExtra(EXTRA_PROJECT_KIND) ?: ProjectKind.WA_BOT.name
                val runtimeKindName = intent.getStringExtra(EXTRA_RUNTIME_KIND) ?: RuntimeKind.NODE.name
                val port = intent.getIntExtra(EXTRA_WEB_PORT, LocalProject.DEFAULT_BOT_PORT)
                val args = intent.getStringArrayListExtra(EXTRA_BOT_ARGS) ?: emptyList()
                val envVars = readStringMapFromBundle(intent.getBundleExtra(EXTRA_BOT_ENV))
                val enableWakeLock = intent.getBooleanExtra(EXTRA_ENABLE_WAKELOCK, true)
                val autoRestartExtra = if (intent.hasExtra(EXTRA_AUTO_RESTART)) {
                    intent.getBooleanExtra(EXTRA_AUTO_RESTART, _state.value.autoRestartEnabled)
                } else {
                    _state.value.autoRestartEnabled
                }
                val isOneShot = intent.getBooleanExtra(EXTRA_IS_ONE_SHOT, false)

                if (binaryPath.isNullOrBlank() || scriptPath.isNullOrBlank()) {
                    emitLog(LogSource.SYSTEM, "Path binary runtime atau script bot belum diatur.")
                    stopIfIdle()
                    return START_NOT_STICKY
                }

                val projectKind = runCatching { ProjectKind.valueOf(projectKindName) }
                    .getOrDefault(ProjectKind.WA_BOT)
                val runtimeKind = runCatching { RuntimeKind.valueOf(runtimeKindName) }
                    .getOrDefault(RuntimeKind.NODE)

                val resolvedWorkDir = if (workingDir.isNullOrBlank()) {
                    File(scriptPath).parent ?: filesDir.absolutePath
                } else {
                    workingDir
                }

                cancelAutoRestart("Memulai proses baru...")
                isStoppingAll.set(false)
                rapidCrashCount = 0
                setAutoRestartInternal(autoRestartExtra)
                promoteToForeground(buildNotification("Menjalankan $projectName..."))
                updateWakeLock(enableWakeLock)

                val config = BotProcessConfig(
                    binaryPath = binaryPath,
                    scriptPath = scriptPath,
                    workingDir = resolvedWorkDir,
                    projectId = projectId,
                    projectName = projectName,
                    projectKind = projectKind,
                    runtimeKind = runtimeKind,
                    port = port,
                    args = args,
                    envVars = envVars,
                    nativeLibraryDir = applicationInfo.nativeLibraryDir,
                    homeDir = filesDir.absolutePath,
                    runtimeBinDir = File(filesDir, "runtime/bin").absolutePath,
                    tempDir = cacheDir.absolutePath,
                    isOneShot = isOneShot
                )

                if (!isOneShot) {
                    lastBotConfig = config
                }

                serviceScope.launch {
                    if (processRunner?.isRunning() == true) {
                        stopBotInternal()
                    }
                    launchBotProcess(config, attempt = 0)
                }
            }

            ACTION_STOP_BOT -> {
                cancelAutoRestart("Auto-restart dibatalkan oleh pengguna.")
                serviceScope.launch {
                    stopBotInternal()
                    stopIfIdle()
                }
            }

            ACTION_SET_WAKELOCK -> {
                val enable = intent.getBooleanExtra(EXTRA_ENABLE_WAKELOCK, false)
                updateWakeLock(enable)
                refreshNotification()
            }

            ACTION_SET_AUTO_RESTART -> {
                val enable = intent.getBooleanExtra(EXTRA_AUTO_RESTART, false)
                setAutoRestartInternal(enable)
                if (!enable) {
                    cancelAutoRestart("Auto-restart dinonaktifkan.")
                }
                refreshNotification()
            }

            ACTION_STOP_ALL -> {
                stopAllInternal()
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        cancelAutoRestart(null)
        stopResourceMonitor()
        releaseWakeLock()
        finishActiveBotHistory(HostingStatus.STOPPED)
        finishActiveWebHistory(HostingStatus.STOPPED)
        processRunner?.forceKillSync()
        stdinExecutor.shutdownNow()
        if (_state.value.webServerRunning) {
            RustBridge.stopWebServerResult()
        }
        val keepAutoRestart = _state.value.autoRestartEnabled
        _state.update {
            RunnerState(
                mode = RunnerMode.IDLE,
                wakeLockEnabled = false,
                wakeLockHeld = false,
                autoRestartEnabled = keepAutoRestart,
                statusMessage = "Layanan LocalRun dihentikan."
            )
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun launchBotProcess(config: BotProcessConfig, attempt: Int) {
        val mergedEnv = LinkedHashMap<String, String>()
        // Muat variabel .env otomatis dari folder proyek jika tersedia
        val dotEnvVars = parseDotEnvFile(File(config.workingDir, ".env"))
        mergedEnv.putAll(dotEnvVars)
        if (config.port > 0 && !mergedEnv.containsKey("PORT")) {
            mergedEnv["PORT"] = config.port.toString()
        }
        mergedEnv.putAll(config.envVars)

        val effectiveConfig = config.copy(envVars = mergedEnv)
        val startResult = processRunner?.start(effectiveConfig)
            ?: Result.failure(IllegalStateException("ManagedProcessRunner belum siap."))

        startResult.onSuccess {
            val startedAt = System.currentTimeMillis()
            lastBotStartedAtMillis = startedAt
            if (!config.isOneShot) {
                activeBotHistoryId = startHistoryRecord(
                    projectId = config.projectId,
                    projectName = config.projectName,
                    projectKind = config.projectKind,
                    port = config.port,
                    startedAtMillis = startedAt
                )
            }
            val lanIp = resolveLocalLanIp()
            _state.update { current ->
                val newMode = resolveMode(webRunning = current.webServerRunning, botRunning = true)
                current.copy(
                    mode = newMode,
                    botRunning = true,
                    botScriptPath = config.scriptPath,
                    botProjectId = config.projectId.ifBlank { null },
                    botProjectName = config.projectName,
                    botProjectKind = config.projectKind,
                    botPort = config.port,
                    botRuntimeLabel = config.runtimeKind.label,
                    botStartedAtMillis = startedAt,
                    lanIpAddress = lanIp ?: current.lanIpAddress,
                    latestPairingCode = if (attempt == 0) null else current.latestPairingCode,
                    autoRestartCountdownSec = null,
                    autoRestartAttempt = attempt,
                    lastError = if (attempt == 0) null else current.lastError,
                    statusMessage = "${config.projectName} sedang berjalan (${config.runtimeKind.label})."
                )
            }
            val envHint = if (dotEnvVars.isNotEmpty()) " (${dotEnvVars.size} variabel .env dimuat)" else ""
            val attemptHint = if (attempt > 0) " [auto-restart #$attempt]" else ""
            emitLog(
                LogSource.SYSTEM,
                "Proses ${config.runtimeKind.label} dimulai: ${config.projectName}$attemptHint$envHint"
            )
            startResourceMonitor()
            refreshNotification()
        }.onFailure { error ->
            val message = error.message ?: "Gagal menjalankan runtime ${config.runtimeKind.label}."
            if (!config.isOneShot) {
                startHistoryRecord(
                    projectId = config.projectId,
                    projectName = config.projectName,
                    projectKind = config.projectKind,
                    port = config.port,
                    startedAtMillis = System.currentTimeMillis(),
                    immediateStatus = HostingStatus.ERROR
                )
            }
            _state.update { current ->
                current.copy(
                    botRunning = false,
                    autoRestartCountdownSec = null,
                    statusMessage = message
                )
            }
            emitLog(LogSource.STDERR, message)
            stopIfIdle()
        }
    }

    private suspend fun stopBotInternal() {
        val runner = processRunner ?: return
        if (!runner.isRunning() && !_state.value.botRunning) {
            return
        }
        emitLog(LogSource.SYSTEM, "Menghentikan proses ${_state.value.botRuntimeLabel ?: "bot"}...")
        runner.stopGracefully(timeoutMillis = 3_000L)
        finishActiveBotHistory(HostingStatus.STOPPED)
        _state.update { current ->
            val newMode = resolveMode(webRunning = current.webServerRunning, botRunning = false)
            current.copy(
                mode = newMode,
                botRunning = false,
                botScriptPath = null,
                botProjectId = null,
                botProjectName = null,
                botProjectKind = null,
                botPort = 0,
                botRuntimeLabel = null,
                botStartedAtMillis = null,
                latestPairingCode = null,
                childRamMb = 0,
                statusMessage = "Proses bot dihentikan."
            )
        }
    }

    private fun stopAllInternal() {
        if (!isStoppingAll.compareAndSet(false, true)) {
            return
        }
        cancelAutoRestart(null)
        serviceScope.launch {
            emitLog(LogSource.SYSTEM, "Menghentikan seluruh proses LocalRun...")
            stopBotInternal()

            webServerMutex.withLock {
                finishActiveWebHistory(HostingStatus.STOPPED)
                val serverResult = RustBridge.stopWebServerResult()
                if (serverResult.message.isNotBlank()) {
                    emitLog(LogSource.SYSTEM, serverResult.message)
                }
            }

            stopResourceMonitor()
            releaseWakeLock()
            val keepAutoRestart = _state.value.autoRestartEnabled
            _state.update { current ->
                RunnerState(
                    mode = RunnerMode.IDLE,
                    webServerRunning = false,
                    botRunning = false,
                    wakeLockEnabled = false,
                    wakeLockHeld = false,
                    autoRestartEnabled = keepAutoRestart,
                    lastError = current.lastError,
                    statusMessage = "Semua proses dihentikan."
                )
            }

            removeForegroundAndStop()
        }
    }

    private fun handleBotExited(exitCode: Int, requestedStop: Boolean) {
        val currentSnapshot = _state.value
        val projectLabel = currentSnapshot.botProjectName ?: "Bot"
        val isCrash = !requestedStop && exitCode != 0
        val finalStatus = when {
            requestedStop -> HostingStatus.STOPPED
            exitCode == 0 -> HostingStatus.COMPLETED
            else -> HostingStatus.ERROR
        }

        val lastConfig = lastBotConfig
        val canAutoRestart = isCrash &&
            currentSnapshot.autoRestartEnabled &&
            !isStoppingAll.get() &&
            lastConfig != null &&
            !lastConfig.isOneShot

        val ranDurationMs = if (lastBotStartedAtMillis > 0L) {
            System.currentTimeMillis() - lastBotStartedAtMillis
        } else {
            0L
        }

        finishActiveBotHistory(finalStatus)

        val message = when {
            requestedStop -> "$projectLabel dihentikan oleh pengguna."
            exitCode == 0 -> "$projectLabel selesai berjalan (exit code 0)."
            else -> "$projectLabel berhenti dengan error (exit code $exitCode)."
        }

        _state.update { current ->
            val newMode = resolveMode(webRunning = current.webServerRunning, botRunning = false)
            current.copy(
                mode = newMode,
                botRunning = false,
                botScriptPath = null,
                botProjectId = null,
                botProjectName = null,
                botProjectKind = null,
                botPort = 0,
                botRuntimeLabel = null,
                botStartedAtMillis = null,
                childRamMb = 0,
                statusMessage = message
            )
        }

        val source = if (isCrash) LogSource.STDERR else LogSource.SYSTEM
        emitLog(source, message)

        if (canAutoRestart && lastConfig != null) {
            if (ranDurationMs >= STABLE_RUN_THRESHOLD_MS) {
                rapidCrashCount = 0
            }
            rapidCrashCount += 1

            if (rapidCrashCount <= MAX_RAPID_CRASH_RESTARTS) {
                scheduleAutoRestart(lastConfig, rapidCrashCount)
                return
            } else {
                emitLog(
                    LogSource.STDERR,
                    "Auto-restart dihentikan sementara karena crash berulang $MAX_RAPID_CRASH_RESTARTS kali berturut-turut. Periksa tab Error Guide."
                )
            }
        }

        stopIfIdle()
    }

    private fun scheduleAutoRestart(config: BotProcessConfig, attempt: Int) {
        autoRestartJob?.cancel()
        autoRestartJob = serviceScope.launch {
            try {
                for (sec in AUTO_RESTART_DELAY_SECONDS downTo 1) {
                    if (!isActive || !_state.value.autoRestartEnabled || isStoppingAll.get()) {
                        _state.update { it.copy(autoRestartCountdownSec = null) }
                        stopIfIdle()
                        return@launch
                    }
                    _state.update {
                        it.copy(
                            autoRestartCountdownSec = sec,
                            autoRestartAttempt = attempt,
                            statusMessage = "Auto-restart ${config.projectName} dalam $sec detik..."
                        )
                    }
                    emitLog(
                        LogSource.SYSTEM,
                        "Auto-restart #${attempt}: menjalankan ulang \"${config.projectName}\" dalam $sec detik..."
                    )
                    refreshNotification()
                    delay(1_000L)
                }

                _state.update { it.copy(autoRestartCountdownSec = null) }
                if (!_state.value.autoRestartEnabled || isStoppingAll.get()) {
                    stopIfIdle()
                    return@launch
                }

                launchBotProcess(config, attempt = attempt)
            } catch (_: CancellationException) {
                _state.update { it.copy(autoRestartCountdownSec = null) }
            }
        }
    }

    private fun cancelAutoRestart(logMessage: String?) {
        val hadJob = autoRestartJob?.isActive == true
        autoRestartJob?.cancel()
        autoRestartJob = null
        if (_state.value.autoRestartCountdownSec != null || hadJob) {
            _state.update {
                it.copy(
                    autoRestartCountdownSec = null,
                    autoRestartAttempt = 0
                )
            }
            if (!logMessage.isNullOrBlank()) {
                emitLog(LogSource.SYSTEM, logMessage)
            }
        }
    }

    private fun setAutoRestartInternal(enabled: Boolean) {
        getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_RESTART, enabled)
            .apply()
        _state.update { current -> current.copy(autoRestartEnabled = enabled) }
    }

    private fun handleIncomingLog(source: LogSource, line: String) {
        val parsed = RustBridge.parseNodeErrorResult(line)
        val matchedError = if (parsed.matched) parsed else null
        val detectedPairing = if (source == LogSource.STDOUT || source == LogSource.STDERR) {
            extractPairingCode(line)
        } else {
            null
        }

        if (matchedError != null || detectedPairing != null) {
            _state.update { current ->
                current.copy(
                    lastError = matchedError ?: current.lastError,
                    latestPairingCode = detectedPairing ?: current.latestPairingCode
                )
            }
        }

        emitLog(source, line, matchedError)
    }

    private fun extractPairingCode(rawLine: String): String? {
        val clean = rawLine.replace(ANSI_ESCAPE_REGEX, "").trim()
        if (clean.isEmpty()) return null
        val labelMatch = PAIRING_LABEL_REGEX.find(clean)
        if (labelMatch != null) {
            return labelMatch.groupValues[1].uppercase(Locale.US)
        }
        val lower = clean.lowercase(Locale.US)
        if (lower.contains("pairing") || lower.contains("kode") || lower.contains("code")) {
            val codeMatch = PAIRING_CODE_REGEX.find(clean)
            if (codeMatch != null) {
                return codeMatch.groupValues[1].uppercase(Locale.US)
            }
        }
        return null
    }

    private fun sendInputInternal(text: String) {
        val runner = processRunner
        if (runner == null || !runner.isRunning() || !_state.value.botRunning) {
            emitLog(
                LogSource.SYSTEM,
                "Gagal mengirim input: tidak ada proses Node.js/Python yang sedang berjalan."
            )
            return
        }

        val sanitizedText = text.replace("\r\n", "\n").replace("\r", "\n")
        runCatching {
            stdinExecutor.execute {
                val result = runner.sendInput(sanitizedText)
                result.onSuccess {
                    emitLog(LogSource.STDIN, sanitizedText)
                }.onFailure { error ->
                    emitLog(
                        LogSource.STDERR,
                        error.message ?: "Gagal mengirim input ke proses."
                    )
                }
            }
        }.onFailure { error ->
            emitLog(
                LogSource.STDERR,
                "Gagal menjadwalkan input stdin: ${error.message ?: error::class.simpleName}"
            )
        }
    }

    private fun startResourceMonitor() {
        if (monitorJob?.isActive == true) {
            return
        }
        monitorJob = serviceScope.launch {
            var tick = 0
            while (isActive) {
                val snapshot = _state.value
                val isAnyRunning = snapshot.webServerRunning ||
                    snapshot.botRunning ||
                    snapshot.autoRestartCountdownSec != null
                if (!isAnyRunning) {
                    _state.update {
                        it.copy(uptimeSeconds = 0L, childRamMb = 0)
                    }
                    break
                }

                val now = System.currentTimeMillis()
                val earliestStart = listOfNotNull(
                    if (snapshot.webServerRunning) snapshot.webStartedAtMillis else null,
                    if (snapshot.botRunning) snapshot.botStartedAtMillis else null
                ).minOrNull()
                val uptimeSec = if (earliestStart != null && now >= earliestStart) {
                    (now - earliestStart) / 1_000L
                } else {
                    0L
                }

                val appRamMb = readAppRamMb()
                val childRamMb = if (snapshot.botRunning) {
                    readChildProcessRamMb(processRunner?.currentPid())
                } else {
                    0
                }

                _state.update { current ->
                    current.copy(
                        uptimeSeconds = uptimeSec,
                        appRamMb = appRamMb,
                        childRamMb = childRamMb
                    )
                }

                // Perbarui notifikasi tiap ~6 detik agar informatif tapi hemat baterai
                if (tick % 3 == 0) {
                    refreshNotification()
                }
                tick++
                delay(2_000L)
            }
        }
    }

    private fun stopResourceMonitor() {
        monitorJob?.cancel()
        monitorJob = null
    }

    private fun readAppRamMb(): Int {
        return try {
            val memInfo = Debug.MemoryInfo()
            Debug.getMemoryInfo(memInfo)
            val totalPssKb = memInfo.totalPss
            if (totalPssKb > 0) {
                totalPssKb / 1024
            } else {
                val runtime = Runtime.getRuntime()
                ((runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)).toInt()
            }
        } catch (_: Throwable) {
            val runtime = Runtime.getRuntime()
            ((runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)).toInt()
        }
    }

    private fun readChildProcessRamMb(pid: Long?): Int {
        if (pid == null || pid <= 0L) {
            return 0
        }
        return try {
            val statusFile = File("/proc/$pid/status")
            if (!statusFile.canRead()) {
                return 0
            }
            var rssKb = 0L
            statusFile.useLines { lines ->
                for (line in lines) {
                    if (line.startsWith("VmRSS:")) {
                        val number = line.substringAfter("VmRSS:")
                            .trim()
                            .substringBefore(' ')
                            .toLongOrNull()
                        if (number != null) {
                            rssKb = number
                        }
                        break
                    }
                }
            }
            (rssKb / 1024L).toInt()
        } catch (_: Throwable) {
            0
        }
    }

    private fun parseDotEnvFile(envFile: File): Map<String, String> {
        if (!envFile.isFile || !envFile.canRead()) {
            return emptyMap()
        }
        val result = LinkedHashMap<String, String>()
        runCatching {
            envFile.readLines(Charsets.UTF_8).forEach { rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("#")) {
                    return@forEach
                }
                val cleaned = if (line.startsWith("export ")) {
                    line.removePrefix("export ").trim()
                } else {
                    line
                }
                val eqIndex = cleaned.indexOf('=')
                if (eqIndex <= 0) {
                    return@forEach
                }
                val key = cleaned.substring(0, eqIndex).trim()
                if (key.isEmpty() || !key.matches(Regex("[A-Za-z_][A-Za-z0-9_]*"))) {
                    return@forEach
                }
                var value = cleaned.substring(eqIndex + 1).trim()
                if ((value.startsWith("\"") && value.endsWith("\"") && value.length >= 2) ||
                    (value.startsWith("'") && value.endsWith("'") && value.length >= 2)
                ) {
                    value = value.substring(1, value.length - 1)
                }
                result[key] = value
            }
        }
        return result
    }

    private fun startHistoryRecord(
        projectId: String,
        projectName: String,
        projectKind: ProjectKind,
        port: Int,
        startedAtMillis: Long,
        immediateStatus: HostingStatus = HostingStatus.RUNNING
    ): String {
        val entry = HostingHistoryEntry(
            id = UUID.randomUUID().toString(),
            projectId = projectId,
            projectName = projectName,
            projectKind = projectKind,
            port = port,
            startedAtMillis = startedAtMillis,
            stoppedAtMillis = if (immediateStatus == HostingStatus.RUNNING) null else startedAtMillis,
            durationMillis = 0L,
            status = immediateStatus
        )
        prependHistoryEntry(applicationContext, entry)
        return entry.id
    }

    private fun finishActiveWebHistory(status: HostingStatus) {
        val id = activeWebHistoryId ?: return
        activeWebHistoryId = null
        finalizeHistoryEntry(applicationContext, id, status)
    }

    private fun finishActiveBotHistory(status: HostingStatus) {
        val id = activeBotHistoryId ?: return
        activeBotHistoryId = null
        finalizeHistoryEntry(applicationContext, id, status)
    }

    private fun stopIfIdle() {
        val current = _state.value
        val waitingRestart = autoRestartJob?.isActive == true || current.autoRestartCountdownSec != null
        if (!current.webServerRunning &&
            !current.botRunning &&
            !waitingRestart &&
            pendingWebStartCount.get() == 0
        ) {
            stopResourceMonitor()
            releaseWakeLock()
            _state.update {
                it.copy(
                    mode = RunnerMode.IDLE,
                    wakeLockHeld = false,
                    uptimeSeconds = 0L,
                    childRamMb = 0
                )
            }
            removeForegroundAndStop()
        } else {
            refreshNotification()
        }
    }

    private fun removeForegroundAndStop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun updateWakeLock(enable: Boolean) {
        val lock = wakeLock
        var held = false
        if (enable && lock != null) {
            try {
                if (!lock.isHeld) {
                    lock.acquire()
                }
                held = lock.isHeld
                emitLog(LogSource.SYSTEM, "WakeLock diaktifkan (proses tetap hidup saat layar mati).")
            } catch (error: SecurityException) {
                held = false
                emitLog(LogSource.STDERR, "Izin WakeLock ditolak sistem: ${error.message}")
            }
        } else {
            releaseWakeLock()
        }

        _state.update { current ->
            current.copy(
                wakeLockEnabled = enable,
                wakeLockHeld = held
            )
        }
    }

    private fun releaseWakeLock() {
        val lock = wakeLock ?: return
        try {
            if (lock.isHeld) {
                lock.release()
            }
        } catch (_: RuntimeException) {
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "LocalRun Aktif",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menampilkan status server preview lokal dan bot yang sedang aktif."
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun promoteToForeground(notification: Notification) {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            }

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            }

            else -> {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun refreshNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(overrideText: String? = null): Notification {
        val current = _state.value

        val title = when (current.mode) {
            RunnerMode.WEB_SERVER -> "LocalRun • Web Server Aktif"
            RunnerMode.NODE_BOT -> "LocalRun • ${current.botProjectKind?.shortLabel ?: "Bot"} Aktif"
            RunnerMode.BOTH -> "LocalRun • Server & Bot Aktif"
            RunnerMode.IDLE -> if (current.autoRestartCountdownSec != null) {
                "LocalRun • Auto-Restart"
            } else {
                "LocalRun"
            }
        }

        val contentText = overrideText ?: buildStatusText(current)
        val totalRam = current.appRamMb + current.childRamMb
        val metricsParts = mutableListOf<String>()
        if (current.uptimeSeconds > 0L) {
            metricsParts.add("Up ${formatDurationCompact(current.uptimeSeconds)}")
        }
        if (totalRam > 0) {
            metricsParts.add("RAM ${totalRam}MB")
        }
        if (current.wakeLockHeld) {
            metricsParts.add("WakeLock")
        }

        val fullText = if (metricsParts.isEmpty()) {
            contentText
        } else {
            "$contentText\n${metricsParts.joinToString(" • ")}"
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, RunnerForegroundService::class.java).apply {
            action = ACTION_STOP_ALL
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            REQUEST_STOP_ALL,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(fullText))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop",
                stopPendingIntent
            )
            .build()
    }

    private fun buildStatusText(state: RunnerState): String {
        val countdown = state.autoRestartCountdownSec
        if (countdown != null && !state.botRunning) {
            return "Menjalankan ulang bot dalam ${countdown} detik..."
        }
        val parts = mutableListOf<String>()
        if (state.webServerRunning) {
            parts.add("Web: ${state.webServerUrl ?: "127.0.0.1:${state.webServerPort}"}")
        }
        if (state.botRunning) {
            parts.add("${state.botProjectKind?.shortLabel ?: "Bot"}: ${state.botProjectName ?: "Aktif"}")
        }
        return if (parts.isEmpty()) {
            state.statusMessage
        } else {
            parts.joinToString(" | ")
        }
    }

    private fun resolveMode(webRunning: Boolean, botRunning: Boolean): RunnerMode {
        return when {
            webRunning && botRunning -> RunnerMode.BOTH
            webRunning -> RunnerMode.WEB_SERVER
            botRunning -> RunnerMode.NODE_BOT
            else -> RunnerMode.IDLE
        }
    }

    private fun readStringMapFromBundle(bundle: Bundle?): Map<String, String> {
        if (bundle == null) {
            return emptyMap()
        }
        val map = LinkedHashMap<String, String>()
        for (key in bundle.keySet()) {
            val value = bundle.getString(key)
            if (value != null) {
                map[key] = value
            }
        }
        return map
    }

    /**
     * Wrapper ProcessBuilder untuk menjalankan binary Node.js atau Python embedded
     * dan membaca stdout/stderr secara real-time.
     */
    class ManagedProcessRunner(
        private val scope: CoroutineScope,
        private val onLog: (LogSource, String) -> Unit,
        private val onExit: (exitCode: Int, requestedStop: Boolean) -> Unit
    ) {
        private val lock = Any()
        private val stdinWriteLock = Any()
        private var process: Process? = null
        private var processPid: Long? = null
        private var stdinWriter: BufferedWriter? = null
        private var stdoutJob: Job? = null
        private var stderrJob: Job? = null
        private var watchJob: Job? = null
        private val stopRequested = AtomicBoolean(false)

        fun isRunning(): Boolean {
            synchronized(lock) {
                val proc = process ?: return false
                return isProcessAlive(proc)
            }
        }

        fun currentPid(): Long? {
            synchronized(lock) {
                return processPid
            }
        }

        fun sendInput(text: String): Result<Unit> {
            val targetProcess: Process
            val writer: BufferedWriter
            synchronized(lock) {
                val proc = process
                val currentWriter = stdinWriter
                if (proc == null || !isProcessAlive(proc) || currentWriter == null) {
                    return Result.failure(
                        IllegalStateException("Tidak ada proses aktif atau stream stdin sudah tertutup.")
                    )
                }
                targetProcess = proc
                writer = currentWriter
            }

            return synchronized(stdinWriteLock) {
                if (!isProcessAlive(targetProcess)) {
                    return@synchronized Result.failure(
                        IllegalStateException("Proses sudah berhenti sebelum input sempat dikirim.")
                    )
                }
                try {
                    writer.write(text)
                    writer.write("\n")
                    writer.flush()
                    Result.success(Unit)
                } catch (error: IOException) {
                    Result.failure(
                        IllegalStateException(
                            "Gagal menulis ke stdin (stream tertutup atau proses berhenti): ${error.message ?: "IOException"}"
                        )
                    )
                } catch (error: Throwable) {
                    Result.failure(
                        IllegalStateException(
                            "Gagal mengirim input ke stdin: ${error.message ?: error::class.simpleName}"
                        )
                    )
                }
            }
        }

        fun start(config: BotProcessConfig): Result<Unit> {
            synchronized(lock) {
                if (process != null && isProcessAlive(process!!)) {
                    return Result.failure(
                        IllegalStateException("Proses bot masih berjalan. Hentikan dulu sebelum menjalankan yang baru.")
                    )
                }

                val binaryFile = File(config.binaryPath)
                if (!binaryFile.exists() || !binaryFile.isFile) {
                    return Result.failure(
                        IllegalStateException("Binary ${config.runtimeKind.label} tidak ditemukan di: ${config.binaryPath}")
                    )
                }
                if (!binaryFile.canExecute()) {
                    val chmodOk = runCatching { binaryFile.setExecutable(true, true) }
                        .getOrDefault(false)
                    if (!chmodOk && !binaryFile.canExecute()) {
                        return Result.failure(
                            IllegalStateException("Binary ${config.runtimeKind.label} tidak memiliki izin eksekusi: ${config.binaryPath}")
                        )
                    }
                }

                val scriptFile = File(config.scriptPath)
                if (!scriptFile.exists() || !scriptFile.isFile) {
                    return Result.failure(
                        IllegalStateException("File script tidak ditemukan di: ${config.scriptPath}")
                    )
                }

                val workDir = File(config.workingDir)
                if (!workDir.exists() || !workDir.isDirectory) {
                    return Result.failure(
                        IllegalStateException("Folder kerja tidak ditemukan di: ${config.workingDir}")
                    )
                }

                val command = ArrayList<String>(2 + config.args.size)
                command.add(binaryFile.absolutePath)
                command.add(scriptFile.absolutePath)
                command.addAll(config.args)

                val builder = ProcessBuilder(command)
                    .directory(workDir)
                    .redirectErrorStream(false)

                val env = builder.environment()
                // Arahkan HOME, XDG, dan TMP ke folder internal writable agar tidak kena EACCES
                val resolvedHome = config.homeDir?.takeIf { it.isNotBlank() } ?: workDir.absolutePath
                val homeFile = File(resolvedHome)
                runCatching { homeFile.mkdirs() }
                env["HOME"] = resolvedHome

                val configHome = File(homeFile, ".config")
                runCatching { configHome.mkdirs() }
                env["XDG_CONFIG_HOME"] = configHome.absolutePath

                if (!config.tempDir.isNullOrBlank()) {
                    val tempDirFile = File(config.tempDir)
                    runCatching { tempDirFile.mkdirs() }
                    env["TMPDIR"] = config.tempDir
                    env["TMP"] = config.tempDir
                    val xdgCache = File(tempDirFile, "xdg-cache")
                    runCatching { xdgCache.mkdirs() }
                    env["XDG_CACHE_HOME"] = xdgCache.absolutePath
                }

                when (config.runtimeKind) {
                    RuntimeKind.NODE -> {
                        env["NODE_ENV"] = config.envVars["NODE_ENV"] ?: "production"
                        env["NODE"] = binaryFile.absolutePath
                        env["npm_config_script_shell"] = "/system/bin/sh"
                        env["npm_config_update_notifier"] = "false"
                        env["npm_config_fund"] = "false"
                        env["npm_config_audit"] = "false"
                        env["npm_config_userconfig"] = File(homeFile, ".npmrc").absolutePath
                        if (!config.tempDir.isNullOrBlank()) {
                            val npmCacheDir = File(config.tempDir, "npm-cache")
                            runCatching { npmCacheDir.mkdirs() }
                            env["npm_config_cache"] = npmCacheDir.absolutePath
                            env["npm_config_tmp"] = config.tempDir
                        }
                    }

                    RuntimeKind.PYTHON -> {
                        env["PYTHONUNBUFFERED"] = "1"
                        env["PYTHONDONTWRITEBYTECODE"] = "1"
                    }

                    RuntimeKind.STATIC -> Unit
                }

                val pathEntries = LinkedHashSet<String>()
                if (!config.runtimeBinDir.isNullOrBlank()) {
                    pathEntries.add(config.runtimeBinDir)
                }
                if (!config.nativeLibraryDir.isNullOrBlank()) {
                    pathEntries.add(config.nativeLibraryDir)
                }
                val binParent = binaryFile.parent
                if (!binParent.isNullOrBlank()) {
                    pathEntries.add(binParent)
                }
                val existingPath = env["PATH"].orEmpty()
                if (existingPath.isNotBlank()) {
                    pathEntries.addAll(existingPath.split(':').filter { it.isNotBlank() })
                }
                if (pathEntries.isNotEmpty()) {
                    env["PATH"] = pathEntries.joinToString(":")
                }

                val ldPaths = LinkedHashSet<String>()
                if (!config.nativeLibraryDir.isNullOrBlank()) {
                    ldPaths.add(config.nativeLibraryDir)
                }
                if (!binParent.isNullOrBlank()) {
                    ldPaths.add(binParent)
                }
                val existingLd = env["LD_LIBRARY_PATH"].orEmpty()
                if (existingLd.isNotBlank()) {
                    ldPaths.addAll(existingLd.split(':').filter { it.isNotBlank() })
                }
                if (ldPaths.isNotEmpty()) {
                    env["LD_LIBRARY_PATH"] = ldPaths.joinToString(":")
                }

                for ((key, value) in config.envVars) {
                    env[key] = value
                }

                stopRequested.set(false)

                val startedProcess = try {
                    builder.start()
                } catch (error: Throwable) {
                    return Result.failure(
                        IllegalStateException(
                            "Gagal menjalankan ${config.runtimeKind.label}: ${error.message ?: error::class.simpleName}"
                        )
                    )
                }

                process = startedProcess
                processPid = extractPidSafely(startedProcess)
                stdinWriter = runCatching {
                    BufferedWriter(OutputStreamWriter(startedProcess.outputStream, Charsets.UTF_8))
                }.getOrNull()
                stdoutJob = scope.launch {
                    readStreamLoop(startedProcess.inputStream, LogSource.STDOUT)
                }
                stderrJob = scope.launch {
                    readStreamLoop(startedProcess.errorStream, LogSource.STDERR)
                }
                watchJob = scope.launch {
                    val exitCode = try {
                        startedProcess.waitFor()
                    } catch (_: InterruptedException) {
                        -1
                    } catch (_: CancellationException) {
                        return@launch
                    }

                    stdoutJob?.join()
                    stderrJob?.join()

                    val wasRequested = stopRequested.get()
                    val writerToClose: BufferedWriter?
                    synchronized(lock) {
                        if (process === startedProcess) {
                            process = null
                            processPid = null
                            writerToClose = stdinWriter
                            stdinWriter = null
                            stdoutJob = null
                            stderrJob = null
                            watchJob = null
                        } else {
                            writerToClose = null
                        }
                    }
                    closeStdinWriterSafely(writerToClose)
                    onExit(exitCode, wasRequested)
                }

                return Result.success(Unit)
            }
        }

        suspend fun stopGracefully(timeoutMillis: Long = 3_000L) {
            val targetProcess: Process?
            val writerToClose: BufferedWriter?
            val currentWatch: Job?
            synchronized(lock) {
                stopRequested.set(true)
                targetProcess = process
                writerToClose = stdinWriter
                stdinWriter = null
                currentWatch = watchJob
            }

            if (targetProcess == null) {
                closeStdinWriterSafely(writerToClose)
                return
            }

            if (writerToClose != null) {
                closeStdinWriterSafely(writerToClose)
            } else {
                try {
                    targetProcess.outputStream.close()
                } catch (_: Throwable) {
                }
            }

            targetProcess.destroy()

            val pollStepMs = 100L
            var waitedMs = 0L
            while (waitedMs < timeoutMillis && isProcessAlive(targetProcess)) {
                delay(pollStepMs)
                waitedMs += pollStepMs
            }

            if (isProcessAlive(targetProcess)) {
                targetProcess.destroyForcibly()
            }

            currentWatch?.join()
        }

        fun forceKillSync() {
            val targetProcess: Process?
            val writerToClose: BufferedWriter?
            synchronized(lock) {
                stopRequested.set(true)
                targetProcess = process
                writerToClose = stdinWriter
                stdinWriter = null
                process = null
                processPid = null
                stdoutJob?.cancel()
                stderrJob?.cancel()
                watchJob?.cancel()
                stdoutJob = null
                stderrJob = null
                watchJob = null
            }

            if (targetProcess != null && isProcessAlive(targetProcess)) {
                try {
                    targetProcess.destroyForcibly()
                } catch (_: Throwable) {
                }
            }
            closeStdinWriterSafely(writerToClose)
        }

        private fun closeStdinWriterSafely(writer: BufferedWriter?) {
            if (writer == null) {
                return
            }
            try {
                writer.close()
            } catch (_: Throwable) {
            }
        }

        private suspend fun readStreamLoop(stream: InputStream, source: LogSource) {
            try {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                    while (scope.isActive) {
                        val line = reader.readLine() ?: break
                        onLog(source, line)
                    }
                }
            } catch (_: CancellationException) {
            } catch (error: Throwable) {
                if (!stopRequested.get()) {
                    onLog(LogSource.SYSTEM, "Stream $source terputus: ${error.message}")
                }
            }
        }

        private fun isProcessAlive(target: Process): Boolean {
            return try {
                target.exitValue()
                false
            } catch (_: IllegalThreadStateException) {
                true
            }
        }

        private fun extractPidSafely(target: Process): Long? {
            return runCatching {
                val field = target.javaClass.getDeclaredField("pid")
                field.isAccessible = true
                when (val raw = field.get(target)) {
                    is Int -> raw.toLong()
                    is Long -> raw
                    else -> null
                }
            }.getOrNull()
        }
    }

    companion object {
        const val CHANNEL_ID = "localrun_runner_channel"
        const val NOTIFICATION_ID = 1001

        private const val WAKELOCK_TAG = "LocalRun::RunnerWakeLock"
        private const val REQUEST_OPEN_APP = 100
        private const val REQUEST_STOP_ALL = 101
        private const val MAX_LOG_HISTORY = 600
        private const val MAX_HOSTING_HISTORY = 100

        private const val AUTO_RESTART_DELAY_SECONDS = 4
        private const val MAX_RAPID_CRASH_RESTARTS = 5
        private const val STABLE_RUN_THRESHOLD_MS = 30_000L

        private const val PREFS_SETTINGS = "localrun_runner_settings"
        private const val KEY_AUTO_RESTART = "auto_restart_enabled"

        private const val PREFS_HISTORY = "localrun_hosting_history"
        private const val KEY_HISTORY_JSON = "history_json"

        const val ACTION_START_WEB = "com.localrun.app.action.START_WEB"
        const val ACTION_RESTART_WEB = "com.localrun.app.action.RESTART_WEB"
        const val ACTION_STOP_WEB = "com.localrun.app.action.STOP_WEB"
        const val ACTION_START_BOT = "com.localrun.app.action.START_BOT"
        const val ACTION_STOP_BOT = "com.localrun.app.action.STOP_BOT"
        const val ACTION_STOP_ALL = "com.localrun.app.action.STOP_ALL"
        const val ACTION_SET_WAKELOCK = "com.localrun.app.action.SET_WAKELOCK"
        const val ACTION_SET_AUTO_RESTART = "com.localrun.app.action.SET_AUTO_RESTART"

        const val EXTRA_WEB_ROOT_DIR = "extra_web_root_dir"
        const val EXTRA_WEB_PORT = "extra_web_port"
        const val EXTRA_WEB_BIND_LAN = "extra_web_bind_lan"
        const val EXTRA_PROJECT_ID = "extra_project_id"
        const val EXTRA_PROJECT_NAME = "extra_project_name"
        const val EXTRA_PROJECT_KIND = "extra_project_kind"
        const val EXTRA_RUNTIME_KIND = "extra_runtime_kind"
        const val EXTRA_NODE_BINARY_PATH = "extra_node_binary_path"
        const val EXTRA_BOT_SCRIPT_PATH = "extra_bot_script_path"
        const val EXTRA_BOT_WORKING_DIR = "extra_bot_working_dir"
        const val EXTRA_BOT_PROJECT_NAME = "extra_bot_project_name"
        const val EXTRA_BOT_ARGS = "extra_bot_args"
        const val EXTRA_BOT_ENV = "extra_bot_env"
        const val EXTRA_ENABLE_WAKELOCK = "extra_enable_wakelock"
        const val EXTRA_AUTO_RESTART = "extra_auto_restart"
        const val EXTRA_IS_ONE_SHOT = "extra_is_one_shot"

        private val ANSI_ESCAPE_REGEX = Regex("\\u001B\\[[0-9;]*[A-Za-z]")
        private val PAIRING_LABEL_REGEX = Regex(
            "(?:pairing\\s*code|kode\\s*pairing)\\s*[:=\\-]?\\s*([A-Z0-9]{4}-[A-Z0-9]{4})",
            RegexOption.IGNORE_CASE
        )
        private val PAIRING_CODE_REGEX = Regex("\\b([A-Z0-9]{4}-[A-Z0-9]{4})\\b")

        fun resolveLocalLanIp(): String? {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
                var fallback: String? = null
                while (interfaces.hasMoreElements()) {
                    val iface = interfaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                            val ip = addr.hostAddress ?: continue
                            if (iface.name.startsWith("wlan", ignoreCase = true) ||
                                iface.name.startsWith("ap", ignoreCase = true)
                            ) {
                                return@runCatching ip
                            }
                            if (fallback == null) {
                                fallback = ip
                            }
                        }
                    }
                }
                fallback
            }.getOrNull()
        }

        private val logIdCounter = AtomicLong(1L)
        private val historyLock = Any()
        private var historyLoaded = false

        private val _state = MutableStateFlow(RunnerState())
        val state: StateFlow<RunnerState> = _state.asStateFlow()

        private val _logs = MutableSharedFlow<LogEntry>(
            replay = 0,
            extraBufferCapacity = 256
        )
        val logs: SharedFlow<LogEntry> = _logs.asSharedFlow()

        private val _logHistory = MutableStateFlow<List<LogEntry>>(emptyList())
        val logHistory: StateFlow<List<LogEntry>> = _logHistory.asStateFlow()

        private val _hostingHistory = MutableStateFlow<List<HostingHistoryEntry>>(emptyList())
        val hostingHistory: StateFlow<List<HostingHistoryEntry>> = _hostingHistory.asStateFlow()

        @Volatile
        private var activeInstance: RunnerForegroundService? = null

        @Volatile
        var onLogListener: ((LogEntry) -> Unit)? = null

        fun sendInput(text: String) {
            val service = activeInstance
            if (service == null) {
                emitLog(
                    LogSource.SYSTEM,
                    "Gagal mengirim input: layanan runner belum aktif."
                )
                return
            }
            service.sendInputInternal(text)
        }

        fun emitLog(
            source: LogSource,
            rawText: String,
            parsedError: RustBridge.ParsedNodeError? = null
        ) {
            val entry = LogEntry(
                id = logIdCounter.getAndIncrement(),
                timestampMillis = System.currentTimeMillis(),
                source = source,
                rawText = rawText,
                parsedError = parsedError
            )
            _logHistory.update { current ->
                val updated = current + entry
                if (updated.size > MAX_LOG_HISTORY) {
                    updated.takeLast(MAX_LOG_HISTORY)
                } else {
                    updated
                }
            }
            _logs.tryEmit(entry)
            onLogListener?.invoke(entry)
        }

        fun clearLogs() {
            _logHistory.value = emptyList()
            _state.update { current -> current.copy(lastError = null) }
        }

        fun ensureHistoryLoaded(context: Context) {
            synchronized(historyLock) {
                if (historyLoaded) {
                    return
                }
                historyLoaded = true
                val prefs = context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                val raw = prefs.getString(KEY_HISTORY_JSON, null)
                val loaded = mutableListOf<HostingHistoryEntry>()
                if (!raw.isNullOrBlank()) {
                    runCatching {
                        val array = JSONArray(raw)
                        for (i in 0 until array.length()) {
                            val obj = array.getJSONObject(i)
                            val kind = parseProjectKindSafe(obj.optString("project_kind", ProjectKind.STATIC_WEB.name))
                            val status = runCatching {
                                HostingStatus.valueOf(obj.optString("status", HostingStatus.STOPPED.name))
                            }.getOrDefault(HostingStatus.STOPPED)
                            loaded.add(
                                HostingHistoryEntry(
                                    id = obj.getString("id"),
                                    projectId = obj.optString("project_id", ""),
                                    projectName = obj.optString("project_name", "Proyek"),
                                    projectKind = kind,
                                    port = obj.optInt("port", 0),
                                    startedAtMillis = obj.optLong("started_at", System.currentTimeMillis()),
                                    stoppedAtMillis = if (obj.has("stopped_at") && !obj.isNull("stopped_at")) {
                                        obj.optLong("stopped_at")
                                    } else {
                                        null
                                    },
                                    durationMillis = obj.optLong("duration_ms", 0L),
                                    status = status
                                )
                            )
                        }
                    }
                }
                _hostingHistory.value = loaded
            }
        }

        fun clearHostingHistory(context: Context) {
            synchronized(historyLock) {
                historyLoaded = true
                val keepRunning = _hostingHistory.value.filter { it.status == HostingStatus.RUNNING }
                _hostingHistory.value = keepRunning
                persistHistoryLocked(context, keepRunning)
            }
        }

        private fun closeDanglingRunningHistory(context: Context) {
            synchronized(historyLock) {
                val now = System.currentTimeMillis()
                var changed = false
                val updated = _hostingHistory.value.map { entry ->
                    if (entry.status == HostingStatus.RUNNING) {
                        changed = true
                        entry.copy(
                            stoppedAtMillis = now,
                            durationMillis = (now - entry.startedAtMillis).coerceAtLeast(0L),
                            status = HostingStatus.STOPPED
                        )
                    } else {
                        entry
                    }
                }
                if (changed) {
                    _hostingHistory.value = updated
                    persistHistoryLocked(context, updated)
                }
            }
        }

        private fun prependHistoryEntry(context: Context, entry: HostingHistoryEntry) {
            synchronized(historyLock) {
                val updated = (listOf(entry) + _hostingHistory.value).take(MAX_HOSTING_HISTORY)
                _hostingHistory.value = updated
                persistHistoryLocked(context, updated)
            }
        }

        private fun finalizeHistoryEntry(context: Context, id: String, status: HostingStatus) {
            synchronized(historyLock) {
                val now = System.currentTimeMillis()
                val updated = _hostingHistory.value.map { entry ->
                    if (entry.id == id && entry.status == HostingStatus.RUNNING) {
                        entry.copy(
                            stoppedAtMillis = now,
                            durationMillis = (now - entry.startedAtMillis).coerceAtLeast(0L),
                            status = status
                        )
                    } else {
                        entry
                    }
                }
                _hostingHistory.value = updated
                persistHistoryLocked(context, updated)
            }
        }

        private fun persistHistoryLocked(context: Context, entries: List<HostingHistoryEntry>) {
            val array = JSONArray()
            for (item in entries) {
                val obj = JSONObject().apply {
                    put("id", item.id)
                    put("project_id", item.projectId)
                    put("project_name", item.projectName)
                    put("project_kind", item.projectKind.name)
                    put("port", item.port)
                    put("started_at", item.startedAtMillis)
                    if (item.stoppedAtMillis != null) {
                        put("stopped_at", item.stoppedAtMillis)
                    }
                    put("duration_ms", item.durationMillis)
                    put("status", item.status.name)
                }
                array.put(obj)
            }
            context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_HISTORY_JSON, array.toString())
                .apply()
        }

        private fun parseProjectKindSafe(raw: String): ProjectKind {
            return when (raw) {
                "NODE_BOT" -> ProjectKind.WA_BOT
                else -> runCatching { ProjectKind.valueOf(raw) }.getOrDefault(ProjectKind.STATIC_WEB)
            }
        }

        fun formatDurationCompact(totalSeconds: Long): String {
            val clamped = totalSeconds.coerceAtLeast(0L)
            val hours = clamped / 3600L
            val minutes = (clamped % 3600L) / 60L
            val seconds = clamped % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%dj %02dm %02dd", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }

        fun startWebServer(
            context: Context,
            rootDir: String,
            port: Int = LocalProject.DEFAULT_WEB_PORT,
            projectId: String = "",
            projectName: String = "Website Statis",
            enableWakeLock: Boolean = false,
            bindLan: Boolean = false
        ) {
            val intent = Intent(context, RunnerForegroundService::class.java).apply {
                action = ACTION_START_WEB
                putExtra(EXTRA_WEB_ROOT_DIR, rootDir)
                putExtra(EXTRA_WEB_PORT, port)
                putExtra(EXTRA_PROJECT_ID, projectId)
                putExtra(EXTRA_PROJECT_NAME, projectName)
                putExtra(EXTRA_ENABLE_WAKELOCK, enableWakeLock)
                putExtra(EXTRA_WEB_BIND_LAN, bindLan)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun restartWebServer(
            context: Context,
            rootDir: String,
            port: Int = LocalProject.DEFAULT_WEB_PORT,
            projectId: String = "",
            projectName: String = "Website Statis",
            enableWakeLock: Boolean = false,
            bindLan: Boolean = false
        ) {
            val intent = Intent(context, RunnerForegroundService::class.java).apply {
                action = ACTION_RESTART_WEB
                putExtra(EXTRA_WEB_ROOT_DIR, rootDir)
                putExtra(EXTRA_WEB_PORT, port)
                putExtra(EXTRA_PROJECT_ID, projectId)
                putExtra(EXTRA_PROJECT_NAME, projectName)
                putExtra(EXTRA_ENABLE_WAKELOCK, enableWakeLock)
                putExtra(EXTRA_WEB_BIND_LAN, bindLan)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopWebServer(context: Context) {
            val intent = Intent(context, RunnerForegroundService::class.java).apply {
                action = ACTION_STOP_WEB
            }
            context.startService(intent)
        }

        fun startBotProcess(
            context: Context,
            binaryPath: String,
            scriptPath: String,
            workingDir: String? = null,
            projectId: String = "",
            projectName: String = "Bot",
            projectKind: ProjectKind = ProjectKind.WA_BOT,
            runtimeKind: RuntimeKind = RuntimeKind.NODE,
            port: Int = LocalProject.DEFAULT_BOT_PORT,
            args: List<String> = emptyList(),
            envVars: Map<String, String> = emptyMap(),
            enableWakeLock: Boolean = true,
            autoRestart: Boolean = false,
            isOneShot: Boolean = false
        ) {
            val envBundle = Bundle().apply {
                for ((key, value) in envVars) {
                    putString(key, value)
                }
            }
            val intent = Intent(context, RunnerForegroundService::class.java).apply {
                action = ACTION_START_BOT
                putExtra(EXTRA_NODE_BINARY_PATH, binaryPath)
                putExtra(EXTRA_BOT_SCRIPT_PATH, scriptPath)
                putExtra(EXTRA_BOT_WORKING_DIR, workingDir)
                putExtra(EXTRA_PROJECT_ID, projectId)
                putExtra(EXTRA_BOT_PROJECT_NAME, projectName)
                putExtra(EXTRA_PROJECT_KIND, projectKind.name)
                putExtra(EXTRA_RUNTIME_KIND, runtimeKind.name)
                putExtra(EXTRA_WEB_PORT, port)
                putStringArrayListExtra(EXTRA_BOT_ARGS, ArrayList(args))
                putExtra(EXTRA_BOT_ENV, envBundle)
                putExtra(EXTRA_ENABLE_WAKELOCK, enableWakeLock)
                putExtra(EXTRA_AUTO_RESTART, autoRestart)
                putExtra(EXTRA_IS_ONE_SHOT, isOneShot)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopNodeBot(context: Context) {
            val intent = Intent(context, RunnerForegroundService::class.java).apply {
                action = ACTION_STOP_BOT
            }
            context.startService(intent)
        }

        fun setWakeLock(context: Context, enabled: Boolean) {
            val intent = Intent(context, RunnerForegroundService::class.java).apply {
                action = ACTION_SET_WAKELOCK
                putExtra(EXTRA_ENABLE_WAKELOCK, enabled)
            }
            context.startService(intent)
        }

        fun setAutoRestart(context: Context, enabled: Boolean) {
            val intent = Intent(context, RunnerForegroundService::class.java).apply {
                action = ACTION_SET_AUTO_RESTART
                putExtra(EXTRA_AUTO_RESTART, enabled)
            }
            context.startService(intent)
        }

        fun stopAll(context: Context) {
            val intent = Intent(context, RunnerForegroundService::class.java).apply {
                action = ACTION_STOP_ALL
            }
            context.startService(intent)
        }
    }
}
