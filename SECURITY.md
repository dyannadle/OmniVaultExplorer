# Security & Privacy Design

## Offline-First & Zero Telemetry
- Core local file browsing, search, archive viewing, previews, image compression, PDF export, and text tools operate entirely offline.
- Zero analytics SDKs, zero ad SDKs, and zero telemetry collection.

## Data Storage Boundaries
- **Room (`omnivault_metadata.db`):** Stores metadata only (recent file references, favorites, bookmarks, tags, operation history, saved searches). Never stores file contents, plaintext passwords, OAuth tokens, or encryption keys.
- **DataStore (`omnivault_preferences`):** Stores non-sensitive UI preferences (theme mode, TV mode, onboarding completed flag, dashboard card visibility).
- **Private Vault (`.ovault`):** Uses authenticated **AES-256-GCM** encryption with **PBKDF2-HMAC-SHA256** (`OVAULT2`: 100k iterations, atomic `.ovtmp` write; legacy `OVAULT1`: 65k iterations remains decryptable) via `tools/VaultCrypto.kt` & `tools/FileVaultManager.kt`. Output filenames are sanitized to block path traversal. Vault files are excluded from Home dashboard recent file listings.
- **Vault Lock, Keystore & Screen Privacy (Phase 6):** Optional PIN is stored only as a salted **PBKDF2-HMAC-SHA256** hash wrapped by **Android Keystore AES-256-GCM** (`AndroidKeystoreVault.kt`) when available. Verification uses constant-time comparison (`MessageDigest.isEqual`) with failed-attempt rate limiting (30s after 5 failures, 120s after 8+). Supports `BiometricPrompt` (`BiometricAuthHelper.kt`), **Auto-Lock on Tab Leave**, and app-wide **`FLAG_SECURE`** screenshot/screen-recording blocking.
- **Backup Integrity (Phase 6):** Scheduled and manual backups write `.omnivault_backup_manifest.json` with SHA-256 digests (`BackupManifestManager.kt`), atomic `.ovtmp` writes, integrity verification, and hash-checked restore with path-traversal protection.

## Network & Transfer Safety
- **Path Traversal Protection:** Embedded HTTP server (`LocalTvHttpServer`), FTP server (`LocalFtpServer`), ZIP extractor (`ArchiveManager`), TAR/GZIP extractor (`TarGzipManager`), Vault decrypt (`VaultCrypto`), and Backup restore (`BackupManifestManager`) validate canonical paths to prevent `../` escape.
- **No Unauthenticated Open File Server by Default:** Both HTTP TV Server and FTP Server only start on explicit user action. Optional 4-digit PIN protects HTTP dashboard/file browsing.
- **Credential Protection (Phase 7):** Saved SMB/FTP/SFTP/WebDAV passwords are sealed with hardware-backed **Android Keystore AES-256-GCM** (`encPassword`), automatically migrating and removing legacy plaintext passwords on load.
- **SSH Host-Key Verification (Phase 7):** SFTP replaces `StrictHostKeyChecking=no` with **TOFU (Trust-On-First-Use) SHA-256 host-key pinning** (`SshHostKeyVerifier.kt`). Changed keys are rejected with a MITM warning until the user explicitly resets the pin.
- **Current Honest Limitation:** Embedded HTTP (`/d`) and LocalSend client support LAN plain HTTP / self-signed TLS on trusted local Wi-Fi. Proprietary OAuth cloud providers (Google Drive / Dropbox / OneDrive) expose adapter contracts only until OAuth Client IDs are configured.

## Destructive Actions
- Filesystem deletes, vault deletes, backup restores, and root/system APK actions show explicit confirmation dialogs and report per-file failures honestly.
- Recycle Bin recovery only applies to items moved into OmniVault's managed bin.
- Flash storage secure erasure is **not** claimed.
