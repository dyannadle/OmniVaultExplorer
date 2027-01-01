# Feature Status

Honest status tracker for **OmniVault Explorer / File Manager Pro** aligned with `File_Manager_Pro_Master_Build_Specification.md`.

Legend: `planned` | `in progress` | `implemented` | `tested` | `blocked`

## Phase 1 — Foundation (Current Milestone)
| Feature | Status | Key Files | Notes |
|---|---|---|---|
| Version Catalog (`libs.versions.toml`) | implemented | `gradle/libs.versions.toml` | AGP 8.5.2, Kotlin 1.9.24, KSP, Hilt, Room, DataStore, Nav |
| Hilt DI Setup | implemented | `OmniVaultApp.kt`, `di/AppModule.kt` | `@HiltAndroidApp`, `@AndroidEntryPoint`, Room & DAO providers |
| Room Metadata Database | implemented | `core/database/*.kt` | RecentFiles, Favorites, Bookmarks, FileTags, OperationHistory, SavedSearches (no secrets) |
| DataStore Preferences | implemented | `core/datastore/PreferencesDataStore.kt` | Theme, TV Mode, Onboarding, Home dashboard toggles, Hidden default |
| Theme System (Light You / Dark / AMOLED) | implemented | `ui/theme/Theme.kt`, `feature/settings/SettingsScreen.kt` | Reactive live switching across all screens |
| App Shell (NavHost + Drawer + 5-Tab Bar) | implemented | `MainActivity.kt`, `core/navigation/AppRoutes.kt` | Home, Files, Transfer, Storage, More |
| Onboarding & Permission Transparency | implemented | `feature/onboarding/OnboardingScreen.kt`, `core/permissions/PermissionStatusManager.kt` | Honest states, offline limited-mode fallback |
| Home Dashboard | implemented | `feature/home/HomeScreen.kt`, `HomeViewModel.kt` | Live StatFs storage, categories, recents (vault excluded), favorites, active servers |
| Phase 1 Unit Tests | tested | `app/src/test/.../Phase1FoundationTest.kt` | Verified passing via `gradle testDebugUnitTest` |

## Existing Working Features Preserved from v3.6.0 (Pending Refactor into Clean Architecture Phases 2–8)
| Feature | Status | Phase | Notes |
|---|---|---|---|
| Local & Hidden Storage Explorer + Multi-Tab | implemented | Phase 2/3 | `ui/screens/FilesScreen.kt`, `core/StorageRepository.kt` |
| `Android/data` & `Android/obb` via Shizuku | implemented | Phase 2 | Requires Wireless Debugging + Shizuku; some OEM ROMs block `unlink()` |
| Dual-Pane Split View | implemented | Phase 3 | `ui/components/DualPaneBrowserDialog.kt` |
| Image / Video / Audio / PDF / ZIP / Text / Hex Viewers | implemented | Phase 4 | Native `PdfRenderer`, `ZipFile`, crash-safe HTTP 206 player |
| Image Compressor & Auto-Organize Folder | implemented | Phase 4 | `tools/PowerUtilities.kt` |
| Storage Analyzer, Duplicates, Empty Folders, Recovery | implemented | Phase 5 | `tools/StorageAnalyzer.kt`, `ui/screens/RecoveryScreen.kt` |
| AES-256-GCM Encrypted Vault (`.ovault`) | implemented | Phase 6 | `tools/FileVaultManager.kt` (Keystore + BiometricPrompt planned in Phase 6) |
| Scheduled Folder Backup / Sync (WorkManager) | implemented | Phase 6 | `tools/FolderSyncManager.kt` (manifest + verification planned in Phase 6) |
| SMB2/3, FTP, SFTP Client & Phone FTP Server (2121) | implemented | Phase 7 | `network/clients/NetworkShareClient.kt`, `server/LocalFtpServer.kt` |
| OmniDrop LAN Transfer, `/d` TV Link, LocalSend v2, Cast V2/DLNA | implemented | Phase 7 | `network/LanDropManager.kt`, `network/LocalSendClient.kt`, `network/GoogleCastClient.kt` |
| Root / System APK Manager & Shell Console | implemented | Phase 4 | `tools/ApkManager.kt`, `ui/screens/ToolsScreen.kt` |
| Network Hub (LAN Scanner, WoL, Clipboard History) | implemented | Phase 7 | `ui/components/NetworkHubTab.kt` |
| Dedicated Android TV Leanback UI Mode | implemented | Phase 9 | `ui/screens/TvLeanbackScreen.kt`, `res/drawable/tv_banner.xml` |

## Phase 2 — Core File Manager Engine (Current Milestone)
| Feature | Status | Key Files | Notes |
|---|---|---|---|
| `StorageProvider` & `FileOperationRepository` Interfaces | implemented | `domain/model/StorageModels.kt`, `domain/repository/StorageProvider.kt` | Explicit capability flags & sealed `StorageResult` |
| `LocalStorageProvider`, `SafStorageProvider`, `MediaStoreProvider` | implemented | `data/providers/*.kt` | Real `File`, `DocumentFile`/SAF, and `MediaStore` adapters |
| Streaming `FileOperationEngine` (64 KB buffer) | implemented | `data/repositories/FileOperationEngine.kt` | Copy/move/delete, self-copy guard, free-space check, SHA-256 verification, partial-success reporting, cancellation |
| Conflict Policy Dialog & Operation Queue Sheet | implemented | `ui/components/FileOperationDialogs.kt`, `ui/screens/FilesScreen.kt` | Keep Both / Replace / Skip / Cancel + live Room `OperationHistory` |
| Phase 2 Unit Tests | tested | `app/src/test/.../Phase2FileEngineTest.kt` | Verified 6/6 passing via `gradle testDebugUnitTest` |

## Phase 3 — Advanced Explorer (Current Milestone)
| Feature | Status | Key Files | Notes |
|---|---|---|---|
| Room Schema v2 + `MIGRATION_1_2` | implemented | `core/database/*.kt`, `app/schemas/.../2.json` | Non-destructive migration adding `collections` & `collection_items` |
| `ExplorerOrganizationRepository` | implemented | `data/repositories/ExplorerOrganizationRepository.kt` | Collections, Tags, Favorites, vault-excluded Recents, Saved Searches |
| Collections, Tags, Favs & Saved Searches UI | implemented | `ui/components/OrganizationDialogs.kt` | Edge-to-edge hub + batch-capable `AddToCollectionAndTagDialog` |
| Explorer & More Wiring | implemented | `FilesScreen.kt`, `MoreScreen.kt` | Header hub icon, batch `Tag`, Save Search button, auto Recent tracking |
| Phase 3 Unit Tests | tested | `app/src/test/.../Phase3ExplorerOrgTest.kt` | Verified 5/5 passing via `gradle testDebugUnitTest` |

## Phase 4 — File Tools Suite (Current Milestone)
| Feature | Status | Key Files | Notes |
|---|---|---|---|
| Pure-Kotlin TAR / TAR.GZ / TGZ / GZIP Engine | implemented | `tools/TarGzipManager.kt` | POSIX ustar inspect/extract/create, Tar-Slip protection, 10k-entry & 2 GB bomb limits |
| Structured Document Parsers | implemented | `tools/DocumentParsers.kt` | Pure-Kotlin RFC-4180 CSV parser, JSON validator/formatter/minifier, Markdown block parser |
| Edge-to-Edge Structured Viewers & Batch `TGZ` | implemented | `ui/components/StructuredViewers.kt`, `ui/screens/FilesScreen.kt` | `TarGzipBrowserDialog`, `CsvViewerDialog`, `JsonViewerDialog`, `MarkdownViewerDialog`, Recent tracking |
| Android Print Integration | implemented | `tools/PrintHelperUtils.kt` | Native `PrintManager` printing from CSV, JSON, and Markdown viewers |
| Phase 4 Unit Tests | tested | `app/src/test/.../Phase4FileToolsTest.kt` | Verified 7/7 passing (23/23 total) via `gradle testDebugUnitTest` |

## Phase 5 — Storage Intelligence (Current Milestone)
| Feature | Status | Key Files | Notes |
|---|---|---|---|
| Pure-Kotlin Storage Intelligence Engine | implemented | `tools/StorageIntelligence.kt`, `tools/StorageAnalyzer.kt` | Folder breakdown, empty folder list, cleanup recommendations, delta calc, CSV/JSON exports |
| Interactive Visual Storage Treemap | implemented | `ui/components/StorageTreemapCard.kt` | Binary-split layout, Folders/Types toggle, tap-to-inspect & jump to folder |
| Upgraded Storage Intelligence Hub | implemented | `ui/screens/ToolsScreen.kt`, `feature/storage/StorageHubScreen.kt` | Device `StatFs` overview, large-file filter chips (`>10/50/100 MB`), CSV/JSON export to `Download/OmniVault_Reports/` |
| Room Schema v3 + `MIGRATION_2_3` | implemented | `core/database/*.kt`, `app/schemas/.../3.json` | Non-destructive migration adding `storage_scan_history` & `StorageScanDao` |
| Phase 5 Unit Tests | tested | `app/src/test/.../Phase5StorageIntelTest.kt` | Verified 6/6 passing (29/29 total) via `gradle testDebugUnitTest` |

## Phase 6 — Security & Backup (Current Milestone)
| Feature | Status | Key Files | Notes |
|---|---|---|---|
| Hardened Vault Crypto (`OVAULT2` + `OVAULT1`) | implemented | `tools/VaultCrypto.kt`, `tools/FileVaultManager.kt` | 100k PBKDF2, atomic `.ovtmp` write, path sanitization, salted PIN hash + constant-time verify, rate limiter |
| Android Keystore Master Key Wrapper | implemented | `tools/AndroidKeystoreVault.kt`, `tools/VaultSecurityStore.kt` | Wraps Vault PIN hash with hardware-backed AES-256-GCM when available |
| `BiometricPrompt` & `FLAG_SECURE` Lock Gate | implemented | `tools/BiometricAuthHelper.kt`, `MainActivity.kt`, `ToolsScreen.kt` | `FragmentActivity` host, biometric availability diagnostics, auto-lock on leave, delete confirmation |
| SHA-256 Backup Manifests, Verify & Restore | implemented | `tools/BackupManifestManager.kt`, `tools/FolderSyncManager.kt` | Atomic backups, `.omnivault_backup_manifest.json`, integrity checker, hash-verified safe restore |
| Phase 6 Unit Tests | tested | `app/src/test/.../Phase6SecurityBackupTest.kt` | Verified 6/6 passing (35/35 total) via `gradle testDebugUnitTest` |

## Phase 7 — Network & Cloud (Current Milestone)
| Feature | Status | Key Files | Notes |
|---|---|---|---|
| Keystore-Encrypted Share Credentials | implemented | `network/clients/NetworkShareClient.kt` | AES-256-GCM `encPassword` via `AndroidKeystoreVault` + automatic legacy plaintext migration |
| SFTP TOFU SHA-256 Host-Key Pinning | implemented | `network/clients/SshHostKeyVerifier.kt`, `NetworkShareClient.kt` | Replaces `StrictHostKeyChecking=no`; rejects changed keys until user resets pin |
| WebDAV Client (HTTPS/HTTP) | implemented | `network/clients/WebDavClient.kt` | `PROPFIND`, `GET`, `PUT`, `MKCOL`, `DELETE`, Basic Auth, pure-Kotlin XML parser |
| Connection Tester & Updated Share UI | implemented | `ui/components/NetworkShareBrowserDialog.kt` | Latency test, SSH pin reset, TLS toggle, credential encryption badge |
| Cloud Provider Adapter Contracts | implemented | `network/clients/CloudProviderAdapter.kt` | WebDAV `READY`; Google Drive / Dropbox / OneDrive honestly marked `REQUIRES_OAUTH_CONFIG` |
| Phase 7 Unit Tests | tested | `app/src/test/.../Phase7NetworkCloudTest.kt` | Verified 4/4 passing (39/39 total) via `gradle testDebugUnitTest` |

## Phase 8 — AI & Automation (Current Milestone)
| Feature | Status | Key Files | Notes |
|---|---|---|---|
| Pluggable AI Provider Interface & Offline Assistant | implemented | `tools/AiAssistantEngine.kt` | Extractive summaries, grounded Q&A excerpts, tag/name suggestions; honest OCR/cloud/Ollama status |
| Natural-Language Local Search Parser & Executor | implemented | `tools/NaturalLanguageSearch.kt` | Parses types, size comparisons, date ranges, folder hints & keywords 100% offline |
| Approval-First Automation Rules & Scheduler | implemented | `tools/AutomationRulesEngine.kt`, `OmniVaultApp.kt` | Dry-run preview + explicit approval dialog; WorkManager checks only refresh pending counts |
| AI & Automation UI Hub | implemented | `ui/components/AiAutomationTab.kt`, `ToolsScreen.kt`, `MoreScreen.kt` | Smart Search, Doc AI & Tags (Room integration), Automation Builder + presets |
| Phase 8 Unit Tests | tested | `app/src/test/.../Phase8AiAutomationTest.kt` | Verified 6/6 passing (45/45 total) via `gradle testDebugUnitTest` |

## Phase 9 — Polish & Optimization (Current Milestone — Release Candidate)
| Feature | Status | Key Files | Notes |
|---|---|---|---|
| Warning & Deprecation Cleanup | implemented | `FilesScreen.kt`, `FileDialogs.kt`, `NetworkCastDialogs.kt`, `WifiQrDialog.kt`, `ToolsScreen.kt`, `NetworkDiscoveryManager.kt` | AutoMirrored icons, modern `ConnectivityManager` SSID lookup, `AppPowerDialog` privilege badge |
| Hardened Rolling Crash Handler | implemented | `core/CrashReportStore.kt`, `OmniVaultApp.kt`, `ToolsScreen.kt` | Secret redaction (`password=`, `token=`, `pin=`, `Bearer`), 8 KB cap, latest 5 entries |
| Cloud Auto-Backup Disabled (`allowBackup=false`) | implemented | `AndroidManifest.xml`, `SECURITY_REVIEW.md` | Prevents off-device backup of Keystore-bound encrypted prefs |
| Responsive & Accessibility Constants | implemented | `core/ResponsiveLayout.kt` | `COMPACT`/`MEDIUM`/`EXPANDED` breakpoints, 2/3/4 columns, `48dp` min touch target |
| Security & Performance Audit Doc | implemented | `SECURITY_REVIEW.md` | Complete audit table, bounded I/O review, honest limitations |
| Phase 9 Unit Tests | tested | `app/src/test/.../Phase9PolishTest.kt` | Verified 4/4 passing (49/49 total) via `gradle testDebugUnitTest` |

## Phase 10 — Release (`v5.0.0`, `versionCode 19`)
| Feature | Status | Key Files | Notes |
|---|---|---|---|
| Branding, Adaptive Icon & TV Banner | verified | `res/mipmap-anydpi-v26/ic_launcher.xml`, `res/drawable/tv_banner.xml` | 66dp safe-zone adaptive + monochrome icon & Android TV Leanback banner |
| Privacy Policy & Play Store Listing Pack | implemented | `PRIVACY_POLICY.md`, `PLAY_LISTING.md`, `PERMISSIONS.md` | Data Safety answers, Play permission declarations, screenshot plan |
| Production R8/ProGuard Rules | implemented | `app/proguard-rules.pro` | Keep rules for Shizuku, Room, Hilt, SMBJ, Commons-Net, JSch |
| Release Notes, Closed Testing & Rollout Plan | implemented | `RELEASE_NOTES_v5.0.0.md`, `CHANGELOG.md`, `README.md` | 10%→25%→50%→100% staged rollout + production keystore signing instructions |
| Full Automated Test Suite | tested | `app/src/test/.../Phase1..9*.kt` | 49/49 passing via `gradle testDebugUnitTest` |

## `v6.0.0` Super Release (`versionCode 20`)
| Feature | Status | Key Files | Notes |
|---|---|---|---|
| Media & Audio Studio + PiP + Subtitles | implemented & tested | `media/AudioPlaybackService.kt`, `media/SubtitleParser.kt`, `ui/components/MediaStudioDialog.kt`, `PhotoEditorDialog.kt`, `FileDialogs.kt` | Foreground `MediaSession`, 5-band EQ, queue, sleep timer, 7-filter Photo Editor, PiP + `.srt`/`.vtt` overlay |
| Power File Pack (Diff, SQLite, Code, Web, Convert) | implemented & tested | `tools/FolderDiffEngine.kt`, `SqliteInspector.kt`, `BatchConverter.kt`, `ui/components/PowerFileViewers.kt` | SHA-256 diff, read-only SQLite, Find/Replace code editor, sandboxed HTML/SVG preview, batch conversion |
| Pro Android Suite (Split-APK, Monitor, QS Tile) | implemented | `tools/SplitApkManager.kt`, `SystemMonitorEngine.kt`, `service/ClipboardQuickTileService.kt`, `ui/components/ProUtilityHubTab.kt` | `.apks`/`.xapk` inspect/extract/install, live RAM/Heap/Net/Sensors/Battery, Quick Settings tile |
| Resumable Transfer, Hotspot P2P & TV Slideshow | implemented & tested | `network/ResumableTransferEngine.kt`, `HotspotP2pHelper.kt`, `ui/components/TvSlideshowDialog.kt` | `.ovpart`/`.ovmeta` resume + SHA-256, `LocalOnlyHotspot` Wi-Fi QR, TV photo slideshow |
| Offline QR/Barcode, Digital PDF Text, Widget & Shortcuts | implemented & tested | `tools/SmartOcrEngine.kt`, `widget/OmniVaultWidgetProvider.kt`, `res/xml/shortcuts.xml`, `FolderSyncManager.kt` | ZXing image decoder, literal/FlateDecode PDF text, home-screen widget, shortcuts, charging/Wi-Fi sync constraints |
| Flagship UI & 5 Live Themes | implemented | `HomeScreen.kt`, `ToolsScreen.kt`, `StudioAndExtrasTab.kt`, `FilesScreen.kt`, `MoreScreen.kt`, `Theme.kt` | Hero gradient card, mini-player bar, Ocean Midnight & Cyber Emerald themes, Tabs 9 & 10 |
| `V6SuperReleaseTest` | tested | `app/src/test/.../V6SuperReleaseTest.kt` | Verified 7/7 passing (**56/56 total** via `gradle testDebugUnitTest`) |

## `v7.0.0` Zero-Debug Pro Edition (`versionCode 21`)
| Feature | Status | Key Files | Notes |
|---|---|---|---|
| Bundled Offline ML Kit OCR (Photos + Scanned PDFs + Save PDF) | implemented & tested | `tools/SmartOcrEngine.kt`, `tools/AiAssistantEngine.kt`, `FilesScreen.kt`, `StudioAndExtrasTab.kt` | `text-recognition:16.0.1` bundled inside APK (`READY_OFFLINE`), zero external apps |
| Google Drive v3, Dropbox v2 & OneDrive Graph v1.0 Clients | implemented & tested | `network/clients/CloudOAuthEngine.kt`, `CloudAccountStore.kt`, `CloudStorageClients.kt`, `ui/components/CloudAccountsDialog.kt` | Full PKCE OAuth 2.0 + Keystore-encrypted tokens; user supplies own free Client ID / App Key |
| Zero-Dev-Mode Live Screen Mirroring (`MediaProjection`) | implemented & tested | `service/ScreenMirrorService.kt`, `server/LocalTvHttpServer.kt`, `ui/components/ScreenMirrorDialog.kt` | MJPEG `/mirror` & `/api/mirror` stream — zero Dev Mode, zero debugging, banking-safe |
| Banking-Safe Guard & Zero-Shizuku UX | implemented & tested | `core/BankingSafetyChecker.kt`, `ui/screens/AccessScreen.kt`, `TvShareScreen.kt` | Detects Dev Mode/USB/Wi-Fi debugging, native SAF picker, Shizuku collapsed as optional |
| `V7ZeroDebugProTest` | tested | `app/src/test/.../V7ZeroDebugProTest.kt` | Verified 6/6 passing (**62/62 total** via `gradle testDebugUnitTest`) |

## Honest Deferred / External Items
- **OAuth Client IDs for Google Drive / Dropbox / OneDrive** (full clients are built in; user must register & paste their own free Client ID / App Key inside Cloud Drives — no private secrets are bundled in open builds)
- **Global `Android/data` & silent system-APK removal** (strictly blocked by Android 11–15+ OS sandbox unless user opts into Root or Shizuku)
- **Production Play Upload Keystore** (must be generated locally outside Git; VM APK uses shared debug cert for seamless in-place updates)
