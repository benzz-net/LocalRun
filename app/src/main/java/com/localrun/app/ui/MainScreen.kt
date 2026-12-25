package com.localrun.app.ui

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.localrun.app.RunnerForegroundService
import com.localrun.app.RustBridge
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ProjectKind(val label: String, val badge: String) {
    STATIC_WEB("Website Statis", "WEB"),
    NODE_BOT("Bot WhatsApp / Node.js", "BOT")
}

data class LocalProject(
    val id: String,
    val name: String,
    val kind: ProjectKind,
    val rootDir: String,
    val entryFile: String,
    val port: Int = 8080,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val lastRunAtMillis: Long? = null,
    val sourceLabel: String = ""
)

enum class LocalRunTab(val title: String, val icon: ImageVector) {
    PROJECTS("Projects", Icons.Default.List),
    RUNNER("Runner", Icons.Default.PlayArrow),
    ERROR_GUIDE("Error Guide", Icons.Default.Warning)
}

enum class PreviewViewport(val label: String) {
    MOBILE("Mobile"),
    DESKTOP("Desktop")
}

data class MainUiCallbacks(
    val onImportWebsiteZip: () -> Unit,
    val onImportJsFile: () -> Unit,
    val onImportBotZip: () -> Unit,
    val onSelectProject: (LocalProject) -> Unit,
    val onOpenAndRunProject: (LocalProject) -> Unit,
    val onDeleteProject: (LocalProject) -> Unit,
    val onStartActive: () -> Unit,
    val onStopActive: () -> Unit,
    val onRestartActive: () -> Unit,
    val onToggleWakeLock: (Boolean) -> Unit,
    val onRunNpmInstall: (String) -> Unit,
    val onClearLogs: () -> Unit,
    val onDismissBanner: () -> Unit
)

@Composable
fun MainScreen(
    projects: List<LocalProject>,
    selectedProject: LocalProject?,
    runnerState: RunnerForegroundService.RunnerState,
    logs: List<RunnerForegroundService.LogEntry>,
    isImporting: Boolean,
    bannerMessage: String?,
    bannerIsError: Boolean,
    rustEngineVersion: String,
    rustLibraryLoaded: Boolean,
    notificationPermissionGranted: Boolean,
    onRequestNotificationPermission: () -> Unit,
    selectedTab: LocalRunTab,
    onTabChange: (LocalRunTab) -> Unit,
    callbacks: MainUiCallbacks
) {
    val extended = LocalRunThemeTokens.colors
    val hasActiveError = runnerState.lastError != null
    val isAnyRunning = runnerState.webServerRunning || runnerState.botRunning

    Scaffold(
        containerColor = LocalRunPalette.Background,
        topBar = {
            EditorialTopBar(
                isRunning = isAnyRunning,
                runnerMode = runnerState.mode,
                rustEngineVersion = rustEngineVersion,
                rustLibraryLoaded = rustLibraryLoaded
            )
        },
        bottomBar = {
            LocalRunBottomNav(
                selectedTab = selectedTab,
                hasErrorBadge = hasActiveError,
                isRunning = isAnyRunning,
                onTabSelected = onTabChange
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(LocalRunPalette.Background)
        ) {
            if (bannerMessage != null) {
                InlineBanner(
                    message = bannerMessage,
                    isError = bannerIsError,
                    onDismiss = callbacks.onDismissBanner
                )
            }

            if (!notificationPermissionGranted) {
                NotificationPermissionStrip(
                    onRequestClick = onRequestNotificationPermission
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when (selectedTab) {
                    LocalRunTab.PROJECTS -> ProjectsTab(
                        projects = projects,
                        selectedProject = selectedProject,
                        runnerState = runnerState,
                        isImporting = isImporting,
                        onImportWebsiteZip = callbacks.onImportWebsiteZip,
                        onImportJsFile = callbacks.onImportJsFile,
                        onImportBotZip = callbacks.onImportBotZip,
                        onSelectProject = callbacks.onSelectProject,
                        onOpenAndRunProject = callbacks.onOpenAndRunProject,
                        onDeleteProject = callbacks.onDeleteProject
                    )

                    LocalRunTab.RUNNER -> RunnerTab(
                        selectedProject = selectedProject,
                        runnerState = runnerState,
                        logs = logs,
                        onStart = callbacks.onStartActive,
                        onStop = callbacks.onStopActive,
                        onRestart = callbacks.onRestartActive,
                        onToggleWakeLock = callbacks.onToggleWakeLock,
                        onRunNpmInstall = callbacks.onRunNpmInstall,
                        onClearLogs = callbacks.onClearLogs,
                        onOpenProjects = { onTabChange(LocalRunTab.PROJECTS) },
                        onOpenErrorGuide = { onTabChange(LocalRunTab.ERROR_GUIDE) }
                    )

                    LocalRunTab.ERROR_GUIDE -> ErrorGuideTab(
                        latestError = runnerState.lastError,
                        logs = logs,
                        onOpenRunner = { onTabChange(LocalRunTab.RUNNER) },
                        onClearLogs = callbacks.onClearLogs
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = extended.border)
        }
    }
}

@Composable
private fun EditorialTopBar(
    isRunning: Boolean,
    runnerMode: RunnerForegroundService.RunnerMode,
    rustEngineVersion: String,
    rustLibraryLoaded: Boolean
) {
    val extended = LocalRunThemeTokens.colors
    Surface(
        color = LocalRunPalette.Background,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LocalRun",
                        style = MaterialTheme.typography.headlineSmall,
                        color = LocalRunPalette.TextPrimary
                    )
                    Text(
                        text = if (rustLibraryLoaded) {
                            "OFFLINE PANEL  •  RUST CORE v$rustEngineVersion"
                        } else {
                            "OFFLINE PANEL  •  CORE BELUM DIMUAT"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
            HorizontalDivider(thickness = 1.dp, color = extended.border)
        }
    }
}

@Composable
private fun LocalRunBottomNav(
    selectedTab: LocalRunTab,
    hasErrorBadge: Boolean,
    isRunning: Boolean,
    onTabSelected: (LocalRunTab) -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    NavigationBar(
        containerColor = LocalRunPalette.Surface,
        tonalElevation = 0.dp
    ) {
        LocalRunTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            NavigationBarItem(
                selected = selected,
                onClick = { onTabSelected(tab) },
                icon = {
                    Box {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.title,
                            modifier = Modifier.size(20.dp)
                        )
                        if (tab == LocalRunTab.ERROR_GUIDE && hasErrorBadge) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .align(Alignment.TopEnd)
                                    .clip(CircleShape)
                                    .background(LocalRunPalette.Error)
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
                },
                label = {
                    Text(
                        text = tab.title,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = LocalRunPalette.TextPrimary,
                    selectedTextColor = LocalRunPalette.TextPrimary,
                    unselectedIconColor = extended.textTertiary,
                    unselectedTextColor = extended.textTertiary,
                    indicatorColor = LocalRunPalette.SurfaceElevated
                )
            )
        }
    }
}

@Composable
private fun InlineBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    val bg = if (isError) extended.errorSurface else extended.runningSurface
    val border = if (isError) extended.errorBorder else extended.runningBorder
    val fg = if (isError) LocalRunPalette.Error else extended.running

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isError) Icons.Default.Warning else Icons.Default.Check,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = LocalRunPalette.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Tutup pesan",
                tint = extended.textSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun NotificationPermissionStrip(onRequestClick: () -> Unit) {
    val extended = LocalRunThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(extended.warningSurface)
            .border(1.dp, extended.warningBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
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
                color = LocalRunPalette.TextPrimary
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        TextButton(
            onClick = onRequestClick,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = "Izinkan",
                style = MaterialTheme.typography.labelLarge,
                color = extended.warning
            )
        }
    }
}

@Composable
private fun ProjectsTab(
    projects: List<LocalProject>,
    selectedProject: LocalProject?,
    runnerState: RunnerForegroundService.RunnerState,
    isImporting: Boolean,
    onImportWebsiteZip: () -> Unit,
    onImportJsFile: () -> Unit,
    onImportBotZip: () -> Unit,
    onSelectProject: (LocalProject) -> Unit,
    onOpenAndRunProject: (LocalProject) -> Unit,
    onDeleteProject: (LocalProject) -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    var pendingDelete by remember { mutableStateOf<LocalProject?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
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
            Surface(
                color = LocalRunPalette.Surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, extended.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ImportActionRow(
                        badge = "ZIP WEB",
                        title = "Upload ZIP Website",
                        description = "Ekstrak aman HTML/CSS/JS lalu sajikan di 127.0.0.1.",
                        enabled = !isImporting,
                        onClick = onImportWebsiteZip
                    )
                    HorizontalDivider(thickness = 1.dp, color = extended.border)
                    ImportActionRow(
                        badge = "FILE JS",
                        title = "Upload Script .js",
                        description = "Jalankan satu file JavaScript langsung dengan Node.js.",
                        enabled = !isImporting,
                        onClick = onImportJsFile
                    )
                    HorizontalDivider(thickness = 1.dp, color = extended.border)
                    ImportActionRow(
                        badge = "ZIP BOT",
                        title = "Upload ZIP Bot WhatsApp",
                        description = "Otomatis deteksi entry point Baileys dari package.json atau index.js.",
                        enabled = !isImporting,
                        onClick = onImportBotZip
                    )

                    if (isImporting) {
                        HorizontalDivider(thickness = 1.dp, color = extended.border)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = LocalRunPalette.TextPrimary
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
                    description = "Upload ZIP website statis, file .js, atau arsip bot WhatsApp di atas untuk mulai menjalankan secara lokal."
                )
            }
        } else {
            items(items = projects, key = { it.id }) { project ->
                val isSelected = selectedProject?.id == project.id
                val isProjectRunning = when (project.kind) {
                    ProjectKind.STATIC_WEB ->
                        runnerState.webServerRunning &&
                            pathsEqual(runnerState.webRootDir, project.rootDir)
                    ProjectKind.NODE_BOT ->
                        runnerState.botRunning &&
                            pathsEqual(runnerState.botScriptPath, project.entryFile)
                }

                ProjectCard(
                    project = project,
                    isSelected = isSelected,
                    isRunning = isProjectRunning,
                    onSelect = { onSelectProject(project) },
                    onOpenAndRun = { onOpenAndRunProject(project) },
                    onRequestDelete = { pendingDelete = project }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = LocalRunPalette.Surface,
            titleContentColor = LocalRunPalette.TextPrimary,
            textContentColor = extended.textSecondary,
            title = {
                Text(
                    text = "Hapus proyek?",
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = "Folder lokal untuk \"${target.name}\" akan dihapus dari penyimpanan internal LocalRun.",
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
                        containerColor = LocalRunPalette.Error,
                        contentColor = LocalRunPalette.TextOnAccent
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
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .width(68.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(LocalRunPalette.SurfaceElevated)
                .border(1.dp, extended.borderStrong, RoundedCornerShape(6.dp))
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                color = if (enabled) LocalRunPalette.TextPrimary else extended.textTertiary,
                fontWeight = FontWeight.Medium
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) LocalRunPalette.TextPrimary else extended.textTertiary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = extended.textSecondary
            )
        }

        Icon(
            imageVector = Icons.Default.Add,
            contentDescription = title,
            tint = if (enabled) LocalRunPalette.TextPrimary else extended.textTertiary,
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
    onRequestDelete: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    val cardBorder = when {
        isRunning -> extended.runningBorder
        isSelected -> extended.borderStrong
        else -> extended.border
    }

    Surface(
        color = LocalRunPalette.Surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    MonoBadge(
                        text = project.kind.badge,
                        tint = if (isRunning) extended.running else LocalRunPalette.TextPrimary,
                        bg = if (isRunning) extended.runningSurface else LocalRunPalette.SurfaceElevated,
                        border = if (isRunning) extended.runningBorder else extended.borderStrong
                    )
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = LocalRunPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isRunning) {
                    StatusPill(label = "RUNNING", isActive = true, isError = false)
                } else if (isSelected) {
                    Text(
                        text = "DIPILIH",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.textSecondary
                    )
                }
            }

            val entryName = remember(project.entryFile) { File(project.entryFile).name }
            Text(
                text = when (project.kind) {
                    ProjectKind.STATIC_WEB -> "Root: ${entryName}  •  Port ${project.port}"
                    ProjectKind.NODE_BOT -> "Entry: $entryName"
                },
                style = MaterialTheme.typography.labelMedium,
                color = extended.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            HorizontalDivider(thickness = 1.dp, color = extended.border)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatRelativeTimestamp(project.lastRunAtMillis ?: project.createdAtMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.textTertiary
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onRequestDelete,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Hapus proyek",
                            tint = extended.textTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Button(
                        onClick = onOpenAndRun,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LocalRunPalette.TextPrimary,
                            contentColor = LocalRunPalette.TextOnAccent
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isRunning) "Buka" else "Jalankan",
                            style = MaterialTheme.typography.labelLarge,
                            color = LocalRunPalette.TextOnAccent
                        )
                    }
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
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onToggleWakeLock: (Boolean) -> Unit,
    onRunNpmInstall: (String) -> Unit,
    onClearLogs: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenErrorGuide: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    val clipboard = LocalClipboardManager.current
    var npmCommand by rememberSaveable { mutableStateOf("npm install") }
    var previewEnabled by rememberSaveable { mutableStateOf(true) }
    var viewport by rememberSaveable { mutableStateOf(PreviewViewport.MOBILE) }
    var previewReloadKey by rememberIntState(0)
    var copiedFeedback by remember { mutableStateOf(false) }
    val logListState = rememberLazyListState()

    val isSelectedWeb = selectedProject?.kind == ProjectKind.STATIC_WEB
    val isActiveRunning = when (selectedProject?.kind) {
        ProjectKind.STATIC_WEB ->
            runnerState.webServerRunning &&
                runnerState.webRootDir != null &&
                pathsEqual(runnerState.webRootDir, selectedProject.rootDir)
        ProjectKind.NODE_BOT ->
            runnerState.botRunning &&
                runnerState.botScriptPath != null &&
                pathsEqual(runnerState.botScriptPath, selectedProject.entryFile)
        null -> runnerState.webServerRunning || runnerState.botRunning
    }

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            logListState.animateScrollToItem(logs.lastIndex)
        }
    }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            kotlinx.coroutines.delay(1_500L)
            copiedFeedback = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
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
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LocalRunPalette.TextPrimary,
                        contentColor = LocalRunPalette.TextOnAccent
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Buka Tab Projects", style = MaterialTheme.typography.labelLarge)
                }
            }
            return@LazyColumn
        }

        // Active project header & lifecycle controls
        item {
            Surface(
                color = LocalRunPalette.Surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    1.dp,
                    if (isActiveRunning) extended.runningBorder else extended.border
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MonoBadge(
                                    text = selectedProject.kind.badge,
                                    tint = if (isActiveRunning) extended.running else LocalRunPalette.TextPrimary,
                                    bg = if (isActiveRunning) extended.runningSurface else LocalRunPalette.SurfaceElevated,
                                    border = if (isActiveRunning) extended.runningBorder else extended.borderStrong
                                )
                                Text(
                                    text = selectedProject.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = LocalRunPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            val activeWebUrl = runnerState.webServerUrl
                            Text(
                                text = when {
                                    isSelectedWeb && activeWebUrl != null -> activeWebUrl
                                    else -> runnerState.statusMessage
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isActiveRunning) extended.running else extended.textSecondary,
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
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = extended.running,
                                contentColor = LocalRunPalette.TextOnAccent,
                                disabledContainerColor = LocalRunPalette.SurfaceElevated,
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
                            enabled = isActiveRunning,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(vertical = 10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isActiveRunning) extended.errorBorder else extended.border
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = LocalRunPalette.Error,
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
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(vertical = 10.dp),
                            border = BorderStroke(1.dp, extended.borderStrong),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = LocalRunPalette.TextPrimary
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

                    HorizontalDivider(thickness = 1.dp, color = extended.border)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "WakeLock (tetap hidup saat layar mati)",
                                style = MaterialTheme.typography.titleSmall,
                                color = LocalRunPalette.TextPrimary
                            )
                            Text(
                                text = if (runnerState.wakeLockHeld) {
                                    "Aktif — CPU dijaga tetap menyala"
                                } else {
                                    "Nonaktif — hemat baterai"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textTertiary
                            )
                        }
                        Switch(
                            checked = runnerState.wakeLockEnabled,
                            onCheckedChange = onToggleWakeLock,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = LocalRunPalette.TextOnAccent,
                                checkedTrackColor = extended.running,
                                uncheckedThumbColor = extended.textSecondary,
                                uncheckedTrackColor = LocalRunPalette.SurfaceElevated,
                                uncheckedBorderColor = extended.borderStrong
                            )
                        )
                    }
                }
            }
        }

        // Shortcut banner if latest error exists
        runnerState.lastError?.let { error ->
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(extended.errorSurface)
                        .border(1.dp, extended.errorBorder, RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenErrorGuide)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = LocalRunPalette.Error,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = error.title ?: "Error terdeteksi",
                            style = MaterialTheme.typography.titleSmall,
                            color = LocalRunPalette.Error
                        )
                        Text(
                            text = error.summary ?: "Ketuk untuk melihat panduan perbaikan di Error Guide.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalRunPalette.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "Lihat →",
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalRunPalette.Error
                    )
                }
            }
        }

        // npm install command input
        item {
            Surface(
                color = LocalRunPalette.Surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, extended.border),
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
                                color = LocalRunPalette.TextPrimary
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
                                cursorColor = LocalRunPalette.TextPrimary,
                                focusedContainerColor = extended.consoleBackground,
                                unfocusedContainerColor = extended.consoleBackground
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        )

                        val canRunNpm = npmCommand.isNotBlank()
                        Button(
                            onClick = { onRunNpmInstall(npmCommand.trim()) },
                            enabled = canRunNpm,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (canRunNpm) extended.borderStrong else extended.border
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LocalRunPalette.SurfaceElevated,
                                contentColor = LocalRunPalette.TextPrimary,
                                disabledContainerColor = LocalRunPalette.SurfaceMuted,
                                disabledContentColor = extended.textTertiary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (canRunNpm) LocalRunPalette.TextPrimary else extended.textTertiary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Run",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (canRunNpm) LocalRunPalette.TextPrimary else extended.textTertiary
                            )
                        }
                    }

                    Text(
                        text = if (isSelectedWeb) {
                            "Catatan: proyek website statis umumnya tidak memerlukan npm install."
                        } else {
                            "Contoh: npm install atau npm install @whiskeysockets/baileys"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textTertiary
                    )
                }
            }
        }

        // WebView Preview (for static web mode)
        if (isSelectedWeb) {
            item {
                Surface(
                    color = LocalRunPalette.Surface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, extended.border),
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(320.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, extended.borderStrong, RoundedCornerShape(8.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(extended.consoleBackground)
                                    .border(1.dp, extended.border, RoundedCornerShape(8.dp))
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Tekan Start untuk menyalakan server lokal dan melihat preview website di sini.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textTertiary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Live monospaced log terminal
        item {
            Surface(
                color = LocalRunPalette.Surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, extended.border),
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
                                text = "${logs.size} baris",
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.textTertiary
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(
                                onClick = {
                                    val combined = logs.joinToString("\n") { formatLogLine(it) }
                                    clipboard.setText(AnnotatedString(combined))
                                    copiedFeedback = true
                                },
                                enabled = logs.isNotEmpty(),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (copiedFeedback) "Disalin" else "Copy",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (logs.isNotEmpty()) {
                                        LocalRunPalette.TextPrimary
                                    } else {
                                        extended.textTertiary
                                    }
                                )
                            }

                            TextButton(
                                onClick = onClearLogs,
                                enabled = logs.isNotEmpty(),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Bersihkan log",
                                    tint = if (logs.isNotEmpty()) {
                                        extended.textSecondary
                                    } else {
                                        extended.textTertiary
                                    },
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Clear",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (logs.isNotEmpty()) {
                                        extended.textSecondary
                                    } else {
                                        extended.textTertiary
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = extended.border)

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .background(extended.consoleBackground)
                            .padding(10.dp)
                    ) {
                        if (logs.isEmpty()) {
                            Text(
                                text = "$ Menunggu output stdout/stderr...",
                                style = MaterialTheme.typography.labelMedium,
                                color = extended.textTertiary
                            )
                        } else {
                            LazyColumn(
                                state = logListState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .horizontalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                items(items = logs, key = { it.id }) { entry ->
                                    val color = when {
                                        entry.parsedError?.matched == true -> LocalRunPalette.Error
                                        entry.source == RunnerForegroundService.LogSource.STDERR ->
                                            extended.consoleStderr
                                        entry.source == RunnerForegroundService.LogSource.SYSTEM ->
                                            extended.consoleSystem
                                        else -> extended.consoleStdout
                                    }
                                    Text(
                                        text = formatLogLine(entry),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 11.sp,
                                            lineHeight = 16.sp
                                        ),
                                        color = color,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun ViewportToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val extended = LocalRunThemeTokens.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (selected) LocalRunPalette.TextPrimary else LocalRunPalette.SurfaceElevated
            )
            .border(
                width = 1.dp,
                color = if (selected) LocalRunPalette.TextPrimary else extended.border,
                shape = RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) LocalRunPalette.TextOnAccent else extended.textSecondary,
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
                setBackgroundColor(android.graphics.Color.parseColor("#111210"))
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
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                eyebrow = "SMART ERROR PARSER",
                title = "Panduan perbaikan",
                subtitle = "Menerjemahkan error Node.js & Baileys dari Rust Core ke Bahasa Indonesia."
            )
        }

        if (latestError == null && recentParsedErrors.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Tidak ada error terdeteksi",
                    description = "Saat bot Node.js atau server mengalami masalah seperti Cannot find module, SyntaxError, EADDRINUSE, ENOENT, atau putusnya sesi Baileys, ringkasannya akan muncul otomatis di sini."
                )
            }
            item {
                OutlinedButton(
                    onClick = onOpenRunner,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, extended.borderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = LocalRunPalette.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Kembali ke Runner", style = MaterialTheme.typography.labelLarge)
                }
            }
        } else {
            val primaryError = latestError ?: recentParsedErrors.first()
            item {
                ErrorDetailCard(
                    error = primaryError,
                    highlighted = true
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenRunner,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LocalRunPalette.TextPrimary,
                            contentColor = LocalRunPalette.TextOnAccent
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Buka Live Log", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onClearLogs,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, extended.borderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = extended.textSecondary
                        ),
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

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun ErrorDetailCard(
    error: RustBridge.ParsedNodeError,
    highlighted: Boolean
) {
    val extended = LocalRunThemeTokens.colors
    val isWarning = error.severity.equals("warning", ignoreCase = true)
    val accent = if (isWarning) extended.warning else LocalRunPalette.Error
    val bg = when {
        highlighted && isWarning -> extended.warningSurface
        highlighted -> extended.errorSurface
        else -> LocalRunPalette.Surface
    }
    val border = when {
        highlighted && isWarning -> extended.warningBorder
        highlighted -> extended.errorBorder
        else -> extended.border
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, border),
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
                    bg = LocalRunPalette.Background,
                    border = border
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
                color = LocalRunPalette.TextPrimary
            )

            // Lokasi file & baris
            if (!error.file.isNullOrBlank() || error.line != null) {
                val locationLabel = buildString {
                    append(error.file?.let { File(it).name } ?: "File tidak diketahui")
                    if (error.line != null) {
                        append("  •  baris ")
                        append(error.line)
                        if (error.column != null) {
                            append(", kolom ")
                            append(error.column)
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(extended.consoleBackground)
                        .border(1.dp, extended.border, RoundedCornerShape(6.dp))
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
                        color = LocalRunPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Penyebab
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "PENYEBAB",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.textTertiary
                )
                Text(
                    text = error.summary ?: "Tidak ada ringkasan tambahan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalRunPalette.TextPrimary
                )
            }

            // Saran perbaikan
            if (!error.suggestion.isNullOrBlank()) {
                HorizontalDivider(thickness = 1.dp, color = border)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "SARAN PERBAIKAN",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.running
                    )
                    Text(
                        text = error.suggestion,
                        style = MaterialTheme.typography.bodyMedium,
                        color = LocalRunPalette.TextPrimary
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
                            .clip(RoundedCornerShape(6.dp))
                            .background(extended.consoleBackground)
                            .border(1.dp, extended.border, RoundedCornerShape(6.dp))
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
    val items = listOf(
        "MODULE_NOT_FOUND" to "Paket npm belum terpasang atau path import file lokal salah.",
        "SYNTAX_ERROR" to "Salah tanda kurung, koma, atau import ES Module tanpa \"type\": \"module\".",
        "EADDRINUSE" to "Nomor port sudah dipakai proses/server lain.",
        "ENOENT" to "File atau folder yang diakses script tidak ditemukan.",
        "BAILEYS_SESSION" to "Sesi 401 loggedOut, 440 replaced, 515 restart, badSession, dan gangguan koneksi."
    )

    Surface(
        color = LocalRunPalette.Surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, extended.border),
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
                        color = LocalRunPalette.TextPrimary
                    )
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textSecondary
                    )
                }
                if (index < items.lastIndex) {
                    HorizontalDivider(thickness = 1.dp, color = extended.border)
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
            color = LocalRunPalette.TextPrimary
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
    Surface(
        color = LocalRunPalette.SurfaceMuted,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, extended.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = LocalRunPalette.TextPrimary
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
    val bg = when {
        isError -> extended.errorSurface
        isActive -> extended.runningSurface
        else -> LocalRunPalette.Surface
    }
    val border = when {
        isError -> extended.errorBorder
        isActive -> extended.runningBorder
        else -> extended.border
    }
    val dot = when {
        isError -> LocalRunPalette.Error
        isActive -> extended.running
        else -> extended.textTertiary
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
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
            color = if (isActive || isError) dot else extended.textSecondary,
            fontWeight = FontWeight.Medium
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
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun rememberIntState(initial: Int) = remember { mutableIntStateOf(initial) }

private fun formatLogLine(entry: RunnerForegroundService.LogEntry): String {
    val formatter = SimpleDateFormat("HH:mm:ss", Locale.US)
    val time = formatter.format(Date(entry.timestampMillis))
    val tag = when (entry.source) {
        RunnerForegroundService.LogSource.STDOUT -> "OUT"
        RunnerForegroundService.LogSource.STDERR -> "ERR"
        RunnerForegroundService.LogSource.SYSTEM -> "SYS"
    }
    return "[$time] [$tag] ${entry.rawText}"
}

private fun formatRelativeTimestamp(timestampMillis: Long): String {
    val formatter = SimpleDateFormat("dd MMM HH:mm", Locale("id", "ID"))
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
