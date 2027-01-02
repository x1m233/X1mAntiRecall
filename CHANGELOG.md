# Changelog

## v1.3.2 (versionCode 6) — 真机回归与历史写入修复

### Fixed
- **Recall history never persisted on device (v1.3.0 / v1.3.1 regression)**: LSPosed API 102 returns a read-only `SharedPreferences` from `XposedModule.getRemotePreferences()` in the hooked process (`edit()` throws `UnsupportedOperationException`), so `HistoryStore.append()` in the WeChat process always failed (`HISTORY APPEND_FAILED`) and the museum / leaderboard stayed empty.
- History is now written by the module process: the hook sends an explicit broadcast (`com.x1m.wxantirecall.action.APPEND_HISTORY`) to the new exported `HistoryReceiver`, which appends the `RecallRecord` to the module's private `SharedPreferences` file `x1m_history_local.xml`. `MainActivity` reads/updates the same file (favorite/delete).
- `onResume` now always re-renders the current tab so the museum refreshes even if the LSPosed service is momentarily not bound.

### Changed
- Manifest version `1.3.2-wx3220-3240`, versionCode 6.
- `X1mAntiRecall.appendHistorySafe()` dispatches records via `Context.sendBroadcast` (`HISTORY DISPATCHED`) instead of writing Remote Preferences.
- `MainActivity.historyPrefs()` reads the local history file; stale "未连接 LSPosed 服务" hints for history paths removed.
- README: real-device regression record, new storage model, updated troubleshooting (`HISTORY DISPATCHED` + `logcat -s X1mAntiRecallUI`).

### Verification (on device, 2027-01-02)
- Redmi K60 Ultra (corot), Android 17 / HyperOS, Magisk 31.1, LSPosed 2.1.1 (API 102), WeChat 8.0.81 (versionCode 3240, official build with Tinker patch), MaskWechat + WeChatTablet enabled.
- `HOOKS INSTALLED for WeChat 8.0.81 (3240): o61.u#d ... locator=true locatorMode=neat`, runtime/target `DelegateLastClassLoader`, `storage resolved: com.tencent.mm.storage.j9 via ik()`.
- Incoming text recall blocked; original kept; notice inserted; `HISTORY DISPATCHED` → `HISTORY STORED ... type=1 textLen=13 noticeOk=true`; museum showed the record.
- Random reason enabled via settings (persisted across reopening), notice appended `（理由：这句话太真诚，撤回保命）`; disabled again afterwards.
- Clickable locator tapped twice: `locator span clicked` → `native locator dispatched`; WeChat highlighted the original message row in both cases (default template and a two-line notice with reason).
- Incoming image recall (`type=3`): image kept in chat, notice inserted, history record saved as 图片 (type placeholder in museum, copy disabled).
- Self-sent message recalled in a chat: `revoke candidate ... selfText=true` → `self revoke ... native handling preserved`; WeChat showed its native “你撤回了一条消息 重新编辑”; no history record.
- Museum: favorite, copy, delete, poster; leaderboard: summary + Top 10; museum poster (95,959 bytes) and recall-king poster (117,222 bytes) saved to `Pictures/X1mAntiRecall/` and pulled for inspection (default masked: 某位好友, no full original text).
- Pure-JDK tests: `FunStatsTest`, `ExcuseGeneratorTest`, `LocatorCodecTest` all pass; clean build with OpenJDK 21 + Build-Tools 36.0.0 + Platform 36.
- Not individually exercised: museum sender/type filters and search input, custom template save/restore, notice-off branch, raw-name poster confirmation dialog, and v1.3.x regression on WeChat 8.0.80 (3220).
- HistoryReceiver caveat: `getSentFromUid()` returned -1 for the explicit broadcast on this Android 17 device, so the receiver's sender-UID check fell back to accepting the record.

## v1.3.1 (versionCode 5)

### Added
- **WeChat 8.0.81 (versionCode 3240, domestic/official build) adaptation**:
  - revoke handler `o61.u#d(String,long,p0,String,String,String)` (was `w41.u#c` on 3220)
  - message storage `com.tencent.mm.storage.j9` with lookup `S3(String,long) -> i9` and insert `Dc(i9) -> long`
  - message entity `com.tencent.mm.storage.i9` (`j()`, `K0()`, `getCreateTime()`, `getType()`; `C0()` isSend, `r1()/Y0()/a1()/i1()/q1()/o1()/setType()` via `i9`/`tm.d8`)
  - plugin locator: `jr0.i1#v(gt3.c4.class) -> h2#ik() -> j9`
- **Renderer-independent locator for 8.0.81**: `LocatorCodec` appends an invisible zero-width locator suffix (U+200B/U+200C) to the stored notice content; hooks `com.tencent.mm.ui.widget.MMNeat7extView` text setters `b(CharSequence)` and `c(CharSequence, BufferType, Boolean)`, decodes talker/localId and applies the native `z0` clickable span. Clicking still publishes `ScrollChattingUIConversationListEvent` (`qm.pt` fields a/b/c) to locate the original message.
- Version routing table keeps both 8.0.80 (3220) and 8.0.81 (3240); other versions do not install business hooks.
- `LocatorCodecTest` added to the pure-JDK test suite (round-trip, group talker, Unicode, tamper/truncation rejection).

### Changed
- Manifest version `1.3.1-wx3220-3240`, versionCode 5.
- `X1mAntiRecall` refactored around `VersionSpec` (`w41.u/g9/f9` for 3220; `o61.u/j9/i9` for 3240).
- `LocatorCodec` extracted as pure Java helper in `com.x1m.wxantirecall.LocatorCodec`.
- README updated with 8.0.81 mapping table, NeatTextView locator notes and new troubleshooting lines.

### Verification notes
- 8.0.81 mappings statically verified against the official APK `weixin8081android3240_0x28005130_arm64.apk` (versionName 8.0.81, versionCode 3240): `o61.u#d` signature, `j9#S3/Dc`, `i9`/`tm.d8` method names, `z0` span methods, `ScrollChattingUIConversationListEvent` + `qm.pt` fields.
- Build passes with Microsoft OpenJDK 21 + Build-Tools 36.0.0 + Platform 36.
- `FunStatsTest`, `ExcuseGeneratorTest`, `LocatorCodecTest` all pass.
- On-device regression for 8.0.81 (and the previously pending 8.0.80 UI/locator checks) is still pending because no phone was connected via ADB during the build.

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
