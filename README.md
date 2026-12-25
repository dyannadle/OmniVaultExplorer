# OmniVault Explorer (v2.0.0)

Modern Android file explorer built with **Kotlin**, **Jetpack Compose**, and **Material 3**.

## Features
- **Full Shared Storage & Hidden Files** — Browse internal storage, SD cards, and USB OTG drives including `.dotfiles`, `.nomedia`, and `.thumbnails` (requires **All Files Access**).
- **`Android/data` & `Android/obb` via Shizuku (No Root)** — Uses Shizuku's ADB shell `UserService` (via Developer Options → Wireless Debugging) to browse, copy, move, rename, search, edit text files, preview media, move to Recycle Bin, and permanently delete with `rm -rf` fallback.
- **TV Local Host & Live Phone ↔ TV Link Sync** — Built-in foreground HTTP/1.1 server with:
  - TV-remote/D-pad-friendly dark web UI
  - HTTP `206 Partial Content` streaming for smooth video/audio seeking
  - QR code, configurable port, optional 4-digit PIN lock, and optional TV/PC uploads
  - Two-way live clipboard & link bridge (plus Android Share Sheet `Send to TV (OmniVault)`)
- **Deleted Files & Recovery Hub** — Built-in Recycle Bin (supports both shared storage & Shizuku `Android/data` items), Android 11+ MediaStore Trash browser, and residual/cache/thumbnail deep scanner.
- **Navigation & Power Tools** — Multi-tab browsing, clickable breadcrumbs, smart Back button (`BackHandler`), Bookmarks & Recent Files, List/Grid view with LRU thumbnails, category filter chips, expandable Quick-Add FAB, Batch Rename with live preview, Folder Properties/recursive size, Text/Code Editor, Hex Viewer, In-App Video Player, ZIP Manager, Storage Analyzer + SHA-256 duplicate finder, Checksum verification, and APK Manager/extractor.

## Download APK
- **[Download OmniVaultExplorer-v2.apk (15 MB)](https://github.com/dyannadle/OmniVaultExplorer/raw/main/releases/OmniVaultExplorer-v2.apk)**
- Or view file page: [releases/OmniVaultExplorer-v2.apk](https://github.com/dyannadle/OmniVaultExplorer/blob/main/releases/OmniVaultExplorer-v2.apk)

## Setup
1. Install `OmniVaultExplorer-v2.apk`.
2. Open the **Access** tab and grant **All Files Access**.
3. For `Android/data` & `Android/obb`: enable **Developer Options → Wireless debugging**, install & start **Shizuku**, then tap **Authorize Shizuku** (or **Reconnect / Refresh Shizuku**) in the **Access** tab.
4. Open **TV Share → Start Host** and visit the displayed `http://192.168.x.x:8080` URL from your TV browser on the same Wi-Fi network.

## Platform Notes (Android 16 / 17)
- Private `/data/data`, `/system` partitions, and raw encrypted block-device undelete strictly require root (`su`).
- Some OEM Android 16/17 builds apply extra restrictions to specific `Android/data` subfolders even under ADB shell.

## Build from Source
```bash
gradle assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`.
