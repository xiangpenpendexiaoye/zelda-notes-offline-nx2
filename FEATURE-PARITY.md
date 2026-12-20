# 功能对照：官方 Zelda Notes · 开源社区 · 本地方案

> 游戏：The Legend of Zelda: Ocarina of Time（Switch 2 版 1.1.1）
> 本地链路：gRPC 明文 `:6677`（nn.npln auth/appconfig/messaging/ugcstore/leaderboard）+ HTTP `:6678` + 严格 90DNS
> 参考：任天堂官方 App 的公开页面 / Ocarina Journal 1.5.3 README 与 UI 参考文档 / 本项目实测日志

## 1. 官方 Zelda Notes 的 11 个入口

| # | 官方功能 | 官方内容 | 本地实现 | 状态 |
|---|---------|---------|---------|------|
| 1 | **Map** | 世界/区域/迷宫楼层地图、Child/Adult 切换、完成度、筛选、Link 实时位置 | 实时 stage / 坐标 / 朝向 + 指南针、轨迹画布、收集进度条（4 类）、到访区域列表（中文 stage 名）、完成度 pill | 部分（无游戏自带地图贴图/楼层） |
| 2 | **Gossip Quests** | 100 条传闻、Found 打卡、Gossip Points、换曲谱奖励 | `episode` 位图→100 格、`knowledge` 位图计数、Rewards 页 12 首曲谱与点数 | 部分（无传闻文本/位置） |
| 3 | **Hall of Fallen Foes** | 敌人/ Boss 击败次数、重战成绩与三试炼、奖牌 | `defeated_enemy` 79 格、`RegisterScore` 成绩列表、奖牌门槛说明 | 部分（无敌人名/模型） |
| 4 | **Today's Record** | 今日时间线 + 今日数据（存档今日所得，05:00 换日） | 事件时间线、20 组位图计数、`flags_history` 今日差值（中文组名）、05:00 边界 | 已实现（live，中文） |
| 5 | **My Play Data** | 奖牌（铜→大师）、头像、Known for、Rupees Banked | 6 枚奖牌（铜/银/金/大师）、游玩时间/会话数、收集清单（4 类可展开）、Rupees 占位 | 部分（无服务器下发头像/排名） |
| 6 | **Global Play Data** | 全球玩家统计直方图 | 本地替代：本地统计条 + 说明 | 不可得（无任天堂服务器） |
| 7 | **Photo Studio** | 相册、截图导入、相框、分享 | 手机相册上传（`/api/photos`）+ 画廊 + 游戏 `/upload` 接收列表 | 部分（无游戏截图/相框） |
| 8 | **Threads of Time** | 挂毯随剧情 woven / silhouette / empty | 12 章按到访 stage 点亮 + 已到访 stage 列表 | 部分（无挂毯美术） |
| 9 | **amiibo** | 35 个 amiibo、NFC 每日一刷 | 说明页；虚拟 amiibo 已由服务器 appconfig 启用（30 编号） | 不可得（无 NFC 云） |
| 10 | **Play Ocarina** | 游戏陶笛音色、♭/♯ 弯音、五线谱、Guided Play、录音、二维码 | 5 音 WebAudio 陶笛、13 首曲谱 Guided Play 跟弹、已收集曲谱数 | 部分（无原版音色/五线谱/录音） |
| 11 | **Ocarina of Time Quiz** | Egg 20 题 / Cucco 30 题 / Cojiro Challenge，题目取自游戏数据 | 40 题中英对照题库、20/30/40 三档、15 秒倒计时、最高连对本地保存 | 已实现（自建题库） |

## 2. 开源社区（Ocarina Journal · Ocarina Atlas）的功能与差距

| 社区功能 | 说明 | 本地对应 | 状态 |
|---------|------|---------|------|
| Map（游戏自带地图/楼层/Bean 路线） | 直接读 PC 版 romfs 的 ZSTD/SARC/BYML/BTX | 实时位置 + 轨迹 + 收集进度 | 部分（需读 romfs） |
| Rumour Hunt | 地标传闻 + Found! + 积分换曲谱 | Gossip Quests | 部分 |
| Hall of Foes | 敌人/Boss 计数、重战记录、三试炼 | Hall of Fallen Foes | 部分 |
| Today's Journal | 今日存档变化（离线也可）、实时时间线 | Today's Record（live + flags 差值） | 已实现 |
| My Journey | 奖牌、照片、Known for | My Play Data（奖牌/时长/收集清单） | 部分 |
| History | 往日记录与每日所得（05:00 边界） | **本轮新增「游玩历史」**（按日聚合事件 + 位图增量） | 已实现 |
| Slot Compare | 存档槽并列比较 | 无存档文件访问，未做 | 不可得 |
| Tapestry | 游戏自带挂毯状态图 | Threads of Time 章节点亮 | 部分 |
| Photo Album | PC 版无截图能力 → 不可用 | 手机相册上传 + 画廊 | 部分 |
| Ocarina | 游戏原版音色、♭/♯、五线谱、Guided Play、分享卡 | 5 音陶笛 + Guided Play | 部分 |
| Quiz | Egg 20 / Cucco 30 / Cojiro，题目出自游戏数据 | 40 题中英双语、20/30/40 | 已实现 |
| amiibo | PC 无 NFC → 不可用 | 说明页 | 不可得 |
| Second screen（扫码/4 位码配对） | 本地网页配对 | 手机页直接打开局域网地址（无配对） | 简化 |
| 存档写入/桥接（Longshot bridge） | PC 上读/写内存 | 本地版只收服务器协议数据，不写存档 | 不同路线 |

## 3. 本轮新增（2026-12-19）

- 后端 `update_save_data_flags` 保留原始字节并解码 `{nbytes, hex, set, bits}`（之前丢成 `"<n bytes>"`）。
- 后端记录 `play_seconds`（每秒 map sync 累计，超 30s 断档不计）与 `sessions`（game_session_id 变化时 +1），持久化 `playstats.json`。
- Map：中文 stage 名（`STAGE_ZH`，带（童年）/（成年））、朝向指南针、4 类收集进度条。
- My Play Data：游玩时间/会话统计、6 奖牌门槛调为渐进档位、4 类收集位图清单（`<details>` 可展开）。
- Today's Record · Data：组名中文化；今日变化用增量 pill 展示（替代原始 JSON）。
- 新页面 **游玩历史 / History**：按 05:00 日界聚合事件与 flags 增量。
- Quiz：题库 20 → 40 题（中英各一套），等级 20 / 30 / 40。
- 应用配置：增加「导出数据（JSON）」（`/api/full`）。

## 4. 仍缺（需要额外数据或主机侧能力）

- 游戏自带的地图贴图、楼层、挂毯画、原版音效：需要解包/读取 romfs，本地 Web 端没有这些资源。
- PlayReport（prepo）拦截：需要再补系统 prepo 的桩；目前只提供 `POST /prepo` 接收端。
- 游戏上传（`IssueUploadUri` 返回 https，被 curl 校验；本服明文）→ `/upload` 仍收不到数据。
- 全球统计、好友排行榜、amiibo NFC：任天堂云端 / 主机硬件能力。
- 真实敌人名、传闻文本、曲谱名称与存档位索引的对应关系：需要游戏文本/存档结构表。


## 5. 2026-12-19 第二轮：主界面 / 地图 / 八卦任务 / 落败强敌厅（贴近原版版式）

- **主界面（Titles）**：官方式页头（四格图标 + Titles + 游戏字标 + `···` 菜单）；官方 11 个磁贴按原顺序；
  另设「更多」区（游玩历史、应用配置）；磁贴右上角「新内容」黄点改为按数据时间判断（`zn_seen_*` 记录已读）。
- **Map**：区域标题 + 装饰下划线；全幅羊皮纸地图画布（网格、轨迹、起点、红色朝向箭头）；右上浮动圆钮
  「回到当前位置 / 轨迹开关」；童年/成年年代筛选 + 「切换到林克当前的年代 >」；底部可展开「区域完成度 N%」；
  坐标卡片；到访区域列表；最近场景变化。
- **Gossip Quests**：橙渐变全屏；「传闻 NNN」+ 大号金色「+30P/+40P」；柔和边缘图板（分类图标）；一行原創传闻文本；
  大号「📷 找到了！」按钮（本地记录，可切换）；上一则/下一则；底部点数与已发现计数；
  另有「全部 100」格（点击跳转对应传闻）与「奖励」页（12 首曲谱 × 300 P）。
- **Hall of Fallen Foes**：列表页 79 格可点击；详情页含大头像图标、强敌名、奖牌徽章、击败状态；Records / Rankings
  两个分页；Records：大号金色 Best time + 铜/银/金/大师四档阈值卡（Gohma 官方阈值 01:30 / 01:00 / 00:40 / 00:20，
  未达显示「继续努力…」）；Rankings：本地成绩排行（无成绩时提示）。
- 后端 `trail` 现在记录 `child`（童年/成年）与 `indoor` 字段，供年代筛选使用。


## 6. 2026-12-19 第三轮：对照官方主界面截图（中文版）与 Ocarina Atlas

官方中文命名（已同步到 zh 文案）：
- Titles → **标题一览**；Map 地图；Gossip Quests **传闻任务**；Hall of Fallen Foes **万魔殿**；Today's Record 今日记录；
  My Play Data **个人档案**；Global Play Data **大家的游玩数据**；Photo Studio **相册工作室**；Threads of Time+ **时之轨迹+**；
  amiibo **amiibo使用**；Play Ocarina **吹奏笛子**；Quiz **时之笛检定**。
- 主界面：顶部左侧四格图标 +「标题一览」，右侧 `···`；中间游戏字标；官方 11 个金边羊皮纸磁贴（3 列）；
  背景换成自绘森林场景 SVG（树冠、树干、光束、远山、草地）；磁贴图标改为彩色插画风 SVG。
- 官方 11 个之外：底部「更多」区放 游玩历史 与 应用配置。

Ocarina Atlas 路径借鉴（数据 184 件 / 7 类 / 32 区域；数据源 Ocarina Atlas，AGPL-3.0）：
- Map 页新增 **“实时地图 / 收集图鉴”** 两个分页。
- 收集图鉴：区域下拉（32 区域，自动定位当前 stage 对应区域）、7 类收集品筛选 + 计数、年龄筛选（不限/童年/成年）；
  羊皮纸画布按 Ocarina Atlas 归一化坐标绘制 184 个点（按类别着色，已收集金色+✓，选中环）；
  点 pin 或列表查看名称、区域、年龄、夜间、说明、所需道具；可本地勾选「已收集」（localStorage）。
- `/atlas.json` 为 Ocarina Atlas 的 oot.json 数据副本（仅本地使用，页脚注明来源）。
- 由于本地协议只拿到 `update_save_data_flags` 聚合位图（拿不到逐件收集 ID），图鉴的已收集状态是**手动/本地**的，
  不能像 Ocarina Atlas 那样自动从内存/存档同步（这是当前链路的限制）。
