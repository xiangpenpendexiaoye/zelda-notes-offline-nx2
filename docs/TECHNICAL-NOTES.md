# zelda-notes — OoT 1.1.1 原生 Zelda Notes → 本地明文服务

把 OoT 1.1.1 的 `exefs/main` + `exefs/sdk` 做成静态补丁，让游戏原生的 Zelda Notes
（NPLN gRPC + prepo + 上传）连到本机的明文服务器；域名 `porter.local` 由项目自带的
**严格模式 90DNS** 解析到本机。再用 **SeedSwap** 安装补丁版 `.g2.nup`。

```
Switch 2 (kaiHEN + SeedSwap / HOME)
  游戏(1.1.1): exefs/main 补丁 → gRPC h2c  porter.local:6677
               exefs/sdk  补丁 → 绕过 nn::account / nn::time 门
  系统 DNS 手动 = 192.168.0.105  (本项目严格 90DNS: 除连接测试域名外一律 NXDOMAIN)
        │
PC (本项目)
  zelda_dns.py    UDP/TCP :53   + 连接测试 HTTP :80      ← 90dns 数据在 dns/90dns/
  zelda_notes_server.py  gRPC :6677  HTTP :6678 (/ = 手机页, /api/full, /prepo, /upload)
        │
手机浏览器  http://192.168.0.105:6678/   （同一局域网）
```

## 目录

```
spec/g2-patch.json              exefs/main 两个补丁（NPLN TLS 开关、端点字符串 porter.local:6677）
tools/zbic_nso.py               NSO0(ZBIC) 读 / 打补丁 / 重压
tools/nup_tool.py               NUP: 取/换 pkg 内单个文件并重算 SHA/TOC/superblock
tools/sdk_account_patch.py      账号门补丁：exefs/sdk 的 nn::account 检查
tools/sdk_time_patch.py         时间门补丁：exefs/sdk 的 nn::time 网络时钟任务
dns/zelda_dns.py                严格模式 90DNS（UDP/TCP 53）+ 连接测试 HTTP 80
dns/90dns/                      从 Switch2-Toolbox 复制来的 90dns 资源（含上游 LICENSE）
server/zelda_notes_server.py    本地服务：协议解析 + 持久化 + 手机 API
server/static/index.html        手机页（自动每 1s 刷新 /api/full）
server/requirements.txt         grpcio, msgpack
start-all.ps1                   一键重启：notes server + 严格 90DNS
start-server.ps1 / start-dns.ps1  单独启动
work/*.nso                      原版 / 各阶段 / 最终版 NSO
```

## 已生成的 NUP（仓库根目录）

`The Legend of Zelda Ocarina of Time [0400486024DEC000][v131072].g2.nup`
（25,622,309,751 B；原版 `.nup` 未动；`nup_inspect.py --check` 通过）

| 文件 | 补丁 |
|---|---|
| pkg1 `exefs/main` | `data+0x4E5761` 01→00（NPLN "use TLS" 全局）；`ro+0x10DBED` 端点模板 → `porter.local:6677`（NUL 补齐 35 字节槽） |
| pkg1 `exefs/sdk` | 账号门 + 时间门（见下） |

### 账号门（实测提示登录 Nintendo Account 后）

| sdk 地址 | 符号 | 改为 |
|---|---|---|
| 0x1AF1C0 | `EnsureNetworkServiceAccountAvailable` | `mov w0,#0; ret` |
| 0x1AF320 | `EnsureNetworkServiceAccountIdTokenCacheAsync` | `mov w0,#0; ret` |
| 0x1AD180 / 0x1AD190 | `AsyncContext::GetResult()` | `mov w0,#0; ret` |
| 0x1AD0B0 | `AsyncContext::GetSystemEvent(out)` | `CreateSystemEvent(out,0,0); SignalSystemEvent(out); return 0` |
| 0x1AF290 | `IsNetworkServiceAccountAvailable` | `*out=1; return 0` |
| 0x1AF300 | `GetNetworkServiceAccountId` | `*out = 0xABCD0001; return 0` |
| 0x1AF3F0 | `LoadNetworkServiceAccountIdTokenCache` | 写 `local-zn-token-0001`（19B），`*size=19`，返回 0 |

### 时间门（实测 2116-2007 后）

`2116` = time 模块。NPLN 登录会等 `nn::time::AsyncEnsureNetworkClockAvailabilityTask` 的完成事件。

| sdk 地址 | 符号 | 改为 |
|---|---|---|
| 0x5D7390 | `AsyncEnsureNetworkClockAvailabilityTask::Initialize` | `mov w0,#0; ret` |
| 0x5D73D0 | `...::StartTask` | `b 0x7BD1CC`（`mov w0,#0; ret`） |
| 0x5D73E0 | `...::GetResult` | `b 0x7BD1CC` |
| 0x5D73F0 | `...::GetFinishEvent` | `b 0x1AF200`（stub：CreateSystemEvent(0x107FFC0,0,0)+Signal，返回静态事件） |
| 0x5D8490 | `StandardNetworkSystemClock::now` | → `StandardUserSystemClock::now` |
| 0x5D83B0 | `StandardNetworkSystemClock::GetCurrentTime` | → `StandardUserSystemClock::GetCurrentTime` |

stub 放 0x1AF200（被阉掉的 Ensure 函数尾部），静态 SystemEvent 用 sdk bss 末尾 0x107FFC0。

## 运行

```powershell
pip install -r zelda-notes\server\requirements.txt   # grpcio, msgpack
pip install keystone-engine                          # 只有重打补丁时需要
zelda-notes\start-all.ps1 192.168.0.105 porter.local
```

- 手机页：`http://192.168.0.105:6678/`（当前场景 / 坐标 / 轨迹画布 / 最近事件 / Play Reports / 文档 / 上传 / 排行榜 / 存档 flags）
- API：`/api/full`（页面轮询的完整快照）、`/api/state`（小状态）、`/api/uploads/<id>`、`/api/docfile/<path>`
- 日志：`server/logs/server.out.log`、`dns/logs/dns.out.log`；事件 `server/data/events.jsonl`

### 手机端页面（对齐官方 Zelda Notes 的 11 个入口 + 游玩历史/应用配置）

Titles 首页 3 列磁贴：**Map · Gossip Quests · Hall of Fallen Foes · Today's Record · My Play Data · Global Play Data ·
Photo Studio · Threads of Time · amiibo · Play Ocarina · Ocarina of Time Quiz · Play History · App Settings**。

> 逐项功能对照（官方 / Ocarina Journal / Ocarina Atlas / 本地）：见 [`FEATURE-PARITY.md`](FEATURE-PARITY.md)。

> 视觉改版：按官方 Zelda Notes 的版式语言重做（木纹/羊皮纸页头、金边羊皮纸磁贴、深棕面板、金色衬线数字、
> 橙色 Gossip Quests 界面、石墙 Threads of Time 等），图标为自绘 SVG / 样式，不使用任天堂的图片与字体资源。

- **Map**：实时场景/坐标/朝向、轨迹画布、Completion Progress（由 `gold_skulltula` 100 / `heart_pieces` 36 /
  `treasure_box` 184 / `defeated_enemy` 79 位图计算）、到访过的 stage 列表。
- **Gossip Quests**：`episode` 位图前 100 位 → 100 格 Quests / Rewards 两页（Rewards 12 首曲谱、Gossip Points）。
- **Hall of Fallen Foes**：`defeated_enemy` 79 位图 + `RegisterScore` 成绩列表。
- **Today's Record**：Timeline（今日事件，05:00 为一天边界）+ Data（20 组 flags 位图计数、`flags_history` 差值）。
- **My Play Data**：6 枚本地奖牌（Bronze/Silver/Gold/Master）、Rupees Banked。
- **Global Play Data**：本地替代版（无任天堂全球统计）。
- **Photo Studio**：手机相册上传到 `/api/photos`、画廊；显示 `/upload` 收到的游戏上传。
- **Threads of Time / 时之轨迹+**：21 章故事节点 + 全部 38 个区域卡片按到访 stage 点亮；到访记录同时取 `stages` 表、SQLite 事件历史 `stage_log` 和事件流，跨重启也不会丢。首次进入页面会在数据到达后自动重绘（之前未等 `/api/full` 就渲染，所以总是显示未到访）。
- **amiibo**：说明（NFC 不可用；虚拟 amiibo 已由 appconfig 启用）。
- **Play Ocarina**：5 音 WebAudio 陶笛 + 13 首 Game Scores，Guided Play 跟弹。
- **Ocarina of Time Quiz**：3 个等级（Egg/Cucco/Cojiro）、15s 倒计时、最高连对存 localStorage。
- **应用配置（App Settings）**：磁贴最后一项 —— 语言切换（中文 / English，存 localStorage `zn_lang`）；选完整页文案全部切换。

### 防火墙（重要）

90DNS 的 **53/udp、53/tcp 和连接测试的 80/tcp** 之前没有防火墙规则，控制台 DNS 请求根本到不了本机 →
连接测试失败。`zelda-notes\add-firewall.ps1`（管理员，UAC 已执行）已加 `ZeldaNotesLocal TCP 53,80,6677,6678` 与 `ZeldaNotesLocal UDP 53`（Private）。重试连接测试时可看 `dns/logs/dns.out.log` 是否有 `conntest… → connectivity` 的查询。

后端新增：`update_save_data_flags` 现在保留**原始字节**并解码为 `{nbytes,hex,set,bits}` 位图摘要（之前丢成 "<n bytes>"），
并写 `flags_history.json`；`state["stages"]` 记录到访 stage；手机照片存 `data/photos`；`/api/full` 带 `stages / flags_history / photos`。

### 主机侧设置（严格 90DNS）

1. 把新版 `...g2.nup` 拷到 SD → **SeedSwap** 重新 Convert → Add to HOME。
2. 主机 **互联网设置 → 当前网络 → 更改设置 → DNS 手动**：主 DNS `192.168.0.105`，次 DNS 留空或同地址；**IPv6 关闭**（系统里那个开关）。重连网络。
   - 严格模式下只回答 `settings.json` 的 10 个连接测试域名 + `porter.local`，其余全部 NXDOMAIN（不向上游转发任何查询）。
   - 连接测试域名指向本机 `:80`（`zelda_dns.py` 自带 HTTP 应答），所以主机的「连接测试」仍会通过；其它 Nintendo 域名解析失败。
3. 进游戏 → 选项里 **Zelda Notes = Use** → 读档。

### 防火墙（管理员 PowerShell；专用网络）

```powershell
New-NetFirewallRule -DisplayName 'ZeldaNotesLocal TCP 53,80,6677,6678' -Direction Inbound -Action Allow -Protocol TCP -LocalPort 53,80,6677,6678 -Profile Private
New-NetFirewallRule -DisplayName 'ZeldaNotesLocal DNS UDP 53' -Direction Inbound -Action Allow -Protocol UDP -LocalPort 53 -Profile Private
```

（已有 6677-6678 的规则；DNS 的 53/udp、53/tcp 和 80/tcp 需要补上。）

## 协议解析（server/zelda_notes_server.py）

- **nn.npln.auth.v1.Auth**：IssuePrearrangedUserToken / IssueToken / RefreshToken / ValidateToken → 本地 token
- **nn.npln.appconfig.v1.Appconfig**：FindApplicationConfig（virtualAmiiboNumberingIdList、sendMessageIntervalInfo2=1000ms）
- **nn.npln.messaging.v1.Messaging**：RecvMessage 长流（Ready / Receipt / map_sync_start），SendMessage 解析
  `map_sync_player_info`（stage_id、zone_id、player_pos、player_front、is_child… 入 `map`/`trail`）、
  `map_sync_start_ack`、`update_save_data_flags`（20 组 flag → `flags.json`）
- **nn.npln.ugcstore.v1.Ugcstore**：GetDocument / BulkGetDocuments / CommitDocuments(Write/Delete/Attach) / RunQuery /
  IssueUploadUri；文档落 `data/docs.json`（字段 + 附件文件）
- **nn.npln.leaderboard.v1.LeaderboardService**：RegisterScore → `scores.json`
- **HTTP 6678**：`POST /prepo`（X-Event-Id + msgpack 解析 → `data/reports/` + `reports.json`）、
  `PUT /upload/<id>`（Content-Range 组装 → `data/uploads/` + `uploads.json`）、手机页与 API
- 未知 RPC 会记 `not answered <method>`（便于补实现）

## 重打补丁

```powershell
# main（换域名/换版本时）
python tools\zbic_nso.py patch work\main_pkg1.1.1.nso spec\g2-patch.json -o work\main_pkg1.1.1.g2.nso
python tools\nup_tool.py replace "..\...g2.nup" 1 exefs/main work\main_pkg1.1.1.g2.nso --apply
# sdk（账号门 + 时间门）
python tools\sdk_account_patch.py work\sdk_pkg1.1.1.nso -o work\sdk_pkg1.1.1.acct.nso
python tools\sdk_time_patch.py work\sdk_pkg1.1.1.acct.nso -o work\sdk_pkg1.1.1.final.nso
python tools\nup_tool.py replace "..\...g2.nup" 1 exefs/sdk work\sdk_pkg1.1.1.final.nso --apply
python C:\Users\xiaoye\.dsh\skills\switch-nup-repair\scripts\nup_inspect.py "..\...g2.nup" --check
```

## 第三方素材（Ocarina Atlas · AGPL-3.0）

- `server/static/atlas.json`、`server/static/atlas/maps/*.svg`（60 张区域/楼层地图）来自
  [Ocarina Atlas](https://github.com/antonioalvromero/Ocarina-Atlas)，按其 **AGPL-3.0** 许可复用；
  许可全文在 `server/static/atlas/LICENSE-Ocarina-Atlas.txt`，页面页脚也标注了来源。
- `atlas.json` 的 184 个收集品名称/说明与 32 个区域介绍已合并 Ocarina Atlas 的 **zh-CN** 翻译（`zh` 字段），
  中文界面全部走中文文本；英文界面仍用原英文；需求条件也按 `REQ_ZH` 翻译（多选条件用 ` / ` 连接）。
- **实时地图**：`server/static/atlas/projection.json`（Ocarina Atlas 的 `SCENE_TO_PLACE` 捕捉参数）把游戏坐标
  投影到当前区域的 SVG 矢量地图上 —— 地图背景 + 红色玩家朝向箭头 + 轨迹叠加；迷宫按 Y 自动选楼层并可手动切换。
  收集图鉴在显示当前区域/楼层的同一张地图时也会叠加玩家箭头和轨迹；地图页默认进入「收集图鉴」标签。
  每秒刷新只重绘 Canvas 和坐标文字，不再整页重绘（避免图标和矢量图闪烁）。
- 仅用于本地「地图 → 收集图鉴」的展示；未使用任天堂官方图片、图标、字体或服务。

## 界面风格（按 zelda-notes-oot.zip 重写）

- `server/static/index.html` / `style.css` / `app.js` 采用 `zelda-notes-oot.zip` 的视觉语言：
  深绿/金色/羊皮纸卡、二级页头、金色胶囊按钮、深色背景。
- **响应式全屏布局**：不再使用手机外壳/固定 340px；`#view` 最大 1100px 居中，桌面端自动拉伸，手机端全屏。
- **主菜单为 HTML 磁贴**：用用户提供的 11 个 `assets/zeldanotes/icons/*.png` 图标 + 语言字典中的文字，
  不再使用含日文的完整菜单截图；11 张图标已按原截图（`mv_item_3.webp`）的精确格子重新裁切成 322×322 居中版本
  （原裁切备份在 `assets/zeldanotes/icons_original/`）。
- 首页上方「时之笛」logo 改用 `notes` 目录的 `mv_logo_4.webp`（官方时之笛 Logo，已复制到
  `assets/zeldanotes/mv_logo_4.webp`）；页面背景使用同目录的 `mv_bg.webp`（桌面）/ `mv_bg_sp.webp`（手机竖屏）。
  左上角品牌图标与 favicon 仍用 `assets/zeldanotes/icons/ocarina.png`；不再引用 `software_logo_1.webp` / `oot_logo_crop.png`。
- 内部页面顶部使用对应功能图标 `assets/zeldanotes/icons/*.png`；文案全部走 `t()`（中文 / English 双语，按系统语言默认）。
- 用户提供的素材已复制到 `server/static/assets/zeldanotes/`；服务端新增 `/assets/...` 静态路由。

## 数据持久化（SQLite）

- 服务器数据现在保存在 `server/data/zelda_notes.db`（SQLite，WAL 模式）：
  - `kv`：原来 `docs.json / scores.json / reports.json / uploads.json / flags.json / flags_history.json / photos.json / playstats.json` 这些 JSON 文档（按原名作 key）；
  - `events`：事件日志（替代逐行 events.jsonl 写入）；`trail`：轨迹点；`stages`：到访 stage 统计；
  - `flags_snapshots`：每次收到的存档标志位图快照；
  - `flag_changes`：位级变化 `(ts, group_name, bit, direction, stage, is_child, x, y, z)`；
  - `collectible_map`：`(group_name, bit) → item_id` 的映射表（给将来的自动收集识别用）。
- 首次启动会把旧 JSON / `events.jsonl` 自动导入 SQLite（旧文件保留作为备份）。
- 新增 `GET /api/db`（各表行数 / 库大小）和 `POST /api/collectible-map`（写入位→收集品映射）；
  `/api/full` 额外返回 `flag_bits`（当前每组已置位列表）、`flag_changes`（最近位变化）、`collectible_map`。
- **自动收集识别（学习法）**：游戏只发汇总位图，没有「第 N 位 = 哪个收集品」的映射。现在每次 `flag_changes`
  会连同当时 `stage / is_child / x,y,z` 记录下来；手机页用同一套坐标投影把位置投到当前区域地图，找最近的
  图鉴 pin（距离 < 0.07 且明显比第二名近），命中就 `POST /api/collectible-map` 把
  `(group, bit) → item_id` 存入 SQLite。以后 `flag_bits` 里该位为 1 时，图鉴自动把对应条目显示为已收集
  （仍可手动勾选；自动 + 手动取并集）。目前只对 `gold_skulltula → gs`、`heart_pieces → heart`、
  `soft_soil → bean` 三类做学习；更新前已点亮的旧位没有位置记录，要等再次遇到或手动勾。

## 未完成 / 说明

- **上传（libcurl 只认 https）**：`IssueUploadUri` 仍返回 `https://…`，服务器是明文 6678，真机 curl 会失败；
  要等以后处理（HTTPS 自签 + 改 curl 校验，或把 scheme 改 http 并去掉游戏的 https-only 限制）。
- **PlayReport**：真机 prepo 走系统服务，目前拦截未做；`/prepo` 与解析已就绪（以后拦到即可用）。
- `zbic` 1.0.1 的 level 3 对 63MB text 段会报损坏；工具自动改用 level 6。
- 偏移只对 1.1.1 build `E0F3CCFAF50065AE` 有效；官方更新后需重做。
- `dns/90dns` 来自 Switch2-Toolbox（其 upstream 是 gitlab.com/a/90dns，按其 LICENSE 使用）。
