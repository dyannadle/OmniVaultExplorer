# Architecture

## Pattern
Clean Architecture + MVVM inside a single practical `:app` Gradle module with clear package boundaries (avoiding dozens of empty placeholder modules while establishing strict layers):

```text
app/src/main/java/com/omnivault/explorer/
├── OmniVaultApp.kt            # @HiltAndroidApp + legacy service bootstrap
├── MainActivity.kt            # @AndroidEntryPoint + NavHost + ModalNavigationDrawer + 5-tab bar
├── di/                        # Hilt SingletonComponent bindings (AppModule)
├── core/
│   ├── database/              # Room DB, Entities, DAOs (app metadata only)
│   ├── datastore/             # DataStore Preferences (theme, onboarding, dashboard toggles)
│   ├── permissions/           # PermissionStatusManager (honest API-level status checks)
│   ├── navigation/            # AppRoutes & PrimaryNavTab
│   ├── ...                    # Existing FileUtils, StorageRepository, Models, Bookmarks, Recovery
├── feature/
│   ├── onboarding/            # Permission explanation & limited-access intro
│   ├── home/                  # HomeScreen + @HiltViewModel HomeViewModel
│   ├── storage/               # StorageHubScreen (Recovery + Analyzer)
│   ├── more/                  # MoreScreen hub
│   └── settings/              # SettingsScreen + @HiltViewModel SettingsViewModel
├── network/                   # Cast V2, DLNA, LocalSend v2, OmniDrop, SMB/FTP/SFTP, LAN Tools
├── server/                    # Embedded HTTP/1.1 TV server, FTP server (2121), LinkBridge
├── shizuku/                   # Shizuku AIDL IPC user service
├── tools/                     # APK Manager, Archive, Vault, Analyzer, FolderSync, PowerUtilities
└── ui/
    ├── theme/                 # Reactive Slate Dark / AMOLED Black / Light Material You
    ├── components/            # Shared dialogs, players, guides, dual-pane, PDF, ZIP, Hub
    └── screens/               # Preserved Explorer, TV Share, Tools, Access, Recovery, TV Leanback
```

## Dependency Flow
```text
Compose Screen → ViewModel (StateFlow) → Repository / Manager → Room / DataStore / Storage / Network
```

## Key Design Decisions
- **Version Catalog:** All plugin and library versions live in `gradle/libs.versions.toml`.
- **Single-Activity Navigation Compose:** `MainActivity` hosts `ModalNavigationDrawer` + 5-tab bottom bar (`Home`, `Files`, `Transfer`, `Storage`, `More`) plus `onboarding`, `tools`, `access`, and `settings` routes.
- **Compatibility (`minSdk 26`):** Retained `minSdk = 26` (specification target is API 28+) so older Android 8.1/9 TVs and phones keep working while targeting `compileSdk/targetSdk = 35`.
- **Preservation Strategy:** All working OmniVault Explorer v3.6.0 features remain live and untouched during Phase 1 migration, and will be refactored behind `StorageProvider` / `FileOperationRepository` interfaces incrementally in Phases 2–7.
