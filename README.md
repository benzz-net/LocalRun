# LocalRun

Run static websites, Node.js scripts, and WhatsApp/Telegram bots directly on Android — powered by a **Rust core** and Android Foreground Service. No Termux needed.

[![Latest Release](https://img.shields.io/github/v/release/benzz-net/LocalRun?style=flat-square&color=1B1C19&label=Release)](https://github.com/benzz-net/LocalRun/releases/latest)
[![Platform](https://img.shields.io/badge/Platform-Android%20(ARM64)-1B1C19?style=flat-square)](https://github.com/benzz-net/LocalRun/releases/latest)
[![Core](https://img.shields.io/badge/Core-Rust%20v0.1.0-1B1C19?style=flat-square)](#tech-stack)

## Features

* **Static Web Hosting:** Upload a `.zip` file containing your website (with `index.html` at the root) and serve it locally via `127.0.0.1`.
* **Standalone `.js` Runner:** Execute single JavaScript files quickly without setting up a full project.
* **WhatsApp & Telegram Bot Hosting:** Upload bot `.zip` projects, run dependency commands like `npm install`, and manage bots right from the app.
* **Foreground Service & WakeLock:** Keep your bots and local servers running reliably in the background, even when the screen is off.
* **Auto-Restart on Crash:** Automatically revive your bot if it stops unexpectedly.
* **Live Log & Error Guide:** View real-time logs with error filtering, export logs to `.txt`, copy output, and troubleshoot common issues easily.
* **Dark & Light Theme:** Built-in theme toggle for comfortable viewing.

## Download

Get the latest APK directly from **[GitHub Releases](https://github.com/benzz-net/LocalRun/releases/latest)**.

> **Note:** Make sure your device uses an **ARM64 (`arm64-v8a`)** processor. Enable *Install from unknown sources* if prompted by Android.

## Quick Start

1. Download and install the latest `.apk` from [Releases](https://github.com/benzz-net/LocalRun/releases/latest).
2. Open **LocalRun** and choose your project type:
   * **Static Website:** Upload a `.zip` archive with `index.html` in the root directory.
   * **Single Script:** Upload a standalone `.js` file.
   * **Bot (WA / Telegram):** Upload your bot project `.zip` (including `package.json` and main script).
3. For Node.js bots, run `npm install` in the **Perintah Dependensi** input if needed.
4. Go to the **Runner** tab and tap **Start**.
5. Optionally enable **WakeLock** and **Auto-Restart jika Crash** to keep long-running bots active.

## Tech Stack

* **Core Engine:** Rust (`v0.1.0`)
* **Android UI:** Kotlin & Jetpack Compose
* **Background Execution:** Android Foreground Service & WakeLock
* **Bridge:** JNI (Java Native Interface)
* **CI/CD:** GitHub Actions

## Contributing

Issues, bug reports, and pull requests are welcome. Feel free to open an issue in the **[Issues](https://github.com/benzz-net/LocalRun/issues)** tab if you run into any bugs or have feature suggestions.

## Author

Built by **[Benzz (`benzz-net`)](https://github.com/benzz-net)**.
