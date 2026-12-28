# Privacy Policy — OmniVault Explorer

**Effective Date:** December 28, 2026  
**Version:** 5.0.0 (`com.omnivault.explorer`)

## Summary
OmniVault Explorer is an **offline-first** Android file manager. We do **not** run remote analytics, ad networks, tracking SDKs, or cloud servers that collect your files or personal data.

## 1. Data We Do NOT Collect
- No analytics, behavioral tracking, or advertising identifiers.
- No automatic upload of files, photos, documents, contacts, or file listings to any external server.
- No plaintext storage of Vault PINs or saved SMB/FTP/SFTP/WebDAV passwords.

## 2. Data Stored Strictly On Your Device
- **App Metadata (`Room` database `omnivault_metadata.db`):** Recent file references (encrypted Vault files are **strictly excluded**), favorites, bookmarks, tags, collections, saved searches, operation history, and storage scan history.
- **UI Preferences (`DataStore`):** Theme mode, Android TV mode, onboarding status, and Home dashboard layout.
- **Security & Network Settings (`SharedPreferences`):**
  - Vault PIN is stored solely as a salted **PBKDF2-HMAC-SHA256** hash wrapped by **Android Keystore AES-256-GCM** when available.
  - Saved SMB/FTP/SFTP/WebDAV passwords are encrypted via **Android Keystore AES-256-GCM**.
  - SSH host-key fingerprints are stored locally for TOFU verification.
- **Rolling Crash Diagnostics (`crash_history.log`):** Up to 5 local crash entries, capped at 8 KB each, with sensitive parameters (`password=`, `token=`, `pin=`, `Authorization:`) redacted automatically. Crash logs are **never** uploaded automatically; you choose if/when to copy them.
- **Cloud Auto-Backup Disabled:** `android:allowBackup="false"` prevents Android from backing up app metadata or encrypted preferences to Google Drive automatically.

## 3. Optional Network & Transfer Features
Network access is used **only** when you explicitly invoke a feature:
- **LAN TV Server (`/d`), LocalSend v2, DLNA/Cast V2, Embedded FTP Server (2121):** Communicate directly with devices on your local Wi-Fi/Hotspot/Tailscale network.
- **SMB / FTP / SFTP / WebDAV Client:** Connects only to servers/NAS/PCs you configure.
- **AI & OCR Providers:** The built-in Heuristic Assistant runs **100% offline**. Cloud LLM, Ollama, and ML Kit OCR are not bundled and make zero network calls in this build.

## 4. Permissions & Control
Every permission is requested transparently and explained in `PERMISSIONS.md` and inside the in-app **Permissions & Access** screen. Declining optional permissions keeps the app functional in safe limited mode (SAF / app storage).

## 5. Data Deletion
You can clear recents, operation history, scan history, crash logs, saved shares, and Vault PIN inside the app at any time, or delete all local app data via **Android Settings → Apps → OmniVault Explorer → Storage → Clear Data** (or uninstall).

## 6. Contact
Replace this placeholder with your support email / GitHub repository issue tracker URL before submitting to Google Play:
- Repository: `https://github.com/dyannadle/OmniVaultExplorer`
