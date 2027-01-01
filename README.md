# X1m 微信防撤回（X1mAntiRecall）

一个纯本地、无联网权限的 LSPosed 微信增强模块：**防撤回 + 撤回博物馆 + 撤回排行榜 + 撤回理由生成器**。

> 适配 **微信 8.0.80（versionCode 3220）与 8.0.81（versionCode 3240）国内版 / 官网包**。其他版本不会安装业务 Hook，不会修改微信行为。

## v1.3.1 功能

### v1.3.1 新增：微信 8.0.81（3240）适配
- 新增 8.0.81 精确映射：`o61.u#d` 撤回入口、`g9 → j9` 存储（`S3` 查询 / `Dc` 插入）、`f9 → i9` 消息实体、`ik()` 存储 getter。
- 8.0.81 的系统提示定位改为 **渲染器无关方案**：在提示文本末尾追加不可见零宽定位后缀（`LocatorCodec`，U+200B/U+200C 编码 talker + localId），Hook `com.tencent.mm.ui.widget.MMNeat7extView` 的 `b(CharSequence)` / `c(CharSequence, BufferType, Boolean)`，解码后把“一条消息”替换为带标签的 `z0` 原生可点击 Span；点击仍走 `ScrollChattingUIConversationListEvent`。
- 版本路由表 `SUPPORTED_VERSIONS` 同时保留 8.0.80（3220）与 8.0.81（3240），其他版本不安装 Hook。

### 防撤回（核心）
- 对方撤回消息时拦截微信的本地改写，原消息保留在原位
- 约 0.8 秒后插入一条本地系统提示；**提示里包含“一条消息”时自动变为可点击**，点一下跳到原消息位置（原生 `ScrollChattingUIConversationListEvent` 流程）
- 自己撤回的消息仍由微信原生流程处理
- 仅作用于微信主进程，且仅在 `8.0.80 / 3220` 上安装业务 Hook
- 适配国内版微信的 **Tinker 热更新 ClassLoader**：在 `Application.attach` 后绑定宿主实际的 `DelegateLastClassLoader`，并反射解析 Tinker 运行时的 `w41.u / un / z0 / f9 / g9` 等类

### 撤回历史 / 撤回博物馆（工单 X1M-AR-002 + X1M-AR-003）
- 每次拦截对方撤回，本地记录：发送者显示名、会话、类型、原文（文字消息）、撤回时间、原消息 localId / serverId、提示是否成功
- 最多保留最近 **500** 条；文字记录每条最多保存 500 字符；滚动淘汰最旧记录
- **博物馆**：展品卡片、按发送者/类型筛选、关键词搜索、复制原文、收藏/取消收藏、删除单条
- **生成展品海报**：保存为 PNG 到相册 `Pictures/X1mAntiRecall/`
- **海报默认脱敏**：发送者显示为“某位好友”，原文最多保留前 20 字并强制省略（绝不输出完整原文）；打开“包含原文/昵称”开关并二次确认后才会显示真实内容

### 撤回排行榜（工单 X1M-AR-003）
- 时间范围：**本周**（周一 00:00 起，`Asia/Shanghai`）、**本月**、**本年**、**全部**
- 汇总：总撤回条数、涉及人数、撤回最多的一天、最活跃时段（按小时）、最长被撤回文本
- 撤回次数 **Top 10** 发送者、占比条、最常撤回的消息类型；次数相同按最近一次撤回时间倒序
- 生成“撤回之王”海报（默认脱敏）

### 撤回理由生成器（工单 X1M-AR-003）
- 默认关闭；开启后在本地提示中附加随机理由
- 内置 **24** 条理由（手滑、发错群、猫踩屏幕、被老板看了一眼……）；随机且避免连续两次抽到同一条
- 支持新增/删除理由（单条 ≤ 40 字符、总数 ≤ 100、去重）与“恢复内置默认”
- 模板支持占位符 `{name}`、`{reason}`；模板没有写 `{reason}` 时自动在末尾追加 `（理由：…）`

### 自定义提示
- 设置页可关闭提示（关闭后仍拦截撤回、保留原消息，只是不插入提示）
- 自定义提示模板，默认 `{name}尝试撤回一条消息`
- 模板不能为空、最多 200 字符；支持恢复默认
- 提示开关、模板、理由配置保存于 LSPosed 远程配置，纯本地

## 已验证环境

v1.1.0 的核心防撤回路径已在真机验证；v1.3.0 新增界面/历史/排行榜/理由/3220 可点击定位；v1.3.1 新增 8.0.81（3240）映射与 NeatTextView 定位路径。v1.3.0 / v1.3.1 的构建与纯 Java 单测已通过；由于构建时手机未连接 ADB，v1.3.x 的真机回归记录待补（见仓库 Issue / Release）。

| 项目 | 版本 |
| --- | --- |
| 设备 | Redmi K60 Ultra |
| 系统 | Android 17 / HyperOS |
| Root | Magisk 31.1 |
| 框架 | LSPosed 2.1.1 (7790)，libxposed Modern API 102 |
| 微信 | 8.0.80（3220，国内版）已真机验证；8.0.81（3240，官网包）已完成映射静态核对与构建，待真机回归 |
| 共存模块 | MaskWechat、WeChatTablet 同时启用时正常 |

v1.1.0 真机核心日志（节选）：

```text
loader probe stage=after_attach early=PathClassLoader@... runtime=DelegateLastClassLoader@...
HOOKS INSTALLED ... targetClassLoader=DelegateLastClassLoader@...
storage resolved: com.tencent.mm.storage.g9
revoke candidate ... type=1 isSend=0 selfText=false
INCOMING RECALL BLOCKED ... original preserved; notice scheduled
NOTICE INSERTED id=... for original localId=...
```

## 安装

1. 下载 [`releases/X1mAntiRecall-1.3.1.apk`](releases/X1mAntiRecall-1.3.1.apk) 并安装到手机。
2. 打开 LSPosed 管理器 → 模块 → 启用 **X1m 微信防撤回**（更新安装后如显示未启用请重新勾选）。
3. 作用域勾选 **微信**（`com.tencent.mm`，模块声明静态作用域，默认已选）。
4. 强制停止微信后重新打开。
5. 从 LSPosed 管理器打开模块：默认进入 **设置** 页；上方三个标签为 **设置 / 博物馆 / 排行榜**。

模块没有桌面图标。如果设置页提示“未连接 LSPosed 服务”，直接从 LSPosed 模块列表点击本模块进入；仍不行可尝试：

```bash
adb shell am force-stop com.x1m.wxantirecall
adb shell am start -n com.x1m.wxantirecall/.MainActivity
```

## 使用说明

- **设置**：提示开关、模板、理由生成器开关、新增/删除理由、恢复默认。
- **博物馆**：顶部可按发送者/类型筛选、搜索；每张展品卡片可复制、收藏、删除、生成海报。海报默认脱敏，“包含原文/昵称”默认关闭且勾选后会要求确认。
- **排行榜**：选择本周/本月/本年/全部；查看汇总与 Top 10；生成“撤回之王”海报，可勾选是否显示真实昵称。
- 提醒：海报默认脱敏只是默认保护；勾选“包含原文/昵称”并确认后，导出的 PNG 会包含真实内容，请谨慎分享。

## 工作原理（国内版 + Tinker 运行时）

### 8.0.80 / 3220 映射

| 用途 | 目标（Tinker 运行时类） |
| --- | --- |
| 撤回处理入口 | `w41.u#c(String, long, com.tencent.mm.modelbase.p0, String, String, String)` |
| 消息存储 | `com.tencent.mm.storage.g9` |
| 按 talker + serverId 查原消息 | `g9#U3(String, long) -> f9` |
| 插入本地提示消息 | `g9#Zb(f9) -> long` |
| 消息实体 | `com.tencent.mm.storage.f9`（继承 `lm.d8`） |
| 是否自己发送 | `f9#A0() -> int`（`field_isSend`） |
| 系统提示渲染器 | `com.tencent.mm.ui.chatting.viewitems.un#a(h0, x, wk5.d, qm5.d, String)` |
| 渲染参数负载 | `qm5.d#d -> xn5.a`，`xn5.a#b -> f9` |
| 行内文本控件 | 实际 holder `tn` 的字段 `b`（`com.tencent.neattextview.textview.view.NeatTextView`） |
| 原生可点击 Span | `com.tencent.mm.pluginsdk.ui.span.z0`（`onClick(View)` / `getTag()` / `setTag(Object)` / `setColorConfig(int)` / `setTextBold(boolean)` / `setContext(Context)`） |
| 定位事件 | `com.tencent.mm.autogen.events.ScrollChattingUIConversationListEvent`，字段 `g` → `im.lt`（`a` talker、`b` localId、`c` msgTalker），发布方法 `e()` |

### 8.0.81 / 3240 映射

| 用途 | 目标（官方 8.0.81 / 3240 dex，已核对） |
| --- | --- |
| 撤回处理入口 | `o61.u#d(String, long, com.tencent.mm.modelbase.p0, String, String, String)` |
| 插件/存储 getter | `jr0.i1#v(Class)` → `com.tencent.mm.plugin.messenger.foundation.h2#ik()` → `it3.m0`（运行时为 `com.tencent.mm.storage.j9`） |
| 消息存储 | `com.tencent.mm.storage.j9` |
| 按 talker + serverId 查原消息 | `j9#S3(String, long) -> i9`（不存在时返回空对象，`getMsgId()==0`） |
| 插入本地提示消息 | `j9#Dc(i9) -> long`（内部调用 `Ec(i9,false,true)`；失败时记录 `MsgInfo processAddMsg insert db error`） |
| 消息实体 | `com.tencent.mm.storage.i9`（继承 `oz0.q3` → `tm.d8`） |
| 是否自己发送 | `tm.d8#C0() -> int`（`field_isSend`） |
| 消息读取 | `i9#j()` 内容、`tm.d8#N0()` talker、`i9#K0()` reserved、`getMsgId()`、`i9#getType()`、`i9#getCreateTime()` |
| 消息写入 | `tm.d8#r1(String)` talker、`i9#Y0(String)` 内容、`tm.d8#a1(long)` createTime、`tm.d8#setType(int)`、`tm.d8#i1(int)` isSend、`i9#q1(int)` status、`i9#o1(String)` reserved |
| 原生可点击 Span | `com.tencent.mm.pluginsdk.ui.span.z0`（方法同 3220：`onClick(View)` / `getTag()` / `setTag(Object)` / `setColorConfig(int)` / `setTextBold(boolean)` / `setContext(Context)`） |
| 系统文本控件 | `com.tencent.mm.ui.widget.MMNeat7extView`（继承 `com.tencent.neattextview.textview.view.NeatTextView`，提供 `b(CharSequence)`、`c(CharSequence, BufferType, Boolean)`） |
| 定位事件 | `ScrollChattingUIConversationListEvent`，字段 `g` → `qm.pt`（`a` talker、`b` localId、`c` msgTalker），发布方法 `e()` |

8.0.81 不再依赖系统提示渲染器类名：拦截 `MMNeat7extView` 的 `b/c` 文本设置方法，识别末尾的零宽编码定位后缀并改写为带原生 Span 的 `SpannableString`。定位后缀不显示在聊天界面；若自定义模板不含“一条消息”，则只剥离后缀、不附加可点击 Span。

流程（以 3220 为例；3240 将 `w41.u/g9/f9` 替换为 `o61.u/j9/i9`，并在第 6 步走 NeatTextView 路径）：

1. Hook `w41.u#c`，在微信改写原消息之前读取存储中的原始行。
2. 若 `isSend != 0`、替换文案是“你撤回…”或原消息已是撤回类型，直接 `proceed()`，交还微信原流程。
3. 否则说明是对方发来的消息被撤回：跳过 `w41.u#c` 的破坏性改写，返回空值，原消息不动。
4. 读取远程配置组装提示；800 ms 后构造一条 `type=10000` 的 `f9` 系统消息并写入消息库，`reserved` 字段写入 `x1m-antirecall://locate?localId=<原消息本地ID>`。
5. 写入成功后把记录追加到本地撤回历史并打印 `HISTORY APPENDED`；提示关闭时也会记录历史（`noticeOk=false`）。
6. 渲染 `type=10000` 系统消息时：3220 Hook `un#a` 在 `proceed()` 之后把文本替换为 `SpannableString`；3240 Hook `MMNeat7extView.b/c`，从零宽后缀解码 talker/localId 后同样替换为带 `z0` span 的 `SpannableString`。为最后一个“一条消息”附加带 `LocatorTarget` tag 的 span；点击时 `z0#onClick` 被拦截，发布原生 `ScrollChattingUIConversationListEvent` 定位到原消息 localId。

### Tinker 热更新适配

国内版微信启动后会把类加载器换成指向
`/data/user/0/com.tencent.mm/tinker/patch-*/dex/tinker_classN.apk` 的
`DelegateLastClassLoader`。只 Hook 早期 `PathClassLoader` 里的同名类不会命中。

本模块在 `onPackageReady` 只注册框架级触发点（`Application.attach`、`Instrumentation.callApplicationOnCreate` / `callActivityOnCreate`）；拿到宿主实际 `Context.getClassLoader()` 后才解析并 Hook 业务类。日志打印 `early=`、`runtime=`、`targetClassLoader=` 与 `locator=` / `locatorError=`。

### 数据存储

- 配置：LSPosed Remote Preferences 分组 `x1m_recall_cfg`（`notice_enabled`、`notice_template`、`reason_enabled`、`reasons_json`、`last_reason`）。
- 历史：分组 `x1m_recall_history` 的 `history_json`（JSON 数组字符串）。
- 微信进程（Hook 端）通过 `XposedModule.getRemotePreferences(group)` 读写；模块 UI 通过 libxposed `XposedService` + `RemotePrefsRefresher` 每次请求最新快照，避免读到缓存旧数据。
- 不写微信数据库结构；只在消息表插入正常 `type=10000` 系统消息。

## 配置文件 / 目录结构

```text
AndroidManifest.xml
build.ps1
res/                                  # 模块图标、名称、深色主题
src/main/java/com/x1m/wxantirecall/
  X1mAntiRecall.java                  # Hook 入口：版本路由、运行时 ClassLoader、防撤回、提示、定位、历史写入
  LocatorCodec.java                   # 3240 零宽定位后缀编解码（纯 Java，可单测）
  MainActivity.java                   # 设置 / 博物馆 / 排行榜 三页 UI
  ModuleApp.java                      # 模块进程：连接 LSPosed 服务，读取最新远程配置
  RecallConfig.java                   # 配置键、提示模板渲染、发送者名提取
  HistoryStore.java                   # 历史 JSON 读写、500 条上限
  RecallRecord.java                   # 单条历史记录模型与类型名称
  FunStats.java                       # 纯 Java 统计（周/月/年/全部、排行、汇总）
  ExcuseGenerator.java                # 内置理由池与不连续重复抽取
  PosterRenderer.java                 # 博物馆/撤回之王海报绘制、脱敏、保存到相册
src/main/java/io/github/libxposed/service/
  RemotePrefsRefresher.java           # 请求最新远程偏好快照的桥接类
src/main/resources/META-INF/xposed/   # java_init.list / module.prop / scope.list
tests/                                # 纯 JDK 单元测试（FunStats / ExcuseGenerator / LocatorCodec）
tools/run-tests.ps1
releases/X1mAntiRecall-1.3.1.apk
```

## 从源码构建

需要：

- JDK 17 或更高（已用 Microsoft OpenJDK 21 验证）
- Android SDK（Build-Tools 36.x、Platform 36）
- PowerShell 5.1+ / 7+
- 依赖由构建脚本首次运行时自动下载：`io.github.libxposed:api:102.0.0`、`service:102.0.0`、`interface:102.0.0`、`annotation:1.0.0`、`androidx.annotation:1.8.0`

> 建议克隆到**纯英文路径**再构建；`aapt2` 在部分环境下无法打开含中文的路径。

```powershell
# 构建 APK（默认生成 debug.keystore）
.\build.ps1 -Sdk 'D:\androidsdk' -Jdk 'D:\jdk-21.0.2'

# 使用自己的 keystore 输出到指定位置
.\build.ps1 -Sdk 'D:\androidsdk' -Jdk 'D:\jdk-21.0.2' -Keystore 'D:\keys\release.jks' -KsPass 'pass' -KeyPass 'pass' -OutApk '.\X1mAntiRecall-release.apk'

# 纯 Java 单元测试
.\tools\run-tests.ps1 -Jdk 'D:\jdk-21.0.2'
```

## 排查

LSPosed 管理器 → 日志，或（需 root）：

```bash
su -c "grep X1mAntiRecall /data/adb/lspd/log/modules_*.log | tail -30"
```

关键日志：

```text
HOOKS INSTALLED ... locator=true locatorMode=neat|renderer
remote preferences ready: cfg=x1m_recall_cfg history=x1m_recall_history
revoke candidate ... isSend=0 ...
INCOMING RECALL BLOCKED ... notice="张三尝试撤回一条消息"
NOTICE INSERTED ...
locator span applied markerLocalId=... targetLocalId=...            (3220 renderer)
locator span applied via NeatTextView targetLocalId=... view=...  (3240 NeatTextView)
HISTORY APPENDED id=... sender=... type=1 textLen=... noticeOk=true
locator span clicked targetLocalId=...
native locator dispatched targetLocalId=...
```

- **`HOOKS INSTALLED` 后没有 `revoke candidate`**：检查 `runtime=` / `targetClassLoader=` 是否为同一个 `DelegateLastClassLoader`，并核对 `tinker_classN.apk` 中的混淆类。
- **提示出现但不可点击**：检查 `locator=true` 与 `locatorMode=`；若为 `locator=false` 查看 `locatorError=`。另外只有提示文本包含“一条消息”时才会附加原生可定位 Span；自定义模板若删掉“一条消息”则不会变成可点击。8.0.81 路径若零宽后缀被宿主清理，会出现 `locator span applied via NeatTextView` 缺失。
- **点“一条消息”无跳转**：查看 `locator span applied` 与 `locator span clicked` / `native locator dispatched` 是否依次出现；可能定位事件字段名或 `NeatTextView` setter 与当前热补丁不匹配。
- **博物馆为空但有人撤回**：检查 `HISTORY APPENDED` / `HISTORY APPEND_FAILED`。历史写入依赖 LSPosed Remote Preferences；若框架返回失败会保留原消息与提示，仅历史缺失。
- **博物馆/排行榜提示未连接 LSPosed 服务**：从 LSPosed 管理器打开模块；确认模块仍启用且作用域包含微信。
- **`notice insert returned 0`**：原消息仍保留，提示插入失败，历史会记录 `noticeOk=false`。

## 已知限制

- 仅适配国内版微信 **8.0.80 / 3220** 与 **8.0.81 / 3240** 的精确混淆映射；Play 版、其他微信版本均不支持。
- 微信升级或新的 Tinker 热补丁若调整类名/方法签名，Hook 会失效或 `locator=false`，需要重新适配。
- 历史存于 LSPosed Remote Preferences 的 JSON 字符串中：最多 500 条，每条文字最多 500 字符，超出截断；单次写入过大时可能受框架限制。
- 撤回历史/排行榜/理由池均为本机单账号数据；清除模块数据、停用 LSPosed 远程配置或卸载模块可能导致历史丢失。
- 非文本消息（图片/语音/视频等）保留在微信聊天中，但博物馆只保存类型占位，不缓存媒体原件。
- 海报为本地 Canvas 绘制的位图，长文本会自动截断显示；Android 10+ 保存到 `Pictures/X1mAntiRecall/`，Android 8–9 的旧存储路径可能受系统存储权限限制。
- 请仅用于自己拥有或获授权的设备，并自行评估微信账号风控风险。

## 致谢

- [yylsping/wechat-anti-recall](https://github.com/yylsping/wechat-anti-recall)：MIT；本项目的 libxposed 模块骨架、撤回拦截、自我撤回判定、提示消息插入与可点击定位架构基于其 1.5.0 源码移植。
- [zilinhero/ZilinVchat](https://github.com/zilinhero/ZilinVchat)：MIT；CN 3220 映射资料、Tinker 运行时 ClassLoader 绑定思路与原生提示插入方案的重要参考。
- [lovkem1/LOKK](https://github.com/lovkem1/OKK)：其 `okk_adaptation.json` 为 3240 的撤回入口/存储/消息类名提供了交叉核对线索（最终映射以官方 8.0.81 APK 的 dex 实测为准）。
- [LSPosed](https://github.com/LSPosed/LSPosed) / [libxposed](https://github.com/libxposed/api)：现代 Xposed API 102 及 service 库。

## License

[MIT](LICENSE) © 2026 x1m233。第三方版权与许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
