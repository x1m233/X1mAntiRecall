# X1m 微信防撤回（X1mAntiRecall）

一个极简的 LSPosed 微信防撤回模块：**只做防撤回**，不联网、无后台服务、无多余权限。

> 仅适配 **微信 8.0.80（versionCode 3220，国内版 / 官网包）**。其他版本不会安装 Hook，不会修改微信行为。

## 功能

- 对方撤回消息时拦截微信的本地改写，原消息保留在原位
- 约 0.8 秒后在会话中插入一条本地系统提示：`xxx 尝试撤回一条消息`
- 自己撤回的消息仍由微信原生流程处理
- 仅作用于微信主进程，且仅在 `8.0.80 / 3220` 上安装业务 Hook
- 适配国内版微信的 **Tinker 热更新 ClassLoader**：等 `Application.attach` 后绑定微信实际的运行时 `DelegateLastClassLoader`，而不是安装包的早期 `PathClassLoader`

## 已验证环境

| 项目 | 版本 |
| --- | --- |
| 设备 | Redmi K60 Ultra |
| 系统 | Android 17 / HyperOS |
| Root | Magisk 31.1 |
| 框架 | LSPosed 2.1.1 (7790)，libxposed Modern API 102 |
| 微信 | 8.0.80（versionCode 3220，国内版，带 Tinker 热补丁） |
| 共存模块 | MaskWechat、WeChatTablet 同时启用时正常 |

真机日志（节选）：

```text
loader probe stage=after_attach early=PathClassLoader@... runtime=DelegateLastClassLoader@...
WeChat 8.0.80 (3220) detected
HOOKS INSTALLED for WeChat 8.0.80 (3220): w41.u#c stage=after_attach ... targetClassLoader=DelegateLastClassLoader@...
storage resolved: com.tencent.mm.storage.g9
revoke candidate ... type=1 isSend=0 selfText=false
INCOMING RECALL BLOCKED ... original preserved; notice scheduled
NOTICE INSERTED id=... for original localId=... text="xxx 尝试撤回一条消息"
```

## 安装

1. 下载 [`releases/X1mAntiRecall-1.1.apk`](releases/X1mAntiRecall-1.1.apk) 并安装到手机。
   - SHA-256：`ED10A5EC399D44E8CBA748035B3D6DEEFEF2285AF5C41FB0FFFCD0E6E3EEAA2D`
2. 打开 LSPosed 管理器 → 模块 → 启用 **X1m 微信防撤回**。
3. 作用域勾选 **微信**（`com.tencent.mm`，模块声明了静态作用域，默认已选）。
4. 强制停止微信后重新打开。
5. 让好友发一条消息并撤回：原消息应保留，约 0.8 秒后出现“xxx 尝试撤回一条消息”的系统提示。

模块没有桌面图标，设置/说明页可从 LSPosed 管理器中打开。

## 卸载 / 回滚

在 LSPosed 中停用或卸载本模块，然后强制停止并重开微信即可。本模块不修改微信 APK 或系统分区。

## 工作原理（微信 8.0.80 / 3220 国内版）

| 用途 | 目标 |
| --- | --- |
| 撤回处理入口 | `w41.u#c(String, long, com.tencent.mm.modelbase.p0, String, String, String)` |
| 消息存储 | `com.tencent.mm.storage.g9` |
| 按 talker + serverId 查原消息 | `g9#U3(String, long) -> f9` |
| 插入本地提示消息 | `g9#Zb(f9) -> long` |
| 消息实体 | `com.tencent.mm.storage.f9`（继承 `lm.d8`） |
| 是否自己发送 | `f9#A0() -> int`（`field_isSend`） |
| 本地提示类型 | 微信原生系统消息 `type = 10000` |

流程：

1. Hook `w41.u#c`，在微信改写原消息之前读取存储中的原始行。
2. 若 `isSend != 0`、替换文案是“你撤回…”或原消息已是撤回类型，直接 `proceed()`，交还微信原流程。
3. 否则说明是对方发来的消息被撤回：跳过 `w41.u#c` 的破坏性改写，返回空值，原消息不动。
4. 800 ms 后在主线程构造一条 `type=10000` 的 `f9` 系统消息并写入消息库，`reserved` 字段记录原消息本地 ID。

### Tinker 热更新适配

国内版微信 8.0.80 启动后会把类加载器换成指向
`/data/user/0/com.tencent.mm/tinker/patch-*/dex/tinker_classN.apk` 的
`DelegateLastClassLoader`。如果只 Hook 安装包早期 `PathClassLoader` 里的同名类，运行期根本不会命中。

本模块在 `onPackageReady` 阶段只注册框架级触发点：

- `Application.attach`（返回后探测）
- `Instrumentation.callApplicationOnCreate`（兜底）
- `Instrumentation.callActivityOnCreate`（最终兜底）

拿到宿主实际 `Context.getClassLoader()` 后才解析并 Hook 业务类；安装成功后不再重复安装。日志会打印 `early=`、`runtime=` 与 `targetClassLoader=` 便于排查。

## 从源码构建

需要：

- JDK 17 或更高（已用 JDK 21 验证）
- Android SDK（Build-Tools、Platform 36）
- PowerShell 5.1+ / 7+
- `libxposed:api:102.0.0`（构建脚本首次运行时会自动从 Maven Central 下载并解出 `classes.jar`）

> 建议将仓库克隆到**纯英文路径**再构建，`aapt2` 在部分环境下无法打开含中文的路径。

```powershell
.\build.ps1 -Sdk 'D:\androidsdk' -Jdk 'D:\jdk-21.0.2'
```

脚本会：

1. 用 `aapt2` 编译资源并链接清单
2. 用 `javac` 编译 `src/main/java`
3. 用 `d8` 生成 `classes.dex` 并打包 `META-INF/xposed/*`
4. 若未提供 keystore 则在仓库目录下生成调试用 `debug.keystore`
5. `zipalign` + `apksigner` 输出 `X1mAntiRecall-release.apk`

可选参数：`-Keystore <path> -KsPass <pass> -KeyPass <pass> -OutApk <path>`。

## 目录结构

```text
AndroidManifest.xml
build.ps1
res/                         # 模块图标、名称、说明
src/main/java/com/x1m/wxantirecall/
  X1mAntiRecall.java         # 入口：运行时 ClassLoader 绑定 + 撤回 Hook
  MainActivity.java          # LSPosed 中可打开的说明页
src/main/resources/META-INF/xposed/
  java_init.list             # Xposed 入口类
  module.prop                # minApiVersion=102 / targetApiVersion=102 / staticScope=true
  scope.list                 # com.tencent.mm
releases/X1mAntiRecall-1.1.apk
LICENSE
THIRD_PARTY_NOTICES.md
```

## 排查

LSPosed 管理器 → 日志，或直接看：

```bash
su -c "grep X1mAntiRecall /data/adb/lspd/log/modules_*.log | tail -30"
```

正常日志顺序：

```text
module loaded
arming runtime binding; early=PathClassLoader@...
loader probe stage=after_attach ... runtime=DelegateLastClassLoader@...
HOOKS INSTALLED ... targetClassLoader=DelegateLastClassLoader@...
[好友撤回时] revoke candidate ... isSend=0 ...
[好友撤回时] INCOMING RECALL BLOCKED ...
[好友撤回时] NOTICE INSERTED ...
```

- **只有 `HOOKS INSTALLED`，好友撤回后没有任何 `revoke candidate`**：可能微信又更新了热补丁/混淆类，检查 `runtime=` 和 `targetClassLoader=` 是否指向同一个 DelegateLastClassLoader，并重新核对撤回入口类名。
- **`revoke candidate` 出现但 `isSend=1` 或 `selfText=true`**：被判断为自己撤回，会放行。检查是否自己发的消息或撤回文案发生了变化。
- **`original row not found`**：`g9#U3` 的查询结果为空，消息可能已被本地改写，需重新核对映射。
- **`NOTICE INSERTED` 没有打印、返回 0**：`g9#Zb` 插入失败；原消息仍会被保留，只是没有提示。

## 已知限制

- 只适配国内版微信 **8.0.80 / 3220** 的精确混淆映射；Play 版 3202、8.0.81 及其他版本均不支持。
- 微信升级或新的 Tinker 热补丁若调整了类名/方法签名，Hook 会安装失败或失效，需要重新适配。
- 依赖微信内部非公开实现；不同机型 / 渠道包即使 `versionName` 与 `versionCode` 相同，构建指纹也可能不同。
- 插入的系统提示为普通 `type=10000` 文本，不可点击定位原消息（这是精简版的取舍）。
- 请仅用于自己拥有或获授权的设备，并自行评估微信账号风控风险。

## 致谢

- [yylsping/wechat-anti-recall](https://github.com/yylsping/wechat-anti-recall)：MIT 协议的极简防撤回模块，本项目的 Hook 架构、撤回判定与本地提示消息插入方案基于它的 1.5.0 源码移植。
- [zilinhero/ZilinVchat](https://github.com/zilinhero/ZilinVchat)：MIT 协议；其 CN 3220 适配资料、Runtime ClassLoader 绑定思路以及混淆映射是本次移植的重要参考。
- [LSPosed](https://github.com/LSPosed/LSPosed) / [libxposed](https://github.com/libxposed/api)：现代 Xposed API 102。

## License

[MIT](LICENSE) © 2026 x1m233。第三方版权与许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
