# Google Play Store Listing & Compliance Pack (`v5.0.0`)

## Store Metadata
- **App Name (max 30 chars):** `OmniVault Explorer`
- **Package Name:** `com.omnivault.explorer`
- **Category:** Tools / Productivity
- **Content Rating:** Everyone
- **Short Description (max 80 chars):**  
  `Offline file manager, TV cast, SMB/WebDAV, AES-256 vault & storage analyzer.`

## Full Description (Draft)
OmniVault Explorer is a fast, offline-first file manager built with Jetpack Compose and Material 3 — with zero ads and zero telemetry.

**Core File Management**
- Browse internal storage, SD cards, USB OTG (SAF), MediaStore libraries, and hidden dotfiles
- Streaming 64 KB copy/move/delete with conflict resolution (Keep Both / Replace / Skip) and SHA-256 verification
- Dual-pane split view, multi-tab browsing, Collections, `#Tags`, Favorites, and Saved Searches
- Recycle Bin, Android 11+ MediaStore Trash, and residual/empty folder cleaners

**Built-In Viewers & Archive Tools**
- ZIP & TAR/TAR.GZ/GZIP browser with Zip-Slip / Tar-Slip protection and bomb limits
- Native PDF viewer, CSV table viewer, JSON validator/formatter/minifier, Markdown previewer, Hex & text viewers, and Android Print support
- Video & audio players, image compressor/resizer, and auto-organize folder tool

**Storage Intelligence**
- Interactive visual Treemap (Folders & Types toggles)
- Category & top-folder breakdown, SHA-256 duplicate finder, large-file filters, cleanup recommendations, Room scan history, and CSV/JSON report export

**Security & Backups**
- Hardened `OVAULT2` AES-256-GCM encrypted file vault (legacy `OVAULT1` compatible)
- Android Keystore master key wrapping, salted PBKDF2 PIN + `BiometricPrompt` lock gate, rate-limiting cooldowns, auto-lock on tab leave, and `FLAG_SECURE` screen privacy
- Scheduled WorkManager backups with SHA-256 manifests, integrity verification, and hash-checked restore

**LAN, TV & Cloud**
- Direct Google Cast V2, DLNA/UPnP Smart TV streaming, LocalSend v2 sender, and short `/d` TV browser link
- SMB2/3, FTP, SFTP (with TOFU SHA-256 host-key pinning), and WebDAV (HTTPS/HTTP) client with Keystore-encrypted credentials
- Built-in Phone FTP Server (2121), LAN service scanner, Wake-on-LAN, Wi-Fi Join QR, and Android TV Leanback UI mode

**Offline AI & Automation**
- Natural-language local search (`large videos over 50MB`, `PDFs from last 30 days in Download`)
- On-device extractive document summaries, grounded Q&A excerpts, and tag/name suggestions
- Approval-first automation rules with mandatory dry-run preview

## Play Console Permission Declarations
| Permission | Play Declaration Rationale |
|---|---|
| `MANAGE_EXTERNAL_STORAGE` | Core file manager functionality: browsing, copying, archiving, organizing, analyzing, and backing up user files across shared storage (`All Files Access`). |
| `QUERY_ALL_PACKAGES` | Optional APK Inspector / App Manager tab enabling users to view installed packages, permissions, and export APK inventory CSV. |
| `REQUEST_INSTALL_PACKAGES` | Optional system installer handoff when a user explicitly taps an `.apk` file they downloaded or backed up. |
| `USE_BIOMETRIC` | Optional `BiometricPrompt` unlock for the encrypted local Vault. |
| `NEARBY_WIFI_DEVICES` (`neverForLocation`) | Local LAN/mDNS/NSD discovery for Smart TVs and OmniVault peers without requesting GPS/location. |

## Data Safety Form Summary
- **Data collected:** None (0 data types collected).
- **Data shared with third parties:** None.
- **Data encrypted in transit:** HTTPS/TLS for WebDAV, SSH for SFTP, Cast TLS; plain HTTP only on user-initiated local LAN transfers (`/d`, DLNA, FTP).
- **Data deletion mechanism:** In-app clear buttons + Android Clear Data / Uninstall.

## Recommended Screenshot Set (6–8 images)
1. Home Dashboard (storage bar, categories, quick access, recents)
2. Files Explorer + Dual-Pane Split View
3. Visual Storage Treemap & Cleanup Recommendations
4. Encrypted Vault Lock Gate (PIN / Biometric / `FLAG_SECURE`)
5. OmniDrop `/d` TV Transfer & Network Shares (SMB/FTP/SFTP/WebDAV)
6. CSV / JSON / Markdown / PDF Built-in Viewers
7. Natural-Language Search & Approval-First Automation
8. Android TV Leanback UI mode
