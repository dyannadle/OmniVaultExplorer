# Release Notes — OmniVault Explorer `v5.0.0` (`versionCode 19`)

**Release Date:** December 28, 2026  
**Milestone:** Master Build Specification Phases 1–10 Complete

## Highlights
OmniVault Explorer `v5.0.0` completes the 10-phase Clean Architecture + MVVM roadmap while preserving every legacy v3.x power feature:
- **Phase 1 — Foundation:** Hilt DI, Room metadata DB, DataStore, Navigation Compose, 5-tab shell, Drawer, Onboarding, Home Dashboard, 3 live themes.
- **Phase 2 — Core Engine:** `StorageProvider` contracts (`Local`, `SAF`, `MediaStore`), streaming 64 KB `FileOperationEngine`, conflict policies, SHA-256 verification, Operation Queue.
- **Phase 3 — Advanced Explorer:** Room schema v2 (`MIGRATION_1_2`), Collections, `#Tags`, Favorites, vault-excluded Recents, Saved Searches.
- **Phase 4 — File Tools Suite:** Pure-Kotlin TAR/TAR.GZ/TGZ/GZIP engine with Tar-Slip protection, CSV/JSON/Markdown viewers, batch `TGZ`, Android Print integration.
- **Phase 5 — Storage Intelligence:** Room schema v3 (`MIGRATION_2_3`), interactive visual Treemap, top-folder breakdown, cleanup recommendations, large-file filters, CSV/JSON report export, Scan History.
- **Phase 6 — Security & Backup:** `OVAULT2` AES-256-GCM (100k PBKDF2 + legacy `OVAULT1`), Android Keystore master key wrapping, salted constant-time PIN + `BiometricPrompt` lock gate, cooldown rate limiter, `FLAG_SECURE`, SHA-256 backup manifests & hash-checked restore.
- **Phase 7 — Network & Cloud:** Keystore-encrypted SMB/FTP/SFTP/WebDAV credentials, SFTP TOFU SHA-256 host-key pinning, WebDAV client (HTTPS/HTTP), latency connection testing, honest Cloud adapter registry.
- **Phase 8 — AI & Automation:** Natural-language local search parser, offline extractive summaries/Q&A/tag suggestions, approval-first automation rules (mandatory dry-run preview), honest AI/OCR provider registry.
- **Phase 9 — Polish & RC:** `allowBackup="false"`, sanitized rolling crash history (`CrashReportStore`), AutoMirrored icons, modern Android 10+ Wi-Fi SSID lookup, responsive breakpoints (`ResponsiveLayout`), `SECURITY_REVIEW.md`.
- **Phase 10 — Release:** `PRIVACY_POLICY.md`, `PLAY_LISTING.md`, production R8 keep rules (`proguard-rules.pro`), closed-testing & staged rollout plan, and `v5.0.0` release tag.

## Closed Testing → Staged Production Rollout Plan
1. **Closed Testing (1–2 weeks, 20+ testers if publishing to Google Play):**
   - Test Android 8–15 devices (phones, foldable/tablet, Android TV Leanback).
   - Verify All Files Access denied → limited SAF fallback; Shizuku `Android/data` flows; Vault PIN/Biometric lock + `FLAG_SECURE`; backup/restore SHA-256 round-trips; TV `/d` transfer; SMB/FTP/SFTP TOFU pinning/WebDAV; TalkBack navigation; memory/battery profiling under 4K video cast & 10k-file storage scan.
2. **Staged Production Rollout:**
   - Roll out **10% → 25% → 50% → 100%** over 7–14 days, checking crash rate, ANR rate, and user feedback before advancing each stage.
3. **Update & Compatibility Policy:**
   - Maintain strict additive Room migrations (`MIGRATION_1_2`, `MIGRATION_2_3`, ...) and backward-compatible vault formats (`OVAULT1` + `OVAULT2`) so user data survives every upgrade in place.
   - Sign direct-distribution APKs consistently with the same keystore to allow zero-uninstall in-place updates.

## Production Release Signing (Before Public Play Upload)
> **Note:** The VM-distributed APK (`releases/OmniVaultExplorer-v5.0.0.apk`) uses the shared debug certificate (`8a8e11aa...3f2f4`) so you can update directly in place over v3.x–v4.8 without uninstalling. For Google Play Store publication, generate a private production upload keystore locally (never commit keystores or passwords to Git):
```bash
keytool -genkeypair -v -keystore omnivault-release.jks -alias omnivault -keyalg RSA -keysize 4096 -validity 10000
gradle bundleRelease --no-daemon
```
Verify with:
```bash
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```
