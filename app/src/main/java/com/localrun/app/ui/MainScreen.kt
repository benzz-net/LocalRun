package com.localrun.app.ui

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.localrun.app.ConfigFileOption
import com.localrun.app.HostingHistoryEntry
import com.localrun.app.HostingStatus
import com.localrun.app.LocalProject
import com.localrun.app.NpmProjectSummary
import com.localrun.app.ProjectFileItem
import com.localrun.app.ProjectKind
import com.localrun.app.RunnerForegroundService
import com.localrun.app.RuntimeKind
import com.localrun.app.RustBridge
import com.localrun.app.StarterTemplate
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val IMPORT_BADGE_WIDTH: Dp = 84.dp
private val CARD_BADGE_WIDTH: Dp = 80.dp

enum class LocalRunTab(val title: String, val icon: ImageVector) {
    PROJECTS("Projects", Icons.Default.List),
    RUNNER("Runner", Icons.Default.PlayArrow),
    ERROR_GUIDE("Error Guide", Icons.Default.Warning)
}

enum class ProjectsSubTab(val label: String) {
    PROJECTS("Proyek"),
    HISTORY("Histori")
}

enum class LogFilter(val label: String) {
    ALL("Semua"),
    ERROR("Error")
}

enum class PreviewViewport(val label: String) {
    MOBILE("Mobile"),
    DESKTOP("Desktop")
}

data class ConfigEditorState(
    val project: LocalProject,
    val options: List<ConfigFileOption>,
    val selectedOption: ConfigFileOption,
    val content: String,
    val isLoading: Boolean = false
)

data class FileManagerState(
    val project: LocalProject,
    val currentDir: String,
    val items: List<ProjectFileItem>,
    val editingFile: ProjectFileItem? = null,
    val editingContent: String = "",
    val isLoading: Boolean = false,
    val hasWaSessionDir: Boolean = false
)

data class MainUiCallbacks(
    val onToggleTheme: () -> Unit,
    val onImportWebsiteZip: () -> Unit,
    val onImportJsFile: () -> Unit,
    val onImportWaBotZip: () -> Unit,
    val onImportTelegramBotZip: () -> Unit,
    val onCreateFromTemplate: (StarterTemplate) -> Unit,
    val onSelectProject: (LocalProject) -> Unit,
    val onOpenAndRunProject: (LocalProject) -> Unit,
    val onDeleteProject: (LocalProject) -> Unit,
    val onOpenConfigEditor: (LocalProject) -> Unit,
    val onSelectConfigFile: (ConfigFileOption) -> Unit,
    val onConfigContentChange: (String) -> Unit,
    val onSaveConfig: () -> Unit,
    val onDismissConfigEditor: () -> Unit,
    val onOpenFileManager: (LocalProject) -> Unit,
    val onNavigateFileManagerDir: (String) -> Unit,
    val onOpenFileInManager: (ProjectFileItem) -> Unit,
    val onFileManagerContentChange: (String) -> Unit,
    val onSaveFileInManager: () -> Unit,
    val onCloseFileInManager: () -> Unit,
    val onDeleteFileInManager: (ProjectFileItem) -> Unit,
    val onResetWaSession: (LocalProject) -> Unit,
    val onSetEntryPoint: (LocalProject, ProjectFileItem) -> Unit,
    val onDismissFileManager: () -> Unit,
    val onUpdateProjectPort: (LocalProject, Int) -> Unit,
    val onOpenInBrowser: (LocalProject) -> Unit,
    val onCopyProjectUrl: (LocalProject) -> Unit,
    val onCopyLanUrl: (Int) -> Unit,
    val onCopyPairingCode: (String) -> Unit,
    val onExportProjectZip: (LocalProject) -> Unit,
    val onClearHistory: () -> Unit,
    val onStartActive: () -> Unit,
    val onStopActive: () -> Unit,
    val onRestartActive: () -> Unit,
    val onToggleWakeLock: (Boolean) -> Unit,
    val onToggleAutoRestart: (Boolean) -> Unit,
    val onToggleLanShare: (Boolean) -> Unit,
    val onRunNpmInstall: (String) -> Unit,
    val onClearNodeModules: (LocalProject) -> Unit,
    val onSendStdin: (String) -> Unit,
    val onRequestBatteryOptimizationExemption: () -> Unit,
    val onToggleAutoStartOnBoot: (Boolean) -> Unit,
    val onCopyLogs: (String) -> Unit,
    val onExportLogs: (String) -> Unit,
    val onClearLogs: () -> Unit
)

@Composable
fun MainScreen(
    projects: List<LocalProject>,
    selectedProject: LocalProject?,
    hostingHistory: List<HostingHistoryEntry>,
    runnerState: RunnerForegroundService.RunnerState,
    logs: List<RunnerForegroundService.LogEntry>,
    isDarkTheme: Boolean,
    isImporting: Boolean,
    isExporting: Boolean,
    configEditorState: ConfigEditorState?,
    fileManagerState: FileManagerState?,
    npmProjectSummary: NpmProjectSummary,
    isIgnoringBatteryOptimizations: Boolean,
    autoStartOnBoot: Boolean,
    snackbarHostState: SnackbarHostState,
    lastSnackbarIsError: Boolean,
    rustEngineVersion: String,
    rustLibraryLoaded: Boolean,
    notificationPermissionGranted: Boolean,
    onRequestNotificationPermission: () -> Unit,
    selectedTab: LocalRunTab,
    onTabChange: (LocalRunTab) -> Unit,
    callbacks: MainUiCallbacks
) {
    val extended = LocalRunThemeTokens.colors
    val density = LocalDensity.current
    val hasActiveError = runnerState.lastError != null
    val isAnyRunning = runnerState.webServerRunning || runnerState.botRunning
    var portDialogProject by remember { mutableStateOf<LocalProject?>(null) }

    val bgHazeState = remember { HazeState() }
    val contentHazeState = remember { HazeState() }
    var topOverlayHeightDp by remember { mutableStateOf(96.dp) }
    val bottomOverlayPadding = 104.dp

    CompositionLocalProvider(
        LocalBackgroundHazeState provides bgHazeState,
        LocalContentHazeState provides contentHazeState
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Layer 1 + 2: ambient gradient (sumber blur kartu) + konten scroll (sumber blur header & floating nav bar)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .haze(state = contentHazeState)
            ) {
                GlassAmbientBackground(
                    modifier = Modifier
                        .fillMaxSize()
                        .haze(state = bgHazeState)
                )

                Box(modifier = Modifier.fillMaxSize()) {
                    when (selectedTab) {
                        LocalRunTab.PROJECTS -> ProjectsTab(
                            projects = projects,
                            selectedProject = selectedProject,
                            hostingHistory = hostingHistory,
                            runnerState = runnerState,
                            isImporting = isImporting,
                            topContentPadding = topOverlayHeightDp,
                            bottomContentPadding = bottomOverlayPadding,
                            onImportWebsiteZip = callbacks.onImportWebsiteZip,
                            onImportJsFile = callbacks.onImportJsFile,
                            onImportWaBotZip = callbacks.onImportWaBotZip,
                            onImportTelegramBotZip = callbacks.onImportTelegramBotZip,
                            onCreateFromTemplate = callbacks.onCreateFromTemplate,
                            onSelectProject = callbacks.onSelectProject,
                            onOpenAndRunProject = callbacks.onOpenAndRunProject,
                            onEditConfig = callbacks.onOpenConfigEditor,
                            onOpenFileManager = callbacks.onOpenFileManager,
                            onEditPort = { project -> portDialogProject = project },
                            onOpenInBrowser = callbacks.onOpenInBrowser,
                            onCopyUrl = callbacks.onCopyProjectUrl,
                            onExportZip = callbacks.onExportProjectZip,
                            onDeleteProject = callbacks.onDeleteProject,
                            onClearHistory = callbacks.onClearHistory
                        )

                        LocalRunTab.RUNNER -> RunnerTab(
                            selectedProject = selectedProject,
                            runnerState = runnerState,
                            logs = logs,
                            npmSummary = npmProjectSummary,
                            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                            autoStartOnBoot = autoStartOnBoot,
                            topContentPadding = topOverlayHeightDp,
                            bottomContentPadding = bottomOverlayPadding,
                            onStart = callbacks.onStartActive,
                            onStop = callbacks.onStopActive,
                            onRestart = callbacks.onRestartActive,
                            onEditPort = { project -> portDialogProject = project },
                            onOpenInBrowser = callbacks.onOpenInBrowser,
                            onCopyUrl = callbacks.onCopyProjectUrl,
                            onCopyLanUrl = callbacks.onCopyLanUrl,
                            onCopyPairingCode = callbacks.onCopyPairingCode,
                            onToggleWakeLock = callbacks.onToggleWakeLock,
                            onToggleAutoRestart = callbacks.onToggleAutoRestart,
                            onToggleLanShare = callbacks.onToggleLanShare,
                            onRunNpmInstall = callbacks.onRunNpmInstall,
                            onClearNodeModules = callbacks.onClearNodeModules,
                            onSendStdin = callbacks.onSendStdin,
                            onRequestBatteryOptimizationExemption = callbacks.onRequestBatteryOptimizationExemption,
                            onToggleAutoStartOnBoot = callbacks.onToggleAutoStartOnBoot,
                            onCopyLogs = callbacks.onCopyLogs,
                            onExportLogs = callbacks.onExportLogs,
                            onClearLogs = callbacks.onClearLogs,
                            onOpenProjects = { onTabChange(LocalRunTab.PROJECTS) },
                            onOpenErrorGuide = { onTabChange(LocalRunTab.ERROR_GUIDE) }
                        )

                        LocalRunTab.ERROR_GUIDE -> ErrorGuideTab(
                            latestError = runnerState.lastError,
                            logs = logs,
                            topContentPadding = topOverlayHeightDp,
                            bottomContentPadding = bottomOverlayPadding,
                            onOpenRunner = { onTabChange(LocalRunTab.RUNNER) },
                            onClearLogs = callbacks.onClearLogs
                        )
                    }
                }
            }

            // Layer 3: Header Liquid Glass mengambang + banner izin/export
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .onSizeChanged { size ->
                        val measured = with(density) { size.height.toDp() }
                        if (measured > 0.dp) {
                            topOverlayHeightDp = measured
                        }
                    }
            ) {
                EditorialTopBar(
                    isRunning = isAnyRunning,
                    runnerMode = runnerState.mode,
                    rustEngineVersion = rustEngineVersion,
                    rustLibraryLoaded = rustLibraryLoaded,
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = callbacks.onToggleTheme
                )

                if (!notificationPermissionGranted) {
                    NotificationPermissionStrip(
                        onRequestClick = onRequestNotificationPermission
                    )
                }

                if (isExporting) {
                    GlassCard(
                        shape = RoundedCornerShape(18.dp),
                        useContentBlur = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = extended.textPrimary
                            )
                            Text(
                                text = "Menyiapkan file backup ZIP...",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                        }
                    }
                }
            }

            // Layer 4: Snackbar mengambang tepat di atas floating bottom navigation bar
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 86.dp)
            ) { data ->
                Snackbar(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .border(
                            width = 1.dp,
                            brush = glassBorderBrush(
                                isDark = extended.isDark,
                                accentColor = if (lastSnackbarIsError) extended.error else null
                            ),
                            shape = RoundedCornerShape(18.dp)
                        ),
                    shape = RoundedCornerShape(18.dp),
                    containerColor = if (lastSnackbarIsError) extended.errorSurface else extended.snackbarBg,
                    contentColor = if (lastSnackbarIsError) extended.error else extended.snackbarFg,
                    dismissAction = {
                        IconButton(
                            onClick = { data.dismiss() },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Tutup",
                                tint = if (lastSnackbarIsError) extended.error else extended.snackbarFg,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                ) {
                    Text(
                        text = data.visuals.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (lastSnackbarIsError) extended.error else extended.snackbarFg
                    )
                }
            }

            // Layer 5: Floating Liquid Glass Bottom Navigation Bar
            LocalRunBottomNav(
                selectedTab = selectedTab,
                hasErrorBadge = hasActiveError,
                isRunning = isAnyRunning,
                onTabSelected = onTabChange,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            )
        }
    }

    configEditorState?.let { editorState ->
        ConfigEditorDialog(
            state = editorState,
            onSelectOption = callbacks.onSelectConfigFile,
            onContentChange = callbacks.onConfigContentChange,
            onSave = callbacks.onSaveConfig,
            onDismiss = callbacks.onDismissConfigEditor
        )
    }

    fileManagerState?.let { fmState ->
        FileManagerDialog(
            state = fmState,
            onNavigateDir = callbacks.onNavigateFileManagerDir,
            onOpenFile = callbacks.onOpenFileInManager,
            onContentChange = callbacks.onFileManagerContentChange,
            onSaveFile = callbacks.onSaveFileInManager,
            onCloseEditor = callbacks.onCloseFileInManager,
            onDeleteFile = callbacks.onDeleteFileInManager,
            onResetWaSession = { callbacks.onResetWaSession(fmState.project) },
            onSetEntryPoint = { item -> callbacks.onSetEntryPoint(fmState.project, item) },
            onDismiss = callbacks.onDismissFileManager
        )
    }

    portDialogProject?.let { target ->
        EditPortDialog(
            project = target,
            allProjects = projects,
            onSave = { port ->
                callbacks.onUpdateProjectPort(target, port)
                portDialogProject = null
            },
            onDismiss = { portDialogProject = null }
        )
    }
}

@Composable
private fun EditorialTopBar(
    isRunning: Boolean,
    runnerMode: RunnerForegroundService.RunnerMode,
    rustEngineVersion: String,
    rustLibraryLoaded: Boolean,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    GlassBar(
        shape = RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp),
        blurRadius = 28.dp,
        shadowElevation = 10.dp,
        useContentBlur = true,
        topHighlight = false,
        strongBorder = true,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "LocalRun",
                    style = MaterialTheme.typography.headlineSmall,
                    color = extended.textPrimary
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = if (rustLibraryLoaded) {
                        "OFFLINE PANEL • RUST CORE v$rustEngineVersion"
                    } else {
                        "OFFLINE PANEL • CORE BELUM DIMUAT"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val themeToggleShape = RoundedCornerShape(50)
                val themeToggleFill = if (extended.isDark) {
                    Color.White.copy(alpha = 0.08f)
                } else {
                    Color.White.copy(alpha = 0.56f)
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(themeToggleShape)
                        .background(themeToggleFill)
                        .border(
                            width = 1.dp,
                            brush = glassBorderBrush(isDark = extended.isDark, strong = true),
                            shape = themeToggleShape
                        )
                        .clickable(onClick = onToggleTheme),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isDarkTheme) LocalRunIcons.Sun else LocalRunIcons.Moon,
                        contentDescription = if (isDarkTheme) {
                            "Ganti ke Light Mode"
                        } else {
                            "Ganti ke Dark Mode"
                        },
                        tint = extended.textPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                }

                StatusPill(
                    label = when (runnerMode) {
                        RunnerForegroundService.RunnerMode.WEB_SERVER -> "WEB AKTIF"
                        RunnerForegroundService.RunnerMode.NODE_BOT -> "BOT AKTIF"
                        RunnerForegroundService.RunnerMode.BOTH -> "DUAL AKTIF"
                        RunnerForegroundService.RunnerMode.IDLE -> "IDLE"
                    },
                    isActive = isRunning,
                    isError = false
                )
            }
        }
    }
}

@Composable
private fun LocalRunBottomNav(
    selectedTab: LocalRunTab,
    hasErrorBadge: Boolean,
    isRunning: Boolean,
    onTabSelected: (LocalRunTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = LocalRunThemeTokens.colors
    GlassBar(
        shape = RoundedCornerShape(50),
        blurRadius = 32.dp,
        shadowElevation = 22.dp,
        useContentBlur = true,
        topHighlight = true,
        strongBorder = true,
        contentPadding = PaddingValues(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(66.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            LocalRunTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val pillColor by animateColorAsState(
                    targetValue = if (selected) extended.navIndicator else Color.Transparent,
                    label = "navPillColor"
                )
                val fgColor by animateColorAsState(
                    targetValue = if (selected) extended.textPrimary else extended.textSecondary,
                    label = "navFgColor"
                )
                val itemShape = RoundedCornerShape(50)
                val iconVector = when (tab) {
                    LocalRunTab.PROJECTS -> Icons.Default.List
                    LocalRunTab.RUNNER -> LocalRunIcons.Terminal
                    LocalRunTab.ERROR_GUIDE -> Icons.Default.Warning
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(itemShape)
                        .background(pillColor)
                        .then(
                            if (selected) {
                                Modifier.border(
                                    width = 1.dp,
                                    brush = glassBorderBrush(
                                        isDark = extended.isDark,
                                        strong = true
                                    ),
                                    shape = itemShape
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clickable { onTabSelected(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box {
                        Icon(
                            imageVector = iconVector,
                            contentDescription = tab.title,
                            tint = fgColor,
                            modifier = Modifier.size(19.dp)
                        )
                        if (tab == LocalRunTab.ERROR_GUIDE && hasErrorBadge) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .align(Alignment.TopEnd)
                                    .clip(CircleShape)
                                    .background(extended.error)
                            )
                        } else if (tab == LocalRunTab.RUNNER && isRunning) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .align(Alignment.TopEnd)
                                    .clip(CircleShape)
                                    .background(extended.running)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = fgColor,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationPermissionStrip(onRequestClick: () -> Unit) {
    val extended = LocalRunThemeTokens.colors
    GlassCard(
        shape = RoundedCornerShape(20.dp),
        tintColor = extended.warningSurface.copy(alpha = if (extended.isDark) 0.42f else 0.65f),
        borderAccent = extended.warning,
        blurRadius = 24.dp,
        useContentBlur = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = extended.warning,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Aktifkan izin notifikasi agar tombol Stop tampil di status bar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.textPrimary
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            TextButton(
                onClick = onRequestClick,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "Izinkan",
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.warning
                )
            }
        }
    }
}

@Composable
private fun ProjectsTab(
    projects: List<LocalProject>,
    selectedProject: LocalProject?,
    hostingHistory: List<HostingHistoryEntry>,
    runnerState: RunnerForegroundService.RunnerState,
    isImporting: Boolean,
    topContentPadding: Dp,
    bottomContentPadding: Dp,
    onImportWebsiteZip: () -> Unit,
    onImportJsFile: () -> Unit,
    onImportWaBotZip: () -> Unit,
    onImportTelegramBotZip: () -> Unit,
    onCreateFromTemplate: (StarterTemplate) -> Unit,
    onSelectProject: (LocalProject) -> Unit,
    onOpenAndRunProject: (LocalProject) -> Unit,
    onEditConfig: (LocalProject) -> Unit,
    onOpenFileManager: (LocalProject) -> Unit,
    onEditPort: (LocalProject) -> Unit,
    onOpenInBrowser: (LocalProject) -> Unit,
    onCopyUrl: (LocalProject) -> Unit,
    onExportZip: (LocalProject) -> Unit,
    onDeleteProject: (LocalProject) -> Unit,
    onClearHistory: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    var subTab by rememberSaveable { mutableStateOf(ProjectsSubTab.PROJECTS) }
    var pendingDelete by remember { mutableStateOf<LocalProject?>(null) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topContentPadding)
    ) {
        // Sub-tab switch kecil: Proyek | Histori
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SegmentedSwitch(
                items = ProjectsSubTab.entries,
                selected = subTab,
                labelProvider = { tab ->
                    when (tab) {
                        ProjectsSubTab.PROJECTS -> "Proyek (${projects.size})"
                        ProjectsSubTab.HISTORY -> "Histori (${hostingHistory.size})"
                    }
                },
                onSelect = { subTab = it }
            )

            if (subTab == ProjectsSubTab.HISTORY && hostingHistory.isNotEmpty()) {
                TextButton(
                    onClick = { showClearHistoryDialog = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = extended.error,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Hapus Histori",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.error,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        if (subTab == ProjectsSubTab.PROJECTS) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 10.dp,
                    bottom = bottomContentPadding
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SectionHeader(
                        eyebrow = "IMPOR FILE",
                        title = "Tambah proyek lokal",
                        subtitle = "Pilih file langsung dari penyimpanan HP via Storage Access Framework."
                    )
                }

                item {
                    val dividerColor = if (extended.isDark) Color.White.copy(alpha = 0.08f) else extended.border
                    GlassCard(
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ImportActionRow(
                                badge = ProjectKind.STATIC_WEB.badge,
                                title = "Upload ZIP Website",
                                description = "Ekstrak aman HTML/CSS/JS lalu sajikan di 127.0.0.1.",
                                enabled = !isImporting,
                                onClick = onImportWebsiteZip
                            )
                            HorizontalDivider(thickness = 1.dp, color = dividerColor)
                            ImportActionRow(
                                badge = ProjectKind.JS_SCRIPT.badge,
                                title = "Upload Script .js",
                                description = "Jalankan satu file JavaScript langsung dengan Node.js.",
                                enabled = !isImporting,
                                onClick = onImportJsFile
                            )
                            HorizontalDivider(thickness = 1.dp, color = dividerColor)
                            ImportActionRow(
                                badge = ProjectKind.WA_BOT.badge,
                                title = "Upload ZIP Bot WhatsApp",
                                description = "Deteksi otomatis entry point Baileys dari package.json atau index.js.",
                                enabled = !isImporting,
                                onClick = onImportWaBotZip
                            )
                            HorizontalDivider(thickness = 1.dp, color = dividerColor)
                            ImportActionRow(
                                badge = ProjectKind.TELEGRAM_BOT.badge,
                                title = "Upload ZIP Bot Telegram",
                                description = "Deteksi otomatis entry point bot (Node.js telegraf/node-telegram-bot-api atau Python python-telegram-bot).",
                                enabled = !isImporting,
                                onClick = onImportTelegramBotZip
                            )

                            if (isImporting) {
                                HorizontalDivider(thickness = 1.dp, color = dividerColor)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp,
                                        color = extended.textPrimary
                                    )
                                    Text(
                                        text = "Memproses dan mengekstrak file dengan Rust Core...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    SectionHeader(
                        eyebrow = "TEMPLATE SIAP PAKAI",
                        title = "Buat proyek instan",
                        subtitle = "Mulai cepat tanpa perlu menyiapkan file ZIP dari luar."
                    )
                }

                item {
                    val dividerColor = if (extended.isDark) Color.White.copy(alpha = 0.08f) else extended.border
                    GlassCard(
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StarterTemplate.entries.forEachIndexed { idx, template ->
                                if (idx > 0) {
                                    HorizontalDivider(thickness = 1.dp, color = dividerColor)
                                }
                                ImportActionRow(
                                    badge = template.badge,
                                    title = template.title,
                                    description = template.description,
                                    enabled = !isImporting,
                                    onClick = { onCreateFromTemplate(template) }
                                )
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        SectionHeader(
                            eyebrow = "TERSIMPAN",
                            title = "Daftar proyek",
                            subtitle = null
                        )
                        Text(
                            text = "${projects.size} ITEM",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.textTertiary
                        )
                    }
                }

                if (projects.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Belum ada proyek",
                            description = "Upload ZIP website statis, script .js, bot WhatsApp, atau buat dari Template Siap Pakai."
                        )
                    }
                } else {
                    items(items = projects, key = { it.id }) { project ->
                        val isSelected = selectedProject?.id == project.id
                        val isProjectRunning = when (project.kind) {
                            ProjectKind.STATIC_WEB ->
                                runnerState.webServerRunning &&
                                    pathsEqual(runnerState.webRootDir, project.rootDir)
                            ProjectKind.JS_SCRIPT,
                            ProjectKind.WA_BOT,
                            ProjectKind.TELEGRAM_BOT ->
                                runnerState.botRunning &&
                                    pathsEqual(runnerState.botScriptPath, project.entryFile)
                        }

                        ProjectCard(
                            project = project,
                            isSelected = isSelected,
                            isRunning = isProjectRunning,
                            onSelect = { onSelectProject(project) },
                            onOpenAndRun = { onOpenAndRunProject(project) },
                            onEditConfig = { onEditConfig(project) },
                            onOpenFileManager = { onOpenFileManager(project) },
                            onEditPort = { onEditPort(project) },
                            onOpenInBrowser = { onOpenInBrowser(project) },
                            onCopyUrl = { onCopyUrl(project) },
                            onExportZip = { onExportZip(project) },
                            onRequestDelete = { pendingDelete = project }
                        )
                    }
                }
            }
        } else {
            HostingHistoryView(
                history = hostingHistory,
                bottomContentPadding = bottomContentPadding,
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = extended.surface,
            titleContentColor = extended.textPrimary,
            textContentColor = extended.textSecondary,
            title = {
                Text(text = "Hapus proyek?", style = MaterialTheme.typography.titleLarge)
            },
            text = {
                Text(
                    text = "Folder lokal untuk \"${target.name}\" akan dihapus permanen dari penyimpanan internal LocalRun.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteProject(target)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = extended.error,
                        contentColor = extended.textOnAccent
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Hapus", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(
                        "Batal",
                        style = MaterialTheme.typography.labelLarge,
                        color = extended.textSecondary
                    )
                }
            }
        )
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = extended.surface,
            titleContentColor = extended.textPrimary,
            textContentColor = extended.textSecondary,
            title = {
                Text(text = "Hapus semua histori?", style = MaterialTheme.typography.titleLarge)
            },
            text = {
                Text(
                    text = "Seluruh catatan sesi yang sudah selesai akan dihapus. Sesi yang sedang aktif tetap dipertahankan.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearHistory()
                        showClearHistoryDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = extended.error,
                        contentColor = extended.textOnAccent
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Hapus", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text(
                        "Batal",
                        style = MaterialTheme.typography.labelLarge,
                        color = extended.textSecondary
                    )
                }
            }
        )
    }
}

@Composable
private fun ImportActionRow(
    badge: String,
    title: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FixedMonoBadge(
            text = badge,
            width = IMPORT_BADGE_WIDTH,
            tint = if (enabled) extended.textPrimary else extended.textTertiary,
            bg = extended.surfaceElevated,
            border = extended.borderStrong,
            verticalPadding = 8.dp
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) extended.textPrimary else extended.textTertiary
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = extended.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Icon(
            imageVector = Icons.Default.Add,
            contentDescription = title,
            tint = if (enabled) extended.textPrimary else extended.textTertiary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ProjectCard(
    project: LocalProject,
    isSelected: Boolean,
    isRunning: Boolean,
    onSelect: () -> Unit,
    onOpenAndRun: () -> Unit,
    onEditConfig: () -> Unit,
    onOpenFileManager: () -> Unit,
    onEditPort: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onCopyUrl: () -> Unit,
    onExportZip: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    var menuExpanded by remember { mutableStateOf(false) }

    val dividerColor = if (extended.isDark) Color.White.copy(alpha = 0.08f) else extended.border
    val borderAccent = when {
        isRunning -> extended.running
        isSelected -> extended.textPrimary.copy(alpha = 0.38f)
        else -> null
    }
    val cardTint = if (isRunning) {
        if (extended.isDark) Color(0xFF1F2B21).copy(alpha = 0.28f) else Color(0xFFE6F0E8).copy(alpha = 0.58f)
    } else {
        null
    }

    GlassCard(
        shape = RoundedCornerShape(24.dp),
        tintColor = cardTint,
        borderAccent = borderAccent,
        onClick = onSelect,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Baris judul: fixed-width badge sehingga judul sejajar lurus vertikal
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    FixedMonoBadge(
                        text = project.kind.badge,
                        width = CARD_BADGE_WIDTH,
                        tint = if (isRunning) extended.running else extended.textPrimary,
                        bg = if (isRunning) extended.runningSurface else extended.surfaceElevated,
                        border = if (isRunning) extended.runningBorder else extended.borderStrong
                    )
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = extended.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = LocalRunIcons.MoreVert,
                            contentDescription = "Menu proyek",
                            tint = extended.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier
                            .background(extended.surface)
                            .border(
                                width = 1.dp,
                                brush = glassBorderBrush(isDark = extended.isDark),
                                shape = RoundedCornerShape(16.dp)
                            )
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Kelola File",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = extended.textPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = LocalRunIcons.Terminal,
                                    contentDescription = null,
                                    tint = extended.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenFileManager()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Edit Config / .env",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = extended.textPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = LocalRunIcons.EditConfig,
                                    contentDescription = null,
                                    tint = extended.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onEditConfig()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Ubah Port (${project.port})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = extended.textPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = LocalRunIcons.PortTune,
                                    contentDescription = null,
                                    tint = extended.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onEditPort()
                            }
                        )
                        if (project.kind.isWeb) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Buka di Browser",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = extended.textPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = LocalRunIcons.ExternalLink,
                                        contentDescription = null,
                                        tint = extended.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onOpenInBrowser()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Copy URL",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = extended.textPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = LocalRunIcons.Copy,
                                        contentDescription = null,
                                        tint = extended.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onCopyUrl()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Export ZIP",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = extended.textPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = LocalRunIcons.Download,
                                    contentDescription = null,
                                    tint = extended.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onExportZip()
                            }
                        )
                        HorizontalDivider(thickness = 1.dp, color = dividerColor)
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Hapus Proyek",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = extended.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    tint = extended.error,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onRequestDelete()
                            }
                        )
                    }
                }
            }

            // Metadata baris 2: entry + runtime + custom port chip
            val entryName = remember(project.entryFile) { File(project.entryFile).name }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (project.kind.isWeb) {
                        "http://127.0.0.1:${project.port}"
                    } else {
                        "Entry: $entryName"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isRunning && project.kind.isWeb) extended.running else extended.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (project.kind == ProjectKind.TELEGRAM_BOT) {
                    CompactMetaChip(
                        text = project.runtime.badge,
                        onClick = null
                    )
                }

                CompactMetaChip(
                    text = "PORT ${project.port}",
                    onClick = onEditPort
                )
            }

            // Quick link khusus proyek Website
            if (project.kind.isWeb) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenInBrowser,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, extended.borderStrong),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = extended.textPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                    ) {
                        Icon(
                            imageVector = LocalRunIcons.ExternalLink,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Buka di Browser",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = onCopyUrl,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, extended.borderStrong),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = extended.textPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                    ) {
                        Icon(
                            imageVector = LocalRunIcons.Copy,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Copy URL",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = dividerColor)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isRunning) {
                        StatusPill(label = "RUNNING", isActive = true, isError = false)
                    } else {
                        Text(
                            text = formatRelativeTimestamp(project.lastRunAtMillis ?: project.createdAtMillis),
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textTertiary
                        )
                    }
                    if (isSelected && !isRunning) {
                        Text(
                            text = "• DIPILIH",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.textSecondary
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onEditConfig,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, extended.border),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = extended.textSecondary
                        ),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            imageVector = LocalRunIcons.EditConfig,
                            contentDescription = "Edit Config",
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = ".env",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Button(
                        onClick = onOpenAndRun,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = extended.textPrimary,
                            contentColor = extended.textOnAccent
                        ),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isRunning) "Buka" else "Jalankan",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HostingHistoryView(
    history: List<HostingHistoryEntry>,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 10.dp,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionHeader(
                eyebrow = "HISTORI HOSTING",
                title = "Riwayat eksekusi",
                subtitle = "Mencatat setiap sesi Web Server, JS, Bot WA, dan Bot Telegram secara otomatis."
            )
        }

        if (history.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Belum ada riwayat hosting",
                    description = "Jalankan salah satu proyek dari tab Projects atau Runner untuk mulai mencatat waktu mulai, berhenti, durasi, dan status akhir."
                )
            }
        } else {
            items(items = history, key = { it.id }) { entry ->
                HostingHistoryCard(entry = entry)
            }
        }
    }
}

@Composable
private fun HostingHistoryCard(entry: HostingHistoryEntry) {
    val extended = LocalRunThemeTokens.colors
    val dividerColor = if (extended.isDark) Color.White.copy(alpha = 0.08f) else extended.border
    val statusColor = when (entry.status) {
        HostingStatus.RUNNING -> extended.running
        HostingStatus.COMPLETED -> extended.running
        HostingStatus.ERROR -> extended.error
        HostingStatus.STOPPED -> extended.textSecondary
    }
    val statusBg = when (entry.status) {
        HostingStatus.RUNNING -> extended.runningSurface
        HostingStatus.COMPLETED -> extended.runningSurface
        HostingStatus.ERROR -> extended.errorSurface
        HostingStatus.STOPPED -> extended.surfaceElevated
    }
    val statusBorder = when (entry.status) {
        HostingStatus.RUNNING -> extended.runningBorder
        HostingStatus.COMPLETED -> extended.runningBorder
        HostingStatus.ERROR -> extended.errorBorder
        HostingStatus.STOPPED -> extended.borderStrong
    }

    val durationSec = if (entry.status == HostingStatus.RUNNING) {
        ((System.currentTimeMillis() - entry.startedAtMillis).coerceAtLeast(0L)) / 1_000L
    } else {
        entry.durationMillis / 1_000L
    }

    GlassCard(
        shape = RoundedCornerShape(24.dp),
        borderAccent = when (entry.status) {
            HostingStatus.RUNNING -> extended.running.copy(alpha = 0.7f)
            HostingStatus.ERROR -> extended.error.copy(alpha = 0.7f)
            else -> null
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    FixedMonoBadge(
                        text = entry.projectKind.badge,
                        width = CARD_BADGE_WIDTH,
                        tint = extended.textPrimary,
                        bg = extended.surfaceElevated,
                        border = extended.borderStrong
                    )
                    Text(
                        text = entry.projectName,
                        style = MaterialTheme.typography.titleSmall,
                        color = extended.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                MonoBadge(
                    text = entry.status.label,
                    tint = statusColor,
                    bg = statusBg,
                    border = statusBorder
                )
            }

            HorizontalDivider(thickness = 1.dp, color = dividerColor)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Mulai: ${formatHistoryTimestamp(entry.startedAtMillis)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.textSecondary
                    )
                    Text(
                        text = "Berhenti: ${entry.stoppedAtMillis?.let { formatHistoryTimestamp(it) } ?: "Masih berjalan"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.textTertiary
                    )
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "PORT ${entry.port}",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.textPrimary
                    )
                    Text(
                        text = "Durasi ${RunnerForegroundService.formatDurationCompact(durationSec)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun RunnerTab(
    selectedProject: LocalProject?,
    runnerState: RunnerForegroundService.RunnerState,
    logs: List<RunnerForegroundService.LogEntry>,
    npmSummary: NpmProjectSummary,
    isIgnoringBatteryOptimizations: Boolean,
    autoStartOnBoot: Boolean,
    topContentPadding: Dp,
    bottomContentPadding: Dp,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onEditPort: (LocalProject) -> Unit,
    onOpenInBrowser: (LocalProject) -> Unit,
    onCopyUrl: (LocalProject) -> Unit,
    onCopyLanUrl: (Int) -> Unit,
    onCopyPairingCode: (String) -> Unit,
    onToggleWakeLock: (Boolean) -> Unit,
    onToggleAutoRestart: (Boolean) -> Unit,
    onToggleLanShare: (Boolean) -> Unit,
    onRunNpmInstall: (String) -> Unit,
    onClearNodeModules: (LocalProject) -> Unit,
    onSendStdin: (String) -> Unit,
    onRequestBatteryOptimizationExemption: () -> Unit,
    onToggleAutoStartOnBoot: (Boolean) -> Unit,
    onCopyLogs: (String) -> Unit,
    onExportLogs: (String) -> Unit,
    onClearLogs: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenErrorGuide: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    val dividerColor = if (extended.isDark) Color.White.copy(alpha = 0.08f) else extended.border
    var npmCommand by rememberSaveable { mutableStateOf("npm install") }
    var stdinInput by rememberSaveable { mutableStateOf("") }
    var previewEnabled by rememberSaveable { mutableStateOf(true) }
    var viewport by rememberSaveable { mutableStateOf(PreviewViewport.MOBILE) }
    var logFilter by rememberSaveable { mutableStateOf(LogFilter.ALL) }
    var wrapLogs by rememberSaveable { mutableStateOf(false) }
    var showConfirmDeleteNodeModules by remember { mutableStateOf(false) }
    var previewReloadKey by remember { mutableIntStateOf(0) }
    val logListState = rememberLazyListState()

    val isSelectedWeb = selectedProject?.kind == ProjectKind.STATIC_WEB
    val isActiveRunning = when (selectedProject?.kind) {
        ProjectKind.STATIC_WEB ->
            runnerState.webServerRunning &&
                runnerState.webRootDir != null &&
                pathsEqual(runnerState.webRootDir, selectedProject.rootDir)
        ProjectKind.JS_SCRIPT,
        ProjectKind.WA_BOT,
        ProjectKind.TELEGRAM_BOT ->
            runnerState.botRunning &&
                runnerState.botScriptPath != null &&
                pathsEqual(runnerState.botScriptPath, selectedProject.entryFile)
        null -> runnerState.webServerRunning || runnerState.botRunning
    }

    val filteredLogs = remember(logs, logFilter) {
        when (logFilter) {
            LogFilter.ALL -> logs
            LogFilter.ERROR -> logs.filter { entry ->
                entry.source != RunnerForegroundService.LogSource.STDIN && (
                    entry.source == RunnerForegroundService.LogSource.STDERR ||
                        entry.parsedError?.matched == true ||
                        entry.rawText.contains("crash", ignoreCase = true) ||
                        entry.rawText.contains("error", ignoreCase = true)
                    )
            }
        }
    }

    LaunchedEffect(filteredLogs.size) {
        if (filteredLogs.isNotEmpty()) {
            logListState.animateScrollToItem(filteredLogs.lastIndex)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topContentPadding + 10.dp,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (selectedProject == null) {
            item {
                EmptyStateCard(
                    title = "Belum ada proyek dipilih",
                    description = "Pilih atau upload proyek terlebih dahulu di tab Projects untuk mulai menggunakan Runner."
                )
            }
            item {
                Button(
                    onClick = onOpenProjects,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = extended.textPrimary,
                        contentColor = extended.textOnAccent
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Buka Tab Projects", style = MaterialTheme.typography.labelLarge)
                }
            }
            return@LazyColumn
        }

        // Resource Monitor Ringan di Header Tab Runner
        item {
            ResourceMonitorBar(
                uptimeSeconds = runnerState.uptimeSeconds,
                appRamMb = runnerState.appRamMb,
                childRamMb = runnerState.childRamMb,
                port = if (isActiveRunning && isSelectedWeb && runnerState.webServerPort > 0) {
                    runnerState.webServerPort
                } else {
                    selectedProject.port
                },
                onPortClick = { onEditPort(selectedProject) }
            )
        }

        // Active project card & lifecycle controls
        item {
            GlassCard(
                shape = RoundedCornerShape(24.dp),
                borderAccent = if (isActiveRunning) extended.running else null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FixedMonoBadge(
                            text = selectedProject.kind.badge,
                            width = CARD_BADGE_WIDTH,
                            tint = if (isActiveRunning) extended.running else extended.textPrimary,
                            bg = if (isActiveRunning) extended.runningSurface else extended.surfaceElevated,
                            border = if (isActiveRunning) extended.runningBorder else extended.borderStrong
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedProject.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = extended.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val activeWebUrl = runnerState.webServerUrl
                            val countdown = runnerState.autoRestartCountdownSec
                            Text(
                                text = when {
                                    countdown != null && !runnerState.botRunning ->
                                        "Auto-restart dalam $countdown detik..."
                                    isSelectedWeb && isActiveRunning && activeWebUrl != null ->
                                        activeWebUrl
                                    else -> runnerState.statusMessage
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = when {
                                    countdown != null -> extended.warning
                                    isActiveRunning -> extended.running
                                    else -> extended.textSecondary
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onStart,
                            enabled = !isActiveRunning,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = extended.running,
                                contentColor = extended.textOnAccent,
                                disabledContainerColor = extended.surfaceElevated,
                                disabledContentColor = extended.textTertiary
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Start", style = MaterialTheme.typography.labelLarge)
                        }

                        OutlinedButton(
                            onClick = onStop,
                            enabled = isActiveRunning || runnerState.autoRestartCountdownSec != null,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(vertical = 10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isActiveRunning || runnerState.autoRestartCountdownSec != null) {
                                    extended.errorBorder
                                } else {
                                    extended.border
                                }
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = extended.error,
                                disabledContentColor = extended.textTertiary
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Stop", style = MaterialTheme.typography.labelLarge)
                        }

                        OutlinedButton(
                            onClick = onRestart,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(vertical = 10.dp),
                            border = BorderStroke(1.dp, extended.borderStrong),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = extended.textPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Restart", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                    // WakeLock toggle
                    RunnerSettingToggleRow(
                        title = "WakeLock (layar mati tetap aktif)",
                        subtitle = if (runnerState.wakeLockHeld) {
                            "Aktif — CPU dijaga tetap menyala"
                        } else {
                            "Nonaktif — hemat baterai"
                        },
                        checked = runnerState.wakeLockEnabled,
                        onCheckedChange = onToggleWakeLock
                    )

                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                    // Auto-Restart jika Crash toggle
                    RunnerSettingToggleRow(
                        title = "Auto-Restart jika Crash",
                        subtitle = when {
                            runnerState.autoRestartCountdownSec != null ->
                                "Menghitung mundur ${runnerState.autoRestartCountdownSec} detik (percobaan #${runnerState.autoRestartAttempt})..."
                            runnerState.autoRestartEnabled ->
                                "Aktif — otomatis restart 4 detik setelah error/crash"
                            else -> "Nonaktif — bot berhenti saat crash"
                        },
                        checked = runnerState.autoRestartEnabled,
                        onCheckedChange = onToggleAutoRestart
                    )

                    if (isSelectedWeb) {
                        HorizontalDivider(thickness = 1.dp, color = dividerColor)
                        RunnerSettingToggleRow(
                            title = "Bagikan ke Wi-Fi (LAN 0.0.0.0)",
                            subtitle = if (runnerState.webBindLan) {
                                val ip = runnerState.lanIpAddress ?: "IP Wi-Fi"
                                "Aktif — bisa dibuka di http://$ip:${selectedProject?.port ?: 8081}"
                            } else {
                                "Nonaktif — hanya 127.0.0.1 di HP ini"
                            },
                            checked = runnerState.webBindLan,
                            onCheckedChange = onToggleLanShare
                        )
                        if (runnerState.webBindLan && runnerState.webServerRunning) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val lanText = runnerState.lanIpAddress?.let {
                                    "http://$it:${runnerState.webServerPort}"
                                } ?: "Wi-Fi/Hotspot belum terdeteksi"
                                Text(
                                    text = lanText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extended.running,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { onCopyLanUrl(runnerState.webServerPort) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "Copy LAN",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extended.textPrimary
                                    )
                                }
                            }
                        }
                    } else if (runnerState.botRunning && runnerState.lanIpAddress != null && selectedProject != null) {
                        HorizontalDivider(thickness = 1.dp, color = dividerColor)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "IP Wi-Fi lokal: ${runnerState.lanIpAddress}:${selectedProject.port}",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { onCopyLanUrl(selectedProject.port) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Copy URL",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.textPrimary
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                    RunnerSettingToggleRow(
                        title = "Auto-Start saat HP Boot",
                        subtitle = if (autoStartOnBoot) {
                            "Aktif — proyek terakhir otomatis berjalan setelah HP menyala"
                        } else {
                            "Nonaktif — jalankan proyek secara manual"
                        },
                        checked = autoStartOnBoot,
                        onCheckedChange = onToggleAutoStartOnBoot
                    )

                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Batasan Baterai (Hosting 24 Jam)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = extended.textPrimary
                            )
                            Text(
                                text = if (isIgnoringBatteryOptimizations) {
                                    "Bebas batasan — aman berjalan di latar belakang"
                                } else {
                                    "Masih dibatasi sistem — berisiko dimatikan saat layar mati"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isIgnoringBatteryOptimizations) extended.running else extended.warning
                            )
                        }
                        if (!isIgnoringBatteryOptimizations) {
                            OutlinedButton(
                                onClick = onRequestBatteryOptimizationExemption,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, extended.warningBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Izinkan",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.warning
                                )
                            }
                        }
                    }
                }
            }
        }

        // Shortcut banner if latest error exists
        runnerState.lastError?.let { error ->
            item {
                GlassCard(
                    shape = RoundedCornerShape(22.dp),
                    tintColor = extended.errorSurface.copy(alpha = if (extended.isDark) 0.40f else 0.66f),
                    borderAccent = extended.error,
                    onClick = onOpenErrorGuide,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = extended.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = error.title ?: "Error terdeteksi",
                                style = MaterialTheme.typography.titleSmall,
                                color = extended.error
                            )
                            Text(
                                text = error.summary ?: "Ketuk untuk melihat panduan perbaikan di Error Guide.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "Lihat →",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.error
                        )
                    }
                }
            }
        }

        // npm install command input
        item {
            GlassCard(
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Build,
                            contentDescription = null,
                            tint = extended.textSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "PERINTAH DEPENDENSI",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.textSecondary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = npmCommand,
                            onValueChange = { npmCommand = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = "npm install @whiskeysockets/baileys",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extended.textTertiary
                                )
                            },
                            textStyle = MaterialTheme.typography.labelMedium.copy(
                                color = extended.textPrimary
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (npmCommand.isNotBlank()) {
                                        onRunNpmInstall(npmCommand.trim())
                                    }
                                }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = extended.borderStrong,
                                unfocusedBorderColor = extended.border,
                                cursorColor = extended.textPrimary,
                                focusedContainerColor = extended.consoleBackground,
                                unfocusedContainerColor = extended.consoleBackground
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )

                        val canRunNpm = npmCommand.isNotBlank()
                        Button(
                            onClick = { onRunNpmInstall(npmCommand.trim()) },
                            enabled = canRunNpm,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (canRunNpm) extended.borderStrong else extended.border
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = extended.surfaceElevated,
                                contentColor = extended.textPrimary,
                                disabledContainerColor = extended.surfaceMuted,
                                disabledContentColor = extended.textTertiary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (canRunNpm) extended.textPrimary else extended.textTertiary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Run",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (canRunNpm) extended.textPrimary else extended.textTertiary
                            )
                        }
                    }

                    Text(
                        text = when {
                            isSelectedWeb -> "Proyek website statis umumnya tidak memerlukan npm install."
                            selectedProject.kind == ProjectKind.TELEGRAM_BOT && selectedProject.runtime == RuntimeKind.PYTHON ->
                                "Bot Telegram Python terdeteksi — kelola library Python di environment runtime."
                            npmSummary.hasPackageJson ->
                                "package.json: ${npmSummary.dependencyCount} paket • node_modules: ${if (npmSummary.hasNodeModules) "Terpasang" else "Belum ada"}"
                            else -> "Contoh: npm install atau npm install @whiskeysockets/baileys"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textTertiary
                    )

                    if (!isSelectedWeb && selectedProject.runtime == RuntimeKind.NODE) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ViewportToggleChip(
                                label = "npm install",
                                selected = false,
                                onClick = {
                                    npmCommand = "npm install"
                                    onRunNpmInstall("npm install")
                                }
                            )
                            ViewportToggleChip(
                                label = "npm ls --depth=0",
                                selected = false,
                                onClick = {
                                    npmCommand = "npm ls --depth=0"
                                    onRunNpmInstall("npm ls --depth=0")
                                }
                            )
                            if (npmSummary.hasNodeModules) {
                                ViewportToggleChip(
                                    label = "Hapus node_modules",
                                    selected = false,
                                    onClick = { showConfirmDeleteNodeModules = true }
                                )
                            }
                        }
                    }
                }
            }

            if (showConfirmDeleteNodeModules) {
                AlertDialog(
                    onDismissRequest = { showConfirmDeleteNodeModules = false },
                    containerColor = extended.surface,
                    titleContentColor = extended.textPrimary,
                    textContentColor = extended.textSecondary,
                    title = { Text("Hapus node_modules?", style = MaterialTheme.typography.titleLarge) },
                    text = {
                        Text(
                            text = "Folder node_modules pada \"${selectedProject.name}\" akan dihapus. Jalankan npm install setelahnya untuk memasang ulang paket.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                showConfirmDeleteNodeModules = false
                                onClearNodeModules(selectedProject)
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = extended.error,
                                contentColor = extended.textOnAccent
                            )
                        ) {
                            Text("Hapus", style = MaterialTheme.typography.labelLarge)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showConfirmDeleteNodeModules = false }) {
                            Text("Batal", color = extended.textSecondary)
                        }
                    }
                )
            }
        }

        // WebView Preview (khusus mode website statis)
        if (isSelectedWeb) {
            item {
                GlassCard(
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "WEBVIEW PREVIEW",
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.textSecondary
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ViewportToggleChip(
                                    label = PreviewViewport.MOBILE.label,
                                    selected = previewEnabled && viewport == PreviewViewport.MOBILE,
                                    onClick = {
                                        previewEnabled = true
                                        viewport = PreviewViewport.MOBILE
                                    }
                                )
                                ViewportToggleChip(
                                    label = PreviewViewport.DESKTOP.label,
                                    selected = previewEnabled && viewport == PreviewViewport.DESKTOP,
                                    onClick = {
                                        previewEnabled = true
                                        viewport = PreviewViewport.DESKTOP
                                    }
                                )
                                IconButton(
                                    onClick = { previewReloadKey++ },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Muat ulang preview",
                                        tint = extended.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        val previewUrl = runnerState.webServerUrl
                        if (previewEnabled && isActiveRunning && !previewUrl.isNullOrBlank()) {
                            StaticWebViewPreview(
                                url = previewUrl,
                                projectKey = "${selectedProject.id}|${runnerState.webRootDir.orEmpty()}",
                                viewport = viewport,
                                reloadKey = previewReloadKey,
                                backgroundArgb = extended.background.toArgb(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(320.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .border(1.dp, extended.borderStrong, RoundedCornerShape(16.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(110.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(extended.consoleBackground)
                                    .border(1.dp, extended.border, RoundedCornerShape(16.dp))
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Tekan Start untuk menyalakan server lokal dan melihat preview website di sini.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textTertiary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onOpenInBrowser(selectedProject) },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, extended.borderStrong),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = extended.textPrimary),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                            ) {
                                Icon(
                                    imageVector = LocalRunIcons.ExternalLink,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Buka di Browser", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { onCopyUrl(selectedProject) },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, extended.borderStrong),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = extended.textPrimary),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                            ) {
                                Icon(
                                    imageVector = LocalRunIcons.Copy,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Copy URL", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        // Live Log Terminal dengan filter Semua | Error, Copy Log, Export .txt, Clear
        item {
            GlassCard(
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "LIVE LOG",
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.textSecondary
                            )
                            Text(
                                text = "${filteredLogs.size}/${logs.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.textTertiary
                            )
                        }

                        SegmentedSwitch(
                            items = LogFilter.entries,
                            selected = logFilter,
                            labelProvider = { it.label },
                            onSelect = { logFilter = it },
                            compact = true
                        )
                    }

                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                    val combinedFilteredText = remember(filteredLogs) {
                        filteredLogs.joinToString("\n") { formatLogLine(it) }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { wrapLogs = !wrapLogs },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (wrapLogs) "Wrap: ON" else "Wrap: OFF",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (wrapLogs) extended.running else extended.textSecondary
                            )
                        }

                        TextButton(
                            onClick = { onCopyLogs(combinedFilteredText) },
                            enabled = filteredLogs.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = LocalRunIcons.Copy,
                                contentDescription = null,
                                tint = if (filteredLogs.isNotEmpty()) extended.textPrimary else extended.textTertiary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Copy Log",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (filteredLogs.isNotEmpty()) extended.textPrimary else extended.textTertiary
                            )
                        }

                        TextButton(
                            onClick = { onExportLogs(combinedFilteredText) },
                            enabled = filteredLogs.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = LocalRunIcons.Download,
                                contentDescription = null,
                                tint = if (filteredLogs.isNotEmpty()) extended.textPrimary else extended.textTertiary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Export .txt",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (filteredLogs.isNotEmpty()) extended.textPrimary else extended.textTertiary
                            )
                        }

                        TextButton(
                            onClick = onClearLogs,
                            enabled = logs.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = null,
                                tint = if (logs.isNotEmpty()) extended.textSecondary else extended.textTertiary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Clear",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (logs.isNotEmpty()) extended.textSecondary else extended.textTertiary
                            )
                        }
                    }

                    runnerState.latestPairingCode?.takeIf { runnerState.botRunning }?.let { pairingCode ->
                        HorizontalDivider(thickness = 1.dp, color = extended.runningBorder)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(extended.runningSurface)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "WHATSAPP PAIRING CODE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.running
                                )
                                Text(
                                    text = pairingCode,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = extended.textPrimary
                                )
                            }
                            OutlinedButton(
                                onClick = { onCopyPairingCode(pairingCode) },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, extended.runningBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = LocalRunIcons.Copy,
                                    contentDescription = null,
                                    tint = extended.running,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Copy Code",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.running
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .background(extended.consoleBackground)
                            .padding(10.dp)
                    ) {
                        if (filteredLogs.isEmpty()) {
                            Text(
                                text = if (logFilter == LogFilter.ERROR) {
                                    "$ Tidak ada baris error pada log saat ini."
                                } else {
                                    "$ Menunggu output stdout/stderr..."
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = extended.textTertiary
                            )
                        } else {
                            val listModifier = if (wrapLogs) {
                                Modifier.fillMaxSize()
                            } else {
                                Modifier
                                    .fillMaxSize()
                                    .horizontalScroll(rememberScrollState())
                            }
                            LazyColumn(
                                state = logListState,
                                modifier = listModifier,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                items(items = filteredLogs, key = { it.id }) { entry ->
                                    val color = when {
                                        entry.parsedError?.matched == true -> extended.error
                                        entry.source == RunnerForegroundService.LogSource.STDERR ->
                                            extended.consoleStderr
                                        entry.source == RunnerForegroundService.LogSource.SYSTEM ->
                                            extended.consoleSystem
                                        entry.source == RunnerForegroundService.LogSource.STDIN ->
                                            extended.running
                                        else -> extended.consoleStdout
                                    }
                                    Text(
                                        text = formatLogLine(entry),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 11.sp,
                                            lineHeight = 16.sp
                                        ),
                                        color = color,
                                        softWrap = wrapLogs
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = dividerColor)

                    val canSendStdin = runnerState.botRunning
                    val submitStdin = {
                        if (canSendStdin) {
                            onSendStdin(stdinInput)
                            stdinInput = ""
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = stdinInput,
                            onValueChange = { stdinInput = it },
                            enabled = canSendStdin,
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = "Kirim input ke console (stdin)...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extended.textTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            textStyle = MaterialTheme.typography.labelMedium.copy(
                                color = if (canSendStdin) extended.textPrimary else extended.textTertiary
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = { submitStdin() }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = extended.borderStrong,
                                unfocusedBorderColor = extended.border,
                                disabledBorderColor = extended.border,
                                cursorColor = extended.textPrimary,
                                focusedContainerColor = extended.consoleBackground,
                                unfocusedContainerColor = extended.consoleBackground,
                                disabledContainerColor = extended.surfaceMuted,
                                focusedTextColor = extended.textPrimary,
                                unfocusedTextColor = extended.textPrimary,
                                disabledTextColor = extended.textTertiary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )

                        Button(
                            onClick = submitStdin,
                            enabled = canSendStdin,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (canSendStdin) extended.borderStrong else extended.border
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = extended.surfaceElevated,
                                contentColor = extended.textPrimary,
                                disabledContainerColor = extended.surfaceMuted,
                                disabledContentColor = extended.textTertiary
                            )
                        ) {
                            Icon(
                                imageVector = LocalRunIcons.Send,
                                contentDescription = "Kirim",
                                tint = if (canSendStdin) extended.textPrimary else extended.textTertiary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Send",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (canSendStdin) extended.textPrimary else extended.textTertiary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResourceMonitorBar(
    uptimeSeconds: Long,
    appRamMb: Int,
    childRamMb: Int,
    port: Int,
    onPortClick: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    val dividerColor = if (extended.isDark) Color.White.copy(alpha = 0.09f) else extended.border
    GlassCard(
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MetricCell(
                label = "UPTIME",
                value = RunnerForegroundService.formatDurationCompact(uptimeSeconds),
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(26.dp)
                    .background(dividerColor)
            )
            MetricCell(
                label = if (childRamMb > 0) "RAM TOTAL" else "RAM APP",
                value = "${appRamMb + childRamMb} MB",
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp)
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(26.dp)
                    .background(dividerColor)
            )
            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onPortClick)
                    .padding(start = 12.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = "PORT",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.textTertiary
                )
                Text(
                    text = "$port ✎",
                    style = MaterialTheme.typography.labelMedium,
                    color = extended.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val extended = LocalRunThemeTokens.colors
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = extended.textTertiary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = extended.textPrimary,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun RunnerSettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = extended.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = extended.textTertiary
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = extended.textOnAccent,
                checkedTrackColor = extended.running,
                uncheckedThumbColor = extended.textSecondary,
                uncheckedTrackColor = extended.surfaceElevated,
                uncheckedBorderColor = extended.borderStrong
            )
        )
    }
}

@Composable
private fun ConfigEditorDialog(
    state: ConfigEditorState,
    onSelectOption: (ConfigFileOption) -> Unit,
    onContentChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = extended.surface,
            shape = RoundedCornerShape(28.dp),
            border = BorderStroke(1.dp, glassBorderBrush(isDark = extended.isDark)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "EDIT CONFIG / .ENV",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.textTertiary
                        )
                        Text(
                            text = state.project.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = extended.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Tutup editor",
                            tint = extended.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Pemilih file config (.env, config.js, setting.js, dll.)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.options.forEach { option ->
                        val selected = option.absolutePath == state.selectedOption.absolutePath
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (selected) extended.textPrimary else extended.surfaceElevated
                                )
                                .border(
                                    1.dp,
                                    if (selected) extended.textPrimary else extended.border,
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable { onSelectOption(option) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (option.exists) option.fileName else "${option.fileName} (baru)",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) extended.textOnAccent else extended.textSecondary,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }

                if (state.isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = extended.textPrimary
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = state.content,
                        onValueChange = onContentChange,
                        textStyle = MaterialTheme.typography.labelMedium.copy(
                            color = extended.textPrimary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        ),
                        placeholder = {
                            Text(
                                text = "BOT_TOKEN=123456:ABCDEF\nPREFIX=!\nOWNER=62812xxxx",
                                style = MaterialTheme.typography.labelMedium,
                                color = extended.textTertiary
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = extended.borderStrong,
                            unfocusedBorderColor = extended.border,
                            cursorColor = extended.textPrimary,
                            focusedContainerColor = extended.consoleBackground,
                            unfocusedContainerColor = extended.consoleBackground
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 220.dp, max = 360.dp)
                    )
                }

                Text(
                    text = "File: ${state.selectedOption.fileName} • Perubahan diterapkan saat proyek di-restart.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.textTertiary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, extended.borderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = extended.textSecondary
                        )
                    ) {
                        Text("Batal", style = MaterialTheme.typography.labelLarge)
                    }
                    Button(
                        onClick = onSave,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = extended.textPrimary,
                            contentColor = extended.textOnAccent
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Simpan", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun FileManagerDialog(
    state: FileManagerState,
    onNavigateDir: (String) -> Unit,
    onOpenFile: (ProjectFileItem) -> Unit,
    onContentChange: (String) -> Unit,
    onSaveFile: () -> Unit,
    onCloseEditor: () -> Unit,
    onDeleteFile: (ProjectFileItem) -> Unit,
    onResetWaSession: () -> Unit,
    onSetEntryPoint: (ProjectFileItem) -> Unit,
    onDismiss: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    var pendingDeleteItem by remember { mutableStateOf<ProjectFileItem?>(null) }
    var showConfirmResetWa by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = extended.surface,
            shape = RoundedCornerShape(28.dp),
            border = BorderStroke(1.dp, glassBorderBrush(isDark = extended.isDark)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.editingFile != null) "EDIT FILE PROYEK" else "KELOLA FILE PROYEK",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.textTertiary
                        )
                        Text(
                            text = state.editingFile?.relativePath ?: state.project.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = extended.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Tutup",
                            tint = extended.textSecondary
                        )
                    }
                }

                if (state.editingFile != null) {
                    OutlinedTextField(
                        value = state.editingContent,
                        onValueChange = onContentChange,
                        textStyle = MaterialTheme.typography.labelMedium.copy(
                            color = extended.textPrimary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = extended.borderStrong,
                            unfocusedBorderColor = extended.border,
                            cursorColor = extended.textPrimary,
                            focusedContainerColor = extended.consoleBackground,
                            unfocusedContainerColor = extended.consoleBackground
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(290.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onCloseEditor) {
                            Text("Kembali", color = extended.textSecondary)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onSaveFile,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = extended.textPrimary,
                                contentColor = extended.textOnAccent
                            )
                        ) {
                            Text("Simpan", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                } else {
                    val rootCanonical = remember(state.project.rootDir) {
                        runCatching { File(state.project.rootDir).canonicalPath }.getOrDefault(state.project.rootDir)
                    }
                    val currentCanonical = remember(state.currentDir) {
                        runCatching { File(state.currentDir).canonicalPath }.getOrDefault(state.currentDir)
                    }
                    val isSubfolder = currentCanonical != rootCanonical

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isSubfolder) {
                                OutlinedButton(
                                    onClick = {
                                        val parent = File(currentCanonical).parent ?: rootCanonical
                                        onNavigateDir(parent)
                                    },
                                    shape = RoundedCornerShape(7.dp),
                                    border = BorderStroke(1.dp, extended.borderStrong),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text("↑ Naik", style = MaterialTheme.typography.labelSmall, color = extended.textPrimary)
                                }
                            }
                            val relDir = if (!isSubfolder) "/" else "/" + currentCanonical.removePrefix(rootCanonical + File.separator)
                            Text(
                                text = relDir,
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (state.hasWaSessionDir) {
                            OutlinedButton(
                                onClick = { showConfirmResetWa = true },
                                shape = RoundedCornerShape(7.dp),
                                border = BorderStroke(1.dp, extended.errorBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text(
                                    text = "Reset Sesi WA",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.error
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = extended.border)

                    if (state.items.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Folder kosong.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textTertiary
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(290.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(items = state.items, key = { it.absolutePath }) { item ->
                                val isEntry = !item.isDirectory && pathsEqual(state.project.entryFile, item.absolutePath)
                                val canBeEntry = !item.isDirectory && (
                                    item.name.endsWith(".js", ignoreCase = true) ||
                                        item.name.endsWith(".mjs", ignoreCase = true) ||
                                        item.name.endsWith(".cjs", ignoreCase = true) ||
                                        item.name.endsWith(".py", ignoreCase = true) ||
                                        item.name.endsWith(".html", ignoreCase = true)
                                    )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(extended.surfaceElevated)
                                        .border(
                                            1.dp,
                                            if (isEntry) extended.runningBorder else extended.border,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable { onOpenFile(item) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (item.isDirectory) "DIR" else "FILE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (item.isDirectory) extended.warning else extended.textTertiary
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = extended.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val meta = buildString {
                                            if (item.isDirectory) {
                                                append("Folder")
                                            } else {
                                                append("${item.sizeBytes} B")
                                            }
                                            if (isEntry) {
                                                append(" • ENTRY POINT")
                                            }
                                        }
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isEntry) extended.running else extended.textSecondary
                                        )
                                    }

                                    if (canBeEntry && !isEntry) {
                                        TextButton(
                                            onClick = { onSetEntryPoint(item) },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "Set Entry",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = extended.textPrimary
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { pendingDeleteItem = item },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Hapus",
                                            tint = extended.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDeleteItem?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDeleteItem = null },
            containerColor = extended.surface,
            titleContentColor = extended.textPrimary,
            textContentColor = extended.textSecondary,
            title = { Text("Hapus ${if (item.isDirectory) "folder" else "file"}?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = "\"${item.name}\" akan dihapus permanen dari proyek.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteItem = null
                        onDeleteFile(item)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = extended.error,
                        contentColor = extended.textOnAccent
                    )
                ) {
                    Text("Hapus", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteItem = null }) {
                    Text("Batal", color = extended.textSecondary)
                }
            }
        )
    }

    if (showConfirmResetWa) {
        AlertDialog(
            onDismissRequest = { showConfirmResetWa = false },
            containerColor = extended.surface,
            titleContentColor = extended.textPrimary,
            textContentColor = extended.textSecondary,
            title = { Text("Reset Sesi WhatsApp?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = "Folder sesi auth Baileys akan dihapus agar Anda bisa pairing ulang dari awal.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmResetWa = false
                        onResetWaSession()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = extended.error,
                        contentColor = extended.textOnAccent
                    )
                ) {
                    Text("Reset Sesi", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmResetWa = false }) {
                    Text("Batal", color = extended.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun EditPortDialog(
    project: LocalProject,
    allProjects: List<LocalProject>,
    onSave: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    var portInput by remember(project.id) { mutableStateOf(project.port.toString()) }
    val parsedPort = portInput.trim().toIntOrNull()
    val isValid = parsedPort != null && parsedPort in 1024..65535
    val conflictProject = remember(parsedPort, allProjects, project.id) {
        if (parsedPort == null) null else allProjects.firstOrNull {
            it.id != project.id && it.port == parsedPort && it.kind == project.kind
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = extended.surface,
        titleContentColor = extended.textPrimary,
        textContentColor = extended.textSecondary,
        title = {
            Column {
                Text(
                    text = "CUSTOM PORT",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.textTertiary
                )
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Masukkan port antara 1024 hingga 65535 (mis. 8081, 8082, 8083).",
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.textSecondary
                )
                OutlinedTextField(
                    value = portInput,
                    onValueChange = { input ->
                        if (input.length <= 5 && input.all { it.isDigit() }) {
                            portInput = input
                        }
                    },
                    singleLine = true,
                    isError = portInput.isNotBlank() && !isValid,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    textStyle = MaterialTheme.typography.labelMedium.copy(
                        color = extended.textPrimary,
                        fontSize = 14.sp
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = extended.borderStrong,
                        unfocusedBorderColor = extended.border,
                        cursorColor = extended.textPrimary,
                        focusedContainerColor = extended.consoleBackground,
                        unfocusedContainerColor = extended.consoleBackground
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (portInput.isNotBlank() && !isValid) {
                    Text(
                        text = "Port harus berupa angka 1024–65535.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.error
                    )
                } else if (conflictProject != null) {
                    Text(
                        text = "Peringatan: port $parsedPort juga dipakai \"${conflictProject.name}\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.warning
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (parsedPort != null) onSave(parsedPort) },
                enabled = isValid,
                colors = ButtonDefaults.buttonColors(
                    containerColor = extended.textPrimary,
                    contentColor = extended.textOnAccent,
                    disabledContainerColor = extended.surfaceElevated,
                    disabledContentColor = extended.textTertiary
                ),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Simpan", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    "Batal",
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.textSecondary
                )
            }
        }
    )
}

@Composable
private fun <T> SegmentedSwitch(
    items: List<T>,
    selected: T,
    labelProvider: (T) -> String,
    onSelect: (T) -> Unit,
    compact: Boolean = false
) {
    val extended = LocalRunThemeTokens.colors
    val pillShape = RoundedCornerShape(50)
    val containerColor = if (extended.isDark) {
        Color.White.copy(alpha = 0.06f)
    } else {
        Color.White.copy(alpha = 0.50f)
    }
    val selectedFill = if (extended.isDark) {
        Color.White.copy(alpha = 0.16f)
    } else {
        Color.White.copy(alpha = 0.84f)
    }
    Row(
        modifier = Modifier
            .clip(pillShape)
            .background(containerColor)
            .border(1.dp, glassBorderBrush(isDark = extended.isDark, strong = true), pillShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items.forEach { item ->
            val isSelected = item == selected
            Box(
                modifier = Modifier
                    .clip(pillShape)
                    .background(if (isSelected) selectedFill else Color.Transparent)
                    .then(
                        if (isSelected) {
                            Modifier.border(
                                width = 1.dp,
                                brush = glassBorderBrush(isDark = extended.isDark, strong = true),
                                shape = pillShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelect(item) }
                    .padding(
                        horizontal = if (compact) 11.dp else 14.dp,
                        vertical = if (compact) 5.dp else 7.dp
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = labelProvider(item),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) extended.textPrimary else extended.textSecondary,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ViewportToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    val chipShape = RoundedCornerShape(50)
    val fill = when {
        selected && extended.isDark -> Color.White.copy(alpha = 0.18f)
        selected -> Color.White.copy(alpha = 0.88f)
        extended.isDark -> Color.White.copy(alpha = 0.06f)
        else -> Color.White.copy(alpha = 0.45f)
    }
    Box(
        modifier = Modifier
            .clip(chipShape)
            .background(fill)
            .border(
                width = 1.dp,
                brush = glassBorderBrush(
                    isDark = extended.isDark,
                    strong = selected
                ),
                shape = chipShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) extended.textPrimary else extended.textSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun StaticWebViewPreview(
    url: String,
    projectKey: String,
    viewport: PreviewViewport,
    reloadKey: Int,
    backgroundArgb: Int,
    modifier: Modifier = Modifier
) {
    val desktopUserAgent =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(backgroundArgb)
                webViewClient = WebViewClient()
                webChromeClient = WebChromeClient()
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    builtInZoomControls = true
                    displayZoomControls = false
                }
                tag = "$url|$projectKey|$viewport|$reloadKey"
                clearCache(true)
                applyViewport(this, viewport, desktopUserAgent)
                loadUrl(url)
                webViewRef = this
            }
        },
        update = { webView ->
            webView.setBackgroundColor(backgroundArgb)
            val signature = "$url|$projectKey|$viewport|$reloadKey"
            if (webView.tag != signature) {
                webView.tag = signature
                webView.clearCache(true)
                applyViewport(webView, viewport, desktopUserAgent)
                webView.loadUrl(url)
            }
        }
    )
}

private fun applyViewport(
    webView: WebView,
    viewport: PreviewViewport,
    desktopUserAgent: String
) {
    val settings = webView.settings
    when (viewport) {
        PreviewViewport.MOBILE -> {
            settings.useWideViewPort = false
            settings.loadWithOverviewMode = false
            settings.userAgentString = WebSettings.getDefaultUserAgent(webView.context)
            webView.setInitialScale(0)
        }

        PreviewViewport.DESKTOP -> {
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.userAgentString = desktopUserAgent
            webView.setInitialScale(50)
        }
    }
}

@Composable
private fun ErrorGuideTab(
    latestError: RustBridge.ParsedNodeError?,
    logs: List<RunnerForegroundService.LogEntry>,
    topContentPadding: Dp,
    bottomContentPadding: Dp,
    onOpenRunner: () -> Unit,
    onClearLogs: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    val recentParsedErrors = remember(logs) {
        logs.mapNotNull { it.parsedError }
            .filter { it.matched }
            .reversed()
            .distinctBy { "${it.code}|${it.file}|${it.line}|${it.rawSnippet}" }
            .take(15)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topContentPadding + 10.dp,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                eyebrow = "SMART ERROR PARSER",
                title = "Panduan perbaikan",
                subtitle = "Menerjemahkan error Node.js, Baileys, Bot Telegram & Python ke Bahasa Indonesia."
            )
        }

        if (latestError == null && recentParsedErrors.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Tidak ada error terdeteksi",
                    description = "Saat bot atau server mengalami masalah seperti Cannot find module, SyntaxError, EADDRINUSE, ENOENT, putusnya sesi Baileys, atau token Telegram tidak valid, ringkasannya akan muncul otomatis di sini."
                )
            }
            item {
                OutlinedButton(
                    onClick = onOpenRunner,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, extended.borderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = extended.textPrimary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Kembali ke Runner", style = MaterialTheme.typography.labelLarge)
                }
            }
        } else {
            val primaryError = latestError ?: recentParsedErrors.first()
            item {
                ErrorDetailCard(error = primaryError, highlighted = true)
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenRunner,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = extended.textPrimary,
                            contentColor = extended.textOnAccent
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Buka Live Log", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onClearLogs,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, extended.borderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = extended.textSecondary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Bersihkan Riwayat", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            val historyWithoutTop = recentParsedErrors.drop(1)
            if (historyWithoutTop.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "RIWAYAT ERROR LAINNYA (${historyWithoutTop.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.textTertiary
                    )
                }
                items(historyWithoutTop) { error ->
                    ErrorDetailCard(error = error, highlighted = false)
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            SupportedPatternsReferenceCard()
        }
    }
}

@Composable
private fun ErrorDetailCard(
    error: RustBridge.ParsedNodeError,
    highlighted: Boolean
) {
    val extended = LocalRunThemeTokens.colors
    val isWarning = error.severity.equals("warning", ignoreCase = true)
    val accent = if (isWarning) extended.warning else extended.error
    val tint = when {
        highlighted && isWarning -> extended.warningSurface.copy(alpha = if (extended.isDark) 0.40f else 0.66f)
        highlighted -> extended.errorSurface.copy(alpha = if (extended.isDark) 0.40f else 0.66f)
        else -> null
    }
    val borderColor = when {
        highlighted && isWarning -> extended.warningBorder
        highlighted -> extended.errorBorder
        else -> extended.border
    }

    GlassCard(
        shape = RoundedCornerShape(24.dp),
        tintColor = tint,
        borderAccent = if (highlighted) accent else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MonoBadge(
                    text = error.code ?: "RUNTIME_ERROR",
                    tint = accent,
                    bg = extended.background.copy(alpha = if (extended.isDark) 0.72f else 0.84f),
                    border = borderColor
                )
                if (highlighted) {
                    Text(
                        text = "TERBARU",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                }
            }

            Text(
                text = error.title ?: "Terjadi kesalahan saat eksekusi",
                style = MaterialTheme.typography.titleLarge,
                color = extended.textPrimary
            )

            if (!error.file.isNullOrBlank() || error.line != null) {
                val locationLabel = buildString {
                    append(error.file?.let { File(it).name } ?: "File tidak diketahui")
                    if (error.line != null) {
                        append(" • baris ")
                        append(error.line)
                        if (error.column != null) {
                            append(", kol ")
                            append(error.column)
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(extended.consoleBackground)
                        .border(1.dp, extended.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "LOKASI",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.textTertiary
                    )
                    Text(
                        text = locationLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = extended.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "PENYEBAB",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.textTertiary
                )
                Text(
                    text = error.summary ?: "Tidak ada ringkasan tambahan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extended.textPrimary
                )
            }

            if (!error.suggestion.isNullOrBlank()) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = if (highlighted) borderColor else if (extended.isDark) Color.White.copy(alpha = 0.08f) else extended.border
                )
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "SARAN PERBAIKAN",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.running
                    )
                    Text(
                        text = error.suggestion,
                        style = MaterialTheme.typography.bodyMedium,
                        color = extended.textPrimary
                    )
                }
            }

            if (error.rawSnippet.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "CUPLIKAN LOG",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.textTertiary
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(extended.consoleBackground)
                            .border(1.dp, extended.border, RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = error.rawSnippet,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            ),
                            color = extended.consoleStderr
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportedPatternsReferenceCard() {
    val extended = LocalRunThemeTokens.colors
    val dividerColor = if (extended.isDark) Color.White.copy(alpha = 0.08f) else extended.border
    val items = listOf(
        "MODULE_NOT_FOUND" to "Paket npm belum terpasang atau path import file lokal salah.",
        "SYNTAX_ERROR" to "Salah tanda kurung, koma, atau import ES Module tanpa \"type\": \"module\".",
        "EADDRINUSE" to "Nomor port sudah dipakai proses/server lain (ubah lewat Custom Port).",
        "ENOENT" to "File atau folder yang diakses script tidak ditemukan.",
        "BAILEYS_SESSION" to "Sesi 401 loggedOut, 440 replaced, 515 restart, badSession, dan gangguan koneksi.",
        "TELEGRAM_BOT" to "401 Unauthorized (token bot salah), 409 Conflict (polling ganda), dan API error.",
        "PY_MODULE_NOT_FOUND" to "Library Python seperti python-telegram-bot belum tersedia.",
        "NPM_GIT_MISSING" to "npm mencoba spawn git (mis. libsignal Baileys); LocalRun auto-patch ke tarball HTTPS.",
        "EACCES" to "Izin akses ditolak pada folder cache/file atau saat memanggil binary yang tidak tersedia."
    )

    GlassCard(
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "POLA YANG DIDETEKSI OTOMATIS",
                style = MaterialTheme.typography.labelSmall,
                color = extended.textTertiary
            )
            items.forEachIndexed { index, (code, desc) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = code,
                        style = MaterialTheme.typography.labelMedium,
                        color = extended.textPrimary
                    )
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textSecondary
                    )
                }
                if (index < items.lastIndex) {
                    HorizontalDivider(thickness = 1.dp, color = dividerColor)
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    eyebrow: String,
    title: String,
    subtitle: String?
) {
    val extended = LocalRunThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = eyebrow,
            style = MaterialTheme.typography.labelSmall,
            color = extended.textTertiary
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = extended.textPrimary
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = extended.textSecondary
            )
        }
    }
}

@Composable
private fun EmptyStateCard(
    title: String,
    description: String
) {
    val extended = LocalRunThemeTokens.colors
    GlassCard(
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = extended.textPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = extended.textSecondary
            )
        }
    }
}

@Composable
private fun StatusPill(
    label: String,
    isActive: Boolean,
    isError: Boolean
) {
    val extended = LocalRunThemeTokens.colors
    val pillShape = RoundedCornerShape(50)
    val bg = when {
        isError -> extended.errorSurface.copy(alpha = if (extended.isDark) 0.52f else 0.72f)
        isActive -> extended.runningSurface.copy(alpha = if (extended.isDark) 0.52f else 0.72f)
        extended.isDark -> Color.White.copy(alpha = 0.08f)
        else -> Color.White.copy(alpha = 0.58f)
    }
    val accent = when {
        isError -> extended.error
        isActive -> extended.running
        else -> null
    }
    val dot = accent ?: extended.textTertiary

    Row(
        modifier = Modifier
            .clip(pillShape)
            .background(bg)
            .border(
                width = 1.dp,
                brush = glassBorderBrush(
                    isDark = extended.isDark,
                    accentColor = accent,
                    strong = true
                ),
                shape = pillShape
            )
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dot)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isActive || isError) dot else extended.textPrimary,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun FixedMonoBadge(
    text: String,
    width: Dp,
    tint: Color,
    bg: Color,
    border: Color,
    verticalPadding: Dp = 4.dp
) {
    val extended = LocalRunThemeTokens.colors
    val pillShape = RoundedCornerShape(50)
    val isStatusAccent = tint != extended.textPrimary && tint != extended.textTertiary && tint != extended.textSecondary
    val resolvedBg = if (isStatusAccent) {
        bg.copy(alpha = if (extended.isDark) 0.45f else 0.68f)
    } else if (extended.isDark) {
        Color.White.copy(alpha = 0.08f)
    } else {
        Color.White.copy(alpha = 0.58f)
    }
    Box(
        modifier = Modifier
            .width(width)
            .clip(pillShape)
            .background(resolvedBg)
            .border(
                width = 1.dp,
                brush = glassBorderBrush(
                    isDark = extended.isDark,
                    accentColor = if (isStatusAccent) tint else null,
                    strong = true
                ),
                shape = pillShape
            )
            .padding(vertical = verticalPadding, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun MonoBadge(
    text: String,
    tint: Color,
    bg: Color,
    border: Color
) {
    val extended = LocalRunThemeTokens.colors
    val pillShape = RoundedCornerShape(50)
    val isStatusAccent = tint != extended.textPrimary && tint != extended.textSecondary && tint != extended.textTertiary
    val resolvedBg = if (isStatusAccent) {
        bg.copy(alpha = if (extended.isDark) 0.48f else 0.72f)
    } else if (extended.isDark) {
        Color.White.copy(alpha = 0.08f)
    } else {
        Color.White.copy(alpha = 0.56f)
    }
    Box(
        modifier = Modifier
            .clip(pillShape)
            .background(resolvedBg)
            .border(
                width = 1.dp,
                brush = glassBorderBrush(
                    isDark = extended.isDark,
                    accentColor = if (isStatusAccent) tint else null,
                    strong = false
                ),
                shape = pillShape
            )
            .padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun CompactMetaChip(
    text: String,
    onClick: (() -> Unit)?
) {
    val extended = LocalRunThemeTokens.colors
    val pillShape = RoundedCornerShape(50)
    val fill = if (extended.isDark) {
        Color.White.copy(alpha = 0.06f)
    } else {
        Color.White.copy(alpha = 0.50f)
    }
    val baseModifier = Modifier
        .clip(pillShape)
        .background(fill)
        .border(
            width = 1.dp,
            brush = glassBorderBrush(isDark = extended.isDark),
            shape = pillShape
        )
    val clickableModifier = if (onClick != null) baseModifier.clickable(onClick = onClick) else baseModifier

    Box(
        modifier = clickableModifier.padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = extended.textSecondary,
            maxLines = 1
        )
    }
}

private fun formatLogLine(entry: RunnerForegroundService.LogEntry): String {
    val formatter = SimpleDateFormat("HH:mm:ss", Locale.US)
    val time = formatter.format(Date(entry.timestampMillis))
    val tag = when (entry.source) {
        RunnerForegroundService.LogSource.STDOUT -> "OUT"
        RunnerForegroundService.LogSource.STDERR -> "ERR"
        RunnerForegroundService.LogSource.SYSTEM -> "SYS"
        RunnerForegroundService.LogSource.STDIN -> "INPUT"
    }
    return if (entry.source == RunnerForegroundService.LogSource.STDIN) {
        "[$time] [$tag] > ${entry.rawText}"
    } else {
        "[$time] [$tag] ${entry.rawText}"
    }
}

private fun formatRelativeTimestamp(timestampMillis: Long): String {
    val formatter = SimpleDateFormat("dd MMM HH:mm", Locale("id", "ID"))
    return formatter.format(Date(timestampMillis))
}

private fun formatHistoryTimestamp(timestampMillis: Long): String {
    val formatter = SimpleDateFormat("dd MMM HH:mm:ss", Locale("id", "ID"))
    return formatter.format(Date(timestampMillis))
}

private fun pathsEqual(runningPath: String?, projectPath: String?): Boolean {
    if (runningPath.isNullOrBlank() || projectPath.isNullOrBlank()) {
        return false
    }
    val canonicalRunning = runCatching { File(runningPath).canonicalPath }.getOrDefault(runningPath)
    val canonicalProject = runCatching { File(projectPath).canonicalPath }.getOrDefault(projectPath)
    return canonicalRunning == canonicalProject ||
        canonicalRunning.startsWith(canonicalProject + File.separator)
}
