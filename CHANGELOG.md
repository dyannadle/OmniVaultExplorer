# Changelog

## v7.0.0 (2027-01-01) — Zero-Debug Pro Edition (Offline ML Kit OCR, Drive/Dropbox/OneDrive OAuth, Live Screen Mirroring & Banking Safety)
- **Bundled Offline ML Kit OCR (`SmartOcrEngine.kt`):** Added `com.google.mlkit:text-recognition:16.0.1` bundled directly inside the APK (zero internet, zero Play Services download, zero external app). Recognizes text in photos/screenshots/receipts, renders scanned PDF pages via `PdfRenderer` for offline OCR, and exports OCR text as clean multi-page PDFs (`saveTextAsPdf`). `AiProviderRegistry` now marks `on_device_ocr` as **`READY_OFFLINE`**.
- **Full Google Drive, Dropbox & OneDrive OAuth 2.0 PKCE + REST Clients:** Built `CloudOAuthEngine.kt` (RFC 7636 PKCE + `S256`), `CloudAccountStore.kt` (Android Keystore AES-256-GCM encrypted Client IDs & tokens via `sealBytes`/`unsealBytes`), `CloudStorageClients.kt` (Google Drive API v3, Dropbox API v2, Microsoft OneDrive Graph v1.0: browse, download, upload, mkdir, delete, refresh token), `omnivault://oauth/callback` redirect handling in `MainActivity`, and interactive `CloudAccountsDialog.kt`. Dynamic `CloudProviderRegistry` flips providers to `READY` when configured.
- **Zero-Developer-Mode Live Screen Mirroring (`ScreenMirrorService.kt`):** Standard Android `MediaProjection` + `VirtualDisplay` + `ImageReader` streaming MJPEG live at `/mirror` & `/api/mirror` (plus `/api/mirror/frame` fallback) inside `LocalTvHttpServer.kt`, with `ScreenMirrorDialog.kt` QR code & FPS/quality sliders. **Zero Developer Mode, zero USB/Wi-Fi Debugging, zero Shizuku, 100% banking-safe.**
- **Banking-Safe Compatibility Guard (`BankingSafetyChecker.kt`) & Zero-Shizuku UX:** Redesigned `AccessScreen.kt` with a live check of Developer Options / USB Debugging / Wireless Debugging (1-tap button to open Dev Settings to turn them OFF for banking/UPI apps), native Android SAF folder picker (`ACTION_OPEN_DOCUMENT_TREE`), and Shizuku moved into a collapsed **Optional Advanced Mode** card.
- **UI Wiring & Tests:** Exposed **Live Mirror**, **Cloud Drives**, **ML Kit Photo/PDF OCR**, and **Save PDF** across `HomeScreen`, `MoreScreen`, `TvShareScreen`, `StudioAndExtrasTab`, `FilesScreen`, and `NetworkShareBrowserDialog`. Added `V7ZeroDebugProTest.kt` (6/6 passing) and updated `Phase8AiAutomationTest.kt` (**62/62 total unit tests passing**).

## v6.0.0 (2027-01-01) — Super Release (5 Flagship Feature Packs + Flagship UI)
- **Pack 1 — Complete Media & Audio Studio:** Foreground `AudioPlaybackService` (`MediaSession`, queue/playlist, Shuffle, Repeat, Sleep Timer, 5-band hardware `Equalizer`), `MediaStudioDialog`, `PhotoEditorDialog` (Rotate 90° L/R, Flip H/V, Crop ratios, 7 `ColorMatrix` filters, Brightness/Contrast, Save-As-Copy), pure-Kotlin `.srt`/`.vtt` `SubtitleParser`, plus **PiP mode & live subtitle overlay** in `VideoPlayerDialog`.
- **Pack 2 — Super File Power Pack:** `FolderDiffEngine` (optional SHA-256 compare + safe copy), read-only `SqliteInspector` (blocks mutating SQL + CSV export), `BatchConverter` (JPG/WEBP/PNG, CSV→JSON, TXT/MD→HTML, password generator), `PowerFileViewers` (`CodeEditorDialog` with Find & Replace / `.bak` / Print, `SqliteViewerDialog`, sandboxed `WebMarkupPreviewDialog`, `FolderDiffDialog`, `BatchConverterDialog`).
- **Pack 3 — Pro Android Utility Suite:** `SplitApkManager` (inspect/extract `.apks`/`.xapk`/`.apkm` + `PackageInstaller` session install), `SystemMonitorEngine` (live RAM, Heap, `TrafficStats` TX/RX, battery health/temp/voltage, hardware sensors), `ClipboardQuickTileService` (Quick Settings tile), and `ProUtilityHubTab` (Tools Tab 9).
- **Pack 4 — Next-Level Transfer & TV Experience:** `ResumableTransferEngine` (256 KB chunked `.ovpart`/`.ovmeta` resume + ETA + SHA-256 verification), `HotspotP2pHelper` (router-free `LocalOnlyHotspot` + Wi-Fi Join QR payload), and `TvSlideshowDialog` (auto-syncing photos via `TvServerService.pushLocalFileToTvBrowser`).
- **Pack 5 — Offline QR/Barcode, Digital PDF Text, Widget, Shortcuts & Sync Constraints:** `SmartOcrEngine` (offline `zxing-core` QR/Barcode image decoder + pure-Kotlin uncompressed/FlateDecode digital PDF text extractor), `OmniVaultWidgetProvider` home-screen widget, App Launcher Shortcuts (`shortcuts.xml`), and `requireCharging` / `requireWifiOnly` WorkManager constraints in `FolderSyncManager`.
- **Flagship UI & 5 Live Themes:** Added `OCEAN` (Ocean Midnight) & `EMERALD` (Cyber Emerald) themes, redesigned `HomeScreen` (gradient hero storage card, live Audio Studio mini-player bar, live RAM/Battery telemetry pills, Power Studio quick-launch grid), new **Tools → Studio** (Tab 10) & **Tools → Pro Monitor** (Tab 9), `FilesScreen` single-item actions + batch `Convert` chip, and `MainActivity` intent handling for widget/tile/shortcuts.
- **Tests:** Added `V6SuperReleaseTest.kt` (7/7 passing — **56/56 total unit tests passing, 0 failures, 0 errors**).

## v5.0.0 (2026-12-28) — Master Spec Phase 10: Production Release
- Completed all 10 phases of the OmniVault Explorer / File Manager Pro Master Build Specification.
- Added offline-first [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md), Google Play listing & Data Safety pack [`PLAY_LISTING.md`](PLAY_LISTING.md), and [`RELEASE_NOTES_v5.0.0.md`](RELEASE_NOTES_v5.0.0.md) (closed-testing, staged rollout, and production signing instructions).
- Added production R8/ProGuard keep rules in `app/proguard-rules.pro` (Shizuku, Room, Hilt, SMBJ, Commons-Net, JSch).
- Updated `PERMISSIONS.md` with `USE_BIOMETRIC` and Play policy references.
- Verified branding assets (`ic_launcher.xml` adaptive/monochrome safe-zone icon + `tv_banner.xml`), `49/49` passing unit tests, and tagged **`v5.0.0`**.

## v4.8.0-phase9-rc1 (2026-12-28) — Master Spec Phase 9: Polish & Optimization (Release Candidate)
- **Security Hardening:** Set `android:allowBackup="false"` and `android:fullBackupContent="false"` in `AndroidManifest.xml` to protect Keystore-bound encrypted prefs; published full `SECURITY_REVIEW.md`.
- **Hardened Crash Diagnostics (`CrashReportStore.kt`):** Scrubs sensitive parameters (`password=`, `token=`, `pin=`, `Bearer`), caps traces at 8 KB, keeps rolling 5-entry history, and surfaces Compatibility & Diagnostics summary in `DeviceInfoTab`.
- **Android Compatibility & Warning Cleanup:** Replaced deprecated Material icons with `AutoMirrored` variants across `FilesScreen`, `FileDialogs`, and `NetworkCastDialogs`; upgraded `WifiQrDialog` to Android 10+ `ConnectivityManager` `WifiInfo` with API 26–28 fallback; displayed active privilege badge inside `AppPowerDialog`; cleaned `NetworkDiscoveryManager` and `Phase4FileToolsTest` warnings.
- **Responsive & Accessibility Helpers (`ResponsiveLayout.kt`):** `COMPACT`/`MEDIUM`/`EXPANDED` breakpoints, adaptive 2/3/4 column math, `48dp` min touch target constant, and bounded I/O budget constants.
- Added 4 unit tests in `Phase9PolishTest.kt`.

## v4.7.0-phase8 (2026-12-28) — Master Spec Phase 8: AI & Automation
- Added pluggable AI provider interface & pure-Kotlin `LocalOfflineAiProvider` (`AiAssistantEngine.kt`): 100% offline extractive document summaries, grounded Q&A excerpts (never hallucinates), keyword-based `#tag` suggestions, and clean filename normalization.
- Added honest `AiProviderRegistry` status entries: On-Device Heuristic Assistant `READY_OFFLINE`; On-Device OCR `NOT_BUNDLED`; Cloud LLM `REQUIRES_API_KEY`; Self-Hosted Ollama `REQUIRES_ENDPOINT`.
- Added pure-Kotlin `NaturalLanguageSearch.kt` parser & matcher supporting media types, size constraints (`> 50MB`, `under 10mb`, `large`), date ranges (`today`, `last 7 days`, `older than 30 days`), folder hints (`in Download`), and keywords.
- Added `AutomationRulesEngine.kt` with **mandatory dry-run preview & explicit approval workflow**, preset templates, atomic `.ovtmp` copy/move, and WorkManager preview-only scheduler (never moves/deletes unattended).
- Added `AiAutomationTab.kt` wired into **Tools → AI & Auto** (Tab 8) and **More → AI & Automation** with 1-tap tag saving into Room.
- Added 6 unit tests in `Phase8AiAutomationTest.kt`.

## v4.6.0-phase7 (2026-12-28) — Master Spec Phase 7: Network & Cloud
- Upgraded `NetworkSharesStore` (`NetworkShareClient.kt`) to seal saved passwords with hardware-backed `AndroidKeystoreVault` AES-256-GCM (`encPassword`) and auto-migrate legacy plaintext entries.
- Replaced SFTP `StrictHostKeyChecking=no` with **TOFU SHA-256 host-key pinning** (`SshHostKeyVerifier.kt`); changed host keys are blocked with a MITM alert until the user explicitly resets the pin.
- Added full **WebDAV** client (`WebDavClient.kt`: `PROPFIND` Depth:1, `GET`, `PUT`, `MKCOL`, `DELETE`, Basic Auth, atomic `.ovtmp` downloads, pure-Kotlin namespace-agnostic XML parser & URL builder).
- Added `RemoteShareClient.testConnection(...)` measuring round-trip latency, item count, and SSH pin state.
- Added honest `CloudProviderRegistry` (`CloudProviderAdapter.kt`): **WebDAV** marked `READY`; **Google Drive / Dropbox / OneDrive** marked `REQUIRES_OAUTH_CONFIG` (no fake cloud connections).
- Upgraded `NetworkShareBrowserDialog.kt` with `WEBDAV` chip, HTTPS/TLS toggle, **Test Connection** buttons, SSH pin reset button, Keystore encryption badge, and Cloud Providers status card.
- Added 4 unit tests in `Phase7NetworkCloudTest.kt`.

## v4.5.0-phase6 (2026-12-28) — Master Spec Phase 6: Security & Backup
- Added pure-Kotlin `VaultCrypto.kt`: `OVAULT2` AES-256-GCM encryption (100k PBKDF2-HMAC-SHA256 iterations, atomic `.ovtmp` write), legacy `OVAULT1` compatibility, safe decrypt filename sanitization, salted PBKDF2 PIN hashing with constant-time `MessageDigest.isEqual` check, and failed-attempt rate limiter (30s after 5 failures, 120s after 8+).
- Added `AndroidKeystoreVault.kt` hardware-backed AES-256-GCM master key wrapper and `VaultSecurityStore.kt` managing PIN hash, biometric toggle, `FLAG_SECURE` screen privacy, auto-lock on leave, and lockout persistence.
- Added `androidx.biometric:biometric:1.1.0`, `USE_BIOMETRIC`, `FragmentActivity` host in `MainActivity.kt`, live `FLAG_SECURE` flag toggling, and `BiometricAuthHelper.kt` with honest sensor/enrollment diagnostics.
- Upgraded `EncryptedVaultTab` (`ToolsScreen.kt`) with full Lock Gate UI, cooldown timer, security toggles, Keystore status indicator, and permanent delete confirmation.
- Added pure-Kotlin `BackupManifestManager.kt`: SHA-256 backup manifest generation/parsing, integrity verification (verified/corrupted/missing/extra), and hash-verified safe restore with path-traversal protection.
- Upgraded `FolderSyncStore` & `SyncAndThemeTab` with atomic writes, automatic `.omnivault_backup_manifest.json` generation, **Verify SHA-256** integrity dialog, and **Restore** confirmation dialog.
- Added 6 unit tests in `Phase6SecurityBackupTest.kt`.

## v4.4.0-phase5 (2026-12-28) — Master Spec Phase 5: Storage Intelligence
- Upgraded Room `OmniVaultDatabase` to schema v3 (`exportSchema = true`) with non-destructive `MIGRATION_2_3` adding `storage_scan_history` and `StorageScanDao`.
- Added pure-Kotlin `StorageIntelligence.kt` engine: recursive binary-split Treemap layout calculator, prioritized cleanup recommendations (duplicates, old APKs, large files `>100 MB`, Downloads bloat, empty folders), scan-over-scan delta helpers, and RFC-4180 CSV + strict JSON report exporters.
- Extended `StorageAnalysis` & `StorageAnalyzer.kt` with top-level folder aggregation, empty folder preview list, reclaimable duplicate bytes, scan duration, and recommendations.
- Added interactive `StorageTreemapCard.kt` (Folders/Types toggle, tap-to-inspect size share, 1-tap Open Folder jump).
- Upgraded `StorageAnalyzerTab` (`ToolsScreen.kt`) & `StorageHubScreen.kt` with live `StatFs` overview + delta badge, large-file size filter chips, CSV/JSON export to `Download/OmniVault_Reports/`, and persistent Room Scan History.
- Added 6 unit tests in `Phase5StorageIntelTest.kt`.

## v4.3.0-phase4 (2026-12-28) — Master Spec Phase 4: File Tools Suite
- Added pure-Kotlin POSIX ustar TAR & GZIP engine (`TarGzipManager.kt`) with inspect, extract, `.tar.gz` creation, single-file `.gz` compression, Tar-Slip path-traversal protection, and entry/size bomb limits (`10,000` entries, `2 GB` cap).
- Added pure-Kotlin structured document parsers (`DocumentParsers.kt`): RFC-4180 CSV parser, JSON validator/pretty-printer/minifier, and Markdown block parser.
- Added native Android `PrintManager` helper (`PrintHelperUtils.kt`) for printing CSV, JSON, and Markdown documents directly.
- Added edge-to-edge viewers (`StructuredViewers.kt`): `TarGzipBrowserDialog`, `CsvViewerDialog`, `JsonViewerDialog` (with Save formatted output), and `MarkdownViewerDialog` (Preview/Raw toggle).
- Wired Phase 4 viewers, batch `TGZ` archive creation chip, and Room `RecentFiles` tracking into `FilesScreen.kt`.
- Added 7 unit tests in `Phase4FileToolsTest.kt`.

## v4.2.0-phase3 (2026-12-28) — Master Spec Phase 3: Advanced Explorer
- Upgraded Room `OmniVaultDatabase` to schema v2 (`exportSchema = true`) with non-destructive `MIGRATION_1_2` adding `collections` and `collection_items`, plus `FileTagDao` and `CollectionDao`.
- Added Hilt `ExplorerOrganizationRepository` managing Collections (references without moving originals), normalized Tags, Room Favorites, vault-excluded Recent opens, and Saved Searches.
- Added edge-to-edge `CollectionsAndTagsDialog` and batch-capable `AddToCollectionAndTagDialog`, wired into `FilesScreen.kt` (header icon, Save Search bookmark button, batch `Tag` chip, action sheet row, automatic Recent tracking) and `MoreScreen.kt`.
- Added 5 unit tests in `Phase3ExplorerOrgTest.kt`.

## v4.1.0-phase2 (2026-12-28) — Master Spec Phase 2: Core File Manager Engine
- Added Clean Architecture domain contracts: `StorageModels.kt` and `StorageProvider.kt` / `FileOperationRepository.kt` with explicit capability flags.
- Added `LocalStorageProvider`, `SafStorageProvider` (SD/USB/SAF trees), and read-only `MediaStoreProvider` (Images, Video, Audio).
- Implemented shared streaming `FileOperationEngine` (64 KB buffered I/O, directory self-copy guard, free-space check, `REPLACE`/`SKIP`/`KEEP_BOTH` conflict policies, SHA-256 verification, safe move, cancellation, partial-success reporting, and Room `OperationHistory` persistence) bound via Hilt `AppModule`.
- Added `FileConflictDialog` and edge-to-edge `OperationQueueSheetDialog` and wired local Paste copy/move inside `FilesScreen.kt` (preserving Shizuku `Android/data` fallback).
- Added 6 new unit tests in `Phase2FileEngineTest.kt`.

## v4.0.0-phase1 (2026-12-28) — Master Spec Phase 1: Foundation
- Added Gradle version catalog (`gradle/libs.versions.toml`) with Kotlin 1.9.24, AGP 8.5.2, KSP, Hilt 2.51.1, Room 2.6.1, DataStore 1.1.1, Navigation Compose 2.7.7, Coil 2.6.0, and JUnit 4.13.2.
- Enabled `@HiltAndroidApp`, `@AndroidEntryPoint`, and Hilt `AppModule` providing `OmniVaultDatabase` and DAOs.
- Added Room metadata database (`RecentFileEntity`, `FavoriteEntity`, `BookmarkEntity`, `FileTagEntity`, `OperationHistoryEntity`, `SavedSearchEntity`) with `exportSchema = true`.
- Added DataStore `PreferencesDataStore` for theme, TV mode, onboarding state, hidden default, and Home dashboard card configuration.
- Added `PermissionStatusManager` with honest API-level status evaluation and limited-access fallbacks.
- Implemented Phase 1 app shell: `ModalNavigationDrawer`, Navigation Compose `NavHost`, 5-tab bottom bar (`Home`, `Files`, `Transfer`, `Storage`, `More`), `OnboardingScreen`, `HomeScreen` + `HomeViewModel`, `StorageHubScreen`, `MoreScreen`, and `SettingsScreen`.
- Added Phase 1 JUnit unit tests (`Phase1FoundationTest.kt`) and required docs (`FEATURE_STATUS.md`, `ARCHITECTURE.md`, `PERMISSIONS.md`, `SECURITY.md`, `TESTING.md`, `CHANGELOG.md`).
- Preserved all existing OmniVault Explorer v3.6.0 capabilities.

## v3.6.0 — LocalSend v2, Embedded FTP Server (2121), Network Hub
- Added `LocalSendClient` (port 53317), `LocalFtpServer` (port 2121), `NetworkHubTab` (LAN `/24` scanner, Wake-on-LAN, Clipboard History), `/d` two-way transfer page with live server self-test, and SMB/FTP clarity banner.

## v3.5.0 — Edge-to-Edge Fixes, `/d` TV Link, Utilities Tab
- Fixed full-screen dialog inset clipping (`systemBarsPadding` + `imePadding`), added `/d` download shelf, searchable 14-section guide, Image Compressor, Auto-Organize Folder, Notes→PDF, LAN Speed Test, Base64/URL/Hash, and Text Diff.

## v3.4.0 — SMB/FTP/SFTP, OmniDrop, Wi-Fi QR, Dual-Pane, PDF/ZIP, TV Leanback, Themes, Sync
- Added `smbj`/`commons-net`/`jsch` network client, OmniDrop LAN transfer, Wi-Fi Join QR, Dual-Pane split view, `PdfRenderer` PDF viewer, `ZipFile` archive browser, Android TV Leanback UI, live 3-theme switcher, and WorkManager folder sync.

## v3.3.0 — Adaptive Icon, Smart Library, Global Search, Server Telemetry
## v3.2.0 — Router Detection, AP Isolation Detector, AES-256 Vault, Auto-Play Push
## v3.1.0 — Direct Google Cast V2 (8009), Hardened `Android/data` Delete
## v3.0.0 — Crash-Safe Video/Audio Player, Discovery, Root/System APK Manager
