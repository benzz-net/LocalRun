package com.localrun.app

/**
 * Kategori proyek yang didukung LocalRun.
 * Lebar badge diseragamkan di UI agar judul proyek sejajar lurus secara vertikal.
 */
enum class ProjectKind(
    val label: String,
    val badge: String,
    val shortLabel: String
) {
    STATIC_WEB(label = "Website Statis", badge = "ZIP WEB", shortLabel = "Web"),
    JS_SCRIPT(label = "Script Node.js", badge = "FILE JS", shortLabel = "JS"),
    WA_BOT(label = "Bot WhatsApp", badge = "BOT WA", shortLabel = "Bot WA"),
    TELEGRAM_BOT(label = "Bot Telegram", badge = "BOT TELE", shortLabel = "Bot Tele");

    val isWeb: Boolean
        get() = this == STATIC_WEB

    val isBotOrScript: Boolean
        get() = this != STATIC_WEB
}

enum class RuntimeKind(val label: String, val badge: String) {
    STATIC("Static HTTP", "RUST"),
    NODE("Node.js", "NODE"),
    PYTHON("Python", "PY")
}

data class LocalProject(
    val id: String,
    val name: String,
    val kind: ProjectKind,
    val runtime: RuntimeKind = if (kind == ProjectKind.STATIC_WEB) RuntimeKind.STATIC else RuntimeKind.NODE,
    val rootDir: String,
    val entryFile: String,
    val port: Int = if (kind == ProjectKind.STATIC_WEB) DEFAULT_WEB_PORT else DEFAULT_BOT_PORT,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val lastRunAtMillis: Long? = null,
    val sourceLabel: String = ""
) {
    companion object {
        const val DEFAULT_WEB_PORT = 8081
        const val DEFAULT_BOT_PORT = 3000
    }
}

enum class HostingStatus(val label: String) {
    RUNNING("RUNNING"),
    STOPPED("STOPPED"),
    ERROR("ERROR"),
    COMPLETED("COMPLETED")
}

data class HostingHistoryEntry(
    val id: String,
    val projectId: String,
    val projectName: String,
    val projectKind: ProjectKind,
    val port: Int,
    val startedAtMillis: Long,
    val stoppedAtMillis: Long? = null,
    val durationMillis: Long = 0L,
    val status: HostingStatus = HostingStatus.RUNNING
)

data class ConfigFileOption(
    val fileName: String,
    val absolutePath: String,
    val exists: Boolean
)

data class ProjectFileItem(
    val name: String,
    val relativePath: String,
    val absolutePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long
)

enum class StarterTemplate(
    val id: String,
    val badge: String,
    val title: String,
    val description: String,
    val projectKind: ProjectKind
) {
    STATIC_WEB(
        id = "static_web",
        badge = ProjectKind.STATIC_WEB.badge,
        title = "Web Statis Minimal",
        description = "Halaman HTML/CSS/JS siap preview di WebView & LAN.",
        projectKind = ProjectKind.STATIC_WEB
    ),
    NODE_API(
        id = "node_api",
        badge = ProjectKind.JS_SCRIPT.badge,
        title = "HTTP API Server (Node.js)",
        description = "REST API ringan pakai node:http tanpa perlu npm install.",
        projectKind = ProjectKind.JS_SCRIPT
    ),
    WA_BOT(
        id = "wa_bot",
        badge = ProjectKind.WA_BOT.badge,
        title = "Bot WA Baileys (Pairing Code)",
        description = "Template bot WA dengan input nomor via stdin & libsignal HTTPS.",
        projectKind = ProjectKind.WA_BOT
    ),
    TELEGRAM_BOT(
        id = "telegram_bot",
        badge = ProjectKind.TELEGRAM_BOT.badge,
        title = "Bot Telegram (Telegraf)",
        description = "Template bot Telegram membaca BOT_TOKEN dari file .env.",
        projectKind = ProjectKind.TELEGRAM_BOT
    )
}

data class NpmProjectSummary(
    val hasPackageJson: Boolean = false,
    val dependencyCount: Int = 0,
    val hasNodeModules: Boolean = false
)

