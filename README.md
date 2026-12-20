# zelda-notes-offline-nx2

**A self-hosted, offline replacement server and responsive phone web UI for Zelda Notes in The Legend of Zelda: Ocarina of Time (Nintendo Switch 2).**

**English** ｜ [中文](#中文)

> ⚠️ Unofficial project, not affiliated with Nintendo. This repository contains no game ROM, keys, or patched NUP; build the patched NUP yourself from a legally owned copy (the tools only modify files on your own machine).

---

## English

### Overview

`zelda-notes-offline-nx2` is an unofficial local server and responsive phone web UI for **The Legend of Zelda: Ocarina of Time (Nintendo Switch 2)**'s built-in Zelda Notes. Two small static `exefs` patches redirect the game's NPLN traffic to a PC on your LAN:

- The game's Zelda Notes gRPC(h2c) client connects to `porter.local:6677`; the protocol is implemented by `server/zelda_notes_server.py`;
- The console's DNS is set manually to the PC. A bundled strict 90DNS answers only the console connection-test domains and `porter.local`; everything else is `NXDOMAIN`;
- Stage, position, facing, trail, save-data flag bitmaps, leaderboard scores, prepo reports and documents are stored locally in SQLite and shown on a responsive web page.

**No Nintendo Account, no Nintendo Switch Online, no Nintendo servers required.**

```
Switch 2 (CFW / SeedSwap)
  OoT 1.1.1 (patched exefs/main, exefs/sdk)
    │  in-game Zelda Notes → gRPC h2c  porter.local:6677
    │  system DNS (manual) = <PC IP> (IPv6 off)
    ▼
PC
  dns/zelda_dns.py              UDP/TCP :53 + connection-test HTTP :80
  server/zelda_notes_server.py  gRPC :6677 (NPLN auth/appconfig/messaging/ugcstore/leaderboard)
                                HTTP :6678 (/ = phone page, /api/full, ...)
        └─ SQLite  server/data/zelda_notes.db
Phone browser   http://<PC-IP>:6678/   (same LAN)
```

### Screenshots

| Home | Map · Collectible Atlas | Map · Live map |
|---|---|---|
| <img src="docs/screenshots/home.png" width="230"> | <img src="docs/screenshots/map-atlas.png" width="230"> | <img src="docs/screenshots/map-live.png" width="230"> |

| Hall of Fallen Foes | Threads of Time+ | Wide landscape: map left, content right |
|---|---|---|
| <img src="docs/screenshots/hall.png" width="230"> | <img src="docs/screenshots/threads.png" width="230"> | <img src="docs/screenshots/map-desktop.png" width="480"> |

### Features

- **Home / visual**: 11 official-style entries (Titles, Map, Gossip Quests, Hall of Fallen Foes, Today's Record, My Play Data, Global Play Data, Photo Studio, Threads of Time+, amiibo, Play Ocarina, Ocarina of Time Quiz, Play History, App Settings), responsive full-screen layout, wide-landscape map page with a two-column layout (map left, details right), Chinese/English UI, `notes` background and Ocarina of Time logo.
- **Map → Collectible Atlas (default tab)**: 32 areas / 60 Ocarina Atlas SVG maps / 184 collectibles; zh/en names, descriptions, requirements; category, age and **uncollected-only** filters; live player arrow and trail overlaid when the viewed area/floor matches the game; floor chips; manual collected marks plus experimental auto-learning from flag changes.
- **Map → Live map**: real-time stage, XYZ, facing compass, vector map, player arrow, trail, area completion, visited-stage history, per-area floor selection, no full-page re-render every second (Canvas-only updates).
- **Hall of Fallen Foes**: full 128-bit `defeated_enemy` grid with monster names and descriptions from the game's own `ActorMsg/Enemy.msbt` (EN / zh-CN), best time, medals, records and rankings.
- **Today's Record / My Play Data / Global Play Data / Photo Studio / Threads of Time+ / amiibo / Play Ocarina / Quiz / Play History / App Settings**.
- **Protocol / server**: NPLN Auth, Appconfig, Messaging (map sync + `update_save_data_flags`), Ugcstore, Leaderboard; HTTP `/prepo`, `/upload`, `/api/full`, `/api/db`, `/api/photos`, `/api/collectible-map`; SQLite persistence (`kv`, `events`, `trail`, `stages`, `flags_snapshots`, `flag_changes`, `collectible_map`).
- **Auto-collect learning (experimental)**: `flag_changes` records the stage/age/position when a flag bit changes; the phone page projects that position through the same map projection, picks the nearest atlas pin (distance < 0.07 and clearly closer than the second candidate), and stores `(group, bit) → item_id` in `collectible_map`. Currently only `gold_skulltula / heart_pieces / soft_soil`.

### Supported game version & checksums

| Item | Value |
|---|---|
| Game | The Legend of Zelda: Ocarina of Time (Nintendo Switch 2) |
| Title ID | `0400486024DEC000` |
| Version | `v131072` (game 1.1.1) |
| Build ID | `E0F3CCFAF50065AE` |
| Original NUP | `The Legend of Zelda Ocarina of Time [0400486024DEC000][v131072].nup` |
| Original NUP size | `25,622,309,751` bytes |
| **Original NUP SHA-256** | `f6b16ea3a4e98652db93320e5c9e68a52b2faff25efb671727997e471f97c0a8` |
| Patched NUP | `The Legend of Zelda Ocarina of Time [0400486024DEC000][v131072].g2.nup` |
| Patched NUP size | `25,622,309,751` bytes |
| **Patched NUP SHA-256** | `e11491a22bb74c2e8d94d9b857267c3a8c6df622ab8574a8e314d8cc00c5c3dc` |

> The full-file checksum must match, otherwise the source/version differs and the offsets may not apply. No NUP is distributed in this repository.

Intermediate NSO SHA-256 values are listed in the Chinese section below.

### How to patch the NUP

1. Extract `exefs/main` and `exefs/sdk` from your original NUP (pkg 1) with `tools/nup_tool.py extract`.
2. Copy the original NUP to `...g2.nup` (never modify the original).
3. Apply `spec/g2-patch.json` to `exefs/main` with `tools/zbic_nso.py`:
   - `data+0x4E5761`: `0x01 → 0x00` (NPLN "use TLS" global);
   - `ro+0x10DBED`: endpoint template → `porter.local:6677`.
   Then `tools/nup_tool.py replace <g2.nup> 1 exefs/main work\main_pkg1.1.1.g2.nso --apply`.
4. Patch `exefs/sdk` with `tools/sdk_account_patch.py` (nn::account gate) and `tools/sdk_time_patch.py` (nn::time network clock gate), then `tools/nup_tool.py replace <g2.nup> 1 exefs/sdk work\sdk_pkg1.1.1.final.nso --apply`.
5. Verify the SHA-256 above (`e11491a2...`).
6. Copy `.g2.nup` to the SD card → **SeedSwap** → Convert → Add to HOME. Set console DNS manually to the PC IP (IPv6 off). In game set **Zelda Notes = Use**, load a save.

Full PowerShell commands are in the Chinese section below; they are copy-pasteable.

### Limitations

- Only OoT **1.1.1 (v131072), build `E0F3CCFAF50065AE`**; offsets break on game updates.
- No game files, no patched NUP, no keys included.
- **No complete save-file parsing**: the game only sends 20 aggregate flag bitmaps (`update_save_data_flags`), with no official bit → collectible table. Collected marks are manual or heuristic:
  - auto-learning covers only `gold_skulltula → gs`, `heart_pieces → heart`, `soft_soil → bean`, and only for **new** bit changes;
  - bits already set before this feature have no position history and must be ticked manually;
  - learning is heuristic and not guaranteed 100 % correct.
- Hall of Fallen Foes names/descriptions come from the order in the game's `ActorMsg/Enemy.msbt`; the bit-index ↔ naming mapping is best effort, not fully verified.
- **Upload (`/upload`)** from the game still fails because `IssueUploadUri` returns `https://` and this server is plain HTTP; phone `/api/photos` upload works.
- **PlayReport (`/prepo`)**: endpoint and parser exist, but the console's system-service prepo path is not intercepted yet.
- No Nintendo online features (Global Play Data is a local substitute; leaderboard is local only).
- amiibo NFC is unavailable; only virtual-amiibo appconfig is provided.
- UI assets under `server/static/assets/zeldanotes/` and `notes/` come from the project owner's material packs — check their rights before redistributing. Map/atlas data are Ocarina Atlas (AGPL-3.0).
- Windows PowerShell scripts only; macOS/Linux untested. Phone and PC must be on the same LAN.
- `zbic` 1.0.1 level 3 fails on the 63 MB text segment; the tool falls back to level 6.
- Personal reverse-engineering project; no official test suite or CI.

### Acknowledgements

- **igoticecream**'s public `zelda_notes_demo.py` (Longshot PR #2543) — starting point for protocol probing.
- **Ocarina Atlas** (`antonioalvromero/Ocarina-Atlas`, AGPL-3.0) — `atlas.json`, 60 SVG maps, coordinate projection parameters, zh-CN translations. See `server/static/atlas/LICENSE-Ocarina-Atlas.txt`.
- **90dns** (upstream `gitlab.com/a/90dns`, GPL-2.0) — strict 90DNS data and approach. See `dns/90dns/upstream/LICENSE`.
- Everyone in the community who shared Zelda Notes captures, NUP structure details and OoT 1.1.1 memory/SDK offsets.
- Nintendo, for making *Ocarina of Time*. This project is unofficial and not affiliated with Nintendo; all trademarks belong to their respective owners.

---

## 中文

### 简介

`zelda-notes-offline-nx2` 通过两个很小的 `exefs` 静态补丁，把《塞尔达传说：时之笛》(Switch 2, 1.1.1) 原生 Zelda Notes 使用的 NPLN 连接重定向到本机：

- 游戏里的 Zelda Notes 用 gRPC(h2c) 连 `porter.local:6677`，协议由本项目的 Python 服务器在本地实现；
- 主机 DNS 手动指向本机，项目自带严格 90DNS：除了系统连接测试域名和 `porter.local`，其它域名一律 `NXDOMAIN`；
- 游戏发来的场景、坐标、朝向、轨迹、存档标志位图、leaderboard 成绩、`prepo`、文档等全部落地到本地 SQLite，并在一张响应式手机网页上显示。

**无需 Nintendo Account、无需 Nintendo Switch Online、无需访问任天堂服务器。**

```
Switch 2（CFW / SeedSwap）
  OoT 1.1.1（已打补丁的 exefs/main、exefs/sdk）
    │  游戏内 Zelda Notes → gRPC h2c  porter.local:6677
    │  系统 DNS 手动 = <PC IP>（≥ IPv6 关闭）
    ▼
PC
  dns/zelda_dns.py              UDP/TCP :53 + 连接测试 HTTP :80
  server/zelda_notes_server.py  gRPC :6677（NPLN auth/appconfig/messaging/ugcstore/leaderboard）
                                HTTP :6678（/ = 手机页，/api/full 等）
        └─ SQLite  server/data/zelda_notes.db
手机浏览器   http://<PC-IP>:6678/   （和 PC 同一局域网）
```

### 截图

| 首页（标题一览） | 地图 · 收集图鉴 | 地图 · 实时地图 |
|---|---|---|
| <img src="docs/screenshots/home.png" width="230"> | <img src="docs/screenshots/map-atlas.png" width="230"> | <img src="docs/screenshots/map-live.png" width="230"> |

| 万魔殿（怪物详情） | 时之轨迹+ | 宽横屏：地图左、内容右 |
|---|---|---|
| <img src="docs/screenshots/hall.png" width="230"> | <img src="docs/screenshots/threads.png" width="230"> | <img src="docs/screenshots/map-desktop.png" width="480"> |

> 截图来自本地手机页的实机数据（中文界面、手机竖屏 430×932@2x；桌面截图为 1440×900）。界面默认跟随浏览器语言，可在「应用配置」里切换中文 / English。

### 当前功能

**主页与视觉**

- 与官方 Zelda Notes 对应的 11 个入口：标题一览 · 地图 · 传闻任务 · 万魔殿 · 今日记录 · 个人档案 · 大家的游玩数据 · 相册工作室 · 时之轨迹+ · amiibo使用 · 吹奏笛子 · 时之笛检定；另加「游玩历史」「应用配置」两个入口。
- 全屏响应式布局（不是手机壳），桌面宽横屏时地图页自动变成**地图左 / 内容右**两栏；地图默认进入「收集图鉴」标签。
- 中英双语（`localStorage.zn_lang`），背景 `/ 时之笛 logo / 功能图标` 使用 `notes` 素材，网页内的所有文案走语言字典，不写死日文。

**地图 · 收集图鉴（默认标签）**

- 32 个区域 / 60 张 Ocarina Atlas 的 SVG 矢量地图；184 个收集品（金蜘蛛 100、心之碎片 36、心之容器 8、魔法豆 10、大妖精 6、瓶子 5、妖精情报 19）。
- 中文 / English 的收集品名称、说明、所需道具、区域、年代、夜间标记；类别筛选、年代筛选、**只看未收集**筛选。
- 图鉴里也能看到**实时玩家红色朝向箭头 + 金色轨迹**（所选区域/楼层与当前游戏所在一致时）。
- 已收集状态：手动勾选（`localStorage`）+ 基于位变化的**自动学习**（见下）。
- 迷宫按 Y 坐标自动选楼层，楼层胶囊可手动切换。

**地图 · 实时地图**

- 当前 `stage` / 坐标 / 朝向指南针 / 会话 / 区域；到访区域列表。
- 矢量地图底图 + 玩家箭头 + 轨迹；`HyruleField` 会自动分辨 Lon Lon Ranch / Lake Hylia；迷宫同楼层自动切换。
- 每秒只重绘 Canvas 和坐标文字，不整页重绘（图标和矢量图不会闪烁）；切换场景时才重新加载地图。
- 底部可展开区域完成度（金蜘蛛 / 心之碎片 / 宝箱 / 击败敌人），年代筛选（童年 / 成年）。

**其它页面**

- **万魔殿**：128 位 `defeated_enemy` 位图 + 怪物名称与说明（来自游戏自己的 `ActorMsg/Enemy.msbt`，中英双语）+ 最佳时间 / 奖牌 / 纪录 / 排名；点击任意怪物格查看详情。
- **今日记录**：今日时间线（05:00 为日界）+ 20 组 flags 位图计数、`flags_history` 增量。
- **个人档案**：6 枚本地奖牌（Bronze / Silver / Gold / Master）、游玩时长 / 会话数、4 类收集清单。
- **大家的游玩数据**：本地替代版（无任天堂全球统计）。
- **相册工作室**：手机相册上传到 `/api/photos`；显示 `/upload` 收到的文件。
- **时之轨迹+**：21 个故事节点 + 全部 38 个区域卡片按到访 stage 点亮；到访历史保存在 SQLite，重启不丢。
- **amiibo**：说明（NFC 不可用；`appconfig` 的虚拟 amiibo 列表已实现）。
- **吹奏笛子**：5 音 WebAudio 陶笛 + 13 首曲谱 Guided Play。
- **时之笛检定**：3 个等级、15 秒倒计时、最高连对数存 `localStorage`。
- **游玩历史**：按 05:00 日界聚合事件与 flags 增量。
- **应用配置**：中文 / English 语言切换、导出完整 JSON。

**协议 / 服务端**

- `nn.npln.auth.v1.Auth`：IssuePrearrangedUserToken / IssueToken / RefreshToken / ValidateToken（本地 token）。
- `nn.npln.appconfig.v1.Appconfig`：`virtualAmiiboNumberingIdList`、`sendMessageIntervalInfo2 = 1000 ms`。
- `nn.npln.messaging.v1.Messaging`：长流 RecvMessage / Receipt；解析 `map_sync_player_info`、`map_sync_start_ack`、`update_save_data_flags`（20 组位图，保留原始字节）。
- `nn.npln.ugcstore.v1.Ugcstore`：文档读写 / 附件 / RunQuery / IssueUploadUri。
- `nn.npln.leaderboard.v1.LeaderboardService`：RegisterScore。
- HTTP `:6678`：`/prepo`（PlayReport 解析）、`/upload/<id>`（Content-Range 组装）、手机页与 `/api/full`、`/api/state`、`/api/db`、`/api/photos`、`/api/uploads/<id>`、`/api/docfile/<path>`、`/api/collectible-map`。
- **SQLite 持久化**（`server/data/zelda_notes.db`，WAL）：`kv`、`events`、`trail`、`stages`、`flags_snapshots`、`flag_changes`、`collectible_map`；旧 `*.json` / `events.jsonl` 首次启动自动导入。
- **自动识别已收集（学习法，实验性）**：`flag_changes` 记录位变化当时的 `stage / is_child / x,y,z`；手机页用同一套投影找最近的图鉴点（距离 < 0.07 且明显比第二名更近）后，把 `(group, bit) → item_id` 存到 `collectible_map`。目前只对 `gold_skulltula / heart_pieces / soft_soil` 三类学习。

### 对应游戏版本与校验码

| 项目 | 值 |
|---|---|
| 游戏 | The Legend of Zelda: Ocarina of Time（Nintendo Switch 2） |
| Title ID | `0400486024DEC000` |
| 版本 | `v131072`（游戏 1.1.1） |
| Build ID | `E0F3CCFAF50065AE` |
| 原始 NUP 文件名 | `The Legend of Zelda Ocarina of Time [0400486024DEC000][v131072].nup` |
| 原始 NUP 大小 | `25,622,309,751` 字节 |
| **原始 NUP SHA-256** | `f6b16ea3a4e98652db93320e5c9e68a52b2faff25efb671727997e471f97c0a8` |
| 补丁后 NUP 文件名 | `The Legend of Zelda Ocarina of Time [0400486024DEC000][v131072].g2.nup` |
| 补丁后大小 | `25,622,309,751` 字节（文件长度不变） |
| **补丁后 NUP SHA-256** | `e11491a22bb74c2e8d94d9b857267c3a8c6df622ab8574a8e314d8cc00c5c3dc` |

> 整文件哈希对不上说明版本 / 来源不同，不要套用本补丁；偏移只对上述 build 有效。官方更新后需要重新定位偏移。  
> 仓库**不包含**任何 NUP；`.g2.nup` 是你自己在本地生成的文件。

中间产物 NSO 的 SHA-256（便于核对补丁是否正确）：

| 文件 | 大小 | SHA-256 |
|---|---:|---|
| `work/main_pkg1.1.1.nso`（原始 exefs/main） | 29,953,289 | `7db9ddfda088c22d219ef13496decd7077c68cd67d4b37f53f4ac46a082768f2` |
| `work/main_pkg1.1.1.g2.nso`（打补丁后） | 28,549,632 | `e72c9b736ed82ad0801189a2c62f3a24445ef096097c59563bb43b8a6145924c` |
| `work/sdk_pkg1.1.1.nso`（原始 exefs/sdk） | 7,833,714 | `3ae3cd4cf340d72bdaba9e6f66016a74c1eae13737a5f7299375ed6654b9b1c5` |
| `work/sdk_pkg1.1.1.final.nso`（账号门 + 时间门后） | 7,833,714 | `0a045f60cefc9eda6fa6dbf3d135d5672c8df142a0c08af32b36f7a81db2a11f` |

### 如何修改 NUP

需要：Windows、Python 3.11、正版游戏原版 `...v131072.nup`，以及 `pip install grpcio msgpack keystone-engine`（`keystone-engine` 只有重打补丁时需要）。

**0. 准备变量（PowerShell，在 `zelda-notes` 目录）**

```powershell
$NUP = "..\The Legend of Zelda Ocarina of Time [0400486024DEC000][v131072].nup"
$G2  = "..\The Legend of Zelda Ocarina of Time [0400486024DEC000][v131072].g2.nup"
```

**1. 从原版 NUP 提取 `exefs/main` 和 `exefs/sdk`**（pkg 1）

```powershell
python tools\nup_tool.py extract $NUP 1 exefs/main work\main_pkg1.1.1.nso
python tools\nup_tool.py extract $NUP 1 exefs/sdk  work\sdk_pkg1.1.1.nso
```

**2. 复制一份原版 NUP 作为目标**（永远不要改原版）

```powershell
Copy-Item $NUP $G2
```

**3. 打 `exefs/main` 补丁** —— `spec/g2-patch.json` 两个补丁：

- `data+0x4E5761`：`0x01 → 0x00`，关闭 NPLN「use TLS」全局开关；
- `ro+0x10DBED`：NPLN 端点模板 `%s.%s%s.t.npln.srv.nintendo.net:443` → `porter.local:6677`（同一字符串槽，NUL 补齐）。

```powershell
python tools\zbic_nso.py patch work\main_pkg1.1.1.nso spec\g2-patch.json -o work\main_pkg1.1.1.g2.nso
python tools\nup_tool.py replace $G2 1 exefs/main work\main_pkg1.1.1.g2.nso --apply
```

**4. 打 `exefs/sdk` 补丁** —— `nn::account` 账号门 + `nn::time` 网络时钟门：

- `sdk_account_patch.py`：绕过 `EnsureNetworkServiceAccountAvailable` / IdToken 等检查，伪造本地 token（`local-zn-token-0001`）与账号 ID；
- `sdk_time_patch.py`：让 `AsyncEnsureNetworkClockAvailabilityTask` 直接完成，并把 `StandardNetworkSystemClock::now` 指向用户时钟（离线时也可通过 NPLN 登录）。

```powershell
python tools\sdk_account_patch.py work\sdk_pkg1.1.1.nso -o work\sdk_pkg1.1.1.acct.nso
python tools\sdk_time_patch.py work\sdk_pkg1.1.1.acct.nso -o work\sdk_pkg1.1.1.final.nso
python tools\nup_tool.py replace $G2 1 exefs/sdk work\sdk_pkg1.1.1.final.nso --apply
```

`nup_tool.py replace --apply` 会更新被替换文件的 SHA-256、NUP 的 TOC SHA-256 和 superblock；**每次只替换一个文件**，依次执行上述两条 replace。

**5. 校验**

```powershell
(Get-FileHash $G2 -Algorithm SHA256).Hash
# 期望：e11491a22bb74c2e8d94d9b857267c3a8c6df622ab8574a8e314d8cc00c5c3dc
```

如果你手头有 `nup_inspect.py --check`（switch-nup-repair 工具包），可以对 `.g2.nup` 再跑一次结构检查。也可以 `python tools\nup_tool.py list $G2 1 exefs/` 确认包内路径还在。

**6. 安装到主机**

1. 把 `.g2.nup` 拷到 SD 卡，用 **SeedSwap** 重新 Convert → Add to HOME（不要直接替换原始 `.nup`）。
2. 主机「互联网设置 → 当前网络 → 更改设置 → DNS 手动」：主 DNS 填运行本项目的 PC IP（例如 `192.168.0.105`），次 DNS 留空或同地址，**关闭 IPv6**；重连网络。
3. 进游戏 → 选项里把 **Zelda Notes = Use** → 读档。

### 运行

```powershell
pip install -r server\requirements.txt      # grpcio, msgpack
.\start-all.ps1 192.168.0.105 porter.local  # 启动 notes server + 严格 90DNS
# 或分别：.\start-server.ps1、.\start-dns.ps1
```

首次以管理员身份运行一次 `.\add-firewall.ps1`（或在 Windows 防火墙放行 TCP 53/80/6677/6678、UDP 53，专用网络）。

- 手机页：`http://<PC-IP>:6678/`（自动每 1 秒轮询 `/api/full`）
- API：`/api/full`、`/api/state`、`/api/db`、`/api/photos`、`/api/uploads/<id>`、`/api/docfile/<path>`
- 日志：`server/logs/server.out.log`、`dns/logs/dns.out.log`；数据：`server/data/zelda_notes.db`（SQLite）
- 更详细的历史开发记录 / 协议细节 / SDK 偏移表见 [`docs/TECHNICAL-NOTES.md`](docs/TECHNICAL-NOTES.md)。

### 目前的限制和短板

- **只支持 OoT 1.1.1（v131072）build `E0F3CCFAF50065AE`**；游戏更新后偏移会失效，需要重新逆向。
- **不提供游戏文件**：需要自备原版 NUP 并自行打补丁；不同来源/版本的 NUP 哈希对不上时不要用。
- **没有完整存档解析**：游戏只发 `update_save_data_flags` 的 20 组聚合位图，没有「第 N 位 = 哪个收集品」的官方映射，所以收集图鉴的「已收集」仍以手动 / 启发式学习为主：
  - 自动学习只覆盖 `gold_skulltula → gs`、`heart_pieces → heart`、`soft_soil → bean`，且只在更新后发生的**新位变化**上工作；
  - 更新前已经亮起的旧位（例如现在是 7 个金蜘蛛）没有位置记录，无法自动识别，只能手动勾；
  - 学习是启发式（位置最近且足够唯一），不保证 100% 正确。
- **万魔殿怪物名称 / 说明来自游戏 `ActorMsg/Enemy.msbt` 的顺序匹配**，位序号与图鉴名称的对应关系未经 100% 验证；以游戏内实际 Hall of Fallen Foes 为准。
- **上传（`/upload`）**：`IssueUploadUri` 仍返回 `https://...`，本服务器是明文 HTTP 6678，真机 libcurl 的 https 校验会导致上传失败；目前照片只能从手机页上传（`/api/photos`）。
- **PlayReport（`/prepo`）**：已实现解析和落盘，但真机走系统服务的 prepo 还没有拦截到。
- **没有任天堂在线功能**：大家的游玩数据是本地替代版；没有全球统计、在线排行榜（只有本机 RegisterScore）。
- **amiibo**：主机 NFC 读卡器不可用；只实现了 `appconfig` 的虚拟 amiibo 列表与说明。
- **界面素材**：`server/static/assets/zeldanotes/` 与 `notes/` 相关图片来自项目提供者自己的素材包，仅供本地个人使用；若你要再分发，请确认素材权利。地图与图鉴数据来自 Ocarina Atlas（AGPL-3.0），需遵守其许可。
- **平台**：脚本只写了 Windows PowerShell；macOS / Linux 未测试。手机页需和 PC 在同一局域网；主机需要手动设置 DNS 并关闭 IPv6。
- **压缩**：`zbic` 1.0.1 的 level 3 对 63 MB 的 text 段会报损坏，工具自动改用 level 6。
- **没有官方自动化测试 / CI**；这是一个个人逆向 / 本地化研究项目。

### 致谢

- **igoticecream** 的公开 `zelda_notes_demo.py`（Longshot PR #2543）——本项目协议探测的起点；
- **Ocarina Atlas**（`antonioalvromero/Ocarina-Atlas`，AGPL-3.0）—— `atlas.json`、60 张 SVG 地图、坐标投影参数、zh-CN 翻译；许可见 `server/static/atlas/LICENSE-Ocarina-Atlas.txt`；
- **90dns**（上游 `gitlab.com/a/90dns`，GPL-2.0）—— 严格 90DNS 数据与思路；许可见 `dns/90dns/upstream/LICENSE`；
- 感谢所有分享 Zelda Notes 协议抓包、NUP 结构、OoT 1.1.1 内存 / SDK 偏移的社区研究者；
- 当然，还有任天堂创造了《时之笛》。（本项目与任天堂无任何关联，所有商标归其各自所有者。）
