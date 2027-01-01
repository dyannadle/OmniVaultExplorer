# Testing

## Running Unit Tests
```bash
gradle testDebugUnitTest --no-daemon
```
*(In restricted network environments, pass `--init-script <mirror.init.gradle.kts>` to resolve Maven Central artifacts via Google's mirror.)*

## Building Debug APK
```bash
gradle assembleDebug --no-daemon
```

## Current Automated Coverage (Phases 1–4)
- `app/src/test/java/com/omnivault/explorer/Phase1FoundationTest.kt`:
  - Primary 5-tab navigation contract (`Home`, `Files`, `Transfer`, `Storage`, `More`) and route uniqueness
  - Permission summary truthfulness (never reports full access when All Files Access is denied)
  - Private LAN & Tailscale (`100.64.0.0/10`) vs public IP classification
  - Unicode & case-insensitive file type classification
  - SHA-256 hashing & line-by-line text diff correctness
- `app/src/test/java/com/omnivault/explorer/Phase2FileEngineTest.kt`:
  - Streaming copy with Unicode & emoji filenames and SHA-256 verification
  - Conflict policies: `SKIP`, `KEEP_BOTH`, and `REPLACE`
  - Directory self-copy / descendant nesting rejection
  - Partial failure reporting & safe move (delete source only after copy succeeds)
  - `LocalStorageProvider` hidden-file filtering and `../` path-escape rejection
  - Streaming `sha256File` known-digest verification
- `app/src/test/java/com/omnivault/explorer/Phase3ExplorerOrgTest.kt`:
  - Tag sanitization & validation (`#Work!`, spaces, length limits)
  - Collection name validation (rejects blank, slashes, overly long)
  - Strict encrypted vault (`.ovault` / `OmniVault_Vault`) exclusion from RecentFiles
  - Saved search normalization
  - Room `MIGRATION_1_2` SQL table & composite-key checks
- `app/src/test/java/com/omnivault/explorer/Phase4FileToolsTest.kt`:
  - TAR.GZ round-trip create, inspect, and extract with nested folders & Unicode filenames
  - Tar-Slip path traversal rejection (`../../evil.txt`, absolute path confinement, null bytes)
  - Single-file GZIP round-trip compression & decompression
  - Corrupt & missing archive error handling
  - RFC-4180 CSV parsing (quoted commas, escaped quotes, CRLF)
  - JSON validation, pretty-print, minify, and invalid/trailing input rejection
  - Markdown block parser (headings, bullets, quotes, code blocks, divider, paragraphs)
- `app/src/test/java/com/omnivault/explorer/Phase5StorageIntelTest.kt`:
  - Binary-split Treemap layout area conservation, positive bounds, and empty/zero edge cases
  - Cleanup recommendation engine (duplicates, old APKs, `>100 MB` files, Downloads bloat, empty folders)
  - Real temp-dir folder aggregation & empty-folder detection
  - CSV & JSON report exports round-tripped through Phase 4 `DocumentParsers`
  - Room `MIGRATION_2_3` SQL table check
  - Scan-over-scan storage delta calculation & compact formatting
- `app/src/test/java/com/omnivault/explorer/Phase6SecurityBackupTest.kt`:
  - `OVAULT2` AES-256-GCM round-trip, wrong-password clean failure, and short-password rejection
  - Output filename path-traversal rejection & corrupt header handling
  - Salted PBKDF2 PIN hashing uniqueness & constant-time verification
  - Failed-attempt rate limiter (30s lock @ 5 fails, 120s lock @ 8+, reset on success)
  - SHA-256 backup manifest serialize/parse & integrity detection (corrupted, missing, extra)
  - Safe backup restore blocking tampered files & `../` traversal entries
- `app/src/test/java/com/omnivault/explorer/Phase7NetworkCloudTest.kt`:
  - SSH TOFU SHA-256 host-key pinning (first-use trust, match, MITM rejection)
  - WebDAV URL builder (TLS/HTTP, custom ports, base paths, percent-encoding)
  - WebDAV `PROPFIND` XML parser (namespaces, folders/files, encoded hrefs, self-skip)
  - Honest Cloud provider adapter status registry
- `app/src/test/java/com/omnivault/explorer/Phase8AiAutomationTest.kt`:
  - Natural-language search parser (media types, sizes, date ranges, folder hints, keywords)
  - NL search file matcher accuracy (size, age, folder, type filtering)
  - Offline extractive document summarizer & grounded Q&A excerpts
  - Suggested `#tags` & clean filename normalization
  - Automation dry-run invariance & post-approval safe execution
  - Honest AI/OCR provider registry status check
- `app/src/test/java/com/omnivault/explorer/Phase9PolishTest.kt`:
  - Crash log secret redaction (`password=`, `token=`, `pin=`, `Bearer`) & 8 KB truncation
  - Rolling 5-entry crash history retention
  - Responsive layout breakpoints (`COMPACT`/`MEDIUM`/`EXPANDED`), grid columns, padding, & touch-target checks
- `app/src/test/java/com/omnivault/explorer/V6SuperReleaseTest.kt` (**7/7 passing — 56/56 total**):
  - `SubtitleParser` `.srt` & short `.vtt` parsing, tag stripping, binary search, and timestamp formatting
  - `FolderDiffEngine` SHA-256 comparison (`IDENTICAL`/`MODIFIED`/`ONLY_LEFT`/`ONLY_RIGHT`) and safe side copy
  - `BatchConverter` RFC-4180 CSV→JSON, Markdown→HTML escaping, and strong password generation
  - `ResumableTransferEngine` 256 KB chunk pause (`.ovpart`/`.ovmeta`), resume from checkpoint, SHA-256 verify, and ETA calculation
  - `SmartOcrEngine` uncompressed & FlateDecode digital PDF literal text extraction
  - `LocalHotspotInfo.wifiQrPayload` escaping & inactive empty-string guard
  - `SqliteInspector.isSafeReadOnlyQuery` blocking mutating/chained SQL statements
- `app/src/test/java/com/omnivault/explorer/V7ZeroDebugProTest.kt` (**6/6 passing — 62/62 total**):
  - `CloudOAuthEngine` RFC 7636 PKCE verifier/challenge, Drive/Dropbox/OneDrive auth URLs, and token JSON parser
  - `CloudProviderRegistry` dynamic `READY` vs `REQUIRES_OAUTH_CONFIG` status transitions
  - `BankingSafetyChecker.evaluate` Dev Mode / USB / Wi-Fi debugging safety rules
  - `ScreenMirrorService.buildMjpegChunk` multipart MJPEG framing check
  - `AiProviderRegistry` confirming bundled ML Kit OCR reports `READY_OFFLINE`

## Planned Test Suites (Phase 10 Release)
- Room DAO migration & CRUD instrumentation tests
- `StorageProvider` local/SAF/MediaStore contract tests
- File conflict handling & streaming large-file copy/move tests
- Corrupt ZIP / Zip-Slip rejection tests
- Vault AES-256-GCM round-trip & wrong-password tests
- Compose UI tests for navigation, onboarding, and destructive confirmations
