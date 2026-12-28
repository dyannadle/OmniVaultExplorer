# Security & Performance Review — Phase 9 Release Candidate (`v4.8.0-phase9-rc1`)

## 1. Security Review Checklist
| Area | Status | Notes |
|---|---|---|
| Vault File Encryption (`OVAULT2`) | PASS | AES-256-GCM + PBKDF2-HMAC-SHA256 (100k iterations), atomic `.ovtmp` writes, legacy `OVAULT1` decrypt supported |
| Vault PIN & Lockout | PASS | Salted PBKDF2 hash wrapped via `AndroidKeystoreVault`, constant-time `MessageDigest.isEqual`, cooldown 30s (@5 fails) / 120s (@8+) |
| Biometric Gate & Screen Privacy | PASS | `FragmentActivity` + `BiometricPrompt`, auto-lock on tab leave, app-wide `FLAG_SECURE` toggle |
| Cloud Auto-Backup | FIXED (Phase 9) | `android:allowBackup="false"` and `android:fullBackupContent="false"` set in `AndroidManifest.xml` so Keystore-bound encrypted prefs are not backed up off-device |
| Share Credentials | PASS | SMB / FTP / SFTP / WebDAV passwords sealed via Android Keystore AES-256-GCM with automatic legacy plaintext migration |
| SFTP Host-Key Verification | PASS | TOFU SHA-256 pinning (`SshHostKeyVerifier.kt`); rejects changed host keys with MITM warning |
| Path Traversal Guards | PASS | Canonical-path validation in `ArchiveManager`, `TarGzipManager`, `VaultCrypto`, `BackupManifestManager`, `LocalStorageProvider`, `LocalTvHttpServer`, and `LocalFtpServer` |
| Backup Integrity | PASS | `.omnivault_backup_manifest.json` SHA-256 manifests, atomic copies, hash-verified restore |
| Crash Log Hygiene | FIXED (Phase 9) | `CrashReportStore` scrubs `password=`, `token=`, `pin=`, `secret=`, `apikey=`, and `Authorization:` values before saving, caps traces at 8 KB, keeps latest 5 entries |
| Cleartext LAN Traffic (`usesCleartextTraffic=true`) | JUSTIFIED | Required for local Wi-Fi TV HTTP server (`http://<ip>:8080/d`), DLNA/UPnP discovery, LocalSend LAN, and optional local HTTP WebDAV/FTP. Servers only run on explicit user action |
| Telemetry & Ads | PASS | Zero analytics SDKs, zero ad SDKs, zero remote phone-home calls |

## 2. Performance, Memory & Battery Review
- **Bounded Streaming I/O:** File copy/move (`FileOperationEngine`), Vault crypto (`VaultCrypto`), TAR/GZIP (`TarGzipManager`), and WebDAV transfers use fixed **64 KB buffers** to prevent OOM on multi-GB videos.
- **Bounded Storage Scans:** `StorageAnalyzer` and `NaturalLanguageSearch` cap directory traversal at `12,000` dirs / `40,000` files (`200` search matches) and skip `Android/data`, `Android/obb`, and `.omnivault_trash`.
- **Battery-Friendly Scheduling:** `FolderSyncWorker` and `AutomationPreviewWorker` use Android `WorkManager` periodic jobs (min 1h interval, never tight polling loops). Automation background checks only refresh dry-run counts and never mutate files unattended.

## 3. Compatibility & Accessibility
- **SDK Range:** `minSdk = 26` (Android 8.0) through `targetSdk = 35` (Android 15), with runtime `Build.VERSION.SDK_INT` checks for Scoped Storage (`API 30+`), Material You dynamic color (`API 31+`), `NEARBY_WIFI_DEVICES` (`API 33+`), and modern `ConnectivityManager` `WifiInfo` (`API 29+`).
- **Deprecated APIs Cleaned:** Replaced deprecated `Icons.Default.{Article,OpenInNew,VolumeOff,VolumeUp,VolumeDown}` with `Icons.AutoMirrored.Filled.*` across explorer, video player, and cast controls.
- **Responsive Helper:** Added `ResponsiveLayout.kt` (`COMPACT` / `MEDIUM` / `EXPANDED`, 2/3/4 columns, minimum `48dp` touch target guideline).

## 4. Honest Remaining Limitations (Pre-Phase 10 Release)
- Google Drive / Dropbox / OneDrive OAuth adapters require registered OAuth Client IDs before live sign-in.
- On-device ML Kit OCR is intentionally not bundled (saves ~15 MB + Play Services dependency).
- Background audio `MediaSession` service remains deferred.
- Current APK is signed with the shared debug keystore for seamless in-place updates; **Phase 10** covers production release keystore signing & Play Store listing assets.
