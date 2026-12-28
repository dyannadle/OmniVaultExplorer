# Permissions

All permissions are checked dynamically at runtime via `core/permissions/PermissionStatusManager.kt`. The app never assumes or fakes access.

| Permission | Android Versions | Purpose | Behavior if Declined |
|---|---|---|---|
| `MANAGE_EXTERNAL_STORAGE` | Android 11+ (API 30+) | Broad shared-storage browsing, hidden dotfiles, archive, storage analyzer | Falls back to limited mode (SAF user-selected folders & app storage) |
| `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` | API 26–32 / API 26–29 | Legacy shared storage access | Limited mode / SAF |
| `READ_MEDIA_IMAGES` / `VIDEO` / `AUDIO` | Android 13+ (API 33+) | Home dashboard recent media & categories | Works via All Files Access or SAF |
| `POST_NOTIFICATIONS` | Android 13+ (API 33+) | Foreground service status for TV HTTP server & transfers | Runs while open with in-app status |
| `NEARBY_WIFI_DEVICES` (`neverForLocation`) | Android 13+ (API 33+) | LAN/mDNS/NSD discovery without location permission | Manual IP entry & `/d` short URL remain available |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE` | All | Optional LAN transfer, Cast V2, DLNA, LocalSend, SMB/FTP/SFTP, HTTP/FTP servers | Core offline browsing requires zero network access |
| `FOREGROUND_SERVICE` / `DATA_SYNC` / `WAKE_LOCK` | All | Keeps TV HTTP server alive during streaming | Foreground service stops cleanly on user action |
| `REQUEST_INSTALL_PACKAGES` | All | Optional APK handoff to Android system package installer | Inspection and browsing keep working |
| `QUERY_ALL_PACKAGES` / `REQUEST_DELETE_PACKAGES` | All | Installed & system APK listing and Android uninstall intent handoff | Optional; subject to Google Play policy review if published to Play |
| `USE_BIOMETRIC` | API 28+ (Android 9+) | Optional `BiometricPrompt` lock gate for the encrypted local Vault | PIN lock or unlocked Vault continues working |

## Restricted Paths & Policy Notes
- **`Android/data` & `Android/obb`:** Restricted by Scoped Storage on Android 11+. Optional access relies on user-configured **Shizuku** (Wireless Debugging ADB shell); some Android 14–16 OEM ROMs still block `unlink()` inside specific app folders.
- **Root (`/system`, `/data/data`):** Strictly unavailable on non-rooted devices; never bypassed.
- **Google Play Policy:** `MANAGE_EXTERNAL_STORAGE` and `QUERY_ALL_PACKAGES` require Play declaration eligibility for Play Store distribution. See [`PLAY_LISTING.md`](PLAY_LISTING.md) and [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md). Direct APK distribution works without Play restrictions.
