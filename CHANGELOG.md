# Changelog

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
