# OmniVault Explorer / File Manager Pro (`v7.0.0`)

Modern offline-first Android file explorer built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Hilt**, **Room**, **DataStore**, **Navigation Compose**, and **WorkManager**.

## Release & Documentation
- **[RELEASE_NOTES_v5.0.0.md](RELEASE_NOTES_v5.0.0.md)** — `v5.0.0` release highlights, closed testing, staged rollout & signing guide
- **[PRIVACY_POLICY.md](PRIVACY_POLICY.md)** — Offline-first zero-telemetry privacy policy
- **[PLAY_LISTING.md](PLAY_LISTING.md)** — Google Play listing draft, Data Safety answers & permission declarations
- **[FEATURE_STATUS.md](FEATURE_STATUS.md)** — Honest tracker across Phases 1–10, v6.0.0 & v7.0.0
- **[ARCHITECTURE.md](ARCHITECTURE.md)** — Package layers, DI flow, and design decisions
- **[PERMISSIONS.md](PERMISSIONS.md)** — Android-version behavior, fallbacks, and Play policy notes
- **[SECURITY.md](SECURITY.md)** — Vault encryption, path traversal safety, and privacy boundaries
- **[SECURITY_REVIEW.md](SECURITY_REVIEW.md)** — Phase 9 RC security, performance & compatibility audit
- **[TESTING.md](TESTING.md)** — Test commands and verified coverage (`62/62` unit tests passing)
- **[CHANGELOG.md](CHANGELOG.md)** — Milestone history

## What's New in `v7.0.0` Zero-Debug Pro (`versionCode 21`)
- **Bundled Offline ML Kit OCR:** Full Latin text recognition bundled directly inside the APK (`com.google.mlkit:text-recognition:16.0.1`) — OCR any photo/screenshot/scanned PDF offline and export straight to a clean multi-page PDF with **zero external apps**.
- **Google Drive, Dropbox & OneDrive (Full OAuth 2.0 PKCE + REST Clients):** Real Drive API v3, Dropbox API v2, and OneDrive Graph v1.0 clients with Keystore-encrypted tokens (`omnivault://oauth/callback` PKCE flow). Add your own free OAuth Client IDs in **Cloud Drives** to sign in, browse, upload, download, create folders, and delete.
- **Zero-Dev-Mode Live Screen Mirroring (`MediaProjection`):** Stream your phone screen live to any TV / PC browser (`/mirror`) with **NO Developer Options, NO USB/Wi-Fi Debugging, and NO Shizuku** — banking/UPI apps remain 100% safe.
- **Banking-Safe Compatibility Guard & Native SAF:** `AccessScreen` checks whether Dev Mode/Debugging flags are ON (with 1-tap jump to disable them), provides a native SAF folder picker, and collapses Shizuku into an **Optional Advanced Mode** section.
- **Verified Build:** `62/62` unit tests passing (`0` failures, `0` errors), signed with the same debug certificate for seamless in-place updates.

## What's New in `v6.0.0` Super Release (`versionCode 20`)
- **Flagship Redesigned UI & 5 Live Themes:** Added **Ocean Midnight** and **Cyber Emerald** themes, gradient hero storage card with live **RAM / Battery** pills, live **Audio Studio mini-player** bar on `HomeScreen`, **Power Studio** quick-launch grid, and new **Tools → Pro Monitor** (Tab 9) & **Tools → Studio** (Tab 10).
- **Complete Media & Audio Studio:** Background foreground `AudioPlaybackService` (`MediaSession`, Queue, Shuffle, Repeat, Sleep Timer, 5-band hardware EQ), `PhotoEditorDialog` (Rotate/Flip/Crop/7 Filters/Brightness/Contrast/Save-As-Copy), and **PiP + `.srt`/`.vtt` companion subtitle overlay** in `VideoPlayerDialog`.
- **Super File Power Pack:** `FolderDiffDialog` (SHA-256 compare + safe copy), `SqliteViewerDialog` (read-only SQL + CSV export), `CodeEditorDialog` (Find/Replace, `.bak` backup, Print), sandboxed `WebMarkupPreviewDialog`, and `BatchConverterDialog` (JPG/WEBP/PNG, CSV→JSON, TXT/MD→HTML).
- **Pro Android Utility Suite:** `SplitApkManager` (inspect/extract `.apks`/`.xapk`/`.apkm` + `PackageInstaller` session install), live `ProUtilityHubTab` (RAM/Heap/TX/RX, Battery Health, Hardware Sensors, Password Gen, Byte/Base Converter), and Android **Quick Settings Tile** (`ClipboardQuickTileService`).
- **Next-Level Transfer & TV:** `ResumableTransferEngine` (256 KB `.ovpart`/`.ovmeta` resume + ETA + SHA-256 verification), `HotspotP2pHelper` (`LocalOnlyHotspot` + Wi-Fi Join QR), and `TvSlideshowDialog`.
- **Offline QR/Barcode, Digital PDF Text, Widget & Shortcuts:** `SmartOcrEngine` (offline `zxing-core` QR/Barcode decoder + literal/FlateDecode digital PDF text extractor), Home-Screen Storage/TV Widget, App Launcher Shortcuts, and `requireCharging`/`requireWifiOnly` sync constraints.
- **Verified Build:** `56/56` unit tests passing (`0` failures, `0` errors), signed with the same debug certificate for seamless in-place updates.

## What's New in Phase 10 (`v5.0.0`)
- **Production Release Package:** Complete [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md), [`PLAY_LISTING.md`](PLAY_LISTING.md), [`RELEASE_NOTES_v5.0.0.md`](RELEASE_NOTES_v5.0.0.md), updated [`PERMISSIONS.md`](PERMISSIONS.md), and production R8 keep rules (`app/proguard-rules.pro`).
- **Branding & TV Assets Verified:** Safe-zone adaptive/monochrome launcher icon (`ic_launcher.xml`) and Android TV Leanback banner (`tv_banner.xml`).
- **Tagged Release `v5.0.0` (`versionCode 19`):** All 10 Master Build Spec phases delivered with seamless in-place updates over prior builds.

## What's New in Phase 9 (`v4.8.0-phase9-rc1` — Release Candidate)
- **Security Hardening:** Disabled Android cloud auto-backup (`allowBackup="false"`, `fullBackupContent="false"`) to protect Keystore-bound encrypted prefs; published [SECURITY_REVIEW.md](SECURITY_REVIEW.md).
- **Rolling Sanitized Crash Handler (`CrashReportStore.kt`):** Scrubs sensitive query/header values (`password=`, `token=`, `pin=`, `Bearer`), caps traces at 8 KB, keeps latest 5 entries, and shows compatibility diagnostics inside **Tools → Device & Net**.
- **Android Compatibility & Warning Cleanup:** AutoMirrored icons across explorer/player/cast, modern Android 10+ `ConnectivityManager` Wi-Fi SSID lookup in `WifiQrDialog`, privilege badge in `AppPowerDialog`, and cleanup of discovery/test warnings.
- **Responsive & Accessibility Helpers (`ResponsiveLayout.kt`):** `COMPACT`/`MEDIUM`/`EXPANDED` breakpoints, 2/3/4 column math, `48dp` min touch target, and bounded memory-budget constants.
- **Phase 9 Unit Tests:** `Phase9PolishTest.kt` verifying crash redaction, rolling logs, and responsive layout rules.

## What's New in Phase 8 (`v4.7.0-phase8`)
- **Natural-Language Local Search (`NaturalLanguageSearch.kt`):** Plain-English offline query parser & executor (`large videos over 50MB`, `PDFs from last 30 days in Download`, `APKs older than 14 days`).
- **Pluggable AI Interface & Offline Doc Assistant (`AiAssistantEngine.kt`):** Zero-network extractive document summaries, grounded Q&A excerpts, `#tag` & clean filename suggestions (1-tap save into Room), plus honest OCR / Cloud LLM / Ollama provider status cards.
- **Approval-First Automation Rules (`AutomationRulesEngine.kt`):** Preset & custom rule builder with **mandatory dry-run preview + explicit approval dialog** and WorkManager preview-only scheduling (never moves/deletes files silently).
- **UI Hub:** New **Tools → AI & Auto** tab and **More → AI & Automation** shortcut (`AiAutomationTab.kt`).
- **Phase 8 Unit Tests:** `Phase8AiAutomationTest.kt` verifying NL search, offline AI summaries/Q&A, tags/names, dry-run/approve execution, and honest provider registry status.

## What's New in Phase 7 (`v4.6.0-phase7`)
- **Keystore-Encrypted Share Credentials:** Saved SMB / FTP / SFTP / WebDAV passwords are encrypted with hardware-backed **Android Keystore AES-256-GCM** (`encPassword`), automatically migrating and scrubbing legacy plaintext values.
- **SFTP TOFU SHA-256 Host-Key Pinning (`SshHostKeyVerifier.kt`):** Replaces blind trust-all SSH with Trust-On-First-Use SHA-256 fingerprint verification and MITM change rejection (with 1-tap **Reset Pin** on SFTP cards).
- **WebDAV Provider (`WebDavClient.kt`):** Browse, download (atomic `.ovtmp`), upload, mkdir, and delete on Nextcloud, ownCloud, Synology, Apache, and local WebDAV servers over HTTPS/HTTP.
- **Connection Testing & Honest Cloud Adapters:** Live latency **Test Connection** button across all protocols + `CloudProviderRegistry` (`WebDAV` Ready; `Google Drive / Dropbox / OneDrive` honestly labeled `OAuth Config Required`).
- **Phase 7 Unit Tests:** `Phase7NetworkCloudTest.kt` verifying SSH pinning, WebDAV URLs, `PROPFIND` XML parsing, and adapter readiness.

## What's New in Phase 6 (`v4.5.0-phase6`)
- **Hardened Encrypted Vault (`OVAULT2` + `OVAULT1`):** Upgraded `FileVaultManager` + pure-Kotlin `VaultCrypto.kt` with 100k-iteration PBKDF2-HMAC-SHA256, AES-256-GCM, atomic `.ovtmp` writes, and filename path-traversal protection.
- **Android Keystore + PIN + `BiometricPrompt` Lock Gate:** `AndroidKeystoreVault.kt`, `VaultSecurityStore.kt`, and `BiometricAuthHelper.kt` protect the Vault with salted constant-time PIN verification, rate-limit cooldowns (30s/120s), biometric unlock, auto-lock on tab leave, and app-wide **`FLAG_SECURE`** screen privacy.
- **SHA-256 Backup Manifests, Integrity Verification & Safe Restore:** `BackupManifestManager.kt` + upgraded `FolderSyncStore` write `.omnivault_backup_manifest.json` after every backup, support 1-tap **Verify SHA-256**, and provide hash-verified **Restore** with path-traversal guards.
- **Phase 6 Unit Tests:** `Phase6SecurityBackupTest.kt` verifying crypto round-trips, PIN hashing, lockout logic, manifest integrity checks, and safe restore.

## What's New in Phase 5 (`v4.4.0-phase5`)
- **Visual Storage Treemap (`StorageTreemapCard.kt`):** Interactive proportional treemap with **Folders / Types** toggle, tap-to-inspect size share, and 1-tap **Open** jump straight into any folder.
- **Storage Intelligence Engine (`StorageIntelligence.kt`):** Top-level folder breakdown, removable empty folder preview, prioritized cleanup recommendations (duplicates, old APKs, `>100 MB` files, Downloads bloat, empty folders), and scan-over-scan delta tracking.
- **Room Scan History (`MIGRATION_2_3`, schema v3):** Automatically records every scan (total bytes, file count, duplicate groups, reclaimable space, empty folders, duration) in `storage_scan_history`.
- **CSV / JSON Report Export:** Saves RFC-4180 CSV & strict JSON storage reports to `Download/OmniVault_Reports/` (directly openable in Phase 4's CSV/JSON viewers).
- **Phase 5 Unit Tests:** `Phase5StorageIntelTest.kt` verifying treemap geometry, recommendations, folder aggregation, CSV/JSON round-trips with Phase 4 parsers, `MIGRATION_2_3` SQL, and delta helpers.

## What's New in Phase 4 (`v4.3.0-phase4`)
- **TAR / TAR.GZ / TGZ / GZIP Archive Engine (`TarGzipManager.kt`):** Pure-Kotlin POSIX ustar inspector, extractor, `.tar.gz` creator, and single-file `.gz` helper with **Tar-Slip path-traversal protection** and safety caps (`10,000` entries, `2 GB`).
- **Structured Document Viewers (`StructuredViewers.kt` + `DocumentParsers.kt`):** Edge-to-edge **CSV Table Viewer** (filterable, RFC-4180 aware), **JSON Viewer & Formatter** (validate, pretty-print, minify, save), and **Markdown Previewer** (Preview/Raw toggle).
- **Android Print Integration (`PrintHelperUtils.kt`):** Print CSV, JSON, and Markdown files straight from the viewer header via Android's native `PrintManager`.
- **Explorer Integration:** Batch **`TGZ`** chip in multi-select bar, single-item viewer actions, and automatic Room `RecentFiles` tracking for all new viewers.
- **Phase 4 Unit Tests:** `Phase4FileToolsTest.kt` verifying TAR/GZIP round-trips, Tar-Slip safety, corrupt archives, CSV, JSON, and Markdown parsing.

## What's New in Phase 3 (`v4.2.0-phase3`)
- **Room Schema v2 (`MIGRATION_1_2`):** Non-destructive migration adding `collections` and `collection_items` plus `FileTagDao` and `CollectionDao` (schema exported to `app/schemas/.../2.json`).
- **Collections, Tags, Favorites & Saved Searches Hub:** `CollectionsAndTagsDialog` & batch-capable `AddToCollectionAndTagDialog` group file references without moving originals, normalize `#tags`, track Favorites & Recent opens (**vault strictly excluded**), and save/re-run search queries.
- **Explorer Integration:** New header **Collections & Tags** button, Search **Save Search** bookmark button, multi-select **Tag** chip, single-item **Collect / Tag / Favorite (Room)** row, and automatic Recent tracking on media/PDF/ZIP open.
- **Phase 3 Unit Tests:** `Phase3ExplorerOrgTest.kt` verifying tag/collection/search rules, vault exclusion, and `MIGRATION_1_2` SQL.

## What's New in Phase 2 (`v4.1.0-phase2`)
- **Storage Provider Abstraction:** Formal `StorageProvider` & `FileOperationRepository` contracts with explicit capability flags (`LocalStorageProvider`, `SafStorageProvider` for SD/USB, and read-only `MediaStoreProvider`).
- **Streaming `FileOperationEngine`:** 64 KB buffered copy/move/delete with byte-level progress, cancellation, free-space check, directory self-copy guard, optional SHA-256 verification, partial-success reporting, and automatic Room `OperationHistory` logging.
- **Conflict Resolution & Operation Queue UI:** `FileConflictDialog` (**Keep Both / Replace / Skip / Cancel**) and edge-to-edge `OperationQueueSheetDialog` wired into **Files → Paste** (preserving Shizuku `Android/data` fallback).
- **Phase 2 Unit Tests:** `Phase2FileEngineTest.kt` verifying Unicode/emoji streaming copy, conflict policies, self-copy blocking, partial failures, safe move, SHA-256, and provider guards.

## What's New in Phase 1 (`v4.0.0-phase1`)
- **Clean Architecture + MVVM Foundation:** Gradle Version Catalog (`gradle/libs.versions.toml`), **KSP**, **Hilt** (`@HiltAndroidApp`, `@AndroidEntryPoint`, `AppModule`), **Room** metadata database (`omnivault_metadata.db`, `exportSchema = true`), **DataStore Preferences**, and **Navigation Compose**.
- **5-Tab App Shell + Modal Navigation Drawer:** Primary tabs **Home**, **Files**, **Transfer**, **Storage**, and **More** plus **Onboarding**, **Tools**, **Permissions & Access**, and **Settings**.
- **Live Home Dashboard:** Real `StatFs` storage card, category shortcuts, quick-access folders, accessible recent files (**private vault excluded**), Room + Bookmark favorites, active TV/FTP server status banner, and configurable cards.
- **Permission Transparency & Onboarding:** `PermissionStatusManager` reports real Android runtime/special permission states with offline limited-mode fallbacks (never fakes access).
- **Automated Unit Tests:** `Phase1FoundationTest.kt` verifying routes, permission summaries, LAN/Tailscale IP checks, Unicode file classification, and SHA-256/diff utilities.
- **All v3.6.0 features preserved intact** (Shizuku `Android/data`, Cast V2/DLNA, LocalSend v2, OmniDrop `/d`, FTP Server 2121, SMB/FTP/SFTP, Dual-Pane, PDF/ZIP, Vault, Sync, TV Leanback UI).

## What's New in v3.6.0
- **Built-in LocalSend v2 Sender (Port 53317)** — Auto-detects **LocalSend** running on a Mi TV, Windows PC, Mac, iPhone, or Android phone and beams APKs/videos directly with live progress bars!
- **Rock-Solid TV Browser Link (`/d` & `/d/`) + Live Self-Test** — `TvServerService.startAndWait` + live `wlan0` IP refresh + automatic HTTP self-test badge proving port `8080` is reachable before you type the link on your TV. Also includes a **Send a File Back to Phone** uploader right on `/d`!
- **SMB / FTP / SFTP Clarity Banner + Auto-Scanner** — Clearly explains that SMB/FTP/SFTP is for Windows PCs, Router USB drives, and NAS drives (with 1-tap **Open OmniDrop (For TV)** button), plus a **Scan Wi-Fi** button to autofill discovered shares.
- **New Tools → Network Hub Tab** — Embedded **Phone FTP Server (`ftp://<ip>:2121`)** for X-Plore/MiXplorer/Solid/Kodi/VLC/Windows Explorer, **`/24` LAN Service Scanner** (`SMB`, `FTP`, `SFTP`, `LocalSend`, `OmniVault`, `ADB`, `Cast`), **Wake-on-LAN (WoL)** sender, and pinned **Clipboard History Manager**.

## What's New in v3.5.0
- **Fixed Edge-to-Edge Dialog Clipping** — Added `decorFitsSystemWindows = false` + `systemBarsPadding()` + `imePadding()` across **OmniDrop**, **Dual-Pane**, **SMB/FTP/SFTP**, **PDF Viewer**, **ZIP Browser**, **Cast**, and **Remote Peer Browser** so buttons are never cut off behind Android's gesture navigation bar or status bar.
- **Fixed Sending APKs & Files to Android TV (`Host TV Link /d`)** — Added a short TV-remote-friendly download shelf at **`http://<phone-ip>:8080/d`** with auto-start server + QR code, clear **`OmniVault Ready`** vs **`Needs TV Link (/d)`** badges, **Retry / Remove** buttons, and plain-English transfer error guidance.
- **Complete Searchable Feature Guide (`?`)** — Upgraded the in-app guide to cover all **13 feature areas** with search filtering, plus collapsible setup guides inside **OmniDrop**, **SMB/FTP/SFTP**, and **TV Share**.
- **Image Compressor & Resizer** — Tap any photo → **Compress & Resize Image** (JPEG/WEBP, quality slider, `720p/1080p/1440p/Orig`, exact % saved).
- **Auto-Organize Folder** — Tap any folder (e.g. `Download`) → **Auto-Organize Folder** to preview and sort loose files into `Videos/`, `Images/`, `Audio/`, `APKs/`, `Documents/`, `Archives/`, and `Other/`.
- **New Tools → Utilities Tab** — Persistent **Notes Scratchpad → Export A4 PDF / Send to TV**, real **LAN Wi-Fi Speed Test** (`/api/speedtest`), **Base64 / URL / MD5 / SHA-1 / SHA-256** encoder & hasher, and **Line-by-Line Text Diff Checker**.

## What's New in v3.4.0
- **SMB / FTP / SFTP Network Share Client** — Browse PC shares, routers, and NAS drives directly inside OmniVault (`smbj` SMB2/3, `commons-net` FTP, `mwiede/jsch` SFTP with ed25519 support) with saved connections, download, upload, mkdir, and delete.
- **OmniDrop Cross-Device LAN File Transfer** — Beam one or more files simultaneously across multiple selected devices on the same Wi-Fi/Hotspot (`/api/drop/receive` → `Download/OmniVault_Drop/`), with live byte-level progress bars and a browser-friendly QR drop tab for non-OmniVault devices.
- **Built-in Wi-Fi / Hotspot Join QR Generator** — Generates standard `WIFI:T:WPA;S:...;P:...;;` camera-scannable QR codes plus a companion OmniVault server QR in **TV Share → Wi-Fi QR**.
- **Dual-Pane Split View** — Vertical or side-by-side dual folder browser inside **Files** with quick-jump chips (including `Android/data`) and 1-tap Copy/Move across panes.
- **Built-in PDF Viewer & ZIP Archive Browser** — Native `PdfRenderer` viewer (zoom 1x–2.5x, Prev/Next, page slider) and interactive `.zip` browser (filter, preview text/code files in-place, extract single entries or Extract All with Zip-Slip protection).
- **Dedicated Android TV Leanback UI Mode** — 10-foot remote-friendly interface (`tv_banner`, `LEANBACK_LAUNCHER`, D-pad focus rings), auto-enabled on Android TVs (Mi TV, Google TV) and toggleable anytime in **Tools → Sync & Theme**.
- **Theme Switcher & Scheduled Folder Backup/Sync** — Live instant switching between **Slate Dark**, **AMOLED Black**, and **Light Material You** (Android 12+ dynamic colors), plus `WorkManager`-backed scheduled incremental folder backup/sync profiles (every 1h/6h/12h/24h, optional mirror mode, and **Sync Now**).

## What's New in v3.3.0
- **Redesigned Adaptive & Monochrome App Icon** — Rebuilt strictly inside Android's 66dp adaptive icon safe zone so the folder emblem is never clipped or compressed on squircle/circle launchers, with a navy-to-sapphire gradient, cyan ambient glow, layered inner sheet, vault badge, TV cast arcs, and Android 13+ monochrome support.
- **Router-Free Isolation Bypass (Hotspot & Tailscale Mesh VPN)** — Automatic detection of **Tailscale mesh VPN IPs (`100.64.0.0/10`)** alongside Wi-Fi, Hotspot, and USB tethering, plus 1-tap **Hotspot** / **Router** / **Test IP** buttons inside the AP Isolation alert card.
- **Smart Library, Storage Hero Bar & Global Search** — Compact live Storage Usage hero bar (used/total GB, %, free space with color thresholds), **Current Folder / All Storage** search toggle, and quick Smart Library chips (**All Videos**, **All Photos**, **Large >100MB**, **All APKs**).
- **Live TV Server Telemetry & Activity Log** — Real-time **Bytes Served**, **Request Count**, and timestamped 5-line **Live Activity Log** inside the TV Server Running card.
- **Empty Folder Cleaner & APK CSV Export** — One-tap empty folder scanner/cleaner inside **Tools → Storage**, plus **Export CSV** in **Tools → System APKs** (`Download/OmniVault_APKs/installed_apps_<timestamp>.csv`).

## What's New in v3.2.0
- **Fixed Cast Redirect Bug & Router Detection** — Wi-Fi routers (e.g. `192.168.0.1`) are now tagged as `ROUTER` with an **Admin** button instead of a misleading `Cast` button. Manually added public/ISP IPs (like `103.x.x.x`) are flagged immediately, and unreachable IPs open **Diagnostics** instead of redirecting to Google Cast / Smart Connect.
- **Automatic AP / Client Isolation Detector + Diagnostics** — Detects when only your router answers on Wi-Fi and displays exact D-Link / TP-Link / Jio / Airtel router fix steps + live **Ping & 10-Port Scanner** + Wi-Fi band (`2.4 GHz` vs `5 GHz`), speed, signal dBm, and gateway IP.
- **TV Browser Auto-Play Push & Live Search** — Tap **Push to TV Browser (Auto-Play)** on any video to pop open full-screen playback automatically inside an open TV browser tab (`/api/tv/now-playing`), plus live file filtering and **New Folder** creation right from the TV browser!
- **AES-256-GCM Encrypted File Vault** — Password-lock/encrypt any private file (`.ovault`, PBKDF2-HMAC-SHA256 + AES-256-GCM) from **Files → Encrypt (AES-256 Vault)** and decrypt anytime in **Tools → Vault**.
- **Built-In Guides, QR Generator & Custom Host Folder** — Collapsible **"How to use"** guides across TV Share, System/Root APKs, Vault, and File Manager (`?` icon in header); custom QR code generator for links/stream URLs/text; and choose which folder to share on TV (`All`, `Movies`, `Download`, `DCIM`).

## What's New in v3.1.0
- **Direct Google Cast V2 (Port 8009)** — Pure-Kotlin Cast V2 client launches Google's Default Media Receiver (`CC1AD845`) directly on **Android TV, Google TV, and Chromecast** with zero apps needed on the TV!
- **Fixed Wi-Fi & Android TV Discovery** — Explicitly binds SSDP/mDNS/TCP probes to the Wi-Fi interface (fixes dual Wi-Fi + LTE phones), serializes Android NSD resolution (API 34+ `ServiceInfoCallback`), adds raw mDNS PTR queries (`224.0.0.251:5353`), detects Android TV Remote (`6466`), Cast TLS (`8009`/`8443`), ADB (`5555`), AirPlay (`7000`), Roku, Samsung, LG, SMB, FTP, SSH, and routers with live scan diagnostics.
- **Cast from `Android/data` & `Android/obb`** — Tokenized `/api/cast-stage?token=...` HTTP endpoint lets staged `Android/data`, SD, and USB files cast directly to TVs.
- **Hardened `Android/data` Delete + Space Reclaim** — Multi-strategy deletion (`File.delete`, `rm -f`, `unlink`, `chmod u+w`, `/sdcard`, `/mnt/user/0`, `mv` to `/data/local/tmp`, and root `su` `/data/media/0/` fallback). When an OEM ROM strictly blocks `unlink()`, shows the full untruncated diagnostic dialog with **Copy Error**, **System Files**, and **Truncate to 0 B (Reclaim Space)**.

## What's New in v3.0.0
- **Crash-Safe Video & Audio Player** — Fixed app crashes during large (4 GB+) video streaming and playback:
  - Hardened HTTP 206 streaming (`Broken pipe` / aborted-seek safe, suffix & open ranges, CORS + DLNA headers)
  - Custom in-app Video Player with `FileProvider` URI, error fallback banner, ±10s seek, scrubber, speed control (`0.75x`–`2x`), external player (VLC/MX) launcher, and built-in **Cast to TV** button
  - New in-app **Audio Player** with seek, skip, and Cast to TV
  - Crash log writer viewable inside **Tools → Device & Net**
- **Same-Network Device Discovery & Direct TV Cast (Zero-Touch Playback)** — Automatically scans your Wi-Fi via **SSDP/UPnP/DLNA**, **mDNS/NSD** (`_omnivault._tcp.`, `_googlecast._tcp.`, `_androidtvremote2._tcp.`, `_airplay._tcp.`), **ARP + LAN subnet probing**, and manual IP entry:
  - Play videos, audio, and photos **directly on Android TV / Chromecast & DLNA/UPnP Smart TVs** without touching the TV remote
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
- **`Android/data` & `Android/obb` via Shizuku (No Root)** — Browse, copy, move, rename, search, edit text files, preview media, Recycle Bin, and permanent delete with multi-strategy fallbacks
- **TV Local Host & Live Phone ↔ TV Link Sync** — Embedded HTTP/1.1 server with TV-remote-friendly dark UI, mDNS broadcast, QR code, PIN lock, uploads, and two-way link/clipboard sync
- **Deleted Files & Recovery Hub** — Recycle Bin (local + Shizuku), Android 11+ MediaStore Trash, and residual/cache/thumbnail deep scanner

## Download APK
- **[Download OmniVaultExplorer-v4.2-phase3.apk](https://github.com/dyannadle/OmniVaultExplorer/raw/main/releases/OmniVaultExplorer-v4.2-phase3.apk)** (updates cleanly over v3.0–v4.1)
- Previous releases: [v4.1.0-phase2](https://github.com/dyannadle/OmniVaultExplorer/blob/main/releases/OmniVaultExplorer-v4.1-phase2.apk) • [v4.0.0-phase1](https://github.com/dyannadle/OmniVaultExplorer/blob/main/releases/OmniVaultExplorer-v4.0-phase1.apk) • [v3.6.0](https://github.com/dyannadle/OmniVaultExplorer/blob/main/releases/OmniVaultExplorer-v3.6.apk)

## Setup
1. Install `OmniVaultExplorer-v4.2-phase3.apk`.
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
