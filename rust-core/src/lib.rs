use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jstring};
use jni::JNIEnv;
use regex::Regex;
use serde::Serialize;
use std::collections::VecDeque;
use std::fs::{self, File};
use std::io::{self, BufRead, BufReader, Read, Write};
use std::net::{Ipv4Addr, SocketAddr, SocketAddrV4, TcpListener, TcpStream};
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::path::{Component, Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};
use std::sync::{Arc, Mutex, OnceLock};
use std::thread::{self, JoinHandle};
use std::time::Duration;
use zip::ZipArchive;

const ENGINE_VERSION: &str = env!("CARGO_PKG_VERSION");

const MAX_ZIP_ENTRIES: usize = 10_000;
const MAX_SINGLE_FILE_BYTES: u64 = 100 * 1024 * 1024;
const MAX_TOTAL_EXTRACT_BYTES: u64 = 512 * 1024 * 1024;

const MAX_HTTP_HEADER_LINE_BYTES: usize = 8 * 1024;
const MAX_HTTP_HEADERS_COUNT: usize = 64;
const MAX_ACTIVE_CONNECTIONS: usize = 32;
const IO_TIMEOUT_SECS: u64 = 10;

const S_IFMT: u32 = 0o170000;
const S_IFLNK: u32 = 0o120000;

#[derive(Debug, Serialize)]
pub struct ExtractResult {
    pub ok: bool,
    pub message: String,
    pub extracted_files: usize,
    pub skipped_entries: usize,
    pub total_bytes: u64,
    pub detected_root: Option<String>,
}

#[derive(Debug, Serialize)]
pub struct ServerResponse {
    pub ok: bool,
    pub running: bool,
    pub port: u16,
    pub url: Option<String>,
    pub root_dir: Option<String>,
    pub message: String,
}

#[derive(Debug, Serialize)]
pub struct ParsedError {
    pub matched: bool,
    pub code: Option<String>,
    pub severity: Option<String>,
    pub title: Option<String>,
    pub summary: Option<String>,
    pub suggestion: Option<String>,
    pub file: Option<String>,
    pub line: Option<u32>,
    pub column: Option<u32>,
    pub raw_snippet: String,
}

struct ServerHandle {
    running: Arc<AtomicBool>,
    port: u16,
    root_dir: PathBuf,
    thread: Option<JoinHandle<()>>,
}

static SERVER_STATE: OnceLock<Mutex<Option<ServerHandle>>> = OnceLock::new();
static ERROR_PATTERNS: OnceLock<ErrorPatterns> = OnceLock::new();

fn server_slot() -> &'static Mutex<Option<ServerHandle>> {
    SERVER_STATE.get_or_init(|| Mutex::new(None))
}

struct ErrorPatterns {
    ansi: Regex,
    module_not_found: Regex,
    esm_module_not_found: Regex,
    cannot_find_package: Regex,
    python_module_not_found: Regex,
    syntax_error: Regex,
    eaddrinuse: Regex,
    enoent: Regex,
    reference_error: Regex,
    type_error: Regex,
    file_line_col_paren: Regex,
    file_line_col_plain: Regex,
    file_line_only: Regex,
    python_traceback_file: Regex,
    baileys_status_code: Regex,
}

fn error_patterns() -> &'static ErrorPatterns {
    ERROR_PATTERNS.get_or_init(|| ErrorPatterns {
        ansi: Regex::new(r"\x1b\[[0-9;]*[A-Za-z]").expect("valid ansi regex"),
        module_not_found: Regex::new(r#"Cannot find module ['"]([^'"]+)['"]"#)
            .expect("valid module_not_found regex"),
        esm_module_not_found: Regex::new(
            r#"ERR_MODULE_NOT_FOUND[^\n]*?['"]([^'"]+)['"]"#,
        )
        .expect("valid esm_module_not_found regex"),
        cannot_find_package: Regex::new(r#"Cannot find package ['"]([^'"]+)['"]"#)
            .expect("valid cannot_find_package regex"),
        python_module_not_found: Regex::new(
            r#"ModuleNotFoundError:\s*No module named ['"]([^'"]+)['"]"#,
        )
        .expect("valid python_module_not_found regex"),
        syntax_error: Regex::new(r"SyntaxError:\s*([^\n]+)")
            .expect("valid syntax_error regex"),
        eaddrinuse: Regex::new(r"EADDRINUSE(?::[^\n]*?:(\d+))?")
            .expect("valid eaddrinuse regex"),
        enoent: Regex::new(
            r#"ENOENT:\s*no such file or directory,\s*(?:open|stat|access|scandir|readdir|lstat|mkdir)?\s*['"]?([^'"\n]+)['"]?"#,
        )
        .expect("valid enoent regex"),
        reference_error: Regex::new(r"ReferenceError:\s*([^\n]+)")
            .expect("valid reference_error regex"),
        type_error: Regex::new(r"TypeError:\s*([^\n]+)")
            .expect("valid type_error regex"),
        file_line_col_paren: Regex::new(
            r"\((?:file://)?([A-Za-z0-9_./\\-]+\.(?:js|mjs|cjs|ts|json|py)):(\d+):(\d+)\)",
        )
        .expect("valid file_line_col_paren regex"),
        file_line_col_plain: Regex::new(
            r"(?:file://)?([A-Za-z0-9_./\\-]+\.(?:js|mjs|cjs|ts|json|py)):(\d+):(\d+)",
        )
        .expect("valid file_line_col_plain regex"),
        file_line_only: Regex::new(
            r"(?:file://)?([A-Za-z0-9_./\\-]+\.(?:js|mjs|cjs|ts|json|py)):(\d+)",
        )
        .expect("valid file_line_only regex"),
        python_traceback_file: Regex::new(r#"File ['"]([^'"]+\.py)['"],\s*line\s*(\d+)"#)
            .expect("valid python_traceback_file regex"),
        baileys_status_code: Regex::new(r#"(?i)status(?:Code)?["']?\s*[:=]\s*(\d{3})"#)
            .expect("valid baileys_status_code regex"),
    })
}

fn is_safe_relative_path(path: &Path) -> bool {
    let mut has_normal = false;
    for component in path.components() {
        match component {
            Component::Normal(_) => has_normal = true,
            Component::CurDir => {}
            Component::ParentDir | Component::RootDir | Component::Prefix(_) => return false,
        }
    }
    has_normal
}

fn normalize_zip_relative_path(
    normalized_name: &str,
    enclosed_hint: Option<PathBuf>,
) -> Option<PathBuf> {
    // Tetap hormati penolakan enclosed_name() terhadap path absolut / traversal
    enclosed_hint.as_ref()?;

    if normalized_name.contains('\0') || normalized_name.starts_with('/') {
        return None;
    }

    let mut clean = PathBuf::new();
    for segment in normalized_name.split('/') {
        if segment.is_empty() || segment == "." {
            continue;
        }
        if segment == ".." || segment.contains(':') {
            return None;
        }
        clean.push(segment);
    }

    if clean.as_os_str().is_empty() || !is_safe_relative_path(&clean) {
        return None;
    }

    Some(clean)
}

fn should_skip_zip_entry(raw_name: &str) -> bool {
    let normalized = raw_name.replace('\\', "/");
    normalized.starts_with("__MACOSX/")
        || normalized == "__MACOSX"
        || normalized.ends_with("/.DS_Store")
        || normalized == ".DS_Store"
}

fn is_zip_symlink(unix_mode: Option<u32>) -> bool {
    unix_mode
        .map(|mode| (mode & S_IFMT) == S_IFLNK)
        .unwrap_or(false)
}

pub fn extract_zip_safe(zip_path: &str, dest_dir: &str) -> ExtractResult {
    let source = Path::new(zip_path);
    if !source.is_file() {
        return ExtractResult {
            ok: false,
            message: format!("File ZIP tidak ditemukan: {}", zip_path),
            extracted_files: 0,
            skipped_entries: 0,
            total_bytes: 0,
            detected_root: None,
        };
    }

    let target = Path::new(dest_dir);
    if let Err(err) = fs::create_dir_all(target) {
        return ExtractResult {
            ok: false,
            message: format!("Gagal membuat folder tujuan: {}", err),
            extracted_files: 0,
            skipped_entries: 0,
            total_bytes: 0,
            detected_root: None,
        };
    }

    let canonical_dest = match fs::canonicalize(target) {
        Ok(path) => path,
        Err(err) => {
            return ExtractResult {
                ok: false,
                message: format!("Gagal memvalidasi folder tujuan: {}", err),
                extracted_files: 0,
                skipped_entries: 0,
                total_bytes: 0,
                detected_root: None,
            };
        }
    };

    let file = match File::open(source) {
        Ok(f) => f,
        Err(err) => {
            return ExtractResult {
                ok: false,
                message: format!("Gagal membuka file ZIP: {}", err),
                extracted_files: 0,
                skipped_entries: 0,
                total_bytes: 0,
                detected_root: None,
            };
        }
    };

    let mut archive = match ZipArchive::new(file) {
        Ok(a) => a,
        Err(err) => {
            return ExtractResult {
                ok: false,
                message: format!("Format file ZIP rusak atau tidak valid: {}", err),
                extracted_files: 0,
                skipped_entries: 0,
                total_bytes: 0,
                detected_root: None,
            };
        }
    };

    let total_entries = archive.len();
    if total_entries > MAX_ZIP_ENTRIES {
        return ExtractResult {
            ok: false,
            message: format!(
                "ZIP memiliki terlalu banyak file ({} entri, maksimal {}).",
                total_entries, MAX_ZIP_ENTRIES
            ),
            extracted_files: 0,
            skipped_entries: 0,
            total_bytes: 0,
            detected_root: None,
        };
    }

    let mut extracted_files: usize = 0;
    let mut skipped_entries: usize = 0;
    let mut total_bytes: u64 = 0;

    for idx in 0..total_entries {
        let entry = match archive.by_index(idx) {
            Ok(e) => e,
            Err(err) => {
                return ExtractResult {
                    ok: false,
                    message: format!("Gagal membaca isi ZIP pada indeks {}: {}", idx, err),
                    extracted_files,
                    skipped_entries,
                    total_bytes,
                    detected_root: None,
                };
            }
        };

        let raw_name = entry.name().to_string();
        if should_skip_zip_entry(&raw_name) {
            skipped_entries += 1;
            continue;
        }

        if is_zip_symlink(entry.unix_mode()) {
            return ExtractResult {
                ok: false,
                message: format!(
                    "Ekstraksi dibatalkan demi keamanan: file ZIP mengandung symlink ({}).",
                    raw_name
                ),
                extracted_files,
                skipped_entries,
                total_bytes,
                detected_root: None,
            };
        }

        let normalized_name = raw_name.replace('\\', "/");
        let trimmed_name = normalized_name.trim_start_matches("./");
        if trimmed_name.is_empty() || trimmed_name == "." {
            continue;
        }

        let relative_path = match normalize_zip_relative_path(&normalized_name, entry.enclosed_name()) {
            Some(path) => path,
            None => {
                return ExtractResult {
                    ok: false,
                    message: format!(
                        "Ekstraksi dibatalkan demi keamanan (indikasi Zip Slip): {}",
                        raw_name
                    ),
                    extracted_files,
                    skipped_entries,
                    total_bytes,
                    detected_root: None,
                };
            }
        };

        if !is_safe_relative_path(&relative_path) {
            return ExtractResult {
                ok: false,
                message: format!(
                    "Ekstraksi dibatalkan demi keamanan: path entri tidak aman ({}).",
                    raw_name
                ),
                extracted_files,
                skipped_entries,
                total_bytes,
                detected_root: None,
            };
        }

        let out_path = canonical_dest.join(&relative_path);
        let is_dir = entry.is_dir() || raw_name.ends_with('/') || raw_name.ends_with('\\');

        if is_dir {
            if let Err(err) = fs::create_dir_all(&out_path) {
                return ExtractResult {
                    ok: false,
                    message: format!("Gagal membuat folder '{}': {}", raw_name, err),
                    extracted_files,
                    skipped_entries,
                    total_bytes,
                    detected_root: None,
                };
            }

            if let Ok(canonical_out) = fs::canonicalize(&out_path) {
                if !canonical_out.starts_with(&canonical_dest) {
                    return ExtractResult {
                        ok: false,
                        message: format!(
                            "Ekstraksi dibatalkan demi keamanan: folder keluar dari target ({}).",
                            raw_name
                        ),
                        extracted_files,
                        skipped_entries,
                        total_bytes,
                        detected_root: None,
                    };
                }
            }
            continue;
        }

        if entry.size() > MAX_SINGLE_FILE_BYTES {
            return ExtractResult {
                ok: false,
                message: format!(
                    "Ukuran file '{}' melebihi batas maksimal 100 MB.",
                    raw_name
                ),
                extracted_files,
                skipped_entries,
                total_bytes,
                detected_root: None,
            };
        }

        if let Some(parent) = out_path.parent() {
            if let Err(err) = fs::create_dir_all(parent) {
                return ExtractResult {
                    ok: false,
                    message: format!("Gagal membuat folder induk untuk '{}': {}", raw_name, err),
                    extracted_files,
                    skipped_entries,
                    total_bytes,
                    detected_root: None,
                };
            }

            let canonical_parent = match fs::canonicalize(parent) {
                Ok(p) => p,
                Err(err) => {
                    return ExtractResult {
                        ok: false,
                        message: format!(
                            "Gagal memvalidasi folder induk untuk '{}': {}",
                            raw_name, err
                        ),
                        extracted_files,
                        skipped_entries,
                        total_bytes,
                        detected_root: None,
                    };
                }
            };

            if !canonical_parent.starts_with(&canonical_dest) {
                return ExtractResult {
                    ok: false,
                    message: format!(
                        "Ekstraksi dibatalkan demi keamanan (indikasi Zip Slip): {}",
                        raw_name
                    ),
                    extracted_files,
                    skipped_entries,
                    total_bytes,
                    detected_root: None,
                };
            }
        }

        let mut out_file = match File::create(&out_path) {
            Ok(f) => f,
            Err(err) => {
                return ExtractResult {
                    ok: false,
                    message: format!("Gagal menulis file '{}': {}", raw_name, err),
                    extracted_files,
                    skipped_entries,
                    total_bytes,
                    detected_root: None,
                };
            }
        };

        let mut limited_reader = entry.take(MAX_SINGLE_FILE_BYTES + 1);
        let written = match io::copy(&mut limited_reader, &mut out_file) {
            Ok(bytes) => bytes,
            Err(err) => {
                drop(out_file);
                let _ = fs::remove_file(&out_path);
                return ExtractResult {
                    ok: false,
                    message: format!("Gagal mengekstrak isi file '{}': {}", raw_name, err),
                    extracted_files,
                    skipped_entries,
                    total_bytes,
                    detected_root: None,
                };
            }
        };

        if written > MAX_SINGLE_FILE_BYTES {
            drop(out_file);
            let _ = fs::remove_file(&out_path);
            return ExtractResult {
                ok: false,
                message: format!(
                    "Ekstraksi dibatalkan: ukuran asli '{}' melebihi batas 100 MB (potensi zip bomb).",
                    raw_name
                ),
                extracted_files,
                skipped_entries,
                total_bytes,
                detected_root: None,
            };
        }

        total_bytes = match total_bytes.checked_add(written) {
            Some(sum) if sum <= MAX_TOTAL_EXTRACT_BYTES => sum,
            _ => {
                drop(out_file);
                let _ = fs::remove_file(&out_path);
                return ExtractResult {
                    ok: false,
                    message:
                        "Ekstraksi dibatalkan: total ukuran file melebihi batas 512 MB (potensi zip bomb)."
                            .to_string(),
                    extracted_files,
                    skipped_entries,
                    total_bytes,
                    detected_root: None,
                };
            }
        };

        extracted_files += 1;
    }

    let detected_root_path = find_web_root(&canonical_dest)
        .unwrap_or_else(|| canonical_dest.clone());
    let canonical_detected_root = fs::canonicalize(&detected_root_path)
        .unwrap_or(detected_root_path);
    let detected_root_str = canonical_detected_root.to_string_lossy().into_owned();
    let preview_entries = list_dir_entries_summary(&canonical_detected_root, 10);

    ExtractResult {
        ok: true,
        message: format!(
            "Berhasil mengekstrak {} file ke '{}'. File terbaca: {}",
            extracted_files,
            detected_root_str,
            preview_entries.join(", ")
        ),
        extracted_files,
        skipped_entries,
        total_bytes,
        detected_root: Some(detected_root_str),
    }
}

fn find_default_html_file(dir: &Path) -> Option<PathBuf> {
    let entries = fs::read_dir(dir).ok()?;
    let mut index_candidates: Vec<PathBuf> = Vec::new();
    let mut other_html_candidates: Vec<PathBuf> = Vec::new();

    for entry in entries.flatten() {
        let path = entry.path();
        if !path.is_file() {
            continue;
        }
        let name = entry.file_name().to_string_lossy().into_owned();
        let lower = name.to_ascii_lowercase();
        if lower == "index.html" || lower == "index.htm" {
            index_candidates.push(path);
        } else if lower.ends_with(".html") || lower.ends_with(".htm") {
            other_html_candidates.push(path);
        }
    }

    index_candidates.sort_by(|a, b| {
        let al = a.file_name().unwrap_or_default().to_string_lossy().to_ascii_lowercase();
        let bl = b.file_name().unwrap_or_default().to_string_lossy().to_ascii_lowercase();
        // Prioritaskan index.html sebelum index.htm
        let ap = if al == "index.html" { 0 } else { 1 };
        let bp = if bl == "index.html" { 0 } else { 1 };
        ap.cmp(&bp).then_with(|| al.cmp(&bl))
    });
    if let Some(found) = index_candidates.into_iter().next() {
        return Some(found);
    }

    other_html_candidates.sort();
    other_html_candidates.into_iter().next()
}

fn has_index_file(dir: &Path) -> bool {
    find_default_html_file(dir)
        .and_then(|p| p.file_name().map(|n| n.to_string_lossy().to_ascii_lowercase()))
        .map(|name| name == "index.html" || name == "index.htm")
        .unwrap_or(false)
}

pub fn find_web_root(base_dir: &Path) -> Option<PathBuf> {
    if !base_dir.is_dir() {
        return None;
    }

    // BFS maksimal kedalaman 3 agar cepat dan tetap menemukan website di dalam subfolder ZIP
    let max_depth: usize = 3;
    let mut queue: VecDeque<(PathBuf, usize)> = VecDeque::new();
    queue.push_back((base_dir.to_path_buf(), 0));

    let mut first_html_dir: Option<PathBuf> = None;

    while let Some((dir, depth)) = queue.pop_front() {
        if has_index_file(&dir) {
            return Some(dir);
        }
        if first_html_dir.is_none() && find_default_html_file(&dir).is_some() {
            first_html_dir = Some(dir.clone());
        }
        if depth < max_depth {
            for child in collect_child_dirs(&dir) {
                queue.push_back((child, depth + 1));
            }
        }
    }

    first_html_dir
}

fn list_dir_entries_summary(dir: &Path, max_items: usize) -> Vec<String> {
    let mut items: Vec<String> = Vec::new();
    let mut queue: VecDeque<(PathBuf, usize)> = VecDeque::new();
    queue.push_back((dir.to_path_buf(), 0));

    while let Some((current, depth)) = queue.pop_front() {
        let entries = match fs::read_dir(&current) {
            Ok(e) => e,
            Err(_) => continue,
        };
        let mut sorted: Vec<PathBuf> = entries.flatten().map(|e| e.path()).collect();
        sorted.sort();

        for path in sorted {
            let name = match path.file_name() {
                Some(n) => n.to_string_lossy().into_owned(),
                None => continue,
            };
            if name == "__MACOSX" {
                continue;
            }
            let rel = path
                .strip_prefix(dir)
                .map(|p| p.to_string_lossy().replace('\\', "/"))
                .unwrap_or_else(|_| name.clone());

            if path.is_dir() {
                items.push(format!("{}/", rel));
                if depth < 2 && !name.starts_with('.') {
                    queue.push_back((path, depth + 1));
                }
            } else {
                items.push(rel);
            }

            if items.len() >= max_items {
                return items;
            }
        }
    }

    if items.is_empty() {
        items.push("(folder kosong)".to_string());
    }
    items
}

fn html_escape(input: &str) -> String {
    input
        .replace('&', "&amp;")
        .replace('<', "&lt;")
        .replace('>', "&gt;")
        .replace('"', "&quot;")
        .replace('\'', "&#39;")
}

fn collect_child_dirs(dir: &Path) -> Vec<PathBuf> {
    let mut dirs = Vec::new();
    let entries = match fs::read_dir(dir) {
        Ok(e) => e,
        Err(_) => return dirs,
    };

    for entry in entries.flatten() {
        let path = entry.path();
        if !path.is_dir() {
            continue;
        }
        let name = entry.file_name().to_string_lossy().into_owned();
        if name.starts_with('.') || name == "__MACOSX" {
            continue;
        }
        dirs.push(path);
    }

    dirs.sort();
    dirs
}

fn mime_type_for_path(path: &Path) -> &'static str {
    match path
        .extension()
        .and_then(|ext| ext.to_str())
        .map(|s| s.to_ascii_lowercase())
        .as_deref()
    {
        Some("html") | Some("htm") => "text/html; charset=utf-8",
        Some("css") => "text/css; charset=utf-8",
        Some("js") | Some("mjs") => "application/javascript; charset=utf-8",
        Some("json") | Some("map") => "application/json; charset=utf-8",
        Some("png") => "image/png",
        Some("jpg") | Some("jpeg") => "image/jpeg",
        Some("gif") => "image/gif",
        Some("svg") => "image/svg+xml",
        Some("webp") => "image/webp",
        Some("ico") => "image/x-icon",
        Some("woff") => "font/woff",
        Some("woff2") => "font/woff2",
        Some("ttf") => "font/ttf",
        Some("otf") => "font/otf",
        Some("txt") => "text/plain; charset=utf-8",
        Some("xml") => "application/xml; charset=utf-8",
        Some("wasm") => "application/wasm",
        Some("pdf") => "application/pdf",
        Some("mp3") => "audio/mpeg",
        Some("mp4") => "video/mp4",
        _ => "application/octet-stream",
    }
}

fn percent_decode(input: &str) -> Result<String, &'static str> {
    let bytes = input.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;

    while i < bytes.len() {
        if bytes[i] == b'%' {
            if i + 2 >= bytes.len() {
                return Err("Encoding URL tidak valid.");
            }
            let hi = hex_value(bytes[i + 1]).ok_or("Encoding URL tidak valid.")?;
            let lo = hex_value(bytes[i + 2]).ok_or("Encoding URL tidak valid.")?;
            let decoded = (hi << 4) | lo;
            if decoded == 0 {
                return Err("Karakter null tidak diizinkan pada URL.");
            }
            out.push(decoded);
            i += 3;
        } else {
            if bytes[i] == 0 {
                return Err("Karakter null tidak diizinkan pada URL.");
            }
            out.push(bytes[i]);
            i += 1;
        }
    }

    String::from_utf8(out).map_err(|_| "URL bukan UTF-8 yang valid.")
}

fn hex_value(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(b - b'a' + 10),
        b'A'..=b'F' => Some(b - b'A' + 10),
        _ => None,
    }
}

fn resolve_request_path(canonical_root: &Path, raw_target: &str) -> Result<Option<PathBuf>, u16> {
    let without_fragment = raw_target.split('#').next().unwrap_or(raw_target);
    let without_query = without_fragment
        .split('?')
        .next()
        .unwrap_or(without_fragment);

    let decoded = percent_decode(without_query).map_err(|_| 400u16)?;
    let trimmed = decoded.trim_start_matches('/');

    let mut clean = PathBuf::new();
    for segment in trimmed.split('/') {
        if segment.is_empty() || segment == "." {
            continue;
        }
        if segment == ".." || segment.contains('\\') {
            return Err(403u16);
        }
        clean.push(segment);
    }

    let is_root_request = clean.as_os_str().is_empty();
    let candidate = if is_root_request {
        canonical_root.to_path_buf()
    } else {
        canonical_root.join(&clean)
    };

    let target_path = if candidate.is_dir() {
        match find_default_html_file(&candidate) {
            Some(file) => file,
            None if is_root_request => match find_web_root(canonical_root)
                .and_then(|dir| find_default_html_file(&dir))
            {
                Some(file) => file,
                None => return Ok(None),
            },
            None => return Ok(None),
        }
    } else {
        candidate
    };

    if !target_path.is_file() {
        return Ok(None);
    }

    let canonical_target = fs::canonicalize(&target_path).map_err(|_| 404u16)?;
    if !canonical_target.starts_with(canonical_root) {
        return Err(403u16);
    }

    Ok(Some(canonical_target))
}

fn read_bounded_line<R: BufRead>(reader: &mut R, max_len: usize) -> io::Result<Option<String>> {
    let mut buf = Vec::new();
    let mut total = 0usize;

    loop {
        let available = reader.fill_buf()?;
        if available.is_empty() {
            if buf.is_empty() {
                return Ok(None);
            }
            break;
        }

        if let Some(pos) = available.iter().position(|&b| b == b'\n') {
            let to_take = pos + 1;
            if total + to_take > max_len {
                return Err(io::Error::new(
                    io::ErrorKind::InvalidData,
                    "header line too large",
                ));
            }
            buf.extend_from_slice(&available[..to_take]);
            reader.consume(to_take);
            break;
        } else {
            let len = available.len();
            if total + len > max_len {
                return Err(io::Error::new(
                    io::ErrorKind::InvalidData,
                    "header line too large",
                ));
            }
            buf.extend_from_slice(available);
            total += len;
            reader.consume(len);
        }
    }

    let text = String::from_utf8_lossy(&buf)
        .trim_end_matches(&['\r', '\n'][..])
        .to_string();
    Ok(Some(text))
}

fn send_error_response(
    stream: &mut TcpStream,
    status_code: u16,
    reason: &str,
    detail: &str,
    head_only: bool,
) {
    send_error_response_with_debug(stream, status_code, reason, detail, None, head_only);
}

fn send_error_response_with_debug(
    stream: &mut TcpStream,
    status_code: u16,
    reason: &str,
    detail: &str,
    debug_info: Option<&str>,
    head_only: bool,
) {
    let debug_block = match debug_info {
        Some(info) if !info.is_empty() => format!(
            "<pre>{}</pre>",
            html_escape(info)
        ),
        _ => String::new(),
    };
    let body = format!(
        "<!DOCTYPE html><html lang=\"id\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>{code} {reason}</title><style>body{{margin:0;background:#111210;color:#ECECE8;font-family:system-ui,sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;padding:20px;box-sizing:border-box}}main{{max-width:540px;width:100%;background:#1B1C19;border:1px solid #2A2C27;border-radius:12px;padding:20px}}h1{{margin:0 0 8px;font-size:18px;font-weight:600}}p{{margin:0;color:#B8B8B2;font-size:13px;line-height:1.5}}pre{{margin:14px 0 0;padding:12px;background:#0D0E0C;border:1px solid #2A2C27;border-radius:8px;color:#DADAD3;font-family:ui-monospace,monospace;font-size:11px;line-height:1.5;white-space:pre-wrap;word-break:break-word}}</style></head><body><main><h1>{code} — {reason}</h1><p>{detail}</p>{debug_block}</main></body></html>",
        code = status_code,
        reason = html_escape(reason),
        detail = html_escape(detail),
        debug_block = debug_block
    );
    let body_bytes = body.as_bytes();
    let header = format!(
        "HTTP/1.1 {code} {reason}\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {len}\r\nX-Content-Type-Options: nosniff\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n",
        code = status_code,
        reason = reason,
        len = body_bytes.len()
    );
    let _ = stream.write_all(header.as_bytes());
    if !head_only {
        let _ = stream.write_all(body_bytes);
    }
    let _ = stream.flush();
}

fn handle_http_connection(mut stream: TcpStream, canonical_root: Arc<PathBuf>) {
    let timeout = Some(Duration::from_secs(IO_TIMEOUT_SECS));
    let _ = stream.set_read_timeout(timeout);
    let _ = stream.set_write_timeout(timeout);

    let reader_stream = match stream.try_clone() {
        Ok(s) => s,
        Err(_) => return,
    };
    let mut reader = BufReader::new(reader_stream);

    let request_line = match read_bounded_line(&mut reader, MAX_HTTP_HEADER_LINE_BYTES) {
        Ok(Some(line)) if !line.is_empty() => line,
        Ok(_) => return,
        Err(_) => {
            send_error_response(
                &mut stream,
                431,
                "Request Header Too Large",
                "Header permintaan terlalu besar untuk diproses.",
                false,
            );
            return;
        }
    };

    for _ in 0..MAX_HTTP_HEADERS_COUNT {
        match read_bounded_line(&mut reader, MAX_HTTP_HEADER_LINE_BYTES) {
            Ok(Some(line)) if line.is_empty() => break,
            Ok(Some(_)) => continue,
            Ok(None) => break,
            Err(_) => {
                send_error_response(
                    &mut stream,
                    431,
                    "Request Header Too Large",
                    "Header permintaan terlalu besar untuk diproses.",
                    false,
                );
                return;
            }
        }
    }

    let mut parts = request_line.split_whitespace();
    let method = match parts.next() {
        Some(m) => m,
        None => {
            send_error_response(
                &mut stream,
                400,
                "Bad Request",
                "Format permintaan HTTP tidak valid.",
                false,
            );
            return;
        }
    };
    let raw_target = match parts.next() {
        Some(t) => t,
        None => {
            send_error_response(
                &mut stream,
                400,
                "Bad Request",
                "Target URL tidak ditemukan pada permintaan HTTP.",
                false,
            );
            return;
        }
    };

    let head_only = match method {
        "GET" => false,
        "HEAD" => true,
        _ => {
            send_error_response(
                &mut stream,
                405,
                "Method Not Allowed",
                "Server lokal hanya mendukung metode GET dan HEAD.",
                false,
            );
            return;
        }
    };

    let file_path = match resolve_request_path(&canonical_root, raw_target) {
        Ok(Some(path)) => path,
        Ok(None) => {
            let entries = list_dir_entries_summary(&canonical_root, 25);
            let debug_info = format!(
                "Request: {}\nRoot dir: {}\nFile terbaca ({}):\n- {}",
                raw_target,
                canonical_root.to_string_lossy(),
                entries.len(),
                entries.join("\n- ")
            );
            send_error_response_with_debug(
                &mut stream,
                404,
                "Not Found",
                "File yang diminta tidak ditemukan. Pastikan index.html atau file .html tersedia di folder proyek.",
                Some(&debug_info),
                head_only,
            );
            return;
        }
        Err(403) => {
            send_error_response(
                &mut stream,
                403,
                "Forbidden",
                "Akses ke path di luar direktori proyek ditolak.",
                head_only,
            );
            return;
        }
        Err(_) => {
            send_error_response(
                &mut stream,
                400,
                "Bad Request",
                "Alamat URL tidak valid.",
                head_only,
            );
            return;
        }
    };

    let mut file = match File::open(&file_path) {
        Ok(f) => f,
        Err(_) => {
            send_error_response(
                &mut stream,
                500,
                "Internal Server Error",
                "Gagal membaca file dari penyimpanan lokal.",
                head_only,
            );
            return;
        }
    };

    let content_len = match file.metadata() {
        Ok(meta) => meta.len(),
        Err(_) => {
            send_error_response(
                &mut stream,
                500,
                "Internal Server Error",
                "Gagal membaca ukuran file dari penyimpanan lokal.",
                head_only,
            );
            return;
        }
    };

    let mime = mime_type_for_path(&file_path);
    let header = format!(
        "HTTP/1.1 200 OK\r\nContent-Type: {mime}\r\nContent-Length: {len}\r\nX-Content-Type-Options: nosniff\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n",
        mime = mime,
        len = content_len
    );

    if stream.write_all(header.as_bytes()).is_err() {
        return;
    }

    if !head_only {
        let _ = io::copy(&mut file, &mut stream);
    }
    let _ = stream.flush();
}

fn stop_server_locked(slot: &mut Option<ServerHandle>) -> Option<u16> {
    let mut handle = slot.take()?;
    handle.running.store(false, Ordering::SeqCst);

    let wake_addr = SocketAddr::V4(SocketAddrV4::new(Ipv4Addr::LOCALHOST, handle.port));
    let _ = TcpStream::connect_timeout(&wake_addr, Duration::from_millis(250));

    if let Some(join_handle) = handle.thread.take() {
        let _ = join_handle.join();
    }

    Some(handle.port)
}

pub fn start_static_server(root_dir: &str, requested_port: u16, bind_all: bool) -> ServerResponse {
    let provided = Path::new(root_dir);
    if !provided.is_dir() {
        return ServerResponse {
            ok: false,
            running: false,
            port: 0,
            url: None,
            root_dir: None,
            message: format!("Folder website tidak ditemukan: {}", root_dir),
        };
    }

    let resolved_root = find_web_root(provided).unwrap_or_else(|| provided.to_path_buf());
    let canonical_root = match fs::canonicalize(&resolved_root) {
        Ok(p) => p,
        Err(err) => {
            return ServerResponse {
                ok: false,
                running: false,
                port: 0,
                url: None,
                root_dir: None,
                message: format!("Gagal memvalidasi folder website: {}", err),
            };
        }
    };

    let mut slot = match server_slot().lock() {
        Ok(guard) => guard,
        Err(poisoned) => poisoned.into_inner(),
    };

    stop_server_locked(&mut slot);

    let host_ip = if bind_all {
        Ipv4Addr::UNSPECIFIED
    } else {
        Ipv4Addr::LOCALHOST
    };
    let bind_addr = SocketAddrV4::new(host_ip, requested_port);
    let listener = match TcpListener::bind(bind_addr) {
        Ok(l) => l,
        Err(err) => {
            return ServerResponse {
                ok: false,
                running: false,
                port: requested_port,
                url: None,
                root_dir: Some(canonical_root.to_string_lossy().into_owned()),
                message: format!(
                    "Gagal menjalankan server pada {}:{}: {}",
                    host_ip, requested_port, err
                ),
            };
        }
    };

    let actual_port = match listener.local_addr() {
        Ok(addr) => addr.port(),
        Err(err) => {
            return ServerResponse {
                ok: false,
                running: false,
                port: 0,
                url: None,
                root_dir: Some(canonical_root.to_string_lossy().into_owned()),
                message: format!("Gagal membaca port server lokal: {}", err),
            };
        }
    };

    let running = Arc::new(AtomicBool::new(true));
    let active_connections = Arc::new(AtomicUsize::new(0));
    let root_arc = Arc::new(canonical_root.clone());

    let thread_running = Arc::clone(&running);
    let thread_root = Arc::clone(&root_arc);
    let thread_active = Arc::clone(&active_connections);

    let join_handle = thread::spawn(move || {
        for incoming in listener.incoming() {
            if !thread_running.load(Ordering::SeqCst) {
                break;
            }

            let mut stream = match incoming {
                Ok(s) => s,
                Err(_) => {
                    if !thread_running.load(Ordering::SeqCst) {
                        break;
                    }
                    continue;
                }
            };

            if !thread_running.load(Ordering::SeqCst) {
                break;
            }

            let current = thread_active.fetch_add(1, Ordering::SeqCst);
            if current >= MAX_ACTIVE_CONNECTIONS {
                thread_active.fetch_sub(1, Ordering::SeqCst);
                send_error_response(
                    &mut stream,
                    503,
                    "Service Unavailable",
                    "Server lokal sedang sibuk menangani banyak permintaan. Coba lagi sebentar.",
                    false,
                );
                continue;
            }

            let conn_root = Arc::clone(&thread_root);
            let conn_active = Arc::clone(&thread_active);
            thread::spawn(move || {
                let _ = catch_unwind(AssertUnwindSafe(|| {
                    handle_http_connection(stream, conn_root);
                }));
                conn_active.fetch_sub(1, Ordering::SeqCst);
            });
        }
    });

    let root_str = canonical_root.to_string_lossy().into_owned();
    let url = format!("http://127.0.0.1:{}", actual_port);

    *slot = Some(ServerHandle {
        running,
        port: actual_port,
        root_dir: canonical_root,
        thread: Some(join_handle),
    });

    let default_html_notice = match find_default_html_file(&resolved_root) {
        Some(file) => {
            let name = file
                .file_name()
                .map(|n| n.to_string_lossy().into_owned())
                .unwrap_or_else(|| "index.html".to_string());
            format!(" | Default: {}", name)
        }
        None => " | Peringatan: belum ada file .html di folder ini".to_string(),
    };
    let entries_preview = list_dir_entries_summary(&resolved_root, 10);

    let bind_note = if bind_all { " (LAN 0.0.0.0)" } else { "" };

    ServerResponse {
        ok: true,
        running: true,
        port: actual_port,
        url: Some(url.clone()),
        root_dir: Some(root_str.clone()),
        message: format!(
            "Server lokal aktif di {}{}{} | Root: {} | File: {}",
            url,
            bind_note,
            default_html_notice,
            root_str,
            entries_preview.join(", ")
        ),
    }
}

pub fn stop_static_server() -> ServerResponse {
    let mut slot = match server_slot().lock() {
        Ok(guard) => guard,
        Err(poisoned) => poisoned.into_inner(),
    };

    match stop_server_locked(&mut slot) {
        Some(port) => ServerResponse {
            ok: true,
            running: false,
            port,
            url: None,
            root_dir: None,
            message: format!("Server lokal pada port {} berhasil dihentikan.", port),
        },
        None => ServerResponse {
            ok: true,
            running: false,
            port: 0,
            url: None,
            root_dir: None,
            message: "Tidak ada server lokal yang sedang berjalan.".to_string(),
        },
    }
}

pub fn get_server_status() -> ServerResponse {
    let slot = match server_slot().lock() {
        Ok(guard) => guard,
        Err(poisoned) => poisoned.into_inner(),
    };

    match slot.as_ref() {
        Some(handle) if handle.running.load(Ordering::SeqCst) => {
            let url = format!("http://127.0.0.1:{}", handle.port);
            ServerResponse {
                ok: true,
                running: true,
                port: handle.port,
                url: Some(url),
                root_dir: Some(handle.root_dir.to_string_lossy().into_owned()),
                message: "Server lokal sedang berjalan.".to_string(),
            }
        }
        _ => ServerResponse {
            ok: true,
            running: false,
            port: 0,
            url: None,
            root_dir: None,
            message: "Server lokal sedang berhenti.".to_string(),
        },
    }
}

fn extract_location(text: &str, patterns: &ErrorPatterns) -> (Option<String>, Option<u32>, Option<u32>) {
    if let Some(caps) = patterns.file_line_col_paren.captures(text) {
        let file = caps.get(1).map(|m| m.as_str().to_string());
        let line = caps.get(2).and_then(|m| m.as_str().parse::<u32>().ok());
        let col = caps.get(3).and_then(|m| m.as_str().parse::<u32>().ok());
        return (file, line, col);
    }

    if let Some(caps) = patterns.file_line_col_plain.captures(text) {
        let file = caps.get(1).map(|m| m.as_str().to_string());
        let line = caps.get(2).and_then(|m| m.as_str().parse::<u32>().ok());
        let col = caps.get(3).and_then(|m| m.as_str().parse::<u32>().ok());
        return (file, line, col);
    }

    if let Some(caps) = patterns.file_line_only.captures(text) {
        let file = caps.get(1).map(|m| m.as_str().to_string());
        let line = caps.get(2).and_then(|m| m.as_str().parse::<u32>().ok());
        return (file, line, None);
    }

    if let Some(caps) = patterns.python_traceback_file.captures(text) {
        let file = caps.get(1).map(|m| m.as_str().to_string());
        let line = caps.get(2).and_then(|m| m.as_str().parse::<u32>().ok());
        return (file, line, None);
    }

    (None, None, None)
}

fn shorten_filename(path: &str) -> String {
    Path::new(path)
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .unwrap_or_else(|| path.to_string())
}

fn location_suffix(file: &Option<String>, line: &Option<u32>) -> String {
    match (file, line) {
        (Some(f), Some(l)) => format!(" ({} baris {})", shorten_filename(f), l),
        (Some(f), None) => format!(" ({})", shorten_filename(f)),
        _ => String::new(),
    }
}

fn truncate_snippet(text: &str, max_chars: usize) -> String {
    let trimmed = text.trim();
    if trimmed.chars().count() <= max_chars {
        return trimmed.to_string();
    }
    let mut out: String = trimmed.chars().take(max_chars).collect();
    out.push('…');
    out
}

pub fn parse_runtime_error(raw_log: &str) -> ParsedError {
    let patterns = error_patterns();
    let cleaned = patterns.ansi.replace_all(raw_log, "");
    let text = cleaned.trim();
    let snippet = truncate_snippet(text, 280);

    if text.is_empty() {
        return ParsedError {
            matched: false,
            code: None,
            severity: None,
            title: None,
            summary: None,
            suggestion: None,
            file: None,
            line: None,
            column: None,
            raw_snippet: snippet,
        };
    }

    let (file, line, column) = extract_location(text, patterns);
    let loc = location_suffix(&file, &line);
    let lower = text.to_ascii_lowercase();

    if let Some(caps) = patterns.eaddrinuse.captures(text) {
        let port = caps.get(1).map(|m| m.as_str()).unwrap_or("tersebut");
        return ParsedError {
            matched: true,
            code: Some("EADDRINUSE".to_string()),
            severity: Some("error".to_string()),
            title: Some("Port sedang dipakai".to_string()),
            summary: Some(format!(
                "Port {} sudah digunakan oleh proses atau server lain{}.",
                port, loc
            )),
            suggestion: Some(
                "Hentikan server sebelumnya atau ganti nomor port di file konfigurasi bot/website."
                    .to_string(),
            ),
            file,
            line,
            column,
            raw_snippet: snippet,
        };
    }

    let missing_module = patterns
        .module_not_found
        .captures(text)
        .and_then(|c| c.get(1).map(|m| m.as_str().to_string()))
        .or_else(|| {
            patterns
                .cannot_find_package
                .captures(text)
                .and_then(|c| c.get(1).map(|m| m.as_str().to_string()))
        })
        .or_else(|| {
            patterns
                .esm_module_not_found
                .captures(text)
                .and_then(|c| c.get(1).map(|m| m.as_str().to_string()))
        });

    if let Some(module_name) = missing_module {
        let is_relative = module_name.starts_with("./")
            || module_name.starts_with("../")
            || module_name.starts_with('/');
        let (summary, suggestion) = if is_relative {
            (
                format!(
                    "File lokal '{}' tidak ditemukan saat dipanggil oleh kode{}.",
                    module_name, loc
                ),
                "Periksa ejaan nama file, huruf besar/kecil, serta ekstensi (.js/.mjs) dan lokasi foldernya."
                    .to_string(),
            )
        } else {
            (
                format!(
                    "Paket '{}' belum terpasang atau folder node_modules tidak lengkap{}.",
                    module_name, loc
                ),
                format!(
                    "Pastikan paket '{}' sudah ada di package.json dan folder node_modules ikut disalin/dipasang.",
                    module_name
                ),
            )
        };

        return ParsedError {
            matched: true,
            code: Some("MODULE_NOT_FOUND".to_string()),
            severity: Some("error".to_string()),
            title: Some("Modul tidak ditemukan".to_string()),
            summary: Some(summary),
            suggestion: Some(suggestion),
            file,
            line,
            column,
            raw_snippet: snippet,
        };
    }

    if let Some(caps) = patterns.syntax_error.captures(text) {
        let detail = caps.get(1).map(|m| m.as_str().trim()).unwrap_or("");
        let detail_lower = detail.to_ascii_lowercase();
        let (summary, suggestion) = if detail_lower.contains("cannot use import statement") {
            (
                format!(
                    "Kode memakai sintaks 'import' (ES Module), tetapi proyek masih berjalan dalam mode CommonJS{}.",
                    loc
                ),
                "Tambahkan \"type\": \"module\" di package.json, atau ubah import menjadi require()."
                    .to_string(),
            )
        } else if detail_lower.contains("unexpected end of input") {
            (
                format!(
                    "Ada tanda kurung, kurung kurawal, atau tanda kutip yang belum ditutup di akhir kode{}.",
                    loc
                ),
                "Periksa pasangan tanda { }, ( ), [ ], dan tanda kutip di sekitar bagian akhir file."
                    .to_string(),
            )
        } else if detail_lower.contains("has already been declared") {
            (
                format!(
                    "Ada nama variabel atau fungsi yang dideklarasikan dua kali pada ruang lingkup yang sama{}.",
                    loc
                ),
                "Ganti salah satu nama variabel atau hapus deklarasi ganda tersebut.".to_string(),
            )
        } else {
            (
                format!(
                    "Penulisan kode JavaScript tidak valid ({}){}.",
                    detail, loc
                ),
                "Cek koma, kurung kurawal, titik dua, atau kata kunci yang salah ketik pada baris tersebut."
                    .to_string(),
            )
        };

        return ParsedError {
            matched: true,
            code: Some("SYNTAX_ERROR".to_string()),
            severity: Some("error".to_string()),
            title: Some("Kesalahan sintaks kode".to_string()),
            summary: Some(summary),
            suggestion: Some(suggestion),
            file,
            line,
            column,
            raw_snippet: snippet,
        };
    }

    if let Some(caps) = patterns.enoent.captures(text) {
        let missing_path = caps
            .get(1)
            .map(|m| m.as_str().trim())
            .unwrap_or("file/folder");
        return ParsedError {
            matched: true,
            code: Some("ENOENT".to_string()),
            severity: Some("error".to_string()),
            title: Some("File atau folder tidak ada".to_string()),
            summary: Some(format!(
                "Bot mencoba mengakses '{}', tetapi file atau foldernya tidak ditemukan{}.",
                missing_path, loc
            )),
            suggestion: Some(
                "Pastikan path file benar, file sudah diekstrak dari ZIP, atau buat folder yang dibutuhkan terlebih dahulu."
                    .to_string(),
            ),
            file,
            line,
            column,
            raw_snippet: snippet,
        };
    }

    if let Some(caps) = patterns.python_module_not_found.captures(text) {
        let pkg = caps.get(1).map(|m| m.as_str().trim()).unwrap_or("modul");
        return ParsedError {
            matched: true,
            code: Some("PY_MODULE_NOT_FOUND".to_string()),
            severity: Some("error".to_string()),
            title: Some("Modul Python belum terpasang".to_string()),
            summary: Some(format!(
                "Library Python '{}' tidak ditemukan saat bot dijalankan{}.",
                pkg, loc
            )),
            suggestion: Some(format!(
                "Pastikan dependensi '{}' (mis. python-telegram-bot) sudah terpasang di environment Python atau dibundel di folder bot.",
                pkg
            )),
            file,
            line,
            column,
            raw_snippet: snippet,
        };
    }

    if lower.contains("spawn git")
        || lower.contains("gitunknownerror")
        || lower.contains("ls-remote ssh://git@")
        || lower.contains("ls-remote git+")
        || lower.contains("libsignal-node.git")
        || lower.contains("syscall spawn git")
    {
        return ParsedError {
            matched: true,
            code: Some("NPM_GIT_MISSING".to_string()),
            severity: Some("error".to_string()),
            title: Some("Dependensi memerlukan git (tidak tersedia di Android)".to_string()),
            summary: Some(format!(
                "npm mencoba memanggil perintah 'git' (misalnya untuk mengambil libsignal-node), tetapi binary git tidak tersedia di lingkungan Android{}.",
                loc
            )),
            suggestion: Some(
                "LocalRun otomatis mem-patch @whiskeysockets/baileys (libsignal) dan URL GitHub git+ssh/github: di package.json ke tarball HTTPS. Jalankan ulang 'npm install'. Jika error berasal dari paket lain, ganti URL git+ssh:// atau github: di package.json ke https://codeload.github.com/<owner>/<repo>/tar.gz/HEAD lalu hapus package-lock.json lama."
                    .to_string(),
            ),
            file,
            line,
            column,
            raw_snippet: snippet,
        };
    }

    if lower.contains("eacces") || lower.contains("permission denied") {
        return ParsedError {
            matched: true,
            code: Some("EACCES".to_string()),
            severity: Some("error".to_string()),
            title: Some("Izin akses ditolak (EACCES)".to_string()),
            summary: Some(format!(
                "Proses tidak memiliki izin untuk membaca, menulis, atau menjalankan file/perintah{}.",
                loc
            )),
            suggestion: Some(
                "Pastikan perintah tidak mencoba menjalankan binary sistem yang tidak ada (seperti git), lalu jalankan ulang 'npm install' agar HOME, TMPDIR, dan cache npm diarahkan ke folder internal aplikasi yang bisa ditulis."
                    .to_string(),
            ),
            file,
            line,
            column,
            raw_snippet: snippet,
        };
    }

    if let Some(telegram_error) = detect_telegram_error(&lower, &loc, &file, &line, &column, &snippet) {
        return telegram_error;
    }

    if let Some(baileys_error) = detect_baileys_error(&lower, text, patterns, &loc, &file, &line, &column, &snippet) {
        return baileys_error;
    }

    if let Some(caps) = patterns.reference_error.captures(text) {
        let detail = caps.get(1).map(|m| m.as_str().trim()).unwrap_or("");
        return ParsedError {
            matched: true,
            code: Some("REFERENCE_ERROR".to_string()),
            severity: Some("error".to_string()),
            title: Some("Variabel belum didefinisikan".to_string()),
            summary: Some(format!(
                "Kode memakai variabel atau fungsi yang belum dibuat ({}){}.",
                detail, loc
            )),
            suggestion: Some(
                "Periksa apakah variabel sudah dideklarasikan atau apakah ada salah ketik pada namanya."
                    .to_string(),
            ),
            file,
            line,
            column,
            raw_snippet: snippet,
        };
    }

    if let Some(caps) = patterns.type_error.captures(text) {
        let detail = caps.get(1).map(|m| m.as_str().trim()).unwrap_or("");
        return ParsedError {
            matched: true,
            code: Some("TYPE_ERROR".to_string()),
            severity: Some("error".to_string()),
            title: Some("Kesalahan tipe data".to_string()),
            summary: Some(format!(
                "Nilai yang dipakai tidak sesuai atau bernilai kosong/undefined ({}){}.",
                detail, loc
            )),
            suggestion: Some(
                "Pastikan objek sudah ada sebelum mengakses propertinya atau cek argumen yang dikirim ke fungsi."
                    .to_string(),
            ),
            file,
            line,
            column,
            raw_snippet: snippet,
        };
    }

    ParsedError {
        matched: false,
        code: None,
        severity: None,
        title: None,
        summary: None,
        suggestion: None,
        file,
        line,
        column,
        raw_snippet: snippet,
    }
}

fn detect_telegram_error(
    lower: &str,
    loc: &str,
    file: &Option<String>,
    line: &Option<u32>,
    column: &Option<u32>,
    snippet: &str,
) -> Option<ParsedError> {
    let has_telegram_hint = lower.contains("etelegram")
        || lower.contains("telegramerror")
        || lower.contains("telegraf")
        || lower.contains("invalidtoken")
        || lower.contains("invalid token")
        || lower.contains("terminated by other getupdates")
        || lower.contains("getupdates request")
        || lower.contains("bot token")
        || lower.contains("telegram.error")
        || lower.contains("409: conflict");

    if !has_telegram_hint {
        return None;
    }

    if lower.contains("401")
        || lower.contains("unauthorized")
        || lower.contains("invalidtoken")
        || lower.contains("invalid token")
    {
        return Some(ParsedError {
            matched: true,
            code: Some("TELEGRAM_UNAUTHORIZED".to_string()),
            severity: Some("error".to_string()),
            title: Some("Token Bot Telegram tidak valid".to_string()),
            summary: Some(format!(
                "Server Telegram menolak autentikasi bot (401 Unauthorized){}.",
                loc
            )),
            suggestion: Some(
                "Buka menu Edit Config / .env pada proyek ini, periksa ulang BOT_TOKEN dari @BotFather tanpa spasi tambahan, lalu simpan dan jalankan ulang."
                    .to_string(),
            ),
            file: file.clone(),
            line: *line,
            column: *column,
            raw_snippet: snippet.to_string(),
        });
    }

    if lower.contains("409") || lower.contains("terminated by other getupdates") {
        return Some(ParsedError {
            matched: true,
            code: Some("TELEGRAM_CONFLICT".to_string()),
            severity: Some("warning".to_string()),
            title: Some("Polling Bot Telegram bentrok (409)".to_string()),
            summary: Some(format!(
                "Token bot yang sama sedang melakukan polling getUpdates di perangkat atau server lain{}.",
                loc
            )),
            suggestion: Some(
                "Hentikan instance bot lain (VPS/Termux/webhook) yang memakai token yang sama sebelum menjalankan di LocalRun."
                    .to_string(),
            ),
            file: file.clone(),
            line: *line,
            column: *column,
            raw_snippet: snippet.to_string(),
        });
    }

    Some(ParsedError {
        matched: true,
        code: Some("TELEGRAM_API_ERROR".to_string()),
        severity: Some("warning".to_string()),
        title: Some("Gangguan API Bot Telegram".to_string()),
        summary: Some(format!(
            "Terjadi error saat bot berkomunikasi dengan server Telegram{}.",
            loc
        )),
        suggestion: Some(
            "Periksa koneksi internet, token bot di .env/config, dan pastikan tidak ada pembatasan rate limit Telegram."
                .to_string(),
        ),
        file: file.clone(),
        line: *line,
        column: *column,
        raw_snippet: snippet.to_string(),
    })
}

#[allow(clippy::too_many_arguments)]
fn detect_baileys_error(
    lower: &str,
    text: &str,
    patterns: &ErrorPatterns,
    loc: &str,
    file: &Option<String>,
    line: &Option<u32>,
    column: &Option<u32>,
    snippet: &str,
) -> Option<ParsedError> {
    let status_code = patterns
        .baileys_status_code
        .captures(text)
        .and_then(|c| c.get(1).and_then(|m| m.as_str().parse::<u16>().ok()));

    let has_baileys_hint = lower.contains("baileys")
        || lower.contains("connection closed")
        || lower.contains("disconnectreason")
        || lower.contains("logged out")
        || lower.contains("loggedout")
        || lower.contains("connectionreplaced")
        || lower.contains("restartrequired")
        || lower.contains("badsession")
        || lower.contains("bad mac")
        || lower.contains("multidevicemismatch")
        || lower.contains("connectionlost")
        || lower.contains("stream errored")
        || lower.contains("econnreset")
        || lower.contains("etimedout")
        || lower.contains("enotfound")
        || lower.contains("getaddrinfo");

    if !has_baileys_hint && status_code.is_none() {
        return None;
    }

    if lower.contains("loggedout") || lower.contains("logged out") || status_code == Some(401) {
        return Some(ParsedError {
            matched: true,
            code: Some("BAILEYS_LOGGED_OUT".to_string()),
            severity: Some("error".to_string()),
            title: Some("Sesi WhatsApp keluar".to_string()),
            summary: Some(format!(
                "Sesi bot WhatsApp sudah terputus atau dikeluarkan dari perangkat tertaut (kode 401){}.",
                loc
            )),
            suggestion: Some(
                "Hapus folder sesi/auth bot (mis. auth_info_baileys), lalu jalankan ulang dan scan QR atau pairing code baru."
                    .to_string(),
            ),
            file: file.clone(),
            line: *line,
            column: *column,
            raw_snippet: snippet.to_string(),
        });
    }

    if lower.contains("connectionreplaced")
        || lower.contains("connection replaced")
        || status_code == Some(440)
    {
        return Some(ParsedError {
            matched: true,
            code: Some("BAILEYS_CONNECTION_REPLACED".to_string()),
            severity: Some("warning".to_string()),
            title: Some("Koneksi digantikan sesi lain".to_string()),
            summary: Some(format!(
                "Sesi WhatsApp ini dibuka di tempat lain sehingga koneksi bot di HP dihentikan (kode 440){}.",
                loc
            )),
            suggestion: Some(
                "Pastikan bot yang sama tidak sedang berjalan di VPS, Termux, atau perangkat lain."
                    .to_string(),
            ),
            file: file.clone(),
            line: *line,
            column: *column,
            raw_snippet: snippet.to_string(),
        });
    }

    if lower.contains("restartrequired")
        || lower.contains("restart required")
        || status_code == Some(515)
    {
        return Some(ParsedError {
            matched: true,
            code: Some("BAILEYS_RESTART_REQUIRED".to_string()),
            severity: Some("warning".to_string()),
            title: Some("WhatsApp meminta restart koneksi".to_string()),
            summary: Some(format!(
                "Server WhatsApp meminta bot menyambung ulang setelah autentikasi (kode 515){}.",
                loc
            )),
            suggestion: Some(
                "Ini normal setelah scan QR/pairing. Jika bot tidak otomatis reconnect, tekan Stop lalu jalankan ulang."
                    .to_string(),
            ),
            file: file.clone(),
            line: *line,
            column: *column,
            raw_snippet: snippet.to_string(),
        });
    }

    if lower.contains("badsession")
        || lower.contains("bad session")
        || lower.contains("bad mac")
        || status_code == Some(500)
    {
        return Some(ParsedError {
            matched: true,
            code: Some("BAILEYS_BAD_SESSION".to_string()),
            severity: Some("error".to_string()),
            title: Some("File sesi WhatsApp rusak".to_string()),
            summary: Some(format!(
                "Data enkripsi atau file sesi autentikasi Baileys tidak valid / korup{}.",
                loc
            )),
            suggestion: Some(
                "Cadangkan data penting bot, hapus folder sesi/auth lalu tautkan ulang akun WhatsApp."
                    .to_string(),
            ),
            file: file.clone(),
            line: *line,
            column: *column,
            raw_snippet: snippet.to_string(),
        });
    }

    if lower.contains("multidevicemismatch") || status_code == Some(411) {
        return Some(ParsedError {
            matched: true,
            code: Some("BAILEYS_MULTIDEVICE_MISMATCH".to_string()),
            severity: Some("error".to_string()),
            title: Some("Perangkat tertaut tidak sinkron".to_string()),
            summary: Some(format!(
                "Status multi-device WhatsApp tidak cocok dengan sesi bot (kode 411){}.",
                loc
            )),
            suggestion: Some(
                "Hapus perangkat tertaut di WhatsApp HP, bersihkan folder auth bot, lalu hubungkan ulang."
                    .to_string(),
            ),
            file: file.clone(),
            line: *line,
            column: *column,
            raw_snippet: snippet.to_string(),
        });
    }

    if lower.contains("forbidden") || status_code == Some(403) {
        return Some(ParsedError {
            matched: true,
            code: Some("BAILEYS_FORBIDDEN".to_string()),
            severity: Some("error".to_string()),
            title: Some("Akses ditolak WhatsApp".to_string()),
            summary: Some(format!(
                "Server WhatsApp menolak koneksi bot (kode 403){}.",
                loc
            )),
            suggestion: Some(
                "Periksa apakah akun WhatsApp sedang dibatasi dan pastikan versi @whiskeysockets/baileys masih terbaru."
                    .to_string(),
            ),
            file: file.clone(),
            line: *line,
            column: *column,
            raw_snippet: snippet.to_string(),
        });
    }

    if lower.contains("connection closed")
        || lower.contains("connectionclosed")
        || status_code == Some(428)
    {
        return Some(ParsedError {
            matched: true,
            code: Some("BAILEYS_CONNECTION_CLOSED".to_string()),
            severity: Some("warning".to_string()),
            title: Some("Koneksi WhatsApp tertutup".to_string()),
            summary: Some(format!(
                "Koneksi WebSocket ke server WhatsApp terputus (kode 428){}.",
                loc
            )),
            suggestion: Some(
                "Periksa kestabilan internet HP. Jika bot punya logika reconnect, tunggu beberapa detik hingga tersambung kembali."
                    .to_string(),
            ),
            file: file.clone(),
            line: *line,
            column: *column,
            raw_snippet: snippet.to_string(),
        });
    }

    if lower.contains("timedout")
        || lower.contains("timed out")
        || lower.contains("etimedout")
        || status_code == Some(408)
    {
        return Some(ParsedError {
            matched: true,
            code: Some("BAILEYS_TIMEOUT".to_string()),
            severity: Some("warning".to_string()),
            title: Some("Koneksi waktu habis (timeout)".to_string()),
            summary: Some(format!(
                "Bot tidak mendapat respons tepat waktu dari server WhatsApp{}.",
                loc
            )),
            suggestion: Some(
                "Cek koneksi data/Wi-Fi HP dan pastikan fitur hemat baterai tidak membatasi jaringan LocalRun."
                    .to_string(),
            ),
            file: file.clone(),
            line: *line,
            column: *column,
            raw_snippet: snippet.to_string(),
        });
    }

    if lower.contains("connectionlost")
        || lower.contains("econnreset")
        || lower.contains("enotfound")
        || lower.contains("getaddrinfo")
    {
        return Some(ParsedError {
            matched: true,
            code: Some("BAILEYS_NETWORK_ERROR".to_string()),
            severity: Some("warning".to_string()),
            title: Some("Gangguan koneksi jaringan".to_string()),
            summary: Some(format!(
                "Bot kehilangan koneksi internet atau gagal menghubungi server WhatsApp{}.",
                loc
            )),
            suggestion: Some(
                "Pastikan HP terhubung ke internet yang stabil, tidak dalam mode pesawat, dan DNS tidak memblokir WhatsApp."
                    .to_string(),
            ),
            file: file.clone(),
            line: *line,
            column: *column,
            raw_snippet: snippet.to_string(),
        });
    }

    if lower.contains("stream errored") {
        return Some(ParsedError {
            matched: true,
            code: Some("BAILEYS_STREAM_ERROR".to_string()),
            severity: Some("warning".to_string()),
            title: Some("Gangguan stream WhatsApp".to_string()),
            summary: Some(format!(
                "Aliran data koneksi Baileys mengalami error sementara{}.",
                loc
            )),
            suggestion: Some(
                "Biasanya cukup restart bot. Jika berulang terus, cek versi Baileys dan kestabilan jaringan."
                    .to_string(),
            ),
            file: file.clone(),
            line: *line,
            column: *column,
            raw_snippet: snippet.to_string(),
        });
    }

    None
}

fn jni_read_string(env: &mut JNIEnv, input: &JString) -> Result<String, String> {
    if input.is_null() {
        return Err("Argumen string dari Kotlin bernilai null.".to_string());
    }
    env.get_string(input)
        .map(String::from)
        .map_err(|err| format!("Gagal membaca string JNI: {}", err))
}

fn jni_return_json<T: Serialize>(env: &mut JNIEnv, value: &T) -> jstring {
    let payload = serde_json::to_string(value)
        .unwrap_or_else(|_| r#"{"ok":false,"message":"Gagal serialisasi JSON dari Rust."}"#.to_string());
    jni_return_string(env, &payload)
}

fn jni_return_string(env: &mut JNIEnv, value: &str) -> jstring {
    match env.new_string(value) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn panic_json(context: &str) -> String {
    format!(
        r#"{{"ok":false,"matched":false,"running":false,"message":"Terjadi error internal Rust pada {}."}}"#,
        context
    )
}

#[no_mangle]
pub extern "system" fn Java_com_localrun_app_RustBridge_getEngineVersion(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    jni_return_string(&mut env, ENGINE_VERSION)
}

#[no_mangle]
pub extern "system" fn Java_com_localrun_app_RustBridge_extractZip(
    mut env: JNIEnv,
    _class: JClass,
    zip_path: JString,
    dest_dir: JString,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let zip = match jni_read_string(&mut env, &zip_path) {
            Ok(v) => v,
            Err(msg) => {
                return ExtractResult {
                    ok: false,
                    message: msg,
                    extracted_files: 0,
                    skipped_entries: 0,
                    total_bytes: 0,
                    detected_root: None,
                };
            }
        };
        let dest = match jni_read_string(&mut env, &dest_dir) {
            Ok(v) => v,
            Err(msg) => {
                return ExtractResult {
                    ok: false,
                    message: msg,
                    extracted_files: 0,
                    skipped_entries: 0,
                    total_bytes: 0,
                    detected_root: None,
                };
            }
        };

        extract_zip_safe(&zip, &dest)
    }));

    match result {
        Ok(payload) => jni_return_json(&mut env, &payload),
        Err(_) => jni_return_string(&mut env, &panic_json("extractZip")),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_localrun_app_RustBridge_startWebServer(
    mut env: JNIEnv,
    _class: JClass,
    root_dir: JString,
    port: jint,
    bind_all: jboolean,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let root = match jni_read_string(&mut env, &root_dir) {
            Ok(v) => v,
            Err(msg) => {
                return ServerResponse {
                    ok: false,
                    running: false,
                    port: 0,
                    url: None,
                    root_dir: None,
                    message: msg,
                };
            }
        };

        if port < 0 || port > u16::MAX as jint {
            return ServerResponse {
                ok: false,
                running: false,
                port: 0,
                url: None,
                root_dir: Some(root),
                message: format!("Nomor port tidak valid: {} (harus 0–65535).", port),
            };
        }

        start_static_server(&root, port as u16, bind_all != 0)
    }));

    match result {
        Ok(payload) => jni_return_json(&mut env, &payload),
        Err(_) => jni_return_string(&mut env, &panic_json("startWebServer")),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_localrun_app_RustBridge_stopWebServer(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(stop_static_server));

    match result {
        Ok(payload) => jni_return_json(&mut env, &payload),
        Err(_) => jni_return_string(&mut env, &panic_json("stopWebServer")),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_localrun_app_RustBridge_getServerStatus(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(get_server_status));

    match result {
        Ok(payload) => jni_return_json(&mut env, &payload),
        Err(_) => jni_return_string(&mut env, &panic_json("getServerStatus")),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_localrun_app_RustBridge_parseNodeError(
    mut env: JNIEnv,
    _class: JClass,
    log_line: JString,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let line = match jni_read_string(&mut env, &log_line) {
            Ok(v) => v,
            Err(msg) => {
                return ParsedError {
                    matched: false,
                    code: None,
                    severity: None,
                    title: None,
                    summary: Some(msg),
                    suggestion: None,
                    file: None,
                    line: None,
                    column: None,
                    raw_snippet: String::new(),
                };
            }
        };

        parse_runtime_error(&line)
    }));

    match result {
        Ok(payload) => jni_return_json(&mut env, &payload),
        Err(_) => jni_return_string(&mut env, &panic_json("parseNodeError")),
    }
}
