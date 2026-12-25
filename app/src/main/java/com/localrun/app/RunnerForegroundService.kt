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
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Foreground Service utama LocalRun untuk menjalankan:
 * 1. Local HTTP static web server (via RustBridge).
 * 2. Runtime Node.js embedded untuk bot WhatsApp / script JS (via ProcessBuilder).
 *
 * Menyediakan notifikasi persisten dengan tombol aksi "Stop", opsi WakeLock,
 * serta stream log real-time via SharedFlow/StateFlow dan callback opsional.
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
        SYSTEM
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
        val botRunning: Boolean = false,
        val botScriptPath: String? = null,
        val botProjectName: String? = null,
        val wakeLockEnabled: Boolean = false,
        val wakeLockHeld: Boolean = false,
        val lastError: RustBridge.ParsedNodeError? = null,
        val statusMessage: String = "Siap dijalankan."
    )

    data class NodeProcessConfig(
        val nodeBinaryPath: String,
        val scriptPath: String,
        val workingDir: String,
        val projectName: String = "Bot WhatsApp",
        val args: List<String> = emptyList(),
        val envVars: Map<String, String> = emptyMap(),
        val nativeLibraryDir: String? = null,
        val tempDir: String? = null
    )

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val webServerMutex = Mutex()
    private val pendingWebStartCount = AtomicInteger(0)
    private var wakeLock: PowerManager.WakeLock? = null
    private var nodeRunner: NodeProcessRunner? = null
    private var isStoppingAll = AtomicBoolean(false)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            WAKELOCK_TAG
        ).apply {
            setReferenceCounted(false)
        }
        nodeRunner = NodeProcessRunner(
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
                val port = intent.getIntExtra(EXTRA_WEB_PORT, 0)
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
                            // Pastikan server lama benar-benar berhenti sebelum bind proyek baru
                            if (_state.value.webServerRunning || action == ACTION_RESTART_WEB) {
                                val stopped = RustBridge.stopWebServerResult()
                                if (stopped.message.isNotBlank()) {
                                    emitLog(LogSource.SYSTEM, stopped.message)
                                }
                            }

                            emitLog(
                                LogSource.SYSTEM,
                                "Membuka web server untuk root: $rootDir (port $port)"
                            )

                            val result = RustBridge.startWebServerResult(rootDir, port)
                            if (result.ok && result.running) {
                                val effectiveRoot = result.rootDir ?: rootDir
                                _state.update { current ->
                                    val newMode = resolveMode(webRunning = true, botRunning = current.botRunning)
                                    current.copy(
                                        mode = newMode,
                                        webServerRunning = true,
                                        webServerUrl = result.url,
                                        webServerPort = result.port,
                                        webRootDir = effectiveRoot,
                                        statusMessage = result.message
                                    )
                                }
                                emitLog(LogSource.SYSTEM, result.message)
                                refreshNotification()
                            } else {
                                _state.update { current ->
                                    current.copy(
                                        webServerRunning = false,
                                        webServerUrl = null,
                                        webServerPort = 0,
                                        webRootDir = null,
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
                        val result = RustBridge.stopWebServerResult()
                        _state.update { current ->
                            val newMode = resolveMode(webRunning = false, botRunning = current.botRunning)
                            current.copy(
                                mode = newMode,
                                webServerRunning = false,
                                webServerUrl = null,
                                webServerPort = 0,
                                webRootDir = null,
                                statusMessage = result.message
                            )
                        }
                        emitLog(LogSource.SYSTEM, result.message)
                    }
                    stopIfIdle()
                }
            }

            ACTION_START_BOT -> {
                val nodeBinaryPath = intent.getStringExtra(EXTRA_NODE_BINARY_PATH)
                val scriptPath = intent.getStringExtra(EXTRA_BOT_SCRIPT_PATH)
                val workingDir = intent.getStringExtra(EXTRA_BOT_WORKING_DIR)
                val projectName = intent.getStringExtra(EXTRA_BOT_PROJECT_NAME) ?: "Bot WhatsApp"
                val args = intent.getStringArrayListExtra(EXTRA_BOT_ARGS) ?: emptyList()
                val envVars = readStringMapFromBundle(intent.getBundleExtra(EXTRA_BOT_ENV))
                val enableWakeLock = intent.getBooleanExtra(EXTRA_ENABLE_WAKELOCK, true)

                if (nodeBinaryPath.isNullOrBlank() || scriptPath.isNullOrBlank()) {
                    emitLog(LogSource.SYSTEM, "Path binary Node.js atau script bot belum diatur.")
                    stopIfIdle()
                    return START_NOT_STICKY
                }

                val resolvedWorkDir = if (workingDir.isNullOrBlank()) {
                    File(scriptPath).parent ?: filesDir.absolutePath
                } else {
                    workingDir
                }

                isStoppingAll.set(false)
                promoteToForeground(buildNotification("Menjalankan $projectName..."))
                updateWakeLock(enableWakeLock)

                val config = NodeProcessConfig(
                    nodeBinaryPath = nodeBinaryPath,
                    scriptPath = scriptPath,
                    workingDir = resolvedWorkDir,
                    projectName = projectName,
                    args = args,
                    envVars = envVars,
                    nativeLibraryDir = applicationInfo.nativeLibraryDir,
                    tempDir = cacheDir.absolutePath
                )

                serviceScope.launch {
                    val startResult = nodeRunner?.start(config)
                        ?: Result.failure(IllegalStateException("NodeProcessRunner belum siap."))

                    startResult.onSuccess {
                        _state.update { current ->
                            val newMode = resolveMode(webRunning = current.webServerRunning, botRunning = true)
                            current.copy(
                                mode = newMode,
                                botRunning = true,
                                botScriptPath = scriptPath,
                                botProjectName = projectName,
                                lastError = null,
                                statusMessage = "$projectName sedang berjalan."
                            )
                        }
                        emitLog(LogSource.SYSTEM, "Proses Node.js dimulai: $projectName ($scriptPath)")
                        refreshNotification()
                    }.onFailure { error ->
                        val message = error.message ?: "Gagal menjalankan runtime Node.js."
                        _state.update { current ->
                            current.copy(
                                botRunning = false,
                                statusMessage = message
                            )
                        }
                        emitLog(LogSource.STDERR, message)
                        stopIfIdle()
                    }
                }
            }

            ACTION_STOP_BOT -> {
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

            ACTION_STOP_ALL -> {
                stopAllInternal()
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseWakeLock()
        nodeRunner?.forceKillSync()
        if (_state.value.webServerRunning) {
            RustBridge.stopWebServerResult()
        }
        _state.update {
            RunnerState(
                mode = RunnerMode.IDLE,
                webServerRunning = false,
                botRunning = false,
                wakeLockEnabled = false,
                wakeLockHeld = false,
                statusMessage = "Layanan LocalRun dihentikan."
            )
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun stopBotInternal() {
        val runner = nodeRunner ?: return
        if (!runner.isRunning() && !_state.value.botRunning) {
            return
        }
        emitLog(LogSource.SYSTEM, "Menghentikan proses bot Node.js...")
        runner.stopGracefully(timeoutMillis = 3_000L)
        _state.update { current ->
            val newMode = resolveMode(webRunning = current.webServerRunning, botRunning = false)
            current.copy(
                mode = newMode,
                botRunning = false,
                botScriptPath = null,
                botProjectName = null,
                statusMessage = "Proses bot dihentikan."
            )
        }
    }

    private fun stopAllInternal() {
        if (!isStoppingAll.compareAndSet(false, true)) {
            return
        }
        serviceScope.launch {
            emitLog(LogSource.SYSTEM, "Menghentikan seluruh proses LocalRun...")
            stopBotInternal()

            val serverResult = RustBridge.stopWebServerResult()
            if (serverResult.message.isNotBlank()) {
                emitLog(LogSource.SYSTEM, serverResult.message)
            }

            releaseWakeLock()
            _state.update {
                RunnerState(
                    mode = RunnerMode.IDLE,
                    webServerRunning = false,
                    webServerUrl = null,
                    webServerPort = 0,
                    webRootDir = null,
                    botRunning = false,
                    botScriptPath = null,
                    botProjectName = null,
                    wakeLockEnabled = false,
                    wakeLockHeld = false,
                    lastError = it.lastError,
                    statusMessage = "Semua proses dihentikan."
                )
            }

            removeForegroundAndStop()
        }
    }

    private fun handleBotExited(exitCode: Int, requestedStop: Boolean) {
        val projectLabel = _state.value.botProjectName ?: "Bot WhatsApp"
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
                botProjectName = null,
                statusMessage = message
            )
        }

        val source = if (!requestedStop && exitCode != 0) LogSource.STDERR else LogSource.SYSTEM
        emitLog(source, message)
        stopIfIdle()
    }

    private fun handleIncomingLog(source: LogSource, line: String) {
        val parsed = RustBridge.parseNodeErrorResult(line)
        val matchedError = if (parsed.matched) parsed else null

        if (matchedError != null) {
            _state.update { current -> current.copy(lastError = matchedError) }
        }

        emitLog(source, line, matchedError)
    }

    private fun stopIfIdle() {
        val current = _state.value
        if (!current.webServerRunning && !current.botRunning && pendingWebStartCount.get() == 0) {
            releaseWakeLock()
            _state.update {
                it.copy(
                    mode = RunnerMode.IDLE,
                    wakeLockHeld = false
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
        } catch (error: RuntimeException) {
            // WakeLock mungkin sudah dilepas oleh sistem
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "LocalRun Aktif",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menampilkan status server preview lokal dan bot WhatsApp yang sedang aktif."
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
            RunnerMode.NODE_BOT -> "LocalRun • Bot WhatsApp Aktif"
            RunnerMode.BOTH -> "LocalRun • Server & Bot Aktif"
            RunnerMode.IDLE -> "LocalRun"
        }

        val contentText = overrideText ?: buildStatusText(current)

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

        val wakeLockSuffix = if (current.wakeLockHeld) " • WakeLock ON" else ""

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(contentText + wakeLockSuffix)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText + wakeLockSuffix))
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
        val parts = mutableListOf<String>()
        if (state.webServerRunning) {
            parts.add("Web: ${state.webServerUrl ?: "127.0.0.1:${state.webServerPort}"}")
        }
        if (state.botRunning) {
            parts.add("Bot: ${state.botProjectName ?: "Node.js"}")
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
     * Wrapper ProcessBuilder untuk menjalankan binary Node.js embedded
     * dan membaca stdout/stderr secara real-time.
     */
    class NodeProcessRunner(
        private val scope: CoroutineScope,
        private val onLog: (LogSource, String) -> Unit,
        private val onExit: (exitCode: Int, requestedStop: Boolean) -> Unit
    ) {
        private val lock = Any()
        private var process: Process? = null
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

        fun start(config: NodeProcessConfig): Result<Unit> {
            synchronized(lock) {
                if (process != null && isProcessAlive(process!!)) {
                    return Result.failure(
                        IllegalStateException("Proses Node.js masih berjalan. Hentikan dulu sebelum menjalankan yang baru.")
                    )
                }

                val nodeBinary = File(config.nodeBinaryPath)
                if (!nodeBinary.exists() || !nodeBinary.isFile) {
                    return Result.failure(
                        IllegalStateException("Binary Node.js tidak ditemukan di: ${config.nodeBinaryPath}")
                    )
                }
                if (!nodeBinary.canExecute()) {
                    val chmodOk = nodeBinary.setExecutable(true, true)
                    if (!chmodOk && !nodeBinary.canExecute()) {
                        return Result.failure(
                            IllegalStateException("Binary Node.js tidak memiliki izin eksekusi: ${config.nodeBinaryPath}")
                        )
                    }
                }

                val scriptFile = File(config.scriptPath)
                if (!scriptFile.exists() || !scriptFile.isFile) {
                    return Result.failure(
                        IllegalStateException("File script bot tidak ditemukan di: ${config.scriptPath}")
                    )
                }

                val workDir = File(config.workingDir)
                if (!workDir.exists() || !workDir.isDirectory) {
                    return Result.failure(
                        IllegalStateException("Folder kerja bot tidak ditemukan di: ${config.workingDir}")
                    )
                }

                val command = ArrayList<String>(2 + config.args.size)
                command.add(nodeBinary.absolutePath)
                command.add(scriptFile.absolutePath)
                command.addAll(config.args)

                val builder = ProcessBuilder(command)
                    .directory(workDir)
                    .redirectErrorStream(false)

                val env = builder.environment()
                env["HOME"] = workDir.absolutePath
                env["NODE_ENV"] = config.envVars["NODE_ENV"] ?: "production"
                if (!config.tempDir.isNullOrBlank()) {
                    env["TMPDIR"] = config.tempDir
                    env["TMP"] = config.tempDir
                }

                val existingPath = env["PATH"].orEmpty()
                val nodeParent = nodeBinary.parent
                if (!nodeParent.isNullOrBlank()) {
                    env["PATH"] = if (existingPath.isBlank()) nodeParent else "$nodeParent:$existingPath"
                }

                val ldPaths = mutableListOf<String>()
                if (!config.nativeLibraryDir.isNullOrBlank()) {
                    ldPaths.add(config.nativeLibraryDir)
                }
                if (!nodeParent.isNullOrBlank() && nodeParent != config.nativeLibraryDir) {
                    ldPaths.add(nodeParent)
                }
                val existingLd = env["LD_LIBRARY_PATH"].orEmpty()
                if (existingLd.isNotBlank()) {
                    ldPaths.add(existingLd)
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
                        IllegalStateException("Gagal menjalankan Node.js: ${error.message ?: error::class.simpleName}")
                    )
                }

                process = startedProcess
                stdoutJob = scope.launch {
                    readStreamLoop(startedProcess.inputStream, LogSource.STDOUT)
                }
                stderrJob = scope.launch {
                    readStreamLoop(startedProcess.errorStream, LogSource.STDERR)
                }
                watchJob = scope.launch {
                    val exitCode = try {
                        startedProcess.waitFor()
                    } catch (error: InterruptedException) {
                        -1
                    } catch (error: CancellationException) {
                        return@launch
                    }

                    stdoutJob?.join()
                    stderrJob?.join()

                    val wasRequested = stopRequested.get()
                    synchronized(lock) {
                        if (process === startedProcess) {
                            process = null
                            stdoutJob = null
                            stderrJob = null
                            watchJob = null
                        }
                    }
                    onExit(exitCode, wasRequested)
                }

                return Result.success(Unit)
            }
        }

        suspend fun stopGracefully(timeoutMillis: Long = 3_000L) {
            val targetProcess: Process?
            val currentWatch: Job?
            synchronized(lock) {
                stopRequested.set(true)
                targetProcess = process
                currentWatch = watchJob
            }

            if (targetProcess == null) {
                return
            }

            try {
                targetProcess.outputStream.close()
            } catch (_: Throwable) {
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
            synchronized(lock) {
                stopRequested.set(true)
                targetProcess = process
                process = null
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
                // Pembacaan dihentikan saat service/proses dimatikan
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
    }

    companion object {
        const val CHANNEL_ID = "localrun_runner_channel"
        const val NOTIFICATION_ID = 1001

        private const val WAKELOCK_TAG = "LocalRun::RunnerWakeLock"
        private const val REQUEST_OPEN_APP = 100
        private const val REQUEST_STOP_ALL = 101
        private const val MAX_LOG_HISTORY = 500

        const val ACTION_START_WEB = "com.localrun.app.action.START_WEB"
        const val ACTION_RESTART_WEB = "com.localrun.app.action.RESTART_WEB"
        const val ACTION_STOP_WEB = "com.localrun.app.action.STOP_WEB"
        const val ACTION_START_BOT = "com.localrun.app.action.START_BOT"
        const val ACTION_STOP_BOT = "com.localrun.app.action.STOP_BOT"
        const val ACTION_STOP_ALL = "com.localrun.app.action.STOP_ALL"
        const val ACTION_SET_WAKELOCK = "com.localrun.app.action.SET_WAKELOCK"

        const val EXTRA_WEB_ROOT_DIR = "extra_web_root_dir"
        const val EXTRA_WEB_PORT = "extra_web_port"
        const val EXTRA_NODE_BINARY_PATH = "extra_node_binary_path"
        const val EXTRA_BOT_SCRIPT_PATH = "extra_bot_script_path"
        const val EXTRA_BOT_WORKING_DIR = "extra_bot_working_dir"
        const val EXTRA_BOT_PROJECT_NAME = "extra_bot_project_name"
        const val EXTRA_BOT_ARGS = "extra_bot_args"
        const val EXTRA_BOT_ENV = "extra_bot_env"
        const val EXTRA_ENABLE_WAKELOCK = "extra_enable_wakelock"

        private val logIdCounter = AtomicLong(1L)

        private val _state = MutableStateFlow(RunnerState())
        val state: StateFlow<RunnerState> = _state.asStateFlow()

        private val _logs = MutableSharedFlow<LogEntry>(
            replay = 0,
            extraBufferCapacity = 256
        )
        val logs: SharedFlow<LogEntry> = _logs.asSharedFlow()

        private val _logHistory = MutableStateFlow<List<LogEntry>>(emptyList())
        val logHistory: StateFlow<List<LogEntry>> = _logHistory.asStateFlow()

        @Volatile
        var onLogListener: ((LogEntry) -> Unit)? = null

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

        fun startWebServer(
            context: Context,
            rootDir: String,
            port: Int = 0,
            enableWakeLock: Boolean = false
        ) {
            val intent = Intent(context, RunnerForegroundService::class.java).apply {
                action = ACTION_START_WEB
                putExtra(EXTRA_WEB_ROOT_DIR, rootDir)
                putExtra(EXTRA_WEB_PORT, port)
                putExtra(EXTRA_ENABLE_WAKELOCK, enableWakeLock)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun restartWebServer(
            context: Context,
            rootDir: String,
            port: Int = 0,
            enableWakeLock: Boolean = false
        ) {
            val intent = Intent(context, RunnerForegroundService::class.java).apply {
                action = ACTION_RESTART_WEB
                putExtra(EXTRA_WEB_ROOT_DIR, rootDir)
                putExtra(EXTRA_WEB_PORT, port)
                putExtra(EXTRA_ENABLE_WAKELOCK, enableWakeLock)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopWebServer(context: Context) {
            val intent = Intent(context, RunnerForegroundService::class.java).apply {
                action = ACTION_STOP_WEB
            }
            context.startService(intent)
        }

        fun startNodeBot(
            context: Context,
            nodeBinaryPath: String,
            scriptPath: String,
            workingDir: String? = null,
            projectName: String = "Bot WhatsApp",
            args: List<String> = emptyList(),
            envVars: Map<String, String> = emptyMap(),
            enableWakeLock: Boolean = true
        ) {
            val envBundle = Bundle().apply {
                for ((key, value) in envVars) {
                    putString(key, value)
                }
            }
            val intent = Intent(context, RunnerForegroundService::class.java).apply {
                action = ACTION_START_BOT
                putExtra(EXTRA_NODE_BINARY_PATH, nodeBinaryPath)
                putExtra(EXTRA_BOT_SCRIPT_PATH, scriptPath)
                putExtra(EXTRA_BOT_WORKING_DIR, workingDir)
                putExtra(EXTRA_BOT_PROJECT_NAME, projectName)
                putStringArrayListExtra(EXTRA_BOT_ARGS, ArrayList(args))
                putExtra(EXTRA_BOT_ENV, envBundle)
                putExtra(EXTRA_ENABLE_WAKELOCK, enableWakeLock)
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

        fun stopAll(context: Context) {
            val intent = Intent(context, RunnerForegroundService::class.java).apply {
                action = ACTION_STOP_ALL
            }
            context.startService(intent)
        }
    }
}
