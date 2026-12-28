# Security & Privacy Design

## Offline-First & Zero Telemetry
- Core local file browsing, search, archive viewing, previews, image compression, PDF export, and text tools operate entirely offline.
- Zero analytics SDKs, zero ad SDKs, and zero telemetry collection.

## Data Storage Boundaries
- **Room (`omnivault_metadata.db`):** Stores metadata only (recent file references, favorites, bookmarks, tags, operation history, saved searches). Never stores file contents, plaintext passwords, OAuth tokens, or encryption keys.
- **DataStore (`omnivault_preferences`):** Stores non-sensitive UI preferences (theme mode, TV mode, onboarding completed flag, dashboard card visibility).
- **Private Vault (`.ovault`):** Uses authenticated **AES-256-GCM** encryption with **PBKDF2-HMAC-SHA256** key derivation (`tools/FileVaultManager.kt`). Vault files are excluded from Home dashboard recent file listings.
- **Planned Phase 6 Hardening:** Android Keystore master key wrapping, `BiometricPrompt` authentication gate, failed-attempt rate limiting, and `FLAG_SECURE` screen privacy option.

## Network & Transfer Safety
- **Path Traversal Protection:** Embedded HTTP server (`LocalTvHttpServer`), FTP server (`LocalFtpServer`), and ZIP extractor (`ArchiveManager`) validate canonical paths to prevent `../` escape / Zip-Slip.
- **No Unauthenticated Open File Server by Default:** Both HTTP TV Server and FTP Server only start on explicit user action. Optional 4-digit PIN protects HTTP dashboard/file browsing.
- **Current Honest Limitation:** Embedded HTTP (`/d`) and LocalSend client support LAN plain HTTP / self-signed TLS on trusted local Wi-Fi. Full SSH host-key verification and Android Keystore–encrypted credential storage for SMB/FTP/SFTP are planned for **Phase 7**.

## Destructive Actions
- Filesystem deletes and root/system APK actions show explicit confirmation dialogs and report per-file failures honestly.
- Recycle Bin recovery only applies to items moved into OmniVault's managed bin.
- Flash storage secure erasure is **not** claimed.
