# Changelog

## v1.3.0 (versionCode 4)

Implements tickets **X1M-AR-002** / GitHub #1 and **X1M-AR-003** / GitHub #2.

### Added
- **Recall history / museum**: local recall history (latest 500, text capped at 500 chars), exhibit cards, filter by sender/type, keyword search, copy, favorite, delete.
- **Desensitized posters**: museum exhibit poster and "King of Recall" poster rendered locally and saved to `Pictures/X1mAntiRecall/` via MediaStore. Posters default to sender `某位好友` and a truncated preview that never contains the full original text; including raw content requires enabling a red warning checkbox and confirming a dialog.
- **Leaderboard**: week (Monday start, Asia/Shanghai) / month / year / all-time; total, distinct senders, busiest day/hour, longest text, Top 10 with ratio bars and top message type. Ties broken by most recent revoke.
- **Excuse / reason generator**: disabled by default; 24 built-in reasons; random pick that never repeats the previous reason when more than one exists; add/delete reasons with validation (non-empty, ≤40 chars, unique, ≤100 total); restore defaults.
- **Notice configuration**: master notice switch and editable `{name}` / `{reason}` template (non-empty, ≤200 chars, restore default). Disabling notices still blocks recall and records history.
- **Native clickable locator**: system notice containing `一条消息` is rendered with a native `z0` `ClickableSpan`; tapping publishes `ScrollChattingUIConversationListEvent` to jump to the original message. Works across WeChat restart via `reserved` locator (`x1m-antirecall://locate?localId=...`).
- **Module UI**: dark three-tab UI (设置 / 博物馆 / 排行榜), LSPosed service bridge (`ModuleApp`, `RemotePreferences` refresher) for fresh cross-process snapshots.
- **Tests**: pure-Java `FunStatsTest` and `ExcuseGeneratorTest`; `tools/run-tests.ps1`.

### Changed
- Manifest version `1.3.0-wx3220`, versionCode 4; added `android:name=".ModuleApp"` and exported `io.github.libxposed.service.XposedProvider` for the settings UI.
- Build now bundles libxposed `service:102.0.0`, `interface:102.0.0`, `annotation:1.0.0` runtime jars and `androidx.annotation:1.8.0` alongside the module classes.
- Notice text is now assembled from configurable template + optional reason; default output remains `{name}尝试撤回一条消息`.
- History persistence uses LSPosed remote preferences groups `x1m_recall_cfg` and `x1m_recall_history`.

### Fixed
- v1.1.0: runtime binding to the Tinker `DelegateLastClassLoader` instead of the early base-APK loader (required for CN 3220 hot-patched WeChat).

### Verification notes
- Build passes with Microsoft OpenJDK 21 + Android Build-Tools 36.0.0 + Platform 36.
- `FunStatsTest` and `ExcuseGeneratorTest` pass.
- Core anti-recall path was verified on device in v1.1.0. On-device regression of v1.3.0 UI/history/poster/clickable locator still needs to be recorded here after the phone is connected.

## v1.1.0 (versionCode 2)
- Initial public release: minimal libxposed API 102 anti-recall for WeChat 8.0.80 / 3220 CN.
- Tinker runtime `DelegateLastClassLoader` binding; preserves incoming messages and inserts a plain local `type=10000` system notice after 800 ms; self recalls still native.
- Verified on Redmi K60 Ultra (Android 17 / LSPosed 2.1.1 / WeChat 8.0.80 3220).

## v1.0.0 (versionCode 1, superseded)
- Early build; hooked only the early PathClassLoader, did not fire under Tinker hot patch. Superseded by v1.1.0.
