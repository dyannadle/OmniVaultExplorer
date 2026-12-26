# OmniVault Explorer (v3.0.0)

Modern Android file explorer built with **Kotlin**, **Jetpack Compose**, and **Material 3**.

## What's New in v3.0.0
- **Crash-Safe Video & Audio Player** — Fixed app crashes during large (4 GB+) video streaming and playback:
  - Hardened HTTP 206 streaming (`Broken pipe` / aborted-seek safe, suffix & open ranges, CORS + DLNA headers)
  - Custom in-app Video Player with `FileProvider` URI, error fallback banner, ±10s seek, scrubber, speed control (`0.75x`–`2x`), external player (VLC/MX) launcher, and built-in **Cast to TV** button
  - New in-app **Audio Player** with seek, skip, and Cast to TV
  - Crash log writer viewable inside **Tools → Device Info**
- **Same-Network Device Discovery & Direct TV Cast (Zero-Touch Playback)** — Automatically scans your Wi-Fi via **SSDP/UPnP/DLNA**, **mDNS/NSD** (`_omnivault._tcp.`, `_googlecast._tcp.`, `_airplay._tcp.`), **ARP + LAN subnet probing**, and manual IP entry:
  - Play videos, audio, and photos **directly on DLNA/UPnP Smart TVs** (Samsung/LG/Sony/Android TV/Kodi/VLC) without touching the TV remote
  - Full remote playback bar on your phone: Play/Pause, Seek slider, Volume, Mute, Stop
  - **OmniVault-to-OmniVault Direct Play** (`/api/remote/play`) & **Remote File Browser** to browse, stream, and download all local files from another phone/TV/PC running OmniVault on the same Wi-Fi
  - Smart network diagnostics banner (detects Wi-Fi vs Hotspot vs Mobile Data only) + `WifiLock`/`WakeLock` for uninterrupted streaming
- **Root & System APK Uninstaller (in File Manager & Power Tools)** — Full system app management via **Root (`su`)** or **Shizuku (ADB, no root)**:
  - Uninstall system/bloatware APKs (`pm uninstall --user 0`), Keep-Data uninstall, or **Root Hard Remove** with automatic APK backup
  - Restore/reinstall removed system apps (`cmd package install-existing`)
  - Freeze/Disable & Enable, Force Stop, Clear Data/Cache, Batch Uninstall/Freeze, Permissions inspector, and APK folder quick-jump
  - **APK Inspector** when tapping any `.apk` in File Manager (metadata, permissions, silent install, uninstall installed app)
  - Safety warnings for critical core Android packages
- **More Power Tools** — Built-in **Shell / Root Console** (with quick preset commands), **Device Info & Diagnostics** (RAM, storage, battery, network IPs, crash log viewer), plus Storage Analyzer & SHA-256 duplicate finder.

## Core Features
- **Full Shared Storage & Hidden Files** — Internal storage, SD cards, USB OTG, `.dotfiles`, `.nomedia`, and `.thumbnails`
- **`Android/data` & `Android/obb` via Shizuku (No Root)** — Browse, copy, move, rename, search, edit text files, preview media, Recycle Bin, and permanent delete with `rm -rf` fallback
- **TV Local Host & Live Phone ↔ TV Link Sync** — Embedded HTTP/1.1 server with TV-remote-friendly dark UI, mDNS broadcast, QR code, PIN lock, uploads, and two-way link/clipboard sync
- **Deleted Files & Recovery Hub** — Recycle Bin (local + Shizuku), Android 11+ MediaStore Trash, and residual/cache/thumbnail deep scanner

## Download APK
- **[Download OmniVaultExplorer-v3.apk](https://github.com/dyannadle/OmniVaultExplorer/raw/main/releases/OmniVaultExplorer-v3.apk)**
- Previous release: [OmniVaultExplorer-v2.apk](https://github.com/dyannadle/OmniVaultExplorer/blob/main/releases/OmniVaultExplorer-v2.apk)

## Setup
1. Install `OmniVaultExplorer-v3.apk`.
2. Open the **Access** tab and grant **All Files Access**.
3. For `Android/data`, `Android/obb`, and **no-root system APK uninstalling**: enable **Developer Options → Wireless debugging**, install & start **Shizuku**, then tap **Authorize Shizuku**.
4. For **direct TV playback & remote file browsing**: connect both phone and TV/device to the **same Wi-Fi network** (or Hotspot), open **TV Share → Scan**, and tap **Play on TV** on any video in **Files**.

## Platform Notes (Android 16 / 17)
- Uninstalling/freezing system APKs for your user works via **Shizuku (no root)** or **Root (`su`)**.
- Physically deleting APK files from `/system`, `/product`, or `/vendor` requires **Root (`su`)** and a writable partition (devices using read-only EROFS / `dm-verity` will still have the app uninstalled for user 0).
- Google Cast–only TVs without DLNA/UPnP require System Screen Cast (available as a 1-tap shortcut) or installing OmniVault/a DLNA receiver on the TV.

## Build from Source
```bash
gradle assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`.
