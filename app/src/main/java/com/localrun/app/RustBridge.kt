package com.localrun.app

import org.json.JSONException
import org.json.JSONObject

/**
 * Jembatan JNI menuju core engine Rust (`liblocalrun_core.so`).
 *
 * Setiap fungsi native mengembalikan string JSON terstruktur agar aman
 * melewati batas JNI tanpa exception native.
 */
object RustBridge {

    private const val NATIVE_LIB_NAME = "localrun_core"

    @Volatile
    var isLibraryLoaded: Boolean = false
        private set

    @Volatile
    var loadErrorMessage: String? = null
        private set

    init {
        try {
            System.loadLibrary(NATIVE_LIB_NAME)
            isLibraryLoaded = true
            loadErrorMessage = null
        } catch (error: UnsatisfiedLinkError) {
            isLibraryLoaded = false
            loadErrorMessage = "Gagal memuat library native '$NATIVE_LIB_NAME': ${error.message}"
        }
    }

    data class ExtractResult(
        val ok: Boolean,
        val message: String,
        val extractedFiles: Int,
        val skippedEntries: Int,
        val totalBytes: Long,
        val detectedRoot: String?
    )

    data class ServerResult(
        val ok: Boolean,
        val running: Boolean,
        val port: Int,
        val url: String?,
        val rootDir: String?,
        val message: String
    )

    data class ParsedNodeError(
        val matched: Boolean,
        val code: String?,
        val severity: String?,
        val title: String?,
        val summary: String?,
        val suggestion: String?,
        val file: String?,
        val line: Int?,
        val column: Int?,
        val rawSnippet: String
    )

    /** Versi core engine Rust (`CARGO_PKG_VERSION`). */
    external fun getEngineVersion(): String

    /** Ekstraksi file ZIP secara aman (anti Zip Slip & anti Zip Bomb). Mengembalikan JSON. */
    external fun extractZip(zipPath: String, destDir: String): String

    /** Menjalankan local HTTP static server di `127.0.0.1:<port>` atau `0.0.0.0:<port>` jika `bindAll = true`. */
    external fun startWebServer(rootDir: String, port: Int, bindAll: Boolean): String

    /** Menghentikan local HTTP static server yang sedang aktif. Mengembalikan JSON. */
    external fun stopWebServer(): String

    /** Memeriksa status terkini local HTTP static server. Mengembalikan JSON. */
    external fun getServerStatus(): String

    /** Menganalisis baris stdout/stderr Node.js dan menerjemahkan error ke Bahasa Indonesia. */
    external fun parseNodeError(logLine: String): String

    fun engineVersionSafe(): String {
        if (!isLibraryLoaded) {
            return "unavailable"
        }
        return try {
            getEngineVersion()
        } catch (error: Throwable) {
            "unavailable"
        }
    }

    fun extractZipResult(zipPath: String, destDir: String): ExtractResult {
        if (!isLibraryLoaded) {
            return ExtractResult(
                ok = false,
                message = loadErrorMessage ?: "Library Rust belum dimuat.",
                extractedFiles = 0,
                skippedEntries = 0,
                totalBytes = 0L,
                detectedRoot = null
            )
        }

        return try {
            val raw = extractZip(zipPath, destDir)
            val json = JSONObject(raw)
            ExtractResult(
                ok = json.optBoolean("ok", false),
                message = json.optString("message", "Respons ekstraksi tidak diketahui."),
                extractedFiles = json.optInt("extracted_files", 0),
                skippedEntries = json.optInt("skipped_entries", 0),
                totalBytes = json.optLong("total_bytes", 0L),
                detectedRoot = json.optNullableString("detected_root")
            )
        } catch (error: JSONException) {
            ExtractResult(
                ok = false,
                message = "Gagal membaca hasil JSON ekstraksi ZIP: ${error.message}",
                extractedFiles = 0,
                skippedEntries = 0,
                totalBytes = 0L,
                detectedRoot = null
            )
        } catch (error: Throwable) {
            ExtractResult(
                ok = false,
                message = "Gagal menjalankan ekstraksi ZIP: ${error.message ?: error::class.simpleName}",
                extractedFiles = 0,
                skippedEntries = 0,
                totalBytes = 0L,
                detectedRoot = null
            )
        }
    }

    fun startWebServerResult(rootDir: String, port: Int = 0, bindAll: Boolean = false): ServerResult {
        if (!isLibraryLoaded) {
            return ServerResult(
                ok = false,
                running = false,
                port = 0,
                url = null,
                rootDir = null,
                message = loadErrorMessage ?: "Library Rust belum dimuat."
            )
        }

        return try {
            val raw = startWebServer(rootDir, port, bindAll)
            parseServerJson(raw)
        } catch (error: Throwable) {
            ServerResult(
                ok = false,
                running = false,
                port = port,
                url = null,
                rootDir = rootDir,
                message = "Gagal memulai web server lokal: ${error.message ?: error::class.simpleName}"
            )
        }
    }

    fun stopWebServerResult(): ServerResult {
        if (!isLibraryLoaded) {
            return ServerResult(
                ok = false,
                running = false,
                port = 0,
                url = null,
                rootDir = null,
                message = loadErrorMessage ?: "Library Rust belum dimuat."
            )
        }

        return try {
            val raw = stopWebServer()
            parseServerJson(raw)
        } catch (error: Throwable) {
            ServerResult(
                ok = false,
                running = false,
                port = 0,
                url = null,
                rootDir = null,
                message = "Gagal menghentikan web server lokal: ${error.message ?: error::class.simpleName}"
            )
        }
    }

    fun getServerStatusResult(): ServerResult {
        if (!isLibraryLoaded) {
            return ServerResult(
                ok = false,
                running = false,
                port = 0,
                url = null,
                rootDir = null,
                message = loadErrorMessage ?: "Library Rust belum dimuat."
            )
        }

        return try {
            val raw = getServerStatus()
            parseServerJson(raw)
        } catch (error: Throwable) {
            ServerResult(
                ok = false,
                running = false,
                port = 0,
                url = null,
                rootDir = null,
                message = "Gagal membaca status web server lokal: ${error.message ?: error::class.simpleName}"
            )
        }
    }

    fun parseNodeErrorResult(logLine: String): ParsedNodeError {
        if (!isLibraryLoaded || logLine.isBlank()) {
            return ParsedNodeError(
                matched = false,
                code = null,
                severity = null,
                title = null,
                summary = null,
                suggestion = null,
                file = null,
                line = null,
                column = null,
                rawSnippet = logLine.trim()
            )
        }

        return try {
            val raw = parseNodeError(logLine)
            val json = JSONObject(raw)
            ParsedNodeError(
                matched = json.optBoolean("matched", false),
                code = json.optNullableString("code"),
                severity = json.optNullableString("severity"),
                title = json.optNullableString("title"),
                summary = json.optNullableString("summary"),
                suggestion = json.optNullableString("suggestion"),
                file = json.optNullableString("file"),
                line = json.optNullableInt("line"),
                column = json.optNullableInt("column"),
                rawSnippet = json.optString("raw_snippet", logLine.trim())
            )
        } catch (error: Throwable) {
            ParsedNodeError(
                matched = false,
                code = null,
                severity = null,
                title = null,
                summary = null,
                suggestion = null,
                file = null,
                line = null,
                column = null,
                rawSnippet = logLine.trim()
            )
        }
    }

    private fun parseServerJson(raw: String): ServerResult {
        return try {
            val json = JSONObject(raw)
            ServerResult(
                ok = json.optBoolean("ok", false),
                running = json.optBoolean("running", false),
                port = json.optInt("port", 0),
                url = json.optNullableString("url"),
                rootDir = json.optNullableString("root_dir"),
                message = json.optString("message", "Respons server tidak diketahui.")
            )
        } catch (error: JSONException) {
            ServerResult(
                ok = false,
                running = false,
                port = 0,
                url = null,
                rootDir = null,
                message = "Gagal membaca hasil JSON server: ${error.message}"
            )
        }
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) {
            return null
        }
        val value = optString(key, "")
        return value.ifEmpty { null }
    }

    private fun JSONObject.optNullableInt(key: String): Int? {
        if (!has(key) || isNull(key)) {
            return null
        }
        return optInt(key)
    }
}
