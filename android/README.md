# ZeldaNotesOffline — Android 手机端

把《塞尔达传说：时之笛》（Switch 2）的本地 Zelda Notes 服务端做成一个**原生 Android 应用**：手机自己就是服务器，不用再开电脑，也不用 Termux / chroot。

本目录是主项目的 **Android 手机端**（`android/`）。主仓库同时包含 **PC 端**（`server/`、`dns/`、根目录 PowerShell 脚本）；**OpenWrt 路由器端是独立的 fork 项目，不在本仓库中**。三端的区别、适用场景与目录对照见 [`../PLATFORMS.md`](../PLATFORMS.md)。

界面支持 **English / 简体中文**，**默认 English**；在应用内 **Settings → App language**（中文界面为「设置 → 应用语言」）可随时切换，整个界面、通知、教程与内置数据面板同步切换。

English UI is the default. Switch anytime in **Settings → App language → English / 简体中文**; the native UI, notification, setup guide and the built-in data panel all follow.

> 非官方个人项目，与任天堂无关。仓库不包含游戏本体、ROM、密钥或补丁 NUP；请使用你合法持有的游戏。**运行必须具有 Root 权限**（Magisk / KernelSU / SuperSU 均可）。

## 成品

| 项目 | 值 |
|---|---|
| APK | `dist/ZeldaNotesOffline-v2.1.0-universal-root.apk` |
| 大小 | 10,084,136 字节（约 9.6 MB） |
| SHA-256 | `9dc7f3eb160d6890d321e3388fc68e81c8560045d3e2088a69954e8c4ea225e4` |
| 包名 / 版本 | `com.zeldanotes.offline` · v2.1.0 (210) |
| 系统 | Android 8.0+（minSdk 26，targetSdk 34），所有 ABI 通用（纯 Kotlin/JVM，无 `.so`） |
| 签名 | release 签名，APK Signature Scheme v2 校验通过（keystore：`release.keystore`，口令 `zeldanotes`） |

## 界面预览

以下截图由 Robolectric 在 Android 运行时中实际渲染（360×780dp，1080×2340）；默认语言为 English：

| 首页 · 未启动 | 首页 · 启动进度条 | 首页 · 运行中 |
|---|---|---|
| <img src="docs/screenshots/home_stopped.png" width="230"> | <img src="docs/screenshots/home_starting.png" width="230"> | <img src="docs/screenshots/home_running.png" width="230"> |

| 服务日志 | 设置 | 使用教程 |
|---|---|---|
| <img src="docs/screenshots/logs.png" width="230"> | <img src="docs/screenshots/settings.png" width="230"> | <img src="docs/screenshots/guide.png" width="230"> |

切换到简体中文后（设置页顶部为语言选项）：

| 首页 · 运行中（中文） | 设置 · 语言（中文） |
|---|---|
| <img src="docs/screenshots/home_running_zh.png" width="230"> | <img src="docs/screenshots/settings_zh.png" width="230"> |

## 为什么重做

上一版把 Termux rootfs（3140 个文件）塞进 APK，在手机上解压后 `chroot` + `mount --bind` 运行 Python。这条路线的根本问题是：

- 强依赖内核 `chroot`、bind mount、SELinux 与动态链接器行为，Android 版本 / ROM 不同就可能起不来；
- 35 MB、仅 arm64、首次启动需解压数千文件；没有真机验证手段；
- 界面只有两个按钮加一段日志，缺少连接指引、进度反馈、状态检查、日志筛选与数据管理。

这一版彻底换了路线：

```text
┌──────────────────────── Android 手机（原生 Kotlin）────────────────────────┐
│  MainActivity / HomeView / PanelView / LogsView / SettingsView / Guide     │
│   ↕ ZeldaBus（阶段、进度、日志、实时统计）                                 │
│  ZeldaServerService（前台服务 + 通知 + WakeLock/WifiLock + 网络监听）       │
│   ├─ GrpcEndpoint    grpc-java (OkHttp 传输)  :6677  h2c                   │
│   ├─ HttpEndpoint    自研轻量 HTTP/1.1        :6678  面板 / API / 上传      │
│   ├─ DnsEndpoint     严格 90DNS + 联网检测    :15553 UDP/TCP, :15580       │
│   ├─ ZeldaCore       SQLite + 协议逻辑（原 Python 服务的逐项 Kotlin 移植）   │
│   └─ RootShell       su 仅做一件事：iptables 端口重定向                    │
└────────────────────────────────────────────────────────────────────────────┘

Switch 2 → DNS 53 / 联网检测 80 ──(iptables REDIRECT，仅匹配本机 IP)──▶ 15553 / 15580
Switch 2 → gRPC(h2c) 6677、上传/面板 HTTP 6678 ──────────────────────▶ 应用进程直接监听
```

- **不再有 chroot / Termux / Python 运行时**；APK 只有 9.6 MB，没有 native `.so`，启动不需要解压。
- **Root 只负责端口转发**：应用进程以普通 UID 监听 `6677/6678/15553/15580`；`su` 仅添加一条独立的 `ZELDA_NOTES` nat 链，把目标为本机 IP 的 `UDP/TCP 53` 转到 `15553`、`TCP 80` 转到 `15580`。停止服务会清理该链，切换网络会自动更新。手机自身的 DNS 不受影响。
- **必须 Root 才能运行**：每次启动第一步用 `su -c id` 校验 `uid=0`；没有 Root 就停在错误步骤，不会启动服务、不会伪装成功。
- **真实进度条**：6 个阶段都有实际进度（Root 校验 → 数据与资源 → gRPC → Web 面板 → 90DNS 与端口转发 → 自检），失败时精确停在失败步骤并给出当前语言的原因；通知栏同步显示进度。

## 功能

**首页**

- 一键启动 / 停止（停止有二次确认），服务阶段与进度条、6 项步骤清单、错误提示与重试。
- Root、网络接口状态徽章；点击网络徽章可切换 Wi-Fi / 热点 / USB 网络接口。
- 启动完成后显示：手机面板地址（可复制 / 一键打开内置面板）、Switch 主 DNS（大字号 + 复制）、3 步连接提示、Switch 在线状态。
- 实时统计：登录次数、游戏会话、游玩时长、同步轨迹点。
- 最近动态与 4 个快捷入口；运行中切换 Wi-Fi / 热点会自动更新 DNS 应答地址与端口转发。

**面板（内置 WebView）**

- 完整加载原有手机页 `http://127.0.0.1:6678/`：标题一览、地图（全景 / 收集图鉴 / 实时地图）、传闻任务、万魔殿、今日记录、个人档案、大家的游玩数据、相册工作室、时之轨迹+、amiibo、吹奏笛子、时之笛检定、游玩历史、应用配置；支持返回键回退。
- 页面所有静态资源（249 个文件，约 8.7 MB）直接随 APK 打包，不依赖外网。

**日志**

- 实时日志列表（最多 800 条），按 Switch / 系统 / 错误筛选；时间、类别徽章、详情；一键复制与清空。

**设置**

- **应用语言**：English（默认）/ 简体中文，点击即生效并自动重建界面；通知、频道名称、教程和内置 Web 数据面板同步切换。
- 开机自动启动、防止休眠（CPU + Wi-Fi 锁）、忽略电池优化、通知权限、首选网络接口。
- 本地数据统计、导出备份（ZIP 到「下载 / ZeldaNotesOffline」，含数据库、照片、上传、报告）、重置全部数据（有确认；运行中会要求先停止）。
- 使用教程、版本信息、开源许可与免责声明。

**使用教程**

- 4 步图文连接流程（含当前 DNS 地址与复制按钮）、快速检查清单、6 个常见问题（连接测试失败、一直等待 Switch、换 Wi-Fi、为什么必须 Root、防掉线、数据备份）。

## 使用步骤

1. 安装 `dist/ZeldaNotesOffline-v2.1.0-universal-root.apk`（允许安装未知来源应用）。
2. 应用默认英文界面；需要中文时打开 **Settings → App language → 简体中文**，界面会立即切换。
3. 手机连接与 Switch 2 相同的 Wi-Fi（或开启手机热点让 Switch 连接）。首次打开建议看「使用教程」。
4. 回到首页点圆形电源按钮；在 Magisk / KernelSU / SuperSU 弹窗中**允许**本应用的超级用户请求。等待进度条走完并显示「服务运行中」（Service running）。
5. 在 Switch 2 上：**互联网设置 → 当前设备网络 → 更改设置 → DNS 手动**；主 DNS 填应用首页显示的本机 IP；次 DNS 留空；**关闭 IPv6**；保存并重新连接。联网测试应通过（由本机 90DNS 应答）。
6. 游戏内：**选项 → Zelda Notes = Use**，读档并等待约 10–20 秒；首页状态变为「Switch 已连接」（Switch connected），点底部「面板」（Panel）查看地图、图鉴、万魔殿等数据。

**注意**：部分手机热点会启用客户端隔离导致 Switch 无法访问手机，此时换用路由器 Wi-Fi 或另一种热点。切换网络后若手机 IP 改变，请把 Switch 的 DNS 改成首页新显示的地址。

## 数据与备份

- 数据库、照片、上传与报告位于应用私有目录 `files/zelda-data/`（SQLite `zelda_notes.db` 及 `photos/`、`uploads/`、`reports/`）。
- 「设置 → 导出数据备份」会打包为 `ZeldaNotesBackup-YYYYMMDD-HHmmss.zip` 保存到 `下载/ZeldaNotesOffline/`（Android 10+ 使用 MediaStore，无需存储权限；Android 8–9 写到应用外部下载目录）。
- 卸载应用会删除私有数据，请先导出。

## 端口与 Root 规则

| 用途 | 对外端口 | 应用实际监听 | 说明 |
|---|---|---|---|
| gRPC(h2c) | 6677 | 6677 | 应用进程直接监听，无需 Root |
| 手机面板 / API / 上传 | 6678 | 6678 | 上传 URI 使用 `http://<本机IP>:6678/upload/<id>` |
| 严格 90DNS | UDP/TCP 53 | UDP/TCP 15553 | iptables `nat PREROUTING` REDIRECT，仅匹配 `-d <本机IP>/32` |
| Switch 联网检测 HTTP | TCP 80 | TCP 15580 | 同上；只对 90dns 的测试域名应答，其余域名一律 NXDOMAIN |

Root 规则只操作独立链 `ZELDA_NOTES`，不会修改其它 iptables 规则。服务启动时重建、停止时删除；强制杀进程后下次启动会先清理再重建。

## 从源码构建

需要 JDK 17、Android SDK Platform 34 与 Build-Tools 34。先在本目录创建 `local.properties`，写入本机 Android SDK 路径（例如 `sdk.dir=C\:\\Android\\Sdk`），或直接用 Android Studio 打开本目录自动生成。

```powershell
cd android
.\gradlew.bat :app:assembleRelease
# 输出：app/build/outputs/apk/release/app-release.apk
```

模块：

- `server-core/`：与 Android 无关的协议核心（Proto、SQLite 抽象、gRPC OkHttp 服务、HTTP、90DNS、数据模型）。可单独在 JVM 上运行验证。
- `app/`：Android 原生界面、前台服务、Root 端口转发、SQLite/Asset 实现。
- `dev-harness/`：JVM 验证宿主（`gradle :dev-harness:run --args="--fresh ..."`），用于与原始 Python 服务逐项对照。
- `tools/`：`make_icons.py`（从 `logo.jpeg` 生成全部图标）、`protocol_test.py`（与 PC 端 Python 服务器做协议对照的测试脚本）。
- `docs/screenshots/`：Robolectric 在 Android 运行时渲染的英文/中文界面截图。

## 验证情况

1. **核心协议逐项对照**：`tools/protocol_test.py` 同时连接 Kotlin 服务（JVM harness）与原始 Python 服务，对 Auth、Appconfig、Messaging（地图同步、回执、RecvMessage 推送、存档位图与增量）、Ugcstore（Get/BulkGet/Commit/Delete/Attach/RunQuery/IssueUploadUri）、Leaderboard、上传分片、`/prepo`、照片、可收集物映射、静态资源、`/api/full` 全部字段、DNS UDP/TCP 与联网检测 HTTP 做逐字节或归一化比较 —— **全部通过，0 失败**。
2. **Android 运行时验证（Robolectric）**：`AndroidStore`（真实 Android SQLite，含 API 26 兼容写法）、`AndroidAssetSource`、SQLite/资源/HTTP/gRPC h2c 握手、`MainActivity` 的未启动/启动中/失败/运行中状态、四个底部页签、日志筛选、设置页、教程页；并渲染出上面的真实界面截图 —— **全部通过**。新增语言测试验证：清除偏好后默认 `en`、英文界面不含中文文案；切换 `zh` 后偏好与界面持久化并完整变为中文。
3. **构建产物**：`assembleRelease` 成功；`apksigner verify` 通过；`aapt2` 确认应用名 `ZeldaNotesOffline`、版本 v2.1.0 (210)、图标/前景图标/圆形图标与 249 个 Web 资源均已打包，APK 内无 native `.so`。
4. **尚需真机确认**：本次环境没有连接可用 ADB 设备，因此 Magisk 授权弹窗、具体 ROM 上的 `iptables` REDIRECT 规则以及 Switch 实机连接需要安装后验证。应用内「使用教程」和错误提示已覆盖这些排查路径；如果规则失败，启动会停在「配置 90DNS 与端口转发」步骤并显示 iptables 的具体原因。

## 已知限制

- 仅支持已 Root 且内核/系统提供 `iptables` NAT 重定向的设备（LineageOS / Magisk 通常满足；少数精简 ROM 可能移除了 iptables）。
- 游戏上传目前服务器仍返回 `http://` 上传地址（与原项目对真机上传的已知限制一致）；照片/面板上传在浏览器里可正常使用。
- Switch 与手机需在同一局域网；路由器 AP 隔离或部分手机热点客户端隔离会阻断连接。
- 应用为个人自用 release 签名；不要用不同签名的 APK 覆盖安装，否则需先卸载并会清空应用私有数据。

## 开源与致谢

- Ocarina Atlas（AGPL-3.0）：地图、图鉴数据与 zh-CN 翻译，许可见 `app/src/main/assets/www/atlas/LICENSE-Ocarina-Atlas.txt`。
- Clawshot（MIT）：金蜘蛛普查数据，许可见 `app/src/main/assets/www/atlas/LICENSE-Clawshot-MIT.txt`。
- Rekarina（GPL-3.0）：存档格式参考。
- 90DNS（GPL-2.0）：严格 DNS 规则，许可见 `app/src/main/assets/dns/LICENSE-90dns-GPL-2.0.txt`。
- gRPC-Java / OkHttp / Okio（Apache-2.0）、Kotlin（Apache-2.0）、MessagePack for Java（Apache-2.0）。
- 应用 Logo 来自项目提供者提供的 `logo.jpeg`。

原 Python 服务与本项目均为非官方个人研究项目，与任天堂无任何关联；所有商标归其各自所有者。
