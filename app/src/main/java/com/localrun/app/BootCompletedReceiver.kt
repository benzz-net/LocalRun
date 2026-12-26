package com.localrun.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import java.io.File

/**
 * Receiver untuk menjalankan ulang proyek terakhir secara otomatis saat perangkat selesai boot
 * jika pengguna mengaktifkan opsi Auto-Start saat Boot.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }

        val appPrefs = context.getSharedPreferences(PREFS_APP, Context.MODE_PRIVATE)
        if (!appPrefs.getBoolean(KEY_AUTO_START_BOOT, false)) {
            return
        }

        val wakeLock = appPrefs.getBoolean(KEY_WAKELOCK, true)
        val autoRestart = appPrefs.getBoolean(KEY_AUTO_RESTART, false)
        val lanShare = appPrefs.getBoolean(KEY_LAN_SHARE, false)

        val projectPrefs = context.getSharedPreferences(PREFS_PROJECTS, Context.MODE_PRIVATE)
        val targetId = appPrefs.getString(KEY_LAST_BOOT_PROJECT_ID, null)
            ?: projectPrefs.getString(KEY_SELECTED_PROJECT_ID, null)
            ?: return

        val rawJson = projectPrefs.getString(KEY_PROJECTS_JSON, null) ?: return
        val array = runCatching { JSONArray(rawJson) }.getOrNull() ?: return

        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (obj.optString("id") != targetId) continue

            val kindRaw = obj.optString("kind", ProjectKind.STATIC_WEB.name)
            val kind = when (kindRaw) {
                "NODE_BOT" -> ProjectKind.WA_BOT
                else -> runCatching { ProjectKind.valueOf(kindRaw) }.getOrDefault(ProjectKind.STATIC_WEB)
            }
            val runtimeRaw = obj.optString("runtime", "")
            val runtime = runCatching { RuntimeKind.valueOf(runtimeRaw) }.getOrElse {
                if (kind == ProjectKind.STATIC_WEB) RuntimeKind.STATIC else RuntimeKind.NODE
            }
            val name = obj.optString("name", "Proyek")
            val rootDir = obj.optString("root_dir", "")
            val entryFile = obj.optString("entry_file", "")
            val defaultPort = if (kind.isWeb) LocalProject.DEFAULT_WEB_PORT else LocalProject.DEFAULT_BOT_PORT
            val port = obj.optInt("port", defaultPort)

            if (kind.isWeb) {
                if (File(rootDir).isDirectory) {
                    RunnerForegroundService.startWebServer(
                        context = context,
                        rootDir = rootDir,
                        port = port,
                        projectId = targetId,
                        projectName = name,
                        enableWakeLock = wakeLock,
                        bindLan = lanShare
                    )
                }
            } else if (runtime == RuntimeKind.NODE) {
                val binary = locateNodeBinary(context)
                if (binary != null && File(entryFile).isFile) {
                    RunnerForegroundService.startBotProcess(
                        context = context,
                        binaryPath = binary.absolutePath,
                        scriptPath = entryFile,
                        workingDir = rootDir,
                        projectId = targetId,
                        projectName = name,
                        projectKind = kind,
                        runtimeKind = RuntimeKind.NODE,
                        port = port,
                        enableWakeLock = wakeLock,
                        autoRestart = autoRestart
                    )
                }
            }
            break
        }
    }

    private fun locateNodeBinary(context: Context): File? {
        val candidates = listOf(
            File(context.applicationInfo.nativeLibraryDir, "libnode.so"),
            File(context.filesDir, "runtime/bin/node"),
            File(context.filesDir, "bin/node")
        )
        return candidates.firstOrNull { it.exists() && it.isFile }
    }

    companion object {
        private const val PREFS_APP = "localrun_app_prefs"
        private const val KEY_WAKELOCK = "wakelock_enabled"
        private const val KEY_AUTO_RESTART = "auto_restart_enabled"
        private const val KEY_LAN_SHARE = "lan_share_enabled"
        private const val KEY_AUTO_START_BOOT = "auto_start_boot_enabled"
        private const val KEY_LAST_BOOT_PROJECT_ID = "last_boot_project_id"

        private const val PREFS_PROJECTS = "localrun_projects"
        private const val KEY_PROJECTS_JSON = "projects_json"
        private const val KEY_SELECTED_PROJECT_ID = "selected_project_id"
    }
}
